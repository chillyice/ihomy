import SwiftUI
import AVFoundation
import Combine
import CryptoKit
import Security
import UIKit

// MARK: - 通用勾选行

struct SettingsCheckRow: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    @Binding var isOn: Bool
    var disabled: Bool = false

    var body: some View {
        let palette = env.theme.palette
        Button {
            guard !disabled else { return }
            isOn.toggle()
        } label: {
            HStack(spacing: 9) {
                Image(systemName: isOn ? "checkmark.square.fill" : "square")
                    .font(.system(size: 17, weight: .medium))
                    .foregroundStyle(isOn ? palette.brand : palette.textTertiary)
                Text(title)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.5 : 1)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}

private struct SettingsLightGroup<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            Rectangle().fill(palette.border).frame(height: 1)
            Text(title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
            content()
        }
    }
}

struct SettingsSliderField: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    var hint: String?
    var step: Double = 1

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            SettingsFormLabel(text: label)
            HStack(spacing: 10) {
                Slider(value: Binding(
                    get: { value },
                    set: { value = min(range.upperBound, max(range.lowerBound, $0.rounded())) }
                ), in: range, step: step)
                .tint(palette.brand)
                Text("\(Int(value.rounded()))")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .frame(minWidth: 32, alignment: .trailing)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 4)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            }
            if let hint, !hint.isEmpty {
                SettingsTipText(text: hint)
            }
        }
    }
}

// MARK: - 光影设置

struct SettingsLightPrefs: Equatable {
    var effectsEnabled = true
    var lampMode = "auto"
    var lampTemp: Double = 30
    var lampBrightness: Double = 50
    var lampIdleMinutes = 5
    var shadowEnabled = true
    var projectionStandard = "corrected"
    var shadowDepth: Double = 130
    var featherStrength: Double = 50
    var weatherEffectEnabled = true
    var blobsEnabled = true
    var glassEnabled = true

    static let storageKey = "ihomy:effects"

    init() {}

    init(dictionary object: [String: Any]) {
        func bool(_ key: String, _ fallback: Bool) -> Bool {
            if let value = object[key] as? Bool { return value }
            if let value = object[key] as? NSNumber { return value.boolValue }
            return fallback
        }
        func number(_ key: String, _ fallback: Double) -> Double {
            if let value = SettingsBackgroundFields.number(object[key]) { return value }
            return fallback
        }
        effectsEnabled = bool("effectsEnabled", true)
        let mode = object["lampMode"] as? String ?? "auto"
        lampMode = ["auto", "on", "off"].contains(mode) ? mode : "auto"
        lampTemp = min(100, max(0, number("lampTemp", 30).rounded()))
        lampBrightness = min(100, max(0, number("lampBrightness", 50).rounded()))
        let idle = number("lampIdleMinutes", 5)
        lampIdleMinutes = idle.isFinite ? Int(min(120, max(1, idle.rounded()))) : 5
        shadowEnabled = bool("shadowEnabled", true)
        projectionStandard = object["projectionStandard"] as? String == "real" ? "real" : "corrected"
        shadowDepth = min(200, max(0, number("shadowDepth", 130).rounded()))
        featherStrength = min(100, max(0, number("featherStrength", 50).rounded()))
        weatherEffectEnabled = bool("weatherEffectEnabled", true)
        blobsEnabled = bool("blobsEnabled", true)
        glassEnabled = bool("glassEnabled", true)
    }

    static func load() -> SettingsLightPrefs {
        SettingsLightPrefs(dictionary: SettingsLocalStore.dictionary(storageKey))
    }

    var dictionary: [String: Any] {
        [
            "effectsEnabled": effectsEnabled,
            "lampMode": lampMode,
            "lampTemp": lampTemp,
            "lampBrightness": lampBrightness,
            "lampIdleMinutes": lampIdleMinutes,
            "shadowEnabled": shadowEnabled,
            "projectionStandard": projectionStandard,
            "shadowDepth": shadowDepth,
            "featherStrength": featherStrength,
            "weatherEffectEnabled": weatherEffectEnabled,
            "blobsEnabled": blobsEnabled,
            "glassEnabled": glassEnabled
        ]
    }

    func save() {
        SettingsLocalStore.saveDictionary(dictionary, key: Self.storageKey)
    }
}

struct SettingsLightCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var prefs = SettingsLightPrefs.load()
    @State private var showLighting = false

    private var idleBinding: Binding<Int> {
        Binding(
            get: { prefs.lampIdleMinutes },
            set: { prefs.lampIdleMinutes = min(120, max(1, $0)) }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "光影") {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    Toggle("", isOn: Binding(
                        get: { prefs.effectsEnabled },
                        set: { value in
                            MobileLightEffects.setEnabled(value)
                            prefs = SettingsLightPrefs.load()
                        }
                    ))
                    .labelsHidden()
                    .accessibilityLabel("开启光影效果")
                    .tint(palette.brand)
                    Text("开启光影效果")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                }
                SettingsTipText(text: "关闭后不显示氛围色块、台灯、阴影与天气光影，各项偏好会保留。")

                if prefs.effectsEnabled {
                    if env.theme.theme != .warm {
                        SettingsLightGroup(title: "背景效果") {
                            lightSwitch(title: "背景色块", hint: "在背景边缘叠加柔和的氛围色", keyPath: \.blobsEnabled)
                            lightSwitch(title: "毛玻璃效果", hint: "关闭后改用不透明背景，更省性能", keyPath: \.glassEnabled)
                        }
                    }

                    SettingsLightGroup(title: "台灯") {
                        VStack(alignment: .leading, spacing: 8) {
                            SettingsFormLabel(text: "台灯模式")
                            SettingsRadioRow(title: "自动（阴雨雪等昏暗天气、天光偏暗或大片深影时补光）", selected: prefs.lampMode == "auto") {
                                prefs.lampMode = "auto"
                            }
                            SettingsRadioRow(title: "常开", selected: prefs.lampMode == "on") {
                                prefs.lampMode = "on"
                            }
                            SettingsRadioRow(title: "关闭", selected: prefs.lampMode == "off") {
                                prefs.lampMode = "off"
                            }
                        }
                        SettingsSliderField(label: "亮度", value: $prefs.lampBrightness, range: 0...100)
                        SettingsSliderField(label: "色温", value: $prefs.lampTemp, range: 0...100, hint: "0=暖光(橙黄),100=冷光(蓝白)")

                        VStack(alignment: .leading, spacing: 6) {
                            SettingsFormLabel(text: "闲置关灯（分钟）")
                            TextField("", value: idleBinding, format: .number)
                                .keyboardType(.numberPad)
                                .multilineTextAlignment(.center)
                                .font(.subheadline)
                                .ihomyField(palette: palette)
                                .frame(width: 76)
                            SettingsTipText(text: "仅「自动」台灯模式生效")
                        }
                    }

                    SettingsLightGroup(title: "窗影") {
                        HStack(spacing: 10) {
                            Toggle("", isOn: $prefs.shadowEnabled)
                                .labelsHidden()
                                .tint(palette.brand)
                            Text("阴影效果")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                            Spacer(minLength: 0)
                        }
                        if prefs.shadowEnabled {
                            VStack(alignment: .leading, spacing: 8) {
                                SettingsFormLabel(text: "窗影标准")
                                SettingsSegmentedPicker(
                                    options: [("修正标准", "corrected"), ("真实标准", "real")],
                                    selection: $prefs.projectionStandard
                                )
                            }
                            SettingsSliderField(label: "阴影深度", value: $prefs.shadowDepth, range: 0...200)
                            SettingsSliderField(label: "阴影羽化强度", value: $prefs.featherStrength, range: 0...100)
                        }
                    }

                    SettingsLightGroup(title: "天气效果") {
                        HStack(spacing: 10) {
                            Toggle("", isOn: $prefs.weatherEffectEnabled)
                                .labelsHidden()
                                .accessibilityLabel("天气效果")
                                .tint(palette.brand)
                            Text("天气效果")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                            Spacer(minLength: 0)
                        }
                        SettingsTipText(text: "按当地天气调整天光、云影与雨雪。")
                    }

                    SettingsLightGroup(title: "预览与测试") {
                        HStack(spacing: 8) {
                            Button("光影测试") { showLighting = true }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            NavigationLink(value: NativeRoute.web(path: "/tools/light-lab", title: "光影实验台")) {
                                Text("光影实验台")
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                        SettingsTipText(text: "光影测试可预览不同时刻、天气和灯光，不会更改当前偏好。实验台提供 3D 太阳与阴影模拟。")
                    }
                }
            }
        }
        .onChange(of: prefs) { _, newValue in
            newValue.save()
        }
        .sheet(isPresented: $showLighting) {
            NativeLightingPreview(prefs: prefs)
        }
    }

    private func lightSwitch(title: String, hint: String, keyPath: WritableKeyPath<SettingsLightPrefs, Bool>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 10) {
                Toggle("", isOn: Binding(
                    get: { prefs[keyPath: keyPath] },
                    set: { prefs[keyPath: keyPath] = $0 }
                ))
                .labelsHidden()
                .tint(env.theme.palette.brand)
                Text(title)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(env.theme.palette.text)
                Spacer(minLength: 0)
            }
            SettingsTipText(text: hint)
        }
    }
}

