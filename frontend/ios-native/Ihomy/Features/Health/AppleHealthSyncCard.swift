import SwiftUI
import HealthKit

struct AppleHealthSyncCard: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase
    @State private var enabled = false
    @State private var busy = false
    @State private var result = ""
    let tokens: [HealthTokenItem]
    let reload: () async -> Void

    private enum Action { case authorize, manual, enable, disable }

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Label("Apple 健康", systemImage: "heart.fill")
                    .font(.headline)
                if HKHealthStore.isHealthDataAvailable() {
                    Toggle("自动同步", isOn: Binding(get: { enabled }, set: { value in
                        perform(value ? .enable : .disable)
                    }))
                    .tint(palette.brand)
                    HStack(spacing: 10) {
                        Button("授权") { perform(.authorize) }.buttonStyle(.bordered)
                        Button("立即同步") { perform(.manual) }.buttonStyle(.borderedProminent)
                        if busy { ProgressView() }
                    }
                    .tint(palette.brand)
                    if !result.isEmpty {
                        Text(result).font(.caption).foregroundStyle(palette.textSecondary)
                    }
                } else {
                    Text("设备不支持").font(.caption)
                }
            }
            .font(.subheadline)
            .foregroundStyle(palette.text)
            .disabled(busy)
        }
        .task(id: "\(phase == .active):\(env.session.user?.id ?? 0):\(tokens.filter { $0.revoked == true }.map { $0.id })") {
            guard phase == .active, !busy, let id = env.session.user?.id else { return }
            let owner = String(id)
            await update(owner)
            while !busy && !Task.isCancelled {
                guard let status = try? await IhomyHealthSync.shared.status(owner), status["syncing"] as? Bool == true else { break }
                try? await Task.sleep(for: .seconds(1))
                if !busy { await update(owner) }
            }
        }
    }

    private func update(_ owner: String) async {
        let engine = IhomyHealthSync.shared
        guard let state = try? await engine.status(owner) else { return }
        enabled = state["auto"] as? Bool == true
        if let key = state["tokenId"] as? String,
           tokens.contains(where: { $0.revoked == true && String($0.id) == key }) {
            _ = try? await engine.clear(owner)
            enabled = false
        }
        result = Self.summary(state)
    }

    static func summary(_ state: [String: Any]) -> String {
        if state["syncing"] as? Bool == true { return "同步中…" }
        guard let at = state["at"] as? Double, at > 0 else { return "" }
        if state["ok"] as? Bool != true {
            return (state["requests"] as? Int ?? 0) > 0 ? "部分数据未同步" : "同步失败"
        }
        guard (state["requests"] as? Int ?? 0) > 0 else { return "暂无可读数据" }
        return "已同步 " + Date(timeIntervalSince1970: at / 1000).formatted(date: .abbreviated, time: .shortened)
    }

    private func perform(_ action: Action) {
        guard !busy, let id = env.session.user?.id, env.session.isLoggedIn else { return }
        let owner = String(id)
        let generation = env.session.sessionGeneration
        let engine = IhomyHealthSync.shared
        busy = true
        Task { @MainActor in
            defer { busy = false }
            @MainActor func current() -> Bool {
                env.session.user?.id == id && generation == env.session.sessionGeneration && env.session.isLoggedIn
            }
            do {
                guard current() else { return }
                let state = try await engine.status(owner)
                if action == .authorize || (action != .disable && state["requested"] as? Bool != true) {
                    try await engine.request(owner)
                }
                guard current() else { return }
                switch action {
                case .authorize:
                    break
                case .manual:
                    guard let token = await env.session.validAccessToken(), current() else { throw HealthFailure.login }
                    _ = try await engine.sync(owner, token: token, days: 7)
                case .enable:
                    guard state["auto"] as? Bool != true else { await update(owner); return }
                    let created: HealthTokenCreated = try await env.api.post("/health/token", body: HealthTokenRequest(name: "Apple 健康自动同步"))
                    guard current(), let key = created.id else { throw HealthFailure.login }
                    do {
                        try await engine.enable(owner, token: created.token ?? "", id: String(key))
                    } catch {
                        if current() { try? await env.api.deleteVoid("/health/token/\(key)") }
                        throw error
                    }
                    enabled = true
                    await engine.refreshIfNeeded(expectedOwner: owner)
                case .disable:
                    let previous = try await engine.clear(owner)
                    enabled = false
                    if let key = previous["tokenId"] as? String, !key.isEmpty, current() {
                        try await env.api.deleteVoid("/health/token/\(key)")
                    }
                }
                guard current() else { return }
                await update(owner)
                if action != .authorize { await reload() }
            } catch {
                guard current() else { return }
                await update(owner)
                if action == .disable && !enabled { result = "已关闭，令牌未撤销"; return }
                switch HealthFailure.classify(error) {
                case .busy: result = "同步中…"
                case .permission: result = "请先授权"
                case .entitlement, .unsupported, .unavailable: result = "Apple 健康不可用"
                case .login: result = "请重新登录"
                case .network: result = "网络连接失败"
                case .failed: result = "操作失败"
                }
            }
        }
    }
}
