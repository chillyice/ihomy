import SwiftUI

struct MainTabView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var selection: Tab = .home

    enum Tab: Hashable {
        case home, album, schedule, chat, me
    }

    var body: some View {
        TabView(selection: $selection) {
            HomeView()
                .tabItem { Label("首页", systemImage: "house") }
                .tag(Tab.home)
            PlaceholderModuleView(
                title: "相册",
                icon: "photo.on.rectangle",
                note: "相册与照片将在阶段 1 原生实现。"
            )
            .tabItem { Label("相册", systemImage: "photo.on.rectangle") }
            .tag(Tab.album)
            PlaceholderModuleView(
                title: "日程",
                icon: "calendar",
                note: "日程、提醒与任务将在阶段 1 原生实现。"
            )
            .tabItem { Label("日程", systemImage: "calendar") }
            .tag(Tab.schedule)
            PlaceholderModuleView(
                title: "消息",
                icon: "bubble.left.and.bubble.right",
                note: "聊天与通知将在阶段 2 原生实现。"
            )
            .tabItem { Label("消息", systemImage: "bubble.left.and.bubble.right") }
            .tag(Tab.chat)
            MeView()
                .tabItem { Label("我的", systemImage: "person.crop.circle") }
                .tag(Tab.me)
        }
        .tint(env.theme.palette.brand)
    }
}
