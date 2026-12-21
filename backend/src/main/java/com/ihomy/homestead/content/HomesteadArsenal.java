package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadGearValue;
import com.ihomy.homestead.core.HomesteadTier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.ihomy.homestead.content.CombatStat.*;

/** 武库在原蓝本之上增加独立路线。旧材质格、合并码、掉落池与工作线不变。 */
public final class HomesteadArsenal {
    private HomesteadArsenal() {}

    private enum Route {
        BASTION_SHIELD(AttackType.BASH, "回山盾", "Rebound Shield"),
        RICOCHET(AttackType.THROW, "流星环", "Falling Star"),
        HAMMER(AttackType.BLUNT, "战锤", "War Hammer"),
        BOW_AIM(AttackType.BOW, "穿云弓", "Longshot Bow"),
        BOW_VOLLEY(AttackType.BOW, "飞羽弓", "Volley Bow"),
        CROSSBOW_RAPID(AttackType.CROSSBOW, "连机弩", "Repeating Crossbow"),
        CROSSBOW_CRIT(AttackType.CROSSBOW, "破锋弩", "Deadeye Crossbow"),
        MAUL(AttackType.BLUNT, "碎甲重锤", "Sundering Maul"),
        LANCE(AttackType.THRUST, "贯阵长枪", "Vanguard Lance"),
        GREATSWORD(AttackType.SLASH, "斩浪大刀", "Tidecleaver"),
        STAFF_METAL(AttackType.METAL, "鸣金法杖", "Resonant Staff"),
        STAFF_WOOD(AttackType.WOOD, "长青法杖", "Evergreen Staff"),
        STAFF_WATER(AttackType.WATER, "沧澜法杖", "Tidal Staff"),
        STAFF_FIRE(AttackType.FIRE, "燎原法杖", "Wildfire Staff"),
        STAFF_EARTH(AttackType.EARTH, "镇岳法杖", "Mountain Staff"),
        PLATE("MELEE", "镇关重甲", "Bulwark Plate"),
        RAIDER("MELEE", "破阵战衣", "Raider Coat"),
        LIGHT("RANGED", "惊鸿轻甲", "Swiftwing Mail"),
        ROBE("MAGIC", "长明法衣", "Everlight Robe"),
        MYSTIC("MAGIC", "汲灵法袍", "Mystic Mantle");

        final AttackType type;
        final String school;
        final String name;
        final String nameEn;

        Route(AttackType type, String name, String nameEn) {
            this.type = type;
            this.school = type.group.name();
            this.name = name;
            this.nameEn = nameEn;
        }

        Route(String school, String name, String nameEn) {
            this.type = null;
            this.school = school;
            this.name = name;
            this.nameEn = nameEn;
        }

        String slot() { return type == null ? "BODY" : "WEAPON"; }
        String code(int level) { return "AR_" + name() + "_" + level; }

        String start() {
            if (type == null) return "G_BODY_" + school + "_13";
            return switch (this) {
                case HAMMER -> null;
                case MAUL -> HAMMER.code(13);
                case GREATSWORD -> "IRON_SWORD";
                default -> "G_" + type + "_13";
            };
        }

        String workshop() {
            if (type == null) return "SEWING";
            return switch (type.group) {
                case MELEE -> "SMITH";
                case RANGED, MAGIC -> "CRAFT";
            };
        }
    }

    private record Entry(Route route, int level, String previous) {}
    private static final Map<String, Entry> ENTRIES = entries();

    private static Map<String, Entry> entries() {
        var entries = new LinkedHashMap<String, Entry>();
        for (Route route : Route.values()) {
            String previous = route.start();
            for (int level : route == Route.HAMMER ? HomesteadTier.LEVELS : List.of(25, 50, 75, 100)) {
                entries.put(route.code(level), new Entry(route, level, previous));
                previous = route.code(level);
            }
        }
        return Collections.unmodifiableMap(entries);
    }

    public static String branch(EquipmentDef gear) {
        Entry entry = gear == null ? null : ENTRIES.get(gear.code());
        return entry == null ? null : entry.route().name();
    }

    public static String previous(EquipmentDef gear) {
        Entry entry = gear == null ? null : ENTRIES.get(gear.code());
        return entry == null ? null : entry.previous();
    }

    public static boolean twoHanded(EquipmentDef gear) {
        if (gear == null || gear.attackType() == null) return false;
        if (gear.attackType() == AttackType.BOW) return true;
        if (gear.attackType() == AttackType.CROSSBOW) return false;
        Entry entry = ENTRIES.get(gear.code());
        return entry != null && entry.route() != Route.HAMMER && entry.route() != Route.BASTION_SHIELD
                && entry.route() != Route.RICOCHET;
    }

    /** 单手战锤已计入 AttackType 的九档基数，只有分支需要在格外计数。 */
    static int branchesIn(String slot) {
        return (int) ENTRIES.values().stream().filter(e -> e.route() != Route.HAMMER && e.route().slot().equals(slot)).count();
    }

