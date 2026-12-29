import SwiftUI
import AVKit
import AVFoundation
import Observation

// MARK: - 字幕解析

struct CinemaSubtitleCue: Equatable {
    let start: Double
    let end: Double
    let text: String
}

enum CinemaVTT {
    /// 解析 WebVTT / SRT 常见文本字幕：返回按开始时间排序的 cue。
    static func parse(_ raw: String) -> [CinemaSubtitleCue] {
        let normalized = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        var cues: [CinemaSubtitleCue] = []
        let blocks = normalized.components(separatedBy: "\n\n")
        for block in blocks {
            let lines = block.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
            guard let timeLineIndex = lines.firstIndex(where: { $0.contains("-->") }) else { continue }
            let parts = lines[timeLineIndex].components(separatedBy: "-->")
            guard parts.count >= 2 else { continue }
            let startText = parts[0].trimmingCharacters(in: .whitespaces)
            let endRaw = parts[1].trimmingCharacters(in: .whitespaces).split(separator: " ").first.map(String.init) ?? ""
            guard let start = seconds(startText), let end = seconds(endRaw), end > start else { continue }
            let bodyLines = lines[(timeLineIndex + 1)...].filter { line in
                let t = line.trimmingCharacters(in: .whitespaces)
                return !t.isEmpty
            }
            if bodyLines.isEmpty { continue }
            let text = bodyLines.joined(separator: "\n")
            let cleaned = stripTags(text)
            if !cleaned.isEmpty {
                cues.append(CinemaSubtitleCue(start: start, end: end, text: cleaned))
            }
        }
        return cues.sorted { $0.start < $1.start }
    }

    private static func seconds(_ raw: String) -> Double? {
        let trimmed = raw.trimmingCharacters(in: .whitespaces)
        let parts = trimmed.split(separator: ":").map(String.init)
        guard parts.count >= 2 else { return nil }
        var total: Double = 0
        for part in parts {
            let normalized = part.replacingOccurrences(of: ",", with: ".")
            guard let value = Double(normalized) else { return nil }
            total = total * 60 + value
        }
        return total
    }

