package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;

/**
 * 装备卖出折价(唯一口径):底价只看阶层(1–9,{@link HomesteadTier#of(int)}),
 * 再乘品质倍率与强化系数 —— 强化系数与效果同一套 {@code (10 + 3n) / 10}(+10 为 4 倍)。
 * <p>
 * 卖出是铜板出口,分解才是材料出口;两者不重叠,卖价不读分解材料。
 * 同一件装备在任何端算出的价格必须一致,前端只展示 {@code /state} 下发的 {@code sellPrice}。
 */
public final class HomesteadGearValue {

    /** 各阶层参考底价(铜板),相邻阶层约 2.5 倍 */
    private static final long[] BASE_COINS = {30, 80, 200, 500, 1_200, 3_000, 9_000, 22_000, 55_000};

    private HomesteadGearValue() {
    }

    /** 阶层底价(1 起;越界按最近一档) */
    public static long baseCoins(int tier) {
        int index = Math.max(1, Math.min(tier, BASE_COINS.length)) - 1;
        return BASE_COINS[index];
    }

    /** 卖出价 = 阶层底价 × 品质倍率 × 强化系数(整数向下取整,至少 1) */
    public static long sellValue(HomesteadContent content, int tier, String quality, int enhance) {
        long base = baseCoins(tier);
        long qualityBp = HomesteadBonus.qualityBp(content, quality);
        int max = content == null ? HomesteadConst.MAX_GEAR_TIER : content.maxEnhance();
        int level = Math.max(0, Math.min(enhance, max));
        return Math.max(1L, base * qualityBp * (10 + 3L * level) / ((long) HomesteadConst.BP_BASE * 10));
    }
}
