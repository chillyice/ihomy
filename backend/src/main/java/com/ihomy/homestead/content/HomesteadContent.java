package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.core.HomesteadGems;
import com.ihomy.homestead.core.HomesteadMerge;
import com.ihomy.homestead.core.HomesteadPace;
import com.ihomy.homestead.core.HomesteadProfessions;
import com.ihomy.homestead.core.HomesteadServiceTime;
import com.ihomy.homestead.core.HomesteadTier;
import com.ihomy.homestead.core.HomesteadMarket;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 小院慢生活内容配置(content/homestead/*.json,classpath):
 * 技能 / 物品 / 动作 / 工具 / 装备(蓝本 + 品质 + 词缀池 + 套装) / 场地 / 探险(区域 + 商店)。
 * 启动即装载、校验不过即失败(内容完整性优先于可用性)。
 * content_version = sha256(按文件名排序拼接「文件名 + 内容」),写入存档用于内容升级后的口径核对。
 * 数值只在这里维护一份,引擎与前端都从这里取,禁止第二份数值来源。
 */
@Slf4j
@Component
public class HomesteadContent {
    static final Set<String> RETIRED_SKILLS = Set.of("DAIRY", "FISHERY", "MILL", "CONVERT", "SALVAGE");

    /** 产出独占校验里代表怪物的归属前缀(怪物不绑生活技能) */
    private static final String MONSTER_OWNER_PREFIX = "monster/";

    private final int maxLevel;
    private final int[] xpToNext;
    /** 九个阶位的计时技能 xp/小时中位:服务技能的单件经验按同一节奏折算 */
    private final int[] timedXpPerHour;
    private final List<SkillDef> skills;
    private final List<SkillDef> activeSkills;
    private final List<ItemDef> activeItems;
    private final List<ActionDef> activeActions;
    private final Map<String, List<ActionDef>> activeBySkill;
    private final Map<String, ActionDef> activeByCode;
    private final List<ProfessionDef> professions;
    private final List<BattleDifficulty> difficulties;
    private final Map<String, SkillDef> skillByCode;
    private final HomesteadProductionCatalog production;
    private final HomesteadWildCatalog wilds;
    private final List<ItemDef> items;
    private final Map<String, ItemDef> itemByCode;
    private final HomesteadItemTiers itemTiers;
    private final Set<String> ordinaryTradeItems;
    private final List<ActionDef> actions;
    /** 战斗怪物(monsters.json):结构同工作动作但不绑生活技能,战斗引擎按码取 */
    private final List<ActionDef> monsters;
    private final Map<String, ActionDef> monsterByCode;
    private final Map<String, ActionDef> actionByCode;
    private final Map<String, List<ActionDef>> actionsBySkill;
    /** 采集地区(每技能每阶一个):地区动作只放这里,不进 actions,免得污染任务/副本的可用动作集合 */
    private final List<ZoneDef> zones;
    private final Map<String, ActionDef> zoneByCode;
    private final List<ToolDef> tools;
    private final Map<String, ToolDef> toolByCode;
    private final Map<String, ToolDef> toolByAction;
    private final Map<String, List<ToolDef>> toolsBySkill;
    private final List<EquipmentDef> equipment;
    private final Map<String, EquipmentDef> equipmentByCode;
    private final HomesteadCrafting crafting;
    /** 合并蓝本(source=MERGE):同格两件材质版合成的第三件,不进装备网格、图鉴计数与掉落池 */
    private final List<EquipmentDef> mergedGear;
    private final Map<String, GearMergeDef> mergeRecipeByCode;
    private final Map<String, GearMergeDef> mergeRecipeByPair;
    private final List<RarityDef> rarities;
    private final Map<String, RarityDef> rarityByCode;
    private final List<GearSetDef> gearSets;
    private final Map<String, GearSetDef> gearSetByCode;
    private final List<AffixDef> affixPool;
    private final List<EquipmentDef> dropGear;
    private final List<BuildingDef> buildings;
    private final List<BuildingDef.Schedule> constructionSchedule;
    private final ConstructionAccelerationDef constructionAcceleration;
    private volatile ConstructionValues constructionValues;
    private final Map<String, BuildingDef> buildingByCode;
    private final List<ExpeditionDef.Region> regions;
    private final Map<String, ExpeditionDef.Region> regionByCode;
    private final List<ExpeditionDef.Shop> shops;
    private final Map<String, ExpeditionDef.Shop> shopByCode;
    /** 强化曲线表(enhance.json);内容未升级时为 null,老口径按 5 级继续可跑 */
    private final EnhanceDef enhance;
    /** 任务模式内容(quests.json);缺失时任务相关接口整体关闭 */
    private final QuestDef.QuestsFile quests;
    /** 技能精华掉率表(essence.json);缺失时整条精华通道关闭 */
    private final EssenceDef essence;
    /** 宝石蓝本(gems.json):4 阶 × 5 族,缺失时合成与镶嵌整体关闭 */
    private final List<GemDef> gems;
    private final Map<String, GemDef> gemByCode;
    /** 主动战斗技能(battle-skills.json):通用 6 门 + 各流派 6 门,等级上限与生活技能分离 */
    private final List<BattleSkillDef> battleSkills;
    private final Map<String, BattleSkillDef> battleSkillByCode;
    private final Map<String, List<String>> bookDrops;
    private final int battleMaxLevel;
    private final int[] battleXpToNext;
    /** 怪物技能模板(按 battle.kind 取,不单独入库) */
    private final List<BattleSkillDef> monsterSkills;
    private final Map<String, BattleSkillDef> monsterSkillByCode;
    private final String contentVersion;
    private final Map<String, Long> kitchenPrices;

    public HomesteadContent() {
        ObjectMapper mapper = new ObjectMapper();
        SkillsFile skillsFile;
        BattleSkillsFile battleFile;
        EquipmentFile equipmentFile;
        ExpeditionsFile expeditionsFile;
        ZonesFile zonesFile;
        GemsFile gemsFile;
        try {
            skillsFile = load(mapper, "skills.json", SkillsFile.class);
            professions = List.of(load(mapper, "professions.json", ProfessionDef[].class));
            difficulties = List.of(load(mapper, "battle_difficulty.json", BattleDifficulty[].class));
            if (!difficulties.stream().map(BattleDifficulty::code).toList().equals(List.of("NORMAL", "HARD", "NIGHTMARE"))) {
                throw new IllegalStateException("战斗难度表必须包含普通、困难、噩梦三档");
            }
            if (!professions.stream().map(ProfessionDef::code).toList().equals(HomesteadProfessions.CODES)
                    || professions.stream().anyMatch(p -> p.icon() == null || p.icon().isBlank())) {
                throw new IllegalStateException("professions.json 的七维编码、顺序或图标有误");
            }
            // 地区特产与地区动作跟主表合并:物品/动作只有一份装载口径,内容版本也算上 zones.json
            zonesFile = load(mapper, "zones.json", ZonesFile.class);
            this.production = load(mapper, HomesteadProductionCatalog.FILE, HomesteadProductionCatalog.class);
            this.wilds = new HomesteadWildCatalog(load(mapper, HomesteadWildCatalog.FILE, HomesteadWildCatalog.File.class));
            List<ItemDef> rawItems = new ArrayList<>(load(mapper, "items.json", ItemsFile.class).items());
            if (zonesFile.items() != null) {
                rawItems.addAll(zonesFile.items());
            }
            PracticeFile practice = load(mapper, "practice.json", PracticeFile.class);
            rawItems.addAll(practice.items());
            rawItems.addAll(HomesteadStarRoutes.items());
            rawItems.addAll(production.items());
            rawItems.addAll(wilds.items());
            for (var discipline : RiverDiscipline.values()) rawItems.add(discipline.item());
            rawItems = rawItems.stream().map(production::itemNames).toList();
            this.items = rawItems;
            List<ActionDef> rawActions = new ArrayList<>(load(mapper, "actions.json", ActionsFile.class).actions());
            int[] oldPace = computeTimedXpPerHour(computeTimedPace(rawActions, skillsFile.skills()));
            this.timedXpPerHour = computeTimedXpPerHour(computeTimedPace(production.baseActions(), skillsFile.skills()));
            if (zonesFile.gatherActions() != null) {
                rawActions.addAll(zonesFile.gatherActions());
            }
            if (zonesFile.processing() != null) {
                rawActions.addAll(zonesFile.processing());
            }
            rawActions.replaceAll(action -> alignWorkshopXp(action, oldPace));
            rawActions.addAll(HomesteadStarRoutes.actions());
            // 新增观星与琢石沿用同阶基准时薪，保留原有观测录解锁顺序。
            for (ActionDef action : practice.actions()) {
                rawActions.add(withXp(action, timedXpFor(action.baseMs(), HomesteadTier.of(action.level()))));
            }
            rawActions.replaceAll(HomesteadPace::timed);
            rawActions.addAll(production.actions());
            this.actions = List.copyOf(resolveRares(rawActions, index(rawItems, ItemDef::code, "item")));
            // 怪物曾是战斗动作,独立成表后仍按同一套稀有掉率口径折算
            this.monsters = List.copyOf(resolveRares(load(mapper, "monsters.json", MonstersFile.class).monsters(),
                    index(rawItems, ItemDef::code, "item")));
            this.zones = List.copyOf(zonesFile.zones() == null ? List.of() : zonesFile.zones());
            this.tools = HomesteadStarRoutes.appendTools(load(mapper, "tools.json", ToolsFile.class).tools());
            equipmentFile = load(mapper, "equipment.json", EquipmentFile.class);
            this.equipment = HomesteadArsenal.extend(equipmentFile.slots(), production);
            this.rarities = List.copyOf(equipmentFile.rarities());
            this.gearSets = HomesteadArsenal.themes(equipmentFile.sets(), equipment);
            this.affixPool = List.copyOf(equipmentFile.affixes());
            BuildingsFile sites = load(mapper, "buildings.json", BuildingsFile.class);
            this.buildings = List.copyOf(sites.buildings());
            this.constructionSchedule = List.copyOf(sites.schedule());
            this.constructionAcceleration = sites.acceleration() == null
                    ? new ConstructionAccelerationDef(5, 3, 2)
                    : sites.acceleration();
            expeditionsFile = load(mapper, "expeditions.json", ExpeditionsFile.class);
            this.regions = List.copyOf(expeditionsFile.regions());
            this.shops = List.copyOf(expeditionsFile.shop());
            this.enhance = loadOptional(mapper, "enhance.json", EnhanceDef.class);
            this.quests = HomesteadStarRoutes.appendWeekly(loadOptional(mapper, "quests.json", QuestDef.QuestsFile.class));
            this.essence = loadOptional(mapper, "essence.json", EssenceDef.class);
            gemsFile = loadOptional(mapper, "gems.json", GemsFile.class);
            battleFile = load(mapper, "battle-skills.json", BattleSkillsFile.class);
        } catch (Exception e) {
            throw new IllegalStateException("homestead content 加载失败:检查 resources/content/homestead/*.json", e);
        }
        if (skillsFile == null || skillsFile.skills() == null || skillsFile.skills().isEmpty()) {
            throw new IllegalStateException("homestead content 非法:skills.json 缺少 skills");
        }
        this.skills = HomesteadStarRoutes.appendSkills(skillsFile.skills());
        this.maxLevel = skillsFile.maxLevel();
        List<Long> xpList = skillsFile.xpToNext();
        if (xpList == null || xpList.size() != Math.max(0, maxLevel - 1)) {
            throw new IllegalStateException("homestead content 非法:xp_to_next 长度应为 max_level-1");
        }
        this.xpToNext = new int[xpList.size()];
        for (int i = 0; i < xpList.size(); i++) {
            long v = xpList.get(i);
            if (v <= 0 || v > Integer.MAX_VALUE) {
                throw new IllegalStateException("homestead content 非法:xp_to_next 第 " + (i + 1) + " 项越界");
            }
            this.xpToNext[i] = (int) v;
        }
        this.skillByCode = index(skills, SkillDef::code, "skill");
        if (battleFile == null || battleFile.skills() == null || battleFile.skills().isEmpty()) {
            throw new IllegalStateException("homestead content 非法:battle-skills.json 缺少 skills");
        }
        this.battleSkills = List.copyOf(battleFile.skills());
        this.bookDrops = battleFile.bookDrops().entrySet().stream().collect(
                java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> List.copyOf(e.getValue())));
        var enemySkills = new ArrayList<BattleSkillDef>();
        if (battleFile.monsterSkills() != null) enemySkills.addAll(battleFile.monsterSkills());
        enemySkills.addAll(wilds.allSkills());
        this.monsterSkills = List.copyOf(enemySkills);
        this.battleMaxLevel = battleFile.maxLevel();
        List<Long> battleXpList = battleFile.xpToNext();
        if (battleXpList == null || battleXpList.size() != Math.max(0, battleMaxLevel - 1)) {
            throw new IllegalStateException("homestead content 非法:battle xp_to_next 长度应为 max_level-1");
        }
        this.battleXpToNext = new int[battleXpList.size()];
        for (int i = 0; i < battleXpList.size(); i++) {
            long v = battleXpList.get(i);
            if (v <= 0 || v > Integer.MAX_VALUE) {
                throw new IllegalStateException("homestead content 非法:battle xp_to_next 第 " + (i + 1) + " 项越界");
            }
            this.battleXpToNext[i] = (int) v;
        }
        this.battleSkillByCode = index(battleSkills, BattleSkillDef::code, "battle_skill");
        this.monsterSkillByCode = index(monsterSkills, BattleSkillDef::code, "monster_skill");
        this.itemByCode = index(items, ItemDef::code, "item");
        this.itemTiers = new HomesteadItemTiers(skills, items, actions, monsters);
        this.itemTiers.registerWilds(wilds.enemies());
        this.ordinaryTradeItems = ordinaryTradeItems(production, actions);
        this.gems = gemsFile == null || gemsFile.gems() == null ? List.of() : List.copyOf(gemsFile.gems());
        this.gemByCode = index(gems, GemDef::code, "gem");
        this.itemTiers.registerGems(gems);
        Map<String, ActionDef> everyAction = new LinkedHashMap<>(index(actions, ActionDef::code, "action"));
        everyAction.putAll(index(monsters, ActionDef::code, "monster"));
        this.actionByCode = Map.copyOf(everyAction);
        this.monsterByCode = index(monsters, ActionDef::code, "monster");
        this.toolByCode = index(tools, ToolDef::code, "tool");
        // 合并蓝本是第三件独立蓝本:装备网格只认 slots,gear(code) 必须同时认得合并产物
        Map<String, EquipmentDef> slotByCode = new LinkedHashMap<>(index(equipment, EquipmentDef::code, "equipment"));
        MergedGear merged = buildMergedGear(slotByCode, equipmentFile.merges());
        this.mergedGear = merged.gear();
        this.mergeRecipeByCode = merged.byCode();
        this.mergeRecipeByPair = merged.byPair();
        Map<String, EquipmentDef> everyGear = new LinkedHashMap<>(slotByCode);
        for (EquipmentDef def : mergedGear) {
            everyGear.putIfAbsent(def.code(), def);
        }
        this.equipmentByCode = Map.copyOf(everyGear);
        this.rarityByCode = index(rarities, RarityDef::code, "rarity");
        this.gearSetByCode = index(gearSets, GearSetDef::code, "gear_set");
        this.buildingByCode = index(buildings, BuildingDef::code, "building");
        this.regionByCode = index(regions, ExpeditionDef.Region::code, "region");
        this.shopByCode = index(shops, ExpeditionDef.Shop::code, "shop");

        Map<String, List<ActionDef>> bySkill = new HashMap<>();
        for (ActionDef action : actions) {
            bySkill.computeIfAbsent(action.skill(), k -> new ArrayList<>()).add(action);
        }
        // 地区特产与专料加工会往同一技能追加同阶动作,界面与档位校验都按等级排好
        bySkill.replaceAll((k, v) -> v.stream()
                .sorted(java.util.Comparator.comparingInt(ActionDef::level)).toList());
        this.actionsBySkill = Map.copyOf(bySkill);

        Map<String, ActionDef> zonesByCode = new LinkedHashMap<>();
        for (ZoneDef zone : zones) {
            var oldCandidates = bySkill.getOrDefault(zone.skill(), List.of()).stream()
                    .filter(action -> production.action(action.code()) == null).toList();
            zonesByCode.put(zone.code(), zoneAction(zone, oldCandidates));
        }
        this.zoneByCode = Map.copyOf(zonesByCode);

        Map<String, ToolDef> perAction = new HashMap<>();
        Map<String, List<ToolDef>> toolBySkillMap = new HashMap<>();
        for (ToolDef tool : tools) {
            if (!tool.perSkill()) {
                perAction.put(tool.action(), tool);
            }
            toolBySkillMap.computeIfAbsent(tool.skill(), k -> new ArrayList<>()).add(tool);
        }
        this.toolByAction = Map.copyOf(perAction);
        toolBySkillMap.replaceAll((k, v) -> List.copyOf(v));
        this.toolsBySkill = Map.copyOf(toolBySkillMap);

        List<EquipmentDef> drops = new ArrayList<>();
        for (EquipmentDef gear : equipment) {
            // 任务装备只走兑换所与 EPIC 任务奖励,不进探险与宝箱掉落池
            if (HomesteadConst.SOURCE_DROP.equals(gear.source())) {
                drops.add(gear);
            }
        }
        this.dropGear = List.copyOf(drops);

        validate();
        try {
            crafting = new HomesteadCrafting(load(mapper, "crafting-v2.json", HomesteadCrafting.File.class),
                    production(), slotByCode, actions, wilds);
        } catch (Exception e) {
            throw new IllegalStateException("homestead crafting-v2 内容加载失败", e);
        }
        HomesteadProductionRules.validate(this);
        // 全表校验结束后，运行时只暴露现行内容。
        activeSkills = skills.stream().filter(skill -> activeSkill(skill.code())).toList();
        activeItems = items.stream().filter(item -> !crafting.retiredItem(item.code())).toList();
        activeActions = production.visibleActions(actions).stream().map(this::currentRecipe).toList();
        activeByCode = new HashMap<>(index(activeActions, ActionDef::code, "active action"));
        monsters.forEach(monster -> activeByCode.put(monster.code(), currentRecipe(monster)));
        activeBySkill = new HashMap<>();
        actionsBySkill.forEach((code, list) -> activeBySkill.put(code, list.stream()
                .map(action -> activeByCode.get(action.code())).filter(java.util.Objects::nonNull).toList()));
        this.kitchenPrices = HomesteadMarket.kitchenPrices(this);
        this.contentVersion = computeVersion();
        log.info("[homestead] content loaded: {} skills, {} items, {} actions, {} monsters, {} zones, {} tools, {} gear ({} drop-only), "
                        + "{} rarities, {} sets, {} affixes, {} buildings, {} regions, {} shop, {} quests, "
                        + "maxLevel={}, content_version={}",
                skills.size(), items.size(), actions.size(), monsters.size(), zones.size(), tools.size(),
                equipment.size(), dropGear.size(),
                rarities.size(), gearSets.size(), affixPool.size(), buildings.size(), regions.size(), shops.size(),
                quests == null ? 0 : quests.templates().size(),
                maxLevel, contentVersion);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SkillsFile(
            @JsonProperty("max_level") int maxLevel,
            @JsonProperty("xp_to_next") List<Long> xpToNext,
            @JsonProperty("skills") List<SkillDef> skills) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record BattleSkillsFile(
            @JsonProperty("max_level") int maxLevel,
            @JsonProperty("xp_to_next") List<Long> xpToNext,
            @JsonProperty("monster_skills") List<BattleSkillDef> monsterSkills,
            @JsonProperty("book_drops") Map<String, List<String>> bookDrops,
            @JsonProperty("skills") List<BattleSkillDef> skills) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ItemsFile(@JsonProperty("items") List<ItemDef> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GemsFile(@JsonProperty("gems") List<GemDef> gems) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record PracticeFile(@JsonProperty("actions") List<ActionDef> actions,
                                @JsonProperty("items") List<ItemDef> items) {
    }

    private record ActionsFile(@JsonProperty("actions") List<ActionDef> actions) {
    }

    /** 战斗怪物:沿用动作字段(level/seconds/xp/inputs/yields/rares/battle),不再带 skill */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record MonstersFile(@JsonProperty("monsters") List<ActionDef> monsters) {
    }

    /** 采集地区与配套特产:items/gather_actions/processing 跟主表合并,zones 单独成表 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ZonesFile(
            @JsonProperty("items") List<ItemDef> items,
            @JsonProperty("gather_actions") List<ActionDef> gatherActions,
            @JsonProperty("processing") List<ActionDef> processing,
            @JsonProperty("zones") List<ZoneDef> zones) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ToolsFile(@JsonProperty("tools") List<ToolDef> tools) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EquipmentFile(
            @JsonProperty("slots") List<EquipmentDef> slots,
            @JsonProperty("rarities") List<RarityDef> rarities,
            @JsonProperty("sets") List<GearSetDef> sets,
            @JsonProperty("affixes") List<AffixDef> affixes,
            @JsonProperty("merges") List<GearMergeDef> merges) {

        EquipmentFile {
            slots = slots == null ? List.of() : slots;
            rarities = rarities == null ? List.of() : rarities;
            sets = sets == null ? List.of() : sets;
            affixes = affixes == null ? List.of() : affixes;
            merges = merges == null ? List.of() : merges;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record BuildingsFile(@JsonProperty("buildings") List<BuildingDef> buildings,
                                 @JsonProperty("schedule") List<BuildingDef.Schedule> schedule,
                                 @JsonProperty("acceleration") ConstructionAccelerationDef acceleration) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ExpeditionsFile(
            @JsonProperty("regions") List<ExpeditionDef.Region> regions,
            @JsonProperty("shop") List<ExpeditionDef.Shop> shop) {

        ExpeditionsFile {
            regions = regions == null ? List.of() : regions;
            shop = shop == null ? List.of() : shop;
        }
    }

    private <T> T load(ObjectMapper mapper, String name, Class<T> type) throws Exception {
        try (var in = new ClassPathResource("content/homestead/" + name).getInputStream()) {
            return mapper.readValue(in, type);
        }
    }

    /** 可选内容文件:不存在返回 null(enhance.json 随内容升级一起上线) */
    private <T> T loadOptional(ObjectMapper mapper, String name, Class<T> type) throws Exception {
        ClassPathResource resource = new ClassPathResource("content/homestead/" + name);
        if (!resource.exists()) {
            return null;
        }
        try (var in = resource.getInputStream()) {
            return mapper.readValue(in, type);
        }
    }

    /**
     * 稀有掉率统一成 ppm:显式 chancePpm 优先,旧 chanceBp 折算,其余按物品 expected_hours
     * 与动作裸耗时反算(chancePpm = round(1e6 × actionMs / (3.6e6 × expectedHours)))。
     * 动作耗时改动后掉率自动跟着变,「期望挂机时长」守恒。
     */
    private static List<ActionDef> resolveRares(List<ActionDef> raw, Map<String, ItemDef> itemMap) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<ActionDef> out = new ArrayList<>(raw.size());
        for (ActionDef action : raw) {
            List<ActionDef.RareDrop> resolved = new ArrayList<>();
            for (ActionDef.RareDrop rare : action.rares()) {
                if (rare == null || rare.item() == null || rare.item().isBlank()) {
                    continue;
                }
                ItemDef rareItem = itemMap.get(rare.item());
                int ppm = rare.chancePpm() > 0
                        ? rare.chancePpm()
                        : Math.min(1_000_000, rare.chanceBp() * 100);
                if (ppm <= 0) {
                    if (rareItem != null && rareItem.expectedHours() > 0 && action.seconds() > 0) {
                        double expected = 3_600_000.0 * rareItem.expectedHours();
                        ppm = (int) Math.max(1L, Math.round(1_000_000.0 * action.baseMs() / expected));
                        ppm = Math.min(1_000_000, ppm);
                    }
                }
                // 保底次数按「期望时长」折算成完成次数;动作没写就沿用物品的期望时长
                double hours = rare.expectedHours() > 0
                        ? rare.expectedHours()
                        : (rareItem == null ? 0 : rareItem.expectedHours());
                resolved.add(new ActionDef.RareDrop(rare.item(), rare.qty(), rare.chanceBp(), ppm, hours));
            }
            out.add(new ActionDef(action.code(), action.skill(), action.name(), action.nameEn(),
                    action.level(), action.seconds(), action.xp(), action.inputs(), action.yields(),
                    null, resolved.isEmpty() ? null : resolved, action.byproduct(), action.battle(),
                    action.requireBuilding(), action.requireBuildingLevel()));
        }
        return List.copyOf(out);
    }

    /**
     * 地区动作:耗时/经验取同阶同技能第一条野外采集动作(与单采完全一致,每小时件数因此不变),
     * 产出池 = 该阶所有野外采集动作的产出(去重、等权),一次完成由引擎掷点取一件。
     */
    private static ActionDef zoneAction(ZoneDef zone, List<ActionDef> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalStateException("采集地区没有对应技能的动作: " + zone.code());
        }
        ActionDef template = null;
        Map<String, ActionDef.ItemAmount> pool = new LinkedHashMap<>();
        for (ActionDef action : candidates) {
            if (HomesteadTier.of(action.level()) != zone.tier() || action.consumesMaterials() || action.battle() != null) {
                continue;
            }
            if (template == null) {
                template = action;
            }
            for (ActionDef.ItemAmount out : action.yields()) {
                // 继承单采的区间产量(qty/qty_max),地区只是等权换池子,不改每件数量
                pool.putIfAbsent(out.item(), out);
            }
        }
        if (template == null) {
            throw new IllegalStateException("采集地区缺少同阶野外动作: " + zone.code());
        }
        List<ActionDef.ItemAmount> items = new ArrayList<>(pool.values());
        return new ActionDef(zone.code(), zone.skill(), zone.name(), zone.nameEn(),
                template.level(), template.seconds(), template.xp(), List.of(), List.copyOf(items),
                null, null, null, null, null, 0);
    }

    private static <T> Map<String, T> index(List<T> list, Function<T, String> codeOf, String what) {
        Map<String, T> map = new HashMap<>();
        for (T item : list) {
            String code = codeOf.apply(item);
            if (code == null || code.isBlank()) {
                throw new IllegalStateException("homestead content 非法:" + what + " 缺少 code");
            }
            if (map.put(code, item) != null) {
                throw new IllegalStateException("homestead content 非法:" + what + " code 重复 " + code);
            }
        }
        return Map.copyOf(map);
    }

    /**
     * 仍可开工的旧加工、精炼和拆解使用原始经验。按同阶新旧生产时薪之比补齐，
     * 保留各工序的难度差异。旧食饮、已替换的采集及新版配方不参与二次换算。
     */
    private ActionDef alignWorkshopXp(ActionDef action, int[] oldPace) {
        if (!action.consumesMaterials() || action.battle() != null || !production.availableForNewWork(action)) {
            return action;
        }
        int index = HomesteadTier.of(action.level()) - 1;
        if (timedXpPerHour[index] <= oldPace[index]) return action;
        long adjusted = Math.round((double) action.xp() * timedXpPerHour[index] / oldPace[index]);
        return withXp(action, adjusted);
    }

    private static ActionDef withXp(ActionDef action, long xp) {
        return new ActionDef(action.code(), action.skill(), action.name(), action.nameEn(),
                action.level(), action.seconds(), xp, action.inputs(), action.yields(),
                action.rare(), action.rareList(), action.byproduct(), action.battle(),
                action.requireBuilding(), action.requireBuildingLevel());
    }

    private record TierAction(long xp, long seconds) {
        double perHour() {
            return xp * 3600.0 / seconds;
        }
    }

    /**
     * 每门计时技能九个阶位的代表动作:取「该级已解锁的最后一个动作」(seconds&gt;0 且 xp&gt;0)。
     * 该阶还没有动作的门留 null,由调用方按「该阶无动作」处理。
     */
    private static Map<String, TierAction[]> computeTimedPace(List<ActionDef> actions, List<SkillDef> skills) {
        Map<String, List<ActionDef>> bySkill = new LinkedHashMap<>();
        for (ActionDef action : actions) {
            bySkill.computeIfAbsent(action.skill(), code -> new ArrayList<>()).add(action);
        }
        Map<String, TierAction[]> out = new LinkedHashMap<>();
        for (SkillDef skill : skills) {
            // 服务门与战斗动作不参与——服务技能正是拿这张表反推自己的单件经验
            if (SkillDef.KIND_SERVICE.equals(skill.kind()) || SkillDef.KIND_COMBAT.equals(skill.kind())) {
                continue;
            }
            List<ActionDef> list = bySkill.get(skill.code());
            if (list == null) {
                continue;
            }
            list.sort(java.util.Comparator.comparingInt(ActionDef::level));
            TierAction[] pace = new TierAction[HomesteadTier.LEVELS.size()];
            for (int tier = 1; tier <= pace.length; tier++) {
                int level = HomesteadTier.LEVELS.get(tier - 1);
                for (ActionDef action : list) {
                    if (action.level() <= level && action.seconds() > 0 && action.xp() > 0) {
                        pace[tier - 1] = new TierAction(action.xp(), action.seconds());
                    }
                }
            }
            out.put(skill.code(), pace);
        }
        return Map.copyOf(out);
    }

    /**
     * 每个生产技能取一份样本，再取同阶每小时经验中位数，避免配方数量改变服务经验。
     */
    private static int[] computeTimedXpPerHour(Map<String, TierAction[]> pace) {
        int[] out = new int[HomesteadTier.LEVELS.size()];
        for (int tier = 1; tier <= out.length; tier++) {
            List<Double> rates = new ArrayList<>();
            for (TierAction[] picked : pace.values()) {
                TierAction action = picked[tier - 1];
                if (action != null) {
                    rates.add(action.perHour());
                }
            }
            if (rates.isEmpty()) {
                throw new IllegalStateException("homestead content 非法:第 " + tier + " 阶没有可挂机动作,无法折算服务经验");
            }
            rates.sort(Double::compare);
            int mid = rates.size() / 2;
            double median = rates.size() % 2 == 1 ? rates.get(mid) : (rates.get(mid - 1) + rates.get(mid)) / 2;
            out[tier - 1] = (int) Math.round(median);
        }
        return out;
    }

    /**
     * 某门计时技能在给定等级的单件经验(该级已解锁的最后一个动作);服务门与未知技能返回 0。
     * 周常委托按「目标次数 × 单件经验」发奖,与 computeTimedPace 同一条「最后一个够级动作」的口径。
     */
    public int timedXpAt(String skillCode, int level) {
        List<ActionDef> list = actionsBySkill.get(skillCode);
        if (list == null) {
            return 0;
        }
        long xp = 0;
        // 已下架的 120 / 140 级旧食饮不能覆盖仍在使用的 100 级配方。
        for (ActionDef action : list) {
            if (action.level() <= level && action.seconds() > 0 && action.xp() > 0 && production.availableForNewWork(action)) {
                xp = action.xp();
            }
        }
        return (int) xp;
    }

    /** 校验引用、门槛、生产链、装备档位、探险及商店。 */
    private void validate() {
        if (maxLevel < 2) {
            throw new IllegalStateException("homestead content 非法:max_level 至少 2");
        }
        Set<String> kinds = Set.of(SkillDef.KIND_GATHER, SkillDef.KIND_PROCESS,
                SkillDef.KIND_COMBAT, SkillDef.KIND_REFINE, SkillDef.KIND_SERVICE);
        for (SkillDef skill : skills) {
            if (!kinds.contains(skill.kind())) {
                throw new IllegalStateException("homestead content 非法:技能 " + skill.code() + " kind=" + skill.kind());
            }
            if (!SkillDef.KIND_SERVICE.equals(skill.kind()) && actionsOf(skill.code()).isEmpty()) {
                throw new IllegalStateException("homestead content 非法:技能 " + skill.code() + " 没有动作");
            }
        }
        // 采集地区:每个采集技能 9 档各一区,候选池至少两件本阶原料,等级跟同阶单采一致
        Set<String> gatherSkills = new HashSet<>();
        for (SkillDef skill : skills) {
            if (SkillDef.KIND_GATHER.equals(skill.kind())) {
                gatherSkills.add(skill.code());
            }
        }
        Map<String, Set<Integer>> zoneTiers = new HashMap<>();
        for (ZoneDef zone : zones) {
            if (zone.code() == null || !zone.code().startsWith(HomesteadConst.ZONE_PREFIX)) {
                throw new IllegalStateException("采集地区编码应带 " + HomesteadConst.ZONE_PREFIX + " 前缀: " + zone.code());
            }
            if (!gatherSkills.contains(zone.skill())) {
                throw new IllegalStateException("采集地区指向未知采集技能: " + zone.code());
            }
            if (zone.tier() < 1 || zone.tier() > HomesteadTier.LEVELS.size()) {
                throw new IllegalStateException("采集地区阶位越界: " + zone.code());
            }
            if (zone.name() == null || zone.name().isBlank()) {
                throw new IllegalStateException("采集地区缺少名称: " + zone.code());
            }
            if (!zoneTiers.computeIfAbsent(zone.skill(), k -> new HashSet<>()).add(zone.tier())) {
                throw new IllegalStateException("采集地区重复: " + zone.code());
            }
            ActionDef action = zoneByCode.get(zone.code());
            if (action == null || action.level() != HomesteadTier.LEVELS.get(zone.tier() - 1)) {
                throw new IllegalStateException("采集地区等级与阶位不一致: " + zone.code());
            }
            if (action.yields().size() < 2) {
                throw new IllegalStateException("采集地区候选池不足两件: " + zone.code());
            }
            for (ActionDef.ItemAmount amount : action.yields()) {
                ItemDef item = itemByCode.get(amount.item());
                if (item == null || !ItemDef.CAT_MATERIAL.equals(item.category()) || item.rareDrop()) {
                    throw new IllegalStateException("采集地区候选池只能是本阶原料: " + zone.code() + " / " + amount.item());
                }
            }
        }
        for (String skill : gatherSkills) {
            if (!zoneTiers.getOrDefault(skill, Set.of()).equals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9))) {
                throw new IllegalStateException("采集技能缺少地区: " + skill);
            }
        }
        for (var service : com.ihomy.homestead.core.HomesteadServiceFind.values()) {
            for (int tier = 1; tier <= 9; tier++) {
                var item = itemByCode.get(service.code(tier));
                if (item == null || !service.name().equals(item.serviceSkill()) || item.serviceTier() != tier
                        || item.sellPrice() != 0 || !ItemDef.CAT_RARE.equals(item.category())) {
                    throw new IllegalStateException("服务特产配置不完整：" + service.code(tier));
                }
            }
        }
        Set<String> categories = Set.of(ItemDef.CAT_MATERIAL, ItemDef.CAT_PRODUCT, ItemDef.CAT_RARE,
                ItemDef.CAT_FOOD, ItemDef.CAT_DRINK, ItemDef.CAT_REPAIR,
                ItemDef.CAT_SUPPLY, ItemDef.CAT_BOOSTER, ItemDef.CAT_BOOK);
        for (ItemDef item : items) {
            if (!categories.contains(item.category())) {
                throw new IllegalStateException("homestead content 非法:物品 " + item.code() + " category=" + item.category());
            }
            if (item.sellPrice() < 0) {
                throw new IllegalStateException("homestead content 非法:物品 " + item.code() + " sell_price < 0");
            }
            if (item.buff() != null) {
                validateEffect("物品 " + item.code() + " buff", item.buff().kind(), item.buff().target(),
                        item.buff().bp(), 0);
                if (EffectKind.RESTORE_MP.equals(item.buff().kind()) ? item.buff().minutes() != 0 : item.buff().minutes() <= 0) {
                    throw new IllegalStateException("homestead content 非法:物品 " + item.code() + " buff minutes 非法");
                }
            }
            if (ItemDef.CAT_FOOD.equals(item.category()) || ItemDef.CAT_DRINK.equals(item.category())) {
                if (item.buff() == null || !item.carryable()) {
                    throw new IllegalStateException("homestead content 非法:食物/饮品 " + item.code()
                            + " 必须带 buff 且 carry=true");
                }
            }
            if (ItemDef.CAT_BOOSTER.equals(item.category()) && item.buff() == null) {
                throw new IllegalStateException("homestead content 非法:增幅道具 " + item.code() + " 必须带 buff");
            }
            if (ItemDef.CAT_SUPPLY.equals(item.category()) && (item.buff() != null || item.carryable())) {
                throw new IllegalStateException("homestead content 非法:弹药耗材 " + item.code() + " 不应带 buff/carry");
            }
            if (ItemDef.CAT_REPAIR.equals(item.category())) {
                if (item.rareDrop()) {
                    throw new IllegalStateException("homestead content 非法:修具石 " + item.code() + " 不应带稀有标记");
                }
                // 保养件(磨刀石/护具油/炉膛灰)是 REPAIR 类里唯一允许带 buff 的:只在修具时给磨损守卫
                if (item.buff() != null && !ItemDef.BuffDef.KIND_WEAR_GUARD.equals(item.buff().kind())) {
                    throw new IllegalStateException("homestead content 非法:修具石 " + item.code()
                            + " 的 buff 只能是 WEAR_GUARD");
                }
            }
            if (ItemDef.CAT_BOOK.equals(item.category()) && (item.buff() != null || item.carryable() || item.rareDrop())) {
                throw new IllegalStateException("homestead content 非法:技能书 " + item.code() + " 不应带 buff/carry/稀有标记");
            }
            if (item.rareDrop()) {
                if (!ItemDef.CAT_RARE.equals(item.category()) || item.rarity() == null) {
                    throw new IllegalStateException("homestead content 非法:稀有物 " + item.code()
                            + " 应为 RARE 类且标注 rarity");
                }
                double band = expectedBandHours(item.rarity());
                if (band > 0 && Math.abs(item.expectedHours() - band) > band * 0.1) {
                    throw new IllegalStateException("homestead content 非法:稀有物 " + item.code()
                            + " expected_hours 与档位不一致");
                }
            }
        }

        // 稀有按界段挂:同一技能同等级的动作必须共用一张稀有表(低阶为空表也算一张)
        Map<String, String> rareSignatureByBand = new HashMap<>();
        for (ActionDef action : actions) {
            SkillDef skill = skillByCode.get(action.skill());
            if (skill == null) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 指向未知技能");
            }
            if (action.level() < 1 || action.level() > maxLevel) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " level 越界");
            }
            if (action.seconds() < 1 || action.xp() < 0) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 耗时/经验非法");
            }
            if (action.yields().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 没有产出");
            }
            // 采集技能只有野外动作不耗材;工坊动作(需场地)可以做「整理/提炼」这类转换
            if (skill.kind().equals(SkillDef.KIND_GATHER) && action.consumesMaterials() && !action.needsBuilding()) {
                throw new IllegalStateException("homestead content 非法:采集动作 " + action.code() + " 不应消耗材料");
            }
            if (skill.kind().equals(SkillDef.KIND_PROCESS) && !action.consumesMaterials()) {
                throw new IllegalStateException("homestead content 非法:加工动作 " + action.code() + " 应消耗材料");
            }
            // 精炼同样是把料变成料,空手精炼没有意义
            if (skill.kind().equals(SkillDef.KIND_REFINE) && !action.consumesMaterials()) {
                throw new IllegalStateException("homestead content 非法:精炼动作 " + action.code() + " 应消耗材料");
            }
            // 战斗动作必须登记敌人战力档,否则结算退化成白拿战利品
            if (skill.kind().equals(SkillDef.KIND_COMBAT)) {
                if (action.battle() == null || action.battle().power() <= 0) {
                    throw new IllegalStateException("homestead content 非法:战斗动作 " + action.code() + " 缺少 battle.power");
                }
                String battleKind = action.battle().kind();
                if (!ActionDef.BATTLE_NORMAL.equals(battleKind) && !ActionDef.BATTLE_ELITE.equals(battleKind)
                        && !ActionDef.BATTLE_BOSS.equals(battleKind)) {
                    throw new IllegalStateException("homestead content 非法:战斗动作 " + action.code()
                            + " battle.kind=" + battleKind);
                }
            } else if (action.battle() != null) {
                throw new IllegalStateException("homestead content 非法:非战斗动作 " + action.code() + " 不应有 battle");
            }
            requireItems(action.inputs(), "动作 " + action.code() + " 输入");
            requireItems(action.yields(), "动作 " + action.code() + " 产出");
            if (action.rares().size() > 3) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 稀有槽超过 3 条");
            }
            // 低阶动作不出稀有是正常的,但同技能同等级不能一半带一半不带
            // Legacy jobs share their immediate rare-drop table. New production jobs use separate discovery and recipes.
            String bandKey = (production.action(action.code()) == null ? "legacy:" : "production:")
                    + action.skill() + "@" + action.level();
            String signature = String.join(",", action.rares().stream()
                    .map(ActionDef.RareDrop::item).sorted().toList());
            String knownSignature = rareSignatureByBand.putIfAbsent(bandKey, signature);
            if (knownSignature != null && !knownSignature.equals(signature)) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code()
                        + " 与同技能同等级动作的稀有表不一致: " + bandKey);
            }
            for (ActionDef.RareDrop rare : action.rares()) {
                if (rare == null) {
                    continue;
                }
                ItemDef rareItem = itemByCode.get(rare.item());
                if (rareItem == null) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 稀有物品不存在");
                }
                if (!ItemDef.CAT_RARE.equals(rareItem.category()) || rareItem.serviceSkill() != null || rare.qty() < 1) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " rare 参数越界");
                }
                int ppm = rare.chancePpm() > 0 ? rare.chancePpm() : rare.chanceBp() * 100;
                if (ppm < 1 || ppm > 1_000_000) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 稀有掉率越界");
                }
                if (rareItem.expectedHours() > 0 && action.level() < rareItem.minLevel()) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code()
                            + " 等级低于稀有物门槛 " + rareItem.code());
                }
            }
            // 多项产出限工坊、场景同采和已经解锁的多星野观测录。
            if (action.yields().size() > 3) {
                throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 产出超过 3 条");
            }
            if (action.yields().size() >= 2 && !action.consumesMaterials()
                    && !production.gatherAll(action.code()) && !HomesteadStarRoutes.observation(action)) {
                throw new IllegalStateException("采集工作只能产出本格的原料: " + action.code());
            }
            if (action.needsBuilding()) {
                BuildingDef building = buildingByCode.get(action.requireBuilding());
                if (building == null) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 指向未知场地");
                }
                if (!action.code().equals(building.unlockAction())) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 的解锁动作不匹配");
                }
                if (action.requireBuildingLevel() < 1 || action.requireBuildingLevel() > building.maxLevel()) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 建筑门槛越界");
                }
                if (building.skill() != null && !skill.code().equals(building.skill())) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 与场地技能不一致");
                }
            }
            Set<String> yieldCodes = new HashSet<>();
            action.yields().forEach(y -> yieldCodes.add(y.item()));
            for (ActionDef.ItemAmount input : action.inputs()) {
                if (yieldCodes.contains(input.item())) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 产出回流自身输入");
                }
            }
        }

        validateMonsters();

        for (ToolDef tool : tools) {
            if (!skillByCode.containsKey(tool.skill())) {
                throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 指向未知技能 " + tool.skill());
            }
            if (!skillByCode.containsKey(tool.craftSkill())) {
                throw new IllegalStateException("工具缺少制造手艺: " + tool.code());
            }
            if (tool.perSkill()) {
                // 新模型:一技能一件,tier 1..9,不再绑定单个动作
                if (tool.steps().size() != HomesteadConst.MAX_TOOL_TIER) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code()
                            + " steps 应为 " + HomesteadConst.MAX_TOOL_TIER + " 阶");
                }
                if (tool.requireLevel() != 1) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 门槛应为 1");
                }
            } else {
                ActionDef action = actionByCode.get(tool.action());
                if (action == null) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 指向未知动作 " + tool.action());
                }
                if (!action.skill().equals(tool.skill())) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 技能与动作不一致");
                }
                if (tool.requireLevel() != action.level()) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 门槛应等于动作门槛");
                }
                if (tool.steps().size() != HomesteadConst.MAX_TOOL_TIER) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code()
                            + " steps 应为 " + HomesteadConst.MAX_TOOL_TIER + " 阶");
                }
            }
            if (tool.effects().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 没有效果");
            }
            for (ToolDef.ToolEffect effect : tool.effects()) {
                validateEffect("工具 " + tool.code(), effect.kind(), EffectKind.TARGET_ALL, effect.bp(), 0);
                if (effect.minTier() > tool.steps().size()) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " min_tier 越界");
                }
            }
            for (ToolDef.ToolStep step : tool.steps()) {
                if (step.coins() < 0) {
                    throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 有负花费");
                }
                requireItems(step.materials(), "工具 " + tool.code());
            }
        }
        // 动作 ↔ 工具:老模型一一对应;新模型一技能一件
        boolean perSkillTools = !tools.isEmpty() && tools.stream().allMatch(ToolDef::perSkill);
        if (perSkillTools) {
            Set<String> toolSkills = new HashSet<>();
            for (ToolDef tool : tools) {
                if (!toolSkills.add(tool.skill())) {
                    throw new IllegalStateException("homestead content 非法:技能 " + tool.skill() + " 有多件工具");
                }
            }
            for (SkillDef skill : skills) {
                if (!SkillDef.KIND_SERVICE.equals(skill.kind()) && !toolSkills.contains(skill.code())) {
                    throw new IllegalStateException("homestead content 非法:技能 " + skill.code() + " 没有工具");
                }
            }
        } else {
            for (ActionDef action : actions) {
                if (!toolByAction.containsKey(action.code())) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code() + " 没有对应工具");
                }
            }
        }

        validateWorkGrid();
        validateGear();
        validateBuildings();
        validateExpeditions();
        validateNewRules();
        validateQuests();
        validateEssence();
        validateGems();
        validateBattleSkills();
    }

    /** 固定来源。巡逻怪与同名对手共用书目，宝箱不能覆盖唯一的打怪途径。 */
    public List<String> bookDrops(String source) {
        return bookDrops.getOrDefault(source, List.of());
    }

    private void validateBookDrops() {
        var sources = new HashSet<String>();
        monsters.forEach(monster -> sources.add(monster.code()));
        wilds.enemies().forEach(enemy -> sources.add(enemy.code()));
        shops.stream().filter(shop -> shop.chest() && shop.bookPpm() > 0).forEach(shop -> sources.add(shop.code()));
        if (!sources.equals(bookDrops.keySet())) {
            throw new IllegalStateException("homestead content 非法:怪物或宝箱与技能书来源不符");
        }
        bookDrops.forEach((source, list) -> {
            if (list.isEmpty() || new HashSet<>(list).size() != list.size()
                    || list.stream().anyMatch(code -> !itemByCode.containsKey(code)
                    || !ItemDef.CAT_BOOK.equals(itemByCode.get(code).category()))) {
                throw new IllegalStateException("homestead content 非法:技能书来源 " + source);
            }
        });
        var obtainable = new HashSet<String>();
        for (var region : com.ihomy.homestead.core.HomesteadDungeon.all()) {
            region.monsters().forEach(monster -> obtainable.addAll(bookDrops(monster)));
            obtainable.addAll(bookDrops(region.boss()));
        }
        for (var item : items) {
            if (ItemDef.CAT_BOOK.equals(item.category()) && !obtainable.contains(item.code())) {
                throw new IllegalStateException("homestead content 非法:区域没有掉落 " + item.code());
            }
        }
    }

    /**
     * 战斗技能规则:通用恰好 7 门、三个武器流派与防御各至少 6 门、被动至少 3 门;
     * 冷却/蓝耗/门槛合法,增益条目只能引用引擎认识的属性;怪物模板按 battle.kind 使用。
     */
    private void validateBattleSkills() {
        validateBookDrops();
        Set<String> types = Set.of(BattleSkillDef.TYPE_ATTACK, BattleSkillDef.TYPE_HEAL,
                BattleSkillDef.TYPE_RESTORE, BattleSkillDef.TYPE_BUFF, BattleSkillDef.TYPE_DEBUFF,
                BattleSkillDef.TYPE_DOT, BattleSkillDef.TYPE_PASSIVE);
        Set<String> stats = Set.of(BattleSkillDef.STAT_SPEED, BattleSkillDef.STAT_ATTACK,
                BattleSkillDef.STAT_DEFENSE, BattleSkillDef.STAT_EVADE, BattleSkillDef.STAT_CRIT,
                BattleSkillDef.STAT_GUARD, BattleSkillDef.STAT_REFLECT, BattleSkillDef.STAT_EXPOSE,
                BattleSkillDef.STAT_WEAKEN, BattleSkillDef.STAT_PIERCE, BattleSkillDef.STAT_LIFESTEAL,
                BattleSkillDef.STAT_HIT, BattleSkillDef.STAT_DISPEL, BattleSkillDef.STAT_HEAL,
                BattleSkillDef.STAT_BLIND, BattleSkillDef.STAT_STUN, BattleSkillDef.STAT_SILENCE, BattleSkillDef.STAT_CLEANSE);
        if (battleMaxLevel != BattleSkillDef.MAX_LEVEL) {
            throw new IllegalStateException("homestead content 非法:战斗技能 max_level 越界");
        }
        Map<String, Integer> counts = new HashMap<>();
        Map<String, Integer> previousReq = new HashMap<>();
        for (BattleSkillDef def : battleSkills) {
            validateBattleSkill(def, types, stats, false);
            if (!Set.of(BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED,
                    BattleSkillDef.SCHOOL_MAGIC, BattleSkillDef.SCHOOL_DEFENSE,
                    BattleSkillDef.SCHOOL_COMMON, BattleSkillDef.SCHOOL_PASSIVE).contains(def.school())) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " school=" + def.school());
            }
            counts.merge(def.school(), 1, Integer::sum);
            int previous = previousReq.getOrDefault(def.school(), 0);
            if (def.reqLevel() < previous) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " req_level 未递增");
            }
            previousReq.put(def.school(), def.reqLevel());
        }
        if (counts.getOrDefault(BattleSkillDef.SCHOOL_COMMON, 0) != 7) {
            throw new IllegalStateException("homestead content 非法:通用战斗技能应为 7 门");
        }
        for (String school : List.of(BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED,
                BattleSkillDef.SCHOOL_MAGIC, BattleSkillDef.SCHOOL_DEFENSE)) {
            if (counts.getOrDefault(school, 0) < 6) {
                throw new IllegalStateException("homestead content 非法:流派 " + school + " 战斗技能少于 6 门");
            }
        }
        if (counts.getOrDefault(BattleSkillDef.SCHOOL_PASSIVE, 0) < 3) {
            throw new IllegalStateException("homestead content 非法:被动技能少于 3 门");
        }
        for (BattleSkillDef def : monsterSkills) {
            validateBattleSkill(def, types, stats, true);
            if (!BattleSkillDef.SCHOOL_MONSTER.equals(def.school())) {
                throw new IllegalStateException("homestead content 非法:怪物技能 " + def.code() + " school=" + def.school());
            }
        }
        // 三个武器流派都要有横扫/贯穿手段,否则九宫格里只能单体点名
        for (String school : List.of(BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED, BattleSkillDef.SCHOOL_MAGIC)) {
            long shaping = battleSkills.stream()
                    .filter(def -> school.equals(def.school()))
                    .filter(def -> BattleSkillDef.SHAPE_COLUMN.equals(def.shape()) || BattleSkillDef.SHAPE_ROW.equals(def.shape()))
                    .count();
            if (shaping < 2) {
                throw new IllegalStateException("homestead content 非法:流派 " + school + " 缺少横扫/贯穿技能");
            }
        }
        for (String code : List.of("MON_HEAVY", "MON_STUN", "MON_SILENCE")) {
            if (!monsterSkillByCode.containsKey(code)) {
                throw new IllegalStateException("homestead content 非法:缺少怪物技能模板 " + code);
            }
        }
        // 技能书与主动技能一一对应:每门玩家技能一本 BOOK_<code>(items.json 由 homestead-content-gen.mjs 生成)
        for (BattleSkillDef def : battleSkills) {
            String book = com.ihomy.homestead.core.HomesteadCombatBook.bookCode(def.code());
            ItemDef item = itemByCode.get(book);
            if (item == null || !ItemDef.CAT_BOOK.equals(item.category())) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " 缺少技能书 " + book);
            }
        }
        String bookPrefix = com.ihomy.homestead.core.HomesteadCombatBook.bookCode("");
        for (ItemDef item : items) {
            if (!ItemDef.CAT_BOOK.equals(item.category())) {
                continue;
            }
            if (!item.code().startsWith(bookPrefix) || battleSkillByCode.get(item.code().substring(bookPrefix.length())) == null) {
                throw new IllegalStateException("homestead content 非法:技能书 " + item.code() + " 没有对应的主动技能");
            }
        }
    }

    private void validateBattleSkill(BattleSkillDef def, Set<String> types, Set<String> stats, boolean monster) {
        if (!types.contains(def.type())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " type=" + def.type());
        }
        boolean passive = BattleSkillDef.TYPE_PASSIVE.equals(def.type());
        if (passive != BattleSkillDef.SCHOOL_PASSIVE.equals(def.school()) || (monster && passive)) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " 被动类型与流派不匹配");
        }
        if (def.mp() < 0 || def.mp() > 500) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " mp 越界");
        }
        if (def.cdMs() < 1 || def.cdMs() > 30000) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " cd_turns 越界");
        }
        if (def.recoverMs() < 0 || def.recoverMs() > 2000) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " cast_turns 越界");
        }
        if (def.legacyStepBp() < 0 || def.legacyStepBp() > 5000) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " per_level_bp 越界");
        }
        if (def.durationMs() < 0 || def.durationMs() > 20000) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " turns 越界");
        }
        if (def.castMs() < 500 || def.castMs() > 5000) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " cast_ms 越界");
        }
        if (!BattleSkillDef.TARGET_SINGLE.equals(def.target()) && !BattleSkillDef.TARGET_ALL.equals(def.target())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " target=" + def.target());
        }
        if (!Set.of(BattleSkillDef.SHAPE_SINGLE, BattleSkillDef.SHAPE_COLUMN, BattleSkillDef.SHAPE_ROW,
                BattleSkillDef.SHAPE_ALL).contains(def.shape())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " shape=" + def.shape());
        }
        if (BattleSkillDef.TARGET_ALL.equals(def.target()) && !BattleSkillDef.SHAPE_ALL.equals(def.shape())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " target=ALL 但 shape 不是 ALL");
        }
        if (!Set.of(BattleSkillDef.CHANNEL_INHERIT, BattleSkillDef.SCHOOL_MELEE, BattleSkillDef.SCHOOL_RANGED,
                BattleSkillDef.SCHOOL_MAGIC).contains(def.channel())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " channel=" + def.channel());
        }
        if (!Set.of(BattleSkillDef.ELEMENT_NONE, "METAL", "WOOD", "WATER", "FIRE", "EARTH").contains(def.element())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " element=" + def.element());
        }
        if (!BattleSkillDef.DOT_DAMAGE.equals(def.dotKind()) && !BattleSkillDef.DOT_BURN.equals(def.dotKind())
                && !BattleSkillDef.DOT_POISON.equals(def.dotKind())) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " dot_kind=" + def.dotKind());
        }
        if (!monster && (def.reqLevel() < 1 || def.reqLevel() > maxLevel)) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " req_level 越界");
        }
        boolean damaging = BattleSkillDef.TYPE_ATTACK.equals(def.type()) || BattleSkillDef.TYPE_DOT.equals(def.type());
        if (damaging && def.powerBp() <= 0) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " power_bp 缺失");
        }
        if ((BattleSkillDef.TYPE_HEAL.equals(def.type()) || BattleSkillDef.TYPE_RESTORE.equals(def.type()))
                && (def.powerBp() <= 0 || def.powerBp() > 10000)) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " 回复倍率越界");
        }
        if ((BattleSkillDef.TYPE_DOT.equals(def.type()) || BattleSkillDef.TYPE_BUFF.equals(def.type())
                || BattleSkillDef.TYPE_DEBUFF.equals(def.type())) && def.durationMs() <= 0) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " 缺少持续回合");
        }
        if ((BattleSkillDef.TYPE_BUFF.equals(def.type()) || BattleSkillDef.TYPE_DEBUFF.equals(def.type())
                || passive) && def.effects().isEmpty()) {
            throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " 缺少 effects");
        }
        for (BattleSkillDef.Effect effect : def.effects()) {
            if (!stats.contains(effect.stat())) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code()
                        + " effect=" + effect.stat());
            }
            if (Math.abs(effect.valueBp()) > 9000 || effect.valueBp() == 0) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " effect 数值越界");
            }
            if (effect.durationMs() < 1 || effect.durationMs() > 20000) {
                throw new IllegalStateException("homestead content 非法:战斗技能 " + def.code() + " effect 回合越界");
            }
        }
    }

    /**
     * 怪物表沿用战斗动作契约(battle.power/kind 合法、产出与稀有槽非空),
     * 但不再绑定生活技能;地图靠 monster(code) 取,工作动作/地区动作的码不得被占用。
     */
    private void validateMonsters() {
        if (monsters.isEmpty()) {
            throw new IllegalStateException("homestead content 非法:monsters.json 没有怪物");
        }
        Set<String> workCodes = new HashSet<>();
        actions.forEach(action -> workCodes.add(action.code()));
        Set<String> codes = new HashSet<>();
        for (ActionDef monster : monsters) {
            if (monster.code() == null || monster.code().isBlank() || monster.name() == null || monster.name().isBlank()) {
                throw new IllegalStateException("homestead content 非法:怪物缺少编码或名称");
            }
            if (!codes.add(monster.code())) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 编码重复");
            }
            if (workCodes.contains(monster.code()) || zoneByCode.containsKey(monster.code())) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 与工作动作编码冲突");
            }
            if (monster.skill() != null) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 不应绑定生活技能");
            }
            if (monster.battle() == null || monster.battle().power() <= 0) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 缺少 battle.power");
            }
            String battleKind = monster.battle().kind();
            if (!ActionDef.BATTLE_NORMAL.equals(battleKind) && !ActionDef.BATTLE_ELITE.equals(battleKind)
                    && !ActionDef.BATTLE_BOSS.equals(battleKind)) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code()
                        + " battle.kind=" + battleKind);
            }
            if (monster.level() < 1 || monster.level() > maxLevel || monster.seconds() < 1 || monster.xp() < 0) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 等级/耗时/经验非法");
            }
            requireItems(monster.inputs(), "怪物 " + monster.code() + " 输入");
            requireItems(monster.yields(), "怪物 " + monster.code() + " 产出");
            if (monster.yields().isEmpty() || monster.rares().isEmpty() || monster.rares().size() > 3) {
                throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 产出/稀有槽有误");
            }
            for (ActionDef.RareDrop rare : monster.rares()) {
                if (rare == null) {
                    continue;
                }
                ItemDef rareItem = itemByCode.get(rare.item());
                if (rareItem == null || !ItemDef.CAT_RARE.equals(rareItem.category())
                        || rareItem.serviceSkill() != null || rare.qty() < 1) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " rare 参数越界");
                }
                int ppm = rare.chancePpm() > 0 ? rare.chancePpm() : rare.chanceBp() * 100;
                if (ppm < 1 || ppm > 1_000_000) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code() + " 稀有掉率越界");
                }
                if (rareItem.expectedHours() > 0 && monster.level() < rareItem.minLevel()) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code()
                            + " 等级低于稀有物门槛 " + rareItem.code());
                }
            }
        }
    }

    /**
     * 每门有工作的技能至少保留「同阶两档」的梯子(120/140 各一档);
     * 地区特产与专料加工会额外追加同阶动作,所以只校验下限,不锁死数量。
     */
    private void validateWorkGrid() {
        for (SkillDef skill : skills) {
            if (SkillDef.KIND_SERVICE.equals(skill.kind())) continue;
            List<ActionDef> work = actionsOf(skill.code());
            if (work.size() < 20) throw new IllegalStateException("工作数量有误: " + skill.code());
            int previousPower = 0;
            for (int level : java.util.List.of(1,13,25,37,50,62,75,88,100,120,140)) {
                var row = work.stream().filter(a -> a.level() == level).toList();
                if (row.size() < (level > 100 ? 1 : 2)) {
                    throw new IllegalStateException("工作档位数量有误: " + skill.code() + " " + level);
                }
                if (SkillDef.KIND_COMBAT.equals(skill.kind())) {
                    int minimum = row.stream().mapToInt(a -> a.battle().power()).min().orElseThrow();
                    if (minimum <= previousPower) throw new IllegalStateException("战斗难度未随阶位提升: " + skill.code());
                    previousPower = row.stream().mapToInt(a -> a.battle().power()).max().orElseThrow();
                }
            }
        }
    }

    private boolean isNewEra() {
        return enhance != null || items.stream().anyMatch(i -> i.rareDrop()
                || ItemDef.CAT_FOOD.equals(i.category()) || ItemDef.CAT_DRINK.equals(i.category())
                || ItemDef.CAT_REPAIR.equals(i.category()));
    }

    /** 稀有档位的期望挂机时长(2h / 12h / 300h;未知返回 0 = 不校验) */
    private static double expectedBandHours(String rarity) {
        if (rarity == null) {
            return 0;
        }
        return switch (rarity) {
            case "RARE" -> 2.0;
            case "EPIC" -> 12.0;
            case "LEGEND" -> 300.0;
            default -> 0;
        };
    }

    /**
     * 新内容硬规则(计划 §7.1/§7.2/§9.4/§13.2):
     * 产出独占、稀有只许可选用途、修具石白名单、采集不许有省料效果、强化表自洽。
     */
    private void validateNewRules() {
        Map<String, Set<String>> yieldOwners = new HashMap<>();
        Set<String> repairCodes = new HashSet<>();
        Set<String> supplyCodes = new HashSet<>();
        for (ItemDef item : items) {
            if (ItemDef.CAT_REPAIR.equals(item.category())) {
                repairCodes.add(item.code());
            } else if (ItemDef.CAT_SUPPLY.equals(item.category())) {
                supplyCodes.add(item.code());
            }
        }
        // 加急券由服务加急端点直接吃掉,不挂在任何工作动作的 inputs 上
        Set<String> consumed = new HashSet<>(HomesteadConst.RUSH_CODES);
        for (ActionDef action : actions) {
            for (ActionDef.ItemAmount yield : action.yields()) {
                yieldOwners.computeIfAbsent(yield.item(), k -> new HashSet<>()).add(action.skill());
            }
            for (ActionDef.ItemAmount input : action.inputs()) {
                consumed.add(input.item());
                ItemDef item = itemByCode.get(input.item());
                boolean shardRecycling = "SALVAGE".equals(action.skill()) && action.yields().size() == 1
                        && HomesteadConst.RARE_SHARD_ITEM.equals(action.yields().get(0).item());
                if (item != null && item.rareDrop() && !shardRecycling) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code()
                            + " 把稀有物 " + item.code() + " 当输入(稀有只能可选用途)");
                }
                if (repairCodes.contains(input.item())) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code()
                            + " 消耗修具石(只允许战斗掉落/探险/任务兑换产出)");
                }
            }
            for (ActionDef.ItemAmount yield : action.yields()) {
                if (repairCodes.contains(yield.item())) {
                    throw new IllegalStateException("homestead content 非法:动作 " + action.code()
                            + " 产出修具石(只允许战斗掉落/探险/任务兑换产出)");
                }
            }
        }
        // 怪物也参与产出独占与耗材消耗:巡逻怪吃弹药、副本怪出战利品,口径与工作动作一致
        for (ActionDef monster : monsters) {
            String owner = MONSTER_OWNER_PREFIX + monster.code();
            for (ActionDef.ItemAmount yield : monster.yields()) {
                yieldOwners.computeIfAbsent(yield.item(), k -> new HashSet<>()).add(owner);
                if (repairCodes.contains(yield.item())) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code()
                            + " 产出修具石(只允许战斗掉落/探险/任务兑换产出)");
                }
            }
            for (ActionDef.ItemAmount input : monster.inputs()) {
                consumed.add(input.item());
                ItemDef item = itemByCode.get(input.item());
                if (item != null && item.rareDrop()) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code()
                            + " 把稀有物 " + item.code() + " 当输入(稀有只能可选用途)");
                }
                if (repairCodes.contains(input.item())) {
                    throw new IllegalStateException("homestead content 非法:怪物 " + monster.code()
                            + " 消耗修具石(只允许战斗掉落/探险/任务兑换产出)");
                }
            }
        }
        for (Map.Entry<String, Set<String>> entry : yieldOwners.entrySet()) {
            Set<String> owners = entry.getValue();
            // 同一件战利品可以被多张地图的怪物共享,但不能和工作动作产出撞车
            boolean sharedByMonsters = owners.stream().allMatch(code -> code.startsWith(MONSTER_OWNER_PREFIX));
            if (owners.size() > 1 && !sharedByMonsters) {
                throw new IllegalStateException("homestead content 非法:物品 " + entry.getKey()
                        + " 被多门技能产出 " + owners);
            }
        }
        // 弹药没人吃就是死物(内容里每件耗材都要挂到至少一个动作的消耗上)
        for (String code : supplyCodes) {
            if (!QuestDef.TASK_CRYSTAL.equals(code) && !consumed.contains(code)) {
                throw new IllegalStateException("homestead content 非法:弹药耗材 " + code + " 没有任何动作消耗");
            }
        }
        if (!isNewEra()) {
            return;
        }
        for (ToolDef tool : tools) {
            for (ToolDef.ToolStep step : tool.steps()) {
                for (ActionDef.ItemAmount amount : step.materials()) {
                    if (repairCodes.contains(amount.item())) {
                        throw new IllegalStateException("homestead content 非法:工具 " + tool.code() + " 配方含修具石");
                    }
                }
            }
        }
        for (EquipmentDef gear : equipment) {
            for (EquipmentDef.EquipmentStep step : gear.steps()) {
                for (ActionDef.ItemAmount amount : step.materials()) {
                    if (repairCodes.contains(amount.item())) {
                        throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 配方含修具石");
                    }
                }
            }
        }
        for (BuildingDef building : buildings) {
            for (BuildingDef.BuildingStep step : building.steps()) {
                for (ActionDef.ItemAmount amount : step.materials()) {
                    if (repairCodes.contains(amount.item())) {
                        throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 配方含修具石");
                    }
                }
            }
        }
        // 生活技能八维口径:节约只对耗材动作有意义,数量只对采集有意义
        for (ToolDef tool : tools) {
            SkillDef owner = tool.skill() == null ? null : skillByCode.get(tool.skill());
            if (owner == null) {
                continue;
            }
            boolean gather = SkillDef.KIND_GATHER.equals(owner.kind());
            for (ToolDef.ToolEffect effect : tool.effects()) {
                if (EffectKind.SAVE.equals(effect.kind()) && gather) {
                    throw new IllegalStateException("homestead content 非法:采集工具 " + tool.code() + " 不应有 SAVE");
                }
                if (EffectKind.YIELD.equals(effect.kind()) && !gather) {
                    throw new IllegalStateException("homestead content 非法:非采集工具 " + tool.code() + " 不应有 YIELD");
                }
            }
        }
        for (EquipmentDef gear : equipment) {
            for (EquipmentDef.EffectDef effect : gear.effects()) {
                if (EffectKind.SAVE.equals(effect.kind()) && targetsGather(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                            + " 的节约效果指向采集");
                }
                if (EffectKind.YIELD.equals(effect.kind()) && targetsNonGather(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                            + " 的数量效果指向非采集");
                }
            }
        }
        for (BuildingDef building : buildings) {
            for (BuildingDef.EffectDef effect : building.effects()) {
                if (EffectKind.SAVE.equals(effect.kind()) && targetsGather(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code()
                            + " 的节约效果指向采集");
                }
                if (EffectKind.YIELD.equals(effect.kind()) && targetsNonGather(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code()
                            + " 的数量效果指向非采集");
                }
            }
        }
        Map<String, Integer> rareBudget = new HashMap<>();
        for (ItemDef item : items) {
            if (item.rareDrop()) {
                rareBudget.merge(item.rarity(), 1, Integer::sum);
            }
        }
        // 稀有预算:每门工作技能三档各一份(低阶不出、高阶出稀有),另外九张地图各算一份
        long workingSkills = skills.stream().filter(skill -> !actionsOf(skill.code()).isEmpty()).count()
                + com.ihomy.homestead.core.HomesteadDungeon.all().size();
        if (rareBudget.getOrDefault("RARE", 0) > workingSkills
                || rareBudget.getOrDefault("EPIC", 0) > workingSkills
                || rareBudget.getOrDefault("LEGEND", 0) > workingSkills) {
            throw new IllegalStateException("homestead content 非法:稀有总量超预算 " + rareBudget);
        }
        validateEnhance();
    }

    /** 目标是否属于采集(家族 GATHER 或某个 GATHER 技能) */
    private boolean targetsGather(String target) {
        if (EffectKind.TARGET_GATHER.equals(target)) {
            return true;
        }
        SkillDef skill = target == null ? null : skillByCode.get(target);
        return skill != null && SkillDef.KIND_GATHER.equals(skill.kind());
    }

    /** 目标是否明确属于非采集(ALL 不算:它同时覆盖采集) */
    private boolean targetsNonGather(String target) {
        if (EffectKind.TARGET_PROCESS.equals(target) || EffectKind.TARGET_REFINE.equals(target)
                || EffectKind.TARGET_COMBAT.equals(target) || EffectKind.TARGET_SERVICE.equals(target)) {
            return true;
        }
        SkillDef skill = target == null ? null : skillByCode.get(target);
        return skill != null && !SkillDef.KIND_GATHER.equals(skill.kind());
    }

    private void validateEnhance() {
        if (enhance == null) {
            return;
        }
        if (enhance.levels().size() != HomesteadConst.MAX_GEAR_TIER) {
            throw new IllegalStateException("homestead content 非法:enhance.json 强化档位不完整");
        }
        if (enhance.decayActions() < 1) {
            throw new IllegalStateException("homestead content 非法:enhance decay_actions 必须为正");
        }
        int lastBp = Integer.MAX_VALUE;
        int lastBonus = 0;
        for (int i = 0; i < enhance.levels().size(); i++) {
            EnhanceDef.Level level = enhance.levels().get(i);
            if (level.bonusBp() <= lastBonus || level.bonusBp() > 30_000) {
                throw new IllegalStateException("homestead content 非法:强化加成必须逐级增长到 30000 基点");
            }
            lastBonus = level.bonusBp();
            if (level.level() != i + 1) {
                throw new IllegalStateException("homestead content 非法:enhance 第 " + (i + 1) + " 行 level 不连续");
            }
            if (level.successBp() < 1 || level.successBp() > HomesteadConst.BP_BASE
                    || level.successBp() > lastBp) {
                throw new IllegalStateException("homestead content 非法:enhance 成功率必须递减且在 0–100%");
            }
            if (i == 0 && level.successBp() != HomesteadConst.BP_BASE) {
                throw new IllegalStateException("homestead content 非法:enhance 0→1 必须 100%");
            }
            if (level.coins() < 0 || level.repairCost() < 1) {
                throw new IllegalStateException("homestead content 非法:enhance 成本/修复枚数非法");
            }
            requireItems(level.materials(), "enhance +" + level.level());
            lastBp = level.successBp();
        }
        if (lastBonus != 30_000 || !Map.of("CHARM", 5, "CLOAK", 5, "NECK", 5, "RING", 5).equals(enhance.familyMultiplier())) {
            throw new IllegalStateException("homestead content 非法:满强化普通装备加成须为 30000 基点，四个配件部位取五倍加成");
        }
    }

    /** 技能精华:19 门技能各一件 ESSENCE_&lt;技能&gt; 物料,掉率表九档完整 */
    private void validateEssence() {
        if (essence == null) {
            return;
        }
        if (!essence.usable()) {
            throw new IllegalStateException("homestead content 非法:essence.json base_hours 需九档且全为正、service_factor 为正");
        }
        for (SkillDef skill : skills) {
            String code = HomesteadConst.ESSENCE_PREFIX + skill.code();
            ItemDef item = itemByCode.get(code);
            if (item == null) {
                throw new IllegalStateException("homestead content 非法:技能 " + skill.code() + " 缺少精华物品 " + code);
            }
            if (!ItemDef.CAT_MATERIAL.equals(item.category()) || item.sellPrice() <= 0) {
                throw new IllegalStateException("homestead content 非法:精华 " + code + " 应是带卖价的 MATERIAL");
            }
        }
        for (ItemDef item : items) {
            if (item.code().startsWith(HomesteadConst.ESSENCE_PREFIX)
                    && !skillByCode.containsKey(item.code().substring(HomesteadConst.ESSENCE_PREFIX.length()))) {
                throw new IllegalStateException("homestead content 非法:精华 " + item.code() + " 没有对应技能");
            }
        }
    }

    /**
     * 宝石:4 阶 × 5 族各一件,同 code 的物品是带卖价的 MATERIAL;
     * 一族一条效果(工作族 XP/SPEED/SELL_BONUS,战斗族 ATK/DEF),数值随阶不减;
     * 一阶吃本门精华,二到四阶吃 3 件同族上一阶宝石,素材档位不得高于宝石自身。
     */
    private void validateGems() {
        if (gems.isEmpty()) {
            return;
        }
        Set<String> seen = new java.util.HashSet<>();
        for (GemDef gem : gems) {
            if (gem.code() == null || gem.family() == null || !HomesteadGems.FAMILIES.contains(gem.family())
                    || gem.tier() < 1 || gem.tier() > HomesteadGems.MAX_GEM_TIER) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 的家族或阶位有误");
            }
            if (!gem.code().equals(HomesteadConst.GEM_PREFIX + gem.family() + "_T" + gem.tier())) {
                throw new IllegalStateException("homestead content 非法:宝石编码应为 GEM_<家族>_T<阶> " + gem.code());
            }
            if (!seen.add(gem.code())) {
                throw new IllegalStateException("homestead content 非法:宝石重复 " + gem.code());
            }
            ItemDef item = itemByCode.get(gem.code());
            if (item == null || !ItemDef.CAT_MATERIAL.equals(item.category()) || item.sellPrice() <= 0) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 缺少带卖价的 MATERIAL 物品");
            }
            GemDef.EffectDef effect = gem.effect();
            if (gem.effects().size() != 1 || effect == null || effect.bp() <= 0) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 必须恰好一条正数效果");
            }
            if (gem.combat()) {
                if (!gem.family().equals(effect.kind()) || CombatStat.of(effect.kind()) == null) {
                    throw new IllegalStateException("homestead content 非法:战斗宝石 " + gem.code() + " 只能给 ATK/DEF");
                }
            } else if (!EffectKind.XP.equals(effect.kind()) && !EffectKind.SPEED.equals(effect.kind())
                    && !EffectKind.SELL_BONUS.equals(effect.kind())) {
                throw new IllegalStateException("homestead content 非法:工作宝石 " + gem.code() + " 效果只能是 XP/SPEED/SELL_BONUS");
            }
            validateGemCraft(gem);
        }
        int expected = HomesteadGems.FAMILIES.size() * HomesteadGems.MAX_GEM_TIER;
        if (seen.size() != expected) {
            throw new IllegalStateException("homestead content 非法:宝石应恰好 " + expected + " 件,实际 " + seen.size());
        }
        for (String family : HomesteadGems.FAMILIES) {
            int last = 0;
            for (int tier = 1; tier <= HomesteadGems.MAX_GEM_TIER; tier++) {
                GemDef gem = gemByCode.get(HomesteadConst.GEM_PREFIX + family + "_T" + tier);
                if (gem == null) {
                    throw new IllegalStateException("homestead content 非法:缺少宝石 " + family + " T" + tier);
                }
                int bp = gem.effect().bp();
                if (bp < last) {
                    throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 数值倒挂");
                }
                last = bp;
            }
        }
    }

    private void validateGemCraft(GemDef gem) {
        GemDef.Craft craft = gem.craft();
        if (craft == null || craft.coins() < 0) {
            throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 缺少配方");
        }
        boolean hasEssence = craft.materials().stream()
                .anyMatch(m -> m.item() != null && m.item().startsWith(HomesteadConst.ESSENCE_PREFIX));
        if (gem.tier() == 1) {
            if (!craft.gems().isEmpty() || !hasEssence) {
                throw new IllegalStateException("homestead content 非法:一阶宝石 " + gem.code() + " 吃本门精华、不吃低阶宝石");
            }
        } else {
            if (hasEssence || craft.gems().size() != 1) {
                throw new IllegalStateException("homestead content 非法:高阶宝石 " + gem.code() + " 只吃 3 件同族低阶宝石");
            }
            GemDef.GemAmount input = craft.gems().getFirst();
            String expect = HomesteadConst.GEM_PREFIX + gem.family() + "_T" + (gem.tier() - 1);
            if (!expect.equals(input.code()) || input.qty() < 3) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 需 3 件 " + expect);
            }
        }
        for (ActionDef.ItemAmount material : craft.materials()) {
            ItemDef item = itemByCode.get(material.item());
            if (item == null || material.qty() <= 0) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 配方素材有误 " + material.item());
            }
            int tier = tierOfItem(material.item());
            // 技能精华跨阶用作主料(精华统一挂在第 4 档池),不参与「素材不高于宝石阶」的检查
            boolean essence = material.item() != null && material.item().startsWith(HomesteadConst.ESSENCE_PREFIX);
            if (tier < 1 || (!essence && tier > gem.tier())) {
                throw new IllegalStateException("homestead content 非法:宝石 " + gem.code() + " 的素材 " + material.item() + " 档位越界");
            }
        }
    }

    private void validateGear() {
        if (rarities.isEmpty() || !rarityByCode.containsKey(HomesteadConst.QUALITY_COMMON)) {
            throw new IllegalStateException("homestead content 非法:品质档至少要包含 " + HomesteadConst.QUALITY_COMMON);
        }
        for (RarityDef rarity : rarities) {
            if (rarity.multBp() < 1) {
                throw new IllegalStateException("homestead content 非法:品质 " + rarity.code() + " mult_bp 非法");
            }
            if (rarity.affixes() < 0 || rarity.affixes() > 6) {
                throw new IllegalStateException("homestead content 非法:品质 " + rarity.code() + " affixes 越界");
            }
            if (rarity.affixes() > 0 && (rarity.minBp() < 1 || rarity.maxBp() < rarity.minBp())) {
                throw new IllegalStateException("homestead content 非法:品质 " + rarity.code() + " 词缀区间非法");
            }
        }
        if (affixPool.isEmpty()) {
            throw new IllegalStateException("homestead content 非法:词缀池为空");
        }
        for (AffixDef affix : affixPool) {
            if ("COMBAT".equals(affix.target())) {
                // 战斗词缀对全部部位开放:只要能在属性目录里解析即可(旧名 HIT/EVADE 走别名)
                if (CombatStat.expand(affix.kind()).isEmpty()) {
                    throw new IllegalStateException("Unknown combat affix " + affix.kind());
                }
            } else validateEffect("词缀池", affix.kind(), affix.target(), 1, 0);
        }
        validateGearSets();
        validateGearCounts();
    }

    /** 套装:按成员编码 / 流派 / 槽位三种匹配(旧 SET 家族套保留读档能力) */
    private void validateGearSets() {
        Set<String> setCodes = new HashSet<>();
        for (GearSetDef set : gearSets) {
            if (!setCodes.add(set.code())) {
                throw new IllegalStateException("homestead content 非法:套装编码重复 " + set.code());
            }
            if (set.steps().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:套装 " + set.code() + " 没有档位");
            }
            int lastPieces = 0;
            for (GearSetDef.SetStep step : set.steps()) {
                if (step.pieces() <= lastPieces) {
                    throw new IllegalStateException("homestead content 非法:套装 " + set.code() + " 件数不是递增");
                }
                lastPieces = step.pieces();
                if (step.effects().isEmpty() && step.stats().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:套装 " + set.code() + " 档位没有效果");
                }
                for (EquipmentDef.EffectDef effect : step.effects()) {
                    validateEffect("套装 " + set.code(), effect.kind(), effect.target(), effect.bp(), effect.hours());
                }
                validateStats(step.stats(), "套装 " + set.code() + " 档位");
            }
            if (set.byMembers()) {
                if (!set.battle()) {
                    throw new IllegalStateException("homestead content 非法:按蓝本编码判定的套装 " + set.code()
                            + " 必须标 battle=true");
                }
                java.util.Set<String> seenMembers = new HashSet<>();
                for (String member : set.members()) {
                    EquipmentDef gear = equipmentByCode.get(member);
                    if (gear == null) {
                        throw new IllegalStateException("homestead content 非法:套装 " + set.code()
                                + " 成员 " + member + " 不是装备蓝本");
                    }
                    if (!seenMembers.add(member)) {
                        throw new IllegalStateException("homestead content 非法:套装 " + set.code()
                                + " 成员重复 " + member);
                    }
                    if (gear.set() == null && !gear.hasStats()) {
                        throw new IllegalStateException("homestead content 非法:套装 " + set.code()
                                + " 成员 " + member + " 属于行囊/任务件,不能进战斗套");
                    }
                }
                if (set.members().size() < 9) {
                    throw new IllegalStateException("homestead content 非法:战斗套装 " + set.code()
                            + " 成员至少 9 件(3/6/9 档)");
                }
                continue;
            }
            if (set.bySchool()) {
                if (!set.battle()) {
                    throw new IllegalStateException("homestead content 非法:流派套装 " + set.code() + " 必须标 battle=true");
                }
                if (!EquipmentDef.SCHOOL_MELEE.equals(set.school()) && !EquipmentDef.SCHOOL_RANGED.equals(set.school())
                        && !EquipmentDef.SCHOOL_MAGIC.equals(set.school())) {
                    throw new IllegalStateException("homestead content 非法:流派套装 " + set.code()
                            + " school 只能是 MELEE/RANGED/MAGIC");
                }
                continue;
            }
            if (set.bySlots()) {
                if (!set.battle()) {
                    throw new IllegalStateException("homestead content 非法:槽位套装 " + set.code() + " 必须标 battle=true");
                }
                if (set.slots().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:槽位套装 " + set.code() + " 没有 slots");
                }
                for (String slot : set.slots()) {
                    if (!HomesteadConst.GEAR_SLOTS.contains(slot)) {
                        throw new IllegalStateException("homestead content 非法:槽位套装 " + set.code()
                                + " 槽位未知 " + slot);
                    }
                }
            }
        }
    }

    /** 属性表:键必须在 CombatStat 内,值必须为正 */
    private static void validateStats(Map<String, Integer> stats, String where) {
        for (Map.Entry<String, Integer> entry : stats.entrySet()) {
            if (CombatStat.of(entry.getKey()) == null) {
                throw new IllegalStateException("homestead content 非法:" + where + " 属性未知 " + entry.getKey());
            }
            if (entry.getValue() == null || entry.getValue() <= 0) {
                throw new IllegalStateException("homestead content 非法:" + where + " 属性 " + entry.getKey() + " 非正");
            }
        }
    }

    /**
     * 合并蓝本(计划 §3.4.1):同格两件材质版 → 第三件独立蓝本。装载时按「属性取并集、同名取高」
     * 从两版蓝本派生,产物蓝本本身不带配方(不可打造,只由端点合成),强化步数/分解沿用主材版。
     * 每一条 merges 只认一对主材版 + 特产版,且每件 ALT 都必须在 merges 里有归属。
     */
    private MergedGear buildMergedGear(Map<String, EquipmentDef> slots, List<GearMergeDef> recipes) {
        List<EquipmentDef> gear = new ArrayList<>(recipes.size());
        Map<String, GearMergeDef> byCode = new LinkedHashMap<>();
        Map<String, GearMergeDef> byPair = new LinkedHashMap<>();
        for (GearMergeDef recipe : recipes) {
            if (recipe.code() == null || recipe.code().isBlank()) {
                throw new IllegalStateException("homestead content 非法:合并配方缺少产物编码");
            }
            if (slots.containsKey(recipe.code())) {
                throw new IllegalStateException("homestead content 非法:合并产物编码与主线蓝本重复 " + recipe.code());
            }
            if (byCode.putIfAbsent(recipe.code(), recipe) != null) {
                throw new IllegalStateException("homestead content 非法:重复的合并配方 " + recipe.code());
            }
            if (recipe.from().size() != 2 || recipe.from().get(0).equals(recipe.from().get(1))) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code() + " 必须正好两件不同蓝本");
            }
            EquipmentDef left = slots.get(recipe.from().get(0));
            EquipmentDef right = slots.get(recipe.from().get(1));
            if (left == null || right == null) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code() + " 引用了未知蓝本");
            }
            boolean leftAlt = left.code().endsWith("_ALT");
            boolean rightAlt = right.code().endsWith("_ALT");
            if (leftAlt == rightAlt) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code()
                        + " 必须一主材版一特产版");
            }
            if (left.material() == null || right.material() == null
                    || left.material().equals(right.material())) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code()
                        + " 的两版必须绑定不同材质");
            }
            if (!left.slot().equals(right.slot()) || left.requireLevel() != right.requireLevel()
                    || !left.school().equals(right.school())
                    || left.attackType() != right.attackType()) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code()
                        + " 的两版不在同一格(部位/流派/档)");
            }
            if (!left.craftable() || !right.craftable()) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code()
                        + " 只收可打造的材质版");
            }
            String pairKey = mergePairKey(left.code(), right.code());
            if (byPair.putIfAbsent(pairKey, recipe) != null) {
                throw new IllegalStateException("homestead content 非法:同一对蓝本重复登记合并 " + pairKey);
            }
            if (recipe.coins() < 0) {
                throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code() + " 铜钱为负");
            }
            requireItems(recipe.materials(), "合并配方 " + recipe.code());
            requireItems(recipe.advanced(), "合并配方 " + recipe.code());
            for (ActionDef.ItemAmount need : recipe.advanced()) {
                ItemDef rare = itemByCode.get(need.item());
                if (rare == null || !ItemDef.CAT_RARE.equals(rare.category())) {
                    throw new IllegalStateException("homestead content 非法:合并配方 " + recipe.code()
                            + " 的高级物品必须是稀有物 " + need.item());
                }
            }
            EquipmentDef base = leftAlt ? right : left;
            EquipmentDef alt = leftAlt ? left : right;
            Map<String, Integer> stats = HomesteadMerge.stats(base.stats(), alt.stats());
            if (stats.isEmpty()) {
                throw new IllegalStateException("homestead content 非法:合并产物 " + recipe.code() + " 没有属性");
            }
            EquipmentDef merged = new EquipmentDef(
                    recipe.code(), base.slot(), base.skill(), base.craftSkill(), base.requireLevel(),
                    HomesteadConst.SOURCE_MERGE, base.attackType(), base.school(), base.line(), null,
                    stats, base.set(),
                    recipe.name() == null || recipe.name().isBlank() ? base.name() : recipe.name(),
                    recipe.nameEn() == null || recipe.nameEn().isBlank() ? base.nameEn() : recipe.nameEn(),
                    recipe.desc() == null || recipe.desc().isBlank() ? base.desc() : recipe.desc(),
                    recipe.descEn() == null || recipe.descEn().isBlank() ? base.descEn() : recipe.descEn(),
                    HomesteadMerge.effects(base.effects(), alt.effects()),
                    null, base.dismantle(), base.steps());
            gear.add(merged);
        }
        for (EquipmentDef def : slots.values()) {
            if (def.code().endsWith("_ALT")
                    && !byPair.containsKey(mergePairKey(def.code().substring(0, def.code().length() - 4), def.code()))) {
                throw new IllegalStateException("homestead content 非法:特产版 " + def.code() + " 没有合并配方");
            }
        }
        return new MergedGear(List.copyOf(gear), Map.copyOf(byCode), Map.copyOf(byPair));
    }

    /** 合并可交换:一对蓝本的键与顺序无关 */
    public static String mergePairKey(String a, String b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    private record MergedGear(List<EquipmentDef> gear, Map<String, GearMergeDef> byCode,
                              Map<String, GearMergeDef> byPair) {
    }

    /**
     * 装备规模:每个部位 9 档 × 4 条线(COMMON + 近战/远程/法术),武器 11 型 × 9 档;
     * 旧版每家族多出的 1 件 DROP 蓝本保留为同档备选,所以允许少量富余。
     */
    private void validateGearCounts() {
        int tiers = com.ihomy.homestead.core.HomesteadTier.LEVELS.size();
        Map<String, Integer> perFamily = new LinkedHashMap<>();
        Map<String, Integer> craftedPerFamily = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> schoolPerFamily = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> tierPerFamily = new LinkedHashMap<>();
        Map<String, Integer> attackTypeCount = new LinkedHashMap<>();
        // 第四轮 §5.3:每件工作装备带显式 line(线编码=技能码),同部位允许多条线并存
        Map<String, Set<String>> familyLines = new LinkedHashMap<>();
        Map<String, Set<String>> lineSlots = new LinkedHashMap<>();
        Map<String, Integer> lineDrops = new LinkedHashMap<>();
        // 材质独立(第五轮):同一格(家族/流派/档,武器按攻击方式/档)最多两件不同材质版本
        Map<String, Map<String, Set<String>>> cellMaterials = new LinkedHashMap<>();
        for (EquipmentDef gear : equipment) {
            String family = HomesteadConst.CARRY_SLOT_BAG.containsKey(gear.slot())
                    ? HomesteadConst.CARRY_FAMILY : gear.slot();
            boolean carry = HomesteadConst.CARRY_FAMILY.equals(family);
            boolean task = HomesteadConst.TASK_SLOTS.contains(family);
            if (!carry && !task && !HomesteadConst.GEAR_FAMILIES.contains(family)) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 部位未知 " + gear.slot());
            }
            if ("WEAPON".equals(family) != (gear.attackType() != null)) {
                throw new IllegalStateException("Invalid weapon style: " + gear.code());
            }
            perFamily.merge(family, 1, Integer::sum);
            tierPerFamily.computeIfAbsent(family, key -> new LinkedHashMap<>())
                    .merge(String.valueOf(gear.requireLevel()), 1, Integer::sum);
            if (!task && !carry) {
                schoolPerFamily.computeIfAbsent(family, key -> new LinkedHashMap<>())
                        .merge(gear.school(), 1, Integer::sum);
                if (gear.material() != null) {
                    // 材质版本:同一格只许两件,且必须不同材质(主材版 + 特产版);材质码本身要是已有物品
                    if (!itemByCode.containsKey(gear.material())) {
                        throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                                + " 材质未知 " + gear.material());
                    }
                    String cell = (gear.attackType() != null ? gear.attackType().name() : gear.school())
                            + "@" + gear.requireLevel();
                    Set<String> materials = cellMaterials.computeIfAbsent(family, key -> new LinkedHashMap<>())
                            .computeIfAbsent(cell, key -> new LinkedHashSet<>());
                    if (!materials.add(gear.material())) {
                        throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                                + " 与同格装备材质重复 " + gear.material());
                    }
                    if (materials.size() > 2) {
                        throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                                + " 所在格超出两种材质 ");
                    }
                }
            }
            if (gear.attackType() != null) {
                attackTypeCount.merge(gear.attackType().name(), 1, Integer::sum);
                if (gear.school() != null && !gear.school().equals(switch (gear.attackType().group) {
                    case MELEE -> EquipmentDef.SCHOOL_MELEE;
                    case RANGED -> EquipmentDef.SCHOOL_RANGED;
                    case MAGIC -> EquipmentDef.SCHOOL_MAGIC;
                })) {
                    throw new IllegalStateException("homestead content 非法:武器 " + gear.code() + " 流派与攻击方式不符");
                }
            } else if (!task && !carry && !EquipmentDef.SCHOOLS.contains(gear.school())) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 流派未知 " + gear.school());
            }
            if (!HomesteadConst.SOURCE_CRAFT.equals(gear.source()) && !HomesteadConst.SOURCE_DROP.equals(gear.source())
                    && !HomesteadConst.SOURCE_TASK.equals(gear.source())) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " source 未知 " + gear.source());
            }
            if (gear.craftable()) {
                if (!skillByCode.containsKey(gear.craftSkill())) {
                    throw new IllegalStateException("装备缺少制造手艺: " + gear.code());
                }
                if (gear.craft() == null) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 缺少制造配方");
                }
                craftedPerFamily.merge(family, 1, Integer::sum);
            } else if (gear.craft() != null) {
                throw new IllegalStateException("homestead content 非法:掉落/任务装备 " + gear.code() + " 不应有制造配方");
            }
            if (task) {
                // 任务装备独立于主线:不绑技能、没有战斗属性、不进套装,只挂当前任务工作速度/经验与任务伤害
                if (!HomesteadConst.SOURCE_TASK.equals(gear.source())) {
                    throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code() + " source 应为 "
                            + HomesteadConst.SOURCE_TASK);
                }
                if (gear.skill() != null) {
                    throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code() + " 不应绑定技能");
                }
                if (gear.hasStats()) {
                    throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code() + " 不应有属性");
                }
                if (gear.set() != null) {
                    throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code() + " 不参与套装");
                }
                if (gear.effects().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code() + " 没有效果");
                }
                for (EquipmentDef.EffectDef effect : gear.effects()) {
                    if (!EffectKind.TASK_WORK_SPEED.equals(effect.kind()) && !EffectKind.TASK_WORK_XP.equals(effect.kind())
                            && !EffectKind.TASK_DAMAGE.equals(effect.kind())) {
                        throw new IllegalStateException("homestead content 非法:任务装备 " + gear.code()
                                + " 效果只能用 TASK_WORK_SPEED/TASK_WORK_XP/TASK_DAMAGE,实际 " + effect.kind());
                    }
                    validateEffect("装备 " + gear.code(), effect.kind(), effect.target(), effect.bp(), effect.hours());
                }
            } else if (carry) {
                // 行囊只走品阶一条轴:不绑技能、没有战力/属性、没有效果、不进套装
                if (gear.skill() != null) {
                    throw new IllegalStateException("homestead content 非法:行囊蓝本 " + gear.code() + " 不应绑定技能");
                }
                if (gear.hasStats()) {
                    throw new IllegalStateException("homestead content 非法:行囊蓝本 " + gear.code() + " 不应有属性");
                }
                if (!gear.effects().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:行囊蓝本 " + gear.code() + " 不应有效果");
                }
                if (gear.set() != null) {
                    throw new IllegalStateException("homestead content 非法:行囊蓝本 " + gear.code() + " 不参与套装");
                }
            } else {
                SkillDef skill = skillByCode.get(gear.skill());
                if (skill == null) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 指向未知技能");
                }
                if (!gear.hasStats()) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 没有战斗属性");
                }
                if (gear.stats().size() > 8) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 属性过多(上限 8 项)");
                }
                validateStats(gear.stats(), "装备 " + gear.code());
                if (gear.set() != null && !gearSets.stream().anyMatch(set -> set.code().equals(gear.set()))) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 套装未知 " + gear.set());
                }
                for (EquipmentDef.EffectDef effect : gear.effects()) {
                    validateEffect("装备 " + gear.code(), effect.kind(), effect.target(), effect.bp(), effect.hours());
                }
            }
            if (gear.line() != null) {
                // 工作线:同部位可并存多条线,但每条线只能纯 COMMON、指向本技能,打造档落在 1/37/75/100
                if (!gear.line().equals(gear.skill())) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                            + " 工作线 " + gear.line() + " 与技能 " + gear.skill() + " 不一致");
                }
                if (!EquipmentDef.SCHOOL_COMMON.equals(gear.school())) {
                    throw new IllegalStateException("homestead content 非法:工作装备 " + gear.code() + " 流派只能是 COMMON");
                }
                if (task || carry || "WEAPON".equals(family)) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 不能登记工作线");
                }
                String lineKey = gear.line() + "@" + gear.source() + gear.requireLevel();
                if (!lineSlots.computeIfAbsent(family + "/" + gear.line(), key -> new LinkedHashSet<>()).add(lineKey)) {
                    throw new IllegalStateException("homestead content 非法:工作线 " + family + "/" + gear.line()
                            + " 重复的 " + gear.source() + " 档位 " + gear.requireLevel());
                }
                if (HomesteadConst.SOURCE_DROP.equals(gear.source())) {
                    // 掉落件是本门高阶件(新线 100、旧件 75),不进 1/37/75/100 打造档校验
                    if (gear.requireLevel() < 75) {
                        throw new IllegalStateException("homestead content 非法:工作线掉落件 " + gear.code() + " 必须是 75 级以上的高阶件");
                    }
                    if (lineDrops.merge(family + "/" + gear.line(), 1, Integer::sum) > 1) {
                        throw new IllegalStateException("homestead content 非法:工作线 " + family + "/" + gear.line()
                                + " 掉落件超过 1 件");
                    }
                } else if (!List.of(1, 37, 75, 100).contains(gear.requireLevel())) {
                    throw new IllegalStateException("homestead content 非法:工作装备 " + gear.code()
                            + " 打造档只能是 1/37/75/100");
                }
                for (EquipmentDef.EffectDef effect : gear.effects()) {
                    if (!gear.line().equals(effect.target()) && !EffectKind.TARGET_ALL.equals(effect.target())) {
                        throw new IllegalStateException("homestead content 非法:工作装备 " + gear.code()
                                + " 效果目标只能是本技能码或 ALL,实际 " + effect.target());
                    }
                }
                familyLines.computeIfAbsent(family, key -> new LinkedHashSet<>()).add(gear.line());
            }
            if (gear.requireLevel() < 1 || gear.requireLevel() > maxLevel) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 等级门槛越界");
            }
            if (gear.craft() != null) {
                if (!com.ihomy.homestead.core.HomesteadTier.LEVELS.contains(gear.requireLevel())) {
                    throw new IllegalStateException("装备配方等级未落在阶位上: " + gear.code());
                }
                if (gear.craft().coins() < 0) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 制造花费为负");
                }
                requireItems(gear.craft().materials(), "装备 " + gear.code() + " 制造");
            }
            if (gear.dismantle().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 没有分解产出");
            }
            requireItems(gear.dismantle(), "装备 " + gear.code() + " 分解");
            if (gear.steps().size() != HomesteadConst.MAX_GEAR_TIER) {
                throw new IllegalStateException("homestead content 非法:装备 " + gear.code()
                        + " steps 应为 " + HomesteadConst.MAX_GEAR_TIER + " 级");
            }
            for (EquipmentDef.EquipmentStep step : gear.steps()) {
                if (step.coins() < 0) {
                    throw new IllegalStateException("homestead content 非法:装备 " + gear.code() + " 有负花费");
                }
                requireItems(step.materials(), "装备 " + gear.code());
            }
        }
        Set<String> families = new HashSet<>(HomesteadConst.GEAR_FAMILIES);
        families.add(HomesteadConst.CARRY_FAMILY);
        families.addAll(HomesteadConst.TASK_SLOTS);
        if (!perFamily.keySet().equals(families)) {
            throw new IllegalStateException("homestead content 非法:装备家族不全 " + perFamily.keySet());
        }
        for (var entry : perFamily.entrySet()) {
            String family = entry.getKey();
            int count = entry.getValue();
            if (HomesteadConst.TASK_SLOTS.contains(family)) {
                if (count != 1) {
                    throw new IllegalStateException("homestead content 非法:任务装备家族 " + family + " 应为 1 件");
                }
                continue;
            }
            if (HomesteadConst.CARRY_FAMILY.equals(family)) {
                if (count != HomesteadConst.CARRY_BLUEPRINTS) {
                    throw new IllegalStateException("homestead content 非法:行囊蓝本应为 " + HomesteadConst.CARRY_BLUEPRINTS + " 件");
                }
                continue;
            }
            Map<String, Integer> tiersSeen = tierPerFamily.getOrDefault(family, Map.of());
            for (int level : com.ihomy.homestead.core.HomesteadTier.LEVELS) {
                if (tiersSeen.getOrDefault(String.valueOf(level), 0) <= 0) {
                    throw new IllegalStateException("装备家族缺少档位 " + family + " @" + level);
                }
            }
            int crafted = craftedPerFamily.getOrDefault(family, 0);
            Map<String, Integer> schools = schoolPerFamily.getOrDefault(family, Map.of());
            // 材质分线净增的件数(每格第二材质 +1),与工作线、旧版备选一样在网格之外单算
            int materialExtra = cellMaterials.getOrDefault(family, Map.of()).values().stream()
                    .mapToInt(materials -> materials.size() - 1).sum();
            if ("WEAPON".equals(family)) {
                int wantCrafted = AttackType.values().length * tiers + HomesteadArsenal.branchesIn(family);
                if (crafted < wantCrafted || crafted > wantCrafted + materialExtra + 4) {
                    throw new IllegalStateException("homestead content 非法:武器打造档数量应为 " + wantCrafted
                            + "(+材质版本" + materialExtra + ",+旧版备选)");
                }
                for (AttackType type : AttackType.values()) {
                    if (attackTypeCount.getOrDefault(type.name(), 0) < tiers) {
                        throw new IllegalStateException("武器类型缺少 9 档: " + type.name());
                    }
                }
                continue;
            }
            int wantCrafted = tiers * EquipmentDef.SCHOOLS.size() + HomesteadArsenal.branchesIn(family);
            // 每条登记的工作线在网格之外净增最多 4 件打造(旧线占用 COMMON 档位,数量不涨)
            int workLines = familyLines.getOrDefault(family, Set.of()).size();
            if (crafted < wantCrafted || crafted > wantCrafted + 2 + 4 * workLines + materialExtra) {
                throw new IllegalStateException("homestead content 非法:家族 " + family + " 打造档数量应为 "
                        + wantCrafted + "(+旧版备选,+" + workLines + " 条工作线,+材质版本" + materialExtra + ")");
            }
            for (String school : EquipmentDef.SCHOOLS) {
                int n = schools.getOrDefault(school, 0);
                if (n < tiers) {
                    throw new IllegalStateException("装备家族缺少流派档 " + family + "/" + school);
                }
            }
        }
    }

    private void validateBuildings() {
        for (BuildingDef building : buildings) {
            if (building.maxLevel() < 1 || building.steps().size() != building.maxLevel()
                    || constructionSchedule.size() < building.maxLevel()) {
                throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " max_level/steps 不一致");
            }
            if (!BuildingDef.GROUP_YARD.equals(building.group()) && !BuildingDef.GROUP_DECOR.equals(building.group())) {
                throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 分组未知");
            }
            // 摆件只建一次:1 级 1 条施工步骤,不再升级
            if (BuildingDef.GROUP_DECOR.equals(building.group())
                    && (building.maxLevel() != 1 || building.steps().size() != 1)) {
                throw new IllegalStateException("homestead content 非法:摆件 " + building.code() + " 只能是 1 级 1 步");
            }
            // 任务台这类「只开放规则、不挂加成」的场地没有效果,其余场地必须有
            if (building.effects().isEmpty() && building.skill() != null) {
                throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 没有效果");
            }
            for (BuildingDef.EffectDef effect : building.effects()) {
                validateEffect("场地 " + building.code(), effect.kind(), effect.target(), effect.bp(), effect.hours());
                // 场地口径：技能专属场地的主增益只指本技能，所有场地可另给 ALL 全局小额增益
                if (building.skill() == null && !EffectKind.TARGET_ALL.equals(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:无技能场地 " + building.code()
                            + " 只能指向 ALL");
                }
                if (building.skill() != null && !EffectKind.TARGET_ALL.equals(effect.target())
                        && !building.skill().equals(effect.target())) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code()
                            + " 的效果只能指向本技能 " + building.skill() + " 或 ALL");
                }
            }
            for (BuildingDef.BuildingStep step : building.steps()) {
                if (step.coins() < 0) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 有负花费");
                }
                requireItems(step.materials(), "场地 " + building.code());
            }
            if (building.skill() != null && !skillByCode.containsKey(building.skill())
                    && !HomesteadProfessions.CODES.contains(building.skill())) {
                throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 指向未知技能");
            }
            if (building.unlockAction() != null) {
                ActionDef action = actionByCode.get(building.unlockAction());
                if (action == null) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 指向未知动作");
                }
                if (!building.code().equals(action.requireBuilding())) {
                    throw new IllegalStateException("homestead content 非法:场地 " + building.code() + " 与动作门槛不匹配");
                }
            }
        }
    }

    private void validateExpeditions() {
        if (regions.isEmpty()) {
            throw new IllegalStateException("homestead content 非法:没有探险区域");
        }
        Set<String> eventKinds = Set.of("FIGHT", "SCOUT", "TRAP");
        for (ExpeditionDef.Region region : regions) {
            if (!skillByCode.containsKey(region.skill())) {
                throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 指向未知技能");
            }
            if (region.requireLevel() < 1 || region.requireLevel() > maxLevel) {
                throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 等级门槛越界");
            }
            if (region.powerFloor() < 0 || region.feeCoins() < 0 || region.minutes() < 1) {
                throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 参数非法");
            }
            requireItems(region.supplies(), "区域 " + region.code() + " 供给");
            requireRarity(region.gearQualityFloor(), "区域 " + region.code() + " 装备品质下限");
            if (region.gearPool().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 没有装备池");
            }
            for (String code : region.gearPool()) {
                EquipmentDef gear = equipmentByCode.get(code);
                if (gear == null || !HomesteadConst.SOURCE_DROP.equals(gear.source())) {
                    throw new IllegalStateException("homestead content 非法:区域 " + region.code()
                            + " 装备池只能引用探险掉落装备 " + code);
                }
            }
            if (region.events().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 没有事件");
            }
            for (ExpeditionDef.Event event : region.events()) {
                if (!eventKinds.contains(event.kind())) {
                    throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 事件 kind=" + event.kind());
                }
                // 事件按七维判定(氛围保留):生活技能或战斗职业码都算合法
                if (!skillByCode.containsKey(event.skill()) && !HomesteadProfessions.CODES.contains(event.skill())) {
                    throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 事件指向未知技能");
                }
                if (event.difficulty() < 1 || event.points() < 0 || event.failPoints() < 0) {
                    throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 事件参数非法");
                }
                if (event.loot().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:区域 " + region.code() + " 事件没有掉落");
                }
                for (ExpeditionDef.Loot loot : event.loot()) {
                    validateLoot(loot, "区域 " + region.code() + " 事件掉落");
                }
            }
        }
        if (shops.isEmpty()) {
            throw new IllegalStateException("homestead content 非法:积分商店为空");
        }
        for (ExpeditionDef.Shop shop : shops) {
            if (shop.points() < 1) {
                throw new IllegalStateException("homestead content 非法:商店 " + shop.code() + " 积分价格非法");
            }
            if (shop.chest()) {
                requireRarity(shop.gearQualityFloor(), "商店 " + shop.code() + " 装备品质下限");
                if (shop.gearRolls() < 0 || shop.materials() < 0) {
                    throw new IllegalStateException("homestead content 非法:商店 " + shop.code() + " 次数非法");
                }
                if (shop.pool().isEmpty()) {
                    throw new IllegalStateException("homestead content 非法:商店 " + shop.code() + " 没有材料池");
                }
                for (ExpeditionDef.Loot loot : shop.pool()) {
                    validateLoot(loot, "商店 " + shop.code() + " 材料池");
                }
            } else if (!"ITEM".equals(shop.kind())) {
                throw new IllegalStateException("homestead content 非法:商店 " + shop.code() + " kind=" + shop.kind());
            } else if (itemByCode.get(shop.item()) == null) {
                throw new IllegalStateException("homestead content 非法:商店 " + shop.code() + " 指向未知物品");
            }
        }
    }

    /**
     * 任务模式自洽(计划 §11.5):四类 × 四档模板各一条、时长随档位递增、凭证 0–3 枚、
     * 奖励系数 8%–15%、兑换所条目可解析、访客池物品存在。缺失 quests.json 时整体跳过。
     */
    private void validateQuests() {
        if (quests == null) {
            return;
        }
        QuestDef.Board board = quests.board();
        if (board == null) {
            throw new IllegalStateException("homestead content 非法:quests.json 缺少 board");
        }
        if (board.spawnHours() < 1 || 24 % board.spawnHours() != 0) {
            throw new IllegalStateException("homestead content 非法:任务板 spawn_hours 必须整除 24");
        }
        if (!board.spawnSteps().equals(List.of(8, 6, 4))) throw new IllegalStateException("任务发榜档位无效");
        if (board.maxTasks() < 1 || board.maxTasksMax() < board.maxTasks() || board.maxTasksMax() > 200) {
            throw new IllegalStateException("homestead content 非法:任务列表上限越界");
        }
        if (board.maxTaskCosts().isEmpty()) {
            throw new IllegalStateException("homestead content 非法:任务扩容缺少价目");
        }
        for (int i = 0; i < board.maxTaskCosts().size(); i++) {
            if (board.maxTaskCosts().get(i) < 1
                    || (i > 0 && board.maxTaskCosts().get(i) < board.maxTaskCosts().get(i - 1))) {
                throw new IllegalStateException("homestead content 非法:任务扩容价目必须递增");
            }
        }
        if (board.refreshCoins() < 1) {
            throw new IllegalStateException("homestead content 非法:任务刷新基础价非法");
        }
        if (board.parallelBase() < 1 || board.parallelDeskSlots() < board.parallelBase()) {
            throw new IllegalStateException("homestead content 非法:任务并行上限非法");
        }
        if (board.blockMax() < 1 || board.blockSkillSlots() < 0
                || board.blockMax() != board.blockSkillSlots() + 1) {
            throw new IllegalStateException("homestead content 非法:任务屏蔽槽上限不一致");
        }
        if (board.blockCosts().isEmpty()) {
            throw new IllegalStateException("homestead content 非法:任务屏蔽槽缺少价目");
        }
        for (int i = 0; i < board.blockCosts().size(); i++) {
            if (board.blockCosts().get(i) < 1
                    || (i > 0 && board.blockCosts().get(i) < board.blockCosts().get(i - 1))) {
                throw new IllegalStateException("homestead content 非法:任务屏蔽槽价目必须递增");
            }
        }
        if (board.epicBpMax() < board.epicBpBase() || board.epicBpMax() > 2000) {
            throw new IllegalStateException("homestead content 非法:任务 EPIC 权重越界");
        }
        Set<String> types = Set.of(QuestDef.TYPE_DELIVER, QuestDef.TYPE_PRACTICE,
                QuestDef.TYPE_HUNT, QuestDef.TYPE_REFINE);
        Map<String, Map<String, QuestDef.Template>> byType = new HashMap<>();
        for (QuestDef.Template template : quests.templates()) {
            if (!types.contains(template.type())) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code() + " type=" + template.type());
            }
            if (!rarityByCode.containsKey(template.rarity())) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code()
                        + " rarity=" + template.rarity());
            }
            if (template.minutes() < 10 || template.minutes() > 240) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code() + " minutes 越界");
            }
            if (template.minLevel() < 1 || template.minLevel() > maxLevel) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code() + " min_level 越界");
            }
            if (template.tokens() < 0 || template.tokens() > 3) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code() + " tokens 越界");
            }
            if (template.rewardBp() < 800 || template.rewardBp() > 1500) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.code()
                        + " reward_bp 应落在 8%–15%");
            }
            requireItems(template.materials(), "任务模板 " + template.code() + " 材料");
            Map<String, QuestDef.Template> slots = byType.computeIfAbsent(template.type(), k -> new HashMap<>());
            if (slots.put(template.rarity(), template) != null) {
                throw new IllegalStateException("homestead content 非法:任务模板 " + template.type()
                        + " / " + template.rarity() + " 重复");
            }
        }
        if (!byType.keySet().equals(types) || byType.values().stream().anyMatch(m -> m.size() != rarityByCode.size() - 1)) {
            // 四类各四档(COMMON/FINE/RARE/EPIC;LEGENDARY 只给高难区域手动发)
            throw new IllegalStateException("homestead content 非法:任务模板应为四类 × 四档,实际 " + byType);
        }
        for (Map.Entry<String, Map<String, QuestDef.Template>> entry : byType.entrySet()) {
            int lastMinutes = 0;
            for (String rarity : new String[]{"COMMON", "FINE", "RARE", "EPIC"}) {
                QuestDef.Template template = entry.getValue().get(rarity);
                if (template == null) {
                    throw new IllegalStateException("homestead content 非法:任务模板缺档 " + entry.getKey() + "/" + rarity);
                }
                if (template.minutes() <= lastMinutes) {
                    throw new IllegalStateException("homestead content 非法:任务模板 " + entry.getKey()
                            + " 时长未随档位递增");
                }
                lastMinutes = template.minutes();
            }
        }

        Set<String> exchangeCodes = new HashSet<>();
        Set<String> gearOffers = new HashSet<>();
        for (QuestDef.Exchange exchange : quests.exchange()) {
            if (exchange.code() == null || exchange.code().isBlank()) {
                throw new IllegalStateException("homestead content 非法:兑换所条目缺少 code");
            }
            if (!exchangeCodes.add(exchange.code())) {
                throw new IllegalStateException("homestead content 非法:兑换所 code 重复 " + exchange.code());
            }
            switch (exchange.kind()) {
                case "UPGRADE" -> {
                    if (!Set.of("SPAWN", "MAX_TASKS", "BLOCK_CAP", "COMBAT_BLOCK").contains(exchange.code())
                            || exchange.tokens() <= 0 || exchange.qty() > 200) {
                        throw new IllegalStateException("任务永久升级配置无效 " + exchange.code());
                    }
                    if ("MAX_TASKS".equals(exchange.code())
                            && (exchange.qty() != board.maxTasksMax() - board.maxTasks()
                            || exchange.tokens() != board.upgradePrice(board.maxTaskCosts(), 0, exchange.tokens()))) {
                        throw new IllegalStateException("任务扩容升级与任务板上限不一致");
                    }
                    if ("BLOCK_CAP".equals(exchange.code())
                            && (exchange.qty() != board.blockSkillSlots()
                            || exchange.tokens() != board.upgradePrice(board.blockCosts(), 0, exchange.tokens()))) {
                        throw new IllegalStateException("屏蔽槽升级与屏蔽配置不一致");
                    }
                    if ("COMBAT_BLOCK".equals(exchange.code()) && exchange.qty() != 1) {
                        throw new IllegalStateException("讨伐屏蔽解锁应为一次性升级");
                    }
                    if ("SPAWN".equals(exchange.code()) && exchange.qty() > 2) {
                        throw new IllegalStateException("发榜提速升级档位过多");
                    }
                }
                case "GEAR" -> {
                    EquipmentDef gear = equipmentByCode.get(exchange.item());
                    if (gear == null || !HomesteadConst.SOURCE_TASK.equals(gear.source())) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 只能上架任务装备 " + exchange.item());
                    }
                    if (!HomesteadConst.TASK_SLOTS.contains(gear.slot())) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 装备部位不是任务格 " + gear.slot());
                    }
                    gearOffers.add(gear.slot());
                }
                case "ITEM" -> {
                    if (itemByCode.get(exchange.item()) == null) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 引用未知物品 " + exchange.item());
                    }
                }
                case "PACK" -> {
                    if (!rarityByCode.containsKey(exchange.pool())) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 材料包品质未知 " + exchange.pool());
                    }
                    if (exchange.materials() < 1) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 材料包件数应为正");
                    }
                }
                case "SYNTH" -> {
                    ItemDef source = itemByCode.get(exchange.item());
                    if (source == null) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 引用未知合成料 " + exchange.item());
                    }
                    if (!rarityByCode.containsKey(exchange.pool())) {
                        throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                                + " 合成产物品质未知 " + exchange.pool());
                    }
                }
                default -> throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                        + " kind=" + exchange.kind());
            }
            if (!"UPGRADE".equals(exchange.kind()) && exchange.tokens() > 0 && exchange.week() < 1) {
                throw new IllegalStateException("homestead content 非法:兑换所 " + exchange.code()
                        + " 用凭证兑换必须限制每周次数");
            }
        }
        if (!gearOffers.equals(new HashSet<>(HomesteadConst.TASK_SLOTS))) {
            throw new IllegalStateException("homestead content 非法:兑换所应能换齐三件任务装备,实际 " + gearOffers);
        }

        if (item(QuestDef.TASK_CRYSTAL) == null || !ItemDef.CAT_SUPPLY.equals(item(QuestDef.TASK_CRYSTAL).category())) {
            throw new IllegalStateException("缺少任务升品与洗练所需的任务水晶");
        }
        if (quests.giftPool().isEmpty() || !quests.giftPool().stream().allMatch(itemByCode::containsKey)) {
            throw new IllegalStateException("福袋掉落物品无效");
        }
        QuestDef.Visitor visitor = quests.visitor();
        if (visitor != null) {
            if (visitor.min() < 1 || visitor.max() > 6 || visitor.min() > visitor.max()) {
                throw new IllegalStateException("homestead content 非法:访客每日赠礼件数越界");
            }
            if (visitor.pool().isEmpty()) {
                throw new IllegalStateException("homestead content 非法:访客赠礼池为空");
            }
            for (String code : visitor.pool()) {
                if (itemByCode.get(code) == null) {
                    throw new IllegalStateException("homestead content 非法:访客赠礼池引用未知物品 " + code);
                }
            }
        }
        QuestDef.Weekly weekly = quests.weekly();
        if (weekly != null) {
            if (weekly.crystal() > 20) {
                throw new IllegalStateException("homestead content 非法:周常任务水晶奖励越界");
            }
            Set<String> weeklySkills = new HashSet<>();
            for (QuestDef.WeeklyTarget target : weekly.skills()) {
                if (skillByCode.get(target.skill()) == null) {
                    throw new IllegalStateException("homestead content 非法:周常引用未知技能 " + target.skill());
                }
                if (!weeklySkills.add(target.skill())) {
                    throw new IllegalStateException("homestead content 非法:周常技能重复 " + target.skill());
                }
                if (target.target() > 500) {
                    throw new IllegalStateException("homestead content 非法:周常目标次数越界 " + target.skill());
                }
                if (target.xp() > 100_000) {
                    throw new IllegalStateException("homestead content 非法:周常经验越界 " + target.skill());
                }
                if (target.item() != null) {
                    ItemDef reward = itemByCode.get(target.item());
                    if (reward == null) {
                        throw new IllegalStateException("homestead content 非法:周常奖励引用未知物品 " + target.item());
                    }
                    if (!ItemDef.CAT_BOOSTER.equals(reward.category()) || reward.buff() == null
                            || !EffectKind.RARE_GUARANTEE.equals(reward.buff().kind())
                            || !target.skill().equals(reward.buff().target())) {
                        throw new IllegalStateException("homestead content 非法:周常奖励应是本技能的稀有引子 "
                                + target.item());
                    }
                }
            }
        }
    }

    private void validateLoot(ExpeditionDef.Loot loot, String where) {
        if (loot.weight() < 1) {
            throw new IllegalStateException("homestead content 非法:" + where + " 权重非法");
        }
        if (loot.gear()) {
            requireRarity(loot.qualityFloor(), where + " 品质下限");
        } else if (itemByCode.get(loot.item()) == null) {
            throw new IllegalStateException("homestead content 非法:" + where + " 引用未知物品 " + loot.item());
        }
    }

    private void requireRarity(String code, String where) {
        if (code != null && !code.isBlank() && !rarityByCode.containsKey(code)) {
            throw new IllegalStateException("homestead content 非法:" + where + " 品质未知 " + code);
        }
    }

    private void validateEffect(String where, String kind, String target, int bp, int hours) {
        Set<String> effectKinds = Set.of(EffectKind.SPEED, EffectKind.XP, EffectKind.YIELD, EffectKind.RARE,
                EffectKind.EFFICIENCY, EffectKind.SAVE, EffectKind.OFFLINE_CAP, EffectKind.SELL_BONUS,
                EffectKind.POWER, EffectKind.HEAL, EffectKind.TASK_WORK_SPEED, EffectKind.TASK_WORK_XP, EffectKind.TASK_DAMAGE,
                EffectKind.GATHER_PROCESS, EffectKind.RESTORE_MP, EffectKind.REGEN_HP, EffectKind.REGEN_MP,
                EffectKind.WEAR_GUARD, EffectKind.RARE_GUARANTEE, EffectKind.ESSENCE);
        if (!effectKinds.contains(kind)) {
            throw new IllegalStateException("homestead content 非法:" + where + " kind 未知 " + kind);
        }
        // 场地/探险的目标除了生活技能家族,还接受七维战斗职业(场地升级直接抬对应维度)
        boolean knownTarget = EffectKind.TARGET_ALL.equals(target) || EffectKind.TARGET_GATHER.equals(target)
                || EffectKind.TARGET_WORKSHOP.equals(target)
                || EffectKind.TARGET_PROCESS.equals(target) || EffectKind.TARGET_COMBAT.equals(target)
                || EffectKind.TARGET_REFINE.equals(target) || EffectKind.TARGET_SERVICE.equals(target)
                || HomesteadProfessions.CODES.contains(target)
                || (target != null && skillByCode.containsKey(target));
        if (!knownTarget) {
            throw new IllegalStateException("homestead content 非法:" + where + " target 未知 " + target);
        }
        if (Set.of(EffectKind.HEAL, EffectKind.RESTORE_MP, EffectKind.REGEN_HP, EffectKind.REGEN_MP).contains(kind)
                && (!EffectKind.TARGET_COMBAT.equals(target) || bp > HomesteadConst.BP_BASE)) {
            throw new IllegalStateException("homestead content 非法:" + where + " 恢复类仅限战斗且不能超过上限");
        }
        if (EffectKind.GATHER_PROCESS.equals(kind)
                && (!EffectKind.TARGET_GATHER.equals(target) || bp > HomesteadConst.MAX_GATHER_PROCESS_BP)) {
            throw new IllegalStateException("homestead content 非法:" + where + " 顺手加工仅限采集且不能超过概率上限");
        }
        // 稀有引子必须点名一门具体技能,且 bp 固定 10000(语义是「必出」,不是概率加成)
        if (EffectKind.RARE_GUARANTEE.equals(kind)
                && (target == null || !skillByCode.containsKey(target) || bp != HomesteadConst.BP_BASE)) {
            throw new IllegalStateException("homestead content 非法:" + where + " RARE_GUARANTEE 需点名技能且 bp=10000");
        }
        switch (kind) {
            case EffectKind.OFFLINE_CAP -> {
                if (hours <= 0) {
                    throw new IllegalStateException("homestead content 非法:" + where + " OFFLINE_CAP hours 非法");
                }
            }
            default -> {
                if (bp <= 0) {
                    throw new IllegalStateException("homestead content 非法:" + where + " bp 非法");
                }
            }
        }
    }

    private void requireItems(List<ActionDef.ItemAmount> amounts, String where) {
        for (ActionDef.ItemAmount amount : amounts) {
            if (itemByCode.get(amount.item()) == null) {
                throw new IllegalStateException("homestead content 非法:" + where + " 引用未知物品 " + amount.item());
            }
            if (amount.qty() < 1) {
                throw new IllegalStateException("homestead content 非法:" + where + " 数量非法 " + amount.qty());
            }
            if (amount.maxQty() < amount.qty()) {
                throw new IllegalStateException("homestead content 非法:" + where + " 区间非法 "
                        + amount.qty() + "–" + amount.maxQty());
            }
        }
    }

    /** sha256 十六进制(64 字符) */
    private String computeVersion() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            List<String> names = List.of("actions.json", "battle-skills.json", "buildings.json", "enhance.json",
                    "essence.json", "battle_difficulty.json", "equipment.json", "expeditions.json", "gems.json",
                    "items.json", "monsters.json", "professions.json", "quests.json", "skills.json", "tools.json", "crafting-v2.json",
                    "zones.json", "practice.json", HomesteadProductionCatalog.FILE, HomesteadWildCatalog.FILE);
            for (String name : names.stream().sorted().toList()) {
                ClassPathResource resource = new ClassPathResource("content/homestead/" + name);
                if (!resource.exists()) {
                    continue;
                }
                byte[] bytes;
                try (var in = resource.getInputStream()) {
                    bytes = in.readAllBytes();
                }
                digest.update(name.getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            // 行囊进阶表也从 /content 下发，数值变化时让已打开的小院重新取表。
            digest.update("current-production-only".getBytes(StandardCharsets.UTF_8));
            digest.update(java.util.Arrays.toString(HomesteadConst.CARRY_CAP_BY_QUALITY).getBytes(StandardCharsets.UTF_8));
            digest.update(java.util.Arrays.toString(HomesteadConst.CARRY_BP_BY_QUALITY).getBytes(StandardCharsets.UTF_8));
            digest.update(Integer.toString(HomesteadConst.CARRY_BP_PER_ENHANCE).getBytes(StandardCharsets.UTF_8));
            digest.update(HomesteadStarRoutes.routes().toString().getBytes(StandardCharsets.UTF_8));
            digest.update(HomesteadStarRoutes.actions().toString().getBytes(StandardCharsets.UTF_8));
            // 运行期校准的工期与经验也会下发到工作预览。
            digest.update(actions.stream().map(ActionDef::seconds).toList().toString().getBytes(StandardCharsets.UTF_8));
            digest.update(java.util.Arrays.toString(timedXpPerHour).getBytes(StandardCharsets.UTF_8));
            for (var discipline : RiverDiscipline.values()) {
                digest.update(discipline.item().toString().getBytes(StandardCharsets.UTF_8));
                digest.update(crafting.gear(discipline.gear()).toString().getBytes(StandardCharsets.UTF_8));
            }
            digest.update(HomesteadStarRoutes.items().toString().getBytes(StandardCharsets.UTF_8));
            digest.update("arsenal-arts-1".getBytes(StandardCharsets.UTF_8));
            digest.update(HomesteadArsenal.signature(equipment).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("content_version 计算失败", e);
        }
    }

    public BuildingDef.Schedule constructionSchedule(int completedLevel) {
        return constructionSchedule.get(completedLevel);
    }

    public ConstructionAccelerationDef constructionAcceleration() {
        return constructionAcceleration;
    }

    /** 单件物品折算的施工时长(毫秒);无采集/制作来源时返回 0。 */
    public long constructionItemValueMs(String itemCode) {
        return itemCode == null ? 0L : constructionValues().itemValueMs().getOrDefault(itemCode, 0L);
    }

    /** 可售物品推导的每铜板原始工时(毫秒)。 */
    public long constructionCoinRawMs() {
        return constructionValues().coinRawMs();
    }

    /** 单枚铜板折算的施工时长(毫秒)。 */
    public long constructionCoinValueMs() {
        return constructionValues().coinValueMs();
    }

    private ConstructionValues constructionValues() {
        ConstructionValues cached = constructionValues;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (constructionValues != null) {
                return constructionValues;
            }
            Map<String, Double> rawMs = new HashMap<>();
            for (int round = 0; round < 128; round++) {
                boolean changed = false;
                for (ActionDef action : actions) {
                    long seconds = action.seconds();
                    if (seconds <= 0) {
                        continue;
                    }
                    double inputMs = 0.0;
                    boolean ready = true;
                    for (ActionDef.ItemAmount input : action.inputs()) {
                        if (input.qty() <= 0) {
                            continue;
                        }
                        Double inputCost = rawMs.get(input.item());
                        if (inputCost == null) {
                            ready = false;
                            break;
                        }
                        inputMs += input.qty() * inputCost;
                    }
                    if (!ready) {
                        continue;
                    }
                    double totalMs = seconds * 1000.0 + inputMs;
                    for (ActionDef.ItemAmount yield : action.yields()) {
                        double qty = (yield.qty() + yield.maxQty()) / 2.0;
                        if (qty > 0 && relaxRawMs(rawMs, yield.item(), totalMs / qty)) {
                            changed = true;
                        }
                    }
                    for (ActionDef.RareDrop rare : action.rares()) {
                        if (rare == null || rare.item() == null || rare.item().isBlank() || rare.qty() <= 0) {
                            continue;
                        }
                        long ppm = rareChancePpm(action, rare);
                        if (ppm <= 0) {
                            continue;
                        }
                        double candidate = totalMs * 1_000_000.0 / (ppm * rare.qty());
                        if (relaxRawMs(rawMs, rare.item(), candidate)) {
                            changed = true;
                        }
                    }
                }
                if (!changed) {
                    break;
                }
            }
            int divisor = constructionAcceleration.valueDivisor();
            Map<String, Long> itemValues = new HashMap<>();
            for (Map.Entry<String, Double> entry : rawMs.entrySet()) {
                long value = (long) Math.floor(entry.getValue() / divisor);
                itemValues.put(entry.getKey(), Math.max(1L, value));
            }
            double rateSum = 0.0;
            int rateCount = 0;
            for (ItemDef item : itemByCode.values()) {
                if (item.sellPrice() <= 0) {
                    continue;
                }
                Double raw = rawMs.get(item.code());
                if (raw == null || raw <= 0) {
                    continue;
                }
                rateSum += raw / item.sellPrice();
                rateCount++;
            }
            long coinRawMs = rateCount == 0 ? 1000L : Math.max(1L, Math.round(rateSum / rateCount));
            long coinValueMs = Math.max(1L, coinRawMs / divisor);
            constructionValues = new ConstructionValues(Map.copyOf(itemValues), coinRawMs, coinValueMs);
            return constructionValues;
        }
    }

    private static boolean relaxRawMs(Map<String, Double> rawMs, String item, double candidate) {
        if (item == null || item.isBlank() || candidate <= 0) {
            return false;
        }
        Double old = rawMs.get(item);
        if (old == null || candidate < old - 1e-6) {
            rawMs.put(item, candidate);
            return true;
        }
        return false;
    }

    private long rareChancePpm(ActionDef action, ActionDef.RareDrop rare) {
        long ppm = rare.chancePpm() > 0
                ? rare.chancePpm()
                : Math.min(1_000_000L, rare.chanceBp() * 100L);
        if (ppm <= 0) {
            ItemDef item = itemByCode.get(rare.item());
            if (item != null && item.expectedHours() > 0 && action.seconds() > 0) {
                double expected = 3_600_000.0 * item.expectedHours();
                ppm = Math.min(1_000_000L,
                        Math.max(1L, Math.round(1_000_000.0 * action.baseMs() / expected)));
            }
        }
        return ppm;
    }

    private record ConstructionValues(Map<String, Long> itemValueMs, long coinRawMs, long coinValueMs) {
    }

    public int maxLevel() {
        return maxLevel;
    }

    /** 从 level 升到 level+1 所需经验;已满级返回 0 */
    public int xpForNextLevel(int level) {
        return level >= 1 && level <= xpToNext.length ? xpToNext[level - 1] : 0;
    }

    /** 该阶计时技能(不含服务门与战斗)的挂机 xp/小时中位 */
    public int timedXpPerHour(int tier) {
        int index = Math.clamp(tier, 1, timedXpPerHour.length) - 1;
        return timedXpPerHour[index];
    }

    /**
     * 服务技能的单件经验:与该阶计时技能同 xp/小时——服务工作位和挂机动作抢同一个位置,按同工同酬折算。
     * 只给「一件成功」的基准,失败按多少比例由调用方定(换物/换钱一半、强化四成)。
     */
    public long serviceXpPerItem(String kind, int tier) {
        return serviceXpPerItem(kind, tier, maxLevel);
    }

    /** 越阶服务保留实际工时，但只能按自身已掌握的阶位计经验。 */
    public long serviceXpPerItem(String kind, int tier, int skillLevel) {
        return timedXpFor(HomesteadServiceTime.baseMs(kind, tier), tier, skillLevel);
    }

    public long timedXpFor(long ms, int tier, int skillLevel) {
        return timedXpFor(ms, Math.min(tier, HomesteadTier.of(skillLevel)));
    }

    /**
     * 按给定基准工时折算单件经验：服务门用按阶延长后的 baseMs 对齐实际工时，
     * 制造类(工具升阶/装备打造/副手)仍按 rewardMs 基准工期折算。
     */
    public long timedXpFor(long ms, int tier) {
        int index = Math.clamp(tier, 1, timedXpPerHour.length) - 1;
        long seconds = Math.max(1L, ms / 1000L);
        return Math.max(1L, Math.round(seconds * timedXpPerHour[index] / 3600.0));
    }

    public List<ProfessionDef> professions() {
        return professions;
    }

    public List<BattleDifficulty> difficulties() { return difficulties; }

    public List<SkillDef> skills() {
        return activeSkills == null ? skills : activeSkills;
    }

    public SkillDef skill(String code) {
        return code == null ? null : skillByCode.get(code);
    }

    public boolean activeSkill(String code) {
        return skill(code) != null && !RETIRED_SKILLS.contains(code);
    }

    public List<BattleSkillDef> battleSkills() {
        return battleSkills;
    }

    public BattleSkillDef battleSkill(String code) {
        return code == null ? null : battleSkillByCode.get(code);
    }

    /** 每个掉书来源与玩家共用一份招式定义。 */
    public List<BattleSkillDef> enemyKit(String source) {
        var skills = new ArrayList<BattleSkillDef>();
        if (source.startsWith("WILD_")) skills.addAll(wilds.skills(Integer.parseInt(source.substring(5))));
        for (String item : bookDrops(source)) skills.add(battleSkill(item.substring("BOOK_".length())));
        return List.copyOf(skills);
    }

    /** 怪物技能模板:前端把对局日志里的技能码翻译成名字与图标 */
    public List<BattleSkillDef> monsterSkills() {
        return monsterSkills;
    }

    public int battleMaxLevel() {
        return battleMaxLevel;
    }

    /** 主动战斗技能从 level 升到 level+1 需要施放几次;已满级返回 0 */
    public int battleXpForNextLevel(int level) {
        return level >= 1 && level <= battleXpToNext.length ? battleXpToNext[level - 1] : 0;
    }

    /**
     * 某个武器流派技能栏可放的主动技能:本流派在前,其次是防御,最后是通用。
     * 被动技能不在这个池里;文件顺序即界面与默认技能栏顺序。
     */
    public List<BattleSkillDef> battleSkillsOf(String school) {
        if (BattleSkillDef.SCHOOL_PASSIVE.equals(school)) return List.of();
        List<BattleSkillDef> out = new ArrayList<>();
        for (BattleSkillDef def : battleSkills) {
            if (def.school().equals(school)) out.add(def);
        }
        for (String shared : List.of(BattleSkillDef.SCHOOL_DEFENSE, BattleSkillDef.SCHOOL_COMMON)) {
            if (shared.equals(school)) continue;
            for (BattleSkillDef def : battleSkills) {
                if (shared.equals(def.school())) out.add(def);
            }
        }
        return List.copyOf(out);
    }

    /** 全部被动技能(学会后常驻) */
    public List<BattleSkillDef> passiveBattleSkills() {
        List<BattleSkillDef> out = new ArrayList<>();
        for (BattleSkillDef def : battleSkills) {
            if (BattleSkillDef.SCHOOL_PASSIVE.equals(def.school())) out.add(def);
        }
        return List.copyOf(out);
    }

    /**
     * 怪物按 kind 取技能模板:NORMAL 无、ELITE 重击、BOSS 重击 + (法术怪汲取 / 其余硬甲)。
     * 内容缺模板时 validateBattleSkills 已阻止启动,这里只做取值。
     */
    public List<BattleSkillDef> monsterBattleSkills(String kind, AttackType.Group move) {
        if (kind == null || ActionDef.BATTLE_NORMAL.equals(kind)) {
            return List.of();
        }
        BattleSkillDef heavy = monsterSkillByCode.get("MON_HEAVY");
        if (ActionDef.BATTLE_ELITE.equals(kind) || heavy == null) {
            return List.of(heavy);
        }
        BattleSkillDef second = move == AttackType.Group.MAGIC
                ? monsterSkillByCode.get("MON_SILENCE") : monsterSkillByCode.get("MON_STUN");
        return List.of(heavy, second);
    }

    public List<ItemDef> items() {
        return activeItems == null ? items : activeItems;
    }

    public long kitchenPrice(String itemCode) {
        return kitchenPrices.getOrDefault(itemCode, 0L);
    }

    public HomesteadProductionCatalog production() {
        return production;
    }

    public ItemDef item(String code) {
        return code == null || activeItems != null && crafting.retiredItem(code) ? null : itemByCode.get(code);
    }

    public int tierOfItem(String code) {
        return itemTiers.tier(code);
    }

    public List<String> swapPool(String code) {
        return crafting.retiredItem(code) ? List.of() : itemTiers.swapPool(code).stream()
                .filter(item -> !crafting.retiredItem(item)).toList();
    }

    public boolean ordinaryTradeItem(String code) {
        return code != null && ordinaryTradeItems.contains(code);
    }

    private static Set<String> ordinaryTradeItems(HomesteadProductionCatalog production, List<ActionDef> actions) {
        Set<String> result = new HashSet<>();
        production.materials().forEach(material -> result.add(material.item()));
        Set<String> workshops = Set.of("CRAFT", "SMITH", "SEWING");
        List<ActionDef> recipes = actions.stream().filter(action -> workshops.contains(action.skill())).toList();
        int size;
        do {
            size = result.size();
            for (ActionDef action : recipes) {
                if (!action.inputs().isEmpty() && action.inputs().stream().allMatch(row -> result.contains(row.item()))) {
                    action.yields().forEach(row -> result.add(row.item()));
                }
            }
        } while (result.size() != size);
        return Set.copyOf(result);
    }

    /** 宝石蓝本(4 阶 × 5 族),按内容表顺序 */
    public List<GemDef> gems() {
        return gems;
    }

    public GemDef gem(String code) {
        return code == null ? null : gemByCode.get(code);
    }

    /** 某门技能的精华物品码(ESSENCE_&lt;技能&gt;);掉率表或物品缺失时返回 null = 该技能不出精华 */
    public String essenceItem(String skillCode) {
        if (essence == null || skillCode == null) {
            return null;
        }
        String code = HomesteadConst.ESSENCE_PREFIX + skillCode;
        return itemByCode.containsKey(code) ? code : null;
    }

    /**
     * 精华单次掉率的 ppm:按档位取期望小时,服务类再乘 service_factor;
     * baseMs 是动作/服务的裸每件耗时(不吃速度加成,加速由「每小时多完成几次」体现)。
     */
    public int essencePpm(String skillCode, int tier, long baseMs) {
        SkillDef skill = skillCode == null ? null : skillByCode.get(skillCode);
        if (essence == null || skill == null || baseMs <= 0) {
            return 0;
        }
        double hours = essence.hours(tier);
        if (SkillDef.KIND_SERVICE.equals(skill.kind())) {
            hours *= essence.serviceFactor();
        }
        if (hours <= 0) {
            return 0;
        }
        long ppm = Math.round(1_000_000.0 * baseMs / (3_600_000.0 * hours));
        return (int) Math.max(1, Math.min(1_000_000L, ppm));
    }

    private ActionDef currentRecipe(ActionDef action) {
        if (action.inputs().stream().noneMatch(input -> crafting.retiredItem(input.item()))) return action;
        var inputs = crafting.ingredientCosts(Map.of(), action.inputs(), 1).entrySet().stream()
                .map(entry -> ActionDef.ItemAmount.of(entry.getKey(), entry.getValue())).toList();
        return new ActionDef(action.code(), action.skill(), action.name(), action.nameEn(), action.level(),
                action.seconds(), action.xp(), inputs, action.yields(), action.rare(), action.rareList(),
                action.byproduct(), action.battle(), action.requireBuilding(), action.requireBuildingLevel());
    }

    public List<ActionDef> actions() {
        return activeActions == null ? actions : activeActions;
    }

    public ActionDef action(String code) {
        if (code == null) {
            return null;
        }
        if (activeByCode != null) return activeByCode.get(code);
        ActionDef action = actionByCode.get(code);
        return action != null ? action : zoneByCode.get(code);
    }

    /** 战斗怪物(monsters.json);工作动作与地区动作不会出现在这里 */
    public List<ActionDef> monsters() {
        return monsters;
    }

    public ActionDef monster(String code) {
        return code == null ? null : monsterByCode.get(code);
    }

    public List<ActionDef> actionsOf(String skillCode) {
        return (activeBySkill == null ? actionsBySkill : activeBySkill).getOrDefault(skillCode, List.of());
    }

    /** 采集地区清单(每技能每阶一个,见 zones.json) */
    public List<ZoneDef> zones() {
        return zones;
    }

    public ZoneDef zone(String code) {
        if (code == null) {
            return null;
        }
        for (ZoneDef zone : zones) {
            if (code.equals(zone.code())) {
                return zone;
            }
        }
        return null;
    }

    /** 地区动作(合成):产出池就是 yields,不进 actions */
    public List<ActionDef> zoneActions() {
        return List.copyOf(zoneByCode.values());
    }

    public List<ToolDef> tools() {
        return tools;
    }

    public ToolDef tool(String code) {
        return code == null ? null : toolByCode.get(code);
    }

    public ToolDef toolOfAction(String actionCode) {
        return actionCode == null ? null : toolByAction.get(actionCode);
    }

    /**
     * 动作对应的工具:一技能一件的新模型取该技能唯一那件;老模型取绑定该动作的那件。
     * 加成聚合与状态展示共用这一个口径,避免两处各写一套判断。
     */
    public ToolDef toolForAction(ActionDef action) {
        // 怪物没有生活技能,不挂任何工作工具(战斗加成走装备与七维)
        if (action == null || action.skill() == null) {
            return null;
        }
        List<ToolDef> bySkill = toolsOfSkill(action.skill());
        if (bySkill.size() == 1 && bySkill.get(0).perSkill()) {
            return bySkill.get(0);
        }
        return toolOfAction(action.code());
    }

    public List<ToolDef> toolsOfSkill(String skillCode) {
        return skillCode == null ? List.of() : toolsBySkill.getOrDefault(skillCode, List.of());
    }

    public List<EquipmentDef> equipment() {
        return equipment;
    }

    public EquipmentDef gear(String code) {
        EquipmentDef legacy = code == null ? null : equipmentByCode.get(code);
        return legacy != null || crafting == null ? legacy : crafting.gear(code);
    }

    public HomesteadCrafting crafting() { return crafting; }

    public HomesteadWildCatalog wilds() { return wilds; }

    /** 合并蓝本(source=MERGE):只由 gear/merge 端点产出,不进装备网格与掉落池 */
    public List<EquipmentDef> mergedGear() {
        return mergedGear;
    }

    /** 按产物蓝本码取合并配方(材料与铜钱) */
    public GearMergeDef mergeRecipe(String code) {
        return code == null ? null : mergeRecipeByCode.get(code);
    }

    /** 按一对输入蓝本取合并配方(与顺序无关);不是登记过的同格两版返回 null */
    public GearMergeDef mergeRecipeOfPair(String a, String b) {
        return a == null || b == null ? null : mergeRecipeByPair.get(mergePairKey(a, b));
    }

    /** 只能掉落获得的装备(探险区域池与宝箱用) */
    public List<EquipmentDef> dropGear() {
        return dropGear;
    }

    public List<RarityDef> rarities() {
        return rarities;
    }

    public RarityDef rarity(String code) {
        return code == null ? null : rarityByCode.get(code);
    }

    /** 品质在品质表里的序号(未知按 0 = 最低档) */
    public int rarityIndex(String code) {
        for (int i = 0; i < rarities.size(); i++) {
            if (rarities.get(i).code().equals(code)) {
                return i;
            }
        }
        return 0;
    }

    public List<GearSetDef> gearSets() {
        return gearSets;
    }

    public GearSetDef gearSet(String code) {
        return code == null ? null : gearSetByCode.get(code);
    }

    public List<AffixDef> affixPool() {
        return affixPool;
    }

    public List<BuildingDef> buildings() {
        return buildings;
    }

    public BuildingDef building(String code) {
        return code == null ? null : buildingByCode.get(code);
    }

    public List<ExpeditionDef.Region> regions() {
        return regions;
    }

    public ExpeditionDef.Region region(String code) {
        return code == null ? null : regionByCode.get(code);
    }

    public List<ExpeditionDef.Shop> shops() {
        return shops;
    }

    public ExpeditionDef.Shop shop(String code) {
        return code == null ? null : shopByCode.get(code);
    }

    public String contentVersion() {
        return contentVersion;
    }

    /** 强化曲线表(内容未升级时为 null) */
    public EnhanceDef enhance() {
        return enhance;
    }

    /** 任务模式内容(quests.json;缺失时为 null,任务接口整体关闭) */
    public QuestDef.QuestsFile questContent() {
        return quests;
    }

    /** 技能周常配置(quests.json 的 weekly 段;缺失时为 null,周常整体关闭) */
    public QuestDef.Weekly weeklyContent() {
        if (quests == null || quests.weekly() == null) return null;
        var weekly = quests.weekly();
        return new QuestDef.Weekly(weekly.crystal(), weekly.skills().stream()
                .filter(row -> activeSkill(row.skill())).toList());
    }

    /** 强化上限(表驱动;未提供表时退回老常量) */
    public int maxEnhance() {
        return enhance == null ? HomesteadConst.MAX_GEAR_TIER : enhance.maxLevel();
    }

    /** 物品卖价(未知物品按 0,调用方先校验存在性) */
    public long sellPrice(String itemCode) {
        ItemDef item = item(itemCode);
        return item == null ? 0L : item.sellPrice();
    }
}
