import Foundation
import CoreGraphics

// MARK: - 字典与展示文案(与 Web item_type 字典、visibility 选项对齐)

enum ItemDict {
    static let itemTypes = ["KITCHENWARE", "INGREDIENT", "DAILY", "CLOTHES", "TOOL", "OTHER"]
    static let furnitureTypes = ["衣柜", "床", "冰箱", "书桌", "沙发", "茶几", "柜子", "餐桌", "书架", "电视柜", "床头柜", "绿植", "单椅", "橱柜", "边柜", "地毯", "椅子", "其他"]

    static func itemTypeLabel(_ code: String?) -> String {
        switch code {
        case "KITCHENWARE": return "厨具"
        case "INGREDIENT": return "食材"
        case "DAILY": return "日化"
        case "CLOTHES": return "衣物"
        case "TOOL": return "工具"
        case "OTHER": return "其他"
        default: return (code?.isEmpty == false) ? code! : "其他"
        }
    }

    static let visibilityOptions: [(code: String, label: String)] = [
        ("PUBLIC", "公开"),
        ("CIRCLE", "亲友圈"),
        ("FAMILY", "家庭"),
        ("PRIVATE", "私密")
    ]

    static func visibilityLabel(_ code: String?) -> String {
        visibilityOptions.first(where: { $0.code == (code ?? "FAMILY") })?.label ?? "家庭"
    }

    static func furnitureIcon(_ type: String?) -> String {
        switch type ?? "" {
        case "床": return "bed.double"
        case "衣柜": return "cabinet"
        case "冰箱": return "refrigerator"
        case "书桌": return "desk"
        case "沙发": return "sofa"
        case "茶几": return "table.furniture"
        case "餐桌": return "fork.knife"
        case "书架": return "books.vertical"
        case "柜子": return "archivebox"
        default: return "square.grid.2x2"
        }
    }

    static func presetSize(_ type: String) -> CGSize {
        switch type {
        case "衣柜": return CGSize(width: 120, height: 60)
        case "床": return CGSize(width: 150, height: 200)
        case "书桌": return CGSize(width: 120, height: 60)
        case "餐桌": return CGSize(width: 140, height: 80)
        case "沙发": return CGSize(width: 180, height: 90)
        case "茶几": return CGSize(width: 90, height: 50)
        case "冰箱": return CGSize(width: 70, height: 70)
        case "柜子": return CGSize(width: 80, height: 40)
        case "电视柜": return CGSize(width: 180, height: 40)
        case "书架": return CGSize(width: 90, height: 35)
        case "床头柜": return CGSize(width: 45, height: 42)
        case "绿植": return CGSize(width: 45, height: 45)
        case "单椅": return CGSize(width: 80, height: 75)
        case "橱柜": return CGSize(width: 180, height: 60)
        case "边柜": return CGSize(width: 120, height: 40)
        case "地毯": return CGSize(width: 180, height: 240)
        case "椅子": return CGSize(width: 48, height: 48)
        default: return CGSize(width: 100, height: 100)
        }
    }
}

// MARK: - 物品列表行(/item/list 为 snake_case,首页暖居寻物与本页共用)

/// 普通跨家庭分享只读，房屋协作以服务端返回的可协作房屋范围为准。
func canModifyHouseItem(
    viewerId: Int64?, viewerFamily: Int64?, owner: Bool,
    itemFamily: Int64?, creator: Int64?, visibility: String?, houseId: Int64?,
    sharedHouses: Set<Int64>
) -> Bool {
    guard let viewerId, viewerId > 0, let viewerFamily, let itemFamily else { return false }
    let anotherPrivate = visibility == "PRIVATE" && creator != viewerId
    if viewerFamily == itemFamily { return !anotherPrivate || owner }
    guard let houseId else { return false }
    return sharedHouses.contains(houseId) && !anotherPrivate
}

struct ItemSearchScope: Hashable {
    let house: Int64?
    let floor: Int?
    let room: Int64?
    let title: String

    func contains(_ row: ItemRow) -> Bool {
        guard house == row.houseId else { return false }
        if let floor, floor != row.floor { return false }
        if let room, room != row.roomId { return false }
        return true
    }
}

