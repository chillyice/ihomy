package com.ihomy.garden.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 地块视图(全景 / 动作响应通用):生长全部为实时推导值,不落库。
 * 别人的个人地块照常下发(mine=false,只读可见,玩法稿 §3.3)。
 */
@Data
public class PlotVO {
    private Long id;
    private String venue;
    private Integer slotNo;
    /** ''=全家共享;非空=成员 player_uid */
    private String ownerUid;
    private boolean mine;
    private String ownerName;
    private String soilType;
    private boolean prepared;
    private String cropCode;
    private String cropName;
    /** 形态(影子 / 渲染用,content 配置) */
    private String form;
    /** 阶段 0–5:SEED/SPROUT/SEEDLING/BUD/FLOWER/FRUIT */
    private Integer stage;
    private String stageName;
    /** 成长进度(基点 0–10000;10000 = 可收) */
    private Integer growthRatioBp;
    private boolean harvestable;
    private boolean thirsty;
    private Long minutesToHarvest;
    private Long minutesToNextStage;
    /** 各照料冷却剩余秒数(0 = 已就绪;前端据此倒计时,FR-07) */
    private Long waterCooldownSec;
    private Long sunCooldownSec;
    private Long fertilizeCooldownSec;
    private Integer careBoostMinutes;
    /** 天气事件(FROST/DROUGHT/AUTO_WATER,null=无);读时推导,只作用于室外(§8) */
    private String weatherEvent;
    /** 气温胁迫码(COLD_STRESS/HEAT_STRESS,null=无);室外按作物耐温区间判,与 weatherEvent 各说各的(§8.1) */
    private String tempStress;
    /** 气温胁迫乘子基点(100 = 无胁迫;无胁迫时不下发,避免前端多判一个值) */
    private Integer tempStressBp;
    /** 设施码(SHADE/GREENHOUSE/TRELLIS/COMPOST;null = 没装)(玩法稿 §14.4) */
    private String facility;
    private String facilityName;
    /** 设施成长乘子基点(只有保温棚冬季会 ≠ 100;无加成时不下发) */
    private Integer facilityBp;
    /** 设施产量乘子基点(蜂箱 120 = ×1.2;无加成时不下发;授粉是增益不是门槛,玩法稿 §13.1) */
    private Integer facilityYieldBp;
    /** 作物状态异常徽章(§8.2;空 = 没病。同株可多项,成长链只取最重一项) */
    private java.util.List<AnomalyStateVO> states;
    /** 状态异常成长乘子基点(灼叶 60 / 沤根 50 / 虫害 80 / 锦化 115;100 时不下发) */
    private Integer stateBp;
    /** 状态异常产量乘子基点(徒长 70 / 灼叶 80 / 沤根 80 / 虫害 80 / 锦化 120;100 时不下发) */
    private Integer stateYieldBp;
    /** 虫害压制到期时刻(修枝 / 驱虫剂写;null = 没压过) */
    private LocalDateTime pestClearedAt;
    /** 本茬科(code / 中文名):重茬判定的口径来源(玩法稿 §6.1) */
    private String family;
    private String familyName;
    /** 同科连茬次数(0 = 没重茬;1/2/3+ 对应 ×0.85/×0.70/×0.55) */
    private Integer familyStreak;
    /** 重茬成长乘子基点(100 = 无衰减;100 时不下发) */
    private Integer continuousBp;
    /** 相邻修正基点(播种时冻结;100 时不下发) */
    private Integer neighborBp;
    /** 图鉴成长加成(种 / 变体 / 套装三层合计;100 时不下发) */
    private Integer codexBp;
    /** 短效食谱成长增益(该地块适用的 GROWTH_BP 产品;100 时不下发) */
    private Integer buffBp;
    /** 变体短码(如 DBL-GED-PNK;播种时定型,旧茬 / 空地 null) */
    private String variant;
    private String variantName;
    /** 植株来源:SEED / CUTTING / HYBRID(空地 null;P4 繁殖,玩法稿 §5.5) */
    private String origin;
    /** 来源成长系数基点(扦插 60;100 = 正常,不下发) */
    private Integer growthBp;
    /** 变体档位(COMMON/UNCOMMON/RARE)与中文名 */
    private String variantRarity;
    private String variantRarityName;
    /** 变体卖价系数基点(100/130/180;100 时不下发) */
    private Integer variantBp;
    /** 三位点明细(前端叠花层 / 换叶纹 / 上色) */
    private java.util.List<VariantPartVO> variantParts;
    private LocalDateTime plantedAt;
    private LocalDateTime lastWateredAt;
    private LocalDateTime lastSunAt;
    private LocalDateTime lastFertilizedAt;
}
