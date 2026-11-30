package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 装备蓝本(content/homestead/equipment.json 的 slots)。
 * 11 个槽位家族各 3 件打造档 + 1 件掉落专属,共 44 件;打造出来的叫「实例」,同一蓝本可以有多件。
 * <p>
 * source = CRAFT(可打造)/ DROP(只能从探险、宝箱掉落);CRAFT 必须有 craft,DROP 的 craft 为 null。
 * power = 战力(探险事件判定用),实例的实际战力再乘品质倍率与强化系数。
 * set = 套装编码(body/sets 里定义);dismantle = 分解返还的材料(按品质放大)。
 * <p>
 * effects 是强化 0 级、品质普通时的基础值:品质倍率 × 每强化一级 +50%(整数向下取整);词缀不吃强化。
 * kind:SPEED / XP / YIELD / RARE / EFFICIENCY / OFFLINE_CAP / SELL_BONUS;
 * target:GATHER / PROCESS / ALL / 技能码(定向到具体工作,如 FARM、FISHING)。
 * <p>
 * attrs(atk/def/hp)是战力的三维分解,折叠口径 {@code atk×3 + def×2 + hp/5 = power};
 * 蓝本不写 attrs 时按部位权重从 power 推导(唯一口径 {@code HomesteadBonus.baseAttrs}),
 * 品质与强化倍率同时作用于三维,洗练只改三维内部分配。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EquipmentDef(
        @JsonProperty("code") String code,
        @JsonProperty("slot") String slot,
        @JsonProperty("skill") String skill,
        @JsonProperty("craft_skill") String craftSkill,
        @JsonProperty("require_level") int requireLevel,
        @JsonProperty("source") String source,
        @JsonProperty("power") int power,
        @JsonProperty("attack_type") AttackType attackType,
        @JsonProperty("attrs") Attrs attrs,
        @JsonProperty("set") String set,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("effects") List<EffectDef> effects,
        @JsonProperty("craft") EquipmentStep craft,
        @JsonProperty("dismantle") List<ActionDef.ItemAmount> dismantle,
        @JsonProperty("steps") List<EquipmentStep> steps) {

    public EquipmentDef {
        effects = effects == null ? List.of() : List.copyOf(effects);
        dismantle = dismantle == null ? List.of() : List.copyOf(dismantle);
        steps = steps == null ? List.of() : List.copyOf(steps);
        source = source == null || source.isBlank() ? "CRAFT" : source;
        attrs = attrs == null ? Attrs.ZERO : attrs;
    }

    /** 三维属性(战力的分解);蓝本不写时由部位权重从 power 推导 */
    public record Attrs(@JsonProperty("atk") int atk,
                        @JsonProperty("def") int def,
                        @JsonProperty("hp") int hp) {

        public static final Attrs ZERO = new Attrs(0, 0, 0);

        /** 折叠战力:atk×3 + def×2 + hp/5(向下取整) */
        public int power() {
            return atk * 3 + def * 2 + hp / 5;
        }

        public boolean isZero() {
            return atk <= 0 && def <= 0 && hp <= 0;
        }

        public Attrs plus(Attrs other) {
            if (other == null) {
                return this;
            }
            return new Attrs(atk + other.atk, def + other.def, hp + other.hp);
        }
    }

    /** 强化到下一级的花费(level 为当前强化等级,0 起) */
    public EquipmentStep nextStep(int level) {
        return level >= 0 && level < steps.size() ? steps.get(level) : null;
    }

    public boolean craftable() {
        return "CRAFT".equals(source);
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
