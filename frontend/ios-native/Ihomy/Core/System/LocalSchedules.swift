import Foundation
import Observation
import UIKit
import UserNotifications

/// 周期与农历由 /schedule/occurrences 展开。设备只按本地墙上时间投递，夜间顺延到 06:00。
struct LocalOccurrence {
    let key: String
    let title: String
    let kind: String
    let link: String
    let day: Date
    let start: Date
    let allDay: Bool
    let appNotify: Bool

    init?(_ item: ScheduleItem) {
        guard let key = item.itemKey, !key.isEmpty, let date = item.date,
              let day = IhomyDate.date(date), !item.isDone, item.shared != true,
              item.readOnly != true || ["LOAN", "FINANCE", "ITEM_EXPIRY"].contains(item.kind) else { return nil }
        let time = item.time?.split(separator: ":").compactMap { Int($0) } ?? []
        let timed = time.count >= 2 && (0...23).contains(time[0]) && (0...59).contains(time[1])
        let calendar = Calendar.current
        guard let start = calendar.date(bySettingHour: timed ? time[0] : 9, minute: timed ? time[1] : 0,
                                        second: 0, of: day) else { return nil }
        self.key = key
        self.day = day
        self.start = start
        allDay = !timed
        kind = item.kind
        appNotify = item.appNotify != false
        title = item.title ?? "日程"
        if let route = item.link, route.hasPrefix("/"), !route.hasPrefix("//") {
            link = route
        } else {
            link = "/plan?date=\(date)"
        }
    }

    var fireDate: Date {
        let calendar = Calendar.current
        let hour = calendar.component(.hour, from: start)
        if (6..<23).contains(hour) { return start }
        let morning = calendar.date(byAdding: .day, value: hour >= 23 ? 1 : 0, to: day) ?? day
        return calendar.date(bySettingHour: 6, minute: 0, second: 0, of: morning) ?? start
    }

    var exportable: Bool {
        ["REMINDER", "ANNIVERSARY", "PLAN", "LOAN", "FINANCE"].contains(kind)
    }

    var actionable: Bool {
        guard appNotify, Calendar.current.isDate(day, inSameDayAs: fireDate),
              let parsed = FamilyReminderKey(key, today: IhomyDate.string(day)) else { return false }
        return parsed.kind == kind
    }

    func notification(scope: String, snoozedUntil: Date? = nil) -> UNNotificationRequest {
        let content = UNMutableNotificationContent()
        content.title = title + (Calendar.current.isDate(fireDate, inSameDayAs: day) ? "" : "（昨晚）")
        content.body = allDay ? "全天事项" : IhomyL10n.hourMinute(start)
        content.sound = .default
        content.userInfo = ["scope": scope, "link": link, "key": key]
        if ["REMINDER", "TASK", "LOAN", "FINANCE"].contains(kind) {
            // 夜间顺延的提醒也使用通用标题，不把事项或金额带到锁屏。
            content.title = IhomyL10n.t("家庭提醒", "Family reminder")
        }
        if actionable {
            content.categoryIdentifier = ReminderNotice.category
            content.userInfo["start"] = start.timeIntervalSince1970
            if snoozedUntil != nil { content.userInfo["snoozed"] = true }
        }
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second],
                                                   from: snoozedUntil ?? fireDate)
        let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
        return UNNotificationRequest(identifier: "ihomy.schedule.\(scope).\(key)", content: content, trigger: trigger)
    }
}

@MainActor
@Observable
final class LocalSchedules {
    static let shared = LocalSchedules()
    private static let scopeKey = "ihomy.schedule.activeScope"
    private static let prefix = "ihomy.schedule."
    private static let enabledKey = "ihomy.schedule.notifications."
    private static let idsKey = "ihomy.schedule.scheduledIDs"
    private(set) var notificationsEnabled = false
    private(set) var status = ""
    private(set) var syncing = false
    private let reconnect = ScheduleReconnect()
    @ObservationIgnored private var revision = 0
    @ObservationIgnored private var refreshTask: Task<Void, Never>?

