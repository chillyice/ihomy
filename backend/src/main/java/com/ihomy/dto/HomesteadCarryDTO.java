package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 小院慢生活:随身行囊全量提交。每次把整袋的格位都传上来(空列表 = 清空),服务端按差额守恒。
 */
@Data
public class HomesteadCarryDTO {

    @NotBlank(message = "袋子不能为空")
    @Size(max = 8, message = "袋子编码过长")
    private String bag;

    @Valid
    @Size(max = 6, message = "袋子最多 6 格")
    private List<Slot> slots;

    /** 一格:格位序号(1 起)、物品编码、数量 */
    @Data
    public static class Slot {

        @Min(value = 1, message = "格位从 1 开始")
        @Max(value = 6, message = "格位超出上限")
        private Integer slot;

        @Size(max = 24, message = "物品编码过长")
        private String code;

        @Min(value = 1, message = "每格至少放 1 件")
        @Max(value = 9999, message = "每格最多 9999 件")
        private Long qty;
    }
}
