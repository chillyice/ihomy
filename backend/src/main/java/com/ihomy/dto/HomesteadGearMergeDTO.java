package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 小院慢生活:合并同格两件材质版(主材版 + 特产版 → 第三件独立蓝本)。 */
@Data
public class HomesteadGearMergeDTO {
    /** 主材版实例(两件都会被消耗) */
    @NotNull(message = "装备不能为空")
    private Long gearId;

    /** 同格的另一版实例(主材版或特产版,与 gearId 成对) */
    @NotNull(message = "要选另一件装备")
    private Long withGearId;
    @jakarta.validation.constraints.Size(max = 40)
    private String blueprintCode;
}
