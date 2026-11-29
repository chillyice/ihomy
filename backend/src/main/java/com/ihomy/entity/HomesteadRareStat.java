package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活稀有保底计数(game_homestead_rare_stat):一人一稀有物一行。
 * since = 距上次命中的完成次数,结算时随引擎回写;命中归零,到 2 倍期望次数必出(硬保底)。
 * 只记「这条稀有掉过/在数」的键,没有行等价于 0,不清行也不会算错。
 */
@Data
@TableName("game_homestead_rare_stat")
public class HomesteadRareStat {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String itemCode;
    /** 距上次命中的完成次数(硬保底计数) */
    private Long since;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
