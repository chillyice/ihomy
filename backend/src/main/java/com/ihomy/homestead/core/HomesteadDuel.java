package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.BattleDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.BattleSkillDef;
import com.ihomy.homestead.content.CombatStat;
import com.ihomy.homestead.content.EquipmentDef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongBinaryOperator;
import java.util.function.LongUnaryOperator;

/**
 * A single work encounter. Every swing derives from the completion seed, including offline settlement.
 *
 * 带主动技能的版本:双方各有 HP/MP。一波可以同时有多只怪(副本 2~5 只),玩家单体技能只打当前最前那只,
 * 群体技能同时结算全部存活怪;每只怪按自身模板技能与蓝量单独判定。所有掷点仍然来自
 * mix64(seed + turn * GOLDEN),同一场战斗离线补算与在线一致。
 * <p>
 * 战斗属性走 {@link CombatStat} 目录:Loadout 只持有装备折算后的 int[](按 ordinal 索引),
 * 职业训练、临时增益在这里叠加成 {@link CombatStats},伤害/命中/暴击/节奏全部从它读。
 */
public final class HomesteadDuel {
    private HomesteadDuel() {}

    public static final int MAX_TIME_MS = 300_000;
    /** 每己方回合回蓝(技能栏之外的自然回复) */
    static final int MP_REGEN = 6;
    static final int ENEMY_MP_REGEN = 4;
    /** 单场战斗最多保留的事件条数,超过后只保留收尾事件 */
    public static final int MAX_EVENTS = 144;

    /** 出战配装:武器 + 装备属性合计(int[],按 {@link CombatStat} ordinal)+ 职业训练 */
    public record Loadout(AttackType weapon, int[] gearStats, HomesteadProfessions professions, HomesteadArts arts) {
        public Loadout(AttackType weapon, int[] gearStats, HomesteadProfessions professions) {
            this(weapon, gearStats, professions, HomesteadArts.NONE);
        }

        public Loadout {
            arts = arts == null ? HomesteadArts.NONE : arts;
            gearStats = gearStats == null || gearStats.length != CombatStat.values().length
                    ? CombatStat.zeros() : gearStats.clone();
        }

        public Loadout(AttackType weapon, int[] gearStats) {
            this(weapon, gearStats, null);
        }

        public Loadout(AttackType weapon, HomesteadProfessions professions) {
            this(weapon, (int[]) null, professions);
        }

        /** 旧三维口径的兼容构造:ATK/DEF/HP 各落到同名属性 */
        public Loadout(AttackType weapon, EquipmentDef.Attrs attrs) {
            this(weapon, attrs == null ? null : attrs.toStats(), null);
        }

        public Loadout(AttackType weapon, EquipmentDef.Attrs attrs, HomesteadProfessions professions) {
            this(weapon, attrs == null ? null : attrs.toStats(), professions);
        }

        /** 旧三维视图(只读兼容) */
        public EquipmentDef.Attrs attrs() {
            return new EquipmentDef.Attrs(stat(CombatStat.ATK), stat(CombatStat.DEF), stat(CombatStat.HP));
        }

        public static final Loadout UNARMED = new Loadout((AttackType) null, (int[]) null, null);

        Loadout atLevel(int legacyLevel) {
            return professions == null
                    ? new Loadout(weapon, gearStats, HomesteadProfessions.migrate(legacyLevel, weapon), arts)
                    : this;
        }

        /** 单条属性(未含职业训练与 buff) */
        public int stat(CombatStat stat) {
            return gearStats[stat.ordinal()];
        }

        /** 装备 + 职业训练的实战属性;职业为空时按 1 级训练迁移后计算 */
        public CombatStats stats() {
            if (professions == null) return atLevel(1).stats();
            int[] s = gearStats.clone();
            HomesteadProfessions.Traits traits = professions.traits();
            s[CombatStat.ACCURACY.ordinal()] += traits.hitBp();
            s[CombatStat.ATK_SPEED.ordinal()] += traits.speedBp();
            s[CombatStat.BLOCK.ordinal()] += traits.blockBp();
            s[CombatStat.TENACITY.ordinal()] += traits.controlResistBp();
            s[CombatStat.LIFESTEAL.ordinal()] += traits.lifeStealBp();
            s[CombatStat.CRIT.ordinal()] += traits.critBp();
            s[CombatStat.PIERCE.ordinal()] += traits.pierceBp();
            // 武器自带属性与装备、职业共用同一上限。仅影响装备它的玩家。
            if (weapon != null) {
                switch (weapon) {
                    case BASH -> s[CombatStat.BLOCK.ordinal()] += 1000;
                    case BLUNT -> s[CombatStat.PIERCE.ordinal()] += 2400;
                    case CROSSBOW -> s[CombatStat.CRIT.ordinal()] += 1000;
                    case METAL -> s[CombatStat.PIERCE.ordinal()] += 3000;
                    case WOOD -> s[CombatStat.LIFESTEAL.ordinal()] += 600;
                    case WATER -> s[CombatStat.MP_REGEN.ordinal()] += 3;
                    case EARTH -> s[CombatStat.BLOCK.ordinal()] += 1300;
                    default -> { }
                }
            }
            for (CombatStat stat : CombatStat.values()) {
                s[stat.ordinal()] = stat.clamp(s[stat.ordinal()]);
            }
            return new CombatStats(weapon, s, traits.mpRegenTenths());
        }
    }

    private static final int HIT_CAP_BP = 9900;
    private static final int SWING_MS = 2000;
    /** 防御平铺值折算伤害减免的基准:DEF/(400+DEF),DEF 400 时约 50% */
    private static final int DEF_SOFT_CAP = 400;
    /** 暴击基础倍率(CRIT_DMG 为额外加成,10000 = +100%) */
    private static final int CRIT_BASE_BP = 5000;
    /** 任何人的基准暴击/闪避(沿用旧口径 5% / 8%,属性在此之上叠加) */
    private static final int BASE_CRIT_BP = 500;
    private static final int BASE_DODGE_BP = 800;

    private static int armorResistanceBp(int defense) {
        int value = Math.max(0, defense);
        return (int) (10000L * value / (DEF_SOFT_CAP + value));
    }

    public record Derived(long maxHp, long maxMp, double armor, double elementResist,
                          int hitBp, int intervalMs, int critBp, long damage) {}

    public static Derived derived(Loadout gear, int powerBp) {
        gear = gear.atLevel(1);
        CombatStats stats = gear.stats();
        int hit = hitBp(gear.weapon(), stats.hitBonusBp(), 0);
        int elementResist = Math.max(Math.max(stats.value(CombatStat.RES_METAL), stats.value(CombatStat.RES_WOOD)),
                Math.max(Math.max(stats.value(CombatStat.RES_WATER), stats.value(CombatStat.RES_FIRE)),
                        stats.value(CombatStat.RES_EARTH)));
        return new Derived(maxHp(gear), playerMpMax(gear), stats.value(CombatStat.DEF), elementResist / 10000.0, hit,
                (SWING_MS * 10000 + stats.speedBp() / 2) / stats.speedBp(),
                stats.previewCritBp(), basicDamage(gear.weapon(), stats, attack(gear, powerBp)));
    }

    private static int hitBp(AttackType weapon, int bonus, int dodge) {
        return Math.clamp((weapon == null ? 8500 : weapon.accuracy) + bonus - dodge, 1000, HIT_CAP_BP);
    }

    static int critBp(AttackType weapon, int bonus, int hit) {
        int ranged = weapon != null && weapon.group == AttackType.Group.RANGED ? hit * 3 / 10 : 0;
        return Math.clamp(bonus + ranged, 0, 7500);
    }

    private static boolean scatter(AttackType weapon, CombatStats stats) {
        return weapon == AttackType.BOW && stats.value(CombatStat.AREA_DMG) > stats.value(CombatStat.SINGLE_DMG);
    }

    private static boolean area(AttackType weapon, CombatStats stats, BattleSkillDef def) {
        if (def != null) return !BattleSkillDef.SHAPE_SINGLE.equals(def.shape());
        return weapon == AttackType.SLASH || scatter(weapon, stats);
    }

    private static boolean matches(AttackType weapon, BattleSkillDef def) {
        return weapon != null && weapon == def.affinity();
    }

    /** 仅看招式形态，不因阵中剩下一人而改变。传 null 算普攻首击，另有敌方抗性和生命条件。 */
    public static int skillDamageBp(AttackType weapon, CombatStats stats, BattleSkillDef def) {
        boolean group = area(weapon, stats, def);
        int multiplier = 10000 + stats.value(group ? CombatStat.AREA_DMG : CombatStat.SINGLE_DMG);
        if (def == null) return (scatter(weapon, stats) ? multiplier * 80 / 100 : multiplier) - 10000;
        multiplier = multiplier * (10000 + stats.skillDamageBp()) / 10000;
        if (weapon != null && (weapon.group.name().equals(def.channel())
                || BattleSkillDef.CHANNEL_INHERIT.equals(def.channel()))) {
            int style = switch (weapon) {
                case THRUST -> group ? 85 : 100;
                case SLASH -> group ? 112 : 92;
                case THROW -> group ? 110 : 100;
                case BASH -> BattleSkillDef.SCHOOL_DEFENSE.equals(def.school()) ? 112 : 100;
                default -> 100;
            };
            multiplier = multiplier * style / 100;
        }
        if (matches(weapon, def)) multiplier = multiplier * 115 / 100;
        return multiplier - 10000;
    }

    public static int restorePowerBp(AttackType weapon, BattleSkillDef def, int level) {
        int power = def.scaledPower(level);
        return weapon == AttackType.WATER && matches(weapon, def) ? power * 115 / 100 : power;
    }

    private static long basicDamage(AttackType weapon, CombatStats stats, long attack) {
        long raw = attack * (weapon == null ? 90 : weapon.damagePercent) / 100;
        return Math.max(1, raw * (10000 + skillDamageBp(weapon, stats, null)) / 10000);
    }

    /** 玩家主动、正面且非瞬时的效果才延长。对手状态、被动和伤害持续时间沿用目录。 */
    public static int effectDurationMs(AttackType weapon, CombatStats stats, BattleSkillDef def,
                                       BattleSkillDef.Effect effect) {
        int base = effect.durationMs();
        if (effect.valueBp() <= 0 || BattleSkillDef.SCHOOL_MONSTER.equals(def.school())
                || BattleSkillDef.TYPE_PASSIVE.equals(def.type())
                || BattleSkillDef.TYPE_DEBUFF.equals(def.type()) || BattleSkillDef.TYPE_DOT.equals(def.type())
                || Encounter.isControl(effect.stat()) || Encounter.isFoeStat(effect.stat())
                || Encounter.isInstant(effect.stat()) || BattleSkillDef.STAT_CLEANSE.equals(effect.stat())) return base;
        long duration = (long) base * (10000 + stats.value(CombatStat.BUFF_DURATION));
        if (weapon == AttackType.EARTH && matches(weapon, def)) duration = duration * 115 / 100;
        return (int) Math.min(Integer.MAX_VALUE - MAX_TIME_MS, duration / 10000);
    }

    /**
     * 实战属性视图:装备 + 职业训练叠好后按 {@link CombatStat} 读取,派生出伤害/命中等常用值。
     * 只读,不改装备数组。
     */
    public static final class CombatStats {
        private final AttackType weapon;
        private final int[] stats;
        private final int traitMpRegenTenths;

        CombatStats(AttackType weapon, int[] stats, int traitMpRegenTenths) {
            this.weapon = weapon;
            this.stats = stats;
            this.traitMpRegenTenths = traitMpRegenTenths;
        }

        public int value(CombatStat stat) {
            return stats[stat.ordinal()];
        }

        /** 出手速率:武器基础速率 ×(1 + 攻速加成) */
        public int speedBp() {
            return HomesteadDuel.speedBp(weapon) * (10000 + value(CombatStat.ATK_SPEED)) / 10000;
        }

        public int critBp() {
            return Math.min(7500, BASE_CRIT_BP + value(CombatStat.CRIT));
        }

        /** 未选择敌人时按零闪避折算远程命中带来的暴击，与基础战斗预览一致。 */
        public int previewCritBp() {
            return HomesteadDuel.critBp(weapon, critBp(), hitBp(weapon, hitBonusBp(), 0));
        }

        /** 暴击倍率(含基础 50%);CRIT_DMG 是额外加成 */
        public int critDamageBp() {
            return CRIT_BASE_BP + value(CombatStat.CRIT_DMG);
        }

        public int hitBonusBp() {
            return value(CombatStat.ACCURACY);
        }

        /** 对应通道的闪避;攻击通道为空时按近战 */
        public int dodgeBp(AttackType.Group group) {
            int bonus = switch (group == null ? AttackType.Group.MELEE : group) {
                case MELEE -> value(CombatStat.DODGE_MELEE);
                case RANGED -> value(CombatStat.DODGE_RANGED);
                case MAGIC -> value(CombatStat.DODGE_MAGIC);
            };
            return Math.min(5000, BASE_DODGE_BP + bonus);
        }

        /** 面板展示:三通道闪避取最高 */
        public int evadeBp() {
            return Math.max(dodgeBp(AttackType.Group.MELEE),
                    Math.max(dodgeBp(AttackType.Group.RANGED), dodgeBp(AttackType.Group.MAGIC)));
        }

        /** 对应通道的防御减伤(DEF + 通道防御折算) */
        public int defenseBp(AttackType.Group group) {
            int defense = value(CombatStat.DEF) + switch (group == null ? AttackType.Group.MELEE : group) {
                case MELEE -> value(CombatStat.DEF_MELEE);
                case RANGED -> value(CombatStat.DEF_RANGED);
                case MAGIC -> value(CombatStat.DEF_MAGIC);
            };
            return armorResistanceBp(defense);
        }

