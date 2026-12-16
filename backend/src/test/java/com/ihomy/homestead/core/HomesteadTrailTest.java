package com.ihomy.homestead.core;

import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadTrailTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private final Map<String, Integer> progress = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    private List<HomesteadTrail.Kit> kits() {
        return (List<HomesteadTrail.Kit>) HomesteadTrail.view(CONTENT, progress, Set.of()).get("kits");
    }

    private HomesteadTrailBook.Prize act(String action, String target, int quantity) {
        return HomesteadTrail.act(CONTENT, progress, "TRAIL_" + action, target, quantity);
    }

    @Test
    void allFiftyFourBatchesAndStudiesHaveReachableRecipesAndDetailLinks() {
        var index = HomesteadTrail.uses(CONTENT);
        var available = new HashSet<String>();
        HomesteadDungeon.all().forEach(region -> available.addAll(region.monsters()));
        assertEquals(6, kits().size());
        for (var kit : kits()) {
            String skill = kit.skill();
            assertEquals(9, kit.recipes().size());
            for (var batch : kit.recipes()) {
                var cost = act("PACK", skill + "_" + batch.tier(), 1).cost();
                assertEquals(batch.cost(), cost);
                assertEquals(2, cost.size());
                assertEquals(4 * batch.tier(), batch.output());
                cost.forEach((code, qty) -> {
                    assertNotNull(CONTENT.item(code), code);
                    assertTrue(index.get(code).contains(new HomesteadTrail.Use(skill, "pack", batch.tier(), qty)));
                });
            }
            act("EQUIP", skill, 1);
            for (int step = 1; step <= 9; step++) {
                var before = kits().stream().filter(k -> k.skill().equals(skill)).findFirst().orElseThrow();
                assertTrue(available.contains(before.monster()), before.monster());
                assertTrue(before.study().containsKey(CONTENT.action(before.monster()).yields().getFirst().item()));
                int rank = step;
                assertThrows(IllegalArgumentException.class, () -> act("STUDY", skill, rank));
                for (int win = before.wins(); win < before.requiredWins(); win++) HomesteadTrail.spend(progress, false, true);
                var study = act("STUDY", skill, step);
                assertEquals(before.study(), study.cost());
                study.cost().forEach((item, qty) -> {
                    assertNotNull(CONTENT.item(item), item);
                    assertTrue(index.get(item).contains(new HomesteadTrail.Use(skill, "study", rank, qty)));
                });
                assertEquals(before.nextStats(), HomesteadTrail.supply(progress, Set.of()).stats());
            }
            assertEquals(450, HomesteadTrail.lifeBp(progress, skill));
            assertThrows(IllegalArgumentException.class, () -> act("STUDY", skill, 10));
        }
        assertTrue(kits().stream().allMatch(k -> k.wins() == 45 && k.charges() == 135 && k.study().isEmpty()));
        assertEquals(0, HomesteadTrail.lifeBp(progress, "SMITH"));
        for (var line : HomesteadTrailBook.view(progress)) for (var stage : line.stages()) {
            stage.cost().forEach((item, qty) -> assertTrue(index.get(item).contains(
                    new HomesteadTrail.Use(line.skill(), "book", stage.level(), qty))));
        }
    }

    @Test
    void reserveForBossNeverChargesNormalWavesAndLossesDoNotTeachMastery() {
        act("PACK", "WOOD_1", 1);
        act("EQUIP", "WOOD", 2);
        assertFalse(HomesteadTrail.canUse(progress, false));
        assertThrows(IllegalArgumentException.class, () -> HomesteadTrail.spend(progress, false, true));
        for (int i = 0; i < 4; i++) HomesteadTrail.spend(progress, true, false);
        assertFalse(HomesteadTrail.canUse(progress, true));
        assertEquals(0, kits().getFirst().wins());
        assertEquals(4, kits().getFirst().spent());
        act("PACK", "WOOD", 1);
        assertTrue(HomesteadTrail.canUse(progress, true));
        assertFalse(HomesteadTrail.canUse(progress, false));
        act("EQUIP", "NONE", 1);
        assertNull(HomesteadTrail.supply(progress, Set.of()));
        assertEquals(4, kits().getFirst().charges());
    }

    @Test
    void gearResonatesOnlyForItsOwnSkillAndDoesNotMutateTheNextWave() {
        for (var kit : kits()) {
            act("PACK", kit.skill(), 1);
            act("EQUIP", kit.skill(), 1);
            var unarmed = HomesteadDuel.Loadout.UNARMED;
            var base = HomesteadTrail.supply(progress, Set.of("TRAIL_TUNIC"));
            assertFalse(base.resonance());
            assertEquals(kit.stats(), base.stats());
            for (String part : List.of("A", "B", "PAIR")) {
                var active = HomesteadTrail.supply(progress, Set.of("TRAIL_" + kit.skill() + "_" + part));
                assertTrue(active.resonance());
                var boosted = active.apply(unarmed);
                active.stats().forEach((stat, bp) -> {
                    assertEquals(0, unarmed.stat(stat));
                    assertEquals(bp, boosted.stat(stat));
                });
                assertEquals(kit.stats().size() + 1, active.stats().size());
                assertEquals(HomesteadDuel.maxHp(unarmed), HomesteadDuel.maxHp(boosted));
            }
        }
        assertArrayEquals(CombatStat.zeros(), HomesteadDuel.Loadout.UNARMED.gearStats());
    }

    @Test
    void invalidStockAndCommandRequestsLeaveStateUntouched() {
        for (String invalid : List.of("STONE_0", "STONE_10", "STONE_1_1", "UNKNOWN", "WOOD_")) {
            assertThrows(IllegalArgumentException.class, () -> act("PACK", invalid, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> act("EQUIP", "STONE", 1));
        assertThrows(IllegalArgumentException.class, () -> act("PACK", "WOOD_9", 99));
        assertThrows(IllegalArgumentException.class, () -> act("STUDY", "FARM", 2));
        assertThrows(IllegalArgumentException.class, () -> act("PACK", "WOOD_2", 0));
        assertTrue(progress.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void campRequiresClaimedPagesAndEveryCostHasAnItemAndAReturnLink() {
        var index = HomesteadTrail.uses(CONTENT);
        var facilities = (List<HomesteadTrail.Facility>) HomesteadTrail.view(CONTENT, progress, Set.of()).get("facilities");
        assertEquals(4, facilities.size());
        assertThrows(IllegalArgumentException.class, () -> act("BUILD", "WOOD", 1));
        for (var site : facilities) {
            assertFalse(site.built());
            assertThrows(IllegalArgumentException.class, () -> act("BUILD", site.code(), 1));
            int count = site.required();
            for (String line : List.of("WOOD", "RANCH", "FARM")) {
                progress.put("TRAIL_BOOK_" + line, Math.min(3, count));
                count = Math.max(0, count - 3);
            }
            assertThrows(IllegalArgumentException.class, () -> act("BUILD", site.code(), 2));
            assertEquals(site.cost(), act("BUILD", site.code(), 1).cost());
            site.cost().forEach((item, qty) -> {
                assertNotNull(CONTENT.item(item), item);
                assertTrue(index.get(item).contains(new HomesteadTrail.Use(site.code(), "camp", site.required(), qty)));
            });
            assertTrue(HomesteadTrail.built(progress, site.code()));
            assertThrows(IllegalArgumentException.class, () -> act("BUILD", site.code(), 1));
        }
    }

    @Test
    void campBonusesAffectActualPackingVictoryLedgerChapterPointsAndOnlyMatchedResonance() {
        // 其余三条路线的交付解锁工事，拾柴保留在第一章，用来验证观星台加分。
        for (String line : List.of("FISHING", "RANCH", "FARM")) progress.put("TRAIL_BOOK_" + line, 3);
        for (String site : List.of("TRADE", "ENHANCE", "STARGAZING", "GEMCUTTING")) act("BUILD", site, 1);
        act("PACK", "WOOD_1", 1);
        act("PACK", "STONE_9", 2);
        act("EQUIP", "WOOD", 1);
        assertEquals(6, kits().getFirst().output());
        assertEquals(6, HomesteadTrail.supply(progress, Set.of()).charges());
        var supplied = HomesteadTrail.supply(progress, Set.of("TRAIL_WOOD_PAIR"));
        assertEquals(525, supplied.stats().get(CombatStat.CRIT));
        assertEquals(kits().getFirst().bonus().get(CombatStat.CRIT), supplied.stats().get(CombatStat.CRIT));
        assertEquals(450, supplied.stats().get(CombatStat.ATK_SPEED));
        assertFalse(HomesteadTrail.supply(progress, Set.of("TRAIL_STONE_A")).stats().containsKey(CombatStat.CRIT));
        for (int i = 0; i < 4; i++) HomesteadTrail.spend(progress, false, true);
        assertEquals(1, HomesteadTrail.spend(progress, false, false));
        act("EQUIP", "STONE", 1);
        assertEquals(75, HomesteadTrail.spend(progress, true, true));
        act("EQUIP", "WOOD", 1);
        assertEquals(1, HomesteadTrail.spend(progress, true, true));
        assertEquals(5, kits().getFirst().wins());
        assertEquals(0, HomesteadTrail.spend(progress, true, true));
        var win = new HomesteadDuel.Outcome(true, 5, 10, 4, 2, 0, 1, 4, "UNARMED", 5, 15_001);
        assertTrue(HomesteadTrailBook.battle(progress, "SHOOT_PHEASANT", false, 1, win));
        assertEquals(2, progress.get("TRAIL_BOOK_BATTLE_HUNT_RABBIT"));
        assertFalse(progress.containsKey("TRAIL_BOOK_BATTLE_NIGHT_PATROL"));
    }

    @Test
    void preCampWaveTuplesStillReadAndNewSupplyUseSurvivesReplay() {
        var old = HomesteadCampaign.read("""
                {"seq":1,"history":[["HUNT_1","HUNT_RABBIT",0,1998,true,[["HUNT_RABBIT",false,
                  [true,20,10,2,2,1,0,3,"UNARMED",4,1800]]],{},null,0,24]]}
                """);
        var wave = old.reports.getFirst().waves().getFirst();
        assertNull(wave.supply());
        var use = new HomesteadCampaign.TrailUse("WOOD", 3, 5, true, true, true);
        old.record(new HomesteadCampaign.Report("HUNT_1", null, 2, 5000, true,
                List.of(new HomesteadCampaign.Wave(wave.monster(), false, wave.result(), use)), Map.of(), null, 12, 3));
        assertEquals(old.reports, HomesteadCampaign.read(old.write()).reports);
    }
}
