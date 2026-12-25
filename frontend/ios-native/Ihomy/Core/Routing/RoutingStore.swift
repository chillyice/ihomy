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
    var mobilePath: [NativeRoute] = []
    /// 暖居桌面壳主区路径:根为暖居首页,侧栏或深链压入子页。
    var desktopPath: [NativeRoute] = []

    var homePath: [NativeRoute] = []
    var albumPath: [NativeRoute] = []
    var schedulePath: [NativeRoute] = []
    var chatPath: [NativeRoute] = []
    var mePath: [NativeRoute] = []

    /// 登录前收到的深链,登录成功后由主壳消费。
    var pendingURL: URL?
    /// 小组件 `ihomy://plan?date=` 带来的目标日期。
    var pendingScheduleDate: String?
    /// 清空全部路径(退出登录 / 切换家庭时避免残留上一账号的页面)。
    func reset() {
        homePath = []
        albumPath = []
        schedulePath = []
        chatPath = []
        mePath = []
        tab = .home
        mobileTab = .home
        mobilePath = []
        desktopPath = []
        pendingScheduleDate = nil
    }

    /// 回到首页(手机壳回首页槽位;桌面壳清空主区栈)。
    func goHome() {
        tab = .home
        homePath = []
        mobileTab = .home
        mobilePath = []
        desktopPath = []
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
        desktopPath = [route]
        mobilePath = [Self.mobileRoute(route)]

        switch route {
        case .album, .albumDetail:
            tab = .album
            albumPath = route == .album ? [] : [route]
            mobileTab = .album
        case .schedule, .task, .reminder, .plan, .anniversary:
            tab = .schedule
            mobileTab = .plan
            schedulePath = (route == .plan || route == .schedule) ? [] : [route]
        case .chat, .notifications, .announcements, .shareInbox:
            tab = .chat
            chatPath = route == .chat ? [] : [route]
            mobileTab = .home
            homePath = [route]
        case .settings, .profile, .storeAccount, .family, .familySwitch, .recycle, .ops:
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
        if url.scheme?.lowercased() == "ihomy" {
            handleCustomScheme(url)
            return
        }
        if url.path == "/" || url.path == "/home" {
            goHome()
            return
        }
        // 站内路径(通知 link、Universal Link)按 path 路由
        if let route = Self.route(forWebPath: url.path, query: url) {
            open(route)
        }
    }

    private func handleCustomScheme(_ url: URL) {
        let host = (url.host ?? "").lowercased()
        let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        switch host {
        case "home":
            goHome()
        case "share":
            open(.shareInbox)
        case "plan":
            pendingScheduleDate = query.first(where: { $0.name == "date" })?.value
            open(.plan)
        case "anniversary":
            open(.anniversary)
        case "book":
            open(.book)
        case "kitchen", "timer":
            open(.kitchen)
        case "album":
            open(.album)
        case "notification", "notifications":
            open(.notifications)
        case "schedule":
            open(.schedule)
        case "task":
            open(.task)
        case "reminder":
            open(.reminder)
        case "chat":
            open(.chat)
        case "health":
            open(.health)
        case "member":
            open(.member)
        case "settings":
            open(.settings)
        case "":
            // ihomy:///plan 这类空 host 形式
            if let route = Self.route(forWebPath: url.path, query: url) { open(route) }
        default:
            let path = url.path.isEmpty ? "/\(host)" : "/\(host)\(url.path)"
            if let route = Self.route(forWebPath: path, query: url) {
                open(route)
            }
        }
    }

    /// 站内路径 → 原生页面(与 Web 路由表保持一致;非原生模块走 Web 容器)。
    static func route(forWebPath path: String, query: URL? = nil) -> NativeRoute? {
        let clean = path.count > 1 && path.hasSuffix("/") ? String(path.dropLast()) : path
        switch clean {
        case "/home", "/":
            return nil
        case "/album":
            return .album
        case "/recycle":
            return .recycle
        case "/reminder":
            return .reminder
        case "/plan":
            return .plan
        case "/anniversary":
            return .anniversary
        case "/task":
            return .task
        case "/schedule", "/calendar":
            return .schedule
        case "/chat":
            return .chat
        case "/notification", "/notifications":
            return .notifications
        case "/announcement", "/announcements":
            return .announcements
        case "/share":
            return .shareInbox
        case "/member", "/members":
            return .member
        case "/family":
            return .family
        case "/family/switch":
            return .familySwitch
        case "/settings":
            return .settings
        case "/profile":
            return .profile
        case "/store", "/store-account":
            return .storeAccount
        case "/ops":
            return .ops
        case "/book", "/ledger":
            return .book
        case "/wish":
            return .wish
        case "/loan":
            return .loan
        case "/item", "/items":
            return .item
        case "/iot":
            return .iot
        case "/health":
            return .health
        case "/blog":
            return .blog
        case "/diary":
            return .diary
        case "/tree":
            return .tree
        case "/circle":
            return .circle
        case "/music":
            return .music
        case "/cinema":
            return .cinema
        case "/library":
            return .library
        case "/kitchen":
            return .kitchen
        case "/games":
            return .games
        case "/games/homestead":
            return .homestead
        case "/games/garden", "/garden":
            return .garden
        case "/tools":
            return .tools
        case "/ai":
            return .assistant
        case "/weather":
            return .web(path: "/weather", title: "天气")
        default:
            // 其余 Web 路由:站内已知页面(如 /games/xxx、/blog/xxx)统一交给容器
            if clean.hasPrefix("/") && clean.count > 1 {
                return .web(path: clean, title: "ihomy")
            }
            return nil
        }
    }
}
