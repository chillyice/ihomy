package com.ihomy.homestead.core;

import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.HomesteadContent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static com.ihomy.homestead.content.CombatStat.*;

/** 山海奇境。选路、物资、图样和战绩都按玩家累计，不改变常规山场的怪物池。 */
public final class HomesteadWild {
    private HomesteadWild() {}

    public record Route(int id, int tier, int fee, int hpBp, int attackBp, String name, String nameEn, String story, String storyEn,
                        String intro, String introEn, String risk, String riskEn, String cleared, String clearedEn,
                        List<String> areas) {
        public List<Integer> path(String branch) {
            require("A".equals(branch) || "B".equals(branch), "请选择一条岔路");
            return List.of(id * 4 + ("B".equals(branch) ? 1 : 0), id * 4 + 2, id * 4 + 3);
        }

        public String code(String branch) { return "WILD_" + id + "_" + branch; }
        public String scoutKey() { return "WILD_SCOUT_" + id; }
        public String clearKey(String branch) { return code(branch) + "_CLEAR"; }
    }

    /** 五站远行按地图独立存进度。每次仅结算一站，补给、铜板和战斗序号由同一个存档锁保护。 */
    public record Leg(int foe, int fee, int strength, Map<String, Long> cost, int patternPpm, List<String> patterns) {
        public List<String> learn(Map<String, String> learned, long draw) {
            return HomesteadFinds.learn(learned, patterns, "WILD", draw, patternPpm);
        }
    }
    public record Trek(boolean open, int stage, int risks, int completed, String care, Leg safe, Leg bold) {
        public Leg leg(String branch) {
            require("A".equals(branch) || "B".equals(branch), "请选择一条岔路");
            return "A".equals(branch) ? safe : bold;
        }
    }

    private static String trekKey(Route route) { return "WILD_TREK_" + route.id() + "_"; }

    public static Trek trek(Route route, Map<String, Integer> progress) {
        String key = trekKey(route);
        int stage = progress.getOrDefault(key + "STAGE", 0);
        boolean open = progress.getOrDefault(route.clearKey("A"), 0) > 0 || progress.getOrDefault(route.clearKey("B"), 0) > 0;
        int risks = progress.getOrDefault(key + "RISK", 0);
        return new Trek(open, stage, risks, progress.getOrDefault(key + "DONE", 0),
                "P2_WOOD_T" + route.tier() + "_CARE_ITEM",
                leg(route, stage, false, risks, progress), leg(route, stage, true, risks + 1, progress));
    }

    // 远行不改写三连战通关记录。最后一张图样仍需走通本地两条支路。
    private static List<String> bossPool(Route route, Map<String, Integer> progress) {
        int boss = 4 * route.id() + 3;
        boolean both = progress.getOrDefault(route.clearKey("A"), 0) > 0 && progress.getOrDefault(route.clearKey("B"), 0) > 0;
        return both ? List.of(blueprint(boss - 1), blueprint(boss)) : List.of(blueprint(boss - 1));
    }

    private static Leg leg(Route route, int stage, boolean bold, int risks, Map<String, Integer> progress) {
        int base = 4 * route.id();
        int foe = base + switch (stage) {
            case 0 -> bold ? 1 : 0;
            case 1 -> bold ? 0 : 1;
            case 2 -> 2;
            case 3 -> bold ? 2 : 0;
            default -> 3;
        };
        String tier = "_T" + route.tier();
        String item = switch (stage) {
            case 0, 4 -> (bold ? "DRINK" : "FOOD") + tier + "_1";
            case 1 -> (bold ? "STONE" : "WOOD") + tier + "_FIELD_ITEM";
            case 2 -> (bold ? "RANCH" : "FORAGE") + tier + "_FIELD_ITEM";
            default -> (bold ? "FARM" : "FISHING") + tier + "_FIELD_ITEM";
        };
        int rate = stage < 4 ? HomesteadFinds.PATTERN : risks >= 3 ? HomesteadFinds.MAX_PPM : HomesteadFinds.SPECIAL;
        return new Leg(foe, (route.fee() + 2) / 3, 110 + stage * 10 + (bold ? 35 : 0),
                Map.of("P2_" + item, stage == 4 ? 3L : 1L), rate,
                stage == 4 ? bossPool(route, progress) : List.of(blueprint(foe)));
    }

