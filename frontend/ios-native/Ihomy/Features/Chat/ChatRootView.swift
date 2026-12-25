import Foundation
import Observation
import SwiftUI

// MARK: - 模型

struct ChatRoomItem: Decodable, Identifiable {
    let familyId: Int64
    let familyName: String?
    let coverImage: String?
    let alias: String?
    let selfRoom: Bool?
    let unread: Int?
    let lastMsgId: Int64?

    var id: Int64 { familyId }

    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "家庭"
    }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, coverImage, alias, unread, lastMsgId
        case selfRoom = "self"
    }
}

struct ChatDMRef: Decodable {
    let userId: Int64?
}

struct ChatMessage: Decodable, Identifiable {
    let id: Int64
    let familyId: Int64?
    let senderId: Int64?
    let recipientId: Int64?
    let senderName: String?
    let senderAvatar: String?
    let senderFamilyName: String?
    let content: String?
    let msgType: String?
    let payload: String?
    let createdAt: String?
    let dm: ChatDMRef?
}

struct ChatDMUnread: Decodable, Identifiable {
    let peerId: Int64?
    let userId: Int64?
    let name: String?
    let avatar: String?
    let unread: Int?
    let lastMsg: ChatMessage?

    var id: Int64 { peerId ?? userId ?? 0 }

    var displayName: String {
        if let name, !name.isEmpty { return name }
        return "成员"
    }
}

struct ChatReadRequest: Encodable {
    let familyId: Int64?
    let msgId: Int64?
    let peerId: Int64?
}

struct ChatReadResult: Decodable {
    let read: Int?
}

// MARK: - WebSocket

/// 聊天 WebSocket 单持有:心跳 25 秒、断线指数退避重连(3–60 秒)、下行消息汇总到 `incoming`。
@MainActor
@Observable
final class ChatSocketStore {
    var connected = false
    var connecting = false
    var lastError: String?
    var incoming: [ChatMessage] = []

    @ObservationIgnored private var task: URLSessionWebSocketTask?
    @ObservationIgnored private var session: URLSession?
    @ObservationIgnored private var receiveTask: Task<Void, Never>?
    @ObservationIgnored private var pingTask: Task<Void, Never>?
    @ObservationIgnored private var reconnectTask: Task<Void, Never>?
    @ObservationIgnored private var token = ""
    @ObservationIgnored private var shouldRun = false
    @ObservationIgnored private var attempt = 0

    func connect(token: String) {
        guard !token.isEmpty else { return }
        if self.token == token, shouldRun, task != nil { return }
        self.token = token
        shouldRun = true
        attempt = 0
        openSocket()
    }

    func disconnect() {
        shouldRun = false
        connected = false
        connecting = false
        reconnectTask?.cancel()
        reconnectTask = nil
        pingTask?.cancel()
        pingTask = nil
        receiveTask?.cancel()
        receiveTask = nil
        task?.cancel(with: .goingAway, reason: nil)
        task = nil
        session?.invalidateAndCancel()
        session = nil
    }

    func send(content: String, familyId: Int64?, dmUserId: Int64?) {
        var data: [String: Any] = ["content": content]
        if let familyId { data["familyId"] = familyId }
        if let dmUserId { data["dm"] = ["userId": dmUserId] }
        sendPacket(["type": "message", "data": data])
    }

    private func ping() {
        sendPacket(["type": "ping"])
    }

    private func sendPacket(_ packet: [String: Any]) {
        guard let ws = task else { return }
        guard let raw = try? JSONSerialization.data(withJSONObject: packet),
              let text = String(data: raw, encoding: .utf8) else { return }
        Task { [weak ws] in
            try? await ws?.send(.string(text))
        }
    }

    private func socketURL() -> URL? {
        guard var components = URLComponents(url: AppConfig.apiBaseURL, resolvingAgainstBaseURL: false) else { return nil }
        components.scheme = components.scheme == "https" ? "wss" : "ws"
        var path = components.path
        while path.hasSuffix("/") { path.removeLast() }
        components.path = path + "/ws/chat"
        components.queryItems = [URLQueryItem(name: "token", value: token)]
        return components.url
    }

