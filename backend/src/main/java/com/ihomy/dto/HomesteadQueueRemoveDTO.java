package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 小院慢生活:从动作队列里删掉某一格。删队头就是取消正在做的那件,后面的格子顶上继续。 */
@Data
public class HomesteadQueueRemoveDTO {
    /** 要删的那一格(0 = 正在做的队头) */
    @NotNull(message = "请选择要删除的工作")
    @Min(value = 0, message = "队列序号不合法")
    @Max(value = 4, message = "队列序号不合法")
    private Integer index;
}
