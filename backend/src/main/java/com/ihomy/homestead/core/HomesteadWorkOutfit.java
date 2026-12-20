package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.core.HomesteadBonus.WornGear;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** 按手艺或战力选装。用整套的实际效果评分，保留没有提升的格子，双手工具另按穿戴规则比较。 */
public final class HomesteadWorkOutfit {
    private HomesteadWorkOutfit() {}

    public static int value(HomesteadBonus.Bonus bonus, String focus) {
        return switch (focus) {
            case "SPEED" -> bonus.speedBp();
            case "XP" -> bonus.xpBp();
            case "RARE" -> bonus.rareBp();
            case "YIELD" -> bonus.yieldBp();
            default -> 0;
        };
    }

    /** 先按部位分组，候选词条只解析一次。每次替换都重算套装档位，平分不换。 */
    public static Map<String, Long> improvements(HomesteadContent content, String skill, ActionDef action,
                                                String focus, Set<String> crowns, Map<String, Long> current,
                                                Map<Long, WornGear> pieces, Set<Long> eligible) {
        Map<String, List<Long>> families = new HashMap<>();
        pieces.forEach((id, gear) -> {
            if (eligible.contains(id)) {
                families.computeIfAbsent(content.gear(gear.code()).slot(), key -> new ArrayList<>()).add(id);
            }
        });
        ToIntFunction<Map<String, Long>> score = outfit -> {
            var worn = outfit.values().stream().map(pieces::get).filter(java.util.Objects::nonNull).toList();
            if ("POWER".equals(focus)) return HomesteadBonus.powerOf(content, worn, crowns);
            var bonus = action == null
                    ? HomesteadBonus.resolveForSkill(content, skill, 0, 0, worn, Map.of(), crowns)
                    : HomesteadBonus.resolve(content, action, 0, worn, Map.of(), crowns);
            return value(bonus, focus);
        };
        var selected = new LinkedHashMap<>(current);
        int scoreNow = score.applyAsInt(selected);
        // 再看一遍先前的部位，处理后选中套装或腾出戒指造成的变化。
        for (int pass = 0; pass < 2; pass++) {
            int before = scoreNow;
            for (String slot : HomesteadConst.GEAR_SLOTS) {
                if (HomesteadHands.MAIN.equals(slot) || HomesteadHands.OFF.equals(slot)) continue;
                String family = HomesteadConst.SLOT_FAMILY.getOrDefault(slot, slot);
                Long best = selected.get(slot);
                for (Long candidate : families.getOrDefault(family, List.of())) {
                    if (selected.containsValue(candidate)) continue;
                    selected.put(slot, candidate);
                    int next = score.applyAsInt(selected);
                    if (next > scoreNow) {
                        best = candidate;
                        scoreNow = next;
                    }
                    if (best == null) selected.remove(slot);
                    else selected.put(slot, best);
                }
            }
            if (scoreNow == before) break;
        }
        selected.entrySet().removeIf(entry -> entry.getValue().equals(current.get(entry.getKey())));
        return selected;
    }
}
