import Foundation

/// 网页只能驱动通话显示，不能申请通话权限或控制接听。
enum HostedCallSignal: Equatable {
    case ended
    case connected(Date, video: Bool, muted: Bool)

    init?(_ payload: [String: Any], at now: Date = Date()) {
        guard let start = payload["startedAt"] as? Double, start.isFinite else { return nil }
        if start == 0 { self = .ended; return }
        let date = Date(timeIntervalSince1970: start / 1000)
        guard start > 0, date <= now, now.timeIntervalSince(date) < 8 * 3600,
              let video = payload["video"] as? Bool, let muted = payload["muted"] as? Bool else { return nil }
        self = .connected(date, video: video, muted: muted)
    }
}
