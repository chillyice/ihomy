package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活的掷点序列。装备和工具按件记录，换物和议价按玩家及技能累计件数。
 * 等级和磨损存各自表，每次有效结算都推进序号，失败也推进。
 */
@Data
@TableName("game_homestead_enhance_stat")
public class HomesteadEnhanceStat {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 装备 GEAR、工具 TOOL 或高阶服务 SERVICE */
    private String ownerType;
    /** 装备实例编号、工具编码或服务技能编码 */
    private String ownerId;
    /** 掷点序号(每次强化/洗练/重铸 +1,给定序号可复算) */
    private Long attemptSeq;
    private Long totalAttempts;
    private Long totalFails;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
