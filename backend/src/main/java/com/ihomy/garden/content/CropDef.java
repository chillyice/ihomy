package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 作物配置条目(content/crops.json,唯一真相源为 garden 仓 content/,构建期拷贝)。
 * 字段名与 JSON snake_case 一一对应;倍率以基点(int)参与运算,核心禁浮点(NFR-02)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CropDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("use") String use,
        @JsonProperty("form") String form,
        @JsonProperty("unlock_stage") int unlockStage,
        @JsonProperty("duration_hours") int durationHours,
        @JsonProperty("yield_min") int yieldMin,
        @JsonProperty("yield_max") int yieldMax,
        @JsonProperty("seed_price") int seedPrice,
        @JsonProperty("fruit_price") int fruitPrice,
        @JsonProperty("seasons") List<String> seasons,
        @JsonProperty("season_mult") double seasonMult,
        @JsonProperty("off_season_mult") double offSeasonMult,
        @JsonProperty("soil_preference") List<String> soilPreference,
        @JsonProperty("soil_compatible") List<String> soilCompatible,
        @JsonProperty("hardiness") String hardiness,
        @JsonProperty("temp_min_c") Integer tempMinC,
        @JsonProperty("temp_max_c") Integer tempMaxC,
        @JsonProperty("first_pot") boolean firstPot,
        /** 独占出口(玩法稿 §5.2.2 的准入条件):为什么非种它不可。内容层字段,不参与任何数值计算 */
        @JsonProperty("outlet") String outlet,
        /**
         * 种下前必须装好的设施码(facilities.json 的 code;null = 无前置)。
         * 硬前置:缺设施时播种返回 409——攀援/防旱作物「必须靠设施才种得下」是玩法稿 §14.4 的原话。
         */
        @JsonProperty("requires_facility") String requiresFacility,
        /**
         * 品种层父种码(玩法稿 §5.2.2 cultivar):非空 = 这条是**园艺品种**,形态 / 用途 / 科 / 时长 /
         * 产量 / 土壤 / 温度 / 阶段全部继承父种,只允许季节倍率、售价、变体池子集三处覆写。
         * 父种自己为 null;代码按它做「形态继承」校验与面板上的「(父种名)」括注。
         */
        @JsonProperty("parent_code") String parentCode,
        /**
         * 科(families.json 的 code):重茬判定用——同一地块连续种同科会逐茬衰减(玩法稿 §6.1)。
         * 玩法稿那张科属对照表有 8 处与植物学不符(香蕉归棕榈科等),按植物学归一,逐条记在 families.json 的 note。
         */
        @JsonProperty("family") String family) {

    /** 本命季成长倍率(基点) */
    public int seasonMultBp() {
        return (int) Math.round(seasonMult * 100);
    }

    /** 逆季成长倍率(基点) */
    public int offSeasonMultBp() {
        return (int) Math.round(offSeasonMult * 100);
    }

    /**
     * 耐寒下限(℃):低于它算低温胁迫(玩法稿 §8.1)。未配置时按 hardiness 兜底——
     * NORMAL 5 / TOLERANT 2 / EXTREME 0,保证新作物漏配也不因 0 默认值把整片地判成受冻。
     */
    public int effectiveTempMinC() {
        if (tempMinC != null) {
            return tempMinC;
        }
        return switch (hardiness == null ? "NORMAL" : hardiness) {
            case "EXTREME" -> 0;
            case "TOLERANT" -> 2;
            default -> 5;
        };
    }

    /** 耐热上限(℃):高于它算高温胁迫;未配置时 NORMAL 30 / TOLERANT 33 / EXTREME 35 */
    public int effectiveTempMaxC() {
        if (tempMaxC != null) {
            return tempMaxC;
        }
        return switch (hardiness == null ? "NORMAL" : hardiness) {
            case "EXTREME" -> 35;
            case "TOLERANT" -> 33;
            default -> 30;
        };
    }
}
