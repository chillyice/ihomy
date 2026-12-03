package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 定向杂交与属性融合(content/hybrids.json,玩法稿 §5.5.2)。
 *
 * <p>只做「指定双亲 → 指定子代」的菜谱式杂交,不做随机合出随机新种。两条硬约束:
 * <ol>
 *   <li><b>亲本兼容</b>:同阶段可交、跨 1 阶段可交、五阶只与五阶可交(规则表在 rules);</li>
 *   <li><b>子代不得高于双亲最高阶段</b>:否则杂交会变成跳过解锁阶梯的捷径(§5.5.3 侧支而非上位替代)。</li>
 * </ol>
 *
 * <p>子代变体 = 从双亲各继承最多一个位点(必须是子代池里允许的取值),其余位点按子代自己的池
 * 正常 roll;白名单外的组合照旧能长、能卖、不进图鉴(§5.3.4)。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HybridDef(
        @JsonProperty("version") int version,
        @JsonProperty("note") String note,
        @JsonProperty("rules") Rules rules,
        @JsonProperty("recipes") List<Recipe> recipes) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Rules(
            @JsonProperty("sameStage") boolean sameStage,
            @JsonProperty("crossStage") int crossStage,
            @JsonProperty("stageFiveOnlyWithStageFive") boolean stageFiveOnlyWithStageFive,
            /** 子代阶段最多可比双亲最高阶段高几阶(0 = 不允许绕过阶梯) */
            @JsonProperty("maxChildStageOverParent") int maxChildStageOverParent,
            /** 每条配方消耗的每种亲本果实数 */
            @JsonProperty("parentFruit") int parentFruit,
            /** 默认园币成本(配方可覆盖) */
            @JsonProperty("coins") int coins,
            /** 每个亲本可贡献的位点数(基础 1) */
            @JsonProperty("inheritSlotsPerParent") int inheritSlotsPerParent,
            /** 杂交子代固定卖价系数(不吃季节与节气卖价事件) */
            @JsonProperty("hybridPriceBp") int hybridPriceBp) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Recipe(
            @JsonProperty("code") String code,
            @JsonProperty("parents") List<String> parents,
            @JsonProperty("child") String child,
            @JsonProperty("coins") Integer coins,
            @JsonProperty("note") String note) {
    }

    /** 配方成本(未单独写则用规则表的默认值) */
    public int coinsOf(Recipe recipe) {
        if (recipe == null) {
            return 0;
        }
        if (recipe.coins() != null) {
            return Math.max(0, recipe.coins());
        }
        return rules == null ? 0 : Math.max(0, rules.coins());
    }

    /**
     * 亲本阶段兼容(§5.5.2 的「一张规则清单」):同阶段、跨 1 阶段、五阶只与五阶。
     * 无规则时退化为「永远允许」,让内容坏了也不至于把端点堵死(启动校验会先报错)。
     */
    public boolean parentsCompatible(int stageA, int stageB) {
        if (rules == null) {
            return true;
        }
        if (rules.stageFiveOnlyWithStageFive() && (stageA == 5 || stageB == 5)) {
            return stageA == 5 && stageB == 5;
        }
        if (rules.sameStage() && stageA == stageB) {
            return true;
        }
        return Math.abs(stageA - stageB) <= Math.max(0, rules.crossStage());
    }
}
