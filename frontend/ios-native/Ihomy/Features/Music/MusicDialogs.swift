import SwiftUI
import UniformTypeIdentifiers

// MARK: - 通用表单输入

struct MusicFormField: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let placeholder: String
    @Binding var text: String
    var keyboard: UIKeyboardType = .default
    var secure: Bool = false

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.footnote.weight(.medium))
                .foregroundStyle(palette.textSecondary)
            TextField(placeholder, text: $text)
                .keyboardType(keyboard)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundStyle(palette.text)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
        }
    }
}

// MARK: - 添加外链

struct MusicLinkDialog: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onCreated: () -> Void

    @State private var form = MusicLinkForm()
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    MusicFormField(title: "音频链接 *", placeholder: "https://.../song.mp3", text: $form.url, keyboard: .URL)
                    MusicFormField(title: "歌曲名", placeholder: "可选", text: $form.title)
                    MusicFormField(title: "艺术家", placeholder: "可选", text: $form.artist)
                    MusicFormField(title: "专辑名", placeholder: "可选", text: $form.album)
                    Text("支持 mp3 / m4a / flac 等直链,设备映射曲目请在音乐库里直接播放。")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(16)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("添加外链")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await submit() }
                    } label: {
                        if saving {
                            ProgressView().tint(palette.brand)
                        } else {
                            Text("添加")
                        }
                    }
                    .disabled(saving)
                }
            }
        }
        .interactiveDismissDisabled(saving)
    }

    private func submit() async {
        let url = form.url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !url.isEmpty else {
            env.showMobileToast("请填写音频链接", style: .warning)
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let body = MusicAddRequest(
                url: url,
                title: form.title.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
                artist: form.artist.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
                album: form.album.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            )
            try await env.api.postVoid("/music", body: body)
            env.showMobileToast("已添加", style: .success)
            onCreated()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 新建歌单

struct MusicNewPlaylistDialog: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onCreated: () -> Void

    @State private var name = ""
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    MusicFormField(title: "歌单名称", placeholder: "歌单名称", text: $name)
                }
                .padding(16)
                .frame(maxWidth: 460)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("新建歌单")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await submit() }
                    } label: {
                        if saving {
                            ProgressView().tint(palette.brand)
                        } else {
                            Text("创建")
                        }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || saving)
                }
            }
        }
        .interactiveDismissDisabled(saving)
    }

    private func submit() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            try await env.api.postVoid("/music/playlist", body: MusicPlaylistCreateRequest(name: trimmed))
            env.showMobileToast("歌单已创建", style: .success)
            onCreated()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 上传专辑(多选音频文件)

struct MusicAlbumUploadSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onUploaded: () -> Void

    @State private var choosingFiles = false
    @State private var files: [URL] = []
    @State private var albumName = ""
    @State private var uploading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    MusicFormField(title: "专辑名称 *", placeholder: "专辑名称", text: $albumName)
                        .disabled(uploading)
                    Button(files.isEmpty ? "选择音频文件（可多选）" : "重新选择音频文件") { choosingFiles = true }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(uploading)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("已选择 \(files.count) 个音乐文件")
                            .font(.subheadline)
                            .foregroundStyle(palette.text)
                        ForEach(files, id: \.self) { file in
                            HStack(spacing: 8) {
                                Image(systemName: "music.note")
                                    .foregroundStyle(palette.brand)
                                Text(file.lastPathComponent)
                                    .font(.footnote)
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .padding(16)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("上传专辑")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(uploading)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await upload() }
                    } label: {
                        if uploading {
                            ProgressView().tint(palette.brand)
                        } else {
                            Text("上传")
                        }
                    }
                    .disabled(uploading || albumName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || files.isEmpty)
                }
            }
        }
        .interactiveDismissDisabled(uploading)
        // 由已打开的专辑表单承载文件选择器，返回时只更新待上传清单。
        .fileImporter(isPresented: $choosingFiles, allowedContentTypes: [.audio], allowsMultipleSelection: true) { result in
            switch result {
            case .success(let urls):
                guard !urls.isEmpty else { return }
                files = urls
                errorText = nil
            case .failure:
                errorText = "无法读取所选音频文件，请重新选择。"
            }
        }
    }

    private func upload() async {
        let trimmed = albumName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !uploading, !trimmed.isEmpty, !files.isEmpty else { return }
        let generation = env.session.sessionGeneration
        uploading = true
        errorText = nil
        defer { uploading = false }
        do {
            var parts: [MultipartFile] = []
            for url in files {
                guard let file = await MusicSelectedFile.read(url) else {
                    errorText = "无法读取《\(url.lastPathComponent)》，请重新选择音频文件。"
                    return
                }
                guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
                parts.append(MultipartFile(field: "files", filename: file.filename, mimeType: file.mimeType, data: file.data))
            }
            try await env.api.uploadVoid("/music/upload-album", fields: ["album": trimmed], files: parts)
            env.showMobileToast("已上传专辑《\(trimmed)》共 \(files.count) 首", style: .success)
            onUploaded()
            dismiss()
        } catch {
            errorText = errorTextForUpload(error)
        }
    }

    private func errorTextForUpload(_ error: Error) -> String {
        let message = apiMessage(error)
        return message.isEmpty ? "上传失败" : "上传失败:\(message)"
    }
}

