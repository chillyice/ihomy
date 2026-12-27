import AVKit
import Combine
import SwiftUI

struct KitchenStepNotes: View {
    @Environment(AppEnvironment.self) private var env
    let step: KitchenRecipeStep
    var cooking = false
    var large = false
    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let notes = [KitchenRecipeStep.heatNames[step.heat], step.timer_seconds > 0 ? kitchenStepClock(step.timer_seconds) : nil]
            .compactMap { $0 }
        if !cooking, !notes.isEmpty {
            Text(notes.joined(separator: "  ·  "))
                .font(.headline.monospacedDigit())
                .foregroundStyle(palette.leafInk)
        }
        if !step.ingredients.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text("本步用料").font(.subheadline.weight(.semibold))
                ForEach(Array(step.ingredients.enumerated()), id: \.offset) { _, item in
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(item.name)
                        Spacer(minLength: 0)
                        Text(item.quantity + item.unit).fontWeight(.bold)
                    }
                    .font(.system(size: large ? 24 : cooking ? 20 : 16))
                }
            }
            .padding(12)
            .foregroundStyle(palette.leafInk)
            .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 12))
        }
    }
}

/// 点击后才加载，授权只发往站内。父视图共用 active，保证同一时间只有一段媒体发声。
struct KitchenStepPlayback: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase
    let path: String
    let video: Bool
    @Binding var active: String?
    var height: CGFloat = 240
    var onOutput: (Bool) -> Void = { _ in }

    @State private var player: AVPlayer?
    @State private var playing = false
    @State private var position = 0
    @State private var duration = 0
    @State private var tempURL: URL?
    @State private var failed = false
    @State private var attempt = 0
    private var palette: ThemePalette { env.theme.palette }
    private var selected: Bool { active == path }

    var body: some View {
        Group {
            if selected, let player, !failed {
                if video {
                    VideoPlayer(player: player)
                        .frame(maxWidth: .infinity).frame(height: height)
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                        .onReceive(player.publisher(for: \.timeControlStatus)) { state in
                            if selected { onOutput(state != .paused) }
                        }
                } else {
                    action("\(playing ? "暂停" : "播放语音")   \(kitchenStepClock(position)) / \(kitchenStepClock(duration))",
                           icon: playing ? "pause.fill" : "play.fill") {
                        if playing { player.pause() } else { player.play() }
                        playing.toggle()
                        onOutput(playing)
                    }
                }
            } else if selected && !failed {
                ProgressView("正在加载…").frame(maxWidth: .infinity, minHeight: 52)
            } else {
                action(failed && selected ? "播放失败，点此重试" : video ? "播放视频" : "播放语音",
                       icon: video ? "play.rectangle" : "waveform") {
                    failed = false
                    attempt += 1
                    active = path
                }
            }
        }
        .task(id: selected ? "\(path)#\(attempt)" : "") {
            release()
            guard selected else { return }
            await prepare()
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { note in
            guard let item = player?.currentItem, (note.object as? AVPlayerItem) === item else { return }
            player?.pause()
            player?.seek(to: .zero)
            playing = false
            position = 0
            if selected { onOutput(false) }
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemFailedToPlayToEndTime)) { note in
            guard let item = player?.currentItem, (note.object as? AVPlayerItem) === item else { return }
            release()
            failed = true
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                player?.pause()
                playing = false
                if selected { onOutput(false) }
            }
        }
        .onChange(of: failed) { _, failed in if failed && selected { onOutput(false) } }
        .onDisappear { release() }
    }

    private func action(_ label: String, icon: String, tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            Label(label, systemImage: icon)
                .font(.headline.monospacedDigit()).minimumScaleFactor(0.82)
                .frame(maxWidth: .infinity, minHeight: 52)
                .foregroundStyle(palette.leafInk)
                .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }

    @MainActor private func prepare() async {
        failed = false
        guard let url = AppConfig.fileURL(path) else { failed = true; return }
        do {
            var source = url
            if AppConfig.isSameOrigin(url), env.session.isLoggedIn {
                guard let token = await env.session.validAccessToken() else {
                    throw APIError.business(code: 401, message: "登录状态已失效")
                }
                var request = URLRequest(url: url)
                request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                let (tmp, response) = try await env.http.urlSession.download(for: request)
                defer { try? FileManager.default.removeItem(at: tmp) }
                try Task.checkCancellation()
                guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                    throw APIError.invalidURL
                }
                let ext = url.pathExtension.isEmpty ? (video ? "mp4" : "wav") : url.pathExtension
                let dest = FileManager.default.temporaryDirectory.appendingPathComponent("kitchen-step-\(UUID().uuidString).\(ext)")
                try FileManager.default.moveItem(at: tmp, to: dest)
                tempURL = dest
                source = dest
            }
            let asset = AVURLAsset(url: source)
            guard try await asset.load(.isPlayable) else { throw APIError.invalidURL }
            let length = try await asset.load(.duration).seconds
            try Task.checkCancellation()
            guard selected else { return }
            duration = length.isFinite && length > 0 ? Int(ceil(length)) : 0
            let current = AVPlayer(playerItem: AVPlayerItem(asset: asset))
            player = current
            if scenePhase == .active {
                onOutput(true)
                current.play()
                playing = true
            }
            while !Task.isCancelled, player === current {
                if current.currentItem?.status == .failed { throw APIError.invalidURL }
                if !video, playing {
                    let seconds = current.currentTime().seconds
                    if seconds.isFinite { position = max(0, Int(seconds)) }
                }
                try await Task.sleep(for: .milliseconds(350))
            }
        } catch {
            if !Task.isCancelled { release(); failed = true }
        }
    }

    private func release() {
        player?.pause()
        player = nil
        playing = false
        position = 0
        if let tempURL {
            try? FileManager.default.removeItem(at: tempURL)
            self.tempURL = nil
        }
    }
}
