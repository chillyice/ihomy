package com.ihomy.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 文件读取鉴权:按文件 URL 反查内容表,判定游客(无登录态)是否可读。
 * 新增带文件 URL 的内容表时必须补进 FileAccessMapper.xml,否则该表文件对游客一律 403。
 */
@Mapper
public interface FileAccessMapper {

    /** 0 无物品/图纸引用，1 引用但不可读，2 当前上下文可读。 */
    int layoutMedia(@Param("path") String path, @Param("stem") String stem,
                    @Param("familyId") Long familyId, @Param("userId") Long userId);

    int countPublicHits(@Param("path") String path);
}
