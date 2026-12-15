package com.ihomy.dto;

import jakarta.validation.constraints.*;

public record HomesteadRiverDTO(
        @NotNull @PositiveOrZero Integer version,
        @NotNull @Positive Integer day,
        @NotBlank @Pattern(regexp = "[A-Z_]{1,32}") String action,
        @NotBlank @Size(max = 48) String target,
        @NotNull @Min(1) @Max(100000) Integer quantity
) {}
