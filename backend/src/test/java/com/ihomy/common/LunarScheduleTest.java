package com.ihomy.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 农历录入与农历循环纯逻辑:日期往返/非法组合、农历每月遇闰月不触发、
 * 纪念日按月(阳历/农历)下一次日期与周期常量归一。
 */
class LunarScheduleTest {

    @Test
    void lunarDateRoundTripsKnownDate() {
        LocalDate midAutumn = LocalDate.of(2026, 9, 25);
        LunarDate.Lunar lunar = LunarDate.fromSolar(midAutumn);
        assertThat(lunar).isEqualTo(new LunarDate.Lunar(2026, 8, 15, false));
        assertThat(LunarDate.toSolar(2026, 8, 15, false)).isEqualTo(midAutumn);
    }

    @Test
    void lunarDateRoundTripsLeapMonth() {
        LocalDate leapFirst = LunarDate.toSolar(2025, 6, 1, true);
        assertThat(leapFirst).as("2025 年存在闰六月").isNotNull();
        LunarDate.Lunar back = LunarDate.fromSolar(leapFirst);
        assertThat(back).isEqualTo(new LunarDate.Lunar(2025, 6, 1, true));
        assertThat(leapFirst).isNotEqualTo(LunarDate.toSolar(2025, 6, 1, false));
    }

    @Test
    void lunarDateRejectsInvalidOrNonexistentDates() {
        assertThat(LunarDate.toSolar(null, 1, 1, false)).isNull();
        assertThat(LunarDate.toSolar(2026, 13, 1, false)).isNull();
        assertThat(LunarDate.toSolar(2026, 1, 31, false)).isNull();
        assertThat(LunarDate.toSolar(1899, 12, 1, false)).isNull();
        assertThat(LunarDate.toSolar(2101, 1, 1, false)).isNull();
        // 2026 年没有闰二月,不能被 Hutool 静默降成常月
        assertThat(LunarDate.toSolar(2026, 2, 1, true)).isNull();
        // 找一个没有三十的农历月,确认不会静默滚到下月初一
        Integer monthWithoutDay30 = null;
        for (int m = 1; m <= 12; m++) {
            if (LunarDate.toSolar(2026, m, 30, false) == null) {
                monthWithoutDay30 = m;
                break;
            }
        }
        assertThat(monthWithoutDay30).as("2026 年应存在只有 29 天的农历月").isNotNull();
        assertThat(LunarDate.toSolar(2026, monthWithoutDay30, 30, false)).isNull();
    }

