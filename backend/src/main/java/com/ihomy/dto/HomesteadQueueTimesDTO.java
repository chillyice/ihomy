package com.ihomy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 在原队列位置修改剩余次数。0 表示一直做，不改变已经结算的成果。 */
public record HomesteadQueueTimesDTO(
        @NotNull @Min(0) @Max(4) Integer index,
        @NotBlank @Size(max = 36) String entryId,
        @NotNull @Min(0) @Max(9999) Integer remaining) {}
