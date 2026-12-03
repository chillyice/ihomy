package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

/**
 * 成长日志 Mapper:纯 MP 插入 + 按 op_id 查重(uk_op_id 兜底幂等);
 * 任务领取/技能分配/推阶用确定性合成 op_id 走同一唯一索引,不建新表(详细设计 §0-1)。
 * 日志保留 180 天,超期热度行由 GardenLogCleanup 分批物理删(自定义 XML,§15.2);
 * STAGE_ADVANCE / TASK_CLAIM / SKILL_ALLOCATE / SKILL_RESET / PLANT / HARVEST 为标记行,豁免清理。
 */
@Mapper
public interface GardenLogMapper extends BaseMapper<GardenLog> {

    /** 分批物理删:只清热度行(照料/拆信),标记行与 PLANT/HARVEST 豁免(§15.2 判定禁读日志的同源裁决) */
    int cleanupExpired(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    /**
     * 回读已落账的同键操作(幂等重放):加锁读,读到的是**最新已提交版**——
     * 并发同键时本事务先前的一致性快照看不到对方刚提交的行,只有当前读(FOR UPDATE)能看到。
     */
    @Select("SELECT * FROM games.garden_log WHERE family_id = #{familyId} AND op_id = #{opId} FOR UPDATE")
    GardenLog selectForUpdate(@Param("familyId") Long familyId, @Param("opId") String opId);

    /**
     * 本茬照料流水(锦化判定:最近 24h 照料过 + 本茬满 3 次,玩法稿 §8.2)。
     * 只取 plot_id / action / created_at 三列,按时间升序;照料三动作 WATER/SUN/FERTILIZE 都是占键行(action 即动作名)。
     */
    @Select("SELECT id, family_id, plot_id, action, created_at FROM games.garden_log "
            + "WHERE family_id = #{familyId} AND plot_id IS NOT NULL "
            + "AND action IN ('WATER', 'SUN', 'FERTILIZE') AND created_at >= #{since} "
            + "ORDER BY created_at")
    java.util.List<GardenLog> careRowsSince(@Param("familyId") Long familyId,
                                            @Param("since") LocalDateTime since);

    /** 首次结算收尾:把系统文案与回执快照写回已占键的流水行 */
    int completeOp(@Param("familyId") Long familyId, @Param("opId") String opId,
                   @Param("detail") String detail, @Param("resultJson") String resultJson);

    /**
     * 今日已兑换的积分合计(园币兑积分日封顶判定,玩法稿 §12.3)。
     * actorUid 传 null = 家庭口径(跨成员聚合);分值取首次回执快照里的 points 字段。
     * 只查当天,不受日志 180 天清理影响。
     */
    @Select("SELECT COALESCE(SUM(CAST(JSON_UNQUOTE(JSON_EXTRACT(result_json, '$.points')) AS SIGNED)), 0) "
            + "FROM games.garden_log "
            + "WHERE family_id = #{familyId} AND action = 'EXCHANGE' AND created_at >= #{since} "
            + "AND (#{actorUid} IS NULL OR actor_uid = #{actorUid})")
    int sumExchangePoints(@Param("familyId") Long familyId, @Param("actorUid") String actorUid,
                          @Param("since") LocalDateTime since);
}
