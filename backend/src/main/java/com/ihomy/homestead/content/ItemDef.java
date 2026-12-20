package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 物品条目(content/homestead/items.json)。
 * category:MATERIAL(采集原料)/ PRODUCT(加工成品)/ RARE(稀有特产)/
 *          FOOD(食物)/ DRINK(饮品)/ REPAIR(修具石)。
 * buff 只挂在部分成品上:使用后给一段时间加成(kind=SPEED/XP/YIELD/RARE/POWER/HEAL 等)。
 * carry=true 只有 FOOD/DRINK 允许,表示可以装进随身格(计划 §11.6)。
 * expected_hours / min_level 只对稀有物有意义,装载时按来源动作耗时反算 ppm。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ItemDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("category") String category,
        @JsonProperty("sell_price") long sellPrice,
        @JsonProperty("buff") BuffDef buff,
        @JsonProperty("rarity") String rarity,
        @JsonProperty("min_level") Integer minLevel,
        @JsonProperty("expected_hours") Double expectedHours,
        @JsonProperty("uses") String uses,
        @JsonProperty("carry") Boolean carry,
        @JsonProperty("service_skill") String serviceSkill,
        @JsonProperty("service_tier") Integer serviceTier) {

    public static final String CAT_MATERIAL = "MATERIAL";
    public static final String CAT_PRODUCT = "PRODUCT";
    public static final String CAT_RARE = "RARE";
    public static final String CAT_FOOD = "FOOD";
    public static final String CAT_DRINK = "DRINK";
    public static final String CAT_REPAIR = "REPAIR";
    public static final String CAT_SUPPLY = "SUPPLY";
    public static final String CAT_BOOSTER = "BOOSTER";
    /** 技能书:使用后学会对应的主动战斗技能(消耗一本),不可吃、不可装随身格 */
    public static final String CAT_BOOK = "BOOK";

    public ItemDef {
        serviceTier = serviceTier == null ? 0 : serviceTier;
        minLevel = minLevel == null ? 0 : minLevel;
        expectedHours = expectedHours == null ? 0.0 : expectedHours;
        carry = carry != null && carry;
    }

    /** 是否是可以吃/喝的料理 */
    public boolean consumable() {
        return buff != null;
    }

    /** 是否可装进随身格(只有 FOOD/DRINK) */
    public boolean carryable() {
        return carry && (CAT_FOOD.equals(category) || CAT_DRINK.equals(category));
    }

    /** 是否稀有物(带 expected_hours 的三档) */
    public boolean rareDrop() {
        return expectedHours > 0;
    }

    public boolean protectionMaterial() {
        return CAT_MATERIAL.equals(category) || CAT_PRODUCT.equals(category);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BuffDef(
            @JsonProperty("kind") String kind,
            @JsonProperty("target") String target,
            // RESTORE_MP 是固定法力点数，其余按基点计。
            @JsonProperty("bp") int bp,
            @JsonProperty("minutes") int minutes) {

        public static final String KIND_SPEED = "SPEED";
        public static final String KIND_XP = "XP";
        public static final String KIND_YIELD = "YIELD";
        public static final String KIND_RARE = "RARE";
        public static final String KIND_EFFICIENCY = "EFFICIENCY";
        public static final String KIND_SAVE = "SAVE";
        public static final String KIND_POWER = "POWER";
        public static final String KIND_HEAL = "HEAL";
        public static final String KIND_GATHER_PROCESS = EffectKind.GATHER_PROCESS;
        public static final String KIND_RESTORE_MP = EffectKind.RESTORE_MP;
        public static final String KIND_REGEN_HP = EffectKind.REGEN_HP;
        public static final String KIND_REGEN_MP = EffectKind.REGEN_MP;
        public static final String KIND_SELL_BONUS = "SELL_BONUS";
        /** 保养件专用:修具时给的磨损减速,不参与料理加成结算(第四轮 §8 A) */
        public static final String KIND_WEAR_GUARD = "WEAR_GUARD";
        /** 稀有引子专用:生效期间该技能稀有必出(第四轮 §8 F),不是八维 RARE 的概率加成 */
        public static final String KIND_RARE_GUARANTEE = "RARE_GUARANTEE";
    }
}
