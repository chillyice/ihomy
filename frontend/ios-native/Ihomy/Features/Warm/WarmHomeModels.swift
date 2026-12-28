import SwiftUI

// MARK: - 暖居首页接口模型

/// `/public/home` 聚合返回。
struct WarmPublicHome: Decodable {
    let family: FamilyInfo?
    let isMember: Bool?
    let isDemo: Bool?
    let photos: [PhotoItem]?
    let stats: WarmHomeStats?
}

struct WarmHomeStats: Decodable {
    let memberCount: Int?
    let todayEvent: WarmTodayEvent?
    let upcomingEvents: [WarmUpcomingEvent]?
}

/// 今日纪念日(可空对象,结构见 `HomeStatsService.todayEvent`)。
struct WarmTodayEvent: Decodable {
    let id: Int64?
    let name: String?
    let type: String?
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?
}

/// 首页「纪念日」等即将到来事件;与原生 `TodayEvent` 同源但额外带共享来源。
struct WarmUpcomingEvent: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let label: String
    let calendar: String?
    let date: String
    let days: Int
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?

    var identity: String { "\(type ?? "")-\(id)-\(date)" }
}

/// `/book/summary` 本月收支。
struct WarmBookSummary: Decodable {
    let month: String?
    let income: Double?
    let expense: Double?
    let balance: Double?
    let count: Int?
}

/// `/book/ledger` 近半年趋势只需要 `byMonth`。
struct WarmLedgerResponse: Decodable {
    let byMonth: [WarmLedgerMonth]?
}

struct WarmLedgerMonth: Decodable {
    let month: String?
    let income: Double?
    let expense: Double?
}

struct WarmDailyImage: Decodable {
    let url: String?
    let copyright: String?
}

struct WarmDailyKnowledge: Decodable {
    let content: String?
}

/// 每日一图 / 每日知识展示偏好(Web `localStorage['ihomy-daily']`,默认两个都开)。
struct WarmDailyPrefs {
    let imageOn: Bool
    let knowledgeOn: Bool
    let types: [String]

    static func load() -> WarmDailyPrefs {
        let raw = UserDefaults.standard.string(forKey: "ihomy-daily")
        guard let data = raw?.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return WarmDailyPrefs(imageOn: true, knowledgeOn: true, types: ["history", "life"])
        }
        let imageOn = (obj["imageOn"] as? Bool) ?? true
        let knowledgeOn = (obj["knowledgeOn"] as? Bool) ?? true
        let rawTypes = (obj["types"] as? [String]) ?? []
        let types = rawTypes.isEmpty ? ["history", "life"] : rawTypes
        return WarmDailyPrefs(imageOn: imageOn, knowledgeOn: knowledgeOn, types: types)
    }
}

// MARK: - 卡片加载状态与首页数据快照

enum WarmCardLoadState: Equatable {
    case loading
    case loaded
    case failed
}

struct WarmHomeSnapshot {
    var home: WarmPublicHome?
    var feed: [FeedItem] = []
    var today: PlanTodayResponse?
    var book: WarmBookSummary?
    var ledger: WarmLedgerResponse?
    var items: [ItemRow] = []
    var tasks: [TaskItem] = []
    var wishes: [WishItem] = []
    var weather: WarmWeather?
    var weatherDetail: WarmWeatherDetail?
    var dailyImage: WarmDailyImage?
    var dailyKnowledge: String?
    var financeList: [WarmFinanceProduct] = []
    var itemHouse: WarmItemHouse?
    var itemFloorPlan: WarmFloorPlanPayload?
    var itemImgTransform: (x: Double, y: Double, k: Double)?
    var itemImgSize: (w: Double, h: Double)?
    var itemImage: UIImage?

    var photos: [PhotoItem] { home?.photos ?? [] }
    var family: FamilyInfo? { home?.family }
    var anniversaries: [WarmUpcomingEvent] { home?.stats?.upcomingEvents ?? [] }
    var memberCount: Int { home?.stats?.memberCount ?? 0 }
}

// MARK: - 布局项与组件目录

/// 布局项:写进本机 `ihomy:guangchen:home:v3`,同时同步到 `/user-pref` 的 `home.warm.v3`。
struct WarmWidgetLayout: Codable, Equatable, Identifiable {
    let id: String
    var span: Int
    var row: Int
    var featured: Bool?

    var identity: String { id }

    enum CodingKeys: String, CodingKey {
        case id, span, row, featured
    }

    init(id: String, span: Int, row: Int, featured: Bool? = nil) {
        self.id = id
        self.span = span
        self.row = row
        self.featured = featured
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        span = (try? container.decode(Int.self, forKey: .span)) ?? 4
        row = (try? container.decode(Int.self, forKey: .row)) ?? 2
        featured = try? container.decode(Bool.self, forKey: .featured)
    }
}

enum WarmWidgetKind: Equatable {
    case photos
    case feed
    case reminder
    case anni
    case finance
    case item
    case task
    case wish
    case weather
    case daily
    case link(String)
    case unknown
}

struct WarmWidgetDef: Identifiable {
    let id: String
    let module: String?
    let base: String
    let label: String
    let styleName: String
    let icon: String
    let span: Int
    let row: Int
    let chip: Int
    let kind: WarmWidgetKind

    /// 同一功能注册了多种样式时才在托盘里标样式名。
    var suffix: String {
        let siblings = WarmWidgetCatalog.defs.filter { $0.base == base && $0.id != id }
        return siblings.isEmpty ? "" : styleName
    }
}

struct WarmResolvedWidget: Identifiable, Equatable {
    let id: String
    let module: String?
    let base: String
    let label: String
    let icon: String
    let span: Int
    let row: Int
    let featured: Bool
    let chip: Int
    let kind: WarmWidgetKind

