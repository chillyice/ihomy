import SwiftUI

/// 暖居天气实况(对应 `/public/weather`):城市 + 温度 + 图标码 + 全量实况 `nowFull`。
struct WarmWeather: Decodable {
    let city: String?
    let temp: Double?
    let text: String?
    let iconCode: String?
    let condition: String?
    let nowFull: WarmWeatherNowFull?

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

struct WarmWeatherNowFull: Decodable {
    let temp: Double?
    let feelsLike: Double?
    let icon: String?
    let text: String?
    let windDir: String?
    let windScale: String?
    let humidity: Int?
    let pressure: Double?
    let vis: Double?
}

struct WarmWeatherDetail: Decodable {
    let warning: [WarmWeatherWarning]?
    let daily: [WarmWeatherDaily]?
    /// 详情里的 `now` 是完整当前天气对象(含 `condition` / `iconCode` / `nowFull`)。
    let now: WarmWeather?
    let nowFull: WarmWeatherNowFull?
    let air: WarmWeatherAir?
}

/// 空气质量(`/public/weather/detail` 的 `air`);`pm2p5` 可能是字符串或数字。
struct WarmWeatherAir: Decodable {
    let pm2p5: String?

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        if let text = try? container.decode(String.self, forKey: .pm2p5) {
            pm2p5 = text
        } else if let number = try? container.decode(Double.self, forKey: .pm2p5) {
            pm2p5 = String(Int(number.rounded()))
        } else {
            pm2p5 = nil
        }
    }

    private enum CodingKeys: String, CodingKey { case pm2p5 }
}

struct WarmWeatherWarning: Decodable, Identifiable {
    let id: String
    let code: String?
    let title: String?
    let typeName: String?
    let level: String?
    let startTime: String?
    let endTime: String?
    let text: String?
}

struct WarmWeatherDaily: Decodable {
    let fxDate: String?
    let tempMax: Int?
    let tempMin: Int?
    let textDay: String?
    let textNight: String?
    let iconDay: String?
    let iconNight: String?
}

/// 平板侧栏与手机首页复用相同的最近活动解析和可见性规则。
private extension MobileDoingEntry {
    var icon: String {
        switch kind {
        case "BOOK", "BLOG_READ": return "book"
        case "CINEMA": return "play.rectangle.fill"
        case "GAME": return "gamecontroller"
        case "BLOG": return "square.and.pencil"
        case "DIARY": return "note.text"
        default: return "book"
        }
    }

    var kindLabel: String {
        switch kind {
        case "BOOK": return "阅读"
        case "CINEMA": return "观影"
        case "GAME": return "游戏"
        case "BLOG_READ": return "读博客"
        case "BLOG": return "写博客"
        case "DIARY": return "写日记"
        default: return "续做"
        }
    }

    var detail: String? {
        if kind == "BOOK", let progress { return "\(progress)%" }
        return episodeCode
    }

}

