package com.ihomy.garden.content;

import com.ihomy.garden.GardenConst;
import com.ihomy.garden.core.GardenSeason;
import com.ihomy.garden.core.GardenSolarTerms;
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
        try {
            this.crops = load(mapper, "crops.json", CropsFile.class).crops();
            this.venues = load(mapper, "venues.json", VenuesFile.class).venues();
            this.facilities = load(mapper, "facilities.json", FacilitiesFile.class).facilities();
            this.mail = load(mapper, "mail.json", MailDef.class);
            this.solarTerms = load(mapper, "solar_terms.json", TermsFile.class).terms();
            this.tasks = load(mapper, "tasks.json", TasksFile.class).tasks();
            this.skillTrees = load(mapper, "skills.json", SkillDefs.SkillFile.class).trees();
            this.families = load(mapper, "families.json", FamilyDef.class);
            this.variants = load(mapper, "variants.json", VariantDef.class);
            this.intercrop = load(mapper, "intercrop.json", IntercropDef.class);
            this.tools = load(mapper, "tools.json", ToolsFile.class).tools();
            this.recipes = load(mapper, "recipes.json", RecipeFile.class);
            this.codex = load(mapper, "codex.json", CodexDef.class);
            this.achievements = load(mapper, "achievements.json", AchievementFile.class);
        } catch (Exception e) {
            throw new IllegalStateException("garden content 加载失败:检查 resources/content/garden/*.json", e);
        }
        GardenSolarTerms.validate(solarTerms);
        validateTaskTitles(tasks);
        validateFacilities(facilities);
        this.facilityByCode = facilities.stream()
                .collect(Collectors.toUnmodifiableMap(FacilityDef::code, Function.identity()));
        validateCrops(crops, facilityByCode.keySet());
        validateFamilies(crops, families);
        validateVenueGrids(venues);
        validateVariants(crops, variants);
        validateIntercrop(crops, intercrop);
        validateWeekly(tasks);
        validateTools(tools);
        validateRecipes(crops, recipes);
        validateCodex(codex);
        validateAchievements(crops, achievements);
        this.toolByCode = tools.stream().collect(Collectors.toUnmodifiableMap(ToolDef::code, Function.identity()));
        this.cropByCode = crops.stream().collect(Collectors.toUnmodifiableMap(CropDef::code, Function.identity()));
        this.venueByCode = venues.stream().collect(Collectors.toUnmodifiableMap(VenueDef::code, Function.identity()));
        this.taskByCode = tasks.stream().collect(Collectors.toUnmodifiableMap(TaskDef::code, Function.identity()));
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
        log.info("[garden] content loaded: {} crops, {} venues, {} facilities, {} terms, {} tasks, {} skill trees, "
                        + "{} families, {} variant pools, {} tools, {} recipes, {} achievements, content_version={}",
                crops.size(), venues.size(), facilities.size(), solarTerms.size(), tasks.size(), skillTrees.size(),
                families.families() == null ? 0 : families.families().size(),
                variants.pools() == null ? 0 : variants.pools().size(),
                tools.size(), recipes.recipes() == null ? 0 : recipes.recipes().size(),
                achievements.achievements() == null ? 0 : achievements.achievements().size(), contentVersion);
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

    /** sha256 十六进制(64 字符) */
    private String computeVersion() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            List<String> names = List.of("achievements.json", "codex.json", "crops.json", "facilities.json",
                    "families.json", "intercrop.json", "mail.json", "recipes.json", "solar_terms.json",
                    "skills.json", "tasks.json", "tools.json", "variants.json", "venues.json");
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
