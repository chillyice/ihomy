import SwiftUI

/// 暖居首页:1:1 对齐 Web `components/warm/WarmHome.vue`。
/// - 顶部问候 + 副行(家庭名 / 家人数 / 天气 / 提醒) + 操作按钮;
/// - 桌面(平板 / PC 且宽度 > 880)走 12 列 × 80pt 网格,卡片按 span/row 稀疏排布;
/// - 宽度 ≤ 880 时全部卡片单列纵排、高度自适应(对齐 Web `@media (max-width: 880px)`);
/// - OWNER 可进入编辑态移除 / 托盘添加 / 恢复默认,布局同时写本机与 `/user-pref`。
struct WarmHomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var layout: [WarmWidgetLayout] = WarmHomeView.loadLocalLayout()
    @State private var snapshot = WarmHomeSnapshot()
    @State private var cardStates: [String: WarmCardLoadState] = WarmHomeView.initialCardStates()
    @State private var unread: Int = 0
    @State private var editMode = false
    @State private var layoutTouched = false
    @State private var dailyPrefs = WarmDailyPrefs.load()
    @State private var dailyLoaded = false
    @State private var ledgerLoaded = false

    private static let storageKey = WarmWidgetCatalog.storageKey
    private static let unsyncedKey = "ihomy:pref:unsynced:\(WarmWidgetCatalog.storageKey)"
    private static let loadKeys = ["home", "feed", "reminder", "finance", "ledger", "item", "task", "wish", "weather", "daily"]

    var body: some View {
        GeometryReader { proxy in
            let palette = env.theme.palette
            let stacked = env.layout.size.width <= 880
            let contentWidth = max(0, proxy.size.width - 48)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    header(palette: palette)
                    if editMode {
                        editHint(palette: palette)
                    }
                    gridContent(contentWidth: contentWidth, stacked: stacked, palette: palette)
                    if editMode {
                        addTray(palette: palette)
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .refreshable {
                await refresh()
            }
        }
        .background(Color.clear)
        .task {
            await start()
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    // MARK: - 头部

    @ViewBuilder
    private func header(palette: ThemePalette) -> some View {
        WarmHomeHeader(
            familyName: snapshot.family?.name?.isEmpty == false ? snapshot.family!.name! : "ihomy",
            memberCount: snapshot.memberCount,
            weather: snapshot.weather,
            unread: unread,
            editMode: editMode,
            canEdit: env.session.isOwner,
            onEdit: { editMode = true },
            onReset: { resetLayout() },
            onDone: { finishEdit() },
            onPost: { env.router.open(.blog) },
            onFamily: { env.router.open(.member) },
            onWeather: { env.router.open(.web(path: "/weather", title: "天气")) },
            onRemind: { env.router.open(.notifications) }
        )
    }

    private func editHint(palette: ThemePalette) -> some View {
        Text("编辑模式 · 拖拽卡片排序 · 右下角调整大小 · ✕ 移除组件 · 下方托盘添加组件")
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, 8)
            .padding(.horizontal, 14)
            .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
            )
            .padding(.top, -8)
            .padding(.bottom, 16)
    }

    // MARK: - 网格 / 堆叠

    @ViewBuilder
    private func gridContent(contentWidth: CGFloat, stacked: Bool, palette: ThemePalette) -> some View {
        let widgets = visibleWidgets
        if stacked {
            VStack(alignment: .leading, spacing: 16) {
                if widgets.isEmpty {
                    Color.clear.frame(height: 120)
                } else {
                    ForEach(widgets) { widget in
                        cardView(widget, stacked: true, palette: palette)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .frame(minHeight: widget.isCompact ? CGFloat(72) : nil, alignment: .leading)
                    }
                }
            }
        } else {
            let metrics = WarmGrid.measure(widgets: widgets, contentWidth: contentWidth)
            ZStack(alignment: .topLeading) {
                if widgets.isEmpty {
                    Color.clear.frame(height: 120)
                } else {
                    ForEach(widgets) { widget in
                        if let rect = metrics.rects[widget.id] {
                            cardView(widget, stacked: false, palette: palette)
                                .frame(width: rect.width, height: rect.height)
                                .offset(x: rect.minX, y: rect.minY)
                        }
                    }
                }
            }
            .frame(width: contentWidth, height: max(metrics.height, widgets.isEmpty ? 120 : 0), alignment: .topLeading)
        }
    }

    private func cardView(_ widget: WarmResolvedWidget, stacked: Bool, palette: ThemePalette) -> some View {
        WarmWidgetCardView(
            widget: widget,
            snapshot: snapshot,
            state: cardState(for: widget),
            editMode: editMode,
            stacked: stacked,
            dailyPrefs: dailyPrefs,
            onOpen: { route in env.router.open(route) },
            onRetry: { Task { await retry(widget) } },
            onRemove: { removeWidget(widget) },
            onReloadDaily: { Task { await loadDaily() } }
        )
    }

    private func addTray(palette: ThemePalette) -> some View {
        let existing = Set(layout.map { $0.id })
        let available = WarmWidgetCatalog.defs.filter { !existing.contains($0.id) }
        return Group {
            if !available.isEmpty {
                WarmFlowLayout(spacing: 8) {
                    Text("添加组件")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.trailing, 4)
                    ForEach(available) { def in
                        Button {
                            addWidget(def)
                        } label: {
                            HStack(spacing: 6) {
                                Text(def.icon)
                                    .font(.system(size: 14))
                                Text(def.label + (def.suffix.isEmpty ? "" : " · \(def.suffix)"))
                                    .font(.system(size: 12.5))
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                            }
                            .padding(.vertical, 7)
                            .padding(.horizontal, 13)
                            .background(palette.line, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.vertical, 14)
                .padding(.horizontal, 16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(palette.border, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                )
                .padding(.top, 16)
            }
        }
    }

    // MARK: - 过滤 / 状态

    private var canReadBook: Bool {
        if env.session.isOwner { return true }
        guard let level = env.session.user?.bookLevel else { return false }
        return ["READ", "WRITE", "MANAGE"].contains(level)
    }

    private var visibleWidgets: [WarmResolvedWidget] {
        layout.compactMap { WarmWidgetCatalog.resolve($0) }.filter { widget in
            if widget.kind == .finance { return canReadBook }
            return true
        }
    }

    private func cardState(for widget: WarmResolvedWidget) -> WarmCardLoadState {
        let key = widget.dataKey
        if key.isEmpty { return .loaded }
        return cardStates[key] ?? .loaded
    }

    private static func loadLocalLayout() -> [WarmWidgetLayout] {
        let defaults = UserDefaults.standard
        if let parsed = WarmWidgetCatalog.parse(defaults.string(forKey: WarmWidgetCatalog.storageKey)) {
            return parsed
        }
        if let legacy = WarmWidgetCatalog.parse(defaults.string(forKey: WarmWidgetCatalog.legacyStorageKey)) {
            return legacy
        }
        return WarmWidgetCatalog.defaultLayout
    }

    private static func initialCardStates() -> [String: WarmCardLoadState] {
        var states: [String: WarmCardLoadState] = [:]
        for key in loadKeys { states[key] = .loading }
        return states
    }

    // MARK: - 数据加载

    @MainActor
    private func start() async {
        dailyPrefs = WarmDailyPrefs.load()
        await loadAll()
        await syncRemoteLayout()
        await ensureConditionalLoads()
    }

    @MainActor
    private func refresh() async {
        dailyPrefs = WarmDailyPrefs.load()
        ledgerLoaded = false
        dailyLoaded = false
        await loadAll()
        await syncRemoteLayout()
        await ensureConditionalLoads()
    }

    @MainActor
    private func loadAll() async {
        cardStates["home"] = .loading
        cardStates["feed"] = .loading
        cardStates["reminder"] = .loading
        cardStates["finance"] = .loading
        cardStates["item"] = .loading
        cardStates["task"] = .loading
        cardStates["wish"] = .loading
        cardStates["weather"] = .loading

        async let homeTask: WarmPublicHome? = try? await env.api.get("/public/home")
        async let feedTask: [FeedItem]? = try? await env.api.get("/home/feed", query: [URLQueryItem(name: "limit", value: "20")])
        async let todayTask: PlanTodayResponse? = try? await env.api.get("/plan/today")
        async let bookTask: WarmBookSummary? = try? await env.api.get("/book/summary")
        async let weatherTask: WarmWeather? = try? await env.api.get("/public/weather")
        let (homeResult, feedResult, todayResult, bookResult, weatherResult) = await (homeTask, feedTask, todayTask, bookTask, weatherTask)

        if let homeResult {
            snapshot.home = homeResult
            cardStates["home"] = .loaded
        } else {
            cardStates["home"] = .failed
        }
        if let feedResult {
            snapshot.feed = feedResult
            cardStates["feed"] = .loaded
        } else {
            cardStates["feed"] = .failed
        }
        if let todayResult {
            snapshot.today = todayResult
            cardStates["reminder"] = .loaded
        } else {
            cardStates["reminder"] = .failed
        }
        if let bookResult {
            snapshot.book = bookResult
            cardStates["finance"] = .loaded
        } else {
            cardStates["finance"] = .failed
        }
        if let weatherResult {
            snapshot.weather = weatherResult
            cardStates["weather"] = .loaded
        } else {
            cardStates["weather"] = .failed
        }

        async let itemsTask: [ItemRow]? = try? await env.api.get("/item/list", query: [URLQueryItem(name: "limit", value: "5")])
        async let tasksTask: [TaskItem]? = try? await env.api.get("/task/list")
        async let wishesTask: [WishItem]? = try? await env.api.get("/wish/list")
        async let unreadTask: Int64? = try? await env.api.get("/notification/unread-count")
        let (itemsResult, tasksResult, wishesResult, unreadResult) = await (itemsTask, tasksTask, wishesTask, unreadTask)

        if let itemsResult {
            snapshot.items = itemsResult
            cardStates["item"] = .loaded
        } else {
            cardStates["item"] = .failed
        }
        if let tasksResult {
            snapshot.tasks = tasksResult.filter { $0.status != "CANCELLED" }
            cardStates["task"] = .loaded
        } else {
            cardStates["task"] = .failed
        }
        if let wishesResult {
            snapshot.wishes = wishesResult
            cardStates["wish"] = .loaded
        } else {
            cardStates["wish"] = .failed
        }
        unread = Int(unreadResult ?? 0)

        await ensureConditionalLoads()
    }

    @MainActor
    private func ensureConditionalLoads() async {
        if canReadBook, layout.contains(where: { $0.id == "finance:trend" }), !ledgerLoaded {
            await loadLedger()
        }
        let hasDaily = layout.compactMap { WarmWidgetCatalog.resolve($0) }.contains { $0.kind == .daily }
        if hasDaily, !dailyLoaded {
            await loadDaily()
        }
    }

    @MainActor
    private func loadLedger() async {
        cardStates["ledger"] = .loading
        if let ledger: WarmLedgerResponse = try? await env.api.get("/book/ledger") {
            snapshot.ledger = ledger
            ledgerLoaded = true
            cardStates["ledger"] = .loaded
        } else {
            cardStates["ledger"] = .failed
        }
    }

    @MainActor
    private func loadDaily() async {
        dailyPrefs = WarmDailyPrefs.load()
        cardStates["daily"] = .loading
        var image: WarmDailyImage? = snapshot.dailyImage
        var knowledge: String? = snapshot.dailyKnowledge
        var failed = false

        if dailyPrefs.imageOn {
            if let res: WarmDailyImage = try? await env.api.get("/public/daily-image") {
                image = res
            } else {
                failed = true
            }
        } else {
            image = nil
        }

        if dailyPrefs.knowledgeOn {
            let types = dailyPrefs.types.joined(separator: ",")
            if let res: WarmDailyKnowledge = try? await env.api.get("/public/daily-knowledge", query: [URLQueryItem(name: "types", value: types)]) {
                knowledge = res.content
            } else {
                failed = true
            }
        } else {
            knowledge = nil
        }

        snapshot.dailyImage = image
        snapshot.dailyKnowledge = knowledge
        dailyLoaded = true
        if failed, image == nil, knowledge == nil {
            cardStates["daily"] = .failed
        } else {
            cardStates["daily"] = .loaded
        }
    }

    @MainActor
    private func retry(_ widget: WarmResolvedWidget) async {
        let key = widget.dataKey
        cardStates[key] = .loading
        switch key {
        case "home":
            if let res: WarmPublicHome = try? await env.api.get("/public/home") {
                snapshot.home = res
                cardStates["home"] = .loaded
            } else {
                cardStates["home"] = .failed
            }
        case "feed":
            if let res: [FeedItem] = try? await env.api.get("/home/feed", query: [URLQueryItem(name: "limit", value: "20")]) {
                snapshot.feed = res
                cardStates["feed"] = .loaded
            } else {
                cardStates["feed"] = .failed
            }
        case "reminder":
            if let res: PlanTodayResponse = try? await env.api.get("/plan/today") {
                snapshot.today = res
                cardStates["reminder"] = .loaded
            } else {
                cardStates["reminder"] = .failed
            }
        case "finance":
            if let res: WarmBookSummary = try? await env.api.get("/book/summary") {
                snapshot.book = res
                cardStates["finance"] = .loaded
            } else {
                cardStates["finance"] = .failed
            }
        case "ledger":
            ledgerLoaded = false
            await loadLedger()
        case "item":
            if let res: [ItemRow] = try? await env.api.get("/item/list", query: [URLQueryItem(name: "limit", value: "5")]) {
                snapshot.items = res
                cardStates["item"] = .loaded
            } else {
                cardStates["item"] = .failed
            }
        case "task":
            if let res: [TaskItem] = try? await env.api.get("/task/list") {
                snapshot.tasks = res.filter { $0.status != "CANCELLED" }
                cardStates["task"] = .loaded
            } else {
                cardStates["task"] = .failed
            }
        case "wish":
            if let res: [WishItem] = try? await env.api.get("/wish/list") {
                snapshot.wishes = res
                cardStates["wish"] = .loaded
            } else {
                cardStates["wish"] = .failed
            }
        case "weather":
            if let res: WarmWeather = try? await env.api.get("/public/weather") {
                snapshot.weather = res
                cardStates["weather"] = .loaded
            } else {
                cardStates["weather"] = .failed
            }
        case "daily":
            dailyLoaded = false
            await loadDaily()
        default:
            cardStates[key] = .loaded
        }
    }

    // MARK: - 布局编辑与同步

    private func finishEdit() {
        editMode = false
        if layoutTouched {
            persistLayout()
        }
    }

    private func removeWidget(_ widget: WarmResolvedWidget) {
        layout.removeAll { $0.id == widget.id }
        persistLayout()
    }

    private func addWidget(_ def: WarmWidgetDef) {
        layout.append(WarmWidgetLayout(id: def.id, span: def.span, row: def.row))
        persistLayout()
        if def.id == "finance:trend", !ledgerLoaded {
            Task { await loadLedger() }
        }
        if def.kind == .daily, !dailyLoaded {
            Task { await loadDaily() }
        }
    }

    private func resetLayout() {
        layout = WarmWidgetCatalog.defaultLayout
        persistLayout()
    }

    @MainActor
    private func persistLayout() {
        let raw = WarmWidgetCatalog.encode(layout)
        UserDefaults.standard.set(raw, forKey: Self.storageKey)
        UserDefaults.standard.set(true, forKey: Self.unsyncedKey)
        layoutTouched = true
        Task { await pushLayout(raw) }
    }

    @MainActor
    private func pushLayout(_ raw: String) async {
        let body = WarmPrefBody(key: WarmWidgetCatalog.prefKey, value: raw)
        do {
            try await env.api.putVoid("/user-pref", body: body)
            let latest = UserDefaults.standard.string(forKey: Self.storageKey) ?? raw
            if latest == raw {
                UserDefaults.standard.set(false, forKey: Self.unsyncedKey)
            }
        } catch {
            UserDefaults.standard.set(true, forKey: Self.unsyncedKey)
        }
    }

    @MainActor
    private func pushLayout() async {
        await pushLayout(WarmWidgetCatalog.encode(layout))
    }

    @MainActor
    private func syncRemoteLayout() async {
        guard let remote: [String: String] = try? await env.api.get("/user-pref") else { return }
        let remoteRaw = remote[WarmWidgetCatalog.prefKey]
        let localRaw = UserDefaults.standard.string(forKey: Self.storageKey)
        let unsynced = UserDefaults.standard.bool(forKey: Self.unsyncedKey)
        let remoteEmpty = (remoteRaw ?? "").isEmpty

        if unsynced {
            await pushLayout()
            return
        }
        if let localRaw, !localRaw.isEmpty, remoteEmpty {
            await pushLayout(localRaw)
            return
        }
        if let remoteRaw, !remoteRaw.isEmpty, remoteRaw != localRaw {
            if localRaw == nil || (!layoutTouched && !editMode) {
                if let parsed = WarmWidgetCatalog.parse(remoteRaw) {
                    layout = parsed
                    UserDefaults.standard.set(remoteRaw, forKey: Self.storageKey)
                }
            }
        }
    }
}

private struct WarmPrefBody: Encodable {
    let key: String
    let value: String
}

// MARK: - 头部

private struct WarmHomeHeader: View {
    @Environment(AppEnvironment.self) private var env
    let familyName: String
    let memberCount: Int
    let weather: WarmWeather?
    let unread: Int
    let editMode: Bool
    let canEdit: Bool
    let onEdit: () -> Void
    let onReset: () -> Void
    let onDone: () -> Void
    let onPost: () -> Void
    let onFamily: () -> Void
    let onWeather: () -> Void
    let onRemind: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .bottom, spacing: 12) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    greetingText(palette)
                    subline(palette)
                }
                VStack(alignment: .leading, spacing: 2) {
                    greetingText(palette)
                    subline(palette)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            buttons(palette)
                .fixedSize(horizontal: true, vertical: false)
        }
        .padding(.bottom, editMode ? 12 : 20)
    }

    private var greeting: String {
        let calendar = Calendar.current
        let comps = calendar.dateComponents([.month, .day], from: Date())
        if comps.month == 12 && comps.day == 25 { return "圣诞快乐" }
        let hour = calendar.component(.hour, from: Date())
        if hour < 6 { return "凌晨 · 好梦" }
        if hour < 12 { return "早安" }
        if hour < 18 { return "午后" }
        return "晚上好 · 家人都在"
    }

    private func greetingText(_ palette: ThemePalette) -> some View {
        Text(greeting)
            .font(.system(size: 20, weight: .semibold))
            .foregroundStyle(palette.text)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
    }

    private func subline(_ palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            Text("\(familyName) · \(memberCount) 位家人")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textTertiary)
                .lineLimit(1)
            if let weather, weather.temp != nil {
                Button(action: onWeather) {
                    HStack(spacing: 0) {
                        Rectangle()
                            .fill(palette.line)
                            .frame(width: 1, height: 12)
                        Text("\(weather.tempText)° · \(weather.text ?? "")")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .padding(.leading, 10)
                    }
                    .padding(.leading, 10)
                }
                .buttonStyle(.plain)
            }
            if env.session.state == .authenticated && !editMode {
                Button(action: onRemind) {
                    HStack(spacing: 4) {
                        Rectangle()
                            .fill(palette.line)
                            .frame(width: 1, height: 12)
                        Text("🔔 提醒")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                        if unread > 0 {
                            Text("\(unread)")
                                .font(.system(size: 10.5, weight: .semibold))
                                .foregroundStyle(palette.brandText)
                                .padding(.horizontal, 4)
                                .frame(minWidth: 16, minHeight: 16)
                                .background(palette.brand, in: Capsule())
                        }
                    }
                    .padding(.leading, 10)
                }
                .buttonStyle(.plain)
                .padding(.leading, 10)
            }
        }
    }

    private func buttons(_ palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            if !editMode {
                if canEdit {
                    Button("编辑首页", action: onEdit)
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
                Button("+ 发点什么", action: onPost)
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                Button("家人", action: onFamily)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            } else {
                Button("恢复默认", action: onReset)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("完成", action: onDone)
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
    }
}

// MARK: - 卡片外壳

private struct WarmWidgetCardView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let snapshot: WarmHomeSnapshot
    let state: WarmCardLoadState
    let editMode: Bool
    let stacked: Bool
    let dailyPrefs: WarmDailyPrefs
    let onOpen: (NativeRoute) -> Void
    let onRetry: () -> Void
    let onRemove: () -> Void
    let onReloadDaily: () -> Void

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .topTrailing) {
            Group {
                content(palette: palette)
            }
            .padding(widget.isCompact ? 8 : 18)
            .frame(
                maxWidth: .infinity,
                maxHeight: .infinity,
                alignment: widget.isCompact ? .center : .topLeading
            )
            .allowsHitTesting(!editMode)

            if editMode {
                removeButton(palette)
            }
        }
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(
                    editMode ? palette.accent : palette.border,
                    style: StrokeStyle(lineWidth: 1, dash: editMode ? [5, 4] : [])
                )
        )
        .warmShadow(palette)
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .onTapGesture {
            guard !editMode else { return }
            if widget.isCompact || widget.isLinkCard {
                openCard()
            }
        }
        .accessibilityElement(children: .contain)
    }

    private func removeButton(_ palette: ThemePalette) -> some View {
        Button(action: onRemove) {
            Text("✕")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 24, height: 24)
                .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .warmShadow(palette)
        }
        .buttonStyle(.plain)
        .padding(6)
        .accessibilityLabel("移除组件")
    }

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        if widget.isCompact {
            WarmTileContentView(widget: widget)
        } else if state == .loading {
            VStack(alignment: .leading, spacing: 0) {
                WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
                WarmEmptyText(text: "加载中...")
            }
        } else if state == .failed {
            VStack(alignment: .leading, spacing: 0) {
                WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
                HStack(spacing: 6) {
                    Text("加载失败")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                    Button(action: onRetry) {
                        Text("重试")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 20)
            }
        } else {
            resolved(palette: palette)
        }
    }

    @ViewBuilder
    private func resolved(palette: ThemePalette) -> some View {
        switch widget.kind {
        case .photos:
            WarmPhotosWidgetView(
                photos: snapshot.photos,
                variant: widget.photoVariant,
                editMode: editMode,
                stacked: stacked,
                onOpenAlbum: { onOpen(.album) }
            )
        case .feed:
            if widget.id == "feed:cards" {
                WarmFeedCardsWidgetView(
                    items: snapshot.feed,
                    editMode: editMode,
                    stacked: stacked,
                    onOpen: onOpen
                )
            } else {
                WarmFeedListWidgetView(widget: widget, items: snapshot.feed, onOpen: onOpen)
            }
        case .reminder:
            WarmReminderWidgetView(widget: widget, today: snapshot.today, onOpen: onOpen)
        case .anni:
            if widget.id == "anni:cards" {
                WarmAnniCardsWidgetView(widget: widget, events: snapshot.anniversaries, onOpen: onOpen)
            } else {
                WarmAnniWidgetView(widget: widget, events: snapshot.anniversaries)
            }
        case .finance:
            if widget.id == "finance:trend" {
                WarmFinanceTrendWidgetView(
                    widget: widget,
                    rows: WarmTrend.recentMonths(snapshot.ledger),
                    stacked: stacked
                )
            } else {
                WarmFinanceWidgetView(widget: widget, summary: snapshot.book)
            }
        case .item:
            WarmItemWidgetView(widget: widget, items: snapshot.items, onOpen: onOpen)
        case .task:
            WarmTaskWidgetView(widget: widget, tasks: snapshot.tasks, onOpen: onOpen)
        case .wish:
            WarmWishWidgetView(widget: widget, wishes: snapshot.wishes, onOpen: onOpen)
        case .weather:
            WarmWeatherWidgetView(weather: snapshot.weather)
        case .daily:
            WarmDailyWidgetView(
                prefs: dailyPrefs,
                image: snapshot.dailyImage,
                knowledge: snapshot.dailyKnowledge,
                stacked: stacked,
                onReload: onReloadDaily
            )
        case .link(let code):
            WarmLinkWidgetView(widget: widget, code: code, onOpen: onOpen)
        case .unknown:
            EmptyView()
        }
    }

    private var tileRoute: NativeRoute? {
        if case .link(let code) = widget.kind {
            return WarmLinkMeta.meta(for: code)?.route
        }
        switch widget.base {
        case "weather": return .web(path: "/weather", title: "天气")
        case "feed": return .blog
        case "photos": return .album
        case "anni": return .anniversary
        case "finance": return .book
        case "item": return .item
        case "task": return .task
        case "wish": return .wish
        case "reminder": return .plan
        default: return nil
        }
    }

    private func openCard() {
        if widget.isCompact {
            if let route = tileRoute { onOpen(route) }
            return
        }
        switch widget.base {
        case "weather":
            onOpen(.web(path: "/weather", title: "天气"))
        case "anni":
            onOpen(.anniversary)
        case "finance":
            onOpen(.book)
        default:
            break
        }
    }
}

