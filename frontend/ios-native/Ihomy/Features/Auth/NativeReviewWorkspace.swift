import Foundation

private final class ReviewRedirectBlocker: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

/// One admission, one in-memory session. No default endpoint, disk, host bridge or background transfer.
struct NativeReviewConnection: Sendable {
    let origin: URL
    let network: URLSession
    let cycle: String

    private init(origin: URL, network: URLSession, cycle: String) {
        self.origin = origin
        self.network = network
        self.cycle = cycle
    }

    static func permits(_ method: String, _ path: String) -> Bool {
        switch (method, path) {
        case ("GET", "/api/auth/captcha"), ("POST", "/api/auth/login"),
             ("POST", "/api/auth/logout"), ("POST", "/api/auth/refresh"),
             ("GET", "/api/store/agreement"), ("POST", "/api/store/agreement"),
             ("GET", "/api/album/list"), ("GET", "/api/member/list"), ("GET", "/api/plan/list"), ("POST", "/api/plan"):
            return true
        default:
            let prefix = method == "GET" ? "/api/album/" : "/api/plan/"
            guard ["GET", "PUT"].contains(method), path.hasPrefix(prefix) else { return false }
            let suffix = String(path.dropFirst(prefix.count))
            guard let id = Int64(suffix) else { return false }
            return id > 0 && String(id) == suffix
        }
    }

    static func thumbnail(_ path: String, origin: URL) -> URL? {
        guard path.utf8.count < 512, path.hasPrefix("/files/"),
              path.range(of: #"^/files/([a-zA-Z0-9_-]+/)+[a-zA-Z0-9_-]+\.(jpg|jpeg|png|webp|heic)$"#,
                         options: [.regularExpression, .caseInsensitive]) != nil,
              !path.contains("\n"), !path.contains("\r"),
              var url = URLComponents(url: origin, resolvingAgainstBaseURL: false) else { return nil }
        url.path = path
        url.queryItems = [URLQueryItem(name: "thumb", value: "1")]
        return url.url
    }

    static func configuration() -> URLSessionConfiguration {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 20
        return config
    }

    static func validCycle(_ marker: String) -> Bool {
        marker.utf8.count == 43 && marker.range(
            of: #"^review/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"#,
            options: .regularExpression
        ) != nil
    }

    fileprivate func forLogout() -> Self {
        Self(origin: origin, network: URLSession(configuration: Self.configuration(),
             delegate: ReviewRedirectBlocker(), delegateQueue: nil), cycle: cycle)
    }

    static func open(_ origin: URL) async throws -> Self {
        guard DemoWorkspaceSite.configured() == origin,
              DemoWorkspaceSite.validated(origin.absoluteString) == origin,
              !AppConfig.isSameOrigin(origin) else { throw APIError.invalidURL }
        let network = URLSession(configuration: configuration(), delegate: ReviewRedirectBlocker(), delegateQueue: nil)
        do {
            let url = origin.appendingPathComponent("api/public/health")
            var request = URLRequest(url: url)
            request.setValue("probe", forHTTPHeaderField: "X-Ihomy-Review-Cycle")
            let (_, response) = try await network.data(for: request)
            try Task.checkCancellation()
            guard let http = response as? HTTPURLResponse, http.url == url, http.statusCode == 200,
                  let marker = http.value(forHTTPHeaderField: "X-Ihomy-Workspace"),
                  validCycle(marker) else { throw APIError.invalidURL }
            return Self(origin: origin, network: network, cycle: marker)
        } catch {
            network.invalidateAndCancel()
            throw error
        }
    }
}

@MainActor
final class NativeReviewWorkspace {
    struct Consent: Decodable {
        let userId: Int64
        let accepted: Bool
        let policy: AuthStorePolicy
    }

    private let connection: NativeReviewConnection
    private let session: SessionStore
    private let api: APIClient
    private var scope: String?
    private var closed = false
    private var ready = false

    init(_ connection: NativeReviewConnection) {
        let account = SessionStore(review: connection)
        self.connection = connection
        session = account
        api = APIClient(http: HTTPClient(review: connection), session: account)
    }

    func captcha() async throws -> CaptchaResponse {
        guard !closed, scope == nil else { throw CancellationError() }
        return try await session.fetchCaptcha()
    }

