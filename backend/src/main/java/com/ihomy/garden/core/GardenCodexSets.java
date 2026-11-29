package com.ihomy.garden.core;

import com.ihomy.garden.content.CropDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 图鉴「套装」的划定纯函数(玩法稿 §4.3):按阶段分组——阶段 1–10 各一套,阶段 11 及以后并成一套回填套。
 *
 * <p>为什么按阶段而不是按用途(食/赏/材):阶段套跟着推阶节奏走,平均 8–10 种一套,收得动;
 * 类别套(食 43 种)一套要收 43 种,首版体验太远。内容轮若要补类别套,只加新的划法、不动这里的阶段套。
 *
 * <p>「集齐」的判据由调用方给(当前 = 该作物 harvest_cnt ≥ 1),这里只负责分组,
 * 三处(图鉴面板 / 成就判定 / 加成计算)共用同一套分组,避免各写一份走偏。
 */
public final class GardenCodexSets {

    /** 回填套的键(阶段 11+) */
    public static final String BACKFILL = "BACKFILL";
    /** 阶段套的最后阶段(与 GardenConst.FINAL_STAGE 同值;年终 10 阶之后都算回填) */
    public static final int LAST_STAGE_SET = 10;

    private GardenCodexSets() {
    }

    /** 阶段键(1..10 / BACKFILL)→ 该套的作物列表;空套不出现 */
    public static Map<String, List<CropDef>> stageSets(List<CropDef> crops) {
        Map<String, List<CropDef>> out = new LinkedHashMap<>();
        for (int stage = 1; stage <= LAST_STAGE_SET; stage++) {
            out.put(String.valueOf(stage), new ArrayList<>());
        }
        List<CropDef> backfill = new ArrayList<>();
        for (CropDef crop : crops) {
            if (crop.unlockStage() > LAST_STAGE_SET) {
                backfill.add(crop);
            } else if (crop.unlockStage() >= 1) {
                out.get(String.valueOf(crop.unlockStage())).add(crop);
            }
        }
        if (!backfill.isEmpty()) {
            out.put(BACKFILL, backfill);
        }
        out.entrySet().removeIf(e -> e.getValue().isEmpty());
        return out;
    }

    /** 集齐的套(某套里每种作物都满足 hasCollected) */
    public static List<String> completed(Map<String, List<CropDef>> sets, java.util.function.Predicate<String> hasCollected) {
        List<String> done = new ArrayList<>();
        for (Map.Entry<String, List<CropDef>> e : sets.entrySet()) {
            boolean all = !e.getValue().isEmpty();
            for (CropDef crop : e.getValue()) {
                if (!hasCollected.test(crop.code())) {
                    all = false;
                    break;
                }
            }
            if (all) {
                done.add(e.getKey());
            }
        }
        return done;
    }
}