/// 暖居桌面壳:1:1 翻译 Web `WarmLayout.vue` + `main.css` 暖居装帧。
/// 顶栏(品牌/返回/台灯+晨暮叠放开关) → studio(纸底 + 纸角) → 230pt 书布侧栏 + 纸面主区。
/// 手机 / 窗口 ≤768 走 `MobileShellView`,此壳只在平板与 PC 且暖居主题下渲染。
struct WarmDesktopShellView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var warmStore = WarmHomeStore()

    @State private var expandedGroups: Set<String> = ["content"]
    @State private var family: FamilyInfo?
    @State private var weather: WarmWeather?
    @State private var weatherDetail: WarmWeatherDetail?
    @State private var lastDoing: [MobileDoingEntry] = []
    @State private var showWeatherTip = false
    @State private var dataRevision = 0

    private var activePagePath: String {
        env.hostedPath ?? env.router.desktopPath.last?.mobileWebPath ?? "/home"
    }

    private var standalone: Bool {
        let path = activePagePath
        return WebRouteResolver.isStandalone(path) || WebRouteResolver.cleanPath(path) == "/tools/light-lab"
    }
    @AppStorage("ihomy.warm.sidebar.compact") private var compactHidden = true
    @AppStorage("ihomy.warm.sidebar.regular") private var regularHidden = false

    private var compact: Bool { env.layout.size.width < 1080 }
    private var sidebarHidden: Bool { compact ? compactHidden : regularHidden }
    private var contentWidth: CGFloat {
        switch env.router.desktopPath.last {
        case .album, .albumDetail, .schedule, .schedulePage, .storageFiles, .library, .cinema,
             .book, .item, .chat, .health, .settings, .settingsSection, .ops: return 1680
        default: return 1180
        }
    }

    var body: some View {
        let palette = env.theme.palette
        let separateDesk = !env.router.desktopPath.isEmpty && !warmStore.editMode && NativeWindowDesk.shared.isVisible(in: env)
        let inset: CGFloat = separateDesk ? 44 : 20
        ZStack(alignment: .top) {
            if !standalone { WarmDesktopBackground() }
            VStack(spacing: 0) {
                if !standalone {
                    topbar(palette: palette)
                        .frame(height: 44)
                        .padding(.bottom, 18)
                }
                // 只调整边框和留白，保持主区 NavigationStack 与 WebView 的生命周期。
                studio(palette: palette)
            }
            .padding(.vertical, standalone ? 0 : 24)
            .padding(.horizontal, standalone ? 0 : inset)
            .frame(maxWidth: standalone ? .infinity : contentWidth, maxHeight: .infinity, alignment: .top)

            if !standalone && !warmStore.editMode && !WebRouteResolver.isKitchenOrTouch(activePagePath) {
                NativeWindowDeskOverlay(maxContentWidth: contentWidth, inset: inset)
            }

            if let toastText = warmStore.toastText {
                Text(toastText)
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.vertical, 9)
                    .padding(.horizontal, 16)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 11, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .warmShadow(palette, hover: true)
                    .padding(.top, 84)
                    .transition(.opacity)
            }
        }
        .environment(warmStore)
        .task(id: env.session.familyScopeKey) {
            family = nil
            weather = nil
            weatherDetail = nil
            lastDoing = []
            await load()
        }
        .task {
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 60_000_000_000)
                guard !Task.isCancelled else { return }
                loadLastDoing()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .ihomyRecentDoingChanged)) { _ in
            loadLastDoing()
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
            Task { await load() }
        }
    }

    // MARK: - 顶栏(对应 `.gc-topbar`)

    private func topbar(palette: ThemePalette) -> some View {
        let router = env.router
        return HStack(spacing: compact ? 8 : 16) {
            Button {
                if compact { compactHidden.toggle() } else { regularHidden.toggle() }
            } label: {
                Image(systemName: "sidebar.left")
                    .font(.body.weight(.medium))
                    .foregroundStyle(palette.text)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(sidebarHidden ? "展开侧栏" : "收起侧栏")
            .keyboardShortcut("s", modifiers: [.control, .command])
            Button {
                router.desktopPath = []
            } label: {
                HStack(spacing: 14) {
                    brandLogo(palette: palette)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(familyTitle)
                            .font(.system(size: 18, weight: .semibold))
                            .tracking(0.3)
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
            .frame(maxWidth: min(520, env.layout.size.width * 0.46), alignment: .leading)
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
                .warmStandardShadow(palette)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("返回上一级")
            }

            Spacer(minLength: 0)

            HStack(spacing: 0) {
                ModuleSearchButton()
                WarmLampToggle(palette: palette)
                WarmModeToggleView(palette: palette)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private var familyTitle: String {
        family?.name?.isEmpty == false ? family!.name! : "ihomy"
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
                IhomyLogo(size: 44, cornerRadius: 14)
            }
        }
        .frame(width: 44, height: 44)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .warmStandardShadow(palette)
    }

    // MARK: - studio 外框(对应 `.gc-studio`:纸底 + 双色底衬 + 12/19/16/10 纸角)

    private func studio(palette: ThemePalette) -> some View {
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: standalone ? 0 : 12,
            bottomLeadingRadius: standalone ? 0 : 10,
            bottomTrailingRadius: standalone ? 0 : 16,
            topTrailingRadius: standalone ? 0 : 19,
            style: .continuous
        )
        let fold = WarmPaper.fold(palette)
        return HStack(spacing: 0) {
            if !standalone && !sidebarHidden {
                sidebar(palette: palette)
                    .frame(width: compact ? 192 : 230)
                    .background(WarmClothBackground(palette: palette))
                    .overlay(alignment: .trailing) {
                        Rectangle()
                            .fill(fold)
                            .frame(width: 1)
                    }
                    .overlay(alignment: .trailing) {
                        LinearGradient(
                            colors: [.clear, fold.opacity(0.9)],
                            startPoint: .leading,
                            endPoint: .trailing
                        )
                        .frame(width: 8)
                        .allowsHitTesting(false)
                    }
            }

            WarmDesktopMainArea()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(
                    ZStack {
                        WarmStudioPaperBackground(palette: palette)
                        RadialGradient(
                            colors: [palette.blob1.opacity(0.12), .clear],
                            center: UnitPoint(x: 0.82, y: 0.04),
                            startRadius: 0,
                            endRadius: 340
                        )
                        RadialGradient(
                            colors: [palette.blob3.opacity(0.12), .clear],
                            center: UnitPoint(x: 0.06, y: 0.96),
                            startRadius: 0,
                            endRadius: 340
                        )
                    }
                )
                .overlay(alignment: .leading) {
                    LinearGradient(
                        colors: [fold, .clear],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .frame(width: 17)
                    .opacity(standalone ? 0 : 1)
                    .allowsHitTesting(false)
                }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(standalone ? Color.clear : palette.border, lineWidth: 1))
        .background(alignment: .bottom) {
            shape
                .fill(palette.background)
                .offset(y: 2)
        }
        .background(alignment: .bottom) {
            shape
                .fill(fold)
                .offset(y: 3)
        }
        .shadow(color: standalone ? Color.clear : WarmPaper.shadow(palette, hover: true), radius: 22, x: 0, y: 16)
    }

    // MARK: - 侧栏(对应 `.gc-side`:用户 + 天气 + LastDoing + 分组导航)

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
                        VStack(alignment: .leading, spacing: 0) {
                            Text(env.session.user?.displayName ?? "我")
                                .font(.system(size: 13.5, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            Text(familyTitle)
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
                        router.desktopPath = [.weather]
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: weather.symbol)
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                            Text("\(weather.tempText)°")
                                .font(.system(size: 13, weight: .semibold).monospacedDigit())
                                .foregroundStyle(palette.text)
                            if let top = topWarning {
                                Image(systemName: "exclamationmark.triangle.fill")
                                    .font(.system(size: 11))
                                    .foregroundStyle(warnColor(top.level))
                            }
                        }
                        .padding(.vertical, 3)
                        .padding(.horizontal, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .popover(isPresented: $showWeatherTip, arrowEdge: .top) {
                        WarmWeatherTipView(
                            weather: weather,
                            detail: weatherDetail,
                            palette: palette
                        )
                        .presentationCompactAdaptation(.popover)
                    }
                    .onHover { hovering in
                        showWeatherTip = hovering
                    }
                    .onLongPressGesture { showWeatherTip = true }
                    .accessibilityLabel(weatherAccessibilityLabel(weather))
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

            if env.session.isLoggedIn, !lastDoing.isEmpty {
                WarmLastDoingDockView(items: Array(lastDoing.prefix(2)), palette: palette) { item in
                    router.desktopPath = [MobileLastDoingStore.route(for: item)]
                }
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
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .rotationEffect(.degrees(isOpen ? 90 : 0))
                        .animation(.easeOut(duration: 0.2), value: isOpen)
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
                        navItem(module, activeRoute: activeRoute, palette: palette)
                    }
                }
            }
        }
        .padding(.bottom, 4)
    }

    @ViewBuilder
    private func navItem(_ module: HomeModule, activeRoute: NativeRoute?, palette: ThemePalette) -> some View {
        let active: Bool = {
            guard let activeRoute else { return false }
            let current = activeRoute.mobileWebPath
            let base = module.route.mobileWebPath
            return current == base || current.hasPrefix(base + "/")
        }()
        let editing = warmStore.editMode && env.router.desktopPath.isEmpty
        let draggable = module.id != "settings" && module.id != "ops"
        let added = draggable && warmStore.addedCodes.contains(module.id)
        let source = editing && draggable && !added
        let addedState = editing && draggable && added
        let noneState = editing && !draggable
        let label = NavItemLabel(
            title: module.title,
            active: active,
            source: source,
            addedState: addedState,
            noneState: noneState,
            palette: palette
        )
        if source {
            Button {
                // 与 Web 侧栏一致:编辑态可拖入项点击不导航,只通过拖拽落入首页
            } label: {
                label
            }
            .buttonStyle(.plain)
            .onDrag {
                warmStore.draggingCode = module.id
                return NSItemProvider(object: "widget:\(module.id)" as NSString)
            }
        } else {
            Button {
                if addedState {
                    showToast("该组件已在首页")
                    return
                }
                env.router.desktopPath = [module.route]
            } label: {
                label
            }
            .buttonStyle(.plain)
        }
    }

    private func showToast(_ text: String) {
        warmStore.showToast(text)
    }

    // MARK: - 天气详情文案

    private var topWarning: WarmWeatherWarning? {
        guard let list = weatherDetail?.warning, !list.isEmpty else { return nil }
        return list.max { warnRank($0.level) < warnRank($1.level) }
    }

    private func warnRank(_ level: String?) -> Int {
        switch level {
        case "红色": return 5
        case "橙色": return 4
        case "黄色": return 3
        case "蓝色": return 2
        case "白色": return 1
        default: return 0
        }
    }

    private func warnColor(_ level: String?) -> Color {
        switch level {
        case "白色": return Color(hex: 0x9A9A9A)
        case "蓝色": return Color(hex: 0x4A90D9)
        case "黄色": return Color(hex: 0xD4A13F)
        case "红色": return Color(hex: 0xD94A3F)
        default: return Color(hex: 0xE0862F)
        }
    }

    private func tipReadings(_ detail: WarmWeatherDetail?) -> [String] {
        var rows: [String] = []
        let today = detail?.daily?.first
        if today?.tempMax != nil || today?.tempMin != nil {
            rows.append("↑ \(today?.tempMax.map(String.init) ?? "—")°  ↓ \(today?.tempMin.map(String.init) ?? "—")°")
        }
        let full = weather?.nowFull ?? detail?.nowFull ?? detail?.now?.nowFull
        if let feels = full?.feelsLike { rows.append("体感 \(Int(feels.rounded()))°") }
        if let humidity = full?.humidity { rows.append("湿度 \(humidity)%") }
        if let dir = full?.windDir, !dir.isEmpty { rows.append("\(dir) \(full?.windScale ?? "")级") }
        return rows
    }

    private func weatherAccessibilityLabel(_ weather: WarmWeather) -> String {
        [weather.city, weather.text, "\(weather.tempText)°"].compactMap { $0 }.joined(separator: " ") + " " + tipReadings(weatherDetail).joined(separator: " ")
    }

    // MARK: - 数据加载

    @MainActor
    private func load() async {
        let scope = env.session.familyScopeKey
        dataRevision += 1
        let revision = dataRevision
        async let familyTask: FamilyInfo? = try? await env.api.get("/family")
        async let weatherTask: WarmWeather? = try? await env.api.get("/public/weather")
        async let detailTask: WarmWeatherDetail? = try? await env.api.get("/public/weather/detail")
        async let recent: Void = refreshDoing(scope: scope)
        let (familyResult, weatherResult, detailResult) = await (familyTask, weatherTask, detailTask)
        guard !Task.isCancelled, env.session.familyScopeKey == scope, dataRevision == revision else { return }
        if let familyResult { family = familyResult }
        if let weatherResult { weather = weatherResult }
        if let detailResult { weatherDetail = detailResult }
        await recent
    }

    @MainActor
    private func refreshDoing(scope: String) async {
        await env.mobileTabs.loadModules(env: env)
        guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        await RecentDoingSync.refresh(env)
        guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        loadLastDoing()
    }

    @MainActor
    private func loadLastDoing() {
        lastDoing = MobileLastDoingStore.visibleForHome(env: env)
    }
}

