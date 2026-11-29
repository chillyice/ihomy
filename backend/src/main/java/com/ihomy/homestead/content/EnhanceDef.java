package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 强化曲线(content/homestead/enhance.json):0→+10 共用一张表(装备与工具),
 * 概率由服务端按 {@code success_bp} + 阶位/场地修正掷点,这里只放「表」。
 * <p>
 * levels[k] 描述「当前 +k 强化到 +k+1」这一手:
 * success_bp 基础成功率、coins 与 materials 单次成本、repair_bp 磨损一级的修具石枚数。
 * 失败归零(护符降为 −1),所以成功率为唯一概率参数。
 * <p>
 * decay_actions = 磨损掉 1 级所需的「相关动作完成次数」;gear_multiplier = 装备强化倍率
 * {@code (base + step × n) / base};tool_per_level = 工具每 +1 的固定加成(基点)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EnhanceDef(
        @JsonProperty("decay_actions") int decayActions,
        @JsonProperty("gear_multiplier") GearMultiplier gearMultiplier,
        @JsonProperty("tool_per_level") ToolPerLevel toolPerLevel,
        @JsonProperty("levels") List<Level> levels) {

    public EnhanceDef {
        levels = levels == null ? List.of() : List.copyOf(levels);
        gearMultiplier = gearMultiplier == null ? new GearMultiplier(10, 3) : gearMultiplier;
        toolPerLevel = toolPerLevel == null
                ? new ToolPerLevel(100, 40, 15, 15) : toolPerLevel;
    }

    /** 强化上限(+10 即 10 级) */
    public int maxLevel() {
        return levels.size();
    }

    /** 从 level 升到 level+1 的那一手(level 0 起;越界返回 null) */
    public Level level(int level) {
        return level >= 0 && level < levels.size() ? levels.get(level) : null;
    }

    /** 磨损掉一级的修具石枚数(level = 掉级前的强化等级;越界按末级) */
    public int repairCost(int level) {
        if (levels.isEmpty()) {
            return 0;
        }
        int idx = Math.min(Math.max(level, 1), levels.size()) - 1;
        return levels.get(idx).repairCost();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Level(
            @JsonProperty("level") int level,
            @JsonProperty("success_bp") int successBp,
            @JsonProperty("coins") long coins,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials,
            @JsonProperty("repair_cost") int repairCost) {

        public Level {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GearMultiplier(
            @JsonProperty("base") int base,
            @JsonProperty("step") int step) {

        public GearMultiplier {
            base = base <= 0 ? 10 : base;
            step = step < 0 ? 3 : step;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolPerLevel(
            @JsonProperty("speed_bp") int speedBp,
            @JsonProperty("xp_bp") int xpBp,
            @JsonProperty("yield_bp") int yieldBp,
            @JsonProperty("rare_bp") int rareBp) {
    }
}
