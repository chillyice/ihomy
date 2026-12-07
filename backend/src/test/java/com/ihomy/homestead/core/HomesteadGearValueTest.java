package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 装备卖出折价、旧装备保值与换装后的强化回收上限。
 */
class HomesteadGearValueTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void basePriceRisesWithTierAndClampsAtBothEnds() {
        assertEquals(158L, HomesteadGearValue.baseCoins(1));
        assertEquals(13_016_630L, HomesteadGearValue.baseCoins(9));
        assertEquals(158L, HomesteadGearValue.baseCoins(0), "低于一阶按一阶");
        assertEquals(13_016_630L, HomesteadGearValue.baseCoins(12), "超出九阶按九阶");
        for (int tier = 2; tier <= 9; tier++) {
            assertTrue(HomesteadGearValue.baseCoins(tier) > HomesteadGearValue.baseCoins(tier - 1), "阶层越高底价越高");
        }
    }

    @Test
    void qualityAndEnhanceScaleTheTierBase() {
        assertEquals(13_016_630L, HomesteadGearValue.sellValue(CONTENT, 9, "COMMON", 0));
        // 传说 = 1.7×(与效果同一张品质表)
        assertEquals(22_128_271L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 0));
        assertEquals(41_379_866L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 10));
        assertEquals(88_513_084L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 20));
        // 强化越界按内容表上限;未知品质按普通
        assertEquals(88_513_084L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 99));
        assertEquals(13_016_630L, HomesteadGearValue.sellValue(CONTENT, 9, "NOPE", 0));
    }

    @Test
    void everyBlueprintSellsForAtLeastOneCoin() {
        for (EquipmentDef def : CONTENT.equipment()) {
            int tier = HomesteadTier.of(def.requireLevel());
            assertTrue(HomesteadGearValue.sellValue(CONTENT, tier, "COMMON", 0) >= 1, def.code());
            assertTrue(HomesteadGearValue.sellValue(CONTENT, tier, "LEGENDARY", 10) > HomesteadGearValue.baseCoins(tier),
                    def.code() + " 品质与强化必须抬价");
        }
    }

    @Test
    void swappingMerchantGearCannotMultiplyTheGuaranteedEnhancementGain() {
        var merchant = new HomesteadBonus.Bonus(0, 0, 0, 0, 0, 20_000, 0);
        for (int anchor : new int[]{0, 5, 10}) {
            long original = HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", anchor, anchor);
            assertEquals(merchant.sellCoins(original),
                    HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", anchor, anchor, merchant));
            for (int before = anchor; before < 20; before++) {
                long baseGain = HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", before + 1, anchor)
                        - HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", before, anchor);
                long resaleGain = HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", before + 1, anchor, merchant)
                        - HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", "RING", before, anchor, merchant);
                assertEquals(baseGain, resaleGain);
                assertTrue(CONTENT.enhance().level(before).withMinCoins(baseGain).coins() >= resaleGain);
            }
        }
    }
}
