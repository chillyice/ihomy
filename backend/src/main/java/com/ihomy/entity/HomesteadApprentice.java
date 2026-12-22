package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活学徒(game_homestead_apprentice):一门技能最多雇一名,
 * 按技能与配置动作/流水线离线结算,每日工作时长受连续工作时长升级限制。
 */
@Data
@TableName("game_homestead_apprentice")
public class HomesteadApprentice {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 技能编码 */
    private String skillCode;
    /** 雇佣时的技能等级(展示用) */
    private Integer level;
    /** 学徒资质档位 1-5,决定聘金与初始免费升级 */
    private Integer tier;
    /** 六项升级等级 JSON */
    private String upgrades;
    /** 当前工作时长所属本地日期 yyyy-MM-dd */
    private String workDay;
    /** 当日已工作时长(毫秒) */
    private Long workUsedMs;
    /** 当日工作时长耗尽后的冷却结束时刻 */
    private LocalDateTime cooldownUntil;
    /** 当前流水线 id */
    private Long pipelineId;
    private LocalDateTime hiredAt;
    /** 上次结算时刻 */
    private LocalDateTime lastSettleAt;
    /** 待领取产出(JSON 含 action/items/config/carryMs/seq 等) */
    private String pending;
}
