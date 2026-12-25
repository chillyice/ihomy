import Foundation
import Observation

enum SessionState: Equatable {
    case booting
    case loggedOut
    case mustChangePassword
    case authenticated
}

/// 登录态与令牌生命周期:access 2h / refresh 7d,轮换后整体写回 Keychain。
/// 只有服务端明确返回 401 才清本地会话,网络失败保留登录态。
@MainActor
@Observable
final class SessionStore {
    var state: SessionState = .booting
    var user: AuthUser?
    var accessToken: String = ""
    var refreshToken: String = ""
    var isBusy = false
    var lastErrorMessage: String?

    private let http: HTTPClient
    private let storage: SessionStoring
    @ObservationIgnored private var refreshTask: Task<String, Error>?

    init(http: HTTPClient, storage: SessionStoring = KeychainStore.shared) {
        self.http = http
        self.storage = storage
    }

    var isLoggedIn: Bool { state == .authenticated }
    var isOwner: Bool { user?.role == "OWNER" }
    var isOps: Bool { user?.isOps == true }
    var mustChangePassword: Bool { user?.mustChangePassword == true }

    // MARK: - 启动恢复

    func bootstrap() {
        guard state == .booting else { return }
        guard let data = storage.read(), let stored = try? JSONDecoder().decode(StoredSession.self, from: data) else {
            clearLocalSession()
            return
        }
        let accessExpired = stored.accessToken.isEmpty || JWT.isExpired(stored.accessToken)
        let refreshExpired = stored.refreshToken.isEmpty || JWT.isExpired(stored.refreshToken)
        if accessExpired && refreshExpired {
            clearLocalSession()
            return
        }
        accessToken = stored.accessToken
        refreshToken = stored.refreshToken
        user = stored.user
        if user?.mustChangePassword == true {
            state = .mustChangePassword
        } else {
            state = .authenticated
        }
    }

    // MARK: - 登录 / 验证码

    func fetchCaptcha() async throws -> CaptchaResponse {
        try await http.get("/auth/captcha")
    }

    @discardableResult
    func login(email: String, password: String, captchaId: String, captchaCode: String) async throws -> AuthUser? {
        let request = LoginRequest(
            email: email.trimmingCharacters(in: .whitespacesAndNewlines),
            password: password,
            captchaId: captchaId,
            captchaCode: captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        let response: TokenResponse = try await http.post("/auth/login", body: request)
        apply(response)
        return user
    }

    // MARK: - 改密

    @discardableResult
    func changePassword(oldPassword: String, newPassword: String) async throws -> AuthUser? {
        let request = ChangePasswordRequest(oldPassword: oldPassword, newPassword: newPassword)
        let response: TokenResponse = try await http.put("/profile/password", body: request, token: accessToken)
        if response.user == nil, let current = user {
            user = AuthUser(
                id: current.id,
                username: current.username,
                nickname: current.nickname,
                avatar: current.avatar,
                role: current.role,
                familyId: current.familyId,
                presenceStatus: current.presenceStatus,
                mustChangePassword: false,
                isOps: current.isOps,
                permissions: current.permissions,
                bookLevel: current.bookLevel
            )
        }
        apply(response)
        return user
    }

    // MARK: - 登出

    func logout() async {
        let token = accessToken
        let refresh = refreshToken
        clearLocalSession()
        guard !refresh.isEmpty else { return }
        let body = LogoutRequest(refreshToken: refresh)
        _ = try? await http.postVoid("/auth/logout", body: body, token: token.isEmpty ? nil : token)
    }

    // MARK: - 令牌

    /// 发请求前调用:有效 access 直接用,过期则先续期。
    func validAccessToken() async -> String? {
        if !accessToken.isEmpty && !JWT.isExpired(accessToken) {
            return accessToken
        }
        if !refreshToken.isEmpty && !JWT.isExpired(refreshToken) {
            do {
                return try await refreshAccessToken()
            } catch {
                return nil
            }
        }
        if state != .booting {
            clearLocalSession()
        }
        return nil
    }

    /// 业务 401 后调用:别的请求已续期则复用新令牌,否则发起单飞续期。
    func refreshAfterUnauthorized(sentToken: String) async -> String? {
        if !accessToken.isEmpty && accessToken != sentToken && !JWT.isExpired(accessToken) {
            return accessToken
        }
        if !refreshToken.isEmpty && !JWT.isExpired(refreshToken) {
            return try? await refreshAccessToken()
        }
        return nil
    }

    /// 单飞续期:并发请求共享同一个刷新 Task。
    func refreshAccessToken() async throws -> String {
        if let existing = refreshTask {
            return try await existing.value
        }
        let task = Task { [weak self] () -> String in
            guard let self else { throw CancellationError() }
            return try await self.performRefresh()
        }
        refreshTask = task
        defer { refreshTask = nil }
        return try await task.value
    }

    private func performRefresh() async throws -> String {
        let currentRefresh = refreshToken
        guard !currentRefresh.isEmpty else {
            clearLocalSession()
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            let response: TokenResponse = try await http.post("/auth/refresh", body: RefreshRequest(refreshToken: currentRefresh))
            accessToken = response.accessToken
            if let rotated = response.refreshToken, !rotated.isEmpty {
                refreshToken = rotated
            }
            if let newUser = response.user {
                user = newUser
            }
            persistSession()
            return accessToken
        } catch let error as APIError where error.isUnauthorized {
            clearLocalSession()
            throw error
        }
    }

    // MARK: - 本地会话

    private func apply(_ response: TokenResponse) {
        accessToken = response.accessToken
        refreshToken = response.refreshToken ?? ""
        if let newUser = response.user {
            user = newUser
        }
        persistSession()
        state = (user?.mustChangePassword == true) ? .mustChangePassword : .authenticated
    }

    private func persistSession() {
        let stored = StoredSession(accessToken: accessToken, refreshToken: refreshToken, user: user)
        if let data = try? JSONEncoder().encode(stored) {
            storage.save(data)
        }
    }

    func clearLocalSession() {
        accessToken = ""
        refreshToken = ""
        user = nil
        storage.delete()
        state = .loggedOut
    }
}