    static List<EquipmentDef> extend(List<EquipmentDef> base, HomesteadProductionCatalog production) {
        var all = new ArrayList<EquipmentDef>(base.size() + ENTRIES.size());
        for (EquipmentDef gear : base) all.add(tuneRanged(gear));
        ENTRIES.forEach((code, entry) -> {
            Route route = entry.route();
            int level = entry.level();
            int tier = HomesteadTier.of(level);
            String workshop = route.workshop();
            // 同档同工坊沿用原强化表，不复用旧图样的退役耗材、传承条件或战利品要求。
            EquipmentDef template = base.stream().filter(g -> g.craftable() && g.requireLevel() == level
                    && g.slot().equals(route.slot()) && workshop.equals(g.craftSkill()) && !g.code().endsWith("_ALT")
                    && g.line() == null).findFirst().orElseThrow(() -> new IllegalStateException("缺少强化表 " + code));
            var cost = recipe(route, tier, production);
            var salvage = ActionDef.ItemAmount.of(cost.materials().getFirst().item(), Math.max(1L, cost.materials().getFirst().qty() / 5));
            all.add(new EquipmentDef(code, route.slot(), workshop, workshop, level, "CRAFT",
                    route.type, route.school, null, null, stats(route, tier), null,
                    route.name + " · " + tier + "阶", route.nameEn + " · Tier " + tier, "", "", List.of(),
                    cost, List.of(salvage), template.steps()));
        });
        return List.copyOf(all);
    }

    /** 武器与对应防具各一件，两个武器不能代替防具。 */
    static List<GearSetDef> themes(List<GearSetDef> base, List<EquipmentDef> gear) {
        var all = new java.util.ArrayList<>(base);
        all.add(theme(gear, "RAMPART", "山岳套", "Mountain Guard", "PLATE", "HAMMER", "BASTION_SHIELD", "BLOCK"));
        all.add(theme(gear, "METEOR", "逐星套", "Star Chaser", "LIGHT", "BOW_VOLLEY", "RICOCHET", "AREA_DMG"));
        return List.copyOf(all);
    }

    private static GearSetDef theme(List<EquipmentDef> gear, String code, String name, String en,
                                    String body, String first, String second, String stat) {
        var routes = List.of(body, first, second);
        var members = gear.stream().filter(g -> branch(g) != null && routes.contains(branch(g)) && g.requireLevel() >= 25)
                .map(EquipmentDef::code).toList();
        return new GearSetDef(code, name, en, true, "MEMBERS", null, List.of(), members,
                List.of(new GearSetDef.SetStep(2, List.of(), Map.of(stat, 300))));
    }

    // 原弓弩与材质变体原本完全同值。同档两种材质加同一份预算，旧合炼继续取各属性较高值。
    private static EquipmentDef tuneRanged(EquipmentDef gear) {
        boolean bow = gear.attackType() == AttackType.BOW;
        if (!bow && gear.attackType() != AttackType.CROSSBOW) return gear;
        int tier = HomesteadTier.of(gear.requireLevel());
        Map<String, Integer> stats = new LinkedHashMap<>(gear.stats());
        if (bow) {
            stats.merge("ATK", scaled(tier, 60), Integer::sum);
        } else {
            stats.merge("ATK_SPEED", scaled(tier, 1600), Integer::sum);
            stats.merge("CRIT", scaled(tier, 500), Integer::sum);
        }
        return new EquipmentDef(gear.code(), gear.slot(), gear.skill(), gear.craftSkill(), gear.requireLevel(),
                gear.source(), gear.attackType(), gear.school(), gear.line(), gear.material(), stats, gear.set(),
                gear.name(), gear.nameEn(), gear.desc(), gear.descEn(), gear.effects(), gear.craft(), gear.dismantle(), gear.steps());
    }

    // 权重以原九档单位预算的百分数表示。百分比属性最终仍是 bp，最高档也保留强化空间。
    private static int scaled(int tier, int weight) {
        return Math.max(1, (int) ((HomesteadTier.budgetBp(tier) * 150L * weight + 500_000) / 1_000_000));
    }

