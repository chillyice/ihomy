package com.ihomy.homestead.content;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.core.HomesteadBonus;
import com.ihomy.homestead.core.HomesteadEngine;
import com.ihomy.homestead.core.HomesteadGems;
import com.ihomy.homestead.core.HomesteadMerge;
import com.ihomy.homestead.core.HomesteadPace;
import com.ihomy.homestead.core.HomesteadServiceTime;
import com.ihomy.homestead.core.HomesteadTier;
import com.ihomy.homestead.core.HomesteadTrade;
import com.ihomy.homestead.core.QuestBoard;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内容装载与自洽:七份 JSON 能被装载、引用完整、经验曲线长度对齐、content_version 稳定。
 * 校验逻辑本身在构造器里(非法内容启动即失败),这里只保证「当前仓库里的内容合法」。
 */
class HomesteadContentTest {

    private static final HomesteadContent CONTENT = new com.ihomy.homestead.content.HomesteadSourceFixture();

    @Test
    void loadsAllSevenFiles() {
        var activeSkills = CONTENT.skills().stream().filter(skill -> CONTENT.activeSkill(skill.code())).toList();
        assertEquals(16, activeSkills.size(), "六项采集、六项工艺、交易整备与观星琢石");
        assertEquals(4, activeSkills.stream().filter(skill -> SkillDef.KIND_SERVICE.equals(skill.kind())).count());
        assertEquals(Set.of("MILL", "DAIRY", "FISHERY", "SALVAGE", "CONVERT"), CONTENT.skills().stream()
                .map(SkillDef::code).filter(code -> !CONTENT.activeSkill(code)).collect(java.util.stream.Collectors.toSet()));
        assertEquals(58, CONTENT.battleSkills().size(), "新增 12 本武器技能书");
        assertEquals(651 + 12 + 9 + CONTENT.production().items().size() + HomesteadStarRoutes.items().size() + 16 + RiverDiscipline.values().length,
                CONTENT.items().size());
        assertEquals(462 + 15 + CONTENT.production().actions().size() + HomesteadStarRoutes.actions().size(), CONTENT.actions().size());
        assertEquals(60, CONTENT.monsters().size(), "45 只副本地图怪 + 15 只巡逻怪");
        assertEquals(CONTENT.skills().size(), CONTENT.tools().size(), "每门现役和历史技能都有工具定义");
        assertEquals(932 + 9 + 19 * 4, CONTENT.equipment().size(),
                "原网格 932 件，另有九档单手战锤、14 条武器和 5 条防具分支");
        assertEquals(5, CONTENT.rarities().size());
        assertEquals(7, CONTENT.gearSets().size(), "三流派、两部位、两武库主题套");
        assertEquals(40, CONTENT.affixPool().size());
        assertEquals(20, CONTENT.dropGear().size(), "12 个普通装备家族各一件掉落专属 + 8 条工作线各一件");
        assertEquals(40, CONTENT.buildings().size(), "26 座可升级场地 + 14 座 1 级工坊摆件");
        assertEquals(10, CONTENT.regions().size());
        assertEquals(53, CONTENT.shops().size(), "3 宝箱 + 4 兑换 + 4 弹药 + 26 增幅 + 3 保养 + 4 加急 + 9 引子");
        assertEquals(150, CONTENT.maxLevel());
        assertEquals(64, CONTENT.contentVersion().length());
        assertEquals(10, CONTENT.questContent().board().maxTasks(), "任务列表默认 10 条");
        assertEquals(50, CONTENT.questContent().board().maxTasksMax(), "任务列表最多扩到 50 条");
        assertEquals(9, CONTENT.questContent().board().blockSkillSlots(), "前 9 格为采集/加工技能屏蔽槽");
        assertEquals(10, CONTENT.questContent().board().blockMax(), "屏蔽槽上限 10 格");
        assertEquals(8, CONTENT.questContent().board().spawnHours(), "每 8 小时补一条");
        assertEquals(16, CONTENT.questContent().templates().size(), "四类 × 四档");
    }

    @Test
    void gemsAreFourTiersPerFamilyWithChainedRecipes() {
        assertEquals(20, CONTENT.gems().size(), "五族 × 四阶");
        for (String family : HomesteadGems.FAMILIES) {
            boolean combat = "ATK".equals(family) || "DEF".equals(family);
            for (int tier = 1; tier <= HomesteadGems.MAX_GEM_TIER; tier++) {
                GemDef gem = CONTENT.gem(HomesteadConst.GEM_PREFIX + family + "_T" + tier);
                assertNotNull(gem, "缺少宝石:" + family + " T" + tier);
                assertEquals(tier, gem.tier());
                assertEquals(family, gem.family());
                assertEquals(combat, gem.combat(), "只有伤害/防御是战斗族:" + gem.code());
                if (tier == 1) {
                    assertTrue(gem.craft().gems().isEmpty(), "一阶宝石没有低阶输入:" + gem.code());
                    assertTrue(gem.craft().materials().stream()
                            .anyMatch(m -> m.item().startsWith(HomesteadConst.ESSENCE_PREFIX)), "一阶吃本门精华:" + gem.code());
                } else {
                    GemDef.GemAmount input = gem.craft().gems().getFirst();
                    assertEquals(HomesteadConst.GEM_PREFIX + family + "_T" + (tier - 1), input.code());
                    assertTrue(input.qty() >= 3, "一件高阶至少三件低阶(§3.7):" + gem.code());
                }
                assertTrue(CONTENT.item(gem.code()).sellPrice() > 0, "宝石要能卖:" + gem.code());
            }
        }
        // 槽位规则:四阶起开口、九阶满槽,单槽上限逐档放开
        assertEquals(0, HomesteadGems.slots(3));
        assertEquals(1, HomesteadGems.slots(4));
        assertEquals(2, HomesteadGems.slots(5));
        assertEquals(3, HomesteadGems.slots(7));
        assertEquals(4, HomesteadGems.slots(9));
        assertEquals(1, HomesteadGems.maxTier(5));
        assertEquals(2, HomesteadGems.maxTier(7));
        assertEquals(4, HomesteadGems.maxTier(9));
        // 空位留空、位置不变(与 refine 同一口径)
        assertEquals(List.of("GEM_XP_T1", ""), HomesteadGems.parse("GEM_XP_T1,", 2));
        assertEquals("GEM_XP_T1,", HomesteadGems.write(List.of("GEM_XP_T1", "")));
    }

    @Test
    void everySkillHasOneEssenceFedByTheDropTable() {
        // 19 门生活技能各一件精华,副产物通道投放(不在 actions.rares 里)
        CONTENT.skills().forEach(skill -> {
            String code = CONTENT.essenceItem(skill.code());
            assertEquals(HomesteadConst.ESSENCE_PREFIX + skill.code(), code, "缺少精华:" + skill.code());
            ItemDef item = CONTENT.item(code);
            assertEquals(ItemDef.CAT_MATERIAL, item.category());
            assertTrue(item.sellPrice() > 0, "精华要能卖:" + code);
        });
        // 掉率按档位递降(小时数越小越容易出);服务类按 service_factor 折算后每件概率更高
        assertTrue(CONTENT.essencePpm("WOOD", 1, 60_000) < CONTENT.essencePpm("WOOD", 9, 60_000));
        assertTrue(CONTENT.essencePpm("CONVERT", 4, 60_000) > CONTENT.essencePpm("WOOD", 4, 60_000));
        assertEquals(0, CONTENT.essencePpm(null, 4, 60_000), "没有技能就没有精华");
        // 精华没有产出动作:固定进 T4 加工料换物池,与同池素材互换
        assertEquals(HomesteadConst.ESSENCE_POOL_TIER, CONTENT.tierOfItem("ESSENCE_WOOD"));
        assertTrue(CONTENT.swapPool("ESSENCE_WOOD").contains("ESSENCE_FORAGE"));
    }

    @Test
    void zonesCoverEveryGatherTierWithAPool() {
        assertEquals(54, CONTENT.zones().size(), "6 门采集 × 9 阶");
        for (String skill : List.of("WOOD", "FORAGE", "FISHING", "STONE", "RANCH", "FARM")) {
            var zones = CONTENT.zones().stream().filter(zone -> skill.equals(zone.skill())).toList();
            assertEquals(9, zones.size(), skill);
            assertEquals(9, zones.stream().map(ZoneDef::tier).distinct().count(), skill);
        }
        for (ActionDef zone : CONTENT.zoneActions()) {
            int tier = HomesteadTier.of(zone.level());
            assertTrue(zone.code().startsWith(HomesteadConst.ZONE_PREFIX), zone.code());
            assertTrue(zone.inputs().isEmpty(), "地区不耗材:" + zone.code());
            assertTrue(zone.rares().isEmpty(), "地区不掉稀有:" + zone.code());
            assertTrue(zone.yields().size() >= 3, "地区候选池太窄:" + zone.code());
            assertTrue(zone.yields().stream().allMatch(m -> ItemDef.CAT_MATERIAL.equals(CONTENT.item(m.item()).category())),
                    "地区只产原料:" + zone.code());
            assertTrue(zone.yields().stream().allMatch(m -> m.qty() >= 1 && m.maxQty() >= m.qty()),
                    "地区继承单采区间:" + zone.code());
            assertTrue(zone.yields().stream().anyMatch(m -> m.maxQty() > m.qty()), "地区产量应是区间:" + zone.code());
            assertEquals(HomesteadTier.LEVELS.get(tier - 1), zone.level(), zone.code());
        }
    }

