package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 图鉴三层与加成(content/codex.json,玩法稿 §4.3/§4.4)。
 *
 * <p>三层子帽是**草案数值**(§5.2.2 配套未决):种 0.15%/种 封 15%、变体 0.2%/个 封 8%、套装 1%/套封 10%,
 * 三层合计硬顶 +33%。全部按 bp 记(1% = 100bp),改 JSON 即可,不改代码。
 * 套装层要点了册 · 成套(CHENGTAO)才计入。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CodexDef(
        @JsonProperty("tiers") Tiers tiers,
        @JsonProperty("per_crop_bp") int perCropBp,
        @JsonProperty("crop_cap_bp") int cropCapBp,
        @JsonProperty("per_variant_bp") int perVariantBp,
        @JsonProperty("variant_cap_bp") int variantCapBp,
        @JsonProperty("per_set_bp") int perSetBp,
        @JsonProperty("set_cap_bp") int setCapBp,
        @JsonProperty("total_cap_bp") int totalCapBp,
        /** 套装加成的前置技能码(册 · 成套) */
        @JsonProperty("set_requires_skill") String setRequiresSkill) {

    /** 三层阈值:初识 1 / 熟悉 3 / 手记 5(收获次数) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tiers(
            @JsonProperty("initial") int initial,
            @JsonProperty("familiar") int familiar,
            @JsonProperty("manual") int manual) {
    }

    /** 按收获次数取层码:INITIAL / FAMILIAR / MANUAL(0 次 = 未收) */
    public String tierOf(int harvestCnt) {
        if (tiers == null || harvestCnt <= 0) {
            return null;
        }
        if (harvestCnt >= tiers.manual()) {
            return "MANUAL";
        }
        if (harvestCnt >= tiers.familiar()) {
            return "FAMILIAR";
        }
        if (harvestCnt >= tiers.initial()) {
            return "INITIAL";
        }
        return null;
    }

    public String tierName(String tier) {
        if (tier == null) {
            return "未见";
        }
        return switch (tier) {
            case "MANUAL" -> "手记";
            case "FAMILIAR" -> "熟悉";
            default -> "初识";
        };
    }
}
