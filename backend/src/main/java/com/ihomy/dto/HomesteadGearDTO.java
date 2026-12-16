package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 小院慢生活:制造 / 强化装备。花费与材料由服务端按内容表扣;qty = 一次开工连做几件。 */
@Data
public class HomesteadGearDTO {
    @NotBlank(message = "装备不能为空")
    @Size(max = 24, message = "装备编码过长")
    private String gearCode;
    private boolean useFind;
    @jakarta.validation.constraints.AssertFalse(message = "成品装备如需换料，请重新制作")
    private boolean replace;
    @jakarta.validation.constraints.Min(1)
    @jakarta.validation.constraints.Max(999)
    private int qty = 1;
    /** 传承料(装备实例 id)的取件顺序;空 = 服务端按「强化最低 → id 最小」自动挑 */
    private List<Long> feedIds;
    @jakarta.validation.Valid
    private HomesteadCraftSelections selections;
}