// MARK: - 前台早安与屏保

struct AutomaticDisplayRootKey: PreferenceKey {
    static let defaultValue = "home"
    static func reduce(value: inout String, nextValue: () -> String) { value = nextValue() }
}

enum AutomaticDisplayRules {
    enum Surface: Equatable { case home, standby, blocked }
    enum Phase: Equatable { case day, dim, night }

    static func surface(route: NativeRoute?, home: Bool, active: Bool, loggedIn: Bool,
                        role: String?, childMode: Bool, busy: Bool) -> Surface {
        guard active, loggedIn, !busy, !childMode, role != "OPS", role != "CHILD" else { return .blocked }
        guard let route else { return home ? .home : .standby }
        // 仅允许常规浏览页，新接入的阅读、编辑、播放、通话、游戏与 Web 容器默认避让。
        switch route {
        case .album, .schedule, .task, .plan, .reminder, .anniversary, .member, .points,
             .achievements, .notifications, .weather, .shareInbox, .recycle, .book, .item, .wish:
            return .standby
        default: return .blocked
        }
    }

    static func morning(surface: Surface, enabled: Bool, today: String, last: String?) -> Bool {
        surface == .home && enabled && !today.isEmpty && today != last
    }

    static func deadline(last: ContinuousClock.Instant, prefs: SettingsScreensaverPrefs) -> ContinuousClock.Instant? {
        guard prefs.enabled else { return nil }
        return last.advanced(by: .seconds(min(30, max(1, prefs.idleMinutes)) * 60))
    }

    static func phase(entered: Date, now: Date, calendar: Calendar = .current) -> Phase {
        let hour = calendar.component(.hour, from: now)
        if hour < 7 || hour >= 22 { return .night }
        let sunrise = calendar.date(bySettingHour: 7, minute: 0, second: 0, of: now) ?? entered
        return now.timeIntervalSince(max(entered, sunrise)) >= 1800 ? .dim : .day
    }
}

/// 只记录交互时间，不识别具体按键、不接管触摸，避免干扰列表滚动和边缘返回。
private final class DisplayInputRecognizer: UIGestureRecognizer {
    var activity: (() -> Void)?
    var tap: ((CGPoint) -> Void)?
    weak var coordinateView: UIView?
    private var origin: CGPoint?
    private var started: TimeInterval = 0

    override func canPrevent(_ other: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by other: UIGestureRecognizer) -> Bool { false }
    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        activity?()
        guard tap != nil, let touch = touches.first, event.allTouches?.count == 1 else { origin = nil; return }
        origin = touch.location(in: coordinateView)
        started = touch.timestamp
    }
    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        activity?()
        if let origin, let touch = touches.first {
            let p = touch.location(in: coordinateView)
            if hypot(p.x - origin.x, p.y - origin.y) > 10 { self.origin = nil }
        }
    }
    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        activity?()
        if let origin, let touch = touches.first, touch.timestamp - started < 0.35 {
            tap?(origin)
        }
        origin = nil
        state = .failed
    }
    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent) {
        activity?()
        state = .failed
    }
}

private struct DisplayInputMonitor: UIViewRepresentable {
    let activity: () -> Void
    var attach: (UIWindow?) -> Void = { _ in }
    var tap: ((CGPoint) -> Void)? = nil

    final class Host: UIView {
        let input = DisplayInputRecognizer()
        var attach: ((UIWindow?) -> Void)?
        lazy var hover = UIHoverGestureRecognizer(target: self, action: #selector(pointerMoved(_:)))

        @objc private func pointerMoved(_ recognizer: UIHoverGestureRecognizer) {
            if recognizer.state == .changed { input.activity?() }
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            input.view?.removeGestureRecognizer(input)
            hover.view?.removeGestureRecognizer(hover)
            window?.addGestureRecognizer(input)
            window?.addGestureRecognizer(hover)
            attach?(window)
        }
    }

    func makeUIView(context: Context) -> Host {
        let host = Host()
        host.isUserInteractionEnabled = false
        host.input.cancelsTouchesInView = false
        host.input.delaysTouchesBegan = false
        host.input.delaysTouchesEnded = false
        host.hover.cancelsTouchesInView = false
        host.input.activity = activity
        host.input.tap = tap
        host.input.coordinateView = host
        host.attach = attach
        return host
    }

    func updateUIView(_ host: Host, context: Context) {
        host.input.activity = activity
        host.input.tap = tap
        host.input.coordinateView = host
        host.attach = attach
    }

    static func dismantleUIView(_ host: Host, coordinator: ()) {
        host.input.activity = nil
        host.input.tap = nil
        host.attach = nil
        host.input.view?.removeGestureRecognizer(host.input)
        host.hover.view?.removeGestureRecognizer(host.hover)
    }
}

/// 挂在已登录、已解锁的主壳。切换账号或家庭时随主壳销毁，不复用旧日程与照片。
struct AutomaticDisplayModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase
    @State private var mobileRoot = "home"
    @State private var keyboard = false
    @State private var showing: Cover?
    @State private var meter = Meter()
    @State private var lightPrefs = SettingsLightPrefs.load()
    @State private var lightIdle = false
    @State private var paw = NativePawSignal()

    private enum Cover: String, Identifiable {
        case morning, saver
        var id: String { rawValue }
    }

    // 不让触摸移动引起整个主壳的 SwiftUI 重绘。只在到达原定截止时间后检查是否需要顺延。
    private final class Meter {
        weak var window: UIWindow?
        var last = ContinuousClock.now
        func reset() { last = .now }
    }

    private var location: (NativeRoute?, Bool) {
        let router = env.router
        if env.layout.isMobileLayout { return (router.mobilePath.last, mobileRoot == "home") }
        if env.theme.theme == .warm { return (router.desktopPath.last, true) }
        switch router.tab {
        case .home: return (router.homePath.last, true)
        case .album: return (router.albumPath.last, false)
        case .schedule: return (router.schedulePath.last, false)
        case .chat: return (.chat, false)
        case .me: return (router.mePath.last, false)
        }
    }

    private var surface: AutomaticDisplayRules.Surface {
        let (route, home) = location
        let session = env.session
        let busy = keyboard || env.hostedPath != nil || env.mobileTabs.editorOpen || session.mustChangePassword
            || env.router.pendingURL != nil || env.appLock.requiresLock(for: session.user?.id)
        return AutomaticDisplayRules.surface(
            route: route, home: home, active: scenePhase == .active, loggedIn: session.isLoggedIn,
            role: session.user?.role, childMode: WarmFeatureGateVisibility.displayMode(userId: session.user?.id) == "child",
            busy: busy
        )
    }

    private var showLight: Bool {
        guard MobileLightEffects.isAvailable, lightPrefs.effectsEnabled, showing == nil,
              scenePhase == .active, env.session.isLoggedIn, env.session.user?.role != "OPS",
              !env.session.mustChangePassword, env.hostedPath == nil, !env.mobileTabs.editorOpen,
              !env.appLock.requiresLock(for: env.session.user?.id) else { return false }
        let route = location.0
        if case .web = route { return false }
        return NativeLighting.visible(on: route?.mobileWebPath ?? "/")
    }

    private var canPresent: Bool {
        guard let window = meter.window, window.isKeyWindow,
              window.rootViewController?.presentedViewController == nil,
              showing == nil, surface != .blocked, !hasTextInput(window) else { return false }
        let audio = AVAudioSession.sharedInstance()
        return audio.mode != .voiceChat && audio.mode != .videoChat && !audio.isOtherAudioPlaying
    }

    private func hasTextInput(_ view: UIView) -> Bool {
        if view.isFirstResponder && view is UITextInput { return true }
        return view.subviews.contains(where: hasTextInput)
    }

    private var dayKey: String { "ihomy:morning:last:\(env.session.familyScopeKey)" }

