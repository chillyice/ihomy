package com.ihomy.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 家庭计划表单:创建/编辑计划主体。
 * targetDate 始终是公历日期;calendar=solar/lunar 表示录入历法,lunar 时须给 lunarMonth/lunarDay/isLeap
 * (非农历或清空目标日时后端自动归回 solar 并清空农历字段)。
 * remindTime 是 {@code HH:mm} 或 {@code HH:mm:ss} 字符串:null=不修改,空串=清除计划提醒,其余=设置提醒时刻。
 * 用字符串而非 LocalTime,是为了区分「字段未传(不改)」与「传空串(清除)」。
 */
@Data
public class PlanDTO {
    private String title;
    private String description;
    private LocalDate targetDate;
    /** 历法 solar 阳历 / lunar 农历 */
    private String calendar;
    private Integer lunarMonth;
    private Integer lunarDay;
    /** 农历是否闰月:0 否 / 1 是 */
    private Integer isLeap;
    private String status;
    private String remindTime;
}
