package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 小院慢生活:投入技能对应素材加速在建场地。 */
@Data
public class HomesteadBuildingInvestDTO {
    @NotBlank(message = "场地不能为空")
    @Size(max = 24, message = "场地编码过长")
    private String buildingCode;
    @Min(0)
    @Max(10)
    private Integer expectedLevel;
    @NotEmpty(message = "请选择要投入的素材")
    @Size(max = 24, message = "一次最多投入 24 种素材")
    @Valid
    private List<Stack> items;

    @Data
    public static class Stack {
        @NotBlank(message = "物品不能为空")
        @Size(max = 48, message = "物品编码过长")
        private String item;
        @NotNull(message = "数量不能为空")
        @Min(value = 1, message = "投入数量必须大于 0")
        @Max(value = 999999999L, message = "投入数量过大")
        private Long qty;
    }
}
