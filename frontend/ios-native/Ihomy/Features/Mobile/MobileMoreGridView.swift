import SwiftUI

/// 手机壳「更多」页:逐段翻译 Web `components/MobileMoreGrid.vue`。
/// - 模块清单与桌面首页同源(`/home/modules`),经 `MobileNavigation.buildNavGroups` 归并四组;
/// - 暖居每组包一张纸卡(14/10/16 内边距 + 卡底/边线 + 圆角 14),其余主题直接铺在纸面上;
/// - 四列宫格,图标 52×52、圆角 14、品牌色 8%/12% 底,标题 12pt 单行。
struct MobileMoreGridView: View {
    var onSelection: (() -> Void)? = nil
    @Environment(AppEnvironment.self) private var env
    @Environment(MobileScrollCoordinator.self) private var scrollCoordinator

    @Environment(\.dynamicTypeSize) private var typeSize

    private var columns: [GridItem] {
        let count = typeSize.isAccessibilitySize ? 2 : 4
        return Array(repeating: GridItem(.flexible(), spacing: 8, alignment: .top), count: count)
    }

    private var groups: [MobileNavGroup] { visibleModuleGroups(env) }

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
                .foregroundStyle(palette.textSecondary)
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
            onSelection?()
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
                    .font(.caption)
                    .foregroundStyle(isDark ? Color(hex: 0xE8DCC8) : palette.text)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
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
// 功能检索沿用全部功能的家庭身份、儿童模式和设备开关。
@MainActor
private func visibleModuleGroups(_ env: AppEnvironment) -> [MobileNavGroup] {
    let userId = env.session.user?.id
    return MobileNavigation.buildNavGroups(
        modules: env.mobileTabs.modules,
        hasOps: env.session.isOps || env.session.isOwner,
        child: WarmFeatureGateVisibility.displayMode(userId: userId) == "child",
        isVisible: { code in WarmFeatureGateVisibility.isVisible(featureId: code, userId: userId) }
    )
}

struct ModuleSearchButton: View {
    @Environment(AppEnvironment.self) private var env
    @State private var presented = false
    @State private var query = ""

    private var matches: [MobileNavItem] {
        let keyword = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return visibleModuleGroups(env).flatMap(\.items).filter { item in
            keyword.isEmpty || item.title.localizedCaseInsensitiveContains(keyword) || item.code.localizedCaseInsensitiveContains(keyword)
        }
    }

    var body: some View {
        Button {
            query = ""
            presented = true
        } label: {
            Image(systemName: "magnifyingglass")
                .font(.body.weight(.medium))
                .foregroundStyle(env.theme.palette.text)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("搜索功能")
        .keyboardShortcut("k", modifiers: .command)
        .sheet(isPresented: $presented) {
            NavigationStack {
                List(matches) { item in
                    Button {
                        presented = false
                        let route = MobileNavigation.route(forPath: item.path)
                        if env.layout.isMobileLayout {
                            env.router.pushMobile(route)
                        } else {
                            env.router.desktopPath = [route]
                        }
                    } label: {
                        Label(item.title, systemImage: MobileNavigation.iconSymbol(for: item.code))
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(env.theme.palette.card)
                }
                .overlay {
                    if !query.isEmpty && matches.isEmpty { ContentUnavailableView.search(text: query) }
                }
                .scrollContentBackground(.hidden)
                .ihomyPageBackground(env.theme.palette)
                .navigationTitle("全部功能")
                .navigationBarTitleDisplayMode(.inline)
                .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "搜索功能")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("关闭") { presented = false }
                    }
                }
            }
            .tint(env.theme.palette.brand)
            .task { await env.mobileTabs.loadModules(env: env) }
        }
    }
}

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
