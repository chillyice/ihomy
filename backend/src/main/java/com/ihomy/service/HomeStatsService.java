package com.ihomy.service;

import cn.hutool.core.date.ChineseDate;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.AnniversaryDate;
import com.ihomy.common.DictConst;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.ContentAudience;
import com.ihomy.entity.FamilyAnniversaryMember;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.ContentAudienceMapper;
import com.ihomy.mapper.FamilyAnniversaryMemberMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.service.access.ContentKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 首页统计:家庭成员数 + 最近纪念日倒计时。
 * 农历转公历基于 Hutool ChineseDate(注意其 getGregorianMonth() 为 0-based,需 +1)。
 * 亲友圈分享来的纪念日只对登录成员计入(游客看公开家庭时不混入别人家的数据)。
 */
@Service
@RequiredArgsConstructor
public class HomeStatsService {

    private static final int EVENT_LIMIT = 3;

    private final SysUserMapper sysUserMapper;
    private final AnniversaryMapper anniversaryMapper;
    private final FamilyAnniversaryMemberMapper anniversaryMemberMapper;
    private final ContentAudienceMapper audienceMapper;

    /** 组装首页统计:成员数 + 未来 3 个纪念日(按剩余天数排序)+ 今日纪念日(无则 null) */
    public Map<String, Object> getStats(Long familyId) {
        return getStats(familyId, false);
    }

    /**
     * @param includeShared 是否并入「别人家分享给我家」的纪念日;仅登录成员视图传 true,
     *                      游客/公开家庭缓存视图传 false(分享是家庭内部数据)
     */
    public Map<String, Object> getStats(Long familyId, boolean includeShared) {
        Map<String, Object> stats = new HashMap<>();
        stats.put("memberCount", countMembers(familyId));
        // 一次查询 family_anniversary 同表数据,todayEvent + upcomingEvents 共用
        if (familyId != null) {
            List<Anniversary> all = new ArrayList<>(ownAnniversaries(familyId));
            Map<Long, Map<String, Object>> sharedSources =
                    includeShared ? mergeSharedAnniversaries(familyId, all) : Map.of();
            Set<Long> linkedIds = linkedAnniversaryIds(all);
            stats.put("todayEvent", todayEvent(all, linkedIds, sharedSources));
            stats.put("upcomingEvents", upcomingEvents(all, linkedIds, sharedSources));
        } else {
            stats.put("todayEvent", null);
            stats.put("upcomingEvents", new ArrayList<>());
        }
        return stats;
    }

    private List<Anniversary> ownAnniversaries(Long familyId) {
        LambdaQueryWrapper<Anniversary> qw = new LambdaQueryWrapper<>();
        qw.eq(Anniversary::getFamilyId, familyId);
        return anniversaryMapper.selectList(qw);
    }

