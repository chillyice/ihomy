package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadDuel;
import com.ihomy.homestead.core.HomesteadTier;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadWildCatalogTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final HomesteadWildCatalog WILDS = CONTENT.wilds();
    private static final HomesteadCrafting BOOK = CONTENT.crafting();
    private static final List<Integer> TIERS = List.of(1, 4, 7, 9);

    @Test
    void encountersAreExclusiveToTheirRoutesAndTheirDropsStayOutOfTradePools() {
        assertEquals(16, WILDS.enemies().size());
        assertEquals(16, WILDS.items().size());
        assertEquals(60, CONTENT.monsters().size());
        assertThrows(IllegalArgumentException.class, () -> WILDS.enemy(-1));
        assertThrows(IllegalArgumentException.class, () -> WILDS.skills(16));
        var codes = new HashSet<String>();
        for (int id = 0; id < 16; id++) {
            var enemy = WILDS.enemy(id);
            int tier = TIERS.get(id / 4);
            assertEquals("WILD_" + id, enemy.code());
            assertEquals(tier, HomesteadTier.of(enemy.level()));
            assertEquals(List.of("NORMAL", "NORMAL", "ELITE", "BOSS").get(id % 4), enemy.battle().kind());
            assertNull(CONTENT.action(enemy.code()));
            assertNull(CONTENT.monster(enemy.code()));
            String drop = "WILD_DROP_" + id;
            assertEquals(List.of(ActionDef.ItemAmount.of(drop, 1)), enemy.yields());
            assertEquals(ItemDef.CAT_MATERIAL, CONTENT.item(drop).category());
            assertEquals(tier, CONTENT.tierOfItem(drop));
            assertTrue(CONTENT.swapPool(drop).isEmpty());
            assertFalse(CONTENT.ordinaryTradeItem(drop));
            assertFalse(WILDS.skills(id).isEmpty());
            for (var skill : WILDS.skills(id)) {
                assertTrue(codes.add(skill.code()));
                assertTrue(CONTENT.monsterSkills().contains(skill));
                assertFalse(CONTENT.battleSkills().contains(skill));
            }
        }
    }

    @Test
    void theBambooPathIsAccessibleAndTheUpperRoutesUseTheirOwnCasts() {
        for (int id = 0; id < 16; id++) {
            var enemy = WILDS.enemy(id);
            var slots = WILDS.skills(id).stream().map(s -> new HomesteadDuel.SkillSlot(s, 1, null)).toList();
            var foe = new HomesteadDuel.Foe(enemy.battle(), id % 4 == 3, slots, 10000);
            var plan = new HomesteadDuel.BattlePlan(HomesteadDuel.SkillBook.EMPTY, List.of(), 0,
                    HomesteadDuel.enemyMpMax(enemy.battle().power()));
            long hp = id < 4 ? 100 : 10000;
            var report = HomesteadDuel.duel(List.of(foe), HomesteadDuel.Loadout.UNARMED, 0,
                    42L, hp, hp, missing -> 0, plan, HomesteadDuel.MAX_EVENTS);
            if (id < 4) assertTrue(report.outcome().won(), enemy.code());
            else assertTrue(report.events().stream().anyMatch(event -> slots.stream()
                    .anyMatch(slot -> slot.def().code().equals(event.skill()))), enemy.code());
        }
    }

    @Test
    void everyPatternBindsOneTrophyToLocalMaterialsAndUsesTheCorrectOriginals() {
        assertEquals(16, BOOK.blueprints().stream().filter(bp -> HomesteadCrafting.WILD.equals(bp.source())).count());
        for (int id = 0; id < 16; id++) {
            int region = id / 4;
            int first = region * 4;
            int tier = TIERS.get(region);
            String output = "WILD_GEAR_" + id;
            var frame = CONTENT.gear(output);
            var bp = BOOK.blueprint("BP_" + output);
            assertEquals(HomesteadCrafting.WILD, bp.source());
            assertEquals(output, bp.output());
            assertEquals(bp, BOOK.blueprintFor(output));
            assertTrue(Set.of("CRAFT", "SMITH", "SEWING").contains(bp.workshop()));
            assertEquals(tier, HomesteadTier.of(bp.level()));
            assertFalse(frame.stats().isEmpty());
            assertFalse(frame.effects().isEmpty());
            String trophy = "WILD_DROP_" + (first + List.of(0, 1, 3, 2).get(id % 4));
            assertTrue(bp.materials().contains(ActionDef.ItemAmount.of(trophy, 1)));
            assertTrue(bp.materials().stream().anyMatch(m -> CONTENT.production().material(m.item()) != null));
            assertTrue(bp.materials().stream().allMatch(m -> CONTENT.item(m.item()) != null && m.qty() > 0));
            assertTrue(frame.dismantle().stream().noneMatch(m -> m.item().startsWith("WILD_DROP_")));
            if (id % 4 == 3) {
                assertEquals(HomesteadCrafting.MERGE, bp.type());
                assertEquals(List.of("WILD_GEAR_" + first, "WILD_GEAR_" + (first + 1)), bp.inputs());
                assertFalse(frame.craftable());
            } else {
                assertEquals(HomesteadCrafting.CRAFT, bp.type());
                assertTrue(bp.inputs().isEmpty());
                assertEquals(bp.materials(), frame.craft().materials());
                assertTrue(frame.craftable());
            }
        }
    }

    @Test
    void mergingRetainsCombatAndWorkSelectionsInDifferentStances() {
        for (int region = 0; region < 4; region++) {
            int tier = TIERS.get(region);
            int start = region * 4;
            var a = CONTENT.gear("WILD_GEAR_" + start);
            var b = CONTENT.gear("WILD_GEAR_" + (start + 1));
            var pair = CONTENT.gear("WILD_GEAR_" + (start + 3));
            var process = BOOK.options(a, null, tier).get("process").getLast().item();
            var structure = BOOK.options(b, null, tier).get("structure").getLast().item();
            var combat = BOOK.resolve(a, null, tier, Map.of("process", process));
            var life = BOOK.resolve(b, null, tier, Map.of("structure", structure));
            assertFalse(combat.stats().isEmpty());
            assertFalse(life.effects().isEmpty());
            var merged = BOOK.merge(pair, combat, life);
            assertEquals("PATROL", merged.stance());
            assertEquals(combat.selections(), merged.stances().get("PATROL").selections());
            assertEquals(life.selections(), merged.stances().get("HARVEST").selections());
            var base = WILDS.series().get(region).base();
            String bonus = base.patrolStat().name();
            assertEquals(combat.stats().getOrDefault(bonus, 0) + base.patrolBp(), merged.activeStats().get(bonus));
            var harvest = merged.withStance("HARVEST");
            assertEquals(life.activeEffects().size() + 1, harvest.activeEffects().size());
            assertEquals(base.harvestBp(), harvest.activeEffects().getLast().bp());
            assertThrows(IllegalArgumentException.class,
                    () -> BOOK.resolve(a, null, tier, Map.of("process", "WILD_DROP_0")));
        }
    }
}
