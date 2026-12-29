import Foundation
#if canImport(ActivityKit)
import ActivityKit

/// 实时活动(灵动岛 / 锁屏):语音通话、视频通话与厨房计时。
/// 属性类型在 Shared/IhomyShared.swift,Widget 扩展用同一份定义渲染。
@available(iOS 16.2, *)
@MainActor
enum LiveActivityController {
    private static var timerDeadline: Task<Void, Never>?
    private static var timerRevision = 0

    // MARK: - 通话

    private static var owner: UUID?
    private static var call: Activity<IhomyCallAttributes>?
    private static var callUpdate: Task<Void, Never>?

    static func receive(_ signal: HostedCallSignal, from sender: UUID) {
        switch signal {
        case .ended:
            endCall(from: sender)
        case let .connected(start, video, muted):
            guard ActivityAuthorizationInfo().areActivitiesEnabled else {
                endCall(from: sender)
                return
            }
            let state = IhomyCallAttributes.ContentState(muted: muted)
            let content = ActivityContent(state: state, staleDate: start.addingTimeInterval(8 * 3600))
            if owner == sender, let current = call, current.attributes.video == video,
               current.attributes.startedAt == start {
                let previous = callUpdate
                callUpdate = Task {
                    await previous?.value
                    guard !Task.isCancelled, owner == sender, call?.id == current.id else { return }
                    await current.update(content)
                }
                return
            }
            endCall()
            let attributes = IhomyCallAttributes(startedAt: start, video: video)
            call = try? Activity.request(attributes: attributes, content: content, pushType: nil)
            if call != nil { owner = sender }
        }
    }

    /// 仅结束已捕获的实例。旧网页的关闭回调不能结束之后的另一通电话。
    static func endCall(from sender: UUID? = nil) {
        guard sender == nil || owner == sender else { return }
        callUpdate?.cancel()
        let previous = callUpdate
        let current = call
        callUpdate = nil
        call = nil
        owner = nil
        guard let current else { return }
        Task {
            await previous?.value
            await current.end(nil, dismissalPolicy: .immediate)
        }
    }

    static func clearOrphanedCalls() {
        for orphan in Activity<IhomyCallAttributes>.activities where orphan.id != call?.id {
            Task { await orphan.end(nil, dismissalPolicy: .immediate) }
        }
    }

    // MARK: - 厨房计时

    /// 与旧 Capacitor 壳同一策略:同一时间只保留一个计时活动,到点由系统收起,
    /// 恢复前台时再次核对(页面可能被刷新 / 取消)。
    @discardableResult
    static func reconcileTimer(end: Date, limit: TimeInterval) async -> Bool {
        timerRevision += 1
        let requestID = timerRevision
        timerDeadline?.cancel()
        let enabled = end > Date() && end.timeIntervalSinceNow <= limit && ActivityAuthorizationInfo().areActivitiesEnabled
        var keep: Activity<IhomyTimerAttributes>?
        for activity in Activity<IhomyTimerAttributes>.activities where activity.attributes.mealTitle == nil {
            if enabled && keep == nil && activity.attributes.end == end {
                keep = activity
            } else {
                await activity.end(nil, dismissalPolicy: .immediate)
                guard requestID == timerRevision else { return false }
            }
        }
        let start = Date()
        guard enabled, start < end else { return false }
        let active: Activity<IhomyTimerAttributes>
        if let keep {
            active = keep
        } else {
            let state = ActivityContent(state: IhomyTimerAttributes.ContentState(), staleDate: end)
            guard let requested = try? Activity.request(
                attributes: IhomyTimerAttributes(start: start, end: end),
                content: state,
                pushType: nil
            ) else {
                return false
            }
            active = requested
        }
        timerDeadline = Task { @MainActor in
            do { try await Task.sleep(nanoseconds: UInt64(max(0, end.timeIntervalSinceNow) * 1_000_000_000)) }
            catch { return }
            guard requestID == timerRevision else { return }
            await active.end(nil, dismissalPolicy: .immediate)
        }
        return true
    }

    static func endTimer() async {
        timerRevision += 1
        timerDeadline?.cancel()
        for activity in Activity<IhomyTimerAttributes>.activities where activity.attributes.mealTitle == nil {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
    }
}
#endif
