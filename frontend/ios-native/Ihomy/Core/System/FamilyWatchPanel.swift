#if IHOMY_WATCH
import Foundation

/// 仅跟做窗口存在期间可用。每次步骤、计时或页面状态变化产生新的版本。
@MainActor
struct FamilyWatchGuide {
    let owner: UUID
    let revision = UUID()
    let content: WristKitchen
    let apply: @MainActor (WristAction) -> Bool
}

@MainActor
struct FamilyWatchPanel {
    let snapshot: WristSnapshot
    private var reminders: [UUID: (key: String, title: String, time: Date?)] = [:]
    private var items: [UUID: FamilyShoppingItem] = [:]
    private var guideRevision: UUID?
    private var countdown: Double?
    private(set) var count = 0
    private(set) var next: Date?

    static func load(_ page: WristPage, actions: FamilyActions, guide: @MainActor () -> FamilyWatchGuide?) async throws -> Self {
        let home: FamilyInfo = try await actions.api.get("/family")
        try actions.verify()
        guard home.id == actions.family else { throw FamilyActions.Failure.unavailable }
        let name = String((home.name ?? "当前家庭").prefix(40))
        let day = IhomyDate.string(Date())
        let today = page == .today ? try await actions.today() : []
        let shopping = page == .shopping ? try await actions.shopping() : []
        try actions.verify()
        let now = Date()
        guard IhomyDate.string(now) == day else { throw FamilyActions.Failure.outdated }
        var content = WristSnapshot(ticket: UUID(), issued: now, page: page, family: name)
        var references: [UUID: (key: String, title: String, time: Date?)] = [:]
        var purchases: [UUID: FamilyShoppingItem] = [:]
        var revision: UUID?
        var timer: Double?
        var next: Date?
        var count = 0
        switch page {
        case .today:
            let entries = today.compactMap { item -> (ScheduleItem, LocalOccurrence)? in
                guard let local = LocalOccurrence(item) else { return nil }
                return (item, local)
            }
            // 下一项排在首位，其后是全天和已经错过的事项，均保留可见的时间。
            func order(_ entry: LocalOccurrence) -> (Int, Date, String) {
                (entry.allDay ? 1 : (entry.start >= now ? 0 : 2), entry.start, entry.key)
            }
            let ordered = entries.sorted { order($0.1) < order($1.1) }
            count = ordered.count
            next = ordered.first(where: { !$0.1.allDay && $0.1.start > now })?.1.start
            content.more = count > WristSnapshot.pageSize
            for (item, local) in ordered.prefix(WristSnapshot.pageSize) {
                let id = UUID()
                let time = local.allDay ? nil : local.start
                if let key = FamilyReminderKey(local.key, today: day), key.id == item.rawId, key.kind == item.kind {
                    references[id] = (local.key, item.displayTitle, time)
                }
                content.rows.append(WristItem(id: id, title: String(item.displayTitle.prefix(100)),
                                              time: time, actionable: references[id] != nil))
            }
        case .shopping:
            content.more = shopping.count > WristSnapshot.pageSize
            for item in shopping.prefix(WristSnapshot.pageSize) {
                let id = UUID()
                purchases[id] = item
                content.rows.append(WristItem(id: id, title: item.title, time: nil, actionable: true))
            }
        case .kitchen:
            if let guide = guide() {
                revision = guide.revision
                content.kitchen = guide.content
            } else {
                let end = KitchenCountdown.shared.end(for: actions.env.session)
                if KitchenCountdown.valid(end, now: now.timeIntervalSince1970 * 1000) {
                    timer = end
                    content.kitchen = WristKitchen(name: "厨房计时", end: Date(timeIntervalSince1970: end / 1000))
                }
            }
        }
        return Self(snapshot: content, reminders: references, items: purchases, guideRevision: revision,
                    countdown: timer, count: count, next: next)
    }

    func apply(_ request: WristRequest, actions: FamilyActions, guide: FamilyWatchGuide?) async throws -> WristReply.Status {
        try actions.verify()
        guard snapshot.permits(request, at: Date()) else { return .stale }
        switch request.action {
        case .read: return .stale
        case .complete:
            guard let id = request.row, let record = reminders[id] else { return .stale }
            try await actions.complete(record.key, expectedTitle: record.title,
                                       expectedStart: record.time.map { .timed($0) } ?? .allDay)
        case .purchase:
            guard let id = request.row, let item = items[id] else { return .stale }
            try await actions.purchase(id: item.id, title: item.title)
        case .add:
            guard let text = request.text else { return .stale }
            if try await actions.add(text) == false { return .exists }
        case .previous, .next, .extend, .cancel:
            if let revision = guideRevision {
                guard let guide, revision == guide.revision, guide.apply(request.action) else { return .stale }
            } else {
                guard guide == nil, let end = countdown,
                      KitchenCountdown.shared.adjust(request.action, expected: end, env: actions.env) else { return .stale }
            }
        }
        return .saved
    }
}
#endif
