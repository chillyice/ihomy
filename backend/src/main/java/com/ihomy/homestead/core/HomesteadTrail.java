package com.ihomy.homestead.core;

import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.HomesteadContent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ihomy.homestead.content.CombatStat.*;

/** 巡山营地。战备在每波开局时取用，只改本波的属性副本，不影响原配装和下一波。 */
public final class HomesteadTrail {
    private HomesteadTrail() {}

    private static final String VERSION = "TRAIL_VERSION", ACTIVE = "TRAIL_ACTIVE", BOSS = "TRAIL_BOSS";
    private static final int CAP = 999;
    private static final List<String> HUNT = List.of("HUNT_RABBIT", "SHOOT_PHEASANT", "TRACK_DEER", "FIGHT_WOLF",
            "HUNT_BEAR", "AMBUSH_TIGER", "CHASE_LEOPARD", "BIND_JIAO", "SLAY_DRAGON");
    private static final List<String> WARD = List.of("NIGHT_PATROL", "GUARD_GRANARY", "FIGHT_MOUNTAIN_SPIRIT", "CALM_NIGHT_CRY",
            "GUARD_VILLAGE_GATE", "GUARD_ANCESTRAL_HALL", "FIGHT_YAKSHA", "WARD_HOUSE", "ETERNAL_LIGHT");
    private static final List<String> SPIRIT = List.of("CLEAN_HOUSE", "DRIVE_FRIGHT", "BREAK_CURSE", "CAPTURE_DEMON",
            "CALM_SOUL", "FERRY_GHOST", "SLAY_PHANTOM", "SEAL_DEMON", "PURGE_EVIL");

    private record School(String skill, String name, String nameEn, String description, String descriptionEn,
                          String food, String partner, List<String> foes, CombatStat first, int base, int step,
                          CombatStat second, int side, CombatStat resonance, int extra) {
        Map<CombatStat, Integer> stats(int rank) {
            var values = new LinkedHashMap<CombatStat, Integer>();
            values.put(first, base + step * rank);
            if (rank >= 3) values.put(second, side * (rank / 3));
            return values;
        }
    }

    private static final List<School> SCHOOLS = List.of(
            new School("WOOD", "松风行散", "Pinewind Dust", "抢先出手，三阶起兼顾命中。适合常被躲开的对手。",
                    "Act faster. From rank 3, gain accuracy against evasive foes.", "DRINK_T%d_1", "FORAGE", HUNT,
                    ATK_SPEED, 450, 65, ACCURACY, 150, CRIT, 350),
            new School("STONE", "镇岳石印", "Mountain Seal", "招架连击，三阶起格外擅长反伤。适合敌人多的长战。",
                    "Block rapid hits. From rank 3, reflect damage in long group fights.", "FOOD_T%d_1", "WOOD", WARD,
                    BLOCK, 500, 60, REFLECT, 120, CRIT_RESIST, 400),
            new School("RANCH", "暖绒护结", "Woolen Knot", "边打边回复，三阶起增强治疗。适合干粮不多的远行。",
                    "Steal life as you fight. From rank 3, improve healing on long trips.", "FOOD_T%d_2", "FARM", SPIRIT,
                    LIFESTEAL, 200, 30, HEAL_BONUS, 250, TENACITY, 500),
            new School("FORAGE", "醒神药香", "Clearleaf Incense", "让招式转得更快，三阶起节省法力。记得先装配主动招式。",
                    "Shorten cooldowns. From rank 3, conserve mana. Equip active skills first.", "DRINK_T%d_2", "FISHING", WARD,
                    CDR, 450, 50, MP_COST, 250, SKILL_DMG, 600),
            new School("FISHING", "照水银鳞", "Mirrorscale", "寻找破绽，三阶起提高暴击伤害。适合高频出手。",
                    "Land critical hits more often. From rank 3, raise critical damage.", "DRINK_T%d_1", "STONE", SPIRIT,
                    CRIT, 350, 50, CRIT_DMG, 400, ACCURACY, 450),
            new School("FARM", "金穗战粮", "Golden Grain", "专克首领，三阶起增加穿透。建议留到首领波使用。",
                    "Deal extra boss damage. From rank 3, gain pierce. Save for boss waves.", "FOOD_T%d_1", "RANCH", HUNT,
                    BOSS_DMG, 900, 110, PIERCE, 200, ATK_SPEED, 400));

