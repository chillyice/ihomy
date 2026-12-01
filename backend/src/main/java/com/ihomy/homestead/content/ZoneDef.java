package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 采集地区(content/homestead/zones.json)。
 * <p>
 * 每个采集技能每阶一个地区:地区本身是一条「地区动作」,产出池由同阶同技能的野外采集动作派生
 * (见 {@link HomesteadContent}),一次完成按掷点只取池中一件,耗时与经验跟同阶单采一致,
 * 因此「扫一片地区」和「只采某一样」的每小时总件数相同,只是每样更少。
 * <p>
 * 地区不能写进 actions.json:动作校验里「采集只能产出一条原料」正是不允许这种池子动作的地方,
 * 地区动作也不进任务/副本的可用动作集合。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ZoneDef(
        @JsonProperty("code") String code,
        @JsonProperty("skill") String skill,
        @JsonProperty("tier") int tier,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn) {
}
