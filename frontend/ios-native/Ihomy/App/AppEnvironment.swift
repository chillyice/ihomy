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
    let appLock = DeviceAppLock()
    let circlePolicy = CirclePolicyStore()
    private(set) var switchingFamilyId: Int64?
    @ObservationIgnored var shortcutBookDraft: ShortcutBookDraft?
    var quickTool: FamilyQuickTool?
    var reminderConfirmation: ReminderNotice.Confirmation?
    let warmBackground = WarmBackgroundStore()
    // WebView 内的 pushState 也应驱动手机外壳收起页头与底栏。
    private(set) var hostedPath: String?
    private(set) var hostedBack: (() -> Bool)?
    @ObservationIgnored private var hostedOwner: ObjectIdentifier?

    func registerHost(_ owner: ObjectIdentifier, path: String, back: @escaping () -> Bool) {
        if hostedOwner != owner {
            hostedOwner = owner
            hostedBack = back
        }
        if hostedPath != path { hostedPath = path }
    }

    func clearHost(_ owner: ObjectIdentifier) {
        guard hostedOwner == owner else { return }
        hostedOwner = nil
        hostedBack = nil
        hostedPath = nil
    }
    let layout = DeviceLayoutStore()
    let router = RoutingStore()
    let mobileTabs: MobileTabsStore

    @ObservationIgnored private var didWireLinks = false

    // MARK: - 手机壳全局轻提示(对应 Web ElMessage)

    /// 挂在手机壳最顶层:切换家庭后外壳回到首页仍能看到成功/失败提示。
    var mobileToastText: String?
    var mobileToastStyle: MobileToastStyle = .normal
    @ObservationIgnored private var mobileToastTask: Task<Void, Never>?

    func showMobileToast(_ text: String, style: MobileToastStyle = .normal) {
        mobileToastTask?.cancel()
        mobileToastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { mobileToastText = text }
        mobileToastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            guard let self, self.mobileToastText == text else { return }
            withAnimation(.easeIn(duration: 0.2)) { self.mobileToastText = nil }
        }
    }

    init(http: HTTPClient = HTTPClient(), storage: SessionStoring = KeychainStore.shared, theme: ThemeStore? = nil) {
        self.http = http
        let session = SessionStore(http: http, storage: storage)
        self.session = session
        self.api = APIClient(http: http, session: session)
        self.theme = theme ?? ThemeStore()
        self.mobileTabs = MobileTabsStore()
        self.router.tab = .home
    }

    // MARK: - 深链与通知跳转

    /// 登录后的统一深链入口;未登录时暂存,登录成功后由主壳消费。
    /// `/privacy`、`/login?...`、`/reset-password?...` 在未登录态直接交给登录页处理(对应 Web 公共路由)。
    func handle(url: URL) {
        guard let path = WebRouteResolver.internalPath(for: url) else { return }
        if session.state == .authenticated {
            router.publicShare = nil
            router.handle(url: url)
        } else if session.state == .booting || !handleLoggedOut(url: url, path: path) {
            router.pendingURL = url
        }
    }

    /// 首次启动接收链接时，先等钥匙串恢复，再选择登录后目的地或匿名分享页。
    func activateLoggedOutSession() {
        guard let url = router.pendingURL,
              let path = WebRouteResolver.internalPath(for: url) else { return }
        _ = handleLoggedOut(url: url, path: path)
    }

    private func handleLoggedOut(url: URL, path: String) -> Bool {
        router.publicShare = nil
        if let route = WebRouteResolver.route(for: path, query: url) {
            switch route {
            case .albumShared, .healthShared:
                router.pendingURL = nil
                router.publicShare = route
                return true
            default:
                break
            }
        }
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        var query: [String: String] = [:]
        for item in items {
            if let value = item.value { query[item.name] = value }
        }
        guard ["/privacy", "/login", "/reset-password"].contains(path) else { return false }
        router.pendingURL = nil
        switch path {
        case "/privacy":
            router.pendingLoginQuery["privacy"] = "1"
            return true
        case "/login":
            router.pendingLoginQuery.merge(query) { _, new in new }
            return true
        case "/reset-password":
            router.pendingResetToken = query["token"]
            router.pendingResetPassword = true
            return true
        default:
            return false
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
        router.publicShare = nil
        wireDeepLinks()
        NativeUpdateCenter.shared.checkIfDue(in: self)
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

    /// 所有入口共用同一个切换过程。退出、重新登录后，旧请求不能替换新会话。
    func switchFamily(to id: Int64, setDefault: Bool?) async throws -> Bool {
        guard session.isLoggedIn, switchingFamilyId == nil else { return false }
        let generation = session.sessionGeneration
        switchingFamilyId = id
        defer { switchingFamilyId = nil }
        let response: TokenResponse = try await api.post(
            "/auth/family/switch",
            body: FamilySwitchRequest(familyId: id, setDefault: setDefault)
        )
        guard generation == session.sessionGeneration, !Task.isCancelled else { return false }
        session.applySessionResponse(response)
        resetMobileSessionCaches()
        return true
    }

    /// 退出登录 / 切换账号或家庭时清空手机端会话级缓存(底栏偏好、随手拍相册 id 与模块)。
    func resetMobileSessionCaches() {
        mobileTabs.resetAll()
        MobileQuickCapture.resetCache()
    }

    func signOut() async {
        resetMobileSessionCaches()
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
        return granted
    }

    func registerForRemoteNotifications() {
        guard DailyPush.supported, !session.isReview, session.isLoggedIn,
              session.accountGate.phase == .ready, DailyPush.shared.preferences.enabled else { return }
        UIApplication.shared.registerForRemoteNotifications()
    }

    func openSystemSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }
}

/// 手机壳轻提示样式(成功 → 叶绿、警告 → 提示色、失败 → 危险色)。
enum MobileToastStyle {
    case normal
    case success
    case warning
    case error
}
