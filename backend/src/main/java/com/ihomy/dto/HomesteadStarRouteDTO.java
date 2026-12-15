package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HomesteadStarRouteDTO(
        @NotBlank(message = "请选择星图路线")
        @Size(max = 24, message = "星图路线编码过长")
        String route
) {}
