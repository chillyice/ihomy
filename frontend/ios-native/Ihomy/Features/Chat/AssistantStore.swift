import Foundation
import Observation

/// AI 助手会话状态与动作(对齐 `frontend/src/stores/assistant.js`)。
/// 页面入口 `AssistantConversationView` 自带一个 store;聊天页外壳也可持有并传入以共享待确认角标。
@MainActor
@Observable
final class AssistantStore {
    private(set) var active = false
    private(set) var status: AssistantStatus?
    private(set) var messages: [AssistantMessage] = []
    private(set) var pending = 0
    var draft = ""
    private(set) var sending = ""
    private(set) var loading = false
    private(set) var hasOlder = false
    private(set) var clearing = false
    private(set) var deciding: [Int64] = []
    private(set) var error = ""
    private(set) var voice: AssistantVoiceState = .idle

    @ObservationIgnored private var api: APIClient?
    @ObservationIgnored private var session: SessionStore?
    @ObservationIgnored private var http: HTTPClient?
    @ObservationIgnored private var generation = 0
    @ObservationIgnored private var statusRequest: Task<AssistantStatus?, Never>?
    @ObservationIgnored private var identityKey = ""
    @ObservationIgnored private var localMessageCounter = 0
    @ObservationIgnored private var activeVoice: AssistantVoiceTake?

    init() {}

    /// 当前账号可进入助手会话:已登录、属于某个家庭、且不是纯运维账号。
    var eligible: Bool {
        guard let session, session.isLoggedIn, let user = session.user else { return false }
        guard let familyId = user.familyId, familyId != 0 else { return false }
        return user.role != "OPS"
    }

    var busy: Bool {
        !sending.isEmpty || loading || clearing || !deciding.isEmpty
    }

    /// 注入基础设施(对应 Web 在应用启动时绑定 API 与用户 store)。
    func configure(env: AppEnvironment) {
        configure(api: env.api, session: env.session, http: env.http)
    }

    func configure(api: APIClient, session: SessionStore, http: HTTPClient) {
        let previous = self.session
        self.api = api
        self.session = session
        self.http = http
        let next = Self.identity(session)
        if previous !== session || identityKey != next {
            identityKey = next
            reset()
        }
    }

    // MARK: - 状态 / 待确认数量

    /// 查询助手开关、模型与语音识别能力;Web `ihomy:assistant-settings` 事件在原生可改调此方法。
    @discardableResult
    func refreshStatus() async -> AssistantStatus? {
        syncIdentityIfNeeded()
        guard eligible else { return nil }
        if let existing = statusRequest {
            return await existing.value
        }
        let gen = generation
        let task = Task<AssistantStatus?, Never> { [weak self] in
            guard let self else { return nil }
            let value = await self.fetchStatus()
            if gen == self.generation {
                self.statusRequest = nil
            }
            return value
        }
        statusRequest = task
        return await task.value
    }

    private func fetchStatus() async -> AssistantStatus? {
        guard let api else { return nil }
        let gen = generation
        do {
            let value: AssistantStatus = try await api.get("/ai/assistant/status")
            guard gen == generation else { return nil }
            status = value
            if !value.isAvailable || !value.isAsrAvailable {
                discardVoice()
            }
            return value
        } catch {
            guard gen == generation else { return nil }
            if error is CancellationError { return nil }
            status = nil
            self.error = Self.message(for: error)
            return nil
        }
    }

    /// 供聊天外壳刷新待确认角标;失败静默,下次进入再对账。
    func refreshPending() async {
        syncIdentityIfNeeded()
        guard eligible, let api else { return }
        let gen = generation
        do {
            let data: AssistantPendingResponse = try await api.get("/ai/assistant/actions/pending")
            guard gen == generation else { return }
            pending = data.count ?? 0
        } catch {
            // Reconciled on the next visit.
        }
    }

    // MARK: - 会话读取 / 打开 / 清空

    func open() async {
        syncIdentityIfNeeded()
        guard eligible else { return }
        active = true
        let gen = generation
        let capability = await refreshStatus()
        guard gen == generation, active, capability != nil else { return }
        await load(older: false)
        await refreshPending()
    }

    func load(older: Bool = false) async {
        syncIdentityIfNeeded()
        guard eligible, !busy else { return }
        if older && !hasOlder { return }
        guard let api else { return }
        let gen = generation
        loading = true
        error = ""
        defer {
            if gen == generation {
                loading = false
            }
        }
        do {
            var query: [URLQueryItem] = []
            if older, let first = messages.first {
                query.append(URLQueryItem(name: "beforeId", value: String(first.id)))
            }
            let data: AssistantConversationResponse = try await api.get("/ai/assistant/conversation", query: query)
            guard gen == generation else { return }
            let rows = data.messages
            messages = older ? rows + messages : rows
            hasOlder = rows.count >= 100 && messages.count < 200
        } catch {
            guard gen == generation else { return }
            if error is CancellationError { return }
            self.error = Self.message(for: error)
        }
    }

