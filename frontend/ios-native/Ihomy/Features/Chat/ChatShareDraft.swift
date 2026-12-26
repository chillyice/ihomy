import Foundation

/// 页面间只传递一次性草稿。发送前仍需用户在聊天页确认，切换账号或家庭后草稿失效。
@MainActor
enum ChatShareDraft {
    private struct Draft {
        let session: ObjectIdentifier
        let generation: Int
        let card: ChatPendingCard
    }

    private static var queued: Draft?

    static func canShare(_ visibility: String?) -> Bool {
        visibility?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() != "PRIVATE"
    }

    @discardableResult
    static func prepare(_ item: ChatObjectItem, visibility: String? = nil, env: AppEnvironment) -> Bool {
        guard env.session.isLoggedIn, canShare(visibility), let payload = chatBuildCardPayload(item) else {
            env.showMobileToast("此内容无法分享到聊天", style: .warning)
            return false
        }
        let card = ChatPendingCard(msgType: ChatMsgType.card, content: item.title, payload: payload)
        queued = Draft(session: ObjectIdentifier(env.session), generation: env.session.sessionGeneration, card: card)
        env.router.pendingChatTarget = "share-\(card.id.uuidString)"
        env.router.open(.chat)
        return true
    }

    static func take(_ target: String, env: AppEnvironment) -> ChatPendingCard? {
        guard let draft = queued, target == "share-\(draft.card.id.uuidString)" else { return nil }
        queued = nil
        guard env.session.isLoggedIn, draft.session == ObjectIdentifier(env.session),
              draft.generation == env.session.sessionGeneration else { return nil }
        return draft.card
    }
}