    public static void finishLeg(Route route, String branch, Map<String, Integer> progress, Map<String, Long> loot) {
        Trek trek = trek(route, progress);
        require(trek.open(), "先走通本地一条奇境路线");
        Leg leg = trek.leg(branch);
        String key = trekKey(route);
        boolean bold = "B".equals(branch);
        int risks = trek.risks() + (bold ? 1 : 0);
        progress.merge("WILD_WINS_" + leg.foe(), 1, Math::addExact);
        loot.merge(drop(leg.foe()), bold ? 2L : 1L, Long::sum);
        if (trek.stage() < 4) {
            progress.put(key + "STAGE", trek.stage() + 1);
            progress.put(key + "RISK", risks);
            return;
        }
        progress.remove(key + "STAGE");
        progress.remove(key + "RISK");
        progress.merge(key + "DONE", 1, Math::addExact);
        // 五站都计入结局，防止只在最后一站换路领取冒险奖励。
        if (risks >= 3) loot.merge(drop(leg.foe()), 3L, Long::sum);
        else loot.merge(trek.care(), 3L, Long::sum);
    }

    public static final List<Route> ROUTES = List.of(
            new Route(0, 1, 5, 32_000, 15_000, "风铃竹海", "Chimewood",
                    "村里的风铃一夜失声。跟着竹梢上逆风摇动的红绳，去找给山谷报晓的鹿。",
                    "Every wind bell fell silent overnight. Follow the red cords that flutter against the wind to the stag that wakes the valley.",
                    "循铃借风", "Follow the chimes", "破笋闯林", "Cut through the grove",
                    "鹿角抖落最后一片叶，山下的孩子第一次听见自己的风铃。", "One last leaf falls from the antlers. A child below hears her bell for the first time.",
                    List.of("HILL_PATH", "PINE_RIDGE", "BAMBOO_HOLLOW")),
            new Route(1, 4, 240, 110_000, 60_000, "瓷火窑", "Kiln of Many Faces",
                    "窑火烧了七天七夜。新出窑的面具开口说话，求你找回匠人藏在火里的那张脸。",
                    "The kiln has burned for seven nights. Fresh masks whisper of a potter who hid his face in the fire.",
                    "拾炭认印", "Trace the embers", "踏釉入窑", "Cross the glaze",
                    "万千瓷面只剩一张笑脸。窑口熄火，师傅抱着头一件没裂的茶盏回了家。", "A single smiling mask remains. The potter carries his first uncracked teacup home.",
                    List.of("MIST_CLIFF", "OLD_MINE")),
            new Route(2, 7, 735, 140_000, 110_000, "沉月水市", "Drowned Moon Market",
                    "市集只在水下开张。摆渡人递来半张船票，另一半在龙女守着的月影里。",
                    "This market opens beneath the waves. The ferryman hands you half a ticket. The dragon queen guards its reflection.",
                    "灯渡浅滩", "Lantern shallows", "潜入珠湾", "Dive for pearls",
                    "两半船票拼成一轮圆月。停了百年的渡船重新响起叫卖声。", "The ticket becomes a full moon. After a century of silence, sellers call from the ferry again.",
                    List.of("CREEK_VALLEY", "SNOW_RIDGE", "FROST_CAVE")),
            new Route(3, 9, 1215, 200_000, 190_000, "失时星台", "The Lost Hour",
                    "守夜人每晚都要多过一个时辰。星盘倒转之前，找出那颗不肯落下的星。",
                    "The watchkeeper lives an extra hour each night. Find the star that will not set before the dial turns back.",
                    "寻光校时", "Follow the glow", "登鸦栈道", "Raven walk",
                    "晨钟终于准时响起。守夜人收好漏刻，赶上了和家人约好的早饭。", "The dawn bell sounds on time. The watchkeeper puts away the clock and makes it home for breakfast.",
                    List.of("SECRET_REALM", "SKY_PEAK")));

