import Foundation
import Combine
import WatchConnectivity
import WidgetKit

/// 只发送带回执的即时请求，不保存页面和待办操作。重连只能重新读取。
@MainActor
final class WristClient: NSObject, ObservableObject, WCSessionDelegate {
    @Published private(set) var page = WristPage.today
    @Published private(set) var snapshot: WristSnapshot?
    @Published private(set) var loading = false
    @Published private(set) var notice = ""
    private var active = false
    private var activating = false
    private var request: WristRequest?
    private var timer: Task<Void, Never>?
    private var invalidBefore = Date.distantPast
    private static let offline = "手机不可达，请连接后刷新。"
    private static let unknown = "未确认结果，请刷新核对。不会自动重试。"
    private static let expired = "内容已更新或过期，请重新查看。"

    func activate(_ value: Bool) {
        active = value
        guard value else { clear(""); return }
        guard WCSession.isSupported() else { clear("请先在 iPhone 打开 ihomy。"); return }
        if let latest = WristGlanceStore.latest { invalidBefore = max(invalidBefore, latest.invalidBefore) }
        refresh()
    }

    private func connect() -> Bool {
        guard WCSession.isSupported() else { return false }
        let session = WCSession.default
        if session.delegate !== self { session.delegate = self }
        if session.activationState == .activated { return true }
        if !activating {
            activating = true
            session.activate()
        }
        return false
    }

    /// 冷启动接收手机撤销时只更新表盘。不会在后台请求日程正文或发送操作。
    func acceptPendingUpdates() async {
        guard WCSession.isSupported() else { return }
        _ = connect()
        let session = WCSession.default
        for _ in 0..<50 {
            guard !Task.isCancelled else { return }
            if !activating && (session.activationState != .activated || !session.hasContentPending) { break }
            do { try await Task.sleep(for: .milliseconds(100)) } catch { return }
        }
        guard !Task.isCancelled, session.activationState == .activated else { return }
        if let data = session.receivedApplicationContext["glance"] as? Data { update(data) }
    }

    func select(_ value: WristPage) {
        guard !loading else { return }
        page = value
        refresh()
    }

    func refresh(keeping message: String = "") {
        guard active && !loading else { return }
        clear(message)
        guard connect() else { notice = "正在连接 iPhone…"; return }
        if let latest = WCSession.default.receivedApplicationContext["glance"] as? Data { update(latest) }
        send(WristRequest(id: UUID(), sent: Date(), page: page, action: .read, access: invalidBefore))
    }

    func perform(_ action: WristAction, ticket: UUID, row: UUID? = nil, text: String? = nil) {
        guard active && !loading else { return }
        let now = Date()
        let command = WristRequest(id: UUID(), sent: now, page: page, action: action, ticket: ticket, row: row, text: text)
        guard action != .read, let snapshot, snapshot.issued >= invalidBefore, snapshot.permits(command, at: now) else {
            clear(Self.expired)
            return
        }
        clear("")
        send(command)
    }

    private func clear(_ message: String) {
        timer?.cancel()
        timer = nil
        request = nil
        snapshot = nil
        loading = false
        notice = message
    }

    private func send(_ command: WristRequest) {
        let session = WCSession.default
        guard session.activationState == .activated, session.isReachable,
              let data = try? JSONEncoder().encode(command) else { clear(Self.offline); return }
        request = command
        loading = true
        let key = command.id
        timer = Task { [weak self] in
            do { try await Task.sleep(for: .seconds(20)) } catch { return }
            self?.failed(key)
        }
        session.sendMessageData(data, replyHandler: { [weak self] bytes in
            Task { @MainActor in self?.received(bytes, id: key) }
        }, errorHandler: { [weak self] _ in
            Task { @MainActor in self?.failed(key) }
        })
    }

    private func failed(_ id: UUID) {
        guard let request, request.id == id else { return }
        clear(request.action == .read ? Self.offline : Self.unknown)
    }

    private func received(_ bytes: Data, id: UUID) {
        guard active, let request, request.id == id else { return }
        guard bytes.count <= 60_000, let reply = try? JSONDecoder().decode(WristReply.self, from: bytes),
              reply.matches(request, at: Date()) else { failed(id); return }
        let message = notice
        clear("")
        switch reply.status {
        case .ready:
            guard let pageData = reply.snapshot, pageData.issued >= invalidBefore else { clear(Self.expired); return }
            snapshot = pageData
            notice = message
            let midnight = Calendar.current.dateInterval(of: .day, for: pageData.issued)?.end ?? pageData.expiry
            let remaining = max(0, min(pageData.expiry, midnight).timeIntervalSinceNow)
            timer = Task { [weak self] in
                do { try await Task.sleep(for: .seconds(remaining)) } catch { return }
                if self?.snapshot?.ticket == pageData.ticket { self?.clear(Self.expired) }
            }
        case .saved: refresh(keeping: "已更新")
        case .exists: refresh(keeping: "清单中已有这一项")
        case .stale: notice = Self.expired
        case .unavailable: notice = "请在 iPhone 解锁日常家庭，在「手机客户端」开启连接。"
        case .uncertain: notice = Self.unknown
        }
    }

    private func update(_ data: Data) {
        guard let change = WristGlanceStore.accept(data, now: Date()) else { return }
        WidgetCenter.shared.reloadTimelines(ofKind: WristGlanceStore.kind)
        guard change.invalidBefore > invalidBefore else { return }
        invalidBefore = change.invalidBefore
        if snapshot != nil || request != nil { clear(Self.expired) }
    }

    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState,
                             error: Error?) {
        Task { @MainActor in
            self.activating = false
            guard state == .activated else {
                if self.active { self.clear(Self.offline) }
                return
            }
            if let data = WCSession.default.receivedApplicationContext["glance"] as? Data {
                self.update(data)
            }
            if self.active { self.refresh() }
        }
    }

    nonisolated func sessionReachabilityDidChange(_ session: WCSession) {
        Task { @MainActor in
            guard self.active else { return }
            if WCSession.default.isReachable {
                if self.snapshot == nil && !self.loading { self.refresh() }
            } else if let id = self.request?.id {
                self.failed(id)
            } else {
                self.clear(Self.offline)
            }
        }
    }

    nonisolated func session(_ session: WCSession, didReceiveApplicationContext context: [String: Any]) {
        guard let data = context["glance"] as? Data else { return }
        Task { @MainActor in self.update(data) }
    }
}
