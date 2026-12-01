package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 工具条目(content/homestead/tools.json)。
 * 新模型:一技能一件(tool_code = T_&lt;SKILL&gt;),action 为空,steps[0..8] = 1→9 阶;
 * 老模型:一动作一件,action 指向动作,steps[0..4] = 1→5 阶(内容升级后废弃)。
 * effects 按阶数线性叠加,min_tier 表示从第几阶开始计(如「5 阶起多收」)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolDef(
        @JsonProperty("code") String code,
        @JsonProperty("action") String action,
        @JsonProperty("skill") String skill,
        @JsonProperty("craft_skill") String craftSkill,
        @JsonProperty("name") String name,
        @JsonProperty("names") List<String> names,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("names_en") List<String> namesEn,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("require_level") int requireLevel,
        @JsonProperty("effects") List<ToolEffect> effects,
        @JsonProperty("steps") List<ToolStep> steps) {

    public ToolDef {
        names = names == null ? List.of() : List.copyOf(names);
        namesEn = namesEn == null ? List.of() : List.copyOf(namesEn);
        effects = effects == null ? List.of() : List.copyOf(effects);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    /** 某阶的工具名:names[tier-1];越界或未配置时回退基础名(tier 0 按一阶)。 */
    public String nameAt(int tier) {
        int index = Math.max(1, tier) - 1;
        return index < names.size() ? names.get(index) : name;
    }

    /** 某阶的工具名(英文),回退规则同 {@link #nameAt(int)}。 */
    public String nameEnAt(int tier) {
        int index = Math.max(1, tier) - 1;
        return index < namesEn.size() ? namesEn.get(index) : nameEn;
    }

    /** 升到下一阶的花费(tier 为当前阶,0 = 还没制造) */
    public ToolStep nextStep(int tier) {
        return tier >= 0 && tier < steps.size() ? steps.get(tier) : null;
    }

    /** 是否一技能一件的新模型(没有绑定单个动作) */
    public boolean perSkill() {
        return action == null || action.isBlank();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolStep(
            @JsonProperty("coins") long coins,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials) {

        public ToolStep {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    /** 工具效果(每阶数值,min_tier 起生效:第 min_tier 阶算 1 份) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolEffect(
            @JsonProperty("kind") String kind,
            @JsonProperty("bp") int bp,
            @JsonProperty("min_tier") Integer minTier) {

        public ToolEffect {
            minTier = minTier == null || minTier < 1 ? 1 : minTier;
        }
    }
}