    @Test
    void equipmentCoversEachFamilyWithCraftedAndDroppedBlueprints() {
        Map<String, Integer> perFamily = new HashMap<>();
        Map<String, Integer> craftedPerFamily = new HashMap<>();
        Map<String, Integer> taskPerFamily = new HashMap<>();
        Set<String> codes = new HashSet<>();
        CONTENT.equipment().forEach(gear -> {
            assertTrue(codes.add(gear.code()), "装备编码重复:" + gear.code());
            if (HomesteadConst.TASK_SLOTS.contains(gear.slot())) {
                // 任务护腕由任务解锁图样后缝制；腰牌和令旗仍为任务直接授予的凭证。
                assertEquals(HomesteadConst.SOURCE_TASK, gear.source(), "任务件来源非法:" + gear.code());
                assertEquals(HomesteadConst.MAX_GEAR_TIER, gear.steps().size(), "强化档数不符:" + gear.code());
                if ("TASK_BRACER".equals(gear.code())) {
                    assertEquals("SEWING", gear.craftSkill());
                    assertNotNull(gear.craft());
                    assertTrue(gear.craft().materials().stream().anyMatch(material -> "LINEN_CLOTH".equals(material.item())));
                } else {
                    assertNull(gear.craft(), "任务凭证从任务领取:" + gear.code());
                }
                assertNull(gear.skill(), "任务件不挂技能:" + gear.code());
                assertNull(gear.set(), "任务件不属套装:" + gear.code());
                assertEquals(0, gear.power(), "任务件不给战力:" + gear.code());
                assertTrue(!gear.effects().isEmpty(), "任务件缺效果:" + gear.code());
                gear.effects().forEach(effect -> assertTrue(
                        EffectKind.TASK_WORK_SPEED.equals(effect.kind())
                                || EffectKind.TASK_WORK_XP.equals(effect.kind())
                                || EffectKind.TASK_DAMAGE.equals(effect.kind()),
                        "任务件效果非法:" + gear.code()));
                taskPerFamily.merge(gear.slot(), 1, Integer::sum);
                return;
            }
            if (HomesteadConst.CARRY_SLOT_BAG.containsKey(gear.slot())) {
                // 行囊分别在手作和缝纫工坊制作，沿用品质容量规则。
                assertEquals(HomesteadConst.MAX_GEAR_TIER, gear.steps().size(), "强化档数不符:" + gear.code());
                assertTrue(gear.craftable(), gear.code());
                assertEquals("BOX".equals(gear.slot()) ? "CRAFT" : "SEWING", gear.craftSkill());
                assertFalse(gear.craft().materials().isEmpty(), gear.code());
                assertFalse(CONTENT.dropGear().contains(gear), gear.code());
                assertNull(gear.skill(), "行囊不挂技能:" + gear.code());
                assertNull(gear.set(), "行囊不属套装:" + gear.code());
                assertEquals(0, gear.power(), "行囊不给战力:" + gear.code());
                assertTrue(gear.effects().isEmpty(), "行囊不给属性加成:" + gear.code());
                assertTrue(!gear.dismantle().isEmpty(), "行囊缺分解产出:" + gear.code());
                assertEquals(1, gear.requireLevel(), gear.code());
                return;
            }
            assertTrue(HomesteadConst.GEAR_FAMILIES.contains(gear.slot()), "部位非法:" + gear.code());
            perFamily.merge(gear.slot(), 1, Integer::sum);
            if (gear.craftable()) {
                assertNotNull(CONTENT.skill(gear.craftSkill()));
                craftedPerFamily.merge(gear.slot(), 1, Integer::sum);
                assertNotNull(gear.craft(), "打造装缺配方:" + gear.code());
                gear.craft().materials().forEach(material -> assertNotNull(CONTENT.item(material.item())));
            } else {
                assertNull(gear.craft(), "掉落装不应有配方:" + gear.code());
            }
            assertEquals(HomesteadConst.MAX_GEAR_TIER, gear.steps().size(), "强化档数不符:" + gear.code());
            assertTrue(gear.hasStats(), "主线装备缺战斗属性:" + gear.code());
            assertEquals(gear.statPower(), gear.power(), "旧 power 口径应等于属性折算:" + gear.code());
            assertTrue(gear.stats().keySet().stream().allMatch(key -> CombatStat.of(key) != null),
                    "属性键不在目录内:" + gear.code());
            assertTrue(gear.stats().values().stream().allMatch(value -> value != null && value > 0),
                    "属性值必须为正:" + gear.code());
            assertTrue(EquipmentDef.SCHOOLS.contains(gear.school()), "流派非法:" + gear.code());
            assertTrue(HomesteadTier.LEVELS.contains(gear.requireLevel()), "要求等级不在九档内:" + gear.code());
            if (gear.set() != null) assertNotNull(CONTENT.gearSet(gear.set()), "套装未知:" + gear.code());
            assertTrue(!gear.dismantle().isEmpty(), "装备缺分解产出:" + gear.code());
            assertTrue(gear.requireLevel() > 0, "装备缺等级门槛:" + gear.code());
            for (int tier = 0; tier < HomesteadConst.MAX_GEAR_TIER; tier++) {
                assertNotNull(gear.nextStep(tier));
            }
            assertNull(gear.nextStep(HomesteadConst.MAX_GEAR_TIER));
            gear.steps().forEach(step -> step.materials()
                    .forEach(material -> assertNotNull(CONTENT.item(material.item()))));
            gear.dismantle().forEach(material -> assertNotNull(CONTENT.item(material.item())));
        });
        assertEquals(HomesteadConst.GEAR_FAMILIES.size(), perFamily.size());
        // 11 个穿戴家族:基础 36 可打造 + 1 件掉落;第四轮新增 8 条工作线各 +4 可打造 +1 掉落,
        // 补薄 6 件落在 HEAD/BODY/RING。武器 100 可打造 + 1 件旧掉落。
        // 第五轮材质分线:木作武器 +30、WRIST +29、CHARM +29;缝纫六部位各 +29、水法器 +5;
        // 锻造肩/颈/戒各 +29、四类武器 +19(都是主材版之外的特产版,掉落不变)。
        Map<String, int[]> expected = Map.ofEntries(
                Map.entry("WEAPON", new int[]{220, 219}),
                Map.entry("HEAD", new int[]{73, 71}),
                Map.entry("BODY", new int[]{88, 87}),
                Map.entry("WAIST", new int[]{71, 69}),
                Map.entry("SHOULDER", new int[]{71, 69}),
                Map.entry("HANDS", new int[]{71, 69}),
                Map.entry("FEET", new int[]{71, 69}),
                Map.entry("WRIST", new int[]{71, 69}),
                Map.entry("RING", new int[]{73, 71}),
                Map.entry("CHARM", new int[]{71, 69}),
                Map.entry("NECK", new int[]{66, 65}),
                Map.entry("CLOAK", new int[]{66, 65}));
        perFamily.forEach((family, count) -> {
            int[] want = expected.get(family);
            assertNotNull(want, "未登记的装备家族:" + family);
            assertEquals(want[0], count, "家族件数不符:" + family);
            assertEquals(want[1], craftedPerFamily.getOrDefault(family, 0),
                    "制造蓝本数量不符:" + family);
        });
        // 每个家族九档齐全;护具三流派各 9 件,武器每型每档至少一件
        HomesteadConst.GEAR_FAMILIES.forEach(family -> {
            Set<Integer> levels = CONTENT.equipment().stream()
                    .filter(gear -> family.equals(gear.slot()))
                    .map(EquipmentDef::requireLevel)
                    .collect(java.util.stream.Collectors.toSet());
            assertEquals(new HashSet<>(HomesteadTier.LEVELS), levels, "档位不全:" + family);
            if (!"WEAPON".equals(family)) {
                for (String school : List.of("MELEE", "RANGED", "MAGIC")) {
                    assertTrue(CONTENT.equipment().stream()
                            .filter(gear -> family.equals(gear.slot()) && school.equals(gear.school()))
                            .count() >= 9, "流派件数不符:" + family + "/" + school);
                }
            }
        });
        for (AttackType type : AttackType.values()) {
            Set<Integer> levels = CONTENT.equipment().stream()
                    .filter(gear -> gear.attackType() == type)
                    .map(EquipmentDef::requireLevel)
                    .collect(java.util.stream.Collectors.toSet());
            assertEquals(new HashSet<>(HomesteadTier.LEVELS), levels, "武器档位不全:" + type);
        }
        assertEquals(HomesteadConst.CARRY_BLUEPRINTS,
                (int) CONTENT.equipment().stream()
                        .filter(gear -> HomesteadConst.CARRY_SLOT_BAG.containsKey(gear.slot()))
                        .count(),
                "行囊蓝本件数不符");
        assertEquals(HomesteadConst.TASK_SLOTS.size(), taskPerFamily.size(), "任务格应有对应蓝本");
        HomesteadConst.TASK_SLOTS.forEach(slot ->
                assertEquals(1, taskPerFamily.getOrDefault(slot, 0), "任务格件数不符:" + slot));
    }