    func login(_ request: LoginRequest) async throws {
        guard !closed, scope == nil else { throw CancellationError() }
        let user = try await session.login(email: request.email, password: request.password,
                                           captchaId: request.captchaId, captchaCode: request.captchaCode)
        guard !closed, session.isLoggedIn, !session.isOps, (user?.id ?? 0) > 0,
              (user?.familyId ?? 0) > 0, !session.accessToken.isEmpty else { throw APIError.invalidURL }
        scope = session.familyScopeKey
    }

    private func checkScope() throws {
        try Task.checkCancellation()
        guard !closed, session.isLoggedIn, !session.isOps, scope == session.familyScopeKey else {
            throw CancellationError()
        }
    }

    func consent(accept version: String? = nil) async throws -> Consent {
        try checkScope()
        ready = false
        if let version {
            try await api.postVoid("/store/agreement", body: AgreementAcceptRequest(accepted: true, version: version))
            try checkScope()
        }
        let response: Consent = try await api.get("/store/agreement")
        try checkScope()
        guard response.userId == session.user?.id, AuthPolicyValidator.valid(response.policy) else {
            throw APIError.invalidURL
        }
        ready = response.accepted
        return response
    }

    func dashboard() async throws -> ([MemberItem], [PlanItem]) {
        try checkScope()
        guard ready else { throw CancellationError() }
        let members: [MemberItem] = try await api.get("/member/list")
        try checkScope()
        let plans: [PlanItem] = try await api.get("/plan/list")
        try checkScope()
        return (members, plans)
    }

    func albums() async throws -> [AlbumSummary] {
        try checkScope()
        guard ready else { throw CancellationError() }
        let values: [AlbumSummary] = try await api.get("/album/list")
        try checkScope()
        return values
    }

    func photos(in album: AlbumSummary) async throws -> [PhotoItem] {
        try checkScope()
        guard ready else { throw CancellationError() }
        let detail: AlbumDetailResponse = try await api.get("/album/\(album.id)")
        try checkScope()
        guard detail.album.id == album.id else { throw APIError.invalidURL }
        return detail.photos.filter { $0.albumId == album.id }
    }

    func preview(_ photo: PhotoItem) async throws -> Data {
        try checkScope()
        guard ready, let url = NativeReviewConnection.thumbnail(photo.url, origin: connection.origin),
              let access = try await session.accessTokenForRequest() else { throw APIError.invalidURL }
        try checkScope()
        var request = URLRequest(url: url)
        request.setValue(connection.cycle, forHTTPHeaderField: "X-Ihomy-Review-Cycle")
        request.setValue("Bearer \(access)", forHTTPHeaderField: "Authorization")
        let (bytes, response) = try await connection.network.bytes(for: request)
        defer { bytes.task.cancel() }
        guard let http = response as? HTTPURLResponse, http.statusCode == 200, http.url == url,
              http.value(forHTTPHeaderField: "X-Ihomy-Workspace") == connection.cycle,
              http.mimeType?.hasPrefix("image/") == true else { throw APIError.invalidURL }
        var data = Data()
        for try await byte in bytes {
            guard data.count < 2 * 1024 * 1024 else { throw APIError.invalidURL }
            data.append(byte)
        }
        try checkScope()
        return data
    }

    func save(_ item: PlanItem?) async throws {
        try checkScope()
        guard ready, item?.readOnly != true else { throw CancellationError() }
        let request = PlanRequest(title: item == nil ? "一起准备周末早餐" : nil, description: nil,
                                  targetDate: nil, calendar: item == nil ? "solar" : nil,
                                  status: item == nil ? nil : (item?.status == "ACTIVE" ? "DONE" : "ACTIVE"),
                                  remindTime: nil, lunarMonth: nil, lunarDay: nil, isLeap: nil)
        if let item {
            guard ["ACTIVE", "DONE"].contains(item.status) else { throw APIError.invalidURL }
            try await api.putVoid("/plan/\(item.id)", body: request)
        } else {
            try await api.postVoid("/plan", body: request)
        }
        try checkScope()
    }

    func close() {
        guard !closed else { return }
        closed = true
        ready = false
        scope = nil
        // Cancel outstanding work before best-effort revocation on the same origin and cycle.
        let access = session.accessToken
        let refresh = session.refreshToken
        session.clearLocalSession()
        connection.network.invalidateAndCancel()
        if !refresh.isEmpty {
            let http = HTTPClient(review: connection.forLogout())
            Task {
                defer { http.urlSession.finishTasksAndInvalidate() }
                try? await http.postVoid("/auth/logout", body: LogoutRequest(refreshToken: refresh), token: access)
            }
        }
    }
}
