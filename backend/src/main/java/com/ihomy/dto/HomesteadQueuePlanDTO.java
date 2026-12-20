package com.ihomy.dto;

import com.ihomy.homestead.HomesteadConst;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 将已确认的备料步骤和最终制作一起排到队尾。只接受有限次数，配装只在最后一步应用。 */
public record HomesteadQueuePlanDTO(
        @NotNull @Size(min = 2, max = HomesteadConst.QUEUE_SLOTS_MAX) List<@NotNull @Valid Step> steps,
        @Min(0) @Max(50) Integer loadoutIndex) {
    public record Step(@NotBlank @Size(max = 32) String actionCode,
                       @NotNull @Min(1) @Max(HomesteadConst.QUEUE_TIMES_MAX) Integer times) {}
}