    var isCompact: Bool { span <= 2 }
    /// 整卡可跳转的组件(对应 Web `LINK_IDS` 与紧凑图标档)。
    var isLinkCard: Bool {
        base == "weather" || base == "anni" || base == "finance"
    }
    /// 对应 Web `cardKey(w) = w.dataKey || baseOf(w)`;只有 feed/reminder/finance/ledger/item/task/wish
    /// 挂在 cardData 上,其余键查不到加载状态(不显示加载/错误占位)。
    var dataKey: String {
        let raw: String
        if id == "finance:trend" {
            raw = "ledger"
        } else {
            switch kind {
            case .feed: raw = "feed"
            case .reminder: raw = "reminder"
            case .finance: raw = "finance"
            case .item: raw = "item"
            case .task: raw = "task"
            case .wish: raw = "wish"
            default: raw = ""
            }
        }
        return WarmCardDataKey.keys.contains(raw) ? raw : ""
    }

    /// 所属导航模块 code(对应 Web `w.kind === 'link' ? w.code : w.module`)。
    var moduleCode: String? {
        if case .link(let code) = kind { return code }
        return module
    }

    /// 紧凑图标档点击直达路径(对应 Web `TILE_PATH` / 快捷入口 `w.path`)。
    var tileRoute: NativeRoute? {
        if case .link(let code) = kind { return WarmLinkMeta.meta(for: code)?.route }
        switch base {
        case "weather": return .weather
        case "feed": return .blog
        case "photos": return .album
        case "anni": return .anniversary
        case "finance": return .book
        case "item": return .item
        case "task": return .task
        case "wish": return .wish
        case "reminder": return .plan
        default: return nil
        }
    }

    /// 整卡可跳转(对应 Web `LINK_IDS = ['weather', 'anni', 'finance']` + `dest` 映射)。
    var cardRoute: NativeRoute? {
        switch base {
        case "weather": return .weather
        case "anni": return .anniversary
        case "finance": return .book
        default: return nil
        }
    }
}

enum WarmPhotoVariant: Hashable {
    case stack, featured, carousel
}

extension WarmResolvedWidget {
    var photoVariant: WarmPhotoVariant {
        if id == "photos:carousel" { return .carousel }
        return featured ? .featured : .stack
    }
}

enum WarmWidgetCatalog {
    static let storageKey = "ihomy:guangchen:home:v3"
    static let legacyStorageKey = "ihomy:guangchen:home:v1"
    static let prefKey = "home.warm.v3"

    static let defs: [WarmWidgetDef] = [
        WarmWidgetDef(id: "weather", module: "weather", base: "weather", label: "天气活窗", styleName: "活窗", icon: "🌤", span: 8, row: 4, chip: 1, kind: .weather),
        WarmWidgetDef(id: "feed", module: "blog", base: "feed", label: "家人动态", styleName: "列表", icon: "👥", span: 4, row: 4, chip: 3, kind: .feed),
        WarmWidgetDef(id: "feed:cards", module: "blog", base: "feed", label: "家人动态", styleName: "横向卡片", icon: "👥", span: 8, row: 3, chip: 3, kind: .feed),
        WarmWidgetDef(id: "photos", module: "album", base: "photos", label: "照片", styleName: "卡牌切换", icon: "📷", span: 4, row: 2, chip: 2, kind: .photos),
        WarmWidgetDef(id: "photos:carousel", module: "album", base: "photos", label: "照片", styleName: "横向轮播", icon: "📷", span: 8, row: 3, chip: 2, kind: .photos),
        WarmWidgetDef(id: "anni", module: "anniversary", base: "anni", label: "纪念日", styleName: "倒计时", icon: "🎂", span: 4, row: 2, chip: 1, kind: .anni),
        WarmWidgetDef(id: "anni:cards", module: "anniversary", base: "anni", label: "纪念日", styleName: "横滑卡片", icon: "🎂", span: 6, row: 3, chip: 1, kind: .anni),
        WarmWidgetDef(id: "finance", module: "book", base: "finance", label: "本月收支", styleName: "收支概览", icon: "💰", span: 4, row: 2, chip: 3, kind: .finance),
        WarmWidgetDef(id: "finance:trend", module: "book", base: "finance", label: "本月收支", styleName: "半年趋势", icon: "💰", span: 6, row: 3, chip: 3, kind: .finance),
        WarmWidgetDef(id: "item", module: "item", base: "item", label: "寻物", styleName: "户型图", icon: "📦", span: 4, row: 2, chip: 5, kind: .item),
        WarmWidgetDef(id: "task", module: "task", base: "task", label: "悬赏任务", styleName: "列表", icon: "🎯", span: 4, row: 2, chip: 5, kind: .task),
        WarmWidgetDef(id: "wish", module: "wish", base: "wish", label: "愿望单", styleName: "列表", icon: "⭐", span: 4, row: 2, chip: 3, kind: .wish),
        WarmWidgetDef(id: "reminder", module: "reminder", base: "reminder", label: "今日", styleName: "列表", icon: "🔔", span: 4, row: 2, chip: 1, kind: .reminder),
        WarmWidgetDef(id: "daily", module: nil, base: "daily", label: "每日一图", styleName: "每日", icon: "🌅", span: 4, row: 3, chip: 2, kind: .daily)
    ]

    static let defaultLayout: [WarmWidgetLayout] = [
        WarmWidgetLayout(id: "photos", span: 8, row: 6, featured: true),
        WarmWidgetLayout(id: "reminder", span: 4, row: 3, featured: true),
        WarmWidgetLayout(id: "feed", span: 4, row: 3, featured: true),
        WarmWidgetLayout(id: "anni", span: 4, row: 3),
        WarmWidgetLayout(id: "finance", span: 8, row: 3)
    ]

    static let allowedSpans: Set<Int> = [1, 2, 4, 6, 8, 12]
    static let allowedRows: Set<Int> = [1, 2, 3, 4, 6]

