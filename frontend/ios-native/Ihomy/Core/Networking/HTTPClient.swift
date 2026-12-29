import Foundation

/// 一次 multipart 上传里的文件部分。
struct MultipartFile: Sendable {
    let field: String
    let filename: String
    let mimeType: String
    let data: Data

    init(field: String, filename: String, mimeType: String, data: Data) {
        self.field = field
        self.filename = filename
        self.mimeType = mimeType
        self.data = data
    }
}

/// 不含登录态的 HTTP 传输层:统一拼接基址、JSON 编解码、解包 `{code,message,data}`。
struct HTTPClient: Sendable {
    let baseURL: URL
    let urlSession: URLSession
    let reviewCycle: String?

    init(review: NativeReviewConnection) {
        baseURL = review.origin.appendingPathComponent("api")
        urlSession = review.network
        reviewCycle = review.cycle
    }

    init(baseURL: URL = AppConfig.apiBaseURL, urlSession: URLSession? = nil) {
        self.baseURL = baseURL
        self.reviewCycle = nil
        if let urlSession {
            self.urlSession = urlSession
        } else {
            let configuration = URLSessionConfiguration.default
            configuration.timeoutIntervalForRequest = 20
            configuration.timeoutIntervalForResource = 300
            configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
            configuration.httpCookieAcceptPolicy = .always
            configuration.httpShouldSetCookies = true
            self.urlSession = URLSession(configuration: configuration, delegate: IhomyRedirectPolicy.shared, delegateQueue: nil)
        }
    }

    func get<T: Decodable>(_ path: String, query: [URLQueryItem] = [], token: String? = nil) async throws -> T {
        try await send(method: "GET", path: path, query: query, body: nil, token: token)
    }

