package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ScheduleRecordDTO;
import com.ihomy.entity.ScheduleRecord;
import com.ihomy.mapper.ScheduleRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 日程「记一笔」业务(个人私有,本人独占):
 * 点一下预设事件就在当前时间记一条;支持幂等键 + 2 秒同事件防抖,避免双击/重试重复落库;
 * 撤回即物理删除;报表按区间给出次数、活跃天数、每日补零趋势、事件汇总与明细。
 * 所有读写都只认当前登录人的 userId,他人记录一律 NOT_FOUND。
 */
@Service
@RequiredArgsConstructor
public class ScheduleRecordService {

    private static final int MAX_NAME_LENGTH = 50;
    private static final int MAX_ITEM_KEY_LENGTH = 64;
    private static final int MAX_CLIENT_KEY_LENGTH = 64;
    /** 服务端防抖窗口:同用户同事件 2 秒内只保留一条(前端还有按钮锁兜底) */
    private static final int DEDUPE_WINDOW_SECONDS = 2;
    /** 查询/报表区间上限(含首尾) */
    private static final int MAX_RANGE_DAYS = 366;
    /** 未传区间时默认看最近 7 天 */
    private static final int DEFAULT_RANGE_DAYS = 7;

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ScheduleRecordMapper recordMapper;

    /**
     * 先按 clientKey 幂等，再按事件的发生时间防重。实时记录保留 2 秒防抖，
     * 补记只匹配同一秒，允许连续补记不同时间。只有真正新增时才能提供撤回操作。
     * 并发同 clientKey 触发唯一键冲突时回查并返回已有记录。
     */
    public Map<String, Object> create(Long userId, Long familyId, ScheduleRecordDTO dto, String clientKey) {
        if (userId == null) throw new BizException(ResultCode.UNAUTHORIZED);
        if (dto == null) throw new BizException(ResultCode.BAD_REQUEST, "缺少记录内容");
        String itemName = trimToNull(dto.getItemName());
        if (itemName == null) throw new BizException(ResultCode.BAD_REQUEST, "请填写记录名称");
        if (itemName.length() > MAX_NAME_LENGTH) {
            throw new BizException(ResultCode.BAD_REQUEST, "记录名称不能超过 " + MAX_NAME_LENGTH + " 个字");
        }
        String itemKey = trimToNull(dto.getItemKey());
        if (itemKey == null) throw new BizException(ResultCode.BAD_REQUEST, "缺少事件标识");
        if (itemKey.length() > MAX_ITEM_KEY_LENGTH) {
            throw new BizException(ResultCode.BAD_REQUEST, "事件标识过长");
        }
        String key = trimToNull(clientKey);
        if (key != null && key.length() > MAX_CLIENT_KEY_LENGTH) {
            throw new BizException(ResultCode.BAD_REQUEST, "幂等键过长");
        }
        if (key != null) {
            ScheduleRecord existing = recordMapper.findByClientKey(userId, key);
            if (existing != null) return createView(existing, false);
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        boolean backfill = dto.getRecordedAt() != null;
        LocalDateTime recordedAt = backfill ? validateTime(dto.getRecordedAt(), now) : now;
        ScheduleRecord recent = recordMapper.findLatestByItemBetween(userId, itemKey,
                backfill ? recordedAt : now.minusSeconds(DEDUPE_WINDOW_SECONDS), recordedAt);
        if (recent != null) return createView(recent, false);

        ScheduleRecord record = new ScheduleRecord();
        record.setUserId(userId);
        record.setFamilyId(familyId);
        record.setItemKey(itemKey);
        record.setItemName(itemName);
        record.setRecordedAt(recordedAt);
        record.setClientKey(key);
        record.setCreatedAt(now);
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            ScheduleRecord existing = key == null ? null : recordMapper.findByClientKey(userId, key);
            if (existing != null) return createView(existing, false);
            throw e;
        }
        return createView(record, true);
    }

    private Map<String, Object> createView(ScheduleRecord record, boolean created) {
        Map<String, Object> result = view(record);
        result.put("created", created);
        return result;
    }

    private LocalDateTime validateTime(LocalDateTime value, LocalDateTime now) {
        if (value == null) throw new BizException(ResultCode.BAD_REQUEST, "请选择记录时间");
        if (value.getYear() < 1000) throw new BizException(ResultCode.BAD_REQUEST, "记录时间超出范围");
        LocalDateTime at = value.withNano(0);
        if (at.isAfter(now)) throw new BizException(ResultCode.BAD_REQUEST, "记录时间不能晚于当前时间");
        return at;
    }

    /** 修改记录时间(只改时间;必须属于本人;不能晚于当前时间) */
    public Map<String, Object> updateTime(Long userId, Long id, LocalDateTime recordedAt) {
        if (id == null) throw new BizException(ResultCode.BAD_REQUEST, "缺少记录ID");
        LocalDateTime normalized = validateTime(recordedAt, LocalDateTime.now());
        ScheduleRecord record = recordMapper.selectOwned(id, userId);
        if (record == null) throw new BizException(ResultCode.NOT_FOUND);
        recordMapper.updateRecordedAt(id, userId, normalized);
        record.setRecordedAt(normalized);
        return view(record);
    }

    /** 删除记录(撤回):本人记录物理删除,他人/不存在一律 NOT_FOUND */
    public void delete(Long userId, Long id) {
        if (id == null) throw new BizException(ResultCode.BAD_REQUEST, "缺少记录ID");
        ScheduleRecord record = recordMapper.selectOwned(id, userId);
        if (record == null) throw new BizException(ResultCode.NOT_FOUND);
        recordMapper.deleteOwned(id, userId);
    }

