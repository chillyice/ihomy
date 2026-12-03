package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 性状层条目(content/traits.json,第七批)。
 *
 * <p><b>性状不是条目</b>:它不占图鉴「种」层、不进商店、不由播种 roll 池产出——只能靠杂交
 * (或扦插继承)得到,落在地块的变体短码上(前缀 {@code T-})。这样「同一物种只是颜色 / 花纹 /
 * 皮色 / 株型 / 大小不同」的那些表现,不会各占一个作物条目,只作为该物种的一种长相存在。
 *
 * <p>字段与品种层的差别:
 * <ul>
 *   <li><b>没有</b> season_mult / off_season_mult——性状不改成长节奏,只改长相与卖价;</li>
 *   <li>{@code price_bp} = 果实售价相对父种基价的百分比(与变体系数同一处相乘,不并进成长链);</li>
 *   <li>{@code variant_values} 是父种变体池的子集,只用来描述「长什么样」,不得新增形态。</li>
 * </ul>
 * <p>{@code outlet} 沿用 §5.2.2 的准入条件:答不出「它和父种差在哪」的性状不该存在。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TraitDef(
        @JsonProperty("code") String code,
        @JsonProperty("name") String name,
        @JsonProperty("parent") String parent,
        /** 单果卖价(绝对值,仅作回执与校验参考;结算走 price_bp) */
        @JsonProperty("fruit_price") Integer fruitPrice,
        /** 种子包价(绝对值,性状不出售种子,仅作校验参考) */
        @JsonProperty("seed_price") Integer seedPrice,
        /** 卖价系数 = 该性状单果价 / 父种单果价 × 100(整数,100–300) */
        @JsonProperty("price_bp") Integer priceBp,
        /** 外观:位点 → 该性状显现的取值(必须是父种池子集) */
        @JsonProperty("variant_values") Map<String, List<String>> variantValues,
        @JsonProperty("outlet") String outlet) {

    /** 变体短码前缀:与变体 roll 出来的三位码区分开,永不会撞 */
    public static final String CODE_PREFIX = "T-";

    public String variantCode() {
        return CODE_PREFIX + code;
    }
}
