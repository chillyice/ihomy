package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.ScheduleRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 日程记一笔记录 Mapper:表无逻辑删列,查询/改时间/物理删除一律带 user_id 走 XML。
 */
@Mapper
public interface ScheduleRecordMapper extends BaseMapper<ScheduleRecord> {

    /** 按幂等键查本人已有记录(用于重复提交直接返回同一条) */
    ScheduleRecord findByClientKey(@Param("userId") Long userId, @Param("clientKey") String clientKey);

    /** 同用户同事件在 [start, end] 内的最新一条(服务端防抖兜底) */
    ScheduleRecord findLatestByItemBetween(@Param("userId") Long userId,
                                           @Param("itemKey") String itemKey,
                                           @Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end);

    /** 本人的区间记录:recorded_at ∈ [from, to),itemKey 为空不过滤事件 */
    List<ScheduleRecord> selectRange(@Param("userId") Long userId,
                                     @Param("from") LocalDateTime from,
                                     @Param("to") LocalDateTime to,
                                     @Param("itemKey") String itemKey);

    /** 本人全部记录(清单「记一笔」分类用,按时间倒序) */
    List<ScheduleRecord> selectAllByUser(@Param("userId") Long userId);

    /** 按 id + 归属人取记录(越权/不存在一律返回 null) */
    ScheduleRecord selectOwned(@Param("id") Long id, @Param("userId") Long userId);

    /** 只改记录时间(带归属人条件) */
    int updateRecordedAt(@Param("id") Long id,
                         @Param("userId") Long userId,
                         @Param("recordedAt") LocalDateTime recordedAt);

    /** 物理删除(撤回,带归属人条件) */
    int deleteOwned(@Param("id") Long id, @Param("userId") Long userId);
}
