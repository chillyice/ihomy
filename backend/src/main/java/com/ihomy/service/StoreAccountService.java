package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.mapper.StorePrivacyMapper.Seat;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import com.ihomy.websocket.PresenceRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

@Service
@RequiredArgsConstructor
public class StoreAccountService {
    private final StorePrivacyMapper privacy;
    private Long reviewDisposable;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void bindReview(com.ihomy.config.ReviewPlan plan) {
        reviewDisposable = plan.disposable();
    }

    private final StoreCaseMapper cases;
    private final SysUserMapper users;
    private final SecurityHelper security;
    private final PasswordEncoder passwords;
    private final AuthGuardService guard;
    private final ObjectMapper json;
    private final PresenceRegistry presence;
    private final PrivacyAgreement agreement;
    @Value("${file.upload-dir}") private String uploadDir;
    @Value("${ihomy.store.enabled:false}") private boolean dedicated;
    @Value("${ihomy.store.database:}") private String database;
    @Value("${ihomy.store.region:}") private String region="";
    @Value("${ihomy.store.backup-days:0}") private int backupDays;
    private static final List<String> SECTIONS = List.of(
            "profile", "memberships", "preferences", "albums", "photos", "tasks", "assignments", "plans", "reminders", "checks", "anniversaries", "invitations", "notifications", "consents", "outcomes", "checkins", "points", "achievements", "labels", "groups", "anniversaryLinks", "likes", "orders", "bookPermissions", "chatRead", "healthTokens", "resetTokens");
    private static final List<String> PERSONAL = List.of(
            "applications", "bookmarks", "reading", "mapSnapshots", "mindmaps",
            "sleepStages", "sleep", "samples", "workouts", "healthShares",
            "mediaAccounts", "aiActions", "aiConversations", "aiTurns", "gameRecords", "comments",
            "vault", "diaries", "blogs", "wishes", "games",
            "videos", "books", "sentMessages", "directMessages", "files",
            "recipes", "music", "homestead_player", "homestead_skill", "homestead_item",
            "homestead_tool", "homestead_gear", "homestead_wear", "homestead_building", "homestead_buff",
            "homestead_loadout", "homestead_expedition", "homestead_rare_stat", "homestead_enhance_stat", "homestead_carry",
            "homestead_quest_state", "homestead_quest_meta", "homestead_quest_exchange", "homestead_apprentice", "homestead_apprentice_meta", "homestead_weekly",
            "aiPrompts");
    private static final Set<String> SHARED = Set.of("tasks","plans","reminders","anniversaries",
            "sentMessages","directMessages","files","recipes","music");
    private static final String DELETION = "DELETION";

    @PostConstruct
    void validateDeployment() {
        // Only the limited Store shell requires an isolated deployment and a verified lifecycle.
        if (!dedicated) return;
        if (!database.matches("ihomy_store_[a-z0-9_]+") || !database.equals(privacy.databaseName())
                || region.isBlank() || backupDays<1 || backupDays>30) {
            throw new IllegalStateException("Configure the dedicated Store database, cloud region and verified backup lifecycle");
        }
    }

    public void requireDedicated() {
        if (!dedicated) throw new BizException(ResultCode.NOT_FOUND);
    }

    public Map<String,Object> details() {
        return Map.of("region",region,"backupDays",backupDays,"version",StoreService.VERSION,
                "dedicated",dedicated,"agreement",agreement.document());
    }

    public Map<String,Object> agreement() {
        long user = security.currentUserId();
        return Map.of("userId", user, "accepted", agreement.accepted(user), "policy", details());
    }

    @Transactional
    public void acceptAgreement(boolean accepted, String version) {
        agreement.validate(accepted, version);
        agreement.record(current());
    }

    static void require(boolean valid) {
        if (!valid) throw new BizException(ResultCode.CONFLICT);
    }

