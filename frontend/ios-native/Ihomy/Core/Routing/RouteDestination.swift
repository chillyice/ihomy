import SwiftUI

/// 把 `NativeRoute` 映射到具体页面;整站所有 `NavigationStack` 共用同一个目的地表。
struct RouteDestination: View {
    let route: NativeRoute

    var body: some View {
        switch route {
        // 阶段 1 · 家庭核心
        case .album:
            AlbumListView()
        case .albumDetail(let id):
            AlbumDetailView(albumId: id)
        case .schedule:
            ScheduleHubView()
        case .task:
            TaskListView()
        case .reminder:
            ReminderListView()
        case .plan:
            PlanListView()
        case .anniversary:
            AnniversaryListView()
        case .member:
            MemberListView()
        case .family:
            FamilyView()
        case .familySwitch:
            FamilySwitchView()
        case .settings:
            SettingsView()
        case .profile:
            ProfileView()
        case .storeAccount:
            StoreAccountView()
        case .recycle:
            RecycleBinView()

        // 阶段 2 · 系统入口
        case .chat:
            ChatRootView()
        case .notifications:
            NotificationListView()
        case .announcements:
            AnnouncementListView()
        case .shareInbox:
            ShareInboxView()

        // 阶段 3 · 生活模块
        case .book:
            BookListView()
        case .wish:
            WishListView()
        case .loan:
            LoanListView()
        case .item:
            ItemListView()
        case .iot:
            IoTListView()
        case .health:
            HealthView()
        case .blog:
            BlogListView()
        case .diary:
            DiaryListView()
        case .tree:
            TreeView()
        case .circle:
            CircleListView()

        // 阶段 4 · 娱乐与工具(Web 运行时模块走带登录态的内嵌容器)
        case .music:
            WebModuleView(path: "/music", title: "音乐")
        case .cinema:
            WebModuleView(path: "/cinema", title: "放映厅")
        case .library:
            WebModuleView(path: "/library", title: "图书")
        case .kitchen:
            WebModuleView(path: "/kitchen", title: "厨房")
        case .games:
            WebModuleView(path: "/games", title: "游戏")
        case .homestead:
            WebModuleView(path: "/games/homestead", title: "瓦舍炊烟")
        case .garden:
            WebModuleView(path: "/games/garden", title: "家圃时光")
        case .tools:
            WebModuleView(path: "/tools", title: "工具箱")
        case .assistant:
            WebModuleView(path: "/ai", title: "AI 助手")
        case .ops:
            WebModuleView(path: "/ops", title: "运维")
        case .web(let path, let title):
            WebModuleView(path: path, title: title)
        }
    }
}

extension View {
    /// 给 `NavigationStack` 根页统一挂上 `NativeRoute` 目的地表。
    func ihomyRouteDestinations() -> some View {
        navigationDestination(for: NativeRoute.self) { route in
            RouteDestination(route: route)
        }
    }
}
