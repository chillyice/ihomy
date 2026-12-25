import SwiftUI

/// 五 Tab 主壳:每个 Tab 各持一个 `NavigationStack`,路径数组放在 `RoutingStore` 以便深链跨 Tab 跳转。
struct MainTabView: View {
    @Environment(AppEnvironment.self) private var env

    enum Tab: Hashable {
        case home, album, schedule, chat, me
    }

    var body: some View {
        @Bindable var router = env.router
        TabView(selection: $router.tab) {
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
