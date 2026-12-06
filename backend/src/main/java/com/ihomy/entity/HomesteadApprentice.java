package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活学徒(game_homestead_apprentice):一门技能最多雇一名,
 * 离线按该技能最低阶动作 40% 产量结算(封顶 12 小时),待领取产出存在 pending JSON。
 */
@Data
@TableName("game_homestead_apprentice")
public class HomesteadApprentice {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 技能编码(只有带挂机动作的技能可雇) */
    private String skillCode;
    /** 雇佣时的技能等级(展示用,产出固定按该技能最低阶动作) */
    private Integer level;
    private LocalDateTime hiredAt;
    /** 上次结算时刻(离线补算锚点,最多攒 12 小时) */
    private LocalDateTime lastSettleAt;
    /** 待领取产出(JSON:物品编码 → 数量) */
    private String pending;
}