    private func openSocket() {
        guard shouldRun, task == nil, let url = socketURL() else { return }
        connecting = true
        let configuration = URLSessionConfiguration.default
        configuration.waitsForConnectivity = false
        let session = URLSession(configuration: configuration)
        self.session = session
        let ws = session.webSocketTask(with: url)
        task = ws
        ws.resume()
        receiveTask = Task { [weak self] in
            await self?.receiveLoop(ws)
        }
        pingTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(25))
                if Task.isCancelled { break }
                await self?.ping()
            }
        }
    }

    private func receiveLoop(_ ws: URLSessionWebSocketTask) async {
        while !Task.isCancelled && shouldRun {
            do {
                let message = try await ws.receive()
                connecting = false
                connected = true
                attempt = 0
                switch message {
                case .string(let text):
                    handle(text: text)
                case .data(let data):
                    if let text = String(data: data, encoding: .utf8) {
                        handle(text: text)
                    }
                @unknown default:
                    break
                }
            } catch {
                if Task.isCancelled || !shouldRun { break }
                connected = false
                connecting = false
                scheduleReconnect()
                return
            }
        }
    }

    private func scheduleReconnect() {
        guard shouldRun else { return }
        pingTask?.cancel()
        pingTask = nil
        task?.cancel(with: .goingAway, reason: nil)
        task = nil
        session?.invalidateAndCancel()
        session = nil
        receiveTask = nil
        attempt += 1
        let delay = min(3 * Int(pow(2.0, Double(max(attempt - 1, 0)))), 60)
        reconnectTask?.cancel()
        reconnectTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(delay))
            if Task.isCancelled { return }
            await self?.openSocket()
        }
    }

    private func handle(text: String) {
        guard let raw = text.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: raw) as? [String: Any],
              let type = object["type"] as? String else { return }
        switch type {
        case "message":
            guard let dataObject = object["data"] as? [String: Any],
                  let data = try? JSONSerialization.data(withJSONObject: dataObject),
                  let message = try? JSONDecoder().decode(ChatMessage.self, from: data) else { return }
            if incoming.contains(where: { $0.id == message.id }) { return }
            incoming.append(message)
            if incoming.count > 200 {
                incoming.removeFirst(incoming.count - 200)
            }
        case "error":
            if let data = object["data"] as? [String: Any], let reason = data["reason"] as? String {
                lastError = reason
            }
        default:
            break
        }
    }
}

// MARK: - 聊天首页

