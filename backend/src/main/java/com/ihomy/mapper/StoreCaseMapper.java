package com.ihomy.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;

@Mapper
public interface StoreCaseMapper {
    record Entry(long id, String kind, long familyId, long actorId, long subjectId, String state, String note) {}
    record Member(long id, String nickname, String role, boolean minor, boolean adult) {}

    boolean communicationDenied(@Param("actor") long actor, @Param("subject") long subject, @Param("kind") String kind);
    List<Long> hiddenSenders(@Param("actor") long actor);
    List<Long> protectedViewers(@Param("subject") long subject, @Param("kind") String kind);
    List<Member> members(@Param("f") long family);
    List<Map<String,Object>> families(@Param("u") long user);
    boolean ops(@Param("u") long user);
    List<Entry> mine(@Param("u") long user, @Param("f") long family);
    List<Entry> queue(@Param("kind") String kind);
    Entry lock(@Param("id") long id);
    Long lockUser(@Param("u") long user);
    int save(@Param("e") Entry entry);
    int transition(@Param("id") long id, @Param("state") String state);
    void cancelOffers(@Param("u") long user, @Param("f") long family);
    List<Map<String,Object>> sources(@Param("f") long family);
}
