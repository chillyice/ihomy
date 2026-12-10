package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 小院慢生活:宝石合成与镶嵌。
 * 合成只用 gemCode + qty(产物进背包);镶 / 取再带 gearId 与 slot,归属与槽位由服务端校验。
 */
@Data
public class HomesteadGemDTO {
    @NotBlank(message = "宝石不能为空")
    @Size(max = 24, message = "宝石编码过长")
    private String gemCode;
    @Min(1)
    @Max(999)
    private int qty = 1;
    /** 镶 / 取时的目标装备实例 */
    private Long gearId;
    /** 槽位下标(0 起);空按第一槽 */
    private Integer slot;

    public int slotOrZero() {
        return slot == null ? 0 : slot;
    }
}