extension Array where Element == ItemRow {
    /// 匹配度优先，同一匹配度内优先当前房屋，再按服务端给出的顺序。
    func orderedItems(query: String, houseId: Int64? = nil) -> [ItemRow] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        func rank(_ row: ItemRow) -> Int {
            let name = row.name?.lowercased() ?? ""
            let aliases = row.aliases?.lowercased() ?? ""
            if name == term { return 0 }
            let terms = aliases.split(whereSeparator: { ",，/、|".contains($0) })
            if terms.contains(where: { $0.trimmingCharacters(in: .whitespaces) == term }) { return 1 }
            if name.contains(term) { return 2 }
            if aliases.contains(term) { return 3 }
            let parts = [row.position, row.furnitureName, row.roomName, row.houseName]
            return 4 + (parts.firstIndex { $0?.lowercased().contains(term) == true } ?? 4)
        }
        var seen = Set<Int64>()
        let ranked = filter { seen.insert($0.id).inserted }.map { row in
            (row: row, rank: rank(row), local: houseId != nil && row.houseId == houseId)
        }
        return ranked.sorted { a, b in
            if a.rank != b.rank { return a.rank < b.rank }
            return a.local && !b.local
        }.map(\.row)
    }

    var itemScopes: [ItemSearchScope] {
        var seen = Set<ItemSearchScope>()
        var result: [ItemSearchScope] = []
        func add(_ key: ItemSearchScope) {
            if seen.insert(key).inserted { result.append(key) }
        }
        for row in self {
            let home = row.houseName ?? "未关联房屋"
            add(ItemSearchScope(house: row.houseId, floor: nil, room: nil, title: home))
            guard let house = row.houseId, let floor = row.floor else { continue }
            let label = "\(home) › \(floor)F"
            add(ItemSearchScope(house: house, floor: floor, room: nil, title: label))
            if let room = row.roomId {
                let name = row.roomName ?? "房间"
                add(ItemSearchScope(house: house, floor: floor, room: room, title: "\(label) › \(name)"))
            }
        }
        return result
    }
}

enum ItemTidyFilter: String, CaseIterable {
    case all = "全部物品"
    case review = "待整理"
    case missing = "无归属"
    case unplaced = "家具未摆放"
    case mark = "标点待核对"
    case outside = "家具越界"
    case anchor = "归属待核对"
}

struct ItemDirectory {
    let rows: [ItemRow]
    let reasons: [Int64: [ItemTidyFilter]]
    let hidden: Int

    init(
        rows: [ItemRow], furniture: [ItemFurniture], filter: ItemTidyFilter,
        selected: Set<Int64>, writable: (ItemRow) -> Bool
    ) {
        let unplaced = Set(furniture.filter { !$0.hasGeometry }.map(\.id))
        var warnings: [Int64: [ItemTidyFilter]] = [:]
        var visible: [ItemRow] = []
        var shown = 0
        for row in rows {
            var issues: [ItemTidyFilter] = []
            if writable(row) {
                if row.furnitureId == nil && row.roomId == nil { issues.append(.missing) }
                if let id = row.furnitureId, unplaced.contains(id) { issues.append(.unplaced) }
                if row.checkMark == true { issues.append(.mark) }
                if row.outside == true { issues.append(.outside) }
                if row.checkAnchor == 1 { issues.append(.anchor) }
            }
            guard filter == .all || (filter == .review && !issues.isEmpty) || issues.contains(filter) else { continue }
            if !issues.isEmpty { warnings[row.id] = issues }
            visible.append(row)
            if selected.contains(row.id) { shown += 1 }
        }
        self.rows = visible
        reasons = warnings
        hidden = max(0, selected.count - shown)
    }
}

struct ItemRow: Decodable, Identifiable {
    let id: Int64
    let familyId: Int64?
    let createdBy: Int64?
    let name: String?
    let aliases: String?
    let position: String?
    let imageUrl: String?
    let type: String?
    let visibility: String?
    let quantity: Double?
    let unit: String?
    let note: String?
    let storedAt: String?
    let shelfLife: Double?
    let shelfLifeUnit: String?
    let roomId: Int64?
    let furnitureId: Int64?
    let roomName: String?
    let furnitureName: String?
    let houseName: String?
    let createdAt: String?
    let houseId: Int64?
    let floor: Int?
    let relX: Double?
    let relY: Double?
    let itemRoomId: Int64?
    var locationVersion: Int64?
    var planVersion: Int64?
    var markSource: String?
    var locationLevel: String?
    var canEdit: Int?
    var canMap: Int?
    var checkMark: Bool?
    var outside: Bool?
    var checkAnchor: Int?

