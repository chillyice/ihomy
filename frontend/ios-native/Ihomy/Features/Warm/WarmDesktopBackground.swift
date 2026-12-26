import SwiftUI
import Observation

/// 设置页和桌面共用。账号变更后读取该账号的本机值，再向 /user-pref 对齐。
@MainActor
@Observable
final class WarmBackgroundStore {
    private static let localKey = "ihomy:warm-bg:v1"
    private static let remoteKey = "home.warm.bg.v1"
    private var scope: Int?
    private var preference = SettingsWarmBg()
    @ObservationIgnored private let sync = WarmPrefSync()
    @ObservationIgnored private var touched = false
    @ObservationIgnored private var loading: Int?

    func value(in env: AppEnvironment) -> SettingsWarmBg {
        scope == env.session.sessionGeneration ? preference : SettingsWarmBg()
    }

    private func bind(_ env: AppEnvironment) {
        guard scope != env.session.sessionGeneration else { return }
        sync.environment = env
        scope = env.session.sessionGeneration
        touched = false
        preference = SettingsWarmBg(rawString: sync.readPref(Self.localKey))
    }

    func load(in env: AppEnvironment) async {
        guard env.session.isLoggedIn else { return }
        bind(env)
        let run = env.session.sessionGeneration
        guard loading != run, !touched else { return }
        loading = run
        defer { if loading == run { loading = nil } }
        let remote = await sync.syncPref(localKey: Self.localKey, serverKey: Self.remoteKey, env: env)
        guard scope == run, env.session.sessionGeneration == run, !touched, !Task.isCancelled else { return }
        preference = SettingsWarmBg(rawString: remote ?? sync.readPref(Self.localKey))
    }

    func set(_ value: SettingsWarmBg, in env: AppEnvironment) {
        bind(env)
        touched = true
        preference = value
        sync.writePref(localKey: Self.localKey, serverKey: Self.remoteKey, value: value.jsonString)
    }

    func flush() { sync.flushPref() }
}

struct WarmDesktopBackground: View {
    @Environment(AppEnvironment.self) private var env
    @State private var weather = WeatherBackgroundStore()

    var body: some View {
        let pref = env.warmBackground.value(in: env)
        let palette = env.theme.palette
        let photo = pref.image
        GeometryReader { proxy in
            ZStack {
                palette.background
                if pref.mode == "weather" {
                    if !weather.imageURL.isEmpty {
                        RemoteImage(path: weather.imageURL, thumbnail: false)
                            .opacity(0.30)
                    }
                } else if photo.pick == "upload", !photo.url.isEmpty, env.session.isLoggedIn {
                    RemoteImage(path: photo.url, thumbnail: false)
                        .opacity(photo.opacity / 100)
                } else {
                    SettingsBackgroundSwatch(preset: photo.preset)
                        .opacity(photo.opacity / 100)
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
            .clipped()
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task(id: env.session.sessionGeneration) { await env.warmBackground.load(in: env) }
        .task(id: "\(env.session.sessionGeneration):\(pref.mode)") {
            if pref.mode == "weather" {
                // 使用现有天气图与相册封面，切换桌面不重复请求生图。
                await weather.load(env: env, detail: nil)
            }
        }
    }
}
