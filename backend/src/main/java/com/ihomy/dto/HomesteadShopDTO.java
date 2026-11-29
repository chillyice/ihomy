package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:用探险积分兑换宝箱或物品(可一次换多份,合计在服务端一次结算)。 */
@Data
public class HomesteadShopDTO {
    @NotBlank(message = "兑换项不能为空")
    @Size(max = 32, message = "兑换项编码过长")
    private String shopCode;

    @Min(value = 1, message = "至少兑换 1 次")
    @Max(value = 9999, message = "一次最多兑换 9999 次")
    private Integer qty = 1;

    public int qtyOrOne() {
        return qty == null ? 1 : qty;
    }
}