    /**
     * 材质分线(第五轮):同一格(部位/流派/档;武器按攻击方式/档)最多两件,主材版与特产版各一件。
     * 两件成本等价、战力等价,但属性维度不同(特产版把重击系换成加速系、经验换成铜钱),
     * 配方侧特产版吃本档特产链半成品,主材版不吃。木作/缝纫/锻造三条做装备的加工线都按此口径。后续由 P4 合并成第三件。
     */
    @Test
    void gearMaterialVariantsPairUpWithinEachCell() {
        Map<String, List<EquipmentDef>> cells = new java.util.LinkedHashMap<>();
        for (EquipmentDef gear : CONTENT.equipment()) {
            if (!gear.craftable() || gear.material() == null) {
                continue;
            }
            assertNotNull(CONTENT.item(gear.material()), "材质码应是已有原料:" + gear.code());
            String cell = gear.slot() + "|" + (gear.attackType() == null ? gear.school() : gear.attackType().name())
                    + "|" + gear.requireLevel();
            cells.computeIfAbsent(cell, key -> new java.util.ArrayList<>()).add(gear);
        }
        assertFalse(cells.isEmpty(), "应有一批材质分线蓝本");
        int paired = 0;
        for (var entry : cells.entrySet()) {
            List<EquipmentDef> defs = entry.getValue();
            assertTrue(defs.size() <= 2, "同一格最多两件材质版本:" + entry.getKey());
            assertEquals(defs.size(), defs.stream().map(EquipmentDef::material).distinct().count(),
                    "同格材质必须各不相同:" + entry.getKey());
            if (defs.size() < 2) {
                continue;
            }
            paired++;
            EquipmentDef main = defs.get(0);
            EquipmentDef specialty = defs.get(1);
            // 成本等价:铜钱 + 材料按卖价折算,误差 ≤1%
            long mainValue = craftValue(main);
            long specialtyValue = craftValue(specialty);
            assertTrue(Math.abs(specialtyValue - mainValue) <= mainValue / 100 + 1,
                    "两种材质成本应等价:" + specialty.code() + " " + specialtyValue + " vs " + mainValue);
            // 战力等价(≤2%),但属性维度确实不同
            assertTrue(Math.abs(specialty.statPower() - main.statPower()) <= main.statPower() / 50 + 1,
                    "两种材质战力应等价:" + specialty.code());
            assertNotEquals(main.stats(), specialty.stats(), "两种材质属性维度应不同:" + specialty.code());
            assertNotEquals(main.name(), specialty.name(), "两种材质名称应不同:" + specialty.code());
            assertTrue(specialty.stats().size() <= 8, "属性项不能超过 8:" + specialty.code());
            // 配方侧:特产版吃本档原材,主材版不吃
            assertTrue(contains(specialty, specialty.material()), "特产版首材应是本档特产:" + specialty.code());
            assertFalse(contains(main, specialty.material()), "主材版不应吃特产原材:" + main.code());
            int tier = HomesteadTier.LEVELS.indexOf(main.requireLevel()) + 1;
            assertNull(CONTENT.action(main.craftSkill() + "_ALT_T" + tier),
                    "附素材工序应已移除:" + main.craftSkill() + " T" + tier);
        }
        assertEquals(373, paired, "木作 88 + 缝纫 179 + 锻造 106 格应各有两种材质版本");
        assertTrue(CONTENT.actions().stream().noneMatch(action -> action.code().matches(".*_ALT_T\\d+")),
                "不应再有附素材加工动作");
        assertNotNull(CONTENT.action("MAKE_GINKGO_CABINET"), "缺少银杏链成品动作");
        assertEquals("GINKGO_WOOD", CONTENT.action("MAKE_GINKGO_CABINET").inputs().getFirst().item());
        int specialtyActions = 0;
        for (String line : java.util.List.of("CRAFT", "SEWING", "SMITH")) {
            for (int tier = 4; tier <= 9; tier++) {
                int level = HomesteadTier.LEVELS.get(tier - 1);
                for (EquipmentDef gear : CONTENT.equipment()) {
                    if (!gear.code().endsWith("_ALT") || !line.equals(gear.craftSkill()) || gear.requireLevel() != level) {
                        continue;
                    }
                    String raw = gear.material();
                    ActionDef finAction = CONTENT.actions().stream()
                            .filter(action -> line.equals(action.skill()) && action.level() == level
                                    && action.inputs().size() == 1 && raw.equals(action.inputs().getFirst().item())
                                    && action.yields().size() == 1)
                            .findFirst().orElse(null);
                    if (finAction == null) {
                        continue;
                    }
                    String fin = finAction.yields().getFirst().item();
                    assertEquals(ItemDef.CAT_PRODUCT, CONTENT.item(fin).category(), "特产成品应是成品:" + fin);
                    assertTrue(contains(gear, fin), "特产成品没有装备吃:" + fin);
                }
            }
        }
        for (ActionDef action : CONTENT.actions()) {
            if (!java.util.List.of("CRAFT", "SEWING", "SMITH").contains(action.skill())
                    || action.inputs().size() != 1 || action.yields().size() != 1 || !action.code().startsWith("MAKE_")) {
                continue;
            }
            if (CONTENT.item(action.yields().getFirst().item()) == null
                    || !ItemDef.CAT_PRODUCT.equals(CONTENT.item(action.yields().getFirst().item()).category())) {
                continue;
            }
            if (CONTENT.equipment().stream().anyMatch(gear -> gear.code().endsWith("_ALT")
                    && contains(gear, action.yields().getFirst().item()))) {
                specialtyActions++;
            }
        }
        assertEquals(18, specialtyActions, "三条线 T4-T9 共 18 个特产成品动作");
    }

    /**
     * 不出装备的三条加工线(渔业/磨坊/乳品):附素材中间件工序已移除,旧成品动作改吃原材并保留在 legacyFood 映射。
     */
    @Test
    void foodLineMaterialChainsAreComplete() {
        for (String line : java.util.List.of("FISHERY", "MILL", "DAIRY")) {
            for (int tier = 1; tier <= 9; tier++) {
                assertNull(CONTENT.action(line + "_ALT_T" + tier), "附素材工序应已移除:" + line + " T" + tier);
            }
        }
        Set<String> rewritten = Set.of(
                "MAKE_CRUCIAN_FLOSS", "MAKE_MANDARIN_STRIPS", "MAKE_BLACK_CARP_CRISPS", "MAKE_COD_FLOSS",
                "MAKE_SEA_BASS_JELLY", "MAKE_SMOKED_TUNA", "MAKE_SAILFISH_WAFERS", "MAKE_CURED_SPIRIT_ROE",
                "MAKE_SHEEP_MILK_TEA", "MAKE_AGED_ROE_CHEESE", "MAKE_REINDEER_CAKE", "MAKE_ALPACA_YOGURT",
                "MAKE_CAMEL_CANDY", "MAKE_DEER_MARROW_TEA", "MAKE_MINK_MILK_ROLL", "MAKE_PHOENIX_JADE_JELLY",
                "MAKE_OAT_CRISP", "MAKE_SORGHUM_CRACKER", "MAKE_JOB_EARS_TEA", "MAKE_GORGON_CAKE",
                "MAKE_GLUTINOUS_BALL", "MAKE_PROSO_PASTRY", "MAKE_BLOOD_RICE_SOUP", "MAKE_SPIRIT_RICE_CAKE");
        for (String code : rewritten) {
            var row = CONTENT.production().legacyFood().stream()
                    .filter(candidate -> code.equals(candidate.legacyAction())).findFirst().orElse(null);
            assertNotNull(row, "旧成品动作缺少映射:" + code);
            var chain = CONTENT.production().foodChain(row.recipe());
            assertNotNull(chain, "旧食饮订单缺少对应成品链:" + code);
            assertEquals(row.step(), chain.actions().size(), "旧动作应映射到成品末步:" + code);
            assertEquals(row.action(), chain.actions().get(row.step() - 1), "旧动作成品步不一致:" + code);
        }
    }

    /**
     * P4 合并蓝本:373 个 ALT 格各一条配方,产物是同格的第三件独立蓝本(source=MERGE)。
     * 产物不进 equipment() 网格(图鉴计数/掉落池/制作表不变),属性取两版并集、同名取高;
     * 配方收两种材质 + 本线稀有(T2/T3 没有可用稀有,只收铜钱与材质),产物不能再当合并输入。
     */
    @Test
    void mergedBlueprintsUnionBothMaterialVersions() {
        assertEquals(373, CONTENT.mergedGear().size(), "每个材质格一条合并配方");
        Set<String> gridCodes = new HashSet<>();
        CONTENT.equipment().forEach(gear -> gridCodes.add(gear.code()));
        int coveredAlts = 0;
        for (EquipmentDef merged : CONTENT.mergedGear()) {
            GearMergeDef recipe = CONTENT.mergeRecipe(merged.code());
            assertNotNull(recipe, "缺少合并配方:" + merged.code());
            assertEquals(HomesteadConst.SOURCE_MERGE, merged.source());
            assertFalse(gridCodes.contains(merged.code()), "合并蓝本不进装备网格:" + merged.code());
            assertFalse(merged.craftable(), "合并蓝本不能直接打造:" + merged.code());
            assertTrue(merged.requireLevel() > HomesteadTier.LEVELS.getFirst(), "一格没有两版,也就没有合并:" + merged.code());
            assertEquals(2, recipe.from().size(), "配方必须成对:" + merged.code());
            EquipmentDef a = CONTENT.gear(recipe.from().get(0));
            EquipmentDef b = CONTENT.gear(recipe.from().get(1));
            assertNotNull(a, merged.code() + " 的第一件输入不在图鉴里");
            assertNotNull(b, merged.code() + " 的第二件输入不在图鉴里");
            assertNotEquals(a.material(), b.material(), "两版材质必须不同:" + merged.code());
            assertEquals(1, (a.code().endsWith("_ALT") ? 1 : 0) + (b.code().endsWith("_ALT") ? 1 : 0),
                    "必须一主材一特产:" + merged.code());
            assertEquals(a.slot(), merged.slot());
            assertEquals(a.requireLevel(), merged.requireLevel());
            assertEquals(HomesteadMerge.stats(a.stats(), b.stats()), merged.stats(), "属性并集同名取高:" + merged.code());
            assertTrue(merged.stats().size() <= 8, "属性项不能超过 8:" + merged.code());
            coveredAlts += (a.code().endsWith("_ALT") ? 1 : 0) + (b.code().endsWith("_ALT") ? 1 : 0);
            // 配方成本:两种材质 + 本线稀有(低两档没有可用稀有);铜钱高于单版打造
            assertEquals(2, recipe.materials().size(), "合并要收两种材质:" + merged.code());
            assertTrue(recipe.materials().stream().anyMatch(m -> m.item().equals(a.material())), merged.code());
            assertTrue(recipe.materials().stream().anyMatch(m -> m.item().equals(b.material())), merged.code());
            int tier = HomesteadTier.of(merged.requireLevel());
            if (tier <= 3) {
                assertTrue(recipe.advanced().isEmpty(), "T2/T3 没有本线稀有可收:" + merged.code());
            } else {
                assertEquals(1, recipe.advanced().size(), "合并收一件本线稀有:" + merged.code());
                ItemDef rare = CONTENT.item(recipe.advanced().getFirst().item());
                assertNotNull(rare, merged.code() + " 收了不存在的稀有物");
                assertEquals(ItemDef.CAT_RARE, rare.category(), "高级物品只从稀有里挑:" + merged.code());
            }
            assertTrue(recipe.coins() > 0, "合并要收铜钱:" + merged.code());
        }
        assertEquals(373, coveredAlts, "装备网格里每个特产版都要有合并去路");
        // 产物不能再进合并:配方输入只能是两件原始蓝本(它们自己没有合并配方)
        for (EquipmentDef merged : CONTENT.mergedGear()) {
            for (String from : CONTENT.mergeRecipe(merged.code()).from()) {
                assertNull(CONTENT.mergeRecipe(from), "输入侧只能是原始蓝本:" + from);
            }
        }
    }

    private static boolean contains(EquipmentDef gear, String item) {
        return gear.craft().materials().stream().anyMatch(material -> item.equals(material.item()));
    }

    private static long craftValue(EquipmentDef gear) {
        long value = gear.craft().coins();
        for (ActionDef.ItemAmount material : gear.craft().materials()) {
            value += material.qty() * CONTENT.item(material.item()).sellPrice();
        }
        return value;
    }

