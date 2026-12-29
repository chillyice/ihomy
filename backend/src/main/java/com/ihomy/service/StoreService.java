package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.access.ViewerScopeResolver;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StoreService {
    public static final String VERSION = "2026-12-21.2";
    private final StoreCaseMapper cases;
    private final SecurityHelper security;
    private final ScheduleService schedule;
    private final AlbumService albums;
    private final ViewerScopeResolver viewers;
    private final TaskService tasks;
    private final com.ihomy.mapper.StorePrivacyMapper privacy;
    private final StoreAccountService accounts;
    private final ChatService chat;
    private final ContentReportService contentReports;
    private final org.springframework.context.ApplicationEventPublisher events;

    public record RoomPreference(long actor, long peer, boolean hidden) {}

    public record Command(@NotBlank @Size(max=24) String action, @Positive Long target,
                          @Size(max=240) String note, @Size(max=100) String password) {}

    record Context(long user, long family, Member self, List<Member> people, List<Entry> mine) {
        Member other(long target) {
            return people.stream().filter(m -> m.id()==target && target!=user).findFirst()
                    .orElseThrow(() -> new BizException(ResultCode.NOT_FOUND));
        }
        boolean active(String kind) {
            return mine.stream().anyMatch(e -> e.actorId()==user && kind.equals(e.kind())
                    && "ACTIVE".equals(e.state()) && (kind.equals("SUSPEND")
                    || (e.familyId()==family && VERSION.equals(e.note()))));
        }
        boolean open() {
            if (self==null || !active("CONSENT") || active("SUSPEND")) return false;
            if (!self.minor()) return self.adult() && active("ADULT");
            return mine.stream().anyMatch(e -> e.familyId()==family && e.subjectId()==user && e.kind().equals("GUARDIAN")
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

    Context context(boolean lock) {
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
        out.put("operator", cases.ops(c.user));
        out.put("member", c.self!=null);
        out.put("hasReviewer", privacy.otherOps(c.user));
        out.put("canQueueDeletion", true);
        out.put("userId", c.user);
        out.put("familyId", c.family);
        out.put("verified", c.self!=null && (c.self.adult() || c.self.minor()));
        out.put("history",privacy.history(c.user));
        out.put("suspended",privacy.suspended(c.user));
        out.put("open", c.open());
        out.put("minor", c.self!=null && c.self.minor());
        out.put("consent", c.active("CONSENT"));
        out.put("families", cases.families(c.user));
        // AI 决定含内部版本信息，客户端只通过本人专用接口读取展示字段。
        out.put("cases", c.mine.stream()
                .filter(e -> !e.kind().startsWith("AI_P_") && !e.kind().startsWith("AI_F_"))
                .toList());
        out.put("members", c.open() ? c.people : List.of());
        return out;
    }

    private static void require(boolean value) {
        if (!value) throw new BizException(ResultCode.FORBIDDEN);
    }

    private void report(Context c, long target, String note) {
        require(c.mine.stream().noneMatch(e -> "REPORT".equals(e.kind()) && e.actorId()==c.user
                && e.familyId()==c.family && e.subjectId()==target && "PENDING".equals(e.state())));
        privacy.record("REPORT",c.user,c.family,target,
                java.util.concurrent.ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE),"PENDING",note);
    }

    private void save(Context c, String kind, long family, long target, String state, String note) {
        cases.save(new Entry(0,kind,family,c.user,target,state,note));
    }

    public boolean canRead(LoginUser u) {
        if (u.getFamilyId()==null) return false;
        var people=cases.members(u.getFamilyId());
        var self=people.stream().filter(m -> m.id()==u.getUserId()).findFirst().orElse(null);
        return new Context(u.getUserId(),u.getFamilyId(),self,people,cases.mine(u.getUserId(),u.getFamilyId())).open();
    }

    public void requireOpen() {
        require(context(false).open());
    }

    // 注销、申诉和监护走独立的带校验入口。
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
                privacy.endGuardianship(c.user,c.family);
                c.mine.stream().filter(e -> e.actorId()==c.user && e.kind().equals("GUARDIAN") && e.state().equals("APPROVED"))
                        .forEach(e -> accounts.disconnectAfterCommit(e.subjectId()));
                if (c.self!=null && c.self.minor()) accounts.disconnectAfterCommit(c.user);
                cases.cancelOffers(c.user,c.family);
            }
            case "AGE" -> {
                require(c.self!=null && !c.self.adult() && !c.self.minor() && c.active("CONSENT"));
                require("MINOR".equals(cmd.note()) || "ADULT".equals(cmd.note()));
                if (cases.ops(c.user) && "OWNER".equals(c.self.role()) && "ADULT".equals(cmd.note()))
                    save(c,"VERIFIED",c.family,0,"ADULT",VERSION);
                else save(c,"AGE",c.family,0,"PENDING",cmd.note());
            }
            case "WITHDRAW" -> {
                Entry pending=c.mine.stream().filter(e -> e.kind().equals("DELETION") && e.state().equals("PENDING"))
                        .findFirst().orElseThrow(() -> new BizException(ResultCode.CONFLICT));
                Entry locked=cases.lock(pending.id());
                require(locked!=null && locked.actorId()==c.user && "PENDING".equals(locked.state()));
                cases.transition(locked.id(),"CANCELLED");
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
            case "DM_DENY", "CALL_DENY", "ROOM_HIDE" -> {
                String scope = ":" + c.user + ":" + c.family;
                boolean enable = ("ON" + scope).equals(cmd.note());
                require(target > 0 && target != c.user && (enable || ("OFF" + scope).equals(cmd.note())));
                // Delivery is by account, including cross-household DMs. A revoked relationship must
                // never trap a user in a setting that can no longer be turned off.
                if (enable) {
                    require(c.open() && (c.people.stream().anyMatch(m -> m.id()==target) || chat.canChat(c.user,target)));
                } else {
                    require(c.mine.stream().anyMatch(e -> e.actorId()==c.user && e.familyId()==0
                            && e.subjectId()==target && e.kind().equals(cmd.action())));
                }
                save(c,cmd.action(),0,target,enable ? "ACTIVE" : "REVOKED","");
                if ("ROOM_HIDE".equals(cmd.action())) events.publishEvent(new RoomPreference(c.user,target,enable));
            }
            case "REPORT_CONTENT" -> {
                require(c.open() && target > 0 && cmd.note()!=null);
                var parts = cmd.note().split(":",-1);
                require(parts.length==4 && MessageReport.REASONS.contains(parts[0])
                        && ContentReportService.TYPES.contains(parts[1])
                        && Long.toString(c.user).equals(parts[2]) && Long.toString(c.family).equals(parts[3]));
                var viewer = viewers.resolve();
                require(Objects.equals(viewer.userId(), c.user) && Objects.equals(viewer.familyId(), c.family));
                long author = contentReports.author(parts[1],target,viewer);
                report(c,author,parts[0]+":"+parts[1]+":"+target);
            }
            case "REPORT_MESSAGE" -> {
                require(c.open());
                MessageReport report = MessageReport.parse(cmd.note());
                if (report.actor()!=c.user || report.family()!=c.family || target<=0 || target==c.user)
                    throw new BizException(ResultCode.NOT_FOUND);
                chat.verifyReport(report, target);
                report(c, target, report.locator());
            }
            case "BLOCK","UNBLOCK","REPORT","RETRACT","OFFER" -> {
                require(c.open() || "RETRACT".equals(cmd.action()));
                Member other = c.other(target);
                switch (cmd.action()) {
                    case "BLOCK","UNBLOCK" -> save(c,"BLOCK",c.family,target,
                            cmd.action().equals("BLOCK") ? "ACTIVE" : "REVOKED","");
                    case "REPORT" -> {
                        require(cmd.note()!=null && MessageReport.REASONS.contains(cmd.note()));
                        report(c, target, cmd.note());
                    }
                    case "RETRACT" -> {
                        require(c.mine.stream().anyMatch(e -> e.kind().equals("GUARDIAN") && e.actorId()==c.user
                                && e.subjectId()==target && Set.of("APPROVED","PENDING").contains(e.state())));
                        save(c,"GUARDIAN",c.family,target,"REVOKED",VERSION);
                        accounts.disconnectAfterCommit(target);
                    }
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

    @SuppressWarnings("unchecked")
    public Map<String,Object> home() {
        Context c = context(false);
        require(c.open());
        Set<Long> blocked = c.blocked();
        blocked.addAll(privacy.restricted(c.family));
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
        blocked.addAll(privacy.restricted(c.family));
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
