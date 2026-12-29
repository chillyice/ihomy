import AppIntents
import Foundation

/// A shortcut can open a screen, never submit a record or fetch a second session.
@MainActor
enum FamilyShortcut {
    static weak var environment: AppEnvironment?

    static func open(_ path: String) async throws {
        var pending: (session: SessionStore, generation: Int, scope: String)?
        for _ in 0..<20 {
            try Task.checkCancellation()
            if let env = environment, env.session.state != .booting {
                let session = env.session
                guard !session.isReview, session.isLoggedIn, (session.user?.familyId ?? 0) > 0,
                      !env.appLock.requiresLock(for: session.user?.id) else { break }
                if let bound = pending {
                    guard session === bound.session, session.sessionGeneration == bound.generation,
                          session.familyScopeKey == bound.scope else { break }
                } else {
                    pending = (session, session.sessionGeneration, session.familyScopeKey)
                }
                if session.accountGate.phase == .ready {
                    env.handle(link: path)
                    return
                }
                guard session.accountGate.phase == .checking else { break }
            }
            try await Task.sleep(nanoseconds: 100_000_000)
        }
        throw ShortcutUnavailable()
    }

    private struct ShortcutUnavailable: LocalizedError {
        var errorDescription: String? { "请先打开 ihomy 并解锁日常家庭，再使用快捷指令。" }
    }
}

struct FamilyRecordIntent: AppIntent {
    static var title: LocalizedStringResource = "记一笔"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    func perform() async throws -> some IntentResult {
        try await FamilyShortcut.open("/book?new=1")
        return .result()
    }
}

struct FamilyShoppingIntent: AppIntent {
    static var title: LocalizedStringResource = "购物清单"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    func perform() async throws -> some IntentResult {
        try await FamilyShortcut.open("/wish?shopping=1")
        return .result()
    }
}

struct FamilyReminderIntent: AppIntent {
    static var title: LocalizedStringResource = "家庭提醒"
    static var openAppWhenRun: Bool { true }
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    func perform() async throws -> some IntentResult {
        try await FamilyShortcut.open("/reminder")
        return .result()
    }
}

struct FamilyShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: FamilyRecordIntent(), phrases: ["用 \(.applicationName) 记一笔"],
                    shortTitle: "记一笔", systemImageName: "plus.circle")
        AppShortcut(intent: FamilyShoppingIntent(), phrases: ["用 \(.applicationName) 打开购物清单"],
                    shortTitle: "购物清单", systemImageName: "cart")
        AppShortcut(intent: FamilyReminderIntent(), phrases: ["用 \(.applicationName) 查看家庭提醒"],
                    shortTitle: "家庭提醒", systemImageName: "checklist")
    }
}
