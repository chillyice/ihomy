package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 地块设施定义(玩法稿 §14.4 四件一次性设施:遮阳棚 / 保温棚 / 支架 / 堆肥箱)。
 * 每地块最多装一件、买后常驻;价格与解锁阶段由内容表给,效果码在服务层解释:
 * - DROUGHT_IMMUNE:该地块不判干旱事件
 * - FROST_IMMUNE:该地块不判霜冻事件(不冻结)
 * - SHADE_RELIEF:解除遮荫惩罚(P2 遮荫机制落地后生效)
 * - FERTILIZE_COST_BP:施肥成本按基点折算(60 = −40%)
 */
public record FacilityDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("price") int price,
        @JsonProperty("unlock_stage") int unlockStage,
        @JsonProperty("effect") String effect,
        @JsonProperty("effect_text") String effectText,
        /** 保温棚:冬季成长基点(125 = ×1.25),0/缺省 = 无加成 */
        @JsonProperty("winter_growth_bp") Integer winterGrowthBp,
        /** 堆肥箱:施肥成本基点(60 = −40%),0/缺省 = 原价 */
        @JsonProperty("fertilize_cost_bp") Integer fertilizeCostBp) {

    public int winterGrowthBpOr100() {
        return winterGrowthBp == null || winterGrowthBp <= 0 ? 100 : winterGrowthBp;
    }

    public int fertilizeCostBpOr100() {
        return fertilizeCostBp == null || fertilizeCostBp <= 0 ? 100 : fertilizeCostBp;
    }
}
