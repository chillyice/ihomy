package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 场地施工加速口径(content/homestead/buildings.json 的 acceleration)。
 * 工人合计最多缩短原施工时长的 1/workerTotalDivisor，按 maxWorkers 均摊；
 * 素材与工人食钱消耗都按原始采集/制作工时除以 valueDivisor 折算成施工时间。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConstructionAccelerationDef(
        @JsonProperty("maxWorkers") int maxWorkers,
        @JsonProperty("workerTotalDivisor") int workerTotalDivisor,
        @JsonProperty("valueDivisor") int valueDivisor) {

    public ConstructionAccelerationDef {
        if (maxWorkers < 1 || workerTotalDivisor < 1 || valueDivisor < 1) {
            throw new IllegalArgumentException("场地施工加速配置有误");
        }
    }
}