    func clear() async {
        syncIdentityIfNeeded()
        guard eligible, !busy, let api else { return }
        let gen = generation
        clearing = true
        defer {
            if gen == generation {
                clearing = false
            }
        }
        do {
            let _: EmptyData = try await api.delete("/ai/assistant/conversation")
            guard gen == generation else { return }
            discardVoice()
            messages = []
            hasOlder = false
            pending = 0
            draft = ""
            error = ""
        } catch {
            guard gen == generation else { return }
            if error is CancellationError { return }
            self.error = Self.message(for: error)
        }
    }

    // MARK: - 发送消息(150s 超时,独立于 APIClient 默认 20s)

    func send(pageContext: AssistantPageContext? = nil) async {
        syncIdentityIfNeeded()
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !busy, status?.isAvailable == true, voice == .idle else { return }
        guard let http, let session else { return }
        let gen = generation
        sending = text
        error = ""
        draft = ""
        defer {
            if gen == generation {
                sending = ""
            }
        }
        let body = AssistantChatBody(text: text, pageContext: pageContext?.clamped())
        do {
            let payload = try JSONEncoder().encode(body)
            let result: AssistantChatResponse = try await AssistantTransport.send(
                http: http,
                session: session,
                method: "POST",
                path: "/ai/assistant/chat",
                body: payload,
                contentType: "application/json",
                timeout: AssistantTransport.longTimeout
            )
            guard gen == generation else { return }
            let actions = result.pendingActions ?? []
            localMessageCounter += 1
            let userMessage = AssistantMessage(
                id: -Int64(localMessageCounter),
                role: "USER",
                content: text,
                createdAt: nil,
                toolRuns: nil,
                notices: nil,
                pendingActions: nil
            )
            let assistantID = result.messageId ?? -Int64(1_000_000_000 + localMessageCounter)
            let assistantMessage = AssistantMessage(
                id: assistantID,
                role: "ASSISTANT",
                content: result.reply,
                createdAt: nil,
                toolRuns: result.toolRuns,
                notices: result.notices,
                pendingActions: actions
            )
            messages.append(userMessage)
            messages.append(assistantMessage)
            if messages.count > 200 {
                messages = Array(messages.suffix(200))
            }
            pending += actions.filter { $0.status?.uppercased() == "PENDING" }.count
        } catch {
            guard gen == generation else { return }
            draft = text
            if !(error is CancellationError) {
                self.error = Self.message(for: error)
                await refreshStatus()
            }
        }
    }

    // MARK: - 动作卡确认 / 取消

    func decide(_ action: AssistantAction, confirm: Bool, visibility: String? = nil) async {
        await decide(actionID: action.id, toolName: action.toolName ?? "", confirm: confirm, visibility: visibility)
    }

    func decide(actionID: Int64, toolName: String = "", confirm: Bool, visibility: String? = nil) async {
        syncIdentityIfNeeded()
        guard let current = action(withID: actionID), current.status?.uppercased() == "PENDING" else { return }
        guard !busy, eligible else { return }
        if confirm && status?.isEnabled != true { return }
        guard let api else { return }
        let tool = (current.toolName ?? "").isEmpty ? toolName : (current.toolName ?? "")
        let gen = generation
        deciding.append(actionID)
        defer {
            if gen == generation {
                deciding.removeAll { $0 == actionID }
            }
        }
        do {
            let patch: AssistantActionPatch
            if confirm {
                let change = AssistantConfirmBody(visibility: tool == "create_diary" ? visibility : nil)
                patch = try await api.post("/ai/assistant/actions/\(actionID)/confirm", body: change)
            } else {
                patch = try await api.post("/ai/assistant/actions/\(actionID)/cancel", body: EmptyBody())
            }
            guard gen == generation else { return }
            if let newStatus = apply(patch, to: actionID), newStatus.uppercased() != "PENDING" {
                pending = max(0, pending - 1)
            }
        } catch {
            guard gen == generation else { return }
            if error is CancellationError { return }
            self.error = Self.message(for: error)
            await refreshStatus()
        }
    }

    private func action(withID id: Int64) -> AssistantAction? {
        for message in messages {
            if let found = message.pendingActions?.first(where: { $0.id == id }) {
                return found
            }
        }
        return nil
    }

    @discardableResult
    private func apply(_ patch: AssistantActionPatch, to actionID: Int64) -> String? {
        for messageIndex in messages.indices {
            guard var actions = messages[messageIndex].pendingActions,
                  let actionIndex = actions.firstIndex(where: { $0.id == actionID }) else {
                continue
            }
            actions[actionIndex].apply(patch)
            messages[messageIndex].pendingActions = actions
            return actions[actionIndex].status
        }
        return nil
    }

