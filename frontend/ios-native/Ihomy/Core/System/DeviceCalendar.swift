import EventKit
import Foundation
import Observation

/// 系统日历读取只在日程页内存展示。写入使用本机保存的日历 ID 和事件标记，避免接管同名日历。
@MainActor
@Observable
final class DeviceCalendar {
    static let shared = DeviceCalendar()
    private static let calendarKey = "ihomy.eventkit.calendar"
    private static let ownerKey = "ihomy.eventkit.owner"
    private static let markerKey = "ihomy.eventkit.marker"
    private static let startKey = "ihomy.eventkit.start"
    private static let readKey = "ihomy.eventkit.read."

    private let store = EKEventStore()
    private let defaults = UserDefaults.standard
    private(set) var exportEnabled = false
    private(set) var showDevice = false
    var status = ""

    private var authorized: Bool { EKEventStore.authorizationStatus(for: .event) == .fullAccess }
    private var calendar: EKCalendar? {
        guard let id = defaults.string(forKey: Self.calendarKey) else { return nil }
        return store.calendar(withIdentifier: id)
    }

    private init() {}

    func activate(scope: String) {
        if let owner = defaults.string(forKey: Self.ownerKey), owner != scope { detach() }
        showDevice = authorized && defaults.bool(forKey: Self.readKey + scope)
        exportEnabled = authorized && defaults.string(forKey: Self.ownerKey) == scope
        if !authorized && defaults.string(forKey: Self.ownerKey) != nil {
            status = "日历访问已关闭。恢复权限后可清理已导出事项。"
        }
    }

    func detach() {
        showDevice = false
        exportEnabled = false
        status = ""
        if defaults.string(forKey: Self.ownerKey) != nil { clear() }
        store.reset()
    }

    private func requestAccess() async -> Bool {
        if authorized { return true }
        do {
            if try await store.requestFullAccessToEvents(), authorized { return true }
            status = "请在系统设置中允许完整日历访问。"
        } catch {
            status = error.localizedDescription
        }
        return false
    }

    func setDisplay(_ enabled: Bool, scope: String) async {
        if enabled {
            guard await requestAccess() else { return }
        }
        guard scope == LocalSchedules.activeScope else { return }
        defaults.set(enabled, forKey: Self.readKey + scope)
        showDevice = enabled
    }

    func beginExport(session: SessionStore) async {
        guard !session.isReview, session.isLoggedIn, session.accountGate.phase == .ready else { return }
        let generation = session.sessionGeneration
        let scope = session.familyScopeKey
        guard scope == LocalSchedules.activeScope, await requestAccess(),
              generation == session.sessionGeneration, session.accountGate.phase == .ready,
              scope == LocalSchedules.activeScope,
              scope == session.familyScopeKey else { return }
        if let owner = defaults.string(forKey: Self.ownerKey), owner != scope {
            clear()
            guard defaults.string(forKey: Self.ownerKey) == nil else { return }
        }
        defaults.set(scope, forKey: Self.ownerKey)
        exportEnabled = true
        status = "正在同步…"
        await LocalSchedules.shared.activate(session: session)
    }

    private func ownedCalendar() throws -> EKCalendar {
        if let calendar { return calendar }
        guard let source = store.sources.first(where: { $0.sourceType == .local })
                ?? store.defaultCalendarForNewEvents?.source else {
            throw CalendarError("找不到可写日历。")
        }
        let target = EKCalendar(for: .event, eventStore: store)
        target.source = source
        target.title = "ihomy"
        try store.saveCalendar(target, commit: true)
        defaults.set(target.calendarIdentifier, forKey: Self.calendarKey)
        return target
    }

