package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("family_touch_tag")
public class TouchTag {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private Long createdBy;
    private String code;
    private String title;
    private String note;
    private int theme;
    private String glyph;
    private int coverIndex;
    private String payload;
    private boolean enabled;
    private long revision;
    private long opens;
    private String recent;
    @TableField(exist = false)
    private int targetCount;
    @TableLogic
    private int deleted;
}