    /** 把分享给我家的纪念日并入列表,返回 contentId → 来源家庭(家庭名/圈内称呼)映射 */
    private Map<Long, Map<String, Object>> mergeSharedAnniversaries(Long familyId, List<Anniversary> all) {
        List<ContentAudience> rows = audienceMapper.selectList(new LambdaQueryWrapper<ContentAudience>()
                .eq(ContentAudience::getContentType, ContentKind.ANNIVERSARY.code())
                .eq(ContentAudience::getTargetType, DictConst.AUDIENCE_FAMILY)
                .eq(ContentAudience::getTargetId, familyId)
                .ne(ContentAudience::getOwnerFamilyId, familyId));
        List<Long> ids = rows.stream().map(ContentAudience::getContentId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        List<Anniversary> shared = anniversaryMapper.selectBatchIds(ids);
        if (shared == null || shared.isEmpty()) return Map.of();
        all.addAll(shared);
        Map<Long, Map<String, Object>> sources = new LinkedHashMap<>();
        for (Map<String, Object> m : audienceMapper.selectSharedSources(
                ContentKind.ANNIVERSARY.code(), familyId, ids)) {
            sources.put(((Number) m.get("contentId")).longValue(), m);
        }
        return sources;
    }

    /** 有关联成员的纪念日ID集合(一次查询,避免逐条判断);关联成员即视为生日/成员纪念日 */
    private Set<Long> linkedAnniversaryIds(List<Anniversary> anniversaries) {
        Set<Long> linked = new HashSet<>();
        if (anniversaries == null || anniversaries.isEmpty()) return linked;
        List<Long> ids = new ArrayList<>(anniversaries.size());
        for (Anniversary a : anniversaries) ids.add(a.getId());
        for (FamilyAnniversaryMember rel : anniversaryMemberMapper.selectList(
                new LambdaQueryWrapper<FamilyAnniversaryMember>()
                        .select(FamilyAnniversaryMember::getAnniversaryId)
                        .in(FamilyAnniversaryMember::getAnniversaryId, ids))) {
            linked.add(rel.getAnniversaryId());
        }
        return linked;
    }

    /** 今天(阳历/农历均可)是否有纪念日:有则返回 {name, type: birthday|anniversary, id, readOnly, sharedFrom} */
    private Map<String, Object> todayEvent(List<Anniversary> anniversaries, Set<Long> linkedIds,
                                           Map<Long, Map<String, Object>> sharedSources) {
        if (anniversaries == null || anniversaries.isEmpty()) return null;
        LocalDate today = LocalDate.now();
        for (Anniversary a : anniversaries) {
            if (isOn(a, today)) {
                Map<String, Object> e = new HashMap<>();
                e.put("id", a.getId());
                e.put("name", a.getName());
                e.put("type", linkedIds.contains(a.getId()) ? "birthday" : "anniversary");
                decorateShared(e, a, sharedSources);
                return e;
            }
        }
        return null;
    }

    /** 分享来的条目补只读标记与来源(前端角标),自家条目不写这两个字段 */
    private void decorateShared(Map<String, Object> event, Anniversary a,
                                Map<Long, Map<String, Object>> sharedSources) {
        Map<String, Object> source = sharedSources.get(a.getId());
        if (source == null) return;
        event.put("readOnly", true);
        event.put("sharedFrom", source);
    }

    /** 判断纪念日是否落在指定公历日:每年/每月与首页倒计时、日程展开共用 AnniversaryDate 口径 */
    private boolean isOn(Anniversary a, LocalDate date) {
        if (a.getMonth() == null || a.getDay() == null) return false;
        String recurring = a.getRecurring();
        if (DictConst.RECUR_YEARLY.equals(recurring) || DictConst.RECUR_MONTHLY.equals(recurring)) {
            return date.equals(AnniversaryDate.nextOccurrence(a.getCalendar(), recurring, a.getMonth(), a.getDay(),
                    a.getIsLeap(), date));
        }
        // 旧一次性纪念日:保留按月日匹配的历史口径
        if ("lunar".equalsIgnoreCase(a.getCalendar())) {
            boolean leap = a.getIsLeap() != null && a.getIsLeap() == 1;
            try {
                ChineseDate cd = new ChineseDate(date.getYear(), a.getMonth(), a.getDay(), leap);
                return cd.getGregorianYear() == date.getYear()
                        && cd.getGregorianMonth() + 1 == date.getMonthValue()
                        && cd.getGregorianDay() == date.getDayOfMonth();
            } catch (Exception ex) {
                return false;
            }
        }
        return a.getMonth() == date.getMonthValue() && a.getDay() == date.getDayOfMonth();
    }

    /** 有效(未禁用)成员数:按角色绑定计数,含第二家庭成员 */
    private long countMembers(Long familyId) {
        if (familyId == null) return 0;
        return sysUserMapper.countActiveMembers(familyId);
    }

    /** 本家庭未来最近的纪念日(最多 limit 条):首页统计与今日页签共用这一份口径(含分享来的) */
    public List<Map<String, Object>> upcomingEvents(Long familyId, int limit) {
        if (familyId == null) return new ArrayList<>();
        List<Anniversary> all = new ArrayList<>(ownAnniversaries(familyId));
        Map<Long, Map<String, Object>> sharedSources = mergeSharedAnniversaries(familyId, all);
        return upcomingEvents(all, linkedAnniversaryIds(all), sharedSources, limit);
    }

    /** 计算每年重复纪念日的下一次日期与剩余天数,关联成员记为生日类型 */
    private List<Map<String, Object>> upcomingEvents(List<Anniversary> anniversaries, Set<Long> linkedIds,
                                                     Map<Long, Map<String, Object>> sharedSources) {
        return upcomingEvents(anniversaries, linkedIds, sharedSources, EVENT_LIMIT);
    }

    private List<Map<String, Object>> upcomingEvents(List<Anniversary> anniversaries, Set<Long> linkedIds,
                                                     Map<Long, Map<String, Object>> sharedSources, int limit) {
        List<Map<String, Object>> events = new ArrayList<>();
        if (anniversaries == null || anniversaries.isEmpty()) return events;
        LocalDate today = LocalDate.now();
        for (Anniversary a : anniversaries) {
            if (!DictConst.RECUR_YEARLY.equals(a.getRecurring()) && !DictConst.RECUR_MONTHLY.equals(a.getRecurring()))
                continue;
            LocalDate next = AnniversaryDate.nextOccurrence(a.getCalendar(), a.getRecurring(), a.getMonth(),
                    a.getDay(), a.getIsLeap(), today);
            if (next == null) continue;
            Map<String, Object> e = new HashMap<>();
            e.put("id", a.getId());
            e.put("type", linkedIds.contains(a.getId()) ? "birthday" : "anniversary");
            e.put("label", a.getName());
            e.put("calendar", a.getCalendar());
            e.put("date", next.toString());
            e.put("days", (int) ChronoUnit.DAYS.between(today, next));
            decorateShared(e, a, sharedSources);
            events.add(e);
        }

        events.sort(Comparator.comparingInt(e -> (int) e.get("days")));
        return events.size() > limit ? new ArrayList<>(events.subList(0, limit)) : events;
    }
}
