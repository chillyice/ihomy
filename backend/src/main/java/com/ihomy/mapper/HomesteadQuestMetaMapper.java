package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadQuestMeta;
import org.apache.ibatis.annotations.Mapper;

/** 小院慢生活任务元数据映射:一人一行,标准 CRUD。 */
@Mapper
public interface HomesteadQuestMetaMapper extends BaseMapper<HomesteadQuestMeta> {
}
