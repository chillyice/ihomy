package com.ihomy.homestead.content;

import java.util.List;
import java.util.Locale;

/**
 * 战斗属性目录(唯一口径):装备、套装、词缀、技能增益、面板展示全部用这一套 id。
 * <p>
 * 单位只有两种:FLAT 是平铺数值(生命/攻击/防御/回复),BP 是基点百分比(10000 = 100%)。
 * capBp 只对 BP 属性生效,0 表示不设上限;weightPpm 是战力权重(百万分之一),
 * 战力 = Σ 数值 × weightPpm / 1_000_000,探险与副本门槛按这个口径重新标定。
 * <p>
 * 旧的技能/怪物常量(ATTACK/DEFENSE/HIT/EVADE/SPEED)通过 {@link #of(String)} 映射到新 id,
 * 只用于读档兼容;WEAKEN/EXPOSE/BLIND 这类纯战斗效果不是装备属性,继续留在 BattleSkillDef。
 */
public enum CombatStat {

    // 资源
    HP(Unit.FLAT, Group.BASE, 0, 200_000),
    MP(Unit.FLAT, Group.BASE, 0, 100_000),
    HP_REGEN(Unit.FLAT, Group.BASE, 0, 1_500_000),
    MP_REGEN(Unit.FLAT, Group.BASE, 0, 800_000),

    // 通用攻防
    ATK(Unit.FLAT, Group.OFFENSE, 0, 1_000_000),
    DEF(Unit.FLAT, Group.DEFENSE, 0, 700_000),

    // 通道攻防
    ATK_MELEE(Unit.FLAT, Group.OFFENSE, 0, 600_000),
    ATK_RANGED(Unit.FLAT, Group.OFFENSE, 0, 600_000),
    ATK_MAGIC(Unit.FLAT, Group.OFFENSE, 0, 600_000),
    DEF_MELEE(Unit.FLAT, Group.DEFENSE, 0, 450_000),
    DEF_RANGED(Unit.FLAT, Group.DEFENSE, 0, 450_000),
    DEF_MAGIC(Unit.FLAT, Group.DEFENSE, 0, 450_000),

    // 五行攻击/抗性
    ATK_METAL(Unit.FLAT, Group.OFFENSE, 0, 350_000),
    ATK_WOOD(Unit.FLAT, Group.OFFENSE, 0, 350_000),
    ATK_WATER(Unit.FLAT, Group.OFFENSE, 0, 350_000),
    ATK_FIRE(Unit.FLAT, Group.OFFENSE, 0, 350_000),
    ATK_EARTH(Unit.FLAT, Group.OFFENSE, 0, 350_000),
    RES_METAL(Unit.BP, Group.DEFENSE, 7_500, 20_000),
    RES_WOOD(Unit.BP, Group.DEFENSE, 7_500, 20_000),
    RES_WATER(Unit.BP, Group.DEFENSE, 7_500, 20_000),
    RES_FIRE(Unit.BP, Group.DEFENSE, 7_500, 20_000),
    RES_EARTH(Unit.BP, Group.DEFENSE, 7_500, 20_000),

    // 命中与爆发
    CRIT(Unit.BP, Group.OFFENSE, 7_500, 25_000),
    CRIT_DMG(Unit.BP, Group.OFFENSE, 30_000, 10_000),
    PIERCE(Unit.BP, Group.OFFENSE, 6_000, 20_000),
    ACCURACY(Unit.BP, Group.OFFENSE, 6_000, 15_000),
    SKILL_DMG(Unit.BP, Group.OFFENSE, 8_000, 20_000),
    BOSS_DMG(Unit.BP, Group.OFFENSE, 6_000, 15_000),

    // 生存
    DODGE_MELEE(Unit.BP, Group.DEFENSE, 5_000, 15_000),
    DODGE_RANGED(Unit.BP, Group.DEFENSE, 5_000, 15_000),
    DODGE_MAGIC(Unit.BP, Group.DEFENSE, 5_000, 15_000),
    BLOCK(Unit.BP, Group.DEFENSE, 6_000, 20_000),
    TENACITY(Unit.BP, Group.DEFENSE, 6_000, 20_000),
    CRIT_RESIST(Unit.BP, Group.DEFENSE, 5_000, 20_000),
    LIFESTEAL(Unit.BP, Group.DEFENSE, 3_000, 25_000),
    REFLECT(Unit.BP, Group.DEFENSE, 5_000, 15_000),

    // 节奏与续航
    ATK_SPEED(Unit.BP, Group.UTILITY, 5_000, 25_000),
    CAST_SPEED(Unit.BP, Group.UTILITY, 5_000, 25_000),
    CDR(Unit.BP, Group.UTILITY, 4_000, 20_000),
    MP_COST(Unit.BP, Group.UTILITY, 5_000, 20_000),
    HEAL_BONUS(Unit.BP, Group.UTILITY, 5_000, 15_000),

    // 收益(权重按 0.03/点折算:低档 36 点也要能折出整数战力,九档预算才不倒挂)
    XP_BONUS(Unit.BP, Group.UTILITY, 5_000, 30_000),
    RARE_BONUS(Unit.BP, Group.UTILITY, 5_000, 30_000),
    COIN_BONUS(Unit.BP, Group.UTILITY, 5_000, 30_000),
    SINGLE_DMG(Unit.BP, Group.OFFENSE, 5_000, 20_000),
    AREA_DMG(Unit.BP, Group.OFFENSE, 5_000, 20_000),
    BUFF_DURATION(Unit.BP, Group.UTILITY, 5_000, 12_000);

