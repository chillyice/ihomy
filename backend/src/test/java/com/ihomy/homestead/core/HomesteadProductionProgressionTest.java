package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 单工作位，用本档砍出的三种木料做护木楔包，直到两门技能都达到下一档。 */
class HomesteadProductionProgressionTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final long WINDOW = 8 * 3_600_000L;
    private static final int BATCH = 128;
    record Milestone(int tier, long elapsedMs, long gather, long craft, int woodLevel, int craftLevel, long stock) {}

    @Test
    void newAndReturningWorkersCanCraftAtTheirTargetTierWithoutFreeMaterials() {
        var newYard = run(1, 4);
        var oldYard = run(7, 9);
        assertEquals(List.of(1, 2, 3, 4), newYard.stream().map(Milestone::tier).toList());
        assertEquals(List.of(7, 8, 9), oldYard.stream().map(Milestone::tier).toList());
        long day = 24 * 3_600_000L;
        // 裸装连续工作，拾柴和木作共用一格。移除等级基础效率后：1→37 约 4.68 天，75→100 约 103.48 天。
        assertTrue(newYard.getLast().elapsedMs() >= 4 * day && newYard.getLast().elapsedMs() < 5 * day);
        assertTrue(oldYard.getLast().elapsedMs() >= 100 * day && oldYard.getLast().elapsedMs() <= 110 * day);
        for (var stage : List.of(newYard.getLast(), oldYard.getLast())) {
            // 等级效率按每次执行额外份额结算并放大产出,末档至少留下一次配方的基础产出(2 件)
            assertTrue(stage.stock() >= 2L, "末档应至少留下一份配方产出: " + stage.stock());
            assertTrue(stage.elapsedMs() > 0 && stage.gather() > 0 && stage.craft() > 0);
            assertTrue(HomesteadTier.of(stage.woodLevel()) >= stage.tier());
            assertTrue(HomesteadTier.of(stage.craftLevel()) >= stage.tier());
        }
    }

    static List<Milestone> run(int startTier, int targetTier) {
        var yard = new HomesteadProductionProgressionTest();
        int level = HomesteadTier.LEVELS.get(startTier - 1);
        for (String skill : List.of("WOOD", "CRAFT")) yard.levels.put(skill, level);
        var stages = new ArrayList<Milestone>();
        for (int tier = startTier; tier <= targetTier; tier++) {
            var recipe = CONTENT.action("P2_WOOD_T" + tier + "_CARE");
            var primary = CONTENT.action("G2_WOOD_T" + tier + "_MAIN");
            var sources = new HashMap<String, ActionDef>();
            for (String suffix : List.of("MAIN", "A", "B")) {
                var action = CONTENT.action("G2_WOOD_T" + tier + "_" + suffix);
                sources.put(action.yields().getFirst().item(), action);
            }
            int next = tier < targetTier ? HomesteadTier.LEVELS.get(tier) : 0;
            do {
                int runs = next == 0 ? 1 : yard.runsForLevel(recipe, next);
                for (var input : recipe.inputs()) {
                    long missing = runs * input.qty() - yard.stock.getOrDefault(input.item(), 0L);
                    var source = sources.get(input.item());
                    if (missing > 0) yard.work(source, Math.toIntExact(Math.ceilDiv(missing, source.yields().getFirst().qty())));
                }
                if (runs > 0) yard.work(recipe, runs);
                if (next != 0 && yard.levels.get("CRAFT") >= next && yard.levels.get("WOOD") < next) {
                    yard.work(primary, yard.runsForLevel(primary, next));
                }
            } while (next != 0 && (yard.levels.get("CRAFT") < next || yard.levels.get("WOOD") < next));
            stages.add(new Milestone(tier, yard.elapsedMs, yard.gatherRuns, yard.craftRuns, yard.levels.get("WOOD"),
                    yard.levels.get("CRAFT"), yard.stock.get(recipe.yields().getFirst().item())));
        }
        return stages;
    }

    private final Map<String, Integer> levels = new HashMap<>();
    private final Map<String, Long> xp = new HashMap<>();
    private final Map<String, Long> stock = new HashMap<>();
    private Map<String, Long> rareSince = Map.of();
    private long elapsedMs;
    private long craftRuns;
    private long gatherRuns;
    private String previousAction = "";
    private long seq;

    private int runsForLevel(ActionDef action, int target) {
        long remaining = -xp.getOrDefault(action.skill(), 0L);
        for (int level = levels.get(action.skill()); level < target; level++) remaining += CONTENT.xpForNextLevel(level);
        return (int) Math.clamp(Math.ceilDiv(remaining, action.xp()), 0L, (long) BATCH);
    }

    private void work(ActionDef action, int runs) {
        assertTrue(runs > 0 && runs <= BATCH);
        assertTrue(levels.get(action.skill()) >= action.level());
        long now = 1_700_000_000_000L + elapsedMs;
        var input = new HomesteadEngine.SettleInput(action, levels.get(action.skill()), xp.getOrDefault(action.skill(), 0L),
                action.code().equals(previousAction) ? seq : 0L, 0, now, now + WINDOW, stock,
                HomesteadBonus.NONE, List.of(), WINDOW, 7L, rareSince, null);
        var result = HomesteadEngine.settle(input, CONTENT, null, null, runs);
        if (action.inputs().isEmpty()) {
            assertEquals(runs, result.completions(), action.code());
        } else {
            // 耗材动作的等级效率额外份额同样多耗材料,材料不够时只结算能承担的份额,由外层循环续补料
            assertTrue(result.completions() > 0 && result.completions() <= runs, action.code());
        }
        result.consumed().forEach((item, qty) -> assertTrue(stock.merge(item, -qty, Long::sum) >= 0));
        result.gained().forEach((item, qty) -> stock.merge(item, qty, Long::sum));
        xp.put(action.skill(), result.xpAfter());
        levels.put(action.skill(), result.levelAfter());
        rareSince = result.rareSinceAfter();
        seq = result.actionSeqAfter();
        previousAction = action.code();
        elapsedMs += result.elapsedMs() - result.leftoverMs();
        if ("WOOD".equals(action.skill())) gatherRuns += result.completions();
        else craftRuns += result.completions();
    }
}
