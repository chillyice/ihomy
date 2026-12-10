package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 装备合并配方(content/homestead/equipment.json 的 merges)。
 * <p>
 * 输入是同格(部位 × 流派 × 档,武器按攻击方式 × 档)的两件独立蓝本:主材版与特产版。
 * 产物是第三件独立蓝本({@code source=MERGE}),属性取两版并集、同名取高;
 * 实例侧品质取高、强化 {@code floor(最高输入 × 70%)},确定性成功,见计划 §3.4.1。
 * <p>
 * coins/materials/advanced 由内容显式登记:高级物品只从现有稀有物里挑
 * (CRAFT 鲁班尺/公输机匣、SEWING 金蚕丝/孔雀羽线、SMITH 星纹铁/天外陨晶),
 * T2/T3 没有本线稀有可用,只收两种材质与铜钱。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GearMergeDef(
        @JsonProperty("code") String code,
        @JsonProperty("from") List<String> from,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("desc") String desc,
        @JsonProperty("desc_en") String descEn,
        @JsonProperty("coins") long coins,
        @JsonProperty("materials") List<ActionDef.ItemAmount> materials,
        @JsonProperty("advanced") List<ActionDef.ItemAmount> advanced) {

    public GearMergeDef {
        from = from == null ? List.of() : List.copyOf(from);
        materials = materials == null ? List.of() : List.copyOf(materials);
        advanced = advanced == null ? List.of() : List.copyOf(advanced);
    }
}
