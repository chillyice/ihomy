import SwiftUI
import UserNotifications

/// One daily countdown across recipe windows. Preserve the existing user:family disk format.
@MainActor @Observable
final class KitchenCountdown {
    static let shared = KitchenCountdown()
    private let storage = "ihomy:kitchenTimer"
    private let legacy = "ihomy-kitchen-timer"
    private var owner = ""
    private var deadline = 0.0
    private var revision = 0
    private var requestID: String? { UserDefaults.standard.string(forKey: storage + ".request") }

    nonisolated static func valid(_ end: Double, now: Double) -> Bool {
        end.isFinite && end > now && end <= now + 21_600_000
    }

    static func identity(_ session: SessionStore) -> String {
        guard !session.isReview, session.isLoggedIn, session.accountGate.phase == .ready,
              let id = session.user?.id, id > 0, let family = session.user?.familyId, family > 0 else { return "" }
        return "\(id):\(family)"
    }

    func end(for session: SessionStore) -> Double {
        !owner.isEmpty && owner == Self.identity(session) ? deadline : 0
    }

    func restore(_ session: SessionStore) {
        let scope = Self.identity(session)
        guard !scope.isEmpty else { return }
        let state = UserDefaults.standard.dictionary(forKey: storage)
        guard state?["owner"] as? String == scope,
              let end = (state?["end"] as? NSNumber)?.doubleValue,
              Self.valid(end, now: Date().timeIntervalSince1970 * 1000) else {
            reset()
            return
        }
        owner = scope
        deadline = end
        reconcile()
    }

    private func reconcile() {
        let version = revision
        Task { @MainActor in
            guard version == revision else { return }
            if deadline > 0 {
                await LiveActivityController.reconcileTimer(end: Date(timeIntervalSince1970: deadline / 1000), limit: 21600)
            } else {
                await LiveActivityController.endTimer()
            }
        }
    }

    func reset() {
        revision += 1
        owner = ""
        deadline = 0
        cancelAlerts()
        UserDefaults.standard.removeObject(forKey: storage)
        reconcile()
    }

    private func cancelAlerts() {
        let ids = [legacy] + (requestID.map { [$0] } ?? [])
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ids)
        center.removeDeliveredNotifications(withIdentifiers: ids)
        UserDefaults.standard.removeObject(forKey: storage + ".request")
    }

    func start(_ minutes: Int, env: AppEnvironment) {
        guard (1...360).contains(minutes) else { return }
        schedule(Date().timeIntervalSince1970 * 1000 + Double(minutes) * 60_000, env: env)
    }

    #if IHOMY_WATCH
    func adjust(_ action: WristAction, expected: Double, env: AppEnvironment) -> Bool {
        let now = Date().timeIntervalSince1970 * 1000
        guard end(for: env.session) == expected, Self.valid(expected, now: now) else { return false }
        switch action {
        case .cancel: reset()
        case .extend:
            guard Self.valid(expected + 60_000, now: now) else { return false }
            schedule(expected + 60_000, env: env)
        default: return false
        }
        return true
    }
    #endif

    private func schedule(_ end: Double, env: AppEnvironment) {
        let scope = Self.identity(env.session)
        guard !scope.isEmpty else { return }
        cancelAlerts()
        revision += 1
        let version = revision
        owner = scope
        deadline = end
        UserDefaults.standard.set(["owner": owner, "end": deadline], forKey: storage)
        reconcile()
        let center = UNUserNotificationCenter.current()
        let id = legacy + "-" + UUID().uuidString
        let generation = env.session.sessionGeneration
        Task { @MainActor in
            @MainActor func current() -> Bool {
                revision == version && generation == env.session.sessionGeneration && Self.identity(env.session) == scope
            }
            do {
                let allowed = try await center.requestAuthorization(options: [.alert, .sound])
                guard current() else { return }
                let remaining = deadline / 1000 - Date().timeIntervalSince1970
                guard remaining > 0 else { return }
                guard allowed else {
                    env.showMobileToast("未允许通知，计时仍在继续。", style: .warning)
                    return
                }
                let content = UNMutableNotificationContent()
                content.title = "ihomy"
                content.body = "厨房计时已到"
                content.sound = .default
                content.userInfo = ["link": "/kitchen", "scope": env.session.familyScopeKey]
                let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, remaining), repeats: false)
                UserDefaults.standard.set(id, forKey: storage + ".request")
                try await center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
                if !current() { center.removePendingNotificationRequests(withIdentifiers: [id]) }
            } catch {
                if current() { env.showMobileToast("未能安排到时提醒，计时仍在继续。", style: .warning) }
            }
        }
    }
}
