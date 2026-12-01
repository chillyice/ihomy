package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:强化工具一手(按技能取该门工具)。成功率、花费与护符都由服务端算。 */
@Data
public class HomesteadToolEnhanceDTO {
    @NotBlank(message = "技能不能为空")
    @Size(max = 24, message = "技能编码过长")
    private String skill;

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
