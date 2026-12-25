import SwiftUI

/// 暖居手机壳:对齐 Web `MobileLayout.vue` / `MobileTabBar.vue`。
/// 默认五槽:首页(家庭动态) / 相册 / 居中拍摄 / 计划 / 我的;
/// 底部 56pt 布纹栏 + 顶部 3pt 选中指示条 + 上浮 50pt 圆形拍摄键。
struct MobileShellView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var showQuickCapture = false

    var body: some View {
        @Bindable var router = env.router
        let palette = env.theme.palette
        ZStack(alignment: .bottom) {
            ZStack {
                tabStack(isActive: router.mobileTab == .home) {
                    NavigationStack(path: $router.homePath) {
                        MobileHomeFeedView()
                            .ihomyRouteDestinations()
                    }
                }
                tabStack(isActive: router.mobileTab == .album) {
                    NavigationStack(path: $router.albumPath) {
                        AlbumListView()
                            .ihomyRouteDestinations()
                            .ihomyWarmNavigationChrome()
                    }
                }
                tabStack(isActive: router.mobileTab == .plan) {
                    NavigationStack(path: $router.schedulePath) {
                        ScheduleHubView()
                            .ihomyRouteDestinations()
                            .ihomyWarmNavigationChrome()
                    }
                }
                tabStack(isActive: router.mobileTab == .me || router.mobileTab == .more) {
                    NavigationStack(path: $router.mePath) {
                        if router.mobileTab == .more {
                            MobileMoreGridView()
                                .toolbar(.hidden, for: .navigationBar)
                                .ihomyRouteDestinations()
                        } else {
                            MobileMeView()
                                .ihomyRouteDestinations()
                        }
                    }
                }
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                Color.clear.frame(height: 56)
            }

            tabBar(palette: palette)
        }
        .background {
            if palette.isWarm {
                WarmPaperBackground(palette: palette)
            } else {
                palette.background.ignoresSafeArea()
            }
        }
        .sheet(isPresented: $showQuickCapture) {
            QuickCaptureSheet()
        }
    }

    /// 保留各槽位的视图状态(对应 Web `KeepAlive`),仅切换显隐与命中。
    private func tabStack<Content: View>(isActive: Bool, @ViewBuilder content: () -> Content) -> some View {
        content()
            .opacity(isActive ? 1 : 0)
            .allowsHitTesting(isActive)
            .zIndex(isActive ? 1 : 0)
            .accessibilityHidden(!isActive)
    }

    // MARK: - 底部栏

    private func tabBar(palette: ThemePalette) -> some View {
        let activeIndex = indicatorIndex
        return VStack(spacing: 0) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
            HStack(spacing: 0) {
                tabButton(.home, index: 0, title: "首页", icon: "house.fill", palette: palette)
                tabButton(.album, index: 1, title: "相册", icon: "photo.on.rectangle", palette: palette)
                captureButton(palette: palette)
                tabButton(.plan, index: 3, title: "计划", icon: "calendar", palette: palette)
                tabButton(.me, index: 4, title: "我的", icon: "person.fill", palette: palette)
            }
            .frame(height: 56)
        }
        .background(
            WarmClothBackground(palette: palette)
                .ignoresSafeArea(edges: .bottom)
        )
        .overlay(alignment: .topLeading) {
            if let activeIndex {
                GeometryReader { proxy in
                    let slotWidth = proxy.size.width / 5
                    Capsule()
                        .fill(palette.isWarm ? palette.leaf.opacity(0.85) : palette.brand)
                        .frame(width: 28, height: 3)
                        .position(x: slotWidth * CGFloat(activeIndex) + slotWidth / 2, y: 2)
                }
                .allowsHitTesting(false)
            }
        }
        .overlay(alignment: .top) {
            LinearGradient(
                colors: [palette.line, .clear],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: 8)
            .allowsHitTesting(false)
        }
    }

    private var indicatorIndex: Int? {
        switch env.router.mobileTab {
        case .home: return 0
        case .album: return 1
        case .plan: return 3
        case .me: return 4
        case .more: return nil
        case .capture: return nil
        }
    }

    private func tabButton(_ tab: MobileTab, index: Int, title: String, icon: String, palette: ThemePalette) -> some View {
        let active = env.router.mobileTab == tab
        let tint = active ? (palette.isWarm ? palette.leafInk : palette.brand) : palette.textSecondary
        return Button {
            env.router.selectMobileTab(tab)
            switch tab {
            case .home: env.router.homePath = []
            case .album: env.router.albumPath = []
            case .plan: env.router.schedulePath = []
            case .me: env.router.mePath = []
            default: break
            }
        } label: {
            VStack(spacing: 2) {
                Image(systemName: icon)
                    .font(.system(size: 21, weight: active ? .semibold : .regular))
                    .foregroundStyle(tint)
                    .scaleEffect(active ? 1.1 : 1)
                    .offset(y: active ? -2 : 0)
                    .frame(height: 24)
                Text(title)
                    .font(.system(size: 11, weight: active ? .semibold : .regular))
                    .foregroundStyle(tint)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func captureButton(palette: ThemePalette) -> some View {
        Button {
            showQuickCapture = true
        } label: {
            ZStack {
                Circle()
                    .fill(
                        LinearGradient(
                            colors: [palette.brand, palette.brand.opacity(0.78)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .frame(width: 54, height: 54)
                    .overlay(
                        Circle()
                            .strokeBorder(Color.white.opacity(0.92), lineWidth: 3)
                    )
                    .shadow(color: palette.brand.opacity(0.32), radius: 10, x: 0, y: 5)
                Image(systemName: "camera.fill")
                    .font(.system(size: 23, weight: .semibold))
                    .foregroundStyle(.white)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.top, -22)
        .accessibilityLabel("拍摄")
    }
}