    func body(content: Content) -> some View {
        content
            .environment(\.ihomyGlassEnabled, !MobileLightEffects.isAvailable || (lightPrefs.effectsEnabled && lightPrefs.glassEnabled))
            .background(DisplayInputMonitor(activity: {
                meter.reset()
                if lightIdle { lightIdle = false }
            }, attach: { meter.window = $0 }, tap: { point in
                guard showing == nil, !keyboard, scenePhase == .active, env.hostedPath == nil,
                      meter.window?.rootViewController?.presentedViewController == nil,
                      NativeWindowDesk.shared.state.enabled, !env.mobileTabs.editorOpen, env.session.isLoggedIn,
                      env.session.user?.role != "OPS", !env.appLock.requiresLock(for: env.session.user?.id),
                      NativeLighting.visible(on: location.0?.mobileWebPath ?? "/") else { return }
                if case .web = location.0 { return }
                paw.show(point)
            }))
            .overlay {
                NativePawOverlay(signal: paw)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
            .overlay {
                if showLight {
                    NativeLighting(prefs: lightPrefs, idle: $lightIdle, lastActivity: { meter.last },
                               routePath: location.0?.mobileWebPath ?? "/")
                        .id(env.session.familyScopeKey)
                        .ignoresSafeArea()
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: UserDefaults.didChangeNotification)) { _ in
                let current = SettingsLightPrefs.load()
                if current != lightPrefs { lightPrefs = current }
            }
            .onPreferenceChange(AutomaticDisplayRootKey.self) { mobileRoot = $0 }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in keyboard = true }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in keyboard = false }
            .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { _ in
                showing = nil
                meter.reset()
            }
            .onChange(of: surface) { _, _ in showing = nil }
            .task(id: surface) { await monitor() }
            .fullScreenCover(item: $showing, onDismiss: { meter.reset() }) { cover in
                switch cover {
                case .morning:
                    SettingsMorningPreviewView(
                        prefs: .load(), sceneCondition: "auto", scenePeriod: "auto", automatic: true
                    )
                    .onAppear { SettingsLocalStore.setString(IhomyFormat.todayISO(), key: dayKey) }
                case .saver:
                    SettingsScreensaverPreviewView(prefs: .load(), automatic: true)
                        .background(DisplayInputMonitor(activity: { showing = nil }))
                        .statusBarHidden()
                }
            }
    }

    private func monitor() async {
        guard surface != .blocked else { return }
        meter.reset()
        do {
            // 等待冷启动导航和通知跳转完成。用户已开始操作时不抢占页面。
            let started = meter.last
            try await Task.sleep(for: .milliseconds(400))
            if !Task.isCancelled, started == meter.last, canPresent, AutomaticDisplayRules.morning(
                surface: surface, enabled: SettingsMorningPrefs.load().enabled,
                today: IhomyFormat.todayISO(), last: SettingsLocalStore.string(dayKey)
            ) {
                showing = .morning
            }
            while !Task.isCancelled {
                let prefs = SettingsScreensaverPrefs.load()
                guard let deadline = AutomaticDisplayRules.deadline(last: meter.last, prefs: prefs) else { return }
                try await Task.sleep(until: deadline, clock: .continuous)
                guard !Task.isCancelled else { return }
                if AutomaticDisplayRules.deadline(last: meter.last, prefs: prefs) != deadline { continue }
                if canPresent, SettingsScreensaverPrefs.load() == prefs { showing = .saver }
                meter.reset()
            }
        } catch { /* 进入后台、锁定、退出或切换页面时取消此次计时。 */ }
    }
}

// MARK: - 每日早安

struct SettingsMorningPrefs: Equatable {
    var enabled = true
    var greeting = ""
    var animation = true
    var cards: [String: Bool] = ["greeting": true, "date": true, "todo": true, "weather": true]
    var sizes: [String: String] = ["date": "md", "weather": "md", "todo": "md"]

    static let storageKey = "ihomy:morning:v1"
    static let cardOrder = ["greeting", "date", "todo", "weather"]
    static let sizedCards = ["date", "todo", "weather"]
    static let sizeOrder = ["sm", "md", "lg"]

    static func cardLabel(_ id: String) -> String {
        switch id {
        case "greeting": return "问候语"
        case "date": return "时间与日期"
        case "todo": return "今日待办"
        case "weather": return "天气与温度"
        default: return id
        }
    }

    static func sizeLabel(_ size: String) -> String {
        switch size {
        case "sm": return "小"
        case "lg": return "大"
        default: return "标准"
        }
    }

    init() {}

    init(dictionary object: [String: Any]) {
        enabled = (object["enabled"] as? Bool) ?? true
        if let rawGreeting = object["greeting"] as? String {
            greeting = String(rawGreeting.prefix(60))
        }
        animation = (object["animation"] as? Bool) ?? true
        let rawCards = object["cards"] as? [String: Any] ?? [:]
        var parsedCards: [String: Bool] = [:]
        for key in Self.cardOrder {
            if let value = rawCards[key] as? Bool {
                parsedCards[key] = value
            } else if let value = rawCards[key] as? NSNumber {
                parsedCards[key] = value.boolValue
            } else {
                parsedCards[key] = true
            }
        }
        cards = parsedCards
        let rawSizes = object["sizes"] as? [String: Any] ?? [:]
        var parsedSizes: [String: String] = [:]
        for key in Self.sizedCards {
            let value = rawSizes[key] as? String ?? "md"
            parsedSizes[key] = Self.sizeOrder.contains(value) ? value : "md"
        }
        sizes = parsedSizes
    }

    static func load() -> SettingsMorningPrefs {
        SettingsMorningPrefs(dictionary: SettingsLocalStore.dictionary(storageKey))
    }

    var jsonString: String {
        let dict: [String: Any] = [
            "enabled": enabled,
            "greeting": String(greeting.prefix(60)),
            "animation": animation,
            "cards": cards,
            "sizes": sizes
        ]
        guard JSONSerialization.isValidJSONObject(dict),
              let data = try? JSONSerialization.data(withJSONObject: dict),
              let text = String(data: data, encoding: .utf8) else { return "{}" }
        return text
    }

    func save() {
        SettingsLocalStore.setString(jsonString, key: Self.storageKey)
    }
}

private struct SettingsMorningPreviewRequest: Identifiable {
    let id = UUID()
    let condition: String
    let period: String
}

struct SettingsMorningCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var prefs = SettingsMorningPrefs.load()
    @State private var showEditor = false

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "每日早安") {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    Toggle("", isOn: Binding(
                        get: { prefs.enabled },
                        set: { prefs.enabled = $0 }
                    ))
                    .labelsHidden()
                    .tint(palette.brand)
                    Text("显示每日早安")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                }
                SettingsTipText(text: "关闭后不再自动出现,仍可在这里预览。")

                if prefs.enabled {
                    Button {
                        showEditor = true
                    } label: {
                        Text("编辑早安页内容")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }

                SettingsTipText(text: "开启后，每天首次在前台打开首页时显示一次。预览不计入当天次数。")
            }
        }
        .onChange(of: prefs) { _, newValue in
            newValue.save()
        }
        .sheet(isPresented: $showEditor) {
            SettingsMorningEditorSheet(prefs: $prefs)
        }
    }
}

