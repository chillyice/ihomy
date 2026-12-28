package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("family_item_operation")
public class ItemOperation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private Long actorFamilyId;
    private Long userId;
    private Long houseId;
    private String action;
    private String requestId;
    private String payloadHash;
    private String status;
    private String scopeIds;
    private Long resultId;
    private Long planVersion;
    private String undoData;
    private LocalDateTime undoUntil;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
