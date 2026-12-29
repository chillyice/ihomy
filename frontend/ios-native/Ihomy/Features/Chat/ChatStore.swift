import Foundation
import Observation

// MARK: - WebSocket 代理

/// `URLSessionWebSocketDelegate` 的闭包桥接:把打开/关闭事件投递到主线程。
private final class ChatSocketDelegate: NSObject, URLSessionWebSocketDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping @Sendable (URLRequest?) -> Void) {
        IhomyRedirectPolicy.shared.urlSession(session, task: task, willPerformHTTPRedirection: response,
                                              newRequest: request, completionHandler: completionHandler)
    }

    var onOpen: ((URLSessionWebSocketTask) -> Void)?
    var onClose: ((URLSessionWebSocketTask) -> Void)?

    func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didOpenWithProtocol protocol: String?
    ) {
        onOpen?(webSocketTask)
    }

    func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode,
        reason: Data?
    ) {
        onClose?(webSocketTask)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let socket = task as? URLSessionWebSocketTask {
            onClose?(socket)
        }
    }
}

struct ChatUnreadAnchor: Equatable {
    let peerId: Int64?
    let roomId: Int64?
    let count: Int
    let firstId: Int64
}

// MARK: - 聊天状态与连接(对齐 Web `stores/chat.js` + `composables/useChatSocket.js`)

@MainActor
@Observable
final class ChatStore {
    enum SocketStatus: String {
        case idle, connecting, open, closed
    }

    // 连接状态
    var socketStatus: SocketStatus = .idle
    var lastError: String?

    // 会话数据
    var messages: [ChatMessage] = []
    var dmMessages: [Int64: [ChatMessage]] = [:]
    var dmUnread: [Int64: Int] = [:]
    var dmLoaded: Set<Int64> = []
    var roomMessages: [Int64: [ChatMessage]] = [:]
    var roomUnread: [Int64: Int] = [:]
    var roomLoaded: Set<Int64> = []
    var roomsMeta: [Int64: ChatRoomSummary] = [:]

    // 当前会话
    var activePeer: Int64?
    var activePeerName = ""
    var activeRoomId: Int64?
    var activeRoomName = ""
    var unreadAnchor: ChatUnreadAnchor?
    var lastIncoming: ChatMessage?

    // 本家数据
    var ownFamilyName = ""
    var ownFamilyCover = ""
    var unread = 0
    var hydrated = false
    var presenceMap: [Int64: String] = [:]

    // 联系人列
    var ownMembers: [MemberItem] = []
    var circles: [ChatCircleItem] = []
    var circleMembers: [Int64: [ChatCircleMember]] = [:]
    var circleLoading: Set<Int64> = []
    var contactsLoading = false

    // 历史加载
    var historyLoading = false
    var historyError: String?

    // 聊天字体(本机偏好:`ihomy:chat:text:v1`,字号作用于全部消息,颜色只作用于自己气泡)
    var textSize: Int = ChatStyleOptions.fontDefault
    var textColor: String = ""

    @ObservationIgnored private var api: APIClient?
    @ObservationIgnored private var session: SessionStore?
    @ObservationIgnored private var shouldRun = false
    @ObservationIgnored private var configured = false
    @ObservationIgnored private var pageActive = false
    @ObservationIgnored private var viewingRequested = false
    @ObservationIgnored private var historyGeneration = 0
    @ObservationIgnored private var historyInFlight = false

    // WebSocket
    @ObservationIgnored private var wsTask: URLSessionWebSocketTask?
    @ObservationIgnored private var wsSession: URLSession?
    @ObservationIgnored private var wsDelegate: ChatSocketDelegate?
    @ObservationIgnored private var receiveTask: Task<Void, Never>?
    @ObservationIgnored private var heartbeatTask: Task<Void, Never>?
    @ObservationIgnored private var connectTimeoutTask: Task<Void, Never>?
    @ObservationIgnored private var reconnectTask: Task<Void, Never>?
    @ObservationIgnored private var lastActivityAt = Date()
    @ObservationIgnored private var retryCount = 0
    @ObservationIgnored private var everOpened = false