private struct SettingsMorningEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Binding var prefs: SettingsMorningPrefs

    @State private var sceneCondition = "live"
    @State private var scenePeriod = "live"
    @State private var previewRequest: SettingsMorningPreviewRequest?

    private let scenes: [(id: String, label: String)] = [
        ("live", "跟随实况"),
        ("clear", "晴"),
        ("cloud", "多云"),
        ("overcast", "阴天"),
        ("rain", "雨"),
        ("snow", "雪"),
        ("fog", "雾"),
        ("thunder", "雷雨")
    ]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    SettingsSectionCard(title: "编辑早安页") {
                        VStack(alignment: .leading, spacing: 14) {
                            VStack(alignment: .leading, spacing: 6) {
                                SettingsFormLabel(text: "问候语")
                                TextField("留空则按时间自动问候", text: Binding(
                                    get: { prefs.greeting },
                                    set: { prefs.greeting = String($0.prefix(60)) }
                                ))
                                .font(.subheadline)
                                .ihomyField(palette: palette)
                                HStack {
                                    SettingsTipText(text: "留空会按早上、中午、傍晚自动切换问候语。")
                                    Spacer(minLength: 6)
                                    Text("\(prefs.greeting.count)/60")
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }

                            SettingsDashedDivider()

                            VStack(alignment: .leading, spacing: 8) {
                                SettingsFormLabel(text: "显示内容")
                                SettingsTipText(text: "只显示勾选的内容;待办没有内容时自动隐藏。")
                                ForEach(SettingsMorningPrefs.cardOrder, id: \.self) { card in
                                    VStack(alignment: .leading, spacing: 6) {
                                        SettingsCheckRow(
                                            title: SettingsMorningPrefs.cardLabel(card),
                                            isOn: cardBinding(card)
                                        )
                                        if SettingsMorningPrefs.sizedCards.contains(card) {
                                            SettingsSegmentedPicker(
                                                options: [("小", "sm"), ("标准", "md"), ("大", "lg")],
                                                selection: sizeBinding(card)
                                            )
                                            .padding(.leading, 26)
                                            .disabled(!(prefs.cards[card] ?? true))
                                            .opacity((prefs.cards[card] ?? true) ? 1 : 0.45)
                                            .accessibilityLabel("\(SettingsMorningPrefs.cardLabel(card)) · 组件大小")
                                        }
                                    }
                                    .padding(.vertical, 3)
                                }
                            }

                            SettingsDashedDivider()

                            SettingsCheckRow(title: "天气动效", isOn: Binding(
                    get: { prefs.animation }, set: { prefs.animation = $0 }
                ))
                            SettingsTipText(text: "关闭后将静态显示当前天气场景。")

                            SettingsDashedDivider()

                            VStack(alignment: .leading, spacing: 8) {
                                SettingsFormLabel(text: "预览场景")
                                HStack(spacing: 10) {
                                    Menu {
                                        ForEach(scenes.indices, id: \.self) { index in
                                            let scene = scenes[index]
                                            Button {
                                                sceneCondition = scene.id
                                            } label: {
                                                if sceneCondition == scene.id {
                                                    Label(scene.label, systemImage: "checkmark")
                                                } else {
                                                    Text(scene.label)
                                                }
                                            }
                                        }
                                    } label: {
                                        HStack(spacing: 4) {
                                            Text(scenes.first(where: { $0.id == sceneCondition })?.label ?? "跟随实况")
                                                .font(.system(size: 13))
                                                .foregroundStyle(palette.text)
                                                .lineLimit(1)
                                            Spacer(minLength: 2)
                                            Image(systemName: "chevron.up.chevron.down")
                                                .font(.system(size: 9, weight: .semibold))
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 8)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                .strokeBorder(palette.border, lineWidth: 1)
                                        )
                                    }
                                    SettingsSegmentedPicker(
                                        options: [("实况时段", "live"), ("白天", "day"), ("夜间", "night")],
                                        selection: $scenePeriod
                                    )
                                    .frame(maxWidth: 240)
                                }
                                SettingsTipText(text: "只在预览里临时换一屏天气看看效果,不改真实天气,也不保存。")
                            }

                            Button {
                                prefs.save()
                                previewRequest = SettingsMorningPreviewRequest(
                                    condition: sceneCondition == "live" ? "" : sceneCondition,
                                    period: scenePeriod
                                )
                            } label: {
                                Text("预览早安页")
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))

                            SettingsTipText(text: "立即展示一次,不占用今天的首屏。")
                        }
                    }
                }
                .padding(14)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("编辑早安页")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .onChange(of: prefs) { _, newValue in
            newValue.save()
        }
        .fullScreenCover(item: $previewRequest) { request in
            SettingsMorningPreviewView(
                prefs: prefs,
                sceneCondition: request.condition,
                scenePeriod: request.period
            )
        }
    }

    private func cardBinding(_ card: String) -> Binding<Bool> {
        Binding(
            get: { prefs.cards[card] ?? true },
            set: { value in
                var next = prefs.cards
                next[card] = value
                prefs.cards = next
            }
        )
    }

    private func sizeBinding(_ card: String) -> Binding<String> {
        Binding(
            get: { prefs.sizes[card] ?? "md" },
            set: { value in
                var next = prefs.sizes
                next[card] = value
                prefs.sizes = next
            }
        )
    }
}

private struct SettingsMorningPreviewView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let prefs: SettingsMorningPrefs
    let sceneCondition: String
    let scenePeriod: String
    var automatic = false

    @State private var weather: WarmWeather?
    @State private var todos: [ScheduleItem] = []
    @State private var loaded = false

    private var night: Bool {
        switch scenePeriod {
        case "night": return true
        case "day": return false
        default:
            let hour = Calendar.current.component(.hour, from: Date())
            return hour < 6 || hour >= 19
        }
    }

    private var sceneLabel: String {
        switch sceneCondition {
        case "clear": return "晴"
        case "cloud": return "多云"
        case "overcast": return "阴天"
        case "rain": return "雨"
        case "snow": return "雪"
        case "fog": return "雾"
        case "thunder": return "雷雨"
        default: return weather?.text ?? "当前天气"
        }
    }

    private var sceneSymbol: String {
        switch sceneCondition {
        case "clear": return "sun.max.fill"
        case "cloud": return "cloud.sun.fill"
        case "overcast": return "cloud.fill"
        case "rain": return "cloud.rain.fill"
        case "snow": return "cloud.snow.fill"
        case "fog": return "cloud.fog.fill"
        case "thunder": return "cloud.bolt.rain.fill"
        default: return weather?.symbol ?? "cloud.sun.fill"
        }
    }

    private var dateText: String {
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        return "\(comps.year ?? 2026) 年 \(comps.month ?? 1) 月 \(comps.day ?? 1) 日"
    }

    private var greetingText: String {
        let custom = prefs.greeting.trimmingCharacters(in: .whitespacesAndNewlines)
        let base: String
        if !custom.isEmpty {
            base = custom
        } else {
            let hour = Calendar.current.component(.hour, from: Date())
            switch hour {
            case 5..<9: base = "早上好"
            case 9..<12: base = "上午好"
            case 12..<14: base = "中午好"
            case 14..<18: base = "下午好"
            case 18..<23: base = "晚上好"
            default: base = "夜深了"
            }
        }
        let name = env.session.user?.nickname?.isEmpty == false ? env.session.user!.nickname! : (env.session.user?.username ?? "")
        if name.isEmpty { return base }
        return "\(base),\(name)"
    }

    private var doneTodos: [ScheduleItem] {
        todos.filter { $0.isDone }
    }

    private var activeTodos: [ScheduleItem] {
        todos.filter { !$0.isDone }
    }

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            background(palette: palette)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack {
                        TagChip(text: automatic ? sceneLabel : "预览 · \(sceneLabel)", tint: palette.brandText, wash: Color.white.opacity(0.18))
                        Spacer()
                        Button("关闭") { dismiss() }
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(Color.white.opacity(0.16), in: Capsule())
                            .buttonStyle(.plain)
                    }

                    if prefs.cards["greeting"] ?? true {
                        Text(greetingText)
                            .font(.system(size: 28, weight: .bold))
                            .foregroundStyle(palette.text)
                            .fixedSize(horizontal: false, vertical: true)
                    }

                    if prefs.cards["date"] ?? true {
                        Text(dateText)
                            .font(.system(size: sizeValue(prefs.sizes["date"]) == "lg" ? 24 : sizeValue(prefs.sizes["date"]) == "sm" ? 16 : 20, weight: .semibold))
                            .foregroundStyle(palette.text)
                    }

                    if prefs.cards["todo"] ?? true {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(alignment: .firstTextBaseline) {
                                Text("今日待办")
                                    .font(.system(size: sizeValue(prefs.sizes["todo"]) == "lg" ? 19 : sizeValue(prefs.sizes["todo"]) == "sm" ? 14 : 16, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                Spacer()
                                if !todos.isEmpty {
                                    Text("\(doneTodos.count)/\(todos.count) 已完成")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                            if todos.isEmpty {
                                Text(loaded ? "今天没有安排,享受清闲。" : "加载中…")
                                    .font(.system(size: sizeValue(prefs.sizes["todo"]) == "lg" ? 16 : 13))
                                    .foregroundStyle(palette.textSecondary)
                            } else {
                                ForEach(Array(todos.prefix(4))) { item in
                                    HStack(spacing: 8) {
                                        Image(systemName: item.isDone ? "checkmark.circle.fill" : "circle")
                                            .foregroundStyle(item.isDone ? palette.green : palette.brand)
                                        Text(item.displayTitle)
                                            .font(.system(size: sizeValue(prefs.sizes["todo"]) == "lg" ? 16 : sizeValue(prefs.sizes["todo"]) == "sm" ? 12 : 14))
                                            .foregroundStyle(item.isDone ? palette.textTertiary : palette.text)
                                            .strikethrough(item.isDone)
                                        Spacer(minLength: 0)
                                        if let time = item.time, !time.isEmpty {
                                            Text(IhomyFormat.clock(time))
                                                .font(.system(size: 12))
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                    }
                                }
                                if todos.count > 4 {
                                    Text("还有 \(todos.count - 4) 项")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.card.opacity(0.92), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }

                    if prefs.cards["weather"] ?? true {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 10) {
                                Image(systemName: sceneSymbol)
                                    .font(.system(size: sizeValue(prefs.sizes["weather"]) == "lg" ? 38 : sizeValue(prefs.sizes["weather"]) == "sm" ? 24 : 30))
                                    .foregroundStyle(palette.brand)
                                VStack(alignment: .leading, spacing: 2) {
                                    if let weather {
                                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                                            Text("\(weather.tempText)°")
                                                .font(.system(size: sizeValue(prefs.sizes["weather"]) == "lg" ? 30 : sizeValue(prefs.sizes["weather"]) == "sm" ? 20 : 24, weight: .bold))
                                                .foregroundStyle(palette.text)
                                            Text(sceneCondition == "live" ? (weather.text ?? "") : sceneLabel)
                                                .font(.system(size: sizeValue(prefs.sizes["weather"]) == "lg" ? 16 : 13))
                                                .foregroundStyle(palette.textSecondary)
                                        }
                                        HStack(spacing: 10) {
                                            if let now = weather.nowFull {
                                                if let feels = now.feelsLike {
                                                    Text("体感 \(Int(feels.rounded()))°")
                                                }
                                                if let scale = now.windScale, !scale.isEmpty {
                                                    Text("\(scale) 级风")
                                                }
                                                if let humidity = now.humidity {
                                                    Text("湿度 \(humidity)%")
                                                }
                                            }
                                        }
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textTertiary)
                                    } else {
                                        Text(loaded ? "天气暂不可用" : "加载中…")
                                            .font(.system(size: 14))
                                            .foregroundStyle(palette.textSecondary)
                                    }
                                }
                                Spacer(minLength: 0)
                            }
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.card.opacity(0.92), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                }
                .padding(20)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
            }
        }
        .task { await load() }
    }

    private func sizeValue(_ raw: String?) -> String {
        raw ?? "md"
    }

    @ViewBuilder
    private func background(palette: ThemePalette) -> some View {
        let base: [Color] = night
            ? [Color(hex: 0x17223B), Color(hex: 0x2A3550)]
            : [palette.background, palette.backgroundSecondary]
        ZStack {
            LinearGradient(colors: base, startPoint: .topLeading, endPoint: .bottomTrailing)
            RadialGradient(
                colors: [palette.blob2.opacity(night ? 0.22 : 0.4), .clear],
                center: .init(x: 0.84, y: 0.12),
                startRadius: 0,
                endRadius: 320
            )
            if sceneCondition == "rain" || sceneCondition == "thunder" || sceneCondition == "snow" {
                Image(systemName: sceneSymbol)
                    .font(.system(size: 180, weight: .thin))
                    .foregroundStyle(Color.white.opacity(0.08))
                    .offset(x: 90, y: -120)
            }
        }
        .ignoresSafeArea()
    }

    private func load() async {
        async let weatherTask: WarmWeather? = try? await env.api.get("/public/weather")
        async let todoTask: [ScheduleItem]? = try? await env.api.get("/schedule/upcoming", query: [URLQueryItem(name: "days", value: "1")])
        let weatherResult = await weatherTask
        let todoResult = await todoTask
        weather = weatherResult
        let all = todoResult ?? []
        let today = IhomyFormat.todayISO()
        todos = all.filter { item in
            if let date = item.date, !date.isEmpty { return String(date.prefix(10)) == today }
            return item.kind == "PLAN_TASK" || item.days == 0
        }
        loaded = true
    }
}