/// 聊天入口:本家 + 亲友圈家庭房间、私聊列表;点房间进入消息页。
struct ChatRootView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var socket = ChatSocketStore()
    @State private var rooms: [ChatRoomItem] = []
    @State private var dms: [ChatDMUnread] = []
    @State private var loading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 6) {
                    Circle()
                        .fill(socket.connected ? palette.green : palette.warning)
                        .frame(width: 8, height: 8)
                    Text(socket.connected ? "实时连接中" : (socket.connecting ? "正在连接…" : "正在重连…"))
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                    Spacer()
                }
                .padding(.horizontal, 2)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await reload() } }
                }
                if loading && rooms.isEmpty && dms.isEmpty {
                    LoadingBlock()
                } else {
                    let unreadDMs = dms.filter { ($0.unread ?? 0) > 0 }
                    let allDMs = dms
                    if !allDMs.isEmpty {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 8) {
                                SectionTitle(title: "私聊", trailing: unreadDMs.isEmpty ? nil : "\(unreadDMs.count) 人未读")
                                ForEach(allDMs) { dm in
                                    NavigationLink {
                                        ChatRoomView(mode: .dm(peerId: dm.id, name: dm.displayName), socket: socket)
                                    } label: {
                                        dmRow(dm, palette: palette)
                                    }
                                    .buttonStyle(.plain)
                                    if dm.id != allDMs.last?.id {
                                        Divider().overlay(palette.border)
                                    }
                                }
                            }
                        }
                    }
                    CardBox(padding: 14) {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionTitle(title: "家庭房间")
                            if rooms.isEmpty {
                                Text("亲友圈里加入其他家庭后,就能在家庭房间里聊天。")
                                    .font(.footnote)
                                    .foregroundStyle(palette.textSecondary)
                            } else {
                                ForEach(rooms) { room in
                                    NavigationLink {
                                        ChatRoomView(mode: .family(room), socket: socket)
                                    } label: {
                                        roomRow(room, palette: palette)
                                    }
                                    .buttonStyle(.plain)
                                    if room.id != rooms.last?.id {
                                        Divider().overlay(palette.border)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("聊天")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if let token = await env.session.validAccessToken() {
                socket.connect(token: token)
            }
            await reload()
        }
        .onDisappear {
            socket.disconnect()
        }
        .refreshable { await reload() }
        .onChange(of: socket.incoming.count) { _, _ in
            Task { await reload() }
        }
    }

    private func roomRow(_ room: ChatRoomItem, palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            avatar(path: room.coverImage, fallbackSymbol: "person.3.fill", palette: palette)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(room.displayName)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    if room.selfRoom == true {
                        TagChip(text: "本家", tint: palette.brand)
                    }
                }
                Text(room.selfRoom == true ? "家庭成员群聊" : "亲友圈家庭房间")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }
            Spacer()
            if let unread = room.unread, unread > 0 {
                Text("\(unread)")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 3)
                    .background(palette.danger, in: Capsule())
            }
            Image(systemName: "chevron.right")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.vertical, 4)
    }

    private func dmRow(_ dm: ChatDMUnread, palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            avatar(path: dm.avatar, fallbackSymbol: "person.fill", palette: palette)
            VStack(alignment: .leading, spacing: 2) {
                Text(dm.displayName)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.text)
                if let last = dm.lastMsg, let content = last.content, !content.isEmpty {
                    Text(content)
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            Spacer()
            if let unread = dm.unread, unread > 0 {
                Text("\(unread)")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 3)
                    .background(palette.danger, in: Capsule())
            }
            Image(systemName: "chevron.right")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.vertical, 4)
    }

    private func avatar(path: String?, fallbackSymbol: String, palette: ThemePalette) -> some View {
        Group {
            if let path, !path.isEmpty {
                RemoteImage(path: path, contentMode: .fill, thumbnail: true)
            } else {
                Rectangle()
                    .fill(palette.brand.opacity(0.12))
                    .overlay(
                        Image(systemName: fallbackSymbol)
                            .font(.footnote)
                            .foregroundStyle(palette.brand)
                    )
            }
        }
        .frame(width: 40, height: 40)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func reload() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            rooms = try await env.api.get("/chat/rooms")
            dms = try await env.api.get("/chat/dm/unread")
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 房间消息

/// 单个家庭房间或私聊会话:历史分页、实时收发、自动标记已读。
struct ChatRoomView: View {
    enum Mode {
        case family(ChatRoomItem)
        case dm(peerId: Int64, name: String)
    }

    @Environment(AppEnvironment.self) private var env

    let mode: Mode
    let socket: ChatSocketStore

    @State private var messages: [ChatMessage] = []
    @State private var loading = false
    @State private var loadingMore = false
    @State private var hasMore = true
    @State private var sending = false
    @State private var draft = ""
    @State private var errorText: String?

    private var familyId: Int64? {
        if case .family(let room) = mode { return room.familyId }
        return nil
    }

    private var peerId: Int64? {
        if case .dm(let peerId, _) = mode { return peerId }
        return nil
    }

    private var title: String {
        switch mode {
        case .family(let room): return room.displayName
        case .dm(_, let name): return name
        }
    }

    private var myId: Int64? { env.session.user?.id }

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await loadInitial() } }
                    .padding(.horizontal, 12)
                    .padding(.top, 8)
            }
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                        if hasMore && !messages.isEmpty {
                            Button(loadingMore ? "加载中…" : "加载更早的消息") {
                                Task { await loadMore() }
                            }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.brand)
                            .frame(maxWidth: .infinity)
                            .disabled(loadingMore)
                        }
                        if loading && messages.isEmpty {
                            LoadingBlock()
                        } else if messages.isEmpty {
                            EmptyStateView(icon: "bubble.left.and.bubble.right", title: "还没有消息", message: "说点什么打个招呼。")
                        } else {
                            ForEach(messages) { message in
                                messageRow(message, palette: palette).id(message.id)
                            }
                        }
                    }
                    .ihomyCardList()
                }
                .onChange(of: messages.count) { _, _ in
                    if let last = messages.last {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo(last.id, anchor: .bottom)
                        }
                    }
                }
            }
            .ihomyPageBackground(palette)
            composer(palette: palette)
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await loadInitial()
        }
        .onChange(of: socket.incoming.count) { _, _ in
            mergeIncoming()
        }
    }

    private func composer(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            TextField("说点什么…", text: $draft, axis: .vertical)
                .lineLimit(1...4)
                .font(.subheadline)
                .ihomyField(palette: palette)
                .submitLabel(.send)
                .onSubmit { Task { await send() } }
            Button {
                Task { await send() }
            } label: {
                Image(systemName: "paperplane.fill")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(palette.brandText)
                    .padding(10)
                    .background(palette.brand, in: Circle())
                    .opacity(canSend ? 1 : 0.4)
            }
            .disabled(!canSend)
            .accessibilityLabel("发送")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.background)
        .overlay(alignment: .top) {
            Divider().overlay(palette.border)
        }
    }

    private var canSend: Bool {
        !sending && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func messageRow(_ message: ChatMessage, palette: ThemePalette) -> some View {
        let mine = message.senderId == myId
        return HStack(alignment: .top, spacing: 8) {
            if mine { Spacer(minLength: 44) }
            if !mine {
                Group {
                    if let avatar = message.senderAvatar, !avatar.isEmpty {
                        RemoteImage(path: avatar, contentMode: .fill, thumbnail: true)
                    } else {
                        Rectangle()
                            .fill(palette.brand.opacity(0.12))
                            .overlay(
                                Image(systemName: "person.fill")
                                    .font(.caption2)
                                    .foregroundStyle(palette.brand)
                            )
                    }
                }
                .frame(width: 32, height: 32)
                .clipShape(Circle())
            }
            VStack(alignment: mine ? .trailing : .leading, spacing: 3) {
                if !mine {
                    HStack(spacing: 4) {
                        Text(message.senderName ?? "成员")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(palette.textSecondary)
                        if let family = message.senderFamilyName, !family.isEmpty {
                            Text("(\(family))")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                }
                Text(displayText(message))
                    .font(.subheadline)
                    .foregroundStyle(mine ? palette.brandText : palette.text)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(mine ? palette.brand : palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(mine ? .clear : palette.border, lineWidth: 1)
                    )
                    .textSelection(.enabled)
                if let createdAt = message.createdAt {
                    Text(clockText(createdAt))
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            if !mine { Spacer(minLength: 44) }
        }
        .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
    }

    private func clockText(_ raw: String) -> String {
        if raw.count >= 16 {
            return String(raw.dropFirst(11).prefix(5))
        }
        return raw
    }

    private func displayText(_ message: ChatMessage) -> String {
        let content = message.content ?? ""
        switch message.msgType {
        case "IMAGE": return content.isEmpty ? "[图片]" : content
        case "LINK": return content.isEmpty ? "[链接]" : content
        case "CARD": return content.isEmpty ? "[卡片]" : content
        case "GAME_INVITE": return "🎮 一起玩:\(content)"
        case "CALL": return "📞 通话记录:\(content)"
        default: return content
        }
    }

    private func matches(_ message: ChatMessage) -> Bool {
        if let familyId {
            return message.familyId == familyId && message.dm == nil
        }
        if let peerId {
            if let target = message.dm?.userId {
                return target == peerId || message.senderId == peerId
            }
            return message.senderId == peerId || message.recipientId == peerId
        }
        return false
    }

    private func mergeIncoming() {
        let incoming = socket.incoming.filter(matches)
        guard !incoming.isEmpty else { return }
        for message in incoming where !messages.contains(where: { $0.id == message.id }) {
            messages.append(message)
        }
        messages.sort { $0.id < $1.id }
        if let last = messages.last {
            Task { await markRead(lastId: last.id) }
        }
    }

    private func loadInitial() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let history = try await fetchHistory(beforeId: nil)
            messages = history.sorted { $0.id < $1.id }
            hasMore = history.count >= 50
            mergeIncoming()
            if let last = messages.last {
                await markRead(lastId: last.id)
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadMore() async {
        guard let oldest = messages.first?.id else { return }
        loadingMore = true
        defer { loadingMore = false }
        do {
            let history = try await fetchHistory(beforeId: oldest)
            let fresh = history.filter { item in !messages.contains(where: { $0.id == item.id }) }
            messages.insert(contentsOf: fresh, at: 0)
            messages.sort { $0.id < $1.id }
            hasMore = history.count >= 50
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func fetchHistory(beforeId: Int64?) async throws -> [ChatMessage] {
        if let peerId {
            var query = [
                URLQueryItem(name: "peerId", value: "\(peerId)"),
                URLQueryItem(name: "limit", value: "50")
            ]
            if let beforeId { query.append(URLQueryItem(name: "beforeId", value: "\(beforeId)")) }
            return try await env.api.get("/chat/dm/history", query: query)
        }
        var query = [URLQueryItem(name: "limit", value: "50")]
        if let familyId { query.append(URLQueryItem(name: "familyId", value: "\(familyId)")) }
        if let beforeId { query.append(URLQueryItem(name: "beforeId", value: "\(beforeId)")) }
        return try await env.api.get("/chat/history", query: query)
    }

    private func markRead(lastId: Int64) async {
        if let familyId {
            try? await env.api.postVoid("/chat/read", body: ChatReadRequest(familyId: familyId, msgId: lastId, peerId: nil))
        } else if let peerId {
            let _: ChatReadResult? = try? await env.api.post("/chat/dm/read", body: ChatReadRequest(familyId: nil, msgId: nil, peerId: peerId))
        }
    }

    private func send() async {
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !sending else { return }
        if !socket.connected {
            if let token = await env.session.validAccessToken() {
                socket.connect(token: token)
            }
            try? await Task.sleep(for: .milliseconds(300))
        }
        guard socket.connected else {
            errorText = "连接尚未就绪，请稍后重试"
            return
        }
        sending = true
        defer { sending = false }
        socket.send(content: text, familyId: familyId, dmUserId: peerId)
        draft = ""
    }
}
