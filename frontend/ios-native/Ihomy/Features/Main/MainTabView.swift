import SwiftUI

/// 登录后主壳选择:手机 / 窗口 ≤768 一律暖居手机壳;平板与 PC 且暖居主题走暖居桌面壳;其余走旧五 Tab。
/// 与 Web `App.vue` 的 `mobile && !pureOps → MobileLayout`、`warm && !mobile && !pureOps → WarmLayout` 对齐。
struct MainTabView: View {
    @Environment(AppEnvironment.self) private var env

    enum Tab: Hashable {
        case home, album, schedule, chat, me
    }

    var body: some View {
        Group {
            if env.layout.isMobileLayout {
                MobileShellView()
            } else if env.theme.theme == .warm {
                WarmDesktopShellView()
            } else {
                legacyTabView
            }
        }
        .onChange(of: env.layout.isMobileLayout) { _, mobile in
            env.router.adaptLayout(mobile: mobile, warm: env.theme.theme == .warm)
        }
    }

    private var legacyTabView: some View {
        @Bindable var router = env.router
        return TabView(selection: $router.tab) {
            NavigationStack(path: $router.homePath) {
                HomeView()
                    .ihomyRouteDestinations()
            }
            .tabItem { Label("首页", systemImage: "house") }
            .tag(Tab.home)

            NavigationStack(path: $router.albumPath) {
                AlbumListView()
                    .ihomyRouteDestinations()
            }
            .tabItem { Label("相册", systemImage: "photo.on.rectangle") }
            .tag(Tab.album)

            NavigationStack(path: $router.schedulePath) {
                ScheduleHubView()
                    .ihomyRouteDestinations()
            }
            .tabItem { Label("日程", systemImage: "calendar") }
            .tag(Tab.schedule)

            NavigationStack(path: $router.chatPath) {
                ChatRootView()
                    .ihomyRouteDestinations()
            }
            .tabItem { Label("消息", systemImage: "bubble.left.and.bubble.right") }
            .tag(Tab.chat)

            NavigationStack(path: $router.mePath) {
                MeView()
                    .ihomyRouteDestinations()
            }
            .tabItem { Label("我的", systemImage: "person.crop.circle") }
            .tag(Tab.me)
        }
        .tint(env.theme.palette.brand)
    }
}