    struct Batch: Decodable {
        let items: [ScheduleItem]
        let truncated: Bool?
    }

    static var activeScope: String { UserDefaults.standard.string(forKey: scopeKey) ?? "" }

    private func cancelScheduled() {
        let defaults = UserDefaults.standard
        let identifiers = defaults.stringArray(forKey: Self.idsKey) ?? []
        if !identifiers.isEmpty { IhomyNotify.remove(identifiers) }
        defaults.removeObject(forKey: Self.idsKey)
        IhomyPrefs.reminderSyncAt = 0
    }

    func snooze(_ item: ScheduleItem, operation: FamilyActions) async throws {
        try operation.verify()
        let scope = operation.scope
        let now = Date()
        guard notificationsEnabled, Self.activeScope == scope, FamilyReminderKey.canSnooze(now: now),
              let reminder = LocalOccurrence(item), reminder.actionable,
              Calendar.current.isDate(reminder.day, inSameDayAs: now) else { throw FamilyActions.Failure.outdated }
        // 复用原 ID，重复操作不能叠加，完成或切换家庭可沿用原清理路径。
        let request = reminder.notification(scope: scope, snoozedUntil: now.addingTimeInterval(600))
        try await UNUserNotificationCenter.current().add(request)
        do {
            try operation.verify()
            guard notificationsEnabled, Self.activeScope == scope else { throw FamilyActions.Failure.unavailable }
            let defaults = UserDefaults.standard
            var ids = defaults.stringArray(forKey: Self.idsKey) ?? []
            if !ids.contains(request.identifier) {
                ids.append(request.identifier)
                defaults.set(ids, forKey: Self.idsKey)
            }
        } catch {
            IhomyNotify.remove([request.identifier])
            throw error
        }
    }

    func reset() {
        reconnect.cancel()
        revision += 1
        refreshTask?.cancel()
        refreshTask = nil
        syncing = false
        cancelScheduled()
        IhomyNotify.cancelUnread()
        IhomyNotify.cancelDailyWeather()
        IhomyNotify.remove([IhomyNotify.staleIdentifier])
        DeviceCalendar.shared.detach()
        UserDefaults.standard.removeObject(forKey: Self.scopeKey)
        notificationsEnabled = false
        status = ""
    }

    func activate(session: SessionStore) async {
        guard !session.isReview, !Task.isCancelled else { return }
        reconnect.cancel()
        guard session.isLoggedIn, session.user?.familyId != nil, session.user?.id != nil else {
            if session.state != .booting { reset() }
            return
        }
        let scope = session.familyScopeKey
        if Self.activeScope != scope {
            reset()
            UserDefaults.standard.set(scope, forKey: Self.scopeKey)
        }
        DeviceCalendar.shared.activate(scope: scope)
        notificationsEnabled = UserDefaults.standard.bool(forKey: Self.enabledKey + scope)
        guard notificationsEnabled || DeviceCalendar.shared.exportEnabled else { return }
        let generation = session.sessionGeneration
        guard let token = await session.validAccessToken(), generation == session.sessionGeneration,
              scope == Self.activeScope else { return }
        await sync(scope: scope, token: token, session: session, generation: generation, mayReconnect: true)
    }

    func setNotifications(_ enabled: Bool, session: SessionStore) async {
        guard !session.isReview else { return }
        let generation = session.sessionGeneration
        let scope = session.familyScopeKey
        guard scope == Self.activeScope else { return }
        if enabled {
            let allowed = await IhomyNotify.ensureAuthorization()
            guard generation == session.sessionGeneration, scope == Self.activeScope else { return }
            if !allowed {
                status = "请在系统设置中允许通知后重试。"
                return
            }
        }
        notificationsEnabled = enabled
        UserDefaults.standard.set(enabled, forKey: Self.enabledKey + scope)
        if !enabled {
            reconnect.cancel()
            revision += 1
            syncing = false
            cancelScheduled()
            status = "已关闭日程通知"
        } else {
            await activate(session: session)
        }
    }

