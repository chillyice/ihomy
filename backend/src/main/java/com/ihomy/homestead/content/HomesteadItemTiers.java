package com.ihomy.homestead.content;

import com.ihomy.homestead.HomesteadConst;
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
    /** 换物池分组:构造期由产出动作派生,宝石装载后再补进去重建一次 */
    private final Map<Pool, List<String>> grouped = new HashMap<>();

    /** 奇境专属掉落可查阶位，但不能通过普通换物池获得。 */
    void registerWilds(List<ActionDef> enemies) {
        for (ActionDef enemy : enemies) {
            for (var drop : enemy.yields()) tiers.put(drop.item(), HomesteadTier.of(enemy.level()));
        }
    }

    HomesteadItemTiers(List<SkillDef> skills, List<ItemDef> items, List<ActionDef> actions,
                       List<ActionDef> monsters) {
        List<ActionDef> all = new ArrayList<>(actions);
        if (monsters != null) {
            all.addAll(monsters);
        }
        validateRecipeAccess(all);
        Set<String> rawSkills = new HashSet<>();
        for (SkillDef skill : skills) {
            if (SkillDef.KIND_GATHER.equals(skill.kind()) || SkillDef.KIND_COMBAT.equals(skill.kind())) {
                rawSkills.add(skill.code());
            }
        }
        Set<String> raw = new HashSet<>();
        Set<String> produced = new HashSet<>();
        for (ActionDef action : all) {
            int tier = HomesteadTier.of(action.level());
            // 怪物不绑技能(skill == null):不耗材的怪物与采集动作一样直接产原料
            boolean rawSource = action.skill() == null || rawSkills.contains(action.skill());
            for (ActionDef.ItemAmount output : action.yields()) {
                produced.add(output.item());
                tiers.merge(output.item(), tier, Math::min);
                if (!action.consumesMaterials() && rawSource) {
                    raw.add(output.item());
                }
            }
            for (ActionDef.RareDrop drop : action.rares()) {
                tiers.merge(drop.item(), tier, Math::min);
            }
        }
        for (var discipline : RiverDiscipline.values()) tiers.put(discipline.material(), discipline.tier);
        for (ItemDef item : items) {
            if (item.serviceSkill() != null) tiers.put(item.code(), item.serviceTier());
            // 技能精华没有产出动作(副产物通道):按固定中档入池,与 T4 加工料同池互换
            if (item.code().startsWith(HomesteadConst.ESSENCE_PREFIX)) {
                if (ItemDef.CAT_MATERIAL.equals(item.category()) && item.sellPrice() > 0) {
                    tiers.put(item.code(), HomesteadConst.ESSENCE_POOL_TIER);
                    grouped.computeIfAbsent(new Pool(HomesteadConst.ESSENCE_POOL_TIER, "PROCESSED"),
                            key -> new ArrayList<>()).add(item.code());
                }
                continue;
            }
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
        rebuildPools();
    }

    /**
     * 宝石没有产出动作:档位取 gems.json,换物池按阶并入同档 PROCESSED 组
     * (宝石可以换掉,也能被换到;不同阶不互通)。
     */
    void registerGems(List<GemDef> gems) {
        if (gems == null || gems.isEmpty()) {
            return;
        }
        for (GemDef gem : gems) {
            int tier = Math.clamp(gem.tier(), 1, HomesteadTier.LEVELS.size());
            tiers.put(gem.code(), tier);
            grouped.computeIfAbsent(new Pool(tier, "PROCESSED"), key -> new ArrayList<>()).add(gem.code());
        }
        rebuildPools();
    }

    private void rebuildPools() {
        pools.clear();
        for (List<String> pool : grouped.values()) {
            for (String item : pool) {
                pools.put(item, pool.stream().filter(candidate -> !candidate.equals(item)).toList());
            }
        }
    }

    /** Close over all available recipes before checking the next tier. Alternative sources
     * can unlock a chain, while a cycle without an obtainable starting material cannot. */
    static void validateRecipeAccess(List<ActionDef> actions) {
        Set<String> reachable = new HashSet<>();
        for (int tier = 1; tier <= HomesteadTier.LEVELS.size(); tier++) {
            int currentTier = tier;
            List<ActionDef> unlocked = actions.stream()
                    .filter(action -> HomesteadTier.of(action.level()) <= currentTier).toList();
            int previous;
            do {
                previous = reachable.size();
                for (ActionDef action : unlocked) {
                    if (action.inputs().stream().allMatch(m -> reachable.contains(m.item()))) {
                        action.yields().forEach(m -> reachable.add(m.item()));
                        action.rares().forEach(m -> reachable.add(m.item()));
                    }
                }
            } while (previous != reachable.size());
            for (ActionDef action : unlocked) {
                // A player may recycle an already-owned rare at salvage level one.
                if ("SALVAGE".equals(action.skill()) && action.code().startsWith("RECYCLE_")) continue;
                for (ActionDef.ItemAmount input : action.inputs()) {
                    if (!reachable.contains(input.item())) {
                        throw new IllegalStateException("工作 " + action.code() + " 在 T" + tier + " 无法取得 " + input.item());
                    }
                }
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
