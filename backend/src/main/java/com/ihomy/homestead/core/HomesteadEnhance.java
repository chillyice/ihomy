package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EnhanceDef;

/**
 * 强化掷点与磨损(计划 §9.3–§9.6,纯函数):概率强化不进 {@link HomesteadEngine#settle},
 * 每次尝试由 Service 拿「用户名 + 实例 + 序号」算一手,所以离线结算永远不会偷偷失败。
 * <p>
 * 掷点公式 {@code mix64(userId ^ hash(ownerType, ownerId) ^ attemptSeq ^ GOLDEN)}:
 * 同一件的强化/洗练/重铸共用同一个 {@code attemptSeq},给定序号即可复算「这一手为什么失败」。
 * 失败三态由护符决定:SUCCESS 升 1 级、BACK_ONE 带护符失败只掉 1 级、RESET 无护符归零。
 */
public final class HomesteadEnhance {

    private HomesteadEnhance() {
    }

    public static final String SUCCESS = "SUCCESS";
    public static final String BACK_ONE = "BACK_ONE";
    public static final String RESET = "RESET";

    /** 阶位/场地/整备等级/效率修正后的成功率上限(+20 过程收紧到 75%) */
    public static final int MAX_SUCCESS_BP = 7_500;
    /** 每高一阶 +1% 成功率 */
    public static final int TIER_BP = 100;
    /** 每级本门场地 +0.5% 成功率 */
    public static final int BUILDING_BP = 50;
    public static final int PROTECTION_BASE_BP = 5_000;
    public static final int PROTECTION_STEP_BP = 1_500;
    public static final int PROTECTION_MIN_BP = 500;
    public static final int PROTECTION_MAX_BP = 9_000;

    private static final long GOLDEN = 0x9E3779B97F4A7C15L;

    /**
     * 本手成功率(基点):{@code success_bp + 100 × (阶位 − 1) + 50 × 本门场地等级},封顶 75%。
     * 表里 100% 的那一级(0→1)保持必成,不被封顶压下来。
     *
     * @param level         当前强化等级(0 起,取 enhance.json 对应行)
     * @param tier          工具阶数(1–9)或装备品质档(1–5),0 按 1 处理
     * @param buildingLevel 本门场地等级(0–10)
     */
    public static int successBp(EnhanceDef def, int level, int tier, int buildingLevel) {
        if (def == null) {
            return 0;
        }
        EnhanceDef.Level row = def.level(level);
        if (row == null) {
            return 0;
        }
        if (row.successBp() >= 10_000) {
            return 10_000;
        }
        int bonus = TIER_BP * (Math.max(1, tier) - 1) + BUILDING_BP * Math.max(0, buildingLevel);
        return Math.min(MAX_SUCCESS_BP, row.successBp() + bonus);
    }

    /** 一手掷点(0–9999):同一实例、同一序号结果永远一致 */
    public static int draw(long userId, String ownerType, String ownerId, long attemptSeq) {
        long hash = (String.valueOf(ownerType) + ":" + String.valueOf(ownerId)).hashCode();
        long raw = mix64(userId ^ hash ^ attemptSeq * GOLDEN);
        return (int) ((raw >>> 1) % 10_000L);
    }

    /** 本手是否成功 */
    public static boolean succeeds(long userId, String ownerType, String ownerId, long attemptSeq,
                                   int successBp) {
        return draw(userId, ownerType, ownerId, attemptSeq) < Math.max(0, successBp);
    }

    public static int protectionBp(int materialTier, int gearTier, long quantity) {
        if (quantity == 0) {
            return 0;
        }
        return Math.clamp(PROTECTION_BASE_BP + PROTECTION_STEP_BP * (materialTier - gearTier + quantity - 1),
                PROTECTION_MIN_BP, PROTECTION_MAX_BP);
    }

    public static boolean materialProtects(long userId, String ownerType, String ownerId, long attemptSeq, int rate) {
        return draw(userId, "PROTECTION:" + ownerType, ownerId, attemptSeq) < rate;
    }

    /**
     * 失败后落到哪一档:带护符只掉 1 级({@link #BACK_ONE}),否则归零({@link #RESET})。
     * 成功一律 {@link #SUCCESS};这里只做状态判定,等级由调用方按状态改写。
     */
    public static String outcome(boolean success, boolean charm, int before) {
        if (success) {
            return SUCCESS;
        }
        return charm && before > 0 ? BACK_ONE : RESET;
    }

    /** 一手之后的新等级:成功 +1、带护符失败 −1(不低于 0)、无护符归零 */
    public static int levelAfter(String outcome, int before, int maxLevel) {
        return switch (outcome) {
            case SUCCESS -> Math.min(maxLevel, before + 1);
            case BACK_ONE -> Math.max(0, before - 1);
            default -> 0;
        };
    }

    public static boolean charmActive(boolean enabled, int before, int threshold) {
        return enabled && before >= threshold;
    }

    /** 修复只补磨损。强化失手掉的级数不能转成磨损债。 */
    public static int repairTargetAfterAttempt(int wornLevel, int before, int after) {
        if (wornLevel <= before) return 0;
        int target = wornLevel - Math.max(0, before - after);
        return target > after ? target : 0;
    }

    /** 按全院动作序号折算防磨，在线逐件对账和离线整批结算累计相同。 */
    public static int guardedWear(long previousActions, long completions, int guardBp) {
        long count = Math.clamp(completions, 0L, Integer.MAX_VALUE);
        long phase = Math.floorMod(previousActions, 10_000L);
        int retained = 10_000 - Math.clamp(guardBp, 0, 10_000);
        return (int) (((phase + count) * retained) / 10_000 - phase * retained / 10_000);
    }

    /**
     * 磨损推进:每完成 1 次相关动作 +1,攒到阈值就掉 1 级强化、欠账记掉级前的等级、计数清零。
     * 已掉到 +0 不再累计;一次结算完成很多次时可能连掉多级(循环到阈值以下)。
     */
    public static WearStep wearAfter(int wear, int enhance, int wornLevel, int add, int threshold) {
        if (enhance <= 0 || add <= 0 || threshold <= 0) {
            return new WearStep(Math.max(0, wear), Math.max(0, enhance), Math.max(0, wornLevel), 0);
        }
        int nextWear = Math.max(0, wear) + add;
        int nextEnhance = enhance;
        int nextWorn = Math.max(0, wornLevel);
        int decays = 0;
        while (nextWear >= threshold && nextEnhance > 0) {
            nextWorn = Math.max(nextWorn, nextEnhance);
            nextEnhance = levelAfter(BACK_ONE, nextEnhance, nextEnhance);
            nextWear -= threshold;
            decays++;
        }
        if (nextEnhance <= 0) {
            nextWear = 0;
        }
        return new WearStep(nextWear, nextEnhance, nextWorn, decays);
    }

    /** 磨损推进结果(wear/强化/欠账 三列 + 本次掉了几级) */
    public record WearStep(int wear, int enhance, int wornLevel, int decays) {
    }

    /** splitmix64 收尾:与引擎/掉落同一套,跨 JVM 一致 */
    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
