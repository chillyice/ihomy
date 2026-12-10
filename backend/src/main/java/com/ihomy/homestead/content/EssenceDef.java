package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.core.HomesteadTier;

import java.util.List;

/**
 * 技能精华掉率(content/homestead/essence.json)。
 * <p>
 * base_hours 按工作档位(T1–T9)给「每件期望墙钟小时」,引擎按动作裸耗时反算 ppm;
 * 服务类(换物/议价/强化)一次只结算一件、单位时间件数少,按 service_factor 折算(数值更小 = 概率更高)。
 * 不逐条动作写掉率:档位由 actions.json 的 level 决定,门类由 skills.json 的 kind 决定。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EssenceDef(
        @JsonProperty("base_hours") List<Double> baseHours,
        @JsonProperty("service_factor") Double serviceFactor) {

    public EssenceDef {
        baseHours = baseHours == null ? List.of() : List.copyOf(baseHours);
        serviceFactor = serviceFactor == null ? 0.0 : serviceFactor;
    }

    /** 表是否完整可用(缺文件/表长度不对时整条通道关闭) */
    public boolean usable() {
        return baseHours.size() == HomesteadTier.LEVELS.size() && serviceFactor > 0
                && baseHours.stream().allMatch(h -> h != null && h > 0);
    }

    /** 某档每件期望小时;越界按首/末档 */
    public double hours(int tier) {
        if (baseHours.isEmpty()) {
            return 0.0;
        }
        int index = Math.clamp(tier, 1, baseHours.size()) - 1;
        return baseHours.get(index);
    }
}
