package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 场域配置(content/venues.json):土壤类型、室内标记与网格(每格带解锁阶段)。
 * 归属(PLOT_OWNERSHIP)是工程常量,不进 content(架构分册 §19-B)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VenueDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("soil_type") String soilType,
        @JsonProperty("indoor") boolean indoor,
        @JsonProperty("slots") List<SlotDef> slots) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SlotDef(
            @JsonProperty("slot_no") int slotNo,
            @JsonProperty("unlock_stage") int unlockStage,
            @JsonProperty("grid") GridDef grid) {
    }

    /**
     * 子网格坐标:相邻 = 同组内 |Δrow|+|Δcol| == 1(正交,斜角不算,玩法稿 §6.1)。
     * 同一场域里的小盆/扩建、后院/深土区、农场/经济垄/加垄各自成组——跨组不构成邻里。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GridDef(
            @JsonProperty("group") String group,
            @JsonProperty("row") int row,
            @JsonProperty("col") int col) {
    }

    /**
     * 该格位的网格坐标。内容缺 grid 时(旧档)退化成「单格自成一组」——不与任何格子相邻,
     * 保证间作乘子恒 100 而不是把整片地判成邻居。
     */
    public GridDef gridOf(int slotNo) {
        if (slots != null) {
            for (SlotDef s : slots) {
                if (s.slotNo() == slotNo) {
                    return s.grid() != null ? s.grid() : new GridDef("S" + slotNo, 0, slotNo);
                }
            }
        }
        return new GridDef("S" + slotNo, 0, slotNo);
    }
}
