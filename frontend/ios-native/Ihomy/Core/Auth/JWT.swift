import Foundation

/// 只读 JWT 载荷,用于发请求前预检 exp(不验签,鉴权仍由服务端完成)。
enum JWT {
    struct Payload: Decodable {
        let exp: TimeInterval?
    }

    static func payload(_ token: String) -> Payload? {
        let segments = token.split(separator: ".", omittingEmptySubsequences: false)
        guard segments.count >= 2 else { return nil }
        var base64 = String(segments[1])
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder > 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        guard let data = Data(base64Encoded: base64) else { return nil }
        return try? JSONDecoder().decode(Payload.self, from: data)
    }

    /// 默认带 30 秒提前量;无 exp 或无法解析返回 false,交给 401 流程处理。
    static func isExpired(_ token: String, skew: TimeInterval = 30) -> Bool {
        guard let exp = payload(token)?.exp else { return false }
        return exp <= Date().timeIntervalSince1970 + skew
    }
}
