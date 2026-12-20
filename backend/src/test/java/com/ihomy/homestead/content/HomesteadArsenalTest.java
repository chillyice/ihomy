package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadGearValue;
import com.ihomy.homestead.core.HomesteadTier;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadArsenalTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();

    @Test
    void allEighteenRoutesLeadToRealHigherTierGear() {
        var routes = new HashMap<String, Map<Integer, EquipmentDef>>();
        for (var gear : CONTENT.equipment()) {
            String branch = HomesteadArsenal.branch(gear);
            if (branch == null) continue;
            assertTrue(gear.code().length() <= 24, gear.code());
            assertTrue(gear.craftable());
            assertNull(gear.line());
            assertNull(gear.material());
            assertNull(CONTENT.crafting().blueprintFor(gear.code()), "工艺研习即可解锁 " + gear.code());
            assertNull(routes.computeIfAbsent(branch, key -> new TreeMap<>()).put(gear.requireLevel(), gear));
        }
        assertEquals(18, routes.size());
        routes.forEach((branch, pieces) -> {
            boolean hammer = "HAMMER".equals(branch);
            assertEquals(hammer ? HomesteadTier.LEVELS : List.of(25, 50, 75, 100), List.copyOf(pieces.keySet()), branch);
            EquipmentDef prior = null;
            for (var gear : pieces.values()) {
                String code = HomesteadArsenal.previous(gear);
                if (prior != null) {
                    assertEquals(prior.code(), code);
                    assertTrue(gear.statPower() > prior.statPower(), gear.code());
                } else if (hammer) {
                    assertNull(code);
                } else {
                    var start = CONTENT.gear(code);
                    assertNotNull(start, branch);
                    assertTrue(start.craftable());
                    assertEquals(13, start.requireLevel());
                    assertEquals(start.slot(), gear.slot());
                    assertEquals(start.attackType(), gear.attackType());
                }
                prior = gear;
            }
        });
    }

    @Test
    void newRecipesCanBeMadeFromLiveGatheringAndOneWorkshopStep() {
        var production = CONTENT.production();
        var crafting = CONTENT.crafting();
        var raw = production.materials().stream().collect(Collectors.toMap(
                HomesteadProductionCatalog.Material::item, HomesteadProductionCatalog.Material::tier));
        var sources = new HashMap<>(raw);
        for (var action : CONTENT.actions()) {
            if (!List.of("SMITH", "CRAFT", "SEWING").contains(action.skill())
                    || !production.availableForNewWork(action) || action.inputs().isEmpty()) continue;
            int tier = HomesteadTier.of(action.level());
            if (action.inputs().stream().map(crafting::replacementIngredient)
                    .allMatch(input -> raw.getOrDefault(input.item(), 10) <= tier)) {
                action.yields().forEach(output -> sources.merge(output.item(), tier, Math::min));
            }
        }
        for (var gear : CONTENT.equipment()) {
            if (HomesteadArsenal.branch(gear) == null) continue;
            int tier = HomesteadTier.of(gear.requireLevel());
            var basic = crafting.plan(gear, null, tier, Map.of(), null, false);
            assertNotNull(basic.spec());
            assertEquals(gear.craft().materials(), basic.ingredients());
            assertTrue(gear.craft().coins() > HomesteadGearValue.baseCoins(tier), gear.code());
            for (var input : basic.ingredients()) {
                assertTrue(sources.getOrDefault(input.item(), 10) <= tier, gear.code() + "/" + input.item());
                assertTrue(input.qty() > 0);
            }
            var options = crafting.options(gear, null, tier);
            String choice = options.get("structure").getFirst().item();
            var alternative = crafting.plan(gear, null, tier, Map.of("structure", choice), null, false);
            assertEquals(basic.ingredients().subList(0, 2), alternative.fixed(), gear.code());
            assertEquals(basic.ingredients().getLast().qty(), alternative.spec().materials().getFirst().qty());
        }
    }

    @Test
    void originalAndMergedBowsStayTwoHandedWhileCrossbowsAreFastOneHandedWeapons() {
        Stream.concat(CONTENT.equipment().stream(), CONTENT.mergedGear().stream())
                .filter(gear -> gear.attackType() == AttackType.BOW && HomesteadArsenal.branch(gear) == null)
                .forEach(bow -> {
                    var crossbow = CONTENT.gear(bow.code().replace("BOW", "CROSSBOW"));
                    assertNotNull(crossbow, bow.code());
                    assertTrue(HomesteadArsenal.twoHanded(bow));
                    assertFalse(HomesteadArsenal.twoHanded(crossbow));
                    assertTrue(bow.stat(CombatStat.ATK) > crossbow.stat(CombatStat.ATK));
                    assertTrue(crossbow.stat(CombatStat.ATK_SPEED) > bow.stat(CombatStat.ATK_SPEED));
                    assertTrue(crossbow.stat(CombatStat.CRIT) > bow.stat(CombatStat.CRIT));
                });
    }

    @Test
    void offHandAndCombatStatsMatchTheRoute() {
        for (int level : List.of(25, 50, 75, 100)) {
            var hammer = piece("HAMMER", level);
            var maul = piece("MAUL", level);
            assertEquals(AttackType.BLUNT, hammer.attackType());
            assertFalse(HomesteadArsenal.twoHanded(hammer));
            assertTrue(HomesteadArsenal.twoHanded(maul));
            assertTrue(maul.stat(CombatStat.PIERCE) > hammer.stat(CombatStat.PIERCE));
            assertTrue(HomesteadArsenal.twoHanded(piece("LANCE", level)));
            assertTrue(HomesteadArsenal.twoHanded(piece("GREATSWORD", level)));
            var aim = piece("BOW_AIM", level);
            var volley = piece("BOW_VOLLEY", level);
            assertTrue(aim.stat(CombatStat.SINGLE_DMG) > volley.stat(CombatStat.SINGLE_DMG));
            assertTrue(volley.stat(CombatStat.AREA_DMG) > aim.stat(CombatStat.AREA_DMG));
            var rapid = piece("CROSSBOW_RAPID", level);
            var crit = piece("CROSSBOW_CRIT", level);
            assertTrue(rapid.stat(CombatStat.ATK_SPEED) > crit.stat(CombatStat.ATK_SPEED));
            assertTrue(crit.stat(CombatStat.CRIT) > rapid.stat(CombatStat.CRIT));
            for (var type : AttackType.values()) {
                if (type.group != AttackType.Group.MAGIC) continue;
                var staff = piece("STAFF_" + type, level);
                assertTrue(HomesteadArsenal.twoHanded(staff));
                assertEquals(type, staff.attackType());
                assertTrue(staff.stat(CombatStat.elementAttackOf(type)) > 0);
            }
            assertTrue(piece("PLATE", level).stat(CombatStat.DEF) > piece("RAIDER", level).stat(CombatStat.DEF));
            assertTrue(piece("RAIDER", level).stat(CombatStat.ATK) > 0);
            assertTrue(piece("LIGHT", level).stat(CombatStat.ATK_SPEED) > 0);
            assertTrue(piece("ROBE", level).stat(CombatStat.BUFF_DURATION) > 0);
            assertTrue(piece("MYSTIC", level).stat(CombatStat.MP_REGEN) > 0);
        }
    }

    private static EquipmentDef piece(String branch, int level) {
        return CONTENT.gear("AR_" + branch + "_" + level);
    }
}
