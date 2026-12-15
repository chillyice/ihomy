package com.ihomy.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record HomesteadGearStanceDTO(
        @NotNull Long gearId,
        @NotNull @Pattern(regexp = "FAST|PIERCE|REEL|GUARD|PATROL|HARVEST") String stance) {}
