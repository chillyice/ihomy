import Foundation
import CoreGraphics

// MARK: - 字典与展示文案(与 Web item_type 字典、visibility 选项对齐)

enum ItemDict {
    static let itemTypes = ["KITCHENWARE", "INGREDIENT", "DAILY", "CLOTHES", "TOOL", "OTHER"]
    static let furnitureTypes = ["衣柜", "床", "冰箱", "书桌", "沙发", "茶几", "柜子", "餐桌", "书架", "其他"]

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
    }

    var displayName: String { name?.isEmpty == false ? name! : "未命名物品" }

    var locationText: String {
        let parts = [houseName, roomName, furnitureName].compactMap { $0 }.filter { !$0.isEmpty }
        return parts.isEmpty ? "暂未定位" : parts.joined(separator: " / ")
    }

    var searchPath: String {
        let parts = [houseName, roomName, furnitureName, position].compactMap { $0 }.filter { !$0.isEmpty }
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
        let due = Calendar.current.date(byAdding: .day, value: Int(days), to: date) ?? date
        let left = IhomyDate.daysBetween(from: Date(), to: due)
        let unit = shelfLifeUnit ?? "天"
        if left < 0 { return "已过期 \(-left) 天" }
        if left == 0 { return "今天到期" }
        if left <= 7 { return "还有 \(unit == "天" ? "\(left) 天" : "\(left)\(unit)") 到期" }
        return nil
    }
}

// MARK: - 房子 / 房间 / 家具 / 户型图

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
    var note: String?

    var displayName: String { name?.isEmpty == false ? name! : "未命名家具" }
    var hasGeometry: Bool { x != nil && y != nil && w != nil && h != nil }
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

    var displayName: String { name?.isEmpty == false ? name! : "未命名物品" }
    var typeLabel: String { ItemDict.itemTypeLabel(type) }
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

    var safeRooms: [ItemRoom] { rooms ?? [] }
    var safeFurnitures: [ItemFurniture] { furnitures ?? [] }
    var safeItems: [ItemFloorItem] { items ?? [] }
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
    var opacity: Double = 1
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
struct ItemHouseSharesRequest: Encodable { let familyIds: [Int64] }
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