    /**
     * 装备属性按需求等级分档:每个部位每档至少一件 COMMON 制造蓝本,
     * 且 COMMON 蓝本的属性战力随档位严格上升,保证九档预算不倒挂。
     */
    @Test
    void gearStatBudgetGrowsWithRequireLevel() {
        for (String slot : HomesteadConst.GEAR_FAMILIES) {
            if ("WEAPON".equals(slot)) {
                continue;
            }
            Map<Integer, Integer> commonPower = new java.util.TreeMap<>();
            CONTENT.equipment().stream()
                    .filter(gear -> slot.equals(gear.slot()))
                    .filter(gear -> EquipmentDef.SCHOOL_COMMON.equals(gear.school()))
                    .filter(gear -> HomesteadConst.SOURCE_CRAFT.equals(gear.source()))
                    .forEach(gear -> commonPower.merge(gear.requireLevel(), gear.statPower(), Math::max));
            HomesteadTier.LEVELS.forEach(level ->
                    assertTrue(commonPower.containsKey(level), "每档都要有 COMMON 制造蓝本:" + slot + "/" + level));
            int previous = 0;
            for (int level : HomesteadTier.LEVELS) {
                int power = commonPower.get(level);
                assertTrue(power > previous, "同部位属性战力应随档位递增:" + slot + "/" + level);
                previous = power;
            }
        }
        // 武器按攻击型分线,每型九档战力也严格上升
        for (AttackType type : AttackType.values()) {
            Map<Integer, Integer> power = new java.util.TreeMap<>();
            CONTENT.equipment().stream()
                    .filter(gear -> gear.attackType() == type && gear.craftable())
                    .forEach(gear -> power.merge(gear.requireLevel(), gear.statPower(), Math::max));
            int previous = 0;
            for (int level : HomesteadTier.LEVELS) {
                int value = power.getOrDefault(level, 0);
                assertTrue(value > previous, "武器战力应随档位递增:" + type + "/" + level);
                previous = value;
            }
        }
    }

    @Test
    void raritiesSetsAndAffixesAreConsistent() {
        assertEquals(HomesteadConst.QUALITY_COMMON, CONTENT.rarities().get(0).code());
        for (int i = 1; i < CONTENT.rarities().size(); i++) {
            assertTrue(CONTENT.rarities().get(i).multBp() > CONTENT.rarities().get(i - 1).multBp(),
                    "品质倍率应递增:" + CONTENT.rarities().get(i).code());
            assertTrue(CONTENT.rarityIndex(CONTENT.rarities().get(i).code()) == i);
        }
        for (GearSetDef set : CONTENT.gearSets()) {
            assertTrue(!set.steps().isEmpty(), "套装缺档位:" + set.code());
            assertTrue(set.battle() || set.byMembers(), "非战斗套只保留旧成员名单口径:" + set.code());
            int pieces = 0;
            for (GearSetDef.SetStep step : set.steps()) {
                assertTrue(step.pieces() > pieces, "套装件数应递增:" + set.code());
                pieces = step.pieces();
                assertTrue(!step.effects().isEmpty() || !step.stats().isEmpty(), "套装档位缺效果:" + set.code());
                step.stats().keySet().forEach(key ->
                        assertNotNull(CombatStat.of(key), "套装属性未知:" + set.code() + "/" + key));
            }
            if (set.byMembers()) {
                // 成员名单套:同件蓝本可同时计入多个套,所以不能按 gear.set() 找成员
                assertTrue(set.members().size() > pieces, "成员套成员不足:" + set.code());
                set.members().forEach(code -> assertNotNull(CONTENT.gear(code), "成员套引用未知装备:" + code));
                if (List.of("RAMPART", "METEOR").contains(set.code())) {
                    assertEquals(2, pieces, "双件主题套不加冕");
                    assertEquals(1, set.steps().size());
                } else assertEquals(HomesteadConst.CROWN_SET_PIECES, set.crownedSteps().get(set.crownedSteps().size() - 1).pieces(),
                        "加冕套最高档应为九件:" + set.code());
            } else if (set.bySchool()) {
                assertTrue(List.of("MELEE", "RANGED", "MAGIC").contains(set.school()), "流派套口径非法:" + set.code());
                long members = CONTENT.equipment().stream()
                        .filter(gear -> set.school().equals(gear.school()) && gear.hasStats())
                        .count();
                assertTrue(members >= pieces, "流派套成员不足:" + set.code());
            } else if (set.bySlots()) {
                assertTrue(!set.slots().isEmpty(), "槽位套缺槽位:" + set.code());
                long members = CONTENT.equipment().stream()
                        .filter(gear -> set.slots().contains(gear.slot()) && gear.hasStats())
                        .count();
                assertTrue(members >= pieces, "槽位套成员不足:" + set.code());
            } else {
                long members = CONTENT.equipment().stream().filter(g -> set.code().equals(g.set())).count();
                assertTrue(members >= pieces, "套装成员不足:" + set.code());
            }
        }
        assertTrue(CONTENT.affixPool().size() > 0);
        CONTENT.affixPool().forEach(affix -> {
            assertTrue(affix.target() != null && !affix.target().isBlank());
            if (EffectKind.TARGET_COMBAT.equals(affix.target())) {
                assertTrue(!CombatStat.expand(affix.kind()).isEmpty(), "战斗词缀指向未知属性:" + affix.kind());
            }
        });
    }

    @Test
    void expeditionRegionsReferenceKnownContent() {
        for (ExpeditionDef.Region region : CONTENT.regions()) {
            assertNotNull(CONTENT.skill(region.skill()), "区域指向未知技能:" + region.code());
            assertTrue(region.powerFloor() > 0, "区域应有战力下限:" + region.code());
            assertTrue(region.feeCoins() > 0, "区域应有费用:" + region.code());
            assertTrue(region.minutes() > 0, "区域应有耗时:" + region.code());
            assertTrue(!region.supplies().isEmpty(), "区域应有供给要求:" + region.code());
            region.supplies().forEach(s -> assertNotNull(CONTENT.item(s.item())));
            assertTrue(!region.events().isEmpty(), "区域应有事件:" + region.code());
            region.gearPool().forEach(code -> {
                EquipmentDef gear = CONTENT.gear(code);
                assertNotNull(gear, "区域装备池引用未知装备:" + code);
                assertTrue(!gear.craftable(), "区域装备池不应放打造装:" + code);
            });
            region.events().forEach(event -> {
                // 探险事件可以判定生活技能,也可以判定七维(战斗类事件只沾边,不再挂狩猎/守夜/驱邪)
                assertTrue(CONTENT.skill(event.skill()) != null
                                || com.ihomy.homestead.core.HomesteadProfessions.CODES.contains(event.skill()),
                        "事件指向未知技能:" + event.skill() + "(" + region.code() + ")");
                assertTrue(event.difficulty() > 0);
                assertTrue(!event.loot().isEmpty());
                event.loot().forEach(loot -> {
                    if (loot.gear()) {
                        assertNotNull(CONTENT.rarity(loot.qualityFloor() == null || loot.qualityFloor().isBlank()
                                ? region.gearQualityFloor() : loot.qualityFloor()));
                    } else {
                        assertNotNull(CONTENT.item(loot.item()), "事件掉落引用未知物品:" + loot.item());
                    }
                });
            });
        }
        for (ExpeditionDef.Shop shop : CONTENT.shops()) {
            assertTrue(shop.points() > 0, "商店价格非法:" + shop.code());
            if (shop.chest()) {
                assertTrue(!shop.pool().isEmpty(), "宝箱缺材料池:" + shop.code());
                assertNotNull(CONTENT.rarity(shop.gearQualityFloor()));
            } else {
                assertNotNull(CONTENT.item(shop.item()), "商店物品未知:" + shop.code());
            }
        }
    }

    @Test
    void xpCurveIsMonotonicAndComplete() {
        long prev = 0;
        for (int level = 1; level < CONTENT.maxLevel(); level++) {
            int need = CONTENT.xpForNextLevel(level);
            assertTrue(need > prev, "经验曲线应递增,断在 " + level);
            prev = need;
        }
        assertEquals(0, CONTENT.xpForNextLevel(CONTENT.maxLevel()));
    }

    @Test
    void progressionRecipesUseRawStartersAndReachableHighTierRares() {
        Set<String> starters = new HashSet<>();
        CONTENT.actions().stream().filter(a -> a.level() == 1 && a.inputs().isEmpty())
                .forEach(a -> a.yields().forEach(m -> starters.add(m.item())));
        Map<String, Long> shops = CONTENT.tools().stream().collect(java.util.stream.Collectors.groupingBy(
                ToolDef::craftSkill, java.util.stream.Collectors.counting()));
        assertEquals(Map.of("CRAFT", 7L, "SMITH", 9L, "SEWING", 3L, "ALCHEMY", 2L), shops);
        assertEquals(Set.of("CRAFT", "SMITH", "SEWING"), CONTENT.tools().stream()
                .map(HomesteadCrafting::toolWorkshop).collect(java.util.stream.Collectors.toSet()));
        for (ToolDef tool : CONTENT.tools()) {
            var first = tool.nextStep(0).materials();
            assertEquals(2, first.size());
            assertEquals(List.of(20L, 10L), first.stream().map(ActionDef.ItemAmount::qty).toList(),
                    "T1 素材按该阶均值 ×5 放大");
            assertTrue(first.stream().allMatch(m -> starters.contains(m.item())), tool.code());
            long previousRare = 0;
            for (int tier = 7; tier <= 9; tier++) {
                var materials = tool.nextStep(tier - 1).materials();
                long rareQty = materials.stream()
                        .filter(m -> "RARE".equals(CONTENT.item(m.item()).rarity()))
                        .mapToLong(ActionDef.ItemAmount::qty).sum();
                assertTrue(rareQty > 0 && rareQty >= previousRare, "稀有素材随阶不减:" + tool.code());
                previousRare = rareQty;
                long epicKinds = materials.stream()
                        .filter(m -> "EPIC".equals(CONTENT.item(m.item()).rarity())).count();
                assertEquals(tier == 9 ? 1 : 0, epicKinds, tool.code());
                for (var material : materials) {
                    String rarity = CONTENT.item(material.item()).rarity();
                    if (!"RARE".equals(rarity) && !"EPIC".equals(rarity)) {
                        continue;
                    }
                    int previousLevel = HomesteadTier.LEVELS.get(tier - 2);
                    assertTrue(CONTENT.actions().stream().anyMatch(a -> a.level() <= previousLevel
                                    && a.rares().stream().anyMatch(drop -> drop.item().equals(material.item())
                                    && drop.expectedHours() > 0)), material.item());
                }
            }
        }
    }

