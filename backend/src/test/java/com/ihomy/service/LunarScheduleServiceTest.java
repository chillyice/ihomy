package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.AnniversaryDate;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.LunarDate;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.AnniversaryDTO;
import com.ihomy.dto.PlanDTO;
import com.ihomy.dto.ReminderDTO;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.ContentAudience;
import com.ihomy.entity.Family;
import com.ihomy.entity.FamilyAnniversaryMember;
import com.ihomy.entity.FamilyPlan;
import com.ihomy.entity.Notification;
import com.ihomy.entity.PlanTask;
import com.ihomy.entity.Reminder;
import com.ihomy.entity.ReminderCheck;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.ContentAudienceMapper;
import com.ihomy.mapper.FamilyAnniversaryMemberMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.FamilyPlanMapper;
import com.ihomy.mapper.FamilyPlanTaskMapper;
import com.ihomy.mapper.NotificationMapper;
import com.ihomy.mapper.ReminderCheckMapper;
import com.ihomy.mapper.ReminderMapper;
import com.ihomy.mapper.ScheduleRecordMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.SysUserRoleMapper;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.schedule.ScheduleSourceProvider;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 农历录入/循环的服务层口径:/public/calendar/convert 换算、
 * 纪念日/提醒/计划的农历字段归一与校验、日程聚合的农历每月展开。
 */
class LunarScheduleServiceTest {