    // MARK: - 语音输入(点按开始 / 点按结束;支持外部浮球 autoSend)

    func startVoice(
        language: AssistantLanguage,
        owner: UUID? = nil,
        autoSend: Bool = false,
        pageContext: AssistantPageContext? = nil
    ) async {
        syncIdentityIfNeeded()
        guard eligible, active, activeVoice == nil, sending.isEmpty else { return }
        let recording = AssistantVoiceTake(
            owner: owner,
            language: language,
            autoSend: autoSend,
            pageContext: pageContext
        )
        activeVoice = recording
        voice = .starting
        error = ""
        let capability = await refreshStatus()
        guard activeVoice === recording else {
            if active, let capability, capability.isAvailable, !capability.isAsrAvailable {
                error = AssistantCopy.t("noAsr", language)
            }
            return
        }
        guard let capability, capability.isAvailable, capability.isAsrAvailable else {
            discardVoice()
            return
        }
        do {
            try await recording.recorder.start()
            guard activeVoice === recording else {
                recording.recorder.stop()
                return
            }
            recording.started = true
            voice = .recording
            recording.timer = Task<Void, Never> { [weak self, weak recording] in
                try? await Task.sleep(nanoseconds: 60_000_000_000)
                guard !Task.isCancelled, let self, let recording else { return }
                guard self.activeVoice === recording else { return }
                recording.timer = nil
                await self.finishVoice(owner: owner)
            }
        } catch {
            recording.recorder.stop()
            if activeVoice === recording {
                discardVoice()
                self.error = AssistantCopy.t("micFailed", language)
            }
        }
    }

    /// 结束录音并转写;默认只把识别文本填入输入框。传入 `autoSend: true` 时转写成功后自动发送。
    func finishVoice(owner: UUID? = nil, autoSend: Bool? = nil, pageContext: AssistantPageContext? = nil) async {
        let recording = activeVoice
        if let owner, recording?.owner != owner { return }
        guard let recording, voice != .transcribing else { return }
        if !recording.started {
            discardVoice()
            return
        }
        let shouldAutoSend = autoSend ?? recording.autoSend
        let context = autoSend != nil ? pageContext : (pageContext ?? recording.pageContext)
        recording.timer?.cancel()
        recording.timer = nil
        recording.started = false
        voice = .transcribing
        let language = recording.language
        var said = ""
        do {
            guard let blob = recording.recorder.stop(), blob.count > 44 else {
                throw AssistantVoiceError.emptyRecording
            }
            guard activeVoice === recording else { return }
            guard let http, let session else { throw AssistantVoiceError.emptyRecording }
            let multipart = AssistantTransport.multipartBody(
                fileField: "file",
                filename: "voice.wav",
                mimeType: "audio/wav",
                fileData: blob
            )
            let result: AssistantTranscribeResponse = try await AssistantTransport.send(
                http: http,
                session: session,
                method: "POST",
                path: "/ai/assistant/transcribe",
                body: multipart.body,
                contentType: multipart.contentType,
                timeout: AssistantTransport.longTimeout
            )
            guard activeVoice === recording else { return }
            let text = (result.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if !text.isEmpty {
                said = text
                let existing = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                draft = [existing, said].filter { !$0.isEmpty }.joined(separator: " ")
            } else {
                error = AssistantCopy.t("noSpeech", language)
            }
        } catch {
            if activeVoice === recording {
                self.error = AssistantCopy.t("noSpeech", language)
            }
        }
        if activeVoice === recording {
            discardVoice()
        }
        if !said.isEmpty && shouldAutoSend {
            await send(pageContext: context)
        }
    }

    func discardVoice(owner: UUID? = nil) {
        if let owner, activeVoice?.owner != owner { return }
        let old = activeVoice
        activeVoice = nil
        voice = .idle
        guard let old else { return }
        old.timer?.cancel()
        old.timer = nil
        if old.started {
            old.recorder.stop()
        }
    }

    // MARK: - 离开 / 重置

    func leave() {
        active = false
        discardVoice()
    }

    func reset() {
        generation += 1
        statusRequest = nil
        leave()
        status = nil
        pending = 0
        messages = []
        draft = ""
        sending = ""
        error = ""
        loading = false
        clearing = false
        hasOlder = false
        deciding = []
    }

    private func syncIdentityIfNeeded() {
        guard let session else { return }
        let next = Self.identity(session)
        if next != identityKey {
            identityKey = next
            reset()
        }
    }

    private static func identity(_ session: SessionStore) -> String {
        let user = session.user
        return "\(session.isLoggedIn)/\(user?.id ?? 0)/\(user?.familyId ?? 0)/\(user?.role ?? "")"
    }

    private static func message(for error: Error) -> String {
        if let apiError = error as? APIError, let description = apiError.errorDescription {
            return description
        }
        return error.localizedDescription
    }
}

// MARK: - 工具类型

private struct AssistantChatBody: Encodable {
    let text: String
    let pageContext: AssistantPageContext?
}

private enum AssistantVoiceError: Error {
    case emptyRecording
}

@MainActor
private final class AssistantVoiceTake {
    let owner: UUID?
    let language: AssistantLanguage
    let autoSend: Bool
    let pageContext: AssistantPageContext?
    let recorder = AssistantVoiceRecorder()
    var started = false
    var timer: Task<Void, Never>?

