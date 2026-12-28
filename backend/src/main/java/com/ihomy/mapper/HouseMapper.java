package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.House;

public interface HouseMapper extends BaseMapper<House> {
    int advancePlan(@org.apache.ibatis.annotations.Param("id") Long id);
}