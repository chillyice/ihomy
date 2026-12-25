package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.AnniversaryDate;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.NotifyChannels;
import com.ihomy.common.RepeatSchedule;
import com.ihomy.common.ResultCode;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 日程聚合读服务:把纪念日/提醒/每日任务/计划/计划子任务按日期摊平,供月历与近期提醒使用。
 * <p>
 * 写侧仍落各自既有表与接口,本服务只读;日期算法不另写一套:
 * 提醒与每日任务逐日判定走 {@link RepeatSchedule},纪念日展开走 {@link AnniversaryDate},
 * 计划按 target_date、子任务按 due_date 取区间。
 * 贷款还款日/理财到期/食材到期等「别处已存在」的数据走 {@link ScheduleSourceProvider} 实现列表汇总,
 * 新增来源只加实现类,不在本服务里堆 if-else。
 * 游客口径(anniversaryOnly=true)只返回纪念日,其余为空,且不发需要登录的查询。
 */
@Service
@RequiredArgsConstructor
public class ScheduleService {

    /** 区间查询上限(含首尾),防止误传整年 */
    private static final int MAX_RANGE_DAYS = 62;
    /** 闹钟/卡片数据源区间上限(含首尾):客户端按 30 天窗口拉,留跨窗口余量 */
    private static final int MAX_OCCURRENCE_DAYS = 92;
    /** occurrences 单次最多返回条数,超出截断并置 truncated(客户端提示「还有更多」) */
    private static final int OCCURRENCE_LIMIT = 500;
    /** 近期提醒默认天数与上限 */
    private static final int DEFAULT_UPCOMING_DAYS = 7;
    private static final int MAX_UPCOMING_DAYS = 30;
    /** 近期提醒最多返回条数 */
    private static final int UPCOMING_LIMIT = 20;
    /** 清单分类筛选支持的分类(与前端 TYPE_FILTERS 去掉 RECENT 后一致) */
    private static final Set<String> CATEGORY_TYPES = Set.of("ANNIVERSARY", "REMINDER", "TASK", "ITEM", "PLAN", "RECORD");

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final ReminderMapper reminderMapper;
    private final ReminderCheckMapper reminderCheckMapper;
    private final FamilyPlanMapper planMapper;
    private final FamilyPlanTaskMapper planTaskMapper;
    private final ScheduleRecordMapper recordMapper;
    private final AnniversaryService anniversaryService;
    /** 无日期计划/子任务的唯一口径(与 /plan/today 的 undated 段共用) */
    private final FamilyPlanService familyPlanService;
    /** 亲友圈分享给本家庭的纪念日/提醒只读并入(标记 readOnly,不进闹钟、不可勾完成) */
    private final AudienceService audienceService;
    /** 只读来源实现列表(贷款/理财/食材),顺序由各实现的 @Order 决定 */
    private final List<ScheduleSourceProvider> sourceProviders;

    /**
     * 区间日程聚合。
     *
     * @param familyId        可见家庭(可为空,空时行程为空)
     * @param from            起始日(含)
     * @param to              结束日(含),区间最多 62 天
     * @param anniversaryOnly 游客口径:只给纪念日,其余 kind 为空
     * @return { days: { 日期: [事项...] }, undated: [无日期计划...] }
     */
    public Map<String, Object> events(Long familyId, LocalDate from, LocalDate to, boolean anniversaryOnly) {
        return events(familyId, null, from, to, anniversaryOnly);
    }

