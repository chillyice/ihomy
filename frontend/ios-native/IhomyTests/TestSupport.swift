import Foundation
@testable import Ihomy

final class MemorySessionStorage: SessionStoring {
    var data: Data?
    var saveCount = 0
    var deleteCount = 0

    func read() -> Data? { data }

    func save(_ data: Data) {
        self.data = data
        saveCount += 1
    }

    func delete() {
        data = nil
        deleteCount += 1
    }
}

final class StubURLProtocol: URLProtocol {
    struct Stub {
        let status: Int
        let body: Data
    }

    static var handler: ((URLRequest) throws -> Stub)?

    override class func canInit(with request: URLRequest) -> Bool { true }

    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let handler = Self.handler else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        do {
            let stub = try handler(request)
            guard let url = request.url else {
                client?.urlProtocol(self, didFailWithError: URLError(.badURL))
                return
            }
            let response = HTTPURLResponse(
                url: url,
                statusCode: stub.status,
                httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/json"]
            )!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: stub.body)
            client?.urlProtocolDidFinishLoading(self)
        } catch {
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}
}

func makeStubHTTPClient() -> HTTPClient {
    let configuration = URLSessionConfiguration.ephemeral
    configuration.protocolClasses = [StubURLProtocol.self]
    let session = URLSession(configuration: configuration)
    let baseURL = URL(string: "https://stub.invalid/api")!
    return HTTPClient(baseURL: baseURL, urlSession: session)
}

func stubJSON(_ json: String, status: Int = 200) -> StubURLProtocol.Stub {
    StubURLProtocol.Stub(status: status, body: Data(json.utf8))
}

func makeTestToken(expOffset: TimeInterval) -> String {
    func encode(_ text: String) -> String {
        Data(text.utf8).base64EncodedString()
            .replacingOccurrences(of: "=", with: "")
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
    }
    let exp = Int(Date().timeIntervalSince1970 + expOffset)
    let header = encode(#"{"alg":"HS256","typ":"JWT"}"#)
    let payload = encode("{\"exp\":\(exp)}")
    return "\(header).\(payload).sig"
}
