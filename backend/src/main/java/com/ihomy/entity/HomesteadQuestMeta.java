package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 小院慢生活任务元数据(game_homestead_quest_meta):一人一行。
 * block_slots 保存屏蔽槽选择(前 9 格技能码 + 第 10 格讨伐开关);blocks 为旧屏蔽牌计数,仅保留兼容。
 * visitor_date 等于今天即当日访客赠礼已领。
 */
@Data
@TableName("game_homestead_quest_meta")
public class HomesteadQuestMeta {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 旧屏蔽牌计数(保留兼容,筛选改存 block_slots) */
    private Integer blocks;
    /** 上次补充任务的生成轮次(满了也照常前移,间隙不补) */
    private Long lastSpawnEpoch;
    private String upgrades;
    /** 屏蔽槽选择(JSON: slots 技能码数组, combat 是否屏蔽讨伐) */
    private String blockSlots;
    /** 上次领取访客赠礼的日期(等于今天即已领) */
    private LocalDate visitorDate;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
