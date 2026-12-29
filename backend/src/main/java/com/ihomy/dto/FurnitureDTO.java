package com.ihomy.dto;

import lombok.Data;

/**
 * 家具参数(family_furniture):挂在房间下。
 */
@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class FurnitureDTO extends ItemWriteDTO {
    /** PLACE / LIBRARY / DELETE */
    private String action;
    private Long roomId;
    @jakarta.validation.constraints.Size(max = 50)
    private String name;
    @jakarta.validation.constraints.Size(max = 20)
    private String type;
    private java.math.BigDecimal x;
    private java.math.BigDecimal y;
    private java.math.BigDecimal w;
    private java.math.BigDecimal h;
    /** 顺时针朝向。w/h 始终为旋转后的外框。 */
    private Integer rotation;
    @jakarta.validation.constraints.Size(max = 255)
    private String note;
}