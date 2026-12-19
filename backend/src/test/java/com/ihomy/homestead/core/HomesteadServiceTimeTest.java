package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 服务类工作耗时表:阶位钳制、只吃速度加成、无技能服务固定秒数。 */
class HomesteadServiceTimeTest {

    @Test
    void tierAndLevelAreClampedToTheNineContentRows() {
        assertEquals(1, HomesteadServiceTime.tier(-5));
        assertEquals(1, HomesteadServiceTime.tier(0));
        assertEquals(9, HomesteadServiceTime.tier(9));
        assertEquals(9, HomesteadServiceTime.tier(42));
        assertEquals(HomesteadTier.LEVELS.getFirst(), HomesteadServiceTime.tierLevel(1));
        assertEquals(HomesteadTier.LEVELS.getLast(), HomesteadServiceTime.tierLevel(9));
        assertEquals(HomesteadServiceTime.baseMs(HomesteadServiceTime.TRADE, 9),
                HomesteadServiceTime.baseMs(HomesteadServiceTime.TRADE, 99));
    }

    @Test
    void perItemMsKeepsTheGatherFormulaAndDropsWithBonusOnly() {
        assertEquals(HomesteadEngine.msPerItem(HomesteadServiceTime.baseMs(HomesteadServiceTime.CONVERT, 3),
                        50, 200, HomesteadServiceTime.tierLevel(3), false),
                HomesteadServiceTime.perMs(HomesteadServiceTime.CONVERT, 3, 50, 200));
        long slow = HomesteadServiceTime.perMs(HomesteadServiceTime.ENHANCE, 2, 13, 0);
        long fast = HomesteadServiceTime.perMs(HomesteadServiceTime.ENHANCE, 2, 40, 0);
        long faster = HomesteadServiceTime.perMs(HomesteadServiceTime.ENHANCE, 2, 40, 300);
        assertEquals(slow, fast, "等级不再缩短服务读条,改走各自产出/成交口径");
        assertTrue(faster < fast, "副手服务手加成应当更快");
        long lowTier = HomesteadServiceTime.perMs(HomesteadServiceTime.SALVAGE, 1, 100, 0);
        long highTier = HomesteadServiceTime.perMs(HomesteadServiceTime.SALVAGE, 9, 100, 0);
        assertTrue(lowTier < highTier, "高阶材料单件更久");
    }

    @Test
    void redeemAndExchangeAreFixedSecondsWithoutASkill() {
        assertEquals(HomesteadServiceTime.REDEEM_SECONDS * 1000L,
                HomesteadServiceTime.perMs(HomesteadServiceTime.REDEEM, 5, 150, 5000));
        assertEquals(HomesteadServiceTime.EXCHANGE_SECONDS * 1000L,
                HomesteadServiceTime.baseMs(HomesteadServiceTime.EXCHANGE, 1));
        assertFalse(HomesteadServiceTime.supports(HomesteadServiceTime.REDEEM));
        assertFalse(HomesteadServiceTime.supports(HomesteadServiceTime.EXCHANGE));
        assertTrue(HomesteadServiceTime.supports(HomesteadServiceTime.CONVERT));
    }

    @Test
    void tablePublishesNineRowsForEverySkilledService() {
        for (String kind : List.of(HomesteadServiceTime.CONVERT, HomesteadServiceTime.TRADE,
                HomesteadServiceTime.ENHANCE, HomesteadServiceTime.SALVAGE)) {
            List<Long> rows = HomesteadServiceTime.table(kind, 100, 0);
            assertEquals(HomesteadTier.LEVELS.size(), rows.size(), kind);
            assertTrue(rows.stream().allMatch(ms -> ms > 0), kind);
        }
        assertThrows(IllegalArgumentException.class, () -> HomesteadServiceTime.baseMs("UNKNOWN", 1));
    }
}
