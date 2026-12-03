package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 作物状态异常配置(content/anomalies.json,玩法稿 §8.2「会病不会死」)。
 *
 * <p>五条状态全部**读时推导、零存储**:输入是地块行(播种/上次晒太阳/上次浇水/设施/驱虫压制到期)+
 * 家庭天气历史 + 照料流水;判完即用,不落状态位。同一株只取**最重的一项负向**进成长链
 * (徽章可同时挂多项,但乘子不叠乘),否则连阴 + 高温 + 虫害一起乘会把苗直接打停。
 *
 * <p>锦化是唯一正向:无任何负向 + 最近 24h 照料过 + 本茬照料满 3 次 → 72 小时窗内 ×1.15/+20%。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AnomalyDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        /** NEGATIVE 负向 / POSITIVE 正向(锦化) */
        @JsonProperty("tone") String tone,
        /** 成长乘子基点(徒长 100 = 不扣成长只扣产量) */
        @JsonProperty("growth_bp") int growthBp,
        /** 产量乘子基点(80 = −20%) */
        @JsonProperty("yield_bp") int yieldBp,
        /** 徒长:连续非晴天数 */
        @JsonProperty("non_clear_days") Integer nonClearDays,
        /** 徒长:距上次晒太阳小时数 */
        @JsonProperty("sun_idle_hours") Integer sunIdleHours,
        /** 灼叶:当日最高温阈值 */
        @JsonProperty("temp_max_c") Integer tempMaxC,
        /** 虫害:闷热区间下限 */
        @JsonProperty("temp_min_c") Integer tempMinC,
        /** 虫害:连续雨天 */
        @JsonProperty("rain_days") Integer rainDays,
        /** 沤根:雨后多少小时内浇的水算浇过头 */
        @JsonProperty("after_rain_hours") Integer afterRainHours,
        /** 锦化:正向窗口小时数 */
        @JsonProperty("duration_hours") Integer durationHours,
        /** 锦化:最近一次照料须在多少小时内 */
        @JsonProperty("care_within_hours") Integer careWithinHours,
        /** 锦化:本茬照料次数下限 */
        @JsonProperty("care_min") Integer careMin,
        /** 面板给玩家的一句话解法 */
        @JsonProperty("solver_text") String solverText) {

    public static final String TONE_NEGATIVE = "NEGATIVE";
    public static final String TONE_POSITIVE = "POSITIVE";

    public boolean negative() {
        return !TONE_POSITIVE.equals(tone);
    }

    public int growthBpOr100() {
        return growthBp <= 0 ? 100 : growthBp;
    }

    public int yieldBpOr100() {
        return yieldBp <= 0 ? 100 : yieldBp;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record File(
            @JsonProperty("version") Integer version,
            @JsonProperty("note") String note,
            @JsonProperty("states") List<AnomalyDef> states,
            @JsonProperty("repellent") Repellent repellent,
            @JsonProperty("prune") Prune prune) {
    }

    /** 驱虫剂:现做现用(item_code 由 recipes.json 的 PEST_REPELLENT 材料规则产出) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Repellent(
            @JsonProperty("item_code") String itemCode,
            @JsonProperty("name") String name,
            @JsonProperty("clear_hours") int clearHours,
            @JsonProperty("crop") String crop,
            @JsonProperty("crop_qty") int cropQty,
            @JsonProperty("note") String note) {
    }

    /** 修枝:剪刀等级越高压得越久,每地块每天一次 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Prune(
            @JsonProperty("clear_hours_base") int clearHoursBase,
            @JsonProperty("clear_hours_per_tool_level") int clearHoursPerToolLevel,
            @JsonProperty("note") String note) {

        /** 修枝压制小时数(剪刀 1 级 = base,每多 1 级 +perLevel) */
        public int clearHours(int toolLevel) {
            return clearHoursBase + clearHoursPerToolLevel * Math.max(0, toolLevel - 1);
        }
    }
}