    enum CodingKeys: String, CodingKey {
        case id, name, aliases, position, type, visibility, quantity, unit, note
        case familyId = "family_id"
        case createdBy = "created_by"
        case imageUrl = "image_url"
        case storedAt = "stored_at"
        case shelfLife = "shelf_life"
        case shelfLifeUnit = "shelf_life_unit"
        case roomId = "room_id"
        case furnitureId = "furniture_id"
        case roomName = "room_name"
        case furnitureName = "furniture_name"
        case houseName = "house_name"
        case createdAt = "created_at"
        case houseId = "house_id"
        case floor
        case relX = "rel_x"
        case relY = "rel_y"
        case itemRoomId = "item_room_id"
        case planVersion = "plan_version"
        case locationVersion = "location_version"
        case markSource = "mark_source"
        case locationLevel = "location_level"
        case canEdit = "can_edit"
        case canMap = "can_map"
        case checkMark = "check_mark"
        case outside
        case checkAnchor = "check_anchor"
    }

    var displayName: String { name?.isEmpty == false ? name! : "未命名物品" }

    var canLocate: Bool {
        canMap == 1 && houseId != nil && floor != nil && ["point", "room", "furniture"].contains(locationLevel ?? "")
    }

    var precision: String {
        switch locationLevel {
        case "point": return "准确标点"
        case "furniture": return "定位到家具"
        case "room": return "定位到房间"
        default: return "文字位置"
        }
    }

    var requiresAdjustment: Bool { outside == true || checkMark == true || checkAnchor == 1 }

    var locationText: String {
        let parts = [houseName, floor.map { "\($0)F" }, roomName, furnitureName].compactMap { $0 }.filter { !$0.isEmpty }
        return parts.isEmpty ? "暂未定位" : parts.joined(separator: " / ")
    }

    var searchPath: String {
        let parts = [houseName, floor.map { "\($0)F" }, roomName, furnitureName, position].compactMap { $0 }.filter { !$0.isEmpty }
        return parts.isEmpty ? "暂未定位" : parts.joined(separator: " › ")
    }

    var quantityText: String {
        let value = quantity ?? 0
        let number = value == value.rounded() ? String(format: "%.0f", value) : String(format: "%.2f", value)
        return "\(number)\(unit ?? "")"
    }

    var typeLabel: String { ItemDict.itemTypeLabel(type) }

    /// 旧版 Web/首页可能使用的过期提醒展示(有保质期天数时给出到期日提示)。
    var expiryText: String? {
        guard let days = shelfLife, days > 0 else { return nil }
        let base = storedAt?.isEmpty == false ? storedAt! : createdAt
        guard let base, let date = IhomyDate.date(String(base.prefix(10))) else { return nil }
        let component: Calendar.Component = shelfLifeUnit == "YEAR" ? .year : shelfLifeUnit == "MONTH" ? .month : .day
        let due = Calendar.current.date(byAdding: component,value: Int(days),to: date) ?? date
        let left = IhomyDate.daysBetween(from: Date(), to: due)
        if left < 0 { return "已过期 \(-left) 天" }
        if left == 0 { return "今天到期" }
        if left <= 7 { return "还有 \(left) 天到期" }
        return nil
    }
}

// MARK: - 房子 / 房间 / 家具 / 户型图

struct ItemDestinationChoice: Identifiable {
    let room: Int64?
    let cabinet: Int64?
    let title: String
    var id: String {
        if let cabinet { return "f\(cabinet)" }
        if let room { return "r\(room)" }
        return "none"
    }

    static func label(home: String?, room: ItemRoom?, cabinet: ItemFurniture?) -> String {
        if let room {
            return [home, "\(room.floorValue)F", room.displayName, cabinet?.displayName].compactMap { $0 }.joined(separator: " › ")
        }
        if let cabinet { return "家具库 › \(cabinet.displayName)" }
        return "仅文字位置"
    }