    private static final Long FAMILY = 2L;
    private static final Long USER = 7L;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Anniversary.class);
        TableInfoHelper.initTableInfo(assistant, FamilyAnniversaryMember.class);
        TableInfoHelper.initTableInfo(assistant, ContentAudience.class);
        TableInfoHelper.initTableInfo(assistant, Reminder.class);
        TableInfoHelper.initTableInfo(assistant, ReminderCheck.class);
        TableInfoHelper.initTableInfo(assistant, Notification.class);
        TableInfoHelper.initTableInfo(assistant, Family.class);
        TableInfoHelper.initTableInfo(assistant, FamilyPlan.class);
        TableInfoHelper.initTableInfo(assistant, PlanTask.class);
    }

    private static void assertBadRequest(Throwable e) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(ResultCode.BAD_REQUEST.getCode());
    }

    // ---------------------------------------------------------------- /public/calendar/convert

    @Test
    void calendarConvertHandlesSolarToLunarAndBack() {
        CalendarService service = new CalendarService(null);
        Map<String, Object> solar = service.convert("2026-09-25", null, null, null, null);
        assertThat(solar).containsEntry("date", "2026-09-25")
                .containsEntry("lunarYear", 2026)
                .containsEntry("lunarMonth", 8)
                .containsEntry("lunarDay", 15)
                .containsEntry("isLeap", 0);

        Map<String, Object> lunar = service.convert(null, 2026, 8, 15, 0);
        assertThat(lunar).containsEntry("date", "2026-09-25")
                .containsEntry("lunarMonth", 8)
                .containsEntry("lunarDay", 15)
                .containsEntry("isLeap", 0);
    }

    @Test
    void calendarConvertKeepsLeapMonth() {
        CalendarService service = new CalendarService(null);
        LocalDate leapFirst = LunarDate.toSolar(2025, 6, 1, true);
        Map<String, Object> lunar = service.convert(null, 2025, 6, 1, 1);
        assertThat(lunar).containsEntry("date", leapFirst.toString())
                .containsEntry("lunarMonth", 6)
                .containsEntry("lunarDay", 1)
                .containsEntry("isLeap", 1);
    }

    @Test
    void calendarConvertRejectsInvalidDates() {
        CalendarService service = new CalendarService(null);
        assertThatThrownBy(() -> service.convert(null, 2026, 2, 1, 1))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
        assertThatThrownBy(() -> service.convert("2026-02-30", null, null, null, null))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
        assertThatThrownBy(() -> service.convert(null, null, 8, 15, 0))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
    }

    // ---------------------------------------------------------------- 纪念日

    private AnniversaryService anniversaryService(AnniversaryMapper anniversaryMapper,
                                                 FamilyAnniversaryMemberMapper memberMapper) {
        return new AnniversaryService(anniversaryMapper, memberMapper, mock(SysUserMapper.class),
                mock(SysUserRoleMapper.class), mock(AudienceService.class));
    }

    @Test
    void anniversaryCreateKeepsLunarMonthlyDayAndClearsLeap() {
        AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
        when(anniversaryMapper.insert(any(Anniversary.class))).thenAnswer(inv -> {
            inv.<Anniversary>getArgument(0).setId(10L);
            return 1;
        });
        AnniversaryDTO dto = new AnniversaryDTO();
        dto.setName("每月十五");
        dto.setCalendar("lunar");
        dto.setMonth(2);
        dto.setDay(15);
        dto.setIsLeap(1);
        dto.setRecurring(1);
        dto.setRepeatType(DictConst.RECUR_MONTHLY);

        Anniversary saved = anniversaryService(anniversaryMapper, mock(FamilyAnniversaryMemberMapper.class))
                .create(USER, FAMILY, dto);

        assertThat(saved.getCalendar()).isEqualTo(DictConst.CALENDAR_LUNAR);
        assertThat(saved.getRecurring()).isEqualTo(DictConst.RECUR_MONTHLY);
        assertThat(saved.getMonth()).isEqualTo(2);
        assertThat(saved.getDay()).isEqualTo(15);
        // 农历每月遇闰月不触发,闰月标记一律清零
        assertThat(saved.getIsLeap()).isZero();
    }

    @Test
    void anniversaryCreateKeepsLeapForLunarYearlyButNotSolar() {
        AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
        AnniversaryService service = anniversaryService(anniversaryMapper, mock(FamilyAnniversaryMemberMapper.class));

        AnniversaryDTO lunar = new AnniversaryDTO();
        lunar.setName("闰月生日");
        lunar.setCalendar("lunar");
        lunar.setMonth(6);
        lunar.setDay(1);
        lunar.setIsLeap(1);
        lunar.setRepeatType(DictConst.RECUR_YEARLY);
        assertThat(service.create(USER, FAMILY, lunar).getIsLeap()).isEqualTo(1);

        AnniversaryDTO solar = new AnniversaryDTO();
        solar.setName("阳历生日");
        solar.setCalendar("solar");
        solar.setMonth(6);
        solar.setDay(1);
        solar.setIsLeap(1);
        solar.setRepeatType(DictConst.RECUR_YEARLY);
        assertThat(service.create(USER, FAMILY, solar).getIsLeap()).isZero();
    }

    @Test
    void anniversaryCreateRejectsInvalidLunarDate() {
        AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
        AnniversaryService service = anniversaryService(anniversaryMapper, mock(FamilyAnniversaryMemberMapper.class));
        AnniversaryDTO dto = new AnniversaryDTO();
        dto.setName("不存在的日期");
        dto.setCalendar("lunar");
        dto.setMonth(8);
        dto.setDay(31);
        dto.setRepeatType(DictConst.RECUR_YEARLY);

        assertThatThrownBy(() -> service.create(USER, FAMILY, dto))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
        verify(anniversaryMapper, never()).insert(any(Anniversary.class));
    }

    // ---------------------------------------------------------------- 提醒

    private ReminderService reminderService(ReminderMapper reminderMapper, ReminderCheckMapper checkMapper) {
        return new ReminderService(reminderMapper, checkMapper, mock(NotificationMapper.class),
                mock(SysUserMapper.class), mock(FamilyMapper.class), mock(NotificationService.class),
                mock(AudienceService.class), mock(ReminderMailService.class));
    }

    private ReminderDTO reminderDto(String repeatType, String calendar, LocalDate date) {
        ReminderDTO dto = new ReminderDTO();
        dto.setTitle("吃药");
        dto.setRemindDate(date);
        dto.setRemindTime(LocalTime.of(8, 0));
        dto.setRepeatType(repeatType);
        dto.setCalendar(calendar);
        return dto;
    }

    @Test
    void reminderLunarMonthlyStoresDayOnlyAndIgnoresLeap() {
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        ReminderDTO dto = reminderDto(DictConst.REPEAT_MONTHLY, DictConst.CALENDAR_LUNAR, LocalDate.of(2026, 9, 25));
        dto.setLunarMonth(5);
        dto.setLunarDay(15);
        dto.setIsLeap(1);

        reminderService(reminderMapper, mock(ReminderCheckMapper.class)).create(USER, FAMILY, dto);

        ArgumentCaptor<Reminder> captor = ArgumentCaptor.forClass(Reminder.class);
        verify(reminderMapper).insert(captor.capture());
        Reminder saved = captor.getValue();
        assertThat(saved.getRepeatType()).isEqualTo(DictConst.REPEAT_MONTHLY);
        assertThat(saved.getCalendar()).isEqualTo(DictConst.CALENDAR_LUNAR);
        // 农历每月只记日号:月列置空,闰月标记清零(闰月不触发)
        assertThat(saved.getLunarMonth()).isNull();
        assertThat(saved.getLunarDay()).isEqualTo(15);
        assertThat(saved.getIsLeap()).isZero();
    }

    @Test
    void reminderLunarYearlyAndFullDateValidateLunarFields() {
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        ReminderService service = reminderService(reminderMapper, mock(ReminderCheckMapper.class));

        ReminderDTO yearly = reminderDto(DictConst.REPEAT_YEARLY, DictConst.CALENDAR_LUNAR, LocalDate.of(2024, 9, 17));
        yearly.setLunarMonth(8);
        yearly.setLunarDay(15);
        yearly.setIsLeap(0);
        Reminder savedYearly = service.create(USER, FAMILY, yearly);
        assertThat(savedYearly.getLunarMonth()).isEqualTo(8);
        assertThat(savedYearly.getLunarDay()).isEqualTo(15);

        // 一次性农历录入:基准公历日必须与农历月日一致
        ReminderDTO once = reminderDto(DictConst.REPEAT_ONCE, DictConst.CALENDAR_LUNAR, LocalDate.of(2026, 9, 25));
        once.setLunarMonth(8);
        once.setLunarDay(15);
        once.setIsLeap(0);
        assertThat(service.create(USER, FAMILY, once).getLunarDay()).isEqualTo(15);

        ReminderDTO mismatch = reminderDto(DictConst.REPEAT_ONCE, DictConst.CALENDAR_LUNAR, LocalDate.of(2026, 9, 26));
        mismatch.setLunarMonth(8);
        mismatch.setLunarDay(15);
        mismatch.setIsLeap(0);
        assertThatThrownBy(() -> service.create(USER, FAMILY, mismatch))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
    }

    @Test
    void reminderSolarClearsLunarFields() {
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        ReminderDTO dto = reminderDto(DictConst.REPEAT_MONTHLY, DictConst.CALENDAR_SOLAR, LocalDate.of(2026, 9, 25));
        dto.setLunarMonth(8);
        dto.setLunarDay(15);
        dto.setIsLeap(1);

        reminderService(reminderMapper, mock(ReminderCheckMapper.class)).create(USER, FAMILY, dto);

        ArgumentCaptor<Reminder> captor = ArgumentCaptor.forClass(Reminder.class);
        verify(reminderMapper).insert(captor.capture());
        Reminder saved = captor.getValue();
        assertThat(saved.getCalendar()).isEqualTo(DictConst.CALENDAR_SOLAR);
        assertThat(saved.getLunarMonth()).isNull();
        assertThat(saved.getLunarDay()).isNull();
        assertThat(saved.getIsLeap()).isZero();
    }

    // ---------------------------------------------------------------- 计划

    private FamilyPlanService planService(FamilyPlanMapper planMapper) {
        return new FamilyPlanService(planMapper, mock(FamilyPlanTaskMapper.class), mock(ReminderMapper.class),
                mock(ReminderCheckMapper.class), mock(SysUserMapper.class), mock(HomeStatsService.class));
    }

    private PlanDTO planDto(LocalDate targetDate, String calendar, Integer lunarMonth, Integer lunarDay) {
        PlanDTO dto = new PlanDTO();
        dto.setTitle("换季大扫除");
        dto.setTargetDate(targetDate);
        dto.setCalendar(calendar);
        dto.setLunarMonth(lunarMonth);
        dto.setLunarDay(lunarDay);
        return dto;
    }

    @Test
    void planCreateStoresConsistentLunarDate() {
        FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
        LocalDate midAutumn = LunarDate.toSolar(2026, 8, 15, false);
        PlanDTO dto = planDto(midAutumn, DictConst.CALENDAR_LUNAR, 8, 15);
        dto.setIsLeap(0);

        FamilyPlan saved = planService(planMapper).create(USER, FAMILY, dto);

        assertThat(saved.getCalendar()).isEqualTo(DictConst.CALENDAR_LUNAR);
        assertThat(saved.getLunarMonth()).isEqualTo(8);
        assertThat(saved.getLunarDay()).isEqualTo(15);
        assertThat(saved.getIsLeap()).isZero();
        verify(planMapper).insert(saved);
    }

    @Test
    void planCreateRejectsMismatchedLunarDate() {
        FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
        PlanDTO dto = planDto(LocalDate.of(2026, 9, 26), DictConst.CALENDAR_LUNAR, 8, 15);

        assertThatThrownBy(() -> planService(planMapper).create(USER, FAMILY, dto))
                .satisfies(LunarScheduleServiceTest::assertBadRequest);
        verify(planMapper, never()).insert(any(FamilyPlan.class));
    }

    @Test
    void planCreateSolarClearsLunarFields() {
        FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
        PlanDTO dto = planDto(LocalDate.of(2026, 9, 25), DictConst.CALENDAR_SOLAR, 8, 15);
        dto.setIsLeap(1);

        FamilyPlan saved = planService(planMapper).create(USER, FAMILY, dto);

        assertThat(saved.getCalendar()).isEqualTo(DictConst.CALENDAR_SOLAR);
        assertThat(saved.getLunarMonth()).isNull();
        assertThat(saved.getLunarDay()).isNull();
        assertThat(saved.getIsLeap()).isZero();
    }

    // ---------------------------------------------------------------- 日程聚合

    @Test
    @SuppressWarnings("unchecked")
    void eventsExpandsMonthlyAnniversaryAndLunarMonthlyReminder() {
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        ReminderCheckMapper checkMapper = mock(ReminderCheckMapper.class);
        FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
        FamilyPlanTaskMapper planTaskMapper = mock(FamilyPlanTaskMapper.class);
        AnniversaryService anniversaryService = mock(AnniversaryService.class);
        FamilyPlanService familyPlanService = mock(FamilyPlanService.class);
        AudienceService audienceService = mock(AudienceService.class);
        ScheduleSourceProvider provider = mock(ScheduleSourceProvider.class);
        ScheduleService service = new ScheduleService(reminderMapper, checkMapper, planMapper, planTaskMapper,
                mock(ScheduleRecordMapper.class), anniversaryService, familyPlanService, audienceService,
                List.of(provider));

        Map<String, Object> monthly = new HashMap<>();
        monthly.put("id", 1L);
        monthly.put("name", "每月纪念日");
        monthly.put("calendar", "solar");
        monthly.put("month", 1);
        monthly.put("day", 15);
        monthly.put("isLeap", 0);
        monthly.put("recurring", DictConst.RECUR_MONTHLY);
        monthly.put("memberNames", List.of("妈妈"));

        Reminder lunarMonthly = new Reminder();
        lunarMonthly.setId(2L);
        lunarMonthly.setFamilyId(FAMILY);
        lunarMonthly.setTitle("农历每月十五");
        lunarMonthly.setRemindDate(LocalDate.of(2024, 1, 1));
        lunarMonthly.setRemindTime(LocalTime.of(8, 0));
        lunarMonthly.setRepeatType(DictConst.REPEAT_MONTHLY);
        lunarMonthly.setCalendar(DictConst.CALENDAR_LUNAR);
        lunarMonthly.setLunarDay(15);
        lunarMonthly.setIsLeap(0);
        lunarMonthly.setDone(0);

        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(monthly));
        when(audienceService.sharedIds(any(), any())).thenReturn(List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of(lunarMonthly));
        when(checkMapper.selectList(any())).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of());
        when(provider.available(FAMILY)).thenReturn(false);

        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 10, 31);
        Map<String, Object> result = service.events(FAMILY, from, to, false);
        Map<String, List<Map<String, Object>>> days = (Map<String, List<Map<String, Object>>>) result.get("days");

        List<String> anniversaryDates = new ArrayList<>();
        List<String> taskDates = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : days.entrySet()) {
            for (Map<String, Object> item : entry.getValue()) {
                if ("ANNIVERSARY".equals(item.get("kind"))) anniversaryDates.add(entry.getKey());
                if ("TASK".equals(item.get("kind"))) {
                    taskDates.add(entry.getKey());
                    assertThat(item).containsEntry("calendar", DictConst.CALENDAR_LUNAR)
                            .containsEntry("lunarDay", 15);
                }
            }
        }
        assertThat(anniversaryDates).containsExactly("2026-09-15", "2026-10-15");
        // 农历每月十五:9 月与 10 月各命中一次(公历日期与阳历 15 号不同)
        List<String> expectedLunarDays = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            LunarDate.Lunar lunar = LunarDate.fromSolar(d);
            if (!lunar.leap() && lunar.day() == 15) expectedLunarDays.add(d.toString());
        }
        assertThat(taskDates).isEqualTo(expectedLunarDays);
        assertThat(taskDates).isNotEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void categoryTaskFindsNextLunarMonthlyDate() {
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        ReminderCheckMapper checkMapper = mock(ReminderCheckMapper.class);
        FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
        FamilyPlanTaskMapper planTaskMapper = mock(FamilyPlanTaskMapper.class);
        AnniversaryService anniversaryService = mock(AnniversaryService.class);
        FamilyPlanService familyPlanService = mock(FamilyPlanService.class);
        AudienceService audienceService = mock(AudienceService.class);
        ScheduleService service = new ScheduleService(reminderMapper, checkMapper, planMapper, planTaskMapper,
                mock(ScheduleRecordMapper.class), anniversaryService, familyPlanService, audienceService, List.of());

        Reminder lunarMonthly = new Reminder();
        lunarMonthly.setId(2L);
        lunarMonthly.setFamilyId(FAMILY);
        lunarMonthly.setTitle("农历每月十五");
        lunarMonthly.setRemindDate(LocalDate.of(2024, 1, 1));
        lunarMonthly.setRemindTime(LocalTime.of(8, 0));
        lunarMonthly.setRepeatType(DictConst.REPEAT_MONTHLY);
        lunarMonthly.setCalendar(DictConst.CALENDAR_LUNAR);
        lunarMonthly.setLunarDay(15);
        lunarMonthly.setIsLeap(0);
        lunarMonthly.setDone(0);

        when(audienceService.sharedIds(any(), any())).thenReturn(List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of(lunarMonthly));
        when(checkMapper.selectList(any())).thenReturn(List.of());
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of());

        Map<String, Object> result = service.categoryEvents(FAMILY, "TASK", false);
        Map<String, List<Map<String, Object>>> days = (Map<String, List<Map<String, Object>>>) result.get("days");
        List<Map<String, Object>> items = days.values().stream().flatMap(List::stream).toList();
        assertThat(items).hasSize(1);

        LocalDate today = LocalDate.now();
        LocalDate expected = null;
        for (int i = 0; i <= 100; i++) {
            LocalDate d = today.plusDays(i);
            LunarDate.Lunar lunar = LunarDate.fromSolar(d);
            if (!lunar.leap() && lunar.day() == 15) {
                expected = d;
                break;
            }
        }
        assertThat(expected).isNotNull();
        assertThat(items.get(0)).containsEntry("date", expected.toString())
                .containsEntry("calendar", DictConst.CALENDAR_LUNAR)
                .containsEntry("lunarDay", 15);
    }

    @Test
    @SuppressWarnings("unchecked")
    void categoryAnniversaryUsesMonthlyNextOccurrence() {
        AnniversaryService anniversaryService = mock(AnniversaryService.class);
        FamilyPlanService familyPlanService = mock(FamilyPlanService.class);
        ScheduleService service = new ScheduleService(mock(ReminderMapper.class), mock(ReminderCheckMapper.class),
                mock(FamilyPlanMapper.class), mock(FamilyPlanTaskMapper.class), mock(ScheduleRecordMapper.class),
                anniversaryService, familyPlanService, mock(AudienceService.class), List.of());

        Map<String, Object> monthly = new HashMap<>();
        monthly.put("id", 1L);
        monthly.put("name", "每月纪念日");
        monthly.put("calendar", "lunar");
        monthly.put("month", 1);
        monthly.put("day", 15);
        monthly.put("isLeap", 0);
        monthly.put("recurring", DictConst.RECUR_MONTHLY);
        monthly.put("memberNames", List.of());
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(monthly));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of());

        Map<String, Object> result = service.categoryEvents(FAMILY, "ANNIVERSARY", false);
        Map<String, List<Map<String, Object>>> days = (Map<String, List<Map<String, Object>>>) result.get("days");
        List<Map<String, Object>> items = days.values().stream().flatMap(List::stream).toList();
        LocalDate expected = AnniversaryDate.nextOccurrence("lunar", DictConst.RECUR_MONTHLY, 1, 15, 0,
                LocalDate.now());
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("date", expected.toString());
        // CategoryEvents 调用 sharedIds 仅用于提醒系分类;纪念日列表直接透传 includeShared
        verify(anniversaryService).list(FAMILY, true);
    }
}
