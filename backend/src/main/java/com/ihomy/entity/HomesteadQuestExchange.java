package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活凭证兑换所周限购(game_homestead_quest_exchange):一人一条目一行。
 * week_key 与当前 ISO 周不同即视为新的一周,used 归零重计。
 */
@Data
@TableName("game_homestead_quest_exchange")
public class HomesteadQuestExchange {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String exchangeCode;
    /** ISO 周键(如 2026-W48) */
    private String weekKey;
    /** 本周已兑换次数 */
    private Integer used;
    private LocalDateTime updatedAt;
}