    public record Style(String code, String name, String nameEn, String gear, String gearEn, String art, String artEn,
                        List<String> supplySkills, String food, String foodEn, String foodEffect, String foodEffectEn,
                        CombatStat stat, int bp, Map<String, Long> cost) {
        public String stockKey() { return "WILD_FOOD_" + code; }

        public boolean gearReady(HomesteadDuel.Loadout worn, Set<String> equipped) {
            int start = STYLES.indexOf(this) * 4;
            if (IntStream.range(start, start + 4).anyMatch(i -> equipped.contains("WILD_GEAR_" + i))) return true;
            return switch (code) {
                case "GALE" -> worn.stat(ATK_SPEED) > 0 || worn.stat(CRIT) > 0;
                case "BULWARK" -> worn.stat(BLOCK) > 0 || worn.stat(REFLECT) > 0 || worn.stat(DEF) > 0;
                case "EMBER" -> worn.stat(ATK_MAGIC) > 0 || worn.stat(SKILL_DMG) > 0 || worn.stat(CDR) > 0;
                case "TIDE" -> worn.stat(HEAL_BONUS) > 0 || worn.stat(LIFESTEAL) > 0 || worn.stat(HP_REGEN) > 0;
                default -> false;
            };
        }

        public boolean artReady(List<BattleSkillDef> slots) {
            return slots.stream().anyMatch(skill -> switch (code) {
                case "GALE" -> "RANGED".equals(skill.school()) || "COMMON_GALE".equals(skill.code()) || "COMMON_FURY".equals(skill.code());
                case "BULWARK" -> "DEFENSE".equals(skill.school()) || "COMMON_BULWARK".equals(skill.code());
                case "EMBER" -> "ATTACK".equals(skill.type()) && skill.mp() > 0;
                case "TIDE" -> "HEAL".equals(skill.type()) || "RESTORE".equals(skill.type());
                default -> false;
            });
        }

        public boolean matches(HomesteadTrail.Supply supply) {
            return supply != null && supply.charges() > 0 && supplySkills.contains(supply.skill());
        }

        public int links(boolean gear, boolean art, boolean meal, HomesteadTrail.Supply supply, boolean boss) {
            return (gear ? 1 : 0) + (art ? 1 : 0) + (meal ? 1 : 0)
                    + (matches(supply) && (boss || !supply.bossOnly()) ? 1 : 0);
        }

        public HomesteadDuel.Loadout dine(HomesteadDuel.Loadout loadout) {
            int[] stats = loadout.gearStats().clone();
            stats[stat.ordinal()] += bp;
            return new HomesteadDuel.Loadout(loadout.weapon(), stats, loadout.professions(), loadout.arts());
        }
    }

    private static Map<String, Long> menu(int meal, int drink) {
        return Map.of("P2_FOOD_T1_" + meal, 1L, "P2_DRINK_T1_" + drink, 1L);
    }

