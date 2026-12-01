package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 小院慢生活:强化装备一手。成功率、花费与是否能用护符都由服务端算。 */
@Data
public class HomesteadGearEnhanceDTO {
    @NotNull(message = "装备不能为空")
    private Long gearId;

    /** 带护符防掉级(背包没有护符时按不勾处理) */
    private Boolean charm;
    @jakarta.validation.constraints.Min(0)
    @jakarta.validation.constraints.Max(20)
    private int minProtectLevel;

    @Valid
    private HomesteadProtectionDTO protect;

    public boolean charmOrFalse() {
        return Boolean.TRUE.equals(protect != null && protect.getCharm() != null ? protect.getCharm() : charm);
    }
}
