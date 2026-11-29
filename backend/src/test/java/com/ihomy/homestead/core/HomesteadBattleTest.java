package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 战斗判定(计划 §6.3):评分 = 等级×4 + 战力×3×(1+POWER 加成),抖动 [9000,11000] 均匀;
 * 胜给完整产出 + 稀有 + 修具石,负只给 30% 经验、不给战利品,但补给照扣。
 * 全部走真实内容表里的战斗动作,合成动作只用于验证「补给照扣」这一条。
 */
class HomesteadBattleTest {

    private static final long T0 = 1_700_000_000_000L;
    private static final HomesteadContent CONTENT = new HomesteadContent();

    /** 完整入参(带战力):战斗结算要看穿戴战力,普通构造器一律按 0 处理 */
    private HomesteadEngine.SettleInput in(ActionDef action, int level, int power,
                                          long elapsedMs, Map<String, Long> materials, long seed) {
        return new HomesteadEngine.SettleInput(
                action, level, 0, 0, 0, T0, T0 + elapsedMs, materials,
                HomesteadBonus.NONE, List.of(), HomesteadConst.OFFLINE_CAP_MS, seed, Map.of(), power);
    }

    @Test
    void battleScoreGrowsWithLevelPowerAndPowerBonus() {
        assertEquals(4, HomesteadEngine.battleScore(1, 0, 0));
        assertEquals(64, HomesteadEngine.battleScore(10, 8, 0));
        // 战力 10、POWER +50% → 15,等级 10 → 40 + 45
        assertEquals(85, HomesteadEngine.battleScore(10, 10, 5000));
        assertTrue(HomesteadEngine.battleScore(50, 100, 0) > HomesteadEngine.battleScore(50, 90, 0));
        assertTrue(HomesteadEngine.battleScore(50, 100, 0) > HomesteadEngine.battleScore(49, 100, 0));
        assertTrue(HomesteadEngine.battleScore(1, 10, 10000) > HomesteadEngine.battleScore(1, 10, 0));
        // 下限守住:等级与战力都取 0 时也给 4 分,不会出现 0 分被除
        assertEquals(4, HomesteadEngine.battleScore(0, 0, 0));
    }

    @Test
    void jitterAlwaysSitsInsideTheBand() {
        long[] draws = {0L, 1L, 1999L, 2000L, 2001L, 123_456L, Long.MAX_VALUE, Long.MIN_VALUE, -7L};
        for (long draw : draws) {
            long jitter = HomesteadEngine.battleJitter(draw);
            assertTrue(jitter >= HomesteadEngine.BATTLE_JITTER_MIN, "抖动低于下界:" + draw);
            assertTrue(jitter <= HomesteadEngine.BATTLE_JITTER_MIN + HomesteadEngine.BATTLE_JITTER_SPAN - 1,
                    "抖动超过上界:" + draw);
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
        // 等级 40 + 战力 200 → 评分 760,远高于 B1 的 4,必然全胜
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
        // 1 级无战力:评分 4 对 931,抖动怎么掷都赢不了;高阶战斗动作要扣箭矢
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
                new ActionDef.BattleDef(1_000_000, ActionDef.BATTLE_BOSS), null, 0);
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
