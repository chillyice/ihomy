import SwiftUI

/// 手机壳「更多」页:逐段翻译 Web `components/MobileMoreGrid.vue`。
/// - 模块清单与桌面首页同源(`/home/modules`),经 `MobileNavigation.buildNavGroups` 归并四组;
/// - 暖居每组包一张纸卡(14/10/16 内边距 + 卡底/边线 + 圆角 14),其余主题直接铺在纸面上;
/// - 四列宫格,图标 52×52、圆角 14、品牌色 8%/12% 底,标题 12pt 单行。
struct MobileMoreGridView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(MobileScrollCoordinator.self) private var scrollCoordinator

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 8, alignment: .top), count: 4)

    private var groups: [MobileNavGroup] {
        let userId = env.session.user?.id
        return MobileNavigation.buildNavGroups(
            modules: env.mobileTabs.modules,
            hasOps: env.session.isOps || env.session.isOwner,
            child: WarmFeatureGateVisibility.displayMode(userId: userId) == "child",
            isVisible: { code in
                WarmFeatureGateVisibility.isVisible(featureId: code, userId: userId)
            }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        let isDark = env.theme.mode == .dusk
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Color.clear
                        .frame(height: 0)
                        .id(MobileScrollCoordinator.anchor("more"))
                    ForEach(groups) { group in
                        section(group, palette: palette, isDark: isDark)
                            .padding(.bottom, 24)
                    }
                }
                .padding(.top, 16)
                .padding(.horizontal, 12)
                .padding(.bottom, MobileChromeMetrics.pageBottomInset)
                .background(MobileRootScrollOffsetReader(tab: "more"))
            }
            .background(Color.clear)
            .mobileRootScrollTracking(tab: "more", coordinator: scrollCoordinator)
            .onChange(of: scrollCoordinator.topRequestToken) { _, _ in
                guard scrollCoordinator.shouldScrollToTop(tab: "more") else { return }
                scrollRootToTop(proxy, tab: "more")
            }
        }
        .task {
            await env.mobileTabs.loadModules(env: env)
        }
    }

    private func scrollRootToTop(_ proxy: ScrollViewProxy, tab: String) {
        let anchor = MobileScrollCoordinator.anchor(tab)
        if scrollCoordinator.topRequestAnimated {
            withAnimation(.easeInOut(duration: 0.28)) {
                proxy.scrollTo(anchor, anchor: .top)
            }
        } else {
            proxy.scrollTo(anchor, anchor: .top)
        }
    }

    private func section(_ group: MobileNavGroup, palette: ThemePalette, isDark: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(group.label)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(isDark ? Color(hex: 0xE8DCC8).opacity(0.5) : palette.textSecondary)
                .padding(.leading, 4)
                .padding(.bottom, 12)

            LazyVGrid(columns: columns, spacing: 16) {
                ForEach(group.items) { item in
                    itemCell(item, palette: palette, isDark: isDark)
                }
            }
        }
        .padding(.top, palette.isWarm ? 14 : 0)
        .padding(.horizontal, palette.isWarm ? 10 : 0)
        .padding(.bottom, palette.isWarm ? 16 : 0)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
            }
        }
    }

    private func itemCell(_ item: MobileNavItem, palette: ThemePalette, isDark: Bool) -> some View {
        Button {
            env.router.pushMobile(MobileNavigation.route(forPath: item.path))
        } label: {
            VStack(spacing: 6) {
                MobileMoreIcon(
                    symbol: MobileNavigation.iconSymbol(for: item.code),
                    palette: palette,
                    isDark: isDark
                )
                .frame(width: 52, height: 52)

                Text(item.title)
                    .font(.system(size: 12))
                    .foregroundStyle(isDark ? Color(hex: 0xE8DCC8) : palette.text)
                    .lineLimit(1)
                    .frame(maxWidth: .infinity)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileMoreItemButtonStyle())
        .accessibilityLabel(item.title)
    }
}

/// 宫格图标:52×52 圆角 14,浅色 8% 品牌底 / 深色 12%,按压单独缩到 0.92。
private struct MobileMoreIcon: View {
    let symbol: String
    let palette: ThemePalette
    let isDark: Bool
    @Environment(AppEnvironment.self) private var env
    @Environment(\.moreItemPressed) private var pressed

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(
                    isDark
                        ? palette.brand.opacity(0.12)
                        : Color(hex: 0xB88C6E).opacity(0.08)
                )
            Image(systemName: symbol)
                .font(.system(size: 24))
                .foregroundStyle(isDark ? palette.brand : env.theme.primaryColor)
        }
        .scaleEffect(pressed ? 0.92 : 1)
        .animation(.spring(response: 0.24, dampingFraction: 0.78), value: pressed)
    }
}

private struct MoreItemPressedKey: EnvironmentKey {
    static let defaultValue = false
}

private extension EnvironmentValues {
    var moreItemPressed: Bool {
        get { self[MoreItemPressedKey.self] }
        set { self[MoreItemPressedKey.self] = newValue }
    }
}

private struct MobileMoreItemButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .environment(\.moreItemPressed, configuration.isPressed)
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .opacity(configuration.isPressed ? 0.72 : 1)
            .animation(.easeOut(duration: 0.18), value: configuration.isPressed)
    }
}
