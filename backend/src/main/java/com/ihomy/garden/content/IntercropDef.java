package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 邻作配置(content/intercrop.json,玩法稿 §6.1)。
 *
 * <p>相邻 = 同场域同一网格组内正交(|Δrow|+|Δcol| == 1),两侧都在种。效应**在播种时结算并冻结**,
 * 之后邻居怎么变都不回头改这一茬的乘子。单块地的相邻总修正钳制在 [clamp.min_bp, clamp.max_bp]。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IntercropDef(
        @JsonProperty("clamp") Clamp clamp,
        @JsonProperty("companion_bp") int companionBp,
        @JsonProperty("companions") List<Pair> companions,
        @JsonProperty("nitrogen_bp") int nitrogenBp,
        @JsonProperty("nitrogen_fixers") List<Code> nitrogenFixers,
        @JsonProperty("allelopathy") List<Allelopathy> allelopathy,
        @JsonProperty("shade") Shade shade) {

    /** 修正钳制区间(百分比) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Clamp(
            @JsonProperty("min_bp") int minBp,
            @JsonProperty("max_bp") int maxBp) {
    }

    /** 伴生对(无序) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pair(
            @JsonProperty("a") String a,
            @JsonProperty("b") String b,
            @JsonProperty("note") String note) {
    }

    /** 只有 code 的条目(固氮作物) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Code(
            @JsonProperty("code") String code,
            @JsonProperty("note") String note) {
    }

    /** 化感:种着它的邻居会压别人(不压自己) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Allelopathy(
            @JsonProperty("code") String code,
            @JsonProperty("bp") int bp,
            @JsonProperty("note") String note) {
    }

    /** 遮荫:高秆压矮秆;relief_facility 抵消这条 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Shade(
            @JsonProperty("bp") int bp,
            @JsonProperty("relief_facility") String reliefFacility,
            @JsonProperty("crops") List<String> crops,
            @JsonProperty("note") String note) {
    }

    public int clampMinBp() {
        return clamp == null ? -20 : clamp.minBp();
    }

    public int clampMaxBp() {
        return clamp == null ? 15 : clamp.maxBp();
    }

    /** 伴生对加成:命中返回正向 bp,否则 0 */
    public int companionBp(String a, String b) {
        if (a == null || b == null || companions == null) {
            return 0;
        }
        for (Pair p : companions) {
            if ((p.a().equals(a) && p.b().equals(b)) || (p.a().equals(b) && p.b().equals(a))) {
                return companionBp;
            }
        }
        return 0;
    }

    public String companionNote(String a, String b) {
        if (companions != null) {
            for (Pair p : companions) {
                if ((p.a().equals(a) && p.b().equals(b)) || (p.a().equals(b) && p.b().equals(a))) {
                    return p.note();
                }
            }
        }
        return null;
    }

    public boolean isNitrogenFixer(String cropCode) {
        if (cropCode == null || nitrogenFixers == null) {
            return false;
        }
        for (Code c : nitrogenFixers) {
            if (c.code().equals(cropCode)) {
                return true;
            }
        }
        return false;
    }

    public int allelopathyBp(String cropCode) {
        if (cropCode == null || allelopathy == null) {
            return 0;
        }
        for (Allelopathy a : allelopathy) {
            if (a.code().equals(cropCode)) {
                return a.bp();
            }
        }
        return 0;
    }

    public boolean isShadeCrop(String cropCode) {
        return shade != null && shade.crops() != null && cropCode != null && shade.crops().contains(cropCode);
    }

    public int shadeBp() {
        return shade == null ? 0 : shade.bp();
    }
}
