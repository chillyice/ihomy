import SwiftUI

/// 把 `NativeRoute` 映射到具体页面;整站所有 `NavigationStack` 共用同一个目的地表。
/// 手机壳下统一接管导航栏:隐藏系统返回键,补 Web `MobileHeader` 的「返回 + 首页 + 标题」,
/// 同时保留各页面自己挂在右上角的 `.toolbar` 操作项(新建、刷新、前进后退等)。
struct RouteDestination: View {
    @Environment(AppEnvironment.self) private var env
    let route: NativeRoute

    @ViewBuilder
    private var destination: some View {
        switch route {
        // 阶段 1 · 家庭核心
        case .album:
            AlbumListView()
        case .photoCascade:
            AlbumListView(initialCascade: true)
        case .albumDetail(let id, let photo):
            AlbumDetailView(albumId: id, photoShareId: photo)
        case .albumShared(let token, let photo):
            AlbumSharedView(token: token, photoShareId: photo)
        case .schedulePage(let filter, let viewMode, let date, let create, let focus):
            ScheduleHubView(initialFilter: filter, initialViewMode: viewMode,
                            initialDate: date, initialCreate: create, initialFocus: focus)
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
        case .settingsSection(let tab):
            SettingsView(initialTab: tab)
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
        case .points:
            PointsView()
        case .achievements:
            AchievementsView()
        case .sharedThings:
            SharedThingsView()

        // 阶段 3 · 生活模块
        case .book:
            BookListView()
        case .bookAction(let tab, let intent):
            BookListView(initialTab: tab, initialIntent: intent)
        case .shopping:
            WishListView(initialShopping: true)
        case .wish:
            WishListView()
        case .loan:
            LoanListView()
        case .item:
            ItemListView()
        case .itemAction(let search, let map):
            ItemListView(initialSearch: search, initialMap: map)
        case .iot:
            IoTListView()
        case .health:
            HealthView()
        case .healthPane(let tab, let metric):
            HealthView(initialTab: tab, initialMetric: metric)
        case .healthShared(let token):
            HealthSharedView(token: token)
        case .weather:
            WeatherView()
        case .vault:
            VaultView()
        case .storageFiles:
            StorageFilesView()
        case .baiduCallback:
            BaiduCallbackView(url: env.router.pendingBaiduCallbackURL)
        case .blog:
            BlogListView()
        case .blogDetail(let id):
            BlogDetailView(blogId: id)
        case .blogEdit(let id):
            BlogEditView(blogId: id)
        case .diary:
            DiaryListView()
        case .diaryBook(let authorId, let entry):
            DiaryBookView(authorId: authorId, entryId: entry)
        case .diaryEdit(let id):
            DiaryEditView(diaryId: id)
        case .tree:
            MemberListView(initialTree: true)
        case .circle:
            CircleListView()

        // 阶段 4 · 娱乐、工具与独立页
        case .music:
            MusicHomeView()
        case .cinema:
            CinemaHomeView()
        case .cinemaDetail(let itemId, let episode):
            CinemaDetailView(itemId: itemId, initialEpisodeId: episode)
        case .libraryBook(let id):
            LibraryHomeView(initialBookId: id)
        case .library:
            LibraryHomeView()
        case .libraryEdit(let id):
            LibraryEditView(bookId: id)
        case .kitchen:
            KitchenHomeView()
        case .kitchenIngredients:
            KitchenIngredientView()
        case .kitchenRecipeDetail(let id):
            KitchenRecipeDetailView(recipeId: id)
        case .kitchenRecipeEdit(let id):
            KitchenRecipeEditView(recipeId: id)
        case .games:
            WebModuleView(path: "/games", title: "游戏")
        case .homestead:
            // 瓦舍炊烟是服务端裁决的 Web 游戏运行时,保留 WKWebView 边界。
            WebModuleView(path: "/games/homestead", title: "瓦舍炊烟")
        case .garden:
            // 旧深链仍可打开，正式站没有可嵌入的独立花园路由。
            ContentUnavailableView("家圃时光暂未开放", systemImage: "leaf",
                                   description: Text("开放后可从家庭首页进入。"))
        case .tools:
            ToolsHomeView()
        case .tool(let id):
            toolDestination(id)
        case .ops:
            OpsHomeView()
        case .kada:
            KadaView()
        case .bitPouch:
            BitPouchView()
        case .bitPouchTools:
            BitPouchToolsView()
        case .wallpaper:
            WallpaperView()
        case .help:
            HelpView()
        case .appDownload:
            AppDownloadView()
        case .resetPassword:
            ResetPasswordView()
        case .privacy:
            PrivacyView()
        case .web(let path, let title):
            WebModuleView(path: path, title: title)
        }
    }

    @ViewBuilder
    private func toolDestination(_ id: String) -> some View {
        switch id {
        case "image": ImageToolView()
        case "file": FileToolView()
        case "color": ColorToolView()
        case "unit": UnitToolView()
        case "world-time": WorldTimeToolView()
        case "almanac": AlmanacToolView()
        case "markdown": MarkdownReaderToolView()
        case "loan": LoanCalculatorToolView()
        default:
            WebModuleView(path: "/tools/\(id)", title: ToolsToolCatalog.title(for: id))
        }
    }

    var body: some View {
        destination
            .modifier(MobileDestinationChrome(route: route))
    }
}