// MARK: - 侧栏导航项(含编辑态三态)

private struct NavItemLabel: View {
    let title: String
    let active: Bool
    let source: Bool
    let addedState: Bool
    let noneState: Bool
    let palette: ThemePalette

    var body: some View {
        HStack(spacing: 10) {
            Circle()
                .fill(active ? palette.card : palette.textSecondary)
                .frame(width: 7, height: 7)
                .opacity(0.7)
            Text(title)
                .font(.system(size: 13.5))
                .foregroundStyle(active ? palette.card : palette.textSecondary)
                .lineLimit(1)
            Spacer(minLength: 0)
            if addedState {
                Text("已在首页")
                    .font(.system(size: 10.5))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.vertical, 2)
                    .padding(.horizontal, 7)
                    .background(palette.line, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
        }
        .padding(.vertical, 11)
        .padding(.leading, 28)
        .padding(.trailing, 12)
        .background(background)
        .overlay(overlay)
        .opacity(contentOpacity)
        .shadow(color: shadowColor, radius: active ? 14 : (source ? 20 : 0), x: 0, y: active ? 10 : (source ? 6 : 0))
        .contentShape(Rectangle())
    }

    @ViewBuilder
    private var background: some View {
        if active {
            RoundedRectangle(cornerRadius: 11, style: .continuous).fill(palette.brand)
        } else if source {
            RoundedRectangle(cornerRadius: 11, style: .continuous).fill(palette.brand.opacity(0.1))
        } else {
            Color.clear
        }
    }

    @ViewBuilder
    private var overlay: some View {
        if source {
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .strokeBorder(palette.brand.opacity(0.45), style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
        } else if addedState {
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .strokeBorder(palette.border, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
        }
    }

    private var contentOpacity: Double {
        if addedState { return 0.5 }
        if noneState { return 0.45 }
        return 1
    }

    private var shadowColor: Color {
        if active { return WarmPaper.shadow(palette) }
        if source { return palette.brand.opacity(0.16) }
        return .clear
    }
}

// MARK: - 侧栏 LastDoing 卡片(对应 `.is-dock`)

private struct WarmLastDoingDockView: View {
    let items: [MobileDoingEntry]
    let palette: ThemePalette
    let onOpen: (MobileDoingEntry) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("上次在…")
                .font(.system(size: 12, weight: .semibold))
                .tracking(0.48)
                .foregroundStyle(palette.textSecondary)
                .padding(.bottom, 2)
                .padding(.horizontal, 2)
            ForEach(items, id: \.identity) { item in
                Button {
                    onOpen(item)
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: item.icon)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.brand)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(item.title)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            Text(meta(item))
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 3)
                    .padding(.horizontal, 4)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.vertical, 5)
        .padding(.horizontal, 8)
        .background(palette.brand.opacity(0.06), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.line, lineWidth: 1)
        )
        .padding(.vertical, 6)
        .padding(.horizontal, 10)
    }

    private func meta(_ item: MobileDoingEntry) -> String {
        let time = relativeText(item.at)
        return [item.kindLabel, item.detail, time].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func relativeText(_ ms: Double) -> String {
        let diff = max(0, Date().timeIntervalSince1970 * 1000 - ms)
        let minutes = Int(diff / 60000)
        if minutes < 1 { return "刚刚" }
        if minutes < 60 { return "\(minutes) 分钟前" }
        let hours = minutes / 60
        if hours < 24 { return "\(hours) 小时前" }
        return "\(hours / 24) 天前"
    }
}

