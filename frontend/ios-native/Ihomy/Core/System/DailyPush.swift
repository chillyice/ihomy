import SwiftUI
import UserNotifications

/// Daily-only, opt-in. The review workspace has neither this coordinator nor its transport.
@MainActor
@Observable
final class DailyPush {
    static let shared = DailyPush()
    static var supported: Bool {
        #if IHOMY_DAILY_PUSH && !DEBUG
        return AppConfig.apiBaseURL.absoluteString == "https://ihomy.top/api" &&
            Bundle.main.bundleIdentifier == "top.ihomy.app"
        #else
        return false
        #endif
    }

    struct Preferences: Codable {
        var chat = false
        var family = false
        var quiet = true
        var enabled: Bool { chat || family }
    }

    private struct Device: Encodable {
        let installation: String
        let lease: String
        let revision: Int
        let token: String
        let chat: Bool
        let family: Bool
        let quiet: Bool
    }

    private(set) var preferences = Preferences()
    private(set) var status = ""
    private var scope = ""
    private var lease = ""
    private var confirmed = false
    private var epoch = 0
    @ObservationIgnored private weak var session: SessionStore?
    private let defaults = UserDefaults.standard
    private let prefix = "ihomy.daily.apns."

    private func identifier(_ key: String) -> String {
        if let value = defaults.string(forKey: prefix + key), UUID(uuidString: value) != nil { return value }
        let value = UUID().uuidString.lowercased()
        defaults.set(value, forKey: prefix + key)
        return value
    }

    private func request(token: String) -> Device {
        let revision = defaults.integer(forKey: prefix + "revision") + 1
        defaults.set(revision, forKey: prefix + "revision")
        return Device(installation: identifier("installation"), lease: lease, revision: revision,
                      token: token, chat: !token.isEmpty && preferences.chat,
                      family: !token.isEmpty && preferences.family, quiet: preferences.quiet)
    }

    private func current(_ account: SessionStore) -> Bool {
        Self.supported && account === session && !account.isReview && account.isLoggedIn &&
        account.accountGate.phase == .ready && scope == account.familyScopeKey && !scope.isEmpty
    }

    func synchronize(_ env: AppEnvironment) async {
        let account = env.session
        defaults.removeObject(forKey: "ihomy.push.deviceToken")
        guard Self.supported, !account.isReview else { return }
        guard account.isLoggedIn, account.accountGate.phase == .ready,
              (account.user?.id ?? 0) > 0, (account.user?.familyId ?? 0) > 0 else {
            if account === session { detach(account) }
            return
        }
        if let old = session, old !== account || scope != account.familyScopeKey {
            detach(old)
        }
        if scope != account.familyScopeKey {
            scope = account.familyScopeKey
            session = account
            confirmed = false
            lease = identifier("lease." + scope)
            preferences = defaults.data(forKey: prefix + scope).flatMap {
                try? JSONDecoder().decode(Preferences.self, from: $0)
            } ?? Preferences()
            status = ""
        }
        guard preferences.enabled else { return }
        let run = epoch
        let permission = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        guard current(account), epoch == run, preferences.enabled else { return }
        if permission == .authorized || permission == .provisional {
            env.registerForRemoteNotifications()
        } else {
            disable(account)
            status = "系统通知未授权，远程提醒已关闭。"
        }
    }

    func change(_ key: WritableKeyPath<Preferences, Bool>, to value: Bool, env: AppEnvironment) async {
        let account = env.session
        guard current(account) else { return }
        epoch += 1
        let run = epoch
        var next = preferences
        next[keyPath: key] = value
        if next.enabled && !preferences.enabled {
            let allowed = await env.requestNotificationPermission()
            guard current(account), run == epoch else { return }
            guard allowed else { status = "请先允许系统通知。"; return }
        }
        preferences = next
        defaults.set(try? JSONEncoder().encode(next), forKey: prefix + scope)
        if next.enabled {
            confirmed = false
            status = "正在更新本机订阅…"
            env.registerForRemoteNotifications()
        } else {
            disable(account)
        }
    }

