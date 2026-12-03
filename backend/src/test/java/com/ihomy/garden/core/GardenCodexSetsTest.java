package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图鉴套装纯函数单测(玩法稿 §4.3)。
 *
 * <p>套装口径 = 按阶段:阶段 1–10 各一套、11+ 并成回填套,空套不出现;判据由调用方给
 * (当前 = 该作物收过一次)。三处共用同一分组(图鉴面板 / 成就判定 / 加成计算),所以这里守的是分组本身。
 */
class GardenCodexSetsTest {

    private static CropDef crop(String code, int stage) {
        return new CropDef(code, code, "FOOD", "POT", stage, 24, 1, 1, 10, 10,
                List.of("SPRING"), 1.0, 0.5, List.of("POT"), List.of("POT"), "NORMAL",
                null, null, false, null, null, null, "ASTERACEAE");
    }

    private static final List<CropDef> CROPS = List.of(
            crop("A", 1), crop("B", 1), crop("C", 2),
            crop("D", 11), crop("E", 12));

    @Test
    void 按阶段分组_空套不出现_11阶以上归回填() {
        Map<String, List<CropDef>> sets = GardenCodexSets.stageSets(CROPS);
        assertEquals(Set.of("1", "2", GardenCodexSets.BACKFILL), sets.keySet(),
                "只出现有作物的套:1 / 2 / 回填");
        assertEquals(2, sets.get("1").size());
        assertEquals(1, sets.get("2").size());
        assertEquals(List.of("D", "E"), sets.get(GardenCodexSets.BACKFILL).stream().map(CropDef::code).toList());
    }

    @Test
    void 集齐判据由调用方给() {
        Map<String, List<CropDef>> sets = GardenCodexSets.stageSets(CROPS);
        // 只收过 A 和 C:1 套差 B,2 套齐(单作物套),回填套差 D/E
        List<String> done = GardenCodexSets.completed(sets, code -> Set.of("A", "C").contains(code));
        assertEquals(List.of("2"), done);
        // 全收 → 三套齐
        assertEquals(3, GardenCodexSets.completed(sets, code -> true).size());
        // 除了 B 都收过:1 套差 B 不算齐,2 套与回填套齐——一套里缺一样就不算,不许按数量凑
        assertEquals(List.of("2", GardenCodexSets.BACKFILL),
                GardenCodexSets.completed(sets, code -> !"B".equals(code)));
    }

    @Test
    void 空输入不产生套() {
        assertTrue(GardenCodexSets.stageSets(List.of()).isEmpty());
        assertTrue(GardenCodexSets.completed(Map.of(), code -> true).isEmpty());
    }
}
