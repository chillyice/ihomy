package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 场地条目(content/homestead/buildings.json)。
 * 技能工坊/仓房/晒场/井台与第四轮服务场地均为 0→10 级,effects 按级线性累加;
 * group=DECOR 的工坊摆件只有 1 级,只给本技能 +50bp 速度。
 * 工坊的 unlock_action 指向本技能第 6 个动作(门槛 70 级 + 本级 5 级)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BuildingDef(
        @JsonProperty("code") String code,
        @JsonProperty("skill") String skill,
        @JsonProperty("unlock_action") String unlockAction,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("icon") String icon,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("group") String group,
        @JsonProperty("max_level") int maxLevel,
        @JsonProperty("effects") List<EffectDef> effects,
        @JsonProperty("steps") List<BuildingStep> steps) {

    /** 场地分组:普通建筑(可升 10 级)与 1 级工坊摆件 */
    public static final String GROUP_YARD = "YARD";
    public static final String GROUP_DECOR = "DECOR";

    public BuildingDef {
        group = group == null || group.isBlank() ? GROUP_YARD : group.trim().toUpperCase(java.util.Locale.ROOT);
        effects = effects == null ? List.of() : List.copyOf(effects);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    /** 升到下一级的花费(level 为当前等级,0 = 还没建) */
    public BuildingStep nextStep(int level) {
        return level >= 0 && level < steps.size() ? steps.get(level) : null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Schedule(int planningDays, int buildingDays) {
        public Schedule {
            if (planningDays < 0 || buildingDays < 1) throw new IllegalArgumentException("场地工期配置有误");
        }
        public long constructionAt(long start) {
            return start + java.time.Duration.ofDays(planningDays).toMillis();
        }
        public long finishAt(long start) {
            return constructionAt(start) + java.time.Duration.ofDays(buildingDays).toMillis();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BuildingStep(
            @JsonProperty("coins") long coins,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials) {

        public BuildingStep {
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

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
