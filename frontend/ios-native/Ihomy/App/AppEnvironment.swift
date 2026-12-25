import SwiftUI
import Observation
import UIKit
import UserNotifications

/// 应用级依赖容器:HTTP 传输、会话、带鉴权 API 客户端、主题与统一路由。
@MainActor
@Observable
final class AppEnvironment {
    let http: HTTPClient
    let session: SessionStore
    let api: APIClient
    let theme: ThemeStore
    let layout = DeviceLayoutStore()
    let router = RoutingStore()

    @ObservationIgnored private var didWireLinks = false

    init(http: HTTPClient = HTTPClient(), storage: SessionStoring = KeychainStore.shared, theme: ThemeStore? = nil) {
        self.http = http
        let session = SessionStore(http: http, storage: storage)
        self.session = session
        self.api = APIClient(http: http, session: session)
        self.theme = theme ?? ThemeStore()
        self.router.tab = .home
    }

    // MARK: - 深链与通知跳转

    /// 登录后的统一深链入口;未登录时暂存,登录成功后由主壳消费。
    func handle(url: URL) {
        if session.state == .authenticated {
            router.handle(url: url)
        } else {
            router.pendingURL = url
        }
    }

    func handle(link: String) {
        let trimmed = link.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        if let url = URL(string: trimmed, relativeTo: AppConfig.serverOrigin) {
            handle(url: url)
        }
    }

    /// 进入已登录主壳 / 回到前台时调用:挂通知点击回调并消费待处理深链。
    func activateAuthenticatedSession() {
        wireDeepLinks()
        if let link = NotificationRouter.shared.consumePendingLink() {
            handle(link: link)
        }
        if let url = router.pendingURL {
            router.pendingURL = nil
            router.handle(url: url)
        }
        BackgroundRefresh.schedule()
    }

    private func wireDeepLinks() {
        guard !didWireLinks else { return }
        didWireLinks = true
        NotificationRouter.shared.install()
        NotificationRouter.shared.onLink = { [weak self] link in
            self?.handle(link: link)
        }
    }

    func signOut() async {
        router.reset()
        await session.logout()
    }

    // MARK: - 系统能力

    /// 请求本地通知权限;同意后注册 APNs(设备令牌已留存,服务端绑定接口就绪后可上报)。
    @discardableResult
    func requestNotificationPermission() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        let granted: Bool
        if settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional {
            granted = true
        } else {
            granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        }
        if granted {
            registerForRemoteNotifications()
        }
        return granted
    }

    func registerForRemoteNotifications() {
        UIApplication.shared.registerForRemoteNotifications()
    }

    func openSystemSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }
}
