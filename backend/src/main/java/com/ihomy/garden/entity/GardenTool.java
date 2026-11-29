package com.ihomy.garden.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 家庭工具(games.garden_tool):三件工具 1–5 级,家庭共用一份。
 * 等级 0 = 出厂,<b>不建行</b>——只在第一次强化时插入,1 级起才有行(表注释 '1~5')。
 */
@Data
@TableName("games.garden_tool")
public class GardenTool {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private String toolCode;
    private Integer level;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
