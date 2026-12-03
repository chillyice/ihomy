package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 地块设施定义(玩法稿 §14.4 四件一次性设施 + §13.1 功能动物设施化两件)。
 * 每地块最多装一件、买后常驻;价格与解锁阶段由内容表给,效果码在服务层解释:
 * - DROUGHT_IMMUNE:该地块不判干旱事件
 * - FROST_IMMUNE:该地块不判霜冻事件(不冻结)
 * - SHADE_RELIEF:解除遮荫惩罚(P2 遮荫机制落地后生效)
 * - FERTILIZE_COST_BP:施肥成本按基点折算(60 = −40%)
 * - POLLINATION_BP:该地块收获量按基点放大(蜂箱 120 = ×1.2;授粉是增益不是门槛)
 * - PEST_IMMUNE:该地块不判虫害(甲虫屋)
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
        @JsonProperty("fertilize_cost_bp") Integer fertilizeCostBp,
        /** 蜂箱:该地块收获量基点(120 = ×1.2),0/缺省 = 不加成 */
        @JsonProperty("yield_bp") Integer yieldBp) {

    public int winterGrowthBpOr100() {
        return winterGrowthBp == null || winterGrowthBp <= 0 ? 100 : winterGrowthBp;
    }

    public int fertilizeCostBpOr100() {
        return fertilizeCostBp == null || fertilizeCostBp <= 0 ? 100 : fertilizeCostBp;
    }

    public int yieldBpOr100() {
        return yieldBp == null || yieldBp <= 0 ? 100 : yieldBp;
    }
}
