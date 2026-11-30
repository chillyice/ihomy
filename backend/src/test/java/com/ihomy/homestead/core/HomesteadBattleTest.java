package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.EquipmentDef.Attrs;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deterministic work encounters, equipment matchups and settlement rewards. */
class HomesteadBattleTest {

    private static final long T0 = 1_700_000_000_000L;
    private static final HomesteadContent CONTENT = new HomesteadContent();

    /** 完整入参(带战力):战斗结算要看穿戴战力,普通构造器一律按 0 处理 */
    private HomesteadEngine.SettleInput in(ActionDef action, int level, int power,
                                          long elapsedMs, Map<String, Long> materials, long seed) {
        return new HomesteadEngine.SettleInput(
                action, level, 0, 0, 0, T0, T0 + elapsedMs, materials,
                HomesteadBonus.NONE, List.of(), HomesteadConst.OFFLINE_CAP_MS, seed, Map.of(),
                new HomesteadDuel.Loadout(null, new Attrs(power, 0, 0)));
    }

    @Test
    void changingWeaponsChangesTheResultAtEqualStats() {
        var bear = CONTENT.action("HUNT_BEAR").battle();
        var weak = new HomesteadDuel.Loadout(AttackType.THRUST, Attrs.ZERO);
        var resisted = new HomesteadDuel.Loadout(AttackType.SLASH, Attrs.ZERO);
        int winsWeak = 0, winsResisted = 0;
        for (int seed = 0; seed < 500; seed++) {
            boolean win = HomesteadDuel.wins(bear, 45, weak, 0, seed);
            assertEquals(win, HomesteadDuel.wins(bear, 45, weak, 0, seed));
            if (win) winsWeak++;
            if (HomesteadDuel.wins(bear, 45, resisted, 0, seed)) winsResisted++;
        }
        assertTrue(winsWeak > winsResisted + 200, winsWeak + "/" + winsResisted);
    }

    @Test
    void allMonstersHaveComparableMatchupsAndAllStylesCanBeCrafted() {
        var battles = CONTENT.actions().stream().filter(action -> action.battle() != null).toList();
        assertEquals(60, battles.size());
        assertEquals(45, battles.stream().map(a -> a.battle().name()).distinct().count());
        for (var type : AttackType.values()) {
            assertTrue(battles.stream().anyMatch(a -> HomesteadDuel.matchup(a.battle(), type).resistBp() < 0));
            assertTrue(battles.stream().anyMatch(a -> HomesteadDuel.matchup(a.battle(), type).resistBp() > 5000));
            for (int level : List.of(1, 37, 75, 100)) {
                assertTrue(CONTENT.equipment().stream().anyMatch(g -> g.attackType() == type
                        && g.craftable() && g.requireLevel() == level));
            }
        }
    }

    @Test
    void repairStonesFollowTheTierTable() {
        // 普通:35% 掉 1 枚
        assertEquals(1, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 0));
        assertEquals(1, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 3499));
        assertEquals(0, HomesteadEngine.repairStones(ActionDef.BATTLE_NORMAL, 3500));
        // 精英:50% 掉 2 枚
        assertEquals(2, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 0));
        assertEquals(2, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 4999));
        assertEquals(0, HomesteadEngine.repairStones(ActionDef.BATTLE_ELITE, 5000));
        // 首领:必掉 3 枚
        assertEquals(3, HomesteadEngine.repairStones(ActionDef.BATTLE_BOSS, 0));
        assertEquals(3, HomesteadEngine.repairStones(ActionDef.BATTLE_BOSS, 9999));
    }

    @Test
    void winYieldsLootAndCountsBattle() {
        ActionDef rabbit = CONTENT.action("HUNT_RABBIT");
        // 高等级对入门敌人，检验胜场产出。
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in(rabbit, 40, 200, 30_000, Map.of(), 11L), CONTENT);
        assertTrue(r.completions() > 0);
        assertEquals(r.completions(), r.battles(), "每次完成都算一场");
        assertEquals(r.completions(), r.wins(), "稳赢时每场都胜");
        assertEquals(r.completions(), r.gained().getOrDefault("RABBIT_FUR", 0L), "胜场按产出表给战利品");
        assertEquals(rabbit.xp() * r.completions(), r.xpGained(), "胜场给完整经验");
    }

    @Test
    void lossGivesThirtyPercentXpAndNoLoot() {
        ActionDef rite = CONTENT.action("HUNT_RITE");
        // 徒手挑战高阶目标仍然消耗箭矢。
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in(rite, 1, 0, rite.baseMs(), Map.of("ARROW", 10L), 13L), CONTENT);
        assertEquals(1, r.completions());
        assertEquals(1, r.battles());
        assertEquals(0, r.wins());
        assertEquals(1L, r.consumed().getOrDefault("ARROW", 0L), "高阶战斗动作扣弹药");
        assertTrue(r.gained().isEmpty(), "输了不给战利品与修具石");
        assertEquals(rite.xp() * HomesteadConst.BATTLE_LOSS_XP_BP / HomesteadConst.BP_BASE, r.xpGained());
        assertFalse(r.xpGained() <= 0, "输了也给保底经验");
    }

    @Test
    void lossStillConsumesSupplies() {
        // 合成的战斗动作:耗 1 根柴,对手战力高到必输
        ActionDef doomed = new ActionDef("TEST_DOOMED", "HUNT", "必败试炼", "Doomed Trial", 1, 3, 10,
                List.of(new ActionDef.ItemAmount("PINE_TWIG", 1)),
                List.of(new ActionDef.ItemAmount("RABBIT_FUR", 1)),
                null, List.of(), null,
                CONTENT.action("HUNT_RITE").battle(), null, 0);
        HomesteadEngine.SettleResult r = HomesteadEngine.settle(
                in(doomed, 1, 0, 9_000, Map.of("PINE_TWIG", 10L), 17L), CONTENT);
        assertEquals(3, r.completions(), "3 秒一次,9 秒做三次");
        assertEquals(3, r.battles());
        assertEquals(0, r.wins());
        assertEquals(3L, r.consumed().getOrDefault("PINE_TWIG", 0L), "输了补给照扣");
        assertTrue(r.gained().isEmpty());
        assertEquals(3L * 10L * HomesteadConst.BATTLE_LOSS_XP_BP / HomesteadConst.BP_BASE, r.xpGained());
    }
}