    init(owner: UUID?, language: AssistantLanguage, autoSend: Bool, pageContext: AssistantPageContext?) {
        self.owner = owner
        self.language = language
        self.autoSend = autoSend
        self.pageContext = pageContext
    }
}

/// 仅用于 `/ai/assistant/chat` 与 `/ai/assistant/transcribe` 的 150s 长超时请求。
/// `APIClient`/`HTTPClient` 不支持单请求 timeout,这里复用其 `baseURL`/`urlSession`、
/// 令牌续期与信封解包规则,避免改动现有网络层。
@MainActor
private enum AssistantTransport {
    static let longTimeout: TimeInterval = 150

    static func send<T: Decodable>(
        http: HTTPClient,
        session: SessionStore,
        method: String,
        path: String,
        query: [URLQueryItem] = [],
        body: Data? = nil,
        contentType: String = "application/json",
        timeout: TimeInterval
    ) async throws -> T {
        guard let sentToken = await session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            return try await perform(
                http: http,
                token: sentToken,
                method: method,
                path: path,
                query: query,
                body: body,
                contentType: contentType,
                timeout: timeout
            )
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await session.refreshAfterUnauthorized(sentToken: sentToken) else {
                throw error
            }
            return try await perform(
                http: http,
                token: renewed,
                method: method,
                path: path,
                query: query,
                body: body,
                contentType: contentType,
                timeout: timeout
            )
        }
    }

    private static func perform<T: Decodable>(
        http: HTTPClient,
        token: String,
        method: String,
        path: String,
        query: [URLQueryItem],
        body: Data?,
        contentType: String,
        timeout: TimeInterval
    ) async throws -> T {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        guard var components = URLComponents(url: http.baseURL.appendingPathComponent(trimmed), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidURL
        }
        if !query.isEmpty {
            components.queryItems = query
        }
        guard let url = components.url else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = timeout
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        if let body {
            request.httpBody = body
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await http.urlSession.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let httpResponse = response as? HTTPURLResponse else { throw APIError.invalidURL }

        let decoder = JSONDecoder()
        if let envelope = try? decoder.decode(APIEnvelope<T>.self, from: data) {
            if envelope.code != 0 {
                let message = (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))"
                throw APIError.business(code: envelope.code, message: message)
            }
            if (200..<300).contains(httpResponse.statusCode) {
                if let payload = envelope.data { return payload }
                if T.self == EmptyData.self, let empty = EmptyData() as? T { return empty }
                throw APIError.emptyData
            }
            throw APIError.http(
                status: httpResponse.statusCode,
                message: (envelope.message?.isEmpty == false) ? envelope.message : nil
            )
        }

        let bodyText = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
        if !(200..<300).contains(httpResponse.statusCode) {
            throw APIError.http(
                status: httpResponse.statusCode,
                message: (bodyText?.isEmpty == false) ? bodyText : nil
            )
        }
        throw APIError.decoding("无法解析服务端响应")
    }

    static func multipartBody(
        fields: [String: String] = [:],
        fileField: String,
        filename: String,
        mimeType: String,
        fileData: Data
    ) -> (body: Data, contentType: String) {
        let boundary = "ihomy-\(UUID().uuidString)"
        var body = Data()
        func append(_ text: String) {
            if let data = text.data(using: .utf8) {
                body.append(data)
            }
        }
        for (key, value) in fields.sorted(by: { $0.key < $1.key }) {
            append("--\(boundary)\r\n")
            append("Content-Disposition: form-data; name=\"\(key)\"\r\n\r\n")
            append(value)
            append("\r\n")
        }
        append("--\(boundary)\r\n")
        append("Content-Disposition: form-data; name=\"\(fileField)\"; filename=\"\(filename)\"\r\n")
        append("Content-Type: \(mimeType)\r\n\r\n")
        body.append(fileData)
        append("\r\n")
        append("--\(boundary)--\r\n")
        return (body, "multipart/form-data; boundary=\(boundary)")
    }
}