    private static func stripTags(_ text: String) -> String {
        guard let regex = try? NSRegularExpression(pattern: "<[^>]+>", options: []) else {
            return text
        }
        let range = NSRange(text.startIndex..., in: text)
        let replaced = regex.stringByReplacingMatches(in: text, options: [], range: range, withTemplate: "")
        return replaced
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

// MARK: - 媒体引擎播放器

/// 放映厅媒体引擎播放器：对应 Web `MediaPlayer.vue`。
/// 打开时现取播放地址；直出失败回退 HLS；播放中每 15 秒上报进度；播完位置归零并标记看过；
/// 文本字幕解析为本地 cue 叠在画面上，位图字幕选择后带 subtitleIndex 重取转码地址。
struct CinemaMediaPlayerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: CinemaPlaybackItem
    var workId: String = ""
    var onPlayed: (String) -> Void = { _ in }

    @State private var player: AVPlayer?
    @State private var loading = true
    @State private var failed = false
    @State private var subtitles: [CinemaSubtitleTrack] = []
    @State private var subtitleIndex: Int = -1
    @State private var burnIn: Int = -1
    @State private var mode: String = "direct"
    @State private var directURL: URL?
    @State private var hlsURL: URL?
    @State private var fallbackTried = false
    @State private var transcoding = false
    @State private var transcodeReason = "codec"
    @State private var cues: [CinemaSubtitleCue] = []
    @State private var activeCue: String = ""
    @State private var timeObserver: Any?
    @State private var hasSeeked = false
    @State private var seekTargetSeconds: Double = 0
    @State private var finished = false
    @State private var lastReportAt: Date = .distantPast
    @State private var loadTask: Task<Void, Never>?
    @State private var subtitleTask: Task<Void, Never>?
    @State private var closing = false
    @State private var playbackGeneration: Int?
    @State private var didPlay = false

    private var palette: ThemePalette { env.theme.palette }
    private var ticksPerSecond: Double { 10_000_000 }

    private var codeText: String {
        guard let season = item.seasonNumber else { return "" }
        return String(format: "S%02dE%02d", season, item.episodeNumber ?? 1)
    }

    private var titleText: String {
        if let series = item.seriesName, !series.isEmpty {
            return codeText.isEmpty ? series : "\(series) \(codeText)"
        }
        return item.displayName
    }

    private var footerText: String {
        if let series = item.seriesName, !series.isEmpty {
            return codeText.isEmpty ? series : "\(series) · \(codeText)"
        }
        return item.displayName
    }

    private var textTracks: [CinemaSubtitleTrack] {
        subtitles.filter { $0.text == true && ($0.url?.isEmpty == false) }
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            header
            Rectangle().fill(palette.border).frame(height: 1)
            ZStack {
                Color.black
                if let player {
                    VideoPlayer(player: player)
                        .aspectRatio(16.0 / 9.0, contentMode: .fit)
                }
                if !activeCue.isEmpty && !loading && !failed {
                    VStack {
                        Spacer()
                        Text(activeCue)
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(.white)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(Color.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                            .padding(.horizontal, 16)
                            .padding(.bottom, 56)
                    }
                    .allowsHitTesting(false)
                }
                if loading {
                    VStack(spacing: 10) {
                        ProgressView().tint(.white)
                        Text("加载中…")
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.8))
                    }
                } else if failed {
                    VStack(spacing: 10) {
                        Image(systemName: "exclamationmark.triangle")
                            .font(.system(size: 28))
                            .foregroundStyle(palette.warning)
                        Text("获取播放地址失败")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(.white)
                        Button("重试") {
                            loadTask?.cancel()
                            loadTask = Task { await load(atTicks: nil, burnInIdx: nil, preferredIdx: nil) }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
            }
            .frame(maxWidth: .infinity)
            .frame(minHeight: 220)
            .clipped()
            controlBar
            Rectangle().fill(palette.border).frame(height: 1)
            footer
        }
        .background(palette.card.ignoresSafeArea())
        .task {
            playbackGeneration = env.session.sessionGeneration
            configureAudioSession()
            await load(atTicks: nil, burnInIdx: nil, preferredIdx: nil)
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { note in
            guard let current = player?.currentItem, (note.object as? AVPlayerItem) === current else { return }
            handleEnded()
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemFailedToPlayToEndTime)) { note in
            guard let current = player?.currentItem, (note.object as? AVPlayerItem) === current else { return }
            handlePlaybackFailure()
        }
        .onDisappear {
            loadTask?.cancel()
            subtitleTask?.cancel()
            if !closing { reportFinalProgress() }
            teardownPlayer()
            if let generation = playbackGeneration, didPlay || finished {
                let series = item.seriesName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                let isEpisode = item.seriesId?.isEmpty == false || !series.isEmpty
                let code = String(format: "S%02dE%02d", item.seasonNumber ?? 1, item.episodeNumber ?? 1)
                RecentDoingSync.record(env, generation: generation, kind: "CINEMA",
                                       id: workId.isEmpty ? item.workId : workId,
                                       title: series.isEmpty ? item.displayName : series,
                                       episodeId: isEpisode ? item.id : nil,
                                       episodeCode: isEpisode ? code : nil)
            }
        }
    }

    // MARK: - 布局

    private var header: some View {
        let palette = self.palette
        return HStack(spacing: 8) {
            Text(titleText)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 8)
            Button {
                close()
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
        .padding(.horizontal, 16)
        .padding(.top, 14)
        .padding(.bottom, 10)
    }

    private var controlBar: some View {
        let palette = self.palette
        return HStack(spacing: 10) {
            if !subtitles.isEmpty {
                IhomyMenu("字幕") {
                    IhomyMenuButton {
                        changeSubtitle(-1)
                    } label: {
                        if subtitleIndex == -1 {
                            Label("关闭字幕", systemImage: "checkmark")
                        } else {
                            Text("关闭字幕")
                        }
                    }
                    ForEach(subtitles) { track in
                        IhomyMenuButton {
                            changeSubtitle(track.index)
                        } label: {
                            if subtitleIndex == track.index {
                                Label(subtitleLabel(track), systemImage: "checkmark")
                            } else {
                                Text(subtitleLabel(track))
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "captions.bubble")
                        Text(currentSubtitleLabel)
                            .lineLimit(1)
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.system(size: 9))
                    }
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
                .disabled(loading)
            }
            if transcoding {
                Text(transcodeReason == "subtitle"
                     ? "这个字幕需要转码后烧进画面,已改用媒体服务器转码播放"
                     : "这个片源的格式浏览器放不了,已改用媒体服务器转码播放")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.warning)
                    .lineLimit(2)
            } else if failed {
                Text("获取播放地址失败")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.danger)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 9)
        .frame(minHeight: 44)
    }

    private var footer: some View {
        let palette = self.palette
        return HStack(spacing: 10) {
            Text(footerText)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
            Spacer(minLength: 8)
            Button("关闭") {
                close()
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        }
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, 14)
    }

    // MARK: - 字幕展示

    private func subtitleLabel(_ track: CinemaSubtitleTrack) -> String {
        let base = track.label
        return track.burnIn == true ? "\(base) · 需转码" : base
    }

    private var currentSubtitleLabel: String {
        if subtitleIndex == -1 { return "关闭字幕" }
        if let track = subtitles.first(where: { $0.index == subtitleIndex }) {
            return subtitleLabel(track)
        }
        return "字幕"
    }

    // MARK: - 播放生命周期

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .moviePlayback)
        try? session.setActive(true)
    }

    private func codeFromTicks(_ ticks: Int64?) -> Double {
        guard let ticks, ticks > 0 else { return 0 }
        return Double(ticks) / ticksPerSecond
    }

    @MainActor
    private func load(atTicks: Int64?, burnInIdx: Int?, preferredIdx: Int?) async {
        let currentSeconds = player?.currentTime().seconds ?? 0
        let resolvedTicks: Int64
        if let atTicks {
            resolvedTicks = atTicks
        } else if currentSeconds.isFinite && currentSeconds > 0 {
            resolvedTicks = Int64((currentSeconds * ticksPerSecond).rounded())
        } else {
            resolvedTicks = item.positionTicks ?? 0
        }
        let shouldAutoPlay = player != nil || atTicks == nil
        loading = true
        failed = false
        fallbackTried = false
        finished = false
        hasSeeked = false
        lastReportAt = .distantPast
        activeCue = ""
        cues = []
        teardownPlayer()
        guard !item.id.isEmpty else {
            loading = false
            failed = true
            return
        }
        do {
            var query: [URLQueryItem] = []
            if let burnInIdx {
                query.append(URLQueryItem(name: "subtitleIndex", value: String(burnInIdx)))
            }
            let response: CinemaMediaPlayResponse = try await env.api.get(
                "/media/works/\(item.id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? item.id)/play",
                query: query
            )
            let playURL = response.url.flatMap { URL(string: $0) }
            guard let playURL else {
                failed = true
                loading = false
                return
            }
            let responseMode = response.mode == "hls" ? "hls" : "direct"
            mode = responseMode
            directURL = responseMode == "direct" ? playURL : nil
            hlsURL = response.hlsUrl.flatMap { $0.isEmpty ? nil : URL(string: $0) }
            subtitles = response.subtitles ?? []
            burnIn = response.burnInSubtitle ?? -1
            if burnIn >= 0 {
                subtitleIndex = burnIn
            } else if let preferredIdx {
                subtitleIndex = preferredIdx
            } else {
                subtitleIndex = pickDefaultSubtitle()
            }
            transcodeReason = burnIn >= 0 ? "subtitle" : "codec"
            transcoding = responseMode == "hls"
            seekTargetSeconds = codeFromTicks(resolvedTicks)
            startPlayback(url: playURL)
            loading = false
            if shouldAutoPlay {
                player?.play()
            }
            await applySelectedTextSubtitle()
        } catch is CancellationError {
            loading = false
        } catch {
            loading = false
            failed = true
            clearPlayer()
        }
    }

    private func pickDefaultSubtitle() -> Int {
        if let def = subtitles.first(where: { $0.text == true && $0.isDefault == true }) {
            return def.index
        }
        return -1
    }

    private func startPlayback(url: URL) {
        guard let current = player else {
            let newPlayer = AVPlayer(url: url)
            player = newPlayer
            attachObservers(to: newPlayer)
            return
        }
        let newItem = AVPlayerItem(url: url)
        current.replaceCurrentItem(with: newItem)
        attachObservers(to: current)
        if seekTargetSeconds > 0 {
            hasSeeked = false
        }
    }

    private func attachObservers(to player: AVPlayer) {
        if let token = timeObserver {
            player.removeTimeObserver(token)
            timeObserver = nil
        }
        let interval = CMTime(seconds: 0.5, preferredTimescale: 600)
        let token = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak player] _ in
            Task { @MainActor in
                guard let player else { return }
                self.tick(player)
            }
        }
        timeObserver = token
    }

    @MainActor
    private func tick(_ player: AVPlayer) {
        guard !closing else { return }
        let seconds = player.currentTime().seconds
        guard seconds.isFinite else { return }
        if player.timeControlStatus == .playing && seconds > 0 { didPlay = true }
        let duration = player.currentItem?.duration.seconds ?? 0
        let durationReady = duration.isFinite && duration > 0
        if !hasSeeked, seekTargetSeconds > 0, player.currentItem?.status == .readyToPlay || durationReady {
            hasSeeked = true
            let target = CMTime(seconds: seekTargetSeconds, preferredTimescale: 600)
            player.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero)
            return
        }
        if durationReady {
            hasSeeked = true
        }
        updateActiveCue(at: seconds)
        reportProgressIfNeeded(player)
    }

    private func updateActiveCue(at seconds: Double) {
        guard !cues.isEmpty else {
            if !activeCue.isEmpty { activeCue = "" }
            return
        }
        if let hit = cues.first(where: { seconds >= $0.start && seconds <= $0.end }) {
            if activeCue != hit.text { activeCue = hit.text }
        } else if !activeCue.isEmpty {
            activeCue = ""
        }
    }

    private func reportProgressIfNeeded(_ player: AVPlayer) {
        guard !finished, !loading else { return }
        let now = Date()
        if now.timeIntervalSince(lastReportAt) < 15 { return }
        let seconds = player.currentTime().seconds
        guard seconds.isFinite else { return }
        let duration = player.currentItem?.duration.seconds ?? 0
        if duration.isFinite && duration > 0 && seconds >= duration - 0.5 {
            return
        }
        lastReportAt = now
        let ticks = max(0, Int64((seconds * ticksPerSecond).rounded()))
        sendProgress(ticks: ticks, played: nil)
    }

    private func sendProgress(ticks: Int64, played: Bool?) {
        let itemId = item.id
        guard !itemId.isEmpty else { return }
        let body = CinemaProgressRequest(positionTicks: ticks, played: played)
        Task {
            guard playbackGeneration == env.session.sessionGeneration else { return }
            let _: EmptyData? = try? await env.api.post("/media/works/\(itemId)/progress", body: body)
        }
    }

    private func reportFinalProgress() {
        guard !finished, player != nil, !loading, !failed else { return }
        let seconds = player?.currentTime().seconds ?? 0
        guard seconds.isFinite, seconds > 0 else { return }
        let duration = player?.currentItem?.duration.seconds ?? 0
        if duration.isFinite && duration > 0 && seconds >= duration - 0.5 { return }
        let ticks = max(0, Int64((seconds * ticksPerSecond).rounded()))
        sendProgress(ticks: ticks, played: nil)
    }

    private func handleEnded() {
        guard !finished else { return }
        finished = true
        activeCue = ""
        let itemId = item.id
        sendProgress(ticks: 0, played: true)
        onPlayed(itemId)
    }

    private func handlePlaybackFailure() {
        if mode == "direct", let hlsURL, !fallbackTried {
            fallbackTried = true
            mode = "hls"
            transcoding = true
            transcodeReason = "codec"
            let currentSeconds = player?.currentTime().seconds ?? 0
            seekTargetSeconds = currentSeconds > 0 ? currentSeconds : codeFromTicks(item.positionTicks)
            hasSeeked = false
            startPlayback(url: hlsURL)
            player?.play()
            return
        }
        failed = true
        transcoding = false
        teardownPlayer()
        clearPlayer()
    }

    private func changeSubtitle(_ value: Int) {
        if let track = subtitles.first(where: { $0.index == value }), track.burnIn == true {
            reloadWithSubtitle(burnInIdx: value, preferredIdx: value)
            return
        }
        if burnIn >= 0 {
            reloadWithSubtitle(burnInIdx: nil, preferredIdx: value)
            return
        }
        subtitleIndex = value
        Task { await applySelectedTextSubtitle() }
    }

    private func reloadWithSubtitle(burnInIdx: Int?, preferredIdx: Int?) {
        let seconds = player?.currentTime().seconds ?? 0
        let ticks = seconds.isFinite && seconds > 0 ? Int64((seconds * ticksPerSecond).rounded()) : nil
        loadTask?.cancel()
        loadTask = Task { @MainActor in
            await load(atTicks: ticks, burnInIdx: burnInIdx, preferredIdx: preferredIdx)
        }
    }

    @MainActor
    private func applySelectedTextSubtitle() async {
        subtitleTask?.cancel()
        if burnIn >= 0 && subtitleIndex == burnIn {
            cues = []
            activeCue = ""
            return
        }
        guard let track = subtitles.first(where: { $0.index == subtitleIndex }),
              track.text == true,
              let urlString = track.url,
              let url = URL(string: urlString) else {
            cues = []
            activeCue = ""
            return
        }
        subtitleTask = Task { @MainActor in
            do {
                let (data, _) = try await URLSession.shared.data(from: url)
                guard !Task.isCancelled else { return }
                let raw = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .utf16) ?? ""
                cues = CinemaVTT.parse(raw)
                activeCue = ""
            } catch {
                cues = []
            }
        }
    }

    private func teardownPlayer() {
        if let player {
            if let observer = timeObserver {
                player.removeTimeObserver(observer)
            }
            timeObserver = nil
            clearPlayer()
        } else {
            timeObserver = nil
        }
    }

    private func clearPlayer() {
        player?.pause()
        player?.replaceCurrentItem(with: nil)
        player = nil
    }

    private func close() {
        guard !closing else { return }
        closing = true
        reportFinalProgress()
        teardownPlayer()
        dismiss()
    }
}

