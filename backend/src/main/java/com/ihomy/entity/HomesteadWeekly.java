package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活技能周常委托(game_homestead_weekly):每门技能每周一单,
 * week_key 按 ISO 周键(周一零点换周),进度在动作/服务结算时累加,领取后 claimed 置 1。
 */
@Data
@TableName("game_homestead_weekly")
public class HomesteadWeekly {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 技能编码(19 门每门一行) */
    private String skillCode;
    /** ISO 周键(如 2026-W49) */
    private String weekKey;
    /** 本周目标次数(quests.json 的 weekly 段) */
    private Integer target;
    /** 本周已完成次数 */
    private Integer progress;
    /** 0 未领取 / 1 已领取 */
    private Integer claimed;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
