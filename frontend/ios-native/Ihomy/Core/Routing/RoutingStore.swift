import Foundation
import Observation

/// 跨 Tab 的统一路由:深链、小组件跳转、通知点击与 Web 容器内 `ihomy://` 链接都走这里。
/// 每个 Tab 根视图各自持有 `NavigationStack(path:)`,共享本对象里的路径数组。
/// 手机底部栏槽位:对齐 Web `DEFAULT_MOBILE_TABS = ['home','album','capture','plan','me']`。
enum MobileTab: String, CaseIterable, Hashable {
    case home
    case album
    case capture
    case plan
    case me
    case more
}

@MainActor
@Observable
final class RoutingStore {
    // 旧版五 Tab 外壳(光尘 / 流动玻璃桌面)使用。
    var tab: MainTabView.Tab = .home
    /// 旧版手机槽位(保留供旧路由字段兼容;新手机壳统一使用 `mobilePath`)。
    var mobileTab: MobileTab = .home
    /// 暖居手机壳子页栈:根为 home / more / me 任一外壳页,压栈后显示 Web 风格页头。
    var mobilePath: [NativeRoute] = [] {
        didSet { if oldValue.contains(.album), !mobilePath.contains(.album) { albumPanel = nil } }
    }
    var mobileRoot = "home"
    // 仅本次浏览会话保留手动打开的相册，自动预览不改变窄屏首屏。
    var albumPanel: Int64? {
        didSet { if albumPanel != oldValue { albumPhotoAnchor = nil } }
    }
    var albumPhotoAnchor: Int64?
    /// 暖居桌面壳主区路径:根为暖居首页,侧栏或深链压入子页。
    var desktopPath: [NativeRoute] = [] {
        didSet { if oldValue.contains(.album), !desktopPath.contains(.album) { albumPanel = nil } }
    }

    var homePath: [NativeRoute] = []
    var albumPath: [NativeRoute] = []
    var schedulePath: [NativeRoute] = []
    var chatPath: [NativeRoute] = []
    var mePath: [NativeRoute] = []

    /// 登录前收到的深链,登录成功后由主壳消费。
    var pendingURL: URL?
    var pendingTaggedRecipe: String?
    /// 未登录时只展示服务端明确开放的只读分享页。
    var publicShare: NativeRoute?
    /// 未登录深链 `/privacy`、`/login?register=1&invite=...` 带给登录页的查询参数(登录页消费后清空)。
    var pendingLoginQuery: [String: String] = [:]
    /// 未登录深链 `/reset-password?token=...` 的打开请求(登录页消费后清空)。
    var pendingResetPassword = false
    var pendingResetToken: String?
    /// 小组件 `ihomy://plan?date=` 带来的目标日期。
    var pendingScheduleDate: String?
    /// `/plan?kind=ANNIVERSARY&id=` 等带来的待打开日程详情。
    var pendingScheduleDetailKind: String?
    var pendingScheduleDetailId: String?
    /// 百度网盘 OAuth 回调 URL(保留 code/state 查询参数)。
    var pendingBaiduCallbackURL: URL?
    /// `/chat?target=assistant` 深链待打开的会话目标。
    var pendingChatTarget: String?
    /// 清空全部路径(退出登录 / 切换家庭时避免残留上一账号的页面)。
    func reset() {
        pendingTaggedRecipe = nil
        homePath = []
        albumPath = []
        schedulePath = []
        chatPath = []
        mePath = []
        tab = .home
        mobileTab = .home
        mobileRoot = "home"
        albumPanel = nil
        albumPhotoAnchor = nil
        mobilePath = []
        desktopPath = []
        pendingLoginQuery = [:]
        pendingResetPassword = false
        pendingResetToken = nil
        pendingScheduleDate = nil
        pendingScheduleDetailKind = nil
        pendingScheduleDetailId = nil
        pendingBaiduCallbackURL = nil
        pendingURL = nil
        publicShare = nil
        pendingChatTarget = nil
    }

    /// 回到首页(手机壳回首页槽位;桌面壳清空主区栈)。
    func goHome() {
        pendingTaggedRecipe = nil
        tab = .home
        homePath = []
        mobileTab = .home
        mobileRoot = "home"
        albumPanel = nil
        albumPhotoAnchor = nil
        mobilePath = []
        desktopPath = []
    }

    /// 分屏跨越外壳断点时复制当前路径，避免重新打开上一轮未清空的子页面。
    func adaptLayout(mobile: Bool, warm: Bool) {
        if mobile {
            if warm {
                mobilePath = desktopPath.map { Self.mobileRoute($0) }
            } else {
                switch tab {
                case .home: mobilePath = homePath
                case .album: mobilePath = [.album] + albumPath
                case .schedule: mobilePath = [.schedule] + schedulePath
                case .chat: mobilePath = [.chat] + chatPath
                case .me:
                    if mePath.isEmpty { mobileRoot = "me" }
                    mobilePath = mePath
                }
            }
        } else if warm {
            desktopPath = mobilePath
        } else if let destination = mobilePath.last {
            open(destination)
        } else {
            tab = mobileRoot == "me" ? .me : .home
            if tab == .home { homePath = [] } else { mePath = [] }
        }
    }

