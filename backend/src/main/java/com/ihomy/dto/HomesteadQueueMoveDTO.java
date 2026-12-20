package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:调整动作队列顺序。to=0 即「立即执行」,正在做的那件退回队列第一位。 */
@Data
public class HomesteadQueueMoveDTO {
    /** 要挪的那一格(0 = 正在做的队头) */
    @NotNull(message = "请选择要调整的工作")
    @Min(value = 0, message = "队列序号不合法")
    @Max(value = 4, message = "队列序号不合法")
    private Integer from;

    /** 挪到哪一格;0 = 立即执行 */
    @NotNull(message = "请选择目标位置")
    @Min(value = 0, message = "队列序号不合法")
    @Max(value = 4, message = "队列序号不合法")
    private Integer to;
    /** 玩家点击时看到的工作，防止队头恰好完成后误操作下一件。 */
    @Size(max = 36)
    private String entryId;
}
