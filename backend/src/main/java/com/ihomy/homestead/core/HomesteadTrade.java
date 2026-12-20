package com.ihomy.homestead.core;

import java.util.ArrayList;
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

    public static String sharedServiceSkill(String code) {
        if (CONVERT.equals(code)) return TRADE;
        if ("SALVAGE".equals(code)) return ENHANCE;
        return code;
    }

    /** 每批确定性换入两件。同价交三件，价差按基础价值向上取整。 */
    public static DirectedOffer directedOffer(String targetItemCode, long sourcePrice, long targetPrice, int tier) {
        long sourceQty = Math.max(3L, Math.ceilDiv(3L * targetPrice, sourcePrice));
        return new DirectedOffer(targetItemCode, sourceQty, 2, swapFee(tier));
    }

    public record DirectedOffer(String targetItemCode, long sourceQty, int targetQty, long coins, boolean legacy) {
        public DirectedOffer(String targetItemCode, long sourceQty, int targetQty, long coins) {
            this(targetItemCode, sourceQty, targetQty, coins, false);
        }
    }

    public static Swap swap(long userId, long previousSeq, int level, int tier, int quantity, List<String> pool) {
        return swap(userId, previousSeq, level, tier, quantity, pool, 0);
    }

    public static Swap swap(long userId, long previousSeq, int level, int tier, int quantity, List<String> pool, int bonusBp) {
        int rate = swapRate(level, tier);
        List<SwapRun> runs = swapRuns(userId, previousSeq, level, tier, quantity, pool, bonusBp);
        Map<String, Long> gained = new LinkedHashMap<>();
        int successes = 0;
        for (SwapRun run : runs) {
            if (!run.ok()) {
                continue;
            }
            successes++;
            gained.merge(run.item(), run.qty(), Long::sum);
        }
        int failed = quantity - successes;
        return new Swap(tier, pool.size(), rate, successes, failed, Map.copyOf(gained), swapRefund(0, failed), quantity * swapFee(tier));
    }

    /** 单笔换物每失败两次退一件，上一段未配对的一次失败也算在内。 */
    public static int swapRefund(long previousFailures, int failures) {
        return (int) ((failures + (previousFailures & 1L)) / 2);
    }

    /**
     * 逐件换物的结果(与 {@link #swap} 同一套掷点):成功给换到的物品与件数,失败记 ok=false。
     * 服务任务要「每次都能看到结果」,按单件落档用这一份。
     */
    public static List<SwapRun> swapRuns(long userId, long previousSeq, int level, int tier, int quantity,
                                         List<String> pool, int bonusBp) {
        return swapRuns(userId, previousSeq, level, tier, quantity, pool, bonusBp, 0);
    }

    /**
     * @param bonusBp 换出两件的概率加成(效率口径)
     * @param rateBp  成交率加成(卖价口径:换物挂饰「开口更有底气」)
     */
    public static List<SwapRun> swapRuns(long userId, long previousSeq, int level, int tier, int quantity,
                                         List<String> pool, int bonusBp, int rateBp) {
        int rate = Math.clamp(swapRate(level, tier) + Math.max(0, rateBp), 0, 10_000);
        int bonus = levelBonus(level, 20) + bonusBp;
        List<SwapRun> runs = new ArrayList<>(Math.max(1, quantity));
        for (int i = 1; i <= quantity; i++) {
            long seed = HomesteadLoot.base(userId, CONVERT, previousSeq + i);
            if (draw(seed, 0) >= rate) {
                runs.add(new SwapRun(false, null, 0));
                continue;
            }
            int pick = (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed ^ 1), pool.size());
            runs.add(new SwapRun(true, pool.get(pick), draw(seed, 2) < bonus ? 2L : 1L));
        }
        return runs;
    }

    public static Sale bargain(long userId, long previousSeq, int level, int tier, int quantity, long unitPrice) {
        return bargain(userId, previousSeq, level, tier, quantity, unitPrice, 0);
    }

    public static Sale bargain(long userId, long previousSeq, int level, int tier, int quantity, long unitPrice, int premiumBp) {
        int rate = bargainRate(level, tier);
        List<BargainRun> runs = bargainRuns(userId, previousSeq, level, tier, quantity, unitPrice, premiumBp);
        int hits = 0;
        long coins = 0;
        for (BargainRun run : runs) {
            if (run.hit()) {
                hits++;
            }
            coins += run.coins();
        }
        return new Sale(rate, hits, quantity - hits, coins);
    }

    /** 逐件议价的结果(与 {@link #bargain} 同一套掷点):命中给溢价,没谈拢按七折卖。 */
    public static List<BargainRun> bargainRuns(long userId, long previousSeq, int level, int tier, int quantity,
                                               long unitPrice, int premiumBp) {
        return bargainRuns(userId, previousSeq, level, tier, quantity, unitPrice, premiumBp, 0);
    }

    /**
     * @param premiumBp 谈成时的溢价(卖价口径)
     * @param saveBp    没谈拢时少亏的基点(节约口径:七折往上补,补满即按原价卖)
     */
    public static List<BargainRun> bargainRuns(long userId, long previousSeq, int level, int tier, int quantity,
                                              long unitPrice, int premiumBp, int saveBp) {
        return bargainBatch(userId, previousSeq, level, tier, quantity, unitPrice, premiumBp, saveBp, 0).runs();
    }

    public record BargainBatch(List<BargainRun> runs, long carryBp) {}

    /** 议价与溢价用同一件的两个独立掷点。旧余数随首次谈成结清，分批结算不重掷。 */
    public static BargainBatch bargainBatch(long userId, long previousSeq, int level, int tier, int quantity,
                                             long unitPrice, int premiumBp, int saveBp, long carryBp) {
        int rate = bargainRate(level, tier);
        long hitCoins = unitPrice * 15_000 / 10_000;
        long missBp = Math.min(10_000L, 7_000L + Math.max(0, saveBp));
        long missCoins = unitPrice * missBp / 10_000;
        List<BargainRun> runs = new ArrayList<>(Math.max(1, quantity));
        for (int i = 1; i <= quantity; i++) {
            long seed = HomesteadLoot.base(userId, TRADE, previousSeq + i);
            boolean hit = draw(seed, 0) < rate;
            long coins = missCoins;
            if (hit) {
                var quote = HomesteadBonus.saleQuote(unitPrice, premiumBp, carryBp);
                coins = hitCoins + HomesteadBonus.directCoins(quote, draw(seed, 1)) - unitPrice;
                carryBp = 0;
            }
            runs.add(new BargainRun(hit, coins));
        }
        return new BargainBatch(runs, carryBp);
    }

    private static int draw(long seed, int salt) {
        return (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed ^ salt), 10_000);
    }

    public record Swap(int tier, int poolSize, int rateBp, int successes, int failed,
                       Map<String, Long> gained, long returned, long coins) {
    }

    public record Sale(int rateBp, int hits, int misses, long coins) {
    }

    /** 单件换物:ok=false 表示没换出去(件数按原样扣掉),成功带换到的物品与件数(偶发两件)。 */
    public record SwapRun(boolean ok, String item, long qty) {
    }

    /** 单件议价:命中 = 溢价成交,没命中按七折成交,coins 是这一件的进账。 */
    public record BargainRun(boolean hit, long coins) {
    }
}
