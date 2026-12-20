package com.ihomy.homestead.core;

import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadWildTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void trekCarriesFiveRealChoicesAcrossVisitsAndDoesNotSkipBranchBlueprints() {
        for (var route : HomesteadWild.ROUTES) {
            var progress = new HashMap<String, Integer>();
            var loot = new HashMap<String, Long>();
            assertThrows(IllegalArgumentException.class, () -> HomesteadWild.finishLeg(route, "B", progress, loot));
            progress.put(route.clearKey("A"), 1);
            for (int i = 0; i < 5; i++) {
                var trek = HomesteadWild.trek(route, progress);
                assertEquals(i, trek.stage());
                assertTrue(trek.bold().strength() > trek.safe().strength());
                for (var leg : List.of(trek.bold(), trek.safe())) {
                    leg.cost().forEach((item, n) -> {
                        assertNotNull(CONTENT.item(item), item);
                        assertTrue(n > 0);
                    });
                    assertTrue(HomesteadWild.opponent(CONTENT, leg.foe(), leg.strength()).maxHp()
                            > HomesteadWild.opponent(CONTENT, leg.foe()).maxHp());
                }
                HomesteadWild.finishLeg(route, i < 3 ? "B" : "A", progress, loot);
            }
            assertEquals(4L, loot.get(HomesteadWild.drop(route.id() * 4 + 3)));
            assertEquals(1, HomesteadWild.trek(route, progress).completed());
            assertEquals(0, HomesteadWild.trek(route, progress).risks());
            assertFalse(progress.containsKey(route.clearKey("B")));
            for (int i = 0; i < 5; i++) HomesteadWild.finishLeg(route, "A", progress, loot);
            assertEquals(3L, loot.get("P2_WOOD_T" + route.tier() + "_CARE_ITEM"));
            loot.keySet().forEach(code -> assertNotNull(CONTENT.item(code), code));
        }
    }

    @Test
    void plannerHealthMatchesTheActualEncounterAtEveryTier() {
        var maps = HomesteadWild.maps(CONTENT, Map.of(), Set.of());
        int seen = 0;
        for (var map : maps) {
            long previous = 0;
            for (var row : (List<?>) map.get("foes")) {
                var preview = (HomesteadWild.Foe) row;
                var enemy = HomesteadWild.opponent(CONTENT, preview.id());
                assertEquals(enemy.maxHp(), preview.hp());
                assertTrue(enemy.maxHp() > previous);
                assertEquals("WILD_" + seen++, enemy.code());
                assertFalse(enemy.skills().isEmpty());
                previous = enemy.maxHp();
            }
        }
        assertEquals(16, seen);
    }

    @Test
    void forkLootAndBlueprintsAreBoundToActualVictories() {
        var progress = new HashMap<String, Integer>();
        var learned = new HashMap<String, String>();
        var loot = new HashMap<String, Long>();
        for (var route : HomesteadWild.ROUTES) {
            var fresh = new ArrayList<String>();
            int i = route.id() * 4;
            assertThrows(IllegalArgumentException.class, () -> route.path("E"));
            assertThrows(IllegalArgumentException.class, () -> HomesteadWild.victory(progress, learned, route, "A", i+1, loot, fresh, 0L));
            assertEquals(List.of(i, i+2, i+3), route.path("A"));
            assertEquals(List.of(i+1, i+2, i+3), route.path("B"));
            HomesteadWild.victory(progress, learned, route, "A", i, loot, fresh, 20_000L);
            assertTrue(fresh.isEmpty());
            assertEquals(1L, loot.get(HomesteadWild.drop(i)));
            HomesteadWild.victory(progress, learned, route, "A", i, loot, fresh, 0L);
            assertEquals(List.of(HomesteadWild.blueprint(i)), fresh);
            assertFalse(learned.containsKey(HomesteadWild.blueprint(i+1)));
            assertFalse(progress.containsKey(route.clearKey("A")));
            for (var branch : List.of("B","B","A")) for (int id : route.path(branch)) {
                HomesteadWild.victory(progress, learned, route, branch, id, loot, fresh, 0L);
                if (branch.equals("B")) assertFalse(learned.containsKey(HomesteadWild.blueprint(i + 3)));
            }
            assertEquals(5L, loot.get(HomesteadWild.drop(i + 3)));
            assertEquals(3L, loot.get(HomesteadWild.drop(i + 2)));
            assertEquals(4, fresh.size());
            assertEquals(4, new HashSet<>(fresh).size());
            for (String code : fresh) assertEquals("WILD", CONTENT.crafting().blueprint(code).source());
        }
        assertEquals(16, learned.size());
        assertEquals(16, loot.size());
    }

    @Test
    void everyTrophyAlsoProducesExactlyOneMatchingTrailRecipe() {
        var progress = new HashMap<String,Integer>();
        var index = HomesteadTrail.uses(CONTENT);
        for (int i=0; i<16; i++) {
            var formula = HomesteadWild.refine(i);
            assertNotNull(CONTENT.skill(formula.skill()));
            assertTrue(formula.cost().containsKey(HomesteadWild.drop(i)));
            formula.cost().forEach((code, qty) -> assertNotNull(CONTENT.item(code), code));
            String field = formula.reward().keySet().stream().filter(key -> key.endsWith("_FIELD_ITEM")).findFirst().orElseThrow();
            var target = index.get(field).stream().filter(use -> "pack".equals(use.tab())).findFirst().orElseThrow();
            var craft = HomesteadTrail.act(CONTENT, progress, "TRAIL_PACK", target.skill()+"_"+target.step(), 1);
            assertEquals(craft.cost(), formula.reward());
        }
        assertThrows(IllegalArgumentException.class, () -> HomesteadWild.refine(16));
    }

    @Test
    void everyScoutingRegionHasOneHomeAndStoresAtMostNineNotes() {
        var p = new HashMap<String,Integer>();
        var areas = new HashSet<String>();
        for (var route : HomesteadWild.ROUTES) {
            for (String area : route.areas()) {
                assertTrue(areas.add(area));
                assertNotNull(CONTENT.region(area));
                assertFalse(HomesteadWild.scout(p, area, 0));
                assertTrue(HomesteadWild.scout(p, area, 1));
            }
            for (int i=0;i<12;i++) HomesteadWild.scout(p, route.areas().getFirst(), 2);
            assertEquals(9,p.get(route.scoutKey()));
            assertFalse(HomesteadWild.scout(p, route.areas().getFirst(), 8));
        }
        assertEquals(CONTENT.regions().size(), areas.size());
        assertEquals(36, HomesteadWild.version(p));
        assertEquals(4, HomesteadWild.maps(CONTENT,p,Set.of()).size());
    }

    @Test
    void mealNeverModifiesBaseStatsAndBossOnlySupplyCountsForOneWave() {
        var blank = HomesteadDuel.Loadout.UNARMED;
        for (var style : HomesteadWild.STYLES) {
            assertFalse(style.gearReady(blank, Set.of()));
            assertFalse(style.artReady(List.of()));
            int start = HomesteadWild.STYLES.indexOf(style)*4;
            for (int i=0; i<16; i++) {
                assertEquals(i/4 == start/4, style.gearReady(blank,Set.of("WILD_GEAR_"+i)));
            }
            var p = new LinkedHashMap<String,Integer>();
            String skill = style.supplySkills().getFirst();
            HomesteadTrail.act(CONTENT,p,"TRAIL_PACK",skill,1);
            HomesteadTrail.act(CONTENT,p,"TRAIL_EQUIP",skill,2);
            var supply = HomesteadTrail.supply(p,Set.of());
            assertEquals(3,style.links(true,true,true,supply,false));
            assertEquals(4,style.links(true,true,true,supply,true));
            for(int i=0;i<4;i++) HomesteadTrail.spend(p,true,true);
            assertEquals(3,style.links(true,true,true,HomesteadTrail.supply(p,Set.of()),true));
            assertTrue(style.dine(blank).stat(style.stat())>0);
            style.cost().forEach((code,n)->assertNotNull(CONTENT.item(code),code));
        }
        assertArrayEquals(CombatStat.zeros(),blank.gearStats());
        assertThrows(IllegalArgumentException.class, () -> HomesteadWild.style("NONE"));
    }
}
