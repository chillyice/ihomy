package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenBuff;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 短效增益 Mapper:只查「还没到期」的行;过期行读时过滤,物理清理走 {@link #deleteExpired}。
 */
@Mapper
public interface GardenBuffMapper extends BaseMapper<GardenBuff> {

    /** 生效中的增益(expire_at 晚于 now),按到期时间升序(先到期先失效) */
    List<GardenBuff> selectActive(@Param("familyId") Long familyId, @Param("now") LocalDateTime now);

    /** 清掉已到期的行(可随任意写动作顺带调用;读路径不依赖它) */
    int deleteExpired(@Param("familyId") Long familyId, @Param("now") LocalDateTime now);
}
