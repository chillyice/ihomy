import Foundation

/// 网络与业务错误。业务失败是 HTTP 200 + 非 0 业务码(登录失效为 401)。
enum APIError: LocalizedError, Equatable {
    case invalidURL
    case transport(String)
    case http(status: Int, message: String?)
    case business(code: Int, message: String)
    case decoding(String)
    case emptyData

    var errorDescription: String? {
        switch self {
        case .invalidURL:
            return "请求地址无效"
        case .transport(let message):
            return message
        case .http(_, let message):
            if let message, !message.isEmpty { return message }
            return "服务暂时不可用，请稍后重试"
        case .business(_, let message):
            return message
        case .decoding:
            return "数据解析失败"
        case .emptyData:
            return "服务未返回数据"
        }
    }

    var isUnauthorized: Bool {
        switch self {
        case .business(let code, _):
            return code == 401
        case .http(let status, _):
            return status == 401
        default:
            return false
        }
    }
}
