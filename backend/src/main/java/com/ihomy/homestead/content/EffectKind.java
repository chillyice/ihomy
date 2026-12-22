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
    /** 数量:额外产出件数,只对采集技能有意义 */
    public static final String YIELD = "YIELD";
    public static final String RARE = "RARE";
    /**
     * 精华获取概率:技能精华(ESSENCE_&lt;技能&gt;)的掉落乘数,与 RARE 同公式
     * (ppm × (10000+bp)/10000,封顶 +50%);只放大概率,不加单次数量。
     */
    public static final String ESSENCE = "ESSENCE";
    /** 效率:每次执行额外获得的份数(10000=必定额外 1 份,10400=必定额外 1 份且 4% 再额外 1 份) */
    public static final String EFFICIENCY = "EFFICIENCY";
    /** 节约:材料少耗(1000=只消耗 90%) */
    public static final String SAVE = "SAVE";
    public static final String OFFLINE_CAP = "OFFLINE_CAP";
    public static final String SELL_BONUS = "SELL_BONUS";
    /** 战斗评分加成(只作用于战斗动作,计划 §6.3) */
    public static final String POWER = "POWER";
    /** 战斗内按上限百分比回血(只作用于战斗动作,计划 §7.5) */
    public static final String HEAL = "HEAL";
    /** 当前任务的工作速度 / 工作经验,只在动作属于进行中的任务时生效(计划 §11.5.2) */
    public static final String TASK_WORK_SPEED = "TASK_WORK_SPEED";
    public static final String TASK_WORK_XP = "TASK_WORK_XP";
    /** 战斗任务伤害(只对讨伐任务生效) */
    public static final String TASK_DAMAGE = "TASK_DAMAGE";
    /** 磨损守卫:保养件修具后给对应技能一段磨损减速(5000=磨损 −50%,第四轮 §8 A) */
    public static final String WEAR_GUARD = "WEAR_GUARD";
    /**
     * 稀有必出:引子生效期间该技能的稀有掉率按 100% 算(第四轮 §8 F)。
     * 不走 RARE —— 八维的 RARE 是概率乘数(封顶 +50%),保证语义单独一类,便于前端文案区分。
     */
    public static final String RARE_GUARANTEE = "RARE_GUARANTEE";

    /** 采集结束额外获得一份初加工品的概率 */
    public static final String GATHER_PROCESS = "GATHER_PROCESS";
    /** 战斗随身补充法力，数值按点数结算 */
    public static final String RESTORE_MP = "RESTORE_MP";
    /** 战斗中每秒恢复生命，按上限结算 */
    public static final String REGEN_HP = "REGEN_HP";
    /** 战斗中每秒恢复法力，按上限结算 */
    public static final String REGEN_MP = "REGEN_MP";

    /** 普通加工与精炼工作 */
    public static final String TARGET_WORKSHOP = "WORKSHOP";
    public static final String TARGET_GATHER = "GATHER";
    public static final String TARGET_PROCESS = "PROCESS";
    public static final String TARGET_COMBAT = "COMBAT";
    public static final String TARGET_REFINE = "REFINE";
    /** 高阶服务类目(换物/换钱/强化/拆解):服务场所的 SPEED/XP 按这个类别给 */
    public static final String TARGET_SERVICE = "SERVICE";
    public static final String TARGET_ALL = "ALL";
}
