package com.ihomy.common;

import cn.hutool.core.date.ChineseDate;

import java.time.DateTimeException;
import java.time.LocalDate;

/**
 * 农历与公历互转(唯一口径,基于 Hutool ChineseDate)。
 * 农历月/日一律 1-based(月 1-12,日 1-30),闰月用 leap 标记。
 * 日程录入、/public/calendar/convert 与本类内部的日期校验共用这一份;禁止在 Service 里各写一套。
 */
public final class LunarDate {

    /** Hutool 农历表覆盖范围,越界不换算 */
    public static final int MIN_LUNAR_YEAR = 1900;
    public static final int MAX_LUNAR_YEAR = 2100;

    private LunarDate() {
    }

    /**
     * 农历日期值对象。
     *
     * @param year  农历年(1-based)
     * @param month 农历月 1-12(闰月仍取所闰的月号)
     * @param day   农历日 1-30
     * @param leap  是否闰月
     */
    public record Lunar(int year, int month, int day, boolean leap) {
    }

    /** 公历日期 → 农历;日期为空返回 null */
    public static Lunar fromSolar(LocalDate date) {
        if (date == null) return null;
        ChineseDate cd = new ChineseDate(date);
        boolean leap = cd.isLeapMonth();
        int month = leap ? cd.getMonth() - 1 : cd.getMonth();
        return new Lunar(cd.getChineseYear(), month, cd.getDay(), leap);
    }

    /**
     * 农历 → 公历。年月日越界、该年无此闰月、该月无三十等非法组合一律返回 null。
     * Hutool 不会报错而是静默滚动(month=13 滚到次年正月;请求的闰月年不存在时强制降为常月),
     * 所以换算后回查农历年月日与闰月是否与入参一致,不一致按不存在处理。
     */
    public static LocalDate toSolar(Integer year, Integer month, Integer day, boolean leap) {
        if (year == null || month == null || day == null) return null;
        if (year < MIN_LUNAR_YEAR || year > MAX_LUNAR_YEAR) return null;
        if (month < 1 || month > 12 || day < 1 || day > 30) return null;
        ChineseDate cd = new ChineseDate(year, month, day, leap);
        LocalDate solar;
        try {
            solar = LocalDate.of(cd.getGregorianYear(), cd.getGregorianMonthBase1(), cd.getGregorianDay());
        } catch (DateTimeException | IllegalArgumentException ex) {
            return null;
        }
        Lunar back = fromSolar(solar);
        if (back == null || back.year() != year || back.month() != month || back.day() != day || back.leap() != leap) {
            return null;
        }
        return solar;
    }
}
