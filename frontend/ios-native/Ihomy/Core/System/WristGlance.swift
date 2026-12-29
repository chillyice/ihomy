import Foundation

/// 即使连接中断也只传递一次最新的撤销时间与可选数字。携带正文的页面只走即时消息。
struct WristUpdate: Codable, Equatable, Sendable {
    let sent: Date
    let invalidBefore: Date
    let glance: WristGlance?

    func supersedes(_ previous: WristUpdate?, at now: Date) -> Bool {
        guard invalidBefore <= sent, sent.timeIntervalSince(now) <= 3,
              glance.map({ $0.issued >= invalidBefore && $0.issued <= sent }) ?? true else { return false }
        guard let previous else { return true }
        return sent > previous.sent && invalidBefore >= previous.invalidBefore
    }
}

/// 这是表盘可见的全部内容。默认两项都不选，时间到期后不再显示旧值。
struct WristGlance: Codable, Equatable, Sendable {
    let issued: Date
    let count: Int?
    let next: Date?

    static let lifetime: TimeInterval = 15 * 60
    var expiry: Date { issued.addingTimeInterval(Self.lifetime) }

    func visible(at now: Date, calendar: Calendar = .current) -> WristGlance? {
        guard issued <= now, now < expiry, calendar.isDate(issued, inSameDayAs: now) else { return nil }
        let number = count.flatMap { $0 >= 0 ? $0 : nil }
        let time = next.flatMap { $0 > now && calendar.isDate($0, inSameDayAs: now) ? $0 : nil }
        guard number != nil || time != nil else { return nil }
        return WristGlance(issued: issued, count: number, next: time)
    }
}
