package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 变体配置(content/variants.json,玩法稿 §5.3)。
 *
 * <p>变体不单独立档:三槽(花型 / 叶纹 / 花色)的值从**本作物的池**里取,稀有度决定卖价系数。
 * 池逐作物声明(§5.3.2),同一个取值在不同作物里稀有度相同——这样「重瓣」永远是少见,玩家能记住。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VariantDef(
        @JsonProperty("slots") List<Slot> slots,
        @JsonProperty("rarity") List<Rarity> rarity,
        @JsonProperty("guarantee_every") int guaranteeEvery,
        @JsonProperty("pools") Map<String, Map<String, List<String>>> pools) {

    /** 一个位点(FLOWER_FORM / FOLIAGE / COLOR) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Slot(
            @JsonProperty("code") String code,
            @JsonProperty("name") String name,
            @JsonProperty("values") List<Value> values) {
    }

    /** 位点取值(短码 / 中文 / 稀有度) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Value(
            @JsonProperty("code") String code,
            @JsonProperty("name") String name,
            @JsonProperty("rarity") String rarity) {
    }

    /** 稀有度档(权重 / 卖价系数 bp) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Rarity(
            @JsonProperty("code") String code,
            @JsonProperty("name") String name,
            @JsonProperty("weight") int weight,
            @JsonProperty("price_bp") int priceBp) {
    }

    /** 某作物某位点的取值码表(空表 = 该作物没有这个位点,如绿萝没有花型) */
    public List<String> pool(String cropCode, String slotCode) {
        if (pools == null) {
            return List.of();
        }
        Map<String, List<String>> p = pools.get(cropCode);
        if (p == null) {
            return List.of();
        }
        List<String> v = p.get(slotCode);
        return v == null ? List.of() : v;
    }

    public Slot slot(String slotCode) {
        if (slots != null) {
            for (Slot s : slots) {
                if (s.code().equals(slotCode)) {
                    return s;
                }
            }
        }
        return null;
    }

    public String slotName(String slotCode) {
        Slot s = slot(slotCode);
        return s == null ? slotCode : s.name();
    }

    public Value value(String slotCode, String valueCode) {
        Slot s = slot(slotCode);
        if (s != null && s.values() != null) {
            for (Value v : s.values()) {
                if (v.code().equals(valueCode)) {
                    return v;
                }
            }
        }
        return null;
    }

    public String valueName(String slotCode, String valueCode) {
        Value v = value(slotCode, valueCode);
        return v == null ? valueCode : v.name();
    }

    public String valueRarity(String slotCode, String valueCode) {
        Value v = value(slotCode, valueCode);
        return v == null ? null : v.rarity();
    }

    /** 稀有度顺序(由轻到重);配置顺序即是权重的累计顺序 */
    public List<String> rarityOrder() {
        return rarity == null ? List.of() : rarity.stream().map(Rarity::code).toList();
    }

    public Rarity rarityOf(String rarityCode) {
        if (rarity != null) {
            for (Rarity r : rarity) {
                if (r.code().equals(rarityCode)) {
                    return r;
                }
            }
        }
        return null;
    }

    public String rarityName(String rarityCode) {
        Rarity r = rarityOf(rarityCode);
        return r == null ? rarityCode : r.name();
    }

    public int priceBpOf(String rarityCode) {
        Rarity r = rarityOf(rarityCode);
        return r == null ? 100 : r.priceBp();
    }

    public int totalWeight() {
        if (rarity == null) {
            return 0;
        }
        int sum = 0;
        for (Rarity r : rarity) {
            sum += Math.max(0, r.weight());
        }
        return sum;
    }
}
