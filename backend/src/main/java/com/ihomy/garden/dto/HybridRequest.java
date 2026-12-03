package com.ihomy.garden.dto;

import lombok.Data;

import java.util.List;

/**
 * 定向杂交入参(P4,玩法稿 §5.5.2):按配方把两块亲本植株的性状融合进一株子代。
 *
 * <p>亲本顺序有意义:{@code parentPlotIds[0]} 必须是配方的第一个亲本、[1] 是第二个——
 * 融合时 A 先挑位点(规则见 {@code GardenHybrid.fuse}),顺序不同结果不同。
 */
@Data
public class HybridRequest {
    /** 配方码(content/hybrids.json,如 HYB_MINT_BASIL) */
    private String recipeCode;
    /** 两块亲本地块(已种且作物与配方一致) */
    private List<Long> parentPlotIds;
    /** 子代种到哪块空地 */
    private Long targetPlotId;
    /** 成员寄语(可选) */
    private String message;
}
