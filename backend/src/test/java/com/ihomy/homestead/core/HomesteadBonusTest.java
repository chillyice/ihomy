package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.GearSetDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 加成聚合:工具只作用于自己的技能、装备强化每级 +30%((10+3n)/10)、装备/场地按目标类别过滤、
 * 离线上限与卖价为全局项、概率类封顶、buff 按时段与类别叠加。
 */
class HomesteadBonusTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final long NOW = 1_700_000_000_000L;

    @Test
    void previewSourcesSumToSettlementWithTheSameCapsAndBuffs() {
        var action = CONTENT.action("PICK_TWIG");
        var gear = List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 10));
        var buildings = Map.of("WAREHOUSE", 5);
        var buffs = List.of(new HomesteadBonus.BuffSpan("SPEED", "ALL", 50_000, NOW + 1000));
        var rows = new java.util.LinkedHashMap<String,HomesteadBonus.Bonus>();
        rows.put("GEAR", HomesteadBonus.resolve(CONTENT, action, 0, gear, Map.of()));
        rows.put("TOOL", HomesteadBonus.resolve(CONTENT, action, 9, 20, List.of(), Map.of(), java.util.Set.of()));
        rows.put("BUILDING", HomesteadBonus.resolve(CONTENT, action, 0, List.of(), buildings));
        rows.put("BUFF", HomesteadBonus.withBuffs(HomesteadBonus.NONE, action.skill(), "GATHER", buffs, NOW));
        var expected = HomesteadBonus.withBuffs(HomesteadBonus.resolve(CONTENT, action, 9, 20,
                gear, buildings, java.util.Set.of()), action.skill(), "GATHER", buffs, NOW);
        var sum = HomesteadBonus.breakdown(rows).values().stream().reduce(HomesteadBonus.NONE, HomesteadBonus.Bonus::plus);
        assertEquals(expected, sum);
        assertEquals(HomesteadConst.MAX_SPEED_BONUS_BP, sum.speedBp());
    }

    @Test
    void toolOnlyAppliesToItsOwnSkill() {
        // 一技能一件:3 阶 = 每阶 +400bp × 3,取的是动作所属技能那件
        assertEquals("T_WOOD", CONTENT.toolForAction(CONTENT.action("PICK_TWIG")).code());
        assertEquals("T_RANCH", CONTENT.toolForAction(CONTENT.action("MILK_GOAT")).code());
        HomesteadBonus.Bonus own = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("PICK_TWIG"), 3, List.of(), Map.of());
        assertEquals(1200, own.speedBp());
    }

    @Test
    void gearEnhanceScalesByStep() {
        HomesteadBonus.Bonus plain = HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_TWIG"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 0)), Map.of());
        assertEquals(150, plain.speedBp());
        // 普通装备 +5 为 1.36 倍
        HomesteadBonus.Bonus strong = HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_TWIG"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 5)), Map.of());
        assertEquals(204, strong.speedBp());
        // 超过上限按上限算(enhance.json 10 级 → (10+3×10)/10 = 4.0×)
        HomesteadBonus.Bonus clamped = HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_TWIG"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 99)), Map.of());
        assertEquals(600, clamped.speedBp());
    }

    @Test
    void gearTargetFiltersBySkillKind() {
        List<HomesteadBonus.WornGear> apron = List.of(HomesteadBonus.WornGear.plain("CLOTH_APRON", 0));
        assertEquals(250, HomesteadBonus.resolve(CONTENT, CONTENT.action("COOK_RICE"), 0, apron, Map.of())
                .speedBp());
        assertEquals(0, HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_TWIG"), 0, apron, Map.of())
                .speedBp());
    }

    @Test
    void qualityMultipliesBlueprintValue() {
        // 羊毛披风 牧场速度 250,稀有品质(12500) → 312
        HomesteadBonus.WornGear fine = new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 0, List.of());
        assertEquals(312, HomesteadBonus.resolve(CONTENT, CONTENT.action("MILK_GOAT"), 0, List.of(fine), Map.of())
                .speedBp());
        HomesteadBonus.WornGear epic = new HomesteadBonus.WornGear("WOOL_CLOAK", "EPIC", 0, List.of());
        assertEquals(362, HomesteadBonus.resolve(CONTENT, CONTENT.action("MILK_GOAT"), 0, List.of(epic), Map.of())
                .speedBp());
    }

    @Test
    void skillCodeTargetOnlyAffectsThatSkill() {
        // 羊毛披风只加 RANCH,木作与采集都不该吃
        List<HomesteadBonus.WornGear> cloak = List.of(HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        assertEquals(250, HomesteadBonus.resolve(CONTENT, CONTENT.action("MILK_GOAT"), 0, cloak, Map.of())
                .speedBp());
        assertEquals(0, HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_TWIG"), 0, cloak, Map.of())
                .speedBp(), "定向到别的技能不应生效");
    }

    @Test
    void affixesAddWithoutEnhanceScaling() {
        List<HomesteadBonus.Affix> affixes = List.of(
                new HomesteadBonus.Affix("SPEED", "ALL", 120),
                new HomesteadBonus.Affix("XP", "RANCH", 80),
                new HomesteadBonus.Affix("XP", "FARM", 999));
        HomesteadBonus.WornGear gear = new HomesteadBonus.WornGear("WOOL_CLOAK", "FINE", 5, affixes);
        HomesteadBonus.Bonus bonus = HomesteadBonus.resolve(CONTENT, CONTENT.action("MILK_GOAT"), 0,
                List.of(gear), Map.of());
        // 配件 +5 为 2.8 倍，词缀仍全额相加
        assertEquals(770 + 120, bonus.speedBp());
        assertEquals(80, bonus.xpBp(), "只命中 RANCH 的词缀");
    }

    @Test
    void setsCountPiecesAndStackTiers() {
        List<HomesteadBonus.WornGear> two = List.of(
                HomesteadBonus.WornGear.plain("STRAW_HAT", 0),
                HomesteadBonus.WornGear.plain("CLOTH_APRON", 0));
        // 战斗套按成员名单同时计数(两件都在猎风名单里),但 3 件才触发档位
        assertEquals(Map.of("GROVE", 2, "HUNT", 1), HomesteadBonus.setCounts(CONTENT, two));
        // 林间 2 件:采集速度 +300。草帽对全部动作 +150,围裙只给加工 +250
        assertEquals(450, HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_BERRY"), 0, two, Map.of())
                .speedBp(), "捡野莓应吃到林间 2 件的采集速度");
        assertEquals(400, HomesteadBonus.resolve(CONTENT, CONTENT.action("COOK_RICE"), 0, two, Map.of())
                .speedBp(), "加工动作只吃两件蓝本自身加成,不该吃采集套装");

        List<HomesteadBonus.WornGear> six = List.of(
                HomesteadBonus.WornGear.plain("STRAW_HAT", 0),
                HomesteadBonus.WornGear.plain("CLOTH_APRON", 0),
                HomesteadBonus.WornGear.plain("LINEN_SLEEVES", 0),
                HomesteadBonus.WornGear.plain("CLOTH_SHOES", 0),
                HomesteadBonus.WornGear.plain("PINE_CHARM", 0),
                HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        HomesteadBonus.Bonus full = HomesteadBonus.resolve(CONTENT, CONTENT.action("PICK_BERRY"), 0, six, Map.of());
        assertEquals(400, full.rareBp(), "林间 6 件应给采集稀有 +400");
        // 林间 2/4/6 三档 + 猎风 3 件档(围裙/松木坠/羊毛披风三件在成员名单里)
        assertEquals(4, HomesteadBonus.setSteps(CONTENT, six).size(), "林间三档全生效、猎风 3 件档也激活");
        assertEquals(1, HomesteadBonus.setSteps(CONTENT, two).size(), "两件只到林间 2 件档,猎风还没到 3 件");
    }

    @Test
    void powerGrowsWithQualityAndEnhance() {
        List<HomesteadBonus.WornGear> plus0 = List.of(HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        assertEquals(3, HomesteadBonus.powerOf(CONTENT, plus0));
        List<HomesteadBonus.WornGear> rare5 = List.of(
                new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 5, List.of()));
        assertEquals(8, HomesteadBonus.powerOf(CONTENT, rare5));
        assertEquals(0, HomesteadBonus.powerOf(CONTENT, List.of()));
    }

    @Test
    void buildingsAccumulatePerLevel() {
        Map<String, Integer> levels = Map.of("LUMBER_YARD", 5, "WELL", 2);
        HomesteadBonus.Bonus wood = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("PICK_TWIG"), 0, List.of(), levels);
        assertEquals(1250 + 240, wood.speedBp());
        // 7 级场地整体再给 +7bp 经验与稀有(每级 1bp)
        assertEquals(900 + 7, wood.xpBp());
        assertEquals(7, wood.rareBp());
        HomesteadBonus.Bonus cook = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("COOK_RICE"), 0, List.of(), levels);
        assertEquals(240, cook.speedBp());
        assertEquals(7, cook.xpBp());
    }

    @Test
    void sevenDimensionBuildingsRaiseLevelAndXpShareOnlyForTheirDimension() {
        Map<String, Integer> levels = Map.of("VITALITY", 3, "MELEE", 10);
        assertEquals(Map.of("VITALITY", 3, "MELEE", 10), HomesteadBonus.professionLevelBonus(CONTENT, levels));
        assertEquals(Map.of("VITALITY", 60, "MELEE", 200), HomesteadBonus.professionXpBp(CONTENT, levels));
        Map<String, Integer> over = Map.of("VITALITY", 99);
        assertEquals(Map.of("VITALITY", 10), HomesteadBonus.professionLevelBonus(CONTENT, over), "加成按场地满级封顶");
        assertEquals(Map.of("VITALITY", 200), HomesteadBonus.professionXpBp(CONTENT, over));
    }

    @Test
    void globalEffectsApplyWithoutAction() {
        Map<String, Integer> levels = Map.of("GRANARY", 2, "DRYING_YARD", 3);
        HomesteadBonus.Bonus idle = HomesteadBonus.resolve(CONTENT, null, 0, List.of(), levels);
        assertEquals(4, idle.extraCapHours());
        assertEquals(HomesteadConst.OFFLINE_CAP_MS + 4L * 3600_000L, idle.capMs());
        assertEquals(450, idle.sellBonusBp());
        assertEquals(1045, idle.sellCoins(1000));
    }

    @Test
    void chanceAndSpeedAreCapped() {
        HomesteadBonus.Bonus wild = new HomesteadBonus.Bonus(99_999, 99_999, 99_999, 99_999, 99_999, 0L, 0);
        HomesteadBonus.Bonus capped = wild.capped();
        assertEquals(HomesteadConst.MAX_SPEED_BONUS_BP, capped.speedBp());
        assertEquals(HomesteadConst.MAX_XP_BONUS_BP, capped.xpBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.yieldBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.rareBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.efficiencyBp());
    }

    @Test
    void buffsJoinOnlyWhenActiveAndMatchingTarget() {
        List<HomesteadBonus.BuffSpan> buffs = List.of(
                new HomesteadBonus.BuffSpan("SPEED", "ALL", 1000, NOW + 60_000),
                new HomesteadBonus.BuffSpan("XP", "GATHER", 500, NOW + 60_000),
                new HomesteadBonus.BuffSpan("RARE", "ALL", 300, NOW - 1));
        HomesteadBonus.Bonus gather = HomesteadBonus.withBuffs(HomesteadBonus.NONE, "FORAGE", "GATHER", buffs, NOW);
        assertEquals(1000, gather.speedBp());
        assertEquals(500, gather.xpBp());
        assertEquals(0, gather.rareBp(), "过期 buff 不应生效");
        HomesteadBonus.Bonus process = HomesteadBonus.withBuffs(HomesteadBonus.NONE, "COOKING", "PROCESS", buffs, NOW);
        assertEquals(1000, process.speedBp());
        assertEquals(0, process.xpBp(), "GATHER 经验 buff 不应作用到加工");
        // 增幅道具按技能码定向:只作用于本技能动作
        List<HomesteadBonus.BuffSpan> perSkill = List.of(
                new HomesteadBonus.BuffSpan("SPEED", "ALCHEMY", 1200, NOW + 60_000));
        assertEquals(1200, HomesteadBonus.withBuffs(HomesteadBonus.NONE, "ALCHEMY", "REFINE", perSkill, NOW).speedBp());
        assertEquals(0, HomesteadBonus.withBuffs(HomesteadBonus.NONE, "SMITH", "REFINE", perSkill, NOW).speedBp());
    }

    @Test
    void attrsSplitRebuildsPowerExactly() {
        int[] powers = {0, 1, 2, 3, 5, 8, 13, 21, 34};
        for (String slot : HomesteadConst.GEAR_FAMILIES) {
            for (int power : powers) {
                EquipmentDef.Attrs attrs = HomesteadBonus.splitPower(power, HomesteadBonus.slotWeights(slot));
                assertEquals(power, attrs.power(), "三维折算应守恒:" + slot + "/" + power);
            }
        }
        // 实例口径:品质/强化先折进战力,再按同一战力拆三维,总和回到穿戴战力
        List<HomesteadBonus.WornGear> worn = List.of(
                new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 5, List.of()),
                HomesteadBonus.WornGear.plain("STRAW_HAT", 0));
        EquipmentDef.Attrs attrs = HomesteadBonus.attrsOf(CONTENT, worn);
        assertEquals(HomesteadBonus.powerOf(CONTENT, worn), attrs.power(), "穿戴三维总和应等于穿戴战力");
    }

    @Test
    void refineMovesPowerBandAndSplitsByRefinedWeights() {
        HomesteadBonus.WornGear plain = new HomesteadBonus.WornGear("WOOL_CLOAK", "COMMON", 0, List.of(), "");
        assertEquals(3, HomesteadBonus.powerOf(CONTENT, List.of(plain)));
        // 战力档 95%:3 × 0.95 = 2.85 → 2(向下取整)
        HomesteadBonus.WornGear low = new HomesteadBonus.WornGear(
                "WOOL_CLOAK", "COMMON", 0, List.of(), "3000:3000:4000:9500");
        assertEquals(2, HomesteadBonus.powerOf(CONTENT, List.of(low)));
        // 洗练只改三维权重时战力不动(FOREST_CROWN 蓝本 14)
        HomesteadBonus.WornGear reshaped = new HomesteadBonus.WornGear(
                "FOREST_CROWN", "COMMON", 0, List.of(), "6000:2000:2000:10000");
        assertEquals(14, HomesteadBonus.powerOf(CONTENT, List.of(reshaped)));
        EquipmentDef.Attrs attrs = HomesteadBonus.attrsOfInstance(CONTENT, reshaped);
        assertEquals(14, attrs.power());
        assertTrue(attrs.atk() * 3 > attrs.def() * 2 && attrs.atk() * 3 > attrs.hp() / 5,
                "攻权 6000 时战力应主要落在攻击上");
        assertTrue(!HomesteadBonus.Refine.parse("5000:2000").applied(), "残缺串按未洗练处理");
        assertEquals("5000:2000:3000:10500", new HomesteadBonus.Refine(5000, 2000, 3000, 10500).format());
    }

    @Test
    void battleSetsOverlapFamilySetsAndCrownBoostsEffects() {
        List<HomesteadBonus.WornGear> worn = List.of(
                HomesteadBonus.WornGear.plain("FOREST_CROWN", 0),
                HomesteadBonus.WornGear.plain("THORN_GLOVES", 0),
                HomesteadBonus.WornGear.plain("TRAVEL_BOOTS", 0),
                HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0),
                HomesteadBonus.WornGear.plain("FISH_BONE_NECKLACE", 0),
                HomesteadBonus.WornGear.plain("PEBBLE_PADS", 0));
        Map<String, Integer> counts = HomesteadBonus.setCounts(CONTENT, worn);
        assertEquals(6, counts.get("HUNT"), "战斗套按成员名单计件");
        assertEquals(3, counts.get("GROVE"), "同一批件仍计入家族套");
        assertEquals(2, counts.get("WAYFARER"));
        // 未加冕:猎风 3 件档 POWER 400 + 6 件档 POWER 900 / SPEED 200
        HomesteadBonus.Bonus plain = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("PICK_BERRY"), 0, worn, Map.of());
        HomesteadBonus.Bonus crowned = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("PICK_BERRY"), 0, worn, Map.of(), java.util.Set.of("HUNT"));
        assertEquals(plain.powerBp() + 650, crowned.powerBp(), "加冕后 400/900 档变 600/1350");
        assertEquals(plain.speedBp() + 100, crowned.speedBp(), "加冕后 6 件档速度 200 → 300");
        GearSetDef hunt = CONTENT.gearSet("HUNT");
        assertEquals(3, hunt.crownedSteps().get(0).pieces());
        assertEquals(9, hunt.crownedSteps().get(hunt.crownedSteps().size() - 1).pieces());
        assertEquals(9, HomesteadConst.CROWN_SET_PIECES);
    }

    @Test
    void plusMergesEveryDimension() {
        HomesteadBonus.Bonus a = new HomesteadBonus.Bonus(100, 200, 300, 400, 500, 50L, 1);
        HomesteadBonus.Bonus b = new HomesteadBonus.Bonus(1, 2, 3, 4, 5, 5L, 2);
        HomesteadBonus.Bonus sum = a.plus(b);
        assertEquals(101, sum.speedBp());
        assertEquals(202, sum.xpBp());
        assertEquals(303, sum.yieldBp());
        assertEquals(404, sum.rareBp());
        assertEquals(505, sum.efficiencyBp());
        assertEquals(55, sum.sellBonusBp());
        assertEquals(3, sum.extraCapHours());
        assertTrue(sum.plus(null) == sum);
    }
}
