import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// 只记受控类别和次数。错误对象、服务端文案、请求、账号和设备标识都不落盘。
@MainActor
@Observable
final class ClientDiagnostics {
    static let shared = ClientDiagnostics()
    enum Failure: String, CaseIterable {
        case transport = "网络连接"
        case authorization = "登录校验"
        case server = "接口响应"
        case decoding = "数据解析"
        case backup = "照片备份"
        case schedule = "日程同步"
        case update = "版本检查"
    }

    private let defaults: UserDefaults
    private static let key = "ihomy.diagnostics.counts"
    private(set) var counts: [String: Int]
    var total: Int { counts.values.reduce(0, +) }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let saved = defaults.dictionary(forKey: Self.key) ?? [:]
        var known = [String: Int]()
        for kind in Failure.allCases {
            if let value = saved[kind.rawValue] as? Int, (1...9999).contains(value) {
                known[kind.rawValue] = value
            }
        }
        counts = known
    }

    func record(_ kind: Failure) {
        counts[kind.rawValue] = min(9999, counts[kind.rawValue, default: 0] + 1)
        defaults.set(counts, forKey: Self.key)
    }

    func recordAPI(_ error: APIError) {
        if error.isUnauthorized {
            record(.authorization)
            return
        }
        switch error {
        case .transport, .invalidURL: record(.transport)
        case .decoding, .emptyData: record(.decoding)
        case .http: record(.server)
        case .business: break
        }
    }

    func clear() {
        counts = [:]
        defaults.removeObject(forKey: Self.key)
    }

    func report() -> String {
        var lines = [
            "ihomy iOS \(AppConfig.appVersion) (\(AppConfig.buildNumber))",
            "iOS \(UIDevice.current.systemVersion)",
            "后台刷新 \(UIApplication.shared.backgroundRefreshStatus == .available ? "可用" : "不可用")",
            "本机累计错误次数（单项最多 9999 次）"
        ]
        for kind in Failure.allCases {
            lines.append("\(kind.rawValue) \(counts[kind.rawValue, default: 0])")
        }
        return lines.joined(separator: "\n") + "\n"
    }
}

/// 通过系统文件选择器直接写到用户指定的位置，不创建共享目录副本。
struct DiagnosticsDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.plainText] }
    private let data: Data
    init(_ text: String = "") { data = Data(text.utf8) }
    init(configuration: ReadConfiguration) throws {
        guard let contents = configuration.file.regularFileContents else {
            throw CocoaError(.fileReadCorruptFile)
        }
        data = contents
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}