    /** 本人区间记录明细(默认最近 7 天;可按事件过滤;按记录时间倒序) */
    public List<Map<String, Object>> list(Long userId, LocalDate from, LocalDate to, String itemKey) {
        Range range = resolveRange(from, to);
        String key = trimToNull(itemKey);
        List<ScheduleRecord> records = recordMapper.selectRange(
                userId, range.from().atStartOfDay(), range.to().plusDays(1).atStartOfDay(), key);
        List<Map<String, Object>> result = new ArrayList<>();
        for (ScheduleRecord record : records) result.add(view(record));
        return result;
    }

    /**
     * 报表:总次数、活跃天数、最近一次时间、每日补零趋势、事件汇总与明细。
     * 传 itemKey 时只统计该事件;事件汇总同样只含过滤后的记录(前端切回「全部」时刷新).
     */
    public Map<String, Object> report(Long userId, LocalDate from, LocalDate to, String itemKey) {
        Range range = resolveRange(from, to);
        String key = trimToNull(itemKey);
        List<ScheduleRecord> records = recordMapper.selectRange(
                userId, range.from().atStartOfDay(), range.to().plusDays(1).atStartOfDay(), key);

        Map<LocalDate, Integer> dayCounts = new LinkedHashMap<>();
        for (LocalDate d = range.from(); !d.isAfter(range.to()); d = d.plusDays(1)) dayCounts.put(d, 0);
        Map<String, ItemStat> itemStats = new LinkedHashMap<>();
        LocalDateTime last = null;
        for (ScheduleRecord record : records) {
            LocalDateTime at = record.getRecordedAt();
            LocalDate day = at.toLocalDate();
            if (dayCounts.containsKey(day)) dayCounts.put(day, dayCounts.get(day) + 1);
            if (last == null || at.isAfter(last)) last = at;
            ItemStat stat = itemStats.get(record.getItemKey());
            if (stat == null) {
                itemStats.put(record.getItemKey(),
                        new ItemStat(record.getItemKey(), record.getItemName(), 1, at));
            } else {
                stat.count++;
                if (stat.lastRecordedAt == null || at.isAfter(stat.lastRecordedAt)) {
                    stat.lastRecordedAt = at;
                    stat.itemName = record.getItemName();
                }
            }
        }

        List<Map<String, Object>> days = new ArrayList<>();
        int activeDays = 0;
        for (Map.Entry<LocalDate, Integer> entry : dayCounts.entrySet()) {
            if (entry.getValue() > 0) activeDays++;
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("date", entry.getKey().toString());
            day.put("count", entry.getValue());
            days.add(day);
        }

        List<ItemStat> sortedItems = new ArrayList<>(itemStats.values());
        sortedItems.sort(Comparator
                .comparingInt((ItemStat s) -> s.count).reversed()
                .thenComparing(s -> s.lastRecordedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(s -> s.itemKey));
        List<Map<String, Object>> items = new ArrayList<>();
        for (ItemStat stat : sortedItems) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("itemKey", stat.itemKey);
            item.put("itemName", stat.itemName);
            item.put("count", stat.count);
            item.put("lastRecordedAt", format(stat.lastRecordedAt));
            items.add(item);
        }

        List<Map<String, Object>> recordViews = new ArrayList<>();
        for (ScheduleRecord record : records) recordViews.add(view(record));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", range.from().toString());
        data.put("to", range.to().toString());
        data.put("total", records.size());
        data.put("activeDays", activeDays);
        data.put("lastRecordedAt", format(last));
        data.put("days", days);
        data.put("items", items);
        data.put("records", recordViews);
        return data;
    }

    private Map<String, Object> view(ScheduleRecord record) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", record.getId());
        m.put("itemKey", record.getItemKey());
        m.put("itemName", record.getItemName());
        m.put("recordedAt", format(record.getRecordedAt()));
        return m;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : TIME_FORMAT.format(time);
    }

    private static String trimToNull(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        return s.isEmpty() ? null : s;
    }

    private record Range(LocalDate from, LocalDate to) {
    }

    /** 报表事件汇总累加器:itemName 取最新一条记录的快照 */
    private static final class ItemStat {
        private final String itemKey;
        private String itemName;
        private int count;
        private LocalDateTime lastRecordedAt;

        private ItemStat(String itemKey, String itemName, int count, LocalDateTime lastRecordedAt) {
            this.itemKey = itemKey;
            this.itemName = itemName;
            this.count = count;
            this.lastRecordedAt = lastRecordedAt;
        }
    }

    /** 区间:都不传默认最近 7 天;只传一个按参数错误;最多 366 天 */
    private Range resolveRange(LocalDate from, LocalDate to) {
        LocalDate start = from;
        LocalDate end = to;
        if (start == null && end == null) {
            end = LocalDate.now();
            start = end.minusDays(DEFAULT_RANGE_DAYS - 1L);
        } else if (start == null || end == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "请同时选择开始与结束日期");
        }
        if (end.isBefore(start)) {
            throw new BizException(ResultCode.BAD_REQUEST, "结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_RANGE_DAYS) {
            throw new BizException(ResultCode.BAD_REQUEST, "查询范围最多 " + MAX_RANGE_DAYS + " 天");
        }
        return new Range(start, end);
    }
}