// MARK: - 屏保

struct SettingsScreensaverPrefs: Equatable {
    var enabled = true
    var idleMinutes = 5
    var bg = "DEFAULT"
    var image = SettingsBackgroundFields(preset: "amber")
    var cards: [String: Bool] = [
        "clock": true,
        "todo": true,
        "schedule": true,
        "anni": true,
        "photos": true
    ]

    static let storageKey = "ihomy:screensaver:v1"
    static let bgValues = ["DEFAULT", "BLACK", "WEATHER", "IMAGE"]
    static let cardOrder = ["clock", "todo", "schedule", "anni", "photos"]

    static func cardLabel(_ id: String) -> String {
        switch id {
        case "clock": return "时间与天气"
        case "todo": return "今日待办"
        case "schedule": return "未来日程"
        case "anni": return "纪念日"
        case "photos": return "家庭照片"
        default: return id
        }
    }

    static func bgLabel(_ id: String) -> String {
        switch id {
        case "BLACK": return "纯黑"
        case "WEATHER": return "天气图"
        case "IMAGE": return "我的图片"
        default: return "默认"
        }
    }

    static func bgHint(_ id: String) -> String {
        switch id {
        case "BLACK":
            return "整屏只留黑色,最省电也最不容易烧屏;勾选的卡片仍可显示。"
        case "WEATHER":
            return "用今天的天气 AI 生图铺满全屏;还没有生成时先显示纯黑。"
        case "IMAGE":
            return "内置氛围色或自己上传的照片,浓度可调。"
        default:
            return "进入屏保先展示天气场景和信息卡片，半小时后关灯压暗、保留窗外天气。22:00 至次日 07:00 纯黑休息，唤醒时逐渐亮起。"
        }
    }

    init() {}

    init(dictionary object: [String: Any]) {
        enabled = (object["enabled"] as? Bool) ?? true
        if let raw = SettingsBackgroundFields.number(object["idleMinutes"]), raw.isFinite {
            idleMinutes = min(30, max(1, Int(raw.rounded())))
        } else {
            idleMinutes = 5
        }
        let legacy = (object["mode"] as? String) != nil && object["bg"] == nil
        if let rawBg = object["bg"] as? String, Self.bgValues.contains(rawBg) {
            bg = rawBg
        } else if legacy {
            bg = "IMAGE"
        } else {
            bg = "DEFAULT"
        }
        if let imageObject = object["image"] as? [String: Any] {
            image = SettingsBackgroundFields(dictionary: imageObject, defaultPreset: "amber")
        } else {
            image = SettingsBackgroundFields(preset: "amber")
        }
        let rawCards = object["cards"] as? [String: Any] ?? [:]
        let rawBoard = object["board"] as? [String: Any] ?? [:]
        var parsedCards: [String: Bool] = [:]
        for key in Self.cardOrder {
            if let value = rawCards[key] as? Bool {
                parsedCards[key] = value
            } else if let value = rawBoard[key] as? Bool {
                parsedCards[key] = value
            } else {
                parsedCards[key] = true
            }
        }
        cards = parsedCards
    }

    static func load() -> SettingsScreensaverPrefs {
        guard let raw = SettingsLocalStore.string(storageKey),
              let data = raw.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return SettingsScreensaverPrefs()
        }
        return SettingsScreensaverPrefs(dictionary: object)
    }

    var jsonString: String {
        let dict: [String: Any] = [
            "enabled": enabled,
            "idleMinutes": idleMinutes,
            "bg": bg,
            "image": image.dictionary,
            "cards": cards
        ]
        guard JSONSerialization.isValidJSONObject(dict),
              let data = try? JSONSerialization.data(withJSONObject: dict),
              let text = String(data: data, encoding: .utf8) else { return "{}" }
        return text
    }

    func save() {
        SettingsLocalStore.setString(jsonString, key: Self.storageKey)
    }
}

