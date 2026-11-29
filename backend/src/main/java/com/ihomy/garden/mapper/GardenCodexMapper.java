package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenCodex;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * 图鉴 Mapper:upsert 计数——返回 1 = 首收(新行),返回 2 = 已存在累加(FR-18)。
 */
@Mapper
public interface GardenCodexMapper extends BaseMapper<GardenCodex> {

    int upsertHarvest(@Param("familyId") Long familyId, @Param("cropCode") String cropCode,
                      @Param("firstHarvestAt") LocalDateTime firstHarvestAt);

    /**
     * 追加一个「已收过的变体短码」(FIND_IN_SET 判重,逗号分隔)。
     * 返回 1 = 这次是新变体(图鉴变体层 +1);返回 0 = 已收过或地块没有变体(老地块 variant 为 NULL)。
     */
    int addVariant(@Param("familyId") Long familyId, @Param("cropCode") String cropCode,
                   @Param("variantCode") String variantCode);
}