    func registered(_ token: String) {
        guard let account = session, current(account), preferences.enabled, !token.isEmpty else { return }
        epoch += 1
        let run = epoch
        let body = request(token: token)
        Task {
            do {
                guard let auth = try await account.accessTokenForRequest(),
                      current(account), run == epoch else { return }
                let ok: Bool = try await HTTPClient().put("/notification/device", body: body, token: auth)
                guard current(account), run == epoch else { return }
                confirmed = ok
                status = ok ? "本机订阅已更新" : "未确认订阅，请重试。"
            } catch {
                if current(account) && run == epoch { status = "未确认订阅，请检查网络后重试。" }
            }
        }
    }

    func registrationFailed() {
        if preferences.enabled { status = "系统注册失败，请稍后重试。" }
    }

    private func revoke(_ account: SessionStore) {
        epoch += 1
        confirmed = false
        let body = request(token: "")
        let auth = account.accessToken
        UIApplication.shared.unregisterForRemoteNotifications()
        guard !auth.isEmpty else { return }
        let run = epoch
        Task {
            let ok: Bool? = try? await HTTPClient().put("/notification/device", body: body, token: auth)
            if run == epoch && current(account) {
                status = ok == true ? "已关闭" : "本机已关闭，服务端解绑待确认。"
            }
        }
    }

    private func disable(_ account: SessionStore) {
        preferences.chat = false
        preferences.family = false
        defaults.set(try? JSONEncoder().encode(preferences), forKey: prefix + scope)
        revoke(account)
        // 解绑请求已捕获旧标识。即使随即重新开启，旧通知也不能打开新订阅。
        defaults.removeObject(forKey: prefix + "lease." + scope)
        lease = identifier("lease." + scope)
    }

    func detach(_ account: SessionStore) {
        guard Self.supported, account === session, !account.isReview else { return }
        if preferences.enabled { revoke(account) }
        defaults.removeObject(forKey: prefix + "lease." + scope)
        epoch += 1
        session = nil
        scope = ""
        lease = ""
        preferences = Preferences()
        confirmed = false
        status = ""
    }

    func accepts(_ info: [AnyHashable: Any]) -> Bool {
        guard let account = session, current(account),
              [account.accessToken, account.refreshToken].contains(where: {
                  JWT.payload($0)?.exp != nil && !JWT.isExpired($0)
              }) else { return false }
        return Self.accepts(info, lease: lease, confirmed: confirmed, preferences: preferences)
    }

    static func accepts(_ info: [AnyHashable: Any], lease: String, confirmed: Bool, preferences: Preferences) -> Bool {
        guard confirmed, !lease.isEmpty, let marker = info["lease"] as? String, marker == lease else { return false }
        switch info["link"] as? String {
        case "/chat": return preferences.chat
        case "/notification": return preferences.family
        default: return false
        }
    }
}

struct DailyPushSettings: View {
    @Environment(AppEnvironment.self) private var env
    private var push: DailyPush { .shared }

    var body: some View {
        SettingsSectionCard(title: "本机远程提醒") {
            VStack(alignment: .leading, spacing: 10) {
                option("群聊与私聊", \.chat)
                option("家庭动态与纪念日", \.family)
                option("夜间免打扰（北京时间 22:00–08:00）", \.quiet)
                SettingsTipText(text: "仅当前家庭生效，锁屏不显示姓名和正文。私聊提醒跟随当前账号。")
                if !push.status.isEmpty { Text(push.status).font(.footnote).foregroundStyle(.secondary) }
                if push.preferences.enabled {
                    Button("刷新本机订阅") { Task { await push.synchronize(env) } }
                }
            }
        }
    }

    private func option(_ title: String, _ key: WritableKeyPath<DailyPush.Preferences, Bool>) -> some View {
        Toggle(title, isOn: Binding(get: { push.preferences[keyPath: key] }, set: { value in
            Task { await push.change(key, to: value, env: env) }
        }))
    }
}
