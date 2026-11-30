package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomesteadTradeTest {
    @Test
    void derivesSameTierPoolsAndKeepsCraftedMaterialsApart() {
        HomesteadContent content = new HomesteadContent();
        List<String> pool = content.swapPool("PINE_TWIG");
        assertEquals(1, content.tierOfItem("PINE_TWIG"));
        assertTrue(pool.contains("WILD_BERRY"));
        assertFalse(pool.contains("PINE_TWIG"));
        assertFalse(pool.contains("WOOD_PLANK"));
        assertTrue(pool.stream().allMatch(item -> content.tierOfItem(item) == 1));
        assertTrue(content.swapPool("PINE_RESIN").isEmpty());
    }

    @Test
    void appliesTierGapAndCapsBenefitAtLevel100() {
        assertEquals(5500, HomesteadTrade.swapRate(1, 1));
        assertEquals(1000, HomesteadTrade.swapRate(1, 9));
        assertEquals(HomesteadTrade.swapRate(100, 9), HomesteadTrade.swapRate(150, 9));
        assertEquals(6000, HomesteadTrade.bargainRate(1, 1));
        assertEquals(1000, HomesteadTrade.bargainRate(1, 9));
        assertEquals(9, HomesteadTier.of(140));
        assertEquals(8, HomesteadTier.of(99));
    }

    @Test
    void materialProtectionUsesTierAndQuantityWithoutChangingEnhancementRoll() {
        assertEquals(0, HomesteadEnhance.protectionBp(9, 1, 0));
        assertEquals(5000, HomesteadEnhance.protectionBp(5, 5, 1));
        assertEquals(500, HomesteadEnhance.protectionBp(2, 5, 1));
        assertEquals(9000, HomesteadEnhance.protectionBp(7, 5, 3));
        assertFalse(HomesteadEnhance.materialProtects(42, "TOOL", "T_WOOD", 5, 0));
        assertEquals(HomesteadEnhance.BACK_ONE, HomesteadEnhance.outcome(false, true, 3));
        assertEquals(2, HomesteadEnhance.levelAfter(HomesteadEnhance.BACK_ONE, 3, 10));
    }

    @Test
    void usesStableRollsAndReturnsHalfOfTheFailedSwaps() {
        List<String> pool = List.of("WILD_BERRY", "PEBBLE");
        var swap = HomesteadTrade.swap(42, 100, 1, 1, 100, pool);
        assertEquals(swap, HomesteadTrade.swap(42, 100, 1, 1, 100, pool));
        assertEquals(100, swap.successes() + swap.failed());
        assertTrue(swap.successes() > 0 && swap.failed() > 0);
        assertEquals(swap.failed() / 2, swap.returned());
        assertEquals(swap.successes(), swap.gained().values().stream().mapToLong(Long::longValue).sum());
        assertTrue(pool.containsAll(swap.gained().keySet()));
        assertEquals(2000, swap.coins());
    }

    @Test
    void bargainBatchAndSplitUseTheSameSequenceAndPrices() {
        var together = HomesteadTrade.bargain(31, 200, 1, 1, 75, 13);
        var first = HomesteadTrade.bargain(31, 200, 1, 1, 30, 13);
        var second = HomesteadTrade.bargain(31, 230, 1, 1, 45, 13);
        assertEquals(75, together.hits() + together.misses());
        assertEquals(first.hits() + second.hits(), together.hits());
        assertEquals(first.coins() + second.coins(), together.coins());
        assertEquals(19L * together.hits() + 9L * together.misses(), together.coins());
    }
}
