package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** 一次楼层编辑。家具 roomId 省略时保留归属，修改时只能移入本层房间。 */
public record FloorPlanGeometryDTO(
        @NotNull @Positive Long houseId,
        @NotNull Integer floor,
        List<@NotNull @Valid RoomChange> rooms,
        List<@NotNull @Valid FurnitureChange> furnitures) {

    public FloorPlanGeometryDTO {
        if (rooms == null) rooms = List.of();
        if (furnitures == null) furnitures = List.of();
    }

    public record RoomChange(
            @NotNull @Positive Long id,
            @NotBlank @Size(max = 65535) String geometry) {}

    // family_furniture 四个坐标列都是 DECIMAL(12,2)，允许拖动产生的高精度小数。
    public record FurnitureChange(
            @NotNull @Positive Long id,
            @NotNull @DecimalMin("-9999999999.99") @DecimalMax("9999999999.99") BigDecimal x,
            @NotNull @DecimalMin("-9999999999.99") @DecimalMax("9999999999.99") BigDecimal y,
            @NotNull @DecimalMin("0.01") @DecimalMax("9999999999.99") BigDecimal w,
            @NotNull @DecimalMin("0.01") @DecimalMax("9999999999.99") BigDecimal h,
            @Positive Long roomId) {}
}
