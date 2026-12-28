package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 房子共享设置:全量替换被共享家庭清单(空数组=撤销全部共享)。 */
@Getter
@Setter
public class HouseShareDTO extends ItemWriteDTO {
    @NotNull(message = "请核对共享家庭，撤销全部时请明确提交空列表")
    private List<@NotNull @Positive Long> familyIds;
}