// MARK: - 12 列稀疏网格排布(对应 CSS grid auto-flow: row, 80pt 行高 / 16pt 间距)

private struct WarmGridMetrics {
    let rects: [String: CGRect]
    let height: CGFloat
}

private enum WarmGrid {
    static let gap: CGFloat = 16
    static let rowHeight: CGFloat = 80

    static func measure(widgets: [WarmResolvedWidget], contentWidth: CGFloat) -> WarmGridMetrics {
        let width = max(0, contentWidth)
        let colWidth = max(0, (width - gap * 11) / 12)
        var occupied = Set<Int>()
        var rects: [String: CGRect] = [:]
        var cursorRow = 0
        var cursorCol = 0
        var maxRow = 0

        for widget in widgets {
            let span = min(12, max(1, widget.span))
            let rowSpan = max(1, widget.row)
            if cursorCol + span > 12 {
                cursorRow += 1
                cursorCol = 0
            }
            while !fits(occupied, row: cursorRow, col: cursorCol, span: span, rowSpan: rowSpan) {
                cursorCol += 1
                if cursorCol + span > 12 {
                    cursorRow += 1
                    cursorCol = 0
                }
            }
            for row in cursorRow..<(cursorRow + rowSpan) {
                for col in cursorCol..<(cursorCol + span) {
                    occupied.insert(row * 12 + col)
                }
            }
            let x = CGFloat(cursorCol) * (colWidth + gap)
            let y = CGFloat(cursorRow) * (rowHeight + gap)
            let cardWidth = colWidth * CGFloat(span) + gap * CGFloat(span - 1)
            let cardHeight = rowHeight * CGFloat(rowSpan) + gap * CGFloat(rowSpan - 1)
            rects[widget.id] = CGRect(x: x, y: y, width: cardWidth, height: cardHeight)
            maxRow = max(maxRow, cursorRow + rowSpan)
            cursorCol += span
        }

        let height = maxRow > 0 ? CGFloat(maxRow) * rowHeight + CGFloat(maxRow - 1) * gap : 0
        return WarmGridMetrics(rects: rects, height: height)
    }

    private static func fits(_ occupied: Set<Int>, row: Int, col: Int, span: Int, rowSpan: Int) -> Bool {
        guard col + span <= 12 else { return false }
        for r in row..<(row + rowSpan) {
            for c in col..<(col + span) {
                if occupied.contains(r * 12 + c) { return false }
            }
        }
        return true
    }
}
