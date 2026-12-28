import Foundation

/// 仅显式提供的字段进入请求。Int64 保持原类型，避免桥接到浮点数后丢失精度。
struct ItemFields: Encodable {
    private struct Key: CodingKey {
        var stringValue: String
        var intValue: Int? { nil }
        init(stringValue: String) { self.stringValue = stringValue }
        init?(intValue: Int) { nil }
    }

    private var values: [String: any Encodable]
    init(_ values: [String: any Encodable] = [:]) { self.values = values }
    subscript(_ name: String) -> (any Encodable)? {
        get { values[name] }
        set { values[name] = newValue }
    }
    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: Key.self)
        for (k, v) in values {
            try v.encode(to: container.superEncoder(forKey: Key(stringValue: k)))
        }
    }

    func versioned(_ requestId: String, house: Int64?, versions: [Int64: Int64], single: Bool) -> ItemFields {
        var body = self
        body["requestId"] = requestId
        if let house { body["expectedPlanVersion"] = versions[house] }
        if !single {
            body["expectedPlanVersions"] = Dictionary(uniqueKeysWithValues: versions.map { (String($0.key), $0.value) })
        }
        return body
    }

    static func relocate(
        _ row: ItemRow, room: Int64?, furniture: Int64?, position: String? = nil,
        clearIfBlank: Bool = false
    ) throws -> ItemFields {
        guard let version = row.locationVersion else { throw ItemIssue("请先读取最新位置") }
        var body = ItemFields(["id": row.id, "expectedLocationVersion": version])
        if row.furnitureId != furniture || (furniture == nil && row.roomId != room) {
            body["replaceAnchor"] = true
            body["markSource"] = "NONE"
            if let furniture { body["furnitureId"] = furniture } else { body["roomId"] = room }
        }
        if let text = position?.trimmingCharacters(in: .whitespacesAndNewlines), text != (row.position ?? "") {
            if !text.isEmpty { body["position"] = text } else if clearIfBlank { body["clearPosition"] = true }
        }
        return body
    }
}

struct ItemClear: Encodable {
    func encode(to encoder: Encoder) throws {
        var field = encoder.singleValueContainer()
        try field.encodeNil()
    }
}

struct ItemIssue: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

struct ItemReceipt: Decodable, Equatable {
    let requestId: String
    let status: String
    let resultId: Int64?
    let undoSeconds: Int?
}

struct ItemImpact: Decodable {
    let previewId: String
    let rooms: [ItemRoom]?
    let furnitureCount: Int?
    let itemCount: Int?
    let scatterCount: Int?
    let sourceScale: Double?
    let targetScale: Double?
    let newFloor: Bool?
    let overlapRooms: [String]?
    var summary: String {
        let names = (rooms ?? []).map(\.displayName).joined(separator: "、")
        var lines = [
            names, "房间 \(rooms?.count ?? 0) 间，家具 \(furnitureCount ?? 0) 件，物品 \(itemCount ?? 0) 件（散放 \(scatterCount ?? 0) 件）",
        ]
        if newFloor == true { lines.append("保存时将同时创建目标楼层。") }
        if let sourceScale, let targetScale, sourceScale != targetScale {
            lines.append("按 \(sourceScale) → \(targetScale) px/m 换算，保留实际尺寸。")
        }
        if let overlapRooms, !overlapRooms.isEmpty { lines.append("将与以下房间重叠：" + overlapRooms.joined(separator: "、")) }
        return lines.filter { !$0.isEmpty }.joined(separator: "\n")
    }
}

struct ItemRegistration: Decodable {
    struct Plan: Decodable {
        let roomId: Int64?
        let furnitureId: Int64?
        let name: String?
        let aliases: String?
        let type: String?
        let position: String?
        let quantity: Double?
        let unit: String?
        let move: Bool?
    }
    let plan: Plan
    let matches: [ItemRow]?
    let requiresConfirmation: Bool?

    /// “钥匙放哪里了”是查找。只有明确的放置陈述才进入只读预览。
    static func shouldRegister(_ text: String) -> Bool {
        !text.contains(where: { "找哪".contains($0) }) && text.contains(where: { "放摆搁塞挂".contains($0) })
    }

    /// 多套房有同名柜子或房间时，不把模型返回的任意一个 id 当成用户选择。
    func uniqueTarget(rooms: [ItemRoom], furniture: [ItemFurniture]) -> (room: Int64?, furniture: Int64?)? {
        func key(_ name: String) -> String { name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
        if let id = plan.furnitureId {
            guard let f = furniture.first(where: { $0.id == id }),
                !furniture.contains(where: { $0.id != id && key($0.displayName) == key(f.displayName) })
            else { return nil }
            return (f.roomId, id)
        }
        guard let id = plan.roomId, let r = rooms.first(where: { $0.id == id }),
            !rooms.contains(where: { $0.id != id && key($0.displayName) == key(r.displayName) })
        else { return nil }
        return (id, nil)
    }

    static func accepts(owner: Int64?, home: Int64?, room: ItemRoom?, furniture: ItemFurniture?) -> Bool {
        guard let owner else { return true }
        return (furniture?.familyId ?? room?.familyId ?? home) == owner
    }
}

struct ItemDraft {
    var name = ""
    var aliases = ""
    var type = "OTHER"
    var quantity = "1"
    var unit = ""
    var note = ""
    var position = ""
    var imageUrl = ""
    var visibility = "FAMILY"
    var storedAt = ""
    var shelfLife = ""
    var shelfLifeUnit = ""
    var roomId: Int64?
    var furnitureId: Int64?
    var pin: ItemPoint?