    private static Map<String, Integer> stats(Route route, int tier) {
        Map<CombatStat, Integer> weights = switch (route) {
            case BASTION_SHIELD -> Map.of(ATK, 142, ATK_MELEE, 92, BLOCK, 950, DEF, 85, REFLECT, 550);
            case RICOCHET -> Map.of(ATK, 150, ATK_RANGED, 95, AREA_DMG, 1200, ACCURACY, 500);
            case HAMMER -> Map.of(ATK, 200, ATK_MELEE, 110, PIERCE, 700, BLOCK, 700, TENACITY, 400);
            case MAUL -> Map.of(ATK, 250, ATK_MELEE, 145, PIERCE, 1600, BOSS_DMG, 700);
            case LANCE -> Map.of(ATK, 235, ATK_MELEE, 135, PIERCE, 950, ACCURACY, 1200, SINGLE_DMG, 1000);
            case GREATSWORD -> Map.of(ATK, 250, ATK_MELEE, 130, CRIT_DMG, 1800, AREA_DMG, 950, LIFESTEAL, 500);
            case BOW_AIM -> Map.of(ATK, 255, ATK_RANGED, 130, ACCURACY, 1500, SINGLE_DMG, 1200, CRIT, 800);
            case BOW_VOLLEY -> Map.of(ATK, 240, ATK_RANGED, 125, ATK_SPEED, 1000, AREA_DMG, 1400, ACCURACY, 700);
            case CROSSBOW_RAPID -> Map.of(ATK, 185, ATK_RANGED, 110, ATK_SPEED, 2600, CRIT, 1200, CDR, 900);
            case CROSSBOW_CRIT -> Map.of(ATK, 200, ATK_RANGED, 115, ATK_SPEED, 1800, CRIT, 1800, CRIT_DMG, 2000);
            case STAFF_METAL, STAFF_WOOD, STAFF_WATER, STAFF_FIRE, STAFF_EARTH ->
                    Map.of(ATK, 240, ATK_MAGIC, 140, CombatStat.elementAttackOf(route.type), 150,
                            SKILL_DMG, 1200, CAST_SPEED, 850, MP, 550);
            case PLATE -> Map.of(HP, 1300, DEF, 220, BLOCK, 1300, TENACITY, 1000, CRIT_RESIST, 850);
            case RAIDER -> Map.of(HP, 700, DEF, 100, ATK, 170, PIERCE, 900, LIFESTEAL, 600);
            case LIGHT -> Map.of(HP, 800, DEF, 95, ATK_SPEED, 1400, CRIT, 1400, CRIT_DMG, 1700, DODGE_RANGED, 900);
            case ROBE -> Map.of(HP, 850, DEF_MAGIC, 155, MP, 700, BUFF_DURATION, 1800, CDR, 750);
            case MYSTIC -> Map.of(HP, 750, DEF_MAGIC, 140, MP, 900, MP_REGEN, 10, CAST_SPEED, 1300, MP_COST, 900);
        };
        var result = new LinkedHashMap<String, Integer>();
        weights.forEach((stat, weight) -> result.put(stat.key(), scaled(tier, weight)));
        return result;
    }

    private static final Map<String, List<String>> PARTS = Map.of(
            "SMITH", List.of("ROUGH_GRIND", "IRON_SAND", "QUENCH_OIL", "OPAL_PASTE", "STAR_STEEL",
                    "DARK_IRON", "COLD_IRON", "METEOR_CORE", "HEAVEN_STONE"),
            "CRAFT", List.of("WOOD_PLANK", "WILLOW_STRIP", "BAMBOO_ROD", "CAMPHOR_BEAM", "REDWOOD_VENEER",
                    "FIR_PANEL", "BOXWOOD_DOWEL", "LACQUER_BOARD", "ROSEWOOD_BLOCK"),
            "SEWING", List.of("LINEN_CLOTH", "COTTON_CLOTH", "SILK_BOLT", "RAMIE_CLOTH", "DRAGON_BROCADE",
                    "SHU_BROCADE", "MERMAID_SILK", "DRAGON_SATIN", "LOTUS_SILK"));

    private static EquipmentDef.EquipmentStep recipe(Route route, int tier, HomesteadProductionCatalog production) {
        String workshop = route.workshop();
        String support = switch (route) {
            case HAMMER, BASTION_SHIELD, MAUL, LANCE, GREATSWORD, RAIDER, LIGHT -> "CRAFT";
            case BOW_AIM, BOW_VOLLEY, ROBE, MYSTIC -> "SEWING";
            default -> "SMITH";
        };
        String line = switch (workshop) {
            case "SMITH" -> "C";
            case "SEWING" -> "E";
            default -> "A";
        };
        String auxiliary = production.materials().stream().filter(m -> tier == m.tier() && line.equals(m.line()))
                .findFirst().orElseThrow().item();
        // 折价倒推未打折的基础工费。前两项固定用同阶工坊部件，第三项可按现代制造规则换料。
        int count = 2 * tier * tier;
        int factor = route.type == null ? 2 : tier == 9 ? 5 : tier == 8 ? 3 : 2;
        return new EquipmentDef.EquipmentStep(factor * HomesteadGearValue.baseCoins(tier), List.of(
                ActionDef.ItemAmount.of(PARTS.get(workshop).get(tier - 1), count),
                ActionDef.ItemAmount.of(PARTS.get(support).get(tier - 1), Math.max(1, count / 2)),
                ActionDef.ItemAmount.of(auxiliary, 3L * tier)));
    }

    /** 版本摘要只取会改变的运行时内容，按属性码排序以免 JVM 的 Map 顺序影响版本。 */
    static String signature(List<EquipmentDef> equipment) {
        var text = new StringBuilder();
        for (var gear : equipment) {
            if (branch(gear) == null && gear.attackType() != AttackType.BOW && gear.attackType() != AttackType.CROSSBOW) continue;
            text.append(gear.code()).append(gear.name()).append(gear.nameEn()).append(gear.attackType())
                    .append(twoHanded(gear)).append(previous(gear)).append(new TreeMap<>(gear.stats()))
                    .append(gear.craft()).append(gear.dismantle());
        }
        return text.toString();
    }
}
