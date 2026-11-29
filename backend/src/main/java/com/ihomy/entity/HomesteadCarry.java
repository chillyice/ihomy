package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活随身格(game_homestead_carry):一格一种,数量为划拨结果(背包扣数、卸下回背包)。
 * bag 只有 FOOD / DRINK 两种,分别对应食盒与水囊;容量由穿戴中的行囊品质决定。
 */
@Data
@TableName("game_homestead_carry")
public class HomesteadCarry {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 袋子:FOOD 食盒 / DRINK 水囊 */
    private String bag;
    /** 格位(1 起,顺序即自动续用取货顺序) */
    private Integer slot;
    private String itemCode;
    private Long qty;
    private LocalDateTime updatedAt;
}
