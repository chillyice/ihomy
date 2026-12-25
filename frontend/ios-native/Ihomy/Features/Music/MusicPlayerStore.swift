import AVFoundation
import Foundation
import MediaPlayer
import Observation
import UIKit

/// 循环模式:关闭(播完停止)/ 列表循环 / 单曲循环。
enum MusicLoopMode: String, CaseIterable {
    case off
    case all
    case one

    var title: String {
        switch self {
        case .off: return "顺序播放"
        case .all: return "列表循环"
        case .one: return "单曲循环"
        }
    }

    var symbolName: String {
        switch self {
        case .off: return "arrow.right"
        case .all: return "repeat"
        case .one: return "repeat.1"
        }
    }

    var next: MusicLoopMode {
        switch self {
        case .off: return .all
        case .all: return .one
        case .one: return .off
        }
    }
}

/// 音乐播放器状态:AVPlayer 流媒体播放、队列 / 循环 / 随机、后台音频会话与锁屏控制。
@MainActor
@Observable
final class MusicPlayerStore {
    var queue: [MusicTrack] = []
    var currentIndex: Int?
    var isPlaying = false
    var isLoading = false
    var currentTime: Double = 0
    var duration: Double = 0
    var loopMode: MusicLoopMode = .all
    var shuffleEnabled = false
    var errorMessage: String?
    var isBackgroundMode = false
    var backgroundLabel: String?

    @ObservationIgnored private var player: AVPlayer?
    @ObservationIgnored private var api: APIClient?
    @ObservationIgnored private var timeObserver: Any?
    @ObservationIgnored private var endObserver: NSObjectProtocol?
    @ObservationIgnored private var failObserver: NSObjectProtocol?
    @ObservationIgnored private var interruptionObserver: NSObjectProtocol?
    @ObservationIgnored private var order: [Int] = []
    @ObservationIgnored private var orderPosition = 0
    @ObservationIgnored private var loadGeneration = 0
    @ObservationIgnored private var didConfigureRemoteCommands = false
    @ObservationIgnored private var didConfigureSession = false

    var currentTrack: MusicTrack? {
        guard let currentIndex, queue.indices.contains(currentIndex) else { return nil }
        return queue[currentIndex]
    }

    var progress: Double {
        guard duration > 0 else { return 0 }
        return min(1, max(0, currentTime / duration))
    }

    var hasNext: Bool { queue.count > 1 }
    var hasPrevious: Bool { queue.count > 1 }

    // MARK: - 播放入口

    /// 播放指定曲目(队列默认是当前筛选结果);设备映射曲目先向后端换取临时播放地址。
    func play(track: MusicTrack, queue: [MusicTrack], api: APIClient, background: Bool = false) async {
        let sourceQueue = queue.isEmpty ? [track] : queue
        guard let startIndex = sourceQueue.firstIndex(where: { $0.id == track.id }) ?? sourceQueue.indices.first else { return }
        self.api = api
        self.queue = sourceQueue
        self.isBackgroundMode = background
        if !background { backgroundLabel = nil }
        rebuildOrder(startAt: startIndex)
        await startCurrent()
    }

    /// 播放歌单/专辑/整库:按传入队列顺序播放。
    func play(tracks: [MusicTrack], startAt index: Int, api: APIClient) async {
        guard tracks.indices.contains(index) else { return }
        self.api = api
        queue = tracks
        isBackgroundMode = false
        backgroundLabel = nil
        rebuildOrder(startAt: index)
        await startCurrent()
    }

    /// 取家庭「背景音乐」歌单并播放(对应 Web `GET /music/background`)。
    func playBackground(api: APIClient) async {
        isLoading = true
        defer { isLoading = false }
        do {
            let response: MusicBackgroundResponse = try await api.get("/music/background")
            let tracks = response.tracks ?? []
            guard let first = tracks.first else {
                errorMessage = "背景音乐歌单为空"
                return
            }
            backgroundLabel = "家庭背景音乐"
            await play(track: first, queue: tracks, api: api, background: true)
        } catch {
            errorMessage = apiMessage(error)
        }
    }

    // MARK: - 队列与播放控制

    private func rebuildOrder(startAt index: Int) {
        if shuffleEnabled {
            let remaining = queue.indices.filter { $0 != index }.shuffled()
            order = [index] + remaining
            orderPosition = 0
        } else {
            order = Array(queue.indices)
            orderPosition = index
        }
        currentIndex = index
    }

