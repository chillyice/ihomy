package com.ihomy.homestead.content;

/**
 * 加成维度的统一枚举值(内容 JSON 与引擎共用)。
 * 全部用大写英文常量,不出现数字编号。
 */
public final class EffectKind {

    private EffectKind() {
    }

    public static final String SPEED = "SPEED";
    public static final String XP = "XP";
    public static final String YIELD = "YIELD";
    public static final String RARE = "RARE";
    public static final String EFFICIENCY = "EFFICIENCY";
    public static final String OFFLINE_CAP = "OFFLINE_CAP";
    public static final String SELL_BONUS = "SELL_BONUS";
    /** 战斗评分加成(只作用于战斗动作,计划 §6.3) */
    public static final String POWER = "POWER";
    /** 战斗内按上限百分比回血(只作用于战斗动作,计划 §7.5) */
    public static final String HEAL = "HEAL";
    /** 任务进度速率 / 战斗任务伤害(只对任务生效,计划 §11.5.2) */
    public static final String TASK_SPEED = "TASK_SPEED";
    public static final String TASK_DAMAGE = "TASK_DAMAGE";

    public static final String TARGET_GATHER = "GATHER";
    public static final String TARGET_PROCESS = "PROCESS";
    public static final String TARGET_COMBAT = "COMBAT";
    public static final String TARGET_REFINE = "REFINE";
    public static final String TARGET_ALL = "ALL";
}
