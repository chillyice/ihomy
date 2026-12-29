import AVFoundation
import Combine
import Speech

/// 仅跟做页持有。语音识别、步骤朗读和原声互斥，退出后所有异步回调均失效。
@MainActor
final class KitchenRecipeSpeech: NSObject, ObservableObject, AVSpeechSynthesizerDelegate {
    struct Event: Equatable {
        let id = UUID()
        let command: KitchenCookCommand
    }

    @Published private(set) var event: Event?
    @Published private(set) var microphone = false
    @Published private(set) var requesting = false
    @Published private(set) var listening = false
    @Published private(set) var speaking = false
    @Published private(set) var notice = ""
    @Published var reading = false

    @Published var noisy = true
    @Published private(set) var trial: KitchenTrial?
    private var roundTimeout: Task<Void, Never>?
    private var filter = KitchenCommandFilter()
    private var foreground = false
    private var blocked = false
    var canPrompt: Bool {
        foreground && !blocked && !requesting && !speaking && endPhrase == nil && notice.isEmpty
    }
    private var granted = false
    private var permission: Task<Void, Never>?
    private var idle: Task<Void, Never>?
    private var clearNotice: Task<Void, Never>?
    private var restart: Task<Void, Never>?
    private var endPhrase: Task<Void, Never>?
    private var timeout: Task<Void, Never>?
    private var recognition: SFSpeechRecognitionTask?
    private var recognizer: SFSpeechRecognizer?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var recorder: AVAudioEngine?
    private var previousSession: (AVAudioSession.Category, AVAudioSession.Mode, AVAudioSession.CategoryOptions)?
    private var failures = 0
    private var useBasicInput = false
    private var captureMode: AVAudioSession.Mode = .measurement

    private let synthesizer = AVSpeechSynthesizer()
    private var utterance: AVSpeechUtterance?
    private var readTimeout: Task<Void, Never>?
    private var after: (() -> Void)?

    private func later(_ milliseconds: Int, _ action: @escaping @MainActor (KitchenRecipeSpeech) -> Void) -> Task<Void, Never> {
        Task { @MainActor [weak self] in
            do { try await Task.sleep(for: .milliseconds(milliseconds)) } catch { return }
            if let self, !Task.isCancelled { action(self) }
        }
    }

    func message(_ text: String) {
        clearNotice?.cancel()
        notice = text
        if !text.isEmpty { clearNotice = later(6000) { $0.notice = "" } }
    }

    func startTrial(withPrefix: Bool) {
        guard foreground, !requesting, !microphone else { return }
        noisy = withPrefix
        trial = KitchenTrial()
        startMic()
    }

    private func score(_ command: KitchenCookCommand?) {
        guard var current = trial, roundTimeout != nil else { return }
        if command == .micOff { stopMic(); return }
        let previous = current.round
        current.record(command)
        trial = current
        if current.finished { stopMic(); return }
        if current.round != previous {
            roundTimeout?.cancel()
            roundTimeout = nil
            dropRecognition()
            schedule()
        }
    }

