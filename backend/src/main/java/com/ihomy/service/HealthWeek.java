package com.ihomy.service;

import com.ihomy.entity.FamilyHealthSample;
import com.ihomy.entity.FamilyHealthSleep;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 七日卡片只用同一天的一个来源。来源应用标识仅用于内存分组，不进入返回值。 */
final class HealthWeek {
    private HealthWeek() {}

    record Day(double value, String source, int sources) {}

    private record Entry(double value, String source, long id) {}

    private static String key(String app, String source) {
        return app == null || app.isBlank() ? Objects.toString(source, "OTHER") : app;
    }

    /** 同来源的午睡与夜睡保留。多来源按该日合计最长者，等长时以记录 ID 决定。 */
    static Map<LocalDate, Day> sleep(List<FamilyHealthSleep> rows) {
        Map<LocalDate, Map<String, Entry>> days = new HashMap<>();
        for (FamilyHealthSleep row : rows) {
            if (row.getTotalMin() == null || row.getSleepDate() == null) continue;
            var entry = new Entry(row.getTotalMin(), row.getSource(), Objects.requireNonNullElse(row.getId(), 0L));
            days.computeIfAbsent(row.getSleepDate(), ignored -> new HashMap<>())
                    .merge(key(row.getSourceApp(), row.getSource()), entry,
                            (a, b) -> new Entry(a.value + b.value, a.id > b.id ? a.source : b.source, Math.max(a.id, b.id)));
        }
        return select(days, Comparator.comparingDouble(Entry::value).thenComparingLong(Entry::id));
    }

    /** 日聚合行已含设备合并值。使用最新入库行，避免数据库返回顺序左右结果。 */
    static Map<LocalDate, Day> activity(List<FamilyHealthSample> rows) {
        Map<LocalDate, Map<String, Entry>> days = new HashMap<>();
        for (FamilyHealthSample row : rows) {
            if (row.getValueNum() == null || row.getStartTime() == null) continue;
            var entry = new Entry(row.getValueNum().doubleValue(), row.getSource(), Objects.requireNonNullElse(row.getId(), 0L));
            days.computeIfAbsent(row.getStartTime().toLocalDate(), ignored -> new HashMap<>())
                    .merge(key(row.getSourceApp(), row.getSource()), entry, (a, b) -> a.id > b.id ? a : b);
        }
        return select(days, Comparator.comparingLong(Entry::id));
    }

    private static Map<LocalDate, Day> select(Map<LocalDate, Map<String, Entry>> days, Comparator<Entry> order) {
        Map<LocalDate, Day> result = new HashMap<>();
        days.forEach((date, sources) -> {
            Entry best = sources.values().stream().max(order).orElseThrow();
            result.put(date, new Day(best.value, best.source, sources.size()));
        });
        return result;
    }
}
