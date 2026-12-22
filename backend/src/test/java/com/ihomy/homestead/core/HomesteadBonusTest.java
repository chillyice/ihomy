package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.EffectKind;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.GearSetDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        var action = CONTENT.action("G2_WOOD_T1_A");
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
        assertEquals("T_WOOD", CONTENT.toolForAction(CONTENT.action("G2_WOOD_T1_A")).code());
        assertEquals("T_RANCH", CONTENT.toolForAction(CONTENT.action("G2_RANCH_T1_MAIN")).code());
        HomesteadBonus.Bonus own = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("G2_WOOD_T1_A"), 3, List.of(), Map.of());
        assertEquals(1200, own.speedBp());
    }

    @Test
    void gearEnhanceScalesByStep() {
        // 第四轮工作线收窄后草帽只给采集(FORAGE),换用采莓动作验证强化倍率
        HomesteadBonus.Bonus plain = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 0)), Map.of());
        assertEquals(150, plain.speedBp());
        // 普通装备 +5 为 1.36 倍
        HomesteadBonus.Bonus strong = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 5)), Map.of());
        assertEquals(204, strong.speedBp());
        // 超过上限按上限算(enhance.json 10 级 → (10+3×10)/10 = 4.0×)
        HomesteadBonus.Bonus clamped = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0,
                List.of(HomesteadBonus.WornGear.plain("STRAW_HAT", 99)), Map.of());
        assertEquals(600, clamped.speedBp());
    }

    @Test
    void gearTargetFiltersBySkillKind() {
        List<HomesteadBonus.WornGear> apron = List.of(HomesteadBonus.WornGear.plain("CLOTH_APRON", 0));
        assertEquals(250, HomesteadBonus.resolve(CONTENT, CONTENT.action("P2_FOOD_T1_FINISH_1"), 0, apron, Map.of())
                .speedBp());
        assertEquals(0, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_WOOD_T1_A"), 0, apron, Map.of())
                .speedBp());
    }

    @Test
    void qualityMultipliesBlueprintValue() {
        // 羊毛披风 牧场速度 250,稀有品质(12500) → 312
        HomesteadBonus.WornGear fine = new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 0, List.of());
        assertEquals(312, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_RANCH_T1_MAIN"), 0, List.of(fine), Map.of())
                .speedBp());
        HomesteadBonus.WornGear epic = new HomesteadBonus.WornGear("WOOL_CLOAK", "EPIC", 0, List.of());
        assertEquals(362, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_RANCH_T1_MAIN"), 0, List.of(epic), Map.of())
                .speedBp());
    }

    @Test
    void skillCodeTargetOnlyAffectsThatSkill() {
        // 羊毛披风只加 RANCH,木作与采集都不该吃
        List<HomesteadBonus.WornGear> cloak = List.of(HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        assertEquals(250, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_RANCH_T1_MAIN"), 0, cloak, Map.of())
                .speedBp());
        assertEquals(0, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_WOOD_T1_A"), 0, cloak, Map.of())
                .speedBp(), "定向到别的技能不应生效");
    }

    @Test
    void affixesAddWithoutEnhanceScaling() {
        List<HomesteadBonus.Affix> affixes = List.of(
                new HomesteadBonus.Affix("SPEED", "ALL", 120),
                new HomesteadBonus.Affix("XP", "RANCH", 80),
                new HomesteadBonus.Affix("XP", "FARM", 999));
        HomesteadBonus.WornGear gear = new HomesteadBonus.WornGear("WOOL_CLOAK", "FINE", 5, affixes);
        HomesteadBonus.Bonus bonus = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_RANCH_T1_MAIN"), 0,
                List.of(gear), Map.of());
        // 配件 +5 为 2.8 倍，词缀仍全额相加
        assertEquals(770 + 120, bonus.speedBp());
        assertEquals(80, bonus.xpBp(), "只命中 RANCH 的词缀");
    }

    @Test
    void setsCountBySchoolAndFamilyAndNoLongerCarryLifeEffects() {
        List<HomesteadBonus.WornGear> two = List.of(
                HomesteadBonus.WornGear.plain("STRAW_HAT", 0),
                HomesteadBonus.WornGear.plain("CLOTH_APRON", 0));
        // 两件都是 COMMON:按穿戴家族计入磐石套,3 件才触发档位
        assertEquals(Map.of("BASTION", 2), HomesteadBonus.setCounts(CONTENT, two));
        assertEquals(0, HomesteadBonus.setSteps(CONTENT, two).size(), "护具套 3 件才触发");
        // 套装效果已下线,生活速度只来自蓝本自身:草帽已收窄到采集 +150,围裙只给加工 +250
        assertEquals(150, HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0, two, Map.of())
                .speedBp(), "采集动作只吃草帽的 +150");
        assertEquals(250, HomesteadBonus.resolve(CONTENT, CONTENT.action("P2_FOOD_T1_FINISH_1"), 0, two, Map.of())
                .speedBp(), "加工动作只吃围裙 +250(草帽不再跨技能)");

        // 9 件近战流派件(武器也算)按 school 计入破军
        List<HomesteadBonus.WornGear> melee = CONTENT.equipment().stream()
                .filter(gear -> "MELEE".equals(gear.school()) && gear.hasStats())
                .limit(9)
                .map(gear -> HomesteadBonus.WornGear.plain(gear.code(), 0))
                .toList();
        assertEquals(9, HomesteadBonus.setCounts(CONTENT, melee).get("VANGUARD"));
        List<GearSetDef.SetStep> steps = HomesteadBonus.setSteps(CONTENT, melee);
        assertEquals(3, steps.size(), "破军 3/6/9 三档全生效");
        assertEquals(120, steps.get(0).stats().get("ATK_MELEE"));
        assertEquals(300, steps.get(0).stats().get("BLOCK"));

        // 七件护具凑满磐石 3/6 两档
        List<HomesteadBonus.WornGear> armor = armorOfTier(true);
        List<GearSetDef.SetStep> bastion = HomesteadBonus.setSteps(CONTENT, armor);
        assertEquals(2, bastion.size(), "磐石 3/6 两档");
        int[] stats = HomesteadBonus.combatStats(CONTENT, armor);
        assertTrue(stats[CombatStat.DEF.ordinal()] >= 200, "磐石 6 件档要折进 DEF");
        assertTrue(stats[CombatStat.HP.ordinal()] >= 2200, "磐石 6 件档要折进 HP");
        // 套装表按九档口径书写:1 级七件护具只吃 4% 档位预算,不会直接满额
        int[] lowStats = HomesteadBonus.combatStats(CONTENT, armorOfTier(false));
        assertTrue(lowStats[CombatStat.DEF.ordinal()] < stats[CombatStat.DEF.ordinal()],
                "低档套装的属性要按档位预算缩小");
    }

    /** 七件磐石护具:top=true 取各部位最高档蓝本,false 取最低档 */
    private static List<HomesteadBonus.WornGear> armorOfTier(boolean top) {
        return CONTENT.equipment().stream()
                .filter(gear -> "COMMON".equals(gear.school()) && gear.hasStats())
                .filter(gear -> java.util.Set.of("HEAD", "BODY", "SHOULDER", "HANDS", "FEET", "WAIST", "CLOAK")
                        .contains(gear.slot()))
                .collect(java.util.stream.Collectors.toMap(EquipmentDef::slot, gear -> gear,
                        (a, b) -> (top ? a.requireLevel() >= b.requireLevel() : a.requireLevel() <= b.requireLevel()) ? a : b))
                .values().stream()
                .map(gear -> HomesteadBonus.WornGear.plain(gear.code(), 0))
                .toList();
    }

    @Test
    void powerGrowsWithQualityAndEnhance() {
        List<HomesteadBonus.WornGear> plus0 = List.of(HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        assertEquals(CONTENT.gear("WOOL_CLOAK").statPower(), HomesteadBonus.powerOf(CONTENT, plus0));
        assertTrue(HomesteadBonus.powerOf(CONTENT, plus0) > 0);
        List<HomesteadBonus.WornGear> rare5 = List.of(
                new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 5, List.of()));
        assertTrue(HomesteadBonus.powerOf(CONTENT, rare5) > HomesteadBonus.powerOf(CONTENT, plus0),
                "品质与强化应抬高实例战力");
        assertEquals(0, HomesteadBonus.powerOf(CONTENT, List.of()));
        EquipmentDef carry = CONTENT.equipment().stream().filter(gear -> !gear.hasStats()).findFirst().orElseThrow();
        assertEquals(0, HomesteadBonus.instancePower(CONTENT, HomesteadBonus.WornGear.plain(carry.code(), 0)),
                "行囊/任务孤品不计战力");
    }

    @Test
    void buildingsAccumulatePerLevel() {
        Map<String, Integer> levels = Map.of("LUMBER_YARD", 5, "WELL", 2);
        HomesteadBonus.Bonus wood = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("G2_WOOD_T1_A"), 0, List.of(), levels);
        assertEquals(1250 + 240, wood.speedBp());
        // 7 级场地整体再给 +7bp 经验与稀有(每级 1bp)
        assertEquals(900 + 7, wood.xpBp());
        assertEquals(7, wood.rareBp());
        HomesteadBonus.Bonus cook = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("P2_FOOD_T1_FINISH_1"), 0, List.of(), levels);
        assertEquals(240, cook.speedBp());
        assertEquals(7, cook.xpBp());
    }

    @Test
    void venueBonusesOnlyAffectOwnSkillAndEveryVenueGivesSmallGlobalBonus() {
        Map<String, Integer> levels = Map.of(
                "LUMBER_YARD", 4, "HERB_SHED", 3, "CONVERT_STAND", 5, "TRADE_OFFICE", 3);
        HomesteadBonus.Bonus wood = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("G2_WOOD_T1_A"), 0, List.of(), levels);
        // 木料场 4 级只作用于拾柴，不叠加采药棚；所有场地等级合计 15 级仍给全局 +15bp 经验/稀有
        assertEquals(4 * 250, wood.speedBp());
        assertEquals(4 * 180 + 15, wood.xpBp());
        assertEquals(15, wood.rareBp());
        HomesteadBonus.Bonus forage = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0, List.of(), levels);
        assertEquals(3 * 250, forage.speedBp());
        assertEquals(3 * 180 + 15, forage.xpBp());
        assertEquals(15, forage.rareBp());
        HomesteadBonus.Bonus cook = HomesteadBonus.resolve(
                CONTENT, CONTENT.action("P2_FOOD_T1_FINISH_1"), 0, List.of(), levels);
        assertEquals(0, cook.speedBp(), "没有灶房时其他技能场地不给速度");
        assertEquals(15, cook.xpBp(), "没有本技能场地仍有全场等级全局小额经验");
        assertEquals(15, cook.rareBp());
    }

    @Test
    void serviceVenuesMatchTheirOwnOperationInsteadOfSharedServiceSkill() {
        Map<String, Integer> tradeLevels = Map.of("CONVERT_STAND", 5, "TRADE_OFFICE", 3);
        HomesteadBonus.Bonus convert = HomesteadBonus.resolveForSkill(
                CONTENT, "CONVERT", 0, 0, List.of(), tradeLevels, java.util.Set.of());
        assertEquals(5 * 250, convert.speedBp(), "换物台只给换物，不叠加商号");
        assertEquals(5 * 180 + 8, convert.xpBp());
        assertEquals(5 * 150, convert.efficiencyBp());
        assertEquals(0, convert.sellBonusBp(), "商号的卖价效果不应作用到换物");
        HomesteadBonus.Bonus trade = HomesteadBonus.resolveForSkill(
                CONTENT, "TRADE", 0, 0, List.of(), tradeLevels, java.util.Set.of());
        assertEquals(3 * 250, trade.speedBp(), "商号只给换钱，不叠加换物台");
        assertEquals(3 * 180 + 8, trade.xpBp());
        assertEquals(3 * 100, trade.sellBonusBp());
        assertEquals(0, trade.efficiencyBp());

        Map<String, Integer> enhanceLevels = Map.of("SALVAGE_SHED", 4, "QUENCH_ROOM", 2);
        HomesteadBonus.Bonus salvage = HomesteadBonus.resolveForSkill(
                CONTENT, "SALVAGE", 0, 0, List.of(), enhanceLevels, java.util.Set.of());
        assertEquals(4 * 250, salvage.speedBp(), "拆解棚只给拆解，不叠加淬火间");
        assertEquals(4 * 180 + 6, salvage.xpBp());
        assertEquals(4 * 200, salvage.saveBp());
        assertEquals(0, salvage.efficiencyBp());
        HomesteadBonus.Bonus enhance = HomesteadBonus.resolveForSkill(
                CONTENT, "ENHANCE", 0, 0, List.of(), enhanceLevels, java.util.Set.of());
        assertEquals(2 * 250, enhance.speedBp(), "淬火间只给强化，不叠加拆解棚");
        assertEquals(2 * 180 + 6, enhance.xpBp());
        assertEquals(2 * 200, enhance.efficiencyBp());
        assertEquals(0, enhance.saveBp());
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
        HomesteadBonus.Bonus wild = new HomesteadBonus.Bonus(99_999, 99_999, 99_999, 99_999, 99_999, 99_999, 0L, 0);
        HomesteadBonus.Bonus capped = wild.capped();
        assertEquals(HomesteadConst.MAX_SPEED_BONUS_BP, capped.speedBp());
        assertEquals(HomesteadConst.MAX_XP_BONUS_BP, capped.xpBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.yieldBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.rareBp());
        assertEquals(HomesteadConst.MAX_CHANCE_BP, capped.saveBp());
        assertEquals(HomesteadConst.MAX_EFFICIENCY_BP, capped.efficiencyBp(), "效率可超过 100%,单独封顶");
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
    void rareGuaranteeOnlyCoversItsOwnSkillWhileActive() {
        List<HomesteadBonus.BuffSpan> buffs = List.of(
                new HomesteadBonus.BuffSpan(EffectKind.RARE_GUARANTEE, "WOOD", 10_000, NOW + 60_000));
        assertTrue(HomesteadBonus.guaranteesRare(buffs, "WOOD", "GATHER", NOW));
        assertFalse(HomesteadBonus.guaranteesRare(buffs, "FORAGE", "GATHER", NOW), "引子按技能码定向");
        assertFalse(HomesteadBonus.guaranteesRare(buffs, "WOOD", "GATHER", NOW + 60_000), "到期即失效");
        assertFalse(HomesteadBonus.guaranteesRare(List.of(), "WOOD", "GATHER", NOW));
        // 八维 RARE 只是概率加成(封顶 +50%),不算「必出」
        assertFalse(HomesteadBonus.guaranteesRare(List.of(
                new HomesteadBonus.BuffSpan(EffectKind.RARE, "WOOD", 10_000, NOW + 60_000)),
                "WOOD", "GATHER", NOW));
    }

    @Test
    void gearStatsAggregateEveryBlueprintEntryAndClampBp() {
        int[] stats = HomesteadBonus.gearStats(CONTENT, HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        assertEquals(36, stats[CombatStat.MP.ordinal()]);
        assertEquals(7, stats[CombatStat.DEF_MAGIC.ordinal()]);
        assertEquals(72, stats[CombatStat.RES_FIRE.ordinal()]);
        // 多件叠加与面板视图同口径
        List<HomesteadBonus.WornGear> worn = List.of(
                new HomesteadBonus.WornGear("WOOL_CLOAK", "RARE", 5, List.of()),
                HomesteadBonus.WornGear.plain("STRAW_HAT", 0));
        Map<String, Integer> view = HomesteadBonus.statsOf(CONTENT, worn);
        assertEquals(HomesteadBonus.powerOf(CONTENT, worn), CombatStat.powerOf(HomesteadBonus.combatStats(CONTENT, worn)));
        assertTrue(view.get("HP") >= 60, "草帽的生命应计入面板");
        assertTrue(view.values().stream().allMatch(value -> value > 0), "面板只列非零项");
        // bp 属性读取时夹上限:暴击塞 9000 只保留 7500
        int[] crit = CombatStat.zeros();
        crit[CombatStat.CRIT.ordinal()] = 9000;
        assertEquals(7500, CombatStat.values()[CombatStat.CRIT.ordinal()].clamp(crit[CombatStat.CRIT.ordinal()]));
    }

    @Test
    void refineScalesEveryStatAndBoostsTheFocus() {
        int[] plain = HomesteadBonus.gearStats(CONTENT, HomesteadBonus.WornGear.plain("WOOL_CLOAK", 0));
        int[] low = HomesteadBonus.gearStats(CONTENT, new HomesteadBonus.WornGear(
                "WOOL_CLOAK", "COMMON", 0, List.of(), "EMPTY:9500"));
        assertTrue(low[CombatStat.MP.ordinal()] < plain[CombatStat.MP.ordinal()], "95% 战力档应压平所有属性");
        int[] focused = HomesteadBonus.gearStats(CONTENT, new HomesteadBonus.WornGear(
                "WOOL_CLOAK", "COMMON", 0, List.of(), "MP:9500"));
        assertTrue(focused[CombatStat.MP.ordinal()] > low[CombatStat.MP.ordinal()], "焦点属性额外 +10%");
        // 旧四段串只取战力档,不设焦点;坏串按未洗练处理
        HomesteadBonus.Refine legacy = HomesteadBonus.Refine.parse("3000:3000:4000:9500");
        assertTrue(legacy.applied());
        assertEquals("", legacy.focus());
        assertEquals(9500, legacy.powerBp());
        assertTrue(!HomesteadBonus.Refine.parse("5000:2000").applied(), "残缺串按未洗练处理");
        assertEquals("CRIT:10500", new HomesteadBonus.Refine("CRIT", 10500).format());
        assertEquals("EMPTY:10000", new HomesteadBonus.Refine("", HomesteadConst.BP_BASE).format());
    }

    @Test
    void crownedBattleSetsBoostStepsAndFoldStats() {
        List<HomesteadBonus.WornGear> worn = CONTENT.equipment().stream()
                .filter(gear -> "MELEE".equals(gear.school()) && gear.hasStats())
                .limit(9)
                .map(gear -> HomesteadBonus.WornGear.plain(gear.code(), 0))
                .toList();
        List<GearSetDef.SetStep> plain = HomesteadBonus.setSteps(CONTENT, worn);
        assertEquals(3, plain.size(), "破军 3/6/9 三档");
        assertEquals(520, plain.get(2).stats().get("ATK_MELEE"));
        GearSetDef vanguard = CONTENT.gearSet("VANGUARD");
        assertEquals(3, vanguard.crownedSteps().get(0).pieces());
        assertEquals(9, vanguard.crownedSteps().get(vanguard.crownedSteps().size() - 1).pieces());
        List<GearSetDef.SetStep> crowned = HomesteadBonus.setSteps(CONTENT, worn, java.util.Set.of("VANGUARD"));
        assertEquals(780, crowned.get(2).stats().get("ATK_MELEE"), "加冕后属性 ×1.5");
        int[] stats = HomesteadBonus.combatStats(CONTENT, worn, java.util.Set.of("VANGUARD"));
        assertTrue(stats[CombatStat.ATK_MELEE.ordinal()] >= 780, "套装属性要折进穿戴合计");
        var crowns = java.util.Set.of("VANGUARD");
        assertEquals(stats[CombatStat.ATK_MELEE.ordinal()], HomesteadBonus.statsOf(CONTENT, worn, crowns).get("ATK_MELEE"));
        assertEquals(CombatStat.powerOf(stats), HomesteadBonus.powerOf(CONTENT, worn, crowns));
        assertTrue(HomesteadBonus.powerOf(CONTENT, worn, crowns) > HomesteadBonus.powerOf(CONTENT, worn));
        assertEquals(9, HomesteadConst.CROWN_SET_PIECES);
    }

    @Test
    void plusMergesEveryDimension() {
        HomesteadBonus.Bonus a = new HomesteadBonus.Bonus(100, 200, 300, 400, 500, 60, 50L, 1);
        HomesteadBonus.Bonus b = new HomesteadBonus.Bonus(1, 2, 3, 4, 5, 6, 5L, 2);
        HomesteadBonus.Bonus sum = a.plus(b);
        assertEquals(101, sum.speedBp());
        assertEquals(202, sum.xpBp());
        assertEquals(303, sum.yieldBp());
        assertEquals(404, sum.rareBp());
        assertEquals(505, sum.efficiencyBp());
        assertEquals(66, sum.saveBp());
        assertEquals(55, sum.sellBonusBp());
        assertEquals(3, sum.extraCapHours());
        assertTrue(sum.plus(null) == sum);
    }

    @Test
    void gemsAddFlatBonusesAndIgnoreEnhance() {
        // 工作族:速度宝石直接平铺,强化拉满也按面值加(与词缀同口径)
        var bare = new HomesteadBonus.WornGear("STRAW_HAT", "COMMON", 99, List.of(), "", 0, List.of());
        var gemmed = new HomesteadBonus.WornGear("STRAW_HAT", "COMMON", 99, List.of(), "", 0,
                List.of("GEM_SPEED_T1"));
        int plainSpeed = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0, List.of(bare), Map.of())
                .speedBp();
        int gemSpeed = HomesteadBonus.resolve(CONTENT, CONTENT.action("G2_FORAGE_T1_MAIN"), 0, List.of(gemmed), Map.of())
                .speedBp();
        assertEquals(100, gemSpeed - plainSpeed, "一阶速度宝石 +100bp,不吃强化倍率");
        // 战斗族:ATK 进实例属性,同样不吃强化
        EquipmentDef any = CONTENT.equipment().stream()
                .filter(g -> HomesteadTier.of(g.requireLevel()) >= 4 && g.craft() != null)
                .findFirst().orElseThrow();
        var noGem = new HomesteadBonus.WornGear(any.code(), "COMMON", 99, List.of(), "", 0, List.of());
        var atkGem = new HomesteadBonus.WornGear(any.code(), "COMMON", 99, List.of(), "", 0,
                List.of("GEM_ATK_T1"));
        assertEquals(12, HomesteadBonus.statsOfInstance(CONTENT, atkGem).getOrDefault("ATK", 0)
                - HomesteadBonus.statsOfInstance(CONTENT, noGem).getOrDefault("ATK", 0));
    }
}
