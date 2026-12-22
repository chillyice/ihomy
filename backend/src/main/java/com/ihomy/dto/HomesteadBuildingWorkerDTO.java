package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:雇佣工人加速在建场地,需要指定一种食物并消耗铜板。 */
@Data
public class HomesteadBuildingWorkerDTO {
    @NotBlank(message = "场地不能为空")
    @Size(max = 24, message = "场地编码过长")
    private String buildingCode;
    @Min(0)
    @Max(10)
    private Integer expectedLevel;
    @NotBlank(message = "请选择食物")
    @Size(max = 48, message = "物品编码过长")
    private String foodItem;
}
