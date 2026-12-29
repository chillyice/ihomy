import SwiftUI
import UIKit

/// 暖居手机壳:逐段翻译 Web `layouts/MobileLayout.vue`。
/// - 根页只有 home / more / me 三 Tab,保留各自状态(对应 KeepAlive);
/// - 其余入口统一压入 `router.mobilePath`,固定页头 + 底部五格常驻(游戏沉浸/登录类除外);
/// - 底栏五格由 `MobileTabsStore` 解析,拍摄键按 `utils/quickCapture.js` 直调系统相机;
/// - 详情返回原根页，再点当前根页回到顶部。
struct MobileShellView: View {
    @Environment(AppEnvironment.self) private var env

    @AppStorage(MobileLocale.storageKey) private var storedLocale = ""
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.chatDockInset) private var chatDockInset
    private var activeRoot: String { env.router.mobileRoot }
    @State private var visitedRoots: Set<String> = ["home"]
    @State private var capturingQuick = false
    @State private var cameraPresented = false
    @State private var morePull = MobileMorePull()
    @State private var scrollCoordinator = MobileScrollCoordinator()

    private var currentRoute: NativeRoute? {
        env.router.mobilePath.last
    }

    private var currentWebPath: String {
        env.hostedPath ?? currentRoute?.mobileWebPath ?? "/home"
    }

    private var isGameRoute: Bool {
        currentRoute != nil && MobileNavigation.isMobileGamePath(currentWebPath)
    }

    private var showTabBar: Bool {
        // Web MobileLayout:route.meta.immersive(当前仅 /tools/light-lab)、游戏与登录类不挂底栏。
        if isGameRoute || WebRouteResolver.isStandalone(currentWebPath) { return false }
        if MobileNavigation.cleanPath(currentWebPath) == "/tools/light-lab" { return false }
        return currentWebPath != "/login" && currentWebPath != "/reset-password"
    }

    /// Web `.mobile-layout.is-chat-route`:外壳锁成一屏;原生聊天页读取 `mobileChatRouteLocked` 后自行改为整屏 flex。
    private var isChatRoute: Bool {
        guard !env.router.mobilePath.isEmpty else { return false }
        if let currentRoute, currentRoute == .chat { return true }
        return MobileNavigation.cleanPath(currentWebPath) == "/chat"
    }

    /// Web `.island-strip`:iPhone、手机布局、竖屏、顶部安全区 ≥54、且还在根 Tab(非子页)。
    private var showIslandBrand: Bool {
        guard env.router.mobilePath.isEmpty else { return false }
        return env.layout.isPhone
            && env.layout.isMobileLayout
            && !env.layout.isLandscape
            && MobileChromeMetrics.topSafeInset >= MobileChromeMetrics.islandMinTopInset
    }

    private var activeLocaleIdentifier: String {
        MobileLocale.resolve(storedLocale)
    }

    /// Web `tabOrder`:仅允许滑到仍在底栏上的外壳 Tab。
    private var swipeTabOrder: [String] {
        let shellTabs = Set(tabs.compactMap { $0.shellTab })
        return ["home", "more", "me"].filter { $0 == activeRoot || shellTabs.contains($0) }
    }

    private var canSwipeRootTabs: Bool {
        env.router.mobilePath.isEmpty
            && !env.mobileTabs.editorOpen
            && !cameraPresented
            && !isGameRoute
    }

    private var showBackToTop: Bool {
        env.router.mobilePath.isEmpty
            && !isGameRoute
            && scrollCoordinator.offset(for: activeRoot) > MobileChromeMetrics.backToTopThreshold
    }

    private var tabs: [ResolvedMobileTab] {
        env.mobileTabs.tabs(env: env)
    }

    private var activeCode: String {
        if env.router.mobilePath.isEmpty { return activeRoot }
        let path = currentWebPath
        if let hit = tabs.first(where: { MobileNavigation.isMobileTabActive($0, path: path) }) {
            return hit.code
        }
        return ""
    }

    var body: some View {
        @Bindable var router = env.router
        @Bindable var mobileTabs = env.mobileTabs
        let palette = env.theme.palette

        ZStack(alignment: .top) {
            Group {
                if palette.isWarm {
                    // Web `html.warm-paper-page`:根底走 88% 纸雾的 home-paper-ground。
                    WarmPaperBackground(palette: palette, washOpacity: 0.88)
                } else {
                    palette.background.ignoresSafeArea()
                }
            }

            // 底栏单独占一行，让导航栈和子页的滚动区域都止于底栏上沿。
            VStack(spacing: 0) {
                NavigationStack(path: $router.mobilePath) {
                    rootWithBrand(palette: palette)
                        .id(env.session.familyScopeKey)
                        .ihomyRouteDestinations()
                        .toolbar(.hidden, for: .navigationBar)
                }
                .environment(scrollCoordinator)
                .environment(\.mobileChatRouteLocked, isChatRoute)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background {
                    MobileRootSwipeView(
                        isEnabled: canSwipeRootTabs,
                        activeRoot: activeRoot,
                        tabOrder: swipeTabOrder,
                        tabBarVisible: showTabBar && env.router.mobilePath.isEmpty,
                        onSwitch: { code in switchRoot(code) }
                    )
                }

                if showTabBar {
                    MobileTabBarView(
                        items: tabs,
                        activeCode: activeCode,
                        capturing: capturingQuick,
                        pull: morePull,
                        onPick: handleTabPick,
                        onEdit: { env.mobileTabs.openEditor() }
                    )
                }
            }

            if showTabBar && !capturingQuick && !cameraPresented && !env.mobileTabs.editorOpen &&
                env.session.isLoggedIn && env.session.user?.role != "OPS" && env.hostedPath == nil {
                let page = currentRoute == nil ? "/" + activeRoot : currentWebPath
                // 从双栏转入单栏时，内嵌相册仍用列表路由。与直接打开详情一样，照片菜单优先。
                let photoPanel = currentRoute == .album && env.router.albumPanel != nil
                if !photoPanel && !WebRouteResolver.isKitchenOrTouch(page) && WindowSeat.allowsMobileShelf(page) {
                    MobileWindowDesk(path: page)
                        .padding(.top, 102)
                        .padding(.bottom, MobileChromeMetrics.tabBarHeight + 76)
                }
            }

            if isGameRoute {
                // Web MobileGameChrome:游戏沉浸态页头/底栏全收起,只留左上角浮动返回。
                Button {
                    if env.hostedBack?() != true { env.router.popMobile() }
                } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 18, weight: .medium))
                        .foregroundStyle(palette.text)
                        .frame(width: 38, height: 38)
                        .background(palette.card.opacity(0.92), in: Circle())
                        .overlay(
                            Circle().strokeBorder(palette.card.opacity(0.55), lineWidth: 1)
                        )
                        .shadow(color: Color.black.opacity(0.16), radius: 10, x: 0, y: 4)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("返回")
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(.top, 8)
                .padding(.leading, 8)
                .zIndex(15)
            }

            if let toastText = env.mobileToastText {
                MobileToastBanner(text: toastText, style: env.mobileToastStyle, palette: palette)
                    .allowsHitTesting(false)
                    .padding(.top, 12)
                    .transition(.opacity.combined(with: .move(edge: .top)))
                    .zIndex(20)
            }

            Group {
                if showBackToTop {
                    MobileBackToTopButton {
                        scrollActiveRootToTop()
                    }
                    .padding(.trailing, chatDockInset > 0 ? 64 : 24)
                    .padding(.bottom, chatDockInset > 0
                        ? ChatDockPosition.mobileBottom - MobileChromeMetrics.backToTopSize + 1
                        : MobileChromeMetrics.tabBarHeight + MobileChromeMetrics.backToTopBottomGap)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .transition(
                        .asymmetric(
                            insertion: .opacity.combined(with: .offset(y: 8)),
                            removal: .opacity.combined(with: .offset(y: 8))
                        )
                    )
                    .zIndex(12)
                }
            }
            .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: showBackToTop)
            // 原生客户端已安装，添加到主屏幕的引导只留给浏览器。
        }
        .environment(\.locale, Locale(identifier: activeLocaleIdentifier))
        .overlay {
            if showTabBar { MobileMorePanel(pull: morePull) }
        }
        .onChange(of: currentWebPath) { _, _ in
            if morePull.phase == .open { morePull.close() }
        }
        .preference(key: AutomaticDisplayRootKey.self, value: activeRoot)
        .sheet(isPresented: $mobileTabs.editorOpen) {
            MobileTabEditorView()
                .presentationDetents([.fraction(0.72)])
                .presentationDragIndicator(.hidden)
                .presentationCornerRadius(16)
                .presentationBackground(env.theme.palette.card)
        }
        .fullScreenCover(isPresented: $cameraPresented) {
            MobileCameraPicker { image in
                cameraPresented = false
                guard let image else {
                    capturingQuick = false
                    return
                }
                Task { await uploadCaptured(image) }
            }
            .ignoresSafeArea()
        }
        .onAppear {
            scrollCoordinator.activeRoot = activeRoot
        }
        .onChange(of: activeRoot) { _, next in
            visitedRoots.insert(next)
            scrollCoordinator.activeRoot = next
        }
        .task {
            await loadMobileTabs()
        }
        .onChange(of: env.session.familyScopeKey) { oldValue, newValue in
            guard oldValue != newValue else { return }
            morePull = MobileMorePull()
            env.resetMobileSessionCaches()
            switchRoot("home")
            Task { await loadMobileTabs() }
        }

    }

    // MARK: - 根页三 Tab(保留状态)

    // 品牌条属于根页。放在导航栈外侧的 inset 会在隐藏系统导航栏时盖住首页标题。
    private func rootWithBrand(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            if showIslandBrand {
                MobileIslandBrandStrip {
                    scrollActiveRootToTop()
                }
                .zIndex(1)
            }
            rootTabs(palette: palette)
        }
    }

    @ViewBuilder
    private func rootTabs(palette: ThemePalette) -> some View {
        ZStack {
            if activeRoot == "home" || visitedRoots.contains("home") {
                rootTab(isActive: activeRoot == "home") {
                    MobileHomeFeedView(onOpenAll: { switchRoot("more") })
                }
            }
            if activeRoot == "more" || visitedRoots.contains("more") {
                rootTab(isActive: activeRoot == "more") {
                    MobileMoreGridView()
                }
            }
            if activeRoot == "me" || visitedRoots.contains("me") {
                rootTab(isActive: activeRoot == "me") {
                    MobileMeView()
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            Group {
                if palette.isWarm {
                    // Web `.mobile-tab-content`:bg + 纸纹 + 全幅 wash + 椭圆晕染(studio 纸底)。
                    WarmStudioPaperBackground(palette: palette)
                        .ignoresSafeArea()
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
        }
    }

    private func rootTab<Content: View>(isActive: Bool, @ViewBuilder content: () -> Content) -> some View {
        content()
            .opacity(isActive ? 1 : 0)
            .allowsHitTesting(isActive)
            .zIndex(isActive ? 1 : 0)
            .accessibilityHidden(!isActive)
    }

    private func switchRoot(_ code: String) {
        if !env.router.mobilePath.isEmpty {
            env.router.openMobile(nil)
        }
        visitedRoots.insert(code)
        scrollCoordinator.activeRoot = code
        if activeRoot != code {
            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.18)) {
                env.router.mobileRoot = code
            }
        }
    }

    private func scrollActiveRootToTop() {
        scrollCoordinator.requestScrollToTop(
            tab: activeRoot,
            animated: !UIAccessibility.isReduceMotionEnabled
        )
    }

    // MARK: - 底栏动作

    private func handleTabPick(_ item: ResolvedMobileTab) {
        if item.capture {
            runQuickCapture()
            return
        }
        if let shell = item.shellTab {
            if shell == activeRoot && env.router.mobilePath.isEmpty { scrollActiveRootToTop() }
            else { switchRoot(shell) }
            return
        }
        guard !item.path.isEmpty else { return }
        if currentWebPath != item.path {
            env.router.pushMobile(MobileNavigation.route(forPath: item.path))
        }
    }

    // MARK: - 快速拍摄(对应 Web `runQuickCapture`)

    private func runQuickCapture() {
        guard !capturingQuick else { return }
        guard env.session.isLoggedIn else {
            env.showMobileToast("登录后才能拍照上传", style: .warning)
            env.router.openMobile(.web(path: "/login", title: "登录"))
            return
        }
        guard MobileQuickCapture.isCameraAvailable else {
            env.showMobileToast("这台设备没有可用的相机，试试从相册选一张", style: .warning)
            return
        }
        capturingQuick = true
        cameraPresented = true
    }

    private func uploadCaptured(_ image: UIImage) async {
        defer { capturingQuick = false }
        do {
            try await MobileQuickCapture.upload(image, env: env)
            env.showMobileToast("已上传到「随手拍」", style: .success)
        } catch {
            // Web 端网页相机取消走 cancel 静默,其余任何失败统一提示 captureFailed。
            env.showMobileToast("拍照上传没有成功，请再试一次", style: .error)
        }
    }

    private func loadMobileTabs() async {
        await env.mobileTabs.loadModules(env: env)
        await env.mobileTabs.ensureSynced(env: env)
    }
}

private struct MobileToastBanner: View {
    let text: String
    let style: MobileToastStyle
    let palette: ThemePalette

    private var tint: Color {
        switch style {
        case .normal: return palette.text
        case .success: return palette.leafInk
        case .warning: return palette.warning
        case .error: return palette.danger
        }
    }

    private var symbol: String {
        switch style {
        case .normal: return "info.circle.fill"
        case .success: return "checkmark.circle.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .error: return "xmark.circle.fill"
        }
    }

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(tint)
            Text(text)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.text)
                .multilineTextAlignment(.leading)
        }
        .padding(.vertical, 9)
        .padding(.horizontal, 14)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .warmShadow(palette, hover: true)
        .padding(.horizontal, 24)
    }
}
