package com.ihomy.dto;

import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.List;
import java.util.Map;

/** 仅传当前层补丁，其他层及未识别字段原样保留。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ItemLevelDTO extends ItemWriteDTO {
    @Positive
    private Long houseId;
    @NotBlank @Pattern(regexp = "ADD|ORDER|RENUMBER|DELETE_FLOOR|MOVE_ROOMS|PATCH|CLEAR|DELETE_ROOMS|RESHAPE|DELETE_FURNITURE|LIBRARY")
    private String action;
    @NotNull
    private Integer floor;
    private Integer targetFloor;
    @Size(max = 500)
    private List<@NotNull Integer> floorOrder;
    @Size(max = 200)
    private List<@NotNull @Positive Long> roomIds;
    @Positive
    private Long furnitureId;
    @Size(max = 12)
    private Map<String, Object> patch;
}