    @Test
    void everySkillHasCoreActionsAndOneTool() {
        Set<String> toolCodes = new HashSet<>();
        CONTENT.tools().forEach(tool -> {
            assertTrue(toolCodes.add(tool.code()), "工具编码重复:" + tool.code());
            assertNotNull(CONTENT.skill(tool.craftSkill()));
            assertTrue(tool.perSkill(), "工具应一技能一件:" + tool.code());
            assertNotNull(CONTENT.skill(tool.skill()), "工具指向不存在的技能:" + tool.code());
            assertEquals(HomesteadConst.MAX_TOOL_TIER, tool.steps().size(), "工具档数不符:" + tool.code());
            assertTrue(tool.requireLevel() > 0, "工具缺等级门槛:" + tool.code());
            assertTrue(!tool.effects().isEmpty(), "工具缺效果:" + tool.code());
            for (int tier = 0; tier < HomesteadConst.MAX_TOOL_TIER; tier++) {
                assertNotNull(tool.nextStep(tier));
            }
            assertNull(tool.nextStep(HomesteadConst.MAX_TOOL_TIER));
        });
        for (SkillDef skill : CONTENT.skills()) {
            if (CONTENT.actionsOf(skill.code()).isEmpty()) {
                // 服务技能没有动作网格,但按「每门技能一件助手工具」也要有自己的工具
                assertEquals(SkillDef.KIND_SERVICE, skill.kind());
                assertEquals(1, CONTENT.toolsOfSkill(skill.code()).size(), "服务技能应有 1 件工具:" + skill.code());
                continue;
            }
            if (HomesteadStarRoutes.SKILL.equals(skill.code()) || HomesteadStarRoutes.GEM_SKILL.equals(skill.code())) {
                assertEquals(HomesteadTier.LEVELS, CONTENT.actionsOf(skill.code()).stream().map(ActionDef::level).toList());
            } else {
                assertTrue(CONTENT.actionsOf(skill.code()).size() >= 12, "每技能应保留基础动作:" + skill.code());
            }
            assertEquals(1, CONTENT.toolsOfSkill(skill.code()).size(), "每技能应有 1 件工具:" + skill.code());
        }
        for (ActionDef action : CONTENT.actions()) {
            assertNotNull(CONTENT.toolForAction(action), "缺少对应工具:" + action.code());
        }
    }

    @Test
    void everyToolHasAPerTierNameLadder() {
        for (ToolDef tool : CONTENT.tools()) {
            assertEquals(HomesteadConst.MAX_TOOL_TIER, tool.names().size(), "工具缺逐阶名字:" + tool.code());
            assertEquals(HomesteadConst.MAX_TOOL_TIER, tool.namesEn().size(), "工具缺逐阶英文名:" + tool.code());
            assertEquals(tool.name(), tool.names().get(0), "一阶名应与基础名一致:" + tool.code());
            assertEquals(tool.nameEn(), tool.namesEn().get(0), "一阶英文名应与基础名一致:" + tool.code());
            for (int tier = 1; tier <= HomesteadConst.MAX_TOOL_TIER; tier++) {
                assertEquals(tool.names().get(tier - 1), tool.nameAt(tier), "nameAt 取错阶:" + tool.code());
                assertEquals(tool.namesEn().get(tier - 1), tool.nameEnAt(tier), "nameEnAt 取错阶:" + tool.code());
            }
            // tier 0(未制造)按一阶显示,越界回退基础名
            assertEquals(tool.names().get(0), tool.nameAt(0), "未制造应按一阶名:" + tool.code());
            assertEquals(tool.name(), tool.nameAt(HomesteadConst.MAX_TOOL_TIER + 3), "越界应回退基础名:" + tool.code());
        }
    }

    @Test
    void gatherSkillsNeverConsumeMaterials() {
        for (SkillDef skill : CONTENT.skills()) {
            for (ActionDef action : CONTENT.actionsOf(skill.code())) {
                if (SkillDef.KIND_GATHER.equals(skill.kind())) {
                    if (!action.needsBuilding()) {
                        assertTrue(action.inputs().isEmpty(), "野外采集动作不应耗材:" + action.code());
                    }
                } else if (HomesteadStarRoutes.SKILL.equals(skill.code())) {
                    assertTrue(action.inputs().isEmpty(), "观测占用工作时间并产出记录:" + action.code());
                } else {
                    assertTrue(action.consumesMaterials(), "加工动作应耗材:" + action.code());
                }
            }
        }
    }

    @Test
    void monstersCarryBattleAndWorkActionsDoNot() {
        for (ActionDef action : CONTENT.actions()) {
            assertNull(action.battle(), "工作动作不应带战力档:" + action.code());
        }
        for (ActionDef monster : CONTENT.monsters()) {
            assertNull(monster.skill(), "怪物不绑生活技能:" + monster.code());
            assertNotNull(monster.battle(), "怪物缺战力档:" + monster.code());
            assertTrue(monster.battle().power() > 0, "对手战力应为正:" + monster.code());
            assertTrue(Set.of(ActionDef.BATTLE_NORMAL, ActionDef.BATTLE_ELITE, ActionDef.BATTLE_BOSS)
                    .contains(monster.battle().kind()), "战斗档位非法:" + monster.code());
            assertNotNull(CONTENT.action(monster.code()), "怪物码应能被 action() 解析:" + monster.code());
        }
        assertTrue(!CONTENT.monsters().isEmpty(), "怪物表为空");
    }

    @Test
    void repairStonesNeverComeFromPlainActions() {
        for (ActionDef action : CONTENT.actions()) {
            action.inputs().forEach(i -> assertNotEquals(HomesteadConst.ITEM_REPAIR_STONE, i.item(),
                    "修具石不能当动作输入:" + action.code()));
            action.yields().forEach(y -> assertNotEquals(HomesteadConst.ITEM_REPAIR_STONE, y.item(),
                    "修具石只能由战斗/探险产出:" + action.code()));
        }
        assertEquals("REPAIR", CONTENT.item(HomesteadConst.ITEM_REPAIR_STONE).category());
    }

    @Test
    void actionLevelGatesAreAscendingWithinSkill() {
        for (SkillDef skill : CONTENT.skills()) {
            // 工坊动作单独挂在 70 级,不参与「档位递增」这条
            int prev = 0;
            for (ActionDef action : CONTENT.actionsOf(skill.code())) {
                if (action.needsBuilding()) {
                    continue;
                }
                assertTrue(action.level() >= prev, "档位门槛应递增:" + action.code());
                prev = action.level();
            }
        }
    }

    @Test
    void workshopActionsAreGatedByBuilding() {
        int gated = 0;
        for (ActionDef action : CONTENT.actions()) {
            if (action.needsBuilding()) {
                gated++;
                assertNotNull(CONTENT.building(action.requireBuilding()), "场地不存在:" + action.code());
                assertTrue(action.requireBuildingLevel() > 0, "场地等级门槛缺失:" + action.code());
                assertEquals(70, action.level(), "工坊动作门槛应为 70:" + action.code());
            }
        }
        assertEquals(CONTENT.buildings().stream().filter(building -> building.unlockAction() != null).count(), gated);
    }

    @Test
    void buildingsAreCompleteAndUnlockKnownActions() {
        Set<String> codes = new HashSet<>();
        for (BuildingDef building : CONTENT.buildings()) {
            assertTrue(codes.add(building.code()), "场地编码重复:" + building.code());
            if (BuildingDef.GROUP_DECOR.equals(building.group())) {
                assertEquals(1, building.maxLevel(), "摆件只建 1 级:" + building.code());
                assertEquals(1, building.steps().size(), "摆件只有 1 条施工步骤:" + building.code());
                assertNull(building.unlockAction(), "摆件不解锁动作:" + building.code());
            } else {
                assertEquals(BuildingDef.GROUP_YARD, building.group(), "场地的分组只能是 YARD:" + building.code());
                assertEquals(10, building.maxLevel(), "场地上限不符:" + building.code());
                assertEquals(building.maxLevel(), building.steps().size(), "场地档数应等于上限:" + building.code());
                assertNull(building.nextStep(building.maxLevel()));
            }
            if (HomesteadConst.TASK_DESK.equals(building.code())) {
                // 任务台只降冷却/加并行,不加属性也不解锁动作
                assertTrue(building.effects().isEmpty(), "任务台不加属性:" + building.code());
                assertNull(building.skill(), "任务台不挂技能:" + building.code());
                assertNull(building.unlockAction(), "任务台不解锁动作:" + building.code());
            } else if (HomesteadConst.APPRENTICE_ACADEMY.equals(building.code())) {
                // 学堂只作学徒解锁门槛,不加属性也不解锁动作
                assertTrue(building.effects().isEmpty(), "学堂不加属性:" + building.code());
                assertNull(building.skill(), "学堂不挂技能:" + building.code());
                assertNull(building.unlockAction(), "学堂不解锁动作:" + building.code());
            } else {
                assertTrue(!building.effects().isEmpty(), "场地缺效果:" + building.code());
            }
            building.steps().forEach(step -> step.materials()
                    .forEach(material -> assertNotNull(CONTENT.item(material.item()))));
            if (building.unlockAction() != null) {
                ActionDef action = CONTENT.action(building.unlockAction());
                assertNotNull(action, "场地解锁的动作不存在:" + building.code());
                assertEquals(building.code(), action.requireBuilding(), "动作与场地门槛不一致:" + action.code());
            }
        }
    }