    /// 对应 Web `MODULE_DEFAULT_WIDGET`:同模块第一条即默认样式。
    static let moduleDefaultWidget: [String: String] = {
        var map: [String: String] = [:]
        for item in defs {
            if let module = item.module, map[module] == nil { map[module] = item.id }
        }
        return map
    }()

    /// 对应 Web `WIDGET_MODULE`。
    static let widgetModule: [String: String] = {
        var map: [String: String] = [:]
        for item in defs { map[item.id] = item.module }
        return map
    }()

    static func def(for id: String) -> WarmWidgetDef? {
        defs.first { $0.id == id }
    }

    static func defaultWidgetId(for module: String) -> String? {
        moduleDefaultWidget[module]
    }

    static func defaultSpan(_ id: String) -> Int {
        def(for: id)?.span ?? 4
    }

    static func defaultRow(_ id: String) -> Int {
        def(for: id)?.row ?? 2
    }

    /// 同功能的其它样式(对应 Web `siblingsOf`);无模块的组件(如 daily)没有兄弟样式。
    static func siblings(of id: String) -> [WarmWidgetDef] {
        guard let def = def(for: id), let module = def.module else { return [] }
        return defs.filter { $0.module == module && $0.id != id }
    }

    static func resolve(_ entry: WarmWidgetLayout) -> WarmResolvedWidget? {
        let id = entry.id.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !id.isEmpty else { return nil }
        if id.hasPrefix("link:") {
            let code = String(id.dropFirst(5))
            guard let meta = WarmLinkMeta.meta(for: code) else { return nil }
            return WarmResolvedWidget(
                id: id,
                module: code,
                base: "link:\(code)",
                label: meta.label,
                icon: meta.icon,
                span: normalizedSpan(entry.span, fallback: 4),
                row: normalizedRow(entry.row, fallback: 2),
                featured: entry.featured == true,
                chip: 3,
                kind: .link(code)
            )
        }
        guard let def = def(for: id) else { return nil }
        let resolvedBase = def.module.map { moduleDefaultWidget[$0] ?? def.id } ?? def.id
        return WarmResolvedWidget(
            id: id,
            module: def.module,
            base: resolvedBase,
            label: def.label,
            icon: def.icon,
            span: normalizedSpan(entry.span, fallback: def.span),
            row: normalizedRow(entry.row, fallback: def.row),
            featured: entry.featured == true,
            chip: def.chip,
            kind: def.kind
        )
    }

    /// 解析并规范化本地 / 服务端布局 JSON;空数组或无法解析时返回 nil(由调用方回落默认布局)。
    /// 兼容 v1(字符串 id 数组)与 v3({ id, span, row, featured } 对象数组),缺省 span/row 取组件定义。
    static func parse(_ raw: String?) -> [WarmWidgetLayout]? {
        guard let raw, let data = raw.data(using: .utf8),
              let any = try? JSONSerialization.jsonObject(with: data),
              let arr = any as? [Any], !arr.isEmpty else {
            return nil
        }
        var seen = Set<String>()
        var out: [WarmWidgetLayout] = []
        for item in arr {
            let entry: WarmWidgetLayout
            if let text = item as? String {
                entry = WarmWidgetLayout(id: text, span: defaultSpan(text), row: defaultRow(text))
            } else if let obj = item as? [String: Any], let id = obj["id"] as? String, !id.isEmpty {
                let span = (obj["span"] as? NSNumber)?.intValue ?? defaultSpan(id)
                let row = (obj["row"] as? NSNumber)?.intValue ?? defaultRow(id)
                let featured = (obj["featured"] as? Bool) == true
                entry = WarmWidgetLayout(id: id, span: span, row: row, featured: featured ? true : nil)
            } else {
                continue
            }
            guard let resolved = resolve(entry), !seen.contains(resolved.id) else { continue }
            seen.insert(resolved.id)
            out.append(WarmWidgetLayout(id: resolved.id, span: resolved.span, row: resolved.row, featured: resolved.featured ? true : nil))
        }
        return out.isEmpty ? nil : out
    }

    static func encode(_ layout: [WarmWidgetLayout]) -> String {
        guard let data = try? JSONEncoder().encode(layout),
              let raw = String(data: data, encoding: .utf8) else { return "[]" }
        return raw
    }

    private static func normalizedSpan(_ value: Int, fallback: Int) -> Int {
        allowedSpans.contains(value) ? value : fallback
    }

    private static func normalizedRow(_ value: Int, fallback: Int) -> Int {
        allowedRows.contains(value) ? value : fallback
    }
}

// MARK: - 可见性 / 纸面材质 / 理财与寻物模型

/// 首页卡片的可见性口径(逐条对应 Web `WarmHome.vue`):
/// - 记账:用户账本权限可读(`bookLevel` 为空时 OWNER 视为 MANAGE,其余 WRITE);
/// - 游客隐藏需登录数据源:记账 / 寻物 / 悬赏 / 提醒。
enum WarmHomeVisibility {
    static let guestHiddenBases: Set<String> = ["finance", "item", "task", "reminder"]

    static func canReadBook(_ user: AuthUser?, isLoggedIn: Bool) -> Bool {
        guard isLoggedIn, let user else { return false }
        let level = user.bookLevel ?? ""
        let resolved = level.isEmpty ? (user.role == "OWNER" ? "MANAGE" : "WRITE") : level
        return ["READ", "WRITE", "MANAGE"].contains(resolved)
    }
}

/// 本机功能开关与显示模式(对应 Web `utils/featureGates.js` / `utils/displayMode.js`):
/// 首页卡片按所属模块 code 判断是否显示;「仅成年人」在儿童模式下隐藏。
enum WarmFeatureGateVisibility {
    private static func scope(_ userId: Int64?) -> String {
        if let userId { return String(userId) }
        return "guest"
    }

