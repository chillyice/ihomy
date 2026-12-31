import SwiftUI

/// 手机壳首页:逐段翻译 Web `components/MobileHomeFeed.vue`。
/// - 分享落地门脸(别人家且有封面才展示) + 暖居「家人动态」标题;
/// - 布纹吸顶筛选条(全部 / 博客 / 日记 / 照片 / 放映厅 / 愿望 / 任务 / 菜谱 / 书架);
/// - 动态卡:暖居按条目固定手绘纸材,照片在暖居多图时走 16:10 横滑条,其余 80×80 封面;
/// - 类型标签、摘要(60 字截断)、相对时间与 `utils/feed.js` / `utils/datetime.js` 同口径。
struct MobileHomeFeedView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(MobileScrollCoordinator.self) private var scrollCoordinator
    @Environment(\.scenePhase) private var scenePhase

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var onOpenAll: () -> Void = {}

    @State private var items: [FeedItem] = []
    @State private var family: FamilyInfo?
    @State private var loading = true
    @State private var loadError = false
    @State private var filter = "all"
    @State private var requestToken = UUID()
    @State private var doingEntries: [MobileDoingEntry] = []
    @State private var doingNow = Date()

    private struct FeedFilter: Identifiable {
        let code: String
        let label: String
        var id: String { code }
    }

    private let filters: [FeedFilter] = [
        FeedFilter(code: "all", label: "全部"),
        FeedFilter(code: "blog", label: "博客"),
        FeedFilter(code: "diary", label: "日记"),
        FeedFilter(code: "photo", label: "照片"),
        FeedFilter(code: "video", label: "放映厅"),
        FeedFilter(code: "wish", label: "愿望"),
        FeedFilter(code: "task", label: "任务"),
        FeedFilter(code: "recipe", label: "菜谱"),
        FeedFilter(code: "book", label: "书架")
    ]

    private var filtered: [FeedItem] {
        filter == "all" ? items : items.filter { $0.type == filter }
    }

    /// 对应 `showCoverBanner(appStore.family, userStore.userInfo?.familyId)`:
    /// 被看的家庭有封面、id 非空且不是当前用户自家。
    private var showDoorSign: Bool {
        guard let family, let cover = family.coverImage, !cover.isEmpty else { return false }
        let current = env.session.user?.familyId.map(String.init) ?? ""
        return String(family.id) != current
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    Color.clear
                        .frame(height: 0)
                        .id(MobileScrollCoordinator.anchor("home"))

                    if showDoorSign, let family {
                        MobileFamilyCoverBanner(
                            name: family.name ?? "",
                            coverImage: family.coverImage ?? "",
                            description: family.description ?? ""
                        )
                        .padding(.top, 12)
                        .padding(.horizontal, 12)
                    }

                    HStack(spacing: 6) {
                        Text("家人动态")
                            .font(.headline)
                            .foregroundStyle(palette.text)
                        Spacer(minLength: 0)
                        ModuleSearchButton()
                        Button(action: onOpenAll) {
                            Label("全部功能", systemImage: "square.grid.2x2")
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(palette.brand)
                                .frame(minWidth: 44, minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 8)

                    Section {
                        if let doing = doingEntries.first {
                            ScrollView(.horizontal) {
                                HStack(spacing: 8) {
                                    MobileLastDoingCard(entry: doing, now: doingNow) {
                                        goDoing(doing)
                                    }
                                    .containerRelativeFrame(.horizontal)
                                    Button(role: .destructive) {
                                        guard let uid = env.session.user?.id else { return }
                                        MobileLastDoingStore.dismiss(doing, uid: uid)
                                        readDoing()
                                    } label: {
                                        Label(MobileLocale.t("清理", "Clear", locale: .current), systemImage: "trash")
                                            .frame(minWidth: 64, minHeight: 44)
                                    }
                                    .buttonStyle(.bordered)
                                }
                                .scrollTargetLayout()
                            }
                            .scrollIndicators(.hidden)
                            .scrollTargetBehavior(.viewAligned)
                            .id(doing.at)
                            .padding(.horizontal, 12)
                            .padding(.bottom, 2)
                        }

                        feedBody(palette)
                    } header: {
                        filterBar(palette)
                    }
                }
                .background(MobileRootScrollOffsetReader(tab: "home"))
            }
            .background(Color.clear)
            .mobileRootScrollTracking(tab: "home", coordinator: scrollCoordinator)
            .onChange(of: scrollCoordinator.topRequestToken) { _, _ in
                guard scrollCoordinator.shouldScrollToTop(tab: "home") else { return }
                let anchor = MobileScrollCoordinator.anchor("home")
                if scrollCoordinator.topRequestAnimated {
                    withAnimation(.easeInOut(duration: 0.28)) {
                        proxy.scrollTo(anchor, anchor: .top)
                    }
                } else {
                    proxy.scrollTo(anchor, anchor: .top)
                }
            }
            .refreshable {
                async let feed: Void = load()
                await refreshDoing()
                await feed
            }
        }
        .task(id: env.session.familyScopeKey) {
            items = []
            loadError = false
            family = nil
            doingEntries = []
            async let feedLoad: Void = load()
            async let familyLoad: Void = loadFamily()
            await refreshDoing(reloadModules: true)
            _ = await (feedLoad, familyLoad)
        }
        .task {
            // Web `useRecentActivities`:now 每 60 秒刷新一次,过期条目自动隐藏。
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 60_000_000_000)
                guard !Task.isCancelled else { return }
                readDoing()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .ihomyRecentDoingChanged)) { _ in
            readDoing()
        }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task { await refreshDoing() }
        }
    }

    // MARK: - 吸顶筛选条

    @ViewBuilder
    private func filterBar(_ palette: ThemePalette) -> some View {
        if palette.isLiquid {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 4) {
                    ForEach(filters) { entry in
                        let selected = filter == entry.code
                        Button {
                            filter = entry.code
                        } label: {
                            Text(entry.label)
                                .font(.subheadline.weight(selected ? .semibold : .regular))
                                .foregroundStyle(selected ? palette.brand : palette.text)
                                .fixedSize()
                                .padding(.horizontal, 12)
                                .frame(minWidth: 44, minHeight: 44)
                                .background(selected ? palette.leafWash : Color.clear, in: Capsule())
                                .contentShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
                .padding(.horizontal, 4)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 4)
            .clipShape(Capsule())
            .liquidSurface(in: Capsule(), fallback: palette.card)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
        } else {
            classicFilterBar(palette)
        }
    }

    private func classicFilterBar(_ palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: palette.isWarm ? 8 : 22) {
                ForEach(filters) { entry in
                    filterChip(entry, palette: palette)
                }
            }
            .padding(.horizontal, palette.isWarm ? 16 : 20)
            .padding(.vertical, palette.isWarm ? 0 : 12)
        }
        .frame(maxWidth: .infinity)
        .modifier(MobileFeedFilterMask(isWarm: palette.isWarm))
        .background {
            ZStack {
                if palette.isWarm {
                    WarmClothBackground(palette: palette)
                } else {
                    Rectangle().fill(.ultraThinMaterial)
                    Rectangle()
                        .fill(env.theme.mode == .dusk ? palette.card.opacity(0.92) : Color.white.opacity(0.92))
                    // Web `.mobile-home .filter-scroll::before`:非暖居主题在筛选条上叠一层 16% 纸纹。
                    Image("PaperGrain")
                        .resizable(resizingMode: .tile)
                        .opacity(0.16)
                }
            }
        }
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(env.theme.mode == .dusk ? Color.white.opacity(0.06) : Color.black.opacity(0.04))
                .frame(height: 1)
        }
    }

    private func filterChip(_ entry: FeedFilter, palette: ThemePalette) -> some View {
        let active = filter == entry.code
        let isDark = env.theme.mode == .dusk
        // Web `.filter-chip`:选中浅色取 `--color-text-primary`(跟随主题 text),深色固定 #e8dcc8;
        // 未选中浅色取 `--color-text-secondary`,深色固定 #9aa0a8。
        let activeColor = isDark ? Color(hex: 0xE8DCC8) : palette.text
        let inactiveColor = isDark ? Color(hex: 0x9AA0A8) : palette.textSecondary
        return Button {
            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) {
                filter = entry.code
            }
        } label: {
            Text(entry.label)
                .font(.subheadline.weight(active ? .semibold : .regular))
                .foregroundStyle(active ? activeColor : inactiveColor)
                .fixedSize()
                .padding(.vertical, 4)
                .frame(minWidth: 44, minHeight: 44)
                .overlay(alignment: .bottom) {
                    if active {
                        GeometryReader { proxy in
                            RoundedRectangle(cornerRadius: 2, style: .continuous)
                                .fill(isDark ? palette.brand : env.theme.primaryColor)
                                .frame(width: proxy.size.width * 0.6, height: 2.5)
                                .position(
                                    x: proxy.size.width / 2,
                                    // Web:非暖居 bottom:-2px,暖居 bottom:4px(圆角 2px 高度 2.5px)。
                                    y: palette.isWarm
                                        ? proxy.size.height - 4 - 1.25
                                        : proxy.size.height + 2 - 1.25
                                )
                        }
                        .allowsHitTesting(false)
                    }
                }
                .contentShape(Rectangle())
        }
        .buttonStyle(MobileFeedChipButtonStyle())
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    // MARK: - 列表内容

    @ViewBuilder
    private func feedBody(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if loading && items.isEmpty {
                ProgressView()
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity, minHeight: 56)
            }

            if loadError {
                HStack(spacing: 12) {
                    Text("加载失败")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                    Button("重试") {
                        Task { await load() }
                    }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .buttonStyle(.plain)
                    .disabled(loading)
                    .opacity(loading ? 0.5 : 1)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)
            }

            if !filtered.isEmpty {
                VStack(spacing: 12) {
                    ForEach(filtered) { item in
                        feedCard(item, palette: palette)
                    }
                }
            } else if !loading && !loadError {
                Text("暂无数据")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 60)
            }
        }
        .padding(.top, 12)
        .padding(.horizontal, 16)
        .padding(.bottom, palette.isWarm ? 12 : 80)
        .animation(.easeOut(duration: 0.2), value: filter)
    }

    // MARK: - 动态卡片

    private func feedCard(_ item: FeedItem, palette: ThemePalette) -> some View {
        let cover = feedCover(item)
        let isPhoto = item.type == "photo"
        let photoUrls = isPhoto ? (item.urls ?? []) : []
        let showStrip = palette.isWarm && isPhoto && photoUrls.count > 1
        let coverAlt = feedSummary(item, sliceLen: 60)
        let paperKey = "\(item.type)-\(item.rawId.map(String.init) ?? item.createdAt ?? "")"
        let surface = WarmPaperMaterial.surface(for: paperKey)
        let isDark = env.theme.mode == .dusk

        return Button {
            goFeed(item)
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                cardHead(item, palette: palette)

                if isPhoto {
                    VStack(alignment: .leading, spacing: 12) {
                        if showStrip {
                            photoStrip(photoUrls, descriptions: item.descriptions)
                        } else if !cover.isEmpty {
                            singlePhotoCover(cover, alt: coverAlt)
                        }
                        cardText(item, palette: palette)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                } else {
                    HStack(alignment: .top, spacing: 12) {
                        if !cover.isEmpty {
                            RemoteImage(path: cover, thumbnail: true)
                                .frame(width: 80, height: 80)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .accessibilityLabel(coverAlt)
                        }
                        cardText(item, palette: palette)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                if palette.isWarm {
                    WarmPaintedCardBackground(palette: palette, surface: surface)
                } else {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(isDark ? Color.white.opacity(0.06) : Color.white.opacity(0.6))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .strokeBorder(
                                    isDark ? Color.white.opacity(0.06) : Color.black.opacity(0.04),
                                    lineWidth: 1
                                )
                        )
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileFeedCardButtonStyle(palette: palette, painted: palette.isWarm))
    }

    private func cardHead(_ item: FeedItem, palette: ThemePalette) -> some View {
        let rawAuthor = item.authorName ?? ""
        let authorName = rawAuthor.isEmpty ? "家人" : rawAuthor
        let initial = String((rawAuthor.isEmpty ? "U" : rawAuthor).prefix(1))
        let label = feedTypeLabel(item.type)
        let isDark = env.theme.mode == .dusk
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 6))
            : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            ZStack {
                // Web `.el-avatar`:品牌色实底 + 品牌文字色,字号固定 14。
                Circle().fill(palette.brand)
                if let avatar = item.authorAvatar, !avatar.isEmpty {
                    RemoteImage(path: avatar, thumbnail: true)
                        .frame(width: 32, height: 32)
                        .clipShape(Circle())
                } else {
                    Text(initial)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.brandText)
                }
            }
            .frame(width: 32, height: 32)

            Text(authorName)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(isDark ? Color(hex: 0xE8DCC8) : palette.text)
                .lineLimit(typeSize.isAccessibilitySize ? nil : 1)

            if !label.isEmpty {
                Text(label)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(isDark ? palette.brand : env.theme.primaryColor)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(
                        (isDark ? palette.brand.opacity(0.15) : Color(hex: 0xB88C6E).opacity(0.10)),
                        in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                    )
            }

            if !typeSize.isAccessibilitySize { Spacer(minLength: 4) }

            Text(Self.relativeTime(item.createdAt))
                .font(.caption)
                .foregroundStyle(palette.textSecondary)
                .lineLimit(typeSize.isAccessibilitySize ? nil : 1)
        }
    }

    @ViewBuilder
    private func cardText(_ item: FeedItem, palette: ThemePalette) -> some View {
        let isDark = env.theme.mode == .dusk
        let summaryText: String? = {
            if item.type == "blog" {
                guard let summary = item.summary, !summary.isEmpty, summary != item.title else { return nil }
                return summary
            }
            let text = feedSummary(item, sliceLen: 60)
            return text.isEmpty ? nil : text
        }()

        VStack(alignment: .leading, spacing: 4) {
            if item.type == "blog", let title = item.title, !title.isEmpty {
                Text(title)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(isDark ? Color(hex: 0xE8DCC8) : palette.text)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
                    .multilineTextAlignment(.leading)
            }
            if let summaryText {
                Text(summaryText)
                    .font(.subheadline)
                    .foregroundStyle(isDark ? Color(hex: 0xD6C7AC) : palette.textSecondary)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 3)
                    .multilineTextAlignment(.leading)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// 单张封面 / 照片故事:暖居与 Web `.photo-story .feed-cover` 一致,全宽 16:10。
    private func singlePhotoCover(_ cover: String, alt: String) -> some View {
        Color.clear
            .aspectRatio(16.0 / 10.0, contentMode: .fit)
            .overlay(
                RemoteImage(path: cover, thumbnail: true)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            )
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .accessibilityLabel(alt)
    }

    /// 暖居多图照片横滑:每张占 94% 宽、16:10 高,左右 4pt 渐隐。
    private func photoStrip(_ urls: [String], descriptions: [String]?) -> some View {
        Color.clear
            .aspectRatio(16.0 / 10.0, contentMode: .fit)
            .overlay {
                GeometryReader { proxy in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(Array(urls.enumerated()), id: \.offset) { index, url in
                                let description = descriptions?.indices.contains(index) == true
                                    ? (descriptions?[index] ?? "")
                                    : ""
                                RemoteImage(path: url, thumbnail: true)
                                    .frame(width: proxy.size.width * 0.94, height: proxy.size.height)
                                    .clipped()
                                    .accessibilityLabel(description.isEmpty ? "照片" : description)
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.viewAligned)
                    .modifier(MobilePhotoStripMask())
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    // MARK: - 数据与跳转

    private func goFeed(_ item: FeedItem) {
        guard let path = Self.feedPath(item) else { return }
        env.router.pushMobile(MobileNavigation.route(forPath: path))
    }

    @MainActor
    private func refreshDoing(reloadModules: Bool = false) async {
        let scope = env.session.familyScopeKey
        if reloadModules { await env.mobileTabs.loadModules(env: env) }
        guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        await RecentDoingSync.refresh(env)
        guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
        readDoing()
    }

    @MainActor
    private func readDoing() {
        let now = Date()
        doingNow = now
        doingEntries = MobileLastDoingStore.visibleForHome(env: env, now: now)
    }

    private func goDoing(_ entry: MobileDoingEntry) {
        env.router.pushMobile(MobileLastDoingStore.route(for: entry))
    }

    static func feedPath(_ item: FeedItem) -> String? {
        if item.type == "blog", let id = item.rawId { return "/blog/\(id)" }
        if item.type == "recipe", let id = item.rawId { return "/kitchen/recipe/\(id)" }
        switch item.type {
        case "diary": return "/diary"
        case "photo": return "/album"
        case "video": return "/cinema"
        case "wish": return "/wish"
        case "task": return "/task"
        case "recipe": return "/kitchen"
        case "book": return "/library"
        case "blog": return "/blog"
        default: return nil
        }
    }

    /// `utils/feed.js` 的 `feedCover` 局部口径:`coverImage || urls[0]`(不读 `images` 字段)。
    func feedCover(_ item: FeedItem) -> String {
        if let cover = item.coverImage, !cover.isEmpty { return cover }
        if let first = item.urls?.first, !first.isEmpty { return first }
        return ""
    }

    func feedTypeLabel(_ type: String) -> String {
        switch type {
        case "blog": return "博客"
        case "diary": return "日记"
        case "photo": return "照片"
        case "video": return "放映厅"
        case "wish": return "愿望"
        case "task": return "任务"
        case "recipe": return "菜谱"
        case "book": return "书架"
        default: return ""
        }
    }

    func feedSummary(_ item: FeedItem, sliceLen: Int) -> String {
        let title = item.title ?? ""
        switch item.type {
        case "blog":
            return title
        case "diary":
            return String((item.content ?? "").prefix(sliceLen))
        case "photo":
            return "\(item.count ?? 0) 张照片"
        case "video":
            return "上传了影片:\(title)"
        case "wish":
            return item.status == "ACHIEVED" ? "实现了愿望:\(title)" : "许下愿望:\(title)"
        case "task":
            return "发布任务:\(title)"
        case "recipe":
            return "分享菜谱:\(title)"
        case "book":
            return "上架图书:《\(title)》"
        default:
            return ""
        }
    }

    private func loadFamily() async {
        let scope = env.session.familyScopeKey
        do {
            let result: FamilyInfo = try await env.api.get("/family")
            guard scope == env.session.familyScopeKey else { return }
            family = result
        } catch {
            // 与 Web appStore 一样静默:门脸不显示,不影响动态流。
        }
    }

    private func load() async {
        let token = UUID()
        requestToken = token
        loading = true
        let scope = env.session.familyScopeKey
        do {
            let data: [FeedItem] = try await env.api.get(
                "/home/feed",
                query: [URLQueryItem(name: "limit", value: "20")]
            )
            guard requestToken == token, scope == env.session.familyScopeKey else { return }
            items = data
            loadError = false
        } catch {
            guard requestToken == token, scope == env.session.familyScopeKey else { return }
            loadError = true
        }
        if requestToken == token {
            loading = false
        }
    }

    // MARK: - 相对时间(对齐 `formatRelativeTime`)

    private static let inputFormatters: [DateFormatter] = {
        let formats = [
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        ]
        return formats.map { format in
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.dateFormat = format
            return formatter
        }
    }()

    static func parseDate(_ raw: String) -> Date? {
        let iso = ISO8601DateFormatter()
        if let date = iso.date(from: raw) { return date }
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = iso.date(from: raw) { return date }
        let head = String(raw.replacingOccurrences(of: "T", with: " ").prefix(19))
        for formatter in inputFormatters {
            if let date = formatter.date(from: head) { return date }
        }
        return nil
    }

    static func relativeTime(_ raw: String?, now: Date = Date()) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        guard let date = parseDate(raw) else { return "" }
        let diff = now.timeIntervalSince(date)
        if diff < 60 { return "刚才" }
        if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
        if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
        return "\(Int(diff / 86400)) 天前"
    }
}

private struct MobileFeedFilterMask: ViewModifier {
    let isWarm: Bool

    func body(content: Content) -> some View {
        if isWarm {
            content.mask {
                GeometryReader { proxy in
                    let edge = min(8, proxy.size.width / 4)
                    HStack(spacing: 0) {
                        LinearGradient(colors: [.clear, .black], startPoint: .leading, endPoint: .trailing)
                            .frame(width: edge)
                        Rectangle().fill(Color.black)
                        LinearGradient(colors: [.black, .clear], startPoint: .leading, endPoint: .trailing)
                            .frame(width: edge)
                    }
                }
            }
        } else {
            content
        }
    }
}

private struct MobilePhotoStripMask: ViewModifier {
    func body(content: Content) -> some View {
        content.mask {
            GeometryReader { proxy in
                let edge = min(4, proxy.size.width / 4)
                HStack(spacing: 0) {
                    LinearGradient(colors: [.clear, .black], startPoint: .leading, endPoint: .trailing)
                        .frame(width: edge)
                    Rectangle().fill(Color.black)
                    LinearGradient(colors: [.black, .clear], startPoint: .leading, endPoint: .trailing)
                        .frame(width: edge)
                }
            }
        }
    }
}

private struct MobileFeedChipButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .animation(.easeOut(duration: 0.16), value: configuration.isPressed)
    }
}

private struct MobileFeedCardButtonStyle: ButtonStyle {
    let palette: ThemePalette
    let painted: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .shadow(
                color: (!painted && configuration.isPressed) ? Color.black.opacity(0.04) : .clear,
                radius: 10,
                x: 0,
                y: 2
            )
            .animation(.easeOut(duration: 0.18), value: configuration.isPressed)
    }
}
