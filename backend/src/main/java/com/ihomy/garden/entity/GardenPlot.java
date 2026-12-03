package com.ihomy.garden.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 花园地块(games.garden_plot):owner_uid 空=全家共享、非空=个人房间(仅本人可写,FR-01/FR-03);
 * 生长阶段与成熟度不落库,由 planted_at + 照料历史实时推导(架构分册 §16.3)。
 */
@Data
@TableName("games.garden_plot")
public class GardenPlot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    /** 归属:''=全家共享;非空=该成员的 player_uid */
    private String ownerUid;
    private String venue;
    private Integer slotNo;
    private String soilType;
    private Integer prepared;
    private String cropCode;
    private String variant;
    /** 上一茬科属(播种时改写为本茬科属):下一次播种拿它比对本茬,判重茬 */
    private String prevFamily;
    /** 同科连茬次数(0/1/2/3+);换科清零(玩法稿 §6.1) */
    private Integer familyStreak;
    /** 相邻修正基数 bp(80..115),播种时结算冻结 */
    private Integer neighborBp;
    /** 植株来源:SEED 播种 / CUTTING 扦插 / HYBRID 定向杂交(玩法稿 §5.5);收获价与展示按它分叉 */
    private String origin;
    /** 播种期冻结的来源成长系数 bp(扦插 60 = ×0.6;普通/杂交 100) */
    private Integer growthBp;
    private String facility;
    private LocalDateTime plantedAt;
    private LocalDateTime lastWateredAt;
    private LocalDateTime lastSunAt;
    private LocalDateTime lastMistAt;
    private LocalDateTime lastFertilizedAt;
    private Integer careBoostMinutes;
    /** 虫害压制到期时刻(修枝 / 驱虫剂写;now < 该值 = 不判虫害,玩法稿 §8.2) */
    private LocalDateTime pestClearedAt;
    /** 最近一次修枝日期(每地块每天一次) */
    private LocalDate lastPruneDate;
    private Integer waterCount;
    private Integer sunCount;
    private Integer mistCount;
    private Integer fertilizeCount;
    private Integer harvestCount;
    private String createdBy;
    private LocalDateTime createdAt;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;
}
