package com.ihomy.homestead.content;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 星野观测和路线连法。两条走向共用观测记录，解读时选定一条。 */
public final class HomesteadStarRoutes {
    public static final String SKILL = "STARGAZING";
    public static final String GEM_SKILL = "GEMCUTTING";

    private static final List<Sky> SKIES = List.of(
            new Sky("OBSERVE_WILD", "STAR_WILD_LOG", "山野", "Wilds", 1, 24, 28),
            new Sky("OBSERVE_CRAFT", "STAR_CRAFT_LOG", "百工", "Workshops", 13, 36, 70),
            new Sky("OBSERVE_TRAVEL", "STAR_TRAVEL_LOG", "远行", "Journeys", 37, 54, 266));

    private static final List<Route> ROUTES = List.of(
            new Route("HILLSIDE", SKIES.get(0), "坡林旧径", "Hillside Trail", "林梢", "Treetop", "霜松", "Frost Pine", 1,
                    "STAR_HILLSIDE_MAP", null, 0, "PINE_TWIG", 3, 0, "HILL_PATH", 0, "SCOUT"),
            new Route("WETLAND", SKIES.get(0), "河湾浅滩", "River Bend", "林梢", "Treetop", "水纹", "Ripple", 13,
                    "STAR_WETLAND_MAP", null, 0, "RIVER_CLAM", 3, 0, "CREEK_VALLEY", 0, "SCOUT"),
            new Route("WORKSHOP", SKIES.get(1), "灯下工坊", "Lamplit Workshop", "炉星", "Hearth", "砧声", "Anvil", 13,
                    "STAR_WORKSHOP_MAP", "PINE_TWIG", 2, "WHETSTONE", 2, 0, "HILL_PATH", 2, "TRAP"),
            new Route("VEIN", SKIES.get(1), "石罅回响", "Echoing Vein", "炉星", "Hearth", "石罅", "Fissure", 25,
                    "STAR_VEIN_MAP", "PINE_TWIG", 2, "BLUESTONE", 3, 0, "PINE_RIDGE", 4, "SCOUT"),
            new Route("FERRY", SKIES.get(2), "渡口灯火", "Ferry Lantern", "渡口", "Ferry", "灯火", "Lantern", 37,
                    "STAR_FERRY_MAP", "STREAM_FISH", 2, "RIVER_CRAB", 2, 4, "CREEK_VALLEY", 2, "TRAP"),
            new Route("PEAK", SKIES.get(2), "险峰晴迹", "High Pass", "渡口", "Ferry", "险峰", "Summit", 50,
                    "STAR_PEAK_MAP", "IRON_ORE", 2, "QUARTZ", 3, 0, "MIST_CLIFF", 3, "FIGHT"));

    private HomesteadStarRoutes() {
    }

    public static List<Route> routes() {
        return ROUTES;
    }

    public static Route find(String code) {
        return ROUTES.stream().filter(route -> route.code().equals(code)).findFirst().orElse(null);
    }

    public static List<SkillDef> appendSkills(List<SkillDef> existing) {
        List<SkillDef> result = new ArrayList<>();
        for (SkillDef skill : existing) {
            result.add(switch (skill.code()) {
                case "TRADE" -> renamed(skill, "交易", "Trade", "定向换物，或为出售的货物议价。", "Barter for supplies or negotiate a sale.");
                case "ENHANCE" -> renamed(skill, "整备", "Gear Care", "强化、修复和拆解院中的器物。", "Enhance, repair and salvage equipment.");
                default -> skill;
            });
        }
        result.add(new SkillDef(SKILL, "观星", "Stargazing", SkillDef.KIND_SERVICE, "✦",
                "观测星野，选一条路线寻访。", "Observe a star field and set out along a route.", "service", null, 195));
        result.add(new SkillDef(GEM_SKILL, "琢石", "Gemcutting", SkillDef.KIND_SERVICE, "◇",
                "切磨宝石，或把同族低阶宝石合阶。", "Cut gems and combine lower-tier gems of the same family.", "service", null, 196));
        return List.copyOf(result);
    }

    private static SkillDef renamed(SkillDef skill, String name, String nameEn, String desc, String descEn) {
        return new SkillDef(skill.code(), name, nameEn, skill.kind(), skill.icon(), desc, descEn,
                skill.group(), skill.line(), skill.sort());
    }

