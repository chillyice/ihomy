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
        @Size(max = 200) List<@NotNull @Valid RoomChange> rooms,
        @Size(max = 500) List<@NotNull @Valid FurnitureChange> furnitures,
        @Size(max = 36) String requestId, @jakarta.validation.constraints.PositiveOrZero Long expectedPlanVersion,
        @Size(max = 500) List<@NotNull @Valid Pin> pins) {
    public record Pin(@Positive @NotNull Long id, @NotNull @Positive Long roomId,
                      @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal relX,
                      @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal relY) {}

    public FloorPlanGeometryDTO(Long houseId, Integer floor, List<RoomChange> rooms, List<FurnitureChange> furnitures) {
        this(houseId, floor, rooms, furnitures, null, null, null);
    }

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
            @Positive Long roomId, Integer rotation) {
        public FurnitureChange(Long id, BigDecimal x, BigDecimal y, BigDecimal w, BigDecimal h, Long roomId) {
            this(id, x, y, w, h, roomId, null);
        }
    }
}
