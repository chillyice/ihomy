package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadQuestState;
import org.apache.ibatis.annotations.Mapper;

/** 小院慢生活任务格映射:全部标准 CRUD(按 user_id + slot 定位,结算在玩家行锁内进行)。 */
@Mapper
public interface HomesteadQuestStateMapper extends BaseMapper<HomesteadQuestState> {
}