    static func displayMode(userId: Int64?) -> String {
        let key = "ihomy:display-mode:u\(scope(userId)):v1"
        if let data = UserDefaults.standard.data(forKey: key),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let mode = obj["mode"] as? String,
           ["normal", "elder", "child"].contains(mode) {
            return mode
        }
        if let raw = UserDefaults.standard.string(forKey: key),
           let data = raw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let mode = obj["mode"] as? String,
           ["normal", "elder", "child"].contains(mode) {
            return mode
        }
        return "normal"
    }

    static func state(featureId: String, userId: Int64?) -> String {
        let key = "ihomy:feature-gates:u\(scope(userId)):v1"
        let raw: String?
        if let text = UserDefaults.standard.string(forKey: key) {
            raw = text
        } else if let data = UserDefaults.standard.data(forKey: key) {
            raw = String(data: data, encoding: .utf8)
        } else {
            raw = nil
        }
        guard let raw, let data = raw.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: String],
              let saved = obj[featureId] else { return "on" }
        return ["on", "off", "adult"].contains(saved) ? saved : "on"
    }

    static func isVisible(featureId: String?, userId: Int64?) -> Bool {
        guard let featureId, !featureId.isEmpty else { return true }
        let value = state(featureId: featureId, userId: userId)
        if value == "off" { return false }
        if value == "adult" { return displayMode(userId: userId) != "child" }
        return true
    }
}

/// `/public/sun-info` 仅取当前太阳高度角(用于天气活窗夜景阈值,对应 Web `windowLight.js`)。
struct WarmSunInfo: Decodable {
    let current: WarmSunCurrent?
}

struct WarmSunCurrent: Decodable {
    let altitude: Double?
}

/// 手绘卡片纸材选择(对应 `utils/warmMaterials.js` 的 `materialSeed` / `keyedDraw` / `cardPaper`)。
/// 种子在进程生命周期内固定,同一卡片每次渲染得到同一款纸。
enum WarmPaperMaterial {
    static let materialSeed: UInt32 = UInt32.random(in: 0...UInt32.max)

    static func keyedDraw(_ key: String, seed: UInt32 = materialSeed) -> Double {
        var hash = seed
        for scalar in key.unicodeScalars {
            hash = (hash ^ scalar.value) &* 16777619
        }
        return mulberry32(hash)
    }

    /// 与 Web `seededRng` 同构的确定性伪随机(只取 [0, 1))。
    private static func mulberry32(_ input: UInt32) -> Double {
        var t = input &+ 0x6D2B79F5
        t = (t ^ (t >> 15)) &* (1 | t)
        t = (t &+ ((t ^ (t >> 7)) &* (61 | t))) ^ t
        return Double((t ^ (t >> 14)) >> 0) / 4294967296.0
    }

    static func surface(for key: String, seed: UInt32 = materialSeed) -> WarmPaintedSurface {
        let draw = keyedDraw("paper:" + key, seed: seed)
        let index = Int((draw * 3).rounded(.down))
        switch index {
        case 1: return .pressed
        case 2: return .laid
        default: return .normal
        }
    }
}

/// 理财持仓产品(`/finance/list` 只取持仓汇总需要的最小字段;`summarizePortfolio` 同口径)。
struct WarmFinanceProduct: Decodable, Identifiable {
    let id: Int64?
    let name: String?
    let principal: Double?
    let status: String?
    let startDate: String?
    let endDate: String?
    let termMonths: Int?

    var identity: String { String(id ?? 0) }
}

enum WarmPortfolio {
    static let excludedStatuses: Set<String> = ["REDEEMED", "CANCELLED"]

    /// 持仓笔数 + 本金合计(元):已赎回 / 已作废不计,其余(含到期未赎回)按本金入账。
    static func holding(_ list: [WarmFinanceProduct]) -> (count: Int, principal: Double) {
        var count = 0
        var cents: Int64 = 0
        for p in list {
            let status = (p.status ?? "").uppercased()
            if excludedStatuses.contains(status) { continue }
            count += 1
            cents += Int64(((p.principal ?? 0) * 100).rounded())
        }
        return (count, Double(cents) / 100.0)
    }
}

struct WarmItemHouse: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let floorPlans: String?
}

/// `/item/floor-plan` 返回(字段与 Web `itemApi.floorPlan` 一致)。
struct WarmFloorPlanPayload: Decodable {
    let houseId: Int64?
    let houseName: String?
    let floor: Int?
    let imageUrl: String?
    let scale: Double?
    let rooms: [WarmFloorRoom]?
    let furnitures: [WarmFloorFurniture]?
    let items: [WarmFloorItem]?
}

struct WarmFloorRoom: Decodable {
    let id: Int64?
    let name: String?
    let geometry: String?
    let floor: Int?
}

struct WarmFloorFurniture: Decodable {
    let id: Int64?
    let name: String?
    let x: Double?
    let y: Double?
    let w: Double?
    let h: Double?
    let roomId: Int64?
}

struct WarmFloorItem: Decodable {
    let id: Int64?
    let name: String?
    let furnitureId: Int64?
    let roomId: Int64?
    let relX: Double?
    let relY: Double?
    var markSource: String?
}

struct WarmFloorPoint: Decodable, Equatable {
    let x: Double
    let y: Double
}

enum WarmFloorPlan {
    /// 默认楼层:有 1 楼选 1 楼,否则选最高层,无配置回落 1 楼(对应 `pickDefaultFloor`)。
    static func defaultFloor(_ floorPlans: String?) -> Int {
        var floors = Set<Int>()
        if let raw = floorPlans, let data = raw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            for key in obj.keys where key != "floorOrder" {
                if let value = Int(key) { floors.insert(value) }
            }
        }
        if floors.contains(1) { return 1 }
        if let maxFloor = floors.max() { return maxFloor }
        return 1
    }

    static func imageTransform(_ floorPlans: String?, floor: Int) -> (x: Double, y: Double, k: Double)? {
        guard let raw = floorPlans, let data = raw.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let cfg = obj[String(floor)] as? [String: Any],
              let img = cfg["img"] as? [String: Any] else { return nil }
        let x = (img["x"] as? NSNumber)?.doubleValue ?? 0
        let y = (img["y"] as? NSNumber)?.doubleValue ?? 0
        let k = (img["k"] as? NSNumber)?.doubleValue ?? 1
        return (x, y, k)
    }
}

