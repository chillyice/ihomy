package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class HomesteadConvertDTO {
    @NotBlank(message = "物品不能为空")
    @Size(max = 24, message = "物品编码过长")
    private String itemCode;

    @Size(max = 24, message = "换入物品编码过长")
    private String targetItemCode;

    @NotNull(message = "数量不能为空")
    @Min(value = 1, message = "数量至少为 1")
    @Max(value = 9999, message = "一次最多换 9999 件")
    private Integer qty;
}
