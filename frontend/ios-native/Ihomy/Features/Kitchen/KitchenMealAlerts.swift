import Foundation
#if canImport(UserNotifications)
import UserNotifications
#endif
#if canImport(ActivityKit)
import ActivityKit
#endif

struct MealBell: Codable, Equatable {
    let id: String
    let end: Int64
    let label: String
    let interval, repeats: Int
}

struct MealBellPlan: Codable {
    let day, slot: String
    let revision: Int64
    let primaryDevice: String
    var alarms: [MealBell]
    var key: String { day + "." + slot }

    func pending(device: String, now: Int64) -> [MealBell] {
        guard device == primaryDevice, revision > 0, alarms.count <= 40,
              day.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil,
              ["BREAKFAST","LUNCH","DINNER","SNACK"].contains(slot) else { return [] }
        var seen = Set<String>()
        var result = [MealBell]()
        for a in alarms {
            guard a.end > 0, a.end <= now + 86_700_000, (1...80).contains(a.id.count),
                  (0...86400).contains(a.interval), (0...20).contains(a.repeats) else { continue }
            for n in 0...a.repeats {
                let end = a.end + Int64(n * a.interval * 1000)
                guard end > now, seen.insert("\(a.id):\(end)").inserted else { continue }
                result.append(MealBell(id: a.id, end: end, label: String(a.label.prefix(100)), interval: 0, repeats: 0))
            }
        }
        return result.sorted { $0.end < $1.end }
    }
}

@MainActor
enum KitchenMealAlerts {
    private static let key = "ihomy.meal.plans"
    private static let defaults = UserDefaults.standard
    private static var version = 0
    static var device: String {
        if let id = defaults.string(forKey: key + ".device") { return id }
        let id = "ios-" + UUID().uuidString
        defaults.set(id, forKey: key + ".device")
        return id
    }

    private static var plans: [MealBellPlan] {
        guard let data = defaults.data(forKey: key) else { return [] }
        return (try? JSONDecoder().decode([MealBellPlan].self, from: data)) ?? []
    }

    private static func tasks(_ rows: [MealBellPlan]) -> [String:MealBell] {
        var result = [String:MealBell]()
        for plan in rows {
            for a in plan.alarms {
                result["meal.\(plan.key).\(a.id).\(a.end)"] = a
            }
        }
        return result
    }

    static func reset() {
        version += 1
        let ids = Array(tasks(plans).keys)
        defaults.removeObject(forKey: key)
        defaults.removeObject(forKey: key + ".device")
        #if canImport(UserNotifications)
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids)
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: ids)
        #endif
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            let request = version
            Task { await updateActivity(nil, generation: request) }
        }
        #endif
    }

    static func apply(_ plan: MealBellPlan) async -> Bool {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let old = plans
        if let prior = old.first(where: { $0.key == plan.key }), prior.revision > plan.revision { return false }
        let before = tasks(old)
        var rows = old.filter { $0.key != plan.key && $0.alarms.contains(where: { $0.end > now }) }
        var canonical = plan
        canonical.alarms = plan.pending(device: device, now: now)
        rows.append(canonical)
        guard let data = try? JSONEncoder().encode(rows) else { return false }
        defaults.set(data,forKey:key)
        version += 1
        let request = version
        let next = tasks(rows).filter { $0.value.end > now }
        #if canImport(UserNotifications)
        let center = UNUserNotificationCenter.current()
        let removed = before.keys.filter { next[$0] == nil }
        center.removePendingNotificationRequests(withIdentifiers: removed)
        center.removeDeliveredNotifications(withIdentifiers: removed)
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            await updateActivity(next.values.min(by: { $0.end < $1.end }), generation: request)
        }
        #endif
        if next.isEmpty { return true }
        guard request == version, (try? await center.requestAuthorization(options: [.alert,.sound])) == true else { return false }
        let pending = await center.pendingNotificationRequests()
        guard request == version else { return false }
        let capacity = max(0, 60 - pending.filter { !$0.identifier.hasPrefix("meal.") }.count)
        let targets = next.sorted { $0.value.end < $1.value.end }.prefix(capacity)
        let keep = Set(targets.map { $0.key })
        center.removePendingNotificationRequests(withIdentifiers: pending.map(\.identifier).filter { $0.hasPrefix("meal.") && !keep.contains($0) })
        var success = next.count <= capacity
        for (id,a) in targets {
            if before[id] == a && pending.contains(where: { $0.identifier == id }) { continue }
            let remaining = Double(a.end)/1000 - Date().timeIntervalSince1970
            guard request == version else { return false }
            if remaining <= 0 { continue }
            let content = UNMutableNotificationContent()
            content.title = "厨房计时"
            content.body = a.label + " · 时间到"
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1,remaining), repeats: false)
            do { try await center.add(UNNotificationRequest(identifier: id,content: content,trigger: trigger)) }
            catch { success = false }
            if request != version && tasks(plans)[id] == nil { center.removePendingNotificationRequests(withIdentifiers: [id]) }
        }
        return success
        #else
        return false
        #endif
    }

    #if canImport(ActivityKit)
    @available(iOS 16.2, *)
    private static func updateActivity(_ first: MealBell?, generation: Int) async {
        guard generation == version else { return }
        let end = first.map { Date(timeIntervalSince1970: Double($0.end)/1000) }
        var kept = false
        for activity in Activity<IhomyTimerAttributes>.activities where activity.attributes.mealTitle != nil {
            if !kept && activity.attributes.end == end && activity.attributes.mealTitle == first?.label { kept = true }
            else { await activity.end(nil, dismissalPolicy: .immediate) }
        }
        guard !kept, let first, let end, end > Date(), generation == version,
              ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        let start = Date()
        guard start < end else { return }
        let attributes = IhomyTimerAttributes(start: start, end: end, mealTitle: first.label)
        let state = ActivityContent(state: IhomyTimerAttributes.ContentState(), staleDate: end)
        _ = try? Activity.request(attributes: attributes, content: state, pushType: nil)
    }
    #endif
}