struct WarmFloorRoomPoint: Identifiable {
    let id: Int64
    let name: String
    let points: [WarmFloorPoint]
    let cx: Double
    let cy: Double
}

struct WarmFloorFurnitureBox: Identifiable {
    let id: Int64
    let name: String
    let x: Double
    let y: Double
    let w: Double
    let h: Double
}

struct WarmFloorItemDot: Identifiable {
    let id: Int64
    let name: String
    let ax: Double
    let ay: Double
}

/// 户型图预览视图模型(对应 `itemFloorPlanView`):自适应包围盒、底图变换、命中房间。
struct WarmFloorPlanView {
    let rooms: [WarmFloorRoomPoint]
    let furnitures: [WarmFloorFurnitureBox]
    let items: [WarmFloorItemDot]
    let imageUrl: String?
    let imgTransform: (x: Double, y: Double, k: Double)?
    let viewBox: CGRect

    static func build(
        _ fp: WarmFloorPlanPayload?,
        imgTransform: (x: Double, y: Double, k: Double)?,
        imageSize: (w: Double, h: Double)?
    ) -> WarmFloorPlanView? {
        guard let fp else { return nil }
        var rooms: [(id: Int64, name: String, poly: [WarmFloorPoint])] = []
        for raw in fp.rooms ?? [] {
            guard let id = raw.id, let geometry = raw.geometry,
                  let data = geometry.data(using: .utf8),
                  let poly = try? JSONDecoder().decode([WarmFloorPoint].self, from: data),
                  poly.count >= 3 else { continue }
            rooms.append((id, raw.name ?? "", poly))
        }
        let hasFurn = (fp.furnitures ?? []).contains { $0.x != nil }
        if rooms.isEmpty && !hasFurn && (fp.imageUrl?.isEmpty ?? true) { return nil }

        var roomPts: [WarmFloorRoomPoint] = []
        var outlines: RoomOutlines = [:]
        for room in rooms {
            let xs = room.poly.map { $0.x }
            let ys = room.poly.map { $0.y }
            guard let minX = xs.min(), let maxX = xs.max(), let minY = ys.min(), let maxY = ys.max() else { continue }
            outlines[room.id] = room.poly.map { CGPoint(x: $0.x, y: $0.y) }
            roomPts.append(WarmFloorRoomPoint(
                id: room.id,
                name: room.name,
                points: room.poly,
                cx: (minX + maxX) / 2,
                cy: (minY + maxY) / 2
            ))
        }
        let furnitures: [WarmFloorFurnitureBox] = (fp.furnitures ?? []).compactMap { f in
            guard let id = f.id, let x = f.x, let y = f.y else { return nil }
            return WarmFloorFurnitureBox(id: id, name: f.name ?? "", x: x, y: y, w: f.w ?? 0, h: f.h ?? 0)
        }
        let furnitureById = Dictionary((fp.furnitures ?? []).compactMap { f in
            f.id.map { ($0, f) }
        }, uniquingKeysWith: { first, _ in first })
        var items: [WarmFloorItemDot] = []
        for it in fp.items ?? [] {
            guard let id = it.id, it.markSource == "MANUAL", let relX = it.relX, let relY = it.relY else { continue }
            let frame: [CGPoint]
            if let fid = it.furnitureId {
                guard let f = furnitureById[fid], let roomId = f.roomId, let poly = outlines[roomId],
                      let x = f.x, let y = f.y, let w = f.w, let h = f.h, w > 0, h > 0 else { continue }
                let box = CGRect(x: x, y: y, width: w, height: h)
                guard ItemGeometry.fits(box, poly) else { continue }
                frame = ItemGeometry.corners(box)
            } else {
                guard let roomId = it.roomId, let poly = outlines[roomId] else { continue }
                frame = poly
            }
            if let p = ItemGeometry.pin(ItemPoint(x: relX, y: relY), in: frame) {
                items.append(WarmFloorItemDot(id: id, name: it.name ?? "", ax: Double(p.x), ay: Double(p.y)))
            }
        }

        var minX = Double.infinity, minY = Double.infinity
        var maxX = -Double.infinity, maxY = -Double.infinity
        func collect(_ x: Double, _ y: Double) {
            minX = min(minX, x)
            maxX = max(maxX, x)
            minY = min(minY, y)
            maxY = max(maxY, y)
        }
        for room in rooms { for pt in room.poly { collect(pt.x, pt.y) } }
        for f in furnitures { collect(f.x, f.y); collect(f.x + f.w, f.y + f.h) }
        for it in items { collect(it.ax, it.ay) }
        if let imageUrl = fp.imageUrl, !imageUrl.isEmpty, let t = imgTransform, let size = imageSize, size.w > 0 {
            collect(t.x, t.y)
            collect(t.x + size.w * t.k, t.y + size.h * t.k)
        }
        if !minX.isFinite || !minY.isFinite {
            minX = 0
            minY = 0
            maxX = 100
            maxY = 100
        }
        let pad = 26.0
        let rect = CGRect(
            x: minX - pad,
            y: minY - pad,
            width: maxX - minX + pad * 2,
            height: maxY - minY + pad * 2
        )
        return WarmFloorPlanView(
            rooms: roomPts,
            furnitures: furnitures,
            items: items,
            imageUrl: (fp.imageUrl?.isEmpty == false) ? fp.imageUrl : nil,
            imgTransform: imgTransform,
            viewBox: rect
        )
    }
}