// MARK: - 迷你天气悬浮卡(对应 `.gc-mw-tip`)

private struct WarmWeatherTipView: View {
    let weather: WarmWeather
    let detail: WarmWeatherDetail?
    let palette: ThemePalette

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 6) {
                Text(weather.city?.isEmpty == false ? weather.city! : "天气")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Image(systemName: weather.symbol)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 16)
                Text("\(weather.tempText)°")
                    .font(.system(size: 15, weight: .semibold).monospacedDigit())
                    .foregroundStyle(palette.text)
            }
            if let text = weather.text, !text.isEmpty {
                Text(text)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.text.opacity(0.85))
            }
            let readings = readings
            if !readings.isEmpty {
                WarmFlowLayout(spacing: 8) {
                    ForEach(readings, id: \.self) { row in
                        Text(row)
                            .font(.system(size: 12).monospacedDigit())
                            .foregroundStyle(palette.text.opacity(0.9))
                    }
                }
            }
            let warns = detail?.warning ?? []
            if !warns.isEmpty {
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(warns) { warning in
                        HStack(spacing: 6) {
                            Circle()
                                .fill(color(warning.level))
                                .frame(width: 8, height: 8)
                            Text("\(warning.typeName ?? "") \(warning.level ?? "")预警 \(short(warning.startTime)) ~ \(short(warning.endTime))")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.text)
                                .lineLimit(2)
                        }
                    }
                }
                .padding(.top, 4)
                .overlay(alignment: .top) {
                    Rectangle().fill(Color.white.opacity(0.18)).frame(height: 1)
                }
                .padding(.top, 2)
            }
        }
        .padding(12)
        .frame(minWidth: 152, maxWidth: 320, alignment: .leading)
        .background(palette.card)
    }

    private var readings: [String] {
        var rows: [String] = []
        let today = detail?.daily?.first
        if today?.tempMax != nil || today?.tempMin != nil {
            rows.append("↑ \(today?.tempMax.map(String.init) ?? "—")°  ↓ \(today?.tempMin.map(String.init) ?? "—")°")
        }
        let full = weather.nowFull ?? detail?.nowFull ?? detail?.now?.nowFull
        if let feels = full?.feelsLike { rows.append("体感 \(Int(feels.rounded()))°") }
        if let humidity = full?.humidity { rows.append("湿度 \(humidity)%") }
        if let dir = full?.windDir, !dir.isEmpty { rows.append("\(dir) \(full?.windScale ?? "")级") }
        return rows
    }

    private func color(_ level: String?) -> Color {
        switch level {
        case "白色": return Color(hex: 0x9A9A9A)
        case "蓝色": return Color(hex: 0x4A90D9)
        case "黄色": return Color(hex: 0xD4A13F)
        case "红色": return Color(hex: 0xD94A3F)
        default: return Color(hex: 0xE0862F)
        }
    }

    private func short(_ raw: String?) -> String {
        guard let raw, raw.count >= 16 else { return raw ?? "" }
        let start = raw.index(raw.startIndex, offsetBy: 5)
        let end = raw.index(raw.startIndex, offsetBy: 16)
        return String(raw[start..<end])
    }
}

