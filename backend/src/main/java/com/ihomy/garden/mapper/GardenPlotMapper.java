package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenPlot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

import java.time.LocalDateTime;

/**
 * 花园地块 Mapper:播种 / 备盆 / 照料 / 收获全部条件 UPDATE(0 行即失败,架构分册 §17.1),
 * 不用「先查后写」;地块归属(owner_uid)是统一前置校验的数据来源。
 */
@Mapper
public interface GardenPlotMapper extends BaseMapper<GardenPlot> {

    /** 补地块行(世界引导 / 成员加入):唯一键去重 */
    int insertIgnore(@Param("familyId") Long familyId, @Param("ownerUid") String ownerUid,
                     @Param("venue") String venue, @Param("slotNo") Integer slotNo,
                     @Param("soilType") String soilType, @Param("createdBy") String createdBy);

    /**
     * 播种/扦插/杂交:仅空地可种。
     * 第四批起一并落三个「播种时定型」的乘子:变体短码(§5.3)、同科连茬次数、相邻修正(§6.1);
     * 第六批再加来源与来源成长系数(P4:扦插 origin=CUTTING + growth_bp=60)。
     * <b>不再复位 harvest_count</b>——它是该地块累计收获茬数,既是变体 roll 的种子,也是保底窗口的计数。
     */
    int sow(@Param("id") Long id, @Param("familyId") Long familyId, @Param("cropCode") String cropCode,
            @Param("plantedAt") LocalDateTime plantedAt, @Param("variant") String variant,
            @Param("family") String family, @Param("familyStreak") int familyStreak,
            @Param("neighborBp") int neighborBp, @Param("origin") String origin,
            @Param("growthBp") int growthBp);

    /** 备盆:一次性,已备返回 0 行(FR-04a) */
    int prepare(@Param("id") Long id, @Param("familyId") Long familyId);

    /** 浇水:12h 地块冷却 + 累计加成(FR-07) */
    int water(@Param("id") Long id, @Param("familyId") Long familyId,
              @Param("now") LocalDateTime now, @Param("boundary") LocalDateTime boundary,
              @Param("boost") int boost);

    /** 晒太阳:同浇水 */
    int sun(@Param("id") Long id, @Param("familyId") Long familyId,
            @Param("now") LocalDateTime now, @Param("boundary") LocalDateTime boundary,
            @Param("boost") int boost);

    /** 施肥:同浇水 + 落 last_fertilized_at */
    int fertilize(@Param("id") Long id, @Param("familyId") Long familyId,
                  @Param("now") LocalDateTime now, @Param("boundary") LocalDateTime boundary,
                  @Param("boost") int boost);

    /** 收获:锁定已种地块并清空照料状态(FR-12/FR-14),返回 0 行 = 重复收获或并发冲突 */
    int harvest(@Param("id") Long id, @Param("familyId") Long familyId, @Param("cropCode") String cropCode);

    /** 该家庭已备盆的地块数(首盆免单判定,FR-04a) */
    int countPrepared(@Param("familyId") Long familyId);

    /** 该家庭地块总行数(= 已解锁地块;仓库容量按此现算,FR-13) */
    int countAll(@Param("familyId") Long familyId);

    /** 照料 XP 日去重(每地块每日第一次 +5,写时判定):命中 1 行 = 今日首次,准发 XP */
    int grantCareXpDay(@Param("id") Long id, @Param("familyId") Long familyId, @Param("today") LocalDate today);

    /** 装设施(玩法稿 §14.4):每地块最多一件;已有设施返回 0 行(换设施属 P2 拆除) */
    int installFacility(@Param("id") Long id, @Param("familyId") Long familyId,
                        @Param("facility") String facility);

    /** 家庭已装设施的种类数(FACILITY_N 条件;年终「遮阳棚、保温棚、支架、堆肥箱各来一件」) */
    int countDistinctFacilities(@Param("familyId") Long familyId);

    /**
     * 修枝(玩法稿 §8.2 虫害解法):每地块每天一次,落「压制到期时刻」= now + 24h + 6h×(剪刀等级−1)。
     * 0 行 = 今天已修过 / 空地 / 并发冲突。
     */
    int prune(@Param("id") Long id, @Param("familyId") Long familyId,
              @Param("today") LocalDate today, @Param("clearedUntil") LocalDateTime clearedUntil);

    /**
     * 驱虫剂(§8.2 另一条解法):消耗品喷一次,压制到期取「已有到期」与「本次到期」的较晚者
     * (连喷两次不会把已压的时长缩短)。0 行 = 空地。
     */
    int suppressPest(@Param("id") Long id, @Param("familyId") Long familyId,
                     @Param("clearedUntil") LocalDateTime clearedUntil);

    /**
     * 同一格组内的候选邻居:同家庭 + 同归属 + 同场域 + 在种(排除自己)。
     * 是否真「相邻」由 Java 按 venues.json 的 grid(同 group 且曼哈顿距离 = 1)判——
     * 网格是内容配置,不进 SQL。
     */
    java.util.List<GardenPlot> neighborCandidates(@Param("familyId") Long familyId,
                                                  @Param("ownerUid") String ownerUid,
                                                  @Param("venue") String venue,
                                                  @Param("excludeId") Long excludeId);
}
