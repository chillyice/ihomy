package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:套装加冕(穿够 9 件后一次性;花费与效果由服务端按内容表算)。 */
@Data
public class HomesteadSetCrownDTO {
    @NotBlank(message = "套装不能为空")
    @Size(max = 24, message = "套装编码过长")
    private String setCode;
}
