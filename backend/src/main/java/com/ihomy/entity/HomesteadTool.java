package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活工具档(game_homestead_tool):一人一工具一行,0 阶 = 徒手。
 * 每阶 +8% 动作速度(引擎常量 TOOL_STEP_BP),升阶花费在 content/homestead/tools.json。
 * 强化(enhance)与磨损(wear / worn_level)与装备共用 enhance.json 的同一张曲线表。
 */
@Data
@TableName("game_homestead_tool")
public class HomesteadTool {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String toolCode;
    private Integer tier;
    /** 强化等级(与 enhance.json 长度对齐，升阶不清零) */
    private Integer enhance;
    /** 磨损计数(0–decay_actions;到阈值掉 1 级强化) */
    private Integer wear;
    /** 磨损欠账(0=无欠账;>0=掉级前的原始等级,修复补到它为止) */
    private Integer wornLevel;
    /** 1 = 已加冕(满阶后一次性,+2% 速度、磨损阈值 ×2) */
    private Integer crowned;
    /** 最近一次配置的制作工艺。 */
    private String craftSpec;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
