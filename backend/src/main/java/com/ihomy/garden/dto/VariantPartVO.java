package com.ihomy.garden.dto;

import lombok.Data;

/**
 * 变体位点明细(渲染用):前端按 slot 决定是叠花层 / 换叶纹遮罩 / 整体上色。
 * code 是同一位点内的取值短码(重瓣 DBL、金边 GED、粉 PNK…),name 可直接显示。
 */
@Data
public class VariantPartVO {
    /** FLOWER_FORM / FOLIAGE / COLOR */
    private String slot;
    private String slotName;
    private String code;
    private String name;
    /** COMMON / UNCOMMON / RARE */
    private String rarity;
}
