package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.HomesteadApprentice;
import com.ihomy.entity.HomesteadApprenticeMeta;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 小院慢生活学徒映射:学徒行用标准 CRUD,流水线元数据用按 user_id 的定点 SQL。 */
@Mapper
public interface HomesteadApprenticeMapper extends BaseMapper<HomesteadApprentice> {
    HomesteadApprenticeMeta selectMeta(@Param("userId") Long userId);

    int upsertMeta(@Param("meta") HomesteadApprenticeMeta meta);
}