    static func choices(_ houses: [ItemHouse], _ rooms: [ItemRoom], _ cabinets: [ItemFurniture],
                        owner: Int64?, family: Int64?) -> [Self] {
        let homes = Dictionary(houses.map { ($0.id, $0.displayName) }, uniquingKeysWith: { first,_ in first })
        let spaces = Dictionary(rooms.map { ($0.id, $0) }, uniquingKeysWith: { first,_ in first })
        func option(_ r: ItemRoom?, _ f: ItemFurniture?) -> Self {
            let home = r?.houseId.flatMap { homes[$0] }
            return Self(room: r?.id, cabinet: f?.id, title: label(home: home,room: r,cabinet: f))
        }
        var rows: [Self] = []
        if owner == nil || owner == family { rows.append(option(nil,nil)) }
        for r in rooms where owner == nil || owner == r.familyId { rows.append(option(r,nil)) }
        for f in cabinets where owner == nil || owner == f.familyId {
            let r = f.roomId.flatMap { spaces[$0] }
            if f.roomId != nil && r == nil { continue }
            rows.append(option(r,f))
        }
        let counts = Dictionary(rows.map { ($0.title, 1) }, uniquingKeysWith: +)
        return rows.map { row in
            guard let id = row.cabinet ?? row.room, (counts[row.title] ?? 0) > 1 else { return row }
            return Self(room: row.room, cabinet: row.cabinet, title: "\(row.title) · #\(id)")
        }
    }
}

struct ItemHouse: Decodable, Identifiable {
    let id: Int64
    let familyId: Int64?
    var name: String?
    var address: String?
    var floorPlans: String?
    let sortOrder: Int?
    let createdAt: String?
    let updatedAt: String?
    let shared: Bool?
    let ownerFamilyId: Int64?
    let ownerFamilyName: String?
    var planVersion: Int64?

    var displayName: String { name?.isEmpty == false ? name! : "未命名房子" }
    var isShared: Bool { shared == true }
}

struct ItemRoom: Decodable, Identifiable {
    let id: Int64
    let familyId: Int64?
    var houseId: Int64?
    var name: String?
    var floor: Int?
    let sortOrder: Int?
    var note: String?
    var geometry: String?
    var design: String?

    var displayName: String { name?.isEmpty == false ? name! : "未命名房间" }
    var floorValue: Int { floor ?? 1 }
}

struct ItemFurniture: Decodable, Identifiable {
    let id: Int64
    let familyId: Int64?
    var roomId: Int64?
    var name: String?
    var type: String?
    var x: Double?
    var y: Double?
    var w: Double?
    var h: Double?
    var rotation: Int?
    var note: String?

    var displayName: String { name?.isEmpty == false ? name! : "未命名家具" }
    var hasGeometry: Bool {
        guard roomId != nil, let x, let y, let w, let h else { return false }
        return x.isFinite && y.isFinite && w.isFinite && h.isFinite && w > 0 && h > 0
    }
    var box: CGRect? {
        guard hasGeometry, let x, let y, let w, let h else { return nil }
        return CGRect(x: x, y: y, width: w, height: h)
    }
}

/// 户型图接口返回的物品(camelCase)。
struct ItemFloorItem: Decodable, Identifiable {
    let id: Int64
    var aliases: String?
    var quantity: Double?
    var unit: String?
    var storedAt: String?
    var shelfLife: Double?
    var shelfLifeUnit: String?
    var furnitureId: Int64?
    var roomId: Int64?
    var name: String?
    var type: String?
    var position: String?
    var note: String?
    var imageUrl: String?
    var visibility: String?
    var relX: Double?
    var relY: Double?
    var markSource: String?
    var locationVersion: Int64?

    var displayName: String { name?.isEmpty == false ? name! : "未命名物品" }
    var typeLabel: String { ItemDict.itemTypeLabel(type) }
    var confirmedPin: ItemPoint? {
        guard markSource == "MANUAL", let x = relX, let y = relY, (0...1).contains(x), (0...1).contains(y) else { return nil }
        return ItemPoint(x: x, y: y)
    }
}

struct ItemFloorPlanResponse: Decodable {
    let houseId: Int64?
    let houseName: String?
    let floor: Int?
    let imageUrl: String?
    let scale: Double?
    var rooms: [ItemRoom]?
    var furnitures: [ItemFurniture]?
    var items: [ItemFloorItem]?
    var capabilities: [String]?
    var planVersion: Int64?
    var undo: ItemReceipt?

    var safeRooms: [ItemRoom] { rooms ?? [] }
    var safeFurnitures: [ItemFurniture] { furnitures ?? [] }
    var safeItems: [ItemFloorItem] { items ?? [] }

