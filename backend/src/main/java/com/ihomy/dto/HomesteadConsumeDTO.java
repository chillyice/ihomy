package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:吃料理换限时 buff。份数只用来延长同一份的时长。 */
@Data
public class HomesteadConsumeDTO {
    @NotBlank(message = "物品不能为空")
    @Size(max = 24, message = "物品编码过长")
    private String itemCode;

    @Min(value = 1, message = "至少吃 1 份")
    @Max(value = 99, message = "一次最多吃 99 份")
    private Integer qty = 1;

    /** 从哪里取:BAG 背包(默认)/ CARRY 随身行囊 */
    @Size(max = 8, message = "来源编码过长")
    private String from;

    public int qtyOrOne() {
        return qty == null ? 1 : qty;
    }

    /** 是否从随身行囊取用(大小写不敏感) */
    public boolean fromCarry() {
        return from != null && "CARRY".equalsIgnoreCase(from.trim());
    }
}
