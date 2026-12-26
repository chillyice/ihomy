import SwiftUI

/// 登录前只有演示家庭的公开导航。切换表单时保留导航和深浅色偏好，浏览器不接收表单或令牌。
private struct VisitorHome: Decodable {
    let family: FamilyInfo?
    let modules: [RemoteHomeModule]?
}

struct AuthVisitorFrame<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @State private var home: VisitorHome?
    @State private var expanded = Set(["content"])
    @State private var sidebarHidden: Bool?
    @State private var light = SettingsLightPrefs.load()
    @State private var idle = false
    @State private var touched = ContinuousClock.now

    let title: String
    let returnToLogin: (() -> Void)?
    @ViewBuilder var content: () -> Content

    private var palette: ThemePalette { env.theme.palette }
    private var compact: Bool { env.layout.size.width < 1080 }
    private var collapsed: Bool { sidebarHidden ?? compact }
    private var name: String {
        guard let label = home?.family?.name, !label.isEmpty else { return "ihomy" }
        return label
    }

    private func browse(_ path: String = "/home") {
        guard !env.session.isLoggedIn,
              path != "/ops", !path.contains("?"), !path.contains("#"),
              let url = AppConfig.webURL(path) else { return }
        openURL(url)
    }

    private func goBack() {
        if let returnToLogin { returnToLogin() } else { browse() }
    }

    var body: some View {
        if env.layout.isMobileLayout {
            VStack(spacing: 0) {
                MobilePageHeader(
                    title: title, showsLeaf: false, includeSafeAreaTop: false,
                    onBack: goBack, onHome: { browse() }
                )
                content()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .clipped()
            }
            .background(alignment: .bottom) {
                // 手机的登录渐变延伸到 Home 指示条，输入区和滚动范围仍遵守键盘安全区。
                AuthLoginBackground().ignoresSafeArea(.container, edges: .bottom)
            }
            .background(WarmClothBackground(palette: palette).ignoresSafeArea())
        } else {
            ZStack {
                WarmDesktopBackground()
                VStack(spacing: 18) {
                    toolbar
                    studio
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 24)
                .frame(maxWidth: 1180, maxHeight: .infinity)
                if scenePhase == .active, light.effectsEnabled {
                    NativeLighting(prefs: light, idle: $idle, lastActivity: { touched })
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                        .ignoresSafeArea()
                }
            }
            .simultaneousGesture(DragGesture(minimumDistance: 0).onEnded { _ in
                touched = .now
                idle = false
            })
            .task {
                guard !env.session.isLoggedIn else { return }
                let publicHome: VisitorHome? = try? await env.http.get("/public/home")
                guard !Task.isCancelled, !env.session.isLoggedIn else { return }
                home = publicHome
            }
        }
    }

    private var toolbar: some View {
        HStack(spacing: compact ? 8 : 16) {
            Button { sidebarHidden = !collapsed } label: {
                Image(systemName: "sidebar.left")
                    .font(.body.weight(.medium))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel(collapsed ? "展开侧栏" : "收起侧栏")
            Button { browse() } label: {
                HStack(spacing: 14) {
                    Group {
                        if let cover = home?.family?.coverImage, !cover.isEmpty {
                            RemoteImage(path: cover, thumbnail: false)
                        } else {
                            Image(systemName: "house.fill").foregroundStyle(palette.brand)
                        }
                    }
                    .frame(width: 44, height: 44)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(name).font(.system(size: 18, weight: .semibold))
                        Text(home?.family?.description ?? "一扇会呼吸的窗")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .lineLimit(1)
                }
            }
            Button(action: goBack) {
                Image(systemName: "chevron.left")
                    .frame(width: 34, height: 34)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("返回")
            Spacer(minLength: 0)
            WarmModeToggleView(palette: palette)
        }
        .buttonStyle(.plain)
        .foregroundStyle(palette.text)
        .frame(height: 44)
    }

    private var studio: some View {
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: 12, bottomLeadingRadius: 10,
            bottomTrailingRadius: 16, topTrailingRadius: 19, style: .continuous
        )
        return HStack(spacing: 0) {
            if !collapsed {
                sidebar
                    .frame(width: compact ? 192 : 230)
                    .background(WarmClothBackground(palette: palette))
            }
            content()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
                .overlay(alignment: .leading) {
                    if !collapsed {
                        LinearGradient(colors: [palette.text.opacity(0.14), .clear],
                                       startPoint: .leading, endPoint: .trailing)
                            .frame(width: 17)
                            .allowsHitTesting(false)
                    }
                }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .warmShadow(palette)
    }

    private var sidebar: some View {
        VStack(spacing: 0) {
            Button { returnToLogin?() } label: {
                HStack(spacing: 11) {
                    Image(systemName: "person.crop.circle")
                        .font(.system(size: 36)).foregroundStyle(palette.textSecondary)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("登录 / 注册").font(.system(size: 13.5, weight: .semibold))
                        Text(name).font(.system(size: 11.5)).foregroundStyle(palette.textTertiary)
                    }
                    .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 18)
            }
            .disabled(returnToLogin == nil)
            Divider()
            ScrollView {
                VStack(spacing: 4) {
                    ForEach(MobileNavigation.buildNavGroups(
                        modules: home?.modules ?? [], hasOps: false,
                        isVisible: { $0 != "ops" && WarmFeatureGateVisibility.isVisible(featureId: $0, userId: nil) }
                    )) { group in
                        groupView(group)
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
            }
        }
        .buttonStyle(.plain)
        .foregroundStyle(palette.text)
    }

    @ViewBuilder
    private func groupView(_ group: MobileNavGroup) -> some View {
        let isOpen = expanded.contains(group.id)
        Button {
            if isOpen { expanded.remove(group.id) } else { expanded.insert(group.id) }
        } label: {
            HStack {
                Text(group.label).font(.system(size: 13, weight: .semibold))
                Spacer()
                Image(systemName: isOpen ? "chevron.down" : "chevron.right").font(.caption2)
            }
            .padding(.horizontal, 9)
            .frame(minHeight: 40)
            .contentShape(Rectangle())
        }
        if isOpen {
            ForEach(group.items) { item in
                Button { browse(item.path) } label: {
                    Text(item.title)
                        .font(.system(size: 14))
                        .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
                        .padding(.leading, 22)
                        .contentShape(Rectangle())
                }
            }
        }
    }
}