    // 保存至回读之间又出现其他改动时，不能借最新版本重放旧历史。
    func follows(_ previous: ItemFloorPlanResponse?) -> Bool {
        guard let previous, let houseId, let floor, let version = previous.planVersion, version < Int64.max else { return false }
        return houseId == previous.houseId && floor == previous.floor && planVersion == version + 1
    }
    var scaleValue: Double { (scale ?? 0) > 0 ? (scale ?? 100) : 100 }
}

// MARK: - 坐标与户型图配置(floorPlans JSON)

struct ItemPoint: Codable, Equatable, Hashable {
    var x: Double
    var y: Double
}

struct ItemRuler: Codable, Identifiable, Equatable {
    var id: String
    var a: ItemPoint
    var b: ItemPoint
}

struct ItemImgTransform: Codable, Equatable {
    var x: Double = 0
    var y: Double = 0
    var k: Double = 1
}

struct ItemFloorConfig: Codable, Equatable {
    var opacity: Double?
    var imageVisible: Bool?
    var imageUrl: String?
    var scale: Double?
    var img: ItemImgTransform?
    var rulers: [ItemRuler]?
}

/// 一栋房子的 floorPlans JSON 读写封装:键为楼层号,`floorOrder` 为顺序元数据。
struct ItemFloorPlanDoc {
    private(set) var raw: [String: Any]

    init(raw: String?) {
        if let raw, let data = raw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            self.raw = obj
        } else {
            self.raw = [:]
        }
    }

    func floorKeys() -> [Int] {
        raw.keys.compactMap { key -> Int? in
            guard key != "floorOrder" else { return nil }
            return Int(key)
        }
    }

    func floorOrder() -> [Int]? {
        guard let arr = raw["floorOrder"] as? [Any] else { return nil }
        return arr.compactMap { ($0 as? NSNumber)?.intValue }
    }

    mutating func setFloorOrder(_ order: [Int]) {
        if order.isEmpty {
            raw.removeValue(forKey: "floorOrder")
        } else {
            raw["floorOrder"] = order
        }
    }

    func config(floor: Int) -> ItemFloorConfig {
        guard let obj = raw[String(floor)], JSONSerialization.isValidJSONObject(obj),
              let data = try? JSONSerialization.data(withJSONObject: obj),
              let cfg = try? JSONDecoder().decode(ItemFloorConfig.self, from: data) else {
            return ItemFloorConfig()
        }
        return cfg
    }

    mutating func setConfig(floor: Int, _ config: ItemFloorConfig) {
        guard let data = try? JSONEncoder().encode(config),
              let obj = try? JSONSerialization.jsonObject(with: data) else { return }
        raw[String(floor)] = obj
    }

    mutating func removeFloor(_ floor: Int) {
        raw.removeValue(forKey: String(floor))
    }

    func jsonString() -> String {
        guard JSONSerialization.isValidJSONObject(raw),
              let data = try? JSONSerialization.data(withJSONObject: raw, options: [.sortedKeys]),
              let text = String(data: data, encoding: .utf8) else { return "{}" }
        return text
    }

    static func pickDefaultFloor(floorPlans: String?, extraFloors: [Int] = []) -> Int {
        var set = Set<Int>()
        let doc = ItemFloorPlanDoc(raw: floorPlans)
        doc.floorKeys().forEach { set.insert($0) }
        extraFloors.forEach { set.insert($0) }
        if set.contains(1) { return 1 }
        if let maxFloor = set.max() { return maxFloor }
        return 1
    }
}

// MARK: - 请求体(字段名与 Web api/index.js 对齐)

struct ItemSaveRequest: Encodable {
    var furnitureId: Int64?
    var roomId: Int64?
    var name: String?
    var aliases: String?
    var position: String?
    var imageUrl: String?
    var type: String?
    var quantity: Double?
    var unit: String?
    var note: String?
    var storedAt: String?
    var shelfLife: Double?
    var shelfLifeUnit: String?
    var relX: Double?
    var relY: Double?
    var visibility: String?

