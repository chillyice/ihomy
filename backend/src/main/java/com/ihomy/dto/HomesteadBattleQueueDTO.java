package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:把一场战斗(单挑 / 整区 / 深处副本整轮)排进动作队列。费用、体力与资格由服务端校验。 */
@Data
public class HomesteadBattleQueueDTO {
    @NotBlank(message = "请选择地图")
    @Size(max = 32, message = "地图编码过长")
    private String regionCode;

    /** 单挑的目标;空 = 区域整轮(深处副本只能整轮) */
    @Size(max = 32, message = "对手编码过长")
    private String monster;

    /** NORMAL / HARD / NIGHTMARE,空按 NORMAL */
    @Size(max = 16, message = "难度编码过长")
    private String difficulty;

    /** 开打前自动换上的配装,空 = 当前穿戴 */
    @Min(0)
    @Max(50)
    private Integer loadoutIndex;

    /** 要打几场:空/0 = 不限场次(一直打,收工才清);1..999 = 打满这么多场(区域整轮与副本都算一场,一场十波) */
    @Min(value = 0, message = "战斗次数不能是负数")
    @Max(value = 999, message = "一次最多排 999 场")
    private Integer times;

    /** 立即开战时保留当前任务及进度，默认排至队尾。 */
    private boolean immediate;
}
