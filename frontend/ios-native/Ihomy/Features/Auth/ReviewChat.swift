import Foundation
import Observation

/// An explicit foreground conversation. No daily ChatStore, device binding, cache or replay.
@MainActor
@Observable
final class ReviewChat {
    private(set) var rows: [ChatMessage] = []
    private(set) var title: String?
    private(set) var status: String?
    private(set) var sending = false
    var draft = ""
    private var invitation: (from: Int64, id: String, received: TimeInterval)?
    var canDecline: Bool { invitation != nil }
    @ObservationIgnored private var socket: URLSessionWebSocketTask?
    @ObservationIgnored private var reader: Task<Void, Never>?
    @ObservationIgnored private var heartbeat: Task<Void, Never>?
    @ObservationIgnored private var lastPacket = ProcessInfo.processInfo.systemUptime
    @ObservationIgnored private var canSend: (() -> Bool)?
    @ObservationIgnored private var destination: Int64?
    @ObservationIgnored private var family: Int64 = 0

    nonisolated static func endpoint(_ origin: URL) -> URL? {
        guard DemoWorkspaceSite.validated(origin.absoluteString) == origin,
              var components = URLComponents(url: origin, resolvingAgainstBaseURL: false) else { return nil }
        components.scheme = "wss"
        components.path = "/api/ws/chat"
        return components.url
    }

    nonisolated static func matches(_ row: ChatMessage, actor: Int64, family: Int64, peer: Int64?) -> Bool {
        guard row.id > 0, let sender = row.senderId, sender > 0 else { return false }
        if let peer {
            guard peer > 0, peer != actor, row.dm == nil || row.dm?.userId == peer else { return false }
            return (sender == actor && row.recipientId == peer) || (sender == peer && row.recipientId == actor)
        }
        return row.familyId == family && row.recipientId == nil && row.dm == nil
    }

    private struct Frame<Body: Decodable>: Decodable {
        let type: String
        let data: Body
    }
    private struct Ready: Decodable {
        let cycle: String
        let actor: Int64
        let family: Int64
    }
    nonisolated static func admits(_ data: Data, cycle: String, actor: Int64, family: Int64) -> Bool {
        guard actor > 0, family > 0, NativeReviewConnection.validCycle(cycle),
              let frame = try? JSONDecoder().decode(Frame<Ready>.self, from: data) else { return false }
        return frame.type == "review-ready" && frame.data.cycle == cycle &&
            frame.data.actor == actor && frame.data.family == family
    }

