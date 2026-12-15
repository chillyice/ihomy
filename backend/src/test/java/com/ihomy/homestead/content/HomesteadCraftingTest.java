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
    void firstTiersAllowOneSlotAndLaterRecipesKeepTheStrongestMatchingEffect() {
        var tool = content.tool("T_WOOD");
        String early = material("A", 1);
        assertEquals(60, crafting.resolve(null, tool, 1, Map.of("process", early)).effects().getFirst().bp());
        assertThrows(IllegalArgumentException.class, () -> crafting.resolve(null, tool, 1,
                Map.of("structure", early, "process", early)));
        String high = material("A", 7);
        var spec = crafting.resolve(null, tool, 7, Map.of("structure", high, "process", high));
        assertEquals(2, spec.effects().size());
        assertEquals(240, spec.effects().stream().filter(e -> EffectKind.SPEED.equals(e.kind())).findFirst().orElseThrow().bp());
        assertEquals(80, spec.effects().stream().filter(e -> EffectKind.XP.equals(e.kind())).findFirst().orElseThrow().bp());
        assertEquals(2L, spec.materials().stream().filter(m -> high.equals(m.item())).mapToLong(ActionDef.ItemAmount::qty).sum());
        var blade = content.gear("BLADE_OPEN");
        var doubleWood = crafting.resolve(blade, null, 4, Map.of("process", material("A", 4)));
        assertEquals(200, doubleWood.activeStats().get("ATK_SPEED"));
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
