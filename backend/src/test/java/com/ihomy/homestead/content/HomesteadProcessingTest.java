package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadEngine;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomesteadProcessingTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void twoDragonFishSupplyTenSmallPansAndShrimpCannotStandInForThem() {
        var shrimp = cook("P2_FOOD_T2_PREP", Map.of("RIVER_SHRIMP", 2L));
        var dragon = cook("P2_FOOD_T9_PREP", Map.of("DRAGON_FISH", 2L));
        assertEquals(Map.of("P2_FOOD_T2_BASE", 6L), shrimp);
        assertEquals(Map.of("P2_FOOD_T9_BASE", 20L), dragon);
        assertEquals("河虾仁", CONTENT.item("P2_FOOD_T2_BASE").name());
        assertEquals("龙鱼厚切", CONTENT.item("P2_FOOD_T9_BASE").name());
        var wrong = settle("P2_FOOD_T9_MIX", Map.of("P2_FOOD_T2_BASE", 20L, "SPIRIT_RICE", 1L));
        assertEquals(0, wrong.completions());
        assertTrue(wrong.consumed().isEmpty());
        assertTrue(wrong.gained().isEmpty());

        // Only two pieces left in an old save are enough at every intermediate step.
        var pickled = cook("P2_FOOD_T9_MIX", Map.of("P2_FOOD_T9_BASE", 2L, "SPIRIT_RICE", 1L));
        assertEquals(Map.of("P2_FOOD_T9_MIX_BASE", 2L), pickled);
        var smoked = cook("P2_FOOD_T9_MATURE", Map.of("P2_FOOD_T9_MIX_BASE", 2L, "ROSEWOOD", 1L));
        assertEquals(Map.of("P2_FOOD_T9_MATURE_BASE", 2L), smoked);
        assertEquals(Map.of("P2_FOOD_T9_1", 5L), cook("P2_FOOD_T9_FINISH_1", smoked));
        assertEquals(Map.of("P2_FOOD_T9_2", 6L), cook("P2_FOOD_T9_FINISH_2",
                Map.of("P2_FOOD_T9_MATURE_BASE", 2L, "SPIRIT_EEL", 1L)));
    }

    @Test
    void everyIntermediateHasItsOwnNameAndThePreparationGainOnlyAppliesOnce() {
        Set<String> names = new HashSet<>();
        Set<String> english = new HashSet<>();
        Set<String> seen = new HashSet<>();
        for (var chain : CONTENT.production().foodChains()) {
            String previous = null;
            for (String code : chain.actions()) {
                var job = CONTENT.action(code);
                var out = job.yields().getFirst();
                var item = CONTENT.item(out.item());
                if (seen.add(out.item())) {
                    assertTrue(names.add(item.name()), item.name());
                    assertTrue(english.add(item.nameEn()), item.nameEn());
                }
                assertEquals(0, item.sellPrice(), code);
                assertFalse(CONTENT.ordinaryTradeItem(item.code()), code);
                if (previous == null) {
                    assertEquals(2L * (chain.tier() + 1), out.qty(), code);
                } else {
                    assertEquals(previous, job.inputs().getFirst().item(), code);
                    if (!chain.item().equals(out.item())) assertEquals(2L, out.qty(), code);
                }
                assertEquals(2, job.inputs().getFirst().qty(), code);
                Map<String, Long> need = new HashMap<>();
                for (var input : job.inputs()) need.merge(input.item(), input.qty(), Long::sum);
                assertEquals(Map.of(out.item(), out.qty()), cook(code, need), code);
                previous = out.item();
            }
            assertEquals(chain.item(), previous);
        }
    }

    @Test
    void suppliesScaleByBandAndAlternateWorkshopRoutesHaveDifferentLotSizes() {
        for (var usage : CONTENT.production().usages()) {
            var job = CONTENT.action(usage.action());
            var main = CONTENT.production().material(job.inputs().getFirst().item());
            var out = job.yields().getFirst();
            assertEquals(2 + (main.tier() - 1) / 3, out.qty(), job.code());
            assertEquals(0, CONTENT.item(out.item()).sellPrice(), job.code());
        }
        var alternatives = Map.of("SAW_PLANK", "CRAFT_ALT_T1", "GRIND_ROUGH", "SMITH_ALT_T1", "WEAVE_LINEN", "SEWING_ALT_T1");
        alternatives.forEach((code, alternative) -> {
            var regular = CONTENT.action(code).yields().getFirst();
            var other = CONTENT.action(alternative).yields().getFirst();
            assertEquals(regular.item(), other.item());
            assertNotEquals(regular.qty(), other.qty());
        });
        assertNotEquals(CONTENT.item("ROUGH_GRIND").name(), CONTENT.item("WHETSTONE").name());
    }

    private static Map<String, Long> cook(String code, Map<String, Long> stock) {
        var result = settle(code, stock);
        assertEquals(1, result.completions(), code);
        assertEquals(stock, result.consumed(), code);
        // A single completion may also award one essence of this station.
        var products = new HashMap<>(result.gained());
        String essence = CONTENT.essenceItem(CONTENT.action(code).skill());
        if (essence != null && products.containsKey(essence)) assertEquals(1L, products.remove(essence), code);
        return products;
    }

    private static HomesteadEngine.SettleResult settle(String code, Map<String, Long> stock) {
        var action = CONTENT.action(code);
        return HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, action.level(), 0, 0,
                0, 1_000L, 1_000L + action.baseMs(), stock), CONTENT, null, null, 1);
    }
}
