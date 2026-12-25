package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 日程「记一笔」记录(family_schedule_record):个人私有,只按 user_id 归属与查询。
 * item_key/item_name 是记录时对预设事件的快照;撤回/删除为物理删除,表无逻辑删列。
 */
@Data
@TableName("family_schedule_record")
public class ScheduleRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 归属用户ID(个人私有唯一判据) */
    private Long userId;
    /** 所属家庭ID(仅备份归档与还原按家庭归类) */
    private Long familyId;
    /** 预设事件稳定 key(记录时快照) */
    private String itemKey;
    /** 预设事件名称(记录时快照,之后改名/删除预设不影响历史) */
    private String itemName;
    /** 记录时间(服务端时间) */
    private LocalDateTime recordedAt;
    /** 客户端幂等键(可空;唯一约束 (user_id, client_key) 允许多个 NULL) */
    private String clientKey;
    private LocalDateTime createdAt;
}
