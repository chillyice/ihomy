import BackgroundTasks
import Foundation
import UIKit

/// 后台刷新:卡片缓存、未读计数、每日天气通知与日程校准提示。
/// 使用专用卡片凭证。主访问令牌有效时可重新申请，后台不参与主会话轮换。
enum BackgroundRefresh {
    static let taskIdentifier = "top.ihomy.app.refresh"

    static func register() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: taskIdentifier, using: nil) { task in
            guard let refresh = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            handle(refresh)
        }
    }

    static func schedule() {
        let request = BGAppRefreshTaskRequest(identifier: taskIdentifier)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 30 * 60)
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            // 模拟器 / 未授权时提交失败是正常现象
            NSLog("[ihomy] bg schedule failed: \(error)")
        }
    }

    private static func handle(_ task: BGAppRefreshTask) {
        schedule()
        let work = Task {
            await runBackgroundSync()
            task.setTaskCompleted(success: !Task.isCancelled)
        }
        task.expirationHandler = {
            work.cancel()
        }
    }

    @MainActor
    private static func refreshHealth(_ stored: StoredSession?) async {
        if let stored, let user = stored.user, let id = user.id, user.mustChangePassword != true,
           (!stored.accessToken.isEmpty && !JWT.isExpired(stored.accessToken)) ||
            (!stored.refreshToken.isEmpty && !JWT.isExpired(stored.refreshToken)) {
            await IhomyHealthSync.shared.refreshIfNeeded(background: true, expectedOwner: String(id))
        }
    }

    @MainActor
    static func runBackgroundSync() async {
        let stored = KeychainStore.shared.read().flatMap { try? JSONDecoder().decode(StoredSession.self, from: $0) }
        async let health: Void = refreshHealth(stored)
        await refreshWidgetsAndSchedules(stored)
        await health
    }

    @MainActor
    private static func refreshWidgetsAndSchedules(_ stored: StoredSession?) async {
        if let issue = WidgetCredentials.synchronize(stored, http: HTTPClient()) {
            await issue.value
        } else {
            await IhomyWidgetStore.syncAll()
        }
        let token = IhomyPrefs.token
        guard !Task.isCancelled, !token.isEmpty else { return }
        await LocalSchedules.shared.syncBackground(token: token)
        guard !Task.isCancelled, token == IhomyPrefs.token else { return }
        await syncUnread(token: token)
        guard !Task.isCancelled, token == IhomyPrefs.token else { return }
        await syncDailyWeather(token: token)
        guard !Task.isCancelled, token == IhomyPrefs.token else { return }
        await syncStaleCheck(token: token)
    }

    @MainActor
    private static func syncUnread(token: String) async {
        guard IhomyPrefs.unreadNotifyEnabled else { return }
        guard let unread = try? await IhomyWidgetStore.fetchUnread(token: token) else { return }
        let allowed = await IhomyNotify.authorizationStatus() == .authorized
        guard !token.isEmpty, token == IhomyPrefs.token else { return }
        if unread.total <= 0 {
            IhomyNotify.cancelUnread()
        } else if allowed, !quietHours(),
                  Double(unread.notice) > IhomyPrefs.lastUnreadNotice || Double(unread.chat) > IhomyPrefs.lastUnreadChat {
            IhomyNotify.postUnread(chat: unread.chat, notice: unread.notice)
        }
        IhomyPrefs.lastUnreadNotice = Double(unread.notice)
        IhomyPrefs.lastUnreadChat = Double(unread.chat)
    }

    @MainActor
    private static func syncDailyWeather(token: String) async {
        guard IhomyPrefs.dailyWeatherEnabled else { return }
        let today = IhomyDate.string(Date())
        let now = Date()
        let calendar = Calendar.current
        let nowMinute = calendar.component(.hour, from: now) * 60 + calendar.component(.minute, from: now)
        let target = IhomyPrefs.dailyWeatherMinute
        let diff = abs(nowMinute - target)
        let distance = min(diff, 24 * 60 - diff)
        guard distance <= 180 else { return }
        if today == IhomyPrefs.lastWeatherDate {
            if let snapshot = try? await IhomyWeather.fetch(token: token), token == IhomyPrefs.token {
                IhomyNotify.scheduleDailyWeather(
                    title: IhomyWeather.title(snapshot), body: IhomyWeather.body(snapshot), iconCode: snapshot.iconDay)
            }
            return
        }
        guard let snapshot = try? await IhomyWeather.fetch(token: token) else { return }
        let allowed = await IhomyNotify.ensureAuthorization()
        guard allowed, token == IhomyPrefs.token else { return }
        IhomyNotify.scheduleDailyWeather(
            title: IhomyWeather.title(snapshot), body: IhomyWeather.body(snapshot), iconCode: snapshot.iconDay)
        if distance <= 30 {
            IhomyNotify.previewWeather(
                title: IhomyWeather.title(snapshot), body: IhomyWeather.body(snapshot), iconCode: snapshot.iconDay)
        }
        IhomyPrefs.lastWeatherDate = today
    }

    @MainActor
    private static func syncStaleCheck(token: String) async {
        guard LocalSchedules.shared.notificationsEnabled else { return }
        let now = Date().timeIntervalSince1970 * 1000
        let lastSync = IhomyPrefs.reminderSyncAt
        let staleWindow = 7.0 * 24 * 60 * 60 * 1000
        if lastSync > 0, now - lastSync <= staleWindow { return }
        let today = IhomyDate.string(Date())
        if today == IhomyPrefs.lastNudgeDate { return }
        guard let items = try? await IhomyWidgetStore.fetchOccurrences(token: token) else { return }
        let limit = Calendar.current.date(byAdding: .day, value: 2, to: Date()) ?? Date()
        let count = items.filter { item in
            guard !item.done, let date = IhomyDate.date(item.date) else { return false }
            return date >= Calendar.current.startOfDay(for: Date()) && date <= limit
        }.count
        guard count > 0 else { return }
        guard await IhomyNotify.authorizationStatus() == .authorized, token == IhomyPrefs.token,
              LocalSchedules.shared.notificationsEnabled else { return }
        IhomyNotify.postStale(count: count)
        IhomyPrefs.lastNudgeDate = today
    }

    private static func quietHours() -> Bool {
        let hour = Calendar.current.component(.hour, from: Date())
        return hour >= 23 || hour < 6
    }
}

/// AppDelegate:注册通知代理、后台任务与 APNs 设备令牌回调(远程推送令牌留存待后端推送绑定接口就绪)。
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        NotificationRouter.shared.install()
        BackgroundRefresh.register()
        return true
    }

    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        guard identifier == PhotoBackupTransport.identifier else {
            completionHandler()
            return
        }
        PhotoBackupManager.shared.reconnect(completion: completionHandler)
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        UserDefaults.standard.set(token, forKey: "ihomy.push.deviceToken")
        NotificationCenter.default.post(name: .ihomyPushTokenUpdated, object: token)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        NSLog("[ihomy] APNs registration failed: \(error.localizedDescription)")
    }

    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any], fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
        NotificationRouter.shared.install()
        Task {
            await BackgroundRefresh.runBackgroundSync()
            completionHandler(.newData)
        }
    }
}

extension Notification.Name {
    static let ihomyPushTokenUpdated = Notification.Name("ihomy.push.tokenUpdated")
}
