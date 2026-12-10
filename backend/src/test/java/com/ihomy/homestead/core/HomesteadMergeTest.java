package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.RarityDef;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 合并纯规则(计划 §3.4.1):属性并集同名取高、生活效果按 (kind,target) 取高、
 * 品质取高、强化 floor(最高 × 70%)。全程确定性,不掷点。
 */
class HomesteadMergeTest {

    private static Map<String, Integer> stats(Object... pairs) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return out;
    }

    private static List<RarityDef> rarities() {
        return List.of(
                new RarityDef("COMMON", "普通", "Common", 10_000, 0, 0, 0),
                new RarityDef("FINE", "精良", "Fine", 11_000, 1, 100, 200),
                new RarityDef("RARE", "稀有", "Rare", 12_000, 2, 200, 400),
                new RarityDef("EPIC", "史诗", "Epic", 13_000, 3, 300, 600),
                new RarityDef("LEGENDARY", "传说", "Legendary", 15_000, 4, 400, 800));
    }

    @Test
    void statsTakeTheUnionKeepingTheHigherValue() {
        Map<String, Integer> merged = HomesteadMerge.stats(
                stats("ATK", 10, "CRIT", 5, "SPEED", 7),
                stats("ATK", 8, "HASTE", 4, "SPEED", 9));
        assertEquals(stats("ATK", 10, "CRIT", 5, "SPEED", 9, "HASTE", 4), merged,
                "同名取高、各自独有都保留,不相加");
        assertEquals(28, merged.values().stream().mapToInt(Integer::intValue).sum(),
                "不相加也不乘系数:10+5+9+4");
    }

    @Test
    void statsTolerateEmptySides() {
        Map<String, Integer> only = stats("ATK", 3);
        assertEquals(only, HomesteadMerge.stats(only, null));
        assertEquals(only, HomesteadMerge.stats(null, only));
        assertEquals(Map.of(), HomesteadMerge.stats(null, null));
    }

    @Test
    void effectsMergeByKindAndTargetKeepingTheHigherStep() {
        List<EquipmentDef.EffectDef> merged = HomesteadMerge.effects(
                List.of(new EquipmentDef.EffectDef("SPEED", "CRAFT", 300, 0),
                        new EquipmentDef.EffectDef("XP", "CRAFT", 200, 0)),
                List.of(new EquipmentDef.EffectDef("SPEED", "CRAFT", 500, 0),
                        new EquipmentDef.EffectDef("COIN", "ALL", 150, 0)));
        assertEquals(3, merged.size(), "同 kind+target 合并,其余各自保留");
        Map<String, EquipmentDef.EffectDef> byKey = new LinkedHashMap<>();
        merged.forEach(effect -> byKey.put(effect.kind() + ":" + effect.target(), effect));
        assertEquals(500, byKey.get("SPEED:CRAFT").bp().intValue(), "同名取高");
        assertEquals(200, byKey.get("XP:CRAFT").bp().intValue());
        assertEquals(150, byKey.get("COIN:ALL").bp().intValue());
    }

    @Test
    void higherQualityFollowsTheRarityOrder() {
        List<RarityDef> order = rarities();
        assertEquals("RARE", HomesteadMerge.higherQuality("COMMON", "RARE", order));
        assertEquals("RARE", HomesteadMerge.higherQuality("RARE", "COMMON", order));
        assertEquals("EPIC", HomesteadMerge.higherQuality("EPIC", "EPIC", order));
        assertEquals("FINE", HomesteadMerge.higherQuality(null, "FINE", order), "空品质按最低档处理");
        assertEquals("COMMON", HomesteadMerge.higherQuality(null, null, order));
        assertNull(HomesteadMerge.higherQuality(null, null, List.of()));
    }

    @Test
    void enhanceKeepsSeventyPercentOfTheHigherInput() {
        assertEquals(14, HomesteadMerge.enhance(20, 10), "20 的 70% = 14,向下取整");
        assertEquals(14, HomesteadMerge.enhance(10, 20));
        assertEquals(7, HomesteadMerge.enhance(10, 0));
        assertEquals(0, HomesteadMerge.enhance(1, 0), "1 的 70% 向下取整为 0");
        assertEquals(0, HomesteadMerge.enhance(0, 0));
        assertEquals(0, HomesteadMerge.enhance(-3, 0), "脏数据按 0 处理");
        assertEquals(HomesteadMerge.INHERIT_BP, 7_000, "与传承同一 70% 系数");
    }
}
