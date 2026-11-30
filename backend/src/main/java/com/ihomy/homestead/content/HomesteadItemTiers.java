package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadTier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 素材阶位和换物池从产出动作派生。没有动作来源的物品没有可用的换物阶位。 */
final class HomesteadItemTiers {
    private final Map<String, Integer> tiers = new HashMap<>();
    private final Map<String, List<String>> pools = new HashMap<>();

    HomesteadItemTiers(List<SkillDef> skills, List<ItemDef> items, List<ActionDef> actions) {
        Set<String> rawSkills = new HashSet<>();
        for (SkillDef skill : skills) {
            if (SkillDef.KIND_GATHER.equals(skill.kind()) || SkillDef.KIND_COMBAT.equals(skill.kind())) {
                rawSkills.add(skill.code());
            }
        }
        Set<String> raw = new HashSet<>();
        Set<String> produced = new HashSet<>();
        for (ActionDef action : actions) {
            int tier = HomesteadTier.of(action.level());
            for (ActionDef.ItemAmount output : action.yields()) {
                produced.add(output.item());
                tiers.merge(output.item(), tier, Math::min);
                if (!action.consumesMaterials() && rawSkills.contains(action.skill())) {
                    raw.add(output.item());
                }
            }
            for (ActionDef.RareDrop drop : action.rares()) {
                tiers.merge(drop.item(), tier, Math::min);
            }
        }
        Map<Pool, List<String>> grouped = new HashMap<>();
        for (ItemDef item : items) {
            if (!produced.contains(item.code()) || item.rareDrop() || item.sellPrice() <= 0) {
                continue;
            }
            String group = switch (item.category()) {
                case ItemDef.CAT_FOOD, ItemDef.CAT_DRINK -> "FOOD";
                case ItemDef.CAT_MATERIAL, ItemDef.CAT_PRODUCT -> raw.contains(item.code()) ? "RAW" : "PROCESSED";
                default -> null;
            };
            if (group != null) {
                grouped.computeIfAbsent(new Pool(tier(item.code()), group), key -> new ArrayList<>()).add(item.code());
            }
        }
        for (List<String> pool : grouped.values()) {
            for (String item : pool) {
                pools.put(item, pool.stream().filter(candidate -> !candidate.equals(item)).toList());
            }
        }
    }

    int tier(String item) {
        return tiers.getOrDefault(item, 0);
    }

    List<String> swapPool(String item) {
        return pools.getOrDefault(item, List.of());
    }

    private record Pool(int tier, String group) {
    }
}
