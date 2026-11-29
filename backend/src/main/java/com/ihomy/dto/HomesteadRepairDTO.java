package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:修复被磨损掉的强化等级(必成,收修具石)。 */
@Data
public class HomesteadRepairDTO {
    /** GEAR 或 TOOL */
    @NotBlank(message = "修复对象不能为空")
    @Size(max = 12, message = "修复对象编码过长")
    private String ownerType;

    /** 装备实例 id,或工具编码 */
    @NotBlank(message = "对象不能为空")
    @Size(max = 32, message = "对象编码过长")
    private String ownerId;
}
