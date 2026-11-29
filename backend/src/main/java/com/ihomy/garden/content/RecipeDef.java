package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 材料链与食谱(content/recipes.json,玩法稿 §14.1/§14.2)。
 *
 * <p>材料规则只有 3 条、覆盖全部作物(赏类 ×3 榨花汁 / 花汁 ×3 + 玫瑰 精炼花露 / 材类 ×2 榨纤维);
 * 食谱 16 道。输入可以按物品码(item)或按类别标签(tag:USE_FOOD / USE_ORNAMENTAL / USE_MATERIAL),
 * 后者带 max_stage 时只收该阶段及以前的作物——这样「什锦沙拉」不会把高阶食材吃掉。
 *
 * <p>增益只走 8 类可落地的效果码(GROWTH_BP / YIELD_BP / SELL_BP / WATER_BP / FERTILIZE_BP /
 * XP_BP / COIN_BP / COOLDOWN_MIN),外加 FACILITY_BP(设施建造折价)、PLATFORM_XP_BP(内容创作积分,
 * ihomy 侧结算,游戏内只登记)与 NONE(无数值)。单条 ≤ ×1.5、同类同时 ≤2 条、全部同时 ≤3 条。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RecipeDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        /** FOOD / ORNAMENTAL / MATERIAL(展示分组) */
        @JsonProperty("group") String group,
        @JsonProperty("inputs") List<Input> inputs,
        @JsonProperty("output") Output output,
        @JsonProperty("effect") Effect effect) {

    /** 一项输入:按物品码或按类别标签;tag 输入可带 max_stage(只吃该阶及以前的作物) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Input(
            @JsonProperty("item") String item,
            @JsonProperty("tag") String tag,
            @JsonProperty("qty") int qty,
            @JsonProperty("max_stage") Integer maxStage) {
    }

    /** 产物(材料/干花束);null = 吃进肚子,只剩增益 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Output(
            @JsonProperty("item") String item,
            @JsonProperty("qty") int qty,
            @JsonProperty("item_type") String itemType,
            @JsonProperty("name") String name) {
    }

    /** 短效增益;kind=NONE 或 hours=0 的时刻 → 不落 garden_buff 行 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Effect(
            @JsonProperty("kind") String kind,
            @JsonProperty("bp") Integer bp,
            @JsonProperty("minutes") Integer minutes,
            /** ALL / VENUE / USE */
            @JsonProperty("scope") String scope,
            @JsonProperty("venue") String venue,
            @JsonProperty("use") String use,
            @JsonProperty("hours") int hours,
            @JsonProperty("text") String text) {

        public boolean hasBuff() {
            return kind != null && !"NONE".equals(kind) && hours > 0;
        }

        /** 增益基点(COOLDOWN_MIN 用 minutes,其余用 bp;缺省 100 = 无增益) */
        public int magnitudeBp() {
            return bp == null ? 100 : bp;
        }

        public int magnitudeMinutes() {
            return minutes == null ? 0 : minutes;
        }
    }

    /** 类别标签 → 作物 use(USE_FOOD → FOOD) */
    public static String useOfTag(String tag) {
        if (tag == null) {
            return null;
        }
        return switch (tag) {
            case "USE_FOOD" -> "FOOD";
            case "USE_ORNAMENTAL" -> "ORNAMENT";
            case "USE_MATERIAL" -> "MATERIAL";
            default -> null;
        };
    }
}
