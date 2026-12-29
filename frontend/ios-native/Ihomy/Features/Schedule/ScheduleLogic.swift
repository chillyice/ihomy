import Foundation
import SwiftUI

/// 日程页纯逻辑:月历补格、分类/筛选、排序、内容勾选、重复/纪念日日期、来源偏好。
/// 口径逐条对应 Web `utils/scheduleCalendar.js`、`scheduleType.js`、`scheduleList.js`、
/// `scheduleSource.js`、`scheduleContent.js`，不依赖 SwiftUI 状态。
enum ScheduleLogic {
    static let sourceOptions = ["PLAN_TASK", "LOAN", "FINANCE", "ITEM_EXPIRY", "DEVICE_CALENDAR"]
    static let readOnlySources = ["LOAN", "FINANCE", "ITEM_EXPIRY", "DEVICE_CALENDAR"]
    static let typeFilters = ["RECENT", "ANNIVERSARY", "REMINDER", "TASK", "ITEM", "PLAN", "RECORD"]

    // MARK: - 日期(UTC 月历网格 + 本地今天)

    private static var utcCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0) ?? .current
        calendar.locale = Locale(identifier: "en_US_POSIX")
        return calendar
    }

    private static var localCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .current
        calendar.locale = Locale(identifier: "en_US_POSIX")
        return calendar
    }

    static func pad2(_ value: Int) -> String { String(format: "%02d", value) }

    static func ymd(_ year: Int, _ month: Int, _ day: Int) -> String {
        "\(year)-\(pad2(month))-\(pad2(day))"
    }

    static func monthKey(_ year: Int, _ month: Int) -> String {
        "\(year)-\(pad2(month))"
    }

    static func parseUTC(_ iso: String) -> Date? {
        let parts = iso.prefix(10).split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        return utcCalendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12))
    }

    static func parseLocal(_ iso: String) -> Date? {
        let parts = iso.prefix(10).split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        return localCalendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12))
    }

    static func stringUTC(_ date: Date) -> String {
        let parts = utcCalendar.dateComponents([.year, .month, .day], from: date)
        return ymd(parts.year ?? 1970, parts.month ?? 1, parts.day ?? 1)
    }

    static func stringLocal(_ date: Date) -> String {
        let parts = localCalendar.dateComponents([.year, .month, .day], from: date)
        return ymd(parts.year ?? 1970, parts.month ?? 1, parts.day ?? 1)
    }

    static func todayString(_ now: Date = Date()) -> String { stringLocal(now) }

    static func isDateString(_ value: String?) -> Bool {
        guard let value, value.count == 10 else { return false }
        let parts = value.split(separator: "-")
        guard parts.count == 3, let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]),
              let date = parseUTC(value) else { return false }
        let comps = utcCalendar.dateComponents([.year, .month, .day], from: date)
        return comps.year == y && comps.month == m && comps.day == d
    }

    static func addDays(_ iso: String, _ days: Int) -> String {
        guard let date = parseUTC(iso) else { return iso }
        let next = utcCalendar.date(byAdding: .day, value: days, to: date) ?? date
        return stringUTC(next)
    }

    static func daysBetween(from: String, to: String) -> Int {
        guard let a = parseUTC(from), let b = parseUTC(to) else { return 0 }
        return utcCalendar.dateComponents([.day], from: a, to: b).day ?? 0
    }

    static func weekdayKey(_ iso: String) -> String {
        guard let date = parseUTC(iso) else { return "" }
        let jsDay = utcCalendar.component(.weekday, from: date) - 1 // 0=周日
        let keys = ["mon", "tue", "wed", "thu", "fri", "sat", "sun"]
        return keys[(jsDay + 6) % 7]
    }

    static func weekdayLabel(_ iso: String) -> String {
        let key = weekdayKey(iso)
        switch key {
        case "mon": return "周一"
        case "tue": return "周二"
        case "wed": return "周三"
        case "thu": return "周四"
        case "fri": return "周五"
        case "sat": return "周六"
        case "sun": return "周日"
        default: return ""
        }
    }

    static func monthGrid(year: Int, month: Int) -> [ScheduleCalendarCell] {
        guard let first = utcCalendar.date(from: DateComponents(year: year, month: month, day: 1, hour: 12)) else { return [] }
        let weekday = utcCalendar.component(.weekday, from: first) // 1=周日
        let offset = (weekday - 2 + 7) % 7 // 周一开头
        let start = utcCalendar.date(byAdding: .day, value: -offset, to: first) ?? first
        return (0..<42).compactMap { index in
            guard let date = utcCalendar.date(byAdding: .day, value: index, to: start) else { return nil }
            let comps = utcCalendar.dateComponents([.year, .month, .day, .weekday], from: date)
            let y = comps.year ?? year
            let m = comps.month ?? month
            let d = comps.day ?? 1
            return ScheduleCalendarCell(
                date: ymd(y, m, d),
                day: d,
                inMonth: y == year && m == month,
                weekday: comps.weekday ?? 1
            )
        }
    }

    static func monthRange(year: Int, month: Int) -> (from: String, to: String) {
        let grid = monthGrid(year: year, month: month)
        return (grid.first?.date ?? ymd(year, month, 1), grid.last?.date ?? ymd(year, month, 28))
    }

    static func shiftMonth(year: Int, month: Int, delta: Int) -> ScheduleMonthCursor {
        let total = year * 12 + (month - 1) + delta
        let nextYear = total / 12
        let nextMonth = total % 12 + 1
        return ScheduleMonthCursor(year: nextYear, month: nextMonth)
    }

    static func daysInMonth(year: Int, month: Int) -> Int {
        guard let date = utcCalendar.date(from: DateComponents(year: year, month: month, day: 1, hour: 12)),
              let range = utcCalendar.range(of: .day, in: .month, for: date) else { return 30 }
        return range.count
    }

    static func monthSpanRange(year: Int, month: Int, span: Int = 1) -> (from: String, to: String) {
        let count = max(1, span)
        let from = "\(monthKey(year, month))-01"
        let end = shiftMonth(year: year, month: month, delta: count - 1)
        let lastDay = daysInMonth(year: end.year, month: end.month)
        return (from, ymd(end.year, end.month, lastDay))
    }

    static func cursor(from date: Date = Date()) -> ScheduleMonthCursor {
        let comps = localCalendar.dateComponents([.year, .month], from: date)
        return ScheduleMonthCursor(year: comps.year ?? 2026, month: comps.month ?? 1)
    }

    static func shortDateLabel(_ iso: String, today: String = todayString()) -> String {
        if iso == today { return "今天" }
        if iso == addDays(today, 1) { return "明天" }
        let parts = iso.split(separator: "-")
        guard parts.count == 3 else { return iso }
        return "\(Int(parts[1]) ?? 0)-\(parts[2])"
    }

    // MARK: - 分类 / 筛选 / 排序

    static func classify(hasDate: Bool, repeatType: String?, remind: String?) -> String {
        if !hasDate { return "PLAN" }
        let recurring = !(repeatType ?? "NONE").isEmpty && repeatType != "NONE"
        if recurring { return remind == "ON_TIME" ? "TASK" : "ANNIVERSARY" }
        return remind == "ON_TIME" ? "REMINDER" : "ITEM"
    }

    static func type(of kind: String?) -> String {
        switch kind {
        case "ANNIVERSARY": return "ANNIVERSARY"
        case "REMINDER": return "REMINDER"
        case "TASK": return "TASK"
        case "PLAN": return "ITEM"
        case "PLAN_TASK": return "PLAN"
        case "RECORD": return "RECORD"
        default: return "ITEM"
        }
    }

    static func matchFilter(_ kind: String?, _ filter: String) -> Bool {
        if filter == "RECENT" || filter == "ALL" { return true }
        return type(of: kind) == filter
    }

    static func source(of item: ScheduleItem) -> String {
        if let source = item.source, !source.isEmpty { return source }
        return sourceOptions.contains(item.kind) ? item.kind : ""
    }

    static func isReadOnlySource(_ source: String?) -> Bool {
        guard let source else { return false }
        return readOnlySources.contains(source)
    }

    static func rank(_ kind: String?) -> Int {
        switch kind {
        case "ANNIVERSARY": return 0
        case "REMINDER": return 1
        case "TASK": return 2
        case "PLAN": return 3
        case "PLAN_TASK": return 4
        case "LOAN": return 5
        case "FINANCE": return 6
        case "ITEM_EXPIRY": return 7
        case "RECORD": return 8
        default: return 9
        }
    }

    static func sortEvents(_ items: [ScheduleItem]) -> [ScheduleItem] {
        items.sorted { a, b in
            let at = a.time ?? ""
            let bt = b.time ?? ""
            if at != bt {
                if at.isEmpty { return false }
                if bt.isEmpty { return true }
                return at < bt
            }
            let ra = rank(a.kind)
            let rb = rank(b.kind)
            if ra != rb { return ra < rb }
            return (a.rawId ?? 0) < (b.rawId ?? 0)
        }
    }

    static func weekCells(_ cells: [ScheduleCalendarCell], selected: String) -> [ScheduleCalendarCell] {
        guard let index = cells.firstIndex(where: { $0.date == selected }) else { return cells }
        return Array(cells.dropFirst(index / 7 * 7).prefix(7))
    }

    static func isExpiry(_ item: ScheduleItem) -> Bool {
        ["LOAN", "FINANCE", "ITEM_EXPIRY"].contains(source(of: item))
    }

    static func marksCalendar(_ item: ScheduleItem, prefs: [String: Bool]) -> Bool {
        prefs[source(of: item)] != false && item.kind != "RECORD" && !isExpiry(item) && !item.isDone
    }

    struct DaySections {
        var anniversaries: [ScheduleItem] = []
        var scheduled: [ScheduleItem] = []
        var expiring: [ScheduleItem] = []
        var completed: [ScheduleItem] = []
        var records: [ScheduleItem] = []
    }

    static func sections(_ items: [ScheduleItem], signedIn: Bool) -> DaySections {
        var result = DaySections()
        for item in sortEvents(items) {
            if item.kind == "RECORD" {
                if signedIn { result.records.append(item) }
            } else if item.kind == "ANNIVERSARY" { result.anniversaries.append(item) }
            else if isExpiry(item) { result.expiring.append(item) }
            else if item.isDone { result.completed.append(item) }
            else { result.scheduled.append(item) }
        }
        return result
    }

    static func buildList(days: [String: [ScheduleItem]], filter: String, prefs: [String: Bool]) -> [DayGroup] {
        days.keys.sorted().compactMap { date in
            let items = sortEvents((days[date] ?? []).filter {
                ($0.kind != "RECORD" || filter == "RECORD") && matchFilter($0.kind, filter) && prefs[source(of: $0)] != false
            })
            return items.isEmpty ? nil : DayGroup(date: date, items: items)
        }
    }

    static func dayTypes(_ items: [ScheduleItem], prefs: [String: Bool]) -> [String] {
        var seen: [String] = []
        for item in items where prefs[source(of: item)] != false {
            let kindType = ScheduleLogic.type(of: item.kind)
            if !seen.contains(kindType) { seen.append(kindType) }
        }
        return seen
    }

    // MARK: - 来源偏好(本机 UserDefaults)

    private static let sourcePrefsKey = "ihomy.schedule.sources.v1"

    static func defaultSourcePrefs() -> [String: Bool] {
        Dictionary(uniqueKeysWithValues: sourceOptions.map { ($0, true) })
    }

    static func loadSourcePrefs(defaults: UserDefaults = .standard) -> [String: Bool] {
        var prefs = defaultSourcePrefs()
        if let raw = defaults.dictionary(forKey: sourcePrefsKey) as? [String: Any] {
            for source in sourceOptions {
                if let value = raw[source] as? Bool { prefs[source] = value }
            }
        }
        return prefs
    }

    static func saveSourcePrefs(_ prefs: [String: Bool], defaults: UserDefaults = .standard) {
        defaults.set(prefs, forKey: sourcePrefsKey)
    }

    // MARK: - 重复 / 纪念日日期语义(与后端 RepeatSchedule / AnniversaryDate 对齐)

    static func isDue(repeatType: String?, baseDate: String?, today: String) -> Bool {
        guard let baseDate, isDateString(baseDate) else { return false }
        let type = repeatType ?? "ONCE"
        switch type {
        case "DAILY": return true
        case "WEEKLY": return weekdayKey(baseDate) == weekdayKey(today)
        case "MONTHLY": return dayOfMonth(baseDate) == dayOfMonth(today)
        case "YEARLY": return monthOf(baseDate) == monthOf(today) && dayOfMonth(baseDate) == dayOfMonth(today)
        default: return baseDate == today
        }
    }

    static func dayOfMonth(_ iso: String) -> Int {
        Int(iso.dropFirst(8).prefix(2)) ?? 0
    }

    static func monthOf(_ iso: String) -> Int {
        Int(iso.dropFirst(5).prefix(2)) ?? 0
    }

    /// 公历纪念日下一次发生日(每年取今年/明年，每月最多向后找 100 天)。
    static func nextSolarOccurrence(month: Int, day: Int, monthly: Bool, from today: String) -> String? {
        guard month >= 1, month <= 12, day >= 1, day <= 31 else { return nil }
        let currentYear = Int(today.prefix(4)) ?? 2026
        if monthly {
            var cursor = today
            for _ in 0..<100 {
                if dayOfMonth(cursor) == day && day <= daysInMonth(year: Int(cursor.prefix(4)) ?? currentYear, month: Int(cursor.dropFirst(5).prefix(2)) ?? 1) {
                    return cursor
                }
                cursor = addDays(cursor, 1)
            }
            return nil
        }
        for year in [currentYear, currentYear + 1] {
            guard day <= daysInMonth(year: year, month: month) else { continue }
            let candidate = ymd(year, month, day)
            if candidate >= today { return candidate }
        }
        return nil
    }

    static func anniversaryDateText(_ item: AnniversaryItem) -> String {
        let label = item.calendar == "lunar" ? "农历" : ""
        let leap = (item.isLeap == 1) ? "闰" : ""
        return "\(label)\(leap)\(item.month) 月 \(item.day) 日"
    }

    static func anniversaryDaysText(_ item: AnniversaryItem, today: String = todayString()) -> String {
        if item.calendar == "lunar" { return item.recurringLabel }
        guard let next = nextSolarOccurrence(month: item.month, day: item.day, monthly: item.isMonthly, from: today) else { return "" }
        let diff = daysBetween(from: today, to: next)
        if diff == 0 { return "就是今天" }
        return "还有 \(diff) 天"
    }

    // MARK: - 内容(纯文本 + 行内 Markdown + GFM 任务行)

    struct ScheduleContentLine: Identifiable {
        let id: Int
        let isTask: Bool
        var checked: Bool
        var text: String
    }

    static func parseContent(_ raw: String?) -> [ScheduleContentLine] {
        guard let raw, !raw.isEmpty else { return [] }
        let normalized = raw.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        return normalized.split(separator: "\n", omittingEmptySubsequences: false).enumerated().map { index, line in
            let text = String(line)
            if let parsed = parseTaskLine(text) {
                return ScheduleContentLine(id: index, isTask: true, checked: parsed.checked, text: parsed.text)
            }
            return ScheduleContentLine(id: index, isTask: false, checked: false, text: text)
        }
    }

    private static func parseTaskLine(_ line: String) -> (checked: Bool, text: String)? {
        let trimmed = line.drop(while: { $0 == " " || $0 == "\t" })
        guard let first = trimmed.first, first == "-" || first == "*" else { return nil }
        var rest = trimmed.dropFirst()
        while let ch = rest.first, ch == " " || ch == "\t" { rest = rest.dropFirst() }
        guard rest.first == "[", rest.count >= 3 else { return nil }
        let chars = Array(rest)
        guard chars[2] == "]" else { return nil }
        let mark = String(chars[1]).lowercased()
        guard mark == " " || mark == "x" else { return nil }
        var tail = String(chars.dropFirst(3))
        if tail.hasPrefix(" ") { tail.removeFirst() }
        return (mark == "x", tail)
    }

    static func serializeContent(_ lines: [ScheduleContentLine]) -> String {
        lines.map { line in
            if line.isTask {
                let prefix = line.checked ? "- [x]" : "- [ ]"
                return line.text.isEmpty ? prefix : "\(prefix) \(line.text)"
            }
            return line.text
        }.joined(separator: "\n")
    }

    static func toggleContentTask(_ raw: String?, index: Int, checked: Bool? = nil) -> String {
        var lines = parseContent(raw)
        guard lines.indices.contains(index), lines[index].isTask else { return raw ?? "" }
        lines[index].checked = checked ?? !lines[index].checked
        return serializeContent(lines)
    }

    static func isBlankContent(_ raw: String?) -> Bool {
        !parseContent(raw).contains { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty }
    }

    // MARK: - 展示辅助

    static func badgeText(_ item: ScheduleItem) -> String {
        if item.isReadOnlySource { return sourceLabel(item.sourceKey) }
        return ScheduleTypeName.label(type(of: item.kind))
    }

    static func sourceLabel(_ source: String?) -> String {
        switch source {
        case "PLAN_TASK": return "计划子任务"
        case "LOAN": return "贷款还款"
        case "FINANCE": return "理财到期"
        case "ITEM_EXPIRY": return "食材到期"
        case "DEVICE_CALENDAR": return "手机日历"
        default: return "日程"
        }
    }

    static func hint(for item: ScheduleItem, remindDaysBefore: Int? = nil) -> String {
        if let shared = item.sharedFrom {
            let name = (shared.alias?.isEmpty == false ? shared.alias : nil) ?? shared.familyName ?? ""
            return "来自 \(name)"
        }
        if item.kind == "ANNIVERSARY", let days = remindDaysBefore, days > 0 {
            return "提前 \(days) 天提醒"
        }
        if item.isReadOnlySource, item.kind == "LOAN", let period = item.period {
            return "第 \(period) 期"
        }
        if let repeatRaw = item.repeatType, !repeatRaw.isEmpty, repeatRaw != "NONE" {
            if item.calendar == "lunar" && repeatRaw == "MONTHLY" { return "农历每月" }
            if item.calendar == "lunar" && repeatRaw == "YEARLY" { return "农历每年" }
            return RepeatType.shortLabel(repeatRaw)
        }
        return ""
    }

    static func doneTag(_ item: ScheduleItem) -> String {
        guard item.kind == "TASK" || item.kind == "REMINDER" || item.kind == "PLAN_TASK" else { return "" }
        guard item.done == true || (item.kind == "TASK" && item.doneToday == true) else { return "" }
        if item.kind == "TASK" && item.doneToday == true { return "今日已完成" }
        return "已完成"
    }

    static func badgeColor(_ kind: String, sourceKey: String, palette: ThemePalette) -> Color {
        if !sourceKey.isEmpty {
            switch sourceKey {
            case "PLAN_TASK": return palette.textSecondary
            case "LOAN": return palette.green
            case "FINANCE": return palette.brand
            case "ITEM_EXPIRY": return palette.warning
            default: return palette.brand
            }
        }
        switch ScheduleLogic.type(of: kind) {
        case "ANNIVERSARY": return palette.warning
        case "TASK": return palette.accent == .clear ? palette.danger : palette.accent
        case "PLAN": return palette.textSecondary
        case "REMINDER": return palette.brand
        case "RECORD": return palette.leafInk
        default: return palette.brand
        }
    }

    static func recordDateTimeText(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        if normalized.count >= 16 {
            return String(normalized.prefix(16))
        }
        return normalized
    }
}
