package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadEngine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomesteadProductionCatalogTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final HomesteadProductionCatalog CATALOG = CONTENT.production();

    @Test
    void auxiliaryChoiceRunsAsOneConcreteWorkAcrossQueueAndOfflineSettlement() {
        String selection = "G2_WOOD_T1_AUX";
        var target = CATALOG.resolveGather(selection, "MULBERRY_BRANCH");
        assertEquals("G2_WOOD_T1_B", target.code());
        assertEquals(target, CONTENT.action(target.code()));
        assertEquals("MULBERRY_BRANCH", target.yields().getFirst().item());
        assertNull(CATALOG.resolveGather(selection, "IRON_ORE"));
        assertNull(CATALOG.resolveGather(selection, null));
        assertEquals("B", CATALOG.material(target.yields().getFirst().item()).line());
        assertEquals("A", CATALOG.material("WILLOW").line());

        var visible = CATALOG.visibleActions(CONTENT.actions()).stream()
                .filter(row -> "WOOD".equals(row.skill()) && row.level() == 1).toList();
        assertEquals(List.of("G2_WOOD_T1_MAIN", "G2_WOOD_T1_A", "G2_WOOD_T1_B", "G2_WOOD_T1_ALL"),
                visible.stream().map(ActionDef::code).toList());
        assertTrue(CATALOG.claimableDiscoveries().keySet().stream().allMatch(key -> key.length() <= 24));
    }

    @Test
    void changingAuxiliaryTargetKeepsProgressAndDoesNotIncreaseOrdinaryLoot() {
        String first = "G2_WOOD_T1_A";
        String second = "G2_WOOD_T1_B";
        Map<String, Long> progress = new HashMap<>();
        CATALOG.addDiscoveryProgress(progress, first, 3, 0, 0, false);
        CATALOG.addDiscoveryProgress(progress, second, 2, 0, 500, false);
        String essenceKey = CATALOG.discoveryKey(first, "ESSENCE_WOOD");
        assertEquals(51_000L, progress.get(essenceKey));
        assertEquals(essenceKey, CATALOG.discoveryKey(second, "ESSENCE_WOOD"));
        assertTrue(CATALOG.action(first).rares().isEmpty());
        assertEquals(1, CATALOG.action(second).yields().size());
        var target = CATALOG.action(second);
        long start = 1_000_000L;
        var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                target, 1, 0, 0, 0, start, start + target.baseMs() * 4, Map.of()), CONTENT);
        assertEquals(4, result.completions());
        assertEquals(1, result.gained().size());
        long units = result.gained().get("MULBERRY_BRANCH");
        assertTrue(units >= 8 && units <= 24);
    }

    @Test
    void allSitesOfferThreeSingleHarvestsAndOneMixedHaulWithSharedDiscoveries() {
        var scenes = CATALOG.actions().stream().filter(a -> CATALOG.gatherAll(a.code())).toList();
        assertEquals(54, scenes.size());
        for (var scene : scenes) {
            var singles = CATALOG.actions().stream().filter(a -> a.skill().equals(scene.skill())
                    && a.level() == scene.level() && !a.code().equals(scene.code())).toList();
            assertEquals(3, singles.size(), scene.code());
            var main = singles.getFirst();
            assertEquals(singles.stream().map(a -> a.yields().getFirst().item()).toList(),
                    scene.yields().stream().map(ActionDef.ItemAmount::item).toList());
            assertEquals(main.xp(), scene.xp());
            assertEquals(main.seconds(), scene.seconds());
            assertEquals(CATALOG.discoveries(main.code()), CATALOG.discoveries(scene.code()));
            var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(scene, scene.level(), 0, 0,
                    0, 1000, 1000 + scene.baseMs(), Map.of()), CONTENT, null, null, 1);
            assertEquals(1L, result.completions(), scene.code());
            assertEquals(3, result.gained().size());
            for (var out : scene.yields()) {
                long qty = result.gained().get(out.item());
                assertTrue(out.ranged() && qty >= out.qty() && qty <= out.maxQty(), scene.code());
                assertEquals(1L, result.zonePicks().get(out.item()));
            }
            String essenceKey = CATALOG.discoveryKey(main.code(), "ESSENCE_" + scene.skill());
            assertEquals(10_000L, result.rareSinceAfter().get(essenceKey));
        }
    }

    @Test
    void baseHarvestRangesAreInclusiveAndRepeatable() {
        for (var action : CATALOG.actions()) {
            if (!CATALOG.gatheringAction(action.code())) continue;
            for (var out : action.yields()) {
                long low = Long.MAX_VALUE;
                long high = 0;
                for (int seed = 0; seed < 256; seed++) {
                    long count = HomesteadEngine.rollQty(out, seed, 0);
                    low = Math.min(low, count);
                    high = Math.max(high, count);
                    assertEquals(count, HomesteadEngine.rollQty(out, seed, 0));
                }
                assertEquals(out.qty(), low);
                assertEquals(out.maxQty(), high);
                assertTrue(high > low, action.code());
            }
        }
    }

    @Test
    void manualFoodStagesUseThePreviousOutputAndMapAllOldWork() {
        assertEquals(36, CATALOG.foodChains().size());
        assertEquals(111, CATALOG.legacyFood().size());
        assertEquals(37, CATALOG.legacyFood().stream().filter(row -> "MILL".equals(row.legacySkill())).count());
        var drinks = CATALOG.legacyFood().stream().filter(row -> "BREWING".equals(row.station()))
                .collect(java.util.stream.Collectors.groupingBy(HomesteadProductionCatalog.LegacyFood::legacySkill,
                        java.util.stream.Collectors.counting()));
        assertEquals(Map.of("DAIRY", 8L, "MILL", 11L), drinks);
        var chain = CATALOG.foodChain("P2_DRINK_T7_1");
        assertEquals(4, chain.actions().size());
        for (int i = 1; i < chain.actions().size(); i++) {
            var supply = CONTENT.action(chain.actions().get(i - 1)).yields().getFirst();
            assertTrue(CONTENT.action(chain.actions().get(i)).inputs().stream()
                    .anyMatch(input -> input.item().equals(supply.item())));
        }
        List<String> oldActions = new ArrayList<>();
        CATALOG.legacyFood().forEach(row -> oldActions.add(row.legacyAction()));
        assertTrue(oldActions.stream().allMatch(code -> CONTENT.action(code) != null));
        CATALOG.legacyFood().forEach(row -> assertEquals(row.action(), CATALOG.currentWork(row.legacyAction())));
        assertEquals("P2_FOOD_T1_FINISH_1", CATALOG.currentWork("COOK_RICE"));
        assertEquals("P2_DRINK_T1_PREP", CATALOG.currentWork("PRESS_BERRIES"));
        assertFalse(CATALOG.visibleActions(CONTENT.actions()).stream().anyMatch(action -> oldActions.contains(action.code())));
    }

    @Test
    void ordinaryWorkshopJobsCombineRetiredStockWithCurrentMaterialsAndChargeOnlyCompletedWork() {
        var action = CONTENT.action("MAKE_WILLOW_STRIP");
        long start = 1_000_000L;
        var inventory = Map.of("DRY_WOOD", 1L, "M2_WOOD_T2_MAIN", 6L, "WILLOW", 6L);
        var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 13, 0, 0, 0,
                start, start + action.baseMs() * 3, inventory), CONTENT);
        assertEquals(1, result.completions());
        assertEquals(Map.of("DRY_WOOD", 1L, "M2_WOOD_T2_MAIN", 3L, "WILLOW", 3L), result.consumed());
        assertEquals(Map.of("WILLOW_STRIP", 4L), result.gained());
    }

    @Test
    void preparingForThreeDifferentActivitiesChangesTheBindingIngredient() {
        var costs = Map.of("MAINTENANCE", List.of(2L, 1L, 1L), "FIELD_SUPPLY", List.of(1L, 2L, 1L),
                "WORK_PREPARATION", List.of(1L, 1L, 2L));
        for (var usage : CATALOG.usages()) {
            assertEquals(costs.get(usage.purpose()),
                    CATALOG.action(usage.action()).inputs().stream().map(ActionDef.ItemAmount::qty).toList());
        }
    }
}
