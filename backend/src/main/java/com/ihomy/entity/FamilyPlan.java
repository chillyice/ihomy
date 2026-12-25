package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 家庭计划实体(family_plan):中长期目标,进度由子任务完成度决定。
 * 有目标日时可选阳历/农历录入,农历字段只在 calendar=lunar 时有值;target_date 始终存换算后的公历日期。
 */
@Data
@TableName("family_plan")
public class FamilyPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private String title;
    private String description;
    private LocalDate targetDate;
    /** 历法 solar/lunar(无目标日时固定 solar) */
    private String calendar;
    /** 农历月(1-12);从农历切回阳历要能写回 NULL,故 updateStrategy=ALWAYS */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer lunarMonth;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer lunarDay;
    /** 农历是否闰月:0 否 / 1 是 */
    private Integer isLeap;
    private String status;
    private Long createdBy;
    private LocalDateTime createdAt;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;
}