    @Test
    void venueEffectsOnlyTargetOwnSkillOrAll() {
        for (BuildingDef building : CONTENT.buildings()) {
            for (BuildingDef.EffectDef effect : building.effects()) {
                if (building.skill() == null) {
                    assertEquals(EffectKind.TARGET_ALL, effect.target(), "无技能场地只能给全局效果:" + building.code());
                } else {
                    assertTrue(EffectKind.TARGET_ALL.equals(effect.target()) || building.skill().equals(effect.target()),
                            "技能场地只能指向本技能或 ALL:" + building.code() + "/" + effect.kind());
                }
            }
        }
        // 主增益已从类别目标收窄到本技能码：同类采集/加工场地不再互相叠加
        assertEquals("WOOD", CONTENT.building("LUMBER_YARD").effects().get(0).target());
        assertEquals("FORAGE", CONTENT.building("HERB_SHED").effects().get(0).target());
        assertEquals("COOKING", CONTENT.building("STOVE_HOUSE").effects().get(0).target());
        assertEquals("ALCHEMY", CONTENT.building("ALCHEMY_LAB").effects().get(0).target());
        assertEquals("FISHING", CONTENT.building("FISH_POND").effects().get(0).target());
        assertEquals("BREWING", CONTENT.building("WINE_CELLAR").effects().get(0).target());
        assertEquals("TRADE", CONTENT.building("TRADE_OFFICE").effects().get(0).target());
        assertEquals("ENHANCE", CONTENT.building("QUENCH_ROOM").effects().get(0).target());
    }

    @Test
    void everySkillHasOneLevelDecorThatOnlyBoostsItsOwnSpeed() {
        var decor = CONTENT.buildings().stream()
                .filter(building -> BuildingDef.GROUP_DECOR.equals(building.group()))
                .toList();
        assertEquals(14, decor.size(), "14 门技能各一座摆件");
        assertEquals(14, decor.stream().map(BuildingDef::skill).distinct().count(), "摆件不重复覆盖技能");
        for (BuildingDef building : decor) {
            assertEquals(building.skill(), building.effects().get(0).target(), "摆件只指本技能:" + building.code());
            assertEquals(EffectKind.SPEED, building.effects().get(0).kind(), "摆件只给速度:" + building.code());
            assertEquals(50, building.effects().get(0).bp(), "1 级 +50bp:" + building.code());
            assertEquals(1, building.effects().size(), "摆件只有一条效果:" + building.code());
            assertEquals(1, building.nextStep(0).materials().size(), "摆件只吃一件本门材料:" + building.code());
            assertNotNull(CONTENT.skill(building.skill()));
        }
    }

    @Test
    void tradeSiteStepsUseTheirOwnSkillOutput() {
        for (BuildingDef site : CONTENT.buildings()) {
            SkillDef owner = site.skill() == null ? null : CONTENT.skill(site.skill());
            if (owner == null) {
                continue;
            }
            // 服务技能没有动作产出,服务场地刻意不吃本门特产(否则先有产出才能建场地)
            if (SkillDef.KIND_SERVICE.equals(owner.kind())) {
                continue;
            }
            Set<String> own = new HashSet<>();
            for (ActionDef action : CONTENT.actionsOf(site.skill())) {
                action.yields().forEach(yield -> own.add(yield.item()));
            }
            assertFalse(own.isEmpty(), "本门工作没有产出:" + site.code());
            for (int level = 0; level < site.maxLevel(); level++) {
                assertTrue(site.nextStep(level).materials().stream().anyMatch(material -> own.contains(material.item())),
                        "场地升级不吃本门产出:" + site.code() + " L" + (level + 1));
            }
        }
    }

    @Test
    void sitesChargeProgressivelyForWorkAndMaterialsWithinReadableCaps() {
        for (String code : List.of("VITALITY", "QI", "SPIRIT", "ATTACK", "MELEE", "RANGED", "MAGIC", "LUMBER_YARD")) {
            BuildingDef site = CONTENT.building(code);
            long previousPayment = 0;
            for (var step : site.steps()) {
                assertTrue(step.coins() > previousPayment, code);
                assertFalse(step.materials().isEmpty(), code);
                previousPayment = step.coins();
            }
        }
        Set<String> semi = Set.of("WOOD_PLANK", "TIMBER_TRUSS", "IRON_BRACKET", "IRON_INGOT");
        Set<String> gear = new HashSet<>();
        CONTENT.equipment().forEach(item -> gear.add(item.code()));
        CONTENT.tools().forEach(tool -> gear.add(tool.code()));
        Set<String> raw = new HashSet<>();
        Set<String> produced = new HashSet<>();
        CONTENT.actions().forEach(action -> action.yields().forEach(yield -> {
            produced.add(yield.item());
            if (action.inputs().isEmpty()) raw.add(yield.item());
        }));
        for (BuildingDef site : CONTENT.buildings()) {
            boolean decor = BuildingDef.GROUP_DECOR.equals(site.group()) || site.maxLevel() == 1;
            for (var step : site.steps()) {
                for (var material : step.materials()) {
                    String item = material.item();
                    long qty = material.qty();
                    assertTrue(qty >= 1, site.code() + " 素材数量必须为正:" + item + "=" + qty);
                    if (decor) {
                        assertTrue(qty <= 99, site.code() + " 摆件素材应不足一百:" + item + "=" + qty);
                    } else if (gear.contains(item)) {
                        assertTrue(qty <= 99, site.code() + " 装备素材应不足一百:" + item + "=" + qty);
                    } else if (semi.contains(item) || item.endsWith("_FIELD_ITEM")) {
                        assertTrue(qty <= 20000, site.code() + " 半成品素材应到万级封顶:" + item + "=" + qty);
                    } else if (raw.contains(item) || !produced.contains(item)) {
                        assertTrue(qty <= 300000, site.code() + " 基础采集素材应到数十万封顶:" + item + "=" + qty);
                    } else {
                        assertTrue(qty <= 4000, site.code() + " 复杂加工素材应压到几千:" + item + "=" + qty);
                    }
                }
            }
        }
    }

    @Test
    void retiredSkillSitesAreRemoved() {
        for (String code : List.of("MILL_HOUSE", "FISHERY_SHED", "DAIRY_HOUSE", "SALVAGE_SHED", "CONVERT_STAND",
                "DECOR_MILL", "DECOR_FISHERY", "DECOR_DAIRY", "DECOR_SALVAGE", "DECOR_CONVERT")) {
            assertNull(CONTENT.building(code), "退役建筑应移除:" + code);
        }
    }

    @Test
    void constructionTakesRealDaysEvenWithAllMaterialsReady() {
        long day = java.time.Duration.ofDays(1).toMillis();
        long start = 123456789L;
        long now = start;
        int[] elapsed = {1, 4, 9, 17, 29, 47, 73, 111, 164, 240};
        for (int level = 0; level < elapsed.length; level++) {
            now = CONTENT.constructionSchedule(level).finishAt(now);
            assertEquals(elapsed[level] * day, now - start, "升级到 " + (level + 1));
        }
        assertEquals(start, CONTENT.constructionSchedule(0).constructionAt(start));
        assertEquals(start + day, CONTENT.constructionSchedule(0).finishAt(start));
        assertEquals(start + 20 * day, CONTENT.constructionSchedule(9).constructionAt(start));
        assertEquals(start + 76 * day, CONTENT.constructionSchedule(9).finishAt(start));
        var step = CONTENT.building("LUMBER_YARD").nextStep(9);
        assertEquals(4054824L, step.coins());
        assertEquals(Map.of("AGARWOOD", 168000L, "SUNKEN_WOOD", 176000L, "TIMBER_TRUSS", 9600L, "IRON_BRACKET", 14400L,
                        "IRON_BIRCH", 240000L, "P2_WOOD_T9_FIELD_ITEM", 12000L),
                step.materials().stream().collect(java.util.stream.Collectors.toMap(ActionDef.ItemAmount::item, ActionDef.ItemAmount::qty)));
        for (BuildingDef site : CONTENT.buildings()) {
            for (int level = 0; level < site.maxLevel(); level++) {
                var codes = site.nextStep(level).materials().stream().map(ActionDef.ItemAmount::item).toList();
                assertTrue(!codes.isEmpty(), site.code());
                if (level >= 3) assertTrue(codes.contains("TIMBER_TRUSS"), site.code());
                if (level >= 6) assertTrue(codes.contains("IRON_BRACKET"), site.code());
            }
        }
    }

    @Test
    void everyYieldInputRareAndRecipePointsToKnownItem() {
        CONTENT.actions().forEach(a -> {
            a.inputs().forEach(i -> assertNotNull(CONTENT.item(i.item())));
            a.yields().forEach(y -> assertNotNull(CONTENT.item(y.item())));
            a.rares().forEach(rare -> {
                assertNotNull(CONTENT.item(rare.item()), "稀有掉落引用未知物品:" + a.code());
                assertTrue(rare.chancePpm() > 0 || rare.chanceBp() > 0, "稀有掉落应有概率:" + a.code());
            });
        });
        CONTENT.tools().forEach(t -> t.steps().forEach(s ->
                s.materials().forEach(m -> assertNotNull(CONTENT.item(m.item())))));
    }

