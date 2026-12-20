package com.ihomy.dto;

import jakarta.validation.constraints.*;

public record HomesteadWildDTO(
        @NotNull @PositiveOrZero Integer version,
        @NotNull @PositiveOrZero Long sequence,
        @NotBlank @Pattern(regexp = "FIGHT|TREK|COOK|REFINE") String action,
        @NotBlank @Pattern(regexp = "[0-9]|1[0-5]|GALE|BULWARK|EMBER|TIDE") String target,
        @NotBlank @Pattern(regexp = "GALE|BULWARK|EMBER|TIDE") String style,
        @NotBlank @Pattern(regexp = "A|B") String branch,
        @NotNull Boolean meal,
        @Min(1) @Max(99) Integer quantity
) {
    public HomesteadWildDTO(Integer version, Long sequence, String action, String target,
                            String style, String branch, Boolean meal) {
        this(version, sequence, action, target, style, branch, meal, null);
    }
}
