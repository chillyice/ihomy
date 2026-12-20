package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:切换挂机动作 / 把动作排到队尾。动作门槛/材料由服务端校验,前端传的只是意图。 */
@Data
public class HomesteadActionDTO {
    @NotBlank(message = "动作不能为空")
    @Size(max = 32, message = "动作编码过长")
    private String actionCode;

    /** 执行次数:空或 0 = 不限(做到材料断掉为止);1..9999 = 做满这么多次自动换下一件 */
    @Min(value = 0, message = "执行次数不能是负数")
    @Max(value = 9999, message = "一次最多排 9999 次")
    private Integer times;
    @Min(0)
    @Max(50)
    private Integer loadoutIndex;

    /** 有限批次依赖前序产出时，入队前重新核对整批材料。 */
    private Boolean checkSupply;
}