// MARK: - 歌单详情

struct MusicPlaylistDetailSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let playlist: MusicPlaylist
    let onChanged: () -> Void
    let onPlay: (MusicTrack, [MusicTrack]) -> Void

    @State private var tracks: [MusicTrack] = []
    @State private var loading = true
    @State private var errorText: String?
    @State private var showAddTracks = false
    @State private var removingId: Int64?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Group {
                if loading && tracks.isEmpty {
                    LoadingBlock()
                } else if let errorText, tracks.isEmpty {
                    VStack(spacing: 12) {
                        ErrorBanner(message: errorText) { Task { await load() } }
                        Spacer()
                    }
                    .padding(16)
                } else if tracks.isEmpty {
                    EmptyStateView(icon: "music.note.list", title: "歌单为空，点击下方添加曲目")
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 8) {
                            if let errorText {
                                ErrorBanner(message: errorText) { Task { await load() } }
                            }
                            ForEach(tracks) { track in
                                trackRow(track, palette: palette)
                            }
                        }
                        .padding(16)
                        .frame(maxWidth: 620)
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(playlist.displayName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showAddTracks = true
                    } label: {
                        Label("添加曲目", systemImage: "plus")
                    }
                }
            }
            .sheet(isPresented: $showAddTracks) {
                MusicAddTracksSheet(playlistId: playlist.id, existingIds: Set(tracks.map(\.id))) {
                    Task {
                        await load()
                        onChanged()
                    }
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
    }

    private func trackRow(_ track: MusicTrack, palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Button {
                onPlay(track, tracks)
                dismiss()
            } label: {
                HStack(spacing: 10) {
                    MusicCoverView(path: track.coverUrl, size: 42, cornerRadius: 8, symbolSize: 16)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.displayTitle)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        HStack(spacing: 6) {
                            if let artist = track.artist, !artist.isEmpty {
                                Text(artist)
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                            }
                            if let album = track.album, !album.isEmpty {
                                Text("· \(album)")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    Spacer(minLength: 4)
                    Text(track.durationText)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(palette.textTertiary)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Button {
                Task { await remove(track) }
            } label: {
                if removingId == track.id {
                    ProgressView().tint(palette.danger)
                        .frame(width: 30, height: 30)
                } else {
                    Image(systemName: "trash")
                        .font(.footnote)
                        .foregroundStyle(palette.danger)
                        .frame(width: 30, height: 30)
                }
            }
            .buttonStyle(.plain)
            .disabled(removingId != nil)
            .accessibilityLabel("从歌单移除 \(track.displayTitle)")
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let data: [MusicTrack] = try await env.api.get("/music/playlist/\(playlist.id)/tracks")
            tracks = data
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func remove(_ track: MusicTrack) async {
        removingId = track.id
        defer { removingId = nil }
        do {
            try await env.api.deleteVoid("/music/playlist/\(playlist.id)/tracks/\(track.id)")
            env.showMobileToast("已移除", style: .success)
            await load()
            onChanged()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 添加曲目到歌单

struct MusicAddTracksSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let playlistId: Int64
    let existingIds: Set<Int64>
    let onAdded: () -> Void

    @State private var subTab = 0
    @State private var loading = true
    @State private var errorText: String?
    @State private var candidates: [MusicTrack] = []
    @State private var albumCandidates: [MusicAlbum] = []
    @State private var selectedTracks: Set<Int64> = []
    @State private var selectedAlbums: Set<String> = []
    @State private var saving = false

    private var addCount: Int {
        if subTab == 0 { return selectedTracks.count }
        return albumCandidates.filter { selectedAlbums.contains($0.album) }.reduce(0) { $0 + $1.count }
    }

    private var targetIds: [Int64] {
        if subTab == 0 {
            return candidates.filter { selectedTracks.contains($0.id) }.map(\.id)
        }
        return candidates.filter { selectedAlbums.contains($0.album ?? "") }.map(\.id)
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 0) {
                Picker("添加方式", selection: $subTab) {
                    Text("按曲目").tag(0)
                    Text("按专辑").tag(1)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                Group {
                    if loading {
                        LoadingBlock()
                    } else if let errorText, candidates.isEmpty {
                        VStack(spacing: 12) {
                            ErrorBanner(message: errorText) { Task { await load() } }
                            Spacer()
                        }
                        .padding(16)
                    } else if subTab == 0 {
                        trackList(palette: palette)
                    } else {
                        albumList(palette: palette)
                    }
                }
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("添加曲目到歌单")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await confirm() }
                    } label: {
                        if saving {
                            ProgressView().tint(palette.brand)
                        } else {
                            Text("添加 (\(addCount))")
                        }
                    }
                    .disabled(addCount == 0 || saving)
                }
            }
        }
        .task { await load() }
        .interactiveDismissDisabled(saving)
    }

    @ViewBuilder
    private func trackList(palette: ThemePalette) -> some View {
        if candidates.isEmpty {
            EmptyStateView(icon: "music.note", title: "曲库为空，上传第一首吧")
        } else {
            ScrollView {
                LazyVStack(spacing: 6) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                    }
                    ForEach(candidates) { track in
                        let checked = selectedTracks.contains(track.id)
                        Button {
                            if checked { selectedTracks.remove(track.id) } else { selectedTracks.insert(track.id) }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: checked ? "checkmark.circle.fill" : "circle")
                                    .font(.system(size: 19))
                                    .foregroundStyle(checked ? palette.brand : palette.textTertiary)
                                MusicCoverView(path: track.coverUrl, size: 40, cornerRadius: 8, symbolSize: 16)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(track.displayTitle)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(palette.text)
                                        .lineLimit(1)
                                    if let artist = track.artist, !artist.isEmpty {
                                        Text(artist)
                                            .font(.caption)
                                            .foregroundStyle(palette.textSecondary)
                                            .lineLimit(1)
                                    }
                                    if let album = track.album, !album.isEmpty {
                                        Text(album)
                                            .font(.caption2)
                                            .foregroundStyle(palette.textTertiary)
                                            .lineLimit(1)
                                    }
                                }
                                Spacer(minLength: 4)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(16)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
            }
        }
    }

    @ViewBuilder
    private func albumList(palette: ThemePalette) -> some View {
        if albumCandidates.isEmpty {
            EmptyStateView(icon: "opticaldisc", title: "暂无专辑")
        } else {
            ScrollView {
                LazyVStack(spacing: 6) {
                    ForEach(albumCandidates) { album in
                        let checked = selectedAlbums.contains(album.album)
                        Button {
                            if checked { selectedAlbums.remove(album.album) } else { selectedAlbums.insert(album.album) }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: checked ? "checkmark.circle.fill" : "circle")
                                    .font(.system(size: 19))
                                    .foregroundStyle(checked ? palette.brand : palette.textTertiary)
                                MusicCoverView(path: album.coverUrl, size: 42, cornerRadius: 8, symbolSize: 16)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(album.album)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(palette.text)
                                        .lineLimit(1)
                                    Text("\(album.count) 首")
                                        .font(.caption)
                                        .foregroundStyle(palette.textSecondary)
                                }
                                Spacer(minLength: 4)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(16)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let all: [MusicTrack] = try await env.api.get("/music/list")
            let available = all.filter { !existingIds.contains($0.id) }
            candidates = available
            var albums: [MusicAlbum] = []
            var indexByAlbum: [String: Int] = [:]
            for track in available {
                guard let name = track.album, !name.isEmpty else { continue }
                if let index = indexByAlbum[name] {
                    let existing = albums[index]
                    albums[index] = MusicAlbum(album: name, tracks: existing.tracks + [track], coverUrl: existing.coverUrl ?? track.coverUrl)
                } else {
                    indexByAlbum[name] = albums.count
                    albums.append(MusicAlbum(album: name, tracks: [track], coverUrl: track.coverUrl))
                }
            }
            albumCandidates = albums
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func confirm() async {
        let ids = targetIds
        guard !ids.isEmpty else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            try await env.api.postVoid("/music/playlist/\(playlistId)/tracks", body: MusicPlaylistTracksRequest(musicIds: ids))
            env.showMobileToast("已添加 \(ids.count) 首曲目", style: .success)
            onAdded()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

private extension String {
    var nilIfEmpty: String? {
        let trimmed = trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}
