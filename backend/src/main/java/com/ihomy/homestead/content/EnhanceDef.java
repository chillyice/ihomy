package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 强化曲线(content/homestead/enhance.json):0→+20 共用一张表(装备与工具),
 * 概率由服务端按 {@code success_bp} + 阶位/场地修正掷点,这里只放「表」。
 * <p>
 * levels[k] 描述「当前 +k 强化到 +k+1」这一手:
 * success_bp 基础成功率、coins 与 materials 单次成本、repair_bp 磨损一级的修具石枚数。
 * 失败归零(护符降为 −1),所以成功率为唯一概率参数。
 * <p>
 * bonus_bp 为该级的累计额外倍率，家族倍率只放大额外部分。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EnhanceDef(
        @JsonProperty("decay_actions") int decayActions,
        @JsonProperty("family_multiplier") Map<String, Integer> familyMultiplier,
        @JsonProperty("levels") List<Level> levels) {

    public EnhanceDef {
        levels = levels == null ? List.of() : List.copyOf(levels);
        familyMultiplier = familyMultiplier == null ? Map.of() : Map.copyOf(familyMultiplier);
    }

    /** 强化上限 */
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

    /** 旧实例在迁移锚点保值，更高等级按新曲线的剩余进度增长到同家族终值。 */
    public int multiplierBp(String family, int enhance, int legacyEnhance) {
        int level = Math.clamp(enhance, 0, maxLevel());
        if (level == 0) return 10_000;
        int familyScale = family == null ? 1 : familyMultiplier.getOrDefault(family, 1);
        int bonus = levels.get(level - 1).bonusBp() * familyScale;
        int anchor = Math.clamp(legacyEnhance, 0, 10);
        if (anchor == 0) return 10_000 + bonus;
        if (level <= anchor) return 10_000 + 3_000 * level;
        int anchorBonus = levels.get(anchor - 1).bonusBp() * familyScale;
        int endBonus = levels.getLast().bonusBp() * familyScale;
        int preserved = 3_000 * anchor;
        return 10_000 + preserved + (int) ((long) (endBonus - preserved) * (bonus - anchorBonus) / (endBonus - anchorBonus));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Level(
            @JsonProperty("level") int level,
            @JsonProperty("success_bp") int successBp,
            @JsonProperty("bonus_bp") int bonusBp,
            @JsonProperty("coins") long coins,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials,
            @JsonProperty("repair_cost") int repairCost) {

        public Level {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }

        /** 成功后装备多卖的铜板必须由本手费用覆盖。 */
        public Level withMinCoins(long minimum) {
            return minimum > coins ? new Level(level, successBp, bonusBp, minimum, materials, repairCost) : this;
        }
    }

}
