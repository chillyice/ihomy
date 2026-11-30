package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/** Inventory access, including all loot from a completed challenge. */
@Mapper
public interface HomesteadItemMapper extends BaseMapper<HomesteadItem> {
    int addDungeonLoot(@Param("userId") Long userId, @Param("gains") Map<String, Long> gains, @Param("maxQty") long maxQty);
}
