import SwiftUI
import LocalAuthentication

/// 开关按本机账号保存。解锁结果只驻留在当前进程，保险箱仍有自己的校验。
@MainActor
@Observable
final class DeviceAppLock {
    private let defaults: UserDefaults
    private var account: Int64?
    private var leftAt: Date?
    @ObservationIgnored private var context: LAContext?
    private(set) var enabled = false
    private(set) var protectedSections = Set<PrivateSection>()
    private(set) var pageRevision = 0
    private(set) var locked = false
    private(set) var authenticating = false
    private(set) var message: String?

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    private func key(_ user: Int64) -> String { "ihomy:appLock:\(user)" }

    func requiresLock(for user: Int64?) -> Bool {
        guard let user else { return false }
        return account == user ? locked : defaults.bool(forKey: key(user))
    }

    func bind(user: Int64?) {
        guard account != user else { return }
        cancel()
        account = user
        pageRevision += 1
        protectedSections = user.map { id in
            Set(PrivateSection.allCases.filter { defaults.bool(forKey: $0.key(for: id)) })
        } ?? []
        enabled = user.map { defaults.bool(forKey: key($0)) } ?? false
        locked = enabled
        leftAt = nil
        message = nil
    }

    func leave(at date: Date = Date()) {
        cancel()
        if enabled, leftAt == nil { leftAt = date }
    }

    nonisolated static func expired(after interval: TimeInterval) -> Bool {
        interval >= 300 || interval < 0
    }

    func resume(at date: Date = Date()) {
        defer { leftAt = nil }
        guard enabled, let leftAt else { return }
        let interval = date.timeIntervalSince(leftAt)
        if Self.expired(after: interval) { locked = true }
    }

    func configure(_ value: Bool) async {
        guard let user = account, !locked, value != enabled,
              await verify("确认更改 ihomy 应用锁"), user == account else { return }
        defaults.set(value, forKey: key(user))
        enabled = value
    }

    func protects(_ section: PrivateSection, user: Int64?) -> Bool {
        guard let user else { return false }
        return account == user ? protectedSections.contains(section) : defaults.bool(forKey: section.key(for: user))
    }

    private func verifyPage(_ reason: String, session: SessionStore) async -> Bool {
        guard !session.isReview, session.isLoggedIn, let id = session.user?.id, id == account, !locked else { return false }
        let generation = session.sessionGeneration
        let scope = session.familyScopeKey
        guard await verify(reason) else { return false }
        return !Task.isCancelled && session.isLoggedIn && !session.isReview && !locked &&
            id == account && generation == session.sessionGeneration && scope == session.familyScopeKey
    }

    func confirmPage(_ section: PrivateSection, session: SessionStore) async -> Bool {
        guard protectedSections.contains(section) else { return false }
        return await verifyPage("解锁\(section.title)", session: session)
    }

    func configurePage(_ section: PrivateSection, enabled value: Bool, session: SessionStore) async {
        guard let user = account, protectedSections.contains(section) != value,
              await verifyPage("确认更改\(section.title)保护", session: session) else { return }
        defaults.set(value, forKey: section.key(for: user))
        if value { protectedSections.insert(section) } else { protectedSections.remove(section) }
        pageRevision += 1
    }

    func confirmExport(user: Int64?) async -> Bool {
        guard let user, account == user, !locked else { return false }
        if !enabled { return true }
        let verified = await verify("确认将这条家庭提醒复制到系统提醒事项")
        return verified && account == user && !locked
    }

    func unlock() async {
        guard locked, await verify("解锁 ihomy") else { return }
        locked = false
    }

    private func cancel() {
        context?.invalidate()
        context = nil
        authenticating = false
    }

    private func verify(_ reason: String) async -> Bool {
        guard !authenticating else { return false }
        let request = LAContext()
        guard request.canEvaluatePolicy(.deviceOwnerAuthentication, error: nil) else {
            message = "请先在系统设置中启用设备密码。"
            return false
        }
        message = nil
        context = request
        authenticating = true
        let success = (try? await request.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)) == true
        guard context === request else { return false }
        context = nil
        authenticating = false
        if !success { message = "未完成身份验证，请重试。" }
        return success
    }
}

struct DeviceLockView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase

    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: "lock.fill").font(.largeTitle).foregroundStyle(env.theme.palette.brand)
            Text("ihomy 已锁定").font(.headline)
            if let message = env.appLock.message {
                Text(message).font(.footnote).foregroundStyle(env.theme.palette.textSecondary)
            }
            Button("验证身份") { Task { await env.appLock.unlock() } }
                .buttonStyle(.borderedProminent)
                .disabled(env.appLock.authenticating)
            Button("退出登录") { Task { await env.session.logout() } }
        }
        .padding()
        .task(id: phase) {
            guard phase == .active, env.appLock.message == nil else { return }
            env.appLock.bind(user: env.session.user?.id)
            await env.appLock.unlock()
        }
    }
}
