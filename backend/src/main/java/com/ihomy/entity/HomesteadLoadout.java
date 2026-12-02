package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活换装预设(game_homestead_loadout):一人最多 50 套,slot_index 1/2 建号即有,3 起铜板解锁。
 * payload 是穿戴快照(HEAD:HELMET,RING_A:RING_IRON),空串即空预设;新预设存蓝本编码,
 * 应用时挑同蓝本强化最高的一件,旧预设里的实例 id 仍然认。
 * bind_skill 非空 = 开始该技能的工作(或进对应副本)时自动换上;一门技能只能归一套预设。
 */
@Data
@TableName("game_homestead_loadout")
public class HomesteadLoadout {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** 预设序号(1–50) */
    private Integer slotIndex;
    private String name;
    /** 穿戴快照(槽位:蓝本编码或实例 id,逗号分隔;空串 = 空预设) */
    private String payload;
    /** 绑定的技能编码(空 = 不自动换装) */
    private String bindSkill;
    /** 技能栏快照(流派 → slots/triggers;NULL/空 = 老配装,应用时不改技能栏) */
    private String combatSkills;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