    func post<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B,
                                          token: String? = nil, idempotencyKey: String? = nil) async throws -> T {
        try await send(method: "POST", path: path, query: query, body: try JSONEncoder().encode(body),
                       token: token, idempotencyKey: idempotencyKey)
    }

    func put<T: Decodable, B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B, token: String? = nil) async throws -> T {
        try await send(method: "PUT", path: path, query: query, body: try JSONEncoder().encode(body), token: token)
    }

    func postVoid<B: Encodable>(_ path: String, query: [URLQueryItem] = [], body: B, token: String? = nil) async throws {
        let _: EmptyData = try await post(path, query: query, body: body, token: token)
    }

    func delete<T: Decodable>(_ path: String, query: [URLQueryItem] = [], token: String? = nil) async throws -> T {
        try await send(method: "DELETE", path: path, query: query, body: nil, token: token)
    }

    func delete<T: Decodable, B: Encodable>(_ path: String, body: B, token: String? = nil) async throws -> T {
        try await send(method: "DELETE", path: path, body: try JSONEncoder().encode(body), token: token)
    }

    func deleteVoid(_ path: String, query: [URLQueryItem] = [], token: String? = nil) async throws {
        let _: EmptyData = try await delete(path, query: query, token: token)
    }

    /// multipart/form-data 提交(图片 / 文件上传)。
    func upload<T: Decodable>(
        _ path: String,
        query: [URLQueryItem] = [],
        method: String = "POST",
        fields: [String: String] = [:],
        files: [MultipartFile],
        token: String? = nil
    ) async throws -> T {
        if reviewCycle != nil {
            guard method == "POST", query.isEmpty, fields.isEmpty, files.count == 1,
                  let file = files.first, file.field == "files", file.filename == "review-sample.jpg",
                  file.mimeType == "image/jpeg", file.data.count <= 512 * 1024,
                  file.data.starts(with: [0xff, 0xd8]), path.hasSuffix("/photos") else {
                throw APIError.invalidURL
            }
        }
        let boundary = "ihomy-\(UUID().uuidString)"
        var body = Data()
        func append(_ text: String) {
            if let data = text.data(using: .utf8) { body.append(data) }
        }
        for (key, value) in fields.sorted(by: { $0.key < $1.key }) {
            append("--\(boundary)\r\n")
            append("Content-Disposition: form-data; name=\"\(key)\"\r\n\r\n")
            append(value)
            append("\r\n")
        }
        for file in files {
            append("--\(boundary)\r\n")
            append("Content-Disposition: form-data; name=\"\(file.field)\"; filename=\"\(file.filename)\"\r\n")
            append("Content-Type: \(file.mimeType)\r\n\r\n")
            body.append(file.data)
            append("\r\n")
        }
        append("--\(boundary)--\r\n")

        let request = try makeRequest(
            method: method,
            path: path,
            query: query,
            body: body,
            token: token,
            contentType: "multipart/form-data; boundary=\(boundary)"
        )
        return try await execute(request)
    }

    /// 二进制响应(如 `/store/export` 导出的 zip):2xx 直接返回字节,否则按信封取错误信息。
    func postRaw<B: Encodable>(_ path: String, body: B, token: String? = nil) async throws -> Data {
        guard reviewCycle == nil else { throw APIError.invalidURL }
        let request = try makeRequest(method: "POST", path: path, query: [], body: try JSONEncoder().encode(body), token: token)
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
        guard (200..<300).contains(http.statusCode) else {
            if let envelope = try? JSONDecoder().decode(APIEnvelope<EmptyData>.self, from: data), envelope.code != 0 {
                throw APIError.business(code: envelope.code, message: (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))")
            }
            throw APIError.http(status: http.statusCode, message: nil)
        }
        return data
    }

    /// 直接取原始字节(带鉴权的 `/files/**` 图片、封面等)。
    func rawData(_ url: URL, token: String? = nil) async throws -> Data {
        guard reviewCycle == nil else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.timeoutInterval = 30
        if let token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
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
        guard (200..<300).contains(http.statusCode) else {
            throw APIError.http(status: http.statusCode, message: nil)
        }
        return data
    }

    private func send<T: Decodable>(method: String, path: String, query: [URLQueryItem] = [],
                                    body: Data?, token: String?, idempotencyKey: String? = nil) async throws -> T {
        var request = try makeRequest(method: method, path: path, query: query, body: body, token: token)
        if let idempotencyKey { request.setValue(idempotencyKey, forHTTPHeaderField: "Idempotency-Key") }
        return try await execute(request)
    }

    /// 以固定大小的缓冲构建 multipart 文件，录制长视频时避免在内存中同时保留原片和请求体。
    func uploadFile<T: Decodable>(_ path: String, source: URL, filename: String, mimeType: String, token: String) async throws -> T {
        guard reviewCycle == nil else { throw APIError.invalidURL }
        let boundary = "ihomy-\(UUID().uuidString)"
        let body = FileManager.default.temporaryDirectory.appendingPathComponent(boundary)
        guard source.isFileURL, filename.rangeOfCharacter(from: .newlines) == nil,
              !filename.contains("\""), mimeType.rangeOfCharacter(from: .newlines) == nil,
              FileManager.default.createFile(atPath: body.path, contents: nil) else { throw APIError.invalidURL }
        defer { try? FileManager.default.removeItem(at: body) }
        do {
            let input = try FileHandle(forReadingFrom: source)
            defer { try? input.close() }
            let output = try FileHandle(forWritingTo: body)
            defer { try? output.close() }
            let header = "--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"\(filename)\"\r\nContent-Type: \(mimeType)\r\n\r\n"
            try output.write(contentsOf: Data(header.utf8))
            while let chunk = try input.read(upToCount: 256 * 1024), !chunk.isEmpty {
                try Task.checkCancellation()
                try output.write(contentsOf: chunk)
            }
            try output.write(contentsOf: Data("\r\n--\(boundary)--\r\n".utf8))
        }
        var request = try makeRequest(method: "POST", path: path, query: [], body: nil, token: token)
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        return try await execute(request, upload: body)
    }

    private func execute<T: Decodable>(_ request: URLRequest, upload: URL? = nil) async throws -> T {
        let data: Data
        let response: URLResponse
        do {
            if let upload {
                (data, response) = try await urlSession.upload(for: request, fromFile: upload)
            } else {
                (data, response) = try await urlSession.data(for: request)
            }
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }

        if let reviewCycle {
            guard http.url == request.url, http.value(forHTTPHeaderField: "X-Ihomy-Workspace") == reviewCycle else {
                urlSession.invalidateAndCancel()
                throw APIError.invalidURL
            }
        }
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

    private func makeRequest(
        method: String,
        path: String,
        query: [URLQueryItem],
        body: Data?,
        token: String?,
        contentType: String = "application/json"
    ) throws -> URLRequest {
        guard baseURL != IhomyEndpoint.blocked else { throw APIError.invalidURL }
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        guard var components = URLComponents(url: baseURL.appendingPathComponent(trimmed), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidURL
        }
        if !query.isEmpty { components.queryItems = query }
        guard let url = components.url else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = method
        if let reviewCycle {
            guard let target = request.url, DemoWorkspaceSite.accepts(target, origin: baseURL),
                  NativeReviewConnection.permits(method, target.path) else { throw APIError.invalidURL }
            request.setValue(reviewCycle, forHTTPHeaderField: "X-Ihomy-Review-Cycle")
        }
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.httpBody = body
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        if let token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        return request
    }
}
