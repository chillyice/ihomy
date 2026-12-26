import Foundation

// MARK: - 接口模型(/share/received/summary、/share/received)

struct SharedThingsSummaryItem: Decodable, Identifiable {
    let type: String
    let count: Int

    var id: String { type }
}

struct SharedThingsSource: Decodable {
    let familyId: Int64?
    let familyName: String?
    let familyCoverImage: String?
    let alias: String?
    let contentId: Int64?
}

struct SharedThingsItem: Decodable, Identifiable {
    let type: String
    let contentId: Int64
    let title: String?
    let summary: String?
    let coverUrl: String?
    let createdAt: String?
    let sharedAt: String?
    let sharedFrom: SharedThingsSource?
    let readOnly: Bool?

    var id: String { "\(type)-\(contentId)" }

    /// 与 Web `item.title || t('shared.untitled')` 同口径。
    var displayTitle: String {
        if let title, !title.isEmpty { return title }
        return "未命名内容"
    }

    /// 与 Web `v-if="item.summary"` 同口径。
    var displaySummary: String? {
        guard let summary, !summary.isEmpty else { return nil }
        return summary
    }

    /// 与 Web `item.sharedAt || item.createdAt` 同口径。
    var displayTimeRaw: String? {
        if let sharedAt, !sharedAt.isEmpty { return sharedAt }
        if let createdAt, !createdAt.isEmpty { return createdAt }
        return nil
    }

    /// 与 Web `s?.alias || s?.familyName || t('shared.unknownFamily')` 同口径。
    var sourceName: String {
        guard let source = sharedFrom else { return "亲友家庭" }
        if let alias = source.alias, !alias.isEmpty { return alias }
        if let familyName = source.familyName, !familyName.isEmpty { return familyName }
        return "亲友家庭"
    }
}

struct SharedThingsResponse: Decodable {
    let type: String?
    let page: Int?
    let size: Int?
    let total: Int?
    let items: [SharedThingsItem]?
}

// MARK: - Web 文案与展示口径

enum SharedThingsCatalog {
    /// 逐条对应 Web `TYPE_LABEL`(shared.typePhoto 等)。
    private static let typeLabels: [String: String] = [
        "photo": "照片",
        "album": "相册",
        "blog": "博客",
        "diary": "日记",
        "video": "视频",
        "wish": "愿望",
        "book": "图书",
        "anniversary": "纪念日",
        "reminder": "提醒",
        "game": "游戏",
        "item": "物品"
    ]

    static func typeLabel(_ type: String) -> String {
        typeLabels[type] ?? "内容"
    }
}

enum SharedThingsFormat {
    private static let isoFormatters: [ISO8601DateFormatter] = {
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let plain = ISO8601DateFormatter()
        plain.formatOptions = [.withInternetDateTime]
        return [fractional, plain]
    }()

    private static let plainFormatters: [DateFormatter] = {
        let formats = [
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSSSS",
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        ]
        return formats.map { format in
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.timeZone = TimeZone.current
            formatter.dateFormat = format
            return formatter
        }
    }()

    static func parseDate(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return nil }
        for formatter in isoFormatters {
            if let date = formatter.date(from: text) { return date }
        }
        for formatter in plainFormatters {
            if let date = formatter.date(from: text) { return date }
        }
        return nil
    }

    /// 与 Web `formatRelativeTime` 同口径:刚才 / N 分钟前 / N 小时前 / N 天前。
    static func relativeTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        guard let date = parseDate(raw) else { return raw }
        let diff = Date().timeIntervalSince(date)
        if diff < 60 { return "刚才" }
        if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
        if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
        return "\(Int(diff / 86400)) 天前"
    }

    /// 与 Web `open(item)` 同口径,映射到原生模块路由。
    static func route(for item: SharedThingsItem) -> NativeRoute? {
        switch item.type {
        case "blog":
            return .blogDetail(String(item.contentId))
        case "diary":
            return .diary
        case "photo", "album":
            return .album
        case "video":
            return .cinema
        case "wish":
            return .wish
        case "book":
            return .library
        case "anniversary":
            return .anniversary
        case "reminder":
            return .reminder
        case "game":
            return .games
        case "item":
            return .kitchenIngredients
        default:
            return nil
        }
    }
}

// MARK: - 页码条(Element Plus small pager 口径)

enum SharedThingsPagerSlot: Identifiable, Hashable {
    case page(Int)
    case morePrev
    case moreNext

    var id: String {
        switch self {
        case .page(let value): return "page-\(value)"
        case .morePrev: return "more-prev"
        case .moreNext: return "more-next"
        }
    }
}

enum SharedThingsPager {
    /// 最多展示 7 格:总数 ≤ 7 全列,否则首尾 + 当前页窗口 + 可点击省略号。
    static func slots(current: Int, pageCount: Int) -> [SharedThingsPagerSlot] {
        let count = max(1, pageCount)
        let cur = min(max(1, current), count)
        if count <= 7 {
            return (1...count).map { .page($0) }
        }
        if cur <= 4 {
            return [.page(1), .page(2), .page(3), .page(4), .page(5), .moreNext, .page(count)]
        }
        if cur >= count - 3 {
            return [
                .page(1), .morePrev,
                .page(count - 4), .page(count - 3), .page(count - 2), .page(count - 1), .page(count)
            ]
        }
        return [
            .page(1), .morePrev,
            .page(cur - 1), .page(cur), .page(cur + 1),
            .moreNext, .page(count)
        ]
    }

    /// 省略号一次跳 5 页(与 Element Plus pager 快进/快退一致)。
    static func quickTarget(_ slot: SharedThingsPagerSlot, current: Int, pageCount: Int) -> Int? {
        let count = max(1, pageCount)
        let cur = min(max(1, current), count)
        switch slot {
        case .morePrev:
            return max(1, cur - 5)
        case .moreNext:
            return min(count, cur + 5)
        case .page:
            return nil
        }
    }
}
