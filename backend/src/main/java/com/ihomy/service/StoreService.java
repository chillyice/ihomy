package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.access.ViewerScopeResolver;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ihomy.store.enabled", havingValue = "true")
public class StoreService {
    static final String VERSION = "2026-12-21";
    private final StoreCaseMapper cases;
    private final SecurityHelper security;
    private final SysUserMapper users;
    private final PasswordEncoder passwords;
    private final ScheduleService schedule;
    private final AlbumService albums;
    private final ViewerScopeResolver viewers;
    private final TaskService tasks;

    public record Command(@NotBlank @Size(max=24) String action, @Positive Long target,
                          @Size(max=240) String note, @Size(max=100) String password) {}

    private record Context(long user, long family, Member self, List<Member> people, List<Entry> mine) {
        Member other(long target) {
            return people.stream().filter(m -> m.id()==target && target!=user).findFirst()
                    .orElseThrow(() -> new BizException(ResultCode.NOT_FOUND));
        }
        boolean active(String kind) {
            return mine.stream().anyMatch(e -> e.actorId()==user && kind.equals(e.kind())
                    && "ACTIVE".equals(e.state()) && VERSION.equals(e.note()));
        }
        boolean open() {
            if (self==null || !active("CONSENT") || active("SUSPEND")) return false;
            if (!self.minor()) return active("ADULT");
            return mine.stream().anyMatch(e -> e.subjectId()==user && e.kind().equals("GUARDIAN")
                    && "APPROVED".equals(e.state()) && VERSION.equals(e.note())
                    && people.stream().anyMatch(m -> m.id()==e.actorId() && m.adult()));
        }
        Set<Long> blocked() {
            return mine.stream().filter(e -> e.kind().equals("BLOCK") && e.state().equals("ACTIVE"))
                    .map(Entry::subjectId).collect(Collectors.toSet());
        }
    }

    private LoginUser login() {
        LoginUser u = security.current();
        if (u==null) throw new BizException(ResultCode.UNAUTHORIZED);
        return u;
    }

    private Context context(boolean lock) {
        LoginUser u = login();
        long id = u.getUserId(), f = u.getFamilyId()==null ? 0 : u.getFamilyId();
        if (lock && cases.lockUser(id)==null) throw new BizException(ResultCode.FORBIDDEN);
        List<Member> people = f==0 ? List.of() : cases.members(f);
        Member self = people.stream().filter(m -> m.id()==id).findFirst().orElse(null);
        return new Context(id, f, self, people, cases.mine(id, f));
    }

    public Map<String,Object> profile() {
        Context c = context(false);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("version", VERSION);
        out.put("open", c.open());
        out.put("minor", c.self!=null && c.self.minor());
        out.put("consent", c.active("CONSENT"));
        out.put("families", cases.families(c.user));
        out.put("cases", c.mine);
        out.put("members", c.open() ? c.people : List.of());
        return out;
    }

    private static void require(boolean value) {
        if (!value) throw new BizException(ResultCode.FORBIDDEN);
    }

    private void save(Context c, String kind, long family, long target, String state, String note) {
        cases.save(new Entry(0,kind,family,c.user,target,state,note));
    }

    // 仅记录接任意愿和待审请求。不能凭客户端的申请改角色、删除账号或绕过跨端复核。
    @Transactional
    public void act(Command cmd) {
        Context c = context(true);
        long target = cmd.target()==null ? 0 : cmd.target();
        switch (cmd.action()) {
            case "CONSENT" -> {
                require(c.self!=null && VERSION.equals(cmd.note()));
                save(c,"CONSENT",c.family,0,"ACTIVE",VERSION);
                if (!c.self.minor()) save(c,"ADULT",c.family,0,"ACTIVE",VERSION);
            }
            case "REVOKE" -> {
                save(c,"CONSENT",c.family,0,"REVOKED",VERSION);
                cases.cancelOffers(c.user,c.family);
            }
            case "DELETE" -> {
                var user = users.selectById(c.user);
                if (user==null || cmd.password()==null || !passwords.matches(cmd.password(),user.getPassword()))
                    throw new BizException(ResultCode.PASSWORD_ERROR);
                save(c,"DELETION",0,0,"PENDING",VERSION);
            }
            case "WITHDRAW" -> {
                save(c,"DELETION",0,0,"CANCELLED",VERSION);
                cases.cancelOffers(c.user,0);
            }
            case "CANCEL" -> cases.cancelOffers(c.user,c.family);
            case "ACCEPT", "DECLINE" -> {
                Entry e = cases.lock(target);
                if (e==null || e.subjectId()!=c.user || e.familyId()!=c.family || !"OFFER".equals(e.kind()))
                    throw new BizException(ResultCode.NOT_FOUND);
                require("PENDING".equals(e.state()) && c.open() && c.self.adult() && "MEMBER".equals(c.self.role())
                        && "OWNER".equals(c.other(e.actorId()).role()));
                cases.transition(e.id(),cmd.action().equals("ACCEPT") ? "ACCEPTED" : "DECLINED");
            }
            case "BLOCK","UNBLOCK","REPORT","GUARDIAN","RETRACT","OFFER" -> {
                require(c.open() || "RETRACT".equals(cmd.action()));
                Member other = c.other(target);
                switch (cmd.action()) {
                    case "BLOCK","UNBLOCK" -> save(c,"BLOCK",c.family,target,
                            cmd.action().equals("BLOCK") ? "ACTIVE" : "REVOKED","");
                    case "REPORT" -> {
                        require(cmd.note()!=null && Set.of("ABUSE","SPAM","PRIVACY","HARM").contains(cmd.note()));
                        save(c,"REPORT",c.family,target,"PENDING",cmd.note());
                    }
                    case "GUARDIAN" -> {
                        require(c.self.adult() && other.minor() && VERSION.equals(cmd.note()));
                        save(c,"GUARDIAN",c.family,target,"PENDING",VERSION);
                    }
                    case "RETRACT" -> save(c,"GUARDIAN",c.family,target,"REVOKED",VERSION);
                    case "OFFER" -> {
                        require("OWNER".equals(c.self.role()) && c.self.adult()
                                && other.adult() && "MEMBER".equals(other.role()));
                        cases.cancelOffers(c.user,c.family);
                        save(c,"OFFER",c.family,target,"PENDING",VERSION);
                    }
                }
            }
            default -> throw new BizException(ResultCode.BAD_REQUEST);
        }
    }

