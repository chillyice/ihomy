package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 房子实体(family_house):物品定位五级粒度第2级。
 * 部分家庭不止一套房产,房子下再分楼层(房间.floor)与房间。
 */
@Data
@TableName("family_house")
public class House {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private String name;
    private String address;
    private String floorPlans;
    private Long planVersion;
    private Integer sortOrder;
    private Long createdBy;
    private LocalDateTime createdAt;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;

    /** 以下为展示用瞬时字段(不入库):共享给我家的房子带房主家庭信息 */
    @TableField(exist = false)
    private Boolean shared;
    @TableField(exist = false)
    private Long ownerFamilyId;
    @TableField(exist = false)
    private String ownerFamilyName;
}