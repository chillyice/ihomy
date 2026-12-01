package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 小院慢生活:保存某流派的主动技能栏(顺序即施放优先级,最多 5 个)。 */
@Data
public class HomesteadCombatDTO {
    @NotBlank(message = "流派不能为空")
    @Size(max = 16, message = "流派编码过长")
    private String school;

    @Size(max = 5, message = "最多设置五项触发条件")
    private List<com.ihomy.homestead.core.HomesteadCombatBook.Trigger> triggers;

    @Size(max = 5, message = "技能栏最多放 5 个技能")
    private List<@NotBlank(message = "技能编码不能为空") @Size(max = 32, message = "技能编码过长") String> slots;
}
