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

    func post<T: Decodable, B: Encodable>(_ path: String, body: B) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.post(path, body: body, token: token)
        }
    }

    func put<T: Decodable, B: Encodable>(_ path: String, body: B) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.put(path, body: body, token: token)
        }
    }

    func delete<T: Decodable>(_ path: String, query: [URLQueryItem] = []) async throws -> T {
        let http = self.http
        return try await authorized { token in
            try await http.delete(path, query: query, token: token)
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
