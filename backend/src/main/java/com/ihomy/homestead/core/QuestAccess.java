package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.HomesteadCrafting;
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
    private final HomesteadCrafting crafting;
    private final Set<String> reachable = new HashSet<>();
    private final List<ActionDef> unlocked;
    private final Map<String, Integer> winDamage = new HashMap<>();
    private final HomesteadContent content;
    private final HomesteadDuel.Loadout gear;
    private final ToIntFunction<ActionDef> powerBp;
    private final long maxHp;

    public QuestAccess(HomesteadContent content, Map<String,Integer> levels, Map<String,Integer> buildings,
                       HomesteadDuel.Loadout gear, ToIntFunction<ActionDef> powerBp) {
        this.content = content;
        this.levels = Map.copyOf(levels);
        this.crafting = content.crafting();
        this.gear = gear.atLevel(levels.values().stream().mapToInt(Integer::intValue).max().orElse(1));
        this.powerBp = powerBp;
        this.maxHp = HomesteadDuel.maxHp(this.gear);
        var catalog = content.production();
        unlocked = content.actions().stream()
                .filter(a -> catalog == null || catalog.availableForNewWork(a))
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
        return levels.getOrDefault(skill, 1);
    }

    public List<ActionDef> supplyRecipes(HomesteadContent content, int minLevel, String skill) {
        return unlocked.stream()
                .filter(a -> skill == null || skill.equals(a.skill()))
                .filter(a -> level(a.skill()) >= minLevel && HomesteadTier.of(a.level()) >= HomesteadTier.of(level(a.skill())) - 1)
                .filter(a -> !a.yields().isEmpty() && content.production().deliveryGroup(a.yields().getFirst().item()) != null)
                .filter(this::hasInputs)
                .toList();
    }

    private boolean hasInputs(ActionDef action) {
        return action.inputs().stream().allMatch(input -> reachable.contains(input.item())
                || crafting != null && reachable.contains(crafting.replacementIngredient(input).item()));
    }

    /** The same three seeds are used for every board slot, independent of the slot's reroll. */
    public int expectedDamage(ActionDef action) {
        return winDamage.computeIfAbsent(action.code(), code -> {
            int wins = 0;
            long total = 0;
            int bonus = powerBp.applyAsInt(action);
            var skills = content.enemyKit(code).stream().map(skill -> new HomesteadDuel.SkillSlot(skill, 1)).toList();
            var foes = List.of(new HomesteadDuel.Foe(action.battle(), false, skills, 10000, 10000, 10000,
                    HomesteadFormation.CENTER, code));
            for (int i = 0; i < 3; i++) {
                long seed = HomesteadEngine.roll(0xab31L, HomesteadEngine.actionHash(code), i);
                var result = HomesteadDuel.duel(foes, gear, bonus, seed, maxHp, maxHp, ignored -> 0L,
                        HomesteadDuel.BattlePlan.NONE, 0).outcome();
                if (result.won()) {
                    wins++;
                    total += result.damage();
                }
            }
            return wins >= 2 ? (int) Math.max(1, total / wins) : 0;
        });
    }

    /** 能出讨伐单的地图:当前配装至少打得过一只怪 */
    public List<HomesteadDungeon.Region> huntMaps(HomesteadContent content) {
        return HomesteadDungeon.all().stream()
                .filter(region -> !huntMonsters(content, region).isEmpty())
                .toList();
    }

    /** 地图里当前打得过的怪(三次模拟胜两场),首领与普通怪都算 */
    public List<ActionDef> huntMonsters(HomesteadContent content, HomesteadDungeon.Region region) {
        List<String> codes = new java.util.ArrayList<>(region.monsters());
        codes.add(region.boss());
        List<ActionDef> out = new java.util.ArrayList<>();
        for (String code : codes) {
            ActionDef monster = content.monster(code);
            if (monster != null && expectedDamage(monster) > 0) {
                out.add(monster);
            }
        }
        return out;
    }

    public List<ActionDef> options(HomesteadContent content, SkillDef skill, String type) {
        int band = HomesteadTier.of(level(skill.code()));
        return unlocked.stream().filter(a -> a.skill().equals(skill.code()))
                .filter(a -> a.level() <= level(skill.code()))
                .filter(a -> HomesteadTier.of(a.level()) >= band - 1)
                .filter(this::hasInputs)
                .filter(a -> {
                    if (!QuestDef.TYPE_DELIVER.equals(type)) return true;
                    var item = QuestBoard.deliverableOf(content, a);
                    return item != null && content.tierOfItem(item.code()) <= band
                            && (band >= 3 || SkillDef.KIND_GATHER.equals(skill.kind()));
                }).toList();
    }
}
