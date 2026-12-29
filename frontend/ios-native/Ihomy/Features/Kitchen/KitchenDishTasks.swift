import Foundation
#if canImport(UserNotifications)
import UserNotifications
#endif

struct KitchenDish: Codable, Equatable, Identifiable {
    let id: Int64
    let name: String
    let step: Int
    let end: Int64
    let left: Int
    let at: Int64
    var notificationID: String { "ihomy.dish.\(id).\(end)" }

    func label(_ now: Int64, spoken: Bool = false) -> String {
        let seconds = end > 0 ? Int((max(0, end - now) + 999) / 1000) : left
        let time = spoken ? KitchenPrompts.duration(seconds) : kitchenStepClock(seconds)
        let status = seconds == 0 ? "时间到，请处理" : (end == 0 ? "已暂停，剩余" : "还剩") + time
        return "\(name)，第\(step + 1)步，\(status)"
    }

    static func ordered(_ rows: [Self], now: Int64) -> [Self] {
        func priority(_ task: Self) -> Int64 { task.end == 0 && task.left > 0 ? .max : task.end }
        return rows.filter { (now - 604800000...now + 300000).contains($0.at) }
            .sorted { priority($0) < priority($1) }
    }
}

// 设备本地的通知索引，沿用跟做进度的毫秒截止时间。菜名不写入云偏好。
@MainActor
enum KitchenDishTasks {
    private static let key = "ihomy.kitchen.dishes"
    private static let ownerKey = key + ".owner"
    private static let defaults = UserDefaults.standard
    static var now: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    private static var all: [KitchenDish] {
        guard let data = defaults.data(forKey: key) else { return [] }
        return (try? JSONDecoder().decode([KitchenDish].self, from: data)) ?? []
    }

    static func scope(_ env: AppEnvironment) -> String {
        guard env.session.isLoggedIn, let user = env.session.user else { return "guest" }
        return "\(user.id ?? 0):\(user.familyId ?? 0)"
    }

    static func list(_ owner: String, now: Int64) -> [KitchenDish] {
        guard defaults.string(forKey: ownerKey) == owner else { return [] }
        return KitchenDish.ordered(all, now: now)
    }

    static func reset() {
        KitchenMealAlerts.reset()
        let old = all
        defaults.removeObject(forKey: key)
        defaults.removeObject(forKey: ownerKey)
        cancel(old)
    }

    static func update(_ owner: String, id: Int64, name: String, row: CookingEntry?) {
        if let old = defaults.string(forKey: ownerKey), old != owner { reset() }
        let old = all
        var rows = old.filter { $0.id != id && $0.at >= now - 604800000 }
        if let row, row.state.step >= 0, row.state.owner >= 0 {
            let state = row.state
            rows.insert(KitchenDish(id: id, name: String(name.prefix(48)), step: state.owner,
                                    end: state.end, left: state.left, at: row.at), at: 0)
        }
        let next = Array(rows.prefix(12))
        guard next != old, let data = try? JSONEncoder().encode(next) else { return }
        defaults.set(owner, forKey: ownerKey)
        defaults.set(data, forKey: key)
        let ids = Set(next.map(\.notificationID))
        cancel(old.filter { !ids.contains($0.notificationID) })
        if let task = next.first, task.id == id, task.end > now,
           !old.contains(where: { $0.notificationID == task.notificationID }) {
            schedule(task, owner: owner)
        }
    }

    private static func cancel(_ rows: [KitchenDish]) {
        #if canImport(UserNotifications)
        guard !rows.isEmpty else { return }
        let ids = rows.map(\.notificationID)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ids)
        center.removeDeliveredNotifications(withIdentifiers: ids)
        #endif
    }

    private static func schedule(_ task: KitchenDish, owner: String) {
        #if canImport(UserNotifications)
        Task {
            let center = UNUserNotificationCenter.current()
            guard (try? await center.requestAuthorization(options: [.alert, .sound])) == true else { return }
            @MainActor func current() -> Bool { list(owner, now: now).contains { $0.notificationID == task.notificationID } }
            let remaining = Double(task.end - now) / 1000
            guard remaining > 0, current() else { return }
            let content = UNMutableNotificationContent()
            content.title = "厨房计时"
            content.body = task.label(task.end)
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, remaining), repeats: false)
            let request = UNNotificationRequest(identifier: task.notificationID, content: content, trigger: trigger)
            try? await center.add(request)
            if !current() { cancel([task]) }
        }
        #endif
    }
}