    public record Facility(String code, String name, String nameEn, String description, String descriptionEn,
                           int required, boolean built, Map<String, Long> cost) {}

    static boolean built(Map<String, Integer> progress, String code) {
        return progress.getOrDefault("TRAIL_CAMP_" + code, 0) == 1;
    }

    private static List<Facility> facilities(Map<String, Integer> progress) {
        return List.of(
                new Facility("TRADE", "驿路货架", "Waystation Shelves", "每批战备多装 2 份，所有品阶都生效。",
                        "Pack 2 extra charges per batch at every tier.", 1, built(progress, "TRADE"),
                        Map.of("TRADE_RUSH", 1L, "P2_WOOD_T1_WORK_ITEM", 6L)),
                new Facility("ENHANCE", "补缀台", "Mending Bench", "每种战备分别累计胜场，每逢第 5 次获胜返还 1 份。",
                        "Recover 1 charge on every fifth win with each supply. Wins are counted separately.",
                        3, built(progress, "ENHANCE"), Map.of("ENHANCE_RUSH", 1L, "REPAIR_STONE", 3L, "P2_RANCH_T2_CARE_ITEM", 4L)),
                new Facility("STARGAZING", "观星台", "Star Lookout", "在手札指定的山场每胜一波，相关章节额外获得 1 点战功。",
                        "Every wave won in a chapter’s region grants 1 extra point for that chapter.",
                        6, built(progress, "STARGAZING"), Map.of("STAR_WILD_LOG", 6L, "STAR_CRAFT_LOG", 3L, "STAR_TRAVEL_LOG", 1L)),
                new Facility("GEMCUTTING", "映彩匣", "Prism Casket", "同系装备与战备的共鸣属性加成提高 50%，招式效果不变。",
                        "Increase the matching gear’s resonance stat bonus by 50%. Moves are unchanged.",
                        9, built(progress, "GEMCUTTING"), Map.of("GEM_ATK_T1", 1L, "GEM_DEF_T1", 1L, "QUARTZ", 4L)));
    }

    private static int bonus(School school, Map<String, Integer> progress) {
        return built(progress, "GEMCUTTING") ? school.extra() * 3 / 2 : school.extra();
    }

    public record Batch(int tier, Map<String, Long> cost, int output) {}
    public record Kit(String skill, String name, String nameEn, String description, String descriptionEn,
                      int rank, int charges, int spent, int wins, int requiredWins,
                      Map<CombatStat, Integer> stats, boolean resonance, Map<CombatStat, Integer> bonus,
                      int lifeBp, Map<String, Long> cost, int output, List<Batch> recipes,
                      Map<String, Long> study, Map<CombatStat, Integer> nextStats, String monster) {}
    public record Supply(String skill, String name, String nameEn, int rank, int charges, boolean bossOnly,
                         boolean resonance, Map<CombatStat, Integer> stats) {
        public HomesteadDuel.Loadout apply(HomesteadDuel.Loadout base) {
            int[] values = base.gearStats().clone();
            stats.forEach((stat, bp) -> values[stat.ordinal()] += bp);
            return new HomesteadDuel.Loadout(base.weapon(), values, base.professions());
        }
    }

    public static int version(Map<String, Integer> progress) { return progress.getOrDefault(VERSION, 0); }
    public static void touch(Map<String, Integer> progress) { progress.put(VERSION, Math.incrementExact(version(progress))); }

    private static School active(Map<String, Integer> progress) {
        int n = progress.getOrDefault(ACTIVE, 0);
        return n > 0 && n <= SCHOOLS.size() ? SCHOOLS.get(n - 1) : null;
    }

    private static int get(Map<String, Integer> progress, String field, School school) {
        return progress.getOrDefault("TRAIL_" + field + "_" + school.skill(), 0);
    }