/// `/task/list` 兼容数组与 `{ records: [...] }` 两种返回形状。
struct WarmTaskList: Decodable {
    let items: [TaskItem]

    init(from decoder: Decoder) throws {
        if let list = try? decoder.singleValueContainer().decode([TaskItem].self) {
            items = list
            return
        }
        let keyed = try decoder.container(keyedBy: CodingKeys.self)
        items = (try? keyed.decode([TaskItem].self, forKey: .records)) ?? []
    }

    private enum CodingKeys: String, CodingKey { case records }
}

// MARK: - 快捷入口(link:<code>)

struct WarmLinkMeta {
    let label: String
    let icon: String
    let route: NativeRoute

    static func meta(for code: String) -> WarmLinkMeta? {
        switch code {
        case "blog": return WarmLinkMeta(label: "博客", icon: "📝", route: .blog)
        case "diary": return WarmLinkMeta(label: "日记本", icon: "📖", route: .diary)
        case "album": return WarmLinkMeta(label: "相册", icon: "📷", route: .album)
        case "cinema": return WarmLinkMeta(label: "放映厅", icon: "🎬", route: .cinema)
        case "music": return WarmLinkMeta(label: "音乐", icon: "🎵", route: .music)
        case "library": return WarmLinkMeta(label: "书架", icon: "📚", route: .library)
        case "item": return WarmLinkMeta(label: "物品定位", icon: "📦", route: .item)
        case "kitchen": return WarmLinkMeta(label: "厨房", icon: "🍳", route: .kitchen)
        case "anniversary": return WarmLinkMeta(label: "纪念日", icon: "🎂", route: .anniversary)
        case "points": return WarmLinkMeta(label: "积分商城", icon: "🏆", route: .points)
        case "achievement": return WarmLinkMeta(label: "成就墙", icon: "🥇", route: .achievements)
        case "task": return WarmLinkMeta(label: "任务悬赏", icon: "🎯", route: .task)
        case "reminder": return WarmLinkMeta(label: "今日", icon: "🔔", route: .plan)
        case "plan": return WarmLinkMeta(label: "家庭计划", icon: "📋", route: .plan)
        case "wish": return WarmLinkMeta(label: "愿望单", icon: "⭐", route: .wish)
        case "book": return WarmLinkMeta(label: "记账本", icon: "💰", route: .book)
        case "tree": return WarmLinkMeta(label: "家谱", icon: "🌳", route: .tree)
        case "tools": return WarmLinkMeta(label: "工具箱", icon: "🧰", route: .tools)
        case "member": return WarmLinkMeta(label: "家庭成员", icon: "👨‍👩‍👧", route: .member)
        case "storage": return WarmLinkMeta(label: "文件浏览", icon: "🗂", route: .storageFiles)
        case "chat": return WarmLinkMeta(label: "聊天室", icon: "💬", route: .chat)
        case "games": return WarmLinkMeta(label: "小游戏", icon: "🎮", route: .games)
        case "vault": return WarmLinkMeta(label: "保险箱", icon: "🔐", route: .vault)
        case "iot": return WarmLinkMeta(label: "智能家居", icon: "🏠", route: .iot)
        case "help": return WarmLinkMeta(label: "帮助", icon: "❓", route: .help)
        case "announcement": return WarmLinkMeta(label: "家庭公告", icon: "📢", route: .announcements)
        case "recycle": return WarmLinkMeta(label: "回收站", icon: "🗑", route: .recycle)
        default:
            guard let module = ModuleCatalog.module(for: code) else { return nil }
            return WarmLinkMeta(label: module.title, icon: "✨", route: module.route)
        }
    }
}

// MARK: - 动态 / 今日日程 / 收支趋势 纯函数

enum WarmFeed {
    static func icon(_ type: String) -> String {
        switch type {
        case "blog": return "📝"
        case "diary": return "📖"
        case "photo": return "📷"
        case "video": return "🎬"
        case "wish": return "🎁"
        case "task": return "🎯"
        case "recipe": return "🍳"
        case "book": return "📚"
        default: return "✨"
        }
    }

    static func chip(_ type: String) -> Int {
        switch type {
        case "blog", "recipe": return 1
        case "photo", "video": return 2
        case "wish", "book": return 3
        case "diary", "task": return 5
        default: return 1
        }
    }

    static func typeLabel(_ type: String) -> String {
        switch type {
        case "blog": return "博客"
        case "diary": return "日记"
        case "photo": return "照片"
        case "video": return "放映厅"
        case "wish": return "愿望"
        case "task": return "任务"
        case "recipe": return "菜谱"
        case "book": return "图书"
        default: return ""
        }
    }

    static func summary(_ item: FeedItem) -> String {
        switch item.type {
        case "blog":
            return item.title ?? ""
        case "diary":
            return String((item.content ?? "").prefix(40))
        case "photo":
            return "\(item.count ?? 0) 张照片"
        case "video":
            return "上传了影片:\(item.title ?? "")"
        case "wish":
            return item.status == "ACHIEVED" ? "实现了愿望:\(item.title ?? "")" : "许下愿望:\(item.title ?? "")"
        case "task":
            return "发布任务:\(item.title ?? "")"
        case "recipe":
            return "分享菜谱:\(item.title ?? "")"
        case "book":
            return "上架图书:《\(item.title ?? "")》"
        default:
            return ""
        }
    }

    static func firstImage(_ value: String?) -> String? {
        guard let value, !value.isEmpty else { return nil }
        let raw = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard raw.hasPrefix("[") || raw.hasPrefix("{") else { return raw.isEmpty ? nil : raw }
        guard let data = raw.data(using: .utf8),
              let parsed = try? JSONSerialization.jsonObject(with: data) else { return nil }
        if let array = parsed as? [Any] {
            if let first = array.first as? String { return first }
            if let first = array.first as? [String: Any], let url = first["url"] as? String { return url }
            return nil
        }
        if let obj = parsed as? [String: Any] { return obj["url"] as? String }
        return nil
    }

