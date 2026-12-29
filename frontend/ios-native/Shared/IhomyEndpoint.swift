import Foundation

/// Shared by the app, widgets and share extension. No production default for missing settings.
enum IhomyEndpoint {
    static let blocked = URL(string: "https://unconfigured.invalid/api")!
    static let current: URL = {
        let bundle = Bundle.main
        return resolve(bundle.object(forInfoDictionaryKey: "IHOMY_API_BASE") as? String,
                       group: bundle.object(forInfoDictionaryKey: "IHOMY_APP_GROUP") as? String,
                       identifier: bundle.bundleIdentifier) ?? blocked
    }()

    static var groupID: String {
        guard current != blocked, let value = Bundle.main.object(forInfoDictionaryKey: "IHOMY_APP_GROUP") as? String,
              !value.isEmpty else { return "group.unconfigured.invalid" }
        return value
    }

    static func resolve(_ raw: String?, group: String?, identifier: String?) -> URL? {
        guard var value = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
              let group, !group.isEmpty, let identifier, !identifier.isEmpty else { return nil }
        // xcconfig may preserve only one slash. Never substitute a different host.
        for scheme in ["https", "http"] where value.hasPrefix(scheme + ":/") && !value.hasPrefix(scheme + "://") {
            value.insert("/", at: value.index(value.startIndex, offsetBy: scheme.count + 1))
        }
        guard var parts = URLComponents(string: value),
              let scheme = parts.scheme, ["https", "http"].contains(scheme),
              let host = parts.host?.lowercased(), !host.isEmpty, !host.hasSuffix("."),
              parts.user == nil, parts.password == nil, parts.query == nil, parts.fragment == nil,
              ["/api", "/api/"].contains(parts.percentEncodedPath) else { return nil }
        let review = host.hasPrefix("review.") || host.hasPrefix("review-")
        let reviewID = identifier == "top.ihomy.review" || identifier.hasPrefix("top.ihomy.review.")
        if review || reviewID || group == "group.top.ihomy.review" {
            guard reviewID, group == "group.top.ihomy.review", review, scheme == "https",
                  parts.port == nil,
                  host.range(of: #"^review(?:-[a-z0-9]{1,20})?\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$"#,
                             options: .regularExpression) != nil else { return nil }
        }
        parts.path = "/api"
        return parts.url
    }
}

/// Keep authenticated requests on the original origin during isolated rehearsals.
final class IhomyRedirectPolicy: NSObject, URLSessionTaskDelegate {
    static let shared = IhomyRedirectPolicy()

    static func allows(from source: URL, to target: URL) -> Bool {
        guard let host = source.host?.lowercased(), let next = target.host?.lowercased() else { return false }
        guard host != "unconfigured.invalid", next != "unconfigured.invalid" else { return false }
        let isolated = [host, next].contains { $0.hasPrefix("review.") || $0.hasPrefix("review-") }
        return !isolated || (host == next && ["https", "wss"].contains(source.scheme ?? "") && source.scheme == target.scheme
                             && (source.port ?? 443) == (target.port ?? 443))
    }

    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping @Sendable (URLRequest?) -> Void) {
        guard let from = response.url, let to = request.url, Self.allows(from: from, to: to) else {
            completionHandler(nil)
            return
        }
        completionHandler(request)
    }
}
