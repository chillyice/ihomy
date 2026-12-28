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
        case ("GET", "/api/store/profile"), ("GET", "/api/store/preview"),
             ("POST", "/api/store/deletion"), ("POST", "/api/store/actions"),
             ("GET", "/api/chat/history"), ("GET", "/api/chat/dm/history"),
             ("GET", "/api/auth/captcha"), ("POST", "/api/auth/login"),
             ("POST", "/api/auth/logout"), ("POST", "/api/auth/refresh"),
             ("GET", "/api/store/agreement"), ("POST", "/api/store/agreement"),
             ("GET", "/api/album/list"), ("GET", "/api/member/list"), ("GET", "/api/plan/list"), ("POST", "/api/plan"):
            return true
        default:
            if method == "POST", path.hasPrefix("/api/album/"), path.hasSuffix("/photos") {
                let key = String(path.dropFirst("/api/album/".count).dropLast("/photos".count))
                guard let id = Int64(key) else { return false }
                return id > 0 && String(id) == key
            }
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

    let chat = ReviewChat()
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
        chat.close()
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

    private func requireReady() throws {
        try checkScope()
        guard ready else { throw CancellationError() }
    }

    var displayName: String { session.user?.displayName ?? "" }

    func profile() async throws -> StoreProfile {
        try requireReady()
        let value: StoreProfile = try await api.get("/store/profile")
        try requireReady()
        guard value.userId == session.user?.id, value.familyId == session.user?.familyId,
              value.suspended != true else { throw APIError.invalidURL }
        return value
    }

    func impact() async throws -> StorePreview {
        try requireReady()
        let value: StorePreview = try await api.get("/store/preview")
        try requireReady()
        guard value.plan.allSatisfy({ $0.family == session.user?.familyId }),
              !value.version.isEmpty else { throw APIError.invalidURL }
        return value
    }

    func submitDeletion(_ plan: StorePreview, password: String, receipt: String) async throws {
        try requireReady()
        guard plan.reviewDisposable == true, !password.isEmpty,
              plan.plan.count == 1, plan.plan.first?.family == session.user?.familyId,
              plan.plan.first?.outcome == "LEAVE" else { throw APIError.invalidURL }
        try await api.postVoid("/store/deletion", body: StoreDeletionRequest(
            password: password, version: plan.version, receipt: receipt))
        try requireReady()
    }

    // Only check the bounded response. Never give a review archive to the daily share sheet.
    func checkExport(password: String) async throws -> Int {
        try requireReady()
        guard !password.isEmpty, let access = try await session.accessTokenForRequest() else { throw APIError.invalidURL }
        try requireReady()
        let url = connection.origin.appendingPathComponent("api/store/export")
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue(connection.cycle, forHTTPHeaderField: "X-Ihomy-Review-Cycle")
        request.setValue("Bearer \(access)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONEncoder().encode(StoreSecretRequest(password: password))
        let (bytes, response) = try await connection.network.bytes(for: request)
        defer { bytes.task.cancel() }
        guard let http = response as? HTTPURLResponse, http.url == url, http.statusCode == 200,
              http.mimeType == "application/zip",
              http.value(forHTTPHeaderField: "X-Ihomy-Workspace") == connection.cycle else { throw APIError.invalidURL }
        var archive = Data()
        for try await byte in bytes {
            guard archive.count < 8 * 1024 * 1024 else { throw APIError.invalidURL }
            archive.append(byte)
        }
        try requireReady()
        guard Self.hasArchiveEnvelope(archive) else { throw APIError.invalidURL }
        return archive.count
    }

    nonisolated static func hasArchiveEnvelope(_ data: Data) -> Bool {
        data.count >= 26 && data.starts(with: [80, 75, 3, 4])
            && data.suffix(22).starts(with: [80, 75, 5, 6]) && data.suffix(2).elementsEqual([0, 0])
    }

    func openChat(peer: Int64?, label: String) async throws {
        chat.close()
        try requireReady()
        guard let actor = session.user?.id, let family = session.user?.familyId,
              let access = try await session.accessTokenForRequest() else { throw APIError.invalidURL }
        try requireReady()
        try await chat.open(connection: connection, access: access, actor: actor, family: family,
                            peer: peer, label: label, history: { try await self.messages(peer: peer) },
                            current: { [weak self] in
            guard let self else { return false }
            return self.ready && !self.closed && self.scope == self.session.familyScopeKey
                && self.session.isLoggedIn && !self.session.isOps && self.session.accessToken == access
        })
    }

    private func messages(peer: Int64?) async throws -> [ChatMessage] {
        try requireReady()
        guard let actor = session.user?.id, let family = session.user?.familyId else { throw APIError.invalidURL }
        let rows: [ChatMessage]
        if let peer {
            guard peer > 0, peer != actor else { throw APIError.invalidURL }
            rows = try await api.get("/chat/dm/history", query: [URLQueryItem(name: "peerId", value: String(peer))])
        } else {
            rows = try await api.get("/chat/history", query: [URLQueryItem(name: "familyId", value: String(family))])
        }
        try requireReady()
        return rows.filter { row in
            if let peer {
                return (row.senderId == actor && row.recipientId == peer)
                    || (row.senderId == peer && row.recipientId == actor)
            }
            return row.familyId == family && row.recipientId == nil && row.dm == nil
        }
    }

    func protect(_ kind: String, peer: Int64, note: String) async throws {
        try requireReady()
        guard let actor = session.user?.id, let family = session.user?.familyId,
              actor != peer, peer > 0, CommunicationChoices.kinds.contains(kind),
              ["ON:\(actor):\(family)", "OFF:\(actor):\(family)"].contains(note) else { throw APIError.invalidURL }
        try await api.postVoid("/store/actions", body: StoreActionRequest(
            action: kind, target: peer, note: note, password: nil))
        try requireReady()
    }

    func report(_ message: ChatMessage, reason: String) async throws {
        try requireReady()
        guard let actor = session.user?.id, let family = session.user?.familyId,
              let sender = message.senderId, actor != sender, message.id > 0,
              ["ABUSE", "SPAM", "PRIVACY", "HARM"].contains(reason) else { throw APIError.invalidURL }
        let channel = message.recipientId == nil ? "ROOM" : "DM"
        let note = "\(reason):\(channel):\(message.id):\(actor):\(family)"
        try await api.postVoid("/store/actions", body: StoreActionRequest(
            action: "REPORT_MESSAGE", target: sender, note: note, password: nil))
        try requireReady()
    }

    func mayUpload(_ album: AlbumSummary) -> Bool {
        ready && !closed && album.id > 0 && album.canManage(user: session.user,
            isLoggedIn: session.isLoggedIn, isOwner: session.isOwner)
    }

    func uploadSample(_ data: Data, to album: AlbumSummary) async throws {
        try requireReady()
        guard mayUpload(album) else { throw APIError.invalidURL }
        let file = MultipartFile(field: "files", filename: "review-sample.jpg", mimeType: "image/jpeg", data: data)
        try await AlbumUploadReceipt.upload(file, albumId: album.id, api: api)
        try requireReady()
    }

    func close() {
        guard !closed else { return }
        chat.close()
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