    init() {
        if let raw = UserDefaults.standard.string(forKey: "ihomy:chat:text:v1"),
           let data = raw.data(using: .utf8),
           let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let size = chatInt(object["size"]) {
                textSize = min(ChatStyleOptions.fontMax, max(ChatStyleOptions.fontMin, size))
            }
            if let color = object["color"] as? String {
                textColor = ChatStyleOptions.colors.contains(color) ? color : ""
            }
        }
    }

    func setTextSize(_ value: Int) {
        textSize = min(ChatStyleOptions.fontMax, max(ChatStyleOptions.fontMin, value))
        persistTextStyle()
    }

    func setTextColor(_ value: String) {
        textColor = ChatStyleOptions.colors.contains(value) ? value : ""
        persistTextStyle()
    }

    func resetTextStyle() {
        textSize = ChatStyleOptions.fontDefault
        textColor = ""
        persistTextStyle()
    }

    private func persistTextStyle() {
        let object: [String: Any] = ["size": textSize, "color": textColor]
        if let data = try? JSONSerialization.data(withJSONObject: object),
           let raw = String(data: data, encoding: .utf8) {
            UserDefaults.standard.set(raw, forKey: "ihomy:chat:text:v1")
        }
    }

    // MARK: 计算属性

    var myId: Int64? { session?.user?.id }
    var myFamilyId: Int64? { session?.user?.familyId }

    var isViewingHome: Bool {
        pageActive && activePeer == nil && activeRoomId == nil
    }

    var activeMessages: [ChatMessage] {
        if let peer = activePeer { return dmMessages[peer] ?? [] }
        if let room = activeRoomId { return roomMessages[room] ?? [] }
        return messages
    }

    var activeLoaded: Bool {
        if let peer = activePeer { return dmLoaded.contains(peer) }
        if let room = activeRoomId { return roomLoaded.contains(room) }
        return hydrated
    }

    var conversationTitle: String {
        if let peer = activePeer {
            if !activePeerName.isEmpty { return activePeerName }
            return "私聊 #\(peer)"
        }
        if let room = activeRoomId {
            if !activeRoomName.isEmpty { return activeRoomName }
            if let meta = roomsMeta[room] { return meta.displayName }
            return "家庭聊天室"
        }
        return ownFamilyName.isEmpty ? "家庭聊天室" : ownFamilyName
    }

    var totalUnread: Int {
        unread + dmUnread.values.reduce(0, +) + roomUnread.values.reduce(0, +)
    }

    // MARK: 生命周期

    func resume(api: APIClient, session: SessionStore) {
        guard !shouldRun else { return }
        start(api: api, session: session, pageActive: viewingRequested)
    }

    func pauseForBackground() {
        let visible = viewingRequested
        shutdown()
        viewingRequested = visible
    }

    func start(api: APIClient, session: SessionStore, pageActive initialActive: Bool = true) {
        self.api = api
        self.session = session
        viewingRequested = initialActive
        pageActive = initialActive
        if configured {
            if !shouldRun {
                shouldRun = true
                connectNow()
                Task { [weak self] in await self?.loadHistory(force: true, markRead: self?.isViewingHome == true) }
            }
            return
        }
        configured = true
        shouldRun = true
        Task { [weak self] in await self?.loadContacts() }
        Task { [weak self] in
            guard let self else { return }
            await self.loadHistory(force: true, markRead: self.isViewingHome)
        }
        connectNow()
    }

    /// 页面前台/离开:离开后仍在收消息但不再自动推进已读,重进时补拉。
    func setPageActive(_ active: Bool) {
        viewingRequested = active
        pageActive = active && shouldRun
        if pageActive {
            Task { [weak self] in
                guard let self else { return }
                if self.isViewingHome {
                    if self.unread > 0 || !self.hydrated {
                        await self.loadHistory(force: self.unread > 0, markRead: true)
                    }
                } else if let peer = self.activePeer {
                    let before = self.dmUnread[peer] ?? 0
                    await self.loadDmHistory(peer)
                    guard self.pageActive, self.activePeer == peer else { return }
                    self.markDmRead(peer)
                    self.dmUnread[peer] = 0
                    if before > 0 { self.setUnreadAnchor(peerId: peer, roomId: nil, count: before) }
                } else if let room = self.activeRoomId {
                    let before = self.roomUnread[room] ?? 0
                    await self.loadRoomHistory(room)
                    guard self.pageActive, self.activeRoomId == room else { return }
                    self.postRead(msgId: nil, familyId: room)
                    self.roomUnread[room] = 0
                    if before > 0 { self.setUnreadAnchor(peerId: nil, roomId: room, count: before) }
                }
            }
        }
    }

    /// 主壳销毁、退到后台或交给 Web 通话页时断开。离开聊天页仅停止自动推进已读。
    func shutdown() {
        viewingRequested = false
        pageActive = false
        historyInFlight = false
        historyLoading = false
        shouldRun = false
        reconnectTask?.cancel()
        reconnectTask = nil
        cleanupSocket()
        socketStatus = .idle
        historyGeneration += 1
    }

    private func cleanupSocket() {
        connectTimeoutTask?.cancel()
        connectTimeoutTask = nil
        heartbeatTask?.cancel()
        heartbeatTask = nil
        receiveTask?.cancel()
        receiveTask = nil
        if let ws = wsTask {
            wsTask = nil
            ws.cancel(with: .goingAway, reason: nil)
        }
        wsSession?.invalidateAndCancel()
        wsSession = nil
        wsDelegate = nil
    }

    // MARK: WebSocket 连接

    private func connectNow() {
        guard shouldRun, api?.usesSiteOrigin == true else { return }
        if socketStatus == .open || socketStatus == .connecting { return }
        reconnectTask?.cancel()
        reconnectTask = nil
        socketStatus = .connecting
        Task { [weak self] in
            guard let self else { return }
            let token = await self.session?.validAccessToken() ?? ""
            guard !token.isEmpty else {
                self.socketStatus = .closed
                self.scheduleRetry()
                return
            }
            self.openSocket(token: token)
        }
    }

    private func socketURL(token: String) -> URL? {
        guard AppConfig.apiBaseURL != IhomyEndpoint.blocked else { return nil }
        guard var components = URLComponents(url: AppConfig.apiBaseURL, resolvingAgainstBaseURL: false) else { return nil }
        components.scheme = components.scheme == "https" ? "wss" : "ws"
        var path = components.path
        while path.hasSuffix("/") { path.removeLast() }
        components.path = path + "/ws/chat"
        components.queryItems = [URLQueryItem(name: "token", value: token)]
        return components.url
    }

    private func openSocket(token: String) {
        guard shouldRun, wsTask == nil, let url = socketURL(token: token) else { return }
        socketStatus = .connecting
        lastActivityAt = Date()
        let configuration = URLSessionConfiguration.default
        configuration.waitsForConnectivity = false
        configuration.timeoutIntervalForRequest = 20
        let delegate = ChatSocketDelegate()
        delegate.onOpen = { [weak self] ws in
            Task { @MainActor [weak self] in self?.handleOpen(ws) }
        }
        delegate.onClose = { [weak self] ws in
            Task { @MainActor [weak self] in self?.handleClose(ws) }
        }
        wsDelegate = delegate
        let session = URLSession(configuration: configuration, delegate: delegate, delegateQueue: nil)
        wsSession = session
        let ws = session.webSocketTask(with: url)
        wsTask = ws
        ws.resume()
        receiveTask = Task { @MainActor [weak self] in await self?.receiveLoop(ws) }
        connectTimeoutTask?.cancel()
        connectTimeoutTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: ChatRules.connectTimeoutSeconds * 1_000_000_000)
            guard !Task.isCancelled else { return }
            self?.connectTimedOut(ws)
        }
    }

    private func connectTimedOut(_ ws: URLSessionWebSocketTask) {
        guard wsTask === ws, socketStatus != .open else { return }
        forceReconnect()
    }

    private func handleOpen(_ ws: URLSessionWebSocketTask) {
        guard wsTask === ws else { return }
        connectTimeoutTask?.cancel()
        connectTimeoutTask = nil
        retryCount = 0
        socketStatus = .open
        lastActivityAt = Date()
        startHeartbeat(ws)
        let reconnected = everOpened
        everOpened = true
        if reconnected && hydrated {
            Task { [weak self] in await self?.resync() }
        }
    }

    private func handleClose(_ ws: URLSessionWebSocketTask) {
        guard wsTask === ws else { return }
        cleanupSocket()
        socketStatus = .closed
        refreshTokenAfterClose()
        scheduleRetry()
    }

    private func handleSocketFailure(_ ws: URLSessionWebSocketTask) {
        guard wsTask === ws else { return }
        cleanupSocket()
        socketStatus = .closed
        refreshTokenAfterClose()
        scheduleRetry()
    }

    private func forceReconnect() {
        guard shouldRun else { return }
        retryCount = 0
        reconnectTask?.cancel()
        reconnectTask = nil
        cleanupSocket()
        socketStatus = .closed
        refreshTokenAfterClose()
        connectNow()
    }

    private func refreshTokenAfterClose() {
        Task { [weak self] in
            _ = await self?.session?.validAccessToken()
        }
    }

    private func scheduleRetry() {
        guard shouldRun else { return }
        socketStatus = .closed
        let exponent = min(retryCount, 5)
        let delay = min(ChatRules.baseRetrySeconds * (UInt64(1) << UInt64(exponent)), ChatRules.maxRetrySeconds)
        retryCount = min(retryCount + 1, 6)
        reconnectTask?.cancel()
        reconnectTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: delay * 1_000_000_000)
            guard !Task.isCancelled else { return }
            self?.connectNow()
        }
    }

    private func startHeartbeat(_ ws: URLSessionWebSocketTask) {
        heartbeatTask?.cancel()
        lastActivityAt = Date()
        heartbeatTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: ChatRules.heartbeatSeconds * 1_000_000_000)
                guard !Task.isCancelled else { break }
                guard let self, self.wsTask === ws, self.socketStatus == .open else { break }
                let idle = Date().timeIntervalSince(self.lastActivityAt)
                if idle > Double(ChatRules.heartbeatSeconds * 2) {
                    self.forceReconnect()
                    break
                }
                _ = self.sendPacket(["type": "ping"], on: ws)
            }
        }
    }

    private func receiveLoop(_ ws: URLSessionWebSocketTask) async {
        while !Task.isCancelled && shouldRun {
            do {
                let message = try await ws.receive()
                guard wsTask === ws else { return }
                lastActivityAt = Date()
                if socketStatus != .open { handleOpen(ws) }
                switch message {
                case .string(let text):
                    handlePacketText(text)
                case .data(let data):
                    if let text = String(data: data, encoding: .utf8) { handlePacketText(text) }
                @unknown default:
                    break
                }
            } catch {
                if Task.isCancelled || !shouldRun { return }
                handleSocketFailure(ws)
                return
            }
        }
    }

    private func handlePacketText(_ text: String) {
        guard let data = text.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = object["type"] as? String else { return }
        switch type {
        case "message":
            guard let body = object["data"] as? [String: Any],
                  let raw = try? JSONSerialization.data(withJSONObject: body),
                  let message = try? JSONDecoder().decode(ChatMessage.self, from: raw) else { return }
            handleIncoming(message)
        case "room-preference":
            guard let body = object["data"] as? [String: Any],
                  let peer = chatInt64(body["peer"]), peer > 0,
                  let mode = body["mode"] as? String, ["ON", "OFF"].contains(mode) else { return }
            historyGeneration += 1
            historyInFlight = false
            if mode == "ON" {
                messages.removeAll { $0.senderId == peer }
                for room in Array(roomMessages.keys) {
                    roomMessages[room]?.removeAll { $0.senderId == peer }
                }
            }
            roomLoaded.removeAll()
            Task { [weak self] in
                guard let self else { return }
                if let room = self.activeRoomId { await self.loadRoomHistory(room, force: true) }
                await self.loadHistory(force: true, markRead: self.isViewingHome)
            }
        case "presence":
            guard let body = object["data"] as? [String: Any],
                  let userId = chatInt64(body["userId"]),
                  let status = body["status"] as? String else { return }
            presenceMap[userId] = status
        case "error":
            if let body = object["data"] as? [String: Any], let reason = body["reason"] as? String {
                lastError = reason
            }
        default:
            // pong / call-signal / game-signal:任何下行都刷新了 lastActivityAt,这里无需额外处理
            break
        }
    }

    @discardableResult
    private func sendPacket(_ packet: [String: Any], on socket: URLSessionWebSocketTask? = nil) -> Bool {
        guard let ws = socket ?? wsTask, socketStatus == .open || socket != nil else { return false }
        guard JSONSerialization.isValidJSONObject(packet),
              let raw = try? JSONSerialization.data(withJSONObject: packet),
              let text = String(data: raw, encoding: .utf8) else { return false }
        Task { [weak ws] in
            try? await ws?.send(.string(text))
        }
        return true
    }

    // MARK: 发送

    func sendText(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= ChatRules.draftMax, socketStatus == .open else { return false }
        var data: [String: Any] = ["content": trimmed]
        if let peer = activePeer {
            data["dm"] = ["userId": peer]
        } else if let room = activeRoomId {
            data["familyId"] = room
        }
        return sendPacket(["type": "message", "data": data])
    }

    func sendContent(msgType: String, content: String, payload: [String: Any]?) -> Bool {
        guard socketStatus == .open else { return false }
        var data: [String: Any] = ["content": content, "msgType": msgType]
        if let peer = activePeer {
            data["dm"] = ["userId": peer]
        } else if let room = activeRoomId {
            data["familyId"] = room
        }
        if let payload {
            guard let serialized = chatSerializePayload(payload) else { return false }
            data["payload"] = serialized
        }
        return sendPacket(["type": "message", "data": data])
    }

    func unfurl(url: String) async throws -> ChatLinkPreview? {
        guard let api else { return nil }
        let result: ChatUnfurlResult = try await api.post("/chat/unfurl", body: ChatUnfurlRequest(url: url))
        return result.preview
    }

    // MARK: 收消息分桶

    private func handleIncoming(_ message: ChatMessage) {
        guard message.id > 0 else { return }
        let mine = message.senderId == myId
        if let peer = message.dm?.userId {
            var bucket = dmMessages[peer] ?? []
            if bucket.contains(where: { $0.id == message.id }) { return }
            bucket = chatMergeMessages(bucket, [message])
            dmMessages[peer] = bucket
            lastIncoming = message
            let openHere = pageActive && activePeer == peer
            if mine || openHere {
                markDmRead(peer)
                if openHere { dmUnread[peer] = 0 }
            } else {
                dmUnread[peer] = (dmUnread[peer] ?? 0) + 1
            }
            return
        }
        let own = myFamilyId
        let roomId = message.familyId ?? own
        if let roomId, let own, roomId != own {
            var bucket = roomMessages[roomId] ?? []
            if bucket.contains(where: { $0.id == message.id }) { return }
            bucket = chatMergeMessages(bucket, [message])
            roomMessages[roomId] = bucket
            lastIncoming = message
            let openHere = pageActive && activePeer == nil && activeRoomId == roomId
            if mine || openHere {
                postRead(msgId: message.id, familyId: roomId)
                if openHere { roomUnread[roomId] = 0 }
            } else {
                roomUnread[roomId] = (roomUnread[roomId] ?? 0) + 1
            }
            return
        }
        if messages.contains(where: { $0.id == message.id }) { return }
        messages = chatMergeMessages(messages, [message])
        lastIncoming = message
        if mine || isViewingHome {
            postRead(msgId: message.id, familyId: nil)
        } else {
            unread += 1
        }
    }

    // MARK: 已读与锚点

    private func postRead(msgId: Int64?, familyId: Int64?) {
        guard let api else { return }
        let body = ChatReadRequest(msgId: msgId, familyId: familyId)
        Task {
            do { try await api.postVoid("/chat/read", body: body) } catch { /* 已读推进失败不挡阅读 */ }
        }
    }

    private func markDmRead(_ peerId: Int64) {
        guard let api else { return }
        let body = ChatDMReadRequest(peerId: peerId)
        Task {
            do { try await api.postVoid("/chat/dm/read", body: body) } catch { /* 同上 */ }
        }
    }

    func clearUnreadAnchor() {
        unreadAnchor = nil
    }

    private func setUnreadAnchor(peerId: Int64?, roomId: Int64?, count: Int) {
        let n = max(0, count)
        let list: [ChatMessage]
        if let peerId {
            list = dmMessages[peerId] ?? []
        } else if let roomId {
            list = roomMessages[roomId] ?? []
        } else {
            list = messages
        }
        let incoming = list.filter { $0.senderId != myId }
        guard n > 0, !incoming.isEmpty else {
            unreadAnchor = nil
            return
        }
        let visible = min(n, incoming.count)
        let first = incoming[incoming.count - visible]
        unreadAnchor = ChatUnreadAnchor(peerId: peerId, roomId: roomId, count: visible, firstId: first.id)
    }

    // MARK: 打开会话

    func openDM(peerId: Int64, name: String) async {
        let gen = historyGeneration
        activePeer = peerId
        activePeerName = name
        activeRoomId = nil
        activeRoomName = ""
        unreadAnchor = nil
        let before = dmUnread[peerId] ?? 0
        await loadDmHistory(peerId, force: false)
        guard gen == historyGeneration, pageActive, activePeer == peerId else { return }
        markDmRead(peerId)
        dmUnread[peerId] = 0
        if before > 0 { setUnreadAnchor(peerId: peerId, roomId: nil, count: before) }
    }

    func openRoom(familyId: Int64, name: String) async {
        let gen = historyGeneration
        activePeer = nil
        activePeerName = ""
        activeRoomId = familyId
        let metaName = roomsMeta[familyId]?.displayName ?? ""
        activeRoomName = name.isEmpty ? metaName : name
        unreadAnchor = nil
        let before = roomUnread[familyId] ?? 0
        await loadRoomHistory(familyId, force: false)
        guard gen == historyGeneration, pageActive, activeRoomId == familyId else { return }
        postRead(msgId: nil, familyId: familyId)
        roomUnread[familyId] = 0
        if before > 0 { setUnreadAnchor(peerId: nil, roomId: familyId, count: before) }
    }

    func closeDM() {
        activePeer = nil
        activePeerName = ""
        activeRoomId = nil
        activeRoomName = ""
        unreadAnchor = nil
    }

    /// 回到本家聊天室;有未读时立刻推进并拉最新历史。
    func selectHome() async {
        closeDM()
        if unread > 0 || !hydrated {
            await loadHistory(force: true, markRead: isViewingHome)
        }
    }

    // MARK: 历史加载

    func loadHistory(force: Bool = false, markRead: Bool = true) async {
        guard let api else { return }
        if historyInFlight { return }
        if hydrated && !force { return }
        historyInFlight = true
        let gen = historyGeneration
        if messages.isEmpty { historyLoading = true }
        historyError = nil
        var failure: Error?

        do {
            let history: [ChatMessage] = try await api.get("/chat/history")
            guard gen == historyGeneration else { return }
            messages = chatMergeMessages(messages, history)
        } catch {
            failure = error
        }

        do {
            let info: ChatUnreadResult = try await api.get("/chat/unread")
            guard gen == historyGeneration else { return }
            let count = max(0, info.unread ?? 0)
            if markRead && isViewingHome {
                setUnreadAnchor(peerId: nil, roomId: nil, count: count)
                if let lastId = info.lastMsgId { postRead(msgId: lastId, familyId: nil) }
                unread = 0
            } else {
                unread = count
            }
        } catch {
            if failure == nil { failure = error }
        }

        guard gen == historyGeneration else { return }
        hydrated = true
        historyLoading = false
        historyInFlight = false
        if let failure, messages.isEmpty {
            historyError = apiMessage(failure)
        }
        Task { [weak self] in
            await self?.loadDmUnread()
            await self?.loadRooms()
        }
    }

    func resync() async {
        if let room = activeRoomId {
            await loadRoomHistory(room, force: true)
        }
        if let peer = activePeer {
            await loadDmHistory(peer, force: true)
        }
        await loadHistory(force: true, markRead: isViewingHome)
    }

    func loadDmHistory(_ peerId: Int64, force: Bool = false) async {
        guard let api else { return }
        if dmLoaded.contains(peerId) && !force { return }
        if activePeer == peerId && (dmMessages[peerId]?.isEmpty ?? true) {
            historyLoading = true
            historyError = nil
        }
        do {
            let list: [ChatMessage] = try await api.get("/chat/dm/history", query: [URLQueryItem(name: "peerId", value: String(peerId))])
            dmMessages[peerId] = chatMergeMessages(dmMessages[peerId] ?? [], list)
            dmLoaded.insert(peerId)
        } catch {
            if activePeer == peerId && (dmMessages[peerId]?.isEmpty ?? true) {
                historyError = apiMessage(error)
            }
        }
        if activePeer == peerId { historyLoading = false }
    }

    func loadRoomHistory(_ familyId: Int64, force: Bool = false) async {
        guard let api else { return }
        if roomLoaded.contains(familyId) && !force { return }
        let gen = historyGeneration
        if activeRoomId == familyId && (roomMessages[familyId]?.isEmpty ?? true) {
            historyLoading = true
            historyError = nil
        }
        do {
            let list: [ChatMessage] = try await api.get("/chat/history", query: [URLQueryItem(name: "familyId", value: String(familyId))])
            guard gen == historyGeneration else { return }
            roomMessages[familyId] = chatMergeMessages(roomMessages[familyId] ?? [], list)
            roomLoaded.insert(familyId)
        } catch {
            if activeRoomId == familyId && (roomMessages[familyId]?.isEmpty ?? true) {
                historyError = apiMessage(error)
            }
        }
        if activeRoomId == familyId { historyLoading = false }
    }

    private func loadDmUnread() async {
        guard let api else { return }
        let gen = historyGeneration
        do {
            let list: [ChatDMUnread] = try await api.get("/chat/dm/unread")
            guard gen == historyGeneration else { return }
            var next: [Int64: Int] = [:]
            for row in list {
                if let id = row.userId ?? row.peerId {
                    next[id] = max(0, row.unread ?? 0)
                }
            }
            dmUnread = next
        } catch {
            // 未读基线拉不到就保留现有值
        }
    }

    private func loadRooms() async {
        guard let api else { return }
        let gen = historyGeneration
        do {
            let list: [ChatRoomSummary] = try await api.get("/chat/rooms")
            guard gen == historyGeneration else { return }
            var meta: [Int64: ChatRoomSummary] = [:]
            var nextUnread: [Int64: Int] = [:]
            for row in list where row.selfRoom != true {
                meta[row.familyId] = row
                if pageActive && activeRoomId == row.familyId { continue }
                nextUnread[row.familyId] = max(0, row.unread ?? 0)
            }
            roomsMeta = meta
            roomUnread = nextUnread
        } catch {
            // 房间未读基线拉不到就保留现有值
        }
    }

    // MARK: 联系人

    func loadContacts() async {
        guard let api else { return }
        contactsLoading = true
        defer { contactsLoading = false }

        do {
            let members: [MemberItem] = try await api.get("/member/list")
            ownMembers = members.filter { $0.id != myId }
        } catch {
            ownMembers = []
        }

        do {
            let family: FamilyInfo = try await api.get("/family")
            ownFamilyName = family.name ?? ""
            ownFamilyCover = family.coverImage ?? ""
        } catch {
            // 标题回落到「家庭聊天室」
        }

        do {
            let list: [ChatCircleItem] = try await api.get("/circle/list")
            circles = list
            for circle in list {
                for family in circle.families ?? [] where family.selfFamily != true {
                    ensureCircleMembers(family.familyId)
                }
            }
        } catch {
            circles = []
        }
    }

    func ensureCircleMembers(_ familyId: Int64) {
        if circleMembers[familyId] != nil || circleLoading.contains(familyId) { return }
        guard let api else { return }
        circleLoading.insert(familyId)
        Task { @MainActor [weak self] in
            defer { self?.circleLoading.remove(familyId) }
            do {
                let list: [ChatCircleMember] = try await api.get("/circle/family-members", query: [URLQueryItem(name: "familyId", value: String(familyId))])
                self?.circleMembers[familyId] = list.filter { $0.id != self?.myId }
            } catch {
                self?.circleMembers[familyId] = []
            }
        }
    }

    func circleMembers(for familyId: Int64) -> [ChatCircleMember] {
        (circleMembers[familyId] ?? []).filter { $0.id != myId }
    }

    func isCircleMembersLoading(_ familyId: Int64) -> Bool {
        circleLoading.contains(familyId)
    }

    func resolvePresence(id: Int64, online: Bool?, manual: String?) -> String {
        if let live = presenceMap[id],
           ["ONLINE", "BUSY", "AWAY", "OFFLINE"].contains(live) {
            return live
        }
        guard online == true else { return "OFFLINE" }
        if manual == "BUSY" || manual == "AWAY" { return manual! }
        return "ONLINE"
    }
}
