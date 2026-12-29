import Foundation
import UIKit

/// 持有一次操作的会话。切家、重新登录、演示、协议失效或加锁时，旧入口不能复用新会话。
@MainActor
struct FamilyActions {
    let env: AppEnvironment
    let generation: Int
    let scope: String
    let family: Int64
    private let additionalCheck: (@MainActor () throws -> Void)?
    private static var adding = Set<String>()

    enum Failure: LocalizedError {
        case unavailable, outdated, invalidTitle, busy
        var errorDescription: String? {
            switch self {
            case .unavailable: return "请先打开 ihomy 并解锁日常家庭。"
            case .outdated: return "内容已变化，请刷新后重试。"
            case .invalidTitle: return "请填写 1 至 100 字的采购内容。"
            case .busy: return "这项采购正在添加，请稍后查看清单。"
            }
        }
    }

    init(_ env: AppEnvironment, additionalCheck: (@MainActor () throws -> Void)? = nil) throws {
        self.additionalCheck = additionalCheck
        self.env = env
        generation = env.session.sessionGeneration
        scope = env.session.familyScopeKey
        family = env.session.user?.familyId ?? 0
        try verify()
    }

    func verify() throws {
        let session = env.session
        guard !Task.isCancelled, !session.isReview, session.isLoggedIn,
              session.accountGate.phase == .ready, session.sessionGeneration == generation,
              session.familyScopeKey == scope, family > 0, (session.user?.id ?? 0) > 0,
              ["OWNER", "MEMBER", "CHILD"].contains(session.user?.role ?? ""),
              !env.appLock.requiresLock(for: session.user?.id),
              !env.appLock.enabled || UIApplication.shared.applicationState != .background
        else { throw Failure.unavailable }
        try additionalCheck?()
    }

    var api: APIClient {
        env.api.checkingBeforeSend { try verify() }
    }

    func today() async throws -> [ScheduleItem] {
        try verify()
        let day = IhomyDate.string(Date())
        let batch: LocalSchedules.Batch = try await api.get("/schedule/occurrences", query: [
            URLQueryItem(name: "from", value: day), URLQueryItem(name: "to", value: day)
        ])
        try verify()
        guard day == IhomyDate.string(Date()), batch.truncated != true else { throw Failure.outdated }
        var seen = Set<String>()
        return batch.items.filter { item in
            guard item.date == day, !item.isDone, !item.blocksWrite, item.isEditableKind,
                  item.sharedFrom == nil, let key = item.itemKey, !key.isEmpty else { return false }
            return seen.insert(key).inserted
        }.sorted { ($0.time ?? "", $0.id) < ($1.time ?? "", $1.id) }
    }

    func currentReminder(_ raw: String, expectedTitle: String? = nil) async throws -> ScheduleItem {
        let fresh = try await today()
        guard let key = FamilyReminderKey(raw, today: IhomyDate.string(Date())),
              let item = fresh.first(where: { $0.itemKey == raw && $0.kind == key.kind && $0.rawId == key.id }),
              expectedTitle == nil || item.displayTitle == expectedTitle else { throw Failure.outdated }
        return item
    }

    enum Start: Equatable { case allDay, timed(Date) }

    func complete(_ raw: String, expectedTitle: String? = nil, expectedStart: Start? = nil) async throws {
        let item = try await currentReminder(raw, expectedTitle: expectedTitle)
        try verify()
        if let expectedStart {
            guard let value = LocalOccurrence(item),
                  (value.allDay ? Start.allDay : .timed(value.start)) == expectedStart else { throw Failure.outdated }
        }
        guard let key = FamilyReminderKey(raw, today: IhomyDate.string(Date())) else { throw Failure.outdated }
        try await api.postVoid("/reminder/\(key.id)/toggle-done", query: [
            URLQueryItem(name: "date", value: key.day), URLQueryItem(name: "done", value: "true")
        ], body: [String: String]())
        try verify()
        IhomyNotify.remove(["ihomy.schedule.\(scope).\(raw)"])
        NotificationCenter.default.post(name: .familyQuickChange, object: scope)
    }

    func shopping() async throws -> [FamilyShoppingItem] {
        try verify()
        let items: [FamilyShoppingItem] = try await api.get("/wish/list")
        try verify()
        return items.filter { $0.available(in: family) }
    }

    /// 仅在本次操作中合并同名请求。响应丢失后重新读取清单，不自动补发写入。
    func add(_ text: String) async throws -> Bool {
        try verify()
        guard let title = FamilyActionInput.label(text) else { throw Failure.invalidTitle }
        let key = scope + ":" + title
        guard Self.adding.insert(key).inserted else { throw Failure.busy }
        defer { Self.adding.remove(key) }
        let items = try await shopping()
        guard !items.contains(where: { FamilyActionInput.label($0.title) == title }) else { return false }
        try verify()
        try await api.postVoid("/wish", body: WishRequest(title: title, category: "购物清单", visibility: "FAMILY"))
        try verify()
        NotificationCenter.default.post(name: .familyQuickChange, object: scope)
        return true
    }

    func purchase(id: Int64, title: String) async throws {
        try verify()
        guard id > 0, FamilyActionInput.label(title) != nil else { throw Failure.outdated }
        // 由服务端锁内确认标题、状态、归属及可见性。旧服务不可回退到普通编辑接口。
        try await api.putVoid("/wish/\(id)/purchase", body: ["title": title])
        try verify()
        NotificationCenter.default.post(name: .familyQuickChange, object: scope)
    }
}

extension Notification.Name {
    static let familyQuickChange = Notification.Name("ihomy.familyQuickChange")
}
