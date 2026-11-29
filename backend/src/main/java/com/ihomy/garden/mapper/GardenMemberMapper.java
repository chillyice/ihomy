package com.ihomy.garden.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.garden.entity.GardenMember;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

/**
 * 花园成员档案 Mapper:绑定关系唯一(sys_user_id 只在这里),建档幂等(架构分册 §30.3)。
 */
@Mapper
public interface GardenMemberMapper extends BaseMapper<GardenMember> {

    /** 成员建档(唯一键去重;并发建档后以重查结果为准) */
    int insertIgnore(@Param("familyId") Long familyId, @Param("playerUid") String playerUid,
                     @Param("sysUserId") Long sysUserId);

    /**
     * 按 sys_user 当前读成员(引导慢路径专用):{@code FOR UPDATE} 读最新已提交版本。
     *
     * <p>不能用普通 selectOne——事务在拿到世界行锁<b>之前</b>就已读过表(快照已定),赢家提交的
     * 成员行落在快照之外,普通读看不见,就会再建一条同 sys_user 的档案(本轮 8 并发首次入场实测:
     * 7 条 500 + 8 条重复成员)。本路径已在世界行 X 锁之后,当前读必然看到串行后的最新状态。
     */
    GardenMember lockBySysUser(@Param("familyId") Long familyId, @Param("sysUserId") Long sysUserId);

    /** 按 player_uid 当前读成员(把未绑定的本地档案认领给 sys_user 时用) */
    GardenMember lockByPlayerUid(@Param("familyId") Long familyId, @Param("playerUid") String playerUid);

    /** 动手即记当日活跃(协作加成判定源,§16.4 要点 2) */
    int touchActive(@Param("familyId") Long familyId, @Param("playerUid") String playerUid,
                    @Param("date") LocalDate date);
}
