import SwiftUI

// MARK: - 自绘手机页头(对应 Web MobileHeader.vue)

/// 可选的自绘页头,供后续 RouteDestination 替换系统导航栏时接入。
/// 高度 48 + 顶部安全区;左 padding 8(+安全区)、右 12(+安全区),按钮 44×44 圆角 10;
/// 标题 16/600;暖居用 `card-2` + 128px 书布纹(无模糊),其余主题白 92% 毛玻璃 / 深色卡 92%。
/// 用法:替换 RouteDestination 系统导航栏时,在整屏忽略安全区的 `.overlay(alignment: .top)` 中保持
/// `includeSafeAreaTop: true`;若挂到 `.safeAreaInset(edge: .top, spacing: 0)`,传 `includeSafeAreaTop: false`
/// 避免重复加顶部安全区。`showsLeaf` 留 nil 会按当前路由与底栏自动判定叶标。
struct MobilePageHeader<Right: View>: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale

    let title: String
    var showsBack: Bool = true
    var showsHome: Bool = true
    /// 对应 Web `.header-title::before` 叶标:底栏可见、标题非空、且底栏没有当前激活项时才点亮。
    /// 传 nil 时按当前路由/底栏自动判定;显式传 true/false 可覆盖。
    var showsLeaf: Bool? = nil
    var includeSafeAreaTop: Bool = true
    var topInset: CGFloat? = nil
    let onBack: () -> Void
    let onHome: () -> Void
    @ViewBuilder var right: () -> Right

    var body: some View {
        let palette = env.theme.palette
        let isDark = env.theme.mode == .dusk
        let inset = topInset ?? MobileChromeMetrics.topSafeInset

        if includeSafeAreaTop {
            headerContent(palette: palette, isDark: isDark)
                .padding(.top, inset)
                .ignoresSafeArea(edges: .top)
        } else {
            headerContent(palette: palette, isDark: isDark)
        }
    }

    private func headerContent(palette: ThemePalette, isDark: Bool) -> some View {
        let titleColor: Color = isDark && !palette.isLiquid ? Color(hex: 0xE8DCC8) : palette.text
        return HStack(spacing: 4) {
            if showsBack {
                Button(action: onBack) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                }
                .buttonStyle(MobilePageHeaderIconButtonStyle(palette: palette, isDark: isDark))
                .accessibilityLabel(MobileLocale.t("返回", "Back", locale: locale))
            }

            if showsHome {
                Button(action: onHome) {
                    Image(systemName: "house.fill")
                        .font(.system(size: 17, weight: .medium))
                }
                .buttonStyle(MobilePageHeaderIconButtonStyle(palette: palette, isDark: isDark))
                .accessibilityLabel(MobileLocale.t("首页", "Home", locale: locale))
            }

            HStack(spacing: 7) {
                if resolvedShowsLeaf && !title.isEmpty {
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
                    .foregroundStyle(titleColor)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            HStack(spacing: 8) {
                right()
            }
        }
        .padding(.leading, 8)
        .padding(.trailing, 12)
        .frame(height: MobileChromeMetrics.headerHeight)
        .frame(maxWidth: .infinity)
        .modifier(MobileHeaderSurface(palette: palette, isDark: isDark))
    }

    private struct MobileHeaderSurface: ViewModifier {
        let palette: ThemePalette
        let isDark: Bool

        func body(content: Content) -> some View {
            if palette.isLiquid {
                content
                    .liquidSurface(in: Capsule(), fallback: palette.card)
                    .padding(.horizontal, 12)
            } else {
                content.background { classicBackground }
            }
        }

        private var classicBackground: some View {
            ZStack(alignment: .bottom) {
                if palette.isWarm {
                    WarmClothBackground(palette: palette)
                } else {
                    ZStack {
                        Rectangle().fill(.ultraThinMaterial)
                        Rectangle().fill(isDark ? palette.card.opacity(0.92) : Color.white.opacity(0.92))
                    }
                }
                Rectangle()
                    .fill(isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
                    .frame(height: 1)
            }
            .ignoresSafeArea(edges: [.top, .horizontal])
        }
    }

    /// Web 选择器:`.mobile-layout.has-tabbar:not(:has(> .mobile-tabbar .tab-item.active)) > .mobile-header > .header-title:not(:empty)::before`。
    private var resolvedShowsLeaf: Bool {
        if let showsLeaf { return showsLeaf }
        guard let route = env.router.mobilePath.last else { return false }
        let path = route.mobileWebPath
        let clean = MobileNavigation.cleanPath(path)
        if MobileNavigation.isMobileGamePath(path) { return false }
        if clean == "/login" || clean == "/reset-password" || clean == "/tools/light-lab" {
            return false
        }
        let tabs = env.mobileTabs.tabs(env: env)
        return !tabs.contains { MobileNavigation.isMobileTabActive($0, path: path) }
    }
}

extension MobilePageHeader where Right == EmptyView {
    init(
        title: String,
        showsBack: Bool = true,
        showsHome: Bool = true,
        showsLeaf: Bool? = nil,
        includeSafeAreaTop: Bool = true,
        topInset: CGFloat? = nil,
        onBack: @escaping () -> Void,
        onHome: @escaping () -> Void
    ) {
        self.init(
            title: title,
            showsBack: showsBack,
            showsHome: showsHome,
            showsLeaf: showsLeaf,
            includeSafeAreaTop: includeSafeAreaTop,
            topInset: topInset,
            onBack: onBack,
            onHome: onHome,
            right: { EmptyView() }
        )
    }
}

private struct MobilePageHeaderIconButtonStyle: ButtonStyle {
    let palette: ThemePalette
    let isDark: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(isDark && !palette.isLiquid ? Color(hex: 0xE8DCC8) : palette.text)
            .frame(width: 44, height: 44)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(
                        configuration.isPressed
                            ? (isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
                            : Color.clear
                    )
            )
            .scaleEffect(configuration.isPressed ? 0.9 : 1)
            .animation(.spring(response: 0.24, dampingFraction: 0.78), value: configuration.isPressed)
            .contentShape(Rectangle())
    }
}
