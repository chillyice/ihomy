package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.ChatMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 聊天消息映射。
 */
@Mapper
public interface ChatMessageMapper extends BaseMapper<ChatMessage> {

    /** 已授权房间在本次快照内的未读区间 (afterId, lastId]。 */
    record UnreadRange(long familyId, long afterId, long lastId) {}

    /** 仅传有新消息的房间，按 (family_id, id) 索引批量计数。 */
    List<Map<String, Object>> countUnreadByRoom(@Param("ranges") List<UnreadRange> ranges, @Param("hidden") List<Long> hidden);

    /** 各家庭房间最新消息 id([{familyId,lastMsgId}]) */
    List<Map<String, Object>> selectLastIds(@Param("familyIds") List<Long> familyIds, @Param("hidden") List<Long> hidden);
}