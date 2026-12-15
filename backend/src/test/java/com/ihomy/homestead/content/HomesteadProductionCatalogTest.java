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
        assertEquals(2, visible.size());
        assertEquals(List.of("G2_WOOD_T1_MAIN", selection), visible.stream().map(ActionDef::code).toList());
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
        assertEquals(Map.of("MULBERRY_BRANCH", 16L), result.gained());
    }

    @Test
    void foodBatchesCoverAllStagesWithEnoughIntermediatesAndMapAllOldWork() {
        assertEquals(36, CATALOG.foodChains().size());
        assertEquals(111, CATALOG.legacyFood().size());
        assertEquals(37, CATALOG.legacyFood().stream().filter(row -> "MILL".equals(row.legacySkill())).count());
        var drinks = CATALOG.legacyFood().stream().filter(row -> "BREWING".equals(row.station()))
                .collect(java.util.stream.Collectors.groupingBy(HomesteadProductionCatalog.LegacyFood::legacySkill,
                        java.util.stream.Collectors.counting()));
        assertEquals(Map.of("DAIRY", 8L, "MILL", 11L), drinks);
        var chain = CATALOG.foodChain("P2_DRINK_T7_1");
        var execution = CATALOG.planFoodBatch(chain, 7);
        assertEquals(4, execution.size());
        assertEquals(7, execution.getLast().runs());
        for (int i = 1; i < execution.size(); i++) {
            var before = execution.get(i - 1);
            var after = execution.get(i);
            var supply = CONTENT.action(before.action()).yields().getFirst();
            var requirement = CONTENT.action(after.action()).inputs().stream()
                    .filter(input -> input.item().equals(supply.item())).findFirst().orElseThrow();
            assertTrue(before.runs() * supply.qty() >= after.runs() * requirement.qty());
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
