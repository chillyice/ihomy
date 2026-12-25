import Foundation

/// 带登录态的接口层:附带 Bearer token,过期先续期,遇 401 续期后重放一次。
@MainActor
final class APIClient {
    private let http: HTTPClient
    private let session: SessionStore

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

    func post<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.post(path, query: query, body: body, token: token)
        }
    }

    func postVoid<B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws {
        let _: EmptyData = try await post(path, query: query, body: body)
    }

    func put<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.put(path, query: query, body: body, token: token)
        }
    }

    func putVoid<B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B) async throws {
        let _: EmptyData = try await put(path, query: query, body: body)
    }

    func delete<T: Decodable>(_ path: String, query: [URLQueryItem] = []) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.delete(path, query: query, token: token)
        }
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
        guard let sentToken = await session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            return try await http.rawData(url, token: sentToken)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await session.refreshAfterUnauthorized(sentToken: sentToken) else { throw error }
            return try await http.rawData(url, token: renewed)
        }
    }

    private func authorized<T>(_ operation: (String) async throws -> T) async throws -> T {
        guard let sentToken = await session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            return try await operation(sentToken)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await session.refreshAfterUnauthorized(sentToken: sentToken) else {
                throw error
            }
            return try await operation(renewed)
        }
    }
}
