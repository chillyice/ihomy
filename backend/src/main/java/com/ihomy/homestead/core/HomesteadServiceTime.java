package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 服务类产出工作(换物/换钱/强化/分解/兑换)的单件耗时。
 * 口径与挂机动作一致:单件耗时只吃速度加成(工具/装备/场地/buff 与副手),
 * 等级带来的效率走服务自身的成交/额外产出口径,不再缩短读条;无技能参与的兑换按固定秒数。
 * 单件毫秒在开工时算一次写进任务,过程中升级不影响本趟(下一趟按新等级)。
 */
public final class HomesteadServiceTime {

    public static final String CONVERT = "CONVERT";
    public static final String TRADE = "TRADE";
    public static final String ENHANCE = "ENHANCE";
    public static final String SALVAGE = "SALVAGE";
    /** 换物凭证兑换(无技能,固定秒数) */
    public static final String REDEEM = "REDEEM";
    /** 兑换所(无技能,固定秒数) */
    public static final String EXCHANGE = "EXCHANGE";
    /** 旧版副本整轮任务(现已改为即时结算;仅用于兼容旧存档里在途的一趟) */
    public static final String DUNGEON = "DUNGEON";
    /** 制造类:工具升阶 / 装备打造 / 副手工具升阶,按件读条、逐件入账 */
    public static final String TOOL = "TOOL";
    public static final String GEAR = "GEAR";
    public static final String HAND = "HAND";

    /** 有技能参与的服务:单件基准秒数,下标 = 阶位 - 1 */
    private static final Map<String, List<Integer>> SECONDS = Map.of(
            CONVERT, List.of(5, 6, 8, 10, 12, 15, 18, 22, 26),
            TRADE, List.of(8, 10, 12, 15, 18, 22, 26, 30, 35),
            ENHANCE, List.of(20, 22, 25, 28, 32, 36, 40, 45, 50),
            SALVAGE, List.of(12, 14, 17, 20, 24, 28, 32, 36, 40));

    /** 无技能服务的固定单件秒数 */
    public static final int REDEEM_SECONDS = 10;
    public static final int EXCHANGE_SECONDS = 30;

    private static final long SECOND = 1_000L;

    /**
     * 制造类工作的单件工期(毫秒),键 = 工具目标阶位(1–9)、装备工艺档位(1/3/5/7/9)或副手阶位(1–3)。
     * 经验按基准值折算，实际耗时再按阶延长。
     */
    private static final Map<String, Map<Integer, Long>> CRAFT_MS = Map.of(
            TOOL, Map.of(1, 10 * SECOND, 2, 15 * SECOND, 3, 20 * SECOND, 4, 30 * SECOND, 5, 40 * SECOND,
                    6, 50 * SECOND, 7, 65 * SECOND, 8, 90 * SECOND, 9, 120 * SECOND),
            GEAR, Map.of(1, 10 * SECOND, 3, 20 * SECOND, 5, 40 * SECOND, 7, 75 * SECOND, 9, 120 * SECOND),
            HAND, Map.of(1, 30 * SECOND, 2, 60 * SECOND, 3, 120 * SECOND));

    private HomesteadServiceTime() {
    }

    /** 制造类工作(工具/装备/副手):按件读条,不进九阶服务表 */
    public static boolean craft(String kind) {
        return CRAFT_MS.containsKey(kind);
    }

    /** 制造单件工期(毫秒);未知档位返回 0(调用方按 1 毫秒兜底) */
    public static long craftMs(String kind, int tier) {
        if (!craft(kind)) return 0L;
        long base = rewardMs(kind, tier);
        if (base == 0L) return 0L;
        int band = HAND.equals(kind) ? HomesteadTier.of(HomesteadWorkHand.LEVELS.get(tier - 1)) : tier;
        return HomesteadPace.serviceMs(Math.toIntExact(base / SECOND), band);
    }

    public static boolean supports(String kind) {
        return SECONDS.containsKey(kind);
    }

    /** 阶位钳到 1–9(内容表只有九档) */
    public static int tier(int tier) {
        return Math.clamp(tier, 1, 9);
    }

    /** 该阶位的门槛等级(等级效率在门槛以上再加 1%/级) */
    public static int tierLevel(int tier) {
        return HomesteadTier.LEVELS.get(tier(tier) - 1);
    }

    /** 单件基准毫秒(未套等级/加成) */
    public static long baseMs(String kind, int tier) {
        long reward = rewardMs(kind, tier);
        return supports(kind) ? HomesteadPace.serviceMs(Math.toIntExact(reward / SECOND), tier) : reward;
    }

    /** 服务门原秒数 / 制造类基准工期；服务门经验改用 baseMs 对齐延长后的实际工时。 */
    public static long rewardMs(String kind, int tier) {
        if (craft(kind)) return CRAFT_MS.get(kind).getOrDefault(tier, 0L);
        List<Integer> table = SECONDS.get(kind);
        if (table == null) {
            return switch (kind) {
                case REDEEM -> REDEEM_SECONDS * 1000L;
                case EXCHANGE -> EXCHANGE_SECONDS * 1000L;
                default -> throw new IllegalArgumentException("Unknown service kind " + kind);
            };
        }
        return table.get(tier(tier) - 1) * 1000L;
    }

    /**
     * 单件耗时(毫秒)。
     *
     * @param kind   服务种类(四门服务之一;REDEEM/EXCHANGE 忽略等级直接返回固定秒数)
     * @param tier   阶位(1–9)
     * @param level  对应服务技能等级
     * @param bonusBp 副手服务手等速度加成(基点)
     */
    public static long perMs(String kind, int tier, int level, int bonusBp) {
        if (!supports(kind)) {
            return baseMs(kind, tier);
        }
        return HomesteadEngine.msPerItem(baseMs(kind, tier), Math.max(1, level), bonusBp, tierLevel(tier), false);
    }

    /** 一阶到九阶的单件耗时(前端按阶位预估总时长) */
    public static List<Long> table(String kind, int level, int bonusBp) {
        List<Long> rows = new ArrayList<>(HomesteadTier.LEVELS.size());
        for (int tier = 1; tier <= HomesteadTier.LEVELS.size(); tier++) {
            rows.add(perMs(kind, tier, level, bonusBp));
        }
        return rows;
    }
}
