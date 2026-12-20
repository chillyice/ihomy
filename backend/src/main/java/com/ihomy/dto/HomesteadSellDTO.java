package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:卖出背包物品换铜板。库存、单价与合计取整都以服务端为准。 */
@Data
public class HomesteadSellDTO {
    @NotBlank(message = "物品不能为空")
    @Size(max = 24, message = "物品编码过长")
    private String itemCode;

    @NotNull(message = "数量不能为空")
    @Min(value = 1, message = "数量至少为 1")
    @Max(value = 9999, message = "一次最多卖 9999 件")
    private Long qty;

    @Pattern(regexp = "DIRECT|BARGAIN|SUPPLY", message = "请选择直接出售、议价或客栈供货")
    private String mode;
}
