import SwiftUI
import UniformTypeIdentifiers

/// 暖居首页:1:1 翻译 Web `components/warm/WarmHome.vue`。
/// - 分享落地门脸(非本家且有封面时显示);
/// - 问候标题 + 副行(家庭名 · 家人数 / 天气 / 提醒) + 编辑 / 发动态 / 家人入口;
/// - 桌面(宽度 > 880)走 12 列 × 80pt 网格;宽度 ≤ 880 单列纵排、高度自适应;
/// - 编辑态(仅 OWNER 可进入):卡片手柄拖拽排序 / 右下角缩放 / 样式切换 / 移除 / 托盘添加 / 恢复默认;
/// - 布局、数据源、每日内容与 `/user-pref` 同步口径与 Web 逐项一致。
struct WarmHomeView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(WarmHomeStore.self) private var warmStore
    @Environment(\.scenePhase) private var scenePhase
    @State private var model = WarmHomeModel()

    var body: some View {
        GeometryReader { proxy in
            let palette = env.theme.palette
            let stacked = env.layout.size.width <= 880
            let contentWidth = max(0, proxy.size.width - 48)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if showDoorSign {
                        doorSign(palette: palette)
                    }
                    header(palette: palette)
                    if warmStore.editMode {
                        editHint(palette: palette)
                    }
                    grid(contentWidth: contentWidth, stacked: stacked, palette: palette)
                    if warmStore.editMode {
                        let available = model.availableWidgets()
                        if !available.isEmpty {
                            addTray(available, palette: palette)
                        }
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .leading)
                .foregroundStyle(palette.text)
            }
            // NavigationStack 的根控制器有系统底色，主页需要在栈内铺纸。
            .ihomyPageBackground(palette)
        }
        .modifier(WarmHomeTasksModifier(model: model))
        .onDisappear {
            model.cancelReorder()
            model.endResize()
            model.flushPrefs()
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    // MARK: - 分享落地门脸(对应 FamilyCoverBanner.vue)

    private var showDoorSign: Bool {
        guard let family = model.snapshot.family,
              let cover = family.coverImage,
              !cover.isEmpty else { return false }
        let current = env.session.user?.familyId.map(String.init) ?? ""
        return String(family.id) != current
    }

    private func doorSign(palette: ThemePalette) -> some View {
        let family = model.snapshot.family
        let cover = family?.coverImage ?? ""
        return Color.clear
            .aspectRatio(16.0 / 9.0, contentMode: .fit)
            .overlay {
                GeometryReader { geo in
                    ZStack(alignment: .bottomLeading) {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: false)
                            .frame(width: geo.size.width, height: geo.size.height)
                            .clipped()
                        VStack(alignment: .leading, spacing: 3) {
                            if let name = family?.name, !name.isEmpty {
                                Text(name)
                                    .font(.system(size: 18, weight: .semibold))
                                    .tracking(0.36)
                                    .lineLimit(1)
                                    .shadow(color: .black.opacity(0.35), radius: 6, x: 0, y: 1)
                            }
                            if let desc = family?.description, !desc.isEmpty {
                                Text(desc)
                                    .font(.system(size: 12))
                                    .opacity(0.86)
                                    .lineLimit(1)
                            }
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.top, 28)
                        .padding(.horizontal, 18)
                        .padding(.bottom, 14)
                        .background(
                            LinearGradient(
                                colors: [.clear, .black.opacity(0.55)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .allowsHitTesting(false)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Color.black.opacity(0.06))
            )
            .padding(.bottom, 20)
    }

    // MARK: - 头部

    private var familyName: String {
        if let name = model.snapshot.family?.name, !name.isEmpty { return name }
        return "ihomy"
    }

    private func greeting(at date: Date) -> String {
        let calendar = Calendar.current
        let comps = calendar.dateComponents([.month, .day, .hour], from: date)
        if comps.month == 12 && comps.day == 25 { return "圣诞快乐" }
        let hour = comps.hour ?? 0
        if hour < 6 { return "凌晨 · 好梦" }
        if hour < 12 { return "早安" }
        if hour < 18 { return "午后" }
        return "晚上好 · 家人都在"
    }

    private func jsNumber(_ value: Double) -> String {
        if value == value.rounded() { return String(Int(value)) }
        return String(value)
    }

    private func header(palette: ThemePalette) -> some View {
        HStack(alignment: .bottom, spacing: 12) {
            headLine(palette: palette)
                .frame(maxWidth: .infinity, alignment: .leading)
            headButtons(palette: palette)
        }
        .padding(.bottom, 20)
    }

    private func headLine(palette: ThemePalette) -> some View {
        let greetingText = greeting(at: model.clockNow)
        return ViewThatFits(in: .horizontal) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(greetingText)
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .fixedSize()
                subline(palette: palette)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(greetingText)
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .fixedSize()
                subline(palette: palette)
            }
        }
    }

    private func subline(palette: ThemePalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text("\(familyName) · \(model.snapshot.memberCount) 位家人")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textTertiary)
                .lineLimit(1)
                .fixedSize()
            if let weather = model.snapshot.weather, let temp = weather.temp {
                Button {
                    env.router.open(.weather)
                } label: {
                    Text("\(jsNumber(temp))° · \(weather.text ?? "")")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .fixedSize()
                        .padding(.leading, 10)
                        .overlay(alignment: .leading) {
                            Rectangle()
                                .fill(palette.line)
                                .frame(width: 1, height: 12)
                        }
                        .padding(.leading, 10)
                }
                .buttonStyle(.plain)
            }
            if env.session.isLoggedIn && !warmStore.editMode {
                Button {
                    env.router.open(.notifications)
                } label: {
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text("🔔 提醒")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .fixedSize()
                        if model.notifyUnread > 0 {
                            Text("\(model.notifyUnread)")
                                .font(.system(size: 10.5, weight: .semibold))
                                .foregroundStyle(palette.brandText)
                                .monospacedDigit()
                                .padding(.horizontal, 4)
                                .frame(minWidth: 16, minHeight: 16)
                                .background(palette.brand, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                    }
                    .padding(.leading, 10)
                    .overlay(alignment: .leading) {
                        Rectangle()
                            .fill(palette.line)
                            .frame(width: 1, height: 12)
                    }
                    .padding(.leading, 10)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func headButtons(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            if !warmStore.editMode {
                if env.session.isOwner {
                    Button("编辑首页") {
                        warmStore.editMode = true
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                }
                Button("+ 发点什么") {
                    env.router.open(.blog)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                Button("家人") {
                    env.router.open(.member)
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
            } else {
                Button("恢复默认") {
                    model.resetLayout()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                Button("完成") {
                    warmStore.editMode = false
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
        .fixedSize()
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

    // MARK: - 网格

    private var weatherMetricsVisible: Bool {
        guard let detail = model.snapshot.weatherDetail else { return false }
        let now = detail.nowFull
        let pm = detail.air?.pm2p5
        let hasHumidity = now?.humidity != nil
        let hasWind = !((now?.windDir ?? "").isEmpty && (now?.windScale ?? "").isEmpty)
        let hasPM = !(pm ?? "").isEmpty
        return hasHumidity || hasWind || hasPM
    }

    private var weatherForecastVisible: Bool {
        guard let daily = model.snapshot.weatherDetail?.daily else { return false }
        return !Array(daily.dropFirst().prefix(3)).isEmpty
    }

    /// ≤880 时天气活窗没有网格行高可撑开,按 WeatherWindow 内容结构给出等效高度(近似值)。
    private func stackedWeatherHeight(_ widget: WarmResolvedWidget, gridWidth: CGFloat) -> CGFloat {
        if widget.row == 1 { return 84 }
        let width = max(0, gridWidth - 36)
        let short = widget.row <= 2
        let gap = short ? 4.0 : Double(min(max(width * 0.02, 8), 16))
        let header: CGFloat = 17
        let bar: CGFloat = 25
        var total: CGFloat = 36 + header + CGFloat(gap) + 135
        if widget.span == 12 && weatherMetricsVisible { total += CGFloat(gap) + bar }
        if widget.span >= 6 && weatherForecastVisible { total += CGFloat(gap) + bar }
        return total
    }

    @ViewBuilder
    private func grid(contentWidth: CGFloat, stacked: Bool, palette: ThemePalette) -> some View {
        let entries = model.displayEntries(env: env)
        if stacked {
            stackedGrid(entries: entries, contentWidth: contentWidth, palette: palette)
        } else {
            desktopGrid(entries: entries, contentWidth: contentWidth, palette: palette)
        }
    }

    private func desktopGrid(entries: [WarmGridEntry], contentWidth: CGFloat, palette: ThemePalette) -> some View {
        let floatingId = model.reorderPreview?.id
        let layoutEntries = floatingId == nil ? entries : entries.filter { $0.id != floatingId }
        let result = WarmGridLayout.compute(entries: layoutEntries, width: contentWidth)
        let byId = Dictionary(uniqueKeysWithValues: entries.map { ($0.id, $0) })
        let emptyEditing = warmStore.editMode && result.placements.isEmpty
        let gridHeight = max(result.height, emptyEditing ? 120 : 0)
        return ZStack(alignment: .topLeading) {
            ForEach(result.placements) { placement in
                if let entry = byId[placement.id] {
                    WarmHomeCardView(
                        model: model,
                        entry: entry,
                        palette: palette,
                        stacked: false,
                        isFloating: false
                    )
                    .frame(width: placement.rect.width, height: placement.rect.height)
                    .background(
                        GeometryReader { geo in
                            Color.clear.preference(
                                key: WarmGridFramePreferenceKey.self,
                                value: [entry.id: geo.frame(in: .named("warmGrid"))]
                            )
                        }
                    )
                    .position(x: placement.rect.midX, y: placement.rect.midY)
                }
            }
            if let preview = model.reorderPreview, let source = byId[preview.id] {
                floatingCard(preview: preview, entry: source, palette: palette)
            }
        }
        .frame(width: contentWidth, height: gridHeight, alignment: .topLeading)
        .coordinateSpace(name: "warmGrid")
        .background(
            GeometryReader { geo in
                Color.clear.preference(key: WarmGridSizePreferenceKey.self, value: geo.size)
            }
        )
        .modifier(WarmDragClipModifier(active: model.reorderPreview != nil))
        .onPreferenceChange(WarmGridFramePreferenceKey.self) { frames in
            model.gridFrames = frames
        }
        .onPreferenceChange(WarmGridSizePreferenceKey.self) { size in
            model.gridSize = size
        }
        .onDrop(
            of: [UTType.text, UTType.plainText],
            delegate: WarmGridDropDelegate(model: model, env: env, store: warmStore)
        )
    }

    private func stackedGrid(entries: [WarmGridEntry], contentWidth: CGFloat, palette: ThemePalette) -> some View {
        let floatingId = model.reorderPreview?.id
        let layoutEntries = floatingId == nil ? entries : entries.filter { $0.id != floatingId }
        let emptyEditing = warmStore.editMode && layoutEntries.isEmpty
        return ZStack(alignment: .topLeading) {
            VStack(spacing: 16) {
                ForEach(layoutEntries) { entry in
                    let height = stackedCardHeight(entry, gridWidth: contentWidth)
                    WarmHomeCardView(
                        model: model,
                        entry: entry,
                        palette: palette,
                        stacked: true,
                        isFloating: false
                    )
                    .modifier(WarmFixedHeightModifier(height: height))
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                    .background(
                        GeometryReader { geo in
                            Color.clear.preference(
                                key: WarmGridFramePreferenceKey.self,
                                value: [entry.id: geo.frame(in: .named("warmGrid"))]
                            )
                        }
                    )
                }
            }
            .frame(maxWidth: .infinity, alignment: .topLeading)
            if let preview = model.reorderPreview,
               let source = entries.first(where: { $0.id == preview.id }) {
                floatingCard(preview: preview, entry: source, palette: palette)
            }
        }
        .frame(maxWidth: .infinity, minHeight: emptyEditing ? 120 : nil, alignment: .topLeading)
        .coordinateSpace(name: "warmGrid")
        .background(
            GeometryReader { geo in
                Color.clear.preference(key: WarmGridSizePreferenceKey.self, value: geo.size)
            }
        )
        .modifier(WarmDragClipModifier(active: model.reorderPreview != nil))
        .onPreferenceChange(WarmGridFramePreferenceKey.self) { frames in
            model.gridFrames = frames
        }
        .onPreferenceChange(WarmGridSizePreferenceKey.self) { size in
            model.gridSize = size
        }
        .onDrop(
            of: [UTType.text, UTType.plainText],
            delegate: WarmGridDropDelegate(model: model, env: env, store: warmStore)
        )
    }

    private func stackedCardHeight(_ entry: WarmGridEntry, gridWidth: CGFloat) -> CGFloat? {
        if entry.id == "__slot__" {
            return model.reorderPreview?.height
        }
        if entry.isCompact { return 72 }
        if let widget = entry.resolvedWidget, widget.kind == .weather {
            return stackedWeatherHeight(widget, gridWidth: gridWidth)
        }
        return nil
    }

    private func floatingCard(preview: WarmReorderPreview, entry: WarmGridEntry, palette: ThemePalette) -> some View {
        let originX = preview.pointer.x - preview.grabOffset.x
        let originY = preview.pointer.y - preview.grabOffset.y
        return WarmHomeCardView(
            model: model,
            entry: entry,
            palette: palette,
            stacked: env.layout.size.width <= 880,
            isFloating: true
        )
        .frame(width: preview.width, height: preview.height)
        .position(x: originX + preview.width / 2, y: originY + preview.height / 2)
        .zIndex(20)
        .allowsHitTesting(false)
    }

    // MARK: - 添加组件托盘

    private func addTray(_ available: [WarmWidgetDef], palette: ThemePalette) -> some View {
        WarmFlowLayout(spacing: 8) {
            Text("添加组件")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textTertiary)
                .padding(.trailing, 4)
            ForEach(available) { def in
                Button {
                    model.addWidget(def.id)
                } label: {
                    HStack(spacing: 6) {
                        Text(def.icon)
                            .font(.system(size: 14))
                        Text(def.label)
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                        if !def.suffix.isEmpty {
                            Text("· \(def.suffix)")
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textTertiary)
                        }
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

// MARK: - 单张卡片

private struct WarmHomeCardView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(WarmHomeStore.self) private var warmStore
    let model: WarmHomeModel
    let entry: WarmGridEntry
    let palette: ThemePalette
    let stacked: Bool
    let isFloating: Bool

    @State private var reorderEntryId: String?
    @State private var resizeEntryId: String?

    var body: some View {
        let edit = warmStore.editMode
        let preview = entry.isPreview
        let radius: CGFloat = palette.isWarm && !preview ? 5 : 16
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        ZStack {
            content(edit: edit, preview: preview)
        }
        .frame(maxWidth: .infinity, maxHeight: stacked ? nil : .infinity, alignment: .topLeading)
        .background {
            if preview {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(palette.brand.opacity(0.05))
            } else {
                WarmPaintedCardBackground(
                    palette: palette,
                    surface: WarmPaperMaterial.surface(for: entry.id)
                )
            }
        }
        .clipShape(shape)
        .overlay {
            if edit && !preview {
                shape.strokeBorder(palette.accent, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
            } else if preview {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(palette.accent, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
            }
        }
        .overlay(alignment: .topLeading) {
            if edit && !preview {
                styleControl()
            }
        }
        .overlay(alignment: .topTrailing) {
            if edit && !preview {
                topRightHandles()
            }
        }
        .overlay(alignment: .bottomTrailing) {
            if edit && !preview {
                resizeHandle()
            }
        }
        .modifier(WarmCardShadowModifier(palette: palette, enabled: !preview, hover: isFloating))
        .modifier(
            WarmCardTapModifier(
                enabled: !edit && !preview && (entry.isCompact || entry.isLinkCard),
                action: handleTap
            )
        )
        .allowsHitTesting(!isFloating)
        .onChange(of: warmStore.editMode) { _, on in
            if !on {
                reorderEntryId = nil
                resizeEntryId = nil
            }
        }
    }

    private func handleTap() {
        if entry.isCompact {
            if let route = entry.tileRoute {
                env.router.open(route)
            }
        } else if entry.isLinkCard {
            if let route = entry.cardRoute {
                env.router.open(route)
            }
        }
    }

    // MARK: 卡片内容

    @ViewBuilder
    private func content(edit: Bool, preview: Bool) -> some View {
        Group {
            cardContent()
        }
        .padding(entry.isCompact ? 8 : 18)
        .frame(maxWidth: .infinity, maxHeight: stacked ? nil : .infinity, alignment: .topLeading)
        .allowsHitTesting(!edit || preview)
    }

    @ViewBuilder
    private func cardContent() -> some View {
        if entry.id == "__slot__" {
            VStack(spacing: 8) {
                if !entry.isCompact {
                    Text("松手放置")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
        } else if entry.isCompact, let widget = entry.resolvedWidget {
            WarmTileContentView(widget: widget)
        } else if let widget = entry.resolvedWidget,
                  let state = model.cardState(for: entry, env: env) {
            switch state {
            case .loading:
                VStack(alignment: .leading, spacing: 0) {
                    WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
                    WarmEmptyText(text: "加载中...", verticalPadding: 20)
                }
            case .failed:
                VStack(alignment: .leading, spacing: 0) {
                    WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
                    HStack(spacing: 6) {
                        Spacer(minLength: 0)
                        Text("加载失败")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                        Button("重试") {
                            model.retry(entry.dataKey)
                        }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                        .buttonStyle(.plain)
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 20)
                }
            case .loaded:
                widgetContent(widget)
            }
        } else if let widget = entry.resolvedWidget {
            widgetContent(widget)
        } else if case .dropPreview(let label, let icon, let hint) = entry.kind {
            VStack(spacing: 8) {
                Text(icon)
                    .font(.system(size: 30))
                    .lineLimit(1)
                Text(label)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Text(hint.isEmpty ? "松手放置" : hint)
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
        } else {
            EmptyView()
        }
    }

    @ViewBuilder
    private func widgetContent(_ widget: WarmResolvedWidget) -> some View {
        switch widget.kind {
        case .weather:
            WarmWeatherWidgetView(
                weather: model.snapshot.weather,
                detail: model.snapshot.weatherDetail,
                night: model.weatherNight,
                span: widget.span,
                row: widget.row,
                stacked: stacked
            )
        case .feed:
            if widget.id == "feed:cards" {
                WarmFeedCardsWidgetView(
                    widget: widget,
                    items: model.snapshot.feed,
                    editMode: warmStore.editMode,
                    stacked: stacked,
                    onOpen: { env.router.open($0) }
                )
            } else {
                WarmFeedListWidgetView(
                    widget: widget,
                    items: model.snapshot.feed,
                    onOpen: { env.router.open($0) }
                )
            }
        case .photos:
            WarmPhotosWidgetView(
                photos: model.snapshot.photos,
                variant: widget.photoVariant,
                editMode: warmStore.editMode,
                stacked: stacked,
                onOpenAlbum: { env.router.open(.album) }
            )
        case .anni:
            if widget.id == "anni:cards" {
                WarmAnniCardsWidgetView(
                    widget: widget,
                    events: model.snapshot.anniversaries,
                    editMode: warmStore.editMode,
                    onOpen: { env.router.open($0) }
                )
            } else {
                WarmAnniWidgetView(widget: widget, events: model.snapshot.anniversaries)
            }
        case .finance:
            if widget.id == "finance:trend" {
                WarmFinanceTrendWidgetView(
                    widget: widget,
                    rows: WarmTrend.recentMonths(model.snapshot.ledger),
                    stacked: stacked
                )
            } else {
                WarmFinanceWidgetView(
                    widget: widget,
                    summary: model.snapshot.book,
                    holding: WarmPortfolio.holding(model.snapshot.financeList),
                    onOpen: { env.router.open($0) }
                )
            }
        case .item:
            WarmItemWidgetView(
                widget: widget,
                items: model.snapshot.items,
                house: model.snapshot.itemHouse,
                floorPlan: model.snapshot.itemFloorPlan,
                imgTransform: model.snapshot.itemImgTransform,
                imgSize: model.snapshot.itemImgSize,
                uiImage: model.snapshot.itemImage,
                editMode: warmStore.editMode,
                stacked: stacked,
                onOpen: { env.router.open($0) },
                onToast: { warmStore.showToast($0) }
            )
        case .task:
            WarmTaskWidgetView(
                widget: widget,
                tasks: model.snapshot.tasks,
                onOpen: { env.router.open($0) }
            )
        case .wish:
            WarmWishWidgetView(
                widget: widget,
                wishes: model.snapshot.wishes,
                onOpen: { env.router.open($0) }
            )
        case .reminder:
            WarmReminderWidgetView(
                widget: widget,
                today: model.snapshot.today,
                onOpen: { env.router.open($0) }
            )
        case .daily:
            WarmDailyWidgetView(
                prefs: model.dailyPrefs,
                image: model.snapshot.dailyImage,
                knowledge: model.snapshot.dailyKnowledge,
                stacked: stacked,
                editMode: warmStore.editMode,
                onReload: {
                    Task { await model.reloadDaily(env: env) }
                }
            )
        case .link(let code):
            WarmLinkWidgetView(
                widget: widget,
                code: code,
                onOpen: { env.router.open($0) }
            )
        case .unknown:
            EmptyView()
        }
    }

    // MARK: 编辑手柄(触屏 coarse 档尺寸)

    @ViewBuilder
    private func styleControl() -> some View {
        let options = model.styleOptions(for: entry.id)
        if !options.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Button {
                    model.toggleStyleMenu(entry.id)
                } label: {
                    Text("样式")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(model.styleMenuId == entry.id ? palette.card : palette.textSecondary)
                        .padding(.horizontal, 11)
                        .frame(height: 32)
                        .background(
                            model.styleMenuId == entry.id ? palette.accent : palette.cardSecondary,
                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                        )
                        .warmShadow(palette)
                }
                .buttonStyle(.plain)
                if model.styleMenuId == entry.id {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("切换样式")
                            .font(.system(size: 10.5))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.top, 2)
                            .padding(.leading, 8)
                            .padding(.bottom, 4)
                        ForEach(options) { option in
                            Button {
                                model.switchStyle(from: entry, to: option.id)
                            } label: {
                                HStack(spacing: 6) {
                                    Text(option.icon)
                                        .font(.system(size: 13))
                                    Text(option.styleName)
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.text)
                                        .lineLimit(1)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 6)
                                .padding(.horizontal, 8)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(6)
                    .frame(minWidth: 118, alignment: .leading)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .warmShadow(palette, hover: true)
                }
            }
            .padding(.leading, 6)
            .padding(.top, 6)
        }
    }

    private func topRightHandles() -> some View {
        HStack(alignment: .top, spacing: 8) {
            Text("⋮⋮")
                .font(.system(size: 15))
                .tracking(-2)
                .foregroundStyle(palette.textTertiary)
                .frame(width: 34, height: 34)
                .contentShape(Rectangle())
                .highPriorityGesture(reorderGesture)
            Button {
                model.removeWidget(entry)
            } label: {
                Text("✕")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 32, height: 32)
                    .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .warmShadow(palette)
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 6)
        .padding(.trailing, 6)
    }

    private var reorderGesture: some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .named("warmGrid"))
            .onChanged { value in
                if reorderEntryId != entry.id {
                    reorderEntryId = entry.id
                    model.beginReorder(entry: entry, startLocation: value.startLocation, env: env)
                }
                model.updateReorder(location: value.location, env: env)
            }
            .onEnded { value in
                guard reorderEntryId == entry.id else { return }
                reorderEntryId = nil
                model.endReorder(location: value.location, env: env)
            }
    }

    private func resizeHandle() -> some View {
        ZStack(alignment: .bottomTrailing) {
            Color.clear
                .frame(width: 38, height: 38)
                .contentShape(Rectangle())
            Path { path in
                path.move(to: CGPoint(x: 8, y: 0))
                path.addLine(to: CGPoint(x: 8, y: 8))
                path.addLine(to: CGPoint(x: 0, y: 8))
            }
            .stroke(palette.textTertiary, style: StrokeStyle(lineWidth: 2, lineCap: .square, lineJoin: .miter))
            .frame(width: 8, height: 8)
            .padding(.trailing, 5)
            .padding(.bottom, 5)
        }
        .frame(width: 38, height: 38)
        .contentShape(Rectangle())
        .highPriorityGesture(
            DragGesture(minimumDistance: 0, coordinateSpace: .named("warmGrid"))
                .onChanged { value in
                    if resizeEntryId != entry.id {
                        resizeEntryId = entry.id
                        model.beginResize(entry: entry, startLocation: value.startLocation, env: env)
                    }
                    model.updateResize(location: value.location)
                }
                .onEnded { _ in
                    guard resizeEntryId == entry.id else { return }
                    resizeEntryId = nil
                    model.endResize()
                }
        )
    }
}

// MARK: - 手势 / 拖放 / 偏好辅助

private struct WarmGridDropDelegate: DropDelegate {
    let model: WarmHomeModel
    let env: AppEnvironment
    let store: WarmHomeStore

    func validateDrop(info: DropInfo) -> Bool {
        MainActor.assumeIsolated {
            store.draggingCode != nil
        }
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        let point = info.location
        Task { @MainActor in
            model.updateDropPreview(at: point, env: env, store: store)
        }
        return DropProposal(operation: .copy)
    }

    func dropExited(info: DropInfo) {
        Task { @MainActor in
            model.clearDropPreview()
        }
    }

    func performDrop(info: DropInfo) -> Bool {
        Task { @MainActor in
            model.performSidebarDrop(env: env, store: store)
            store.draggingCode = nil
            model.clearDropPreview()
        }
        return true
    }
}

private struct WarmFixedHeightModifier: ViewModifier {
    let height: CGFloat?

    @ViewBuilder
    func body(content: Content) -> some View {
        if let height {
            content.frame(height: height)
        } else {
            content
        }
    }
}

private struct WarmCardShadowModifier: ViewModifier {
    let palette: ThemePalette
    let enabled: Bool
    let hover: Bool

    @ViewBuilder
    func body(content: Content) -> some View {
        if enabled {
            if palette.isWarm {
                content.warmShadow(palette, hover: hover)
            } else {
                content.warmStandardShadow(palette, hover: hover)
            }
        } else {
            content
        }
    }
}

private struct WarmCardTapModifier: ViewModifier {
    let enabled: Bool
    let action: () -> Void

    @ViewBuilder
    func body(content: Content) -> some View {
        if enabled {
            content
                .contentShape(Rectangle())
                .onTapGesture(perform: action)
        } else {
            content
        }
    }
}

private struct WarmDragClipModifier: ViewModifier {
    let active: Bool

    @ViewBuilder
    func body(content: Content) -> some View {
        if active {
            content.clipped()
        } else {
            content
        }
    }
}

// MARK: - 数据加载 / 生命周期(对应 WarmHome.vue setup 中的 watcher 与 onMounted)

private struct WarmHomeTasksModifier: ViewModifier {
    @Environment(NativeDeskFeed.self) private var desk
    @Environment(AppEnvironment.self) private var env
    @Environment(WarmHomeStore.self) private var warmStore
    @Environment(\.scenePhase) private var scenePhase
    let model: WarmHomeModel

    func body(content: Content) -> some View {
        let scope = model.scope(env)
        return content
            .task(id: scope) {
                model.configure(env: env, store: warmStore)
                await model.syncSession(env: env)
            }
            .task(id: "home|\(scope)") {
                await model.loadHome(env: env, scope: scope)
                if !Task.isCancelled, model.scope(env) == scope {
                    desk.photos = model.snapshot.family?.id == env.session.user?.familyId ? model.snapshot.photos : []
                }
            }
            .task(id: "weather|\(scope)") {
                await model.loadWeather(env: env)
            }
            .task(id: "notify|\(scope)") {
                await model.loadNotifyUnread(env: env)
                if !Task.isCancelled, model.scope(env) == scope { desk.notices = model.notifyUnread }
            }
            .task {
                await clockLoop()
            }
            .task(id: "feed|\(model.trigger(for: "feed", env: env))") {
                await model.runFeed(env: env, scope: scope)
            }
            .task(id: "reminder|\(model.trigger(for: "reminder", env: env))") {
                await model.runReminder(env: env, scope: scope)
                if !Task.isCancelled, model.scope(env) == scope { desk.agenda = model.snapshot.today }
            }
            .task(id: "finance|\(model.trigger(for: "finance", env: env))") {
                await model.runFinance(env: env, scope: scope)
            }
            .task(id: "holding|\(model.trigger(for: "holding", env: env))") {
                await model.runHolding(env: env, scope: scope)
            }
            .task(id: "ledger|\(model.trigger(for: "ledger", env: env))") {
                await model.runLedger(env: env, scope: scope)
            }
            .task(id: "wish|\(model.trigger(for: "wish", env: env))") {
                await model.runWish(env: env, scope: scope)
            }
            .task(id: "task|\(model.trigger(for: "task", env: env))") {
                await model.runTask(env: env, scope: scope)
            }
            .task(id: "item|\(model.trigger(for: "item", env: env))") {
                await model.runItem(env: env, scope: scope)
            }
            .task(id: "daily|\(model.trigger(for: "daily", env: env))") {
                await model.runDaily(env: env, scope: scope)
            }
            .task(id: warmStore.draggingCode) {
                guard let code = warmStore.draggingCode else {
                    model.clearDropPreview()
                    return
                }
                try? await Task.sleep(nanoseconds: 30_000_000_000)
                guard !Task.isCancelled else { return }
                if warmStore.draggingCode == code {
                    warmStore.draggingCode = nil
                    model.clearDropPreview()
                }
            }
            .onChange(of: warmStore.editMode) { _, on in
                model.handleEditModeChange(on)
            }
            .onChange(of: warmStore.draggingCode) { _, code in
                if code == nil {
                    model.clearDropPreview()
                }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase != .active {
                    model.flushPrefs()
                }
            }
    }

    @MainActor
    private func clockLoop() async {
        model.refreshClock()
        while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: 60_000_000_000)
            if Task.isCancelled { return }
            model.refreshClock()
        }
    }
}