    private static void add(Map<String, Integer> progress, String field, School school, int count) {
        progress.merge("TRAIL_" + field + "_" + school.skill(), count,
                (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
    }

    public static int lifeBp(Map<String, Integer> progress, String skill) {
        return progress.getOrDefault("TRAIL_RANK_" + skill, 0) * 50;
    }

    private static boolean matches(School school, Set<String> worn) {
        String prefix = "TRAIL_" + school.skill() + "_";
        return worn.contains(prefix + "A") || worn.contains(prefix + "B") || worn.contains(prefix + "PAIR");
    }

    private static Batch recipe(School school, int tier, Map<String, Integer> progress) {
        if (tier < 1 || tier > 9) throw new IllegalArgumentException("备物品阶不正确");
        var costs = new LinkedHashMap<String, Long>();
        costs.put("P2_" + school.skill() + "_T" + tier + "_FIELD_ITEM", 1L);
        costs.put("P2_" + school.food().formatted(tier), 1L);
        return new Batch(tier, costs, 4 * tier + (built(progress, "TRADE") ? 2 : 0));
    }

    private static Map<String, Long> study(HomesteadContent content, School school, int next) {
        if (next > 9) return Map.of();
        String monster = school.foes().get(next - 1);
        var costs = new LinkedHashMap<String, Long>();
        costs.put(content.action(monster).yields().getFirst().item(), 2L * next);
        costs.put("P2_" + school.skill() + "_T" + next + "_WORK_ITEM", (long) next);
        costs.put("P2_" + school.partner() + "_T" + next + "_CARE_ITEM", (long) next);
        return costs;
    }

    private static int requiredWins(int rank) { return rank * (rank + 1) / 2; }

    public record Use(String skill, String tab, int step, long quantity) {}

    /** 详情按服务端的实际成本反查去处，点击后能直接选到对应的配方或章节。 */
    public static Map<String, List<Use>> uses(HomesteadContent content) {
        Map<String, List<Use>> index = new LinkedHashMap<>();
        for (School school : SCHOOLS) {
            for (int tier = 1; tier <= 9; tier++) {
                int step = tier;
                recipe(school, tier, Map.of()).cost().forEach((item, qty) -> index.computeIfAbsent(item, k -> new ArrayList<>())
                        .add(new Use(school.skill(), "pack", step, qty)));
                study(content, school, tier).forEach((item, qty) -> index.computeIfAbsent(item, k -> new ArrayList<>())
                        .add(new Use(school.skill(), "study", step, qty)));
            }
        }
        for (var line : HomesteadTrailBook.view(Map.of())) {
            for (var stage : line.stages()) {
                stage.cost().forEach((item, qty) -> index.computeIfAbsent(item, k -> new ArrayList<>())
                        .add(new Use(line.skill(), "book", stage.level(), qty)));
            }
        }
        for (var facility : facilities(Map.of())) {
            facility.cost().forEach((item, qty) -> index.computeIfAbsent(item, k -> new ArrayList<>())
                    .add(new Use(facility.code(), "camp", facility.required(), qty)));
        }
        return index;
    }

    public static Map<String, Object> view(HomesteadContent content, Map<String, Integer> progress, Set<String> worn) {
        List<Kit> kits = new ArrayList<>();
        for (School school : SCHOOLS) {
            int rank = get(progress, "RANK", school);
            boolean resonance = matches(school, worn);
            List<Batch> batches = new ArrayList<>();
            for (int tier = 1; tier <= 9; tier++) batches.add(recipe(school, tier, progress));
            kits.add(new Kit(school.skill(), school.name(), school.nameEn(), school.description(), school.descriptionEn(),
                    rank, get(progress, "LEFT", school), get(progress, "SPENT", school), get(progress, "WINS", school),
                    requiredWins(Math.min(rank + 1, 9)), school.stats(rank), resonance,
                    Map.of(school.resonance(), bonus(school, progress)), lifeBp(progress, school.skill()),
                    batches.getFirst().cost(), batches.getFirst().output(), batches, study(content, school, rank + 1),
                    rank < 9 ? school.stats(rank + 1) : Map.of(), rank < 9 ? school.foes().get(rank) : ""));
        }
        var active = active(progress);
        return Map.of("version", version(progress), "lines", HomesteadTrailBook.view(progress), "kits", kits,
                "facilities", facilities(progress),
                "active", active == null ? "" : active.skill(), "bossOnly", progress.getOrDefault(BOSS, 0) == 1);
    }

    public static HomesteadTrailBook.Prize act(HomesteadContent content, Map<String, Integer> progress,
                                                String action, String target, int quantity) {
        if (quantity < 1 || quantity > 99) throw new IllegalArgumentException("巡山数量不正确");
        if ("TRAIL_CLAIM".equals(action)) return HomesteadTrailBook.claim(progress, target, quantity);
        if ("TRAIL_BUILD".equals(action)) {
            Facility facility = facilities(progress).stream().filter(f -> f.code().equals(target)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("没有这项营地工事"));
            if (quantity != 1 || facility.built()) throw new IllegalArgumentException("每座工事只能建造一次");
            int done = HomesteadTrailBook.view(progress).stream().mapToInt(HomesteadTrailBook.Line::level).sum();
            if (done < facility.required()) throw new IllegalArgumentException("请先领取更多手札图样");
            progress.put("TRAIL_CAMP_" + target, 1);
            return result(facility.cost(), facility.name() + "已建成。", facility.nameEn() + " built.");
        }
        if ("TRAIL_EQUIP".equals(action) && "NONE".equals(target) && quantity == 1) {
            progress.remove(ACTIVE);
            progress.remove(BOSS);
            return result(Map.of(), "已收好战备。", "Supplies stowed.");
        }
        String[] parts = target.split("_", -1);
        if (parts.length > 1 && (!"TRAIL_PACK".equals(action) || parts.length != 2 || !parts[1].matches("[1-9]")))
            throw new IllegalArgumentException("备物目标不正确");
        School school = SCHOOLS.stream().filter(s -> s.skill().equals(parts[0])).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("没有这门山行手艺"));
        int rank = get(progress, "RANK", school);
        return switch (action) {
            case "TRAIL_PACK" -> {
                Batch batch = recipe(school, parts.length == 1 ? 1 : Integer.parseInt(parts[1]), progress);
                int count = quantity * batch.output();
                if (count + get(progress, "LEFT", school) > CAP) throw new IllegalArgumentException("每种战备最多储存 999 份");
                Map<String, Long> cost = new LinkedHashMap<>();
                batch.cost().forEach((key, value) -> cost.put(key, value * quantity));
                add(progress, "LEFT", school, count);
                yield result(cost, "备好" + school.name() + " ×" + count + "。", school.nameEn() + " ×" + count + " prepared.");
            }
            case "TRAIL_EQUIP" -> {
                if (quantity > 2 || get(progress, "LEFT", school) == 0) throw new IllegalArgumentException("请先备好物资再选择使用时机");
                progress.put(ACTIVE, SCHOOLS.indexOf(school) + 1);
                progress.put(BOSS, quantity - 1);
                yield result(Map.of(), "已携带" + school.name() + "。", "Carrying " + school.nameEn() + ".");
            }
            case "TRAIL_STUDY" -> {
                if (rank >= 9 || quantity != rank + 1) throw new IllegalArgumentException("研习等级已更新");
                if (get(progress, "WINS", school) < requiredWins(quantity)) throw new IllegalArgumentException("携带此战备获胜的次数不足");
                add(progress, "RANK", school, 1);
                yield result(study(content, school, quantity), school.name() + "升到 " + quantity + " 阶，采集速度再加 0.5%。",
                        school.nameEn() + " reached rank " + quantity + ". Gathering speed increased by 0.5%.");
            }
            default -> throw new IllegalArgumentException("没有这项营地事务");
        };
    }

    private static HomesteadTrailBook.Prize result(Map<String, Long> cost, String zh, String en) {
        return new HomesteadTrailBook.Prize(null, cost, Map.of(), zh, en);
    }

    /** 备物用完时保留携带偏好，补货后自动继续。 */
    public static Supply supply(Map<String, Integer> progress, Set<String> worn) {
        School school = active(progress);
        if (school == null) return null;
        int rank = get(progress, "RANK", school);
        boolean resonance = matches(school, worn);
        var stats = school.stats(rank);
        if (resonance) stats.put(school.resonance(), bonus(school, progress));
        return new Supply(school.skill(), school.name(), school.nameEn(), rank, get(progress, "LEFT", school),
                progress.getOrDefault(BOSS, 0) == 1, resonance, stats);
    }

    public static boolean canUse(Map<String, Integer> progress, boolean boss) {
        School school = active(progress);
        return school != null && get(progress, "LEFT", school) > 0 && (boss || progress.getOrDefault(BOSS, 0) == 0);
    }

    public static int spend(Map<String, Integer> progress, boolean boss, boolean won) {
        if (!canUse(progress, boss)) throw new IllegalArgumentException("本波没有可用战备");
        School school = active(progress);
        boolean recovered = won && built(progress, "ENHANCE") && get(progress, "WINS", school) % 5 == 4;
        if (!recovered) add(progress, "LEFT", school, -1);
        add(progress, "SPENT", school, 1);
        if (won) add(progress, "WINS", school, 1);
        return get(progress, "LEFT", school);
    }
}
