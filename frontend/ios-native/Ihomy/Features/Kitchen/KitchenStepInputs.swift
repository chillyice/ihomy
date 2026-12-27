import AVFoundation
import SwiftUI

struct KitchenVoiceCapture: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase
    let busy: Bool
    let retry: Bool
    let onReset: () -> Void
    let apply: (Data) -> Void
    @State private var recorder = AssistantVoiceRecorder()
    @State private var player: AVAudioPlayer?
    @State private var started: Date?
    @State private var elapsed = 0
    @State private var voice: Data?
    @State private var starting = false
    @State private var issue: String?
    @State private var request = 0
    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: started == nil ? "mic" : "waveform")
                .font(.largeTitle).foregroundStyle(started == nil ? palette.brand : palette.danger)
            Text(kitchenStepClock(elapsed) + " / 02:00")
                .font(.title2.monospacedDigit().weight(.medium))
            if let issue { Text(issue).font(.callout).foregroundStyle(palette.danger) }
            if starting {
                ProgressView("准备录音…")
            } else if started != nil {
                Button("停止录制") { stop() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            } else if let voice {
                HStack(spacing: 12) {
                    Button(player == nil ? "试听" : "停止试听") { preview(voice) }
                    Button("重录") { onReset(); request += 1 }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button {
                    stopPreview()
                    apply(voice)
                } label: { Text(retry ? "重新上传" : "使用语音").frame(maxWidth: .infinity, minHeight: 34) }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .disabled(busy)
            } else {
                Text("点一下开始，再点一下结束。最长 2 分钟。")
                    .font(.callout).foregroundStyle(palette.textSecondary)
                Button(request == 0 ? "开始录制" : "重新录制") { request += 1 }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
            }
        }
        .task(id: request) { if request > 0 { await start() } }
        .task(id: player != nil) {
            while let player, !Task.isCancelled {
                if !player.isPlaying { stopPreview(); break }
                try? await Task.sleep(for: .milliseconds(200))
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                stopPreview()
                if started != nil { stop() }
            }
        }
        .onDisappear {
            stopPreview()
            recorder.stop()
        }
    }

    @MainActor private func start() async {
        stopPreview()
        issue = nil
        starting = true
        do {
            try await recorder.start()
            starting = false
            guard !Task.isCancelled, scenePhase != .background else { recorder.stop(); return }
            voice = nil
            let now = Date()
            started = now
            elapsed = 0
            while started != nil, !Task.isCancelled {
                elapsed = min(120, max(0, Int(Date().timeIntervalSince(now))))
                if elapsed == 120 { stop(); break }
                try? await Task.sleep(for: .milliseconds(200))
            }
        } catch {
            starting = false
            issue = error.localizedDescription
        }
    }

    private func stop() {
        started = nil
        guard let data = recorder.stop(), let sample = try? AVAudioPlayer(data: data), sample.duration > 0 else {
            issue = "没有录到声音，请重试"
            return
        }
        elapsed = min(120, Int(ceil(sample.duration)))
        voice = data
    }

    private func preview(_ data: Data) {
        if player != nil { stopPreview(); return }
        guard let sample = try? AVAudioPlayer(data: data), sample.play() else {
            issue = "试听失败，请重新录制"
            return
        }
        player = sample
    }

    private func stopPreview() {
        player?.stop()
        player = nil
    }
}

struct KitchenStepAmounts: View {
    @Environment(AppEnvironment.self) private var env
    let available: [KitchenRecipeIngredient]
    @State private var selected: [KitchenRecipeIngredient]
    let apply: ([KitchenRecipeIngredient]) -> Void
    private var palette: ThemePalette { env.theme.palette }

    init(available: [KitchenRecipeIngredient], selected: [KitchenRecipeIngredient], apply: @escaping ([KitchenRecipeIngredient]) -> Void) {
        self.available = available.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        self._selected = State(initialValue: selected)
        self.apply = apply
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(available.isEmpty ? "先在用料清单中添加食材" : "选择用料，可以单独调整这一步的用量。")
                .foregroundStyle(palette.textSecondary)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 122), spacing: 8)]) {
                ForEach(Array(available.enumerated()), id: \.offset) { _, item in
                    let chosen = selected.contains { $0.name == item.name }
                    Button {
                        if chosen { selected.removeAll { $0.name == item.name } } else { selected.append(item) }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: chosen ? "checkmark.circle.fill" : "circle")
                            Text("\(item.name) \(item.quantity)\(item.unit)")
                        }
                        .font(.callout)
                        .padding(.horizontal, 6)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(chosen ? palette.leafWash : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 12))
                        .foregroundStyle(chosen ? palette.leafInk : palette.text)
                    }
                }
            }
            ForEach(selected.indices, id: \.self) { i in
                HStack(spacing: 8) {
                    Text(selected[i].name).frame(maxWidth: .infinity, alignment: .leading)
                    TextField("用量", text: $selected[i].quantity).frame(maxWidth: 80)
                    TextField("单位", text: $selected[i].unit).frame(maxWidth: 64)
                    Button { selected.remove(at: i) } label: {
                        Image(systemName: "minus.circle").frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("移除本步用料")
                }
                .textFieldStyle(.roundedBorder)
            }
            Button { apply(selected) } label: { Text("确定").frame(maxWidth: .infinity, minHeight: 34) }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
        }
    }
}

struct KitchenStepTime: View {
    @Environment(AppEnvironment.self) private var env
    @State private var minutes: String
    @State private var seconds: String
    let apply: (Int) -> Void
    private var palette: ThemePalette { env.theme.palette }

    init(seconds: Int, apply: @escaping (Int) -> Void) {
        let duration = seconds > 0 ? seconds : 60
        _minutes = State(initialValue: String(duration / 60))
        _seconds = State(initialValue: String(duration % 60))
        self.apply = apply
    }

    private var total: Int? {
        guard let m = Int(minutes.isEmpty ? "0" : minutes), let s = Int(seconds.isEmpty ? "0" : seconds),
              (0...1439).contains(m), (0...59).contains(s), m + s > 0 else { return nil }
        return m * 60 + s
    }

    var body: some View {
        VStack(spacing: 16) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3)) {
                ForEach([30, 60, 180, 300, 600, 1800], id: \.self) { duration in
                    Button {
                        minutes = String(duration / 60)
                        seconds = String(duration % 60)
                    } label: {
                        Text(duration < 60 ? "\(duration) 秒" : "\(duration / 60) 分钟")
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .foregroundStyle(total == duration ? palette.leafInk : palette.text)
                            .background(total == duration ? palette.leafWash : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 12))
                    }
                }
            }
            HStack {
                TextField("0", text: $minutes).accessibilityLabel("分钟")
                Text("分")
                TextField("0", text: $seconds).accessibilityLabel("秒数")
                Text("秒")
            }
            .font(.title3.monospacedDigit())
            .keyboardType(.numberPad)
            .textFieldStyle(.roundedBorder)
            if total == nil { Text("计时需短于 24 小时，秒数填 0 到 59。").foregroundStyle(palette.danger) }
            HStack {
                Button("清除") { apply(0) }.buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button { if let total { apply(total) } } label: {
                    Text("确定").frame(maxWidth: .infinity, minHeight: 34)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(total == nil)
                .opacity(total == nil ? 0.5 : 1)
            }
        }
    }
}