struct SettingsScreensaverCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var prefs = SettingsScreensaverPrefs.load()
    @State private var showPreview = false

    private var idleBinding: Binding<Int> {
        Binding(
            get: { prefs.idleMinutes },
            set: { prefs.idleMinutes = min(30, max(1, $0)) }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "屏保") {
            VStack(alignment: .leading, spacing: 14) {
                SettingsTipText(text: "长时间不碰屏幕时自动全屏展示:背景可选纯黑(防烧屏)、天气图或自己的照片,再叠加需要的卡片。轻点任意处即可回到原来的页面。")

                HStack(spacing: 10) {
                    Toggle("", isOn: $prefs.enabled)
                        .labelsHidden()
                        .tint(palette.brand)
                    Text("开启屏保")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                }
                SettingsTipText(text: "关闭后不会再自动进入屏保。")

                VStack(alignment: .leading, spacing: 6) {
                    SettingsFormLabel(text: "多久不动后进入")
                    HStack(spacing: 8) {
                        TextField("", value: idleBinding, format: .number)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.center)
                            .font(.subheadline)
                            .ihomyField(palette: palette)
                            .frame(width: 76)
                            .disabled(!prefs.enabled)
                            .opacity(prefs.enabled ? 1 : 0.5)
                        Text("分钟")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    }
                    SettingsTipText(text: "这段时间内没有任何触摸、按键或鼠标移动才会进入屏保。")
                }

                SettingsDashedDivider()

                VStack(alignment: .leading, spacing: 8) {
                    SettingsFormLabel(text: "背景")
                    SettingsSegmentedPicker(
                        options: [
                            ("默认", "DEFAULT"),
                            ("纯黑", "BLACK"),
                            ("天气图", "WEATHER"),
                            ("我的图片", "IMAGE")
                        ],
                        selection: $prefs.bg
                    )
                    .disabled(!prefs.enabled)
                    .opacity(prefs.enabled ? 1 : 0.5)
                    SettingsTipText(text: SettingsScreensaverPrefs.bgHint(prefs.bg))
                }

                if prefs.bg == "IMAGE" {
                    SettingsBackgroundPicker(
                        fields: $prefs.image,
                        showOpacity: true,
                        showPhoto: true,
                        customTile: false,
                        presetsLabel: "内置氛围"
                    )
                    .disabled(!prefs.enabled)
                    .opacity(prefs.enabled ? 1 : 0.5)
                }

                SettingsDashedDivider()

                VStack(alignment: .leading, spacing: 8) {
                    SettingsFormLabel(text: "信息卡片")
                    ForEach(SettingsScreensaverPrefs.cardOrder, id: \.self) { card in
                        SettingsCheckRow(
                            title: SettingsScreensaverPrefs.cardLabel(card),
                            isOn: cardBinding(card),
                            disabled: !prefs.enabled
                        )
                    }
                    SettingsTipText(text: "只显示勾选的卡片;没有内容的会自动隐藏,全部不勾就只剩背景。")
                }

                SettingsDashedDivider()

                Button {
                    prefs.save()
                    showPreview = true
                } label: {
                    Text("预览屏保")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))

                SettingsTipText(text: "立即全屏展示一次,轻点即可退出。")
                SettingsTipText(text: "仅在应用前台空闲时进入屏保。阅读、播放、通话、编辑和游戏时暂停计时，切到后台后重新计时。")
            }
        }
        .onChange(of: prefs) { _, newValue in
            newValue.save()
        }
        .fullScreenCover(isPresented: $showPreview) {
            SettingsScreensaverPreviewView(prefs: prefs)
        }
    }

    private func cardBinding(_ card: String) -> Binding<Bool> {
        Binding(
            get: { prefs.cards[card] ?? true },
            set: { value in
                var next = prefs.cards
                next[card] = value
                prefs.cards = next
            }
        )
    }
}

