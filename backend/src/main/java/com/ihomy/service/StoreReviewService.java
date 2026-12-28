package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.RegisterDTO;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.security.SecurityHelper;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;

import static com.ihomy.service.StoreAccountService.require;

@Service
@Slf4j
@RequiredArgsConstructor
public class StoreReviewService {
    private final StorePrivacyMapper privacy;
    private final StoreCaseMapper cases;
    private final StoreAccountService accounts;
    private final StoreService store;
    private final AuthGuardService guard;
    private final AuthService auth;
    private final SecurityHelper security;
    private final MemberManagementService members;
    private final StringRedisTemplate redis;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Decision(@NotBlank @Size(max=24) String decision, @Size(max=180) String reason,
                           @Size(max=100) String password,@Positive Long successor) {}
    public record Pair(@Positive long child,@Pattern(regexp="[0-9]{8}") @NotBlank String code,
                       @NotBlank @Size(max=100) String password,@NotBlank @Size(max=24) String version) {}

    private long admin() {
        Long user=security.currentUserId();
        if (user==null || !cases.ops(user)) throw new BizException(ResultCode.FORBIDDEN);
        return user;
    }

    private static String key(long f,long child) {
        return "ihomy:store:pair:"+f+":"+child;
    }

    public String code() {
        var c=store.context(false);
        require(c.self()!=null && c.self().minor() && c.active("CONSENT") && !privacy.suspended(c.user()));
        guard.checkRate("store-code",String.valueOf(c.user()),5,600);
        String code=String.format(Locale.ROOT,"%08d",RANDOM.nextInt(100_000_000));
        redis.opsForValue().set(key(c.family(),c.user()),StoreAccountService.digest(code),Duration.ofMinutes(10));
        return code;
    }

    @Transactional
    public void pair(Pair pair) {
        var c=store.context(true);
        require(c.open() && c.self().adult() && c.other(pair.child()).minor()
                && StoreService.VERSION.equals(pair.version()));
        accounts.verify(c.user(),pair.password());
        guard.checkRate("store-pair",String.valueOf(pair.child()),6,600);
        require(cases.lockUser(pair.child())!=null);
        require(consented(pair.child(),c.family()));
        String digest=redis.opsForValue().getAndDelete(key(c.family(),pair.child()));
        require(StoreAccountService.digest(pair.code()).equals(digest));
        // A known family operator can attest in person. Other guardians need an independent review.
        boolean trusted=cases.ops(c.user()) && Objects.equals(privacy.ownerId(c.family()),c.user());
        cases.save(new Entry(0,"GUARDIAN",c.family(),c.user(),pair.child(),trusted?"APPROVED":"PENDING",pair.version()));
    }

    private boolean consented(long user, long family) {
        return cases.mine(user,family).stream().anyMatch(e -> e.actorId()==user && e.familyId()==family
                && "CONSENT".equals(e.kind()) && "ACTIVE".equals(e.state()) && StoreService.VERSION.equals(e.note()));
    }

    @Transactional
    public String invite(String role) {
        var c=store.context(true);
        require(c.open() && c.self().adult() && "OWNER".equals(c.self().role()) && Objects.equals(c.user(),privacy.ownerId(c.family()))
                && Set.of("MEMBER","CHILD").contains(role));
        guard.checkRate("store-invite",String.valueOf(c.user()),12,3600);
        String code=(String) members.createInvite(c.family(),c.user(),role).get("code");
        require(privacy.singleUse(code,c.family())==1);
        return code;
    }

    @Transactional
    public void register(RegisterDTO dto,String version) {
        require(StoreService.VERSION.equals(version) && dto.getInviteCode()!=null && !dto.getInviteCode().isBlank());
        String role=privacy.lockInvite(dto.getInviteCode().trim());
        require(role!=null);
        Map<?,?> user=(Map<?,?>)auth.register(dto).get("user");
        long id=((Number)user.get("id")).longValue(),family=((Number)user.get("familyId")).longValue();
        require(role.equals(user.get("role")));
        cases.save(new Entry(0,"VERIFIED",family,id,0,"CHILD".equals(role)?"MINOR":"ADULT",version));
    }

    public List<Map<String,Object>> inbox(long cursor) {
        long operator = admin();
        var rows = privacy.inbox(cursor);
        // A suspended reviewer must not receive new message references.
        long reviewer = rows.stream().anyMatch(row -> "REPORT".equals(row.get("kind")))
                && privacy.suspended(operator) ? 0 : operator;
        return rows.stream().map(row -> MessageReport.reviewRow(row, reviewer)).toList();
    }

