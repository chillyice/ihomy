import Foundation

/// 会话消息角色与运行状态均与 Web/后端保持一致。
enum AssistantVoiceState: String, Equatable {
    case idle
    case starting
    case recording
    case transcribing
}

/// 助手动作卡状态(后端 `AssistantAction.status`)。
enum AssistantActionStatus: String, Equatable {
    case pending = "PENDING"
    case done = "DONE"
    case failed = "FAILED"
    case cancelled = "CANCELLED"
}

/// `/ai/assistant/status` 响应。
struct AssistantStatus: Decodable, Equatable {
    let enabled: Bool?
    let available: Bool?
    let model: String?
    let asrAvailable: Bool?
    let reason: String?

    var isEnabled: Bool { enabled == true }
    var isAvailable: Bool { available == true }
    var isAsrAvailable: Bool { asrAvailable == true }
}

/// `POST /ai/assistant/chat` 可选页面上下文(空白由服务端忽略,这里同样省略)。
struct AssistantPageContext: Codable, Equatable {
    let path: String
    let name: String

    init(path: String, name: String) {
        self.path = path
        self.name = name
    }

    /// 对齐 Web `AssistantConversation.vue`:`path.slice(0, 200)`、`name.slice(0, 80)`,空字段省略。
    func clamped() -> AssistantPageContext? {
        let trimmedPath = String(path.prefix(200))
        let trimmedName = String(name.prefix(80))
        guard !trimmedPath.isEmpty || !trimmedName.isEmpty else { return nil }
        return AssistantPageContext(path: trimmedPath, name: trimmedName)
    }
}

/// `GET /ai/assistant/conversation` 响应。
struct AssistantConversationResponse: Decodable {
    let conversationId: Int64?
    let messages: [AssistantMessage]
}

/// 会话消息。`id` 为后端雪花/主键 id;本地乐观 USER 消息使用本地序号。
struct AssistantMessage: Identifiable, Decodable {
    let id: Int64
    let role: String?
    let content: String?
    let createdAt: String?
    let toolRuns: [AssistantToolRun]?
    let notices: [String]?
    var pendingActions: [AssistantAction]?

    var isUser: Bool { role?.uppercased() == "USER" }
}

/// 后端动作卡视图(`AssistantService.cardView`),按 Web `Object.assign` 语义合并到消息内动作上。
struct AssistantAction: Identifiable, Decodable, Equatable {
    let id: Int64
    var toolName: String?
    var status: String?
    var preview: String?
    var error: String?
    var visibility: String?
    var result: OpsJSON?

    var isCreateDiary: Bool { toolName == "create_diary" }
    var isPending: Bool { status?.uppercased() == "PENDING" }

    /// 合并 `confirm/cancel` 返回的动作卡字段,只覆盖返回中存在的字段(对应 Web `Object.assign`)。
    mutating func apply(_ patch: AssistantActionPatch) {
        if let value = patch.toolName { toolName = value }
        if let value = patch.status { status = value }
        if let value = patch.preview { preview = value }
        if let value = patch.error { error = value }
        if let value = patch.visibility { visibility = value }
        if let value = patch.result {
            switch value {
            case .null: break
            default: result = value
            }
        }
    }
}

/// 动作卡更新补丁(与 `AssistantAction` 字段一致,但全部可选以便原位合并)。
struct AssistantActionPatch: Decodable {
    let id: Int64?
    let toolName: String?
    let status: String?
    let preview: String?
    let error: String?
    let visibility: String?
    let result: OpsJSON?
}

/// 消息中的工具调用轨迹(`toolRuns`)。
struct AssistantToolRun: Identifiable, Decodable {
    let name: String?
    let args: OpsJSON?
    let result: OpsJSON?

    var id: String {
        "\(name ?? "")|\(AssistantJSON.key(args))|\(AssistantJSON.key(result))"
    }
}

/// `POST /ai/assistant/chat` 响应。
struct AssistantChatResponse: Decodable {
    let conversationId: Int64?
    let messageId: Int64?
    let reply: String?
    let toolRuns: [AssistantToolRun]?
    let pendingActions: [AssistantAction]?
    let notices: [String]?
    let usage: AssistantUsage?
}

struct AssistantUsage: Decodable {
    let rounds: Int?
}

/// `POST /ai/assistant/actions/{id}/confirm` 请求体:`create_diary` 传 `visibility`,其余为 `{}`。
struct AssistantConfirmBody: Encodable {
    let visibility: String?
}

/// 待处理动作数量(`GET /ai/assistant/actions/pending` 响应 `{count}`)。
struct AssistantPendingResponse: Decodable {
    let count: Int?
}

/// `POST /ai/assistant/transcribe` 响应(后端直接返回 `ai.transcribe` 的 Map,至少含 `text`)。
struct AssistantTranscribeResponse: Decodable {
    let text: String?
}
