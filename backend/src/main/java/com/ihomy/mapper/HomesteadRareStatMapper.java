package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadRareStat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/** Per-item hard-pity counters shared by combat work and dungeon encounters. */
@Mapper
public interface HomesteadRareStatMapper extends BaseMapper<HomesteadRareStat> {
    int saveDungeonCounters(@Param("userId") Long userId, @Param("counters") Map<String, Long> counters);
}