    static func cover(_ item: FeedItem) -> String? {
        if let cover = item.coverImage, !cover.isEmpty { return cover }
        if let first = firstImage(item.images) { return first }
        if let first = firstImage(item.urls?.first) { return first }
        return nil
    }

    static func route(_ item: FeedItem) -> NativeRoute? {
        switch item.type {
        case "blog":
            if let id = item.rawId { return .blogDetail(String(id)) }
            return .blog
        case "recipe":
            if let id = item.rawId { return .kitchenRecipeDetail(String(id)) }
            return .kitchen
        case "diary": return .diary
        case "photo": return .album
        case "video": return .cinema
        case "wish": return .wish
        case "task": return .task
        case "book": return .library
        default: return nil
        }
    }
}

struct WarmAgendaItem: Identifiable {
    let id: String
    let rawId: Int64
    let kind: String
    let title: String
    let time: String
    let overdueDays: Int

    var icon: String { kind == "reminder" ? "🔔" : "📋" }
    var meta: String {
        if !time.isEmpty { return time }
        return overdueDays > 0 ? "已逾期 \(overdueDays) 天" : ""
    }
}

enum WarmAgenda {
    static func build(_ today: PlanTodayResponse?) -> [WarmAgendaItem] {
        guard let today else { return [] }
        var rows: [WarmAgendaItem] = []
        for plan in today.plans {
            rows.append(WarmAgendaItem(
                id: "p\(plan.id)",
                rawId: plan.id,
                kind: "plan",
                title: plan.title,
                time: String((plan.remindTime ?? "").prefix(5)),
                overdueDays: (plan.overdue == true) ? (plan.overdueDays ?? 0) : 0
            ))
        }
        for reminder in today.reminders {
            rows.append(WarmAgendaItem(
                id: "r\(reminder.id)",
                rawId: reminder.id,
                kind: "reminder",
                title: reminder.title,
                time: String((reminder.remindTime ?? "").prefix(5)),
                overdueDays: 0
            ))
        }
        for undated in today.undated {
            let task = undated.kind == "PLAN_TASK"
            let raw = undated.rawId ?? 0
            rows.append(WarmAgendaItem(
                id: (task ? "ut" : "up") + "\(raw)",
                rawId: raw,
                kind: task ? "task" : "plan",
                title: undated.title ?? undated.planTitle ?? "",
                time: "",
                overdueDays: 0
            ))
        }
        return rows.sorted { a, b in
            if a.time != b.time {
                if a.time.isEmpty { return false }
                if b.time.isEmpty { return true }
                return a.time < b.time
            }
            if a.kind != b.kind { return a.kind == "plan" }
            return a.rawId < b.rawId
        }
    }
}

struct WarmTrendRow: Identifiable {
    let key: String
    let label: String
    let income: Double
    let expense: Double
    var id: String { key }
}

enum WarmTrend {
    static func recentMonths(_ ledger: WarmLedgerResponse?, months: Int = 6, now: Date = Date()) -> [WarmTrendRow] {
        var bucket: [String: (income: Double, expense: Double)] = [:]
        for row in ledger?.byMonth ?? [] {
            guard let key = normalizeMonth(row.month) else { continue }
            var cur = bucket[key] ?? (0, 0)
            cur.income += row.income ?? 0
            cur.expense += row.expense ?? 0
            bucket[key] = cur
        }
        let calendar = Calendar.current
        let current = calendar.dateComponents([.year, .month], from: now)
        let year = current.year ?? 2026
        let month = current.month ?? 1
        let base = calendar.date(from: DateComponents(year: year, month: month, day: 1)) ?? now
        let count = max(1, months)
        var out: [WarmTrendRow] = []
        for offset in stride(from: count - 1, through: 0, by: -1) {
            let date = calendar.date(byAdding: .month, value: -offset, to: base) ?? base
            let comps = calendar.dateComponents([.year, .month], from: date)
            let y = comps.year ?? year
            let m = comps.month ?? month
            let key = String(format: "%04d-%02d", y, m)
            let value = bucket[key] ?? (0, 0)
            out.append(WarmTrendRow(key: key, label: "\(m)", income: value.income, expense: value.expense))
        }
        return out
    }

    private static func normalizeMonth(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let parts = raw.split(separator: "-")
        guard parts.count >= 2, let year = Int(parts[0]), let month = Int(parts[1]) else { return nil }
        return String(format: "%04d-%02d", year, month)
    }
}

// MARK: - 日期与数值格式

enum WarmDate {
    private static let formatters: [DateFormatter] = {
        let patterns = ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd"]
        return patterns.map { pattern in
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.dateFormat = pattern
            return formatter
        }
    }()

    /// 照片说明兜底日期:`yyyy/M/d`。
    static func photoText(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ").replacingOccurrences(of: "Z", with: "")
        let head = String(normalized.prefix(19))
        for formatter in formatters {
            if let date = formatter.date(from: head) {
                let comps = Calendar.current.dateComponents([.year, .month, .day], from: date)
                return "\(comps.year ?? 0)/\(comps.month ?? 1)/\(comps.day ?? 1)"
            }
        }
        return ""
    }
}

func warmMoney(_ value: Double?) -> String {
    String(format: "%.2f", value ?? 0)
}

/// 千分位金额(对应 Web `formatYuan`:zh-CN 分组 + 2 位小数),收支趋势合计使用。
func warmYuan(_ value: Double?) -> String {
    let formatter = NumberFormatter()
    formatter.locale = Locale(identifier: "zh_CN")
    formatter.numberStyle = .decimal
    formatter.minimumFractionDigits = 2
    formatter.maximumFractionDigits = 2
    return formatter.string(from: NSNumber(value: value ?? 0)) ?? String(format: "%.2f", value ?? 0)
}

