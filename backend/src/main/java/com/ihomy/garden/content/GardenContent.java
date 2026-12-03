package com.ihomy.garden.content;

import com.ihomy.garden.GardenConst;
import com.ihomy.garden.core.GardenSeason;
import com.ihomy.garden.core.GardenSolarTerms;
import com.ihomy.garden.core.GardenTrait;
import com.ihomy.garden.core.GardenVariant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 内容配置装载(content/garden/*.json,classpath):作物 / 场域 / 设施 / 信件文案。
 * 唯一真相源是 garden 仓 content/,构建期拷贝到 backend resources(需求设计说明书 §5.2、架构分册 §16.3)。
 * content_version = sha256(按文件名排序拼接「文件名 + 文件内容」),是存档闸门与 meta 协商的依据(§25.3)。
 * 启动即装载、缺失即失败(配置完整性优先)。
 */
@Slf4j
@Component
public class GardenContent {

    private static final Set<String> CROP_USES = Set.of("FOOD", "ORNAMENT", "MATERIAL");
    /** 形态枚举(玩法稿 §5.2 全表出现过的十种;渲染层按形态参数化,见 §5.1) */
    private static final Set<String> CROP_FORMS = Set.of(
            "MAT", "BUSH", "ROSETTE", "CLIMB", "ERECT", "CRAWL", "HANGING", "FLOAT", "TRAP", "TREE");
    /** 场域土壤类型(venues.json soil_type 闭合集) */
    private static final Set<String> SOIL_TYPES = Set.of("POT", "BOX", "TANK", "FIELD");
    private static final Set<String> HARDINESS = Set.of("NORMAL", "TOLERANT", "EXTREME");
    private static final List<String> SEASONS = List.of(
            GardenSeason.SPRING, GardenSeason.SUMMER, GardenSeason.AUTUMN, GardenSeason.WINTER);
    private static final Pattern CROP_CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,19}");

    private final List<CropDef> crops;
    private final Map<String, CropDef> cropByCode;
    /** 品种层条目(§5.2.2):只存差异;crops 里已含解析后的品种视图 */
    private final List<CultivarDef> cultivars;
    private final Map<String, CultivarDef> cultivarByCode;
    /** 性状层(第七批):同一物种的另一种长相,不占图鉴种层、不进商店,只由杂交 / 扦插获得 */
    private final List<TraitDef> traits;
    private final Map<String, TraitDef> traitByCode;
    private final List<VenueDef> venues;
    private final Map<String, VenueDef> venueByCode;
    private final List<FacilityDef> facilities;
    private final Map<String, FacilityDef> facilityByCode;
    private final MailDef mail;
    private final List<SolarTermDef> solarTerms;
    private final List<TaskDef> tasks;
    private final Map<String, TaskDef> taskByCode;
    private final List<SkillDefs.SkillTreeDef> skillTrees;
    private final Map<String, SkillDefs.SkillNodeDef> skillNodeByTree;
    private final Map<String, SkillDefs.SkillTreeDef> skillTreeByCode;
    private final FamilyDef families;
    private final VariantDef variants;
    private final IntercropDef intercrop;
    private final List<ToolDef> tools;
    private final Map<String, ToolDef> toolByCode;
    private final RecipeFile recipes;
    private final CodexDef codex;
    private final AchievementFile achievements;
    private final HybridDef hybrids;
    private final Map<String, HybridDef.Recipe> hybridByCode;
    private final AnomalyDef.File anomalies;
    private final Map<String, AnomalyDef> anomalyByCode;
    private final String contentVersion;

    /** 成就码必须与 oneTime 的 18 个一次性奖励同码(成就只记账,点数不重复发) */
    private static final Set<String> ONETIME_KEYS = Set.of(
            "firstHarvest", "firstSell", "firstVariant", "firstCook", "codexHalf", "allVariantsOfOne",
            "halfRecipes", "everyMemberPlanted", "care30Days", "harvest10Day", "venueComplete",
            "dormancyHarvest", "starterDone", "firstFinalRite", "codexSets3", "sold2000",
            "pointsExchanged100", "allVenuesComplete");

    /** 可落地的增益效果码(§14.2 的 8 类 + 设施折价 + ihomy 侧积分 + 无数值) */
    private static final Set<String> BUFF_KINDS = Set.of(
            "GROWTH_BP", "YIELD_BP", "SELL_BP", "WATER_BP", "FERTILIZE_BP", "XP_BP", "COIN_BP",
            "COOLDOWN_MIN", "FACILITY_BP", "PLATFORM_XP_BP", "NONE");

    private static final Set<String> TOOL_EFFECTS = Set.of("WATER_BP", "FERTILIZE_BP", "YIELD_BP");

    public GardenContent() {
        ObjectMapper mapper = new ObjectMapper();
        List<CropDef> baseCrops;
        try {
            baseCrops = load(mapper, "crops.json", CropsFile.class).crops();
            CultivarsFile cultivarFile = load(mapper, "cultivars.json", CultivarsFile.class);
            this.cultivars = cultivarFile.cultivars() == null ? List.of() : cultivarFile.cultivars();
            // 性状层(第七批):只写差异(父种 + 卖价 + 池内取值),不展开成作物——性状不是条目
            TraitsFile traitFile = load(mapper, "traits.json", TraitsFile.class);
            this.traits = traitFile.traits() == null ? List.of() : traitFile.traits();
            // 品种层(§5.2.2):形态继承父种,只覆写季节倍率 / 售价 / 变体池子集;解析结果并入 crops
            this.crops = resolveCultivars(baseCrops, this.cultivars);
            this.venues = load(mapper, "venues.json", VenuesFile.class).venues();
            this.facilities = load(mapper, "facilities.json", FacilitiesFile.class).facilities();
            this.mail = load(mapper, "mail.json", MailDef.class);
            this.solarTerms = load(mapper, "solar_terms.json", TermsFile.class).terms();
            this.tasks = load(mapper, "tasks.json", TasksFile.class).tasks();
            this.skillTrees = load(mapper, "skills.json", SkillDefs.SkillFile.class).trees();
            this.families = load(mapper, "families.json", FamilyDef.class);
            this.variants = mergeCultivarPools(load(mapper, "variants.json", VariantDef.class),
                    this.cultivars);
            this.intercrop = load(mapper, "intercrop.json", IntercropDef.class);
            this.tools = load(mapper, "tools.json", ToolsFile.class).tools();
            this.recipes = load(mapper, "recipes.json", RecipeFile.class);
            this.codex = load(mapper, "codex.json", CodexDef.class);
            this.achievements = load(mapper, "achievements.json", AchievementFile.class);
            this.hybrids = load(mapper, "hybrids.json", HybridDef.class);
            this.anomalies = load(mapper, "anomalies.json", AnomalyDef.File.class);
        } catch (Exception e) {
            throw new IllegalStateException("garden content 加载失败:检查 resources/content/garden/*.json", e);
        }
        GardenSolarTerms.validate(solarTerms);
        validateTaskTitles(tasks);
        validateFacilities(facilities);
        this.facilityByCode = facilities.stream()
                .collect(Collectors.toUnmodifiableMap(FacilityDef::code, Function.identity()));
        validateCrops(crops, facilityByCode.keySet());
        if (!cultivars.isEmpty()) {
            log.info("[garden] cultivars ok: {} 条(形态继承父种,只覆写季节倍率 / 售价 / 变体池子集)→ 合计 {} 种作物",
                    cultivars.size(), crops.size());
        }
        validateFamilies(crops, families);
        validateVenueGrids(venues);
        validateVariants(crops, variants);
        validateIntercrop(crops, intercrop);
        validateWeekly(tasks);
        validateSkills(skillTrees);
        validateTools(tools);
        validateRecipes(crops, recipes);
        validateCodex(codex);
        validateAchievements(crops, achievements);
        validateHybrids(crops, hybrids);
        validateAnomalies(crops, anomalies);
        // 性状层放最后:它的可达性要查杂交配方(每条性状的物种必须有配方能产出该子代)
        validateTraits(baseCrops, this.cultivars, this.variants, this.traits, hybrids);
        this.toolByCode = tools.stream().collect(Collectors.toUnmodifiableMap(ToolDef::code, Function.identity()));
        this.cropByCode = crops.stream().collect(Collectors.toUnmodifiableMap(CropDef::code, Function.identity()));
        this.cultivarByCode = cultivars.stream()
                .collect(Collectors.toUnmodifiableMap(CultivarDef::code, Function.identity()));
        this.traitByCode = traits.stream()
                .collect(Collectors.toUnmodifiableMap(TraitDef::code, Function.identity()));
        this.venueByCode = venues.stream().collect(Collectors.toUnmodifiableMap(VenueDef::code, Function.identity()));
        this.taskByCode = tasks.stream().collect(Collectors.toUnmodifiableMap(TaskDef::code, Function.identity()));
        this.hybridByCode = hybrids.recipes() == null ? Map.of()
                : hybrids.recipes().stream().collect(Collectors.toUnmodifiableMap(HybridDef.Recipe::code, Function.identity()));
        this.anomalyByCode = anomalies.states() == null ? Map.of()
                : anomalies.states().stream().collect(Collectors.toUnmodifiableMap(AnomalyDef::code, Function.identity()));
        Map<String, SkillDefs.SkillNodeDef> nodeByTree = new HashMap<>();
        Map<String, SkillDefs.SkillTreeDef> treeByCode = new HashMap<>();
        for (SkillDefs.SkillTreeDef tree : skillTrees) {
            treeByCode.put(tree.code(), tree);
            for (SkillDefs.SkillNodeDef node : tree.nodes()) {
                nodeByTree.put(tree.code() + "/" + node.code(), node);
            }
        }
        this.skillNodeByTree = Map.copyOf(nodeByTree);
        this.skillTreeByCode = Map.copyOf(treeByCode);
        this.contentVersion = computeVersion();
        log.info("[garden] content loaded: {} crops, {} cultivars, {} traits, {} venues, {} facilities, {} terms, "
                        + "{} tasks, {} skill trees, {} families, {} variant pools, {} tools, {} recipes, "
                        + "{} achievements, {} hybrid recipes, {} anomaly states, content_version={}",
                crops.size(), cultivars.size(), traits.size(), venues.size(), facilities.size(), solarTerms.size(),
                tasks.size(), skillTrees.size(),
                families.families() == null ? 0 : families.families().size(),
                variants.pools() == null ? 0 : variants.pools().size(),
                tools.size(), recipes.recipes() == null ? 0 : recipes.recipes().size(),
                achievements.achievements() == null ? 0 : achievements.achievements().size(),
                hybrids.recipes() == null ? 0 : hybrids.recipes().size(),
                anomalies.states() == null ? 0 : anomalies.states().size(), contentVersion);
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record ToolsFile(@com.fasterxml.jackson.annotation.JsonProperty("tools") List<ToolDef> tools) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record FacilitiesFile(@com.fasterxml.jackson.annotation.JsonProperty("facilities") List<FacilityDef> facilities) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record CropsFile(@com.fasterxml.jackson.annotation.JsonProperty("crops") List<CropDef> crops) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record CultivarsFile(@com.fasterxml.jackson.annotation.JsonProperty("cultivars") List<CultivarDef> cultivars) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record TraitsFile(@com.fasterxml.jackson.annotation.JsonProperty("traits") List<TraitDef> traits) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record VenuesFile(@com.fasterxml.jackson.annotation.JsonProperty("venues") List<VenueDef> venues) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record TermsFile(@com.fasterxml.jackson.annotation.JsonProperty("terms") List<SolarTermDef> terms) {
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record TasksFile(@com.fasterxml.jackson.annotation.JsonProperty("tasks") List<TaskDef> tasks) {
    }

    private <T> T load(ObjectMapper mapper, String name, Class<T> type) throws Exception {
        try (var in = new ClassPathResource("content/garden/" + name).getInputStream()) {
            return mapper.readValue(in, type);
        }
    }

    /**
     * 四季标题完整性(tasks.json 内容轮):needsSeasonVariants=true 的主线 / 年终链必须四季齐全且非空,
     * 否则启动即失败——宁可起不来,也不要玩家在某一季看到空标题。节气支线(TERM_SIDE)按设计不做变体。
     */
    private static void validateTaskTitles(List<TaskDef> tasks) {
        List<String> seasons = List.of(GardenSeason.SPRING, GardenSeason.SUMMER, GardenSeason.AUTUMN, GardenSeason.WINTER);
        int variants = 0;
        for (TaskDef t : tasks) {
            Map<String, String> bySeason = t.titlesBySeason();
            if (bySeason != null) {
                for (Map.Entry<String, String> e : bySeason.entrySet()) {
                    if (!seasons.contains(e.getKey())) {
                        throw new IllegalStateException("garden content 任务 " + t.code() + " titlesBySeason 含未知季节 " + e.getKey());
                    }
                    if (e.getValue() == null || e.getValue().isBlank()) {
                        throw new IllegalStateException("garden content 任务 " + t.code() + " titlesBySeason." + e.getKey() + " 为空");
                    }
                }
            }
            if (t.needsSeasonVariants()) {
                if (bySeason == null) {
                    throw new IllegalStateException("garden content 任务 " + t.code() + " 标记 needsSeasonVariants 但缺 titlesBySeason");
                }
                for (String s : seasons) {
                    if (!bySeason.containsKey(s)) {
                        throw new IllegalStateException("garden content 任务 " + t.code() + " titlesBySeason 缺 " + s);
                    }
                }
                variants++;
            }
        }
        log.info("[garden] task season variants ok: {} tasks × 4 seasons", variants);
    }

    /**
     * 设施表自检(content/facilities.json,玩法稿 §14.4):四件一次性设施,每地块最多装一件。
     * code 落 `garden_plot.facility VARCHAR(20)`;price 必须为正(装设施是真扣园币);
     * unlock_stage 必须 ≤ FINAL_STAGE(否则这件设施永远装不上,年终「装 4 件」也就永远推不动);
     * effect 是服务层解释的效果码(未知码不拦,只是没人消费——但记录数量便于核对)。
     */
    private static void validateFacilities(List<FacilityDef> facilities) {
        if (facilities == null || facilities.isEmpty()) {
            throw new IllegalStateException("garden content 没有任何设施(年终「装 4 件设施」任务将无法完成)");
        }
        Set<String> codes = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (FacilityDef f : facilities) {
            if (f.code() == null || !CROP_CODE.matcher(f.code()).matches() || f.code().length() > 20) {
                throw new IllegalStateException("garden content 设施 code 非法:" + f.code()
                        + "(须 2–20 位大写字母/数字/下划线,落 garden_plot.facility VARCHAR(20))");
            }
            if (!codes.add(f.code())) {
                throw new IllegalStateException("garden content 设施 code 重复:" + f.code());
            }
            if (f.name() == null || f.name().isBlank()) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " 缺中文名");
            }
            if (!names.add(f.name())) {
                throw new IllegalStateException("garden content 设施中文名重复:" + f.name());
            }
            if (f.price() < 1) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " price 必须为正");
            }
            if (f.unlockStage() < 1 || f.unlockStage() > GardenConst.FINAL_STAGE) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " unlock_stage="
                        + f.unlockStage() + " 超出 1–" + GardenConst.FINAL_STAGE);
            }
            if (f.effect() == null || f.effect().isBlank()) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " 缺 effect 效果码");
            }
            if (f.winterGrowthBp() != null && (f.winterGrowthBp() < 100 || f.winterGrowthBp() > 300)) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " winter_growth_bp="
                        + f.winterGrowthBp() + " 超出可信范围 [100, 300](只许加成不许减益)");
            }
            if (f.fertilizeCostBp() != null && (f.fertilizeCostBp() < 1 || f.fertilizeCostBp() > 100)) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " fertilize_cost_bp="
                        + f.fertilizeCostBp() + " 超出可信范围 [1, 100](只许打折不许加价)");
            }
            if (f.yieldBp() != null && (f.yieldBp() < 100 || f.yieldBp() > 300)) {
                throw new IllegalStateException("garden content 设施 " + f.code() + " yield_bp="
                        + f.yieldBp() + " 超出可信范围 [100, 300](只许加成不许减益)");
            }
        }
        log.info("[garden] facilities ok: {} 件(每地块最多一件)", facilities.size());
    }

    /**
     * 作物表自检(content/crops.json 内容轮,玩法稿 §5.2 / §5.2.1 / §5.2.2)。
     * 启动即失败而不是运行期报错:code 撞库、阶段×季节空格、缺独占出口这三类问题
     * 都会让玩家在某一阶看到空商店 / 空推荐 / 重复图鉴条目,靠用例发现太晚。
     *
     * @param facilityCodes 设施表已加载的 code 集合:requires_facility 只能指向真实存在的设施,
     *                      否则那株作物会变成「永远种不下」(缺的设施不存在,装了也满足不了前置)
     */
    private static void validateCrops(List<CropDef> crops, Set<String> facilityCodes) {
        if (crops == null || crops.isEmpty()) {
            throw new IllegalStateException("garden content 没有任何作物");
        }
        Set<String> codes = new HashSet<>();
        Set<String> names = new HashSet<>();
        Map<String, Integer> byUse = new TreeMap<>();
        Map<Integer, Integer> byStage = new TreeMap<>();
        for (CropDef c : crops) {
            if (c.code() == null || !CROP_CODE.matcher(c.code()).matches()) {
                // 库列 crop_code VARCHAR(20),种子包 = SEED_<code> 落 item_code VARCHAR(40)
                throw new IllegalStateException("garden content 作物 code 非法:" + c.code()
                        + "(须 2–20 位大写字母/数字/下划线)");
            }
            if (!codes.add(c.code())) {
                throw new IllegalStateException("garden content 作物 code 重复:" + c.code());
            }
            if (c.name() == null || c.name().isBlank()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺中文名");
            }
            if (!names.add(c.name())) {
                throw new IllegalStateException("garden content 作物中文名重复:" + c.name());
            }
            if (!CROP_USES.contains(c.use())) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " use 非法:" + c.use()
                        + "(FOOD / ORNAMENT / MATERIAL)");
            }
            if (!CROP_FORMS.contains(c.form())) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " form 非法:" + c.form());
            }
            if (c.unlockStage() < 1 || c.unlockStage() > GardenConst.FINAL_STAGE) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " unlock_stage="
                        + c.unlockStage() + " 超出 1–" + GardenConst.FINAL_STAGE + "(终阶之后不会再解锁)");
            }
            if (c.durationHours() < 1 || c.durationHours() > 720) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " duration_hours 非法:"
                        + c.durationHours());
            }
            if (c.yieldMin() < 1 || c.yieldMax() < c.yieldMin()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 产量区间不成立:"
                        + c.yieldMin() + "~" + c.yieldMax());
            }
            if (c.seedPrice() < 1 || c.fruitPrice() < 1) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 种子/单果价必须为正");
            }
            if (c.seasons() == null || c.seasons().isEmpty()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺本命季");
            }
            Set<String> seen = new HashSet<>();
            for (String s : c.seasons()) {
                if (!SEASONS.contains(s)) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " 季节非法:" + s);
                }
                if (!seen.add(s)) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " 季节重复:" + s);
                }
            }
            if (c.seasonMultBp() < 1 || c.offSeasonMultBp() < 1) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 季节倍率必须为正");
            }
            if (c.soilPreference() == null || c.soilPreference().isEmpty()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺土壤偏好");
            }
            for (String soil : c.soilPreference()) {
                if (!SOIL_TYPES.contains(soil)) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " soil_preference 非法:" + soil);
                }
            }
            if (c.soilCompatible() != null) {
                for (String soil : c.soilCompatible()) {
                    if (!SOIL_TYPES.contains(soil)) {
                        throw new IllegalStateException("garden content 作物 " + c.code() + " soil_compatible 非法:" + soil);
                    }
                }
            }
            if (c.hardiness() == null || !HARDINESS.contains(c.hardiness())) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " hardiness 非法:" + c.hardiness());
            }
            if (c.outlet() == null || c.outlet().isBlank()) {
                // §5.2.2 准入条件:答不出「为什么非种它不可」的作物不该进表(进了也只是种一次的收藏品)
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺 outlet(独占出口)");
            }
            if (c.requiresFacility() != null && !c.requiresFacility().isBlank()
                    && !facilityCodes.contains(c.requiresFacility())) {
                // 需设施作物:设施表里没有这件,这株就永远种不下(硬前置)
                throw new IllegalStateException("garden content 作物 " + c.code() + " requires_facility="
                        + c.requiresFacility() + " 不在 facilities.json(会变成永远种不下)");
            }
            byUse.merge(c.use(), 1, Integer::sum);
            byStage.merge(c.unlockStage(), 1, Integer::sum);
        }
        validateCropTemps(crops);
        // 每阶每季 ≥1(§5.2.1):这一条决定「某季某阶的商店与推荐是不是空列表」
        for (int stage = 1; stage <= GardenConst.FINAL_STAGE; stage++) {
            final int gateStage = stage;
            for (String season : SEASONS) {
                boolean any = crops.stream()
                        .anyMatch(c -> c.unlockStage() == gateStage && c.seasons().contains(season));
                if (!any) {
                    throw new IllegalStateException("garden content 阶段 " + stage + " 的 " + season
                            + " 没有本命作物(玩法稿 §5.2.1:每阶每季 ≥1)");
                }
            }
        }
        // 首封信按季节从 first_pot 里挑(§5.8),每季至少一种,否则冬天开局的第一封信没有种子
        for (String season : SEASONS) {
            boolean any = crops.stream().anyMatch(c -> c.firstPot() && c.seasons().contains(season));
            if (!any) {
                throw new IllegalStateException("garden content " + season + " 没有 first_pot 作物(首封信无所可给)");
            }
        }
        log.info("[garden] crops ok: {} 种,byUse={},byStage={}", crops.size(), byUse, byStage);
    }

    /**
     * 作物耐温区间自检(玩法稿 §8.1):区间必须成序,且落在可信的摄氏度范围内。
     * 未配置不算错——按 hardiness 兜底(NORMAL 5–30 / TOLERANT 2–33 / EXTREME 0–35),
     * 这样新增作物漏写 temp_min_c / temp_max_c 也不会被 0 默认值判成「整片地受冻」。
     */
    private static void validateCropTemps(List<CropDef> crops) {
        int configured = 0;
        for (CropDef c : crops) {
            if (c.tempMinC() != null) {
                configured++;
                if (c.tempMinC() < -30 || c.tempMinC() > 30) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " temp_min_c=" + c.tempMinC()
                            + " 超出可信范围 [-30, 30]");
                }
            }
            if (c.tempMaxC() != null) {
                if (c.tempMaxC() < 0 || c.tempMaxC() > 50) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " temp_max_c=" + c.tempMaxC()
                            + " 超出可信范围 [0, 50]");
                }
            }
            if (c.effectiveTempMinC() >= c.effectiveTempMaxC()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 耐温区间不成立:min="
                        + c.effectiveTempMinC() + " ≥ max=" + c.effectiveTempMaxC());
            }
        }
        log.info("[garden] crop temp ranges ok: {}/{} crops configured", configured, crops.size());
    }

    /**
     * 科属自检(玩法稿 §6.1):每种作物必须有一个可用的科,否则重茬机制对它静默失效
     * (永远不触发衰减的作物等于豁免了「别只种一种」这条规则)。
     */
    private static void validateFamilies(List<CropDef> crops, FamilyDef families) {
        if (families == null || families.families() == null || families.families().isEmpty()) {
            throw new IllegalStateException("garden content 没有科属表(families.json)");
        }
        java.util.Set<String> codes = new java.util.HashSet<>();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (FamilyDef.Family f : families.families()) {
            if (f.code() == null || f.code().isBlank() || f.name() == null || f.name().isBlank()) {
                throw new IllegalStateException("garden content 科属条目缺 code/name:" + f);
            }
            if (!codes.add(f.code())) {
                throw new IllegalStateException("garden content 科属 code 重复:" + f.code());
            }
            if (!names.add(f.name())) {
                throw new IllegalStateException("garden content 科属中文名重复:" + f.name());
            }
        }
        for (CropDef c : crops) {
            if (c.family() == null || c.family().isBlank()) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺 family(重茬判不了)");
            }
            if (!codes.contains(c.family())) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " family=" + c.family()
                        + " 不在 families.json");
            }
        }
        log.info("[garden] families ok: {} 科覆盖 {} 种作物", codes.size(), crops.size());
    }

    /**
     * 网格自检(玩法稿 §6.1):同一场域内 (group,row,col) 必须唯一——重叠坐标会让两块地
     * 互为「同一格」的邻居,邻作效应凭空翻倍;slot_no 也必须 0..n-1 连续(库里的唯一键靠它)。
     */
    private static void validateVenueGrids(List<VenueDef> venues) {
        int total = 0;
        for (VenueDef v : venues) {
            if (v.slots() == null || v.slots().isEmpty()) {
                throw new IllegalStateException("garden content 场域 " + v.code() + " 没有格位");
            }
            java.util.Set<Integer> slots = new java.util.HashSet<>();
            java.util.Set<String> cells = new java.util.HashSet<>();
            for (VenueDef.SlotDef s : v.slots()) {
                if (!slots.add(s.slotNo())) {
                    throw new IllegalStateException("garden content 场域 " + v.code() + " slot_no 重复:" + s.slotNo());
                }
                VenueDef.GridDef g = s.grid();
                if (g == null || g.group() == null || g.group().isBlank()) {
                    throw new IllegalStateException("garden content 场域 " + v.code() + " 格位 " + s.slotNo()
                            + " 缺 grid(间作邻接算不出来)");
                }
                if (!cells.add(g.group() + ":" + g.row() + ":" + g.col())) {
                    throw new IllegalStateException("garden content 场域 " + v.code() + " 网格坐标重叠:"
                            + g.group() + ":" + g.row() + ":" + g.col());
                }
                total++;
            }
            for (int i = 0; i < v.slots().size(); i++) {
                if (!slots.contains(i)) {
                    throw new IllegalStateException("garden content 场域 " + v.code() + " slot_no 不连续,缺 " + i);
                }
            }
        }
        log.info("[garden] venue grids ok: {} 场域 / {} 格位", venues.size(), total);
    }

    /**
     * 变体池自检(玩法稿 §5.3):每种作物都要有池,池里出现的取值必须是登记的取值。
     *
     * <p>位点没有常见取值**不算错**——§5.3.2 的植物学约束里天竺葵只有球 / 垂瓣、绣球只有球 / 绣球、
     * 火龙果只有红皮 / 白心,这些作物就永远不是常见档(档位口径 = 画出来的最高档,见 GardenVariant.roll)。
     * 这里只把它们记成一条清单,方便核对「哪些作物永远不出 100% 档」。
     */
    private static void validateVariants(List<CropDef> crops, VariantDef def) {
        if (def == null || def.slots() == null || def.slots().isEmpty()) {
            throw new IllegalStateException("garden content 没有变体位点(variants.json)");
        }
        java.util.Set<String> slotCodes = new java.util.HashSet<>();
        for (VariantDef.Slot s : def.slots()) {
            if (s.code() == null || s.values() == null || s.values().isEmpty()) {
                throw new IllegalStateException("garden content 变体位点缺取值:" + s.code());
            }
            if (!slotCodes.add(s.code())) {
                throw new IllegalStateException("garden content 变体位点重复:" + s.code());
            }
            java.util.Set<String> valueCodes = new java.util.HashSet<>();
            for (VariantDef.Value v : s.values()) {
                if (!valueCodes.add(v.code())) {
                    throw new IllegalStateException("garden content 变体位点 " + s.code() + " 取值重复:" + v.code());
                }
                if (def.rarityOf(v.rarity()) == null) {
                    throw new IllegalStateException("garden content 变体取值 " + s.code() + "/" + v.code()
                            + " 的稀有度 " + v.rarity() + " 不在 rarity 表里");
                }
            }
        }
        if (def.rarity() == null || def.rarity().isEmpty() || def.totalWeight() <= 0) {
            throw new IllegalStateException("garden content 变体稀有度权重为空");
        }
        int pools = 0;
        java.util.List<String> neverCommon = new java.util.ArrayList<>();
        java.util.List<String> alwaysCommon = new java.util.ArrayList<>();
        for (CropDef c : crops) {
            java.util.Map<String, List<String>> pool = def.pools() == null ? null : def.pools().get(c.code());
            if (pool == null) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 缺变体池");
            }
            boolean any = false;
            for (java.util.Map.Entry<String, List<String>> e : pool.entrySet()) {
                if (!slotCodes.contains(e.getKey())) {
                    throw new IllegalStateException("garden content 作物 " + c.code() + " 变体池含未知位点 " + e.getKey());
                }
                if (e.getValue() == null || e.getValue().isEmpty()) {
                    continue;
                }
                any = true;
                for (String v : e.getValue()) {
                    if (def.value(e.getKey(), v) == null) {
                        throw new IllegalStateException("garden content 作物 " + c.code() + " 变体池 " + e.getKey()
                                + " 含未登记取值 " + v);
                    }
                }
            }
            if (!any) {
                throw new IllegalStateException("garden content 作物 " + c.code() + " 变体池三位点全空");
            }
            if (!GardenVariant.canBeCommon(c, def)) {
                neverCommon.add(c.code());
            }
            if (GardenVariant.COMMON.equals(GardenVariant.maxTier(c, def))) {
                alwaysCommon.add(c.code());
            }
            pools++;
        }
        if (!neverCommon.isEmpty()) {
            log.info("[garden] 变体池:{} 种作物永远不是常见档(池里没有常见取值,设计如此):{}",
                    neverCommon.size(), String.join(",", neverCommon));
        }
        if (!alwaysCommon.isEmpty()) {
            log.info("[garden] 变体池:{} 种作物恒为常见档(池里只有常见取值):{}",
                    alwaysCommon.size(), String.join(",", alwaysCommon));
        }
        log.info("[garden] variants ok: {} 种作物 × {} 位点, 保底每 {} 茬一个少见以上",
                pools, slotCodes.size(), def.guaranteeEvery());
    }

    /**
     * 邻作表自检(玩法稿 §6.1):伴生对 / 固氮 / 化感 / 遮荫里出现的作物码必须真实存在,
     * 否则那条规则永远不生效(内容写错了却静默无感,比启动失败更难查)。
     */
    private static void validateIntercrop(List<CropDef> crops, IntercropDef def) {
        if (def == null) {
            throw new IllegalStateException("garden content 没有邻作表(intercrop.json)");
        }
        java.util.Set<String> codes = crops.stream().map(CropDef::code).collect(Collectors.toSet());
        int rules = 0;
        if (def.companions() != null) {
            for (IntercropDef.Pair p : def.companions()) {
                requireCrop(codes, p.a(), "companions.a");
                requireCrop(codes, p.b(), "companions.b");
                rules++;
            }
        }
        if (def.nitrogenFixers() != null) {
            for (IntercropDef.Code c : def.nitrogenFixers()) {
                requireCrop(codes, c.code(), "nitrogen_fixers");
                rules++;
            }
        }
        if (def.allelopathy() != null) {
            for (IntercropDef.Allelopathy a : def.allelopathy()) {
                requireCrop(codes, a.code(), "allelopathy");
                rules++;
            }
        }
        if (def.shade() != null && def.shade().crops() != null) {
            for (String c : def.shade().crops()) {
                requireCrop(codes, c, "shade.crops");
                rules++;
            }
        }
        log.info("[garden] intercrop ok: {} 条规则,钳制 [{}, {}]",
                rules, def.clampMinBp(), def.clampMaxBp());
    }

    private static void requireCrop(java.util.Set<String> codes, String code, String where) {
        if (code == null || !codes.contains(code)) {
            throw new IllegalStateException("garden content 邻作表 " + where + " 指向不存在的作物:" + code);
        }
    }

    /**
     * 周挑战池自检(tasks.json,layer=WEEKLY):每周从池里轮换取 3 条,所以池要 ≥3 条、
     * 每条必须 window=WEEK 且带条件;order 唯一(轮换顺序即面板顺序)。周挑战不挂在阶段/节气上。
     */
    private static void validateWeekly(List<TaskDef> tasks) {
        List<TaskDef> weekly = tasks.stream().filter(t -> "WEEKLY".equals(t.layer())).toList();
        if (weekly.isEmpty()) {
            log.info("[garden] weekly challenge pool empty (content 未配 WEEKLY)");
            return;
        }
        if (weekly.size() < 3) {
            throw new IllegalStateException("garden content 周挑战池只有 " + weekly.size() + " 条(每周取 3 条,至少配 3 条)");
        }
        java.util.Set<Integer> orders = new java.util.HashSet<>();
        for (TaskDef t : weekly) {
            if (t.condition() == null || !"WEEK".equals(t.condition().window())) {
                throw new IllegalStateException("garden content 周挑战 " + t.code() + " 的 condition.window 必须是 WEEK");
            }
            if (t.stage() != null || t.term() != null) {
                throw new IllegalStateException("garden content 周挑战 " + t.code() + " 不挂阶段/节气(stage/term 必须留空)");
            }
            if (t.order() == null || !orders.add(t.order())) {
                throw new IllegalStateException("garden content 周挑战 " + t.code() + " order 缺失或重复");
            }
            if (t.isAuto()) {
                throw new IllegalStateException("garden content 周挑战 " + t.code() + " 不能是 auto 任务");
            }
        }
        log.info("[garden] weekly challenge pool ok: {} defs, rotation 3/week", weekly.size());
    }

    /**
     * 技能树自检(content/skills.json,玩法稿 §4.2):树码/节点码唯一、前置必须同树存在、
     * prereqMin 只能挂在自己的前置上且 ≥1、层与级数合法、根节点不得有前置。
     * 前置写错会让整条分支永远点不亮(玩家攒了点数学不了),所以启动即拦。
     */
    private static void validateSkills(List<SkillDefs.SkillTreeDef> trees) {
        if (trees == null || trees.isEmpty()) {
            throw new IllegalStateException("garden content 没有技能树(skills.json)");
        }
        Set<String> treeCodes = new HashSet<>();
        for (SkillDefs.SkillTreeDef tree : trees) {
            if (tree.code() == null || tree.code().isBlank()) {
                throw new IllegalStateException("garden content 技能树缺 code");
            }
            if (!treeCodes.add(tree.code())) {
                throw new IllegalStateException("garden content 技能树码重复:" + tree.code());
            }
            List<SkillDefs.SkillNodeDef> nodes = tree.nodes() == null ? List.of() : tree.nodes();
            if (nodes.isEmpty()) {
                throw new IllegalStateException("garden content 技能树 " + tree.code() + " 没有节点");
            }
            Set<String> nodeCodes = new HashSet<>();
            for (SkillDefs.SkillNodeDef node : nodes) {
                if (node.code() == null || node.code().isBlank()) {
                    throw new IllegalStateException("garden content 技能树 " + tree.code() + " 有节点缺 code");
                }
                if (!nodeCodes.add(node.code())) {
                    throw new IllegalStateException("garden content 技能树 " + tree.code() + " 节点码重复:" + node.code());
                }
            }
            for (SkillDefs.SkillNodeDef node : nodes) {
                if (node.tier() < 1 || node.tier() > 5) {
                    throw new IllegalStateException("garden content 技能 " + node.code() + " 层数越界(1–5):" + node.tier());
                }
                if (node.levels() < 1) {
                    throw new IllegalStateException("garden content 技能 " + node.code() + " 级数必须 ≥1");
                }
                if (node.release() == null || node.release().isBlank()) {
                    throw new IllegalStateException("garden content 技能 " + node.code() + " 缺 release 分期");
                }
                List<String> prereq = node.prereq() == null ? List.of() : node.prereq();
                if (node.code().equals(tree.root())) {
                    if (!prereq.isEmpty()) {
                        throw new IllegalStateException("garden content 技能根基点 " + node.code() + " 不能有前置");
                    }
                } else if (prereq.isEmpty()) {
                    throw new IllegalStateException("garden content 技能 " + node.code() + " 不是根基点却没有前置");
                }
                for (String pre : prereq) {
                    if (!nodeCodes.contains(pre)) {
                        throw new IllegalStateException("garden content 技能 " + node.code() + " 的前置 " + pre
                                + " 不在同一棵树 " + tree.code() + " 里");
                    }
                }
                if (node.prereqMin() != null) {
                    for (Map.Entry<String, Integer> e : node.prereqMin().entrySet()) {
                        if (!prereq.contains(e.getKey())) {
                            throw new IllegalStateException("garden content 技能 " + node.code()
                                    + " 的 prereqMin 键 " + e.getKey() + " 不在 prereq 里");
                        }
                        if (e.getValue() == null || e.getValue() < 1) {
                            throw new IllegalStateException("garden content 技能 " + node.code()
                                    + " 的 prereqMin 等级必须 ≥1:" + e.getKey());
                        }
                    }
                }
            }
        }
        log.info("[garden] skills ok: {} trees / {} nodes", trees.size(),
                trees.stream().mapToInt(t -> t.nodes() == null ? 0 : t.nodes().size()).sum());
    }

    /**
     * 定向杂交配方自检(content/hybrids.json,玩法稿 §5.5.2):配方码唯一、双亲存在且互不相同、
     * 双亲阶段按规则表可交、子代存在且阶段不高于双亲上限、成本/继承系数在合理区间。
     * 子代高于双亲 = 跳过解锁阶梯的捷径,内容侧就拦掉。
     */
    private static void validateHybrids(List<CropDef> crops, HybridDef file) {
        if (file == null || file.rules() == null) {
            throw new IllegalStateException("garden content 缺杂交规则(hybrids.json)");
        }
        HybridDef.Rules rules = file.rules();
        if (rules.crossStage() < 0 || rules.maxChildStageOverParent() < 0) {
            throw new IllegalStateException("garden content 杂交规则阶段跨度不能为负");
        }
        if (rules.parentFruit() < 1 || rules.inheritSlotsPerParent() < 0) {
            throw new IllegalStateException("garden content 杂交亲本消耗/可继承位点非法");
        }
        if (rules.hybridPriceBp() < 100) {
            throw new IllegalStateException("garden content 杂交子代卖价系数不得低于 100bp:" + rules.hybridPriceBp());
        }
        Map<String, CropDef> byCode = crops.stream().collect(Collectors.toMap(CropDef::code, Function.identity()));
        List<HybridDef.Recipe> recipes = file.recipes() == null ? List.of() : file.recipes();
        if (recipes.isEmpty()) {
            throw new IllegalStateException("garden content 没有杂交配方(hybrids.json)");
        }
        Set<String> codes = new HashSet<>();
        for (HybridDef.Recipe r : recipes) {
            if (r.code() == null || !r.code().matches("[A-Z][A-Z0-9_]{2,31}")) {
                throw new IllegalStateException("garden content 杂交配方码非法:" + r.code());
            }
            if (!codes.add(r.code())) {
                throw new IllegalStateException("garden content 杂交配方码重复:" + r.code());
            }
            if (r.parents() == null || r.parents().size() != 2) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 必须正好两个亲本");
            }
            CropDef a = byCode.get(r.parents().get(0));
            CropDef b = byCode.get(r.parents().get(1));
            if (a == null || b == null) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 的亲本作物不存在:"
                        + r.parents());
            }
            if (a.code().equals(b.code())) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 的双亲不能是同一种");
            }
            CropDef child = byCode.get(r.child());
            if (child == null) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 的子代作物不存在:" + r.child());
            }
            if (!file.parentsCompatible(a.unlockStage(), b.unlockStage())) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 的双亲阶段不可交("
                        + a.unlockStage() + " × " + b.unlockStage() + ")");
            }
            int maxParent = Math.max(a.unlockStage(), b.unlockStage());
            if (child.unlockStage() > maxParent + rules.maxChildStageOverParent()) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 的子代阶段 " + child.unlockStage()
                        + " 高于双亲上限 " + maxParent + "(不能借杂交跳阶)");
            }
            if (file.coinsOf(r) < 0) {
                throw new IllegalStateException("garden content 杂交配方 " + r.code() + " 成本为负");
            }
        }
        log.info("[garden] hybrids ok: {} recipes, crossStage {}, child ≤ parent+{}, price {}bp",
                recipes.size(), rules.crossStage(), rules.maxChildStageOverParent(), rules.hybridPriceBp());
    }

    /**
     * 性状自检(content/traits.json,第七批)。
     *
     * <p>性状是「同一物种的另一种长相」,所以四条铁律要在启动期守住:
     * <ol>
     *   <li><b>不能变成新条目</b>:码不能与作物 / 品种重名,短码 {@code T-<code>} 不得超过
     *       {@code garden_plot.variant} 的 30 字符;</li>
     *   <li><b>父种必须是基种</b>:性状挂在物种上,不能挂在品种下(否则「品种的性状」会再长出一层);</li>
     *   <li><b>长相只能是池内取值</b>:variant_values 里每个值都必须本来就在父种的变体池里,
     *       否则收获时按位反查会跳过这一位,玩家看到的与配出来的不是一回事;</li>
     *   <li><b>必须配得出来</b>:每个有性状的物种至少要有一条杂交配方以它为子代——否则这条性状
     *       没有任何获得途径(扦插只能复制已有的,不能凭空第一株)。</li>
     * </ol>
     */
    private static void validateTraits(List<CropDef> baseCrops, List<CultivarDef> cultivars, VariantDef variants,
                                       List<TraitDef> traits, HybridDef hybrids) {
        if (traits == null || traits.isEmpty()) {
            return;
        }
        Map<String, CropDef> base = baseCrops.stream()
                .collect(Collectors.toMap(CropDef::code, Function.identity()));
        Set<String> cultivarCodes = cultivars.stream().map(CultivarDef::code).collect(Collectors.toSet());
        Set<String> childSpecies = new HashSet<>();
        if (hybrids != null && hybrids.recipes() != null) {
            for (HybridDef.Recipe r : hybrids.recipes()) {
                if (r.child() != null) {
                    childSpecies.add(r.child());
                }
            }
        }
        Set<String> codes = new HashSet<>();
        Set<String> seenParents = new HashSet<>();
        for (TraitDef t : traits) {
            if (t.code() == null || !CROP_CODE.matcher(t.code()).matches()) {
                throw new IllegalStateException("garden content 性状 code 非法:" + t.code()
                        + "(须 2–20 位大写字母/数字/下划线)");
            }
            if (!codes.add(t.code())) {
                throw new IllegalStateException("garden content 性状 code 重复:" + t.code());
            }
            if (base.containsKey(t.code()) || cultivarCodes.contains(t.code())) {
                throw new IllegalStateException("garden content 性状 " + t.code()
                        + " 与已有作物 / 品种同名:性状不是条目,不能占种层");
            }
            if (t.variantCode().length() > 30) {
                throw new IllegalStateException("garden content 性状短码 " + t.variantCode()
                        + " 超过 30 字符(garden_plot.variant 列宽)");
            }
            if (t.name() == null || t.name().isBlank()) {
                throw new IllegalStateException("garden content 性状 " + t.code() + " 缺中文名");
            }
            if (t.outlet() == null || t.outlet().isBlank()) {
                throw new IllegalStateException("garden content 性状 " + t.code()
                        + " 缺独占出口 outlet(答不出它和父种差在哪,就不该存在)");
            }
            CropDef parent = base.get(t.parent());
            if (parent == null) {
                throw new IllegalStateException("garden content 性状 " + t.code() + " 的父种不存在:" + t.parent());
            }
            if (parent.parentCode() != null) {
                throw new IllegalStateException("garden content 性状 " + t.code() + " 不能挂在品种下:" + t.parent()
                        + "(性状只挂物种)");
            }
            if (t.priceBp() == null || t.priceBp() < 100 || t.priceBp() > 300) {
                throw new IllegalStateException("garden content 性状 " + t.code() + " price_bp=" + t.priceBp()
                        + " 超出可信范围 [100, 300]");
            }
            if (t.fruitPrice() != null && t.fruitPrice() > 0) {
                int expected = Math.round(t.fruitPrice() * 100f / parent.fruitPrice());
                if (expected != t.priceBp()) {
                    throw new IllegalStateException("garden content 性状 " + t.code() + " price_bp=" + t.priceBp()
                            + " 与 fruit_price=" + t.fruitPrice() + " 对不上(按父种 " + parent.fruitPrice()
                            + " 应为 " + expected + ")");
                }
            }
            if (t.variantValues() != null && !t.variantValues().isEmpty()) {
                Map<String, List<String>> pool = variants == null || variants.pools() == null
                        ? null : variants.pools().get(t.parent());
                if (pool == null) {
                    throw new IllegalStateException("garden content 性状 " + t.code() + " 的父种缺变体池:" + t.parent());
                }
                for (Map.Entry<String, List<String>> e : t.variantValues().entrySet()) {
                    List<String> allowed = pool.get(e.getKey());
                    if (allowed == null) {
                        throw new IllegalStateException("garden content 性状 " + t.code() + " 指定的位点 "
                                + e.getKey() + " 不在父种池里");
                    }
                    if (e.getValue() == null || e.getValue().isEmpty()) {
                        throw new IllegalStateException("garden content 性状 " + t.code() + " 位点 " + e.getKey()
                                + " 给了空表(要么删掉这一项,要么给至少一个取值)");
                    }
                    for (String v : e.getValue()) {
                        if (!allowed.contains(v)) {
                            throw new IllegalStateException("garden content 性状 " + t.code() + " 位点 " + e.getKey()
                                    + " 含父种池里没有的取值 " + v + "(性状不能新增形态)");
                        }
                    }
                }
            }
            if (!childSpecies.contains(t.parent())) {
                throw new IllegalStateException("garden content 性状 " + t.code() + " 的物种 " + t.parent()
                        + " 没有任何杂交配方以它为子代——这条性状配不出来(扦插只能复制已有的)");
            }
            seenParents.add(t.parent());
        }
        log.info("[garden] traits ok: {} 条性状 × {} 个物种(不占图鉴种层 / 不进商店,只由杂交与扦插获得)",
                traits.size(), seenParents.size());
    }

    /**
     * 作物状态异常自检(content/anomalies.json,玩法稿 §8.2)。
     * 五条状态是「会病不会死」的软失败:码表写错会让某条判据永远不命中(玩家看不到解法),
     * 数值写反(负向反而加成、正向反而减益)会让手感直接反掉,所以在启动期就拦。
     * 驱虫剂与修枝两条解法参数也在这里核:缺了解法,状态一旦命中就变成死结。
     */
    private static void validateAnomalies(List<CropDef> crops, AnomalyDef.File file) {
        if (file == null || file.states() == null || file.states().isEmpty()) {
            throw new IllegalStateException("garden content 没有作物状态异常(anomalies.json)");
        }
        Set<String> codes = new HashSet<>();
        for (AnomalyDef a : file.states()) {
            if (a.code() == null || !CROP_CODE.matcher(a.code()).matches() || a.code().length() > 20) {
                throw new IllegalStateException("garden content 状态异常 code 非法:" + a.code());
            }
            if (!codes.add(a.code())) {
                throw new IllegalStateException("garden content 状态异常 code 重复:" + a.code());
            }
            if (a.name() == null || a.name().isBlank()) {
                throw new IllegalStateException("garden content 状态异常 " + a.code() + " 缺中文名");
            }
            if (!AnomalyDef.TONE_NEGATIVE.equals(a.tone()) && !AnomalyDef.TONE_POSITIVE.equals(a.tone())) {
                throw new IllegalStateException("garden content 状态异常 " + a.code() + " tone 非法:" + a.tone());
            }
            if (a.growthBp() < 1 || a.growthBp() > 300 || a.yieldBp() < 1 || a.yieldBp() > 300) {
                throw new IllegalStateException("garden content 状态异常 " + a.code()
                        + " growth_bp/yield_bp 超出可信范围 [1, 300]");
            }
            if (a.negative() && a.growthBp() > 100) {
                throw new IllegalStateException("garden content 负向状态 " + a.code() + " 的成长乘子不得 > 100");
            }
            if (!a.negative() && a.growthBp() < 100) {
                throw new IllegalStateException("garden content 正向状态 " + a.code() + " 的成长乘子不得 < 100");
            }
            switch (a.code()) {
                case "ETIOLE" -> require(a.nonClearDays() != null && a.nonClearDays() >= 1
                                && a.sunIdleHours() != null && a.sunIdleHours() >= 1,
                        "ETIOLE 需要 non_clear_days / sun_idle_hours");
                case "SCORCH" -> require(a.tempMaxC() != null, "SCORCH 需要 temp_max_c");
                case "ROOT_ROT" -> require(a.afterRainHours() != null && a.afterRainHours() >= 1,
                        "ROOT_ROT 需要 after_rain_hours");
                case "PEST" -> require(a.tempMinC() != null && a.tempMaxC() != null
                                && a.rainDays() != null && a.rainDays() >= 1,
                        "PEST 需要 temp_min_c / temp_max_c / rain_days");
                case "CHIMERA" -> require(a.durationHours() != null && a.careWithinHours() != null
                                && a.careMin() != null && a.careMin() >= 1,
                        "CHIMERA 需要 duration_hours / care_within_hours / care_min");
                default -> {
                }
            }
        }
        Set<String> cropCodes = crops.stream().map(CropDef::code).collect(Collectors.toSet());
        AnomalyDef.Repellent rep = file.repellent();
        if (rep == null || rep.itemCode() == null || rep.itemCode().isBlank() || rep.clearHours() < 1) {
            throw new IllegalStateException("garden content 驱虫剂配置缺失或 clear_hours < 1");
        }
        if (rep.crop() != null && !cropCodes.contains(rep.crop())) {
            throw new IllegalStateException("garden content 驱虫剂作物不存在:" + rep.crop());
        }
        AnomalyDef.Prune prune = file.prune();
        if (prune == null || prune.clearHoursBase() < 1 || prune.clearHoursPerToolLevel() < 0) {
            throw new IllegalStateException("garden content 修枝配置缺失或小时数非法");
        }
        log.info("[garden] anomalies ok: {} states(负向 {} / 正向 {}),驱虫 {}h,修枝 {}–{}h",
                file.states().size(), file.states().stream().filter(AnomalyDef::negative).count(),
                file.states().stream().filter(a -> !a.negative()).count(),
                rep.clearHours(), prune.clearHours(1), prune.clearHours(5));
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalStateException("garden content " + message);
        }
    }

    /**
     * 工具表自检(content/tools.json,玩法稿 §13):三件工具、等级 1–5、每一步强化都在。
     * 升级链缺一步 = 那级永远升不上去(玩家花钱到 3 级就卡住),所以按 to_level 逐级核对。
     */
    private static void validateTools(List<ToolDef> tools) {
        if (tools == null || tools.isEmpty()) {
            throw new IllegalStateException("garden content 没有任何工具(tools.json)");
        }
        Set<String> codes = new HashSet<>();
        for (ToolDef t : tools) {
            if (t.code() == null || !CROP_CODE.matcher(t.code()).matches() || t.code().length() > 20) {
                throw new IllegalStateException("garden content 工具 code 非法:" + t.code() + "(落 garden_tool.tool_code VARCHAR(20))");
            }
            if (!codes.add(t.code())) {
                throw new IllegalStateException("garden content 工具 code 重复:" + t.code());
            }
            if (t.name() == null || t.name().isBlank()) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " 缺中文名");
            }
            if (!TOOL_EFFECTS.contains(t.effect())) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " effect 非法:" + t.effect());
            }
            if (t.perLevelBp() < 1 || t.perLevelBp() > 50) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " per_level_bp 超出 [1, 50]");
            }
            if (t.maxLevel() < 1 || t.maxLevel() > 5) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " max_level 超出 [1, 5]");
            }
            if (t.unlockStage() < 1 || t.unlockStage() > GardenConst.FINAL_STAGE) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " unlock_stage 超出 1–"
                        + GardenConst.FINAL_STAGE);
            }
            if (t.upgrades() == null || t.upgrades().size() != t.maxLevel()) {
                throw new IllegalStateException("garden content 工具 " + t.code() + " upgrades 条数必须 = max_level("
                        + t.maxLevel() + ")");
            }
            Set<Integer> levels = new HashSet<>();
            for (ToolDef.Upgrade u : t.upgrades()) {
                if (u.toLevel() < 1 || u.toLevel() > t.maxLevel() || !levels.add(u.toLevel())) {
                    throw new IllegalStateException("garden content 工具 " + t.code() + " 升级链 to_level 重复或越界:"
                            + u.toLevel());
                }
                if (u.coins() < 0) {
                    throw new IllegalStateException("garden content 工具 " + t.code() + " 升级园币不能为负");
                }
                if (u.items() != null) {
                    for (Map.Entry<String, Integer> e : u.items().entrySet()) {
                        if (e.getValue() == null || e.getValue() < 1) {
                            throw new IllegalStateException("garden content 工具 " + t.code() + " 升级材料数量非法:"
                                    + e.getKey());
                        }
                    }
                }
            }
        }
        log.info("[garden] tools ok: {} 件,升级链 1–5 级完整", tools.size());
    }

    /**
     * 材料链与食谱自检(content/recipes.json,玩法稿 §14.1/§14.2)。
     * 输入引用的物品码/标签、增益效果码与范围都必须真实存在——写错的输入会让那道菜永远做不出来,
     * 写错的增益会被服务层静默忽略(玩家花了食材却什么都没得到)。
     */
    private static void validateRecipes(List<CropDef> crops, RecipeFile file) {
        if (file == null || file.recipes() == null || file.recipes().isEmpty()) {
            throw new IllegalStateException("garden content 没有食谱(recipes.json)");
        }
        if (file.familyHeirloomCooks() < 1) {
            throw new IllegalStateException("garden content family_heirloom_cooks 必须 ≥1");
        }
        Set<String> cropCodes = crops.stream().map(CropDef::code).collect(Collectors.toSet());
        Set<String> produced = new HashSet<>();
        for (RecipeDef r : concat(file.materials(), file.recipes())) {
            if (r.output() != null && r.output().item() != null) {
                produced.add(r.output().item());
            }
        }
        Set<String> knownItems = new HashSet<>(cropCodes);
        knownItems.addAll(produced);
        Set<String> codes = new HashSet<>();
        for (RecipeDef r : file.materials() == null ? List.<RecipeDef>of() : file.materials()) {
            checkCraftable(r, knownItems, codes, true);
        }
        for (RecipeDef r : file.recipes()) {
            checkCraftable(r, knownItems, codes, false);
        }
        log.info("[garden] recipes ok: {} 材料规则 + {} 道食谱(家传 {} 次),可产物品 {} 种",
                file.materials() == null ? 0 : file.materials().size(), file.recipes().size(),
                file.familyHeirloomCooks(), produced.size());
    }

    private static List<RecipeDef> concat(List<RecipeDef> a, List<RecipeDef> b) {
        List<RecipeDef> out = new java.util.ArrayList<>();
        if (a != null) {
            out.addAll(a);
        }
        if (b != null) {
            out.addAll(b);
        }
        return out;
    }

    private static void checkCraftable(RecipeDef r, Set<String> knownItems, Set<String> codes, boolean material) {
        String where = material ? "材料 " : "食谱 ";
        if (r.code() == null || !CROP_CODE.matcher(r.code()).matches() || r.code().length() > 30) {
            throw new IllegalStateException("garden content " + where + "code 非法:" + r.code()
                    + "(落 garden_buff.buff_code VARCHAR(30))");
        }
        if (!codes.add(r.code())) {
            throw new IllegalStateException("garden content 材料/食谱 code 重复:" + r.code());
        }
        if (r.name() == null || r.name().isBlank()) {
            throw new IllegalStateException("garden content " + where + r.code() + " 缺中文名");
        }
        if (r.inputs() == null || r.inputs().isEmpty()) {
            throw new IllegalStateException("garden content " + where + r.code() + " 没有输入");
        }
        for (RecipeDef.Input in : r.inputs()) {
            if (in.qty() < 1) {
                throw new IllegalStateException("garden content " + where + r.code() + " 输入数量必须 ≥1");
            }
            boolean byItem = in.item() != null && !in.item().isBlank();
            boolean byTag = in.tag() != null && !in.tag().isBlank();
            if (byItem == byTag) {
                throw new IllegalStateException("garden content " + where + r.code() + " 输入必须恰好给 item 或 tag 之一");
            }
            if (byItem && !knownItems.contains(in.item())) {
                throw new IllegalStateException("garden content " + where + r.code() + " 输入物品不存在:" + in.item());
            }
            if (byTag) {
                if (RecipeDef.useOfTag(in.tag()) == null) {
                    throw new IllegalStateException("garden content " + where + r.code() + " 未知类别标签:" + in.tag());
                }
                if (in.maxStage() != null && (in.maxStage() < 1 || in.maxStage() > GardenConst.FINAL_STAGE)) {
                    throw new IllegalStateException("garden content " + where + r.code() + " max_stage 越界:" + in.maxStage());
                }
            }
        }
        if (r.output() != null) {
            if (r.output().item() == null || r.output().item().isBlank() || r.output().qty() < 1) {
                throw new IllegalStateException("garden content " + where + r.code() + " output 不完整");
            }
            if (r.output().itemType() == null || r.output().itemType().isBlank()) {
                throw new IllegalStateException("garden content " + where + r.code() + " output 缺 item_type");
            }
        }
        RecipeDef.Effect e = r.effect();
        if (e == null) {
            throw new IllegalStateException("garden content " + where + r.code() + " 缺 effect(无数值也要写 NONE)");
        }
        if (!BUFF_KINDS.contains(e.kind())) {
            throw new IllegalStateException("garden content " + where + r.code() + " effect.kind 非法:" + e.kind());
        }
        if (e.hours() < 0) {
            throw new IllegalStateException("garden content " + where + r.code() + " effect.hours 不能为负");
        }
        if (e.hasBuff()) {
            if (!"ALL".equals(e.scope()) && !"VENUE".equals(e.scope()) && !"USE".equals(e.scope())) {
                throw new IllegalStateException("garden content " + where + r.code() + " effect.scope 非法:" + e.scope());
            }
            if ("VENUE".equals(e.scope()) && (e.venue() == null || e.venue().isBlank())) {
                throw new IllegalStateException("garden content " + where + r.code() + " scope=VENUE 但没给 venue");
            }
            if ("USE".equals(e.scope()) && !CROP_USES.contains(e.use())) {
                // use 写的是**作物 use**(FOOD / ORNAMENT / MATERIAL),服务层拿它和 crop.use() 直接比;
                // 早先这里按 "USE_" + use 反查标签,于是内容得写 ORNAMENTAL 才能过校验,
                // 但运行时 ORNAMENTAL != ORNAMENT 永远匹配不上——校验与运行对不上就是「吃了不生效」。
                throw new IllegalStateException("garden content " + where + r.code()
                        + " scope=USE 但 use 非法(写作物 use:FOOD/ORNAMENT/MATERIAL):" + e.use());
            }
            if ("COOLDOWN_MIN".equals(e.kind())) {
                if (e.magnitudeMinutes() < 1 || e.magnitudeMinutes() > 600) {
                    throw new IllegalStateException("garden content " + where + r.code()
                            + " COOLDOWN_MIN.minutes 超出 [1, 600]");
                }
            } else if ("FACILITY_BP".equals(e.kind())) {
                // 设施建造折价是**价格乘子**(与 facilities.json 的 fertilize_cost_bp 同向):
                // 75 = 建造费 ×0.75,只许打折不许加价,所以区间是 [1, 100) 而不是加成那套 (100, 150]
                if (e.magnitudeBp() < 1 || e.magnitudeBp() >= 100) {
                    throw new IllegalStateException("garden content " + where + r.code()
                            + " FACILITY_BP.bp 必须在 [1, 100)(价格乘子,75 = 建造费 ×0.75):"
                            + e.magnitudeBp());
                }
            } else if (e.magnitudeBp() <= 100 || e.magnitudeBp() > 150) {
                // 单条增益 ≤ ×1.5(§14.2);≤100 的「加成」没有意义,留着只会让人以为坏了
                throw new IllegalStateException("garden content " + where + r.code() + " effect.bp 必须在 (100, 150]:"
                        + e.magnitudeBp());
            }
        }
    }

    /** 图鉴三层与子帽自检:三层阈值必须成序,子帽不能为负、不能超过总帽 */
    private static void validateCodex(CodexDef def) {
        if (def == null || def.tiers() == null) {
            throw new IllegalStateException("garden content 缺图鉴配置(codex.json)");
        }
        if (!(def.tiers().initial() >= 1 && def.tiers().initial() < def.tiers().familiar()
                && def.tiers().familiar() < def.tiers().manual())) {
            throw new IllegalStateException("garden content 图鉴三层阈值必须成序 1 ≤ 初识 < 熟悉 < 手记");
        }
        if (def.perCropBp() < 1 || def.perVariantBp() < 1 || def.perSetBp() < 1) {
            throw new IllegalStateException("garden content 图鉴每单位加成必须 ≥1bp");
        }
        if (def.cropCapBp() > def.totalCapBp() || def.variantCapBp() > def.totalCapBp()
                || def.setCapBp() > def.totalCapBp()) {
            throw new IllegalStateException("garden content 图鉴子帽不能超过总帽 " + def.totalCapBp());
        }
        if (def.totalCapBp() < 1 || def.totalCapBp() > 3300) {
            throw new IllegalStateException("garden content 图鉴总帽超出 (0, 3300]bp(玩法稿 §4.3 硬顶 +33%)");
        }
        if (def.setRequiresSkill() != null && !def.setRequiresSkill().isBlank()) {
            // 节点码存在性由 skills.json 校验;这里只要非空即可(取法在服务层)
        }
        log.info("[garden] codex ok: tiers {}/{}/{}, caps crop {} / variant {} / set {} / total {}",
                def.tiers().initial(), def.tiers().familiar(), def.tiers().manual(),
                def.cropCapBp(), def.variantCapBp(), def.setCapBp(), def.totalCapBp());
    }

    /** 成就墙自检:成就码必须与 oneTime 同码;里程碑奖励引用的作物必须存在 */
    private static void validateAchievements(List<CropDef> crops, AchievementFile file) {
        if (file == null || file.achievements() == null || file.achievements().isEmpty()) {
            throw new IllegalStateException("garden content 没有成就(achievements.json)");
        }
        Set<String> cropCodes = crops.stream().map(CropDef::code).collect(Collectors.toSet());
        Set<String> codes = new HashSet<>();
        for (AchievementFile.Achievement a : file.achievements()) {
            if (!ONETIME_KEYS.contains(a.code())) {
                throw new IllegalStateException("garden content 成就码 " + a.code()
                        + " 不在 oneTime 的 18 个一次性奖励里(成就只记账,点数口径必须同源)");
            }
            if (!codes.add(a.code())) {
                throw new IllegalStateException("garden content 成就码重复:" + a.code());
            }
            if (a.name() == null || a.name().isBlank() || a.group() == null || a.group().isBlank()) {
                throw new IllegalStateException("garden content 成就 " + a.code() + " 缺组名/名称");
            }
        }
        Set<String> milestoneCodes = new HashSet<>();
        int prevDays = 0;
        for (AchievementFile.Milestone m : file.milestones() == null ? List.<AchievementFile.Milestone>of()
                : file.milestones()) {
            if (m.code() == null || !m.code().startsWith("DAYS_")) {
                throw new IllegalStateException("garden content 里程碑 code 必须以 DAYS_ 开头:" + m.code());
            }
            if (!milestoneCodes.add(m.code())) {
                throw new IllegalStateException("garden content 里程碑 code 重复:" + m.code());
            }
            if (m.days() <= prevDays) {
                throw new IllegalStateException("garden content 里程碑天数必须递增:" + m.code());
            }
            prevDays = m.days();
            if (m.reward() == null) {
                throw new IllegalStateException("garden content 里程碑 " + m.code() + " 缺奖励");
            }
            if ("SEED".equals(m.reward().kind()) && !cropCodes.contains(m.reward().crop())) {
                throw new IllegalStateException("garden content 里程碑 " + m.code() + " 种子奖励作物不存在:"
                        + m.reward().crop());
            }
            if ("ORNAMENT".equals(m.reward().kind())
                    && (m.reward().item() == null || m.reward().item().isBlank())) {
                throw new IllegalStateException("garden content 里程碑 " + m.code() + " 摆设奖励缺 item");
            }
        }
        log.info("[garden] achievements ok: {} 条成就 × {} 组,{} 个里程碑",
                file.achievements().size(),
                file.achievements().stream().map(AchievementFile.Achievement::group).distinct().count(),
                file.milestones() == null ? 0 : file.milestones().size());
    }

    public List<CropDef> crops() {
        return crops;
    }

    public CropDef crop(String code) {
        return code == null ? null : cropByCode.get(code);
    }

    /** 品种层条目(§5.2.2;crops() 里已含解析后的品种视图) */
    public List<CultivarDef> cultivars() {
        return cultivars;
    }

    public CultivarDef cultivar(String code) {
        return code == null ? null : cultivarByCode.get(code);
    }

    /** 品种的父种;非品种返回 null */
    public CropDef parentOf(String cropCode) {
        CultivarDef c = cultivar(cropCode);
        return c == null ? null : crop(c.parent());
    }

    /** 性状层全部条目(第七批;按码序,杂交取「第一条未拥有」时直接用这个顺序) */
    public List<TraitDef> traits() {
        return traits;
    }

    public TraitDef trait(String code) {
        return code == null ? null : traitByCode.get(code);
    }

    /** 某物种的全部性状(按 code 序——杂交「第一条未拥有」的定型顺序以此为准;没有性状返回空表) */
    public List<TraitDef> traitsOf(String speciesCode) {
        if (speciesCode == null) {
            return List.of();
        }
        return traits.stream().filter(t -> speciesCode.equals(t.parent()))
                .sorted(java.util.Comparator.comparing(TraitDef::code)).toList();
    }

    /** 短码是 {@code T-xxx} 时返回对应性状,否则 null(普通三位变体码走 {@link #variant}) */
    public TraitDef traitOfVariant(String variantCode) {
        if (!GardenTrait.is(variantCode)) {
            return null;
        }
        return trait(variantCode.substring(TraitDef.CODE_PREFIX.length()));
    }

    /**
     * 变体短码 → 展示用变体:性状码走 traits 表,普通三位码走变体池反查。
     * 地块 VO / 卖价 / 图鉴三处都必须走这里,别各自 {@code GardenVariant.describe}——
     * 那样性状植株会退回「无变体」,卖价与名字一起丢。
     */
    public GardenVariant.Variant variant(String code) {
        TraitDef t = traitOfVariant(code);
        if (t != null) {
            return GardenTrait.describe(t, variants);
        }
        return GardenVariant.describe(code, variants);
    }

    public List<VenueDef> venues() {
        return venues;
    }

    public VenueDef venue(String code) {
        return code == null ? null : venueByCode.get(code);
    }

    public FacilityDef facility(String code) {
        return code == null ? null : facilityByCode.get(code);
    }

    public List<FacilityDef> facilities() {
        return facilities;
    }

    /** 该阶段可装(已解锁)的设施列表(商店/设施面板用) */
    public List<FacilityDef> unlockedFacilities(int stage) {
        return facilities.stream().filter(f -> f.unlockStage() <= stage).toList();
    }

    /** 设施中文名(地块 VO 回显;未知 code 原样回码,别把 null 甩给前端) */
    public String facilityName(String code) {
        FacilityDef def = facility(code);
        return def == null ? code : def.name();
    }

    /** 科属表(UI 展示「同科连茬」用;变体/邻作的口径说明也在这里) */
    public FamilyDef families() {
        return families;
    }

    public String familyName(String code) {
        return families == null ? code : families.nameOf(code);
    }

    /** 变体三大位点与逐作物取值池(播种 roll 用) */
    public VariantDef variants() {
        return variants;
    }

    /** 邻作规则(播种结算 / 对齐预览用) */
    public IntercropDef intercrop() {
        return intercrop;
    }

    /** 三件工具(玩法稿 §13;等级 0 = 出厂,不建行) */
    public List<ToolDef> tools() {
        return tools;
    }

    public ToolDef tool(String code) {
        return code == null ? null : toolByCode.get(code);
    }

    /** 材料链与食谱整份配置(§14.1/§14.2) */
    public RecipeFile recipes() {
        return recipes;
    }

    /** 图鉴三层阈值与子帽(§4.3;草案数值,改 JSON 不改代码) */
    public CodexDef codex() {
        return codex;
    }

    /** 成就墙与常客里程碑(§15.4/§4.4) */
    public AchievementFile achievements() {
        return achievements;
    }

    /** 定向杂交配方与亲本兼容规则(§5.5.2) */
    public HybridDef hybrids() {
        return hybrids;
    }

    public HybridDef.Recipe hybrid(String code) {
        return code == null ? null : hybridByCode.get(code);
    }

    /** 作物状态异常配置(§8.2 五条状态 + 驱虫剂 / 修枝两条解法参数) */
    public AnomalyDef.File anomalies() {
        return anomalies;
    }

    /** 单条异常定义(判定纯函数按码取参数;未知码 null) */
    public AnomalyDef anomaly(String code) {
        return code == null ? null : anomalyByCode.get(code);
    }

    public MailDef mail() {
        return mail;
    }

    public String contentVersion() {
        return contentVersion;
    }

    /** 当前阶段已解锁的作物(无世界上下文时的保守口径 = GardenConst.WORLD_STAGE) */
    public List<CropDef> unlockedCrops() {
        return unlockedCrops(GardenConst.WORLD_STAGE);
    }

    /**
     * 按世界阶段取已解锁作物(商店列表 / 每日信封种子池 / 旧便签文案共用)。
     * 之前一律按 {@link GardenConst#WORLD_STAGE}=1 取,补到 86 种后阶段 2 以上作物永远进不了商店与信封。
     */
    public List<CropDef> unlockedCrops(int stage) {
        return crops.stream().filter(c -> c.unlockStage() <= stage).toList();
    }

    /** 内容规模(meta 下发,前端不写死 86/110:图鉴 x/N 与任务阈值都按这个数) */
    public Map<String, Object> cropStats() {
        Map<String, Integer> byUse = new TreeMap<>();
        Map<Integer, Integer> byStage = new TreeMap<>();
        for (CropDef c : crops) {
            byUse.merge(c.use(), 1, Integer::sum);
            byStage.merge(c.unlockStage(), 1, Integer::sum);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("crops", crops.size());
        out.put("cultivars", cultivars.size());
        out.put("traits", traits.size());
        out.put("byUse", byUse);
        out.put("byStage", byStage);
        return out;
    }

    /** 24 节气表(轮转/推导见 GardenSolarTerms) */
    public List<SolarTermDef> solarTerms() {
        return solarTerms;
    }

    public List<TaskDef> tasks() {
        return tasks;
    }

    public TaskDef task(String code) {
        return code == null ? null : taskByCode.get(code);
    }

    /** 周挑战池(按 order 排好,轮换直接用 GardenWeek.pick) */
    public List<TaskDef> weeklyPool() {
        return tasks.stream()
                .filter(t -> "WEEKLY".equals(t.layer()))
                .sorted(java.util.Comparator.comparing(t -> t.order() == null ? Integer.MAX_VALUE : t.order()))
                .toList();
    }

    public List<SkillDefs.SkillTreeDef> skillTrees() {
        return skillTrees;
    }

    public SkillDefs.SkillTreeDef skillTree(String code) {
        return code == null ? null : skillTreeByCode.get(code);
    }

    /** 按 treeCode + nodeCode 取节点(键 = 树码/节点码) */
    public SkillDefs.SkillNodeDef skillNode(String treeCode, String nodeCode) {
        return treeCode == null || nodeCode == null ? null : skillNodeByTree.get(treeCode + "/" + nodeCode);
    }

    /**
     * 品种层解析(玩法稿 §5.2.2):把「只写差异」的品种条目展开成完整 CropDef。
     *
     * <p>形态 / 用途 / 科 / 时长 / 产量 / 土壤 / 温度 / 阶段 / 前置设施一律继承父种——
     * 这条是「零新增形态」的代码保证:品种不可能长成别的形状,也不可能绕开父种的阶段闸门。
     * 只允许三处覆写:季节倍率、种子 / 单果价、变体池子集(池在 {@link #mergeCultivarPools} 里收窄)。
     */
    private static List<CropDef> resolveCultivars(List<CropDef> base, List<CultivarDef> cultivars) {
        if (cultivars == null || cultivars.isEmpty()) {
            return base;
        }
        Map<String, CropDef> parentByCode = base.stream()
                .collect(Collectors.toMap(CropDef::code, Function.identity()));
        List<CropDef> out = new java.util.ArrayList<>(base);
        for (CultivarDef c : cultivars) {
            if (c.code() == null || !CROP_CODE.matcher(c.code()).matches()) {
                throw new IllegalStateException("garden content 品种 code 非法:" + c.code()
                        + "(须 2–20 位大写字母/数字/下划线,库列 crop_code 上限 20)");
            }
            if (c.parent() == null || c.parent().isBlank()) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 缺父种 parent");
            }
            CropDef p = parentByCode.get(c.parent());
            if (p == null) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 的父种不存在:" + c.parent());
            }
            if (p.parentCode() != null) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 不能挂在另一个品种下:"
                        + c.parent() + "(品种层只有一层)");
            }
            if (c.name() == null || c.name().isBlank()) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 缺中文名");
            }
            if (c.outlet() == null || c.outlet().isBlank()) {
                throw new IllegalStateException("garden content 品种 " + c.code()
                        + " 缺独占出口 outlet(§5.2.2 准入条件:答不出为什么种它就不该存在)");
            }
            int seed = c.seedPrice() == null ? p.seedPrice() : c.seedPrice();
            int fruit = c.fruitPrice() == null ? p.fruitPrice() : c.fruitPrice();
            checkCultivarPrice(c.code(), "seed_price", seed, p.seedPrice());
            checkCultivarPrice(c.code(), "fruit_price", fruit, p.fruitPrice());
            double sm = c.seasonMult() == null ? p.seasonMult() : c.seasonMult();
            double off = c.offSeasonMult() == null ? p.offSeasonMult() : c.offSeasonMult();
            if (Math.round(sm * 100) < 20 || Math.round(sm * 100) > 300) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " season_mult=" + sm
                        + " 超出可信范围 [0.20, 3.00]");
            }
            if (Math.round(off * 100) < 10 || Math.round(off * 100) > 200) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " off_season_mult=" + off
                        + " 超出可信范围 [0.10, 2.00]");
            }
            out.add(new CropDef(c.code(), c.name(), p.use(), p.form(), p.unlockStage(),
                    p.durationHours(), p.yieldMin(), p.yieldMax(), seed, fruit,
                    p.seasons(), sm, off, p.soilPreference(), p.soilCompatible(),
                    p.hardiness(), p.tempMinC(), p.tempMaxC(), false, c.outlet(),
                    p.requiresFacility(), c.code(), p.family()));
        }
        return List.copyOf(out);
    }

    /** 品种售价只能围绕父种小幅偏移:太便宜等于白送、太贵会把父种变成摆设 */
    private static void checkCultivarPrice(String code, String field, int value, int parent) {
        if (value < 1) {
            throw new IllegalStateException("garden content 品种 " + code + " " + field + " 必须为正");
        }
        long min = parent * 50L / 100L;
        long max = parent * 300L / 100L;
        if (value < min || value > max) {
            throw new IllegalStateException("garden content 品种 " + code + " " + field + "=" + value
                    + " 超出父种(=" + parent + ")的 [50%, 300%] 区间");
        }
    }

    /**
     * 品种变体池(§5.3.2):默认完整继承父种池;声明 variant_values 的位点按「父种池 ∩ 允许取值」收窄。
     * 池里出现的取值必须本来就存在于父种池——否则等于凭空新增形态,违背 §5.2.2 的零新增形态。
     */
    private static VariantDef mergeCultivarPools(VariantDef def, List<CultivarDef> cultivars) {
        if (cultivars == null || cultivars.isEmpty() || def.pools() == null) {
            return def;
        }
        Map<String, Map<String, List<String>>> pools = new LinkedHashMap<>(def.pools());
        for (CultivarDef c : cultivars) {
            Map<String, List<String>> parent = def.pools().get(c.parent());
            if (parent == null) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 的父种缺变体池:" + c.parent());
            }
            Map<String, List<String>> filtered = new LinkedHashMap<>();
            boolean any = false;
            for (Map.Entry<String, List<String>> e : parent.entrySet()) {
                List<String> pool = e.getValue() == null ? List.of() : e.getValue();
                List<String> narrowed = pool;
                if (c.variantValues() != null && c.variantValues().containsKey(e.getKey())) {
                    List<String> allowed = c.variantValues().get(e.getKey());
                    if (allowed == null || allowed.isEmpty()) {
                        throw new IllegalStateException("garden content 品种 " + c.code() + " 变体池 " + e.getKey()
                                + " 收窄成空表(要么删掉这一项,要么给至少一个取值)");
                    }
                    for (String v : allowed) {
                        if (!pool.contains(v)) {
                            throw new IllegalStateException("garden content 品种 " + c.code() + " 变体池 " + e.getKey()
                                    + " 含父种池里没有的取值 " + v + "(品种不能新增形态)");
                        }
                    }
                    narrowed = List.copyOf(allowed);
                }
                if (!narrowed.isEmpty()) {
                    any = true;
                }
                filtered.put(e.getKey(), narrowed);
            }
            if (c.variantValues() != null) {
                for (String slot : c.variantValues().keySet()) {
                    if (!parent.containsKey(slot)) {
                        throw new IllegalStateException("garden content 品种 " + c.code() + " 指定的位点 "
                                + slot + " 不在父种池里");
                    }
                }
            }
            if (!any) {
                throw new IllegalStateException("garden content 品种 " + c.code() + " 变体池三位点全空");
            }
            pools.put(c.code(), filtered);
        }
        return new VariantDef(def.slots(), def.rarity(), def.guaranteeEvery(),
                java.util.Collections.unmodifiableMap(pools));
    }

    /** sha256 十六进制(64 字符) */
    private String computeVersion() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            List<String> names = List.of("achievements.json", "codex.json", "crops.json", "cultivars.json",
                    "facilities.json", "families.json", "hybrids.json", "intercrop.json", "mail.json",
                    "recipes.json", "solar_terms.json", "skills.json", "tasks.json",
                    "tools.json", "traits.json", "variants.json", "venues.json");
            for (String name : names.stream().sorted().toList()) {
                byte[] bytes;
                try (var in = new ClassPathResource("content/garden/" + name).getInputStream()) {
                    bytes = in.readAllBytes();
                }
                digest.update(name.getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("content_version 计算失败", e);
        }
    }
}
