package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 宝石蓝本(content/homestead/gems.json)。
 * <p>
 * 宝石是物品(items.json 同 code 的 MATERIAL),不是装备实例:4 阶 × 5 族,
 * 工作族(XP/WEALTH/SPEED)给生活加成,战斗族(ATK/DEF)给战斗属性,效果都不吃强化倍率。
 * 一阶配方吃本门精华(精华的主消耗口),二到四阶吃 3 件同族低阶宝石 + 常规素材 + 铜板,
 * 合成走 GEAR 服务(按件读条、逐件结算),产物进背包。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GemDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("tier") int tier,
        @JsonProperty("family") String family,
        @JsonProperty("effects") List<EffectDef> effects,
        @JsonProperty("craft") Craft craft) {

    public static final String FAMILY_XP = "XP";
    public static final String FAMILY_WEALTH = "WEALTH";
    public static final String FAMILY_SPEED = "SPEED";
    public static final String FAMILY_ATK = "ATK";
    public static final String FAMILY_DEF = "DEF";

    /** 一族一条效果:kind 是 {@link EffectKind} 或 {@link CombatStat} 的 id,target 只对工作族有意义 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EffectDef(
            @JsonProperty("kind") String kind,
            @JsonProperty("target") String target,
            @JsonProperty("bp") int bp) {
    }

    /** 配方:铜板 + 低阶同族宝石(一阶为空)+ 常规素材 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Craft(
            @JsonProperty("coins") long coins,
            @JsonProperty("gems") List<GemAmount> gems,
            @JsonProperty("materials") List<ActionDef.ItemAmount> materials) {

        public Craft {
            gems = gems == null ? List.of() : List.copyOf(gems);
            materials = materials == null ? List.of() : List.copyOf(materials);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GemAmount(
            @JsonProperty("code") String code,
            @JsonProperty("qty") int qty) {
    }

    public GemDef {
        effects = effects == null ? List.of() : List.copyOf(effects);
    }

    /** 战斗族:效果进装备属性(ATK/DEF),工作族进生活加成 */
    public boolean combat() {
        return FAMILY_ATK.equals(family) || FAMILY_DEF.equals(family);
    }

    /** 一族一条效果 */
    public EffectDef effect() {
        return effects.isEmpty() ? null : effects.getFirst();
    }
}
