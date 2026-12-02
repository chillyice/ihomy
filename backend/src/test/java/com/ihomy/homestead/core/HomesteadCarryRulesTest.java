package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 随身行囊纯规则(计划 §11.6):袋子归属、格数与增幅换算、提交换位合并。
 */
class HomesteadCarryRulesTest {

    @Test
    void bagBelongsToCategoryAndSlot() {
        assertEquals("FOOD", HomesteadCarryRules.bagOfCategory("FOOD"));
        assertEquals("DRINK", HomesteadCarryRules.bagOfCategory("DRINK"));
        assertNull(HomesteadCarryRules.bagOfCategory("MATERIAL"), "原料不能随身带");
        assertNull(HomesteadCarryRules.bagOfCategory(null));

        assertEquals("FOOD", HomesteadCarryRules.bagOfSlot("BOX"));
        assertEquals("DRINK", HomesteadCarryRules.bagOfSlot("skin"), "格位码大小写不敏感");
        assertNull(HomesteadCarryRules.bagOfSlot("HEAD"));
        assertEquals("BOX", HomesteadCarryRules.slotOfBag("FOOD"));
        assertEquals("SKIN", HomesteadCarryRules.slotOfBag("drink"));
        assertNull(HomesteadCarryRules.slotOfBag("RARE"));
    }

    @ParameterizedTest
    @CsvSource({"-3,0,0,0", "0,0,0,0", "1,1,1,0", "2,3,2,0", "3,5,3,0",
            "4,7,3,200", "5,9,3,200", "99,9,3,200"})
    void carryProgressionFollowsInstanceQuality(int quality, int tier, int slots, int bonusBp) {
        assertEquals(tier, HomesteadCarryRules.tier(quality));
        assertEquals(slots, HomesteadCarryRules.cap(quality));
        assertEquals(bonusBp, HomesteadCarryRules.bonusBp(quality));
        assertEquals(tier >= 7, HomesteadCarryRules.canEnhance(quality));
    }

    @ParameterizedTest
    @CsvSource({"0,20,0", "1,20,0", "2,20,0", "3,20,0", "4,-1,200", "4,1,220",
            "4,10,400", "4,20,600", "4,21,600", "5,1,220", "5,20,600"})
    void onlyHighTierPouchesGainEffectFromEnhancement(int quality, int enhance, int expectedBp) {
        assertEquals(expectedBp, HomesteadCarryRules.bonusBp(quality, enhance));
    }

    @Test
    void carryBonusScalesBuffBpByBasisPoints() {
        assertEquals(600, HomesteadCarryRules.scaleBp(600, 0));
        assertEquals(612, HomesteadCarryRules.scaleBp(600, 200));
        assertEquals(648, HomesteadCarryRules.scaleBp(600, 800));
        // 向下取整:333 × 1.02 = 339.66 → 339
        assertEquals(339, HomesteadCarryRules.scaleBp(333, 200));
        assertEquals(0, HomesteadCarryRules.scaleBp(0, 800));
        assertEquals(0, HomesteadCarryRules.scaleBp(-5, 800));
    }

    @Test
    void mergeByCodeKeepsFirstSlotAndSumsQty() {
        Map<String, HomesteadCarryRules.Slot> merged = HomesteadCarryRules.mergeByCode(List.of(
                new HomesteadCarryRules.Slot(1, "RICE_MEAL", 3),
                new HomesteadCarryRules.Slot(2, "TEA", 2),
                new HomesteadCarryRules.Slot(3, "RICE_MEAL", 4),
                new HomesteadCarryRules.Slot(4, " ", 9),
                new HomesteadCarryRules.Slot(5, "TEA", 0)));
        assertEquals(2, merged.size());
        assertEquals(1, merged.get("RICE_MEAL").slot());
        assertEquals(7, merged.get("RICE_MEAL").qty(), "同一种合并到最靠前的格,数量相加");
        assertEquals(2, merged.get("TEA").qty(), "数量 0 的提交忽略");
    }

    @Test
    void sortedOrdersBySlot() {
        List<HomesteadCarryRules.Slot> out = HomesteadCarryRules.sorted(List.of(
                new HomesteadCarryRules.Slot(3, "TEA", 1),
                new HomesteadCarryRules.Slot(1, "RICE_MEAL", 1)));
        assertEquals(1, out.get(0).slot());
        assertEquals(3, out.get(1).slot());
    }
}
