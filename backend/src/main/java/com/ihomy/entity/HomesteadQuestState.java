package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活任务格状态(game_homestead_quest_state):一人六行(格位 0–5)。
 * 板面内容按 (用户, 轮次, 格位, 刷新次数) 现算,接取时才把任务字段快照进来,
 * 所以升级换档不会把手上接的任务算丢;progress 只由已发生的动作累计。
 */
@Data
@TableName("game_homestead_quest_state")
public class HomesteadQuestState {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 格位(0–5,顺序即界面顺序) */
    private Integer slot;
    /** IDLE 空闲 / QUEUED 排队 / ACTIVE 进行中 / COOLDOWN 冷却 */
    private String state;
    /** 接取时的板面轮次(过轮即过期) */
    private Long boardEpoch;
    /** 刷新次数(并入确定性种子) */
    private Integer nonce;
    private String questCode;
    private String type;
    private String rarity;
    private String skill;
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
    /** 此格已用屏蔽牌(不再出杂务) */
    private Integer blocked;
    private LocalDateTime cooldownUntil;
    private LocalDateTime acceptedAt;
    private LocalDateTime updatedAt;
}