    func startMic() {
        guard foreground, !requesting, !microphone else { return }
        requesting = true
        message("")
        permission = Task { @MainActor [weak self] in
            let status = await withCheckedContinuation { continuation in
                SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0) }
            }
            guard !Task.isCancelled, let self else { return }
            guard status == .authorized else {
                requesting = false
                message("语音识别未授权，可在系统设置中开启。单独朗读无需授权")
                return
            }
            let allowed = await AVAudioApplication.requestRecordPermission()
            guard !Task.isCancelled else { return }
            requesting = false
            guard allowed else {
                message("麦克风未授权，可在系统设置中开启。单独朗读无需授权")
                return
            }
            granted = true
            if foreground { resume() }
        }
    }

    func resume() {
        foreground = true
        guard granted else { return }
        granted = false
        filter = KitchenCommandFilter()
        useBasicInput = false
        microphone = true
        refreshIdle()
        if trial == nil { event = Event(command: .read) }
        schedule()
    }

    func leaveForeground(background: Bool) {
        foreground = false
        // 系统权限面板会短暂进入 inactive。真正退到后台时，连尚未完成的授权请求一起作废。
        if background || microphone { stopMic() }
        stopSpeech()
    }

    func release() {
        leaveForeground(background: true)
        clearNotice?.cancel()
        synthesizer.delegate = nil
    }

    func block(_ value: Bool) {
        guard blocked != value else { return }
        blocked = value
        if value {
            dropRecognition()
            stopSpeech()
        } else { schedule() }
    }

    func stopMic(_ reason: String = "") {
        permission?.cancel()
        requesting = false
        granted = false
        microphone = false
        roundTimeout?.cancel()
        roundTimeout = nil
        if trial?.finished == false { trial = nil }
        idle?.cancel()
        dropRecognition()
        if !reason.isEmpty { message(reason) }
    }

    private func refreshIdle() {
        failures = 0
        idle?.cancel()
        idle = later(180000) { $0.stopMic("长时间没有口令，麦克风已关闭") }
    }

    private var canListen: Bool { microphone && foreground && !speaking && !blocked && recognition == nil }

    private func schedule(_ delay: Int? = nil) {
        restart?.cancel()
        if canListen { restart = later(delay ?? (noisy ? 750 : 450)) { $0.listen() } }
    }

    private func listen() {
        guard canListen else { return }
        guard let service = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN")), service.isAvailable else {
            stopMic("系统语音识别暂不可用，请检查网络和中文语音设置")
            return
        }
        let audio = AVAudioSession.sharedInstance()
        let enhance = noisy && !useBasicInput
        do {
            previousSession = (audio.category, audio.mode, audio.categoryOptions)
            captureMode = enhance ? .voiceChat : .measurement
            try audio.setCategory(.playAndRecord, mode: captureMode, options: [.defaultToSpeaker, .allowBluetooth])
            try audio.setActive(true)
            let engine = AVAudioEngine()
            let input = engine.inputNode
            if enhance { try input.setVoiceProcessingEnabled(true) }
            let format = input.outputFormat(forBus: 0)
            guard format.sampleRate > 0, format.channelCount > 0 else {
                if enhance { fallBackToBasicInput(); return }
                stopMic("没有可用的麦克风")
                return
            }
            let current = SFSpeechAudioBufferRecognitionRequest()
            current.requiresOnDeviceRecognition = service.supportsOnDeviceRecognition
            current.shouldReportPartialResults = true
            current.taskHint = .confirmation
            current.contextualStrings = ["下一步", "上一步", "再读一遍", "读用料", "全部用料", "播放原声", "播放视频",
                                         "开始计时", "暂停计时", "继续计时", "取消计时", "还剩多久", "关闭语音"]
            current.contextualStrings += ["刚才做到哪一步了", "下一步准备什么", "下一步怎么做", "什么时候放", "放多少"]
            if noisy { current.contextualStrings = current.contextualStrings.map { "小厨" + $0 } + ["关闭语音"] }
            recognizer = service
            request = current
            Self.install(input, current)
            recorder = engine
            engine.prepare()
            try engine.start()
            listening = true
            if let trial, roundTimeout == nil {
                roundTimeout = later(trial.round == 0 ? 6000 : 8000) { $0.score(nil) }
            }
            recognition = service.recognitionTask(with: current) { [weak self, weak current] result, error in
                let text = result?.bestTranscription.formattedString
                let final = result?.isFinal == true
                let scores = final ? result?.bestTranscription.segments.map { $0.confidence }.filter { $0 > 0 } ?? [] : []
                let confidence = scores.isEmpty ? nil : scores.reduce(0, +) / Float(scores.count)
                let alternatives = final ? result?.transcriptions.dropFirst().prefix(2).map { $0.formattedString } ?? [] : []
                let failed = error != nil
                Task { @MainActor [weak self, weak current] in
                    guard let self, let current, self.request === current else { return }
                    self.receive(text, final: final, failed: failed, confidence: confidence, alternatives: alternatives)
                }
            }
            // 短轮识别。只把最终结果交给口令解析，词尾停顿时主动结束音频以取得最终结果。
            timeout = later(45000) { $0.dropRecognition(); $0.schedule() }
        } catch {
            if enhance { fallBackToBasicInput() }
            else { stopMic("无法开启语音识别，请检查麦克风和系统语音服务") }
        }
    }

    private func fallBackToBasicInput() {
        useBasicInput = true
        dropRecognition()
        schedule()
    }

    // 音频回调在实时线程上执行，不能捕获主线程的视图状态。
    private nonisolated static func install(_ input: AVAudioInputNode, _ current: SFSpeechAudioBufferRecognitionRequest) {
        input.installTap(onBus: 0, bufferSize: 1024, format: nil) { buffer, _ in
            current.append(buffer)
        }
    }

    private func receive(_ text: String?, final: Bool, failed: Bool, confidence: Float?, alternatives: [String]) {
        guard microphone, foreground, !blocked, !speaking else { return }
        if final, let text, !text.isEmpty {
            dropRecognition()
            if let command = filter.accept(text, noisy: noisy, confidence: confidence, now: ProcessInfo.processInfo.systemUptime, alternatives: alternatives) {
                refreshIdle()
                message("")
                if trial != nil { score(command) }
                else { event = Event(command: command) }
            } else if filter.retry {
                let hint = "没听清，请带上小厨再说一次"
                message(hint)
                if reading { say(hint) }
            } else if noisy {
                schedule(350)
                return
            } else { message("没听清，可以说「下一步」或「再读一遍」") }
            schedule()
        } else if failed || final {
            dropRecognition()
            if failed { failures += 1 }
            if failures >= 3 { stopMic("语音识别暂不可用，点语音控制重试") }
            else { schedule(800) }
        } else if listening, let text, !text.isEmpty {
            endPhrase?.cancel()
            endPhrase = later(950) { owner in
                owner.stopInput()
                owner.recognition?.finish()
                owner.timeout?.cancel()
                owner.timeout = owner.later(5000) { $0.dropRecognition(); $0.schedule() }
            }
        }
    }

    private func stopInput() {
        if let recorder {
            recorder.stop()
            recorder.inputNode.removeTap(onBus: 0)
            self.recorder = nil
            request?.endAudio()
        }
        listening = false
        if let previousSession {
            self.previousSession = nil
            let audio = AVAudioSession.sharedInstance()
            if audio.category == .playAndRecord && audio.mode == captureMode {
                try? audio.setActive(false, options: .notifyOthersOnDeactivation)
                try? audio.setCategory(previousSession.0, mode: previousSession.1, options: previousSession.2)
            }
        }
    }

    private func dropRecognition() {
        restart?.cancel()
        endPhrase?.cancel()
        endPhrase = nil
        timeout?.cancel()
        stopInput()
        request = nil
        recognition?.cancel()
        recognition = nil
        recognizer = nil
    }

    func say(_ text: String, onEnd: (() -> Void)? = nil) {
        guard foreground, !blocked, !text.isEmpty else { return }
        stopSpeech()
        dropRecognition()
        guard let voice = AVSpeechSynthesisVoice(language: "zh-CN") else {
            reading = false
            message("无法朗读，请检查系统中文语音包")
            onEnd?()
            schedule()
            return
        }
        let current = AVSpeechUtterance(string: text)
        current.voice = voice
        current.rate = AVSpeechUtteranceDefaultSpeechRate * 0.96
        utterance = current
        after = onEnd
        speaking = true
        synthesizer.usesApplicationAudioSession = false
        synthesizer.delegate = self
        readTimeout = later(12000 + text.count * 700) { owner in
            owner.stopSpeech()
            owner.reading = false
            owner.message("朗读中断，请检查系统语音包和媒体音量")
        }
        synthesizer.speak(current)
    }

    func stopSpeech() {
        readTimeout?.cancel()
        utterance = nil
        after = nil
        if speaking { synthesizer.stopSpeaking(at: .immediate) }
        speaking = false
        schedule()
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor [weak self] in
            guard let self, self.utterance === utterance else { return }
            self.readTimeout?.cancel()
            self.utterance = nil
            self.speaking = false
            let completed = self.after
            self.after = nil
            completed?()
            self.schedule()
        }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        Task { @MainActor [weak self] in
            guard let self, self.utterance === utterance else { return }
            self.stopSpeech()
        }
    }
}