/// 子页向手机页头报告编辑状态。返回和首页都要先处理还没保存的修改。
struct MobileDraftPreference: PreferenceKey {
    enum Status { case clean, edited, saving }
    static let defaultValue = Status.clean
    static func reduce(value: inout Status, nextValue: () -> Status) {
        value = nextValue()
    }
}

/// 手机壳子页导航栏样式:对应 Web `MobileHeader.vue`。
/// 游戏沉浸路由收起导航栏(由外壳提供左上角浮动返回按钮)。
private struct MobileDestinationChrome: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let route: NativeRoute
    @State private var draftStatus = MobileDraftPreference.defaultValue
    @State private var confirmingExit = false
    @State private var exitToHome = false

    private func deferExit(home: Bool) -> Bool {
        if draftStatus == .clean { return false }
        if draftStatus == .edited {
            exitToHome = home
            confirmingExit = true
        }
        return true
    }

    func body(content: Content) -> some View {
        let path = env.hostedPath ?? route.mobileWebPath
        // 站内重定向会更新 hostedPath。切换工具栏的可见性时保持内容节点和 WKWebView 的身份。
        let standalone = WebRouteResolver.isStandalone(path)
        if env.layout.isMobileLayout && env.session.isLoggedIn {
            let palette = env.theme.palette
            let isDark = env.theme.mode == .dusk
            let hidden = standalone || MobileNavigation.isMobileGamePath(path)
            let headerTint = isDark ? Color(hex: 0xE8DCC8) : palette.text
            let barBackground: Color = {
                if palette.isWarm { return palette.cardSecondary }
                return isDark ? palette.card.opacity(0.92) : Color.white.opacity(0.92)
            }()
            let hostedTitle = env.hostedPath.map { MobileNavigation.mobileHeaderTitle(forPath: $0) } ?? ""
            let title = hostedTitle.isEmpty ? MobileNavigation.mobileHeaderTitle(for: route) : hostedTitle
            let showTabBar = !MobileNavigation.isMobileGamePath(path)
                && path != "/login"
                && path != "/reset-password"
                && path != "/tools/light-lab"
            let hasActiveTab = env.mobileTabs.tabs(env: env).contains {
                MobileNavigation.isMobileTabActive($0, path: path)
            }
            // Web `.mobile-layout.has-tabbar:not(:has(> .mobile-tabbar .tab-item.active))
            // > .mobile-header > .header-title:not(:empty)::before`:当前模块未固定到底栏时,
            // 页头标题前补 7×7 叶绿定位点(border-radius: 2px 6px → TL2/TR6/BR2/BL6)。
            let showLeafMarker = showTabBar && !hasActiveTab && !title.isEmpty
            content
                .toolbar(hidden ? .hidden : .visible, for: .navigationBar)
                .toolbar(standalone ? .hidden : .automatic, for: .tabBar)
                .navigationBarTitleDisplayMode(.inline)
                .navigationBarBackButtonHidden(true)
                .onPreferenceChange(MobileDraftPreference.self) { draftStatus = $0 }
                .alert("放弃本次修改？", isPresented: $confirmingExit) {
                    Button("继续编辑", role: .cancel) {}
                    Button("放弃修改", role: .destructive) {
                        if exitToHome { env.router.goHome() } else { env.router.popMobile() }
                    }
                }
                .toolbar {
                    ToolbarItemGroup(placement: .topBarLeading) {
                        Button {
                            if deferExit(home: false) { return }
                            if env.hostedBack?() != true { env.router.popMobile() }
                        } label: {
                            Image(systemName: "arrow.left")
                                .font(.system(size: 18, weight: .medium))
                                .frame(width: 44, height: 44)
                        }
                        .accessibilityLabel("返回")
                        Button {
                            if deferExit(home: true) { return }
                            env.router.openMobile(nil)
                        } label: {
                            Image(systemName: "house.fill")
                                .font(.system(size: 18, weight: .medium))
                                .frame(width: 44, height: 44)
                        }
                        .accessibilityLabel("首页")
                    }
                    .ihomyToolbarBackground(hidden: palette.isWarm)
                    ToolbarItem(placement: .principal) {
                        HStack(spacing: 7) {
                            if showLeafMarker {
                                UnevenRoundedRectangle(
                                    topLeadingRadius: 2,
                                    bottomLeadingRadius: 6,
                                    bottomTrailingRadius: 2,
                                    topTrailingRadius: 6,
                                    style: .continuous
                                )
                                .fill(palette.leaf)
                                .frame(width: 7, height: 7)
                            }
                            Text(title)
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(headerTint)
                                .lineLimit(1)
                                .truncationMode(.tail)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .ihomyToolbarBackground(hidden: palette.isWarm)
                }
                .tint(headerTint)
                .toolbarBackground(barBackground, for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
                .toolbarColorScheme(isDark ? .dark : .light, for: .navigationBar)
        } else {
            content
                .toolbar(standalone ? .hidden : .automatic, for: .navigationBar, .tabBar)
                // 平板子页已在导航栏内显示标题。大标题会重复绘制，且在首帧覆盖首行工具栏。
                .navigationBarTitleDisplayMode(.inline)
        }
    }
}

extension ToolbarContent {
    /// 暖色页头复用整条背景，避免 iOS 26 在导航箭头和首页按钮下额外绘制亮色玻璃。
    @ToolbarContentBuilder
    func ihomyToolbarBackground(hidden: Bool) -> some ToolbarContent {
        if #available(iOS 26.0, *), hidden {
            self.sharedBackgroundVisibility(.hidden)
        } else {
            self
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
