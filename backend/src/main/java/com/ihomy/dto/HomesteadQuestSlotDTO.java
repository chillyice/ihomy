package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:任务板格位(接取 / 领奖 / 放弃 / 刷新 / 挂屏蔽牌共用)。 */
@Data
public class HomesteadQuestSlotDTO {
    @NotNull(message = "任务格不能为空")
    @Min(value = 0, message = "任务格从 0 起")
    @Max(value = 19, message = "任务板最多 20 格")
    private Integer slot;

    /** 屏蔽用归属编码:讨伐单填地图码,杂务委托不传 */
    @Size(max = 24, message = "地图编码过长")
    private String targetCode;
}
