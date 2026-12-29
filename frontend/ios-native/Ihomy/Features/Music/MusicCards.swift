import SwiftUI

// MARK: - 自动换行布局(工具条控件 / 标签)

struct MusicFlowLayout: Layout {
    var spacing: CGFloat = 8
    var lineSpacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = max(proposal.width ?? 320, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            maxX = max(maxX, x + size.width)
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxX, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = max(bounds.width, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - 曲目卡片(网格)

struct MusicTrackCard: View {
    @Environment(AppEnvironment.self) private var env
    let track: MusicTrack
    let selectMode: Bool
    let selected: Bool
    let isCurrent: Bool
    let isPlaying: Bool
    let canManage: Bool
    let onTap: () -> Void
    let onAddToPlaylist: () -> Void
    let onDelete: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
        VStack(alignment: .leading, spacing: 0) {
            Button(action: onTap) {
                VStack(alignment: .leading, spacing: 0) {
                    ZStack(alignment: .topLeading) {
                        MusicCoverView(path: track.coverUrl, height: 160, cornerRadius: 0, symbolSize: 40)
                            .frame(height: 160)
                            .clipped()
                        if selectMode || selected {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .font(.system(size: 24, weight: .semibold))
                                .foregroundStyle(selected ? palette.brand : .white)
                                .background(Circle().fill(selected ? palette.card : Color.black.opacity(0.28)).frame(width: 22, height: 22))
                                .padding(10)
                        }
                        if isCurrent {
                            HStack(spacing: 4) {
                                Image(systemName: isPlaying ? "waveform" : "pause.fill")
                                    .font(.caption.weight(.semibold))
                                Text(isPlaying ? "正在播放" : "已暂停")
                                    .font(.caption2.weight(.medium))
                            }
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(palette.brand.opacity(0.92), in: Capsule())
                            .padding(8)
                            .frame(maxWidth: .infinity, alignment: .trailing)
                        }
                    }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(track.displayTitle)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        if let artist = track.artist, !artist.isEmpty {
                            Text(artist)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        if let album = track.album, !album.isEmpty {
                            Text(album)
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(1)
                        }
                        HStack(spacing: 6) {
                            if let duration = track.durationText.nilIfBlank {
                                Text(duration)
                                    .font(.system(size: 11).monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                            }
                            if let bitrate = track.bitrate, bitrate > 0 {
                                Text("\(bitrate)kbps")
                                    .font(.system(size: 11).monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                            }
                            Spacer(minLength: 4)
                            if let device = track.sourceDeviceName, !device.isEmpty {
                                HStack(spacing: 4) {
                                    Circle()
                                        .fill(syncColor(track.syncStatus, palette: palette))
                                        .frame(width: 6, height: 6)
                                    Text(device)
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textTertiary)
                                        .lineLimit(1)
                                }
                            }
                        }
                        .padding(.top, 2)
                    }
                    .padding(palette.isWarm ? 16 : 10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .padding(palette.isWarm ? 20 : 0)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                shape.fill(palette.card)
            }
        }
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(
                selected ? palette.brand : palette.border,
                lineWidth: selected ? 2 : 1
            )
        )
        .overlay(alignment: .topTrailing) {
            if canManage && !selectMode {
                IhomyMenu("歌曲操作") {
                    IhomyMenuButton {
                        onAddToPlaylist()
                    } label: {
                        Label("加入歌单", systemImage: "text.badge.plus")
                    }
                    IhomyMenuButton(role: .destructive) {
                        onDelete()
                    } label: {
                        Label("删除", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .frame(width: 28, height: 28)
                        .background(palette.card.opacity(0.92), in: Circle())
                        .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                }
                .padding(palette.isWarm ? 24 : 8)
                .accessibilityLabel("曲目操作")
            }
        }
        .modifier(MusicCardShadowModifier(palette: palette))
    }

    private func syncColor(_ status: String?, palette: ThemePalette) -> Color {
        switch status?.uppercased() {
        case "FAILED", "ERROR": return palette.danger
        case "PENDING", "SYNCING", "RUNNING": return palette.warning
        default: return palette.green
        }
    }
}

// MARK: - 曲目行(列表)

struct MusicTrackRow: View {
    @Environment(AppEnvironment.self) private var env
    let track: MusicTrack
    let selectMode: Bool
    let selected: Bool
    let isCurrent: Bool
    let isPlaying: Bool
    let canManage: Bool
    let onTap: () -> Void
    let onAddToPlaylist: () -> Void
    let onDelete: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous)
        HStack(spacing: 10) {
            Button(action: onTap) {
                HStack(spacing: 10) {
                    if selectMode {
                        Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 20))
                            .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                    }
                    MusicCoverView(path: track.coverUrl, size: 46, cornerRadius: 8, symbolSize: 18)
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(track.displayTitle)
                                .font(.subheadline.weight(isCurrent ? .semibold : .medium))
                                .foregroundStyle(isCurrent ? palette.brand : palette.text)
                                .lineLimit(1)
                            if isCurrent {
                                Image(systemName: isPlaying ? "waveform" : "pause.fill")
                                    .font(.caption2)
                                    .foregroundStyle(palette.brand)
                            }
                        }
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
                        if let device = track.sourceDeviceName, !device.isEmpty {
                            HStack(spacing: 4) {
                                Circle()
                                    .fill(syncColor(track.syncStatus, palette: palette))
                                    .frame(width: 5, height: 5)
                                Text(device)
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                    }
                    Spacer(minLength: 4)
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(track.durationText)
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(palette.textTertiary)
                        if let bitrate = track.bitrate, bitrate > 0 {
                            Text("\(bitrate)kbps")
                                .font(.caption2.monospacedDigit())
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if canManage && !selectMode {
                IhomyMenu("歌曲操作") {
                    IhomyMenuButton {
                        onAddToPlaylist()
                    } label: {
                        Label("加入歌单", systemImage: "text.badge.plus")
                    }
                    IhomyMenuButton(role: .destructive) {
                        onDelete()
                    } label: {
                        Label("删除", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 32, height: 36)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("曲目操作")
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(selected ? palette.brand : palette.border, lineWidth: selected ? 2 : 1))
    }

    private func syncColor(_ status: String?, palette: ThemePalette) -> Color {
        switch status?.uppercased() {
        case "FAILED", "ERROR": return palette.danger
        case "PENDING", "SYNCING", "RUNNING": return palette.warning
        default: return palette.green
        }
    }
}

// MARK: - 专辑卡片

struct MusicAlbumCard: View {
    @Environment(AppEnvironment.self) private var env
    let album: MusicAlbum
    let selectMode: Bool
    let selected: Bool
    let canManage: Bool
    let playlists: [MusicPlaylist]
    let onToggleSelect: () -> Void
    let onPlayAlbum: () -> Void
    let onPlayTrack: (MusicTrack) -> Void
    let onAddAlbumToPlaylist: (MusicPlaylist) -> Void

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
        VStack(alignment: .leading, spacing: 0) {
            Button {
                if selectMode {
                    onToggleSelect()
                } else {
                    onPlayAlbum()
                }
            } label: {
                VStack(alignment: .leading, spacing: 0) {
                    ZStack(alignment: .topLeading) {
                        MusicCoverView(path: album.coverUrl, height: 140, cornerRadius: 0, symbolSize: 34)
                            .frame(height: 140)
                            .clipped()
                        if selectMode || selected {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .font(.system(size: 24, weight: .semibold))
                                .foregroundStyle(selected ? palette.brand : .white)
                                .background(Circle().fill(selected ? palette.card : Color.black.opacity(0.28)).frame(width: 22, height: 22))
                                .padding(10)
                        }
                    }
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(album.album)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        Text("\(album.count) 首")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 10)
                    .padding(.bottom, 6)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            let rowHeight = min(CGFloat(max(album.tracks.count, 1)) * 30, 120)
            ScrollView(.vertical, showsIndicators: false) {
                VStack(spacing: 0) {
                    ForEach(Array(album.tracks.enumerated()), id: \.element.id) { index, track in
                        Button {
                            if selectMode {
                                onToggleSelect()
                            } else {
                                onPlayTrack(track)
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Text("\(index + 1)")
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                                    .frame(width: 18, alignment: .trailing)
                                Text(track.displayTitle)
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                                Spacer(minLength: 4)
                                Text(track.durationText)
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(.horizontal, 12)
                            .frame(height: 30)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .frame(height: min(rowHeight, 120))
            .padding(.bottom, 6)

            if canManage && !selectMode && !playlists.isEmpty {
                Divider().overlay(palette.line)
                IhomyMenu("加入歌单") {
                    ForEach(playlists) { playlist in
                        IhomyMenuButton(playlist.displayName) {
                            onAddAlbumToPlaylist(playlist)
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "text.badge.plus")
                        Text("整张加入歌单")
                        Spacer()
                        Image(systemName: "chevron.down")
                            .font(.caption2)
                    }
                    .font(.caption.weight(.medium))
                    .foregroundStyle(palette.brand)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .contentShape(Rectangle())
                }
                .accessibilityLabel("整张加入歌单")
            }
        }
        .background(palette.card, in: shape)
        .clipShape(shape)
        .overlay(shape.strokeBorder(selected ? palette.brand : palette.border, lineWidth: selected ? 2 : 1))
        .modifier(MusicCardShadowModifier(palette: palette))
    }
}

// MARK: - 歌单卡片

struct MusicPlaylistCard: View {
    @Environment(AppEnvironment.self) private var env
    let playlist: MusicPlaylist
    let canManage: Bool
    let onView: () -> Void
    let onToggleBackground: () -> Void
    let onDelete: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
        VStack(alignment: .leading, spacing: 0) {
            Button(action: onView) {
                VStack(alignment: .leading, spacing: 0) {
                    ZStack(alignment: .topLeading) {
                        MusicCoverView(path: playlist.coverUrl, height: 160, cornerRadius: 0, symbolSize: 38)
                            .frame(height: 160)
                            .clipped()
                        if playlist.isBackground == true {
                            Text("BGM")
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(palette.brandText)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(palette.brand, in: Capsule())
                                .padding(10)
                        }
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(playlist.displayName)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        Text("\(playlist.trackCount ?? 0) 首")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 10)
                    .padding(.bottom, 8)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Divider().overlay(palette.line)
            HStack(spacing: 8) {
                Button("查看", action: onView)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button(playlist.isBackground == true ? "取消BGM" : "设为BGM", action: onToggleBackground)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Spacer(minLength: 4)
                if canManage {
                    Button(action: onDelete) {
                        Image(systemName: "trash")
                            .font(.footnote)
                            .foregroundStyle(palette.danger)
                            .frame(width: 30, height: 30)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除歌单")
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .background(palette.card, in: shape)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .modifier(MusicCardShadowModifier(palette: palette))
    }
}

// MARK: - 阴影与字符串辅助

struct MusicCardShadowModifier: ViewModifier {
    let palette: ThemePalette

    func body(content: Content) -> some View {
        if palette.isWarm {
            content.warmShadow(palette)
        } else {
            content.shadow(color: Color.black.opacity(0.12), radius: 8, x: 0, y: 3)
        }
    }
}

extension String {
    var nilIfBlank: String? {
        let trimmed = trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}
