import SwiftUI
import UniformTypeIdentifiers

private enum MusicConfirm: Identifiable {
    case deleteTrack(MusicTrack)
    case deletePlaylist(MusicPlaylist)
    case batchTracks(ids: [Int64], mixed: Bool)
    case batchAlbums(names: [String])

    var id: String {
        switch self {
        case .deleteTrack(let track): return "track-\(track.id)"
        case .deletePlaylist(let playlist): return "playlist-\(playlist.id)"
        case .batchTracks(let ids, _): return "batch-tracks-\(ids.count)"
        case .batchAlbums(let names): return "batch-albums-\(names.count)"
        }
    }
}

/// 音乐页:曲库 / 专辑 / 歌单,搜索、来源筛选、上传、设备同步、多选与原生播放器。
struct MusicHomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: MusicTab = .all
    @State private var tracks: [MusicTrack] = []
    @State private var playlists: [MusicPlaylist] = []
    @State private var loading = true
    @State private var playlistLoading = true
    @State private var loadError: String?
    @State private var playlistError: String?

    @State private var searchKeyword = ""
    @State private var sourceFilter = ""
    @State private var viewMode: MusicViewMode = .grid
    @State private var selectMode = false
    @State private var selectedTrackIds: Set<Int64> = []
    @State private var selectedAlbums: Set<String> = []

    @State private var player = MusicPlayerStore()
    @State private var showPlayer = false
    @State private var showLinkDialog = false
    @State private var showNewPlaylistDialog = false
    @State private var albumDraft: MusicAlbumUploadDraft?
    @State private var detailPlaylist: MusicPlaylist?
    @State private var playlistChooserTrack: MusicTrack?
    @State private var showPlaylistChooser = false
    @State private var showSync = false
    @State private var loadedGeneration: Int?
    private var refreshingMap: Bool { CinemaSyncBackground.shared.isRefreshing(.music, env: env) }
    @State private var pendingConfirm: MusicConfirm?

    @State private var showSingleImporter = false
    @State private var showAlbumImporter = false
    @State private var importing = false

    private var isGuest: Bool { !env.session.isLoggedIn }
    private var canManage: Bool { env.session.isLoggedIn }

    private var hasQuery: Bool {
        !searchKeyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !sourceFilter.isEmpty
    }

    private var sourceOptions: [MusicSourceOption] {
        var seen: Set<Int64> = []
        var options: [MusicSourceOption] = []
        for track in tracks {
            guard let id = track.sourceDeviceId, !seen.contains(id) else { continue }
            seen.insert(id)
            let name = track.sourceDeviceName?.nilIfBlank ?? "设备 \(id)"
            options.append(MusicSourceOption(value: "device:\(id)", label: name))
        }
        return options
    }

    private var sourceFilterLabel: String {
        if sourceFilter.isEmpty { return "全部来源" }
        switch sourceFilter {
        case "LOCAL": return "本地上传"
        case "EXTERNAL": return "外链"
        default:
            return sourceOptions.first(where: { $0.value == sourceFilter })?.label ?? "来源"
        }
    }

    private var filteredTracks: [MusicTrack] {
        let keyword = searchKeyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return tracks.filter { track in
            if !keyword.isEmpty {
                let hay = "\(track.title ?? "") \(track.artist ?? "") \(track.album ?? "")".lowercased()
                if !hay.contains(keyword) { return false }
            }
            switch sourceFilter {
            case "":
                return true
            case "LOCAL":
                return track.sourceDeviceId == nil && !track.isExternalLink
            case "EXTERNAL":
                return track.sourceDeviceId == nil && track.isExternalLink
            default:
                guard let id = track.sourceDeviceId else { return false }
                return "device:\(id)" == sourceFilter
            }
        }
    }

    private var albums: [MusicAlbum] {
        var result: [MusicAlbum] = []
        var indexByAlbum: [String: Int] = [:]
        for track in filteredTracks {
            guard let name = track.album?.nilIfBlank else { continue }
            if let index = indexByAlbum[name] {
                let existing = result[index]
                result[index] = MusicAlbum(
                    album: name,
                    tracks: existing.tracks + [track],
                    coverUrl: existing.coverUrl ?? track.coverUrl?.nilIfBlank
                )
            } else {
                indexByAlbum[name] = result.count
                result.append(MusicAlbum(album: name, tracks: [track], coverUrl: track.coverUrl?.nilIfBlank))
            }
        }
        return result
    }

    private var hasMapped: Bool { tracks.contains { $0.sourceDeviceId != nil } }

    private var selectedSummary: String {
        switch tab {
        case .all: return "已选 \(selectedTrackIds.count) 首"
        case .album: return "已选 \(selectedAlbums.count) 个专辑"
        case .playlist: return ""
        }
    }

    private var selectedCount: Int {
        switch tab {
        case .all: return selectedTrackIds.count
        case .album: return selectedAlbums.count
        case .playlist: return 0
        }
    }

    private var confirmTitle: String {
        if case .batchTracks? = pendingConfirm { return "批量删除" }
        if case .batchAlbums? = pendingConfirm { return "批量删除" }
        return "提示"
    }

    // MARK: - Body

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                tabBar(palette: palette)
                if isGuest {
                    guestEmpty
                } else {
                    toolbar(palette: palette)
                    if importing {
                        HStack(spacing: 8) {
                            ProgressView().tint(palette.brand)
                            Text("正在上传…")
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    if selectMode {
                        selectionBar(palette: palette)
                    }
                    content(palette: palette)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .padding(.bottom, 28)
            .frame(maxWidth: 1240)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("背景音乐")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if player.currentTrack != nil {
                MusicMiniPlayerBar(player: player) {
                    showPlayer = true
                }
            }
        }
        .task(id: env.session.sessionGeneration) {
            let generation = env.session.sessionGeneration
            if let loadedGeneration, generation != loadedGeneration {
                tracks = []
                playlists = []
                sourceFilter = ""
                searchKeyword = ""
                detailPlaylist = nil
                playlistChooserTrack = nil
                pendingConfirm = nil
                showSync = false
                showPlayer = false
                exitSelectMode()
                player.stop()
            }
            loadedGeneration = generation
            await loadAll()
        }
        .onReceive(NotificationCenter.default.publisher(for: .cinemaSyncFinished)) { notification in
            guard (notification.object as? String) == CinemaSyncTarget.music.rawValue else { return }
            Task { await loadAll() }
        }
        .refreshable {
            await loadAll()
        }
        .onChange(of: player.errorMessage) { _, message in
            if let message, !message.isEmpty {
                env.showMobileToast(message, style: .error)
                player.clearError()
            }
        }
        .onChange(of: tab) { _, _ in
            exitSelectMode()
        }
        .sheet(isPresented: $showPlayer) {
            MusicNowPlayingSheet(player: player)
                .presentationDetents([.large])
        }
        .sheet(isPresented: $showLinkDialog) {
            MusicLinkDialog {
                Task { await reloadAfterTrackChange() }
            }
        }
        .sheet(isPresented: $showNewPlaylistDialog) {
            MusicNewPlaylistDialog {
                Task { await loadPlaylists() }
            }
        }
        .sheet(item: $albumDraft) { draft in
            MusicAlbumUploadSheet(files: draft.files) {
                Task { await loadTracks() }
            }
        }
        .sheet(item: $detailPlaylist) { playlist in
            MusicPlaylistDetailSheet(
                playlist: playlist,
                onChanged: { Task { await loadPlaylists() } },
                onPlay: { track, queue in
                    play(track, queue: queue)
                }
            )
        }
        .sheet(isPresented: $showSync) {
            CinemaSyncSheet(target: .music) {
                Task { await loadTracks() }
            }
        }
        .confirmationDialog(
            confirmTitle,
            isPresented: Binding(
                get: { pendingConfirm != nil },
                set: { if !$0 { pendingConfirm = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingConfirm
        ) { item in
            Button("删除", role: .destructive) {
                Task { await executeConfirm(item) }
            }
            Button("取消", role: .cancel) {
                pendingConfirm = nil
            }
        } message: { item in
            Text(confirmMessage(item))
        }
        .confirmationDialog(
            "加入歌单",
            isPresented: $showPlaylistChooser,
            titleVisibility: .visible,
            presenting: playlistChooserTrack
        ) { track in
            ForEach(playlists) { playlist in
                Button(playlist.displayName) {
                    Task { await addTrack(track, to: playlist) }
                }
            }
            Button("取消", role: .cancel) {}
        } message: { track in
            Text("选择要加入《\(track.displayTitle)》的歌单")
        }
        .fileImporter(
            isPresented: $showSingleImporter,
            allowedContentTypes: [.audio],
            allowsMultipleSelection: true
        ) { result in
            Task { await handleSingleImport(result) }
        }
        .fileImporter(
            isPresented: $showAlbumImporter,
            allowedContentTypes: [.audio],
            allowsMultipleSelection: true
        ) { result in
            Task { await handleAlbumImport(result) }
        }
    }

    private var guestEmpty: some View {
        EmptyStateView(icon: "music.note", title: "登录后即可使用家庭音乐库")
            .padding(.top, 30)
    }

    // MARK: - 顶部页签 / 工具条 / 多选条

    private func tabBar(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(MusicTab.allCases) { item in
                    let active = tab == item
                    Button {
                        tab = item
                    } label: {
                        VStack(spacing: 0) {
                            Text(item.title)
                                .font(.system(size: 15, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? (palette.isWarm ? palette.leafInk : palette.text) : palette.textTertiary)
                                .frame(maxWidth: .infinity)
                                .frame(height: 40)
                            Rectangle()
                                .fill(active ? (palette.isWarm ? palette.leaf : palette.brand.opacity(0.7)) : Color.clear)
                                .frame(height: 2)
                                .padding(.horizontal, 18)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(item.title)
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
            }
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    @ViewBuilder
    private func toolbar(palette: ThemePalette) -> some View {
        if env.layout.isMobileLayout {
            VStack(alignment: .leading, spacing: 10) {
                searchField(palette: palette)
                controlFlow(palette: palette)
            }
        } else {
            HStack(alignment: .center, spacing: 12) {
                searchField(palette: palette)
                    .frame(maxWidth: 320)
                Spacer(minLength: 4)
                controlFlow(palette: palette)
            }
        }
    }

    private func searchField(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 14))
                .foregroundStyle(palette.textTertiary)
            TextField("搜索歌名/艺术家/专辑", text: $searchKeyword)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !searchKeyword.isEmpty {
                Button {
                    searchKeyword = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 15))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空搜索")
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func controlFlow(palette: ThemePalette) -> some View {
        MusicFlowLayout(spacing: 8, lineSpacing: 8) {
            sourceMenu(palette: palette)
            if env.session.isOwner {
                deviceMenu(palette: palette)
            }
            uploadMenu(palette: palette)
            if tab == .playlist {
                Button {
                    if player.isBackgroundMode {
                        player.stopBackgroundIfNeeded()
                    } else {
                        Task { await player.playBackground(api: env.api) }
                    }
                } label: {
                    chipLabel(player.isBackgroundMode ? "停止BGM" : "播放BGM", icon: "play.circle", palette: palette, active: player.isBackgroundMode)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(player.isBackgroundMode ? "停止家庭背景音乐" : "播放家庭背景音乐")
                Button {
                    showNewPlaylistDialog = true
                } label: {
                    chipLabel("新建歌单", icon: "plus", palette: palette, active: true)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("新建歌单")
            } else {
                Button {
                    viewMode = viewMode == .grid ? .list : .grid
                } label: {
                    chipLabel("", icon: viewMode == .grid ? "list.bullet" : "square.grid.2x2", palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(viewMode == .grid ? "切换到列表视图" : "切换到网格视图")
                Button {
                    if selectMode { exitSelectMode() } else { selectMode = true }
                } label: {
                    chipLabel(selectMode ? "取消选择" : "多选", icon: "checkmark.circle", palette: palette, active: selectMode)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(selectMode ? "取消选择" : "多选")
            }
        }
    }

    private func sourceMenu(palette: ThemePalette) -> some View {
        Menu {
            Button("全部来源") { sourceFilter = "" }
            Button("本地上传") { sourceFilter = "LOCAL" }
            Button("外链") { sourceFilter = "EXTERNAL" }
            if !sourceOptions.isEmpty {
                Divider()
                ForEach(sourceOptions) { option in
                    Button(option.label) { sourceFilter = option.value }
                }
            }
        } label: {
            chipLabel(sourceFilterLabel, icon: "line.3.horizontal.decrease.circle", palette: palette, active: !sourceFilter.isEmpty)
        }
        .accessibilityLabel("来源筛选:\(sourceFilterLabel)")
    }

    private func deviceMenu(palette: ThemePalette) -> some View {
        Menu {
            Button {
                Task { await CinemaSyncBackground.shared.refresh(.music, env: env) }
            } label: {
                Label(refreshingMap ? "刷新中…" : "刷新映射", systemImage: "arrow.clockwise")
            }
            .disabled(refreshingMap || !hasMapped)
            Button {
                showSync = true
            } label: {
                Label("从设备同步", systemImage: "externaldrive.connected.to.line.below")
            }
        } label: {
            chipLabel("设备", icon: "externaldrive", palette: palette)
        }
        .accessibilityLabel("设备映射")
    }

    private func uploadMenu(palette: ThemePalette) -> some View {
        Menu {
            Button {
                showSingleImporter = true
            } label: {
                Label("上传单曲", systemImage: "music.note")
            }
            Button {
                showAlbumImporter = true
            } label: {
                Label("上传专辑文件夹", systemImage: "folder")
            }
            Button {
                showLinkDialog = true
            } label: {
                Label("添加外链", systemImage: "link")
            }
        } label: {
            chipLabel("上传", icon: "arrow.up.circle", palette: palette)
        }
        .disabled(importing)
        .accessibilityLabel("上传音乐")
    }

    private func chipLabel(_ text: String, icon: String, palette: ThemePalette, active: Bool = false) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .medium))
            if !text.isEmpty {
                Text(text)
                    .font(.system(size: 12, weight: .medium))
                    .lineLimit(1)
            }
        }
        .foregroundStyle(active ? palette.brand : palette.textSecondary)
        .padding(.horizontal, text.isEmpty ? 8 : 10)
        .padding(.vertical, 7)
        .background(active ? palette.brand.opacity(0.12) : palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .strokeBorder(active ? palette.brand.opacity(0.4) : palette.border, lineWidth: 1)
        )
    }

    private func selectionBar(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Text(selectedSummary)
                .font(.footnote.weight(.medium))
                .foregroundStyle(palette.text)
            Spacer(minLength: 4)
            Button("全选") { selectAll() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            Button {
                requestBatchDelete()
            } label: {
                Text("删除所选")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.danger)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.danger.opacity(0.10), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.danger.opacity(0.25), lineWidth: 1)
                    )
            }
            .buttonStyle(.plain)
            .disabled(selectedCount == 0)
            .opacity(selectedCount == 0 ? 0.5 : 1)
            Button("取消选择") { exitSelectMode() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    // MARK: - 内容区

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        switch tab {
        case .all:
            tracksContent(palette: palette)
        case .album:
            albumsContent(palette: palette)
        case .playlist:
            playlistsContent(palette: palette)
        }
    }

    @ViewBuilder
    private func tracksContent(palette: ThemePalette) -> some View {
        if loading && tracks.isEmpty {
            LoadingBlock()
        } else if let loadError, tracks.isEmpty {
            ErrorBanner(message: loadError) { Task { await loadTracks() } }
                .padding(.top, 12)
        } else if filteredTracks.isEmpty {
            VStack(spacing: 14) {
                EmptyStateView(
                    icon: "music.note",
                    title: hasQuery ? "没有匹配的曲目" : "曲库为空，上传第一首吧"
                )
                if !hasQuery && canManage {
                    Button {
                        showSingleImporter = true
                    } label: {
                        Label("上传单曲", systemImage: "plus")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                }
                if hasQuery {
                    Button("清除搜索和筛选") {
                        searchKeyword = ""
                        sourceFilter = ""
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 12)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if let loadError {
                    ErrorBanner(message: loadError) { Task { await loadTracks() } }
                }
                if viewMode == .grid {
                    LazyVGrid(
                        columns: [GridItem(.adaptive(minimum: 220), spacing: palette.isWarm ? 18 : 16, alignment: .top)],
                        spacing: palette.isWarm ? 18 : 16
                    ) {
                        ForEach(filteredTracks) { track in
                            MusicTrackCard(
                                track: track,
                                selectMode: selectMode,
                                selected: selectedTrackIds.contains(track.id),
                                isCurrent: player.currentTrack?.id == track.id,
                                isPlaying: player.isPlaying,
                                canManage: canManage,
                                onTap: { onTrackTap(track) },
                                onAddToPlaylist: { beginAddToPlaylist(track) },
                                onDelete: { pendingConfirm = .deleteTrack(track) }
                            )
                        }
                    }
                } else {
                    LazyVStack(spacing: 8) {
                        ForEach(filteredTracks) { track in
                            MusicTrackRow(
                                track: track,
                                selectMode: selectMode,
                                selected: selectedTrackIds.contains(track.id),
                                isCurrent: player.currentTrack?.id == track.id,
                                isPlaying: player.isPlaying,
                                canManage: canManage,
                                onTap: { onTrackTap(track) },
                                onAddToPlaylist: { beginAddToPlaylist(track) },
                                onDelete: { pendingConfirm = .deleteTrack(track) }
                            )
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func albumsContent(palette: ThemePalette) -> some View {
        if loading && tracks.isEmpty {
            LoadingBlock()
        } else if let loadError, tracks.isEmpty {
            ErrorBanner(message: loadError) { Task { await loadTracks() } }
                .padding(.top, 12)
        } else if albums.isEmpty {
            VStack(spacing: 12) {
                EmptyStateView(
                    icon: "opticaldisc",
                    title: hasQuery ? "没有匹配的曲目" : "暂无专辑"
                )
                if hasQuery {
                    Button("清除搜索和筛选") {
                        searchKeyword = ""
                        sourceFilter = ""
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 12)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if let loadError {
                    ErrorBanner(message: loadError) { Task { await loadTracks() } }
                }
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: env.layout.isMobileLayout ? 300 : 280), spacing: 16, alignment: .top)],
                    spacing: 16
                ) {
                    ForEach(albums) { album in
                        MusicAlbumCard(
                            album: album,
                            selectMode: selectMode,
                            selected: selectedAlbums.contains(album.album),
                            canManage: canManage,
                            playlists: playlists,
                            onToggleSelect: { toggleAlbumSelection(album.album) },
                            onPlayAlbum: { playAlbum(album) },
                            onPlayTrack: { track in play(track, queue: album.tracks) },
                            onAddAlbumToPlaylist: { playlist in
                                Task { await addAlbum(album, to: playlist) }
                            }
                        )
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func playlistsContent(palette: ThemePalette) -> some View {
        if playlistLoading && playlists.isEmpty {
            LoadingBlock()
        } else if let playlistError, playlists.isEmpty {
            ErrorBanner(message: playlistError) { Task { await loadPlaylists() } }
                .padding(.top, 12)
        } else if playlists.isEmpty {
            VStack(spacing: 14) {
                EmptyStateView(icon: "music.note.list", title: "暂无歌单")
                Button {
                    showNewPlaylistDialog = true
                } label: {
                    Label("新建歌单", systemImage: "plus")
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 12)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if let playlistError {
                    ErrorBanner(message: playlistError) { Task { await loadPlaylists() } }
                }
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: env.layout.isMobileLayout ? 300 : 260), spacing: 16, alignment: .top)],
                    spacing: 16
                ) {
                    ForEach(playlists) { playlist in
                        MusicPlaylistCard(
                            playlist: playlist,
                            canManage: canManage,
                            onView: { detailPlaylist = playlist },
                            onToggleBackground: { Task { await toggleBackground(playlist) } },
                            onDelete: { pendingConfirm = .deletePlaylist(playlist) }
                        )
                    }
                }
            }
        }
    }

    // MARK: - 数据加载

    private func loadAll() async {
        guard env.session.isLoggedIn else {
            tracks = []
            playlists = []
            loadError = nil
            playlistError = nil
            loading = false
            playlistLoading = false
            exitSelectMode()
            if player.currentTrack != nil || player.isBackgroundMode {
                player.stop()
            }
            return
        }
        async let tracksTask: Void = loadTracks()
        async let playlistsTask: Void = loadPlaylists()
        _ = await (tracksTask, playlistsTask)
    }

    private func loadTracks() async {
        let generation = env.session.sessionGeneration
        guard env.session.isLoggedIn else {
            loading = false
            return
        }
        loading = true
        loadError = nil
        defer { loading = false }
        do {
            let data: [MusicTrack] = try await env.api.get("/music/list")
            guard !Task.isCancelled, env.session.isLoggedIn, generation == env.session.sessionGeneration else { return }
            tracks = data
            selectedTrackIds = selectedTrackIds.filter { id in data.contains(where: { $0.id == id }) }
            let albumNames = Set(data.compactMap { $0.album?.nilIfBlank })
            selectedAlbums = selectedAlbums.intersection(albumNames)
        } catch is CancellationError {
            return
        } catch {
            loadError = apiMessage(error)
        }
    }

    private func loadPlaylists() async {
        let generation = env.session.sessionGeneration
        guard env.session.isLoggedIn else {
            playlistLoading = false
            return
        }
        playlistLoading = true
        playlistError = nil
        defer { playlistLoading = false }
        do {
            let data: [MusicPlaylist] = try await env.api.get("/music/playlist/list")
            guard !Task.isCancelled, env.session.isLoggedIn, generation == env.session.sessionGeneration else { return }
            playlists = data
        } catch is CancellationError {
            return
        } catch {
            playlistError = apiMessage(error)
        }
    }

    private func reloadAfterTrackChange() async {
        await loadTracks()
        await loadPlaylists()
    }

    // MARK: - 播放与选择

    private func play(_ track: MusicTrack, queue: [MusicTrack]) {
        Task { await player.play(track: track, queue: queue, api: env.api) }
    }

    private func playAlbum(_ album: MusicAlbum) {
        guard !album.tracks.isEmpty else { return }
        Task { await player.play(tracks: album.tracks, startAt: 0, api: env.api) }
    }

    private func onTrackTap(_ track: MusicTrack) {
        if selectMode {
            toggleTrackSelection(track.id)
        } else {
            play(track, queue: filteredTracks)
        }
    }

    private func toggleTrackSelection(_ id: Int64) {
        if selectedTrackIds.contains(id) {
            selectedTrackIds.remove(id)
        } else {
            selectedTrackIds.insert(id)
        }
    }

    private func toggleAlbumSelection(_ name: String) {
        if selectedAlbums.contains(name) {
            selectedAlbums.remove(name)
        } else {
            selectedAlbums.insert(name)
        }
    }

    private func selectAll() {
        switch tab {
        case .all:
            selectedTrackIds = Set(filteredTracks.map(\.id))
        case .album:
            selectedAlbums = Set(albums.map(\.album))
        case .playlist:
            break
        }
    }

    private func exitSelectMode() {
        selectMode = false
        selectedTrackIds = []
        selectedAlbums = []
    }

    // MARK: - 曲目 / 专辑 / 歌单操作

    private func beginAddToPlaylist(_ track: MusicTrack) {
        guard !playlists.isEmpty else {
            env.showMobileToast("请先创建歌单", style: .warning)
            return
        }
        playlistChooserTrack = track
        showPlaylistChooser = true
    }

    private func addTrack(_ track: MusicTrack, to playlist: MusicPlaylist) async {
        do {
            try await env.api.postVoid(
                "/music/playlist/\(playlist.id)/tracks",
                body: MusicPlaylistTracksRequest(musicIds: [track.id])
            )
            env.showMobileToast("已添加到《\(playlist.displayName)》", style: .success)
            await loadPlaylists()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func addAlbum(_ album: MusicAlbum, to playlist: MusicPlaylist) async {
        let ids = album.tracks.map(\.id)
        guard !ids.isEmpty else { return }
        do {
            try await env.api.postVoid(
                "/music/playlist/\(playlist.id)/tracks",
                body: MusicPlaylistTracksRequest(musicIds: ids)
            )
            env.showMobileToast("已将《\(album.album)》\(ids.count) 首加入歌单", style: .success)
            await loadPlaylists()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func deleteTrack(_ track: MusicTrack) async {
        do {
            try await env.api.deleteVoid("/music/\(track.id)")
            if player.currentTrack?.id == track.id {
                player.stop()
            }
            env.showMobileToast("已删除", style: .success)
            await reloadAfterTrackChange()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func deletePlaylist(_ playlist: MusicPlaylist) async {
        do {
            try await env.api.deleteVoid("/music/playlist/\(playlist.id)")
            env.showMobileToast("已删除", style: .success)
            await loadPlaylists()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func toggleBackground(_ playlist: MusicPlaylist) async {
        do {
            if playlist.isBackground == true {
                try await env.api.deleteVoid("/music/playlist/unset-background")
                env.showMobileToast("已取消BGM", style: .success)
                if player.isBackgroundMode {
                    player.stopBackgroundIfNeeded()
                }
            } else {
                try await env.api.putVoid("/music/playlist/\(playlist.id)/set-background", body: EmptyBody())
                env.showMobileToast("已将《\(playlist.displayName)》设为BGM", style: .success)
            }
            await loadPlaylists()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func requestBatchDelete() {
        switch tab {
        case .all:
            let ids = Array(selectedTrackIds)
            guard !ids.isEmpty else { return }
            let mixed = tracks.contains { selectedTrackIds.contains($0.id) && $0.sourceDeviceId != nil }
            pendingConfirm = .batchTracks(ids: ids, mixed: mixed)
        case .album:
            let names = Array(selectedAlbums)
            guard !names.isEmpty else { return }
            pendingConfirm = .batchAlbums(names: names)
        case .playlist:
            break
        }
    }

    private func confirmMessage(_ item: MusicConfirm) -> String {
        switch item {
        case .deleteTrack(let track):
            return "确定删除《\(track.displayTitle)》？"
        case .deletePlaylist(let playlist):
            return "确定删除歌单《\(playlist.displayName)》？"
        case .batchTracks(let ids, let mixed):
            if mixed {
                return "所选包含设备映射曲目，删除仅移除记录，设备上的文件不受影响。确认删除 \(ids.count) 首？"
            }
            return "确定删除选中的 \(ids.count) 首曲目？"
        case .batchAlbums(let names):
            return "确定删除选中的 \(names.count) 个专辑（含所有曲目）？"
        }
    }

    private func executeConfirm(_ item: MusicConfirm) async {
        pendingConfirm = nil
        switch item {
        case .deleteTrack(let track):
            await deleteTrack(track)
        case .deletePlaylist(let playlist):
            await deletePlaylist(playlist)
        case .batchTracks(let ids, _):
            await batchDeleteTracks(ids)
        case .batchAlbums(let names):
            await batchDeleteAlbums(names)
        }
    }

    private func batchDeleteTracks(_ ids: [Int64]) async {
        do {
            try await sendDeleteBody("/music/batch", body: MusicBatchRequest(ids: ids))
            if let current = player.currentTrack, ids.contains(current.id) {
                player.stop()
            }
            env.showMobileToast("已删除 \(ids.count) 首", style: .success)
            exitSelectMode()
            await reloadAfterTrackChange()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func batchDeleteAlbums(_ names: [String]) async {
        var removed = 0
        var failure: String?
        for name in names {
            let encoded = name.addingPercentEncoding(withAllowedCharacters: Self.pathSegmentAllowed) ?? name
            do {
                try await env.api.deleteVoid("/music/album/\(encoded)")
                removed += 1
            } catch {
                failure = apiMessage(error)
            }
        }
        if removed > 0 {
            env.showMobileToast("已删除 \(removed) 个专辑", style: .success)
            exitSelectMode()
            await reloadAfterTrackChange()
        }
        if let failure {
            env.showMobileToast(failure, style: .error)
        }
    }

    private static let pathSegmentAllowed: CharacterSet = {
        var set = CharacterSet.urlPathAllowed
        set.remove(charactersIn: "/?#%")
        return set
    }()

    // MARK: - 上传 / 文件选择

    private func handleSingleImport(_ result: Result<[URL], Error>) async {
        guard case .success(let urls) = result, let url = urls.first else { return }
        importing = true
        defer { importing = false }
        guard let file = await Self.readSelectedFile(url) else {
            env.showMobileToast("上传失败", style: .error)
            return
        }
        do {
            try await env.api.uploadVoid(
                "/music/upload",
                files: [MultipartFile(field: "file", filename: file.filename, mimeType: file.mimeType, data: file.data)]
            )
            env.showMobileToast("上传成功", style: .success)
            await loadTracks()
        } catch {
            env.showMobileToast("上传失败", style: .error)
        }
    }

    private func handleAlbumImport(_ result: Result<[URL], Error>) async {
        guard case .success(let urls) = result, !urls.isEmpty else { return }
        importing = true
        defer { importing = false }
        var files: [MusicSelectedFile] = []
        for url in urls {
            if let file = await Self.readSelectedFile(url) {
                files.append(file)
            }
        }
        guard !files.isEmpty else {
            env.showMobileToast("文件夹中没有音频文件", style: .warning)
            return
        }
        albumDraft = MusicAlbumUploadDraft(name: "", files: files)
    }

    private static func readSelectedFile(_ url: URL) async -> MusicSelectedFile? {
        await Task.detached(priority: .userInitiated) { () -> MusicSelectedFile? in
            let accessing = url.startAccessingSecurityScopedResource()
            defer {
                if accessing { url.stopAccessingSecurityScopedResource() }
            }
            guard let data = try? Data(contentsOf: url) else { return nil }
            let filename = url.lastPathComponent
            return MusicSelectedFile(filename: filename, mimeType: musicMimeType(filename), data: data)
        }.value
    }

    // MARK: - 带 body 的 DELETE(批量删除)

    private func sendDeleteBody(_ path: String, body: MusicBatchRequest) async throws {
        guard let sentToken = await env.session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            try await performDelete(path, body: body, token: sentToken)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await env.session.refreshAfterUnauthorized(sentToken: sentToken) else { throw error }
            try await performDelete(path, body: body, token: renewed)
        }
    }

    private func performDelete(_ path: String, body: MusicBatchRequest, token: String) async throws {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        let url = AppConfig.apiBaseURL.appendingPathComponent(trimmed)
        var request = URLRequest(url: url)
        request.httpMethod = "DELETE"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONEncoder().encode(body)
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await URLSession.shared.data(for: request)
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }
        if let envelope = try? JSONDecoder().decode(APIEnvelope<EmptyData>.self, from: data), envelope.code != 0 {
            let message = (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败"
            throw APIError.business(code: envelope.code, message: message)
        }
        guard (200..<300).contains(http.statusCode) else {
            throw APIError.http(status: http.statusCode, message: nil)
        }
    }
}

private func musicMimeType(_ filename: String) -> String {
    switch (filename as NSString).pathExtension.lowercased() {
    case "mp3": return "audio/mpeg"
    case "m4a", "aac": return "audio/mp4"
    case "flac": return "audio/flac"
    case "wav": return "audio/wav"
    case "aiff", "aif": return "audio/aiff"
    case "ogg", "oga": return "audio/ogg"
    case "opus": return "audio/opus"
    default: return "application/octet-stream"
    }
}
