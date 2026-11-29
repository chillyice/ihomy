package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活强化掷点序列(game_homestead_enhance_stat):一件实例一行。
 * 等级/磨损/欠账存在工具与装备自己的行里,这张表只存 {@code attempt_seq}:
 * 同一件的强化/洗练/重铸共用同一个序号,每次操作 +1(失败也 +1,否则重试等于免费重摇)。
 */
@Data
@TableName("game_homestead_enhance_stat")
public class HomesteadEnhanceStat {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 对象类型:GEAR(装备实例)/ TOOL(工具) */
    private String ownerType;
    /** 对象标识:装备是实例 id,工具是 tool_code */
    private String ownerId;
    /** 掷点序号(每次强化/洗练/重铸 +1,给定序号可复算) */
    private Long attemptSeq;
    private Long totalAttempts;
    private Long totalFails;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