/// 天气日期 `M/d`(对应 `new Date(fxDate).toLocaleDateString(i18n.locale, { month: 'numeric', day: 'numeric', timeZone: 'UTC' })`)。
func warmMonthDay(_ raw: String?) -> String {
    guard let raw, !raw.isEmpty else { return "—" }
    let trimmed = String(raw.prefix(10))
    let parts = trimmed.split(separator: "-")
    guard parts.count >= 3, let month = Int(parts[1]), let day = Int(parts[2]) else { return "—" }
    return "\(month)/\(day)"
}

/// 首页卡片数据源键:只有这些键挂在 Web `cardData` 上,其余组件不显示加载/错误占位。
enum WarmCardDataKey {
    static let keys: Set<String> = ["feed", "reminder", "finance", "ledger", "wish", "task", "item"]
}

// MARK: - 色相与行数档位

func warmChipColor(_ chip: Int, palette: ThemePalette) -> Color {
    switch chip {
    case 1: return palette.blob1
    case 2: return palette.blob2
    case 3: return palette.blob3
    case 4: return palette.blob4
    case 5: return palette.blob5
    default: return palette.brand
    }
}

func warmChipAlpha(_ palette: ThemePalette) -> Double {
    palette.isWarmDusk ? 0.26 : 0.2
}

func warmBarAlpha(_ palette: ThemePalette) -> Double {
    palette.isWarmDusk ? 1 : 0.8
}

/// 行高档位:0=S(2 行) / 1=M(3 行) / 2=L(4 行) / 3=XL(6 行),其余按 M。
func warmRowTier(_ row: Int) -> Int {
    switch row {
    case 2: return 0
    case 3: return 1
    case 4: return 2
    case 6: return 3
    default: return 1
    }
}

func warmFeedLimit(row: Int, featured: Bool) -> Int {
    if featured { return 3 }
    let values = [2, 4, 6, 9]
    return values[warmRowTier(row)]
}

func warmTaskLimit(row: Int) -> Int {
    [2, 3, 5, 8][warmRowTier(row)]
}

func warmWishLimit(row: Int) -> Int {
    [2, 4, 6, 10][warmRowTier(row)]
}

func warmReminderLimit(row: Int, featured: Bool) -> Int {
    if featured { return 3 }
    return [2, 4, 6, 10][warmRowTier(row)]
}

func warmItemLimit(row: Int) -> Int {
    [1, 2, 3, 5][warmRowTier(row)]
}

func warmAnniLimit(row: Int) -> Int {
    [1, 3, 4, 6][warmRowTier(row)]
}

// MARK: - 暖居通用小部件

/// 卡片标题行:3×12 竖条(取组件色相)+ 13pt 标题 + 右侧附属内容。
struct WarmCardTitleRow<Trailing: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let chip: Int
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(warmChipColor(chip, palette: palette).opacity(warmBarAlpha(palette)))
                .frame(width: 3, height: 12)
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 8)
            trailing()
        }
        .padding(.bottom, 12)
    }
}

struct WarmCardChip: View {
    @Environment(AppEnvironment.self) private var env
    let emoji: String
    let chip: Int

    var body: some View {
        let palette = env.theme.palette
        Text(emoji)
            .font(.system(size: 13))
            .frame(width: 26, height: 26)
            .background(
                warmChipColor(chip, palette: palette).opacity(warmChipAlpha(palette)),
                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
            )
    }
}

enum WarmTagStyle {
    case normal, green, brand, accent
}

struct WarmTag: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var style: WarmTagStyle = .normal

    var body: some View {
        let palette = env.theme.palette
        let fg: Color
        let bg: Color
        switch style {
        case .normal:
            fg = palette.textSecondary
            bg = palette.line
        case .green:
            fg = palette.card
            bg = palette.green
        case .brand:
            fg = palette.card
            bg = palette.brand
        case .accent:
            fg = Color(hex: 0xFFF7F0)
            bg = palette.accent
        }
        return Text(text)
            .font(.system(size: 12))
            .foregroundStyle(fg)
            .lineLimit(1)
            .padding(.vertical, 4)
            .padding(.horizontal, 11)
            .background(bg, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }
}

struct WarmSharedPill: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        let palette = env.theme.palette
        Text(text)
            .font(.system(size: 10.5))
            .foregroundStyle(palette.textTertiary)
            .lineLimit(1)
            .padding(.horizontal, 6)
            .background(palette.cardSecondary, in: Capsule())
    }
}

struct WarmEmptyText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var verticalPadding: CGFloat = 20
    var onTap: (() -> Void)? = nil

    var body: some View {
        let palette = env.theme.palette
        Group {
            if let onTap {
                Button(action: onTap) { label(palette: palette) }
                    .buttonStyle(.plain)
            } else {
                label(palette: palette)
            }
        }
    }

    private func label(palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(palette.textTertiary)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.vertical, verticalPadding)
    }
}

/// 暖居卡片标题右侧的「更多」链接(11.5pt semibold,tertiary)。
struct WarmMoreLink: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11.5, weight: .semibold))
                .foregroundStyle(env.theme.palette.textTertiary)
        }
        .buttonStyle(.plain)
    }
}

/// 暖居列表行(对应 `.gc-list .gc-row`)。
struct WarmListRowView<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    var verticalPadding: CGFloat = 9
    var showsDivider: Bool = true
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                content()
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, verticalPadding)
            if showsDivider {
                Rectangle()
                    .fill(palette.line)
                    .frame(height: 1)
            }
        }
    }
}

/// 横向流式布局(tray 的 flex-wrap: wrap)。
struct WarmFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var widest: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            widest = max(widest, x - spacing)
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(
            width: maxWidth.isFinite ? maxWidth : widest,
            height: y + rowHeight
        )
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let maxWidth = bounds.width
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            view.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
