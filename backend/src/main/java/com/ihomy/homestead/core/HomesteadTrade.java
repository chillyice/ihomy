package com.ihomy.homestead.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 高阶交易：掷点按玩家、技能和持久化的件数序号确定。 */
public final class HomesteadTrade {
    public static final String CONVERT = "CONVERT";
    public static final String TRADE = "TRADE";
    public static final String ENHANCE = "ENHANCE";
    public static final int MAX_QUANTITY = 9_999;

    private HomesteadTrade() {
    }

    public static int swapRate(int level, int tier) {
        return Math.clamp(5500 + levelBonus(level, 35) - 700 * tierGap(level, tier), 1000, 9000);
    }

    public static int bargainRate(int level, int tier) {
        return Math.clamp(6000 + levelBonus(level, 30) - 900 * tierGap(level, tier), 1000, 9000);
    }

    private static int tierGap(int level, int tier) {
        return Math.max(0, tier - HomesteadTier.of(level));
    }

    public static int levelBonus(int level, int perLevel) {
        return (Math.clamp(level, 1, 100) - 1) * perLevel;
    }

    public static long swapFee(int tier) {
        return (long) tier * tier * 20;
    }

    public static Swap swap(long userId, long previousSeq, int level, int tier, int quantity, List<String> pool) {
        return swap(userId, previousSeq, level, tier, quantity, pool, 0);
    }

    public static Swap swap(long userId, long previousSeq, int level, int tier, int quantity, List<String> pool, int bonusBp) {
        int rate = swapRate(level, tier);
        int bonus = levelBonus(level, 20) + bonusBp;
        Map<String, Long> gained = new LinkedHashMap<>();
        int successes = 0;
        for (int i = 1; i <= quantity; i++) {
            long seed = HomesteadLoot.base(userId, CONVERT, previousSeq + i);
            if (draw(seed, 0) >= rate) {
                continue;
            }
            successes++;
            int pick = (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed ^ 1), pool.size());
            String item = pool.get(pick);
            gained.merge(item, draw(seed, 2) < bonus ? 2L : 1L, Long::sum);
        }
        int failed = quantity - successes;
        return new Swap(tier, pool.size(), rate, successes, failed, Map.copyOf(gained), failed / 2, quantity * swapFee(tier));
    }

    public static Sale bargain(long userId, long previousSeq, int level, int tier, int quantity, long unitPrice) {
        return bargain(userId, previousSeq, level, tier, quantity, unitPrice, 0);
    }

    public static Sale bargain(long userId, long previousSeq, int level, int tier, int quantity, long unitPrice, int premiumBp) {
        int rate = bargainRate(level, tier);
        int hits = 0;
        for (int i = 1; i <= quantity; i++) {
            if (draw(HomesteadLoot.base(userId, TRADE, previousSeq + i), 0) < rate) {
                hits++;
            }
        }
        int misses = quantity - hits;
        long coins = hits * (unitPrice * (15_000 + premiumBp) / 10_000) + misses * (unitPrice * 70 / 100);
        return new Sale(rate, hits, misses, coins);
    }

    private static int draw(long seed, int salt) {
        return (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed ^ salt), 10_000);
    }

    public record Swap(int tier, int poolSize, int rateBp, int successes, int failed,
                       Map<String, Long> gained, long returned, long coins) {
    }

    public record Sale(int rateBp, int hits, int misses, long coins) {
    }
}
