package com.ihomy.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** 小院慢生活:穿 / 脱装备与工具。gearId、toolCode 都为空表示脱下 slotCode 那个部位。 */
@Data
public class HomesteadWearDTO {
    @Size(max = 16, message = "部位编码过长")
    private String slotCode;

    /** 装备实例 id(空 = 该格不放装备) */
    private Long gearId;

    /** 工具编码(工具也是装备,占 WEAPON / OFF_HAND 格;与 gearId 互斥) */
    @Size(max = 24, message = "工具编码过长")
    private String toolCode;
}
