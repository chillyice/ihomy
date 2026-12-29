import Foundation
import UserNotifications
import UIKit

/// 通知点击与前台展示的统一入口:点击本地通知 / 远程通知时把 `cap_extra.link` 交给路由。
@MainActor
final class NotificationRouter: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationRouter()

    /// 深链回调,由 AppEnvironment 在启动时挂上(处理站内路径 `/notification`、`/plan?tab=today` 等)。
    var onLink: ((String) -> Void)?
    /// 冷启动或未登录时收到的待处理链接。
    private(set) var pendingLink: String?
    private var pendingScope: String?

    func install() {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        center.setNotificationCategories([ReminderNotice.makeCategory()])
    }

    func consumePendingLink() -> String? {
        defer {
            pendingLink = nil
            pendingScope = nil
        }
        guard pendingScope == nil || pendingScope == LocalSchedules.activeScope else { return nil }
        return pendingLink
    }

    // 新的家庭提醒始终携带归属。保留无家庭内容的本机计时器和旧版通用入口。
    nonisolated static func acceptsLocal(_ info: [AnyHashable: Any], category: String, activeScope: String) -> Bool {
        guard let value = info["scope"] else {
            return !["IHOMY_UNREAD", "IHOMY_STALE", "IHOMY_WEATHER", ReminderNotice.category].contains(category)
        }
        return !activeScope.isEmpty && (value as? String) == activeScope
    }

    private func deliver(_ userInfo: [AnyHashable: Any]) {
        let scope = userInfo["scope"] as? String
        guard scope == nil || scope == LocalSchedules.activeScope else { return }
        var link: String?
        if let extra = userInfo["cap_extra"] as? [String: Any], let value = extra["link"] as? String {
            link = value
        } else if let value = userInfo["link"] as? String {
            link = value
        } else if let path = userInfo["path"] as? String {
            link = path
        }
        guard let link, !link.isEmpty else { return }
        if let onLink {
            onLink(link)
        } else {
            pendingLink = link
            pendingScope = scope
        }
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        let remote = notification.request.trigger is UNPushNotificationTrigger
        let info = notification.request.content.userInfo
        let category = notification.request.content.categoryIdentifier
        Task { @MainActor in
            if remote {
                completionHandler(DailyPush.shared.accepts(info) ? [.banner, .sound] : [])
            } else {
                let allowed = Self.acceptsLocal(info, category: category, activeScope: LocalSchedules.activeScope)
                completionHandler(allowed ? [.banner, .sound, .badge] : [])
            }
        }
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let remote = response.notification.request.trigger is UNPushNotificationTrigger
        let info = response.notification.request.content.userInfo
        let category = response.notification.request.content.categoryIdentifier
        let action = response.actionIdentifier
        Task { @MainActor in
            if !remote, category == ReminderNotice.category, action != UNNotificationDefaultActionIdentifier {
                if Self.acceptsLocal(info, category: category, activeScope: LocalSchedules.activeScope) {
                    await ReminderNotice.handle(action, info: info)
                }
            } else if !remote {
                if Self.acceptsLocal(info, category: category, activeScope: LocalSchedules.activeScope) {
                    self.deliver(info)
                }
            } else if DailyPush.shared.accepts(info), let link = info["link"] as? String {
                self.deliver(["link": link, "scope": LocalSchedules.activeScope])
            }
            completionHandler()
        }
    }
}