    public void verify(long u, String password) {
        guard.checkRate("store-secret", String.valueOf(u), 6, 600);
        var account = users.selectById(u);
        if (account==null || password==null || !passwords.matches(password,account.getPassword()))
            throw new BizException(ResultCode.PASSWORD_ERROR);
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private long current() {
        Long id = security.currentUserId();
        if (id==null || cases.lockUser(id)==null) throw new BizException(ResultCode.UNAUTHORIZED);
        return id;
    }

    private static Map<Long,List<Seat>> byFamily(List<Seat> seats) {
        Map<Long,List<Seat>> result = new LinkedHashMap<>();
        for (Seat seat : seats) result.computeIfAbsent(seat.family(),ignored -> new ArrayList<>()).add(seat);
        return result;
    }

    private static Seat successor(long u,List<Seat> group) {
        return group.stream().filter(s -> s.user()!=u && s.eligible() && "OWNER".equals(s.role())).findFirst()
                .orElseGet(() -> group.stream().filter(s -> s.user()!=u && s.eligible() && s.accepted()>0
                        && "MEMBER".equals(s.role())).findFirst().orElse(null));
    }

    private String planDigest(List<Seat> seats) {
        // A request from a limited deployment cannot authorize deletion on a restored general instance.
        return digest((dedicated ? "" : "general-v1:")+seats);
    }

    @Transactional
    public Map<String,Object> preview() {
        long u = current();
        var seats = privacy.seats(u);
        List<Map<String,Object>> plan = new ArrayList<>();
        byFamily(seats).forEach((f,group) -> {
            Seat me = group.stream().filter(s -> s.user()==u).findFirst().orElseThrow();
            Seat next = successor(u,group);
            String outcome = !"OWNER".equals(me.role()) ? "LEAVE" : group.size()==1 ? "CLOSE"
                    : next==null ? "FREEZE" : "TRANSFER";
            plan.add(Map.of("family",f,"outcome",outcome,"next",next==null ? 0 : next.user()));
        });
        Map<String,Object> result = new java.util.LinkedHashMap<>();
        result.put("version", planDigest(seats));
        result.put("plan", plan);
        result.put("photos", privacy.media(u).size());
        if (reviewDisposable != null) result.put("reviewDisposable", reviewDisposable == u);
        return result;
    }

    @Transactional
    public void request(String password, String version, String receipt) {
        long u = current();
        require(reviewDisposable == null || reviewDisposable == u);
        verify(u,password);
        require(receipt!=null && receipt.matches("[0-9a-f]{64}") && planDigest(privacy.seats(u)).equals(version));
        // Submission only queues a request. Independent OPS review is still mandatory at execution.
        String fingerprint = digest(receipt);
        var pending = cases.mine(u,0).stream().filter(e -> e.actorId()==u && e.familyId()==0
                && DELETION.equals(e.kind()) && "PENDING".equals(e.state())).findFirst();
        if (pending.isPresent()) {
            var own = cases.lock(pending.get().id());
            require(own!=null && own.actorId()==u && DELETION.equals(own.kind()) && own.familyId()==0
                    && "PENDING".equals(own.state()) && (fingerprint+":"+version).equals(own.note()));
            return;
        }
        require(!"PENDING".equals(privacy.receipt(fingerprint)));
        cases.save(new StoreCaseMapper.Entry(0,DELETION,0,u,0,"PENDING",fingerprint+":"+version));
    }

    public String status(String receipt) {
        require(receipt!=null && receipt.matches("[0-9a-f]{64}"));
        return Objects.requireNonNullElse(privacy.receipt(digest(receipt)), "UNKNOWN");
    }

    // Called with a locked, pending request in the review transaction.
    @Transactional
    public void execute(StoreCaseMapper.Entry entry) {
        long u = entry.actorId();
        require(DELETION.equals(entry.kind()) && "PENDING".equals(entry.state()) && cases.lockUser(u)!=null);
        require(privacy.otherOps(u));
        List<Seat> seats = privacy.seats(u);
        require(entry.note().matches("[0-9a-f]{64}:[0-9a-f]{64}") && entry.note().endsWith(":"+planDigest(seats)));
        byFamily(seats).forEach((f,group) -> {
            Long owner = privacy.ownerId(f);
            boolean manages = group.stream().anyMatch(s -> s.user()==u && "OWNER".equals(s.role()));
            if (!Objects.equals(owner,u) && (!manages || owner!=null)) return;
            Seat next = successor(u,group);
            Long nextId = next==null ? null : next.user();
            if (next!=null && !"OWNER".equals(next.role())) require(privacy.promote(f,next.user())==1);
            if (nextId==null && group.size()>1)
                privacy.record("RECOVERY",0,f,0,entry.id(),"PENDING","");
            privacy.cancelInvites(f);
            privacy.owner(f,nextId,group.size()==1);
            privacy.settleOffer(f,u,nextId);
        });
        for (var photo : privacy.media(u)) {
            require(photo.path()!=null && photo.path().length()<=240);
            privacy.record("PURGE",u,0,0,photo.id(),"PENDING",photo.path());
        }
        privacy.clearCovers(u);
        privacy.anonymizeAlbums(u);
        privacy.releaseTasks(u);
        if (dedicated) {
            privacy.clearChecks(u);
            privacy.clearAnniversaries(u);
            privacy.clearPlans(u);
        } else {
            // Keep collaborative schedules, account books and other family assets intact.
            privacy.detachTree(u);
            privacy.detachPlanTasks(u);
            privacy.clearAiMessages(u);
            for (String section : PERSONAL)
                if (!SHARED.contains(section) && !"aiPrompts".equals(section)) privacy.purge(u,section);
        }
        for (String section : SECTIONS) {
            if (!dedicated && SHARED.contains(section)) continue;
            if (!Set.of("profile","assignments","consents","outcomes").contains(section)) privacy.purge(u,section);
        }
        List<Long> dependents=privacy.dependents(u);
        privacy.forget(u);
        require(privacy.erase(u)==1);
        cases.transition(entry.id(),"RETRY");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                disconnect(u);
                for (long child : dependents) disconnect(child);
                for (Seat seat : seats) security.invalidatePerms(seat.user(),seat.family());
            }
        });
    }

    void disconnectAfterCommit(long u) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { disconnect(u); }
        });
    }

    private void disconnect(long u) {
        for (var session : List.copyOf(presence.sessionsOf(u))) {
            try { session.close(); } catch (IOException ignored) { /* handshake also checks account state */ }
        }
        security.invalidateUser(u);
    }

    private Path photoPath(String url) throws IOException {
        if (url==null || !url.startsWith("/files/pictures/") || url.contains("\\") || url.contains("/../")
                || url.endsWith("/..") || url.contains("/./") || url.contains("//") || url.endsWith("/") || url.contains(":"))
            throw new IOException("Unexpected Store media path");
        Path root=Path.of(uploadDir).toRealPath();
        Path file=root.resolve(url.substring("/files/".length())).normalize();
        if (!file.startsWith(root.resolve("pictures"))) throw new IOException("Outside pictures");
        for (Path part=file; !part.equals(root); part=part.getParent())
            if (Files.isSymbolicLink(part)) throw new IOException("Linked media path");
        return file;
    }

    private void clean(String url) throws IOException {
        Path file=photoPath(url);
        if (privacy.referenced(url)) return;
        for (boolean png : List.of(false,true)) {
            Path thumb=FileService.albumThumbPath(file,png);
            if (Files.isSymbolicLink(thumb.getParent())) throw new IOException("Linked preview path");
            Files.deleteIfExists(thumb);
        }
        String name=file.getFileName().toString();
        int dot=name.lastIndexOf('.');
        if (dot>0) {
            String thumb=name.substring(0,dot)+"_thumb.jpg";
            if (!privacy.referenced(url.substring(0,url.lastIndexOf('/')+1)+thumb)) Files.deleteIfExists(file.resolveSibling(thumb));
        }
        Files.deleteIfExists(file);
    }

    // Files are processed after commit. A failed operation leaves its job available for retry.
    @Transactional(rollbackFor=IOException.class)
    public void finish(long u) throws IOException {
        if (privacy.fileJob(u)==null) return;
        var pending=privacy.pendingFiles(u);
        for (var item : pending) {
            clean(item.path());
            privacy.removeFile(item.id());
        }
        if (privacy.pendingFiles(u).isEmpty()) privacy.complete(u);
    }

    @Scheduled(cron="0 12 3 * * *")
    public void expire() {
        privacy.expire();
    }

    @Transactional(rollbackFor=IOException.class)
    public void export(String password, OutputStream output) throws IOException {
        long u=current();
        verify(u,password);
        guard.checkRate("store-export",String.valueOf(u),3,3600);
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (String section : SECTIONS) {
                zip.putNextEntry(new ZipEntry(section+".json"));
                zip.write(json.writeValueAsBytes(privacy.rows(u,section)));
                zip.closeEntry();
            }
            List<String> exported=new ArrayList<>(SECTIONS);
            // Stream high-volume health and game history without buffering the account in memory.
            if (!dedicated) for (String section : PERSONAL) {
                zip.putNextEntry(new ZipEntry(section+".json"));
                zip.write('[');
                try (var cursor=privacy.personalRows(u,section)) {
                    boolean comma=false;
                    for (var row : cursor) {
                        if (comma) zip.write(',');
                        zip.write(json.writeValueAsBytes(row));
                        comma=true;
                    }
                }
                zip.write(']');
                zip.closeEntry();
                exported.add(section);
            }
            List<Long> missing=new ArrayList<>();
            for (var media : privacy.media(u)) {
                Path file=photoPath(media.path());
                if (Files.notExists(file)) { missing.add(media.id()); continue; }
                String name=file.getFileName().toString();
                String ext=name.contains(".") ? name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT) : "";
                if (!Set.of(".jpg",".jpeg",".png",".gif",".heic",".heif",".webp",".avif").contains(ext)) ext=".bin";
                zip.putNextEntry(new ZipEntry("photos/"+media.id()+ext));
                Files.copy(file,zip);
                zip.closeEntry();
            }
            // Write the manifest last. Consumers can detect truncated exports and omitted originals.
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(json.writeValueAsBytes(Map.of("policy",StoreService.VERSION,"sections",exported,
                    "missingPhotos",missing,"allLocalPhotosPresent",missing.isEmpty(),
                    "scope",dedicated ? "DEDICATED" : "STANDARD",
                    "excluded",List.of("credentials","otherMembers","moderatorNotes","externalMedia","sharedLedgers","vaultContents"))));
            zip.closeEntry();
        }
    }
}
