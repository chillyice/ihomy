package com.ihomy.common;

import java.time.DateTimeException;
import java.time.LocalDate;

/**
 * 纪念日日期计算:算出纪念日「下一次」落在的公历日期。
 * 每年:阳历今年已过则顺延下一年;农历今年/明年各试一次(闰月该年缺失则跳过)。
 * 每月:阳历每月同日;农历按农历日号(闰月不触发,与 RepeatSchedule 同一口径)。
 * 首页倒计时、今日页签重要日期、提前提醒调度与日程展开共用这一份口径,别在前端或别处重算。
 */
public final class AnniversaryDate {

    /** 每月重复向后搜索的天数:覆盖农历连小月(29 天)缺三十与闰月跳过的最大间隔 */
    private static final int MONTHLY_SEARCH_DAYS = 100;

    private AnniversaryDate() {
    }

    /**
     * 旧签名:按每年重复计算,保持既有调用与测试兼容。
     *
     * @param calendar solar/lunar(空或其它值按阳历)
     * @param month    月份(农历为农历月)
     * @param day      日期
     * @param isLeap   农历是否闰月:1 是,其它否
     * @param today    基准日
     * @return 不早于 today 的下一次日期;月份/日期缺失或历法无法换算时返回 null
     */
    public static LocalDate nextOccurrence(String calendar, Integer month, Integer day, Integer isLeap, LocalDate today) {
        return nextOccurrence(calendar, DictConst.RECUR_YEARLY, month, day, isLeap, today);
    }

    /**
     * 按周期口径计算下一次日期。
     *
     * @param calendar  solar/lunar(空或其它值按阳历)
     * @param recurring ONCE/YEARLY/MONTHLY(空或其它值按每年处理)
     * @param month     月份(农历为农历月;每月重复不使用)
     * @param day       日期(农历为农历日)
     * @param isLeap    农历是否闰月:1 是,其它否(每月重复忽略,闰月不触发)
     * @param today     基准日
     * @return 不早于 today 的下一次日期;参数非法或历法无法换算时返回 null
     */
    public static LocalDate nextOccurrence(String calendar, String recurring, Integer month, Integer day,
                                           Integer isLeap, LocalDate today) {
        if (today == null) return null;
        boolean monthly = DictConst.RECUR_MONTHLY.equalsIgnoreCase(recurring);
        if ("lunar".equalsIgnoreCase(calendar)) {
            return monthly ? nextLunarMonthly(day, today) : nextLunar(month, day, isLeap, today);
        }
        return monthly ? nextSolarMonthly(day, today) : nextSolar(month, day, today);
    }

    /** 阳历日期:今年已过则顺延到下一年;非法日期(如平年 2/29)返回 null */
    private static LocalDate nextSolar(Integer month, Integer day, LocalDate today) {
        if (month == null || day == null || month < 1 || month > 12 || day < 1 || day > 31) return null;
        LocalDate candidate;
        try {
            candidate = LocalDate.of(today.getYear(), month, day);
        } catch (DateTimeException ex) {
            return null;
        }
        if (candidate.isBefore(today)) {
            candidate = candidate.plusYears(1);
        }
        return candidate;
    }

    /** 农历日期:今年与明年各尝试一次,取首个不早于今天的公历日期;闰月无此年或该月无此日则跳过 */
    private static LocalDate nextLunar(Integer month, Integer day, Integer isLeap, LocalDate today) {
        if (month == null || day == null || month < 1 || month > 12 || day < 1 || day > 30) return null;
        boolean leap = isLeap != null && isLeap == 1;
        for (int lunarYear = today.getYear(); lunarYear <= today.getYear() + 1; lunarYear++) {
            LocalDate solar = LunarDate.toSolar(lunarYear, month, day, leap);
            if (solar != null && !solar.isBefore(today)) {
                return solar;
            }
        }
        return null;
    }

    /** 阳历每月:向后找首个同公历日号(31 号只在有大月的月份出现,不跨月顺延) */
    private static LocalDate nextSolarMonthly(Integer day, LocalDate today) {
        if (day == null || day < 1 || day > 31) return null;
        for (int i = 0; i <= MONTHLY_SEARCH_DAYS; i++) {
            LocalDate candidate = today.plusDays(i);
            if (candidate.getDayOfMonth() == day) return candidate;
        }
        return null;
    }

    /** 农历每月:向后找首个农历日号相同的常月,闰月不触发 */
    private static LocalDate nextLunarMonthly(Integer day, LocalDate today) {
        if (day == null || day < 1 || day > 30) return null;
        for (int i = 0; i <= MONTHLY_SEARCH_DAYS; i++) {
            LocalDate candidate = today.plusDays(i);
            LunarDate.Lunar lunar = LunarDate.fromSolar(candidate);
            if (lunar != null && !lunar.leap() && lunar.day() == day) return candidate;
        }
        return null;
    }
}
