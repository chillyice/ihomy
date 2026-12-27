import Foundation

enum AuthInputRules {
    /// Java @Size 和浏览器的输入长度均按 UTF-16 计数。
    static func validNewPassword(_ value: String) -> Bool {
        (6...30).contains(value.utf16.count) &&
            !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    static var captchaPrompt: String {
        #if DEBUG
        if let host = AppConfig.apiBaseURL.host, ["127.0.0.1", "localhost", "::1"].contains(host) {
            return "输入右侧验证码（测试环境固定 qwer）"
        }
        #endif
        return "输入右侧验证码"
    }

    static func expiredResetLink(_ error: Error) -> Bool {
        guard let apiError = error as? APIError, case .business(1013, _) = apiError else { return false }
        return true
    }

    /// 仅在用户主动粘贴后解析，不读取系统剪贴板或展示原始链接。
    static func pastedResetToken(_ value: String, origin: URL) -> String? {
        let input = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !input.isEmpty, input.utf16.count <= 4096 else { return nil }
        if input.range(of: #"^[a-zA-Z0-9._~-]+$"#, options: .regularExpression) != nil {
            return input
        }
        guard let url = URLComponents(string: input),
              let target = url.url, AppConfig.isSameOrigin(target, origin: origin),
              url.path == "/reset-password", url.fragment == nil else { return nil }
        let tokens = (url.queryItems ?? []).filter { $0.name == "token" }
        guard tokens.count == 1, let token = tokens.first?.value,
              token.range(of: #"^[a-zA-Z0-9._~-]+$"#, options: .regularExpression) != nil
        else { return nil }
        return token
    }
}