    public static final List<Style> STYLES = List.of(
            new Style("GALE", "追风连击", "Gale Rush", "竹海装备或装备提供攻速、暴击", "Chimewood gear, attack speed or critical chance",
                    "远程招式、疾风步或战意", "Ranged skill, Gale Step or Battle Fury", List.of("WOOD", "FISHING"),
                    "风行薄饼", "Windrunner Crisps", "攻速 +8%", "Attack speed +8%", ATK_SPEED, 800, menu(1, 1)),
            new Style("BULWARK", "磐阵回锋", "Stone Reprisal", "瓷窑装备或装备提供防御、格挡、反伤", "Kiln gear, defense, block or reflect",
                    "防护招式或铁壁", "Defense skill or Iron Wall", List.of("STONE", "RANCH"),
                    "厚釉鱼饼", "Glazed Fish Cakes", "格挡 +8%", "Block +8%", BLOCK, 800, menu(2, 2)),
            new Style("EMBER", "叠火鸣印", "Ember Seals", "水市装备或装备提供法攻、技能伤害、冷却缩减", "Market gear, magic attack, skill damage or cooldown reduction",
                    "消耗法力的直接攻击招式", "Direct attack skill that costs mana", List.of("FORAGE", "FARM"),
                    "焙莓酿饼", "Toasted Berry Cakes", "技能伤害 +12%", "Skill damage +12%", SKILL_DMG, 1200, menu(1, 2)),
            new Style("TIDE", "听潮回春", "Renewing Tide", "星台装备或装备提供治疗、吸血、体力回复", "Observatory gear, healing, lifesteal or HP regeneration",
                    "恢复体力或法力的招式", "A healing or mana restoration skill", List.of("RANCH", "FISHING"),
                    "溪鲜朝食", "Streamside Breakfast", "吸血 +4%", "Lifesteal +4%", LIFESTEAL, 400, menu(2, 1)));

    public static Route route(int id) {
        require(id >= 0 && id < ROUTES.size(), "未知的奇境");
        return ROUTES.get(id);
    }

    public static Style style(String code) {
        return STYLES.stream().filter(s -> s.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的流派"));
    }

    public static int version(Map<String, Integer> progress) { return progress.getOrDefault("WILD_REV", 0); }
    public static void touch(Map<String, Integer> progress) { progress.put("WILD_REV", Math.incrementExact(version(progress))); }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }

    /** 探路与战斗分开。每次探险至少通过一个事件，才算找到这片奇境的路。 */
    public static boolean scout(Map<String, Integer> progress, String region, int passed) {
        if (passed < 1) return false;
        for (var route : ROUTES) {
            if (!route.areas().contains(region) || progress.getOrDefault(route.scoutKey(), 0) >= 9) continue;
            progress.merge(route.scoutKey(), 1, Integer::sum);
            touch(progress);
            return true;
        }
        return false;
    }

    public record Exchange(String skill, Map<String, Long> cost, Map<String, Long> reward) {}
    private record Conversion(String skill, String family, String output) {}
    private static final List<Conversion> CONVERSIONS = List.of(
            new Conversion("CRAFT", "WOOD", "WOOD"), new Conversion("SMITH", "STONE", "STONE"),
            new Conversion("SEWING", "RANCH", "RANCH"), new Conversion("BREWING", "FARM", "FORAGE"),
            new Conversion("SMITH", "STONE", "FARM"), new Conversion("CRAFT", "WOOD", "FISHING"),
            new Conversion("COOKING", "FISHING", "STONE"), new Conversion("SEWING", "RANCH", "FORAGE"),
            new Conversion("COOKING", "FISHING", "FISHING"), new Conversion("SEWING", "RANCH", "RANCH"),
            new Conversion("BREWING", "FARM", "WOOD"), new Conversion("SMITH", "STONE", "FARM"),
            new Conversion("SEWING", "RANCH", "FORAGE"), new Conversion("CRAFT", "WOOD", "WOOD"),
            new Conversion("ALCHEMY", "FORAGE", "FISHING"), new Conversion("BREWING", "FARM", "RANCH"));

    public static Exchange refine(int id) {
        return refine(id, 1);
    }