// MARK: - 主区导航栈

private struct WarmDesktopMainArea: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        @Bindable var router = env.router
        NavigationStack(path: $router.desktopPath) {
            WarmHomeView()
                .ihomyRouteDestinations()
        }
        .background(Color.clear)
    }
}

// MARK: - 晨暮叠放开关(逐行翻译 Web `WarmModeToggle.vue`)

struct WarmModeToggleView: View {
    @Environment(AppEnvironment.self) private var env
    let palette: ThemePalette

    var body: some View {
        let auto = env.theme.autoMode
        let dusk = env.theme.mode == .dusk
        return Button {
            if auto {
                env.theme.setMode(.dawn)
            } else if dusk {
                env.theme.setAutoMode(true)
            } else {
                env.theme.setMode(.dusk)
            }
        } label: {
            ZStack {
                if auto {
                    face(
                        title: "自动",
                        symbol: "arrow.triangle.2.circlepath",
                        paper: palette.card,
                        rim: palette.border,
                        ink: palette.text,
                        active: true,
                        margin: 0
                    )
                } else {
                    face(
                        title: "晨光",
                        symbol: "sun.max.fill",
                        paper: Color(hex: 0xFAE7BC),
                        rim: Color(hex: 0xB79462),
                        ink: Color(hex: 0x654624),
                        active: !dusk,
                        margin: 0
                    )
                    .padding(.trailing, 8)
                    face(
                        title: "暮夜",
                        symbol: "moon.fill",
                        paper: Color(hex: 0x4A3B46),
                        rim: Color(hex: 0x796572),
                        ink: Color(hex: 0xFFF0D6),
                        active: dusk,
                        margin: 0
                    )
                    .padding(.leading, 8)
                    .opacity(dusk ? 1 : 0)
                }
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("切换晨暮模式，当前\(auto ? "自动" : (dusk ? "暮夜" : "晨光"))")
    }

    private func face(title: String, symbol: String, paper: Color, rim: Color, ink: Color, active: Bool, margin: CGFloat) -> some View {
        HStack(spacing: 6) {
            Image(systemName: symbol)
                .font(.system(size: 12, weight: .semibold))
                .rotationEffect(.degrees(active ? 0 : 24))
                .scaleEffect(active ? 1 : 0.72)
            if active {
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
            }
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
        .shadow(color: Color(hex: 0x2E2017).opacity(0.14), radius: 1.5, x: 0, y: 2)
        .scaleEffect(y: active ? 1 : 0.86, anchor: .center)
        .offset(y: active ? 0 : 1)
        .zIndex(active ? 1 : 0)
        .animation(.easeOut(duration: 0.23), value: active)
    }
}

// MARK: - 台灯三态开关(翻译 Web `WarmLampToggle.vue`:灯座 + 亮度/色温滑轨)

private struct WarmLampToggle: View {
    @AppStorage("ihomy.warm.lampMode") private var lampMode = "off"
    @AppStorage("ihomy.warm.lampBrightness") private var brightness = 70.0
    @AppStorage("ihomy.warm.lampTemp") private var temp = 50.0
    @State private var showQuick = false
    let palette: ThemePalette

    private var lit: Bool { lampMode != "off" }

    var body: some View {
        Button {
            switch lampMode {
            case "off": lampMode = "on"
            case "on": lampMode = "auto"
            default: lampMode = "off"
            }
        } label: {
            ZStack {
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(palette.card)
                    .overlay(
                        RoundedRectangle(cornerRadius: 6, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .shadow(color: Color.black.opacity(0.22), radius: 1.5, x: 0, y: 1)
                    .frame(width: lampMode == "auto" ? 30 : 23, height: 31)
                if lampMode == "auto" {
                    Text("自动")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.text)
                } else {
                    VStack(spacing: 0) {
                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                            .fill(lit ? Color(hex: 0xD78A29) : palette.text.opacity(0.55))
                            .frame(width: 3, height: 7)
                            .shadow(color: lit ? Color(hex: 0xEFB75C) : .clear, radius: 3)
                        Spacer(minLength: 0)
                        Circle()
                            .strokeBorder(palette.text.opacity(0.6), lineWidth: 1)
                            .frame(width: 6, height: 6)
                            .opacity(lit ? 0 : 1)
                    }
                    .padding(.vertical, 6)
                }
            }
            .frame(width: 40, height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .popover(isPresented: $showQuick, arrowEdge: .bottom) {
            VStack(spacing: 10) {
                HStack(spacing: 14) {
                    Text("亮度")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Slider(value: $brightness, in: 0...100)
                        .tint(palette.brand)
                }
                HStack(spacing: 14) {
                    Text("色温")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Slider(value: $temp, in: 0...100)
                        .tint(palette.brand)
                }
            }
            .padding(14)
            .frame(width: 232)
            .background(palette.card)
            .presentationCompactAdaptation(.popover)
        }
        .onHover { hovering in
            if hovering { showQuick = true }
        }
        .onLongPressGesture { showQuick = true }
        .accessibilityLabel("台灯开关")
    }
}
