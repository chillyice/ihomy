package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 战斗技能条目(content/homestead/battle-skills.json),与生活技能(SkillDef)分开:
 * school = 武器流派(MELEE/RANGED/MAGIC)跟着出战武器走,DEFENSE/COMMON 任意武器栏都能放,
 * PASSIVE 学会后常驻、不占技能栏,MONSTER 只给怪物模板用。
 * 数值一律基点(10000 = 100%):power_bp 是伤害/治疗/回蓝倍率,effects 里的 value_bp 是增益/减益幅度。
 * 读条与目标:cast_ms 是回放时这一手的读条时长(展示节奏),cast_turns 是施放后自己跳过的回合;
 * target=ALL 是群体技能(同时结算全部存活怪),缺省 SINGLE 只打当前最前那只。
 * shape 是九宫格作用形态(SINGLE/COLUMN 横扫整列/ROW 贯穿整行/ALL),缺省由 target 推导;
 * channel 决定读哪一路攻击属性(INHERIT 跟武器,或 MELEE/RANGED/MAGIC),element 是五行加成(缺省跟武器)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BattleSkillDef(
        @JsonProperty("code") String code,
        @JsonProperty("school") String school,
        @JsonProperty("type") String type,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("icon") String icon,
        @JsonProperty("mp") int mp,
        @JsonProperty("cd_turns") Integer cdTurns,
        @JsonProperty("cd_ms") Integer cdMs,
        @JsonProperty("cast_turns") Integer castTurns,
        @JsonProperty("recover_ms") Integer recoverMs,
        @JsonProperty("power_bp") int powerBp,
        @JsonProperty("turns") Integer turns,
        @JsonProperty("duration_ms") Integer durationMs,
        @JsonProperty("effects") List<Effect> effects,
        @JsonProperty("req_level") int reqLevel,
        @JsonProperty("per_level_bp") int legacyStepBp,
        @JsonProperty("target") String target,
        @JsonProperty("cast_ms") int castMs,
        @JsonProperty("dot_kind") String dotKind,
        @JsonProperty("shape") String shape,
        @JsonProperty("channel") String channel,
        @JsonProperty("element") String element,
        @JsonProperty("affinity") AttackType affinity) {

    public static final String TARGET_SINGLE = "SINGLE";
    public static final String TARGET_ALL = "ALL";

    public static final String SHAPE_SINGLE = "SINGLE";
    public static final String SHAPE_COLUMN = "COLUMN";
    public static final String SHAPE_ROW = "ROW";
    public static final String SHAPE_ALL = "ALL";

    public static final String CHANNEL_INHERIT = "INHERIT";
    public static final String ELEMENT_NONE = "NONE";

    public static final String DOT_DAMAGE = "DAMAGE";
    public static final String DOT_BURN = "BURN";
    public static final String DOT_POISON = "POISON";

    public static final String SCHOOL_MELEE = "MELEE";
    public static final String SCHOOL_RANGED = "RANGED";
    public static final String SCHOOL_MAGIC = "MAGIC";
    public static final String SCHOOL_DEFENSE = "DEFENSE";
    public static final String SCHOOL_COMMON = "COMMON";
    public static final String SCHOOL_PASSIVE = "PASSIVE";
    public static final String SCHOOL_MONSTER = "MONSTER";
    /** 旧存档里的流派名,只在读档迁移时使用 */
    public static final String LEGACY_HUNT = "HUNT";
    public static final String LEGACY_WARD = "WARD";
    public static final String LEGACY_EXORCISE = "EXORCISE";

    public static final String TYPE_ATTACK = "ATTACK";
    public static final String TYPE_HEAL = "HEAL";
    public static final String TYPE_RESTORE = "RESTORE";
    public static final String TYPE_BUFF = "BUFF";
    public static final String TYPE_DEBUFF = "DEBUFF";
    public static final String TYPE_DOT = "DOT";
    public static final String TYPE_PASSIVE = "PASSIVE";

    public static final String STAT_SPEED = "SPEED";
    public static final String STAT_ATTACK = "ATTACK";
    public static final String STAT_DEFENSE = "DEFENSE";
    public static final String STAT_EVADE = "EVADE";
    public static final String STAT_CRIT = "CRIT";
    public static final String STAT_GUARD = "GUARD";
    public static final String STAT_REFLECT = "REFLECT";
    public static final String STAT_EXPOSE = "EXPOSE";
    public static final String STAT_WEAKEN = "WEAKEN";
    public static final String STAT_PIERCE = "PIERCE";
    public static final String STAT_LIFESTEAL = "LIFESTEAL";
    public static final String STAT_HIT = "HIT";
    public static final String STAT_DISPEL = "DISPEL";
    public static final String STAT_HEAL = "HEAL";
    /** 致盲:持有者命中下降(施给对面,减免对方准确) */
    public static final String STAT_BLIND = "BLIND";

    public static final String STAT_STUN = "STUN";
    public static final String STAT_SILENCE = "SILENCE";
    public static final String STAT_CLEANSE = "CLEANSE";

    private static int milliseconds(Integer explicit, Integer legacy) {
        return explicit != null ? explicit : legacy == null ? 0 : Math.multiplyExact(legacy, 1000);
    }

    private static String pick(String raw, String fallback, String... allowed) {
        if (raw == null || raw.isBlank()) return fallback;
        String value = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (String option : allowed) {
            if (option.equals(value)) return value;
        }
        return fallback;
    }

    public BattleSkillDef {
        cdMs = milliseconds(cdMs, cdTurns);
        recoverMs = milliseconds(recoverMs, castTurns);
        durationMs = milliseconds(durationMs, turns);
        cdTurns = cdMs / 1000;
        castTurns = recoverMs / 1000;
        turns = durationMs / 1000;
        effects = effects == null ? List.of() : List.copyOf(effects);
        target = pick(target, TARGET_SINGLE, TARGET_SINGLE, TARGET_ALL);
        dotKind = dotKind == null || dotKind.isBlank() ? DOT_DAMAGE : dotKind;
        // ALL 形态跟着 target 走(既有内容只写了 target),其余形态由 shape 显式指定
        shape = pick(shape, TARGET_ALL.equals(target) ? SHAPE_ALL : SHAPE_SINGLE,
                SHAPE_SINGLE, SHAPE_COLUMN, SHAPE_ROW, SHAPE_ALL);
        channel = pick(channel, CHANNEL_INHERIT, CHANNEL_INHERIT, "MELEE", "RANGED", "MAGIC");
        element = pick(element, ELEMENT_NONE, ELEMENT_NONE, "METAL", "WOOD", "WATER", "FIRE", "EARTH");
        if (castMs <= 0) {
            castMs = 1500;
        }
    }

    /** 是否群体技能(九宫格全体) */
    public boolean aoe() {
        return SHAPE_ALL.equals(shape);
    }

    /** 单个增益/减益条目;turns 以持有者回合计。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Effect(
            @JsonProperty("stat") String stat,
            @JsonProperty("value_bp") int valueBp,
            @JsonProperty("turns") Integer turns,
            @JsonProperty("duration_ms") Integer durationMs) {
        public Effect {
            durationMs = milliseconds(durationMs, turns);
            turns = durationMs / 1000;
        }
    }

    public static final int MAX_LEVEL = 150;
    public static final int LEGACY_STEPS = 9;

    /** 内容表保留旧十级制的步长，面板返回摊到每一级的基点数。 */
    public double perLevelBp() {
        return legacyStepBp * (double) LEGACY_STEPS / (MAX_LEVEL - 1);
    }

    private int scale(int base, int level) {
        long steps = Math.clamp(level, 1, MAX_LEVEL) - 1L;
        long denominator = 10000L * (MAX_LEVEL - 1);
        return (int) (base * (denominator + legacyStepBp * LEGACY_STEPS * steps) / denominator);
    }

    public int scaledEffect(Effect effect, int level) {
        return scale(effect.valueBp(), level);
    }

    public int scaledPower(int level) {
        return scale(powerBp, level);
    }
}
