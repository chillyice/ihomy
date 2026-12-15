package com.ihomy.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HomesteadFoodBatchDTO(
        @NotBlank(message = "食饮配方不能为空") @Size(max = 24, message = "物品编码过长") String itemCode,
        @Min(value = 1, message = "成品工序至少做一次") Integer times) {
}
