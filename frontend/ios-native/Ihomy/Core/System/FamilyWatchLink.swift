#if IHOMY_WATCH
import Foundation
import Observation
import UIKit
import WatchConnectivity

/// 只有手机持有会话并执行操作。配对切换和退出都要求再次明确开启。
@MainActor @Observable
final class FamilyWatchLink: NSObject, WCSessionDelegate {
    static let shared = FamilyWatchLink()
    static var supported: Bool { WCSession.isSupported() && UIDevice.current.userInterfaceIdiom == .phone }

    private(set) var enabled = false
    private(set) var showCount = false
    private(set) var showNext = false
    private(set) var status: String?
    @ObservationIgnored private weak var environment: AppEnvironment?
    @ObservationIgnored private var owner = ""
    @ObservationIgnored private var generation = -1
    @ObservationIgnored private var flight: UUID?
    @ObservationIgnored private var retired = Date()
    @ObservationIgnored private var panel: FamilyWatchPanel?
    @ObservationIgnored private var expiry: Task<Void, Never>?
    @ObservationIgnored private var lastUpdate = Date.distantPast
    @ObservationIgnored private var guide: FamilyWatchGuide?

    func setEnabled(_ value: Bool, env: AppEnvironment) {
        if !value { stop(); return }
        guard Self.supported, let context = try? FamilyActions(env) else {
            status = "请先解锁并确认当前家庭。"
            return
        }
        environment = env
        owner = context.scope
        generation = context.generation
        enabled = true
        status = "正在检查配对手表…"
        let session = WCSession.default
        session.delegate = self
        if session.activationState == .activated { activated() } else { session.activate() }
    }

    private func activated() {
        guard enabled else { return }
        let session = WCSession.default
        guard session.activationState == .activated, session.isPaired, session.isWatchAppInstalled else {
            stop()
            status = "请先配对 Apple Watch 并安装手表端，再开启连接。"
            return
        }
        status = "已允许配对手表访问当前家庭，需保持手机可达。"
        invalidate()
    }

    func choose(count: Bool, next: Bool) {
        guard enabled, showCount != count || showNext != next else { return }
        showCount = count
        showNext = next
        invalidate()
    }

    func checkAccess(_ env: AppEnvironment, foreground: Bool) {
        guard enabled, environment === env else { return }
        let session = env.session
        guard !session.isReview, owner == session.familyScopeKey, generation == session.sessionGeneration,
              session.isLoggedIn, session.accountGate.phase == .ready else { stop(); return }
        if env.appLock.requiresLock(for: session.user?.id) || (env.appLock.enabled && !foreground) {
            invalidate()
        }
    }

    func detach(_ session: SessionStore) {
        if environment?.session === session { stop() }
    }

    private func stop() {
        if enabled { invalidate() }
        enabled = false
        showCount = false
        showNext = false
        environment = nil
        owner = ""
        generation = -1
        status = nil
    }

    private func discardPanel() {
        panel = nil
        expiry?.cancel()
        expiry = nil
    }

    func invalidate() {
        guard enabled else { return }
        flight = nil
        discardPanel()
        guide = nil
        retired = max(Date(), retired.addingTimeInterval(0.000001))
        publish(nil)
    }

    private func publish(_ glance: WristGlance?) {
        guard enabled, WCSession.default.activationState == .activated, WCSession.default.isPaired,
              WCSession.default.isWatchAppInstalled else { return }
        let stamp = max(Date(), lastUpdate.addingTimeInterval(0.001))
        let update = WristUpdate(sent: stamp, invalidBefore: retired, glance: glance)
        guard let data = try? JSONEncoder().encode(update) else { return }
        do {
            try WCSession.default.updateApplicationContext(["glance": data])
            lastUpdate = stamp
        } catch {
            status = "表盘暂未同步，请连接后打开手表「今天」。"
        }
    }

    func follow(_ current: FamilyWatchGuide, env: AppEnvironment) {
        guard enabled, environment === env, generation == env.session.sessionGeneration,
              owner == env.session.familyScopeKey, (try? FamilyActions(env)) != nil else { return }
        guide = current
    }

