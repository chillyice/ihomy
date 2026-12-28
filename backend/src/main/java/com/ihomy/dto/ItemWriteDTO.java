package com.ihomy.dto;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.Map;

/** 兼容单项旧写。支持版本保护的客户端同时传请求 ID 和读取时的版本。 */
@Data
public class ItemWriteDTO {
    @Size(max = 36)
    private String requestId;
    @PositiveOrZero
    private Long expectedPlanVersion;
    // 一次移动最多 200 条记录，各自可能涉及不同的来源和目的房屋。
    @Size(max = 400)
    private Map<@jakarta.validation.constraints.Positive Long, @jakarta.validation.constraints.NotNull @PositiveOrZero Long> expectedPlanVersions;
    @Size(max = 128)
    private String previewId;
}