private struct SettingsScreensaverPreviewView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let prefs: SettingsScreensaverPrefs
    var automatic = false
    @State private var entered = Date()

    @State private var weather: WarmWeather?
    @State private var todos: [ScheduleItem] = []
    @State private var upcoming: [ScheduleItem] = []
    @State private var anniversaries: [AnniversaryItem] = []
    @State private var photos: [PhotoItem] = []
    @State private var loaded = false
    @State private var now = Date()
    @State private var timer = Timer.publish(every: 30, on: .main, in: .common).autoconnect()

    private var timeText: String {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: now)
        return String(format: "%02d:%02d", comps.hour ?? 0, comps.minute ?? 0)
    }

    private var dateText: String {
        let comps = Calendar.current.dateComponents([.month, .day], from: now)
        let weekday = Calendar.current.component(.weekday, from: now)
        let names = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"]
        let name = names.indices.contains(weekday - 1) ? names[weekday - 1] : ""
        return "\(comps.month ?? 1) 月 \(comps.day ?? 1) 日 \(name)"
    }

    private var isDark: Bool {
        prefs.bg == "BLACK" || prefs.bg == "WEATHER" || prefs.bg == "DEFAULT"
    }

    private var foreground: Color {
        isDark ? Color.white : env.theme.palette.text
    }

    private var secondaryForeground: Color {
        isDark ? Color.white.opacity(0.72) : env.theme.palette.textSecondary
    }

    private var cardBackground: Color {
        isDark ? Color.white.opacity(0.12) : env.theme.palette.card.opacity(0.9)
    }

    private var visibleCards: [String] {
        SettingsScreensaverPrefs.cardOrder.filter { prefs.cards[$0] ?? true }
    }

    private var phase: AutomaticDisplayRules.Phase {
        guard automatic, prefs.bg == "DEFAULT" else { return .day }
        return AutomaticDisplayRules.phase(entered: entered, now: now)
    }

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            background(palette: palette)
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Spacer()
                    Button("关闭") { dismiss() }
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(foreground)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(Color.white.opacity(0.16), in: Capsule())
                        .buttonStyle(.plain)
                }

                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if visibleCards.contains("clock") {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(timeText)
                                    .font(.system(size: 58, weight: .light, design: .rounded))
                                    .foregroundStyle(foreground)
                                    .monospacedDigit()
                                Text(dateText)
                                    .font(.system(size: 17, weight: .medium))
                                    .foregroundStyle(foreground)
                                if let weather {
                                    HStack(spacing: 8) {
                                        Image(systemName: weather.symbol)
                                            .font(.system(size: 22))
                                            .foregroundStyle(isDark ? Color(hex: 0xF3D8A8) : palette.brand)
                                        Text("\(weather.city ?? "") \(weather.tempText)° \(weather.text ?? "")")
                                            .font(.system(size: 15))
                                            .foregroundStyle(secondaryForeground)
                                    }
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        if visibleCards.contains("todo") && !todos.isEmpty {
                            screenCard(title: "今日待办") {
                                ForEach(Array(todos.prefix(5))) { item in
                                    HStack(spacing: 8) {
                                        Image(systemName: item.isDone ? "checkmark.circle.fill" : "circle")
                                            .foregroundStyle(isDark ? Color(hex: 0xBFD0A8) : palette.brand)
                                        Text(item.displayTitle)
                                            .font(.system(size: 14))
                                            .foregroundStyle(item.isDone ? secondaryForeground : foreground)
                                            .strikethrough(item.isDone)
                                        Spacer(minLength: 0)
                                        if let time = item.time, !time.isEmpty {
                                            Text(IhomyFormat.clock(time))
                                                .font(.system(size: 12))
                                                .foregroundStyle(secondaryForeground)
                                        }
                                    }
                                }
                            }
                        }

                        if visibleCards.contains("schedule") && !upcoming.isEmpty {
                            screenCard(title: "未来几天") {
                                ForEach(Array(upcoming.prefix(5))) { item in
                                    HStack(spacing: 8) {
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(item.displayTitle)
                                                .font(.system(size: 14))
                                                .foregroundStyle(foreground)
                                                .lineLimit(1)
                                            if let date = item.date, !date.isEmpty {
                                                Text(IhomyFormat.dayTitle(String(date.prefix(10))))
                                                    .font(.system(size: 11))
                                                    .foregroundStyle(secondaryForeground)
                                            }
                                        }
                                        Spacer(minLength: 0)
                                        if let time = item.time, !time.isEmpty {
                                            Text(IhomyFormat.clock(time))
                                                .font(.system(size: 12))
                                                .foregroundStyle(secondaryForeground)
                                        }
                                    }
                                }
                            }
                        }

                        if visibleCards.contains("anni") && !anniversaries.isEmpty {
                            screenCard(title: "纪念日") {
                                ForEach(Array(anniversaries.prefix(4))) { item in
                                    HStack(spacing: 8) {
                                        Image(systemName: "heart.fill")
                                            .font(.system(size: 11))
                                            .foregroundStyle(isDark ? Color(hex: 0xE8A994) : (palette.isWarm ? palette.accent : palette.brand))
                                        Text(item.name)
                                            .font(.system(size: 14))
                                            .foregroundStyle(foreground)
                                            .lineLimit(1)
                                        Spacer(minLength: 0)
                                        Text("\(item.month) 月 \(item.day) 日")
                                            .font(.system(size: 12))
                                            .foregroundStyle(secondaryForeground)
                                    }
                                }
                            }
                        }

                        if visibleCards.contains("photos") && !photos.isEmpty {
                            screenCard(title: "家庭照片") {
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 80), spacing: 8)], spacing: 8) {
                                    ForEach(Array(photos.prefix(6))) { photo in
                                        RemoteImage(path: photo.url)
                                            .frame(height: 76)
                                            .frame(maxWidth: .infinity)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    }
                                }
                            }
                        }
                    }
                    .padding(.bottom, 40)
                }

                Text("轻点任意处返回")
                    .font(.system(size: 12))
                    .foregroundStyle(secondaryForeground)
                    .frame(maxWidth: .infinity)
            }
            .padding(20)
            .opacity(phase == .day ? 1 : 0)
            .accessibilityHidden(phase != .day)
            Color.black.opacity(phase == .night ? 1 : (phase == .dim ? 0.65 : 0))
                .ignoresSafeArea()
                .allowsHitTesting(false)
        }
        .animation(.easeInOut(duration: 1.2), value: phase)
        .contentShape(Rectangle())
        .onTapGesture { dismiss() }
        .task(id: phase) {
            if phase == .day && !loaded { await load() }
        }
        .onReceive(timer) { date in
            now = date
        }
    }

    @ViewBuilder
    private func screenCard<Content: View>(title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(foreground)
            content()
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(cardBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    @ViewBuilder
    private func background(palette: ThemePalette) -> some View {
        switch prefs.bg {
        case "BLACK":
            Color.black.ignoresSafeArea()
        case "IMAGE":
            ZStack {
                if prefs.image.pick == "upload", !prefs.image.url.isEmpty, env.session.isLoggedIn {
                    RemoteImage(path: prefs.image.url, thumbnail: false)
                } else {
                    SettingsBackgroundSwatch(preset: prefs.image.preset)
                }
            }
            .opacity(prefs.image.opacity / 100)
            .ignoresSafeArea()
            .background(palette.background)
        case "WEATHER":
            ZStack {
                Color.black
                LinearGradient(
                    colors: [Color(hex: 0x1B2A44), Color(hex: 0x3B4F6B)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                Image(systemName: weatherSceneSymbol)
                    .font(.system(size: 160, weight: .thin))
                    .foregroundStyle(Color.white.opacity(0.12))
                    .offset(x: 80, y: -100)
            }
            .ignoresSafeArea()
        default:
            ZStack {
                LinearGradient(
                    colors: [Color(hex: 0x1A2338), Color(hex: 0x3A4660)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                RadialGradient(
                    colors: [Color(hex: 0xF0B47A, opacity: 0.36), .clear],
                    center: .init(x: 0.8, y: 0.12),
                    startRadius: 0,
                    endRadius: 300
                )
                Image(systemName: weatherSceneSymbol)
                    .font(.system(size: 170, weight: .thin))
                    .foregroundStyle(Color.white.opacity(0.1))
                    .offset(x: 90, y: -110)
            }
            .ignoresSafeArea()
        }
    }

    private var weatherSceneSymbol: String {
        weather?.symbol ?? "cloud.moon.fill"
    }

    private func load() async {
        let today = IhomyFormat.todayISO()
        async let weatherTask: WarmWeather? = try? await env.api.get("/public/weather")
        async let todoTask: [ScheduleItem]? = try? await env.api.get("/schedule/upcoming", query: [
            URLQueryItem(name: "days", value: "1")
        ])
        async let upcomingTask: [ScheduleItem]? = try? await env.api.get("/schedule/upcoming", query: [
            URLQueryItem(name: "days", value: "7")
        ])
        async let anniTask: [AnniversaryItem]? = try? await env.api.get("/anniversary/list")
        async let photoTask: [PhotoItem]? = try? await env.api.get("/photo/cascade", query: [
            URLQueryItem(name: "limit", value: "60")
        ])
        let weatherResult = await weatherTask
        let todoRaw = await todoTask
        let upcomingRaw = await upcomingTask
        let anniRaw = await anniTask
        let photoRaw = await photoTask
        let todoResult = todoRaw ?? []
        let upcomingResult = upcomingRaw ?? []
        let anniResult = anniRaw ?? []
        let photoResult = photoRaw ?? []

        weather = weatherResult
        todos = todoResult.filter { item in
            if let date = item.date, !date.isEmpty { return String(date.prefix(10)) == today }
            return item.kind == "PLAN_TASK" || item.days == 0
        }
        let future = upcomingResult.filter { item in
            if item.kind == "ANNIVERSARY" { return false }
            if let days = item.days { return days > 0 }
            if let date = item.date, !date.isEmpty {
                return String(date.prefix(10)) > today
            }
            return false
        }
        upcoming = future
        anniversaries = anniResult
        photos = photoResult
        loaded = true
    }
}

// MARK: - 显示模式(默认 / 老人 / 未成年)

struct SettingsDisplayModePinRecord: Codable, Equatable {
    let salt: String
    let hash: String
}

struct SettingsDisplayModeRecord: Equatable {
    var mode: String = "normal"
    var pin: SettingsDisplayModePinRecord?

    static let modeValues = ["normal", "elder", "child"]

    init(mode: String = "normal", pin: SettingsDisplayModePinRecord? = nil) {
        self.mode = mode
        self.pin = pin
    }

    init(rawString: String?) {
        guard let rawString, let data = rawString.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return
        }
        if let rawMode = object["mode"] as? String, Self.modeValues.contains(rawMode) {
            mode = rawMode
        }
        if let pinObject = object["pin"] as? [String: Any],
           let salt = pinObject["salt"] as? String,
           let hash = pinObject["hash"] as? String,
           !salt.isEmpty, !hash.isEmpty {
            pin = SettingsDisplayModePinRecord(salt: salt, hash: hash)
        }
    }

    var jsonString: String {
        var dict: [String: Any] = ["mode": mode]
        if let pin {
            dict["pin"] = ["salt": pin.salt, "hash": pin.hash]
        } else {
            dict["pin"] = NSNull()
        }
        guard JSONSerialization.isValidJSONObject(dict),
              let data = try? JSONSerialization.data(withJSONObject: dict),
              let text = String(data: data, encoding: .utf8) else { return "{}" }
        return text
    }
}

enum SettingsDisplayModeStore {
    static let legacyKey = "ihomy:display-mode:v1"
    static let prefix = "ihomy:display-mode:u"

    static func key(userId: Int64?) -> String {
        "\(prefix)\(userId.map { String($0) } ?? "guest"):v1"
    }

    static func read(userId: Int64?) -> SettingsDisplayModeRecord {
        let key = key(userId: userId)
        if let raw = SettingsLocalStore.string(key) {
            return SettingsDisplayModeRecord(rawString: raw)
        }
        // 旧版全局记录借给第一个绑定的账号,迁完即删(与 Web utils/displayMode.js 一致)。
        if let legacyRaw = SettingsLocalStore.string(legacyKey) {
            let legacy = SettingsDisplayModeRecord(rawString: legacyRaw)
            if legacy.mode != "normal" || legacy.pin != nil {
                write(legacy, userId: userId)
                SettingsLocalStore.remove([legacyKey])
            }
            return legacy
        }
        return SettingsDisplayModeRecord()
    }

    static func write(_ record: SettingsDisplayModeRecord, userId: Int64?) {
        let normalizedMode = SettingsDisplayModeRecord.modeValues.contains(record.mode) ? record.mode : "normal"
        let normalized = SettingsDisplayModeRecord(mode: normalizedMode, pin: record.pin)
        SettingsLocalStore.setString(normalized.jsonString, key: key(userId: userId))
    }

    static func isValidPin(_ pin: String) -> Bool {
        guard pin.count >= 4, pin.count <= 8 else { return false }
        return pin.allSatisfy { $0.isASCII && $0.isNumber }
    }

    static func makePinRecord(_ pin: String) -> SettingsDisplayModePinRecord? {
        guard isValidPin(pin), let salt = randomSalt() else { return nil }
        return SettingsDisplayModePinRecord(salt: salt, hash: hashPin(pin, salt: salt))
    }

    static func verify(pin: String, record: SettingsDisplayModeRecord) -> Bool {
        guard let saved = record.pin, !saved.salt.isEmpty, !saved.hash.isEmpty else { return true }
        let hashed = hashPin(pin, salt: saved.salt)
        if hashed == saved.hash { return true }
        // 兼容 Web 无 WebCrypto 时写入的 FNV-1a 退化哈希。
        return fallbackHash("\(saved.salt):\(pin)") == saved.hash
    }

    private static func randomSalt() -> String? {
        var bytes = [UInt8](repeating: 0, count: 16)
        let status = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        guard status == errSecSuccess else { return nil }
        return bytes.map { String(format: "%02x", $0) }.joined()
    }

    private static func hashPin(_ pin: String, salt: String) -> String {
        let text = "\(salt):\(pin)"
        let digest = SHA256.hash(data: Data(text.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    private static func fallbackHash(_ text: String) -> String {
        var h1: UInt32 = 0x811c9dc5
        var h2: UInt32 = 0x01000193
        for unit in text.utf16 {
            let c = UInt32(unit)
            h1 = (h1 ^ c) &* 0x01000193
            h2 = (h2 ^ c) &* 0x85ebca6b
        }
        return "f" + String(h1, radix: 16) + String(h2, radix: 16)
    }
}

private struct SettingsMemberOption: Identifiable, Equatable {
    let id: Int64
    let name: String
}

private struct SettingsDisplayModeOption: Identifiable {
    let id: String
    let name: String
    let desc: String
}

struct SettingsDisplayModeCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var targetId: Int64?
    @State private var members: [SettingsMemberOption] = []
    @State private var targetRecord = SettingsDisplayModeRecord()
    @State private var exitPin = ""
    @State private var newPin = ""
    @State private var busy = false
    @State private var pinDialog = false
    @State private var errorText = ""
    @State private var pinMsg = ""

    private var myId: Int64? { env.session.user?.id }
    private var isOwner: Bool { env.session.isOwner }

    private var targetIsSelf: Bool {
        if targetId == nil { return true }
        return targetId == myId
    }

    private var resolvedTargetId: Int64? {
        targetIsSelf ? myId : targetId
    }

    private var targetName: String {
        if targetIsSelf {
            let nickname = env.session.user?.nickname ?? ""
            let username = env.session.user?.username ?? ""
            return !nickname.isEmpty ? nickname : (!username.isEmpty ? username : "我")
        }
        if let found = members.first(where: { $0.id == targetId }) { return found.name }
        return "我"
    }

    private var options: [SettingsDisplayModeOption] {
        [
            SettingsDisplayModeOption(id: "normal", name: "默认模式", desc: "完整功能与自由布局首页,适合日常使用。"),
            SettingsDisplayModeOption(id: "elder", name: "老人模式", desc: "更大字号与对比度，首页只留常用入口。"),
            SettingsDisplayModeOption(id: "child", name: "未成年模式", desc: "只保留内容与游戏页面，家长用密码退出。")
        ]
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "显示模式") {
            VStack(alignment: .leading, spacing: 14) {
                SettingsTipText(text: "设置只保存在这台设备上。")

                if isOwner {
                    VStack(alignment: .leading, spacing: 6) {
                        SettingsFormLabel(text: "为谁设置")
                        Menu {
                            ForEach(memberOptions) { option in
                                Button {
                                    targetId = option.id
                                } label: {
                                    if targetId == option.id {
                                        Label(option.name, systemImage: "checkmark")
                                    } else {
                                        Text(option.name)
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text(targetName)
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Spacer(minLength: 2)
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.system(size: 9, weight: .semibold))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .frame(maxWidth: 260, alignment: .leading)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        }
                        SettingsTipText(text: "家长可以为家庭里任一成员开启,普通成员只能给自己设置。")
                    }
                }

                VStack(alignment: .leading, spacing: 10) {
                    ForEach(options) { option in
                        let active = targetRecord.mode == option.id
                        Button {
                            onPick(option.id)
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 8) {
                                    ZStack {
                                        Circle()
                                            .strokeBorder(active ? (palette.isWarm ? palette.accent : palette.brand) : palette.textTertiary.opacity(0.55), lineWidth: 1.5)
                                            .frame(width: 16, height: 16)
                                        if active {
                                            Circle()
                                                .fill(palette.isWarm ? palette.accent : palette.brand)
                                                .frame(width: 8, height: 8)
                                        }
                                    }
                                    Text(option.name)
                                        .font(.system(size: 15, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                }
                                Text(option.desc)
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.textSecondary)
                                    .padding(.leading, 24)
                                    .multilineTextAlignment(.leading)
                            }
                            .padding(.vertical, 10)
                            .padding(.horizontal, 14)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(
                                active ? palette.cardSecondary : Color.clear,
                                in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(active ? (palette.isWarm ? palette.accent : palette.brand) : palette.border, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(active ? .isSelected : [])
                    }
                }

                if targetRecord.mode == "child" {
                    SettingsDashedDivider()
                    if targetIsSelf {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("退出未成年模式")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                            SettingsTipText(text: "输入家长设置的密码即可回到默认模式。")
                            HStack(spacing: 10) {
                                SecureField("4–8 位数字", text: Binding(
                                    get: { exitPin },
                                    set: { exitPin = String($0.filter { $0.isNumber }.prefix(8)) }
                                ))
                                .keyboardType(.numberPad)
                                .textContentType(.oneTimeCode)
                                .font(.subheadline)
                                .ihomyField(palette: palette)
                                .frame(maxWidth: 200)
                                Button {
                                    Task { await onExitChild() }
                                } label: {
                                    Text("退出")
                                }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                                .disabled(busy)
                            }
                            SettingsErrorText(text: errorText)
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("\(targetName) 已开启未成年模式。")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                            HStack(spacing: 8) {
                                Button {
                                    onDisableFor()
                                } label: {
                                    Text("关闭未成年模式")
                                }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                .disabled(busy)

                                Button {
                                    openPinDialog()
                                } label: {
                                    Text("重设退出密码")
                                }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                                .disabled(busy)
                            }
                        }
                    }
                }

                SettingsTipText(text: "退出密码只挡在这台设备上,不改变账号权限。")
            }
        }
        .task {
            await setup()
        }
        .onChange(of: targetId) { _, _ in
            targetRecord = SettingsDisplayModeStore.read(userId: resolvedTargetId)
            exitPin = ""
            errorText = ""
        }
        .sheet(isPresented: $pinDialog) {
            pinDialogView(palette: palette)
        }
    }

    private var memberOptions: [SettingsMemberOption] {
        if !members.isEmpty { return members }
        return [SettingsMemberOption(id: myId ?? 0, name: targetName)]
    }

    @ViewBuilder
    private func pinDialogView(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("设置退出密码")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Text("为 \(targetName) 设置 4–8 位数字退出密码,只有输对才能退出未成年模式。")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            if targetRecord.pin != nil {
                SettingsTipText(text: "已设置退出密码,重新设置会立即生效。")
            }
            SecureField("4–8 位数字", text: Binding(
                get: { newPin },
                set: { newPin = String($0.filter { $0.isNumber }.prefix(8)) }
            ))
            .keyboardType(.numberPad)
            .textContentType(.oneTimeCode)
            .font(.subheadline)
            .ihomyField(palette: palette)
            SettingsErrorText(text: pinMsg)
            HStack(spacing: 8) {
                Button("取消") { pinDialog = false }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Spacer(minLength: 0)
                Button {
                    Task { await onSavePin() }
                } label: {
                    if busy {
                        ProgressView().tint(palette.brandText)
                    } else {
                        Text("开启未成年模式")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(busy)
            }
        }
        .padding(20)
        .presentationDetents([.height(330)])
        .presentationDragIndicator(.visible)
        .onAppear {
            newPin = ""
            pinMsg = ""
        }
    }

    private func setup() async {
        if targetId == nil { targetId = myId }
        targetRecord = SettingsDisplayModeStore.read(userId: resolvedTargetId)
        guard isOwner else { return }
        do {
            let list: [MemberItem] = try await env.api.get("/member/list")
            var mapped = list.map { member in
                SettingsMemberOption(
                    id: member.id,
                    name: (member.nickname?.isEmpty == false ? member.nickname! : (member.username?.isEmpty == false ? member.username! : String(member.id)))
                )
            }
            if let myId, !mapped.contains(where: { $0.id == myId }) {
                let selfName = targetName
                mapped.append(SettingsMemberOption(id: myId, name: selfName))
            }
            members = mapped
        } catch {
            members = []
        }
    }

    private func onPick(_ value: String) {
        errorText = ""
        if value == "child" {
            if targetRecord.mode == "child" { return }
            openPinDialog()
            return
        }
        if targetRecord.mode == "child" && targetIsSelf {
            errorText = "输入家长设置的密码即可回到默认模式。"
            return
        }
        var next = SettingsDisplayModeStore.read(userId: resolvedTargetId)
        next.mode = value
        SettingsDisplayModeStore.write(next, userId: resolvedTargetId)
        targetRecord = next
        errorText = ""
    }

    private func openPinDialog() {
        newPin = ""
        pinMsg = ""
        pinDialog = true
    }

    private func onSavePin() async {
        guard SettingsDisplayModeStore.isValidPin(newPin) else {
            pinMsg = "请输入 4–8 位数字密码"
            return
        }
        busy = true
        defer { busy = false }
        guard let pinRecord = SettingsDisplayModeStore.makePinRecord(newPin) else {
            pinMsg = "密码设置失败,请重试"
            return
        }
        let next = SettingsDisplayModeRecord(mode: "child", pin: pinRecord)
        SettingsDisplayModeStore.write(next, userId: resolvedTargetId)
        targetRecord = next
        pinDialog = false
        env.showMobileToast("已开启未成年模式", style: .success)
    }

    private func onExitChild() async {
        guard SettingsDisplayModeStore.isValidPin(exitPin) else {
            errorText = "请输入 4–8 位数字密码"
            return
        }
        busy = true
        defer { busy = false }
        let current = SettingsDisplayModeStore.read(userId: myId)
        if SettingsDisplayModeStore.verify(pin: exitPin, record: current) {
            var next = current
            next.mode = "normal"
            SettingsDisplayModeStore.write(next, userId: myId)
            targetRecord = next
            exitPin = ""
            errorText = ""
            env.showMobileToast("已退出未成年模式", style: .success)
        } else {
            errorText = "密码不对,请再试一次"
        }
    }

    private func onDisableFor() {
        var next = SettingsDisplayModeStore.read(userId: resolvedTargetId)
        next.mode = "normal"
        SettingsDisplayModeStore.write(next, userId: resolvedTargetId)
        targetRecord = next
        env.showMobileToast("已关闭未成年模式", style: .success)
    }
}
