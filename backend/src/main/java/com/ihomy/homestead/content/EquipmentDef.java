package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 装备蓝本(content/homestead/equipment.json 的 slots)。
 * 每个主线部位有 9 个等级档 × 4 条线(COMMON + 近战/远程/法术),共 396 件;武器 11 型 × 9 档,另保留 4 件旧武器。
 * 一份蓝本可以打造多件实例。
 * <p>
 * source = CRAFT(可打造)/ DROP(只能掉落)/ TASK(任务孤品);CRAFT 必须有 craft,DROP 的 craft 为 null。
 * school 是流派线:COMMON 均衡、MELEE/RANGED/MAGIC 各偏一套属性;武器由 attack_type 推导流派。
 * stats 是战斗属性(键为 {@link CombatStat} 的 id),战力由属性折算,不再有 atk/def/hp 三维。
 * set 是旧家族套归属(已下线,保留字段读旧档);新套装按流派/槽位匹配,见 GearSetDef。
 * effects 仍是生活加成(采集/加工/经验等),与战斗属性互不重叠。
 * material 是材质链绑定(材质原料码,如 REDWOOD / GINKGO_WOOD),空表示通用。
 * 材质是装备的一个维度:同一格(部位/流派/档,武器按攻击方式/档)最多两件,主材版与特产版各一件,
 * 两件成本等价、战力等价但属性维度不同(特产版把重击系换成加速系、经验换成铜钱);后续合并成第三件。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EquipmentDef(
        @JsonProperty("code") String code,
        @JsonProperty("slot") String slot,
        @JsonProperty("skill") String skill,
        @JsonProperty("craft_skill") String craftSkill,
        @JsonProperty("require_level") int requireLevel,
        @JsonProperty("source") String source,
        @JsonProperty("attack_type") AttackType attackType,
        @JsonProperty("school") String school,
        @JsonProperty("line") String line,
        @JsonProperty("material") String material,
        @JsonProperty("stats") Map<String, Integer> stats,
        @JsonProperty("set") String set,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("effects") List<EffectDef> effects,
        @JsonProperty("craft") EquipmentStep craft,
        @JsonProperty("dismantle") List<ActionDef.ItemAmount> dismantle,
        @JsonProperty("steps") List<EquipmentStep> steps) {

    public static final String SCHOOL_COMMON = "COMMON";
    public static final String SCHOOL_MELEE = "MELEE";
    public static final String SCHOOL_RANGED = "RANGED";
    public static final String SCHOOL_MAGIC = "MAGIC";
    public static final List<String> SCHOOLS = List.of(SCHOOL_COMMON, SCHOOL_MELEE, SCHOOL_RANGED, SCHOOL_MAGIC);

    public EquipmentDef {
        effects = effects == null ? List.of() : List.copyOf(effects);
        dismantle = dismantle == null ? List.of() : List.copyOf(dismantle);
        steps = steps == null ? List.of() : List.copyOf(steps);
        source = source == null || source.isBlank() ? "CRAFT" : source;
        stats = normalize(stats);
        school = school == null || school.isBlank() ? derivedSchool(attackType) : school.trim().toUpperCase();
        material = material == null || material.isBlank() ? null : material.trim().toUpperCase();
    }

    private static Map<String, Integer> normalize(Map<String, Integer> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> out = new LinkedHashMap<>();
        raw.forEach((key, value) -> {
            if (key == null || value == null || value == 0) {
                return;
            }
            out.put(key.trim().toUpperCase(), value);
        });
        return Map.copyOf(out);
    }

    private static String derivedSchool(AttackType type) {
        if (type == null) {
            return SCHOOL_COMMON;
        }
        return switch (type.group) {
            case MELEE -> SCHOOL_MELEE;
            case RANGED -> SCHOOL_RANGED;
            case MAGIC -> SCHOOL_MAGIC;
        };
    }

    public int stat(CombatStat stat) {
        Integer value = stats.get(stat.name());
        return value == null ? 0 : value;
    }

    public boolean hasStats() {
        return !stats.isEmpty();
    }

    /** 蓝本战力(品质/强化前的基准值,实例战力见 HomesteadBonus);与 {@link CombatStat#powerOf} 同口径 */
    public int statPower() {
        int[] values = CombatStat.zeros();
        for (Map.Entry<String, Integer> entry : stats.entrySet()) {
            CombatStat stat = CombatStat.of(entry.getKey());
            if (stat != null && entry.getValue() != null && entry.getValue() > 0) {
                values[stat.ordinal()] += entry.getValue();
            }
        }
        return CombatStat.powerOf(values);
    }

    /** 强化到下一级的花费(level 为当前强化等级,0 起) */
    public EquipmentStep nextStep(int level) {
        return level >= 0 && level < steps.size() ? steps.get(level) : null;
    }

    public boolean craftable() {
        return "CRAFT".equals(source) || ("TASK".equals(source) && craft != null);
    }

    /** 旧三维战力(只读兼容:面板/测试的历史口径,新内容一律看 stats) */
    public int power() {
        return statPower();
    }

    /** 旧三维口径的最小兼容层(战斗测试与旧视图用),折算规则与新属性目录一致 */
    public record Attrs(int atk, int def, int hp) {

        public static final Attrs ZERO = new Attrs(0, 0, 0);

        public boolean isZero() {
            return atk <= 0 && def <= 0 && hp <= 0;
        }

        public int power() {
            return CombatStat.powerOf(toStats());
        }

        public int[] toStats() {
            int[] stats = CombatStat.zeros();
            stats[CombatStat.ATK.ordinal()] = Math.max(0, atk);
            stats[CombatStat.DEF.ordinal()] = Math.max(0, def);
            stats[CombatStat.HP.ordinal()] = Math.max(0, hp);
            return stats;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EquipmentStep(
            @JsonProperty("coins") long coins,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials) {

        public EquipmentStep {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    /**
     * 效果定义(bp / hours 按类型只写一个,缺省归一成 0)。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EffectDef(
            @JsonProperty("kind") String kind,
            @JsonProperty("target") String target,
            @JsonProperty("bp") Integer bp,
            @JsonProperty("hours") Integer hours) {

        public EffectDef {
            bp = bp == null ? 0 : bp;
            hours = hours == null ? 0 : hours;
            target = target == null || target.isBlank() ? EffectKind.TARGET_ALL : target;
        }
    }
}
