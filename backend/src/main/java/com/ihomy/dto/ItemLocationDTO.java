package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class ItemLocationDTO extends ItemWriteDTO {
    @NotEmpty @Size(max = 200)
    private List<@NotNull @Valid Entry> items;

    public record Entry(@NotNull @Positive Long id, @NotNull @PositiveOrZero Long expectedLocationVersion,
                        @Positive Long roomId, @Positive Long furnitureId, Boolean replaceAnchor,
                        @Size(max = 50) String position, Boolean clearPosition,
                        @Pattern(regexp = "MANUAL|NONE") String markSource,
                        @DecimalMin("0") @DecimalMax("1") BigDecimal relX,
                        @DecimalMin("0") @DecimalMax("1") BigDecimal relY) {}
}