// MARK: - 本地视频库播放

/// 本地上传 / 设备映射的视频播放：点击时现取 `/video/{id}/play-url`（签名地址会过期），再交给系统播放器。
struct CinemaVideoPlayerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let video: CinemaVideo

    @State private var player: AVPlayer?
    @State private var loading = true
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text(video.displayTitle)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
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
            .padding(.horizontal, 16)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            ZStack {
                Color.black
                if let player {
                    VideoPlayer(player: player)
                        .aspectRatio(16.0 / 9.0, contentMode: .fit)
                } else if loading {
                    VStack(spacing: 10) {
                        ProgressView().tint(.white)
                        Text("加载中…")
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.8))
                    }
                } else {
                    VStack(spacing: 10) {
                        Image(systemName: "exclamationmark.triangle")
                            .font(.system(size: 28))
                            .foregroundStyle(palette.warning)
                        Text(errorText ?? "获取播放地址失败")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(.white)
                        Button("重试") {
                            Task { await load() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
            }
            .frame(maxWidth: .infinity)
            .frame(minHeight: 220)
            .clipped()
            HStack {
                Text(video.uploaderName ?? "")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                Button("关闭") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
        .task { await load() }
        .onDisappear {
            player?.pause()
            player?.replaceCurrentItem(with: nil)
        }
    }

    @MainActor
    private func load() async {
        loading = true
        errorText = nil
        player?.pause()
        player = nil
        do {
            let response: CinemaVideoPlayURLResponse = try await env.api.get("/video/\(video.id)/play-url")
            guard let raw = response.url, let url = URL(string: raw) else {
                loading = false
                errorText = "获取播放地址失败"
                return
            }
            let session = AVAudioSession.sharedInstance()
            try? session.setCategory(.playback, mode: .moviePlayback)
            try? session.setActive(true)
            let avPlayer = AVPlayer(url: url)
            player = avPlayer
            loading = false
            avPlayer.play()
        } catch {
            loading = false
            errorText = apiMessage(error)
        }
    }
}
