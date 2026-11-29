package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 工具定义(content/tools.json,玩法稿 §13 三件工具 1–5 级)。
 *
 * <p>等级 0 = 出厂(不建行,garden_tool 只在第一次强化时插入);等级 n 的系数 = 100 + per_level_bp × n
 * (洒水壶满级 150 / 营养土 175 / 剪刀 140)。工具加成只作用于它自己那一处
 * (浇水加成 / 施肥加成 / 收获产量),不与其他工具相乘,也不进成长链的公共乘子。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        /** 效果码:WATER_BP / FERTILIZE_BP / YIELD_BP(服务层解释) */
        @JsonProperty("effect") String effect,
        @JsonProperty("effect_text") String effectText,
        @JsonProperty("per_level_bp") int perLevelBp,
        @JsonProperty("max_level") int maxLevel,
        @JsonProperty("unlock_stage") int unlockStage,
        @JsonProperty("upgrades") List<Upgrade> upgrades) {

    /** 一次强化:升到 to_level 要的园币与材料(材料码 → 数量) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Upgrade(
            @JsonProperty("to_level") int toLevel,
            @JsonProperty("coins") int coins,
            @JsonProperty("items") Map<String, Integer> items) {
    }

    /** 等级 level 的加成系数(基点):0 级 = 100(不建行 = 出厂) */
    public int bpAt(int level) {
        return level <= 0 ? 100 : 100 + perLevelBp * Math.min(level, maxLevel);
    }

    /** 从 level 升到 level+1 的那一步(level 越界 / 表缺这一步 → null) */
    public Upgrade stepFrom(int level) {
        if (upgrades == null || level < 0 || level >= maxLevel) {
            return null;
        }
        for (Upgrade u : upgrades) {
            if (u.toLevel() == level + 1) {
                return u;
            }
        }
        return null;
    }
}