    public static Exchange refine(int id, int quantity) {
        require(quantity >= 1 && quantity <= 99, "每次可炼成 1 至 99 组");
        require(id >= 0 && id < CONVERSIONS.size(), "未知的战利品");
        var c = CONVERSIONS.get(id);
        int tier = route(id / 4).tier();
        String food = switch (c.output()) {
            case "WOOD", "FISHING" -> "DRINK_T" + tier + "_1";
            case "FORAGE" -> "DRINK_T" + tier + "_2";
            case "RANCH" -> "FOOD_T" + tier + "_2";
            default -> "FOOD_T" + tier + "_1";
        };
        long n = quantity;
        return new Exchange(c.skill(), Map.of(drop(id), n, "P2_" + c.family() + "_T" + tier + "_WORK_ITEM", n),
                Map.of("P2_" + c.output() + "_T" + tier + "_FIELD_ITEM", n, "P2_" + food, n));
    }

    public record RefineXp(long unit, long limit) {
        public long amount(int quantity) { return Math.min(limit, unit * quantity); }
    }

    /** 每组按下单时可用档位的六秒工作折算，避免用高阶库存跳过工坊成长。 */
    public static RefineXp refineXp(HomesteadContent content, int id, int level, long xp) {
        if (level >= content.maxLevel()) return new RefineXp(0, 0);
        int tier = Math.min(route(id / 4).tier(), HomesteadTier.of(level));
        long unit = Math.max(6L * tier, content.timedXpFor(6_000, tier));
        long room = -xp;
        for (int i = level; i < content.maxLevel() && room < unit * 99; i++) {
            room += content.xpForNextLevel(i);
        }
        return new RefineXp(unit, Math.max(0, room));
    }

    public static String drop(int id) { return "WILD_DROP_" + id; }
    public static String blueprint(int id) { return "BP_WILD_GEAR_" + id; }

    public record Receipt(String message, String messageEn) {}
    public record Effect(String text, String textEn) {}
    public record StyleView(String code, String name, String nameEn, String gear, String gearEn, String art, String artEn,
                            boolean gearReady, boolean artReady, List<String> supplySkills, boolean supplyReady,
                            boolean bossOnly, String food, String foodEn, String foodEffect, String foodEffectEn,
                            int stock, Map<String, Long> cost, int yieldCount, List<Effect> effects) {}

    public static StyleView describe(Style style, Map<String, Integer> progress, HomesteadDuel.Loadout worn,
                                     Set<String> equipped, List<BattleSkillDef> skills, HomesteadTrail.Supply supply) {
        List<Effect> effects = IntStream.rangeClosed(0, 4).mapToObj(n -> new Effect(
                HomesteadWildCombat.effect(style.code(), n, false), HomesteadWildCombat.effect(style.code(), n, true))).toList();
        return new StyleView(style.code(), style.name(), style.nameEn(), style.gear(), style.gearEn(), style.art(), style.artEn(),
                style.gearReady(worn, equipped), style.artReady(skills), style.supplySkills(), style.matches(supply),
                supply != null && supply.bossOnly(), style.food(), style.foodEn(), style.foodEffect(), style.foodEffectEn(),
                progress.getOrDefault(style.stockKey(), 0), style.cost(), 3, effects);
    }

    public record Foe(int id, String name, String nameEn, long hp, int power, String mechanic, String mechanicEn,
                      String drop, int defeats, Exchange refine) {}
    public record Chart(String code, String gear, boolean learned) {}
    public record Area(String code, String name, String nameEn) {}

    /** 战前面板与实战共用相同的生命、输出和招式。 */
    public static HomesteadDuel.Foe opponent(HomesteadContent content, int id) {
        return opponent(content, id, 100);
    }

    public static HomesteadDuel.Foe opponent(HomesteadContent content, int id, int strength) {
        var area = route(id / 4);
        var target = content.wilds().enemy(id);
        var slots = content.enemyKit(target.code()).stream().map(def -> new HomesteadDuel.SkillSlot(def, 1)).toList();
        return new HomesteadDuel.Foe(target.battle(), id % 4 == 3, slots, 10000, area.hpBp() * strength / 100, area.attackBp() * strength / 100,
                HomesteadFormation.CENTER, target.code());
    }