    public List<Entry> queue(String kind) {
        require(cases.ops(login().getUserId()) && Set.of("REPORT","GUARDIAN","DELETION").contains(kind));
        return cases.queue(kind);
    }

    @Transactional
    public void review(long id, String decision) {
        long user = login().getUserId();
        require(cases.ops(user));
        Entry e = cases.lock(id);
        if (e==null || !"PENDING".equals(e.state())) throw new BizException(ResultCode.NOT_FOUND);
        require(e.actorId()!=user && e.subjectId()!=user);
        switch (e.kind()) {
            case "REPORT" -> {
                require(Set.of("DISMISSED","RESOLVED","SUSPENDED").contains(decision));
                if ("SUSPENDED".equals(decision))
                    cases.save(new Entry(0,"SUSPEND",0,e.subjectId(),0,"ACTIVE",VERSION));
            }
            case "GUARDIAN" -> {
                require(Set.of("APPROVED","DECLINED").contains(decision) && VERSION.equals(e.note()));
                var members = cases.members(e.familyId());
                require(members.stream().anyMatch(m -> m.id()==e.actorId() && m.adult())
                        && members.stream().anyMatch(m -> m.id()==e.subjectId() && m.minor()));
            }
            default -> throw new BizException(ResultCode.FORBIDDEN);
        }
        cases.transition(id,decision);
    }

    @SuppressWarnings("unchecked")
    public Map<String,Object> home() {
        Context c = context(false);
        require(c.open());
        Set<Long> blocked = c.blocked();
        var allowed = cases.sources(c.family).stream().filter(r -> !blocked.contains(r.get("author")))
                .map(r -> r.get("kind")+":"+r.get("id")).collect(Collectors.toSet());
        LocalDate today = LocalDate.now();
        var events = (List<Map<String,Object>>) schedule.occurrences(c.family,today,today.plusDays(30)).get("items");
        var items = events.stream().filter(r -> !Boolean.TRUE.equals(r.get("shared"))
                && allowed.contains(r.get("kind")+":"+r.get("id"))).toList();
        var books = albums.list(viewers.resolve()).stream().filter(r -> r.get("sharedFrom")==null
                && r.get("sourceDeviceId")==null && !blocked.contains(r.get("createdBy"))
                && ("FAMILY".equals(r.get("visibility")) || "PRIVATE".equals(r.get("visibility"))))
                .map(r -> Map.of("id",r.get("id"),"name",r.get("name"),"visibility",r.get("visibility"))).toList();
        var work = tasks.list(c.family).stream().filter(r -> !blocked.contains(r.get("createdBy"))
                && !blocked.contains(r.get("assigneeId"))).toList();
        return Map.of("items",items,"albums",books,"tasks",work);
    }

    public List<Map<String,Object>> photos(long id) {
        Context c = context(false);
        require(c.open());
        Album a = albums.getById(id);
        Set<Long> blocked = c.blocked();
        if (a==null || !Objects.equals(c.family,a.getFamilyId()) || blocked.contains(a.getCreatedBy())
                || a.getSourceDeviceId()!=null || !("PRIVATE".equals(a.getVisibility()) || "FAMILY".equals(a.getVisibility())))
            throw new BizException(ResultCode.NOT_FOUND);
        var detail = albums.detail(id,security.currentUser(),viewers.resolve());
        List<Map<String,Object>> result = new ArrayList<>();
        for (Object row : (List<?>) detail.get("photos")) {
            Photo p = (Photo) row;
            if (!blocked.contains(p.getAuthorId()) && p.getUrl()!=null)
                result.add(Map.of("id",p.getId(),"url",p.getUrl()));
        }
        return result;
    }
}