    @Transactional
    public void appeal(long report,String reason) {
        var c=store.context(true);
        require(reason!=null && !reason.isBlank() && reason.length()<=180);
        Entry e=cases.lock(report);
        require(e!=null && e.kind().equals("REPORT") && e.subjectId()==c.user() && "SUSPENDED".equals(e.state()));
        privacy.record("APPEAL",c.user(),e.familyId(),0,report,"PENDING",report+" "+reason.trim());
    }

    @Transactional
    public void review(long id,Decision cmd) {
        long user=admin();
        Entry e=cases.lock(id);
        if (e==null || !"PENDING".equals(e.state())) throw new BizException(ResultCode.NOT_FOUND);
        require(user!=e.actorId() && user!=e.subjectId() && !privacy.suspended(user));
        String action=cmd.decision(), reason=cmd.reason();
        require(reason!=null && !reason.isBlank());
        long actor=e.actorId(),f=e.familyId(),subject=e.subjectId();
        switch(e.kind()) {
            case "DELETION" -> {
                require(Set.of("ERASE","DECLINED").contains(action));
                if ("ERASE".equals(action)) {
                    accounts.verify(user,cmd.password());
                    accounts.execute(e);
                    return;
                }
            }
            case "REPORT" -> {
                require(Set.of("DISMISSED","RESOLVED","SUSPENDED").contains(action));
                if ("SUSPENDED".equals(action)) {
                    require(cases.lockUser(subject)!=null && !cases.ops(subject));
                    privacy.record("SUSPEND",subject,0,0,id,"ACTIVE",StoreService.VERSION);
                    privacy.record("NOTICE",0,0,subject,id,"SUSPENDED",reason);
                    accounts.disconnectAfterCommit(subject);
                    for (long child : privacy.dependents(subject)) accounts.disconnectAfterCommit(child);
                }
            }
            case "APPEAL" -> {
                require(Set.of("RESTORED","UPHELD").contains(action));
                long report=Long.parseLong(e.note().split(" ",2)[0]);
                Entry original=cases.lock(report);
                require(original!=null && original.actorId()!=user && original.subjectId()==actor && original.kind().equals("REPORT"));
                if ("RESTORED".equals(action)) {
                    require(privacy.revoke(actor,report)==1);
                    cases.transition(report,"RESTORED");
                    privacy.resolveNotice(actor,report,"RESTORED");
                } else privacy.resolveNotice(actor,report,"UPHELD");
            }
            case "GUARDIAN" -> {
                require(Set.of("APPROVED","DECLINED").contains(action) && StoreService.VERSION.equals(e.note()));
                if ("APPROVED".equals(action)) require(consented(actor,f) && consented(subject,f));
                var group=cases.members(f);
                require(group.stream().anyMatch(m -> m.id()==actor && m.adult())
                        && group.stream().anyMatch(m -> m.id()==subject && m.minor()));
            }
            case "AGE" -> {
                require(Set.of("ADULT","MINOR","DECLINED").contains(action));
                var member=cases.members(f).stream().filter(m -> m.id()==actor).findFirst().orElseThrow();
                if ("ADULT".equals(action)) require(!member.minor() && !"MINOR".equals(e.note()));
                if (!"DECLINED".equals(action)) cases.save(new Entry(0,"VERIFIED",f,actor,0,action,StoreService.VERSION));
                if ("MINOR".equals(action)) accounts.disconnectAfterCommit(actor);
            }
            case "RECOVERY" -> {
                require("RESTORED".equals(action) && cmd.successor()!=null && privacy.ownerId(f)==null);
                accounts.verify(user,cmd.password());
                require(cases.members(f).stream().anyMatch(m -> m.id()==cmd.successor() && m.adult()));
                require(privacy.promote(f,cmd.successor())==1);
                privacy.owner(f,cmd.successor(),false);
            }
            default -> throw new BizException(ResultCode.FORBIDDEN);
        }
        cases.transition(id,action);
        privacy.record("OUTCOME",user,f,actor,id,action,reason);
    }

    @Scheduled(fixedDelay=60000)
    public void retry() {
        for (Long user : privacy.jobs()) {
            try { accounts.finish(user); }
            catch (IOException | RuntimeException e) { log.warn("Store media cleanup pending for user {}",user,e); }
        }
    }

    public void retry(long id) throws IOException {
        admin();
        Entry e=cases.lock(id);
        require(e!=null && e.kind().equals("DELETION") && e.state().equals("RETRY"));
        accounts.finish(e.actorId());
    }
}