    private func rebuildOrderKeepingCurrent() {
        guard let currentIndex else { return }
        rebuildOrder(startAt: currentIndex)
    }

    private func startCurrent() async {
        guard let currentIndex, queue.indices.contains(currentIndex), let api else { return }
        let track = queue[currentIndex]
        loadGeneration += 1
        let generation = loadGeneration
        errorMessage = nil
        isLoading = true
        currentTime = 0
        duration = track.duration ?? 0
        configureAudioSessionIfNeeded()

        let resolved: String?
        if track.sourceDeviceId != nil {
            do {
                let response: MusicPlayUrlResponse = try await api.get("/music/\(track.id)/play-url")
                resolved = response.url
            } catch {
                guard generation == loadGeneration else { return }
                isLoading = false
                isPlaying = false
                errorMessage = "获取播放地址失败"
                return
            }
        } else {
            resolved = track.url
        }
        guard generation == loadGeneration else { return }
        guard let raw = resolved?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty,
              let url = Self.resolveURL(raw) else {
            isLoading = false
            isPlaying = false
            errorMessage = "获取播放地址失败"
            return
        }
        startPlayback(url: url)
        isLoading = false
        isPlaying = true
        configureRemoteCommandsIfNeeded()
        updateNowPlaying()
    }

    private static func resolveURL(_ raw: String) -> URL? {
        if raw.hasPrefix("http://") || raw.hasPrefix("https://") {
            return URL(string: raw)
        }
        if let url = AppConfig.fileURL(raw) { return url }
        return URL(string: raw, relativeTo: AppConfig.serverOrigin)?.absoluteURL
    }

