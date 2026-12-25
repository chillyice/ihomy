package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.AnniversaryDate;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.RepeatSchedule;
import com.ihomy.entity.FamilyPlan;
import com.ihomy.entity.PlanTask;
import com.ihomy.entity.Reminder;
import com.ihomy.entity.ReminderCheck;
import com.ihomy.entity.ScheduleRecord;
import com.ihomy.mapper.FamilyPlanMapper;
import com.ihomy.mapper.FamilyPlanTaskMapper;
import com.ihomy.mapper.ReminderCheckMapper;
import com.ihomy.mapper.ReminderMapper;
import com.ihomy.mapper.ScheduleRecordMapper;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.schedule.ScheduleSourceProvider;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 日程聚合读口径:纪念日展开、提醒逐日展开、计划与子任务、待安排、
 * 区间上限与游客只读纪念日。纯逻辑断言(不起 Spring 上下文)。
 */
class ScheduleServiceTest {

    private static final Long FAMILY = 2L;

    private final ReminderMapper reminderMapper = mock(ReminderMapper.class);
    private final ReminderCheckMapper checkMapper = mock(ReminderCheckMapper.class);
    private final FamilyPlanMapper planMapper = mock(FamilyPlanMapper.class);
    private final FamilyPlanTaskMapper planTaskMapper = mock(FamilyPlanTaskMapper.class);
    private final ScheduleRecordMapper recordMapper = mock(ScheduleRecordMapper.class);
    private final AnniversaryService anniversaryService = mock(AnniversaryService.class);
    private final AudienceService audienceService = mock(AudienceService.class);
    private final FamilyPlanService familyPlanService = mock(FamilyPlanService.class);
    private final ScheduleSourceProvider sourceProvider = mock(ScheduleSourceProvider.class);
    private final ScheduleService service = new ScheduleService(
            reminderMapper, checkMapper, planMapper, planTaskMapper, recordMapper, anniversaryService, familyPlanService,
            audienceService, List.of(sourceProvider));

