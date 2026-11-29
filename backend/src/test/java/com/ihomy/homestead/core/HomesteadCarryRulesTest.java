package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;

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

    @Test
    void capAndBonusFollowQualityTier() {
        // 没穿行囊:基础 1 格、增幅 +0
        assertEquals(1, HomesteadCarryRules.cap(0));
        assertEquals(0, HomesteadCarryRules.bonusBp(0));
        // COMMON–LEGENDARY:2/3/4/5/6 格,+0/2/4/6/8%
        assertEquals(2, HomesteadCarryRules.cap(1));
        assertEquals(6, HomesteadCarryRules.cap(5));
        assertEquals(200, HomesteadCarryRules.bonusBp(2));
        assertEquals(800, HomesteadCarryRules.bonusBp(5));
        // 越界按两端夹取:负数按「没穿行囊」的 1 格,超表按最高档
        assertEquals(1, HomesteadCarryRules.cap(-3));
        assertEquals(6, HomesteadCarryRules.cap(99));
        assertEquals(800, HomesteadCarryRules.bonusBp(99));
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
