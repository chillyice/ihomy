package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小院慢生活学徒流水线元数据(game_homestead_apprentice_meta):一人一行,
 * pipeline_level 控制可保存流水线数量(基础 1 条,每升一级 +1 条),
 * pipelines 存 JSON 数组 [{id,name,steps:[{skill,action,config}]}]。
 */
@Data
@TableName("game_homestead_apprentice_meta")
public class HomesteadApprenticeMeta {
    @TableId
    private Long userId;
    private Integer pipelineLevel;
    private String pipelines;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
