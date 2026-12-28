package com.ihomy.dto;

import com.ihomy.dto.FloorPlanGeometryDTO.RoomChange;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 1 拆 2 或 2 合 1。来源按请求次序匹配，第一间沿用原 ID。 */
public record FloorPlanReshapeDTO(
        @NotNull @Positive Long houseId,
        @NotNull Integer floor,
        @NotNull @Size(min = 1, max = 2) List<@NotNull @Valid RoomChange> sources,
        @NotNull @Size(min = 1, max = 2) List<@NotNull @Valid Target> targets,
        @Size(max = 36) String requestId, @jakarta.validation.constraints.PositiveOrZero Long expectedPlanVersion,
        @Size(max = 128) String previewId,
        @Size(max = 500) java.util.Map<@Positive Long, @NotNull Integer> assignments) {
    public FloorPlanReshapeDTO(Long houseId, Integer floor, List<RoomChange> sources, List<Target> targets) {
        this(houseId, floor, sources, targets, null, null, null, null);
    }

    public record Target(
            @NotBlank @Size(max = 50) String name,
            @NotBlank @Size(max = 65535) String geometry, @Size(max = 255) String note) {
        public Target(String name, String geometry) { this(name, geometry, null); }
    }
}
