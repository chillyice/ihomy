package com.ihomy.dto;

import jakarta.validation.constraints.*;

public record IotAnchorDTO(
        @NotNull @Positive Long houseId, @NotNull Integer floor,
        @NotNull @PositiveOrZero Long expectedPlanVersion,
        @NotNull @PositiveOrZero Long anchorVersion,
        @Positive Long roomId, Double x, Double y, Double height, Boolean remove) {}
