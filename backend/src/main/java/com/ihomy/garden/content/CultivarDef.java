package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 品种层条目(content/cultivars.json,玩法稿 §5.2.2)。
 *
 * <p><b>只写差异,不写重复</b>:同物种下的园艺品种(番茄 → 樱桃番茄 / 罗马番茄)形态继承父种,
 * 所以这里**没有** use / form / family / duration / yield / soil / temp / stage 字段——
 * 这些一律从父种抄,改不动。可改的只有三处:
 * <ol>
 *   <li>季节倍率 {@code season_mult} / {@code off_season_mult}(本命季 / 逆季成长);</li>
 *   <li>售价 {@code seed_price} / {@code fruit_price}(种子包与单果);</li>
 *   <li>变体池子集 {@code variant_values}:按位点收窄到父种池里的一部分取值(形态本身不新增)。</li>
 * </ol>
 * <p>{@code outlet} 是 §5.2.2 的准入条件:每个品种都必须答得出「为什么非种它不可」。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CultivarDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("parent") String parent,
        /** 单果卖价;null = 继承父种 */
        @JsonProperty("fruit_price") Integer fruitPrice,
        /** 种子包价;null = 继承父种 */
        @JsonProperty("seed_price") Integer seedPrice,
        /** 本命季成长倍率;null = 继承父种 */
        @JsonProperty("season_mult") Double seasonMult,
        /** 逆季成长倍率;null = 继承父种 */
        @JsonProperty("off_season_mult") Double offSeasonMult,
        /** 变体池子集(位点 → 允许取值);null = 完整继承父种池 */
        @JsonProperty("variant_values") Map<String, List<String>> variantValues,
        @JsonProperty("outlet") String outlet) {
}
