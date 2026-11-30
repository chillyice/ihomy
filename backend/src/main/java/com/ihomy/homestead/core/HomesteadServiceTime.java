package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 服务类产出工作(换物/换钱/强化/分解/兑换)的单件耗时。
 * 口径与挂机动作一致:直接复用 {@link HomesteadEngine#msPerItem} 的等级 + 熟练 + 副手加成公式,
 * 只把「动作基准毫秒」换成按阶位的服务基准表;无技能参与的兑换按固定秒数。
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
    /** 副本整轮(时长由 HomesteadDungeon.travelMs 决定,不走本表) */
    public static final String DUNGEON = "DUNGEON";

    /** 有技能参与的服务:单件基准秒数,下标 = 阶位 - 1 */
    private static final Map<String, List<Integer>> SECONDS = Map.of(
            CONVERT, List.of(5, 6, 8, 10, 12, 15, 18, 22, 26),
            TRADE, List.of(8, 10, 12, 15, 18, 22, 26, 30, 35),
            ENHANCE, List.of(20, 22, 25, 28, 32, 36, 40, 45, 50),
            SALVAGE, List.of(12, 14, 17, 20, 24, 28, 32, 36, 40));

    /** 无技能服务的固定单件秒数 */
    public static final int REDEEM_SECONDS = 10;
    public static final int EXCHANGE_SECONDS = 30;

    private HomesteadServiceTime() {
    }

    public static boolean supports(String kind) {
        return SECONDS.containsKey(kind);
    }

    /** 阶位钳到 1–9(内容表只有九档) */
    public static int tier(int tier) {
        return Math.clamp(tier, 1, 9);
    }

    /** 该阶位的门槛等级(熟练加成只算超出部分) */
    public static int tierLevel(int tier) {
        return HomesteadTier.LEVELS.get(tier(tier) - 1);
    }

    /** 单件基准毫秒(未套等级/加成) */
    public static long baseMs(String kind, int tier) {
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
