import SwiftUI

/// 暖居精简天气模型(对应 `/public/weather` 当前实况)。
struct WarmWeather: Decodable {
    let city: String?
    let temp: Double?
    let text: String?
    let iconCode: String?

    var tempText: String {
        guard let temp else { return "—" }
        return "\(Int(temp.rounded()))"
    }

    var symbol: String {
        let value = (text ?? "") + (iconCode ?? "")
        if value.contains("雷") { return "cloud.bolt.rain.fill" }
        if value.contains("雪") { return "cloud.snow.fill" }
        if value.contains("雨") { return "cloud.rain.fill" }
        if value.contains("雾") || value.contains("霾") { return "cloud.fog.fill" }
        if value.contains("阴") { return "cloud.fill" }
        if value.contains("云") { return "cloud.sun.fill" }
        if value.contains("晴") { return "sun.max.fill" }
        return "cloud.sun.fill"
    }
}

/// 暖居桌面壳:对齐 Web `WarmLayout.vue`(顶栏 + studio 外框 + 230pt 布纹侧栏 + 纸面主区)。
/// 手机 / 窗口 ≤768 走 `MobileShellView`,此壳只在平板与 PC 且暖居主题下渲染。
struct WarmDesktopShellView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var expandedGroups: Set<String> = ["content"]
    @State private var family: FamilyInfo?
    @State private var weather: WarmWeather?

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            WarmPaperBackground(palette: palette)
            VStack(spacing: 0) {
                topbar(palette: palette)
                    .frame(height: 44)
                    .padding(.bottom, 18)
                studio(palette: palette)
            }
            .padding(.top, 24)
            .padding(.horizontal, 20)
            .padding(.bottom, 24)
            .frame(maxWidth: 1180, maxHeight: .infinity, alignment: .top)
        }
        .task { await load() }
        .refreshable { await load() }
    }

    // MARK: - 顶栏

    private func topbar(palette: ThemePalette) -> some View {
        let router = env.router
        return HStack(spacing: 16) {
            Button {
                router.desktopPath = []
            } label: {
                HStack(spacing: 14) {
                    brandLogo(palette: palette)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(family?.name?.isEmpty == false ? family!.name! : "ihomy")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        Text(family?.description?.isEmpty == false ? family!.description! : "一扇会呼吸的窗")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: 420, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("返回首页")

            if !router.desktopPath.isEmpty {
                Button {
                    router.desktopPath.removeLast()
                } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 34, height: 34)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                        .shadow(color: shadowColor(palette), radius: 14, x: 0, y: 10)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("返回上一级")
            }

            Spacer(minLength: 0)

            WarmModeToggle(palette: palette)
        }
        .frame(maxWidth: .infinity)
    }

    private func brandLogo(palette: ThemePalette) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(palette.brand.opacity(0.92))
            if let cover = family?.coverImage, !cover.isEmpty {
                RemoteImage(path: cover, thumbnail: true)
                    .frame(width: 44, height: 44)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            } else {
                Image(systemName: "house.fill")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.brandText)
            }
        }
        .frame(width: 44, height: 44)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .shadow(color: shadowColor(palette), radius: 14, x: 0, y: 10)
    }

    // MARK: - studio 外框

    private func studio(palette: ThemePalette) -> some View {
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: 12,
            bottomLeadingRadius: 10,
            bottomTrailingRadius: 16,
            topTrailingRadius: 19,
            style: .continuous
        )
        let fold = palette.isWarmDusk ? palette.background.opacity(0.82) : palette.text.opacity(0.16)
        return HStack(spacing: 0) {
            sidebar(palette: palette)
                .frame(width: 230)
                .background(WarmClothBackground(palette: palette))
                .overlay(alignment: .trailing) {
                    Rectangle()
                        .fill(fold)
                        .frame(width: 1)
                }
                .overlay(alignment: .trailing) {
                    LinearGradient(
                        colors: [.clear, fold.opacity(0.55)],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .frame(width: 12)
                    .allowsHitTesting(false)
                }

            WarmDesktopMainArea()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(WarmStudioPaperBackground(palette: palette))
            .overlay(alignment: .leading) {
                LinearGradient(
                    colors: [fold, .clear],
                    startPoint: .leading,
                    endPoint: .trailing
                )
                .frame(width: 17)
                .allowsHitTesting(false)
            }
        }
        .background(WarmStudioPaperBackground(palette: palette))
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.background, radius: 0, x: 0, y: 2)
        .shadow(color: fold, radius: 0, x: 0, y: 3)
        .shadow(color: shadowColor(palette, hover: true), radius: 22, x: 0, y: 16)
    }

    // MARK: - 侧栏

    private func sidebar(palette: ThemePalette) -> some View {
        let router = env.router
        let activeRoute = router.desktopPath.last
        return VStack(spacing: 0) {
            HStack(spacing: 11) {
                Button {
                    router.desktopPath = [.settings]
                } label: {
                    HStack(spacing: 11) {
                        userAvatar(palette: palette)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(env.session.user?.displayName ?? "我")
                                .font(.system(size: 13.5, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            Text(family?.name?.isEmpty == false ? family!.name! : "ihomy")
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                if let weather, weather.temp != nil {
                    Button {
                        router.desktopPath = [.web(path: "/weather", title: "天气")]
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: weather.symbol)
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                            Text("\(weather.tempText)°")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.text)
                        }
                        .padding(.vertical, 3)
                        .padding(.horizontal, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("天气 \(weather.tempText)° \(weather.text ?? "")")
                }
            }
            .padding(.top, 20)
            .padding(.horizontal, 20)
            .padding(.bottom, 16)
            .overlay(alignment: .bottom) {
                Rectangle()
                    .fill(palette.line)
                    .frame(height: 1)
            }

            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(ModuleCatalog.groups) { group in
                        navGroup(group, activeRoute: activeRoute, palette: palette)
                    }
                }
                .padding(.top, 12)
                .padding(.horizontal, 14)
                .padding(.bottom, 16)
            }
        }
    }

    private func userAvatar(palette: ThemePalette) -> some View {
        let user = env.session.user
        return ZStack {
            Circle().fill(palette.green)
            if let avatar = user?.avatar, !avatar.isEmpty {
                RemoteImage(path: avatar, thumbnail: true)
                    .frame(width: 38, height: 38)
                    .clipShape(Circle())
            } else {
                Text(String((user?.displayName ?? "我").prefix(1)))
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(palette.card)
            }
        }
        .frame(width: 38, height: 38)
    }

    private func navGroup(_ group: HomeModuleGroup, activeRoute: NativeRoute?, palette: ThemePalette) -> some View {
        let isOpen = expandedGroups.contains(group.id)
        return VStack(alignment: .leading, spacing: 0) {
            Button {
                if isOpen {
                    expandedGroups.remove(group.id)
                } else {
                    expandedGroups.insert(group.id)
                }
            } label: {
                HStack(spacing: 7) {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .rotationEffect(.degrees(isOpen ? 90 : 0))
                    Text(group.title)
                        .font(.system(size: 11.5, weight: .semibold))
                        .tracking(0.5)
                        .foregroundStyle(palette.textSecondary)
                    Spacer(minLength: 0)
                }
                .padding(.vertical, 9)
                .padding(.horizontal, 12)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if isOpen {
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(group.modules) { module in
                        let active = activeRoute == module.route
                        Button {
                            env.router.desktopPath = [module.route]
                        } label: {
                            HStack(spacing: 10) {
                                Circle()
                                    .fill(active ? palette.card : palette.textSecondary)
                                    .frame(width: 7, height: 7)
                                    .opacity(active ? 1 : 0.7)
                                Text(module.title)
                                    .font(.system(size: 13.5))
                                    .foregroundStyle(active ? palette.card : palette.textSecondary)
                                    .lineLimit(1)
                                Spacer(minLength: 0)
                            }
                            .padding(.vertical, 11)
                            .padding(.leading, 28)
                            .padding(.trailing, 12)
                            .background(
                                active ? palette.brand : Color.clear,
                                in: RoundedRectangle(cornerRadius: 11, style: .continuous)
                            )
                            .shadow(color: active ? shadowColor(palette) : .clear, radius: 14, x: 0, y: 10)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(active ? .isSelected : [])
                    }
                }
            }
        }
        .padding(.bottom, 4)
    }

    // MARK: - 数据

    private func shadowColor(_ palette: ThemePalette, hover: Bool = false) -> Color {
        if palette.isWarmDusk { return Color.black.opacity(hover ? 0.55 : 0.45) }
        return Color(hex: 0x7A5A3C).opacity(hover ? 0.22 : 0.14)
    }

    private func load() async {
        async let familyTask: FamilyInfo? = try? await env.api.get("/family")
        async let weatherTask: WarmWeather? = try? await env.api.get("/public/weather")
        let (familyResult, weatherResult) = await (familyTask, weatherTask)
        if let familyResult { family = familyResult }
        if let weatherResult { weather = weatherResult }
    }
}

/// 桌面壳主区导航栈:根为暖居首页,子页压入 `desktopPath`。
private struct WarmDesktopMainArea: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        @Bindable var router = env.router
        NavigationStack(path: $router.desktopPath) {
            WarmHomeView()
                .ihomyRouteDestinations()
        }
    }
}

