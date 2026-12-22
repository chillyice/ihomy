package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活任务行(game_homestead_quest_state):一人在 0–49 里按需占行。
 * 内容按 (用户, 生成轮次 spawn_epoch, 行号, 刷新次数) 现算,接取时才把任务字段快照进来,
 * 所以升级换档不会把手上接的任务算丢;progress 只由已发生的动作累计。
 */
@Data
@TableName("game_homestead_quest_state")
public class HomesteadQuestState {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 行号(0–49,重删后复用最小空位) */
    private Integer slot;
    /** IDLE 空闲 / QUEUED 排队 / ACTIVE 进行中 */
    private String state;
    /** 接取时的板面轮次(保留列,新模型不再按轮次过期) */
    private Long boardEpoch;
    /** 生成该任务的 8 小时轮次(未接取时按此现算内容) */
    private Long spawnEpoch;
    /** 刷新次数(并入确定性种子;成本 = 基础价 × 2^nonce) */
    private Integer nonce;
    private String questCode;
    private String type;
    private String rarity;
    /** 归属编码:讨伐单存地图码,其它存生活技能码 */
    private String targetCode;
    private String actionCode;
    private String itemCode;
    /** 目标值(次数/件数/累计伤害) */
    private Integer target;
    /** 讨伐场数(仅 HUNT) */
    private Integer hits;
    private Integer minutes;
    private Long coins;
    private Integer tokens;
    private Integer progress;
    /** 旧屏蔽牌标记(保留兼容,筛选改存 quest_meta.block_slots) */
    private Integer blocked;
    /** 旧屏蔽归属编码(保留兼容) */
    private String blockedCode;
    private LocalDateTime cooldownUntil;
    private LocalDateTime acceptedAt;
    private LocalDateTime updatedAt;
}
