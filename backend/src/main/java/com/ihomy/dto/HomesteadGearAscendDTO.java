package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 小院慢生活:升品(同家族 3 件同品质 → 高一档,上限 EPIC);任务装备只有一件,升阶不用垫子。 */
@Data
public class HomesteadGearAscendDTO {
    /** 基底实例(保留强化与磨损) */
    @NotNull(message = "装备不能为空")
    private Long gearId;

    /** 两件垫子(同家族同品质,合成后消失);任务装备升阶传空 */
    @Size(max = 2, message = "最多带 2 件垫子")
    private List<Long> materialIds;
}
