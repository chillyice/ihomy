package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 小院慢生活:升品(同家族 3 件同品质 → 高一档,上限 EPIC)。 */
@Data
public class HomesteadGearAscendDTO {
    /** 基底实例(保留强化与磨损) */
    @NotNull(message = "装备不能为空")
    private Long gearId;

    /** 两件垫子(同家族同品质,合成后消失) */
    @NotNull(message = "垫子不能为空")
    @Size(min = 2, max = 2, message = "升品要带 2 件垫子")
    private List<Long> materialIds;
}
