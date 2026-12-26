import Foundation
import Observation

/// 与 Web useAgreement 一样，以服务端协议记录为准。跨账号、跨家庭和过期响应全部丢弃。
@MainActor
@Observable
final class AccountGate {
    enum Phase { case checking, ready, offline, review, failed, restricted }

    private struct Response: Decodable {
        let userId: Int64
        let accepted: Bool
        let policy: AuthStorePolicy
    }

    private(set) var phase: Phase = .checking
    private(set) var policy: AuthStorePolicy?
    private(set) var saving = false
    private(set) var revision = 0
    private(set) var requested = false
    private(set) var requestID = 0

    func reset() {
        revision += 1
        phase = .checking
        requested = false
        saving = false
        policy = nil
    }

    func report(_ error: APIError) {
        guard case let .business(code, _) = error else { return }
        switch code {
        case 40322 where phase != .review && phase != .checking:
            reset()
            requested = true
            requestID += 1
        case 40321 where phase != .restricted:
            reset()
            phase = .restricted
        default:
            return
        }
    }

    /// 首次检查遇到断网时允许浏览离线页面。已知需要确认、已受限或账号不匹配时不能跳过。
    func reload(in env: AppEnvironment, allowOffline: Bool = false) async {
        guard env.session.isLoggedIn else { return }
        let restricted = phase == .restricted
        let canOpenOffline = allowOffline && (phase == .checking || phase == .offline)
        let account = env.session.user?.id
        revision += 1
        let run = revision
        if !allowOffline || phase != .offline { phase = .checking }
        policy = nil
        saving = false
        do {
            let value: Response = try await env.api.get("/store/agreement")
            guard run == revision, !Task.isCancelled else { return }
            guard value.userId > 0, (account == nil || value.userId == account),
                  AuthPolicyValidator.valid(value.policy) else {
                phase = .failed
                return
            }
            if value.accepted {
                if restricted {
                    let _: EmptyData = try await env.api.get("/auth/me")
                    guard run == revision, !Task.isCancelled else { return }
                }
                phase = .ready
                requested = false
            } else {
                policy = value.policy
                phase = .review
            }
        } catch {
            guard run == revision, !Task.isCancelled else { return }
            if restricted {
                phase = .restricted
            } else if canOpenOffline, let apiError = error as? APIError, case .transport = apiError {
                phase = .offline
            } else {
                phase = .failed
            }
        }
    }

    func accept(in env: AppEnvironment, checked: Bool, version: String) async {
        guard checked, !version.isEmpty, !saving, phase == .review,
              version == policy?.agreement?.version, env.session.isLoggedIn else { return }
        let run = revision
        saving = true
        defer { if run == revision { saving = false } }
        do {
            try await env.api.postVoid("/store/agreement", body: AgreementAcceptRequest(accepted: true, version: version))
            guard run == revision, !Task.isCancelled else { return }
            policy = nil
            phase = .ready
            requested = false
        } catch {
            // 版本可能已经改变，必须重新展示并由本人勾选。
            guard run == revision, !Task.isCancelled else { return }
            await reload(in: env)
        }
    }
}
