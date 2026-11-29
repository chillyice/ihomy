package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:任务兑换所条目编码。 */
@Data
public class HomesteadQuestExchangeDTO {
    @NotBlank(message = "兑换项不能为空")
    @Size(max = 32, message = "兑换项编码过长")
    private String code;
}
