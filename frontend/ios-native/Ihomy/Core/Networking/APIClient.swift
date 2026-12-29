import Foundation

/// 带登录态的接口层:附带 Bearer token,过期先续期,遇 401 续期后重放一次。
@MainActor
final class APIClient {
    private let http: HTTPClient
    private let session: SessionStore
    private var beforeSend: (@MainActor () throws -> Void)?

    /// 操作窗口可能在异步续期时关闭。只给本次调用附加检查，不改变共享客户端。
    func checkingBeforeSend(_ check: @escaping @MainActor () throws -> Void) -> APIClient {
        let client = APIClient(http: http, session: session)
        client.beforeSend = check
        return client
    }

    // 注入的隔离 HTTP 环境不能把演示令牌带到线上 WebSocket。
    var usesSiteOrigin: Bool { AppConfig.isSameOrigin(http.baseURL) }

    init(http: HTTPClient, session: SessionStore) {
        self.http = http
        self.session = session
    }

    func get<T: Decodable>(_ path: String, query: [URLQueryItem] = []) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.get(path, query: query, token: token)
        }
    }

    func post<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B,
                                          idempotencyKey: String? = nil) async throws -> T {
        let http = self.http
        let generation = session.sessionGeneration
        let result: T = try await authorized { token in
            try await http.post(path, query: query, body: body, token: token, idempotencyKey: idempotencyKey)
        }
        if !session.isReview && generation == session.sessionGeneration { LocalSchedules.shared.didWrite(path, session: session) }
        return result
    }

    func postVoid<B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws {
        let _: EmptyData = try await post(path, query: query, body: body)
    }

    func put<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws -> T {
        let http = self.http
        let generation = session.sessionGeneration
        let result: T = try await authorized { token in
            try await http.put(path, query: query, body: body, token: token)
        }
        if !session.isReview && generation == session.sessionGeneration { LocalSchedules.shared.didWrite(path, session: session) }
        return result
    }

    func putVoid<B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws {
        let _: EmptyData = try await put(path, query: query, body: body)
    }

    func delete<T: Decodable>(_ path: String, query: [URLQueryItem] = []) async throws -> T {
        let http = self.http
        let generation = session.sessionGeneration
        let result: T = try await authorized { token in
            try await http.delete(path, query: query, token: token)
        }
        if !session.isReview && generation == session.sessionGeneration { LocalSchedules.shared.didWrite(path, session: session) }
        return result
    }

    func deleteVoid<B: Encodable>(_ path: String, body: B) async throws {
        let http = self.http
        let generation = session.sessionGeneration
        let _: EmptyData = try await authorized { token in
            try await http.delete(path, body: body, token: token)
        }
        if !session.isReview && generation == session.sessionGeneration { LocalSchedules.shared.didWrite(path, session: session) }
    }

    func deleteVoid(_ path: String, query: [URLQueryItem] = []) async throws {
        let _: EmptyData = try await delete(path, query: query)
    }

    func upload<T: Decodable>(
        _ path: String,
        query: [URLQueryItem] = [],
        method: String = "POST",
        fields: [String: String] = [:],
        files: [MultipartFile]
    ) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.upload(path, query: query, method: method, fields: fields, files: files, token: token)
        }
    }

    /// 大文件单独从磁盘上传，仍由统一的会话续期和家庭切换保护包裹。
    func uploadFile<T: Decodable>(_ path: String, source: URL, filename: String, mimeType: String) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.uploadFile(path, source: source, filename: filename, mimeType: mimeType, token: token)
        }
    }

    func uploadVoid(
        _ path: String,
        query: [URLQueryItem] = [],
        method: String = "POST",
        fields: [String: String] = [:],
        files: [MultipartFile]
    ) async throws {
        let _: EmptyData = try await upload(path, query: query, method: method, fields: fields, files: files)
    }

    /// 取二进制响应(如数据导出 zip);401 时续期重放一次。
    func postRaw<B: Encodable>(_ path: String, body: B) async throws -> Data {
        let http = self.http
        return try await authorized { token in
            try await http.postRaw(path, body: body, token: token)
        }
    }

    /// 用当前有效令牌取 `/files/**` 字节;401 时续期重放一次。
    func rawFileData(url: URL) async throws -> Data {
        let http = self.http
        return try await authorized { token in
            try await http.rawData(url, token: token)
        }
    }

    private func authorized<T>(_ operation: (String) async throws -> T) async throws -> T {
        guard session.accepts(http) else { throw APIError.invalidURL }
        let generation = session.sessionGeneration
        do {
            return try await performAuthorized(operation)
        } catch let error as APIError {
            guard generation == session.sessionGeneration else { throw CancellationError() }
            if !Task.isCancelled { session.accountGate.report(error) }
            if !session.isReview && !Task.isCancelled { ClientDiagnostics.shared.recordAPI(error) }
            throw error
        }
    }

    private func performAuthorized<T>(_ operation: (String) async throws -> T) async throws -> T {
        let generation = session.sessionGeneration
        guard let sentToken = try await session.accessTokenForRequest() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        guard generation == session.sessionGeneration else { throw CancellationError() }
        let result: T
        do {
            try beforeSend?()
            result = try await operation(sentToken)
        } catch let error as APIError where error.isUnauthorized {
            guard generation == session.sessionGeneration else { throw CancellationError() }
            guard let renewed = try await session.refreshForRequest(sentToken: sentToken) else {
                throw error
            }
            guard generation == session.sessionGeneration else { throw CancellationError() }
            try beforeSend?()
            result = try await operation(renewed)
        }
        // 覆盖普通 200 和 401 重放。旧家庭返回的 JSON 与文件都不能写入新家庭界面。
        guard generation == session.sessionGeneration else { throw CancellationError() }
        return result
    }
}
