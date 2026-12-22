package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:技能屏蔽槽(前 9 格)选择/清空。 */
@Data
public class HomesteadQuestBlockDTO {
    @NotNull(message = "屏蔽槽不能为空")
    @Min(value = 0, message = "屏蔽槽从 0 起")
    @Max(value = 8, message = "技能屏蔽槽最多 9 个")
    private Integer slot;

    /** 要屏蔽的技能码;留空表示清空这个槽 */
    @Size(max = 24, message = "技能编码过长")
    private String skillCode;
}
