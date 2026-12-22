package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:大集买入每日货品(基础道具可一次买多份,装备/稀有每次 1 件)。 */
@Data
public class HomesteadBazaarDTO {
    @NotBlank(message = "货品不能为空")
    @Size(max = 64, message = "货品编码过长")
    private String offerCode;

    @Min(value = 1, message = "至少买 1 件")
    @Max(value = 9999, message = "一次最多买 9999 件")
    private Integer qty = 1;

    public int qtyOrOne() {
        return qty == null ? 1 : qty;
    }
}