    init(row: ItemRow?, defaultRoom: Int64? = nil, defaultFurniture: Int64? = nil) {
        guard let row else {
            roomId = defaultRoom
            furnitureId = defaultFurniture
            return
        }
        name = row.name ?? ""
        aliases = row.aliases ?? ""
        type = row.type ?? "OTHER"
        quantity = row.quantity.map { String($0) } ?? ""
        unit = row.unit ?? ""
        note = row.note ?? ""
        position = row.position ?? ""
        imageUrl = row.imageUrl ?? ""
        visibility = row.visibility ?? "FAMILY"
        storedAt = (row.storedAt ?? "").replacingOccurrences(of: "T", with: " ")
        shelfLife = row.shelfLife.map { String(format: "%.0f", $0) } ?? ""
        shelfLifeUnit = row.shelfLifeUnit ?? ""
        furnitureId = row.furnitureId
        roomId = row.roomId
        if row.markSource == "MANUAL", let x = row.relX, let y = row.relY {
            pin = ItemPoint(x: x, y: y)
        }
    }

    func sameAnchor(_ row: ItemRow?) -> Bool {
        guard let row else { return false }
        return furnitureId == row.furnitureId && (furnitureId != nil || roomId == row.roomId)
    }

    mutating func select(room: Int64?, furniture: Int64?, restoring original: ItemRow? = nil) {
        let changed = furniture != furnitureId || (furniture == nil && roomId != room)
        roomId = room
        furnitureId = furniture
        if changed { pin = sameAnchor(original) ? ItemDraft(row: original).pin : nil }
    }

    func patch(existing: ItemRow?, clearPin: Bool = false) throws -> ItemFields {
        let original = ItemDraft(row: existing)
        var body = ItemFields()
        let creating = existing == nil
        if let existing {
            guard let version = existing.locationVersion else { throw ItemIssue("请先刷新物品位置") }
            body["expectedLocationVersion"] = version
        }
        guard !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw ItemIssue("请填写物品名") }
        var clear: [String] = []
        func field(_ key: String, _ path: KeyPath<ItemDraft, String>) {
            let input = self[keyPath: path]
            guard creating || input != original[keyPath: path] else { return }
            let value = input.trimmingCharacters(in: .whitespacesAndNewlines)
            if !value.isEmpty { body[key] = value } else if !creating { clear.append(key) }
        }
        field("name", \.name)
        field("aliases", \.aliases)
        field("position", \.position)
        field("imageUrl", \.imageUrl)
        field("type", \.type)
        field("unit", \.unit)
        field("note", \.note)
        field("visibility", \.visibility)
        field("storedAt", \.storedAt)
        field("shelfLifeUnit", \.shelfLifeUnit)
        for (key, input, previous) in [
            ("quantity", quantity, original.quantity), ("shelfLife", shelfLife, original.shelfLife),
        ] {
            if !creating && input == previous { continue }
            if input.isEmpty {
                if !creating { clear.append(key) }
            } else {
                guard let value = Double(input), value.isFinite, value >= 0 else { throw ItemIssue("数量和保质期应为有效数字") }
                if key == "shelfLife" {
                    guard value >= 1, value <= 2147483647, value == floor(value) else { throw ItemIssue("保质期应为正整数") }
                    body[key] = Int(value)
                    if shelfLifeUnit.isEmpty { body["shelfLifeUnit"] = "DAY" }
                } else {
                    guard value <= 99999999.99,
                        input.range(of: #"^(?:[0-9]+(?:\.[0-9]{0,2})?|\.[0-9]{1,2})$"#, options: .regularExpression) != nil
                    else {
                        throw ItemIssue("数量应小于 100000000，最多两位小数")
                    }
                    body[key] = value
                }
            }
        }
        if !clear.isEmpty { body["clearFields"] = clear }
        let moved = furnitureId != original.furnitureId || (furnitureId == nil && roomId != original.roomId)
        if creating || moved {
            body["replaceAnchor"] = true
            if let furnitureId { body["furnitureId"] = furnitureId } else { body["roomId"] = roomId }
        }
        if creating || moved || original.pin != pin || clearPin {
            if let pin {
                body["markSource"] = "MANUAL"
                body["relX"] = pin.x
                body["relY"] = pin.y
            } else {
                body["markSource"] = "NONE"
            }
        }
        return body
    }
}
