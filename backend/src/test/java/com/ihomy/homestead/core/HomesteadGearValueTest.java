package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 装备卖出折价:阶层底价 × 品质倍率 × 强化系数((10+3n)/10),越界取最近一档。
 */
class HomesteadGearValueTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void basePriceRisesWithTierAndClampsAtBothEnds() {
        assertEquals(30L, HomesteadGearValue.baseCoins(1));
        assertEquals(55_000L, HomesteadGearValue.baseCoins(9));
        assertEquals(30L, HomesteadGearValue.baseCoins(0), "低于一阶按一阶");
        assertEquals(55_000L, HomesteadGearValue.baseCoins(12), "超出九阶按九阶");
        for (int tier = 2; tier <= 9; tier++) {
            assertTrue(HomesteadGearValue.baseCoins(tier) > HomesteadGearValue.baseCoins(tier - 1), "阶层越高底价越高");
        }
    }

    @Test
    void qualityAndEnhanceScaleTheTierBase() {
        assertEquals(55_000L, HomesteadGearValue.sellValue(CONTENT, 9, "COMMON", 0));
        // 传说 = 1.7×(与效果同一张品质表)
        assertEquals(93_500L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 0));
        // +10 = (10+3×10)/10 = 4 倍
        assertEquals(374_000L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 10));
        // 强化越界按内容表上限;未知品质按普通
        assertEquals(374_000L, HomesteadGearValue.sellValue(CONTENT, 9, "LEGENDARY", 99));
        assertEquals(55_000L, HomesteadGearValue.sellValue(CONTENT, 9, "NOPE", 0));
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
}
