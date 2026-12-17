package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.HomesteadContent;

/**
 * 装备卖出折价(唯一口径):底价只看阶层(1–9,{@link HomesteadTier#of(int)}),
 * 再乘品质倍率与该件装备的强化系数，旧装备保值与属性折算使用相同锚点。
 * <p>
 * 卖出是铜板出口,分解才是材料出口;两者不重叠,卖价不读分解材料。
 * 同一件装备在任何端算出的价格必须一致,前端只展示 {@code /state} 下发的 {@code sellPrice}。
 */
public final class HomesteadGearValue {

    /**
     * 各阶层参考底价(铜板),取制造中位成本的 0.6 倍(scripts/homestead-rebalance.mjs [5])。
     * 卖价随卖价阶梯陡增,平价卖出不能当金币生产器。
     */
    private static final long[] BASE_COINS = {158, 382, 1093, 10_768, 79_524, 210_562, 930_190, 4_209_869, 13_016_630};

    private HomesteadGearValue() {
    }

    /** 阶层底价(1 起;越界按最近一档) */
    public static long baseCoins(int tier) {
        int index = Math.max(1, Math.min(tier, BASE_COINS.length)) - 1;
        return BASE_COINS[index];
    }

    /** 卖出价 = 阶层底价 × 品质倍率 × 强化系数(整数向下取整,至少 1) */
    public static long sellValue(HomesteadContent content, int tier, String quality, int enhance) {
        return sellValue(content, tier, quality, null, enhance, 0);
    }

    /** 卖货加成保留在蓝本和迁移时已有的强化价值上；新投入的强化增值只回收一次。 */
    public static long sellValue(HomesteadContent content, int tier, String quality, String family, int level,
                                 int legacyEnhance, HomesteadBonus.Bonus merchant) {
        return quote(content, tier, quality, family, level, legacyEnhance, merchant, 0).coins();
    }

    public static HomesteadBonus.SaleQuote quote(HomesteadContent content, int tier, String quality, String family,
                                                  int level, int legacyEnhance, HomesteadBonus.Bonus merchant, long carryBp) {
        long fullValue = sellValue(content, tier, quality, family, level, legacyEnhance);
        int retainedLevel = Math.min(level, legacyEnhance);
        long retainedValue = sellValue(content, tier, quality, family, retainedLevel, legacyEnhance);
        var sale = HomesteadBonus.saleQuote(retainedValue, merchant.sellBonusBp(), carryBp);
        return new HomesteadBonus.SaleQuote(sale.coins() + fullValue - retainedValue, sale.carryBp());
    }

    public static long sellValue(HomesteadContent content, int tier, String quality, String family, int enhance, int legacyEnhance) {
        long base = baseCoins(tier);
        long qualityBp = HomesteadBonus.qualityBp(content, quality);
        int bp = content == null ? HomesteadConst.BP_BASE : content.enhance().multiplierBp(family, enhance, legacyEnhance);
        return Math.max(1L, base * qualityBp * bp / (HomesteadConst.BP_BASE * (long) HomesteadConst.BP_BASE));
    }
}
