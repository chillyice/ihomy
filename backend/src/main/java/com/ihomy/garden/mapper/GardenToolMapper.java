package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenTool;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 家庭工具 Mapper:升级是「不存在就插 1 级、存在就 +1」的原子 upsert(uk_family_tool 兜底并发)。
 */
@Mapper
public interface GardenToolMapper extends BaseMapper<GardenTool> {

    /** 升一级:返回 1 = 首次建行(0→1 级),2 = 已有行累加(级数 +1) */
    int upsertLevelUp(@Param("familyId") Long familyId, @Param("toolCode") String toolCode);
}
