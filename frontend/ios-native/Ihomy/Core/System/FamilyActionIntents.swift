import AppIntents
import Foundation

struct AddFamilyShoppingIntent: AppIntent {
    static var title: LocalizedStringResource = "添加采购项"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }
    @Parameter(title: "采购内容", requestValueDialog: "准备买什么？")
    var item: String

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let env = try await FamilyShortcut.ready()
        let context = try FamilyActions(env)
        guard let text = FamilyActionInput.label(item) else { throw FamilyActions.Failure.invalidTitle }
        let family: FamilyInfo = try await context.api.get("/family")
        try context.verify()
        guard family.id == context.family else { throw FamilyActions.Failure.unavailable }
        let destination = (family.name ?? "家庭") + " #\(family.id)"
        try await requestConfirmation(result: .result(dialog: "将「\(text)」加入 \(destination) 的家庭购物清单？"))
        try context.verify()
        let created = try await context.add(text)
        try context.verify()
        env.router.open(.wish)
        let message = created ? "已加入家庭购物清单。" : "清单里已经有这一项。"
        return .result(dialog: "\(message)")
    }
}

struct TodayFamilyIntent: AppIntent {
    static var title: LocalizedStringResource = "查看今天的安排"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let env = try await FamilyShortcut.ready()
        let context = try FamilyActions(env)
        let items = try await context.today()
        try context.verify()
        let now = Date()
        let next = items.compactMap(LocalOccurrence.init).filter { !$0.allDay && $0.start > now }.map(\.start).min()
        let hint = next.map { "下一项在 \(IhomyL10n.hourMinute($0))。" } ?? ""
        env.handle(link: "/plan?date=\(IhomyDate.string(now))")
        // 不向 Siri 朗读日程标题、成员或私人记录。
        return .result(dialog: "今天还有 \(items.count) 项家庭安排。\(hint)")
    }
}

struct DraftBookIntent: AppIntent {
    static var title: LocalizedStringResource = "预填账目"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }
    @Parameter(title: "账目描述", requestValueDialog: "请说出用途和金额，例如午饭二十元。")
    var entry: String

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let env = try await FamilyShortcut.ready()
        let context = try FamilyActions(env)
        guard entry.utf16.count <= 200, let draft = BookVoiceDraft.parse(entry) else {
            return .result(dialog: "没有识别到有效金额，请带上金额和单位再试。")
        }
        let ticket = ShortcutBookDraft(scope: context.scope, generation: context.generation, draft: draft)
        env.shortcutBookDraft = ticket
        env.router.open(.bookAction(tab: nil, intent: ticket.id))
        return .result(dialog: "请在账本中核对家庭、账户与金额，确认后再保存。")
    }
}

/// 仅在内存传递，路由只含一次性随机标识。编辑器仍须通过原有账本授权和生物识别。
struct ShortcutBookDraft {
    let id = "shortcut-" + UUID().uuidString
    let issued = Date()
    let scope: String
    let generation: Int
    let draft: BookVoiceDraft

    @MainActor
    static func take(_ id: String, from env: AppEnvironment) -> BookVoiceDraft? {
        guard let pending = env.shortcutBookDraft, pending.id == id else { return nil }
        env.shortcutBookDraft = nil
        guard let context = try? FamilyActions(env), pending.scope == context.scope,
              pending.generation == context.generation,
              (0...120).contains(Date().timeIntervalSince(pending.issued)) else { return nil }
        return pending.draft
    }
}
