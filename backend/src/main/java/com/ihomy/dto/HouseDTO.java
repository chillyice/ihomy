package com.ihomy.dto;

import lombok.Data;

/**
 * 房子参数(family_house):物品定位第2级粒度。
 */
@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class HouseDTO extends ItemWriteDTO {
    @jakarta.validation.constraints.Size(max = 50)
    private String name;
    @jakarta.validation.constraints.Size(max = 200)
    private String address;
    @jakarta.validation.constraints.Size(max = 65535)
    private String floorPlans;
    private Integer sortOrder;
}