    /** 单测没有 MyBatis-Plus 启动扫描,手动注册实体信息,否则 LambdaWrapper 的列名解析会报错 */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Reminder.class);
        TableInfoHelper.initTableInfo(assistant, ReminderCheck.class);
        TableInfoHelper.initTableInfo(assistant, FamilyPlan.class);
        TableInfoHelper.initTableInfo(assistant, PlanTask.class);
    }

    // ---------------------------------------------------------------- 工具

    private Reminder reminder(Long id, String repeatType, LocalDate date, LocalTime time, int done) {
        Reminder r = new Reminder();
        r.setId(id);
        r.setFamilyId(FAMILY);
        r.setTitle("事项" + id);
        r.setRemindDate(date);
        r.setRemindTime(time);
        r.setRepeatType(repeatType);
        r.setCalendar(DictConst.CALENDAR_SOLAR);
        r.setIsLeap(0);
        r.setDone(done);
        return r;
    }

    private Map<String, Object> anniversary(long id, String calendar, int month, int day, int isLeap) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("name", "纪念日" + id);
        m.put("calendar", calendar);
        m.put("month", month);
        m.put("day", day);
        m.put("isLeap", isLeap);
        m.put("recurring", DictConst.RECUR_YEARLY);
        m.put("memberNames", List.of("妈妈"));
        return m;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> day(Map<String, Object> result, String date) {
        return ((Map<String, List<Map<String, Object>>>) result.get("days")).get(date);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> undated(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("undated");
    }

    private FamilyPlan plan(Long id, String title, LocalDate targetDate, String status) {
        FamilyPlan p = new FamilyPlan();
        p.setId(id);
        p.setFamilyId(FAMILY);
        p.setTitle(title);
        p.setTargetDate(targetDate);
        p.setStatus(status);
        p.setCreatedAt(LocalDateTime.of(2026, 10, 12, 9, 0));
        return p;
    }

    // ---------------------------------------------------------------- 区间校验

    @Test
    void rangeLongerThan62DaysRejected() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        assertThatThrownBy(() -> service.events(FAMILY, from, from.plusDays(62), false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("62");
        // 62 天(含首尾)刚好允许
        assertThat(service.events(FAMILY, from, from.plusDays(61), false)).containsKey("days");
    }

    @Test
    void reversedRangeRejected() {
        LocalDate from = LocalDate.of(2026, 10, 31);
        assertThatThrownBy(() -> service.events(FAMILY, from, from.minusDays(1), false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("结束日期");
    }

    // ---------------------------------------------------------------- 纪念日

    @Test
    void anniversaryExpandsIntoSolarMonthDay() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(anniversary(1, "solar", 10, 30, 0)));

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), false);

        List<Map<String, Object>> items = day(result, "2026-10-30");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("kind", "ANNIVERSARY")
                .containsEntry("title", "纪念日1")
                .containsEntry("time", null);
        assertThat(items.get(0).get("members")).isEqualTo(List.of("妈妈"));
    }

    @Test
    void anniversaryLunarExpandsToGregorianDay() {
        // 农历八月十五 → 2026-09-25
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(anniversary(2, "lunar", 8, 15, 0)));

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), false);

        assertThat(day(result, "2026-09-25")).hasSize(1);
        assertThat(day(result, "2026-09-25").get(0)).containsEntry("calendar", "lunar");
    }

    @Test
    void guestSeesOnlyAnniversaries() {
        when(anniversaryService.list(FAMILY, false)).thenReturn(List.of(anniversary(1, "solar", 10, 30, 0)));

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), true);

        assertThat(day(result, "2026-10-30")).hasSize(1);
        assertThat(undated(result)).isEmpty();
        // 游客口径不碰提醒/计划(这些需要登录)
        verifyNoInteractions(reminderMapper, planMapper, planTaskMapper);
    }

    @Test
    void nullFamilyYieldsEmptyCalendar() {
        Map<String, Object> result = service.events(null,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), false);

        assertThat(day(result, "2026-10-30")).isEmpty();
        assertThat(undated(result)).isEmpty();
    }

    // ---------------------------------------------------------------- 亲友圈分享来的(只读)

    /** 分享来的纪念日:带 readOnly/sharedFrom */
    private Map<String, Object> sharedAnniversary(long id, int month, int day) {
        Map<String, Object> m = anniversary(id, "solar", month, day, 0);
        m.put("readOnly", true);
        m.put("sharedFrom", Map.of("familyName", "爸妈家", "alias", "我爸妈"));
        m.put("memberIds", List.of());
        return m;
    }

    private Reminder sharedReminder(Long id, String repeatType, LocalDate date, LocalTime time) {
        Reminder r = reminder(id, repeatType, date, time, 0);
        r.setFamilyId(99L);
        return r;
    }

    @Test
    void sharedAnniversaryAppearsReadOnly() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(sharedAnniversary(8, 10, 30)));
        when(planMapper.selectList(any())).thenReturn(List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), false);

        Map<String, Object> item = day(result, "2026-10-30").get(0);
        assertThat(item).containsEntry("kind", "ANNIVERSARY")
                .containsEntry("readOnly", true)
                .containsEntry("shared", true);
        assertThat((Map<String, Object>) item.get("sharedFrom")).containsEntry("familyName", "爸妈家");
    }

    @Test
    void sharedReminderAppearsReadOnlyAndCannotBeChecked() {
        LocalDate day = LocalDate.of(2026, 10, 30);
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(audienceService.sharedIds(ContentKind.REMINDER, FAMILY)).thenReturn(List.of(12L));
        when(reminderMapper.selectBatchIds(List.of(12L)))
                .thenReturn(List.of(sharedReminder(12L, DictConst.REPEAT_ONCE, day, LocalTime.of(9, 0))));
        when(audienceService.sharedSources(ContentKind.REMINDER, List.of(12L), FAMILY))
                .thenReturn(Map.of(12L, Map.of("familyName", "爸妈家", "alias", "我爸妈")));

        Map<String, Object> result = service.events(FAMILY, day, day, false);

        Map<String, Object> item = day(result, day.toString()).get(0);
        assertThat(item).containsEntry("kind", "REMINDER")
                .containsEntry("readOnly", true)
                .containsEntry("shared", true);
        assertThat((Map<String, Object>) item.get("sharedFrom")).containsEntry("alias", "我爸妈");
    }

    @Test
    void occurrencesSkipSharedItems() {
        LocalDate day = LocalDate.of(2026, 10, 30);
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(sharedAnniversary(8, 10, 30)));
        when(planMapper.selectList(any())).thenReturn(List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());

        Map<String, Object> result = service.occurrences(FAMILY, day, day);

        // 分享来的条目只读:只在本站展示,不注册本机闹钟(写侧只在所属家庭)
        assertThat(occurrenceItems(result)).isEmpty();
    }

    @Test
    void guestDoesNotSeeSharedItems() {
        when(anniversaryService.list(FAMILY, false)).thenReturn(List.of(anniversary(1, "solar", 10, 30, 0)));

        service.events(FAMILY, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), true);

        verify(audienceService, never()).sharedIds(any(), any());
    }

    // ---------------------------------------------------------------- 提醒与每日任务

    @Test
    void remindersExpandPerDayWithCheckedState() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of());
        // doneToday 只对「今天」这一列置 true(服务端拿 LocalDate.now() 比),日期必须跟着当前日走,不能写死
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        Reminder once = reminder(1L, DictConst.REPEAT_ONCE, today, LocalTime.of(9, 0), 0);
        Reminder onceDone = reminder(2L, DictConst.REPEAT_ONCE, today, LocalTime.of(10, 0), 1);
        Reminder daily = reminder(3L, DictConst.REPEAT_DAILY, today.minusMonths(2), LocalTime.of(7, 30), 0);
        Reminder planManaged = reminder(4L, DictConst.REPEAT_ONCE, today, LocalTime.of(11, 0), 0);
        planManaged.setPlanId(9L);
        when(reminderMapper.selectList(any())).thenReturn(List.of(once, onceDone, daily, planManaged));
        ReminderCheck checked = new ReminderCheck();
        checked.setReminderId(3L);
        checked.setCheckDate(today);
        when(checkMapper.selectList(any())).thenReturn(List.of(checked));

        Map<String, Object> result = service.events(FAMILY, yesterday, today, false);

        List<Map<String, Object>> first = day(result, today.toString());
        // 一次性未完成 + 每日任务;已完成的一次性与计划托管的提醒不出现
        assertThat(first).extracting(m -> m.get("kind"))
                .containsExactlyInAnyOrder("REMINDER", "TASK");
        Map<String, Object> task = first.stream()
                .filter(m -> "TASK".equals(m.get("kind"))).findFirst().orElseThrow();
        assertThat(task).containsEntry("repeat", DictConst.REPEAT_DAILY)
                .containsEntry("done", true)
                .containsEntry("doneToday", true);
        // 前一天每天任务未勾选
        Map<String, Object> previous = day(result, yesterday.toString()).stream()
                .filter(m -> "TASK".equals(m.get("kind"))).findFirst().orElseThrow();
        assertThat(previous).containsEntry("done", false);
    }

    // ---------------------------------------------------------------- 计划与子任务

    @Test
    void plansAndSubtasksByDateWithUndatedList() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        FamilyPlan dated = plan(1L, "换滤芯", LocalDate.of(2026, 10, 30), DictConst.PLAN_ACTIVE);
        FamilyPlan undated = plan(2L, "学做三道新菜", null, DictConst.PLAN_ACTIVE);
        // 无日期段由 FamilyPlanService 统一提供(含无日期子任务),本用例只验证聚合结果
        when(planMapper.selectList(any())).thenReturn(List.of(dated, undated));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of(Map.of(
                "kind", "PLAN", "id", 2L, "title", "学做三道新菜", "createdAt", "2026-10-12", "done", false)));
        Reminder planReminder = reminder(11L, DictConst.REPEAT_ONCE, LocalDate.of(2026, 10, 30), LocalTime.of(9, 0), 0);
        planReminder.setPlanId(1L);
        when(reminderMapper.selectList(any())).thenReturn(List.of(planReminder));
        PlanTask task = new PlanTask();
        task.setId(21L);
        task.setPlanId(1L);
        task.setTitle("买滤芯");
        task.setDueDate(LocalDate.of(2026, 10, 31));
        task.setDone(0);
        when(planTaskMapper.selectList(any())).thenReturn(List.of(task));

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), false);

        List<Map<String, Object>> day30 = day(result, "2026-10-30");
        assertThat(day30).hasSize(1);
        assertThat(day30.get(0)).containsEntry("kind", "PLAN")
                .containsEntry("title", "换滤芯")
                .containsEntry("time", "09:00")
                .containsEntry("status", DictConst.PLAN_ACTIVE);

        List<Map<String, Object>> day31 = day(result, "2026-10-31");
        assertThat(day31).hasSize(1);
        assertThat(day31.get(0)).containsEntry("kind", "PLAN_TASK")
                .containsEntry("planId", 1L)
                .containsEntry("done", false);

        assertThat(undated(result)).hasSize(1);
        assertThat(undated(result).get(0)).containsEntry("kind", "PLAN")
                .containsEntry("title", "学做三道新菜")
                .containsEntry("createdAt", "2026-10-12");
    }

    // ---------------------------------------------------------------- 清单分类全部

    @Test
    void categoryAnniversaryReturnsAllWithNextOccurrenceAndShared() {
        LocalDate today = LocalDate.now();
        LocalDate targetMonth = today.plusMonths(3);
        int month = targetMonth.getMonthValue();
        int day = Math.min(targetMonth.getDayOfMonth(), 28);
        when(anniversaryService.list(FAMILY, true))
                .thenReturn(List.of(anniversary(1, "solar", month, day, 0), sharedAnniversary(8, month, day)));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of());

        Map<String, Object> result = service.categoryEvents(FAMILY, "ANNIVERSARY", false);

        LocalDate expected = AnniversaryDate.nextOccurrence("solar", month, day, 0, today);
        List<Map<String, Object>> items = day(result, expected.toString());
        assertThat(items).hasSize(2);
        assertThat(items).anySatisfy(m -> assertThat(m).containsEntry("id", 1L));
        assertThat(items).anySatisfy(m -> assertThat(m).containsEntry("id", 8L)
                .containsEntry("readOnly", true)
                .containsEntry("shared", true));
    }

    @Test
    void categoryGuestOnlyAllowsAnniversary() {
        when(anniversaryService.list(FAMILY, false)).thenReturn(List.of(anniversary(1, "solar", 10, 30, 0)));

        Map<String, Object> anniversary = service.categoryEvents(FAMILY, "ANNIVERSARY", true);
        Map<String, Object> reminder = service.categoryEvents(FAMILY, "REMINDER", true);

        assertThat(anniversary.get("days")).isNotNull();
        assertThat(undated(anniversary)).isEmpty();
        assertThat((Map<?, ?>) reminder.get("days")).isEmpty();
        assertThat(undated(reminder)).isEmpty();
        verifyNoInteractions(reminderMapper, planMapper, planTaskMapper, audienceService);
    }

    @Test
    void categoryReminderReturnsAllOneOffIncludingDoneAndShared() {
        LocalDate past = LocalDate.of(2020, 1, 2);
        LocalDate today = LocalDate.now();
        Reminder done = reminder(1L, DictConst.REPEAT_ONCE, past, LocalTime.of(9, 0), 1);
        Reminder active = reminder(2L, DictConst.REPEAT_ONCE, today, LocalTime.of(10, 0), 0);
        Reminder recurring = reminder(3L, DictConst.REPEAT_DAILY, today, LocalTime.of(8, 0), 0);
        Reminder planManaged = reminder(4L, DictConst.REPEAT_ONCE, today, LocalTime.of(11, 0), 0);
        planManaged.setPlanId(7L);
        when(reminderMapper.selectList(any())).thenReturn(List.of(done, active, recurring, planManaged));
        when(audienceService.sharedIds(ContentKind.REMINDER, FAMILY)).thenReturn(List.of(12L));
        when(reminderMapper.selectBatchIds(List.of(12L)))
                .thenReturn(List.of(sharedReminder(12L, DictConst.REPEAT_ONCE, past, LocalTime.of(12, 0))));
        when(audienceService.sharedSources(ContentKind.REMINDER, List.of(12L), FAMILY))
                .thenReturn(Map.of(12L, Map.of("familyName", "爸妈家", "alias", "我爸妈")));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of());

        Map<String, Object> result = service.categoryEvents(FAMILY, "REMINDER", false);

        List<Map<String, Object>> pastItems = day(result, past.toString());
        assertThat(pastItems).hasSize(2);
        assertThat(pastItems).anySatisfy(m -> assertThat(m).containsEntry("id", 1L).containsEntry("done", true));
        assertThat(pastItems).anySatisfy(m -> assertThat(m).containsEntry("id", 12L)
                .containsEntry("readOnly", true)
                .containsEntry("shared", true));
        assertThat(day(result, today.toString())).hasSize(1);
        assertThat(day(result, today.toString()).get(0)).containsEntry("id", 2L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void categoryTaskReturnsOneNextOccurrencePerRecurringReminder() {
        LocalDate today = LocalDate.now();
        Reminder daily = reminder(1L, DictConst.REPEAT_DAILY, today.minusMonths(1), LocalTime.of(7, 30), 0);
        Reminder weekly = reminder(2L, DictConst.REPEAT_WEEKLY, today.minusDays(1), LocalTime.of(8, 0), 0);
        Reminder once = reminder(3L, DictConst.REPEAT_ONCE, today, LocalTime.of(9, 0), 0);
        when(reminderMapper.selectList(any())).thenReturn(List.of(daily, weekly, once));
        ReminderCheck checked = new ReminderCheck();
        checked.setReminderId(1L);
        checked.setCheckDate(today);
        when(checkMapper.selectList(any())).thenReturn(List.of(checked));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of());

        Map<String, Object> result = service.categoryEvents(FAMILY, "TASK", false);

        Map<String, List<Map<String, Object>>> days = (Map<String, List<Map<String, Object>>>) result.get("days");
        List<Map<String, Object>> all = new java.util.ArrayList<>();
        days.values().forEach(all::addAll);
        assertThat(all).hasSize(2);
        Map<String, Object> dailyItem = all.stream()
                .filter(m -> Long.valueOf(1L).equals(m.get("id"))).findFirst().orElseThrow();
        assertThat(dailyItem).containsEntry("date", today.toString())
                .containsEntry("done", true)
                .containsEntry("doneToday", true);
        Map<String, Object> weeklyItem = all.stream()
                .filter(m -> Long.valueOf(2L).equals(m.get("id"))).findFirst().orElseThrow();
        LocalDate weeklyDate = LocalDate.parse((String) weeklyItem.get("date"));
        assertThat(weeklyDate).isAfterOrEqualTo(today);
        assertThat(RepeatSchedule.dueToday(DictConst.REPEAT_WEEKLY, today.minusDays(1), weeklyDate)).isTrue();
    }

    @Test
    void categoryItemAndPlanReturnAllDatedPlansAndSubtasks() {
        LocalDate past = LocalDate.of(2020, 1, 2);
        LocalDate future = LocalDate.of(2030, 12, 31);
        FamilyPlan pastPlan = plan(1L, "旧计划", past, DictConst.PLAN_ACTIVE);
        FamilyPlan futurePlan = plan(2L, "远计划", future, DictConst.PLAN_ACTIVE);
        FamilyPlan undatedPlan = plan(3L, "无日期计划", null, DictConst.PLAN_ACTIVE);
        when(planMapper.selectList(any())).thenReturn(List.of(pastPlan, futurePlan, undatedPlan));
        Reminder planReminder = reminder(11L, DictConst.REPEAT_ONCE, past, LocalTime.of(9, 0), 0);
        planReminder.setPlanId(1L);
        when(reminderMapper.selectList(any())).thenReturn(List.of(planReminder));
        when(familyPlanService.undated(FAMILY)).thenReturn(List.of(Map.of("kind", "PLAN", "id", 3L)));

        Map<String, Object> itemResult = service.categoryEvents(FAMILY, "ITEM", false);

        assertThat(day(itemResult, past.toString())).extracting(m -> m.get("id")).containsExactly(1L);
        assertThat(day(itemResult, future.toString())).extracting(m -> m.get("id")).containsExactly(2L);
        assertThat(undated(itemResult)).hasSize(1);

        PlanTask oldTask = new PlanTask();
        oldTask.setId(21L);
        oldTask.setPlanId(1L);
        oldTask.setTitle("旧子任务");
        oldTask.setDueDate(past);
        oldTask.setDone(1);
        PlanTask futureTask = new PlanTask();
        futureTask.setId(22L);
        futureTask.setPlanId(2L);
        futureTask.setTitle("远子任务");
        futureTask.setDueDate(future);
        futureTask.setDone(0);
        PlanTask noDueTask = new PlanTask();
        noDueTask.setId(23L);
        noDueTask.setPlanId(2L);
        noDueTask.setTitle("无截止子任务");
        when(planTaskMapper.selectList(any())).thenReturn(List.of(oldTask, futureTask, noDueTask));

        Map<String, Object> planResult = service.categoryEvents(FAMILY, "PLAN", false);

        assertThat(day(planResult, past.toString())).hasSize(1);
        assertThat(day(planResult, past.toString()).get(0))
                .containsEntry("kind", "PLAN_TASK").containsEntry("done", true);
        assertThat(day(planResult, future.toString())).hasSize(1);
        assertThat((Map<?, ?>) planResult.get("days")).hasSize(2);
    }

    @Test
    void categoryRejectsUnknownType() {
        assertThatThrownBy(() -> service.categoryEvents(FAMILY, "RECENT", false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("分类");
        assertThatThrownBy(() -> service.categoryEvents(FAMILY, null, false))
                .isInstanceOf(BizException.class);
    }

    // ---------------------------------------------------------------- 近期提醒

    @Test
    void upcomingCollapsesRecurringAndKeepsOneOff() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of());
        LocalDate today = LocalDate.now();
        Reminder daily = reminder(3L, DictConst.REPEAT_DAILY, today.minusMonths(1), LocalTime.of(7, 30), 0);
        Reminder once = reminder(4L, DictConst.REPEAT_ONCE, today.plusDays(2), LocalTime.of(9, 0), 0);
        when(reminderMapper.selectList(any())).thenReturn(List.of(daily, once));
        when(checkMapper.selectList(any())).thenReturn(List.of());

        List<Map<String, Object>> items = service.upcoming(FAMILY, 7);

        assertThat(items).hasSize(2);
        assertThat(items.get(0)).containsEntry("kind", "TASK")
                .containsEntry("date", today.toString());
        assertThat(items.get(1)).containsEntry("kind", "REMINDER")
                .containsEntry("date", today.plusDays(2).toString());
    }

    @Test
    void upcomingSkipsDoneItems() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of());
        LocalDate today = LocalDate.now();
        Reminder done = reminder(4L, DictConst.REPEAT_ONCE, today, LocalTime.of(9, 0), 1);
        when(reminderMapper.selectList(any())).thenReturn(List.of(done));

        assertThat(service.upcoming(FAMILY, 7)).isEmpty();
    }

    @Test
    void upcomingForGuestIsEmpty() {
        assertThat(service.upcoming(null, 7)).isEmpty();
    }

    // ---------------------------------------------------------------- 只读来源

    @Test
    void readOnlySourceItemsAreMergedIntoThatDay() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(true);
        doAnswer(inv -> {
            List<Map<String, Object>> items = inv.getArgument(3);
            items.add(ScheduleSourceProvider.readOnlyItem(
                    "LOAN", 7L, "建行房贷", LocalDate.of(2026, 10, 30), "/book?tab=loan"));
            return null;
        }).when(sourceProvider).append(eq(FAMILY), any(), any(), any());

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 30), LocalDate.of(2026, 10, 30), false);

        List<Map<String, Object>> items = day(result, "2026-10-30");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("kind", "LOAN")
                .containsEntry("source", "LOAN")
                .containsEntry("readOnly", true)
                .containsEntry("link", "/book?tab=loan")
                .containsEntry("title", "建行房贷")
                .containsEntry("time", null);
    }

    @Test
    void unavailableSourceIsSkippedEntirely() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(false);

        Map<String, Object> result = service.events(FAMILY,
                LocalDate.of(2026, 10, 30), LocalDate.of(2026, 10, 30), false);

        assertThat(day(result, "2026-10-30")).isEmpty();
        verify(sourceProvider, never()).append(any(), any(), any(), any());
    }

    @Test
    void guestNeverTouchesReadOnlySources() {
        when(anniversaryService.list(FAMILY, false)).thenReturn(List.of(anniversary(1, "solar", 10, 30, 0)));

        service.events(FAMILY, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), true);

        verifyNoInteractions(sourceProvider);
    }

    // ---------------------------------------------------------------- 闹钟数据源(occurrences)

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> occurrenceItems(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("items");
    }

    @Test
    void occurrencesExpandRecurringPerOccurrenceWithKeys() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        LocalDate today = LocalDate.now();
        // 每日任务:区间 3 天应出 3 条(upcoming 会去重成 1 条,这里不做合并——闹钟每期都要响)
        when(reminderMapper.selectList(any()))
                .thenReturn(List.of(reminder(5L, DictConst.REPEAT_DAILY, today.minusDays(1), LocalTime.of(7, 30), 0)));
        when(checkMapper.selectList(any())).thenReturn(List.of());

        Map<String, Object> result = service.occurrences(FAMILY, today, today.plusDays(2));

        List<Map<String, Object>> items = occurrenceItems(result);
        assertThat(items).hasSize(3);
        assertThat(items).allSatisfy(m -> {
            assertThat(m.get("kind")).isEqualTo("TASK");
            assertThat(m.get("key")).isEqualTo("TASK:5:" + m.get("date"));
            assertThat(m.get("link")).isEqualTo("/plan?date=" + m.get("date"));
        });
        assertThat(result).containsEntry("timeZone", ZoneId.systemDefault().getId())
                .containsEntry("truncated", false);
    }

    @Test
    void occurrencesCarryAppNotifyFlagFromChannels() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        LocalDate today = LocalDate.now();
        Reminder app = reminder(1L, DictConst.REPEAT_ONCE, today, LocalTime.of(9, 0), 0);
        Reminder emailOnly = reminder(2L, DictConst.REPEAT_ONCE, today, LocalTime.of(10, 0), 0);
        emailOnly.setNotifyChannels("EMAIL");
        when(reminderMapper.selectList(any())).thenReturn(List.of(app, emailOnly));
        when(checkMapper.selectList(any())).thenReturn(List.of());

        List<Map<String, Object>> items = occurrenceItems(service.occurrences(FAMILY, today, today));

        // 只勾邮箱的提醒仍进日程,但标注不注册原生闹钟
        assertThat(items).hasSize(2);
        assertThat(items.get(0)).containsEntry("appNotify", true);
        assertThat(items.get(1)).containsEntry("appNotify", false);
    }

    @Test
    void occurrencesDropDoneAndPlanTasksAndPlanManagedReminders() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        LocalDate today = LocalDate.now();
        Reminder onceDone = reminder(1L, DictConst.REPEAT_ONCE, today, LocalTime.of(9, 0), 1);
        Reminder daily = reminder(2L, DictConst.REPEAT_DAILY, today.minusDays(1), LocalTime.of(7, 30), 0);
        when(reminderMapper.selectList(any())).thenReturn(List.of(onceDone, daily));
        ReminderCheck checked = new ReminderCheck();
        checked.setReminderId(2L);
        checked.setCheckDate(today);
        when(checkMapper.selectList(any())).thenReturn(List.of(checked));
        PlanTask sub = new PlanTask();
        sub.setId(21L);
        sub.setPlanId(1L);
        sub.setTitle("买滤芯");
        sub.setDueDate(today);
        sub.setDone(0);
        when(planTaskMapper.selectList(any())).thenReturn(List.of(sub));

        Map<String, Object> result = service.occurrences(FAMILY, today, today);

        // 已完成的一次性与当日已勾的每日任务、子任务都不进闹钟清单
        assertThat(occurrenceItems(result)).isEmpty();
    }

    @Test
    void occurrencesAnniversaryAndProviderLinkRules() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of(anniversary(3, "solar", 10, 30, 0)));
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(true);
        doAnswer(inv -> {
            List<Map<String, Object>> items = inv.getArgument(3);
            items.add(ScheduleSourceProvider.readOnlyItem(
                    "LOAN", 7L, "建行房贷", LocalDate.of(2026, 10, 30), "/book?tab=loan"));
            return null;
        }).when(sourceProvider).append(eq(FAMILY), any(), any(), any());

        Map<String, Object> result = service.occurrences(FAMILY,
                LocalDate.of(2026, 10, 30), LocalDate.of(2026, 10, 30));

        List<Map<String, Object>> items = occurrenceItems(result);
        Map<String, Object> anniv = items.stream()
                .filter(m -> "ANNIVERSARY".equals(m.get("kind"))).findFirst().orElseThrow();
        // 纪念日落纪念日列表;只读来源沿用 provider 的 link
        assertThat(anniv).containsEntry("key", "ANNIVERSARY:3:2026-10-30")
                .containsEntry("link", "/anniversary");
        assertThat(items.stream().filter(m -> "LOAN".equals(m.get("kind"))).findFirst().orElseThrow())
                .containsEntry("key", "LOAN:7:2026-10-30")
                .containsEntry("link", "/book?tab=loan");
    }

    @Test
    void occurrencesRange92DaysAllowed() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        assertThatThrownBy(() -> service.occurrences(FAMILY, from, from.plusDays(92)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("92");
        assertThat(service.occurrences(FAMILY, from, from.plusDays(91))).containsKey("items");
    }

    @Test
    void occurrencesTruncateAt500() {
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(true);
        doAnswer(inv -> {
            List<Map<String, Object>> items = inv.getArgument(3);
            LocalDate base = LocalDate.of(2026, 1, 1);
            for (long i = 0; i < 600; i++) {
                items.add(ScheduleSourceProvider.readOnlyItem(
                        "LOAN", i, "事项" + i, base.plusDays(i % 90), "/book?tab=loan"));
            }
            return null;
        }).when(sourceProvider).append(eq(FAMILY), any(), any(), any());

        Map<String, Object> result = service.occurrences(FAMILY,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31));

        assertThat(occurrenceItems(result)).hasSize(500);
        assertThat(result).containsEntry("truncated", true);
    }

    // ---------------------------------------------------------------- 记一笔记录(RECORD)

    private ScheduleRecord record(long id, String itemKey, String itemName, LocalDateTime at) {
        ScheduleRecord r = new ScheduleRecord();
        r.setId(id);
        r.setUserId(7L);
        r.setFamilyId(FAMILY);
        r.setItemKey(itemKey);
        r.setItemName(itemName);
        r.setRecordedAt(at);
        return r;
    }

    @Test
    void recordsMergedForLoggedInUserOnly() {
        LocalDate day = LocalDate.of(2026, 10, 30);
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(false);
        when(recordMapper.selectRange(eq(7L), any(), any(), any()))
                .thenReturn(List.of(record(101L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32))));

        Map<String, Object> loggedIn = service.events(FAMILY, 7L, day, day, false);
        List<Map<String, Object>> items = day(loggedIn, "2026-10-30");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("kind", "RECORD")
                .containsEntry("id", 101L)
                .containsEntry("title", "喝水")
                .containsEntry("time", "14:32")
                .containsEntry("itemKey", "water")
                .containsEntry("readOnly", false);

        // 不带 userId(游客/无登录)不并入记录,也不再查记录表
        Map<String, Object> anonymous = service.events(FAMILY, day, day, false);
        assertThat(day(anonymous, "2026-10-30")).isEmpty();
        // 只有登录态那一次区间查询
        verify(recordMapper, times(1)).selectRange(any(), any(), any(), any());
    }

    @Test
    void occurrencesAndUpcomingNeverIncludeRecords() {
        LocalDate today = LocalDate.now();
        when(anniversaryService.list(FAMILY, true)).thenReturn(List.of());
        when(planMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(reminderMapper.selectList(any())).thenReturn(List.of());
        when(sourceProvider.available(FAMILY)).thenReturn(false);

        service.occurrences(FAMILY, today, today);
        service.upcoming(FAMILY, 7);

        verifyNoInteractions(recordMapper);
    }

    @Test
    void categoryRecordReturnsAllOwnRecordsAndHidesFromGuest() {
        when(recordMapper.selectAllByUser(7L)).thenReturn(List.of(
                record(101L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32)),
                record(102L, "water", "喝水", LocalDateTime.of(2026, 10, 29, 9, 5))));

        Map<String, Object> result = service.categoryEvents(FAMILY, 7L, "RECORD", false);
        assertThat(day(result, "2026-10-30")).hasSize(1);
        assertThat(day(result, "2026-10-30").get(0)).containsEntry("kind", "RECORD")
                .containsEntry("title", "喝水").containsEntry("time", "14:32");
        assertThat(day(result, "2026-10-29")).hasSize(1);
        assertThat(undated(result)).isEmpty();

        // 游客口径只允许纪念日:RECORD 为空且不得再查记录表
        Map<String, Object> guest = service.categoryEvents(FAMILY, "RECORD", true);
        assertThat((Map<?, ?>) guest.get("days")).isEmpty();
        // 只有前面登录态那一次查询
        verify(recordMapper, times(1)).selectAllByUser(any());
    }
}
