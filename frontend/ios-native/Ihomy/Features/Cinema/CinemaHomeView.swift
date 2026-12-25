import SwiftUI

private enum CinemaHomeTab: String, CaseIterable, Identifiable {
    case media
    case library
    case wish

    var id: String { rawValue }
    var title: String {
        switch self {
        case .media: return "媒体库"
        case .library: return "视频库"
        case .wish: return "想看列表"
        }
    }
    var icon: String {
        switch self {
        case .media: return "play.tv"
        case .library: return "film.stack"
        case .wish: return "star"
        }
    }
}

private struct CinemaEditorContext: Identifiable {
    let id = UUID()
    let video: CinemaVideo?
}

/// 放映厅首页：媒体库（家庭媒体服务器海报墙 + 继续观看）、视频库（搜索/筛选/上传/编辑/同步/多选）、想看列表。
struct CinemaHomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: CinemaHomeTab = .media
    @State private var didInit = false

    // 媒体库
    @State private var mediaStatus: CinemaMediaStatus?
    @State private var mediaWorks: [CinemaMediaWork] = []
    @State private var mediaResume: [CinemaMediaWork] = []
    @State private var mediaLoading = false
    @State private var mediaLoaded = false
    @State private var mediaError = false
    @State private var mediaKeyword = ""
    @State private var mediaTypeFilter = ""
    @State private var mediaGenreFilter = ""
    @State private var mediaCountryFilter = ""
    @State private var mediaYearFilter = ""
    @State private var mediaPlayerItem: CinemaPlaybackItem?

    // 视频库
    @State private var videos: [CinemaVideo] = []
    @State private var loadingVideos = false
    @State private var videoLoadError = false
    @State private var searchKeyword = ""
    @State private var sourceFilter = ""
    @State private var typeFilter = ""
    @State private var genreFilter = ""
    @State private var showVideoImporter = false
    @State private var editorContext: CinemaEditorContext?
    @State private var playingVideo: CinemaVideo?
    @State private var shareTarget: CinemaVideo?
    @AppStorage("ihomy.cinema.viewMode") private var viewMode = "grid"

    // 多选
    @State private var selectMode = false
    @State private var selectedIds: Set<Int64> = []
    @State private var batchDeleting = false
    @State private var pendingDeleteVideo: CinemaVideo?
    @State private var showBatchConfirm = false
    @State private var batchConfirmMessage = ""

    // 同步 / 刷新映射
    @State private var showSync = false
    @State private var refreshingMap = false
    @State private var refreshMapTask: Task<Void, Never>?

    // 想看
    @State private var wishes: [CinemaWishItem] = []
    @State private var wishLoading = false
    @State private var showWishDialog = false
    @State private var pendingDeleteWish: CinemaWishItem?

    @State private var didAppearLoad = false

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isLoggedIn: Bool { env.session.isLoggedIn }
    private var isOwner: Bool { env.session.isOwner }

    private let defaultGenres: [String] = [
        "剧情", "喜剧", "动作", "爱情", "科幻", "动画", "悬疑", "惊悚", "恐怖", "纪录片",
        "音乐", "犯罪", "冒险", "奇幻", "家庭", "历史", "战争", "武侠", "灾难", "运动",
        "歌舞", "西部", "儿童", "短片", "经典", "文艺", "枪战", "写实", "实验", "戏曲"
    ]

    // MARK: - 主体

    var body: some View {
        let palette = self.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                tabBar
                switch tab {
                case .media:
                    mediaSection
                case .library:
                    librarySection
                case .wish:
                    wishSection
                }
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: isMobile ? .infinity : 1180)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("放映厅")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await initialLoad()
        }
        .refreshable {
            await refreshCurrent()
        }
        .onChange(of: tab) { _, newValue in
            switch newValue {
            case .media:
                if isLoggedIn && !mediaLoaded && !mediaLoading {
                    Task { await loadMedia() }
                }
            case .wish:
                if !didAppearLoad { return }
                Task { await loadWishes() }
            case .library:
                break
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .cinemaSyncFinished)) { _ in
            Task { await loadVideos() }
        }
        .sheet(item: $mediaPlayerItem) { item in
            CinemaMediaPlayerView(item: item, workId: item.workId) { _ in
                Task { await loadMedia() }
            }
        }
        .sheet(item: $playingVideo) { video in
            CinemaVideoPlayerSheet(video: video)
        }
        .sheet(item: $editorContext) { context in
            CinemaEditorSheet(editing: context.video) {
                Task { await loadVideos() }
            }
        }
        .sheet(isPresented: $showSync) {
            CinemaSyncSheet(target: .video) {
                Task { await loadVideos() }
            }
        }
        .sheet(isPresented: $showWishDialog) {
            CinemaWishSheet {
                Task { await loadWishes() }
            }
        }
        .sheet(item: $shareTarget) { video in
            CinemaShareSheet(video: video) {
                Task { await loadVideos() }
            }
        }
        .confirmationDialog(
            "提示",
            isPresented: Binding(
                get: { pendingDeleteVideo != nil },
                set: { if !$0 { pendingDeleteVideo = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingDeleteVideo
        ) { video in
            Button("删除", role: .destructive) {
                let target = video
                pendingDeleteVideo = nil
                Task { await deleteVideo(target) }
            }
            Button("取消", role: .cancel) { pendingDeleteVideo = nil }
        } message: { video in
            Text("确认删除「\(video.displayTitle)」？")
        }
        .confirmationDialog(
            "提示",
            isPresented: $showBatchConfirm,
            titleVisibility: .visible
        ) {
            Button("删除所选", role: .destructive) {
                Task { await batchDeleteVideos() }
            }
            Button("取消", role: .cancel) {}
        } message: {
            Text(batchConfirmMessage)
        }
        .confirmationDialog(
            "提示",
            isPresented: Binding(
                get: { pendingDeleteWish != nil },
                set: { if !$0 { pendingDeleteWish = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingDeleteWish
        ) { wish in
            Button("删除", role: .destructive) {
                let target = wish
                pendingDeleteWish = nil
                Task { await deleteWish(target) }
            }
            Button("取消", role: .cancel) { pendingDeleteWish = nil }
        } message: { wish in
            Text("确认删除想看「\(wish.displayTitle)」？")
        }
        .onDisappear {
            refreshMapTask?.cancel()
        }
    }

    // MARK: - 页签栏

    private var tabBar: some View {
        let palette = self.palette
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(CinemaHomeTab.allCases) { item in
                    let on = tab == item
                    Button {
                        tab = item
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: item.icon)
                                .font(.system(size: 12, weight: .medium))
                            Text(item.title)
                                .font(.system(size: 13, weight: on ? .semibold : .regular))
                        }
                        .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(
                            (on ? palette.brand : palette.card),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? [.isSelected] : [])
                }
            }
        }
    }

    // MARK: - 数据加载

    @MainActor
    private func initialLoad() async {
        guard !didAppearLoad else { return }
        didAppearLoad = true
        if !isLoggedIn {
            tab = .library
        } else {
            tab = .media
        }
        async let videoLoad: Void = loadVideos()
        async let wishLoad: Void = loadWishes()
        if tab == .media {
            async let mediaLoad: Void = loadMedia()
            _ = await (mediaLoad, videoLoad, wishLoad)
        } else {
            _ = await (videoLoad, wishLoad)
            if tab == .media { await loadMedia() }
        }
    }

    @MainActor
    private func refreshCurrent() async {
        switch tab {
        case .media: await loadMedia()
        case .library: await loadVideos()
        case .wish: await loadWishes()
        }
    }

    @MainActor
    private func loadVideos() async {
        if loadingVideos { return }
        loadingVideos = true
        videoLoadError = false
        defer { loadingVideos = false }
        do {
            let list: [CinemaVideo] = try await env.api.get("/video/list")
            videos = list
        } catch {
            videoLoadError = true
            videos = []
        }
    }

    @MainActor
    private func loadWishes() async {
        wishLoading = true
        defer { wishLoading = false }
        do {
            let list: [CinemaWishItem] = try await env.api.get("/video/wish/list")
            wishes = list
        } catch {
            wishes = []
        }
    }

    @MainActor
    private func loadMedia() async {
        guard isLoggedIn else { return }
        mediaLoading = true
        mediaError = false
        defer {
            mediaLoading = false
            mediaLoaded = true
        }
        do {
            let status: CinemaMediaStatus = try await env.api.get("/media/status")
            mediaStatus = status
            if status.connected == true {
                async let worksTask: [CinemaMediaWork] = env.api.get("/media/works")
                async let resumeTask: [CinemaMediaWork] = env.api.get("/media/resume")
                let (works, resume) = try await (worksTask, resumeTask)
                mediaWorks = works
                mediaResume = resume
            } else {
                mediaWorks = []
                mediaResume = []
            }
        } catch {
            mediaError = true
            mediaWorks = []
            mediaResume = []
        }
    }

    // MARK: - 媒体库

    private var mediaFiltered: [CinemaMediaWork] {
        mediaWorks.filter { work in
            if !mediaKeyword.isEmpty {
                let keyword = mediaKeyword.lowercased()
                let hay = "\(work.name ?? "") \(work.originalTitle ?? "")".lowercased()
                if !hay.contains(keyword) { return false }
            }
            if !mediaTypeFilter.isEmpty, work.type != mediaTypeFilter { return false }
            if !mediaGenreFilter.isEmpty, !(work.genres ?? []).contains(mediaGenreFilter) { return false }
            if !mediaCountryFilter.isEmpty, !(work.countries ?? []).contains(mediaCountryFilter) { return false }
            if !mediaYearFilter.isEmpty, String(work.year ?? 0) != mediaYearFilter { return false }
            return true
        }
    }

    private var mediaGenreOptions: [String] {
        var set = Set<String>()
        for work in mediaWorks {
            for genre in work.genres ?? [] where !genre.isEmpty { set.insert(genre) }
        }
        return set.sorted()
    }

    private var mediaCountryOptions: [String] {
        var set = Set<String>()
        for work in mediaWorks {
            for country in work.countries ?? [] where !country.isEmpty { set.insert(country) }
        }
        return set.sorted()
    }

    private var mediaYearOptions: [Int] {
        var set = Set<Int>()
        for work in mediaWorks {
            if let year = work.year, year > 0 { set.insert(year) }
        }
        return set.sorted(by: >)
    }

    @ViewBuilder
    private var mediaSection: some View {
        let palette = self.palette
        if !isLoggedIn {
            EmptyStateView(icon: "person.crop.circle", title: "登录后可以浏览家里的放映厅")
        } else {
            mediaToolbar
            if mediaLoading && !mediaLoaded {
                LoadingBlock()
            } else if let status = mediaStatus, status.configured != true {
                engineEmpty(
                    title: isOwner ? "还没有连接家里的放映厅" : "家长还没有配置放映厅",
                    showSettings: isOwner
                )
            } else if let status = mediaStatus, status.connected != true {
                engineEmpty(
                    title: status.enabled == false ? "放映厅已由家长停用" : "暂时连不上家里的放映厅",
                    showSettings: isOwner
                )
            } else if mediaError && mediaWorks.isEmpty && mediaResume.isEmpty {
                EmptyStateView(icon: "wifi.exclamationmark", title: "暂时连不上家里的放映厅")
                Button("刷新") {
                    Task { await loadMedia() }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                .frame(maxWidth: .infinity)
            } else if let status = mediaStatus, status.connected == true || !mediaWorks.isEmpty || !mediaResume.isEmpty {
                if !mediaResume.isEmpty {
                    resumeBlock
                }
                if mediaFiltered.isEmpty {
                    EmptyStateView(
                        icon: "play.rectangle",
                        title: mediaError ? "暂时连不上家里的放映厅" : "家里的媒体库里还没有作品"
                    )
                    if mediaError {
                        Button("刷新") {
                            Task { await loadMedia() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette))
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    mediaGrid
                }
            } else if mediaLoading {
                LoadingBlock()
            } else {
                EmptyStateView(icon: "play.rectangle", title: "家里的媒体库里还没有作品")
            }
        }
    }

    private func engineEmpty(title: String, showSettings: Bool) -> some View {
        let palette = self.palette
        return VStack(spacing: 10) {
            EmptyStateView(icon: "tv.slash", title: title)
            if showSettings {
                NavigationLink(value: NativeRoute.settings) {
                    Text("去配置")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 9)
                        .background(palette.brand, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.bottom, 20)
    }

    private var mediaToolbar: some View {
        let palette = self.palette
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                CinemaSearchField(placeholder: "搜索片名", text: $mediaKeyword)
                    .frame(maxWidth: isMobile ? .infinity : 220)
                if !isMobile {
                    mediaFilterMenus
                    Spacer(minLength: 8)
                    if isLoggedIn, mediaStatus?.connected == true {
                        Button("刷新") {
                            Task { await loadMedia() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
            }
            if isMobile {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        mediaFilterMenus
                        if isLoggedIn, mediaStatus?.connected == true {
                            Button("刷新") {
                                Task { await loadMedia() }
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var mediaFilterMenus: some View {
        filterMenu(title: "全部类型", current: mediaTypeFilter, options: [("", "全部类型"), ("Movie", "电影"), ("Series", "剧集")], selection: $mediaTypeFilter)
        filterMenu(
            title: "题材",
            current: mediaGenreFilter,
            options: [("", "全部题材")] + mediaGenreOptions.map { ($0, $0) },
            selection: $mediaGenreFilter
        )
        filterMenu(
            title: "地区",
            current: mediaCountryFilter,
            options: [("", "全部地区")] + mediaCountryOptions.map { ($0, $0) },
            selection: $mediaCountryFilter
        )
        filterMenu(
            title: "年代",
            current: mediaYearFilter,
            options: [("", "全部年代")] + mediaYearOptions.map { (String($0), String($0)) },
            selection: $mediaYearFilter
        )
    }

    private var resumeBlock: some View {
        let palette = self.palette
        return VStack(alignment: .leading, spacing: 8) {
            Text("继续观看")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 10) {
                    ForEach(mediaResume) { item in
                        CinemaResumeCard(item: item) {
                            mediaPlayerItem = CinemaPlaybackItem(work: item)
                        }
                    }
                }
            }
        }
    }

    private var mediaGrid: some View {
        let columns = [GridItem(.adaptive(minimum: isMobile ? 140 : 170), spacing: 12)]
        return LazyVGrid(columns: columns, alignment: .leading, spacing: 14) {
            ForEach(mediaFiltered) { work in
                NavigationLink(value: NativeRoute.cinemaDetail(work.id)) {
                    CinemaMediaCard(work: work)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - 视频库

    private var sourceOptions: [(String, String)] {
        var map: [String: String] = [:]
        for video in videos {
            if let deviceId = video.sourceDeviceId, let name = video.sourceDeviceName, !name.isEmpty {
                map[String(deviceId)] = name
            }
        }
        return map.keys.sorted().map { key in (key, map[key] ?? key) }
    }

    private var videoGenreOptions: [String] {
        var set = Set(defaultGenres)
        for video in videos {
            for genre in video.genreList where !genre.isEmpty { set.insert(genre) }
        }
        return Array(set).sorted()
    }

    private var filteredVideos: [CinemaVideo] {
        videos.filter { video in
            if !searchKeyword.isEmpty {
                let keyword = searchKeyword.lowercased()
                let hay = "\(video.title ?? "") \(video.originalTitle ?? "")".lowercased()
                if !hay.contains(keyword) { return false }
            }
            if sourceFilter == "LOCAL" && video.sourceDeviceId != nil { return false }
            if !sourceFilter.isEmpty && sourceFilter != "LOCAL" && String(video.sourceDeviceId ?? 0) != sourceFilter {
                return false
            }
            if !typeFilter.isEmpty && (video.mediaType ?? "movie") != typeFilter { return false }
            if !genreFilter.isEmpty && !video.genreList.contains(genreFilter) { return false }
            return true
        }
    }

    private var hasMapped: Bool {
        videos.contains { $0.sourceDeviceId != nil }
    }

    private var showVideoActions: Bool {
        isLoggedIn
    }

    @ViewBuilder
    private var librarySection: some View {
        let palette = self.palette
        libraryToolbar
        if loadingVideos && videos.isEmpty {
            LoadingBlock()
        } else if !filteredVideos.isEmpty {
            if viewMode == "list" {
                VStack(spacing: 8) {
                    ForEach(filteredVideos) { video in
                        CinemaVideoRow(
                            video: video,
                            selectMode: selectMode,
                            selected: selectedIds.contains(video.id),
                            onTap: { handleVideoTap(video) },
                            onLongPress: { handleVideoLongPress(video) }
                        )
                    }
                }
            } else {
                let columns = [GridItem(.adaptive(minimum: isMobile ? 160 : 210), spacing: 12)]
                LazyVGrid(columns: columns, alignment: .leading, spacing: 14) {
                    ForEach(filteredVideos) { video in
                        CinemaVideoCard(
                            video: video,
                            selectMode: selectMode,
                            selected: selectedIds.contains(video.id),
                            showActions: showVideoActions && !video.isReadOnly && !selectMode,
                            onTap: { handleVideoTap(video) },
                            onLongPress: { handleVideoLongPress(video) },
                            onShare: { shareTarget = video },
                            onEdit: { editorContext = CinemaEditorContext(video: video) },
                            onDelete: { pendingDeleteVideo = video }
                        )
                    }
                }
            }
        } else if videoLoadError {
            VStack(spacing: 10) {
                EmptyStateView(icon: "wifi.exclamationmark", title: "加载失败")
                Button("重试") {
                    Task { await loadVideos() }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
            }
        } else {
            EmptyStateView(
                icon: "film",
                title: !isLoggedIn ? "登录后可以浏览家里的放映厅" : "库存还没有影片，上传第一部吧"
            )
        }
    }

    @ViewBuilder
    private var libraryToolbar: some View {
        let palette = self.palette
        if selectMode {
            HStack(spacing: 8) {
                Text("已选 \(selectedIds.count) 个视频")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                Button("全选") {
                    selectedIds = Set(filteredVideos.map { $0.id })
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("取消选择") {
                    exitSelectMode()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button(batchDeleting ? "删除中…" : "删除所选") {
                    prepareBatchDelete()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .foregroundStyle(palette.danger)
                .disabled(selectedIds.isEmpty || batchDeleting)
                .opacity(selectedIds.isEmpty || batchDeleting ? 0.5 : 1)
            }
            .padding(10)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
        } else {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    CinemaSearchField(placeholder: "搜索片名", text: $searchKeyword)
                        .frame(maxWidth: isMobile ? .infinity : 220)
                    if !isMobile {
                        videoFilterMenus
                        Spacer(minLength: 6)
                        viewToggle(palette)
                    }
                }
                if isMobile {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            videoFilterMenus
                            viewToggle(palette)
                        }
                    }
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        if isLoggedIn && !filteredVideos.isEmpty {
                            Button(selectMode ? "取消选择" : "选择") {
                                if selectMode { exitSelectMode() } else { selectMode = true }
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                        if isLoggedIn {
                            Button("想看") {
                                showWishDialog = true
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                        if isOwner && hasMapped {
                            Button(refreshingMap ? "刷新中…" : "刷新映射") {
                                Task { await refreshMap() }
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            .disabled(refreshingMap)
                        }
                        if isOwner {
                            Button("从设备同步") {
                                showSync = true
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                        if isLoggedIn {
                            Button("上传视频") {
                                editorContext = CinemaEditorContext(video: nil)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                    }
                }
            }
        }
    }

    private func viewToggle(_ palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            ForEach([("grid", "square.grid.2x2"), ("list", "list.bullet")], id: \.0) { item in
                let on = viewMode == item.0
                Button {
                    viewMode = item.0
                } label: {
                    Image(systemName: item.1)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                        .frame(width: 30, height: 28)
                        .background(
                            (on ? palette.brand : Color.clear),
                            in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityLabel(item.0 == "grid" ? "网格视图" : "列表视图")
            }
        }
        .padding(2)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private var videoFilterMenus: some View {
        filterMenu(
            title: "全部来源",
            current: sourceFilter,
            options: [("", "全部来源"), ("LOCAL", "本地上传")] + sourceOptions,
            selection: $sourceFilter
        )
        filterMenu(
            title: "全部类型",
            current: typeFilter,
            options: [("", "全部类型"), ("movie", "电影"), ("series", "剧集"), ("other", "视频")],
            selection: $typeFilter
        )
        filterMenu(
            title: "题材",
            current: genreFilter,
            options: [("", "全部题材")] + videoGenreOptions.map { ($0, $0) },
            selection: $genreFilter
        )
    }

    @ViewBuilder
    private func filterMenu(title: String, current: String, options: [(String, String)], selection: Binding<String>) -> some View {
        let palette = self.palette
        let active = !current.isEmpty
        let currentLabel = options.first(where: { $0.0 == current })?.1 ?? title
        Menu {
            ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                Button {
                    selection.wrappedValue = option.0
                } label: {
                    if current == option.0 {
                        Label(option.1, systemImage: "checkmark")
                    } else {
                        Text(option.1)
                    }
                }
            }
        } label: {
            HStack(spacing: 4) {
                Text(active ? currentLabel : title)
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .semibold))
            }
            .font(.system(size: 12, weight: active ? .semibold : .regular))
            .foregroundStyle(active ? palette.brand : palette.textSecondary)
            .padding(.horizontal, 9)
            .padding(.vertical, 7)
            .background(
                (active ? palette.brand.opacity(0.10) : palette.card),
                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(active ? palette.brand.opacity(0.5) : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    // MARK: - 想看

    @ViewBuilder
    private var wishSection: some View {
        let palette = self.palette
        HStack(spacing: 8) {
            Text("想看列表")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            if isLoggedIn {
                Button("提交想看") {
                    showWishDialog = true
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
        if wishLoading && wishes.isEmpty {
            LoadingBlock()
        } else if !wishes.isEmpty {
            VStack(spacing: 8) {
                ForEach(wishes) { wish in
                    CinemaWishRow(
                        wish: wish,
                        canAct: isLoggedIn,
                        onDone: { Task { await markWishDone(wish) } },
                        onDelete: { pendingDeleteWish = wish }
                    )
                }
            }
        } else {
            EmptyStateView(
                icon: "star",
                title: !isLoggedIn ? "登录后可以浏览家里的放映厅" : "还没有想看请求，点右上角「想看」提交"
            )
        }
    }

    // MARK: - 视频操作

    private func handleVideoTap(_ video: CinemaVideo) {
        if selectMode {
            toggleSelected(video.id)
        } else {
            playingVideo = video
        }
    }

    private func handleVideoLongPress(_ video: CinemaVideo) {
        if !selectMode {
            selectMode = true
        }
        toggleSelected(video.id)
    }

    private func toggleSelected(_ id: Int64) {
        if selectedIds.contains(id) {
            selectedIds.remove(id)
        } else {
            selectedIds.insert(id)
        }
    }

    private func exitSelectMode() {
        selectMode = false
        selectedIds = []
    }

    private func prepareBatchDelete() {
        let targets = filteredVideos.filter { selectedIds.contains($0.id) }
        guard !targets.isEmpty else { return }
        if targets.contains(where: { $0.sourceDeviceId != nil }) {
            batchConfirmMessage = "所选包含设备映射视频，删除仅移除记录，设备上的文件不受影响。确认删除 \(targets.count) 个？"
        } else {
            batchConfirmMessage = "确认删除所选 \(targets.count) 个视频？将连同视频文件一起删除"
        }
        showBatchConfirm = true
    }

    @MainActor
    private func deleteVideo(_ video: CinemaVideo) async {
        do {
            try await env.api.deleteVoid("/video/\(video.id)")
            env.showMobileToast("已删除", style: .success)
            if selectedIds.contains(video.id) { selectedIds.remove(video.id) }
            await loadVideos()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func batchDeleteVideos() async {
        let ids = selectedIds
        guard !ids.isEmpty else { return }
        batchDeleting = true
        defer { batchDeleting = false }
        do {
            for id in ids {
                try await env.api.deleteVoid("/video/\(id)")
            }
            env.showMobileToast("已删除", style: .success)
            exitSelectMode()
            await loadVideos()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
            await loadVideos()
        }
    }

    @MainActor
    private func refreshMap() async {
        refreshingMap = true
        defer { refreshingMap = false }
        do {
            let response: CinemaStorageMapResponse = try await env.api.post("/video/refresh", body: EmptyBody())
            env.showMobileToast("刷新任务已开始，完成后自动刷新列表", style: .success)
            guard let taskId = response.taskId, !taskId.isEmpty else {
                await loadVideos()
                return
            }
            refreshMapTask?.cancel()
            refreshMapTask = Task { @MainActor in
                while !Task.isCancelled {
                    do {
                        let progress: CinemaStorageProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                        if progress.status == "DONE" {
                            await loadVideos()
                            return
                        }
                        if progress.status == "FAILED" {
                            env.showMobileToast(progress.message ?? "刷新失败", style: .error)
                            return
                        }
                    } catch {
                        return
                    }
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                }
            }
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func markWishDone(_ wish: CinemaWishItem) async {
        do {
            try await env.api.putVoid("/video/wish/\(wish.id)/done", body: EmptyBody())
            env.showMobileToast("已标记入库", style: .success)
            await loadWishes()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func deleteWish(_ wish: CinemaWishItem) async {
        do {
            try await env.api.deleteVoid("/video/wish/\(wish.id)")
            env.showMobileToast("已删除", style: .success)
            await loadWishes()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 提交想看弹窗

private struct CinemaWishSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    var onSaved: () -> Void = {}

    @State private var title = ""
    @State private var genres: [String] = []
    @State private var genreInput = ""
    @State private var reason = ""
    @State private var saving = false
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }

    private let genreOptions: [String] = [
        "剧情", "喜剧", "动作", "爱情", "科幻", "动画", "悬疑", "惊悚", "恐怖", "纪录片",
        "音乐", "犯罪", "冒险", "奇幻", "家庭", "历史", "战争", "武侠", "灾难", "运动",
        "歌舞", "西部", "儿童", "短片", "经典", "文艺", "枪战", "写实", "实验", "戏曲"
    ]

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text("提交想看")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 20)
            .padding(.top, 16)
            .padding(.bottom, 12)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("片名")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        TextField("想看的电影/剧集名称", text: $title)
                            .cinemaInputStyle(palette)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("题材")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        if !genres.isEmpty {
                            CinemaAudienceFlowLayout(spacing: 6) {
                                ForEach(genres, id: \.self) { genre in
                                    Button {
                                        genres.removeAll { $0 == genre }
                                    } label: {
                                        HStack(spacing: 4) {
                                            Text("#\(genre)")
                                            Image(systemName: "xmark").font(.system(size: 8, weight: .bold))
                                        }
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.brand)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 4)
                                        .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                        CinemaAudienceFlowLayout(spacing: 6) {
                            ForEach(genreOptions, id: \.self) { option in
                                let on = genres.contains(option)
                                Button {
                                    if on {
                                        genres.removeAll { $0 == option }
                                    } else {
                                        genres.append(option)
                                    }
                                } label: {
                                    Text(option)
                                        .font(.system(size: 12))
                                        .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                                        .padding(.horizontal, 9)
                                        .padding(.vertical, 5)
                                        .background(
                                            (on ? palette.brand : palette.backgroundSecondary.opacity(0.6)),
                                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        )
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        HStack(spacing: 8) {
                            TextField("选择或输入题材", text: $genreInput)
                                .cinemaInputStyle(palette)
                            Button("添加") {
                                let value = genreInput.trimmingCharacters(in: .whitespacesAndNewlines)
                                guard !value.isEmpty else { return }
                                if !genres.contains(value) { genres.append(value) }
                                genreInput = ""
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("备注")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        TextEditor(text: $reason)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 76)
                            .padding(8)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        Text("为什么想看？在哪里看到过？")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "提交中…" : "提交") {
                    Task { await submit() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(saving)
                .opacity(saving ? 0.6 : 1)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
        .background(palette.card.ignoresSafeArea())
    }

    @MainActor
    private func submit() async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            errorText = "请输入想看的片名"
            env.showMobileToast("请输入想看的片名", style: .warning)
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let body = CinemaWishCreateRequest(
                title: trimmed,
                genres: genres.isEmpty ? nil : genres.joined(separator: ","),
                reason: reason.trimmingCharacters(in: .whitespacesAndNewlines).nilIfBlank
            )
            let _: EmptyData = try await env.api.post("/video/wish", body: body)
            env.showMobileToast("想看请求已提交", style: .success)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
