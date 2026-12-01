package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.QuestDef;
import com.ihomy.homestead.content.SkillDef;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** One player's renewable inputs and viable opponents, shared by all slots in a board snapshot. */
public final class QuestAccess {
    private final Map<String,Integer> levels;
    private final Set<String> combatSkills;
    private final Set<String> reachable = new HashSet<>();
    private final List<ActionDef> unlocked;
    private final Map<String, Integer> winDamage = new HashMap<>();
    private final HomesteadDuel.Loadout gear;
    private final ToIntFunction<ActionDef> powerBp;
    private final long maxHp;

    public QuestAccess(HomesteadContent content, Map<String,Integer> levels, Map<String,Integer> buildings,
                       HomesteadDuel.Loadout gear, ToIntFunction<ActionDef> powerBp) {
        this.levels = Map.copyOf(levels);
        this.gear = gear.atLevel(levels.values().stream().mapToInt(Integer::intValue).max().orElse(1));
        this.combatSkills = content.skills().stream().filter(s -> SkillDef.KIND_COMBAT.equals(s.kind()))
                .map(SkillDef::code).collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.powerBp = powerBp;
        this.maxHp = HomesteadDuel.maxHp(this.gear);
        unlocked = content.actions().stream()
                .filter(a -> a.level() <= this.levels.getOrDefault(a.skill(), 1))
                .filter(a -> !a.needsBuilding() || buildings.getOrDefault(a.requireBuilding(), 0) >= a.requireBuildingLevel())
                .toList();
        int count;
        do {
            count = reachable.size();
            for (ActionDef action : unlocked) {
                if (!hasInputs(action) || action.battle() != null && expectedDamage(action) == 0) continue;
                action.yields().forEach(y -> reachable.add(y.item()));
            }
        } while (reachable.size() != count);
    }

    public int level(String skill) {
        int level = levels.getOrDefault(skill, 1);
        return combatSkills.contains(skill) ? Math.min(level, Math.max(1, gear.professions().combatLevel())) : level;
    }

    private boolean hasInputs(ActionDef action) {
        return action.inputs().stream().allMatch(input -> reachable.contains(input.item()));
    }

    /** The same three seeds are used for every board slot, independent of the slot's reroll. */
    public int expectedDamage(ActionDef action) {
        return winDamage.computeIfAbsent(action.code(), code -> {
            int wins = 0;
            long total = 0;
            int bonus = powerBp.applyAsInt(action);
            for (int i = 0; i < 3; i++) {
                long seed = HomesteadEngine.roll(0xab31L, HomesteadEngine.actionHash(code), i);
                var result = HomesteadDuel.fight(action.battle(), level(action.skill()), gear, bonus, seed,
                        maxHp, maxHp, false, ignored -> 0L);
                if (result.won()) {
                    wins++;
                    total += result.damage();
                }
            }
            return wins >= 2 ? (int) Math.max(1, total / wins) : 0;
        });
    }

    public List<ActionDef> options(HomesteadContent content, SkillDef skill, String type) {
        int band = HomesteadTier.of(level(skill.code()));
        return unlocked.stream().filter(a -> a.skill().equals(skill.code()))
                .filter(a -> a.level() <= level(skill.code()))
                .filter(a -> HomesteadTier.of(a.level()) >= band - 1)
                .filter(this::hasInputs)
                .filter(a -> !QuestDef.TYPE_HUNT.equals(type) || a.battle() != null
                        && HomesteadDungeon.all().stream().anyMatch(r -> r.skill().equals(skill.code())
                                && levels.getOrDefault(skill.code(), 1) >= r.level() && r.contains(a.code()))
                        && expectedDamage(a) > 0)
                .filter(a -> {
                    if (!QuestDef.TYPE_DELIVER.equals(type)) return true;
                    var item = QuestBoard.deliverableOf(content, a);
                    return item != null && content.tierOfItem(item.code()) <= band
                            && (band >= 3 || SkillDef.KIND_GATHER.equals(skill.kind()));
                }).toList();
    }
}