    /// 仅管理带本安装标记的事件。用户手动新建或移动的事件不在清理范围内。
    private func exported(in target: EKCalendar) -> [EKEvent] {
        guard let marker = defaults.string(forKey: Self.markerKey),
              let start = defaults.object(forKey: Self.startKey) as? Date else { return [] }
        let predicate = store.predicateForEvents(withStart: start.addingTimeInterval(-2 * 86400),
            end: start.addingTimeInterval(93 * 86400), calendars: [target])
        return store.events(matching: predicate).filter { $0.notes?.hasPrefix(marker) == true }
    }

    func clear() {
        guard authorized else {
            status = "请恢复完整日历访问，再清空已导出事项。"
            return
        }
        do {
            if let calendar {
                for event in exported(in: calendar) {
                    try store.remove(event, span: .thisEvent, commit: false)
                }
                try store.commit()
            }
            defaults.removeObject(forKey: Self.ownerKey)
            defaults.removeObject(forKey: Self.startKey)
            exportEnabled = false
            status = "已清空导出并停止同步"
        } catch {
            store.reset()
            status = "清空失败。\(error.localizedDescription)"
        }
    }

    func replace(_ items: [LocalOccurrence], scope: String) throws {
        guard authorized, exportEnabled, defaults.string(forKey: Self.ownerKey) == scope else { return }
        let target = try ownedCalendar()
        let marker = defaults.string(forKey: Self.markerKey) ?? "ihomy-\(UUID().uuidString):"
        defaults.set(marker, forKey: Self.markerKey)
        do {
            var existing = Dictionary(grouping: exported(in: target), by: { $0.notes ?? "" })
            for item in items {
                let key = marker + item.key
                var matches = existing.removeValue(forKey: key) ?? []
                let event = matches.popLast() ?? EKEvent(eventStore: store)
                for duplicate in matches { try store.remove(duplicate, span: .thisEvent, commit: false) }
                event.calendar = target
                event.title = item.title
                event.notes = key
                event.url = URL(string: "ihomy://" + item.link.dropFirst())
                event.isAllDay = item.allDay
                event.startDate = item.allDay ? item.day : item.start
                event.endDate = item.allDay ? Calendar.current.date(byAdding: .day, value: 1, to: item.day)
                                            : item.start.addingTimeInterval(1800)
                event.alarms = item.appNotify && item.fireDate > Date() ? [EKAlarm(absoluteDate: item.fireDate)] : []
                try store.save(event, span: .thisEvent, commit: false)
            }
            for event in existing.values.joined() {
                try store.remove(event, span: .thisEvent, commit: false)
            }
            try store.commit()
            defaults.set(Date(), forKey: Self.startKey)
            status = "已同步 \(items.count) 条，返回应用时更新"
        } catch {
            store.reset()
            throw error
        }
    }

    func deviceDays(from: String, to: String) -> [String: [ScheduleItem]] {
        guard showDevice, authorized, let start = IhomyDate.date(from), let last = IhomyDate.date(to),
              let end = Calendar.current.date(byAdding: .day, value: 1, to: last) else { return [:] }
        let ownID = defaults.string(forKey: Self.calendarKey)
        let sources = store.calendars(for: .event).filter { $0.calendarIdentifier != ownID }
        guard !sources.isEmpty else { return [:] }
        let predicate = store.predicateForEvents(withStart: start, end: end, calendars: sources)
        var days: [String: [ScheduleItem]] = [:]
        for (index, event) in store.events(matching: predicate).enumerated() {
            guard let first = event.startDate, let finish = event.endDate else { continue }
            var date = max(Calendar.current.startOfDay(for: first), start)
            repeat {
                let key = IhomyDate.string(date)
                let timed = !event.isAllDay && Calendar.current.isDate(date, inSameDayAs: first)
                let item = ScheduleItem(deviceID: Int64(index + 1), title: event.title ?? "日历事项",
                                        date: key, time: timed ? IhomyL10n.hourMinute(first) : nil)
                days[key, default: []].append(item)
                guard let next = Calendar.current.date(byAdding: .day, value: 1, to: date) else { break }
                date = next
            } while date < min(finish, end)
        }
        return days
    }
}

private struct CalendarError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}
