package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.homestead.core.HomesteadDuel;
import com.ihomy.homestead.core.HomesteadEngine;
import com.ihomy.homestead.core.HomesteadTier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadTrailGearTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final HomesteadCrafting BOOK = CONTENT.crafting();
    private static final List<String> SKILLS = List.of("WOOD", "STONE", "RANCH", "FORAGE", "FISHING", "FARM");

    @Test
    void sixSlotsUseThreeWorkshopsAndEighteenStageMatchedSupplies() {
        Set<String> slots = new HashSet<>(), workshops = new HashSet<>();
        assertEquals(18, BOOK.blueprints().stream().filter(b -> HomesteadCrafting.TRAIL.equals(b.source())).count());
        for (String skill : SKILLS) {
            String prefix = "TRAIL_" + skill + "_";
            var pair = BOOK.blueprintFor(prefix + "PAIR");
            assertEquals(List.of(prefix + "A", prefix + "B"), pair.inputs());
            assertTrue(slots.add(CONTENT.gear(pair.output()).slot()));
            workshops.add(pair.workshop());
            for (int i = 0; i < 3; i++) {
                int tier = 1 + SKILLS.indexOf(skill) / 2 + i;
                var part = CONTENT.gear(prefix + List.of("A", "B", "PAIR").get(i));
                var blueprint = BOOK.blueprintFor(part.code());
                assertEquals(blueprint, BOOK.blueprint("BP_" + part.code()));
                assertEquals(HomesteadCrafting.TRAIL, blueprint.source());
                assertEquals(skill, part.skill());
                assertEquals(skill, part.line());
                assertEquals(pair.workshop(), HomesteadCrafting.equipmentWorkshop(part));
                assertEquals(HomesteadTier.LEVELS.get(tier - 1), part.requireLevel());
                assertEquals(i < 2, part.craftable());
                assertEquals(i < 2 ? "CRAFT" : "MERGE", blueprint.type());
                assertNull(CONTENT.mergeRecipeOfPair(prefix + "A", prefix + "B"));
                assertFalse(CONTENT.dropGear().contains(part));
                var supply = "P2_" + skill + "_T" + tier + "_" + List.of("FIELD", "WORK", "CARE").get(i);
                assertTrue(blueprint.materials().contains(ActionDef.ItemAmount.of(supply + "_ITEM", 1)));
                assertNotNull(CONTENT.production().action(supply));
                for (var material : blueprint.materials()) {
                    assertNotNull(CONTENT.item(material.item()), material.item());
                    var raw = CONTENT.production().material(material.item());
                    if (raw != null) assertEquals(tier, raw.tier());
                }
                assertTrue(part.hasStats() && part.statPower() > 0);
                assertNotEquals(HomesteadBonus.NONE, working(part, null, skill));
            }
        }
        assertEquals(Set.of("CRAFT", "SMITH", "SEWING"), workshops);
    }

    @Test
    void legacyTrailTunicRetainsWorkOnlyCraftingDespiteItsName() {
        var tunic = CONTENT.gear("TRAIL_TUNIC");
        int tier = HomesteadTier.of(tunic.requireLevel());
        var options = BOOK.options(tunic, null, tier);
        assertEquals(options.get("structure"), options.get("process"));
        var spec = withSelection(tunic, "process");
        assertTrue(spec.activeStats().isEmpty());
        assertFalse(spec.activeEffects().isEmpty());
    }

    @Test
    void structureSupportsOneTradeAndProcessSupportsCombatAcrossAllTwelveLines() {
        Set<String> lines = new HashSet<>();
        for (var blueprint : BOOK.blueprints()) {
            if (!HomesteadCrafting.TRAIL.equals(blueprint.source()) || !"CRAFT".equals(blueprint.type())) continue;
            var gear = CONTENT.gear(blueprint.output());
            int tier = HomesteadTier.of(gear.requireLevel());
            var options = BOOK.options(gear, null, tier);
            String structure = options.get("structure").getFirst().item();
            var harvest = BOOK.resolve(gear, null, tier, Map.of("structure", structure));
            assertTrue(harvest.activeStats().isEmpty());
            assertEquals(gear.line(), harvest.activeEffects().getFirst().target());
            for (var process : options.get("process")) {
                assertTrue(process.tier() <= tier);
                var patrol = BOOK.resolve(gear, null, tier, Map.of("process", process.item()));
                assertTrue(patrol.activeEffects().isEmpty());
                assertEquals(1, patrol.activeStats().size());
                assertNotNull(CombatStat.of(patrol.activeStats().keySet().iterator().next()));
                lines.add(process.line());
            }
            var both = Map.of("structure", structure, "process", options.get("process").getLast().item());
            if (tier < 4) {
                assertThrows(IllegalArgumentException.class, () -> BOOK.resolve(gear, null, tier, both));
            } else {
                var combined = BOOK.resolve(gear, null, tier, both);
                assertFalse(combined.activeStats().isEmpty());
                assertEquals(harvest.effects(), combined.effects());
                assertEquals(2, combined.materials().size());
            }
        }
        assertEquals(Set.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L"), lines);
    }

    @Test
    void twinWindRingsTradeFasterAttacksForMoreTimberInTheSameShift() {
        var rings = CONTENT.gear("TRAIL_WOOD_PAIR");
        var patrol = BOOK.merge(rings, BOOK.resolve(CONTENT.gear("TRAIL_WOOD_A"), null, 1, Map.of()),
                BOOK.resolve(CONTENT.gear("TRAIL_WOOD_B"), null, 2, Map.of()));
        var harvest = patrol.withStance("HARVEST");
        var battleKit = new HomesteadDuel.Loadout(null, HomesteadBonus.gearStats(CONTENT, worn(rings, patrol)));
        var workKit = new HomesteadDuel.Loadout(null, HomesteadBonus.gearStats(CONTENT, worn(rings, harvest)));
        assertTrue(HomesteadDuel.derived(battleKit, 0).intervalMs() < HomesteadDuel.derived(workKit, 0).intervalMs());

        var action = CONTENT.action("G2_WOOD_T3_MAIN");
        String timber = action.yields().getFirst().item();
        long start = 1_700_000_000_000L, duration = 8 * 3_600_000L;
        var shifts = List.of(patrol, harvest).stream().map(spec -> HomesteadEngine.settle(
                new HomesteadEngine.SettleInput(action, 25, 0L, 0L, 0, start, start + duration, Map.of(),
                        working(rings, spec, "WOOD"), List.of(), duration, 7L, Map.of(), null),
                CONTENT, null, null, 256)).toList();
        assertEquals(256, shifts.getFirst().completions());
        assertEquals(shifts.getFirst().completions(), shifts.getLast().completions());
        assertTrue(shifts.getFirst().gained().get(timber) < shifts.getLast().gained().get(timber));
    }

    @Test
    void switchingStanceAfterReloadChangesCombatAndTradeWithoutLeakingToOtherSkills() {
        var mapper = new ObjectMapper();
        for (String skill : SKILLS) {
            var merged = CONTENT.gear("TRAIL_" + skill + "_PAIR");
            var inputs = BOOK.blueprintFor(merged.code()).inputs();
            var patrol = withSelection(CONTENT.gear(inputs.getFirst()), "process");
            var harvest = withSelection(CONTENT.gear(inputs.getLast()), "structure");
            var saved = BOOK.merge(merged, patrol, harvest);
            var a = mapper.readValue(mapper.writeValueAsString(saved), HomesteadCrafting.Spec.class);
            var b = a.withStance("HARVEST");
            assertEquals("PATROL", a.stance());
            assertEquals(patrol.selections(), a.stances().get("PATROL").selections());
            assertEquals(harvest.selections(), a.stances().get("HARVEST").selections());
            assertTrue(b.activeEffects().containsAll(harvest.effects()));
            var combat = HomesteadBonus.statsOfInstance(CONTENT, worn(merged, a));
            var trade = HomesteadBonus.statsOfInstance(CONTENT, worn(merged, b));
            assertTrue(combat.entrySet().stream().anyMatch(e -> e.getValue() > trade.getOrDefault(e.getKey(), 0)));
            assertNotEquals(working(merged, a, skill), working(merged, b, skill));
            String other = skill.equals("STONE") ? "WOOD" : "STONE";
            assertEquals(working(merged, a, other), working(merged, b, other));
            var plain = BOOK.merge(merged, BOOK.resolve(CONTENT.gear(inputs.getFirst()), null, a.tier() - 2, Map.of()),
                    BOOK.resolve(CONTENT.gear(inputs.getLast()), null, a.tier() - 1, Map.of()));
            assertFalse(plain.activeStats().isEmpty(), "不选额外材料也应有巡猎效果");
            assertFalse(plain.withStance("HARVEST").activeEffects().isEmpty(), "不选额外材料也应有归作效果");
        }
    }

    private HomesteadCrafting.Spec withSelection(EquipmentDef gear, String slot) {
        int tier = HomesteadTier.of(gear.requireLevel());
        String item = BOOK.options(gear, null, tier).get(slot).getLast().item();
        return BOOK.resolve(gear, null, tier, Map.of(slot, item));
    }

    private HomesteadBonus.Bonus working(EquipmentDef gear, HomesteadCrafting.Spec spec, String skill) {
        return HomesteadBonus.resolveForSkill(CONTENT, skill, 0, 0, List.of(worn(gear, spec)), Map.of(), Set.of());
    }

    private HomesteadBonus.WornGear worn(EquipmentDef gear, HomesteadCrafting.Spec spec) {
        return new HomesteadBonus.WornGear(gear.code(), "COMMON", 0, List.of(), "", 0, List.of(), spec);
    }
}
