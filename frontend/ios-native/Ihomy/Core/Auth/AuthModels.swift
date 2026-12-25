import Foundation

struct AuthUser: Codable, Equatable, Sendable {
    let id: Int64?
    let username: String?
    let nickname: String?
    let avatar: String?
    let role: String?
    let familyId: Int64?
    let presenceStatus: String?
    let mustChangePassword: Bool?
    let isOps: Bool?
    let permissions: [String]?
    let bookLevel: String?

    var displayName: String {
        if let nickname, !nickname.isEmpty { return nickname }
        if let username, !username.isEmpty { return username }
        return "家人"
    }

    var roleDisplayName: String {
        switch role {
        case "OWNER": return "家长"
        case "MEMBER": return "成员"
        case "CHILD": return "孩子"
        case "GUEST": return "访客"
        case "OPS": return "运维"
        default: return "成员"
        }
    }
}

struct StoredSession: Codable, Sendable {
    var accessToken: String
    var refreshToken: String
    var user: AuthUser?
}

struct LoginRequest: Encodable, Sendable {
    let email: String
    let password: String
    let captchaId: String
    let captchaCode: String
}

struct CaptchaResponse: Decodable, Equatable, Sendable {
    let captchaId: String
    let image: String
}

struct TokenResponse: Decodable, Sendable {
    let accessToken: String
    let refreshToken: String?
    let expiresIn: Int?
    let user: AuthUser?
    let shareToken: String?
}

struct RefreshRequest: Encodable, Sendable {
    let refreshToken: String
}

struct LogoutRequest: Encodable, Sendable {
    let refreshToken: String
}

struct ChangePasswordRequest: Encodable, Sendable {
    let oldPassword: String
    let newPassword: String
}