    @Test
    void everyItemCanBeObtainedAndHasANonSaleUse() {
        Set<String> serviceFinds = new HashSet<>();
        for (var service : com.ihomy.homestead.core.HomesteadServiceFind.values()) {
            for (int tier = 1; tier <= 9; tier++) {
                var item = CONTENT.item(service.code(tier));
                assertEquals(tier, CONTENT.tierOfItem(item.code()));
                assertEquals(service.name(), item.serviceSkill());
                assertEquals(0, item.sellPrice());
                assertTrue(CONTENT.swapPool(item.code()).isEmpty());
                serviceFinds.add(item.code());
            }
        }
        Set<String> reachable = new HashSet<>(serviceFinds);
        for (var d : RiverDiscipline.values()) {
            assertEquals(0, CONTENT.item(d.material()).sellPrice());
            assertEquals(d.tier, CONTENT.tierOfItem(d.material()));
            assertTrue(CONTENT.swapPool(d.material()).isEmpty());
            reachable.add(d.material());
        }
        reachable.add(HomesteadConst.ITEM_REPAIR_STONE);
        for (var pack : CONTENT.questContent().exchange()) {
            if (!QuestDef.KIND_PACK.equals(pack.kind())) continue;
            var pool = QuestBoard.questPool(CONTENT, pack.pool());
            var rewards = QuestBoard.openPack(pack, pool, 1L, 0, "2026-49");
            assertEquals(QuestBoard.RARITY_RARE.equals(pack.pool()) ? 2L : 1L, rewards.get(QuestDef.TASK_CRYSTAL));
            reachable.addAll(rewards.keySet());
        }
        assertEquals(0, CONTENT.sellPrice(QuestDef.TASK_CRYSTAL));
        CONTENT.shops().forEach(shop -> {
            if (shop.item() != null) reachable.add(shop.item());
            shop.pool().forEach(loot -> reachable.add(loot.item()));
        });
        // 怪物是独立来源:能在地图里打赢就能拿到它的产出与稀有(不再经工作动作)
        for (ActionDef monster : CONTENT.monsters()) {
            monster.yields().forEach(amount -> reachable.add(amount.item()));
            monster.rares().forEach(drop -> reachable.add(drop.item()));
        }
        CONTENT.wilds().enemies().forEach(enemy -> enemy.yields().forEach(drop -> reachable.add(drop.item())));
        int previousSize;
        do {
            previousSize = reachable.size();
            for (ActionDef action : CONTENT.actions()) {
                if (action.inputs().stream().allMatch(amount -> reachable.contains(amount.item()))) {
                    action.yields().forEach(amount -> reachable.add(amount.item()));
                    action.rares().forEach(drop -> reachable.add(drop.item()));
                }
            }
        } while (reachable.size() > previousSize);

        Set<String> used = new HashSet<>(Set.of(HomesteadConst.ITEM_REPAIR_STONE, HomesteadConst.RARE_SHARD_ITEM,
                HomesteadConst.REFINE_ITEM, HomesteadConst.ASCEND_ITEM, QuestDef.TASK_CRYSTAL, "FORGE_CHARM"));
        used.addAll(serviceFinds);
        for (var route : HomesteadStarRoutes.routes()) {
            assertTrue(reachable.contains(route.sky().recordItem()), route.code());
            reachable.add(route.mapItem());
            used.add(route.sky().recordItem());
            used.add(route.mapItem());
        }
        // 保养件在修复工具时吃、加急券在服务加急端点吃,都不挂在工作动作 inputs 上
        used.addAll(HomesteadConst.MAINTENANCE_CODES);
        used.addAll(HomesteadConst.RUSH_CODES);
        CONTENT.actions().forEach(action -> action.inputs().forEach(material -> used.add(material.item())));
        // 怪物出战也要吃补给/箭矢等消耗
        CONTENT.monsters().forEach(monster -> monster.inputs().forEach(material -> used.add(material.item())));
        CONTENT.tools().forEach(tool -> tool.steps().forEach(step -> step.materials().forEach(m -> used.add(m.item()))));
        CONTENT.buildings().forEach(building -> building.steps().forEach(step -> step.materials().forEach(m -> used.add(m.item()))));
        CONTENT.equipment().stream().filter(EquipmentDef::craftable)
                .forEach(gear -> gear.craft().materials().forEach(m -> used.add(m.item())));
        // 奇境原件和合并图在独立图样目录。整张图的材料可达，才算有实际用途。
        CONTENT.crafting().blueprints().stream().filter(bp -> HomesteadCrafting.WILD.equals(bp.source()) || HomesteadCrafting.RIVER.equals(bp.source()))
                .forEach(bp -> {
                    assertTrue(bp.materials().stream().allMatch(m -> reachable.contains(m.item())), bp.code());
                    bp.materials().forEach(m -> used.add(m.item()));
                });
        CONTENT.enhance().levels().forEach(level -> level.materials().forEach(m -> used.add(m.item())));
        CONTENT.regions().forEach(region -> region.supplies().forEach(m -> used.add(m.item())));
        // 宝石走工坊合成端点(GEAR 队列)而不是工作动作;用途是镶进装备、或作为高一阶宝石的配方输入
        CONTENT.gems().forEach(gem -> {
            reachable.add(gem.code());
            used.add(gem.code());
            gem.craft().gems().forEach(input -> used.add(input.code()));
            gem.craft().materials().forEach(material -> used.add(material.item()));
        });
        for (ItemDef item : CONTENT.items()) {
            if (CONTENT.crafting().retiredItem(item.code())) {
                continue;
            }
            if (ItemDef.CAT_BOOK.equals(item.category())) {
                // 技能书走副本/宝箱的独立概率掷点,不进固定掉落池;用途是学技能而不是进配方
                assertNotNull(CONTENT.battleSkill(item.code().substring("BOOK_".length())), "技能书没有对应技能: " + item.code());
                assertTrue(CONTENT.shops().stream().anyMatch(shop -> shop.bookPpm() > 0), "宝箱不掉技能书");
                assertEquals(0, item.sellPrice());
                continue;
            }
            // 技能精华走副产物通道(引擎按技能掷点),没有产出动作;宝石配方上线前先按白名单放行
            if (item.code().startsWith(HomesteadConst.ESSENCE_PREFIX)) {
                assertEquals(ItemDef.CAT_MATERIAL, item.category());
                assertTrue(item.sellPrice() > 0);
                continue;
            }
            assertTrue(reachable.contains(item.code()), "缺少来源: " + item.code());
            assertTrue(item.consumable() || used.contains(item.code()), "缺少用途: " + item.code());
        }
    }

    @Test
    void mealsAndDrinksUsePreparedIngredients() {
        Set<String> prepared = new HashSet<>();
        for (String skill : List.of("DAIRY", "FISHERY", "MILL")) {
            CONTENT.actionsOf(skill).forEach(action -> action.yields().forEach(m -> prepared.add(m.item())));
        }
        prepared.add("BERRY_MASH");
        for (String trade : Set.of("COOKING", "BREWING")) {
            CONTENT.actionsOf(trade).stream().filter(action -> CONTENT.production().action(action.code()) == null)
                    .filter(action -> !"PRESS_BERRIES".equals(action.code())).forEach(action -> assertTrue(
                    action.inputs().stream().anyMatch(m -> prepared.contains(m.item())), action.code()));
        }
        for (var chain : CONTENT.production().foodChains()) {
            var steps = chain.actions();
            assertEquals(chain.tier() <= 3 ? 2 : chain.tier() <= 6 ? 3 : 4, steps.size(), chain.item());
            for (int i = 1; i < steps.size(); i++) {
                String previous = CONTENT.action(steps.get(i - 1)).yields().getFirst().item();
                assertTrue(CONTENT.action(steps.get(i)).inputs().stream().anyMatch(m -> previous.equals(m.item())), chain.item());
            }
        }
    }

    @Test
    void foodWorkshopsCoverEveryBandAndUseTheirOwnHarvests() {
        assertEquals(List.of("CRAFT", "SEWING", "FISHERY", "SMITH", "DAIRY", "MILL", "COOKING", "BREWING", "ALCHEMY"),
                CONTENT.skills().stream()
                .filter(skill -> "process".equals(skill.group())).sorted(java.util.Comparator.comparingInt(SkillDef::sort))
                .map(SkillDef::code).toList());
        for (var line : Map.of("MILL", "FARM", "FISHERY", "FISHING").entrySet()) {
            var work = CONTENT.actionsOf(line.getKey());
            Set<String> materials = new HashSet<>();
            for (String skill : List.of(line.getKey(), line.getValue())) {
                CONTENT.actionsOf(skill).forEach(action -> action.yields().forEach(m -> materials.add(m.item())));
            }
            // 地区专料加工会在同阶追加一条替代配方,所以这里只校验「同阶两档」的下限
            assertTrue(work.size() >= 20, line.getKey());
            for (int level : HomesteadTier.LEVELS) assertTrue(
                    work.stream().filter(a -> a.level() == level).count() >= 2, line.getKey() + " Lv." + level);
            for (int level : List.of(120, 140)) assertEquals(1, work.stream().filter(a -> a.level() == level).count());
            for (ActionDef action : work) {
                action.inputs().forEach(m -> assertTrue(materials.contains(m.item()), action.code()));
                // 低阶(1/13/25)不出稀有,只有 37 级起的动作才有稀有产物
                if (!action.rares().isEmpty()) {
                    assertTrue(action.rares().stream().anyMatch(r -> CONTENT.item(r.item()).consumable()), action.code());
                }
            }
        }
    }

    @Test
    void recipeAccessRequiresAReachableSourceEvenWhenRecipesFormACycle() {
        var left = new ActionDef("LEFT", "MILL", "", "", 1, 5, 8, List.of(ActionDef.ItemAmount.of("B", 1)),
                List.of(ActionDef.ItemAmount.of("A", 1)), null, null, null, null, null, null);
        var right = new ActionDef("RIGHT", "MILL", "", "", 1, 5, 8, left.yields(), left.inputs(),
                null, null, null, null, null, null);
        var late = new ActionDef("LATE", "FARM", "", "", 13, 5, 8, null, left.inputs(),
                null, null, null, null, null, null);
        var early = new ActionDef("EARLY", "FARM", "", "", 1, 5, 8, null, left.inputs(),
                null, null, null, null, null, null);
        assertThrows(IllegalStateException.class, () -> HomesteadItemTiers.validateRecipeAccess(List.of(left, right, late)));
        assertDoesNotThrow(() -> HomesteadItemTiers.validateRecipeAccess(List.of(left, right, late, early)));
    }

    @Test
    void consumablesCarrySaneBuff() {
        int consumables = 0;
        for (ItemDef item : CONTENT.items()) {
            if (!item.consumable()) {
                continue;
            }
            consumables++;
            ItemDef.BuffDef buff = item.buff();
            assertTrue(buff.bp() > 0, "buff 数值应为正:" + item.code());
            if (ItemDef.BuffDef.KIND_RESTORE_MP.equals(buff.kind())) {
                assertEquals(0, buff.minutes(), "即时回蓝不应创建定时增益");
                assertTrue(buff.bp() >= 12 && buff.bp() <= 28, item.code());
            } else {
                assertTrue(buff.minutes() > 0, "buff 时长应为正:" + item.code());
            }
            assertTrue(Set.of(ItemDef.BuffDef.KIND_SPEED, ItemDef.BuffDef.KIND_XP,
                            ItemDef.BuffDef.KIND_YIELD, ItemDef.BuffDef.KIND_RARE,
                            ItemDef.BuffDef.KIND_EFFICIENCY, ItemDef.BuffDef.KIND_SAVE,
                            ItemDef.BuffDef.KIND_POWER, ItemDef.BuffDef.KIND_HEAL,
                            ItemDef.BuffDef.KIND_GATHER_PROCESS, ItemDef.BuffDef.KIND_RESTORE_MP,
                            ItemDef.BuffDef.KIND_REGEN_HP, ItemDef.BuffDef.KIND_REGEN_MP,
                            ItemDef.BuffDef.KIND_SELL_BONUS, ItemDef.BuffDef.KIND_WEAR_GUARD,
                            ItemDef.BuffDef.KIND_RARE_GUARANTEE).contains(buff.kind()),
                    "buff 类型非法:" + item.code());
            assertTrue(Set.of(EffectKind.TARGET_ALL, EffectKind.TARGET_GATHER, EffectKind.TARGET_PROCESS,
                            EffectKind.TARGET_COMBAT, EffectKind.TARGET_REFINE,
                            EffectKind.TARGET_SERVICE, EffectKind.TARGET_WORKSHOP).contains(buff.target())
                            || CONTENT.skill(buff.target()) != null,
                    "buff 目标非法:" + item.code());
        }
        assertTrue(consumables >= 30, "料理种类偏少:" + consumables);
    }