    enum CodingKeys: String, CodingKey {
        case furnitureId, roomId, name, aliases, position, imageUrl, type, quantity, unit, note
        case storedAt, shelfLife, shelfLifeUnit, relX, relY, visibility
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(furnitureId, forKey: .furnitureId)
        try c.encode(roomId, forKey: .roomId)
        try c.encodeIfPresent(name, forKey: .name)
        try c.encodeIfPresent(aliases, forKey: .aliases)
        try c.encodeIfPresent(position, forKey: .position)
        try c.encodeIfPresent(imageUrl, forKey: .imageUrl)
        try c.encodeIfPresent(type, forKey: .type)
        try c.encodeIfPresent(quantity, forKey: .quantity)
        try c.encodeIfPresent(unit, forKey: .unit)
        try c.encodeIfPresent(note, forKey: .note)
        try c.encode(storedAt, forKey: .storedAt)
        try c.encodeIfPresent(shelfLife, forKey: .shelfLife)
        try c.encode(shelfLifeUnit, forKey: .shelfLifeUnit)
        try c.encode(relX, forKey: .relX)
        try c.encode(relY, forKey: .relY)
        try c.encodeIfPresent(visibility, forKey: .visibility)
    }
}

struct ItemBatchFurnitureRequest: Encodable {
    let ids: [Int64]
    let furnitureId: Int64?

    enum CodingKeys: String, CodingKey { case ids, furnitureId }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(ids, forKey: .ids)
        try c.encode(furnitureId, forKey: .furnitureId)
    }
}

struct ItemHouseRequest: Encodable {
    var name: String?
    var address: String?
}

struct ItemRoomRequest: Encodable {
    var houseId: Int64?
    var name: String?
    var floor: Int?
    var note: String?
    var geometry: String?
}

struct ItemFurnitureRequest: Encodable {
    var roomId: Int64?
    var name: String?
    var type: String?
    var note: String?
    var x: Double?
    var y: Double?
    var w: Double?
    var h: Double?

    enum CodingKeys: String, CodingKey { case roomId, name, type, note, x, y, w, h }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(roomId, forKey: .roomId)
        try c.encodeIfPresent(name, forKey: .name)
        try c.encodeIfPresent(type, forKey: .type)
        try c.encodeIfPresent(note, forKey: .note)
        try c.encodeIfPresent(x, forKey: .x)
        try c.encodeIfPresent(y, forKey: .y)
        try c.encodeIfPresent(w, forKey: .w)
        try c.encodeIfPresent(h, forKey: .h)
    }
}

struct ItemFloorPlansRequest: Encodable { let floorPlans: String }
struct ItemRoomGeometryRequest: Encodable { let geometry: String }
struct ItemFurnitureGeometryRequest: Encodable {
    let x: Double
    let y: Double
    let w: Double
    let h: Double
    let roomId: Int64?
    let type: String?

    enum CodingKeys: String, CodingKey { case x, y, w, h, roomId, type }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(x, forKey: .x)
        try c.encode(y, forKey: .y)
        try c.encode(w, forKey: .w)
        try c.encode(h, forKey: .h)
        if let roomId { try c.encode(roomId, forKey: .roomId) }
        if let type { try c.encode(type, forKey: .type) }
    }
}
struct ItemPlaceRequest: Encodable { let relX: Double; let relY: Double }
struct ItemAudienceSaveRequest: Encodable { let targetFamilyIds: [Int64] }
struct ItemIdResponse: Decodable { let id: Int64? }
struct ItemAiTextRequest: Encodable { let query: String }
struct ItemAiPutRequest: Encodable { let text: String }
struct ItemAiPutResponse: Decodable { let reply: String? }
struct ItemAiFindResponse: Decodable { let matches: [ItemRow]? }
struct ItemHouseShare: Decodable, Identifiable {
    let familyId: Int64
    let familyName: String?
    var id: Int64 { familyId }
}
struct ItemUploadResponse: Decodable { let url: String? }
struct ItemTranscribeResponse: Decodable { let text: String? }
struct ItemShareDefaultsResponse: Decodable {
    let targetFamilyIds: [Int64]?
    let families: [ItemShareFamily]?
}
struct ItemShareFamily: Decodable, Identifiable {
    let familyId: Int64
    let familyName: String?
    let alias: String?
    let familyCoverImage: String?
    let circleId: Int64?
    let circleName: String?
    var id: Int64 { familyId }
    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        return familyName?.isEmpty == false ? familyName! : "家庭"
    }
}
struct ItemAudienceResponse: Decodable {
    let selectedFamilyIds: [Int64]?
    let targetFamilyIds: [Int64]?
    let canShare: Bool?
}
struct ItemAudienceSaveResponse: Decodable { let targetCount: Int? }
struct ItemFamilyBrief: Decodable, Identifiable {
    let familyId: Int64
    let name: String?
    let isCurrent: Bool?
    let role: String?
    var id: Int64 { familyId }
}
struct ItemBoolResponse: Decodable {}