    func open(connection: NativeReviewConnection, access: String, actor: Int64, family: Int64,
              peer: Int64?, label: String, history: () async throws -> [ChatMessage],
              current: @escaping @MainActor () -> Bool) async throws {
        close()
        guard let url = Self.endpoint(connection.origin), let expires = JWT.payload(access)?.exp,
              !JWT.isExpired(access), current(), peer == nil || (peer != actor && (peer ?? 0) > 0)
        else { throw APIError.invalidURL }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12)
        request.setValue(connection.cycle, forHTTPHeaderField: "X-Ihomy-Review-Cycle")
        request.setValue("Bearer " + access, forHTTPHeaderField: "Authorization")
        let task = connection.network.webSocketTask(with: request)
        socket = task
        task.maximumMessageSize = 128 * 1024
        task.resume()
        let deadline = Task {
            try? await Task.sleep(nanoseconds: 15_000_000_000)
            if !Task.isCancelled { task.cancel(with: .goingAway, reason: nil) }
        }
        defer { deadline.cancel() }
        do {
            let frame = try await Self.read(task)
            guard socket === task, current(), Self.admits(frame, cycle: connection.cycle, actor: actor, family: family)
            else { throw APIError.invalidURL }
            // Connect first so messages received during the history fetch remain queued.
            let initial = try await history()
            try Task.checkCancellation()
            guard socket === task, current(), task.state == .running else { throw CancellationError() }
            canSend = { current() && Date().timeIntervalSince1970 < expires }
            destination = peer
            self.family = family
            title = label
            rows = chatMergeMessages([], initial.filter { Self.matches($0, actor: actor, family: family, peer: peer) })
            lastPacket = ProcessInfo.processInfo.systemUptime
            reader = Task { [weak self] in
                do {
                    while !Task.isCancelled {
                        let data = try await Self.read(task)
                        guard let self, self.socket === task else { return }
                        guard current(), Date().timeIntervalSince1970 < expires else { throw CancellationError() }
                        self.lastPacket = ProcessInfo.processInfo.systemUptime
                        try await self.receive(data, task: task, actor: actor)
                    }
                } catch { self?.failed(task) }
            }
            heartbeat = Task { [weak self] in
                do {
                    while !Task.isCancelled {
                        try await Task.sleep(nanoseconds: 15_000_000_000)
                        guard let self, self.socket === task else { return }
                        guard current(), Date().timeIntervalSince1970 < expires,
                              ProcessInfo.processInfo.systemUptime - self.lastPacket < 45 else { throw CancellationError() }
                        try await task.send(.string(#"{"type":"ping"}"#))
                    }
                } catch { self?.failed(task) }
            }
        } catch {
            failed(task)
            throw error
        }
    }

    private static func read(_ task: URLSessionWebSocketTask) async throws -> Data {
        guard case .string(let text) = try await task.receive() else { throw APIError.invalidURL }
        return Data(text.utf8)
    }

    private func receive(_ data: Data, task: URLSessionWebSocketTask, actor: Int64) async throws {
        guard let envelope = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = envelope["type"] as? String else { throw APIError.invalidURL }
        switch type {
        case "message":
            let row = try JSONDecoder().decode(Frame<ChatMessage>.self, from: data).data
            if Self.matches(row, actor: actor, family: family, peer: destination) {
                rows = chatMergeMessages(rows, [row])
            }
        case "room-preference":
            close()
            status = "通信保护已更新，请重新打开对话。"
        case "call-signal":
            guard let body = envelope["data"] as? [String: Any], let event = body["event"] as? String,
                  chatInt64(body["to"]) == actor, let from = chatInt64(body["from"]), from > 0, from != actor,
                  let id = body["callId"] as? String, !id.isEmpty, id.utf16.count <= 64 else { return }
            if event == "leave" || event == "end" {
                if invitation?.id == id && invitation?.from == from {
                    invitation = nil
                    status = "演示来电已结束。"
                }
                return
            }
            guard event == "invite" else { return }
            // Never route review signaling to CallKit, a WebView, or device media.
            invitation = (from, id, ProcessInfo.processInfo.systemUptime)
            status = "收到演示来电。可回复忙线，不会启用麦克风和相机。"
        case "error":
            status = "服务器未接受请求，请核对通信保护或重新打开对话。"
        default: break
        }
    }

    private func sendPacket(_ task: URLSessionWebSocketTask, type: String, data: [String: Any]) async throws {
        guard socket === task, canSend?() == true, task.state == .running else { throw CancellationError() }
        let bytes = try JSONSerialization.data(withJSONObject: ["type": type, "data": data])
        try await task.send(.string(String(decoding: bytes, as: UTF8.self)))
    }

    func decline() async {
        guard let task = socket, let call = invitation else { return }
        invitation = nil
        guard ProcessInfo.processInfo.systemUptime - call.received < 25 else {
            status = "邀请已过期。"
            return
        }
        do {
            try await sendPacket(task, type: "call-signal",
                                 data: ["event": "busy", "to": call.from, "callId": call.id])
            if socket === task { status = "已回复忙线。" }
        } catch { failed(task) }
    }

    func send() async {
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.utf16.count <= ChatRules.draftMax, !sending, let task = socket else { return }
        var data: [String: Any] = ["content": text]
        if let destination { data["dm"] = ["userId": destination] }
        else { data["familyId"] = family }
        sending = true
        status = nil
        do {
            try await sendPacket(task, type: "message", data: data)
            guard socket === task else { return }
            sending = false
            if draft.trimmingCharacters(in: .whitespacesAndNewlines) == text { draft = "" }
        } catch { failed(task) }
    }

    private func failed(_ task: URLSessionWebSocketTask) {
        guard socket === task else { return }
        close()
        status = "演示连接已断开。请重新打开对话，先核对记录再发送。"
    }

    func close() {
        let prior = socket
        socket = nil
        reader?.cancel()
        reader = nil
        heartbeat?.cancel()
        heartbeat = nil
        prior?.cancel(with: .goingAway, reason: nil)
        rows = []
        title = nil
        draft = ""
        status = nil
        invitation = nil
        canSend = nil
        destination = nil
        family = 0
        sending = false
    }
}