    @Test
    void contentVersionIsStableAcrossInstances() {
        assertEquals(CONTENT.contentVersion(), new HomesteadContent().contentVersion());
    }

    @Test
    void unknownCodesReturnNull() {
        assertNull(CONTENT.skill("NOPE"));
        assertNull(CONTENT.item("NOPE"));
        assertNull(CONTENT.action("NOPE"));
        assertNull(CONTENT.tool("NOPE"));
        assertNull(CONTENT.toolOfAction("NOPE"));
        assertNull(CONTENT.gear("NOPE"));
        assertNull(CONTENT.building("NOPE"));
        assertEquals(0, CONTENT.sellPrice("NOPE"));
    }

    @Test
    void serviceXpKeepsTheSameHourlyPaceAsTimedWork() {
        // 各档经验按当前生产目录折算，不能退回兼容表的旧时薪。
        int[] expected = {7_200, 9_360, 13_500, 16_691, 54_000, 172_800, 453_600, 691_200, 1_081_600};
        for (int tier = 1; tier <= expected.length; tier++) {
            assertEquals(expected[tier - 1], CONTENT.timedXpPerHour(tier), "第 " + tier + " 阶计时技能中位");
            for (String kind : List.of(HomesteadTrade.CONVERT, HomesteadTrade.TRADE,
                    HomesteadTrade.ENHANCE, HomesteadServiceTime.SALVAGE)) {
                long xp = CONTENT.serviceXpPerItem(kind, tier);
                long seconds = HomesteadServiceTime.baseMs(kind, tier) / 1000;
                double rate = xp * 3600.0 / seconds;
                double bound = 1800.0 / seconds + 1;
                assertTrue(Math.abs(rate - expected[tier - 1]) <= bound,
                        kind + " 第 " + tier + " 档单件 " + xp + " 经验、" + seconds + "s,折 " + Math.round(rate)
                                + " xp/h,应贴住计时技能 " + expected[tier - 1]);
            }
        }
        assertEquals(10L, CONTENT.serviceXpPerItem(HomesteadTrade.CONVERT, 1));
        assertEquals(22_834L, CONTENT.serviceXpPerItem(HomesteadTrade.CONVERT, 9));
        assertEquals(43_564L, CONTENT.serviceXpPerItem(HomesteadTrade.ENHANCE, 9), "强化一手 145s,按九档中位折算");
        // 档位越界按首/末档
        assertEquals(10L, CONTENT.serviceXpPerItem(HomesteadTrade.CONVERT, 0));
        assertEquals(22_834L, CONTENT.serviceXpPerItem(HomesteadTrade.CONVERT, 12));
        assertEquals(7_200, CONTENT.timedXpPerHour(0));
        assertEquals(1_081_600, CONTENT.timedXpPerHour(99));
    }

    @Test
    void activeWorkshopRecipesAndWeekliesKeepUpWithNewProduction() {
        assertEquals(196L, CONTENT.action("FORGE_BRACKET").xp(), "四阶按同阶基准时薪校准");
        assertEquals(8_448L, CONTENT.action("P2_WOOD_T9_CARE").xp(), "新版经验只计算一次");
        assertEquals(406L * 32, CONTENT.action("MAKE_ROSEWOOD_BLOCK").xp());
        assertEquals(1_270L * 32, CONTENT.action("CAST_HEAVEN_STONE").xp());
        assertEquals(915L * 32, CONTENT.action("WEDDING_DRESS").xp());
        assertEquals(2_766L * 32, CONTENT.action("NINE_TURN_RITE").xp());
        assertEquals(2_766L * 32, CONTENT.action("HUNDRED_FORGINGS").xp());
        assertEquals(2_268L * 32, CONTENT.action("ALL_THINGS_FLOW").xp());
        assertEquals(915L * 32, CONTENT.timedXpAt("CRAFT", 140));
        assertEquals(554L, CONTENT.action("SEVEN_STAR").xp(), "已退役的在途旧工单不重新定价");
        for (String skill : List.of("COOKING", "BREWING")) {
            int atHundred = CONTENT.timedXpAt(skill, 100);
            assertTrue(atHundred > 8_000);
            assertEquals(atHundred, CONTENT.timedXpAt(skill, 140), "周常不被隐藏的旧食饮覆盖");
        }
    }

    @Test
    void timeIsAppliedExactlyOnceAndDoesNotInflateTheExperienceReward() {
        assertEquals(3L, CONTENT.action("G2_WOOD_T1_A").seconds());
        assertEquals(105L, CONTENT.action("G2_WOOD_T9_MAIN").seconds());
        assertEquals(141L, CONTENT.action("G2_WOOD_M120").seconds());
        assertEquals(182L, CONTENT.action("G2_WOOD_M140").seconds());
        for (ActionDef source : CONTENT.production().baseActions()) {
            var active = CONTENT.action(source.code());
            assertEquals(source.seconds(), HomesteadPace.originalSeconds(active), source.code());
            assertEquals(active.seconds(), CONTENT.production().action(source.code()).seconds());
            assertEquals(source.xp(), active.xp());
        }
        assertEquals(102_000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.TRADE, 9));
        assertEquals(348_000L, HomesteadServiceTime.craftMs(HomesteadServiceTime.GEAR, 9));
        assertEquals(348_000L, HomesteadServiceTime.craftMs(HomesteadServiceTime.HAND, 3));
        assertEquals(30_000L, HomesteadServiceTime.baseMs(HomesteadServiceTime.EXCHANGE, 9));
        for (ActionDef monster : CONTENT.monsters()) assertEquals(monster, HomesteadPace.timed(monster));
    }

    @Test
    void eachTierOffersFasterBaseExperienceThanRepeatingEasierWork() {
        for (String code : List.of("WOOD", "FORAGE", "STONE", "FISHING", "RANCH", "FARM",
                "CRAFT", "SEWING", "SMITH", "ALCHEMY", "COOKING", "BREWING", "STARGAZING", "GEMCUTTING")) {
            var actions = CONTENT.production().visibleActions(CONTENT.actionsOf(code));
            for (int level : actions.stream().map(ActionDef::level).distinct().toList()) {
                java.util.function.ToDoubleFunction<ActionDef> rate = action -> action.xp() * 10_000.0 / action.baseMs();
                double current = actions.stream().filter(a -> a.level() == level).mapToDouble(rate).max().orElseThrow();
                double earlier = actions.stream().filter(a -> a.level() < level).mapToDouble(rate).max().orElse(0.0);
                assertTrue(current > earlier, code + " Lv." + level + " " + current + " <= " + earlier);
            }
        }
    }

    @Test
    void eachPracticeTierHasOrdinaryInputsAndNoRareOrGemCost() {
        for (int tier = 1; tier <= 9; tier++) {
            var cut = CONTENT.action("POLISH_T" + tier);
            var stone = CONTENT.production().material(cut.inputs().getFirst().item());
            assertEquals(tier, stone.tier());
            assertEquals("STONE", stone.skill());
            assertEquals(1, cut.inputs().size());
            var lens = CONTENT.item(cut.yields().getFirst().item());
            assertTrue(lens.consumable());
            assertEquals(HomesteadStarRoutes.SKILL, lens.buff().target());
            assertEquals("XP", lens.buff().kind());
            assertEquals(300 + tier * 100, lens.buff().bp());
            assertTrue(lens.sellPrice() > 0);
            var observe = CONTENT.actionsOf(HomesteadStarRoutes.SKILL).get(tier - 1);
            assertTrue(HomesteadStarRoutes.observation(observe));
            assertTrue(observe.inputs().isEmpty());
            if (tier >= 5) {
                for (ActionDef job : List.of(cut, observe)) {
                    assertEquals(CONTENT.timedXpFor(1_000L * HomesteadPace.originalSeconds(job), tier), job.xp());
                }
            }
        }
    }

    @Test
    void lowLevelServiceUsesTheActualTimeButCannotClaimTheFullHighTierRate() {
        assertEquals(204L, CONTENT.serviceXpPerItem(HomesteadTrade.TRADE, 9, 1));
        assertEquals(152L, CONTENT.serviceXpPerItem(HomesteadTrade.CONVERT, 9, 1));
        assertEquals(290L, CONTENT.serviceXpPerItem(HomesteadTrade.ENHANCE, 9, 1));
        assertEquals(232L, CONTENT.serviceXpPerItem(HomesteadServiceTime.SALVAGE, 9, 1));
        assertEquals(240L, CONTENT.timedXpFor(120_000L, 9, 1));
        assertEquals(16L, CONTENT.serviceXpPerItem(HomesteadTrade.TRADE, 1, 150));
        assertEquals(30_645L, CONTENT.serviceXpPerItem(HomesteadTrade.TRADE, 9, 100));
    }

    @Test
    void craftXpKeepsTheSameHourlyPaceAsTimedWork() {
        // 制造类(工具升阶/装备打造/副手)同样占着唯一工作位:按该件基准工时折成同档计时技能的经验
        assertEquals(20L, CONTENT.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.TOOL, 1), 1));
        assertEquals(36_053L, CONTENT.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.TOOL, 9), 9));
        assertEquals(36_053L, CONTENT.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.GEAR, 9), 9));
        // 副手工期表按阶记(1–3),经验档位按该阶门槛等级(50/75/100 → 5/7/9 档)
        assertEquals(450L, CONTENT.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.HAND, 1), 5));
        assertEquals(36_053L, CONTENT.timedXpFor(HomesteadServiceTime.rewardMs(HomesteadServiceTime.HAND, 3), 9));
        // 工期为 0 或档位越界仍按首/末档给至少 1 秒的量,不抛错
        assertEquals(300L, CONTENT.timedXpFor(0L, 99));
        assertEquals(2L, CONTENT.timedXpFor(1_000L, -3));
    }
}
