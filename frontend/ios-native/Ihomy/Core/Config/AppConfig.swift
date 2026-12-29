import Foundation

/// 构建期注入的配置(Info.plist ← Config/App.xcconfig)。
enum AppConfig {
    static let apiBaseURL = IhomyEndpoint.current
    static let appGroupID = IhomyEndpoint.groupID

    /// API 同源站点根地址(去掉 `/api`),Web 容器与 `/files/...` 都挂在它下面。
    static let serverOrigin: URL = {
        guard var components = URLComponents(url: apiBaseURL, resolvingAgainstBaseURL: false) else {
            return IhomyEndpoint.blocked.deletingLastPathComponent()
        }
        components.path = ""
        components.query = nil
        return components.url ?? IhomyEndpoint.blocked.deletingLastPathComponent()
    }()

    /// 凭证只随同源请求发送。自定义 Scheme 和仅主机名相同的 URL 都是外部地址。
    static func isSameOrigin(_ url: URL, origin: URL = serverOrigin) -> Bool {
        let target = url.absoluteURL
        guard target.user == nil, target.password == nil, let scheme = target.scheme?.lowercased(),
              scheme == "http" || scheme == "https", scheme == origin.scheme?.lowercased(),
              let host = target.host?.lowercased(), host == origin.host?.lowercased() else { return false }
        let defaultPort = scheme == "https" ? 443 : 80
        return (target.port ?? defaultPort) == (origin.port ?? defaultPort)
    }

    /// 站内产品安装包共用下载计数入口。文件名作为单个查询项编码，不能改变站点或路径。
    static func productDownloadURL(page: String, file: String) -> URL? {
        guard !file.isEmpty, ["app", "bit_pouch", "kada"].contains(page),
              var parts = URLComponents(url: apiBaseURL.appendingPathComponent("public/product/download"),
                                        resolvingAgainstBaseURL: false) else { return nil }
        parts.queryItems = [URLQueryItem(name: "page", value: page), URLQueryItem(name: "file", value: file)]
        // 表单式查询会把裸加号解析为空格。
        let encoded = parts.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        parts.percentEncodedQuery = encoded
        return parts.url
    }

    /// 站内 Web 页面地址:用于游戏 / 模拟器等 Web 运行时内容容器。
    static func webURL(_ path: String, query: [URLQueryItem] = []) -> URL? {
        var raw = path
        if !raw.hasPrefix("/") { raw = "/" + raw }
        guard !raw.hasPrefix("//"), let relative = URLComponents(string: raw),
              var components = URLComponents(url: serverOrigin, resolvingAgainstBaseURL: false) else {
            return nil
        }
        components.percentEncodedPath = relative.percentEncodedPath
        components.percentEncodedFragment = relative.percentEncodedFragment
        components.percentEncodedQuery = relative.percentEncodedQuery
        if !query.isEmpty {
            let replaced = Set(query.map { $0.name })
            components.queryItems = (relative.queryItems ?? []).filter { !replaced.contains($0.name) } + query
        }
        return components.url
    }

    /// 数据库里存的是 `/files/...` 相对路径,补全为服务端绝对地址;http(s) 原样返回。
    static func fileURL(_ path: String) -> URL? {
        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            guard let url = URL(string: path), IhomyRedirectPolicy.allows(from: serverOrigin, to: url) else { return nil }
            return url
        }
        guard path.hasPrefix("/"), !path.hasPrefix("//"), !path.contains("\\"),
              let url = URL(string: path, relativeTo: serverOrigin)?.absoluteURL, isSameOrigin(url) else { return nil }
        return url
    }

    static var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "—"
    }

    static var buildNumber: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "—"
    }
}
