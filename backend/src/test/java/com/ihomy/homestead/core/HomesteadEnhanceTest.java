package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EnhanceDef;
import com.ihomy.homestead.content.HomesteadContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 强化掷点与磨损(计划 §9.3–§9.6):成功率曲线与修正封顶、掷点可复算、失败三态、
 * 磨损掉级与欠账，二十档装备和工具的加成、修复与保值。
 */
class HomesteadEnhanceTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final EnhanceDef DEF = CONTENT.enhance();

    @Test
    void firstLevelIsCertainWhileOthersCapAtSeventyFive() {
        // 0→+1 表里 100%,不被 75% 封顶压下来;+2 起封顶
        assertEquals(10_000, HomesteadEnhance.successBp(DEF, 0, 1, 0));
        assertEquals(10_000, HomesteadEnhance.successBp(DEF, 0, 9, 10));
        assertEquals(4_500, HomesteadEnhance.successBp(DEF, 1, 1, 0));
        assertEquals(7_500, HomesteadEnhance.successBp(DEF, 1, 99, 99));
        assertEquals(4_500, HomesteadEnhance.successBp(DEF, 4, 6, 0));
        assertEquals(4_500, HomesteadEnhance.successBp(DEF, 4, 1, 10));
        assertEquals(3_500, HomesteadEnhance.successBp(DEF, 19, 9, 10));
        // 缺表/越界返回 0(调用方按不可强化处理)
        assertEquals(0, HomesteadEnhance.successBp(null, 0, 1, 0));
        assertEquals(0, HomesteadEnhance.successBp(DEF, 20, 1, 0));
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
    void repairCostTableTwentyLevels() {
        // 修具石 = 1 + ⌈等级/2⌉:+1/+2 收 2 枚 …… +9/+10 收 6 枚
        for (int level = 1; level <= 20; level++) {
            assertEquals(1 + (level + 1) / 2, DEF.repairCost(level), "修 +" + level);
        }
        // 越界按末级(不能修 0 级)
        assertEquals(2, DEF.repairCost(0));
        assertEquals(11, DEF.repairCost(99));
    }

    @Test
    void lateProtectionCutsExpectedCost() {
        double[] rates = new double[20];
        for (int i = 0; i < 20; i++) {
            rates[i] = DEF.level(i).successBp() / 10_000.0;
        }
        for (int target = 3; target <= 20; target++) {
            double bare = expected(rates, target, false);
            double charm = expected(rates, target, true);
            assertTrue(charm > target && bare > charm);
        }
    }

    @Test
    void thresholdAndRepairNeverTurnAFailedAttemptIntoARepair() {
        assertFalse(HomesteadEnhance.charmActive(true, 9, 10));
        assertTrue(HomesteadEnhance.charmActive(true, 10, 10));
        assertFalse(HomesteadEnhance.charmActive(false, 20, 0));
        assertTrue(HomesteadEnhance.charmActive(true, 1, 0));
        assertEquals(1, HomesteadEnhance.repairTargetAfterAttempt(10, 9, 0));
        assertEquals(0, HomesteadEnhance.repairTargetAfterAttempt(10, 9, 10));
        assertEquals(0, HomesteadEnhance.repairTargetAfterAttempt(0, 9, 8));
    }

    @Test
    void everyLegacyBlueprintKeepsPowerAndResaleAtEveryExistingLevel() {
        for (var item : CONTENT.equipment()) {
            int tier = HomesteadTier.of(item.requireLevel());
            for (int n = 0; n <= 10; n++) {
                var legacy = new HomesteadBonus.WornGear(item.code(), "RARE", n, java.util.List.of(), "", n);
                assertEquals(10000 + 3000 * n, HomesteadBonus.multiplierOf(CONTENT, item, legacy));
                long oldPrice = HomesteadGearValue.baseCoins(tier) * 12500 * (10 + 3L * n) / 100000;
                assertEquals(oldPrice, HomesteadGearValue.sellValue(CONTENT, tier, "RARE", item.slot(), n, n), item.code());
                if (item.hasStats()) {
                    // 新口径:战力由属性 × 品质 × 强化倍率折算,与面板同源
                    int power = HomesteadBonus.instancePower(CONTENT, legacy);
                    assertTrue(power > 0, item.code());
                    if (n > 0) {
                        var plain = HomesteadBonus.WornGear.plain(item.code(), 0);
                        // 低档小件战力是整数颗粒(单件 2–30 点),每级 +2% 不一定跨整数;
                        // 因此逐级只保证不倒挂,满强化 +10 必须严格高于 0 强。
                        int plainPower = HomesteadBonus.instancePower(CONTENT, plain);
                        if (n == 10) {
                            assertTrue(power > plainPower, item.code());
                        } else {
                            assertTrue(power >= plainPower, item.code());
                        }
                    }
                } else {
                    assertEquals(0, HomesteadBonus.instancePower(CONTENT, legacy), "无战斗属性的蓝本不计战力:" + item.code());
                }
                int last = DEF.multiplierBp(item.slot(), n, n);
                for (int lv = n + 1; lv <= 20; lv++) {
                    int next = DEF.multiplierBp(item.slot(), lv, n);
                    assertTrue(next >= last, item.code());
                    last = next;
                }
                assertEquals(DEF.multiplierBp(item.slot(), 20, 0), last);
            }
        }
        assertEquals(18700, DEF.multiplierBp("WEAPON", 10, 0));
        assertEquals(40000, DEF.multiplierBp("WEAPON", 20, 0));
        assertEquals(160000, DEF.multiplierBp("RING", 20, 0));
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