        public int physicalResistBp() {
            return defenseBp(AttackType.Group.MELEE);
        }

        public int magicResistBp() {
            return defenseBp(AttackType.Group.MAGIC);
        }

        public int blockBp() {
            return value(CombatStat.BLOCK);
        }

        public int lifeStealBp() {
            return value(CombatStat.LIFESTEAL);
        }

        public int pierceBp() {
            return value(CombatStat.PIERCE);
        }

        public int reflectBp() {
            return value(CombatStat.REFLECT);
        }

        public int controlResistBp() {
            return value(CombatStat.TENACITY);
        }

        public int critResistBp() {
            return value(CombatStat.CRIT_RESIST);
        }

        public int skillDamageBp() {
            return value(CombatStat.SKILL_DMG);
        }

        public int bossDamageBp() {
            return value(CombatStat.BOSS_DMG);
        }

        public int castSpeedBp() {
            return value(CombatStat.CAST_SPEED);
        }

        public int cooldownBp() {
            return value(CombatStat.CDR);
        }

        public int mpCostBp() {
            return value(CombatStat.MP_COST);
        }

        public int healBonusBp() {
            return value(CombatStat.HEAL_BONUS);
        }

        public int hpRegen() {
            return value(CombatStat.HP_REGEN);
        }

        public int mpRegen() {
            return value(CombatStat.MP_REGEN);
        }

        /** 职业训练给的每秒回蓝(十分位),保留旧口径 */
        public int mpRegenTenths() {
            return traitMpRegenTenths;
        }