    public static List<ItemDef> items() {
        List<ItemDef> items = new ArrayList<>();
        for (Sky sky : SKIES) {
            items.add(supply(sky.recordItem(), sky.name() + "观测录", sky.nameEn() + " observation log", "在观星台解读。"));
        }
        for (Route route : ROUTES) {
            items.add(supply(route.mapItem(), route.name() + "星图", route.nameEn() + " star chart", "用来寻访这条星图路线。"));
        }
        items.add(new ItemDef("ESSENCE_" + SKILL, "观星精华", "Stargazing essence",
                ItemDef.CAT_MATERIAL, 80L, null, null, null, null, "观测时获得。", false, null, null));
        items.add(new ItemDef("ESSENCE_" + GEM_SKILL, "琢石精华", "Gemcutting essence",
                ItemDef.CAT_MATERIAL, 80L, null, null, null, null, "切磨或合阶时获得。", false, null, null));
        return List.copyOf(items);
    }

    private static ItemDef supply(String code, String name, String nameEn, String uses) {
        return new ItemDef(code, name, nameEn, ItemDef.CAT_MATERIAL, 0L, null, null, null, null,
                uses, false, null, null);
    }

    static boolean observation(ActionDef action) {
        return SKILL.equals(action.skill()) && action.yields().stream().allMatch(out ->
                SKIES.stream().anyMatch(sky -> sky.recordItem().equals(out.item()) && sky.level() <= action.level()));
    }

    public static List<ActionDef> actions() {
        return SKIES.stream().map(sky -> new ActionDef(sky.action(), SKILL,
                "观测" + sky.name(), "Observe " + sky.nameEn(), sky.level(), sky.seconds(), sky.xp(),
                List.of(), List.of(ActionDef.ItemAmount.of(sky.recordItem(), 1L)),
                null, List.of(), null, null, null, 0)).toList();
    }

    public static List<ToolDef> appendTools(List<ToolDef> existing) {
        List<ToolDef> tools = new ArrayList<>(existing);
        tools.add(tool(existing, "T_CONVERT", SKILL, "观星镜", "Star telescope", List.of(
                new ToolDef.ToolEffect("SPEED", 400, 1), new ToolDef.ToolEffect("XP", 150, 1))));
        tools.add(tool(existing, "T_ENHANCE", GEM_SKILL, "琢石轮", "Lapidary wheel", List.of(
                new ToolDef.ToolEffect("SPEED", 400, 1), new ToolDef.ToolEffect("SAVE", 150, 4))));
        return List.copyOf(tools);
    }

    private static ToolDef tool(List<ToolDef> existing, String template, String skill, String name, String nameEn,
                                List<ToolDef.ToolEffect> effects) {
        ToolDef base = existing.stream().filter(tool -> template.equals(tool.code())).findFirst().orElseThrow();
        return new ToolDef("T_" + skill, null, skill, "SMITH", name,
                java.util.Collections.nCopies(base.steps().size(), name), nameEn,
                java.util.Collections.nCopies(base.steps().size(), nameEn), null, null,
                base.requireLevel(), effects, base.steps());
    }

    public static QuestDef.QuestsFile appendWeekly(QuestDef.QuestsFile quests) {
        if (quests == null || quests.weekly() == null) return quests;
        var old = quests.weekly();
        var targets = new ArrayList<>(old.skills().stream()
                .filter(row -> !HomesteadContent.RETIRED_SKILLS.contains(row.skill())).toList());
        targets.add(new QuestDef.WeeklyTarget(SKILL, 30, 600, null));
        targets.add(new QuestDef.WeeklyTarget(GEM_SKILL, 20, 600, null));
        return new QuestDef.QuestsFile(quests.board(), quests.templates(), quests.exchange(), quests.visitor(),
                new QuestDef.Weekly(old.crystal(), targets), quests.giftPool());
    }

    public static Set<String> providedItemCodes() {
        Set<String> codes = new LinkedHashSet<>();
        SKIES.forEach(sky -> codes.add(sky.recordItem()));
        ROUTES.forEach(route -> codes.add(route.mapItem()));
        return Set.copyOf(codes);
    }

    public record Sky(String action, String recordItem, String name, String nameEn, int level, int seconds, int xp) {}

    public record Route(String code, Sky sky, String name, String nameEn, String anchor, String anchorEn,
                        String star, String starEn, int level,
                        String mapItem, String supplyItem, int supplyQty, String rewardItem, int rewardQty,
                        int blueprintTier, String region, int eventIndex, String eventKind) {}
}