    public enum Unit { FLAT, BP }

    public enum Group { BASE, OFFENSE, DEFENSE, UTILITY }

    private final Unit unit;
    private final Group group;
    private final int capBp;
    private final int weightPpm;

    CombatStat(Unit unit, Group group, int capBp, int weightPpm) {
        this.unit = unit;
        this.group = group;
        this.capBp = capBp;
        this.weightPpm = weightPpm;
    }

    public Unit unit() {
        return unit;
    }

    public Group group() {
        return group;
    }

    public int capBp() {
        return capBp;
    }

    public int weightPpm() {
        return weightPpm;
    }

    public String key() {
        return name();
    }

    /** 前端 i18n key: homestead.stat.hp / homestead.stat.crit_dmg … */
    public String i18n() {
        return "homestead.stat." + name().toLowerCase(Locale.ROOT);
    }

    /** 攻击通道对应的攻击属性 */
    public static CombatStat attackOf(AttackType type) {
        if (type == null) return ATK_MELEE;
        return switch (type.group) {
            case MELEE -> ATK_MELEE;
            case RANGED -> ATK_RANGED;
            case MAGIC -> ATK_MAGIC;
        };
    }

    /** 攻击通道对应的防御属性 */
    public static CombatStat defenseOf(AttackType type) {
        if (type == null) return DEF_MELEE;
        return switch (type.group) {
            case MELEE -> DEF_MELEE;
            case RANGED -> DEF_RANGED;
            case MAGIC -> DEF_MAGIC;
        };
    }

    /** 攻击通道对应的闪避属性 */
    public static CombatStat dodgeOf(AttackType type) {
        if (type == null) return DODGE_MELEE;
        return switch (type.group) {
            case MELEE -> DODGE_MELEE;
            case RANGED -> DODGE_RANGED;
            case MAGIC -> DODGE_MAGIC;
        };
    }

    /** 五行攻击属性;非五行法术返回 null */
    public static CombatStat elementAttackOf(AttackType type) {
        if (type == null) return null;
        return switch (type) {
            case METAL -> ATK_METAL;
            case WOOD -> ATK_WOOD;
            case WATER -> ATK_WATER;
            case FIRE -> ATK_FIRE;
            case EARTH -> ATK_EARTH;
            default -> null;
        };
    }

    /** 五行抗性属性;非五行法术返回 null */
    public static CombatStat elementResistOf(AttackType type) {
        if (type == null) return null;
        return switch (type) {
            case METAL -> RES_METAL;
            case WOOD -> RES_WOOD;
            case WATER -> RES_WATER;
            case FIRE -> RES_FIRE;
            case EARTH -> RES_EARTH;
            default -> null;
        };
    }

    /** 字符串 → 属性;旧常量做别名;未知或纯战斗效果返回 null */
    public static CombatStat of(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String key = id.trim().toUpperCase(Locale.ROOT);
        return switch (key) {
            case "ATTACK" -> ATK;
            case "DEFENSE" -> DEF;
            case "HIT" -> ACCURACY;
            case "SPEED" -> ATK_SPEED;
            case "CRITICAL" -> CRIT;
            case "CRITICAL_DAMAGE" -> CRIT_DMG;
            case "LIFE_STEAL" -> LIFESTEAL;
            case "ARMOR_PIERCE", "ARMOUR_PIERCE" -> PIERCE;
            case "DAMAGE_REDUCTION" -> BLOCK;
            case "CONTROL_RESIST" -> TENACITY;
            default -> {
                try {
                    yield valueOf(key);
                } catch (IllegalArgumentException unknown) {
                    yield null;
                }
            }
        };
    }

    /**
     * 技能/词缀里一条 stat 可能展开成多项(旧的 EVADE 闪避三通道都加)。
     * 返回空表表示这不是装备属性(如 WEAKEN/EXPOSE/BLIND),由战斗引擎按效果处理。
     */
    public static List<CombatStat> expand(String id) {
        if (id == null) {
            return List.of();
        }
        String key = id.trim().toUpperCase(Locale.ROOT);
        if ("EVADE".equals(key) || "DODGE".equals(key)) {
            return List.of(DODGE_MELEE, DODGE_RANGED, DODGE_MAGIC);
        }
        CombatStat stat = of(key);
        return stat == null ? List.of() : List.of(stat);
    }

    /** BP 属性读取时夹上限;FLAT 原样返回(内容预算负责控制) */
    public int clamp(int value) {
        if (value <= 0) {
            return 0;
        }
        return unit == Unit.BP && capBp > 0 ? Math.min(capBp, value) : value;
    }

    /** 单项战力(向下取整) */
    public int power(int value) {
        if (value <= 0) {
            return 0;
        }
        return (int) ((long) value * weightPpm / 1_000_000);
    }

    /** 一组属性折算战力 */
    public static int powerOf(int[] values) {
        if (values == null) {
            return 0;
        }
        long total = 0;
        for (CombatStat stat : values()) {
            int value = stat.ordinal() < values.length ? values[stat.ordinal()] : 0;
            if (value > 0) {
                total += (long) value * stat.weightPpm;
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total / 1_000_000);
    }

    public static int[] zeros() {
        return new int[values().length];
    }
}
