package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活装备实例(game_homestead_gear):同一蓝本可有多件,一行一个实例。
 * 蓝本(效果/配方/战力)在 content/homestead/equipment.json;quality 决定效果倍率与词缀条数,
 * affixes 是掷出来的绝对值(SPEED:ALL:120,XP:FARM:80)，强化由 enhance.json 给出，
 * locked 防误分解;wear / worn_level 记磨损与欠账(与工具同一套口径)。
 */
@Data
@TableName("game_homestead_gear")
public class HomesteadGear {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String gearCode;
    /** 品质编码(COMMON/FINE/RARE/EPIC/LEGENDARY;打造装固定 COMMON) */
    private String quality;
    /** 词缀紧凑串(打造装为空串) */
    private String affixes;
    private Integer enhance;
    /** 旧强化曲线的保值锚点，新装备为 0。 */
    private Integer legacyEnhance;
    /** 磨损计数(0–decay_actions;到阈值掉 1 级强化) */
    private Integer wear;
    /** 磨损欠账(0=无欠账;>0=掉级前的原始等级,修复补到它为止) */
    private Integer wornLevel;
    /** 1 = 锁定(不能分解 / 重铸) */
    private Integer locked;
    /** 词缀重铸累计次数(确定性掷点序号,每次重铸 +1 保证结果必变) */
    private Integer rerollSeq;
    /** 洗练分配(atk:def:hp:powerBp;空串=没洗过,按部位权重推导) */
    private String refine;
    /** 已镶宝石(GEM_&lt;家族&gt;_T&lt;阶&gt; 逗号分隔,空位留空;槽数与单槽上限按蓝本档位推导) */
    private String gems;
    /** 制造时确定的用料和属性，独立于掉落词缀。 */
    private String craftSpec;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
