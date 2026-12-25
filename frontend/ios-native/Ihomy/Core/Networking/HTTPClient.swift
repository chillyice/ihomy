import Foundation

/// 不含登录态的 HTTP 传输层:统一拼接基址、JSON 编解码、解包 `{code,message,data}`。
struct HTTPClient: Sendable {
    let baseURL: URL
    let urlSession: URLSession

    init(baseURL: URL = AppConfig.apiBaseURL, urlSession: URLSession? = nil) {
        self.baseURL = baseURL
        if let urlSession {
            self.urlSession = urlSession
        } else {
            let configuration = URLSessionConfiguration.default
            configuration.timeoutIntervalForRequest = 20
            configuration.timeoutIntervalForResource = 60
            configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
            configuration.httpCookieAcceptPolicy = .always
            self.urlSession = URLSession(configuration: configuration)
        }
    }

    func get<T: Decodable>(_ path: String, query: [URLQueryItem] = [], token: String? = nil) async throws -> T {
        try await send(method: "GET", path: path, query: query, body: nil, token: token)
    }

    func post<T: Decodable, B: Encodable>(_ path: String, body: B, token: String? = nil) async throws -> T {
        try await send(method: "POST", path: path, body: try JSONEncoder().encode(body), token: token)
    }

    func put<T: Decodable, B: Encodable>(_ path: String, body: B, token: String? = nil) async throws -> T {
        try await send(method: "PUT", path: path, body: try JSONEncoder().encode(body), token: token)
    }

    func postVoid<B: Encodable>(_ path: String, body: B, token: String? = nil) async throws {
        let _: EmptyData = try await post(path, body: body, token: token)
    }

    func delete<T: Decodable>(_ path: String, query: [URLQueryItem] = [], token: String? = nil) async throws -> T {
        try await send(method: "DELETE", path: path, query: query, body: nil, token: token)
    }

    private func send<T: Decodable>(method: String, path: String, query: [URLQueryItem] = [], body: Data?, token: String?) async throws -> T {
        let request = try makeRequest(method: method, path: path, query: query, body: body, token: token)
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await urlSession.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }

        let decoder = JSONDecoder()
        if let envelope = try? decoder.decode(APIEnvelope<T>.self, from: data) {
            if envelope.code != 0 {
                let message = (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))"
                throw APIError.business(code: envelope.code, message: message)
            }
            if (200..<300).contains(http.statusCode) {
                return try unwrap(envelope.data)
            }
            throw APIError.http(status: http.statusCode, message: (envelope.message?.isEmpty == false) ? envelope.message : nil)
        }

        let bodyText = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
        if !(200..<300).contains(http.statusCode) {
            throw APIError.http(status: http.statusCode, message: (bodyText?.isEmpty == false) ? bodyText : nil)
        }
        throw APIError.decoding("无法解析服务端响应")
    }

    private func unwrap<T: Decodable>(_ data: T?) throws -> T {
        if let data { return data }
        if T.self == EmptyData.self { return EmptyData() as! T }
        throw APIError.emptyData
    }

    private func makeRequest(method: String, path: String, query: [URLQueryItem], body: Data?, token: String?) throws -> URLRequest {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        guard var components = URLComponents(url: baseURL.appendingPathComponent(trimmed), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidURL
        }
        if !query.isEmpty { components.queryItems = query }
        guard let url = components.url else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        if let token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        return request
    }
}
