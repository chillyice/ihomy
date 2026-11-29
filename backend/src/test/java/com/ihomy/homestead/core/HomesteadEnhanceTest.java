package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EnhanceDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 强化掷点与磨损(计划 §9.3–§9.6):成功率曲线与修正封顶、掷点可复算、失败三态、
 * 磨损掉级与欠账;并用马尔可夫期望复算计划 9.3 表(裸冲 +10 ≈ 3177 手 / 带护符 ≈ 262 手)。
 */
class HomesteadEnhanceTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final EnhanceDef DEF = CONTENT.enhance();

    /** 计划 9.3 表:0→+N 的累计期望手数(裸冲 / 带护符) */
    private static final double[] PLAN_BARE = {1, 2.3, 4.3, 8.0, 15.9, 34.4, 84, 237, 793, 3177};
    private static final double[] PLAN_CHARM = {1, 2.3, 4.0, 6.4, 10.0, 15.7, 26, 47, 100, 262};

    @Test
    void firstLevelIsCertainWhileOthersCapAtNinety() {
        // 0→+1 表里 100%,不被 90% 封顶压下来;+2 起封顶
        assertEquals(10_000, HomesteadEnhance.successBp(DEF, 0, 1, 0));
        assertEquals(10_000, HomesteadEnhance.successBp(DEF, 0, 9, 10));
        // +2 行 88%,阶位每级 +1%、本门场地每级 +0.5%,加成后一律 90% 封顶
        assertEquals(8_800, HomesteadEnhance.successBp(DEF, 1, 1, 0));
        assertEquals(9_000, HomesteadEnhance.successBp(DEF, 1, 6, 0));
        assertEquals(9_000, HomesteadEnhance.successBp(DEF, 1, 9, 10));
        // +5 行 57%:阶位 +5% 或场地 +5% 各到 62%
        assertEquals(6_200, HomesteadEnhance.successBp(DEF, 4, 6, 0));
        assertEquals(6_200, HomesteadEnhance.successBp(DEF, 4, 1, 10));
        // 末行 +10 25% + 满修正 = 38%
        assertEquals(3_800, HomesteadEnhance.successBp(DEF, 9, 9, 10));
        // 缺表/越界返回 0(调用方按不可强化处理)
        assertEquals(0, HomesteadEnhance.successBp(null, 0, 1, 0));
        assertEquals(0, HomesteadEnhance.successBp(DEF, 10, 1, 0));
    }

    @Test
    void drawIsReproducibleAndSpreadBySeq() {
        int a = HomesteadEnhance.draw(42L, "GEAR", "7", 3);
        assertEquals(a, HomesteadEnhance.draw(42L, "GEAR", "7", 3));
        assertTrue(a >= 0 && a < 10_000);
        assertNotEqualsSafe(a, HomesteadEnhance.draw(42L, "GEAR", "7", 4));
        assertNotEqualsSafe(a, HomesteadEnhance.draw(42L, "TOOL", "7", 3));
        assertNotEqualsSafe(a, HomesteadEnhance.draw(43L, "GEAR", "7", 3));
    }

    @Test
    void empiricalSuccessRateTracksCurve() {
        for (int level : new int[]{1, 9}) {
            int rate = HomesteadEnhance.successBp(DEF, level, 1, 0);
            int hits = 0;
            int rounds = 100_000;
            for (int i = 1; i <= rounds; i++) {
                if (HomesteadEnhance.succeeds(i, "GEAR", "1", i, rate)) {
                    hits++;
                }
            }
            double actual = hits * 10_000.0 / rounds;
            assertTrue(Math.abs(actual - rate) < 100,
                    "level " + level + " 实际 " + actual + "bp 偏离曲线 " + rate + "bp 超过 1%");
        }
        // 边界:0% 永不成功、100% 必定成功
        assertFalse(HomesteadEnhance.succeeds(1L, "GEAR", "1", 1, 0));
        assertTrue(HomesteadEnhance.succeeds(1L, "GEAR", "1", 1, 10_000));
    }

    @Test
    void failureFallsBackByCharm() {
        // 成功 +1,到顶夹取
        assertEquals(HomesteadEnhance.SUCCESS, HomesteadEnhance.outcome(true, false, 4));
        assertEquals(5, HomesteadEnhance.levelAfter(HomesteadEnhance.SUCCESS, 4, 10));
        assertEquals(10, HomesteadEnhance.levelAfter(HomesteadEnhance.SUCCESS, 10, 10));
        // 带护符失败只掉 1 级,不会跌破 0
        assertEquals(HomesteadEnhance.BACK_ONE, HomesteadEnhance.outcome(false, true, 7));
        assertEquals(6, HomesteadEnhance.levelAfter(HomesteadEnhance.BACK_ONE, 7, 10));
        assertEquals(0, HomesteadEnhance.levelAfter(HomesteadEnhance.BACK_ONE, 0, 10));
        // +0 失败没有级可掉,护符也救不了(不算护符消耗)
        assertEquals(HomesteadEnhance.RESET, HomesteadEnhance.outcome(false, true, 0));
        // 无护符失败归零
        assertEquals(HomesteadEnhance.RESET, HomesteadEnhance.outcome(false, false, 9));
        assertEquals(0, HomesteadEnhance.levelAfter(HomesteadEnhance.RESET, 9, 10));
    }

    @Test
    void wearDecaysOneLevelPerThreshold() {
        // 攒满阈值掉 1 级、欠账记掉级前等级、计数清零
        HomesteadEnhance.WearStep step = HomesteadEnhance.wearAfter(5_999, 3, 0, 1, 6_000);
        assertEquals(0, step.wear());
        assertEquals(2, step.enhance());
        assertEquals(3, step.wornLevel());
        assertEquals(1, step.decays());
        // 一次结算完成很多次:连掉多级,欠账只记最高
        HomesteadEnhance.WearStep burst = HomesteadEnhance.wearAfter(0, 5, 0, 12_001, 6_000);
        assertEquals(1, burst.wear());
        assertEquals(3, burst.enhance());
        assertEquals(5, burst.wornLevel());
        assertEquals(2, burst.decays());
        // 已有欠账时往高记,不覆盖
        HomesteadEnhance.WearStep debt = HomesteadEnhance.wearAfter(0, 3, 7, 6_000, 6_000);
        assertEquals(2, debt.enhance());
        assertEquals(7, debt.wornLevel());
        // 掉到 +0 就不再累计,磨损计数也清零
        HomesteadEnhance.WearStep floor = HomesteadEnhance.wearAfter(5_900, 1, 0, 8_999, 6_000);
        assertEquals(0, floor.enhance());
        assertEquals(0, floor.wear());
        assertEquals(1, floor.wornLevel());
        // +0 不累计(原地保留计数),也不产生掉级
        HomesteadEnhance.WearStep idle = HomesteadEnhance.wearAfter(1_200, 0, 0, 500, 6_000);
        assertEquals(1_200, idle.wear());
        assertEquals(0, idle.decays());
        assertEquals(1_200, HomesteadEnhance.wearAfter(1_200, 2, 0, 0, 6_000).wear());
    }

    @Test
    void repairCostTableTenLevels() {
        // 修具石 = 1 + ⌈等级/2⌉:+1/+2 收 2 枚 …… +9/+10 收 6 枚
        int[] expected = {2, 2, 3, 3, 4, 4, 5, 5, 6, 6};
        for (int level = 1; level <= 10; level++) {
            assertEquals(expected[level - 1], DEF.repairCost(level), "修 +" + level);
        }
        // 越界按末级(不能修 0 级)
        assertEquals(2, DEF.repairCost(0));
        assertEquals(6, DEF.repairCost(99));
    }

    @Test
    void expectedAttemptsMatchPlanTable() {
        double[] rates = new double[10];
        for (int i = 0; i < 10; i++) {
            rates[i] = DEF.level(i).successBp() / 10_000.0;
        }
        for (int target = 1; target <= 10; target++) {
            double bare = expected(rates, target, false);
            double charm = expected(rates, target, true);
            assertTrue(Math.abs(bare - PLAN_BARE[target - 1]) / PLAN_BARE[target - 1] < 0.05,
                    "裸冲 +" + target + " 期望 " + bare + " 手,计划表 " + PLAN_BARE[target - 1]);
            assertTrue(Math.abs(charm - PLAN_CHARM[target - 1]) / PLAN_CHARM[target - 1] < 0.05,
                    "带护符 +" + target + " 期望 " + charm + " 手,计划表 " + PLAN_CHARM[target - 1]);
        }
    }

    /** 马尔可夫期望手数:成功 +1、失败归零(或带护符 −1),解线性方程组 E[0] */
    private static double expected(double[] rates, int target, boolean charm) {
        int n = target + 1;
        double[][] a = new double[n][n];
        double[] b = new double[n];
        for (int k = 0; k < target; k++) {
            a[k][k] = 1;
            a[k][k + 1] -= rates[k];
            int fail = charm ? Math.max(0, k - 1) : 0;
            a[k][fail] -= 1 - rates[k];
            b[k] = 1;
        }
        a[target][target] = 1;
        for (int c = 0; c < n; c++) {
            int pivot = c;
            for (int r = c + 1; r < n; r++) {
                if (Math.abs(a[r][c]) > Math.abs(a[pivot][c])) {
                    pivot = r;
                }
            }
            double[] row = a[c];
            a[c] = a[pivot];
            a[pivot] = row;
            double tmp = b[c];
            b[c] = b[pivot];
            b[pivot] = tmp;
            for (int r = 0; r < n; r++) {
                if (r == c || a[r][c] == 0) {
                    continue;
                }
                double f = a[r][c] / a[c][c];
                for (int cc = c; cc < n; cc++) {
                    a[r][cc] -= f * a[c][cc];
                }
                b[r] -= f * b[c];
            }
        }
        return b[0] / a[0][0];
    }

    private static void assertNotEqualsSafe(int expected, int actual) {
        if (expected == actual) {
            throw new AssertionError("期望掷点不同,实际都是 " + actual);
        }
    }
}