    @Test
    void lunarMonthlyMatchesRegularLunarDay() {
        LocalDate midAutumn = LunarDate.toSolar(2026, 8, 15, false);
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2024, 1, 1), midAutumn,
                DictConst.CALENDAR_LUNAR, null, 15, 0)).isTrue();
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2024, 1, 1), midAutumn,
                DictConst.CALENDAR_LUNAR, 8, 16, 0)).isFalse();
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2024, 1, 1), midAutumn.plusDays(1),
                DictConst.CALENDAR_LUNAR, null, 15, 0)).isFalse();
    }

    @Test
    void lunarMonthlyDoesNotFireInLeapMonth() {
        LocalDate leapFirst = LunarDate.toSolar(2025, 6, 1, true);
        LocalDate normalFirst = LunarDate.toSolar(2025, 6, 1, false);
        assertThat(leapFirst).isNotNull();
        assertThat(normalFirst).isNotNull();
        // 设定农历每月初一:闰月初一不触发,常月初一正常触发
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2025, 1, 1), leapFirst,
                DictConst.CALENDAR_LUNAR, null, 1, 0)).isFalse();
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2025, 1, 1), normalFirst,
                DictConst.CALENDAR_LUNAR, null, 1, 0)).isTrue();
    }

    @Test
    void lunarMonthlyRequiresLunarDay() {
        LocalDate midAutumn = LunarDate.toSolar(2026, 8, 15, false);
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2024, 1, 1), midAutumn,
                DictConst.CALENDAR_LUNAR, 8, null, 0)).isFalse();
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, LocalDate.of(2024, 1, 1), midAutumn,
                DictConst.CALENDAR_LUNAR, 8, 31, 0)).isFalse();
    }

    @Test
    void anniversarySolarMonthlyPicksFirstMatchingDay() {
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 15, 0,
                LocalDate.of(2026, 5, 20))).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 15, 0,
                LocalDate.of(2026, 5, 15))).isEqualTo(LocalDate.of(2026, 5, 15));
    }

    @Test
    void anniversarySolarMonthly31SkipsShorterMonths() {
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 31, 0,
                LocalDate.of(2026, 2, 1))).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 31, 0,
                LocalDate.of(2026, 6, 1))).isEqualTo(LocalDate.of(2026, 7, 31));
    }

    @Test
    void anniversaryLunarMonthlyMatchesRegularLunarDay() {
        LocalDate midAutumn = LunarDate.toSolar(2026, 8, 15, false);
        assertThat(AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, 1, 15, 0, midAutumn))
                .isEqualTo(midAutumn);
        LocalDate expected = firstLunarDayOnOrAfter(midAutumn.plusDays(1), 15);
        assertThat(expected).isNotNull();
        assertThat(AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, null, 15, 0,
                midAutumn.plusDays(1))).isEqualTo(expected);
    }

    @Test
    void anniversaryLunarMonthlySkipsLeapMonth() {
        LocalDate leapFirst = LunarDate.toSolar(2025, 6, 1, true);
        assertThat(leapFirst).isNotNull();
        // 闰六月初一当天不触发;下一次应是常月初一(闰月之后的七月)
        LocalDate next = AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, null, 1, 0, leapFirst);
        assertThat(next).isAfter(leapFirst);
        LunarDate.Lunar lunar = LunarDate.fromSolar(next);
        assertThat(lunar.leap()).isFalse();
        assertThat(lunar.day()).isEqualTo(1);
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_MONTHLY, leapFirst, next,
                DictConst.CALENDAR_LUNAR, null, 1, 0)).isTrue();
    }

    @Test
    void anniversaryMonthlyRejectsInvalidDays() {
        LocalDate today = LocalDate.of(2026, 5, 20);
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 0, 0, today)).isNull();
        assertThat(AnniversaryDate.nextOccurrence("solar", DictConst.RECUR_MONTHLY, null, 32, 0, today)).isNull();
        assertThat(AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, null, 0, 0, today)).isNull();
        assertThat(AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, null, 31, 0, today)).isNull();
        assertThat(AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, null, null, 0, today)).isNull();
    }

    @Test
    void dictConstNormalizesNewRecurringAndCalendar() {
        assertThat(DictConst.annRecurring(1, null)).isEqualTo(DictConst.RECUR_YEARLY);
        assertThat(DictConst.annRecurring(null, "monthly")).isEqualTo(DictConst.RECUR_MONTHLY);
        assertThat(DictConst.annRecurring(1, "3")).isEqualTo(DictConst.RECUR_MONTHLY);
        assertThat(DictConst.annRecurring(1, "ONCE")).isEqualTo(DictConst.RECUR_ONCE);
        assertThat(DictConst.annRecurring(null, "YEARLY")).isEqualTo(DictConst.RECUR_YEARLY);
        assertThat(DictConst.repeatType("monthly")).isEqualTo(DictConst.REPEAT_MONTHLY);
        assertThat(DictConst.repeatType("3")).isEqualTo(DictConst.REPEAT_MONTHLY);
        assertThat(DictConst.repeatType("ONCE")).isEqualTo(DictConst.REPEAT_ONCE);
        assertThat(DictConst.calendar("LUNAR")).isEqualTo(DictConst.CALENDAR_LUNAR);
        assertThat(DictConst.calendar("solar")).isEqualTo(DictConst.CALENDAR_SOLAR);
        assertThat(DictConst.calendar(null)).isEqualTo(DictConst.CALENDAR_SOLAR);
    }

    /** 从 start 起找首个农历日号为 day 的常月(闰月跳过),最多看 100 天 */
    private static LocalDate firstLunarDayOnOrAfter(LocalDate start, int day) {
        for (int i = 0; i <= 100; i++) {
            LocalDate d = start.plusDays(i);
            LunarDate.Lunar lunar = LunarDate.fromSolar(d);
            if (!lunar.leap() && lunar.day() == day) return d;
        }
        return null;
    }
}
