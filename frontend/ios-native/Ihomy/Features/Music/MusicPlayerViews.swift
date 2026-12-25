import SwiftUI

// MARK: - 迷你播放条

struct MusicMiniPlayerBar: View {
    @Environment(AppEnvironment.self) private var env
    let player: MusicPlayerStore
    let onOpen: () -> Void

    var body: some View {
        let palette = env.theme.palette
        if let track = player.currentTrack {
            VStack(spacing: 0) {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        palette.border.frame(height: 2)
                        palette.brand
                            .frame(width: max(0, geo.size.width * player.progress), height: 2)
                    }
                }
                .frame(height: 2)
                HStack(spacing: 10) {
                    Button(action: onOpen) {
                        HStack(spacing: 10) {
                            MusicCoverView(path: track.coverUrl, size: 42, cornerRadius: palette.isWarm ? 8 : 10)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 6) {
                                    Text(track.displayTitle)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(palette.text)
                                        .lineLimit(1)
                                    if player.isBackgroundMode {
                                        TagChip(text: "BGM", tint: palette.leaf, wash: palette.leafWash)
                                    }
                                }
                                Text(track.artist?.isEmpty == false ? track.artist! : (pathText(track) ?? "正在播放"))
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 4)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("打开播放器:\(track.displayTitle)")

                    if player.isLoading {
                        ProgressView()
                            .tint(palette.brand)
                            .frame(width: 32, height: 32)
                    } else {
                        Button {
                            player.togglePlayPause()
                        } label: {
                            Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(palette.brand)
                                .frame(width: 36, height: 36)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(player.isPlaying ? "暂停" : "播放")
                    }
                    Button {
                        player.skipNext()
                    } label: {
                        Image(systemName: "forward.end.fill")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 32, height: 36)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(player.queue.count <= 1)
                    .accessibilityLabel("下一首")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
            .background {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    palette.card
                }
            }
            .overlay(alignment: .top) {
                Rectangle().fill(palette.border).frame(height: 1)
            }
            .shadow(color: WarmPaper.softShadow(palette), radius: 10, x: 0, y: -2)
        }
    }

    private func pathText(_ track: MusicTrack) -> String? {
        if let device = track.sourceDeviceName, !device.isEmpty { return device }
        if let album = track.album, !album.isEmpty { return album }
        return nil
    }
}

// MARK: - 封面

struct MusicCoverView: View {
    @Environment(AppEnvironment.self) private var env
    let path: String?
    var size: CGFloat?
    var height: CGFloat?
    var cornerRadius: CGFloat = 12
    var symbolSize: CGFloat = 28

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        Group {
            if let path, !path.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                RemoteImage(path: path, contentMode: .fill, thumbnail: true)
            } else {
                ZStack {
                    LinearGradient(
                        colors: [palette.brand.opacity(0.24), palette.brand.opacity(0.08)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                    Image(systemName: "music.note")
                        .font(.system(size: symbolSize, weight: .medium))
                        .foregroundStyle(palette.brand.opacity(0.7))
                }
            }
        }
        .frame(width: size, height: size ?? height)
        .frame(maxWidth: size == nil ? .infinity : nil)
        .clipped()
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }
}

// MARK: - 全屏播放器

