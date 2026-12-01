package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 小院慢生活任务元数据(game_homestead_quest_meta):一人一行。
 * blocks 是买来还没用的屏蔽牌张数(上限 3);visitor_date 等于今天即当日访客赠礼已领。
 */
@Data
@TableName("game_homestead_quest_meta")
public class HomesteadQuestMeta {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 持有的屏蔽牌数(上限 3,买来未用时留在这里) */
    private Integer blocks;
    /** 上次补充任务的生成轮次(满了也照常前移,间隙不补) */
    private Long lastSpawnEpoch;
    private String upgrades;
    /** 上次领取访客赠礼的日期(等于今天即已领) */
    private LocalDate visitorDate;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
