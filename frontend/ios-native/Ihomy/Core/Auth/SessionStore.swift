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
    func accepts(_ client: HTTPClient) -> Bool {
        if !isReview && client.reviewCycle == nil { return true }
        return isReview && http.reviewCycle == client.reviewCycle
            && http.baseURL == client.baseURL && http.urlSession === client.urlSession
    }

    private let storage: SessionStoring?
    var isReview: Bool { http.reviewCycle != nil }
    @ObservationIgnored private var refreshTask: Task<String, Error>?
    @ObservationIgnored private var previousAccessToken: String?
    private(set) var sessionGeneration = 0
    let accountGate = AccountGate()

    init(http: HTTPClient, storage: SessionStoring = KeychainStore.shared) {
        self.http = http
        self.storage = http.reviewCycle == nil ? storage : nil
    }

    init(review: NativeReviewConnection) {
        self.http = HTTPClient(review: review)
        self.storage = nil
    }

    var isLoggedIn: Bool { state == .authenticated }
    var isOwner: Bool { user?.role == "OWNER" }
    var isOps: Bool { user?.isOps == true }
    var mustChangePassword: Bool { user?.mustChangePassword == true }
    /// 当前账号 + 家庭标识,Web 容器按它决定是否重新注入令牌 / 重载页面。
    var familyScopeKey: String { "\(user?.familyId ?? 0):\(user?.id ?? 0)" }

    // MARK: - 启动恢复

    func bootstrap() {
        guard state == .booting else { return }
        guard let data = storage?.read(), let stored = try? JSONDecoder().decode(StoredSession.self, from: data) else {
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
        clearMismatchedWidgets()
    }

    // MARK: - 登录 / 验证码

    func fetchCaptcha() async throws -> CaptchaResponse {
        try await http.get("/auth/captcha")
    }

    @discardableResult
    func login(email: String, password: String, captchaId: String, captchaCode: String) async throws -> AuthUser? {
        let generation = sessionGeneration
        let request = LoginRequest(
            email: email.trimmingCharacters(in: .whitespacesAndNewlines),
            password: password,
            captchaId: captchaId,
            captchaCode: captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        let response: TokenResponse = try await http.post("/auth/login", body: request)
        guard generation == sessionGeneration else { throw CancellationError() }
        user = nil
        apply(response)
        return user
    }

    // MARK: - 改密

    @discardableResult
    func changePassword(oldPassword: String, newPassword: String) async throws -> AuthUser? {
        let generation = sessionGeneration
        let request = ChangePasswordRequest(oldPassword: oldPassword, newPassword: newPassword)
        let response: TokenResponse = try await http.put("/profile/password", body: request, token: accessToken)
        guard generation == sessionGeneration else { throw CancellationError() }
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
        try? await accessTokenForRequest()
    }

    /// 仅后台、媒体等可选调用把错误视为无令牌。业务请求需要知道断网或身份过期的区别。
    func accessTokenForRequest() async throws -> String? {
        if !accessToken.isEmpty && !JWT.isExpired(accessToken) {
            return accessToken
        }
        if !refreshToken.isEmpty && !JWT.isExpired(refreshToken) {
            return try await refreshAccessToken()
        }
        if state != .booting {
            clearLocalSession()
        }
        return nil
    }

    /// 业务 401 后调用:别的请求已续期则复用新令牌,否则发起单飞续期。
    func refreshAfterUnauthorized(sentToken: String) async -> String? {
        try? await refreshForRequest(sentToken: sentToken)
    }

    func refreshForRequest(sentToken: String) async throws -> String? {
        // 只有同一次登录、同一家庭的上轮请求可复用刚刚续期的令牌。
        guard sentToken == accessToken || sentToken == previousAccessToken else { return nil }
        if sentToken != accessToken && !accessToken.isEmpty && !JWT.isExpired(accessToken) {
            return accessToken
        }
        if !refreshToken.isEmpty && !JWT.isExpired(refreshToken) {
            return try await refreshAccessToken()
        }
        if sentToken == accessToken { clearLocalSession() }
        return nil
    }

    /// 单飞续期:并发请求共享同一个刷新 Task。
    func refreshAccessToken() async throws -> String {
        if let existing = refreshTask {
            return try await existing.value
        }
        let generation = sessionGeneration
        let task = Task { [weak self] () -> String in
            guard let self, generation == self.sessionGeneration else { throw CancellationError() }
            return try await self.performRefresh(generation: generation)
        }
        refreshTask = task
        defer {
            if generation == sessionGeneration { refreshTask = nil }
        }
        return try await task.value
    }

    private func performRefresh(generation: Int) async throws -> String {
        let currentRefresh = refreshToken
        guard !currentRefresh.isEmpty else {
            clearLocalSession()
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            let response: TokenResponse = try await http.post("/auth/refresh", body: RefreshRequest(refreshToken: currentRefresh))
            guard generation == sessionGeneration else { throw CancellationError() }
            let oldScope = familyScopeKey
            previousAccessToken = accessToken
            accessToken = response.accessToken
            if let rotated = response.refreshToken, !rotated.isEmpty {
                refreshToken = rotated
            }
            if let newUser = response.user {
                user = newUser
            }
            // 成员被移除时后端可切到备用家庭。保存新会话，终止旧家庭发出的请求。
            let changed = familyScopeKey != oldScope || mustChangePassword
            if changed {
                invalidatePendingRequests()
                resetFamilyTasks()
            }
            state = mustChangePassword ? .mustChangePassword : .authenticated
            persistSession()
            if changed { throw CancellationError() }
            return accessToken
        } catch let error as APIError where error.isUnauthorized {
            guard generation == sessionGeneration else { throw CancellationError() }
            clearLocalSession()
            throw error
        }
    }

    // MARK: - 本地会话

    private func invalidatePendingRequests() {
        if !isReview {
            DailyPush.shared.detach(self)
            LiveActivityController.endCall()
            #if IHOMY_WATCH
            FamilyWatchLink.shared.detach(self)
            #endif
            PhotoBackupManager.shared.detach()
        }
        sessionGeneration += 1
        accountGate.reset()
        previousAccessToken = nil
        refreshTask?.cancel()
        refreshTask = nil
    }

    private func apply(_ response: TokenResponse) {
        let oldScope = familyScopeKey
        invalidatePendingRequests()
        accessToken = response.accessToken
        refreshToken = response.refreshToken ?? ""
        if let newUser = response.user {
            user = newUser
        }
        if familyScopeKey != oldScope || mustChangePassword {
            resetFamilyTasks()
        }
        persistSession()
        state = (user?.mustChangePassword == true) ? .mustChangePassword : .authenticated
    }

    private func resetFamilyTasks() {
        guard !isReview else { return }
        KitchenCountdown.shared.reset()
        KitchenDishTasks.reset()
        LocalSchedules.shared.reset()
    }

    private func persistSession() {
        guard let storage, !isReview else { return }
        let stored = StoredSession(accessToken: accessToken, refreshToken: refreshToken, user: user)
        if let data = try? JSONEncoder().encode(stored) {
            storage.save(data)
        }
        clearMismatchedWidgets()
        if accountGate.phase == .ready { WidgetCredentials.synchronize(stored, http: http) }
    }

    private func clearMismatchedWidgets() {
        guard !isReview else { return }
        IhomyShareStore.bind(mustChangePassword || user?.id == nil ? "" : familyScopeKey)
        if mustChangePassword || IhomyPrefs.scope != familyScopeKey { WidgetCredentials.clear() }
    }

    func synchronizeWidgets() {
        guard !isReview, isLoggedIn, accountGate.phase == .ready else { return }
        let stored = StoredSession(accessToken: accessToken, refreshToken: refreshToken, user: user)
        WidgetCredentials.synchronize(stored, http: http)
    }

    func clearLocalSession() {
        invalidatePendingRequests()
        if !isReview { IhomyShareStore.bind("") }
        accessToken = ""
        refreshToken = ""
        user = nil
        storage?.delete()
        state = .loggedOut
        resetFamilyTasks()
        if !isReview { WidgetCredentials.clear() }
    }

    /// 切换家庭 / 资料更新后整体替换服务端重签的会话。
    func applySessionResponse(_ response: TokenResponse) {
        apply(response)
    }

    /// 个人资料修改后刷新 userInfo(保留令牌)。
    func updateUser(_ newUser: AuthUser) {
        user = newUser
        persistSession()
    }
}

/// 前台会话与后台任务共用签发入口。主凭证只用于申请卡片凭证，扩展仅读取 WIDGET。
@MainActor
enum WidgetCredentials {
    private struct Grant: Decodable {
        let refreshToken: String
    }

    private static var pending: Task<Void, Never>?

    static func clear() {
        pending?.cancel()
        pending = nil
        IhomyPrefs.clearToken()
        IhomyWidgetStore.reloadWidgets()
    }

    @discardableResult
    static func synchronize(_ stored: StoredSession?, http: HTTPClient) -> Task<Void, Never>? {
        pending?.cancel()
        pending = nil
        guard let stored, let user = stored.user, let id = user.id, let family = user.familyId,
              user.mustChangePassword != true,
              (!stored.accessToken.isEmpty && !JWT.isExpired(stored.accessToken)) ||
                (!stored.refreshToken.isEmpty && !JWT.isExpired(stored.refreshToken)) else {
            clear()
            return nil
        }
        let scope = "\(family):\(id)"
        let existing = IhomyPrefs.token
        if scope != IhomyPrefs.scope || existing.isEmpty {
            // 移除旧版写入共享偏好的 ACCESS、过期凭证及旧家庭卡片。
            clear()
        } else if IhomyTokenScope.matches(existing, type: "WIDGET", scope: scope, skew: 86400) {
            return nil
        }
        guard IhomyTokenScope.matches(stored.accessToken, type: "ACCESS", scope: scope) else { return nil }

        let task = Task {
            defer {
                if !Task.isCancelled { pending = nil }
            }
            do {
                let grant: Grant = try await http.post("/auth/widget-token", body: [String: String](), token: stored.accessToken)
                try Task.checkCancellation()
                guard IhomyTokenScope.matches(grant.refreshToken, type: "WIDGET", scope: scope) else {
                    clear()
                    return
                }
                IhomyPrefs.setWidgetToken(grant.refreshToken, scope: scope)
                await IhomyWidgetStore.syncAll()
            } catch let error as APIError where error.isUnauthorized {
                if !Task.isCancelled { clear() }
            } catch {
                // 弱网时保留同一家庭还有效的卡片，下一轮前后台同步再试。
            }
        }
        pending = task
        return task
    }
}
