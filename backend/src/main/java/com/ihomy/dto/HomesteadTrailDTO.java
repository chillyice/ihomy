package com.ihomy.dto;

import jakarta.validation.constraints.*;

public record HomesteadTrailDTO(
        @NotNull @PositiveOrZero Integer version,
        @NotBlank @Pattern(regexp = "TRAIL_(CLAIM|EQUIP|PACK|STUDY|BUILD)") String action,
        @NotBlank @Pattern(regexp = "[A-Z_0-9]{1,16}") String target,
        @NotNull @Min(1) @Max(99) Integer quantity
) {}
