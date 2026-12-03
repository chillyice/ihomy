package com.ihomy.garden.dto;

import lombok.Data;

/**
 * 地块写动作(播种 / 备盆 / 照料 / 收获)统一响应:动作后的地块视图 + 钱包/仓库状态。
 */
@Data
public class PlotActionVO {
    private PlotVO plot;
    private Long walletCoins;
    private Integer inventoryUsed;
    private Integer inventoryCap;

    // ---- 照料 ----
    /** 本次照料入账园币(每地块每日首次 +2,其余 0;与 coinsSpent 分开记,不藏净额) */
    private Integer coinsEarned;
    /** 本次实际写入的照料加成分钟(已含天气 × 季节 × 工具 × 食谱增益;晒太阳不吃工具) */
    private Integer careBoostApplied;

    // ---- 播种 ----
    /** PACK=消耗了种子包 / COINS=直接扣园币买种(§11) */
    private String seedUsed;
    private Integer coinsSpent;

    // ---- 收获 ----
    private String itemCode;
    private Integer yieldQty;
    private Integer coinsGranted;
    /** 单果实付价(园币;已含错季/节气事件/变体三个系数,按分位四舍五入后仅供展示) */
    private Integer unitPrice;
    /** 节气卖价事件系数基点(立秋/霜降 110、秋分 120;100 时不下发) */
    private Integer priceBp;
    /** 本茬变体卖价系数基点(100/130/180;100 时不下发)——入账以 coinsGranted 为准 */
    private Integer variantBp;
    /** 植株来源:SEED / CUTTING / HYBRID(杂交单果价固定 ×1.2,不吃季节与节气卖价事件,§5.5) */
    private String origin;
    /** 杂交固定卖价系数基点(120;非杂交不下发) */
    private Integer hybridBp;
    /** 产量系数基点 = 剪刀 × 产量类食谱增益(100 时不下发)——入账以 yieldQty 为准 */
    private Integer yieldBp;
    /** 本家庭首次收获该作物(图鉴新行,FR-18) */
    private boolean firstCodex;

    // ---- 断线重试 ----
    /** true = 该 Idempotency-Key 已生效过,本次为重放回执(返回当前状态、不重复结算,契约 §0);正常成功不带此键 */
    private Boolean alreadyDone;

    // ---- P4 繁殖(扦插 / 定向杂交) ----
    /** 扦插消耗的果实数(每份 2 枚,§5.5) */
    private Integer fruitUsed;
    /** 杂交配方码(如 HYB_MINT_BASIL;非杂交不带) */
    private String recipeCode;
    /** 杂交双亲地块 id(顺序即配方的 A/B;非杂交不带) */
    private java.util.List<Long> parentPlotIds;
    /** 从双亲继承到子代变体的位点(如 ["FLOWER_FORM"];非杂交不带) */
    private java.util.List<String> inheritedSlots;
    /** 杂交子代定型的性状码(如 SUCC_PEACH;地块变体短码 = T-<性状码>;没配出新性状时不带) */
    private String traitCode;
    /** 性状中文名(如「桃蛋」;与 traitCode 同进同出) */
    private String traitName;

    // ---- P5 状态异常解法(修枝 / 驱虫剂,§8.2) ----
    /** 虫害压制小时数(修枝 = 24 + 6×(剪刀等级−1);驱虫剂 = 24) */
    private Integer pestClearHours;
    /** 虫害压制到期时刻(此前不再判虫害) */
    private java.time.LocalDateTime pestClearUntil;
    /** 本次消耗的驱虫剂数量(修枝不带) */
    private Integer itemUsed;
    /** 修枝用的剪刀等级(1–5;驱虫剂不带) */
    private Integer toolLevel;
}