    /// 写入成功后合并同一批变更，避免快速连点生成多轮网络和通知请求。
    func didWrite(_ path: String, session: SessionStore) {
        guard !session.isReview else { return }
        guard let module = path.split(separator: "/").first,
              ["plan", "task", "reminder", "anniversary", "book", "loan", "finance", "item"].contains(String(module))
        else { return }
        refreshTask?.cancel()
        let generation = session.sessionGeneration
        refreshTask = Task {
            try? await Task.sleep(for: .milliseconds(350))
            guard !Task.isCancelled, generation == session.sessionGeneration else { return }
            await activate(session: session)
            guard !Task.isCancelled, generation == session.sessionGeneration else { return }
            await IhomyWidgetStore.syncAll()
        }
    }

    func syncBackground(token: String) async {
        let scope = Self.activeScope
        guard !Task.isCancelled, !syncing, !scope.isEmpty, !token.isEmpty, scope == IhomyPrefs.scope, token == IhomyPrefs.token,
              UserDefaults.standard.bool(forKey: Self.enabledKey + scope) else { return }
        notificationsEnabled = true
        await sync(scope: scope, token: token)
    }

    private func sync(scope: String, token: String, session: SessionStore? = nil,
                      generation: Int = 0, mayReconnect: Bool = false) async {
        @MainActor func authorized() -> Bool {
            guard !Task.isCancelled, !token.isEmpty, scope == Self.activeScope else { return false }
            guard let session else { return scope == IhomyPrefs.scope && token == IhomyPrefs.token }
            return !session.isReview && session.isLoggedIn && session.sessionGeneration == generation &&
                session.familyScopeKey == scope && session.accessToken == token && session.accountGate.phase == .ready
        }
        guard authorized() else { return }
        revision += 1
        let version = revision
        let calendar = DeviceCalendar.shared
        let exportEvents = session != nil && calendar.exportEnabled
        var reading = true
        syncing = true
        defer {
            if version == revision { syncing = false }
        }
        do {
            let now = Date()
            let today = Calendar.current.startOfDay(for: now)
            // 凌晨仍需对账昨晚 23 点后顺延的通知。包含前一天也未超出服务端的 92 天上限。
            let from = Calendar.current.component(.hour, from: now) < 6
                ? (Calendar.current.date(byAdding: .day, value: -1, to: today) ?? today) : today
            let end = Calendar.current.date(byAdding: .day, value: exportEvents ? 89 : 29, to: now) ?? now
            let http = HTTPClient()
            let batch: Batch = try await DailyReadRecovery.read(current: { version == self.revision && authorized() }) {
                try await http.get("/schedule/occurrences", query: [
                    URLQueryItem(name: "from", value: IhomyDate.string(from)),
                    URLQueryItem(name: "to", value: IhomyDate.string(end))
                ], token: token)
            }
            reading = false
            guard version == revision, authorized() else { return }
            var keys: Set<String> = []
            let items = batch.items.compactMap(LocalOccurrence.init).filter { keys.insert($0.key).inserted }
            if notificationsEnabled {
                try await schedule(items, scope: scope, version: version, authorized: authorized)
            }
            guard version == revision, authorized() else { return }
            if exportEvents && calendar.exportEnabled {
                if batch.truncated == true {
                    calendar.status = "日程数量超出返回上限，保留原导出，稍后再试。"
                } else {
                    try calendar.replace(items.filter { $0.exportable && $0.day >= today }, scope: scope)
                }
            }
        } catch {
            guard version == revision, authorized(), !(error is CancellationError) else { return }
            ClientDiagnostics.shared.record(.schedule)
            if let error = error as? APIError, error.isUnauthorized {
                if token == IhomyPrefs.token { IhomyWidgetStore.invalidate(token: token) }
                cancelScheduled()
                status = "请回到应用重新登录或检查家庭权限。"
            } else if reading, DailyReadRecovery.canRetry(error) {
                status = "连接暂时中断，已保留原提醒。可点立即同步日程重试。"
                if mayReconnect, let session {
                    reconnect.wait { [weak self, weak session] in
                        guard let self, let session, UIApplication.shared.applicationState == .active,
                              !session.isReview, session.sessionGeneration == generation,
                              session.isLoggedIn, session.accountGate.phase == .ready,
                              session.familyScopeKey == scope, Self.activeScope == scope,
                              self.revision == version, !session.accessToken.isEmpty,
                              !JWT.isExpired(session.accessToken),
                              self.notificationsEnabled || DeviceCalendar.shared.exportEnabled else { return }
                        await self.sync(scope: scope, token: session.accessToken, session: session, generation: generation)
                    }
                }
            } else {
                status = "同步未完成，稍后重试。\(error.localizedDescription)"
            }
            if exportEvents { calendar.status = status }
        }
    }