    /** 供探险列表、历史战报和道具来路共用，避免打开战斗页时重复读取个人奇境进度。 */
    public static List<Map<String, Object>> index(HomesteadContent content) {
        return ROUTES.stream().map(route -> {
            var foes = IntStream.range(route.id() * 4, route.id() * 4 + 4).mapToObj(id -> {
                var target = content.wilds().enemy(id).battle();
                return Map.of("name", target.name(), "nameEn", target.nameEn(), "id", id,
                        "drop", drop(id), "refine", refine(id), "books", content.bookDrops("WILD_" + id),
                        "bookPpm", HomesteadFinds.bookPpm(id % 4 == 3, false, 10_000));
            }).toList();
            return Map.<String, Object>of("id", route.id(), "name", route.name(), "nameEn", route.nameEn(),
                    "areas", route.areas(), "foes", foes);
        }).toList();
    }

    public static List<Map<String, Object>> maps(HomesteadContent content, Map<String, Integer> progress, Set<String> learned) {
        var maps = new ArrayList<Map<String, Object>>();
        for (Route route : ROUTES) {
            List<Foe> foes = new ArrayList<>();
            List<Chart> charts = new ArrayList<>();
            for (int id = route.id() * 4; id < route.id() * 4 + 4; id++) {
                var monster = content.wilds().enemy(id).battle();
                foes.add(new Foe(id, monster.name(), monster.nameEn(), opponent(content, id).maxHp(),
                        monster.power(), HomesteadWildCombat.mechanic(id, false), HomesteadWildCombat.mechanic(id, true),
                        drop(id), progress.getOrDefault("WILD_WINS_" + id, 0), refine(id)));
                charts.add(new Chart(blueprint(id), "WILD_GEAR_" + id, learned.contains(blueprint(id))));
            }
            var view = new LinkedHashMap<String, Object>();
            view.put("id", route.id());
            view.put("fee", route.fee());
            view.put("trek", trek(route, progress));
            view.put("name", route.name());
            view.put("nameEn", route.nameEn());
            view.put("story", route.story());
            view.put("storyEn", route.storyEn());
            view.put("intro", route.intro());
            view.put("introEn", route.introEn());
            view.put("risk", route.risk());
            view.put("riskEn", route.riskEn());
            view.put("cleared", route.cleared());
            view.put("clearedEn", route.clearedEn());
            view.put("clearsA", progress.getOrDefault(route.clearKey("A"), 0));
            view.put("clearsB", progress.getOrDefault(route.clearKey("B"), 0));
            view.put("scouts", progress.getOrDefault(route.scoutKey(), 0));
            view.put("regions", route.areas().stream().map(content::region).map(r -> new Area(r.code(), r.name(), r.nameEn())).toList());
            view.put("foes", foes);
            view.put("blueprints", charts);
            maps.add(view);
        }
        return maps;
    }

    public static void victory(Map<String, Integer> progress, Map<String, String> learned, Route route, String branch,
                               int id, Map<String, Long> loot, List<String> fresh, long draw) {
        require(route.path(branch).contains(id), "奇境与对手不符");
        progress.merge("WILD_WINS_" + id, 1, Math::addExact);
        boolean boss = id % 4 == 3;
        loot.merge(drop(id), boss && "B".equals(branch) ? 2L : 1L, Long::sum);
        if (id % 4 <= 1) {
            fresh.addAll(HomesteadFinds.learn(learned, List.of(blueprint(id)), "WILD", draw, HomesteadFinds.PATTERN));
        }
        if (!boss) return;
        progress.merge(route.clearKey(branch), 1, Math::addExact);
        fresh.addAll(HomesteadFinds.learn(learned, bossPool(route, progress), "WILD", draw, HomesteadFinds.SPECIAL));
    }
}