struct MusicNowPlayingSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let player: MusicPlayerStore

    @State private var showQueue = false
    @State private var isSeeking = false
    @State private var seekValue: Double = 0

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            if palette.isWarm {
                WarmStudioPaperBackground(palette: palette)
                    .ignoresSafeArea()
            } else {
                palette.background.ignoresSafeArea()
            }
            VStack(spacing: 0) {
                topBar(palette: palette)
                ScrollView {
                    VStack(spacing: 18) {
                        if let track = player.currentTrack {
                            cover(track: track, palette: palette)
                            VStack(spacing: 6) {
                                HStack(spacing: 8) {
                                    Text(track.displayTitle)
                                        .font(.system(size: 21, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                        .multilineTextAlignment(.center)
                                        .lineLimit(2)
                                    if player.isBackgroundMode {
                                        TagChip(text: "背景音乐", tint: palette.leaf, wash: palette.leafWash)
                                    }
                                }
                                if let artist = track.artist, !artist.isEmpty {
                                    Text(artist)
                                        .font(.subheadline)
                                        .foregroundStyle(palette.textSecondary)
                                }
                                if let album = track.album, !album.isEmpty {
                                    Text(album)
                                        .font(.footnote)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            progressSection(palette: palette)
                            controls(palette: palette)
                            secondaryControls(palette: palette)
                            if player.isLoading {
                                HStack(spacing: 8) {
                                    ProgressView().tint(palette.brand)
                                    Text("正在加载音频…")
                                        .font(.footnote)
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                            queueSection(palette: palette)
                        } else {
                            EmptyStateView(icon: "music.note", title: "还没有正在播放的曲目", message: "从曲库选择一首歌开始播放。")
                            Button("关闭") { dismiss() }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 28)
                    .frame(maxWidth: 560)
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .presentationDragIndicator(.visible)
    }

    private func topBar(palette: ThemePalette) -> some View {
        HStack {
            Button {
                dismiss()
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 40, height: 40)
            }
            .accessibilityLabel("关闭播放器")
            Spacer()
            Text(player.isBackgroundMode ? "背景音乐" : "正在播放")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.text)
            Spacer()
            Button {
                withAnimation(.easeInOut(duration: 0.18)) { showQueue.toggle() }
            } label: {
                Image(systemName: "list.bullet")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(showQueue ? palette.brand : palette.textSecondary)
                    .frame(width: 40, height: 40)
            }
            .accessibilityLabel("播放队列")
        }
        .padding(.horizontal, 12)
        .padding(.top, 8)
    }

    private func cover(track: MusicTrack, palette: ThemePalette) -> some View {
        let side: CGFloat = env.layout.isMobileLayout ? 260 : 300
        return MusicCoverView(
            path: track.coverUrl,
            size: side,
            cornerRadius: palette.isWarm ? 16 : 22,
            symbolSize: 64
        )
        .shadow(color: WarmPaper.shadow(palette), radius: 20, x: 0, y: 12)
        .padding(.top, 8)
    }

    private func progressSection(palette: ThemePalette) -> some View {
        let total = max(player.duration, 1)
        let value = isSeeking ? seekValue : min(max(player.currentTime, 0), total)
        return VStack(spacing: 4) {
            Slider(
                value: Binding(
                    get: { min(max(value, 0), total) },
                    set: { newValue in
                        seekValue = newValue
                        if !isSeeking { player.seek(to: newValue) }
                    }
                ),
                in: 0...total,
                onEditingChanged: { editing in
                    if editing {
                        seekValue = player.currentTime
                        isSeeking = true
                    } else {
                        isSeeking = false
                        player.seek(to: seekValue)
                    }
                }
            )
            .tint(palette.brand)
            HStack {
                Text(Self.timeText(value))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                Text(Self.timeText(player.duration))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }

    private func controls(palette: ThemePalette) -> some View {
        HStack(spacing: env.layout.isMobileLayout ? 26 : 34) {
            Button {
                player.skipPrevious()
            } label: {
                Image(systemName: "backward.end.fill")
                    .font(.system(size: 24, weight: .medium))
                    .foregroundStyle(palette.text)
                    .frame(width: 48, height: 48)
            }
            .disabled(!player.hasPrevious)
            .accessibilityLabel("上一首")

            Button {
                player.togglePlayPause()
            } label: {
                ZStack {
                    Circle()
                        .fill(palette.brand)
                        .frame(width: 68, height: 68)
                    if player.isLoading {
                        ProgressView()
                            .tint(palette.brandText)
                    } else {
                        Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 26, weight: .semibold))
                            .foregroundStyle(palette.brandText)
                            .offset(x: player.isPlaying ? 0 : 2)
                    }
                }
                .warmShadow(palette)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(player.isPlaying ? "暂停" : "播放")

            Button {
                player.skipNext()
            } label: {
                Image(systemName: "forward.end.fill")
                    .font(.system(size: 24, weight: .medium))
                    .foregroundStyle(palette.text)
                    .frame(width: 48, height: 48)
            }
            .disabled(!player.hasNext)
            .accessibilityLabel("下一首")
        }
        .padding(.top, 2)
    }

    private func secondaryControls(palette: ThemePalette) -> some View {
        HStack(spacing: 28) {
            Button {
                player.toggleShuffle()
            } label: {
                VStack(spacing: 3) {
                    Image(systemName: "shuffle")
                        .font(.system(size: 16, weight: .semibold))
                    Text("随机")
                        .font(.caption2)
                }
                .foregroundStyle(player.shuffleEnabled ? palette.brand : palette.textTertiary)
                .frame(minWidth: 52, minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(player.shuffleEnabled ? "关闭随机播放" : "开启随机播放")

            Button {
                player.cycleLoopMode()
            } label: {
                VStack(spacing: 3) {
                    Image(systemName: player.loopMode.symbolName)
                        .font(.system(size: 16, weight: .semibold))
                    Text(player.loopMode.title)
                        .font(.caption2)
                }
                .foregroundStyle(player.loopMode == .off ? palette.textTertiary : palette.brand)
                .frame(minWidth: 72, minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("循环模式:\(player.loopMode.title)")

            if player.isBackgroundMode {
                Button {
                    player.stopBackgroundIfNeeded()
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "stop.circle")
                            .font(.system(size: 16, weight: .semibold))
                        Text("停止BGM")
                            .font(.caption2)
                    }
                    .foregroundStyle(palette.danger)
                    .frame(minWidth: 64, minHeight: 44)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("停止背景音乐")
            }
        }
    }

    @ViewBuilder
    private func queueSection(palette: ThemePalette) -> some View {
        if showQueue && !player.queue.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("播放队列")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Text("\(player.queue.count) 首")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                VStack(spacing: 2) {
                    ForEach(Array(player.queue.enumerated()), id: \.element.id) { index, track in
                        Button {
                            Task { await player.select(trackId: track.id) }
                        } label: {
                            HStack(spacing: 10) {
                                Text("\(index + 1)")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(track.id == player.currentTrack?.id ? palette.brand : palette.textTertiary)
                                    .frame(width: 22, alignment: .trailing)
                                MusicCoverView(path: track.coverUrl, size: 34, cornerRadius: 7)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(track.displayTitle)
                                        .font(.footnote.weight(track.id == player.currentTrack?.id ? .semibold : .regular))
                                        .foregroundStyle(track.id == player.currentTrack?.id ? palette.brand : palette.text)
                                        .lineLimit(1)
                                    if let artist = track.artist, !artist.isEmpty {
                                        Text(artist)
                                            .font(.caption2)
                                            .foregroundStyle(palette.textSecondary)
                                            .lineLimit(1)
                                    }
                                }
                                Spacer(minLength: 4)
                                if track.id == player.currentTrack?.id {
                                    Image(systemName: player.isPlaying ? "waveform" : "pause")
                                        .font(.caption)
                                        .foregroundStyle(palette.brand)
                                }
                                Text(track.durationText)
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .background(
                                track.id == player.currentTrack?.id ? palette.brand.opacity(0.08) : Color.clear,
                                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                            )
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(12)
            .background(palette.card.opacity(0.7), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
    }

    private static func timeText(_ seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return "0:00" }
        let total = Int(seconds.rounded())
        if total >= 3600 {
            return String(format: "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
        }
        return String(format: "%d:%02d", total / 60, total % 60)
    }
}
