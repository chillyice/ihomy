package com.ihomy.dto;

import lombok.Data;

/**
 * 房间参数(family_room):挂在房子下,2期户型图将在此基础上扩展坐标字段。
 */
@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class RoomDTO extends ItemWriteDTO {
    private Long houseId;
    @jakarta.validation.constraints.Size(max = 50)
    private String name;
    private Integer floor;
    private Integer sortOrder;
    @jakarta.validation.constraints.Size(max = 255)
    private String note;
    @jakarta.validation.constraints.Size(max = 65535)
    private String geometry;
    @jakarta.validation.constraints.Size(max = 16000)
    private String design;
}