// MARK: - 晨暮切换(对应 Web `WarmModeToggle.vue`)

private struct WarmModeToggle: View {
    @Environment(AppEnvironment.self) private var env
    let palette: ThemePalette

    var body: some View {
        let auto = env.theme.autoMode
        let dusk = env.theme.mode == .dusk
        let symbol = auto ? "arrow.triangle.2.circlepath" : (dusk ? "moon.fill" : "sun.max.fill")
        let label = auto ? "自动" : (dusk ? "暮夜" : "晨光")
        let paper = auto ? palette.card : (dusk ? Color(hex: 0x4A3B46) : Color(hex: 0xFAE7BC))
        let rim = auto ? palette.border : (dusk ? Color(hex: 0x796572) : Color(hex: 0xB79462))
        let ink = auto ? palette.text : (dusk ? Color(hex: 0xFFF0D6) : Color(hex: 0x654624))
        return Button {
            if env.theme.autoMode {
                env.theme.setMode(.dawn)
            } else if env.theme.mode == .dusk {
                env.theme.setAutoMode(true)
            } else {
                env.theme.setMode(.dusk)
            }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.system(size: 14, weight: .semibold))
                Text(label)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(ink)
            .padding(.horizontal, 13)
            .frame(height: 36)
            .frame(minWidth: 62)
            .background(paper, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 11, style: .continuous)
                    .strokeBorder(rim, lineWidth: 1)
            )
            .shadow(color: Color.black.opacity(0.14), radius: 3, x: 0, y: 2)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("切换晨暮模式，当前\(label)")
    }
}
