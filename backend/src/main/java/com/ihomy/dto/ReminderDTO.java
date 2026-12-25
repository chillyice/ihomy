package com.ihomy.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 提醒事项表单。
 * repeatType:ONCE 一次性 / DAILY 每日 / WEEKLY 每周 / MONTHLY 每月 / YEARLY 每年;
 * 任意周期都可选 calendar=solar 阳历或 lunar 农历;农历须给 lunarMonth/lunarDay(与 isLeap),
 * 非每年重复时 remindDate 须是所选农历日换算出的公历日(农历每月闰月不触发)。
 * notifyChannels:提醒方式 EMAIL/APP;空列表=仅应用内,null=本次不改(编辑时)。
 */
@Data
public class ReminderDTO {
    private String title;
    private String content;
    /** 基准日期:一次性=触发当天,每月=日号基准,每年=锚定公历日 */
    private LocalDate remindDate;
    private LocalTime remindTime;
    private String repeatType;
    /** 历法:solar 阳历 / lunar 农历 */
    private String calendar;
    private Integer lunarMonth;
    private Integer lunarDay;
    /** 农历是否闰月:0 否 / 1 是(农历每月恒为 0) */
    private Integer isLeap;
    /** 提醒方式 EMAIL/APP(可多选);空列表=仅应用内,null=本次不改 */
    private List<String> notifyChannels;
}
