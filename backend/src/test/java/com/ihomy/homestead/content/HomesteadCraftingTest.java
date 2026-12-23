package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadBonus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadCraftingTest {
    private static HomesteadContent content;
    private static HomesteadCrafting crafting;

    @BeforeAll
    static void loadContent() {
        content = new HomesteadContent();
        crafting = content.crafting();
    }

    @Test
    void workwearHasFourMilestonesForEveryCurrentProfession() {
        for (String skill : List.of("WOOD", "FORAGE", "FISHING", "STONE", "RANCH", "FARM",
                "CRAFT", "SMITH", "SEWING", "COOKING", "BREWING", "ALCHEMY", "TRADE",
                "ENHANCE", "STARGAZING", "GEMCUTTING")) {
            for (int tier : List.of(1, 4, 7, 9)) {
                var gear = content.gear("WORK_" + skill + "_" + tier);
                assertNotNull(gear, skill + " T" + tier);
                assertEquals(skill, gear.effects().getFirst().target());
                assertEquals(HomesteadCrafting.BASIC, crafting.blueprintFor(gear.code()).source());
                var dressed = List.of(worn(gear, crafting.resolve(gear, null, tier, Map.of())));
                var working = HomesteadBonus.resolveForSkill(content, skill, 0, 0, dressed, Map.of(), java.util.Set.of());
                var idle = HomesteadBonus.resolveForSkill(content, skill, 0, 0, List.of(), Map.of(), java.util.Set.of());
                assertTrue(working.speedBp() > idle.speedBp(), gear.code());
            }
        }
    }

    @Test
    void lowerTierStillContributesTheSameLineAtReducedStrength() {
        var tool = content.tool("T_WOOD");
        var first = crafting.resolve(null, tool, 4, Map.of("structure", material("A", 1)));
        var fourth = crafting.resolve(null, tool, 4, Map.of("structure", material("A", 4)));
        assertEquals(EffectKind.SPEED, first.effects().getFirst().kind());
        assertEquals(EffectKind.SPEED, fourth.effects().getFirst().kind());
        assertEquals(133, first.effects().getFirst().bp());
        assertEquals(200, fourth.effects().getFirst().bp());
        assertThrows(IllegalArgumentException.class, () -> crafting.resolve(null, tool, 1,
                Map.of("structure", material("A", 4))));
    }

    @Test
    void oneMaterialOnlyAtEveryRankAndHighTierSplitsTheSameBenefit() {
        var tool = content.tool("T_WOOD");
        String early = material("A", 1);
        for (int tier : List.of(1, 4, 7, 9)) {
            assertThrows(IllegalArgumentException.class, () -> crafting.resolve(null, tool, tier,
                    Map.of("structure", early, "process", material("B", 1))));
        }
        String high = material("A", 7);
        var spec = crafting.resolve(null, tool, 7, Map.of("structure", high));
        assertEquals(2, spec.effects().size());
        assertEquals(240, spec.effects().stream().filter(e -> EffectKind.SPEED.equals(e.kind())).findFirst().orElseThrow().bp());
        assertEquals(80, spec.effects().stream().filter(e -> EffectKind.XP.equals(e.kind())).findFirst().orElseThrow().bp());
        assertEquals(1, spec.materials().size());
        assertEquals(Map.of("structure", high), spec.selections());
    }

    @Test
    void toolKeepsItsMainCostChangesOnlyItsChosenMaterialAndChargesForSwitching() {
        for (var tool : content.tools()) {
            for (int tier = 1; tier <= tool.steps().size(); tier++) {
                var defaults = crafting.plan(null, tool, tier, Map.of(), null, false);
                var options = crafting.options(null, tool, tier);
                assertEquals(2, options.values().stream().flatMap(List::stream)
                        .map(HomesteadProductionCatalog.Material::line).distinct().count());
                var original = tool.steps().get(tier - 1).materials().getFirst();
                var fixed = defaults.fixed().getFirst();
                assertEquals(original.qty(), fixed.qty());
                if (java.util.Set.of("WOOD", "FORAGE", "FISHING", "STONE", "RANCH", "FARM").contains(tool.skill())) {
                    var main = content.production().material(fixed.item());
                    assertEquals("MAIN", main.line());
                    assertEquals(tier, main.tier());
                    assertEquals(tool.skill(), main.skill());
                } else assertEquals(original.item(), fixed.item());
                assertEquals(1, defaults.spec().materials().size());
                var alternative = options.get("structure").getLast();
                var swap = crafting.plan(null, tool, tier, Map.of("structure", alternative.item()), defaults.spec(), true);
                assertEquals(defaults.fixed(), swap.fixed());
                assertEquals(defaults.spec().materials().getFirst().qty() * 2, swap.spec().materials().getFirst().qty());
                assertTrue(swap.doubled());
            }
        }
        var tool = content.tool("T_WOOD");
        var first = crafting.plan(null, tool, 1, Map.of("structure", "MULBERRY_BRANCH"), null, false);
        assertEquals(List.of(ActionDef.ItemAmount.of("SMALL_TIMBER", 20),
                ActionDef.ItemAmount.of("MULBERRY_BRANCH", 10)), first.ingredients());
        var next = crafting.plan(null, tool, 2, Map.of(), first.spec(), false);
        assertEquals(Map.of("structure", material("B", 2)), next.spec().selections());
        assertFalse(next.doubled());
        var changeLine = crafting.plan(null, tool, 2, Map.of("structure", material("A", 2)), first.spec(), false);
        assertTrue(changeLine.doubled());
        assertThrows(IllegalArgumentException.class, () -> crafting.plan(content.gear("STRAW_HAT"), null,
                1, Map.of(), null, true));
    }

    @Test
    void foldingBladeChangesOutcomeWithItsStance() {
        var merged = content.gear("BLADE_FOLD");
        var fast = crafting.resolve(content.gear("BLADE_OPEN"), null, 4, Map.of());
        var pierce = crafting.resolve(content.gear("BLADE_GUARD"), null, 4, Map.of());
        var snapshot = crafting.merge(merged, fast, pierce);
        assertEquals("FAST", snapshot.stance());
        assertEquals(List.of("BLADE_OPEN", "BLADE_GUARD"), crafting.blueprintFor(merged.code()).inputs());
        var quick = HomesteadBonus.statsOfInstance(content, worn(merged, snapshot));
        var armored = HomesteadBonus.statsOfInstance(content, worn(merged, snapshot.withStance("PIERCE")));
        assertTrue(quick.getOrDefault("ATK_SPEED", 0) > armored.getOrDefault("ATK_SPEED", 0));
        assertTrue(armored.getOrDefault("PIERCE", 0) > quick.getOrDefault("PIERCE", 0));
    }

    @Test
    void marshBracerSwitchesBetweenReelingAndGuardingTheTool() {
        var merged = content.gear("WATER_WRAP");
        var fast = crafting.resolve(content.gear("REEL_FAST"), null, 4, Map.of());
        var guard = crafting.resolve(content.gear("WATER_GUARD"), null, 4, Map.of());
        var snapshot = crafting.merge(merged, fast, guard);
        assertEquals("REEL", snapshot.stance());
        assertTrue(HomesteadBonus.craftEffects(snapshot, "FISHING", "GATHER").speedBp() > 0);
        assertTrue(snapshot.withStance("GUARD").activeEffects().stream()
                .anyMatch(effect -> EffectKind.WEAR_GUARD.equals(effect.kind()) && effect.bp() > 0));
        assertEquals(0, HomesteadBonus.craftEffects(snapshot, "WOOD", "GATHER").speedBp());
    }

    @Test
    void cookingApronChoiceOnlyAppliesDuringTheChosenStage() {
        var apron = content.gear("WORK_COOKING_4");
        var spec = crafting.resolve(apron, null, 4, Map.of("structure", material("A", 4)));
        var worn = List.of(worn(apron, spec));
        var prep = content.action("P2_FOOD_T4_PREP");
        var mix = content.action("P2_FOOD_T4_MIX");
        assertTrue(HomesteadBonus.resolve(content, prep, 0, worn, Map.of()).speedBp()
                > HomesteadBonus.resolve(content, mix, 0, worn, Map.of()).speedBp());
    }

    @Test
    void oldInventoryCannotPayCurrentRecipes() {
        assertTrue(crafting.retiredItem("WOODEN_BASIN"));
        assertEquals(Map.of("WOODEN_BUCKET", 2L),
                crafting.ingredientCosts(Map.of("WOODEN_BASIN", 2L),
                        List.of(ActionDef.ItemAmount.of("WOODEN_BUCKET", 2)), 1));
    }

    @Test
    void retiredAuxiliaryIntermediatesConvertBackToRawAuxiliaryMaterials() {
        assertEquals(ActionDef.ItemAmount.of("JUTE", 4), crafting.renamedStock("JUTE_CLOTH"));
        assertEquals(ActionDef.ItemAmount.of("KOZO_BARK", 3), crafting.renamedStock("KOZO_SILK"));
        assertEquals(ActionDef.ItemAmount.of("GINKGO_WOOD", 2), crafting.renamedStock("GINKGO_BOARD"));
        assertEquals(ActionDef.ItemAmount.of("OBSIDIAN", 2), crafting.renamedStock("OBSIDIAN_IRON"));
        assertEquals(ActionDef.ItemAmount.of("SPIRIT_RICE", 3), crafting.renamedStock("SPIRIT_RICE_FLOUR"));
        assertEquals(Map.of("JUTE", 8L), crafting.ingredientCosts(Map.of("JUTE_CLOTH", 2L),
                List.of(ActionDef.ItemAmount.of("JUTE_CLOTH", 2)), 1));
    }

    @Test
    void retiredIngredientKeepsTheOldRecipeReachable() {
        var amount = ActionDef.ItemAmount.of("AGED_CHEESE", 2);
        var replacement = crafting.replacementIngredient(amount);
        assertNotEquals(amount.item(), replacement.item());
        assertEquals(amount.qty(), replacement.qty());
        assertTrue(content.production().foodChains().stream().anyMatch(chain -> chain.item().equals(replacement.item())));
    }

    private HomesteadBonus.WornGear worn(EquipmentDef gear, HomesteadCrafting.Spec spec) {
        return new HomesteadBonus.WornGear(gear.code(), "COMMON", 0, List.of(), "", 0, List.of(), spec);
    }

    private String material(String line, int tier) {
        return content.production().materials().stream().filter(m -> m.line().equals(line) && m.tier() == tier)
                .findFirst().orElseThrow().item();
    }
}
