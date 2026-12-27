package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 菜谱表单，含用料、厨具和步骤三个 JSON 字段。
 * JSON 字段前端传 JSON 字符串,后端原样存库。
 */
@Data
public class RecipeDTO {
    @NotBlank(message = "请填写菜名")
    @Size(max = 100, message = "菜名最多 100 字")
    private String name;
    @Size(max = 500, message = "封面图地址过长")
    private String coverImage;
    @Size(max = 20, message = "菜系取值不正确")
    private String cuisine;
    @Size(max = 20, message = "类别取值不正确")
    private String category;
    @Size(max = 20, message = "风味取值不正确")
    private String flavor;
    @Size(max = 500, message = "简介最多 500 字")
    private String description;
    private String ingredients;
    private String equipment;
    /** 每步可以包含 content、image_url、video_url、audio_url、ingredients、heat、timer_seconds。 */
    private String steps;
    /** 支持原声、用料、火候及计时的编辑器传 2，旧版只读这类菜谱。 */
    private Integer stepVersion;
}