    /**
     * 区间日程聚合(带当前登录人):登录用户额外并入本人的「记一笔」记录(kind=RECORD);
     * 游客/无 userId 不并入记录。
     */
    public Map<String, Object> events(Long familyId, Long userId, LocalDate from, LocalDate to, boolean anniversaryOnly) {
        validateRange(from, to);
        List<Map<String, Object>> items = collectOccurrences(familyId, userId, from, to, anniversaryOnly);
        Map<String, List<Map<String, Object>>> days = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.put(d.toString(), new ArrayList<>());
        }
        for (Map<String, Object> item : items) {
            days.get((String) item.get("date")).add(item);
        }
        days.values().forEach(ScheduleService::sortDay);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", days);
        data.put("undated", anniversaryOnly ? List.of() : familyPlanService.undated(familyId));
        return data;
    }

    /**
     * 清单分类筛选:按分类返回全部记录(不受月份区间限制),每项只在所属日期出现一次。
     * <ul>
     *   <li>ANNIVERSARY:全部纪念日按今天以后的最近一次发生日落位;</li>
     *   <li>REMINDER:全部一次性提醒(含已完成),按原定日期落位;</li>
     *   <li>TASK:全部循环提醒各按最近一次到期日落位,带当日完成态;</li>
     *   <li>ITEM:全部未取消且有目标日的计划,按 target_date 落位;</li>
     *   <li>PLAN:全部未取消计划下带截止日的子任务,按 due_date 落位。</li>
     * </ul>
     * 游客口径(anniversaryOnly=true)只允许 ANNIVERSARY,且不并入亲友圈分享,也不返回待安排。
     */
    public Map<String, Object> categoryEvents(Long familyId, String rawType, boolean anniversaryOnly) {
        return categoryEvents(familyId, null, rawType, anniversaryOnly);
    }

    /**
     * 清单分类全部日程(带当前登录人):RECORD 只返回本人的记一笔记录(不受月份限制);
     * 游客口径下 RECORD 为空,也不返回待安排。
     */
    public Map<String, Object> categoryEvents(Long familyId, Long userId, String rawType, boolean anniversaryOnly) {
        String type = rawType == null ? "" : rawType.trim().toUpperCase(Locale.ROOT);
        if (!CATEGORY_TYPES.contains(type)) {
            throw new BizException(ResultCode.BAD_REQUEST, "不支持的日程分类");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        if ("RECORD".equals(type)) {
            // 记一笔是个人私有数据:只看本人 userId,与家庭归属无关
            if (userId != null && !anniversaryOnly) appendAllRecords(userId, items);
        } else {
            boolean visible = familyId != null && (!anniversaryOnly || "ANNIVERSARY".equals(type));
            if (visible) {
                boolean includeShared = !anniversaryOnly;
                LocalDate today = LocalDate.now();
                switch (type) {
                    case "ANNIVERSARY" -> appendAllAnniversaries(familyId, today, items, includeShared);
                    case "REMINDER" -> appendAllOneOffReminders(familyId, items, includeShared);
                    case "TASK" -> appendAllRecurringReminders(familyId, today, items, includeShared);
                    case "ITEM" -> appendAllDatedPlans(familyId, items);
                    case "PLAN" -> appendAllDatedPlanTasks(familyId, items);
                    default -> throw new BizException(ResultCode.BAD_REQUEST, "不支持的日程分类");
                }
            }
        }
        List<Map<String, Object>> undated = anniversaryOnly || familyId == null || "RECORD".equals(type)
                ? List.of()
                : familyPlanService.undated(familyId);
        Map<String, List<Map<String, Object>>> days = new TreeMap<>();
        for (Map<String, Object> item : items) {
            days.computeIfAbsent((String) item.get("date"), k -> new ArrayList<>()).add(item);
        }
        days.values().forEach(ScheduleService::sortDay);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", days);
        data.put("undated", undated);
        return data;
    }

    /**
     * 近期日程提醒:未来 N 天(默认 7,上限 30)的事项,按日期升序、同日按时刻,最多 20 条。
     * 循环事项(每日任务/每年提醒)在窗口内只保留最近一次发生,避免逐日刷屏。
     */
    public List<Map<String, Object>> upcoming(Long familyId, Integer days) {
        int span = days == null || days < 1 ? DEFAULT_UPCOMING_DAYS : Math.min(days, MAX_UPCOMING_DAYS);
        LocalDate today = LocalDate.now();
        LocalDate to = today.plusDays(span - 1L);
        List<Map<String, Object>> items = new ArrayList<>();
        // 近期提醒不并入记一笔记录(无 userId,记录只出现在月历/清单/详情)
        for (Map<String, Object> item : collectOccurrences(familyId, null, today, to, false)) {
            if ("PLAN_TASK".equals(item.get("kind"))) continue; // 子任务只在当日详情里出现
            if (Boolean.TRUE.equals(item.get("done"))) continue; // 已完成的不提醒
            items.add(item);
        }
        items.sort(Comparator
                .comparing((Map<String, Object> m) -> (String) m.get("date"))
                .thenComparing(m -> (String) m.get("time"), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(m -> kindRank((String) m.get("kind")))
                .thenComparing(m -> (Long) m.get("id")));
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> recurringSeen = new HashSet<>();
        for (Map<String, Object> item : items) {
            if (isRecurringRepeat((String) item.get("repeat"))) {
                String key = item.get("kind") + ":" + item.get("id");
                if (!recurringSeen.add(key)) continue;
            }
            result.add(item);
            if (result.size() >= UPCOMING_LIMIT) break;
        }
        return result;
    }

    /**
     * 闹钟注册与桌面卡片的数据源:区间内逐条摊平,循环事项每期一条(不做 upcoming 的同项去重)。
     * 与 events/upcoming 的差异:
     * <ul>
     *   <li>区间最多 {@value #MAX_OCCURRENCE_DAYS} 天;</li>
     *   <li>过滤已完成(done)与 PLAN_TASK(子任务只在当日详情出现);</li>
     *   <li>每条补 {@code key}(= kind:id:date,客户端按它对账注册/取消闹钟)与
     *       {@code link}(通知/卡片点击落点;只读来源沿用 provider 给的,其余按 kind 给日程页深链);</li>
     * </ul>
     * 响应带 timeZone(服务器 IANA 名,一期按墙上时间用,客户端不做换算)与 truncated(超 500 条截断)。
     */
    public Map<String, Object> occurrences(Long familyId, LocalDate from, LocalDate to) {
        validateRange(from, to, MAX_OCCURRENCE_DAYS);
        List<Map<String, Object>> items = new ArrayList<>();
        // 闹钟/卡片不纳入记一笔记录(无 userId)
        for (Map<String, Object> raw : collectOccurrences(familyId, null, from, to, false)) {
            String kind = (String) raw.get("kind");
            if ("PLAN_TASK".equals(kind)) continue;
            if (Boolean.TRUE.equals(raw.get("done"))) continue;
            // 亲友圈分享来的条目只读:不注册本机闹钟(写侧只在所属家庭,通知里的「完成」不该落到别家)
            if (Boolean.TRUE.equals(raw.get("shared"))) continue;
            String date = (String) raw.get("date");
            Map<String, Object> item = new LinkedHashMap<>(raw);
            item.put("key", kind + ":" + raw.get("id") + ":" + date);
            Object link = raw.get("link");
            item.put("link", link != null ? link
                    : ("ANNIVERSARY".equals(kind) ? "/anniversary" : "/plan?date=" + date));
            items.add(item);
        }
        items.sort(Comparator
                .comparing((Map<String, Object> m) -> (String) m.get("date"))
                .thenComparing(m -> (String) m.get("time"), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(m -> (Long) m.get("id")));
        boolean truncated = items.size() > OCCURRENCE_LIMIT;
        if (truncated) items = new ArrayList<>(items.subList(0, OCCURRENCE_LIMIT));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("timeZone", ZoneId.systemDefault().getId());
        data.put("truncated", truncated);
        data.put("items", items);
        return data;
    }

    /** 摊平区间内的全部事项(每项带 date),游客口径只摊纪念日;userId 非空时并入本人记一笔记录 */
    private List<Map<String, Object>> collectOccurrences(Long familyId, Long userId, LocalDate from, LocalDate to,
                                                        boolean anniversaryOnly) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (familyId == null) {
            // 个人记录不受家庭归属限制:已登录但暂无家庭时仍能看到自己的记一笔
            if (userId != null && !anniversaryOnly) appendRecords(userId, from, to, items);
            return items;
        }
        // 游客口径(anniversaryOnly)不并入亲友圈分享给本家庭的条目
        boolean includeShared = !anniversaryOnly;
        appendAnniversaries(familyId, from, to, items, includeShared);
        if (anniversaryOnly) return items;
        appendReminders(familyId, from, to, items, includeShared);
        appendPlans(familyId, from, to, items);
        appendReadOnlySources(familyId, from, to, items);
        if (userId != null) appendRecords(userId, from, to, items);
        return items;
    }

    /** 本人「记一笔」记录:按区间并入聚合,kind=RECORD,时间取记录的时分 */
    private void appendRecords(Long userId, LocalDate from, LocalDate to, List<Map<String, Object>> items) {
        for (ScheduleRecord r : recordMapper.selectRange(userId, from.atStartOfDay(), to.plusDays(1).atStartOfDay(), null)) {
            items.add(recordItem(r));
        }
    }

    /** 清单「记一笔」分类:本人全部记录(按时间倒序),不受月份限制 */
    private void appendAllRecords(Long userId, List<Map<String, Object>> items) {
        for (ScheduleRecord r : recordMapper.selectAllByUser(userId)) {
            items.add(recordItem(r));
        }
    }

    private Map<String, Object> recordItem(ScheduleRecord r) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", "RECORD");
        item.put("id", r.getId());
        item.put("title", r.getItemName());
        item.put("date", r.getRecordedAt().toLocalDate().toString());
        item.put("time", formatTime(r.getRecordedAt().toLocalTime()));
        item.put("repeat", DictConst.REPEAT_ONCE);
        item.put("calendar", DictConst.CALENDAR_SOLAR);
        item.put("done", false);
        item.put("doneToday", false);
        item.put("readOnly", false);
        item.put("itemKey", r.getItemKey());
        return item;
    }

    /**
     * 只读来源(贷款还款日/理财到期/食材到期):遍历实现列表逐个摊平。
     * 新增来源只加一个 ScheduleSourceProvider 实现,聚合主逻辑不动;不可用(无权限/未登录)时整段跳过。
     */
    private void appendReadOnlySources(Long familyId, LocalDate from, LocalDate to, List<Map<String, Object>> items) {
        for (ScheduleSourceProvider provider : sourceProviders) {
            if (!provider.available(familyId)) continue;
            provider.append(familyId, from, to, items);
        }
    }

    /**
     * 纪念日:按 AnniversaryDate 展开到区间内的每年发生日(阳历/农历同一套口径);
     * 亲友圈分享给本家庭的纪念日一并展开,带 readOnly 与来源家庭(只读)。
     */
    private void appendAnniversaries(Long familyId, LocalDate from, LocalDate to, List<Map<String, Object>> items,
                                     boolean includeShared) {
        LocalDate today = LocalDate.now();
        for (Map<String, Object> a : anniversaryService.list(familyId, includeShared)) {
            String recurring = (String) a.get("recurring");
            if (!DictConst.RECUR_YEARLY.equals(recurring) && !DictConst.RECUR_MONTHLY.equals(recurring)) continue;
            String calendar = (String) a.get("calendar");
            Integer month = intValue(a.get("month"));
            Integer day = intValue(a.get("day"));
            Integer isLeap = intValue(a.get("isLeap"));
            LocalDate cursor = from;
            while (!cursor.isAfter(to)) {
                LocalDate occurrence = AnniversaryDate.nextOccurrence(calendar, recurring, month, day, isLeap, cursor);
                if (occurrence == null || occurrence.isAfter(to)) break;
                items.add(anniversaryItem(a, occurrence, today));
                cursor = occurrence.plusDays(1);
            }
        }
    }

    /** 分类口径:每条纪念日只取今天以后最近一次发生日,不按月份截断 */
    private void appendAllAnniversaries(Long familyId, LocalDate today, List<Map<String, Object>> items,
                                        boolean includeShared) {
        for (Map<String, Object> a : anniversaryService.list(familyId, includeShared)) {
            String recurring = (String) a.get("recurring");
            if (!DictConst.RECUR_YEARLY.equals(recurring) && !DictConst.RECUR_MONTHLY.equals(recurring)) continue;
            LocalDate occurrence = AnniversaryDate.nextOccurrence((String) a.get("calendar"), recurring,
                    intValue(a.get("month")), intValue(a.get("day")), intValue(a.get("isLeap")), today);
            if (occurrence == null) continue;
            items.add(anniversaryItem(a, occurrence, today));
        }
    }

    private Map<String, Object> anniversaryItem(Map<String, Object> a, LocalDate occurrence, LocalDate today) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", "ANNIVERSARY");
        item.put("id", a.get("id"));
        item.put("title", a.get("name"));
        item.put("date", occurrence.toString());
        item.put("time", null);
        item.put("days", (int) ChronoUnit.DAYS.between(today, occurrence));
        item.put("calendar", a.get("calendar"));
        item.put("members", a.getOrDefault("memberNames", List.of()));
        if (Boolean.TRUE.equals(a.get("readOnly"))) {
            item.put("readOnly", true);
            item.put("shared", true);
            item.put("sharedFrom", a.get("sharedFrom"));
        }
        return item;
    }

    /** 家庭提醒 + 亲友圈分享给本家庭的提醒(一次查询,来源家庭映射一并带回) */
    private record ReminderScope(List<Reminder> reminders, Map<Long, Map<String, Object>> sharedSources) {
    }

    private ReminderScope loadReminderScope(Long familyId, boolean includeShared) {
        List<Reminder> reminders = new ArrayList<>(reminderMapper.selectList(new LambdaQueryWrapper<Reminder>()
                .eq(Reminder::getFamilyId, familyId)));
        Map<Long, Map<String, Object>> sharedSources = Map.of();
        if (includeShared) {
            List<Long> sharedIds = audienceService.sharedIds(ContentKind.REMINDER, familyId);
            if (!sharedIds.isEmpty()) {
                sharedSources = audienceService.sharedSources(ContentKind.REMINDER, sharedIds, familyId);
                reminders.addAll(reminderMapper.selectBatchIds(sharedIds));
            }
        }
        return new ReminderScope(reminders, sharedSources);
    }

    /**
     * 提醒与每日任务:一次性未完成的按当天落一个,循环事项逐日判定。
     * 计划托管的提醒(planId 非空)跳过:同一天的计划项已带提醒时刻,避免一条日程出现两次。
     * includeShared=true 时并入亲友圈分享给本家庭的提醒,只读(完成态跟所属家庭走,本家庭不能勾)。
     */
    private void appendReminders(Long familyId, LocalDate from, LocalDate to, List<Map<String, Object>> items,
                                 boolean includeShared) {
        ReminderScope scope = loadReminderScope(familyId, includeShared);
        List<Reminder> reminders = scope.reminders();
        Map<Long, Map<String, Object>> sharedSources = scope.sharedSources();
        if (reminders.isEmpty()) return;
        List<Long> recurringIds = new ArrayList<>();
        for (Reminder r : reminders) {
            if (ReminderService.isRecurring(r)) recurringIds.add(r.getId());
        }
        Set<String> checked = checkedKeys(recurringIds, from, to);
        LocalDate today = LocalDate.now();
        for (Reminder r : reminders) {
            if (r.getPlanId() != null) continue;
            boolean shared = !familyId.equals(r.getFamilyId());
            boolean recurring = ReminderService.isRecurring(r);
            if (!recurring && r.getDone() != null && r.getDone() == 1) continue;
            String kind = recurring ? "TASK" : "REMINDER";
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                if (!RepeatSchedule.dueToday(r.getRepeatType(), r.getRemindDate(), d,
                        r.getCalendar(), r.getLunarMonth(), r.getLunarDay(), r.getIsLeap())) continue;
                boolean done = recurring && checked.contains(r.getId() + "|" + d);
                items.add(reminderItem(r, d, kind, done, shared, sharedSources, today));
            }
        }
    }

    private Map<String, Object> reminderItem(Reminder r, LocalDate date, String kind, boolean done, boolean shared,
                                             Map<Long, Map<String, Object>> sharedSources, LocalDate today) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", kind);
        item.put("id", r.getId());
        item.put("title", r.getTitle());
        item.put("date", date.toString());
        item.put("time", formatTime(r.getRemindTime()));
        item.put("repeat", r.getRepeatType());
        item.put("calendar", r.getCalendar());
        item.put("lunarMonth", r.getLunarMonth());
        item.put("lunarDay", r.getLunarDay());
        item.put("isLeap", r.getIsLeap());
        item.put("done", done);
        item.put("doneToday", done && date.equals(today));
        // 应用内提醒开关:原生闹钟注册端据此跳过「只勾了邮箱」的提醒
        item.put("appNotify", NotifyChannels.appEnabled(r.getNotifyChannels()));
        if (shared) {
            item.put("readOnly", true);
            item.put("shared", true);
            item.put("sharedFrom", sharedSources.get(r.getId()));
        }
        return item;
    }

    /** 清单「提醒」分类:全部一次性提醒(含已完成、历史日期),按原定日期落位 */
    private void appendAllOneOffReminders(Long familyId, List<Map<String, Object>> items, boolean includeShared) {
        ReminderScope scope = loadReminderScope(familyId, includeShared);
        LocalDate today = LocalDate.now();
        for (Reminder r : scope.reminders()) {
            if (r.getPlanId() != null || ReminderService.isRecurring(r) || r.getRemindDate() == null) continue;
            boolean shared = !familyId.equals(r.getFamilyId());
            boolean done = r.getDone() != null && r.getDone() == 1;
            items.add(reminderItem(r, r.getRemindDate(), "REMINDER", done, shared, scope.sharedSources(), today));
        }
    }

    /** 清单「每日任务」分类:每条循环提醒只取最近一次到期日,带当日完成态 */
    private void appendAllRecurringReminders(Long familyId, LocalDate today, List<Map<String, Object>> items,
                                             boolean includeShared) {
        ReminderScope scope = loadReminderScope(familyId, includeShared);
        if (scope.reminders().isEmpty()) return;
        List<Reminder> recurring = new ArrayList<>();
        List<Long> recurringIds = new ArrayList<>();
        Map<Long, LocalDate> nextDates = new HashMap<>();
        LocalDate maxDate = today;
        for (Reminder r : scope.reminders()) {
            if (r.getPlanId() != null || !ReminderService.isRecurring(r)) continue;
            LocalDate next = nextRecurringDate(r, today);
            if (next == null) continue;
            recurring.add(r);
            recurringIds.add(r.getId());
            nextDates.put(r.getId(), next);
            if (next.isAfter(maxDate)) maxDate = next;
        }
        if (recurring.isEmpty()) return;
        Set<String> checked = checkedKeys(recurringIds, today, maxDate);
        for (Reminder r : recurring) {
            LocalDate d = nextDates.get(r.getId());
            boolean shared = !familyId.equals(r.getFamilyId());
            boolean done = checked.contains(r.getId() + "|" + d);
            items.add(reminderItem(r, d, "TASK", done, shared, scope.sharedSources(), today));
        }
    }

    /** 循环提醒下一次到期日:沿用 RepeatSchedule/AnniversaryDate 的既有口径 */
    private static LocalDate nextRecurringDate(Reminder r, LocalDate today) {
        if (r.getRemindDate() == null || today == null) return null;
        String repeat = r.getRepeatType();
        if (DictConst.REPEAT_DAILY.equals(repeat)) return today;
        if (DictConst.REPEAT_YEARLY.equals(repeat)) {
            boolean lunar = DictConst.CALENDAR_LUNAR.equalsIgnoreCase(r.getCalendar());
            Integer month = lunar ? r.getLunarMonth() : r.getRemindDate().getMonthValue();
            Integer day = lunar ? r.getLunarDay() : r.getRemindDate().getDayOfMonth();
            return AnniversaryDate.nextOccurrence(r.getCalendar(), month, day, r.getIsLeap(), today);
        }
        int maxOffset = DictConst.REPEAT_MONTHLY.equals(repeat) ? 100
                : DictConst.REPEAT_WEEKLY.equals(repeat) ? 7 : 0;
        for (int i = 0; i <= maxOffset; i++) {
            LocalDate d = today.plusDays(i);
            if (RepeatSchedule.dueToday(repeat, r.getRemindDate(), d,
                    r.getCalendar(), r.getLunarMonth(), r.getLunarDay(), r.getIsLeap())) return d;
        }
        return null;
    }

    /** 计划(按目标日)与计划子任务(按截止日);计划已取消的不出现 */
    private void appendPlans(Long familyId, LocalDate from, LocalDate to, List<Map<String, Object>> items) {
        List<FamilyPlan> plans = activePlans(familyId);
        if (plans.isEmpty()) return;
        List<Long> planIds = new ArrayList<>();
        for (FamilyPlan p : plans) planIds.add(p.getId());
        Map<Long, String> remindTimes = planRemindTimes(planIds);
        for (FamilyPlan p : plans) {
            LocalDate target = p.getTargetDate();
            if (target == null || target.isBefore(from) || target.isAfter(to)) continue;
            items.add(planItem(p, remindTimes.get(p.getId())));
        }
        // 子任务一次 in 查询,不按计划逐条查
        for (PlanTask t : planTaskMapper.selectList(new LambdaQueryWrapper<PlanTask>()
                .in(PlanTask::getPlanId, planIds)
                .between(PlanTask::getDueDate, from, to))) {
            items.add(planTaskItem(t));
        }
    }

    private List<FamilyPlan> activePlans(Long familyId) {
        return planMapper.selectList(new LambdaQueryWrapper<FamilyPlan>()
                .eq(FamilyPlan::getFamilyId, familyId)
                .ne(FamilyPlan::getStatus, DictConst.PLAN_CANCELLED));
    }

    private Map<String, Object> planItem(FamilyPlan p, String remindTime) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", "PLAN");
        item.put("id", p.getId());
        item.put("title", p.getTitle());
        item.put("date", p.getTargetDate().toString());
        item.put("time", remindTime);
        item.put("status", p.getStatus());
        item.put("calendar", p.getCalendar() == null ? DictConst.CALENDAR_SOLAR : p.getCalendar());
        item.put("lunarMonth", p.getLunarMonth());
        item.put("lunarDay", p.getLunarDay());
        item.put("isLeap", p.getIsLeap());
        return item;
    }

    private Map<String, Object> planTaskItem(PlanTask t) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", "PLAN_TASK");
        item.put("id", t.getId());
        item.put("planId", t.getPlanId());
        item.put("title", t.getTitle());
        item.put("date", t.getDueDate().toString());
        item.put("time", null);
        item.put("done", t.getDone() != null && t.getDone() == 1);
        return item;
    }

    /** 清单「事项」分类:全部未取消且有目标日的计划,不按月份截断 */
    private void appendAllDatedPlans(Long familyId, List<Map<String, Object>> items) {
        List<FamilyPlan> plans = activePlans(familyId);
        if (plans.isEmpty()) return;
        List<Long> planIds = new ArrayList<>();
        for (FamilyPlan p : plans) planIds.add(p.getId());
        Map<Long, String> remindTimes = planRemindTimes(planIds);
        for (FamilyPlan p : plans) {
            if (p.getTargetDate() == null) continue;
            items.add(planItem(p, remindTimes.get(p.getId())));
        }
    }

    /** 清单「计划」分类:全部未取消计划下带截止日的子任务;无截止日的仍走待安排段 */
    private void appendAllDatedPlanTasks(Long familyId, List<Map<String, Object>> items) {
        List<FamilyPlan> plans = activePlans(familyId);
        if (plans.isEmpty()) return;
        List<Long> planIds = new ArrayList<>();
        for (FamilyPlan p : plans) planIds.add(p.getId());
        for (PlanTask t : planTaskMapper.selectList(new LambdaQueryWrapper<PlanTask>()
                .in(PlanTask::getPlanId, planIds)
                .isNotNull(PlanTask::getDueDate))) {
            if (t.getDueDate() == null) continue;
            items.add(planTaskItem(t));
        }
    }

    /** 批量取计划关联提醒的时刻(一次查询,同一天多条取最早) */
    private Map<Long, String> planRemindTimes(List<Long> planIds) {
        Map<Long, LocalTime> times = new HashMap<>();
        for (Reminder r : reminderMapper.selectList(new LambdaQueryWrapper<Reminder>()
                .in(Reminder::getPlanId, planIds)
                .orderByAsc(Reminder::getRemindTime))) {
            times.putIfAbsent(r.getPlanId(), r.getRemindTime());
        }
        Map<Long, String> map = new HashMap<>();
        times.forEach((planId, time) -> map.put(planId, formatTime(time)));
        return map;
    }

    /** 循环提醒在区间内的完成记录,键=提醒ID|日期(一次查询) */
    private Set<String> checkedKeys(List<Long> reminderIds, LocalDate from, LocalDate to) {
        if (reminderIds.isEmpty()) return Set.of();
        Set<String> keys = new HashSet<>();
        for (ReminderCheck c : reminderCheckMapper.selectList(new LambdaQueryWrapper<ReminderCheck>()
                .in(ReminderCheck::getReminderId, reminderIds)
                .between(ReminderCheck::getCheckDate, from, to))) {
            keys.add(c.getReminderId() + "|" + c.getCheckDate());
        }
        return keys;
    }

    /** 当日排序:有时刻的按时刻升序在前;全天事项依次为纪念日 / 计划 / 子任务 / 只读来源,同组按 id */
    private static void sortDay(List<Map<String, Object>> items) {
        items.sort(Comparator
                .comparing((Map<String, Object> m) -> (String) m.get("time"), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(m -> kindRank((String) m.get("kind")))
                .thenComparing(m -> (Long) m.get("id")));
    }

    private static int kindRank(String kind) {
        return switch (kind == null ? "" : kind) {
            case "ANNIVERSARY" -> 0;
            case "PLAN" -> 1;
            case "PLAN_TASK" -> 2;
            case "LOAN" -> 3;
            case "FINANCE" -> 4;
            case "ITEM_EXPIRY" -> 5;
            case "RECORD" -> 6;
            default -> 7;
        };
    }

    private static boolean isRecurringRepeat(String repeat) {
        return repeat != null && !DictConst.REPEAT_ONCE.equals(repeat);
    }

    private static String formatTime(LocalTime time) {
        return time == null ? null : time.format(TIME_FORMAT);
    }

    private static Integer intValue(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    /** 区间必填、顺序合法、最多 maxDays 天(月历 62、闹钟 92) */
    private static void validateRange(LocalDate from, LocalDate to, int maxDays) {
        if (from == null || to == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择开始与结束日期");
        }
        if (to.isBefore(from)) {
            throw new BizException(ResultCode.BAD_REQUEST, "结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) {
            throw new BizException(ResultCode.BAD_REQUEST, "查询范围最多 " + maxDays + " 天");
        }
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        validateRange(from, to, MAX_RANGE_DAYS);
    }
}