    private func schedule(_ items: [LocalOccurrence], scope: String, version: Int, authorized: @MainActor () -> Bool) async throws {
        let permission = await IhomyNotify.authorizationStatus()
        guard version == revision, authorized() else { return }
        guard permission == .authorized || permission == .provisional || permission == .ephemeral else {
            cancelScheduled()
            status = "通知权限已关闭，请在系统设置中允许。"
            return
        }
        let center = UNUserNotificationCenter.current()
        let existing = await center.pendingNotificationRequests()
        guard version == revision, authorized() else { return }
        let previous = existing.filter { $0.identifier.hasPrefix(Self.prefix) }
        let lookup = Dictionary(uniqueKeysWithValues: previous.map { ($0.identifier, $0) })
        let capacity = max(0, 60 - (existing.count - previous.count))
        let now = Date()
        let end = Calendar.current.date(byAdding: .day, value: 30, to: Calendar.current.startOfDay(for: now)) ?? now
        let retained = items.compactMap { item -> UNNotificationRequest? in
            guard item.actionable, item.fireDate <= now,
                  let request = lookup["ihomy.schedule.\(scope).\(item.key)"],
                  request.content.userInfo["snoozed"] as? Bool == true,
                  request.content.userInfo["start"] as? Double == item.start.timeIntervalSince1970,
                  let trigger = request.trigger as? UNCalendarNotificationTrigger,
                  let next = trigger.nextTriggerDate(), next > now else { return nil }
            return request
        }
        let desired = Array(retained.prefix(capacity)) + items.filter {
            $0.appNotify && $0.fireDate > now && $0.start < end
        }.sorted { $0.fireDate < $1.fireDate }.prefix(max(0, capacity - retained.count)).map { $0.notification(scope: scope) }
        let ids = Set(desired.map(\.identifier))
        let obsolete = Set(previous.map(\.identifier)).subtracting(ids)
        if !obsolete.isEmpty { IhomyNotify.remove(Array(obsolete)) }
        UserDefaults.standard.set(Array(ids), forKey: Self.idsKey)
        for request in desired {
            guard version == revision, authorized() else { return }
            if let old = lookup[request.identifier], old.content.title == request.content.title,
               old.content.body == request.content.body, old.content.categoryIdentifier == request.content.categoryIdentifier,
               (old.content.userInfo["start"] as? Double) == (request.content.userInfo["start"] as? Double),
               (old.content.userInfo["link"] as? String) == (request.content.userInfo["link"] as? String),
               let oldTrigger = old.trigger as? UNCalendarNotificationTrigger,
               let newTrigger = request.trigger as? UNCalendarNotificationTrigger,
               oldTrigger.dateComponents == newTrigger.dateComponents { continue }
            try await center.add(request)
            guard version == revision, authorized() else {
                if scope != Self.activeScope || !notificationsEnabled { IhomyNotify.remove([request.identifier]) }
                return
            }
        }
        IhomyPrefs.reminderSyncAt = Date().timeIntervalSince1970 * 1000
        status = "已安排 \(desired.count) 条日程通知"
    }
}
