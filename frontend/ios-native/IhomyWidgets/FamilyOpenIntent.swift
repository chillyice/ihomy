import AppIntents
import Foundation

@available(iOS 18.0, *)
enum FamilyControlTarget: String, AppEnum {
    case book, scan, timer

    static var typeDisplayRepresentation = TypeDisplayRepresentation(name: "家庭工具")
    static var caseDisplayRepresentations: [FamilyControlTarget: DisplayRepresentation] = [
        .book: "记一笔", .scan: "扫一扫", .timer: "厨房计时"
    ]
}

/// 同时属于应用与组件。只在主应用安装处理器，扩展不自行读取登录状态或处理家庭数据。
@available(iOS 18.0, *)
struct FamilyOpenIntent: OpenIntent {
    static var title: LocalizedStringResource = "打开家庭工具"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }
    @MainActor static var route: (@MainActor (FamilyControlTarget) async throws -> Void)?
    @Parameter(title: "工具") var target: FamilyControlTarget

    init() {}
    init(_ target: FamilyControlTarget) { self.target = target }

    @MainActor
    func perform() async throws -> some IntentResult {
        for _ in 0..<20 {
            try Task.checkCancellation()
            if let route = Self.route {
                try await route(target)
                return .result()
            }
            try await Task.sleep(for: .milliseconds(100))
        }
        throw CancellationError()
    }
}
