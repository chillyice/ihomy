import Foundation

/// 构建期注入的配置(Info.plist ← Config/App.xcconfig)。
enum AppConfig {
    /// 后端 API 基址,默认 https://ihomy.top/api。
    static let apiBaseURL: URL = {
        let raw = (Bundle.main.object(forInfoDictionaryKey: "IHOMY_API_BASE") as? String ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let fallback = "https://ihomy.top/api"
        // xcconfig 里 // 会被当注释,若拼出 https:/host 或 https:///host 也在这里兜住。
        var normalized = raw
        if raw.hasPrefix("https:") {
            normalized = "https://" + String(raw.dropFirst("https:".count).drop(while: { $0 == "/" }))
        } else if raw.hasPrefix("http:") {
            normalized = "http://" + String(raw.dropFirst("http:".count).drop(while: { $0 == "/" }))
        }
        guard let url = URL(string: normalized.isEmpty ? fallback : normalized) else {
            fatalError("IHOMY_API_BASE 配置无效: \(raw)")
        }
        return url
    }()

    static let appGroupID: String = {
        let raw = Bundle.main.object(forInfoDictionaryKey: "IHOMY_APP_GROUP") as? String ?? ""
        return raw.isEmpty ? "group.top.ihomy.app" : raw
    }()

    static var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "—"
    }

    static var buildNumber: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "—"
    }
}
