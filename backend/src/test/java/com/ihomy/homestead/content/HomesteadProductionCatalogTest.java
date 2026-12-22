package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.homestead.core.HomesteadEngine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        String essenceKey = CATALOG.discoveryKey(first, "ESSENCE_WOOD");
        CATALOG.addApprenticeDiscoveries(progress, first, 3);
        assertFalse(CATALOG.advanceDiscoveries(progress, second, 0, 500, false, false));
        assertEquals(40_500L, progress.get(essenceKey));
        assertEquals(essenceKey, CATALOG.discoveryKey(second, "ESSENCE_WOOD"));
        assertTrue(CATALOG.action(first).rares().isEmpty());
        assertEquals(1, CATALOG.action(second).yields().size());
        var target = CATALOG.action(second);
        long start = 1_000_000L;
        var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(
                target, 1, 0, 0, 0, start, start + target.baseMs() * 4, Map.of()), CONTENT);
        assertEquals(4, result.completions());
        assertFalse(result.rareSinceAfter().containsKey(essenceKey));
        long units = result.gained().get("MULBERRY_BRANCH");
        assertTrue(units >= 32 && units <= 64);
    }

    @Test
    void allSitesOfferThreeDirectedHarvestsAndOneSceneWithSharedDiscoveries() {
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
            // 1 级避免等级效率触发额外份额,只考场景单次抽取形状
            var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(scene, 1, 0, 0,
                    0, 1000, 1000 + scene.baseMs(), Map.of()), CONTENT, null, null, 1);
            assertEquals(1L, result.completions(), scene.code());
            assertEquals(singles.stream().map(a -> a.yields().getFirst()).toList(), scene.yields());
            for (var picked : result.zonePicks().entrySet()) {
                assertEquals(1L, picked.getValue(), scene.code());
                var out = scene.yields().stream().filter(one -> one.item().equals(picked.getKey()))
                        .findFirst().orElseThrow();
                long qty = result.gained().getOrDefault(picked.getKey(), 0L);
                assertTrue(qty >= out.qty() && qty <= out.maxQty(), scene.code());
            }
            for (var out : scene.yields()) {
                if (!result.zonePicks().containsKey(out.item())) {
                    assertFalse(result.gained().containsKey(out.item()), scene.code());
                }
            }
            String essenceKey = CATALOG.discoveryKey(main.code(), "ESSENCE_" + scene.skill());
            assertFalse(result.rareSinceAfter().containsKey(essenceKey));
        }
    }

    @Test
    void sceneRollsEachMaterialIndependentlyAndRollsEssenceSeparately() {
        var scene = CATALOG.action("G2_WOOD_T1_ALL");
        var input = new HomesteadEngine.SettleInput(scene, 1, 0, 0, 0, 1000,
                1000 + 8 * 3_600_000L, Map.of(), null, List.of(), 8 * 3_600_000L, 7L);
        var settled = HomesteadEngine.settle(input, CONTENT);
        for (var out : scene.yields()) {
            double ratio = settled.zonePicks().getOrDefault(out.item(), 0L) / (double) settled.completions();
            assertTrue(Math.abs(ratio - 1.0 / 3) < 0.025, out.item());
        }
        assertTrue(settled.gained().getOrDefault("ESSENCE_WOOD", 0L) > 0);
        assertEquals(settled.gained(), HomesteadEngine.settle(input, CONTENT).gained());
        int several = 0, all = 0, none = 0;
        for (long seed = 0; seed < 300; seed++) {
            var one = HomesteadEngine.settle(new HomesteadEngine.SettleInput(scene, 1, 0, 0, 0, 1000,
                    1000 + scene.baseMs(), Map.of(), null, List.of(), scene.baseMs(), seed), CONTENT, null, null, 1);
            long hits = one.zonePicks().values().stream().mapToLong(Long::longValue).sum();
            if (hits == 0) none++;
            if (hits >= 2) several++;
            if (hits == scene.yields().size()) all++;
        }
        assertTrue(several > 0, "同一次应能获得多种材料");
        assertTrue(all > 0, "应存在一次同时获得三种材料的样本");
        assertTrue(none > 0, "独立判定也可能一种都没获得");
    }

    @Test
    void oldEssenceProgressProtectsTheFirstDropAndKeepsUnclaimedRewards() {
        String action = "G2_WOOD_T1_A";
        String key = CATALOG.discoveryKey(action, "ESSENCE_WOOD");
        long threshold = CATALOG.claimableDiscoveries().get(key).points();
        Map<String, Long> counters = new HashMap<>();
        assertFalse(CATALOG.advanceDiscoveries(counters, action, 0, 0, false, false));
        assertFalse(counters.containsKey(key));
        counters.put(key, threshold * 2 - 10_000);
        assertTrue(CATALOG.advanceDiscoveries(counters, action, 0, 0, false, false));
        assertEquals(threshold, counters.get(key));
        assertFalse(CATALOG.advanceDiscoveries(counters, action, 0, 0, false, false));
        counters.put(key, threshold + 10_000);
        assertTrue(CATALOG.advanceDiscoveries(counters, action, 0, 0, false, true));
        assertEquals(threshold, counters.get(key));
    }

    @Test
    void baseHarvestRangesAreInclusiveAndRepeatable() {
        for (var action : CATALOG.actions()) {
            if (!CATALOG.gatheringAction(action.code())) continue;
            for (var out : action.yields()) {
                boolean main = "MAIN".equals(CATALOG.material(out.item()).line());
                if (action.level() < 37) assertEquals(main ? 4 : 8, out.qty(), action.code());
                assertEquals(out.qty() * 2, out.maxQty(), action.code());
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
    void midgameHarvestValuesNarrowAndMasteryBeatsEarlierJobsAtTheSameSkillLevel() {
        var singles = CATALOG.actions().stream()
                .filter(a -> CATALOG.gatheringAction(a.code()) && !CATALOG.gatherAll(a.code())).toList();
        for (int level : List.of(37, 50, 62, 75, 88, 100, 120, 140)) {
            var unlocked = singles.stream().filter(a -> a.level() == level).toList();
            assertEquals(level <= 100 ? 18 : 6, unlocked.size());
            var income = unlocked.stream().mapToDouble(a -> hourlyCopper(a, level)).summaryStatistics();
            assertTrue(income.getMax() <= income.getMin() * 2.55, "同档直售差距过大 " + level);
            for (var job : unlocked) {
                var out = job.yields().getFirst();
                var material = CATALOG.material(out.item());
                var prior = singles.stream()
                        .filter(a -> a.level() < level && a.skill().equals(job.skill()))
                        .filter(a -> level > 100 || CATALOG.material(a.yields().getFirst().item()).line().equals(material.line()))
                        .mapToDouble(a -> hourlyCopper(a, level)).max().orElseThrow();
                assertTrue(hourlyCopper(job, level) > prior, job.code());
                if (level > 100) {
                    boolean ranch = "RANCH".equals(job.skill());
                    int min = level == 120 ? (ranch ? 10 : 13) : (ranch ? 15 : 20);
                    assertEquals(min, out.qty(), job.code());
                }
            }
        }
    }

    private static double hourlyCopper(ActionDef action, int level) {
        var out = action.yields().getFirst();
        double repetitions = 1 + HomesteadEngine.totalEfficiencyBp(0, level, action.level(), false) / 10_000.0;
        long ms = HomesteadEngine.msPerItem(action.baseMs(), level, 0, action.level(), false);
        return (out.qty() + out.maxQty()) / 2.0 * CONTENT.sellPrice(out.item()) * repetitions * 3_600_000 / ms;
    }

    @Test
    void eachTierOffersDistinctGatheringWorkshopAndCombatChoicesFromUsableIngredients() {
        var variants = Map.of("DRINK_T%d_4", EffectKind.GATHER_PROCESS, "DRINK_T%d_5", EffectKind.EFFICIENCY,
                "FOOD_T%d_5", EffectKind.REGEN_HP, "DRINK_T%d_6", EffectKind.RESTORE_MP, "DRINK_T%d_7", EffectKind.REGEN_MP);
        for (var entry : variants.entrySet()) {
            int previous = 0;
            for (int tier = 1; tier <= 9; tier++) {
                String code = "P2_" + entry.getKey().formatted(tier);
                var item = CONTENT.item(code);
                assertTrue(item.carryable(), code);
                assertEquals(entry.getValue(), item.buff().kind(), code);
                assertTrue(item.buff().bp() > previous, code);
                previous = item.buff().bp();
                assertEquals(EffectKind.RESTORE_MP.equals(entry.getValue()) ? 0 : 15 + tier * 3, item.buff().minutes(), code);
                var chain = CATALOG.foodChain(code);
                assertEquals(tier, chain.tier());
                assertEquals(2 + (tier - 1) / 3, chain.actions().size());
                var finish = CONTENT.action(chain.actions().getLast());
                assertEquals(code, finish.yields().getFirst().item());
                var prior = CONTENT.action(chain.actions().get(chain.actions().size() - 2));
                assertEquals(prior.yields().getFirst().item(), finish.inputs().getFirst().item());
                assertEquals(tier, CATALOG.material(finish.inputs().getLast().item()).tier());
            }
        }
    }

    @Test
    void artisanTeaOnlyHelpsProcessingAndRefiningWhileActive() {
        var tea = CONTENT.item("P2_DRINK_T9_5").buff();
        var effects = List.of(new HomesteadBonus.BuffSpan(tea.kind(), tea.target(), tea.bp(), 2000, 1000));
        for (String kind : List.of("PROCESS", "REFINE", "SERVICE", "COMBAT", "GATHER")) {
            int expected = List.of("PROCESS", "REFINE").contains(kind) ? 1400 : 0;
            assertEquals(expected, HomesteadBonus.withBuffs(HomesteadBonus.NONE, "CRAFT", kind, effects, 1000).efficiencyBp());
            assertEquals(0, HomesteadBonus.withBuffs(HomesteadBonus.NONE, "CRAFT", kind, effects, 2000).efficiencyBp());
        }
    }

    @Test
    void manualFoodStagesUseThePreviousOutputAndMapAllOldWork() {
        assertEquals(108, CATALOG.foodChains().size());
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
        assertTrue(oldActions.stream().allMatch(code -> CONTENT.action(code) == null));
        assertNull(CONTENT.action("DIG_GRAPHITE"));
        assertNull(CONTENT.action("ZONE_STONE_T2"));
        assertNull(CONTENT.item("GRAPHITE"));
        assertNotNull(CONTENT.action("G2_STONE_T2_D"));
        assertNotNull(CONTENT.item(CONTENT.action("G2_STONE_T2_D").yields().getFirst().item()));
        assertFalse(CATALOG.visibleActions(CONTENT.actions()).stream().anyMatch(action -> oldActions.contains(action.code())));
    }

    @Test
    void currentRewardsAndWorkNeverReintroduceRetiredStock() {
        var recipes = CONTENT.crafting();
        var quests = CONTENT.questContent();
        quests.templates().forEach(template -> template.materials().forEach(row -> assertNotNull(CONTENT.item(row.item()), row.item())));
        quests.giftPool().forEach(code -> assertNotNull(CONTENT.item(code), code));
        quests.visitor().pool().forEach(code -> assertNotNull(CONTENT.item(code), code));
        for (var region : CONTENT.regions()) {
            for (var event : region.events()) for (var loot : event.loot()) {
                if (loot.item() != null) assertFalse(recipes.retiredItem(loot.item()), loot.item());
            }
        }
        for (var shop : CONTENT.shops()) {
            assertFalse(recipes.retiredItem(shop.item()), shop.code());
            shop.pool().forEach(loot -> assertFalse(recipes.retiredItem(loot.item()), shop.code()));
        }
        for (var action : CONTENT.actions()) {
            assertFalse(CATALOG.retiredWork(action.code()), action.code());
            action.inputs().forEach(input -> assertFalse(recipes.retiredItem(input.item()), action.code()));
            action.yields().forEach(output -> assertFalse(recipes.retiredItem(output.item()), action.code()));
        }
    }

    @Test
    void ordinaryWorkshopJobsIgnoreRetiredStockAndChargeOnlyCompletedWork() {
        var action = CONTENT.action("MAKE_WILLOW_STRIP");
        long start = 1_000_000L;
        var inventory = Map.of("DRY_WOOD", 1L, "M2_WOOD_T2_MAIN", 6L, "WILLOW", 6L);
        var result = HomesteadEngine.settle(new HomesteadEngine.SettleInput(action, 13, 0, 0, 0,
                start, start + action.baseMs() * 3, inventory), CONTENT);
        assertEquals(1, result.completions());
        assertEquals(Map.of("M2_WOOD_T2_MAIN", 4L, "WILLOW", 3L), result.consumed());
        assertEquals(Map.of("WILLOW_STRIP", 4L), result.gained());
    }

    @Test
    void sameSkillTierMaterialsShareOnePriceAndDiscoveryRaresFollowTheTierBands() {
        Map<String, Set<Long>> prices = new HashMap<>();
        for (var material : CATALOG.materials()) {
            long price = CONTENT.item(material.item()).sellPrice();
            assertTrue(price > 0, material.item());
            prices.computeIfAbsent(material.skill() + '#' + material.tier(), key -> new HashSet<>()).add(price);
        }
        assertEquals(54, prices.size());
        prices.forEach((group, values) -> assertEquals(1, values.size(), group + ' ' + values));
        for (String skill : List.of("WOOD", "FORAGE", "FISHING", "STONE", "RANCH", "FARM")) {
            for (int tier = 1; tier <= 9; tier++) {
                String main = "G2_" + skill + "_T" + tier + "_MAIN";
                var rows = CATALOG.discoveries(main);
                long rares = rows.stream().filter(row -> !row.item().startsWith("ESSENCE_")).count();
                long essences = rows.stream().filter(row -> row.item().startsWith("ESSENCE_")).count();
                assertEquals(1, essences, main);
                assertEquals(tier <= 3 ? 0 : tier <= 6 ? 1 : 2, rares, main);
                assertTrue(rows.stream().allMatch(row -> row.points() > 0 && row.qty() > 0), main);
                assertEquals(rows, CATALOG.discoveries("G2_" + skill + "_T" + tier + "_ALL"));
            }
            for (String mastery : List.of("M120", "M140")) {
                String code = "G2_" + skill + "_" + mastery;
                var rows = CATALOG.discoveries(code);
                assertEquals(3, rows.stream().filter(row -> !row.item().startsWith("ESSENCE_")).count(), code);
                assertEquals(1, rows.stream().filter(row -> row.item().startsWith("ESSENCE_")).count(), code);
            }
        }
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