    /// 手机壳当前导航栈路径(统一栈,不再按旧槽位拆多套)。
    var mobileCurrentPath: [NativeRoute] { mobilePath }

    /// 手机壳路由修正:Web `/plan` 对应日程页(`.schedule`),而非独立家庭计划页。
    private static func mobileRoute(_ route: NativeRoute) -> NativeRoute {
        switch route {
        case .plan: return .schedule
        default: return route
        }
    }

    /// 压入手机子页(对应 Web `router.push(path)`)。
    func pushMobile(_ route: NativeRoute) {
        mobilePath.append(Self.mobileRoute(route))
    }

    /// 替换手机子页栈;传 nil 回外壳根页。
    func openMobile(_ route: NativeRoute?) {
        mobilePath = route.map { [Self.mobileRoute($0)] } ?? []
    }

    /// 手机页头返回:只退一级。
    func popMobile() {
        guard !mobilePath.isEmpty else { return }
        mobilePath.removeLast()
    }

    /// 旧版手机底部栏切换槽位(保留兼容;新手机壳由 `MobileTabBarView` 直接操作根页与 `mobilePath`)。
    func selectMobileTab(_ next: MobileTab) {
        switch next {
        case .capture:
            break
        case .home:
            mobileTab = .home
        case .album:
            mobileTab = .album
        case .plan:
            mobileTab = .plan
        case .me:
            mobileTab = .me
        case .more:
            mobileTab = .more
        }
        tab = legacyTab(for: next)
    }

    private func legacyTab(for mobile: MobileTab) -> MainTabView.Tab {
        switch mobile {
        case .home, .capture, .more: return .home
        case .album: return .album
        case .plan: return .schedule
        case .me: return .me
        }
    }

    /// 打开模块级目的地:同步更新旧五 Tab、暖居手机壳与桌面壳三套状态,
    /// 由当前渲染的外壳消费对应字段。
    func open(_ route: NativeRoute) {
        pendingTaggedRecipe = nil
        desktopPath = [route]
        mobilePath = [Self.mobileRoute(route)]

        switch route {
        case .album, .albumDetail, .albumShared, .photoCascade:
            tab = .album
            albumPath = route == .album ? [] : [route]
            mobileTab = .album
        case .schedule, .schedulePage, .task, .reminder, .plan, .anniversary:
            tab = .schedule
            mobileTab = .plan
            schedulePath = (route == .plan || route == .schedule) ? [] : [route]
        case .chat, .notifications, .announcements, .shareInbox:
            tab = .chat
            chatPath = route == .chat ? [] : [route]
            mobileTab = .home
            homePath = [route]
        case .settings, .settingsSection, .profile, .storeAccount, .family, .familySwitch, .recycle, .ops:
            tab = .me
            mePath = [route]
            mobileTab = .me
        default:
            tab = .me
            mePath = [route]
            mobileTab = .home
            homePath = [route]
        }
    }

    /// 处理 `ihomy://...` 自定义 Scheme 与站内路径 / Universal Link。
    func handle(url: URL) {
        guard let path = WebRouteResolver.internalPath(for: url) else { return }
        if path == "/" || path == "/home" {
            goHome()
            return
        }
        let items = URLComponents(url: url, resolvingAgainstBaseURL: true)?.queryItems ?? []
        func value(_ key: String) -> String? { items.first(where: { $0.name == key })?.value }
        switch path {
        case "/chat":
            pendingChatTarget = value("target")
        case "/plan", "/schedule", "/calendar":
            // date、focus、new 随路由进入目标页，通知单独传入的日期不应覆盖新深链。
            pendingScheduleDate = nil
            pendingScheduleDetailKind = nil
            pendingScheduleDetailId = nil
            if let kind = value("kind"), !kind.isEmpty, let id = value("id"), let number = Int64(id), number > 0 {
                pendingScheduleDetailKind = kind.uppercased()
                pendingScheduleDetailId = id
            }
        case "/storage/baidu/callback":
            pendingBaiduCallbackURL = url
        default:
            break
        }
        if let route = Self.route(forWebPath: path, query: url) { open(route) }
    }

    /// 站内路径 → 原生页面:静态页、参数页与旧路径重定向统一由 `WebRouteResolver` 解析;
    /// 只有游戏等 Web 运行时页面保留 `.web` 容器。
    static func route(forWebPath path: String, query: URL? = nil) -> NativeRoute? {
        if let route = WebRouteResolver.route(for: path, query: query) {
            return route
        }
        return nil
    }
}
