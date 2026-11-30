package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 技能条目(content/homestead/skills.json)。
 * kind:GATHER(采集,野外动作不耗材)/ PROCESS(加工,动作消耗材料)/
 *      COMBAT(战斗,消耗补给并自动判定)/ REFINE(精炼,消耗材料或装备)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SkillDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("kind") String kind,
        @JsonProperty("icon") String icon,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("group") String group,
        @JsonProperty("line") String line,
        @JsonProperty("sort") int sort) {

    public static final String KIND_GATHER = "GATHER";
    public static final String KIND_PROCESS = "PROCESS";
    public static final String KIND_COMBAT = "COMBAT";
    public static final String KIND_REFINE = "REFINE";
    public static final String KIND_SERVICE = "SERVICE";
}