        /** 下发视图(战报头部/面板用;键名沿用旧口径,新增项只增不改) */
        public Map<String, Object> view() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("speedBp", speedBp());
            out.put("critBp", previewCritBp());
            out.put("critDmgBp", critDamageBp());
            out.put("hitBonusBp", hitBonusBp());
            out.put("evadeBp", evadeBp());
            out.put("physicalResistBp", physicalResistBp());
            out.put("magicResistBp", magicResistBp());
            out.put("blockBp", blockBp());
            out.put("lifeStealBp", lifeStealBp());
            out.put("pierceBp", pierceBp());
            out.put("reflectBp", reflectBp());
            out.put("controlResistBp", controlResistBp());
            out.put("critResistBp", critResistBp());
            out.put("skillDmgBp", skillDamageBp());
            out.put("singleDmgBp", value(CombatStat.SINGLE_DMG));
            out.put("areaDmgBp", value(CombatStat.AREA_DMG));
            out.put("buffDurationBp", value(CombatStat.BUFF_DURATION));
            out.put("bossDmgBp", bossDamageBp());
            out.put("castSpeedBp", castSpeedBp());
            out.put("cooldownBp", cooldownBp());
            out.put("mpCostBp", mpCostBp());
            out.put("healBonusBp", healBonusBp());
            out.put("hpRegen", hpRegen());
            out.put("mpRegen", mpRegen());
            out.put("dodgeMeleeBp", value(CombatStat.DODGE_MELEE));
            out.put("dodgeRangedBp", value(CombatStat.DODGE_RANGED));
            out.put("dodgeMagicBp", value(CombatStat.DODGE_MAGIC));
            return out;
        }
    }

    public record Matchup(int hitBp, int dodgeBp, int resistBp) {}

    /**
     * 一只敌人的模板、它的技能模板与血量档(终局首领 ×1.3)。
     * scaleBp 是整波只数的强度折算:一窝怪总血与总伤害控制在单只的 2~2.5 倍内,
     * 否则三只同时出手会让副本变成数值墙。
     * toughBp 与 attackToughBp 分别叠加地区深度和所选难度，再按本波只数折算血量和伤害。
     */
    public record Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp,
                      int attackToughBp, int slot, String code) {
        public Foe {
            skills = skills == null ? List.of() : List.copyOf(skills);
            scaleBp = scaleBp <= 0 ? 10000 : Math.clamp(scaleBp, 1000, 10000);
            toughBp = toughBp <= 0 ? 10000 : Math.clamp(toughBp, 1000, 10_000_000);
            attackToughBp = attackToughBp <= 0 ? 10000 : Math.clamp(attackToughBp, 1000, finalBoss ? 3_300_000 : 1_000_000);
            slot = HomesteadFormation.slot(slot);
            code = code == null ? (def == null ? "" : def.name()) : code;
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp,
                   int attackToughBp, int slot) {
            this(def, finalBoss, skills, scaleBp, toughBp, attackToughBp, slot,
                    def == null ? "" : def.name());
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp, int attackToughBp) {
            this(def, finalBoss, skills, scaleBp, toughBp, attackToughBp, HomesteadFormation.CENTER);
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp, int toughBp) {
            this(def, finalBoss, skills, scaleBp, toughBp, toughBp);
        }

        public Foe(BattleDef def, boolean finalBoss, List<SkillSlot> skills, int scaleBp) {
            this(def, finalBoss, skills, scaleBp, 10000);
        }

        public Foe(BattleDef def, boolean finalBoss) {
            this(def, finalBoss, List.of(), 10000, 10000);
        }

        public long maxHp() {
            return Math.max(1, enemyMax(def, finalBoss, code) * scaleBp / 10000 * toughBp / 10000);
        }
    }

    public static int speedBp(AttackType type) {
        return speedBp(type == null ? 12 : type.interval);
    }

    public static int baseIntervalMs(AttackType type) {
        return interval(speedBp(type));
    }

    /** 旧怪物弓弩与同名玩家武器的间隔不同。 */
    public static int monsterIntervalMs(AttackType type) {
        return interval(speedBp(type.monsterInterval()));
    }

    private static int speedBp(int interval) {
        return (100_000 + interval / 2) / interval;
    }

    static int interval(int speed) {
        return Math.max(1, (SWING_MS * 10000 + speed / 2) / speed);
    }

    public static Matchup matchup(BattleDef monster, AttackType weapon) {
        int accuracy = weapon == null ? 8500 : weapon.accuracy;
        if (weapon == null) {
            int dodge = monster.dodge() == AttackType.Group.MELEE ? 2200 : 600;
            return new Matchup(accuracy - dodge, dodge, 0);
        }
        var defense = monster.defenses().get(weapon);
        return new Matchup(Math.clamp(accuracy - defense.dodgeBp(), 1000, HIT_CAP_BP), defense.dodgeBp(), defense.resistBp());
    }

    public static Matchup equippedMatchup(BattleDef monster, Loadout gear) {
        return equippedMatchup(monster, gear.weapon(), gear.stats());
    }

    private static Matchup equippedMatchup(BattleDef monster, AttackType weapon, CombatStats stats) {
        var base = matchup(monster, weapon);
        return new Matchup(hitBp(weapon, stats.hitBonusBp(), base.dodgeBp()), base.dodgeBp(),
                piercedResistance(base.resistBp(), stats.pierceBp()));
    }

    private static int piercedResistance(int resist, int pierceBp) {
        return resist > 0 ? resist * (10000 - pierceBp) / 10000 : resist;
    }

    /** 普攻基础攻击(武器通道 + 五行加成),powerBp 是生活加成里的战力倍率 */
    public static long attack(Loadout gear, int powerBp) {
        AttackType weapon = gear.weapon();
        return attackFor(gear, weapon, weapon, powerBp);
    }

    /**
     * 某条攻击通道的伤害基数:职业基础 + 通用攻击 + 通道攻击 +(法术时)五行攻击。
     * channel 决定读哪一路攻击属性,element 只为五行法术补对应加成。
     */
    public static long attackFor(Loadout gear, AttackType channel, AttackType element, int powerBp) {
        Loadout leveled = gear.atLevel(1);
        int base = leveled.professions().baseAttack(leveled.weapon());
        long bonus = leveled.stat(CombatStat.ATK);
        if (channel != null) {
            bonus += leveled.stat(CombatStat.attackOf(channel));
        }
        CombatStat elementStat = CombatStat.elementAttackOf(element);
        if (elementStat != null) {
            bonus += leveled.stat(elementStat);
        }
        return (base + bonus) * (10000L + powerBp) / 10000;
    }

    /** 技能通道:默认跟武器走(与旧口径一致) */
    public static AttackType channelOf(AttackType weapon) {
        return weapon;
    }

    /** 技能元素:只有五行法术武器自带元素,其余为无属性 */
    public static AttackType elementOf(AttackType weapon) {
        return CombatStat.elementAttackOf(weapon) == null ? null : weapon;
    }

    public static boolean wins(BattleDef monster, int level, Loadout gear, int powerBp, long seed) {
        long max = maxHp(level, gear);
        return fight(monster, level, gear, powerBp, seed, max, max, false, (missing) -> 0).won();
    }

    public record Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals, int turns,
                          String attackType, long damageTaken, int durationMs) {
        public Outcome(boolean won, long hp, long damage, int swings, int hits, int crits, int meals,
                       int turns, String attackType, long damageTaken) {
            this(won, hp, damage, swings, hits, crits, meals, turns, attackType, damageTaken, 0);
        }
    }
    public static long maxHp(Loadout gear) {
        Loadout leveled = gear.atLevel(1);
        return leveled.professions().maxHp(leveled.stat(CombatStat.HP));
    }

    public static long maxHp(int level, Loadout gear) { return maxHp(gear.atLevel(level)); }

    /** 玩家蓝量上限:职业精神等级 + 装备 MP */
    public static long playerMpMax(Loadout gear) {
        Loadout leveled = gear.atLevel(1);
        return leveled.professions().maxMp() + leveled.stat(CombatStat.MP);
    }

    /** 怪物蓝量上限:按战力给,够放两三次模板技能 */
    public static long enemyMpMax(int power) { return 30L + Math.max(0, power) / 4; }

    public static long enemyMax(BattleDef monster, boolean finalBoss) {
        return enemyMax(monster, finalBoss, null);
    }

    static long enemyMax(BattleDef monster, boolean finalBoss, String code) {
        return (long) monster.stats().hp() * (finalBoss ? 130 : 100) / 100;
    }

    /** 一波多只怪的总血量上限(战报与血条用) */
    public static long groupMax(List<Foe> foes) {
        long sum = 0;
        for (Foe foe : foes) sum += foe.maxHp();
        return Math.max(1, sum);
    }

    // ---------------------------------------------------------------- 主动技能层

    /** 一路技能栏上的技能与它当前的等级 */
    public record SkillSlot(BattleSkillDef def, int level, HomesteadCombatBook.Trigger trigger) {
        public SkillSlot(BattleSkillDef def, int level) { this(def, level, HomesteadCombatBook.Trigger.ALWAYS); }
        public SkillSlot {
            level = Math.max(1, level);
        }
        public String code() {
            return def.code();
        }
    }

    /** 一场战斗用的技能栏:顺序即优先级 */
    public record SkillBook(List<SkillSlot> slots) {
        public static final SkillBook EMPTY = new SkillBook(List.of());
        public SkillBook {
            slots = slots == null ? List.of() : List.copyOf(slots);
        }
    }

    /** 一场战斗的技能配置;passives 是学会后被动的常驻效果,不进技能栏也不占出手 */
    public record BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, List<SkillSlot> passives,
                             long playerMpMax, long enemyMpMax, HomesteadEncounter run) {
        public BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, List<SkillSlot> passives,
                          long playerMpMax, long enemyMpMax) {
            this(skills, monsterSkills, passives, playerMpMax, enemyMpMax, null);
        }

        public BattlePlan in(HomesteadEncounter encounter) {
            return new BattlePlan(skills, monsterSkills, passives, playerMpMax, enemyMpMax, encounter);
        }

        public static final BattlePlan NONE = new BattlePlan(SkillBook.EMPTY, List.of(), List.of(), 0, 0);
        public BattlePlan(SkillBook skills, List<SkillSlot> monsterSkills, long playerMpMax, long enemyMpMax) {
            this(skills, monsterSkills, List.of(), playerMpMax, enemyMpMax);
        }
        public BattlePlan {
            skills = skills == null ? SkillBook.EMPTY : skills;
            monsterSkills = monsterSkills == null ? List.of() : List.copyOf(monsterSkills);
            passives = passives == null ? List.of() : List.copyOf(passives);
        }
    }

    /**
     * 一条对局事件:actor 0=玩家 1=怪物;hp/mp 是该角色事件后的数值(怪物侧为整波合计)。
     * kind:BASIC 普攻 / SKILL 技能伤害 / HEAL 治疗 / BUFF 增益或减益 / DOT 持续伤害 /
     *       EAT 吃干粮 / REFLECT 反弹 / END 收尾(其掉血为终局血量)。
     * hits 是这一手实际命中的每个站位(slot=九宫格格号,hp=该只剩余血量);AOE 一条事件多目标。
     * actorSlot 是出手者（控制/打断事件为受控者），targetSlot 是首目标，玩家均为 -1。
     * nextAtMs 是该角色下一次行动的波内绝对时刻。普通受击不改变对方的时钟。
     */
    public record Hit(int slot, long value, long hp) {}
    public record Event(int turn, int actor, String kind, String skill, long value, long hp, long mp, int atMs,
                        List<Hit> hits, int actorSlot, int targetSlot, int nextAtMs) {
        public Event {
            hits = hits == null ? List.of() : List.copyOf(hits);
        }
    }

    /** 一场战斗的完整结果:聚合结论 + 逐回合事件 + 各技能施放次数(用于熟练度) */
    public record ControlSummary(int actor, int targetIndex, int successes, int resisted, int immune,
                                 int interrupted, int controlledMs, int frozenMs) {}
    /** 一波的实际恢复量，排除自然回复、技能和溢出部分。即使关闭逐事件回放也会统计。 */
    public record Recovery(long foodHp, long drinkMp, long regenHp, long regenMp) {
        public boolean used() { return foodHp > 0 || drinkMp > 0 || regenHp > 0 || regenMp > 0; }
    }

    public record BattleReport(Outcome outcome, List<Event> events, Map<String, Integer> casts,
                               List<ControlSummary> controls, Recovery recovery,
                               int playerReadyAtMs, Map<Integer, Integer> foeReadyAtMs) {}

    /** 回气回调按「可容纳点数、最低所需点数」选择一份。持续效果取开战时快照。 */
    public record Provisions(LongUnaryOperator heal, LongBinaryOperator drink, int regenHpBp, int regenMpBp) {
        public static final int COOLDOWN_MS = 5_000;
        private static final int LIMIT_PER_WAVE = 2;

        public Provisions {
            regenHpBp = Math.clamp(regenHpBp, 0, 10_000);
            regenMpBp = Math.clamp(regenMpBp, 0, 10_000);
        }
    }

    public static final String EVENT_BASIC = "BASIC";
    public static final String EVENT_SKILL = "SKILL";
    public static final String EVENT_HEAL = "HEAL";
    public static final String EVENT_BUFF = "BUFF";
    public static final String EVENT_DOT = "DOT";
    public static final String EVENT_EAT = "EAT";
    public static final String EVENT_DRINK = "DRINK";
    public static final String EVENT_REFLECT = "REFLECT";
    public static final String EVENT_END = "END";

    public static Outcome fight(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                long playerMax, long startingHp, boolean finalBoss,
                                LongUnaryOperator heal) {
        return duel(List.of(new Foe(monster, finalBoss)), level, gear, powerBp, seed, playerMax, startingHp, heal,
                BattlePlan.NONE, 0).outcome();
    }

    /**
     * 单只怪的战斗(旧口径,等同于只有一只的群战)。
     * maxEvents<=0 时不记录事件(挂机批量结算只累计施放次数)。
     */
    public static BattleReport duel(BattleDef monster, int level, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, boolean finalBoss,
                                    LongUnaryOperator heal, BattlePlan plan, int maxEvents) {
        return duel(List.of(new Foe(monster, finalBoss)), level, gear, powerBp, seed, playerMax, startingHp, heal,
                plan, maxEvents);
    }

    /** 一波多只怪的战斗;事件上限见 MAX_EVENTS,收尾事件总会保留。 */
    public static BattleReport duel(List<Foe> foes, int level, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents) {
        return duel(foes, gear.atLevel(level), powerBp, seed, playerMax, startingHp, heal, plan, maxEvents);
    }

    public static BattleReport duel(List<Foe> foes, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents) {
        return duel(foes, gear, powerBp, seed, playerMax, startingHp, heal, plan, maxEvents, null);
    }

    /** 由结算方在战备与穿戴同系时按波创建。即使关闭逐事件记录，仍可查到这一波是否实际触发。 */
    public static final class Tactic {
        private final String skill;
        private boolean triggered;

        public Tactic(String skill) { this.skill = skill; }

        public boolean triggered() { return triggered; }

        private boolean take(String match) {
            if (triggered || !match.equals(skill)) return false;
            triggered = true;
            return true;
        }
    }

    public static BattleReport duel(List<Foe> foes, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents, Tactic tactic) {
        return duel(foes, gear, powerBp, seed, playerMax, startingHp, heal, plan, maxEvents, tactic, null);
    }

    public static BattleReport duel(List<Foe> foes, Loadout gear, int powerBp, long seed,
                                    long playerMax, long startingHp, LongUnaryOperator heal,
                                    BattlePlan plan, int maxEvents, Tactic tactic, HomesteadWildCombat.Context wild) {
        return duelWithProvisions(foes, gear, powerBp, seed, playerMax, startingHp,
                new Provisions(heal, null, 0, 0), plan, maxEvents, tactic, wild);
    }

    public static BattleReport duelWithProvisions(List<Foe> foes, Loadout gear, int powerBp, long seed,
                                                  long playerMax, long startingHp, Provisions provisions,
                                                  BattlePlan plan, int maxEvents, Tactic tactic, HomesteadWildCombat.Context wild) {
        // 仅允许单敌奇境波，显式上下文与服务端波次编码必须匹配。
        if (wild != null && (foes.size() != 1 || !wild.matches(foes.getFirst().code()))) wild = null;
        return new Encounter(foes, gear.atLevel(1), powerBp, seed, playerMax, startingHp, provisions,
                plan == null ? BattlePlan.NONE : plan, maxEvents, tactic, wild).run();
    }

    private record Buff(String stat, int value, int expiresMs) {}
    private record Dot(String skill, long damage, int nextTickMs, int expiresMs, int owner, boolean incoming) {}

    /** One independent action clock. Cooldowns start on completion or interruption. */
    private static final class ActorClock {
        int readyAtMs;
        int castStartMs;
        boolean drinkBoost;
        SkillSlot casting;
        int frozenUntil;
        int controlledUntil, controlledMs, frozenMs;
        int resisted, immune, interrupted;
        int controls;
        int controlTimeMs;
        final Map<String, Integer> cooldowns = new LinkedHashMap<>();

        void startCooldown(String skill, int now, int duration) {
            int adjusted = drinkBoost ? duration * 9 / 10 : duration;
            cooldowns.put(skill, now + Math.max(0, adjusted));
            drinkBoost = false;
        }

        ControlSummary summary(int actor, int index, int end) {
            return new ControlSummary(actor, index, controls, resisted, immune, interrupted,
                    controlledMs - Math.max(0, controlledUntil - end), frozenMs - Math.max(0, frozenUntil - end));
        }
    }

    private static final class FoeState {
        final BattleDef def;
        final boolean finalBoss;
        final List<SkillSlot> skills;
        final int scaleBp;
        final int toughBp;
        final int slot;
        final long maxHp;
        long hp;
        long mp;
        final long mpMax;
        boolean alive = true;
        int defeatedAtMs = MAX_TIME_MS;
        final ActorClock clock = new ActorClock();
        final List<Buff> buffs = new ArrayList<>();
        final int index;

        final HomesteadEncounter.Trait trait;
        int exposedUntil;
        int nextSkill;

        FoeState(Foe foe, int index) {
            this.def = foe.def();
            this.trait = HomesteadEncounter.trait(foe.code());
            this.finalBoss = foe.finalBoss();
            this.skills = foe.skills();
            this.scaleBp = foe.scaleBp();
            this.toughBp = foe.attackToughBp();
            this.slot = foe.slot();
            this.index = index;
            this.maxHp = foe.maxHp();
            this.hp = this.maxHp;
            this.mpMax = def.stats().mp();
            for (SkillSlot skill : skills) {
                if (!BattleSkillDef.TYPE_PASSIVE.equals(skill.def().type())) continue;
                for (var effect : skill.def().effects()) {
                    buffs.add(new Buff(effect.stat(), skill.def().scaledEffect(effect, skill.level()), Integer.MAX_VALUE));
                }
            }
            this.mp = mpMax;
        }

        long hurt(long value, int atMs) {
            long applied = Math.min(hp, value);
            hp -= applied;
            if (hp == 0) {
                alive = false;
                defeatedAtMs = atMs;
            }
            return applied;
        }
    }

    private static final class Encounter {
        private final List<FoeState> foes;
        private final Loadout gear;
        private final AttackType weapon;
        private final CombatStats ratings;
        private final long seed;
        private final long playerMax;
        private final Provisions provisions;
        private int drinks, nextMealMs, nextDrinkMs;
        private long foodHp, drinkMp, regenHp, regenMp, hpRemainder, mpRemainder;
        private final BattlePlan plan;
        private final HomesteadEncounter run;
        private final Tactic tactic;
        private final HomesteadWildCombat.Context wild;
        private final int maxEvents;
        private final long enemyMaxAgg;
        private final int playerReadyAtMs;
        private final Map<Integer, Integer> foeReadyAtMs;
        private final long attackPower;
        private final int powerBp;
        private final long defenseDamage;
        private static final BattleSkillDef.Effect BLUNT_STUN =
                new BattleSkillDef.Effect(BattleSkillDef.STAT_STUN, 1, 0, 1200);
        private int bluntHits;
        private final long playerDamage;

        private long playerHp, playerMp;
        private long damageTaken;
        private int swings, hits, crits, meals, turn, now, serial, controlRoll, nextRegenMs = 1000, regenTenths;
        private final ActorClock playerClock = new ActorClock();
        private final Map<String, Integer> castCount = new LinkedHashMap<>();
        private final List<Buff> playerBuffs = new ArrayList<>();
        private final List<Dot> dots = new ArrayList<>();
        private final List<Event> events;


        Encounter(List<Foe> roster, Loadout gear, int powerBp, long seed,
                  long playerMax, long startingHp, Provisions provisions,
                  BattlePlan plan, int maxEvents, Tactic tactic, HomesteadWildCombat.Context wild) {
            this.gear = gear;
            this.weapon = gear.weapon();
            this.ratings = gear.stats();
            this.seed = seed;
            this.playerMax = playerMax;
            this.provisions = provisions;
            this.plan = plan;
            this.run = wild == null ? plan.run() : null;
            this.tactic = tactic;
            this.wild = wild;
            this.maxEvents = Math.clamp(maxEvents, 0, MAX_EVENTS);
            this.foes = new ArrayList<>(roster.size());
            // 按站位(列优先)排序后建状态:front/aliveFoes/出手顺序共用这一份顺序,dot 的 target.index 也就稳定
            var placed = new ArrayList<Foe>(roster);
            placed.sort(Comparator.comparingInt((Foe foe) -> HomesteadFormation.order(foe.slot())));
            for (int i = 0; i < placed.size(); i++) {
                foes.add(new FoeState(placed.get(i), i));
            }
            this.enemyMaxAgg = Math.max(1, groupMax(roster));
            this.playerHp = Math.min(startingHp, playerMax);
            this.playerMp = plan.playerMpMax();
            // 被动技能常驻:效果按技能等级放大,整场不失效(不进技能栏、不占出手)
            for (SkillSlot slot : plan.passives()) {
                for (BattleSkillDef.Effect effect : slot.def().effects()) {
                    playerBuffs.add(new Buff(effect.stat(), slot.def().scaledEffect(effect, slot.level()), Integer.MAX_VALUE));
                }
            }
            int bonus = run == null ? 0 : HomesteadEncounter.weaponBonus(gear.arts().route());
            this.attackPower = attack(gear, powerBp) * (100 + bonus) / 100;
            if (run != null) arts.resume();
            this.powerBp = powerBp;
            this.defenseDamage = 10L + gear.professions().levelOf("QI");
            // 普攻按武器倍率(100 = 100%)折一次,抗性在每次出手时按目标单独结算
            this.playerDamage = basicDamage(weapon, ratings, attackPower);
            this.events = maxEvents > 0 ? new ArrayList<>(Math.min(maxEvents, 24)) : null;
            playerReadyAtMs = interval(playerSpeed());
            playerClock.readyAtMs = playerReadyAtMs;
            var firstActions = new LinkedHashMap<Integer, Integer>();
            for (var foe : foes) {
                foe.clock.readyAtMs = interval(foeSpeed(foe));
                firstActions.put(foe.slot, foe.clock.readyAtMs);
            }
            foeReadyAtMs = Map.copyOf(firstActions);
        }

        BattleReport run() {
            while (now < MAX_TIME_MS && !allDead() && playerHp > 0) {
                int next = Math.min(nextRegenMs, playerClock.readyAtMs);
                for (var foe : foes) if (foe.alive) next = Math.min(next, foe.clock.readyAtMs);
                for (var dot : dots) next = Math.min(next, dot.nextTickMs());
                if ("STAFF_FIRE".equals(gear.arts().route())) {
                    for (int i = 0; i < foes.size(); i++) {
                        if (arts.burn[i] > 0) next = Math.min(next, arts.tick[i]);
                    }
                }
                now = Math.min(next, MAX_TIME_MS);
                if (next > now) break;
                playerBuffs.removeIf(buff -> buff.expiresMs() <= now);
                for (var foe : foes) foe.buffs.removeIf(buff -> buff.expiresMs() <= now);
                if (now == nextRegenMs) {
                    regenTenths += ratings.mpRegenTenths();
                    playerMp = Math.min(plan.playerMpMax(), playerMp + MP_REGEN + ratings.mpRegen() + regenTenths / 10);
                    regenTenths %= 10;
                    if (ratings.hpRegen() > 0) {
                        playerHp = Math.min(playerMax, playerHp + ratings.hpRegen());
                    }
                    recoverFromProvisions();
                    for (var foe : foes) foe.mp = Math.min(foe.mpMax, foe.mp + ENEMY_MP_REGEN);
                    nextRegenMs += 1000;
                }
                tickDots();
                if (playerHp > 0) arts.flameTick();
                if (playerHp <= 0 || allDead()) break;
                if (playerClock.readyAtMs == now) act(null);
                for (var foe : foes) if (foe.alive && playerHp > 0 && foe.clock.readyAtMs == now) act(foe);
            }
            return report();
        }

        private BattleReport report() {
            long enemyLeft = enemyHp();
            boolean won = playerHp > 0 && (allDead() || playerHp * enemyMaxAgg > enemyLeft * playerMax);
            if (won && run != null) arts.save();
            var outcome = new Outcome(won, won ? playerHp : 0, enemyMaxAgg - Math.max(0, enemyLeft), swings, hits, crits,
                    meals, turn, weapon == null ? "UNARMED" : weapon.name(), damageTaken, now);
            if (events != null) {
                if (events.size() >= maxEvents) {
                    events.removeLast();
                }
                events.add(new Event(turn, 0, EVENT_END, null, won ? 1 : 0, won ? playerHp : 0, playerMp,
                        now, List.of(), -1, -1, now));
            }
            List<ControlSummary> summaries = new ArrayList<>();
            summaries.add(playerClock.summary(0, 0, now));
            for (var foe : foes) summaries.add(foe.clock.summary(1, foe.index, Math.min(now, foe.defeatedAtMs)));
            return new BattleReport(outcome, events == null ? List.of() : List.copyOf(events),
                    Map.copyOf(castCount), List.copyOf(summaries), new Recovery(foodHp, drinkMp, regenHp, regenMp),
                    playerReadyAtMs, foeReadyAtMs);
        }

        private final BattleArts arts = new BattleArts();

        private final class BattleArts {
            // All meters belong to this wave. Weapon counters are mutually exclusive.
            int points, guardReady, until, ready, free, paid, cycle;
            int chain, attacks, casts, areaHits, stoneReady, wardReady, healingReady;
            long barrier;
            boolean marked, firstAid;
            long shield;
            int[] crossed = new int[9];
            boolean boosted, armed;
            FoeState lock;
            int[] burn = new int[9], tick = new int[9], count = new int[9];

            long storedBlock;
            int fury, thornsReady;

            void resume() {
                points = run.meter;
                attacks = run.hits;
                cycle = run.volleys;
                chain = run.melee;
                casts = run.spells;
                areaHits = run.cleaves;
                if ("STAFF_WATER".equals(gear.arts().route()) && points >= 40) {
                    free = 12;
                    points -= 40;
                }
            }

            void save() {
                run.meter = switch (gear.arts().route()) {
                    case "STAFF_WATER" -> points + (free > 0 ? 40 : 0);
                    case "GREATSWORD", "BOW_VOLLEY", "CROSSBOW_RAPID", "RICOCHET", "STAR_SABRE" -> points;
                    default -> 0;
                };
                run.hits = attacks;
                run.volleys = cycle;
                run.melee = chain;
                run.spells = casts;
                run.cleaves = areaHits;
            }

            boolean mid() {
                return gear.arts().level() >= 50;
            }

            boolean high() {
                return gear.arts().level() >= 75;
            }

            boolean top() {
                return gear.arts().level() >= 100;
            }

            void faster(int ms) {
                int before = playerClock.readyAtMs;
                playerClock.readyAtMs = Math.min(before, Math.max(now + 500, before - ms));
                if (before > playerClock.readyAtMs) {
                    emitPlayer(EVENT_BUFF, "ART_HASTE", before - playerClock.readyAtMs);
                }
            }

            long echo(FoeState t, int percent) {
                return echo(t, percent, 0);
            }

            long echo(FoeState t, int percent, int ignore) {
                return echo(t, percent, ignore, gear.arts().route());
            }

            long echo(FoeState t, int percent, int ignore, String name) {
                if (t == null || !t.alive || percent <= 0 || playerHp <= 0) return 0;
                int r = targetResist(t, weapon);
                if (r > 0) r = r * (100 - ignore) / 100;
                long raw = attackPower * percent * (10000 - r) / 1000000;
                long dealt = t.hurt(applyOutgoingBuffs(raw, t), now);
                emit(
                        EVENT_SKILL,
                        null,
                        t.slot,
                        "ART_" + name,
                        dealt,
                        List.of(new Hit(t.slot, dealt, t.hp)));
                return dealt;
            }

            void wave(int k, int p) {
                for (var f : foes) if (f.alive && k-- > 0) echo(f, p);
            }

            long defend(FoeState f, long v) {
                long save = 0;
                switch (gear.arts().route()) {
                    case "BASTION_SHIELD" -> {
                        if (now >= ready) {
                            save = v * (mid() ? 24 : 16) / 100;
                            points = Math.min(2, points + 1);
                            ready = now + 1800;
                        }
                    }
                    case "HAMMER" -> {
                        if (points == 0) {
                            points = 1;
                            save = v * (armed ? 35 : 10) / 100;
                            armed = false;
                        }
                    }
                    case "STAFF_WOOD" -> {
                        if (now >= until) shield = 0;
                        save = Math.min(shield, v);
                        shield -= save;
                        if (save > 0 && high()) armed = true;
                    }
                    case "STAFF_EARTH" -> {
                        if (now >= until) shield = 0;
                        if (shield == 0 && now >= ready) {
                            armed = false;
                            shield = playerMax * 4 / 100;
                            until = now + 5000;
                            ready = now + 8000;
                        }
                        if (shield > 0) {
                            save = Math.min(shield, v);
                            shield -= save;
                            if (shield == 0 && mid()) {
                                if (high()) wave(3, 32);
                                else echo(f, 38);
                            }
                        }
                    }
                }
                var art = gear.arts();
                if (run != null && (art.has("RAMPART_2") || art.has("BASTION_6")))
                    fury = Math.min(4, fury + 1);
                if (art.has("BASTION_6") && now >= wardReady && v >= playerMax / 25) {
                    barrier = playerMax * 3 / 100;
                    wardReady = now + 12000;
                }
                long absorb = Math.min(v - save, barrier);
                save += absorb;
                barrier -= absorb;
                if (art.has("SHELL") && now >= stoneReady && v - save > 0) {
                    save += (v - save) / 4;
                    stoneReady = now + (run != null && art.has("BASTION_3") ? 6000 : 9000);
                }
                if (art.has("RAMPART_2") && save > 0 && now >= healingReady) {
                    echo(f, 16, 0, "RAMPART");
                    healingReady = now + 4000;
                }
                if (run != null && save > 0) {
                    if ("BASTION_SHIELD".equals(art.route()))
                        storedBlock = Math.min(attackPower, storedBlock + save);
                    if ("STAFF_WOOD".equals(art.route()) && high() && now >= thornsReady) {
                        thornsReady = now + 5000;
                        echo(f, 24);
                        f.exposedUntil = Math.max(f.exposedUntil, now + 2500);
                    }
                }
                if (save > 0) emitPlayer(EVENT_BUFF, "ART_GUARD", save);
                return save;
            }

            void castDone(BattleSkillDef def) {
                if (playerHp <= 0) return;
                if (run != null && "STAFF_EARTH".equals(gear.arts().route())
                        && shield > 0 && now < until && "BUFF".equals(def.type())) {
                    wave(3, 35 + (int) (shield * 1000 / playerMax));
                    // 岩盾引爆只消耗一半，保留防守能力。
                    shield /= 2;
                }
                if (def.mp() > 0) {
                    casts++;
                    if (gear.arts().has("TREASURE_5") && casts % 4 == 0) faster(450);
                    if (gear.arts().has("ARCANIST_6") && casts % 3 == 0) {
                        playerMp = Math.min(plan.playerMpMax(), playerMp + 8);
                        if (gear.arts().has("ARCANIST_9")) echo(front(), 24, 0, "ARCANIST");
                    }
                }
                if (gear.arts().route().equals("STAFF_WATER")) {
                    if (boosted) {
                        if (mid()) faster(650);
                        if (top()) echo(front(), 40);
                        boosted = false;
                    }
                    if (paid > 0) {
                        points += paid;
                        paid = 0;
                    }
                    if (high() && def.type().equals("RESTORE")) points += 12;
                    if (points >= 40 && free == 0) {
                        points %= 40;
                        free = 12;
                    }
                    points = Math.min(points, 39);
                }
                if (gear.arts().route().equals("STAFF_EARTH")
                        && top()
                        && def.type().equals("BUFF")
                        && now >= guardReady) {
                    guardReady = now + 8000;
                    ready = Math.max(now, ready - 2000);
                    faster(700);
                }
            }

            void ignite(FoeState t, int stacks) {
                int i = t.index;
                if (burn[i] == 0) tick[i] = now + 1000;
                burn[i] = Math.min(mid() ? 3 : 1, burn[i] + stacks);
                count[i] = 4;
            }

            void flameTick() {
                if (!gear.arts().route().equals("STAFF_FIRE")) return;
                for (var f : foes) {
                    int i = f.index;
                    if (burn[i] == 0) continue;
                    if (f.alive && tick[i] <= now) {
                        echo(f, burn[i] * 4);
                        tick[i] += 1000;
                        if (--count[i] <= 0 && f.alive) burn[i] = 0;
                    }
                    if (!f.alive && burn[i] > 0) {
                        burn[i] = 0;
                        if (high() && front() != null && now >= ready) {
                            ignite(front(), 1);
                            ready = now + 1000;
                        }
                    }
                }
            }

            void weaponHit(
                    FoeState t,
                    boolean crit,
                    BattleSkillDef def,
                    List<Hit> hits,
                    long before,
                    long leech,
                    long heal) {
                if (playerHp <= 0 || weapon == null) return;
                boolean basic = def == null, single = !area(weapon, ratings, def);
                int n = hits.size();
                // Only a primary, direct single-target kill qualifies. Extra strikes cannot chain.
                if (foes.size() >= 6 && single && !t.alive) {
                    for (int i = foes.size() - 1; i >= 0; i--) {
                        if (foes.get(i).alive) {
                            echo(foes.get(i), 35, 0, "PURSUIT");
                            break;
                        }
                    }
                }
                var art = gear.arts();
                if (!basic && fury > 0) {
                    echo(front(), fury * 12, 0, art.has("RAMPART_2") ? "RAMPART" : "BASTION");
                    fury = 0;
                }
                attacks++;
                if (art.has("THUNDER") && attacks % (run != null && art.has("TREASURE_3") ? 4 : 5) == 0) echo(front(), 25, 0, "THUNDER");
                if (art.has("VITAL") && !firstAid && playerHp * 2 < playerMax) {
                    firstAid = true;
                    restoreHp(playerMax / (run != null && art.has("BASTION_3") ? 10 : 16), "ART_VITAL");
                }
                if (art.has("HUNT") && !marked && t.alive && t.hp * 4 <= t.maxHp) {
                    marked = true;
                    echo(t, run != null && art.has("MARKSMAN_3") ? 65 : 42, 0, "HUNT");
                }
                if (!basic) {
                    switch (def.code()) {
                        case "MELEE_CRESCENT" -> {
                            if (art.has("MOON"))
                                for (var f : foes)
                                    if (f.alive && f.slot % 3 == t.slot % 3) echo(f, run != null && art.has("VANGUARD_3") ? 40 : 25, 0, "MOON");
                        }
                        case "HUNT_RAIN" -> {
                            if (art.has("RAIN") && hits.stream().anyMatch(h -> h.hp() == 0)) {
                                int cut = run != null && art.has("MARKSMAN_3") ? 3000 : 2000;
                                playerClock.cooldowns.computeIfPresent(
                                        def.code(), (k, end) -> Math.max(now, end - cut));
                                emitPlayer(EVENT_BUFF, "ART_RAIN", cut);
                            }
                        }
                        case "EXORCISE_BLOOM" -> {
                            if (art.has("BLOOM"))
                                barrier = Math.min(playerMax / 20, barrier +
                                        (run != null && art.has("ARCANIST_3") ? leech : leech / 2));
                        }
                        case "MELEE_QUAKE" -> {
                            if (art.has("QUAKE"))
                                for (var f : foes) if (f.alive && f != t) echo(f, run != null && art.has("VANGUARD_3") ? 25 : 15, 0, "QUAKE");
                        }
                        default -> {}
                    }
                }
                if (n >= 2 && art.has("METEOR_2") && ++areaHits % 2 == 0) {
                    var all = aliveFoes();
                    if (!all.isEmpty()) echo(all.getLast(), 26, 0, "METEOR");
                }
                if (channelType(def) != weapon && weapon.group != AttackType.Group.MAGIC) return;
                if (weapon.group == AttackType.Group.MAGIC
                        && channelType(def).group != AttackType.Group.MAGIC) return;
                if (weapon.group == AttackType.Group.MELEE
                        && art.has("VANGUARD_6")
                        && ++chain % 4 == 0) {
                    faster(300);
                    if (art.has("VANGUARD_9")) echo(front(), 30, 0, "VANGUARD");
                }
                if (weapon.group == AttackType.Group.RANGED
                        && art.has("MARKSMAN_6")
                        && crit
                        && ++chain % 3 == 0) {
                    echo(front(), 18, 0, "MARKSMAN");
                    if (art.has("MARKSMAN_9"))
                        for (var a : aliveFoes().stream().limit(3).toList())
                            echo(a, 12, 0, "MARKSMAN");
                }
                switch (gear.arts().route()) {
                    case "STAR_SABRE" -> {
                        if (crit && ++points == 3) {
                            points = 0;
                            wave(3, 60);
                        }
                    }
                    case "BASTION_SHIELD" -> {
                        if (points > 0) {
                            if (def != null && BattleSkillDef.SCHOOL_DEFENSE.equals(def.school())) {
                                wave(3, points * 35 + (int) (storedBlock * 65 / Math.max(1, attackPower)));
                            } else {
                                echo(front(), points * 20 + (int) (storedBlock * 100 / Math.max(1, attackPower)));
                            }
                            storedBlock = 0;
                            if (high() && points == 2) faster(450);
                            if (top() && points == 2) wave(3, 22);
                            points = 0;
                        }
                    }
                    case "RICOCHET" -> {
                        if (++points == 2) {
                            points = 0;
                            int bounces = 0;
                            for (var f : foes)
                                if (f.alive && f != t) {
                                    echo(f, 28);
                                    if (++bounces >= (mid() ? 3 : 2)) break;
                                }
                            if (high() && bounces == 0) echo(t, 25);
                            if (top() && bounces > 0) echo(t, 30);
                        }
                    }
                    case "HAMMER" -> {
                        if (points > 0) {
                            points = 0;
                            echo(t.alive ? t : front(), 27);
                            if (mid()) faster(250);
                            if (high() && bluntHits > 0 && bluntHits % 4 == 0) {
                                echo(front(), 24);
                                if (top()) {
                                    armed = true;
                                }
                            }
                        }
                    }
                    case "MAUL" -> {
                        if (lock != t) {
                            points = 0;
                            lock = t;
                            armed = false;
                        }
                        if (armed) {
                            armed = false;
                            echo(t, basic ? 22 : 45);
                        }
                        if (!t.alive) {
                            if (front() != null) {
                                echo(front(), 18 + points * 10, mid() ? 80 : 0);
                                lock = front();
                                points = 0;
                            }
                            return;
                        }
                        if (++points == 3) {
                            points = 0;
                            if (run != null) t.exposedUntil = now + 6000;
                            echo(t, 95, mid() ? 80 : 0);
                            if (high()) armed = true;
                            if (top() && (t.finalBoss || t.def.kind().equals("BOSS"))) faster(1050);
                        }
                    }
                    case "LANCE" -> {
                        if (!single) return;
                        if (armed) {
                            armed = false;
                            echo(run != null && !t.alive ? front() : t, 35);
                        }
                        if (run != null) {
                            for (var next : foes) {
                                if (next != t && next.alive && next.slot / 3 == t.slot / 3) {
                                    echo(next, 55, 60);
                                    break;
                                }
                            }
                            if (high() && t.alive && t.hp * 5 <= t.maxHp) echo(t, 52, 75);
                        }
                        if (mid()
                                && before * 10 >= t.maxHp * 7
                                && t.hp * 10 < t.maxHp * 7
                                && t.alive
                                && (crossed[t.index] & 1) == 0) {
                            crossed[t.index] |= 1;
                            faster(350);
                        }
                        if (top()
                                && before * 10 > t.maxHp * 3
                                && t.hp * 10 <= t.maxHp * 3
                                && t.alive
                                && (crossed[t.index] & 2) == 0) {
                            crossed[t.index] |= 2;
                            echo(t, 48);
                        }
                        if (!t.alive && front() != null) {
                            armed = true;
                            if (high() && (crossed[t.index] & 1) == 0) faster(350);
                        }
                    }
                    case "GREATSWORD" -> {
                        points += Math.min(n, 3);
                        if (points >= 3) {
                            points -= 3;
                            wave(3, 27);
                            if (mid() && n >= 2) faster(250);
                            if (high() && n == 1) echo(front(), 43);
                            if (top() && ++cycle % 2 == 0) {
                                var a = aliveFoes();
                                if (!a.isEmpty()) echo(a.getLast(), 36);
                            }
                        }
                    }
                    case "BOW_AIM" -> {
                        if (!single) return;
                        if (t != lock) {
                            points = 0;
                            lock = t;
                        }
                        if (top() && armed && !basic) {
                            faster(600);
                            armed = false;
                        }
                        if (++points >= 3) {
                            points = 0;
                            echo(t.alive ? t : front(), run == null ? 49 : 85, mid() ? 50 : 0);
                            if (top()) armed = true;
                        }
                        if (!t.alive && front() != null) {
                            lock = front();
                            if (high()) points = Math.max(1, points);
                            faster(250);
                        }
                    }
                    case "BOW_VOLLEY" -> {
                        if (n < 2) {
                            if (high() && ++points >= 3) {
                                points = 0;
                                echo(t, 30);
                            }
                            return;
                        }
                        points += Math.min(n - 1, 2);
                        if (points >= 3) {
                            points -= 3;
                            var a = aliveFoes();
                            java.util.Collections.reverse(a);
                            for (int i = 0; i < Math.min(mid() ? 4 : 2, a.size()); i++)
                                echo(a.get(i), i < 2 ? 24 : 12);
                            if (top() && n >= 3) faster(400);
                        }
                    }
                    case "CROSSBOW_RAPID" -> {
                        if (!basic && !mid()) return;
                        if (++points >= (top() ? 2 : 3)) {
                            points = 0;
                            echo(high() && !t.alive ? front() : t, 32);
                            echo(high() && !t.alive ? front() : t, 32);
                            if (top() && ++cycle % 2 == 0) faster(300);
                        }
                    }
                    case "CROSSBOW_CRIT" -> {
                        if (lock != t || now >= until) {
                            points = 0;
                            lock = t;
                            armed = false;
                        }
                        if (crit) {
                            if (points == 0) {
                                points = 1;
                                until = now + 6000;
                                armed = false;
                                if (!t.alive) {
                                    lock = front();
                                }
                            } else {
                                points = 0;
                                echo(
                                        t.alive ? t : front(),
                                        high() && t.alive && t.hp * 2 <= t.maxHp ? 32 : 22);
                                if (top() && !t.alive && front() != null) {
                                    points = 1;
                                    lock = front();
                                    until = now + 6000;
                                    armed = false;
                                }
                            }
                        } else if (mid() && points == 1 && !armed) {
                            until += 2000;
                            armed = true;
                        }
                    }
                    case "STAFF_METAL" -> {
                        if (lock != t) {
                            armed = false;
                            lock = t;
                        }
                        if (armed) {
                            echo(t.alive ? t : front(), !basic && mid() ? 34 : 22, 100);
                            armed = false;
                            if (top() && !basic && t.alive) {
                                for (var f : foes)
                                    if (f != t && f.alive && f.slot / 3 == t.slot / 3) {
                                        echo(f, 22, 100);
                                        break;
                                    }
                            }
                        } else if (basic || high()) {
                            armed = true;
                            if (!t.alive) lock = front();
                        }
                    }
                    case "STAFF_WOOD" -> {
                        if (now >= until) shield = 0;
                        if (armed) {
                            armed = false;
                            echo(t, 12);
                        }
                        long increase =
                                Math.min(
                                        playerMax * 2 / 100, leech - heal + (mid() ? heal / 5 : 0));
                        long cap = playerMax * 5 / 100;
                        if (increase > 0) {
                            if (top() && shield + increase > cap && now >= ready) {
                                echo(t, 26);
                                ready = now + 6000;
                            }
                            shield = Math.min(cap, shield + increase);
                            until = now + 6000;
                        }
                    }
                    case "STAFF_WATER" -> {
                        if (basic) {
                            if (free > 0) {
                                free = 0;
                                echo(t.alive ? t : front(), 40);
                            } else {
                                points += 10;
                                if (points >= 40) {
                                    points -= 40;
                                    free = 12;
                                }
                            }
                        }
                    }
                    case "STAFF_FIRE" -> {
                        if (channelType(def) != weapon) return;
                        if (!t.alive && burn[t.index] == 0 && front() != null && now >= ready) {
                            ignite(front(), 1);
                            ready = now + 1000;
                        }
                        for (var h : hits)
                            for (var f : foes)
                                if (f.slot == h.slot() && f.alive) {
                                    int i = f.index;
                                    if (top() && burn[i] == 3) {
                                        echo(f, 65);
                                        burn[i] = 0;
                                        if (f.alive) ignite(f, 1);
                                    } else ignite(f, 1);
                                }
                        flameTick();
                    }
                    case "STAFF_EARTH" -> {
                        if (mid() && shield > 0 && now < until && !armed) {
                            echo(t, high() ? 36 : 23);
                            armed = true;
                        }
                    }
                }
            }
        }

        private void act(FoeState foe) {
            boolean player = foe == null;
            ActorClock clock = player ? playerClock : foe.clock;
            int swing = interval(player ? playerSpeed() : foeSpeed(foe));
            SkillSlot slot = clock.casting;
            if (slot != null) {
                clock.casting = null;
                int cooldown = slot.def().cdMs();
                if (player) cooldown = cooldown * (10000 - ratings.cooldownBp()) / 10000;
                clock.startCooldown(slot.code(), now, cooldown);
                clock.readyAtMs = now + swing + slot.def().recoverMs();
                if (player && run != null && efficientCast(slot.def())) {
                    clock.readyAtMs = now + Math.max(500, (swing + slot.def().recoverMs()) * 72 / 100);
                }
                long draw = HomesteadEngine.mix64(seed + serial++ * 0x9E3779B97F4A7C15L);
                if (player) {
                    castPlayer(slot, draw);
                    arts.castDone(slot.def());
                } else castFoe(foe, slot, draw);
                turn++;
                return;
            }
            slot = player ? pickPlayerSkill() : pickFoeSkill(foe);
            if (slot != null) {
                if (player) {
                    // 照常校验完整法力需求，起手时返还一半实耗。被打断也不会重复返还。
                    int cost = mpCost(slot.def());
                    playerMp -= cost;
                    if ("STAFF_WATER".equals(gear.arts().route())) {
                        arts.paid = cost;
                        arts.boosted = cost > 0 && arts.free > 0;
                        if (arts.boosted) arts.free = 0;
                    }
                    if (wild != null) wild.spent(cost);
                    if (cost > 0 && trigger("FORAGE")) playerMp += Math.ceilDiv(cost, 2);
                } else {
                    foe.mp -= slot.def().mp();
                }
                clock.casting = slot;
                clock.castStartMs = now;
                int duration = slot.def().castMs();
                if (player) {
                    duration = duration * 2000 / (2000 + gear.professions().levelOf("ATTACK"))
                            * (10000 - ratings.castSpeedBp()) / 10000;
                    if (run != null && (efficientCast(slot.def()) || skillCombo(slot.def()))) {
                        duration = duration * 70 / 100;
                        if (BattleSkillDef.TYPE_ATTACK.equals(slot.def().type()))
                            duration = Math.min(duration, Math.min(600, swing / 3));
                    }
                    // 回气饮品额外缩短前摇。多种叠加时至多缩短 10%。
                    duration = duration * (10000 - Math.min(1000, provisions.regenMpBp() * 10)) / 10000;
                }
                clock.readyAtMs = now + Math.max(1, duration);
                emit("CAST", foe, player ? skillTargetSlot(slot.def()) : -1,
                        slot.code(), clock.readyAtMs - now, List.of());
                if (player && slot.def().cdMs() > 0 && slot.def().mp() > 0) drink(slot.code(), 1L);
            } else {
                clock.readyAtMs = now + swing;
                long draw = HomesteadEngine.mix64(seed + serial++ * 0x9E3779B97F4A7C15L);
                if (player) basicPlayer(draw); else basicFoe(foe, draw);
                turn++;
            }
        }

        // ------------------------------------------------------------ 玩家出手

        private boolean efficientCast(BattleSkillDef def) {
            return matches(weapon, def) || (BattleSkillDef.TYPE_ATTACK.equals(def.type())
                    && area(weapon, ratings, def) && foes.stream().filter(f -> f.alive).limit(2).count() > 1);
        }

        private boolean skillCombo(BattleSkillDef def) {
            if (!BattleSkillDef.TYPE_ATTACK.equals(def.type())) return false;
            return switch (gear.arts().route()) {
                case "BASTION_SHIELD" -> arts.points > 0 && BattleSkillDef.SCHOOL_DEFENSE.equals(def.school());
                case "BOW_AIM" -> arts.armed && !area(weapon, ratings, def);
                case "STAFF_METAL", "MAUL" -> arts.armed && matches(weapon, def);
                case "STAFF_WATER" -> arts.free > 0 && def.mp() > 0;
                default -> false;
            };
        }

        // Conditional slots retain their priority. Rank only automatic attacks, without spending
        // mana or potions during the comparison. A guaranteed overkill can wait for the next foe.
        private int attackPriority(SkillSlot slot) {
            BattleSkillDef def = slot.def();
            if (!slot.trigger().equals(HomesteadCombatBook.Trigger.ALWAYS)
                    || !BattleSkillDef.TYPE_ATTACK.equals(def.type())) return 0;
            FoeState first = front();
            if (first == null) return -1;
            boolean single = !area(weapon, ratings, def);
            boolean lone = foes.stream().filter(f -> f.alive).limit(2).count() == 1;
            long strike = playerDamage * (10000 - targetResist(first, weapon)) / 10000;
            if (!skillCombo(def)) {
                if ((single || lone) && first.hp <= strike) return -1;
                if (!lone && single && area(weapon, ratings, null)) return -1;
                if (lone && area(weapon, ratings, null) && skillRaw(def, slot.level(), first) < strike * 5 / 4) return -1;
                if (!single && area(weapon, ratings, null) && foes.size() <= 3
                        && foes.stream().allMatch(f -> !f.alive || f.hp < playerDamage / 4)) return -1;
                if (single && !matches(weapon, def) && def.effects().isEmpty()
                        && skillRaw(def, slot.level(), first) < strike * 5 / 4) return -1;
            }
            if (skillCombo(def)) return 4;
            if (!single && !lone && targetsFor(def).size() >= 2) return 3;
            if (single && (lone || first.finalBoss)) return 2;
            if (lone && !single && !matches(weapon, def)
                    && skillRaw(def, slot.level(), first) < strike * 3 / 2) return -1;
            return 1;
        }

        private SkillSlot pickPlayerSkill() {
            List<SkillSlot> order = plan.skills().slots();
            if (run != null && weapon != null && !order.isEmpty()) {
                var priorities = new LinkedHashMap<SkillSlot, Integer>();
                for (var slot : order) priorities.put(slot, attackPriority(slot));
                var attacks = order.stream().filter(s -> priorities.get(s) > 0)
                        .sorted(Comparator.comparingInt((SkillSlot s) -> priorities.get(s)).reversed()).iterator();
                var sorted = new ArrayList<SkillSlot>();
                for (var slot : order) {
                    int rank = priorities.get(slot);
                    if (rank == 0) sorted.add(slot);
                    if (rank > 0) sorted.add(attacks.next());
                }
                order = sorted;
            }
            for (SkillSlot slot : order) {
                BattleSkillDef def = slot.def();
                if (playerClock.cooldowns.getOrDefault(def.code(), 0) > now) continue;
                if (("FOE_GROUP".equals(slot.trigger().kind()) || "FOE_SINGLE".equals(slot.trigger().kind()))
                        && ("FOE_GROUP".equals(slot.trigger().kind()) != (foes.stream().filter(f -> f.alive).limit(2).count() > 1))) continue;
                if (!slot.trigger().holds(playerHp, playerMax, playerMp, plan.playerMpMax(),
                        active(playerBuffs, BattleSkillDef.STAT_SILENCE) || active(playerBuffs, BattleSkillDef.STAT_BLIND),
                        front() != null && "BOSS".equals(front().def.kind()))) continue;
                if (active(playerBuffs, BattleSkillDef.STAT_SILENCE) && !hasEffect(def, BattleSkillDef.STAT_CLEANSE)) continue;
                if (BattleSkillDef.TYPE_HEAL.equals(def.type()) && playerHp * 100 >= playerMax * 95) continue;
                if (BattleSkillDef.TYPE_RESTORE.equals(def.type()) && playerMp * 100 >= plan.playerMpMax() * 95
                        && !hasEffect(def, BattleSkillDef.STAT_HEAL)) continue;
                int cost = mpCost(def);
                // 只有其余条件都满足且一份足以施放时，才在起手前救急。
                if (playerMp < cost && !drink(slot.code(), cost - playerMp)) continue;
                return slot;
            }
            return null;
        }

        private long drain(long total, int lifesteal) {
            long heal = total * lifesteal / 10000;
            if (run != null && run.protectedBoss() && weapon != null
                    && foes.size() == 1 && foes.getFirst().finalBoss && foes.getFirst().def.tough().contains(weapon))
                return heal / 4;
            return heal;
        }

        private void castPlayer(SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            castCount.merge(def.code(), 1, Integer::sum);
            String skill = def.code();
            switch (def.type()) {
                case BattleSkillDef.TYPE_ATTACK -> {
                    List<FoeState> targets = targetsFor(def);
                    List<Hit> hitList = new ArrayList<>(targets.size());
                    long before = targets.isEmpty() ? 0 : targets.getFirst().hp;
                    long total = 0;
                    swings++;
                    boolean hit = isHit(draw, playerHit(def));
                    boolean crit = hit && isCrit(draw, playerCrit(def));
                    if (hit) {
                        hits++;
                        if (crit) crits++;
                        for (FoeState target : targets) {
                            if (target == null || !target.alive) continue;
                            long value = applyOutgoingBuffs(skillRaw(def, level, target), target);
                            if (crit) value = critDamage(value);
                            long applied = directHit(target, value, def, crit);
                            total += applied;
                            hitList.add(new Hit(target.slot, applied, target.hp));
                        }
                    } else if (wild != null) {
                        wild.miss();
                    }
                    int lifesteal = Math.min(10000, ratings.lifeStealBp()
                            + instantValue(def, BattleSkillDef.STAT_LIFESTEAL)
                            + buffValue(playerBuffs, BattleSkillDef.STAT_LIFESTEAL));
                    long restored = Math.min(playerMax - playerHp, drain(total, lifesteal));
                    if (total > 0 && lifesteal > 0) {
                        restoreHp(restored, skill);
                    }
                    if (hit && !targets.isEmpty()) {
                        applyPlayerEffects(def, level, targets);
                        bluntStrike(targets.getFirst(), def);
                    }
                    emit(EVENT_SKILL, null, targets.isEmpty() ? -1 : targets.getFirst().slot, skill, total, hitList);
                    if (total > 0) arts.weaponHit(targets.getFirst(), crit, def, hitList, before,
                            drain(total, lifesteal), restored);
                }
                case BattleSkillDef.TYPE_DOT -> {
                    List<FoeState> targets = targetsFor(def);
                    for (FoeState target : targets) {
                        if (target == null || !target.alive) continue;
                        dots.add(new Dot(skill, dotPerTurn(def, level, target), now + 1000, now + def.durationMs(), target.index, false));
                    }
                    emit(EVENT_BUFF, null, skillTargetSlot(def), skill, 0, List.of());
                }
                case BattleSkillDef.TYPE_HEAL -> {
                    long restored = Math.min(playerMax - playerHp,
                            playerMax * def.scaledPower(level) / 10000
                                    * (10000 + ratings.healBonusBp()) / 10000);
                    restoreHp(restored, skill);
                }
                case BattleSkillDef.TYPE_RESTORE -> {
                    long restored = Math.min(plan.playerMpMax() - playerMp,
                            plan.playerMpMax() * restorePowerBp(weapon, def, level) / 10000);
                    playerMp += restored;
                    emitPlayer(EVENT_SKILL, skill, restored);
                    int healBp = instantValue(def, BattleSkillDef.STAT_HEAL);
                    if (healBp > 0) {
                        long hp = Math.min(playerMax - playerHp,
                                playerMax * healBp / 10000 * (10000 + ratings.healBonusBp()) / 10000);
                        restoreHp(hp, skill);
                    }
                }
                default -> {
                    applyPlayerEffects(def, level, targetsFor(def));
                    emit(EVENT_BUFF, null, skillTargetSlot(def), skill, 0, List.of());
                }
            }
        }

        private int skillTargetSlot(BattleSkillDef def) {
            if (!BattleSkillDef.TYPE_ATTACK.equals(def.type()) && !BattleSkillDef.TYPE_DOT.equals(def.type())
                    && !BattleSkillDef.TYPE_DEBUFF.equals(def.type())) return -1;
            var lead = front();
            return lead == null ? -1 : lead.slot;
        }

        /** 按技能形态选目标:单体/横扫(整列)/贯穿(整行)/全体,都只算存活;为空时返回空表(不抛 NPE) */
        private List<FoeState> targetsFor(BattleSkillDef def) {
            int[] slots = new int[foes.size()];
            boolean[] alive = new boolean[foes.size()];
            for (int i = 0; i < foes.size(); i++) {
                slots[i] = foes.get(i).slot;
                alive[i] = foes.get(i).alive;
            }
            List<Integer> picked = HomesteadFormation.targets(slots, alive,
                    HomesteadFormation.Shape.of(def.shape()));
            List<FoeState> out = new ArrayList<>(picked.size());
            for (int index : picked) {
                out.add(foes.get(index));
            }
            return out;
        }

        private void basicPlayer(long draw) {
            FoeState target = front();
            if (target == null) return;
            swings++;
            if (!isHit(draw, playerHit(null)) && !trigger("WOOD")) {
                if (wild != null) wild.miss();
                emit(EVENT_BASIC, null, target.slot, null, 0, List.of(new Hit(target.slot, 0, target.hp)));
                return;
            }
            hits++;
            boolean crit = isCrit(draw, playerCrit(null)) || trigger("FISHING");
            if (crit) crits++;
            long before = target.hp;
            long total = basicHit(target, playerDamage, crit);
            var first = new Hit(target.slot, total, target.hp);
            List<Hit> struck = List.of(first);
            if (foes.size() > 1 && area(weapon, ratings, null)) {
                // 敌人已按列、行排序。一个动作只掷一次命中与暴击，每格单独结算抗性和实际扣血。
                struck = new ArrayList<>(3);
                struck.add(first);
                long side = weapon == AttackType.SLASH ? playerDamage * 30 / 100 : playerDamage * 25 / 80;
                for (FoeState other : foes) {
                    if (other == target || !other.alive) continue;
                    long applied = basicHit(other, Math.max(1, side), crit);
                    total += applied;
                    struck.add(new Hit(other.slot, applied, other.hp));
                    if (struck.size() == 3) break;
                }
            }
            bluntStrike(target, null);
            int lifesteal = Math.min(10000, ratings.lifeStealBp() + buffValue(playerBuffs, BattleSkillDef.STAT_LIFESTEAL));
            long restored = Math.min(playerMax - playerHp, drain(total, lifesteal));
            if (restored > 0) restoreHp(restored, null);
            emit(EVENT_BASIC, null, target.slot, null, total, struck);
            if (total > 0) arts.weaponHit(target, crit, null, struck, before, drain(total, lifesteal), restored);
        }

        private long basicHit(FoeState target, long power, boolean crit) {
            long raw = Math.max(1, power * (10000 - targetResist(target, weapon)) / 10000);
            long value = applyOutgoingBuffs(raw, target);
            return directHit(target, crit ? critDamage(value) : value, null, crit);
        }

        /** 每第四次直接近战命中尝试一次短晕。群攻只计一击，不与招式本身的眩晕重复。 */
        private void bluntStrike(FoeState target, BattleSkillDef def) {
            if (weapon != AttackType.BLUNT || channelType(def) != AttackType.BLUNT || ++bluntHits % 4 != 0
                    || !target.alive || (def != null && hasEffect(def, BattleSkillDef.STAT_STUN))) return;
            applyControl(BLUNT_STUN, target, target.buffs, 1);
        }

        private boolean trigger(String skill) {
            return tactic != null && tactic.take(skill);
        }

        /** 仅普攻和主动招式的直接命中可触发。逐个目标判断，先结算暴击，再按实际扣血记伤害。 */
        private long directHit(FoeState target, long value, BattleSkillDef def, boolean crit) {
            if (run != null && "BOW_AIM".equals(gear.arts().route()) && channelType(def) == weapon
                    && !area(weapon, ratings, def) && target.hp == target.maxHp) value += value * 35 / 100;
            if (run != null && channelType(def) != null && target.def.weak().contains(channelType(def))) {
                if (target.finalBoss || target.trait != HomesteadEncounter.Trait.NORMAL) value += value / 4;
                if (def != null && matches(weapon, def)) value += value / 5;
            }
            if (run != null && target.trait == HomesteadEncounter.Trait.SWARM && area(weapon, ratings, def))
                value += value / 4;
            if (weapon == AttackType.THRUST && channelType(def) == weapon && !area(weapon, ratings, def)
                    && target.hp * 10 >= target.maxHp * 7) value += value / 4;
            if (value > 0
                    && (target.finalBoss || "BOSS".equals(target.def.kind()))
                    && trigger("FARM")) {
                value += Math.max(1L, value / 2);
            }
            if (wild != null && value > 0) {
                var strike = wild.direct(value, def != null, def != null && def.mp() > 0, crit);
                value = strike.damage();
                playerMp = Math.min(plan.playerMpMax(), playerMp + strike.mana());
            }
            long applied = hurtFoe(target, value);
            int reflect = buffValue(target.buffs, BattleSkillDef.STAT_REFLECT);
            if (reflect > 0 && applied > 0) {
                long returned = Math.min(playerHp, Math.max(1, applied * reflect / 10000));
                playerHp -= returned;
                damageTaken += returned;
                emit(EVENT_REFLECT, target, -1, "WARD_RIPOSTE", returned, List.of());
                eat();
            }
            return applied;
        }

        private long hurtFoe(FoeState foe, long value) {
            long applied = foe.hurt(value, now);
            if (wild != null && applied > 0) playerClock.readyAtMs += wild.afterDamage(foe.hp, foe.maxHp);
            return applied;
        }

        // ------------------------------------------------------------ 怪物出手

        private SkillSlot pickFoeSkill(FoeState foe) {
            // 优先用自己模板上的技能;老入口(单只怪)由 plan 统一提供
            List<SkillSlot> pool = foe.skills.isEmpty() ? plan.monsterSkills() : foe.skills;
            // 轮转可用招式，短冷却的第一招不能一直抢占后续技能。
            for (int i = 0; i < pool.size(); i++) {
                int index = (foe.nextSkill + i) % pool.size();
                SkillSlot slot = pool.get(index);
                BattleSkillDef def = slot.def();
                if (BattleSkillDef.TYPE_PASSIVE.equals(def.type())) continue;
                if (BattleSkillDef.TYPE_HEAL.equals(def.type()) && foe.hp * 4 > foe.maxHp * 3) continue;
                if (BattleSkillDef.TYPE_RESTORE.equals(def.type()) && foe.mp * 2 > foe.mpMax) continue;
                if ("COMMON_CLEANSE".equals(def.code()) && foe.buffs.stream().noneMatch(b -> isControl(b.stat()))) continue;
                if (foe.clock.cooldowns.getOrDefault(def.code(), 0) > now) continue;
                if (foe.mp < def.mp() || active(foe.buffs, BattleSkillDef.STAT_SILENCE)) continue;
                foe.nextSkill = index + 1;
                return slot;
            }
            return null;
        }

        private void castFoe(FoeState foe, SkillSlot slot, long draw) {
            BattleSkillDef def = slot.def();
            int level = slot.level();
            String skill = def.code();
            if (BattleSkillDef.TYPE_ATTACK.equals(def.type())) {
                long raw = Math.max(1, foeDamage(foe) * (long) def.scaledPower(level) / 10000);
                receiveStrike(foe, raw, draw, def);
            } else if (BattleSkillDef.TYPE_DOT.equals(def.type())) {
                long base = BattleSkillDef.DOT_POISON.equals(def.dotKind()) ? playerMax : foeDamage(foe);
                long tick = base * def.scaledPower(level) / 10000;
                if (run != null && BattleSkillDef.DOT_POISON.equals(def.dotKind()))
                    tick = Math.min(tick, playerMax / 50);
                if (BattleSkillDef.DOT_DAMAGE.equals(def.dotKind())) tick = tick * (10000 - foeResistance(foe)) / 10000;
                dots.add(new Dot(skill, Math.max(1, tick), now + 1000, now + def.durationMs(), foe.index, true));
                emit(EVENT_BUFF, foe, -1, skill, 0, List.of());
            } else if (BattleSkillDef.TYPE_HEAL.equals(def.type()) || BattleSkillDef.TYPE_RESTORE.equals(def.type())) {
                boolean heal = BattleSkillDef.TYPE_HEAL.equals(def.type());
                long amount = (heal ? foe.maxHp : foe.mpMax) * def.scaledPower(level) / 10000;
                if (!heal) foe.mp = Math.min(foe.mpMax, foe.mp + amount);
                long before = foe.hp;
                foe.hp = Math.min(foe.maxHp, foe.hp + (heal ? amount
                        : foe.maxHp * instantValue(def, BattleSkillDef.STAT_HEAL) / 10000));
                emit(heal ? EVENT_HEAL : EVENT_BUFF, foe, foe.slot, skill, foe.hp - before, List.of());
            } else {
                if ("COMMON_CLEANSE".equals(skill)) cleanse(foe.clock, foe.buffs);
                applyLingering(def, level, foe.buffs, playerBuffs, null, true);
                emit(EVENT_BUFF, foe, -1, skill, 0, List.of());
            }
        }

        private void basicFoe(FoeState foe, long draw) {
            receiveStrike(foe, foeDamage(foe), draw, null);
        }

        private void receiveStrike(FoeState foe, long raw, long draw, BattleSkillDef def) {
            long damage = foeStrike(foe, raw, draw, def);
            if (run != null && foe.trait == HomesteadEncounter.Trait.WARD
                    && weapon != null && weapon.group == AttackType.Group.MAGIC && !foe.def.weak().contains(weapon))
                damage += damage / 4;
            long blocked = wild == null ? 0 : wild.blocked(damage);
            if (damage > blocked) damage -= arts.defend(foe, damage - blocked);
            long value = Math.min(playerHp, damage - blocked);
            damageTaken += value;
            playerHp -= value;
            if (value > 0 && def != null) {
                if (instantValue(def, BattleSkillDef.STAT_DISPEL) > 0) dispel(playerBuffs);
                applyLingering(def, 1, foe.buffs, playerBuffs, null, true);
            }
            int lifesteal = buffValue(foe.buffs, BattleSkillDef.STAT_LIFESTEAL)
                    + (def == null ? 0 : instantValue(def, BattleSkillDef.STAT_LIFESTEAL));
            if (value > 0 && lifesteal > 0) {
                foe.hp = Math.min(foe.maxHp, foe.hp + value * lifesteal / 10000);
            }
            emit(def == null ? EVENT_BASIC : EVENT_SKILL, foe, -1, def == null ? null : def.code(), value, List.of());
            onPlayerHurt(foe, value, wild == null ? 0 : wild.reflected(blocked));
        }

        // ------------------------------------------------------------ 判定与伤害

        private static boolean isHit(long draw, int hitBp) {
            return Long.remainderUnsigned(draw, 10_000) < hitBp;
        }

        private static boolean isCrit(long draw, int critBp) {
            return (draw >>> 32) % 10000 < critBp;
        }

        /** 一只怪一次出手:命中 → 通道防御减伤 → 玩家防护/减伤/敌方衰弱 → 暴击(可被暴击抵抗压低) */
        private long foeStrike(FoeState foe, long raw, long draw, BattleSkillDef def) {
            if (!isHit(draw, foeHit(foe, def == null ? 0 : instantValue(def, BattleSkillDef.STAT_HIT)))) return 0;
            int resist = foeResistance(foe);
            if (run != null && foe.finalBoss && weapon != null)
                resist = piercedResistance(resist, run.pierce(foe.def.weak().contains(weapon), foe.def.tough().contains(weapon)));
            if (def != null) resist = piercedResistance(resist, instantValue(def, BattleSkillDef.STAT_PIERCE));
            long damage = Math.max(1, raw * (10000 - resist) / 10000 * (10000 - ratings.blockBp()) / 10000);
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_DEFENSE))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(playerBuffs, BattleSkillDef.STAT_GUARD))) / 10000;
            damage = damage * (10000 - Math.min(9000, buffValue(foe.buffs, BattleSkillDef.STAT_WEAKEN))) / 10000;
            damage = Math.max(1, damage);
            damage = damage * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_EXPOSE)) / 10000;
            int foeCrit = Math.max(0, foe.def.stats().crit() + (def == null ? 0 : instantValue(def, BattleSkillDef.STAT_CRIT))
                    - ratings.critResistBp());
            if (isCrit(draw, foeCrit)) damage += (damage + 1) / 2;
            if (wild != null) damage = wild.incoming(damage, playerHp, playerMax, playerClock.casting != null, now);
            if (trigger("STONE")) damage /= 2;
            return damage;
        }

        /** 按实际伤害反弹。暖绒护结只能在存活时回护，先于干粮，且不算进餐。 */
        private void onPlayerHurt(FoeState foe, long value, long counter) {
            reflect(foe, value, counter);
            if (value <= 0 || playerHp <= 0) return;
            if (playerHp * 100 <= playerMax * 40 && trigger("RANCH")) {
                long restored = Math.min(playerMax - playerHp, Math.max(1L, playerMax * 15 / 100));
                restoreHp(restored, null);
            }
            if (wild != null && wild.tideReady()) {
                playerMp = Math.min(plan.playerMpMax(), playerMp + wild.tideMana());
                restoreHp(Math.min(playerMax - playerHp, Math.max(1L, playerMax / 20)), null);
            }
            eat();
        }

        /** 暴击加成:基础 50% + 装备的暴击伤害(四舍五入,旧口径对奇数伤害 +1) */
        private long critDamage(long value) {
            long bonus = (value * Math.max(0, ratings.critDamageBp()) + 5000) / 10000;
            return value + bonus;
        }

        private long skillRaw(BattleSkillDef def, int level, FoeState target) {
            AttackType channel = channelType(def);
            int resist = piercedResistance(targetResist(target, channel), Math.min(9000, instantValue(def, BattleSkillDef.STAT_PIERCE)));
            // Both shield attacks use the same Qi-derived base as the counterattack stance.
            long base = switch (def.code()) {
                case "WARD_BASH", "WARD_SWEEP", "WARD_RAMPART" ->
                        run != null && weapon == AttackType.BASH ? defenseDamage + attackPower * 3 / 4 : defenseDamage;
                default -> skillBase(def);
            };
            long raw = base * def.scaledPower(level) / 10000;
            raw = raw * (10000 + skillDamageBp(weapon, ratings, def)) / 10000;
            if (target != null && (target.finalBoss || "BOSS".equals(target.def.kind()))) {
                raw = raw * (10000 + ratings.bossDamageBp()) / 10000;
            }
            return Math.max(1, raw * (10000 - resist) / 10000);
        }

        /** 持续伤害每跳的数值:中毒按目标血量上限的百分比,灼烧按攻击力且不吃抗性 */
        private long dotPerTurn(BattleSkillDef def, int level, FoeState target) {
            int power = def.scaledPower(level);
            if (BattleSkillDef.DOT_POISON.equals(def.dotKind()) || BattleSkillDef.DOT_BURN.equals(def.dotKind())) {
                long base = BattleSkillDef.DOT_POISON.equals(def.dotKind()) ? target.maxHp : skillBase(def);
                long tick = base * power / 10000 * (10000 + skillDamageBp(weapon, ratings, def)) / 10000;
                if (run != null && BattleSkillDef.DOT_POISON.equals(def.dotKind())) {
                    long cap = target.maxHp / (target.finalBoss ? 40 : 10);
                    tick = Math.min(tick, Math.min(cap, skillBase(def)));
                }
                return Math.max(1, tick);
            }
            return applyOutgoingBuffs(skillRaw(def, level, target), target);
        }

        /** 技能的出手攻击力:通道由技能声明(或跟武器),元素再叠加五行加成 */
        private long skillBase(BattleSkillDef def) {
            AttackType channel = channelType(def);
            if (channel == weapon) return attackPower;
            return attackFor(gear, channel, elementType(def), powerBp);
        }

        private AttackType channelType(BattleSkillDef def) {
            if (def == null) return weapon;
            return switch (def.channel()) {
                case "MELEE" ->
                        weapon != null && weapon.group == AttackType.Group.MELEE
                                ? weapon
                                : AttackType.SLASH;
                case "RANGED" ->
                        weapon != null && weapon.group == AttackType.Group.RANGED
                                ? weapon
                                : AttackType.BOW;
                case "MAGIC" -> {
                    AttackType element = elementType(def);
                    yield element != null ? element : AttackType.METAL;
                }
                default -> weapon;
            };
        }

        private AttackType elementType(BattleSkillDef def) {
            if (def != null && !BattleSkillDef.ELEMENT_NONE.equals(def.element())) {
                return AttackType.valueOf(def.element());
            }
            return elementOf(weapon);
        }

        private long applyOutgoingBuffs(long raw, FoeState target) {
            long out = raw * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_ATTACK)) / 10000;
            out = out * (10000 + buffValue(target == null ? List.of() : target.buffs, BattleSkillDef.STAT_EXPOSE)) / 10000;
            if (target != null) {
                out = out * (10000 - Math.min(9000, buffValue(target.buffs, BattleSkillDef.STAT_DEFENSE))) / 10000;
                out = out * (10000 - Math.min(9000, buffValue(target.buffs, BattleSkillDef.STAT_GUARD))) / 10000;
            }
            return Math.max(1, out);
        }

        private int targetResist(FoeState target, AttackType channel) {
            if (channel == null) return 0;
            var defense = target.def.defenses().get(channel);
            if (defense == null) return 0;
            int resist = defense.resistBp();
            if (run != null && target.exposedUntil > now && resist > 0) resist /= 2;
            return piercedResistance(resist, ratings.pierceBp());
        }

        private int playerHit(BattleSkillDef def) {
            int hit = baseHit(channelType(def)) + buffValue(playerBuffs, BattleSkillDef.STAT_HIT)
                    - Math.min(HIT_CAP_BP, buffValue(playerBuffs, BattleSkillDef.STAT_BLIND));
            if (def != null) hit += instantValue(def, BattleSkillDef.STAT_HIT);
            return Math.clamp(hit, 1000, HIT_CAP_BP);
        }

        /** 玩家对当前最前那只的命中率(装备加成与怪物闪避对的那一只算) */
        private int baseHit(AttackType channel) {
            FoeState target = front();
            if (target == null) return HIT_CAP_BP;
            int accuracy = channel == null ? 8500 : channel.accuracy;
            return accuracy + ratings.hitBonusBp() - matchup(target.def, channel).dodgeBp()
                    - buffValue(target.buffs, BattleSkillDef.STAT_EVADE);
        }

        private int playerCrit(BattleSkillDef def) {
            int crit = ratings.critBp() + buffValue(playerBuffs, BattleSkillDef.STAT_CRIT);
            if (def != null) crit += instantValue(def, BattleSkillDef.STAT_CRIT);
            FoeState target = front();
            if (target != null) crit -= targetCritResist(target);
            return critBp(channelType(def), crit, playerHit(def));
        }

        private int targetCritResist(FoeState target) {
            if (run == null || target.exposedUntil > now) return 0;
            return target.trait == HomesteadEncounter.Trait.ARMORED ? 2500 : 0;
        }

        private int foeHit(FoeState foe, int bonus) {
            int evade = buffValue(playerBuffs, BattleSkillDef.STAT_EVADE);
            int blind = buffValue(foe.buffs, BattleSkillDef.STAT_BLIND);
            int dodge = ratings.dodgeBp(foe.def.move().group);
            return Math.clamp(foe.def.stats().accuracy() + buffValue(foe.buffs, BattleSkillDef.STAT_HIT) + bonus - dodge - evade - blind, 500, HIT_CAP_BP);
        }

        /** 单只怪的裸伤害(终局首领 ×1.15;整波只数按 scaleBp、难度按 toughBp 折算) */
        private long foeDamage(FoeState foe) {
            long base = foe.def.stats().attack() * (10000L + buffValue(foe.buffs, BattleSkillDef.STAT_ATTACK)) / 10000;
            if (foe.finalBoss) base = Math.max(1, base * 115 / 100);
            if (run != null && weapon != null) {
                if (foe.def.weak().contains(weapon)) base = base * 80 / 100;
                if (foe.def.tough().contains(weapon)) base = base * 135 / 100;
            }
            if (run != null && run.protectedBoss() && foe.finalBoss && weapon != null
                    && foe.def.tough().contains(weapon) && foe.trait != HomesteadEncounter.Trait.WARD)
                base += base / 2;
            if (run != null && foe.trait == HomesteadEncounter.Trait.FURY && foe.hp * 2 <= foe.maxHp)
                base += base / 2;
            if (run != null && foe.trait == HomesteadEncounter.Trait.HUNTER && playerClock.casting != null)
                base += base / 3;
            return Math.max(1, base * foe.scaleBp / 10000 * foe.toughBp / 10000);
        }

        private int foeResistance(FoeState foe) {
            return ratings.defenseBp(foe.def.move().group);
        }

        /** 玩家施放消耗的蓝(受 MP_COST 降低,至少 1 点) */
        private int mpCost(BattleSkillDef def) {
            int cost = def.mp();
            if (cost <= 0) {
                return 0;
            }
            int base = Math.max(1, cost * (10000 - ratings.mpCostBp()) / 10000);
            return Math.max(1, (wild == null ? base : wild.cost(base)) - arts.free);
        }

        private void reflect(FoeState foe, long damage, long counter) {
            int reflect = Math.min(9000, ratings.reflectBp() + buffValue(playerBuffs, BattleSkillDef.STAT_REFLECT));
            if (foe == null || !foe.alive) return;
            long usual = damage > 0 && reflect > 0 ? (damage + defenseDamage) * reflect / 10000 : 0;
            long back = Math.min(foe.hp, usual + counter);
            if (back <= 0) return;
            hurtFoe(foe, back);
            emit(EVENT_REFLECT, null, foe.slot, null, back, List.of(new Hit(foe.slot, back, foe.hp)));
        }

        private void restoreHp(long restored, String skill) {
            playerHp += restored;
            if (wild != null && restored > 0) wild.healed();
            emitPlayer(EVENT_HEAL, skill, restored);
        }

        /** 每秒按上限累计万分比余数。满值不预存，低等级的微量回复也能生效。 */
        private void recoverFromProvisions() {
            if (provisions.regenHpBp() > 0) {
                hpRemainder += playerMax * provisions.regenHpBp();
                long hp = Math.min(playerMax - playerHp, hpRemainder / 10_000L);
                playerHp += hp;
                regenHp += hp;
                hpRemainder = playerHp == playerMax ? 0L : hpRemainder % 10_000L;
                if (wild != null && hp > 0) wild.healed();
            }
            if (provisions.regenMpBp() > 0) {
                mpRemainder += plan.playerMpMax() * provisions.regenMpBp();
                long mp = Math.min(plan.playerMpMax() - playerMp, mpRemainder / 10_000L);
                playerMp += mp;
                regenMp += mp;
                mpRemainder = playerMp == plan.playerMpMax() ? 0L : mpRemainder % 10_000L;
            }
        }

        private void eat() {
            if (provisions.heal() == null || meals >= Provisions.LIMIT_PER_WAVE
                    || now < nextMealMs || playerHp >= playerMax) return;
            long missing = playerMax - playerHp;
            long restored = Math.min(missing, provisions.heal().applyAsLong(missing));
            if (restored <= 0) return;
            playerHp += restored;
            foodHp += restored;
            if (wild != null) wild.healed();
            meals++;
            nextMealMs = now + Provisions.COOLDOWN_MS;
            emitPlayer(EVENT_EAT, null, restored);
        }

        private boolean drink(String skill, long required) {
            if (provisions.drink() == null || drinks >= Provisions.LIMIT_PER_WAVE
                    || now < nextDrinkMs || playerMp >= plan.playerMpMax()) return false;
            long missing = plan.playerMpMax() - playerMp;
            if (missing < required) return false;
            long restored = provisions.drink().applyAsLong(missing, required);
            if (restored < required || restored > missing) return false;
            playerClock.drinkBoost = true;
            playerMp += restored;
            drinkMp += restored;
            drinks++;
            nextDrinkMs = now + Provisions.COOLDOWN_MS;
            emitPlayer(EVENT_DRINK, skill, restored);
            return true;
        }

        private void tickDots() {
            if (dots.isEmpty()) return;
            for (var iterator = dots.listIterator(); iterator.hasNext();) {
                var dot = iterator.next();
                var owner = foes.get(dot.owner());
                if (!owner.alive || dot.nextTickMs() > dot.expiresMs()) { iterator.remove(); continue; }
                if (dot.nextTickMs() > now) continue;
                if (dot.incoming()) {
                    long damage = Math.min(playerHp, dot.damage());
                    playerHp -= damage;
                    damageTaken += damage;
                    emit(EVENT_DOT, owner, -1, dot.skill(), damage, List.of());
                    eat();
                    if (playerHp <= 0) return;
                } else {
                    long damage = Math.min(owner.hp, Math.max(1, dot.damage()));
                    hurtFoe(owner, damage);
                    emit(EVENT_DOT, null, owner.slot, dot.skill(), damage, List.of(new Hit(owner.slot, damage, owner.hp)));
                }
                if (now + 1000 <= dot.expiresMs()) {
                    iterator.set(new Dot(dot.skill(), dot.damage(), now + 1000, dot.expiresMs(), dot.owner(), dot.incoming()));
                } else iterator.remove();
            }
        }

        // ------------------------------------------------------------ 增益

        private void applyPlayerEffects(BattleSkillDef def, int level, List<FoeState> targets) {
            if (def.effects().isEmpty()) return;
            boolean first = true;
            for (FoeState target : targets) {
                if (target.alive && hasEffect(def, BattleSkillDef.STAT_DISPEL)) dispel(target.buffs);
                applyLingering(def, level, playerBuffs, target.buffs, target, first);
                first = false;
            }
        }

        private void applyLingering(BattleSkillDef def, int level, List<Buff> self, List<Buff> foe,
                                    FoeState targetFoe, boolean first) {
            boolean debuff = BattleSkillDef.TYPE_DEBUFF.equals(def.type());
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (BattleSkillDef.STAT_CLEANSE.equals(effect.stat())) {
                    if (first && self == playerBuffs) cleanse(playerClock, playerBuffs);
                    continue;
                }
                if (isControl(effect.stat())) {
                    if (targetFoe == null || targetFoe.alive) applyControl(effect, targetFoe, foe, def.scaledEffect(effect, level));
                    continue;
                }
                if (isInstant(effect.stat())) continue;
                boolean toFoe = debuff || effect.valueBp() < 0 || isFoeStat(effect.stat());
                // 多目标招式的自身增益只生效一次，即使首个目标已被击败。
                if ((!toFoe && !first) || (toFoe && targetFoe != null && !targetFoe.alive)) continue;
                List<Buff> target = toFoe ? foe : self;
                int duration = !toFoe && self == playerBuffs
                        ? effectDurationMs(weapon, ratings, def, effect) : effect.durationMs();
                target.add(new Buff(effect.stat(), def.scaledEffect(effect, level), now + duration));
            }
        }

        private static boolean isControl(String stat) {
            return BattleSkillDef.STAT_BLIND.equals(stat) || BattleSkillDef.STAT_SILENCE.equals(stat)
                    || BattleSkillDef.STAT_STUN.equals(stat);
        }

        private static boolean active(List<Buff> buffs, String stat) {
            return buffs.stream().anyMatch(buff -> stat.equals(buff.stat()));
        }

        private void applyControl(BattleSkillDef.Effect effect, FoeState foe, List<Buff> buffs, int value) {
            ActorClock clock = foe == null ? playerClock : foe.clock;
            int affectedSlot = foe == null ? -1 : foe.slot;
            int resist = foe == null ? ratings.controlResistBp() : foe.finalBoss ? 6000 : switch (foe.def.kind()) {
                case "BOSS" -> 6000;
                case "ELITE" -> 3000;
                default -> 0;
            };
            int duration = Math.min(effect.durationMs(), 30000 - clock.controlTimeMs);
            long draw = HomesteadEngine.mix64(seed ^ ((long) serial << 32) ^ ++controlRoll);
            if (duration <= 0 || clock.controls >= 2) {
                clock.immune++;
                return;
            }
            if (!isHit(draw, (10000 - resist) >> clock.controls)) {
                clock.resisted++;
                return;
            }
            clock.controls++;
            clock.controlTimeMs += duration;
            clock.controlledMs += Math.max(0, now + duration - Math.max(clock.controlledUntil, now));
            clock.controlledUntil = Math.max(clock.controlledUntil, now + duration);
            boolean cleanseReady = clock.casting != null && clock.readyAtMs <= now
                    && hasEffect(clock.casting.def(), BattleSkillDef.STAT_CLEANSE);
            BattleSkillDef interrupted = null;
            if (clock.casting != null && !cleanseReady) {
                interrupted = clock.casting.def();
                clock.interrupted++;
                clock.casting = null;
                clock.startCooldown(interrupted.code(), now, interrupted.cdMs());
                clock.readyAtMs = now + interval(foe == null ? playerSpeed() : foeSpeed(foe));
            }
            int freeze = switch (effect.stat()) {
                case BattleSkillDef.STAT_BLIND -> Math.min(2000, duration);
                case BattleSkillDef.STAT_STUN -> duration;
                default -> 0;
            };
            int extra = cleanseReady ? 0 : Math.max(0, now + freeze - Math.max(now, clock.frozenUntil));
            if (extra > 0) {
                clock.frozenMs += extra;
                clock.frozenUntil = now + freeze;
                clock.readyAtMs += extra;
                clock.cooldowns.replaceAll((code, ready) -> ready > now ? ready + extra : ready);
            }
            int expires = now + duration;
            for (var it = buffs.iterator(); it.hasNext();) {
                var previous = it.next();
                if (!effect.stat().equals(previous.stat())) continue;
                expires = Math.max(expires, previous.expiresMs());
                value = Math.max(value, previous.value());
                it.remove();
            }
            buffs.add(new Buff(effect.stat(), value, expires));
            if (interrupted != null) {
                emit(
                        "INTERRUPT",
                        foe,
                        affectedSlot,
                        interrupted.code(),
                        now - clock.castStartMs,
                        List.of());
            }
            emit("CONTROL", foe, affectedSlot, effect.stat(), duration, List.of());
        }

        private void cleanse(ActorClock clock, List<Buff> buffs) {
            buffs.removeIf(buff -> isControl(buff.stat()));
            int unused = Math.max(0, clock.frozenUntil - now);
            clock.controlledMs -= Math.max(0, clock.controlledUntil - now);
            clock.controlledUntil = now;
            clock.frozenMs -= unused;
            clock.frozenUntil = now;
            if (unused == 0) return;
            clock.readyAtMs = Math.max(now, clock.readyAtMs - unused);
            clock.cooldowns.replaceAll((code, ready) -> Math.max(now, ready - unused));
        }

        private static boolean isInstant(String stat) {
            return BattleSkillDef.STAT_PIERCE.equals(stat) || BattleSkillDef.STAT_LIFESTEAL.equals(stat)
                    || BattleSkillDef.STAT_DISPEL.equals(stat) || BattleSkillDef.STAT_HIT.equals(stat)
                    || BattleSkillDef.STAT_CRIT.equals(stat) || BattleSkillDef.STAT_HEAL.equals(stat);
        }

        private static boolean isFoeStat(String stat) {
            return BattleSkillDef.STAT_EXPOSE.equals(stat) || BattleSkillDef.STAT_WEAKEN.equals(stat)
                    || BattleSkillDef.STAT_BLIND.equals(stat);
        }

        private static void dispel(List<Buff> buffs) {
            buffs.removeIf(buff -> buff.expiresMs() != Integer.MAX_VALUE && !isFoeStat(buff.stat()) && !isControl(buff.stat()));
        }

        private static boolean hasEffect(BattleSkillDef def, String stat) {
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (stat.equals(effect.stat())) return true;
            }
            return false;
        }

        private static int instantValue(BattleSkillDef def, String stat) {
            int total = 0;
            for (BattleSkillDef.Effect effect : def.effects()) {
                if (stat.equals(effect.stat())) total += effect.valueBp();
            }
            return total;
        }

        private static int buffValue(List<Buff> buffs, String stat) {
            int total = 0;
            for (Buff buff : buffs) {
                if (stat.equals(buff.stat())) total += buff.value();
            }
            return total;
        }

        private int playerSpeed() {
            return ratings.speedBp() * (10000 + buffValue(playerBuffs, BattleSkillDef.STAT_SPEED)) / 10000;
        }

        /** 怪物按自己的招式间隔出手，不受玩家装备流派影响。 */
        private static int foeSpeed(FoeState foe) {
            return speedBp(foe.def.stats().tempo()) * (10000 + buffValue(foe.buffs, BattleSkillDef.STAT_SPEED)) / 10000;
        }

        // ------------------------------------------------------------ 波次状态

        private FoeState front() {
            for (FoeState foe : foes) {
                if (foe.alive) return foe;
            }
            return null;
        }

        private List<FoeState> aliveFoes() {
            List<FoeState> out = new ArrayList<>(foes.size());
            for (FoeState foe : foes) {
                if (foe.alive) out.add(foe);
            }
            return out;
        }

        private boolean allDead() {
            return front() == null;
        }

        private long enemyHp() {
            long sum = 0;
            for (FoeState foe : foes) sum += Math.max(0, foe.hp);
            return sum;
        }

        private long enemyMp() {
            long sum = 0;
            for (FoeState foe : foes) sum += Math.max(0, foe.mp);
            return sum;
        }

        // ------------------------------------------------------------ 事件

        private void emitPlayer(String kind, String skill, long value) {
            emit(kind, null, -1, skill, value, List.of());
        }

        private void emit(String kind, FoeState actor, int targetSlot, String skill, long value, List<Hit> hits) {
            if (events == null || events.size() >= maxEvents - 1) return;
            if (wild != null) wild.recordPulse(events.size(), kind);
            boolean player = actor == null;
            long hp = player ? playerHp : enemyHp();
            long mp = player ? playerMp : enemyMp();
            var clock = player ? playerClock : actor.clock;
            events.add(new Event(turn, player ? 0 : 1, kind, skill, value, Math.max(0, hp), Math.max(0, mp),
                    now, hits, player ? -1 : actor.slot, targetSlot, clock.readyAtMs));
        }
    }
}
