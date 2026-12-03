package com.ihomy.garden.dto;

import lombok.Data;

import java.util.List;

/**
 * 扦插入参(P4,玩法稿 §5.5):从一块已熟的母株上取枝,插到同场域的空位。
 * 母株与目标地都只认会话身份可操作的地块;目标地 1–3 块(「繁 · 移株」决定上限)。
 */
@Data
public class CutRequest {
    /** 母株地块(必须已种且成熟;变体短码原样复制给子株) */
    private Long motherPlotId;
    /** 插到哪几块空地(同场域;不带则只插一块 = 自动挑母株同场域第一个空位) */
    private List<Long> targetPlotIds;
    /** 成员寄语(可选) */
    private String message;
}
