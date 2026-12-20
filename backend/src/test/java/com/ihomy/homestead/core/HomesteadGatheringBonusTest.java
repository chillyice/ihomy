package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadGatheringBonusTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final long SEED = 293L;
    private static final long START = 1_700_000_000_000L;

    @Test
    void everyActiveGatherUsesOneUsefulMaterialFromItsTier() {
        var catalog = CONTENT.production();
        var byTier = new HashMap<String, String>();
        var used = new HashSet<String>();
        for (var action : CONTENT.actions()) {
            if (catalog.availableForNewWork(action)) action.inputs().forEach(input -> used.add(input.item()));
        }
        for (var action : catalog.actions()) {
            String item = HomesteadGatheringBonus.item(catalog, action);
            if (!catalog.gatheringAction(action.code())) {
                assertNull(item, action.code());
                continue;
            }
            assertNotNull(item, action.code());
            assertNotNull(CONTENT.item(item), item);
            assertTrue(used.contains(item), item);
            String key = action.skill() + HomesteadTier.of(action.level());
            byTier.putIfAbsent(key, item);
            assertEquals(byTier.get(key), item, action.code());
        }
        assertEquals(6 * 9, byTier.size());
        assertEquals("POND_SNAIL", byTier.get("FISHING1"));
        assertEquals("OAT", byTier.get("FARM2"));
        assertEquals("M2_FARM_T3_L", byTier.get("FARM3"));
        assertEquals("ROSEWOOD_BLOCK", byTier.get("WOOD9"));
        assertNull(HomesteadGatheringBonus.item(catalog, CONTENT.action("SAW_PLANK")));
    }

    @Test
    void drinkOnlyAppliesToGatheringAndCapsAcrossOverlappingBuffs() {
        var drinks = List.of(drink(1200, 0, 30), drink(400, 10, 20));
        var none = HomesteadBonus.NONE;
        var one = HomesteadBonus.withBuffs(none, "WOOD", "GATHER", drinks, 9);
        assertEquals(1200, one.gatherProcessBp());
        assertEquals(1500, HomesteadBonus.withBuffs(none, "WOOD", "GATHER", drinks, 10).gatherProcessBp());
        assertEquals(one, HomesteadBonus.withBuffs(none, "WOOD", "GATHER", drinks, 20));
        assertEquals(none, HomesteadBonus.withBuffs(none, "WOOD", "GATHER", drinks, 30));
        assertEquals(none, HomesteadBonus.withBuffs(none, "CRAFT", "PROCESS", drinks, 10));
        var sources = Map.of("BUFF", one.plus(one));
        assertEquals(1500, HomesteadBonus.breakdown(sources).get("BUFF").gatherProcessBp());
        assertEquals(900, HomesteadBonus.trace(sources).getFirst().capped().gatherProcessBp());
    }

    @Test
    void oneNaturalCompletionCanAwardOneExtraMaterialWithoutChangingTheMainHarvest() {
        var wood = CONTENT.action("G2_WOOD_T1_MAIN");
        long hit = LongStream.range(0, 1000).filter(seq -> draw(wood, seq) < 400).findFirst().orElseThrow();
        long miss = LongStream.range(0, 1000).filter(seq -> draw(wood, seq) >= 1500).findFirst().orElseThrow();
        var drinks = List.of(drink(400, 0, Long.MAX_VALUE));
        var plain = work(wood, hit, 1, HomesteadBonus.NONE, List.of());
        var boosted = work(wood, hit, 1, HomesteadBonus.NONE, drinks);
        var expected = new HashMap<>(plain.gained());
        expected.put("WOOD_PLANK", 1L);
        assertEquals(expected, boosted.gained());
        assertTrue(boosted.gained().get("SMALL_TIMBER") > 0);
        assertEquals(plain.xpGained(), boosted.xpGained());
        assertEquals(plain.rareSinceAfter(), boosted.rareSinceAfter());
        assertFalse(work(wood, miss, 1, HomesteadBonus.NONE, drinks).gained().containsKey("WOOD_PLANK"));
    }

    @Test
    void offlineAndSplitSettlementRollOnlyOncePerCompletionWithinTheDrinkWindow() {
        var scene = CONTENT.action("G2_WOOD_T1_ALL");
        long step = scene.baseMs();
        var drinks = List.of(drink(1200, START + 120 * step, START + 480 * step));
        var boosts = new HomesteadBonus.Bonus(0, 0, 5000, 5000, 40000, 0L, 0);
        var plain = work(scene, 0, 600, boosts, List.of());
        var offline = work(scene, 0, 600, boosts, drinks);
        long expected = LongStream.range(120, 480).filter(seq -> draw(scene, seq) < 1200).count();
        assertTrue(expected > 0 && expected < 360);
        assertEquals(expected, offline.gained().get("WOOD_PLANK"));
        assertEquals(plain.extraYield(), offline.extraYield());
        assertEquals(plain.zonePicks(), offline.zonePicks());
        assertEquals(plain.rareSinceAfter(), offline.rareSinceAfter());
        long split = 0;
        for (int seq = 0; seq < 600; seq += 50) {
            split += work(scene, seq, 50, boosts, drinks).gained().getOrDefault("WOOD_PLANK", 0L);
        }
        assertEquals(expected, split);
    }

    private static HomesteadBonus.BuffSpan drink(int bp, long start, long end) {
        return new HomesteadBonus.BuffSpan(EffectKind.GATHER_PROCESS, EffectKind.TARGET_GATHER, bp, end, start);
    }

    private static long draw(ActionDef action, long seq) {
        long base = HomesteadEngine.roll(SEED, HomesteadEngine.actionHash(action.code()), seq);
        return Long.remainderUnsigned(HomesteadEngine.derived(base, HomesteadEngine.SALT_GATHER_PROCESS, 0), 10_000);
    }

    private static HomesteadEngine.SettleResult work(ActionDef action, long seq, int count,
                                                      HomesteadBonus.Bonus bonus, List<HomesteadBonus.BuffSpan> drinks) {
        long start = START + seq * action.baseMs();
        long elapsed = count * action.baseMs();
        var input = new HomesteadEngine.SettleInput(action, 1, 0L, seq, 0L, start, start + elapsed, Map.of(),
                bonus, drinks, elapsed, SEED);
        return HomesteadEngine.settle(input, CONTENT);
    }
}
