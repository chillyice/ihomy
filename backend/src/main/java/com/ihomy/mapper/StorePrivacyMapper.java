package com.ihomy.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;

@Mapper
public interface StorePrivacyMapper {
    record Seat(long family, long user, String role, boolean eligible, long accepted) {}
    record Media(long id, String path) {}
    String accessState(@Param("u") long user, @Param("f") Long family, @Param("version") String version,
                      @Param("privacyVersion") String privacyVersion);
    boolean accepted(@Param("u") long user, @Param("privacyVersion") String privacyVersion);
    List<Long> hidden(@Param("u") long user,@Param("f") long family);
    List<Long> dependents(@Param("u") long user);
    List<Long> jobs();
    List<Long> restricted(@Param("f") long family);
    int endGuardianship(@Param("u") long user,@Param("f") long family);
    int resolveNotice(@Param("u") long user,@Param("report") long report,@Param("state") String state);
    String databaseName();
    List<Seat> seats(@Param("u") long user);
    int promote(@Param("f") long family, @Param("u") long user);
    int owner(@Param("f") long family, @Param("next") Long next, @Param("close") boolean close);
    void cancelInvites(@Param("f") long family);
    void settleOffer(@Param("f") long family, @Param("u") long user, @Param("next") Long next);
    void anonymizeAlbums(@Param("u") long user);
    void clearCovers(@Param("u") long user);
    void clearAiMessages(@Param("u") long user);
    void detachTree(@Param("u") long user);
    void detachPlanTasks(@Param("u") long user);
    org.apache.ibatis.cursor.Cursor<Map<String,Object>> personalRows(@Param("u") long user,@Param("section") String section);
    void releaseTasks(@Param("u") long user);
    void clearChecks(@Param("u") long user);
    void clearAnniversaries(@Param("u") long user);
    void clearPlans(@Param("u") long user);
    int purge(@Param("u") long user, @Param("section") String section);
    int erase(@Param("u") long user);
    List<Map<String,Object>> rows(@Param("u") long user, @Param("section") String section);
    List<Media> media(@Param("u") long user);
    boolean referenced(@Param("path") String path);
    boolean readable(@Param("u") long user,@Param("f") long family,@Param("path") String path);
    void record(@Param("kind") String kind,@Param("u") long actor,@Param("f") long family,
                @Param("subject") long subject,@Param("object") long object,@Param("state") String state,@Param("note") String note);
    List<Map<String,Object>> inbox(@Param("cursor") long cursor);
    List<Map<String,Object>> history(@Param("u") long user);
    void forget(@Param("u") long user);
    String receipt(@Param("digest") String digest);
    List<Media> pendingFiles(@Param("u") long user);
    void removeFile(@Param("id") long id);
    int complete(@Param("u") long user);
    int expire();
    int singleUse(@Param("code") String code,@Param("f") long family);
    String lockInvite(@Param("code") String code);
    Long ownerId(@Param("f") long family);
    Long fileJob(@Param("u") long user);
    boolean otherOps(@Param("u") long user);
    int revoke(@Param("u") long user,@Param("report") long report);
    boolean suspended(@Param("u") long user);
}
