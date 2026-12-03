package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenWorld;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Map;

/**
 * 花园世界注册表 Mapper:每日信封的幂等领取走条件 UPDATE(0 行 = 当天已拆)。
 */
@Mapper
public interface GardenWorldMapper extends BaseMapper<GardenWorld> {

    /** 条件推进拆信日期:仅当 last_mail_date 为空或早于 date 时生效,返回影响行数 */
    int claimMailDay(@Param("familyId") Long familyId, @Param("date") LocalDate date);

    /**
     * 建世界行(并发安全):撞主键时 no-op 更新,直接取排他锁。
     * 不能用「INSERT + catch DuplicateKey + FOR UPDATE」——失败插入持的 S 锁会与升级请求成环。
     */
    int insertOrTouch(@Param("w") GardenWorld world);

    /**
     * 引导齐备计数(读路径不写的判据):成员/钱包/共享地块/个人地块各多少。
     * 一次走完四个索引前缀,不加任何写锁;计数够就不进引导写路径。
     */
    Map<String, Object> bootstrapState(@Param("familyId") Long familyId);

    /** 家庭经济动作的行锁(推阶/技能分配/重置串行化,详细设计 §2.2/§6.3):事务内 FOR UPDATE */
    @Select("SELECT * FROM games.garden_world WHERE id = #{familyId} FOR UPDATE")
    GardenWorld lockById(@Param("familyId") Long familyId);

    /**
     * 预警「今天已提醒过」的打卡(条件 UPDATE,0 行 = 今天已打过卡,本次不重复推送)。
     * settings.warned_date 每次覆盖、不累积;这是读路径上唯一一次写(玩法稿 §8.4「一天一条」)。
     */
    int claimWarnedDay(@Param("familyId") Long familyId, @Param("date") LocalDate date);

    /**
     * 覆盖写天气历史(settings.weather_history = JSON 数组字面量)。
     * 每日 23:55 由 GardenWeatherHistory 落当天一行(只记当天、不回溯);
     * 传入的是完整数组(由调用方裁剪到最近 14 天),不是增量。
     */
    int saveWeatherHistory(@Param("familyId") Long familyId, @Param("json") String json);
}
