package com.ihomy.homestead.core;

import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomesteadTradeTest {
    @Test
    void directSaleRollsEvenOneCoinAndHonorsLegacyCredit() {
        var quote = HomesteadBonus.saleQuote(1, 150, 0);
        assertEquals(2L, HomesteadBonus.directCoins(quote, 149));
        assertEquals(1L, HomesteadBonus.directCoins(quote, 150));
        assertEquals(2L, HomesteadBonus.directCoins(HomesteadBonus.saleQuote(1, 150, 9850), 9999));
    }

    @Test
    void directedOfferUsesThreeForTwoAndRoundsThePriceDifferenceUp() {
        var equal = HomesteadTrade.directedOffer("TARGET", 10, 10, 1);
        assertEquals(3, equal.sourceQty());
        assertEquals(2, equal.targetQty());
        assertEquals(20, equal.coins());
        assertEquals(5, HomesteadTrade.directedOffer("TARGET", 10, 15, 2).sourceQty());
    }

    @Test
    void swappingForASaleAndRecyclingACraftedPauldronBothSpendValue() {
        var content = new HomesteadContent();
        long twig = content.item("PINE_TWIG").sellPrice();
        long ore = content.item("IRON_ORE").sellPrice();
        long flax = content.item("FLAX").sellPrice();
        assertTrue(content.swapPool("PINE_TWIG").contains("IRON_ORE"));
        assertTrue(content.swapPool("IRON_ORE").contains("PINE_TWIG"));
        var toOre = HomesteadTrade.directedOffer("IRON_ORE", twig, ore, 1);
        var toWood = HomesteadTrade.directedOffer("PINE_TWIG", ore, twig, 1);
        var sale = HomesteadTrade.bargain(7, 0, 1, 1, toOre.targetQty(), ore);
        assertEquals(-21L, sale.coins() - toOre.sourceQty() * twig - toOre.coins());

        var frame = content.gear("WORK_STONE_1");
        var material = new java.util.HashMap<String, Long>();
        frame.craft().materials().forEach(row -> material.merge(row.item(), row.qty(), Long::sum));
        long inputValue = 3 * toOre.sourceQty() * twig + material.get("FLAX") * flax
                + 3 * toOre.coins() + frame.craft().coins() + toWood.coins();
        long unspentOre = 3L * toOre.targetQty() - material.get("IRON_ORE");
        var recycled = HomesteadLoot.dismantle(content, frame.code(), "COMMON");
        assertEquals(List.of("IRON_ORE"), recycled.stream().map(row -> row.item()).toList());
        long leftoverOre = unspentOre + recycled.getFirst().qty() - toWood.sourceQty();
        assertTrue(leftoverOre >= 0);
        assertEquals(-119L, leftoverOre * ore + toWood.targetQty() * twig - inputValue);
    }

    @Test
    void legacyOperationsShareProgressWithoutChangingTheirCodes() {
        assertEquals(HomesteadTrade.TRADE, HomesteadTrade.sharedServiceSkill(HomesteadTrade.CONVERT));
        assertEquals(HomesteadTrade.ENHANCE, HomesteadTrade.sharedServiceSkill("SALVAGE"));
        assertEquals("WOOD", HomesteadTrade.sharedServiceSkill("WOOD"));
    }
    @Test
    void serviceFindsAreStableWhenWorkIsSplitBetweenRequests() {
        for (var find : HomesteadServiceFind.values()) {
            for (int tier = 1; tier <= 9; tier++) {
                long batch = find.quantity(57, tier, 17, 2500);
                long split = 0;
                for (int i = 0; i < 2500; i++) split += find.quantity(57, tier, 17 + i, 1);
                assertEquals(batch, split);
                assertEquals(1L, find.quantity(57, tier, 0, find.interval));
                assertEquals(0L, find.quantity(57, tier, 543, 0));
            }
        }
    }

    @Test
    void optionalMaterialsPreserveRareInputsAndStructuralParts() {
        var content = new HomesteadContent();
        var tool = content.tool("T_STONE").nextStep(8);
        var gear = content.gear("STAR_BELL").craft();
        var toolCost = HomesteadServiceFind.SALVAGE.recipe(content, 9, tool.coins(), tool.materials());
        var gearCost = HomesteadServiceFind.ENHANCE.recipe(content, 9, gear.coins(), gear.materials());
        assertTrue(toolCost.materials().stream().anyMatch(m -> m.item().equals("INTACT_PART_9")));
        assertTrue(gearCost.materials().stream().anyMatch(m -> m.item().equals("QUENCH_CRYSTAL_9")));
        for (var row : gear.materials()) {
            if (content.item(content.crafting().replacementIngredient(row).item()).rarity() != null || List.of("TIMBER_TRUSS","IRON_BRACKET").contains(row.item())) {
                assertTrue(gearCost.materials().contains(row));
            }
        }
        var site = content.building("LUMBER_YARD").nextStep(9);
        var discount = HomesteadServiceFind.TRADE.recipe(content, 9, site.coins(), site.materials());
        // 满级木场 4,054,824,行会交易打九折(向下取整扣一成)
        assertEquals(3_649_342L, discount.coins());
        assertTrue(discount.materials().containsAll(site.materials()));
    }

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
    void failedSwapRefundIsIndependentOfSettlementBoundaries() {
        for (int n = 0; n <= 100; n++) {
            for (int cut = 0; cut <= n; cut++) {
                assertEquals(n / 2, HomesteadTrade.swapRefund(0, cut) + HomesteadTrade.swapRefund(cut, n - cut));
            }
        }
        assertEquals(1, HomesteadTrade.swapRefund(1, 1));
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
    void perPieceRunsMatchTheBatchTotalsAndKeepTheirOrder() {
        List<String> pool = List.of("WILD_BERRY", "PEBBLE");
        var runs = HomesteadTrade.swapRuns(42, 100, 1, 1, 100, pool, 0);
        var swap = HomesteadTrade.swap(42, 100, 1, 1, 100, pool);
        assertEquals(100, runs.size());
        assertEquals(swap.successes(), runs.stream().filter(HomesteadTrade.SwapRun::ok).count());
        assertEquals(swap.successes(), runs.stream().filter(HomesteadTrade.SwapRun::ok)
                .mapToLong(HomesteadTrade.SwapRun::qty).sum());
        for (int i = 0; i < runs.size(); i++) {
            assertEquals(runs.get(i), HomesteadTrade.swapRuns(42, 100 + i, 1, 1, 1, pool, 0).getFirst(),
                    "拆成单件与整批必须同一套掷点");
        }

        var bargain = HomesteadTrade.bargain(31, 200, 1, 1, 75, 13);
        var bargainRuns = HomesteadTrade.bargainRuns(31, 200, 1, 1, 75, 13, 0);
        assertEquals(75, bargainRuns.size());
        assertEquals(bargain.hits(), bargainRuns.stream().filter(HomesteadTrade.BargainRun::hit).count());
        assertEquals(bargain.coins(), bargainRuns.stream().mapToLong(HomesteadTrade.BargainRun::coins).sum());
    }

    @Test
    void legacySaleCreditIsUsedOnlyByTheFirstSuccessfulBargain() {
        long paid = 0;
        long carry = 0;
        for (int i = 0; i < 13; i++) {
            var sale = HomesteadBonus.saleQuote(8, 100, carry);
            paid += sale.coins();
            carry = sale.carryBp();
        }
        assertEquals(105, paid);
        assertEquals(400, carry);
        assertEquals(new HomesteadBonus.SaleQuote(paid, carry), HomesteadBonus.saleQuote(104, 100, 0));
        var all = HomesteadTrade.bargainBatch(13, 0, 1, 1, 200, 8, 100, 0, carry);
        var left = HomesteadTrade.bargainBatch(13, 0, 1, 1, 57, 8, 100, 0, carry);
        var right = HomesteadTrade.bargainBatch(13, 57, 1, 1, 143, 8, 100, 0, left.carryBp());
        assertEquals(all.runs().subList(0, 57), left.runs());
        assertEquals(all.runs().subList(57, 200), right.runs());
        assertEquals(all.carryBp(), right.carryBp());
        assertEquals(0, all.carryBp());
        for (int i = 0; i < 200; i++) {
            var one = HomesteadTrade.bargainBatch(13, i, 1, 1, 1, 8, 1200, 0, carry);
            assertEquals(1, one.runs().size());
            var run = one.runs().getFirst();
            assertEquals(run.hit() ? 0 : carry, one.carryBp());
            assertEquals(run.hit() ? 13 : 5, run.coins());
        }
    }

    @Test
    void evenOneSuccessfulBargainCanPayTheFractionalBonus() {
        int hits = 0, extra = 0;
        for (int i = 0; i < 20_000; i++) {
            var one = HomesteadTrade.bargainBatch(13, i, 1, 1, 1, 8, 100, 0, 0);
            var run = one.runs().getFirst();
            if (run.hit()) {
                hits++;
                assertTrue(run.coins() == 12 || run.coins() == 13);
                if (run.coins() == 13) extra++;
            } else {
                assertEquals(5, run.coins());
            }
            assertEquals(0, one.carryBp());
        }
        // 固定序列，谈成约六成，每件 8 × 1% 的零头独立按 8% 兑现。
        assertTrue(hits > 11_000 && hits < 13_000);
        assertTrue(extra > hits * 0.07 && extra < hits * 0.09);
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
