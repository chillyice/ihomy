import Foundation

/// 手机把本次页面内的临时行号映射到实际记录。手表不能指定账号、家庭、网址或数据库主键。
enum WristPage: String, Codable, Hashable, Sendable {
    case today, shopping, kitchen
}

enum WristAction: String, Codable, Sendable {
    case read, complete, purchase, add, previous, next, extend, cancel
}

struct WristRequest: Codable, Sendable {
    let id: UUID
    let sent: Date
    let page: WristPage
    let action: WristAction
    var ticket: UUID?
    var row: UUID?
    var text: String?
    // 读取没有行票据，须回传手机最近一次允许访问的时间。时钟偏差不能跨越换号或撤权。
    var access: Date?

    func valid(at now: Date, since boundary: Date? = nil) -> Bool {
        if action == .read, let boundary, access != boundary { return false }
        guard (-3...15).contains(now.timeIntervalSince(sent)) else { return false }
        if action == .read { return ticket == nil && row == nil && text == nil }
        guard ticket != nil else { return false }
        switch (page, action) {
        case (.today, .complete), (.shopping, .purchase): return row != nil && text == nil
        case (.shopping, .add): return row == nil && text.flatMap(FamilyActionInput.label) != nil
        case (.kitchen, .previous), (.kitchen, .next), (.kitchen, .extend), (.kitchen, .cancel):
            return row == nil && text == nil
        default: return false
        }
    }
}

struct WristItem: Codable, Identifiable, Equatable, Sendable {
    let id: UUID
    let title: String
    let time: Date?
    let actionable: Bool
}

struct WristKitchen: Codable, Equatable, Sendable {
    let name: String
    var step: Int?
    var total: Int?
    var instruction: String?
    var timerStep: Int?
    var end: Date?
    var paused: Int?

    func accepts(_ action: WristAction, now: Date) -> Bool {
        switch action {
        case .previous: return (step ?? 1) > 1
        case .next: return (step ?? 1) < (total ?? 0)
        case .extend, .cancel:
            if let end { return end > now }
            return (paused ?? 0) > 0
        default: return false
        }
    }
}

struct WristSnapshot: Codable, Sendable {
    static let lifetime: TimeInterval = 90
    static let pageSize = 48
    let ticket: UUID
    let issued: Date
    let page: WristPage
    let family: String
    var rows: [WristItem] = []
    var more = false
    var kitchen: WristKitchen?

    var expiry: Date { issued.addingTimeInterval(Self.lifetime) }

    func current(at now: Date, calendar: Calendar = .current) -> Bool {
        (-3..<Self.lifetime).contains(now.timeIntervalSince(issued)) && calendar.isDate(issued, inSameDayAs: now)
    }

    func permits(_ request: WristRequest, at now: Date) -> Bool {
        guard request.valid(at: now), request.page == page, request.ticket == ticket,
              current(at: now) else { return false }
        switch request.action {
        case .read: return false
        case .add: return true
        case .complete, .purchase: return rows.contains { $0.id == request.row && $0.actionable }
        default: return kitchen?.accepts(request.action, now: now) == true
        }
    }
}

/// 只回传固定状态，不把接口报错或登录信息发给手表。
struct WristReply: Codable, Sendable {
    enum Status: String, Codable, Sendable { case ready, saved, exists, stale, unavailable, uncertain }
    let id: UUID
    let status: Status
    var snapshot: WristSnapshot?

    func matches(_ request: WristRequest, at now: Date) -> Bool {
        guard request.id == id, (-3...25).contains(now.timeIntervalSince(request.sent)) else { return false }
        if status == .ready {
            return request.action == .read && snapshot?.page == request.page && snapshot?.current(at: now) == true
        }
        guard snapshot == nil else { return false }
        if status == .saved { return request.action != .read }
        if status == .exists { return request.action == .add }
        return true
    }
}
