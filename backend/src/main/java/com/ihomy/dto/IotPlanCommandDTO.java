package com.ihomy.dto;

import jakarta.validation.constraints.*;
import java.util.Map;

/** 只接受一个稳定设备 ID。命令不可替换实体、区域或服务域。 */
public record IotPlanCommandDTO(
        @NotNull @Positive Long houseId, @NotNull Integer floor, @NotNull @Positive Long roomId,
        @NotNull @PositiveOrZero Long expectedPlanVersion, @NotNull @PositiveOrZero Long anchorVersion,
        @NotBlank @Size(max = 40) String service, @Size(max = 2) Map<String,Object> data) {}
