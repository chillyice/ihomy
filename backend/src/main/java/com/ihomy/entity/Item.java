package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 物品实体(family_item):物品定位四级粒度第4级(位置为文本)。
 * aliases 存逗号分隔别名,3期 AI 拆解名称+别名后按此匹配。
 */
@Data
@TableName("family_item")
public class Item {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private Long furnitureId;
    private Long roomId;
    private String name;
    private String aliases;
    private String position;
    private String imageUrl;
    private String type;
    /** 可见范围(PRIVATE/CIRCLE/FAMILY/PUBLIC):CIRCLE 靠 content_audience 落到具体家庭 */
    private String visibility;
    private java.math.BigDecimal quantity;
    private String unit;
    private String note;
    private LocalDateTime storedAt;
    private Integer shelfLife;
    private String shelfLifeUnit;
    private java.math.BigDecimal relX;
    private java.math.BigDecimal relY;
    private Long locationVersion;
    private String markSource;
    private Long createdBy;
    private LocalDateTime createdAt;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;
}