    func leaveGuide(_ id: UUID) {
        guard guide?.owner == id else { return }
        guide = nil
        if panel?.snapshot.page == .kitchen { discardPanel() }
    }

    private func check(_ request: WristRequest) throws {
        guard enabled, flight == request.id,
              request.valid(at: Date(), since: retired), let env = environment,
              owner == env.session.familyScopeKey, generation == env.session.sessionGeneration,
              WCSession.default.activationState == .activated, WCSession.default.isPaired,
              WCSession.default.isWatchAppInstalled, WCSession.default.isReachable,
              UIApplication.shared.isProtectedDataAvailable,
              !env.appLock.enabled || UIApplication.shared.applicationState == .active
        else { throw FamilyActions.Failure.unavailable }
    }

    private func receive(_ request: WristRequest) async -> WristReply {
        func result(_ status: WristReply.Status) -> WristReply { WristReply(id: request.id, status: status) }
        guard flight == nil, enabled, let env = environment else { return result(.unavailable) }
        // 给尚未收到最新授权的手表补发清理信号，当前请求不返回任何家庭内容。
        if request.action == .read && request.access != retired {
            if lastUpdate < retired { publish(nil) }
            return result(.stale)
        }
        flight = request.id
        defer { if flight == request.id { flight = nil } }
        var writing = false
        do {
            let initial = panel?.snapshot
            let actions = try FamilyActions(env) { [weak self] in
                guard let self else { throw FamilyActions.Failure.unavailable }
                try self.check(request)
                if request.action != .read, initial?.permits(request, at: Date()) != true {
                    throw FamilyActions.Failure.outdated
                }
            }
            if request.action == .read {
                discardPanel()
                let page = try await FamilyWatchPanel.load(request.page, actions: actions) { self.guide }
                try actions.verify()
                panel = page
                let ticket = page.snapshot.ticket
                expiry = Task { [weak self] in
                    do { try await Task.sleep(for: .seconds(WristSnapshot.lifetime)) } catch { return }
                    if self?.panel?.snapshot.ticket == ticket { self?.discardPanel() }
                }
                if request.page == .today && (showCount || showNext) {
                    publish(WristGlance(issued: page.snapshot.issued, count: showCount ? page.count : nil,
                                        next: showNext ? page.next : nil))
                }
                return WristReply(id: request.id, status: .ready, snapshot: page.snapshot)
            }
            guard let page = panel, page.snapshot.permits(request, at: Date()) else { return result(.stale) }
            // 在第一个挂起点前消费票据。请求超时或执行结果不明时也不自动重放。
            discardPanel()
            writing = true
            let status = try await page.apply(request, actions: actions, guide: guide)
            try actions.verify()
            if request.action == .complete { publish(nil) }
            return result(status)
        } catch FamilyActions.Failure.outdated {
            return result(.stale)
        } catch {
            return result(writing ? .uncertain : .unavailable)
        }
    }

    nonisolated func session(_ session: WCSession, didReceiveMessageData data: Data,
                             replyHandler: @escaping (Data) -> Void) {
        guard data.count <= 2048, let request = try? JSONDecoder().decode(WristRequest.self, from: data) else {
            replyHandler(Data())
            return
        }
        Task { @MainActor in
            let response = await self.receive(request)
            let bytes = (try? JSONEncoder().encode(response)) ?? Data()
            replyHandler(bytes.count <= 60_000 ? bytes : Data())
        }
    }

    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState,
                             error: Error?) {
        Task { @MainActor in self.activated() }
    }

    nonisolated func sessionWatchStateDidChange(_ session: WCSession) {
        Task { @MainActor in self.activated() }
    }

    nonisolated func sessionDidBecomeInactive(_ session: WCSession) {
        Task { @MainActor in self.stop() }
    }

    nonisolated func sessionDidDeactivate(_ session: WCSession) {
        Task { @MainActor in
            self.stop()
            WCSession.default.activate()
        }
    }
}
#endif
