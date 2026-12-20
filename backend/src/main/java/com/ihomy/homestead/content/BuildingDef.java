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
        @JsonProperty("production_effects") List<EffectDef> productionEffects,
        @JsonProperty("steps") List<BuildingStep> steps) {

    /** 场地分组:普通建筑(可升 10 级)与 1 级工坊摆件 */
    public static final String GROUP_YARD = "YARD";
    public static final String GROUP_DECOR = "DECOR";

    public BuildingDef {
        group = group == null || group.isBlank() ? GROUP_YARD : group.trim().toUpperCase(java.util.Locale.ROOT);
        effects = effects == null ? List.of() : List.copyOf(effects);
        productionEffects = productionEffects == null ? List.of() : List.copyOf(productionEffects);
        steps = steps == null ? List.of() : List.copyOf(steps);
        if (!productionEffects.isEmpty()) {
            String target = switch (skill) {
                case "MILL" -> "BREWING";
                case "DAIRY", "FISHERY" -> "COOKING";
                default -> throw new IllegalArgumentException("该场地没有转入料理或酿造：" + code);
            };
            for (var effect : productionEffects) {
                if (!target.equals(effect.target()) || effect.bp() <= 0
                        || !List.of(EffectKind.SPEED, EffectKind.SAVE, EffectKind.XP).contains(effect.kind())) {
                    throw new IllegalArgumentException("旧工坊的新加成配置有误：" + code);
                }
            }
        }
    }

    /** 已经排入旧队列的工作保留原加成。当前工作与展示共用另一份，不叠加两次。 */
    public List<EffectDef> currentEffects() {
        return productionEffects.isEmpty() ? effects : productionEffects;
    }

    public String currentSkill() {
        return productionEffects.isEmpty() ? skill : productionEffects.getFirst().target();
    }

    /** 升到下一级的花费(level 为当前等级,0 = 还没建) */
    public BuildingStep nextStep(int level) {
        return level >= 0 && level < steps.size() ? steps.get(level) : null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Schedule(int planningDays, int buildingDays) {
        // 旧存档只存开建、完工时刻。按旧表施工时长精确识别，反推出最初交料的时间。
        private static final int[] OLD_PLANNING = {0, 1, 2, 2, 3, 4, 5, 6, 8, 10};
        private static final int[] OLD_BUILDING = {1, 2, 3, 4, 5, 7, 9, 12, 16, 21};

        private static final int[] SHORT_PLANNING = {0, 0, 0, 0, 1, 1, 1, 1, 1, 1};
        private static final int[] SHORT_BUILDING = {1, 1, 1, 1, 1, 1, 1, 1, 2, 3};

        /** 开工后沿用已付费时的截止日，只还原展示进度所需的交料时刻。 */
        public long startedAt(int level, long construction, long finish) {
            if (construction <= 0 || finish <= construction) return 0L;
            long elapsed = finish - construction;
            int planning = planningDays;
            if (level >= 0 && level < OLD_BUILDING.length) {
                if (elapsed == java.time.Duration.ofDays(SHORT_BUILDING[level]).toMillis()) {
                    planning = SHORT_PLANNING[level];
                } else if (elapsed == java.time.Duration.ofDays(OLD_BUILDING[level]).toMillis()) {
                    planning = OLD_PLANNING[level];
                }
            }
            return Math.max(0L, construction - java.time.Duration.ofDays(planning).toMillis());
        }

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
