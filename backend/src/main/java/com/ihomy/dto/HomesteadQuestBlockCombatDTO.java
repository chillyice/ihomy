package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 小院慢生活:第 10 格讨伐委托屏蔽开关。 */
@Data
public class HomesteadQuestBlockCombatDTO {
    @NotNull(message = "请指定是否屏蔽讨伐委托")
    private Boolean blocked;
}
