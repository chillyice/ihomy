package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadRareStat;
import org.apache.ibatis.annotations.Mapper;

/** 生活采集进度、交易余量等跨结算计数。战斗不读写旧保底值。 */
@Mapper
public interface HomesteadRareStatMapper extends BaseMapper<HomesteadRareStat> {
}