    private func startPlayback(url: URL) {
        detachObservers()
        let item = AVPlayerItem(url: url)
        let newPlayer = AVPlayer(playerItem: item)
        newPlayer.automaticallyWaitsToMinimizeStalling = true
        newPlayer.allowsExternalPlayback = true
        player = newPlayer

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.handlePlaybackEnded() }
        }
        failObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemFailedToPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] note in
            let message = (note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error)?.localizedDescription
            Task { @MainActor in
                self?.isPlaying = false
                self?.errorMessage = message ?? "播放失败"
            }
        }
        timeObserver = newPlayer.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.5, preferredTimescale: 600),
            queue: .main
        ) { [weak self] time in
            Task { @MainActor in self?.handleTick(time) }
        }
        newPlayer.play()
    }

    private func detachObservers() {
        if let timeObserver, let player {
            player.removeTimeObserver(timeObserver)
        }
        timeObserver = nil
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        endObserver = nil
        if let failObserver { NotificationCenter.default.removeObserver(failObserver) }
        failObserver = nil
        player?.pause()
    }

    private func handleTick(_ time: CMTime) {
        guard let player, player.currentItem != nil else { return }
        let seconds = time.seconds
        if seconds.isFinite, seconds >= 0 {
            currentTime = seconds
        }
        if let itemDuration = player.currentItem?.duration.seconds, itemDuration.isFinite, itemDuration > 0 {
            duration = itemDuration
        }
        updateNowPlaying()
    }

    private func handlePlaybackEnded() {
        switch loopMode {
        case .one:
            seek(to: 0)
            resume()
        case .all:
            Task { await advance(auto: true) }
        case .off:
            player?.pause()
            player?.seek(to: .zero)
            currentTime = 0
            isPlaying = false
            updateNowPlaying()
        }
    }

    func togglePlayPause() {
        if isPlaying { pause() } else { resume() }
    }

    func pause() {
        player?.pause()
        isPlaying = false
        updateNowPlaying()
    }

    func resume() {
        guard let player else { return }
        if duration > 0, currentTime >= duration - 0.3 {
            currentTime = 0
            player.seek(to: .zero)
        }
        configureAudioSessionIfNeeded()
        player.play()
        isPlaying = true
        updateNowPlaying()
    }

    func seek(to seconds: Double) {
        guard let player else { return }
        let upper = duration > 0 ? duration : max(0, seconds)
        let target = min(max(0, seconds), upper)
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600))
        currentTime = target
        updateNowPlaying()
    }

    func skipNext() {
        guard queue.count > 1 else { return }
        Task { await advance(auto: false) }
    }

    func skipPrevious() {
        guard queue.count > 1 else { return }
        Task { await retreat() }
    }

    private func advance(auto: Bool) async {
        guard !queue.isEmpty else { return }
        if order.isEmpty { rebuildOrderKeepingCurrent() }
        guard !order.isEmpty else { return }
        if orderPosition + 1 < order.count {
            orderPosition += 1
        } else if auto && loopMode == .off {
            player?.pause()
            currentTime = 0
            player?.seek(to: .zero)
            isPlaying = false
            updateNowPlaying()
            return
        } else {
            if shuffleEnabled { rebuildOrderKeepingCurrent() }
            orderPosition = 0
        }
        guard order.indices.contains(orderPosition) else { return }
        currentIndex = order[orderPosition]
        await startCurrent()
    }

    private func retreat() async {
        guard !queue.isEmpty else { return }
        if currentTime > 3 {
            seek(to: 0)
            return
        }
        if order.isEmpty { rebuildOrderKeepingCurrent() }
        guard !order.isEmpty else { return }
        if orderPosition > 0 {
            orderPosition -= 1
        } else {
            orderPosition = order.count - 1
        }
        guard order.indices.contains(orderPosition) else { return }
        currentIndex = order[orderPosition]
        await startCurrent()
    }

    func select(trackId: Int64) async {
        guard let index = queue.firstIndex(where: { $0.id == trackId }) else { return }
        if shuffleEnabled {
            let remaining = queue.indices.filter { $0 != index }.shuffled()
            order = [index] + remaining
            orderPosition = 0
        } else if let pos = order.firstIndex(of: index) {
            orderPosition = pos
        } else {
            rebuildOrder(startAt: index)
        }
        currentIndex = index
        await startCurrent()
    }

    func cycleLoopMode() {
        loopMode = loopMode.next
    }

    func toggleShuffle() {
        shuffleEnabled.toggle()
        rebuildOrderKeepingCurrent()
    }

    func stop(clearQueue: Bool = true) {
        loadGeneration += 1
        detachObservers()
        player = nil
        isPlaying = false
        isLoading = false
        currentTime = 0
        duration = 0
        if clearQueue {
            queue = []
            currentIndex = nil
            order = []
            orderPosition = 0
            isBackgroundMode = false
            backgroundLabel = nil
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    func stopBackgroundIfNeeded() {
        if isBackgroundMode {
            isBackgroundMode = false
            backgroundLabel = nil
            stop(clearQueue: true)
        }
    }

    func clearError() {
        errorMessage = nil
    }

    // MARK: - 音频会话 / 锁屏控制

    private func configureAudioSessionIfNeeded() {
        guard !didConfigureSession else {
            try? AVAudioSession.sharedInstance().setActive(true)
            return
        }
        didConfigureSession = true
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: [.allowAirPlay, .allowBluetoothA2DP])
        try? session.setActive(true)
        if interruptionObserver == nil {
            interruptionObserver = NotificationCenter.default.addObserver(
                forName: AVAudioSession.interruptionNotification,
                object: session,
                queue: .main
            ) { [weak self] note in
                guard let info = note.userInfo,
                      let rawType = info[AVAudioSessionInterruptionTypeKey] as? UInt,
                      let type = AVAudioSession.InterruptionType(rawValue: rawType) else { return }
                Task { @MainActor in
                    guard let self else { return }
                    if type == .began {
                        self.player?.pause()
                        self.isPlaying = false
                        self.updateNowPlaying()
                    }
                }
            }
        }
    }

    private func configureRemoteCommandsIfNeeded() {
        guard !didConfigureRemoteCommands else { return }
        didConfigureRemoteCommands = true
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.isEnabled = true
        center.pauseCommand.isEnabled = true
        center.togglePlayPauseCommand.isEnabled = true
        center.nextTrackCommand.isEnabled = true
        center.previousTrackCommand.isEnabled = true
        center.changePlaybackPositionCommand.isEnabled = true

        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.resume() }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.pause() }
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.togglePlayPause() }
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipNext() }
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipPrevious() }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let positionEvent = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let target = positionEvent.positionTime
            Task { @MainActor in self?.seek(to: target) }
            return .success
        }
    }

    private func updateNowPlaying() {
        guard let track = currentTrack else {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.displayTitle,
            MPMediaItemPropertyArtist: track.artist ?? "",
            MPMediaItemPropertyAlbumTitle: track.album ?? "",
            MPNowPlayingInfoPropertyElapsedPlaybackTime: currentTime,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue
        ]
        if duration > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = duration
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}
