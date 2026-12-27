import Foundation

// MARK: - 菜谱模型与字典

struct KitchenRecipeBrief: Decodable, Identifiable, Equatable {
    let id: Int64
    let name: String
    let coverImage: String?
    let cuisine: String?
    let category: String?
    let flavor: String?
    let authorId: Int64?
    let authorName: String?
    let createdAt: String?

    private enum CodingKeys: String, CodingKey {
        case id, name, coverImage, cuisine, category, flavor, authorId, authorName, createdAt, reason
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        name = kitchenDecodeString(c, .name) ?? ""
        coverImage = kitchenDecodeString(c, .coverImage)
        cuisine = kitchenDecodeString(c, .cuisine)
        category = kitchenDecodeString(c, .category)
        flavor = kitchenDecodeString(c, .flavor)
        authorId = kitchenDecodeInt64(c, .authorId)
        authorName = kitchenDecodeString(c, .authorName)
        createdAt = kitchenDecodeString(c, .createdAt)
    }
}

struct KitchenRecipeGroup: Decodable, Identifiable, Equatable {
    let category: String
    let items: [KitchenRecipeBrief]

    var id: String { category }

    private enum CodingKeys: String, CodingKey {
        case category, items
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        category = kitchenDecodeString(c, .category) ?? "HOT"
        items = (try? c.decode([KitchenRecipeBrief].self, forKey: .items)) ?? []
    }
}

struct KitchenMenuResponse: Decodable {
    let groups: [KitchenRecipeGroup]
    let todayRecommend: [KitchenRecipeBrief]

    private enum CodingKeys: String, CodingKey {
        case groups, todayRecommend
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        groups = (try? c.decode([KitchenRecipeGroup].self, forKey: .groups)) ?? []
        todayRecommend = (try? c.decode([KitchenRecipeBrief].self, forKey: .todayRecommend)) ?? []
    }
}

struct KitchenRecipeDetail: Decodable, Identifiable, Equatable {
    func canEdit(viewer: Int64?, owner: Bool) -> Bool {
        guard id > 0, let viewer, viewer > 0 else { return false }
        return owner || authorId == viewer
    }

    let id: Int64
    let name: String
    let coverImage: String?
    let cuisine: String?
    let category: String?
    let flavor: String?
    let description: String?
    let ingredients: String?
    let equipment: String?
    let steps: String?
    let authorId: Int64?
    let authorName: String?
    let createdAt: String?

    private enum CodingKeys: String, CodingKey {
        case id, name, coverImage, cuisine, category, flavor, description
        case ingredients, equipment, steps, authorId, authorName, createdAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        name = kitchenDecodeString(c, .name) ?? ""
        coverImage = kitchenDecodeString(c, .coverImage)
        cuisine = kitchenDecodeString(c, .cuisine)
        category = kitchenDecodeString(c, .category)
        flavor = kitchenDecodeString(c, .flavor)
        description = kitchenDecodeString(c, .description)
        ingredients = kitchenDecodeString(c, .ingredients)
        equipment = kitchenDecodeString(c, .equipment)
        steps = kitchenDecodeString(c, .steps)
        authorId = kitchenDecodeInt64(c, .authorId)
        authorName = kitchenDecodeString(c, .authorName)
        createdAt = kitchenDecodeString(c, .createdAt)
    }

    var ingredientList: [KitchenRecipeIngredient] {
        kitchenParseJSONArray(ingredients, as: [KitchenRecipeIngredient].self)
    }

    var equipmentList: [KitchenRecipeEquipment] {
        kitchenParseJSONArray(equipment, as: [KitchenRecipeEquipment].self)
    }

    var stepList: [KitchenRecipeStep] {
        kitchenParseJSONArray(steps, as: [KitchenRecipeStep].self)
    }
}

struct KitchenRecipeIngredient: Codable, Equatable {
    var name: String
    var quantity: String
    var unit: String

    init(name: String = "", quantity: String = "", unit: String = "") {
        self.name = name
        self.quantity = quantity
        self.unit = unit
    }

    private enum CodingKeys: String, CodingKey {
        case name, quantity, unit
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = kitchenDecodeString(c, .name) ?? ""
        quantity = kitchenDecodeString(c, .quantity) ?? ""
        unit = kitchenDecodeString(c, .unit) ?? ""
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(name, forKey: .name)
        try c.encode(quantity, forKey: .quantity)
        try c.encode(unit, forKey: .unit)
    }
}

struct KitchenRecipeEquipment: Codable, Equatable {
    var name: String

    init(name: String = "") {
        self.name = name
    }

    private enum CodingKeys: String, CodingKey {
        case name
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = kitchenDecodeString(c, .name) ?? ""
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(name, forKey: .name)
    }
}

struct KitchenRecipeStep: Codable, Equatable {
    var content: String
    var image_url: String
    var video_url: String
    var audio_url: String
    var heat: String
    var timer_seconds: Int
    var ingredients: [KitchenRecipeIngredient]

    static let heatOptions = ["LOW", "MEDIUM", "HIGH", "OFF"]
    static let heatNames = ["LOW": "小火", "MEDIUM": "中火", "HIGH": "大火", "OFF": "关火"]
    var visualOnly: Bool {
        (!image_url.isEmpty || !video_url.isEmpty) && content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && ingredients.isEmpty && audio_url.isEmpty
    }

    var hasContent: Bool {
        !content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        !image_url.isEmpty || !video_url.isEmpty || !audio_url.isEmpty ||
        !heat.isEmpty || timer_seconds > 0 || !ingredients.isEmpty
    }

    init(content: String = "", image_url: String = "", video_url: String = "", audio_url: String = "",
         heat: String = "", timer_seconds: Int = 0, ingredients: [KitchenRecipeIngredient] = []) {
        self.content = content
        self.image_url = image_url
        self.video_url = video_url
        self.audio_url = audio_url
        self.heat = heat
        self.timer_seconds = timer_seconds
        self.ingredients = ingredients
    }

    private enum CodingKeys: String, CodingKey {
        case content, image_url, video_url, audio_url, heat, timer_seconds, ingredients
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        content = kitchenDecodeString(c, .content) ?? ""
        image_url = kitchenDecodeString(c, .image_url) ?? ""
        video_url = kitchenDecodeString(c, .video_url) ?? ""
        audio_url = kitchenDecodeString(c, .audio_url) ?? ""
        let level = kitchenDecodeString(c, .heat) ?? ""
        heat = Self.heatOptions.contains(level) ? level : ""
        let duration = kitchenDecodeInt(c, .timer_seconds) ?? 0
        timer_seconds = (1..<86400).contains(duration) ? duration : 0
        ingredients = ((try? c.decode([KitchenRecipeIngredient].self, forKey: .ingredients)) ?? [])
            .filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(content, forKey: .content)
        try c.encode(image_url, forKey: .image_url)
        try c.encode(video_url, forKey: .video_url)
        try c.encode(audio_url, forKey: .audio_url)
        try c.encode(heat, forKey: .heat)
        try c.encode(timer_seconds, forKey: .timer_seconds)
        try c.encode(ingredients, forKey: .ingredients)
    }
}

func kitchenStepClock(_ seconds: Int) -> String {
    let tail = String(format: "%02d:%02d", seconds / 60 % 60, seconds % 60)
    return seconds >= 3600 ? String(format: "%02d:", seconds / 3600) + tail : tail
}

func kitchenStepTimeLeft(_ deadline: Date, now: Date) -> Int {
    max(0, Int(ceil(deadline.timeIntervalSince(now))))
}

/// 直接比较有类型的字段，空白步骤不算修改。直到提交时才序列化为兼容旧菜谱的 JSON 字符串。
struct KitchenRecipeDraft: Equatable {
    let name: String
    let coverImage: String
    let cuisine: String
    let category: String
    let flavor: String
    let description: String
    let ingredients: [KitchenRecipeIngredient]
    let equipment: [KitchenRecipeEquipment]
    let steps: [KitchenRecipeStep]

    var request: KitchenRecipeSaveRequest {
        KitchenRecipeSaveRequest(
            name: name, coverImage: coverImage, cuisine: cuisine, category: category, flavor: flavor, description: description,
            ingredients: kitchenEncodeJSONArray(ingredients), equipment: kitchenEncodeJSONArray(equipment),
            steps: kitchenEncodeJSONArray(steps)
        )
    }
}

struct KitchenRecipeSaveRequest: Encodable {
    let stepVersion = 2
    let name: String
    let coverImage: String
    let cuisine: String
    let category: String
    let flavor: String
    let description: String
    let ingredients: String
    let equipment: String
    let steps: String
}

struct KitchenUploadResponse: Decodable {
    let url: String?
    let fileFormat: String?
    let fileSize: Int64?
}

enum KitchenDict {
    static let cuisines = ["CHUAN", "YUE", "LU", "SU", "ZHE", "MIN", "XIANG", "HUI", "OTHER"]
    static let categories = ["HOT", "HARD", "COLD", "STAPLE", "PORRIDGE", "DESSERT"]
    static let flavors = ["SAVORY", "SPICY", "SWEET_SOUR", "LIGHT", "OTHER"]

    private static let cuisineNames: [String: String] = [
        "CHUAN": "川菜", "YUE": "粤菜", "LU": "鲁菜", "SU": "苏菜", "ZHE": "浙菜",
        "MIN": "闽菜", "XIANG": "湘菜", "HUI": "徽菜", "OTHER": "其他"
    ]
    private static let categoryNames: [String: String] = [
        "HOT": "热菜", "HARD": "硬菜", "COLD": "凉菜", "STAPLE": "主食",
        "PORRIDGE": "粥饮", "DESSERT": "甜点"
    ]
    private static let flavorNames: [String: String] = [
        "SAVORY": "咸鲜", "SPICY": "麻辣", "SWEET_SOUR": "酸甜", "LIGHT": "清淡", "OTHER": "其他"
    ]

    static func cuisine(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "" }
        return cuisineNames[code] ?? code
    }

    static func category(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "" }
        return categoryNames[code] ?? code
    }

    static func flavor(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "" }
        return flavorNames[code] ?? code
    }
}

// MARK: - 食材模型(物品定位 /item/list)

struct KitchenIngredientItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let familyId: Int64?
    let createdBy: Int64?
    let visibility: String?
    let aliases: String?
    let position: String?
    let name: String
    let imageUrl: String
    let quantity: Double?
    let unit: String
    let note: String
    let storedAt: String?
    let shelfLife: Int?
    let shelfLifeUnit: String
    let furnitureId: Int64?
    let roomId: Int64?
    let houseId: Int64?
    let furnitureName: String?
    let roomName: String?
    let houseName: String?
    let type: String?

    private enum CodingKeys: String, CodingKey {
        case id, name, image_url, quantity, unit, note, stored_at
        case family_id, created_by, visibility, aliases, position
        case shelf_life, shelf_life_unit, furniture_id, room_id, house_id
        case furniture_name, room_name, house_name, type
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        name = kitchenDecodeString(c, .name) ?? ""
        imageUrl = kitchenDecodeString(c, .image_url) ?? ""
        familyId = kitchenDecodeInt64(c, .family_id)
        createdBy = kitchenDecodeInt64(c, .created_by)
        visibility = kitchenDecodeString(c, .visibility)
        aliases = kitchenDecodeString(c, .aliases)
        position = kitchenDecodeString(c, .position)
        quantity = kitchenDecodeDouble(c, .quantity)
        unit = kitchenDecodeString(c, .unit) ?? ""
        note = kitchenDecodeString(c, .note) ?? ""
        storedAt = kitchenDecodeString(c, .stored_at)
        shelfLife = kitchenDecodeInt(c, .shelf_life)
        shelfLifeUnit = kitchenDecodeString(c, .shelf_life_unit) ?? ""
        furnitureId = kitchenDecodeInt64(c, .furniture_id)
        roomId = kitchenDecodeInt64(c, .room_id)
        houseId = kitchenDecodeInt64(c, .house_id)
        furnitureName = kitchenDecodeString(c, .furniture_name)
        roomName = kitchenDecodeString(c, .room_name)
        houseName = kitchenDecodeString(c, .house_name)
        type = kitchenDecodeString(c, .type)
    }

    var locationText: String {
        [houseName, roomName, furnitureName]
            .compactMap { ($0 ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    /// 取出/编辑库存判断:有数量且 ≥1 才允许一键取出 1。
    var canTakeOne: Bool {
        guard let quantity else { return false }
        return quantity >= 1
    }

    var quantityText: String? {
        guard let quantity else { return nil }
        return KitchenNumberFormat.text(quantity)
    }
}

enum KitchenNumberFormat {
    static func text(_ value: Double) -> String {
        if value.rounded() == value, abs(value) < 1e15 {
            return String(format: "%.0f", value)
        }
        var text = String(format: "%.2f", value)
        while text.hasSuffix("0") { text.removeLast() }
        if text.hasSuffix(".") { text.removeLast() }
        return text
    }
}

struct KitchenWarnInfo: Equatable {
    let level: String
    let text: String
}

struct KitchenItemSaveRequest: Encodable {
    let name: String
    let aliases: String?
    let position: String?
    let imageUrl: String
    let type: String
    let quantity: Double?
    let unit: String
    let furnitureId: Int64?
    let note: String
    let storedAt: String?
    let shelfLife: Int?
    let shelfLifeUnit: String
}

struct KitchenTakeRequest: Encodable {
    let amount: Double
}

// MARK: - 位置树(房子 / 房间 / 家具)

struct KitchenHouse: Decodable, Identifiable, Equatable {
    let id: Int64
    let familyId: Int64?
    let name: String

    private enum CodingKeys: String, CodingKey {
        case id, name, familyId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        familyId = kitchenDecodeInt64(c, .familyId)
        name = kitchenDecodeString(c, .name) ?? ""
    }
}

struct KitchenRoom: Decodable, Identifiable, Equatable {
    let id: Int64
    let houseId: Int64
    let name: String

    private enum CodingKeys: String, CodingKey {
        case id, houseId, name
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        houseId = kitchenDecodeInt64(c, .houseId) ?? 0
        name = kitchenDecodeString(c, .name) ?? ""
    }
}

struct KitchenFurniture: Decodable, Identifiable, Equatable {
    let id: Int64
    let roomId: Int64?
    let name: String
    let type: String?

    private enum CodingKeys: String, CodingKey {
        case id, roomId, name, type
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = kitchenDecodeInt64(c, .id) ?? 0
        roomId = kitchenDecodeInt64(c, .roomId)
        name = kitchenDecodeString(c, .name) ?? ""
        type = kitchenDecodeString(c, .type)
    }
}

// MARK: - 日期与预警(对齐 Web Ingredient.vue)

enum KitchenDate {
    private static let storedFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return f
    }()

    private static let dayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    static func nowString() -> String {
        storedFormatter.string(from: Date())
    }

    static func format(_ date: Date) -> String {
        storedFormatter.string(from: date)
    }

    static func parseStoredAt(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        if let date = storedFormatter.date(from: normalized) { return date }
        return dayFormatter.date(from: String(normalized.prefix(10)))
    }

    static func dayString(_ date: Date) -> String {
        dayFormatter.string(from: date)
    }
}

func kitchenShelfTotalMs(_ item: KitchenIngredientItem) -> Double? {
    guard let shelf = item.shelfLife, shelf > 0 else { return nil }
    let unit = item.shelfLifeUnit.isEmpty ? "DAY" : item.shelfLifeUnit
    let factor: Double
    switch unit {
    case "HOUR": factor = 3_600_000
    case "MONTH": factor = 30 * 86_400_000
    default: factor = 86_400_000
    }
    return Double(shelf) * factor
}

func kitchenExpiryDate(_ item: KitchenIngredientItem) -> Date? {
    guard let stored = KitchenDate.parseStoredAt(item.storedAt), let total = kitchenShelfTotalMs(item) else { return nil }
    return stored.addingTimeInterval(total / 1000)
}

/// 三档预警:红=已过期;黄=总时长≤3天或剩余≤10%;绿=健康。
func kitchenWarnInfo(_ item: KitchenIngredientItem, now: Date = Date()) -> KitchenWarnInfo? {
    guard let expiry = kitchenExpiryDate(item), let totalMs = kitchenShelfTotalMs(item) else { return nil }
    let dateText = KitchenDate.dayString(expiry)
    let remainingMs = expiry.timeIntervalSince(now) * 1000
    if remainingMs < 0 {
        let days = Int(ceil(-remainingMs / 86_400_000))
        let text = days >= 1 ? "已过期\(days)天" : "已过期"
        return KitchenWarnInfo(level: "red", text: "\(text) · 到期 \(dateText)")
    }
    let level = (totalMs / 86_400_000 <= 3 || remainingMs <= totalMs * 0.1) ? "yellow" : "green"
    let days = Int(ceil(remainingMs / 86_400_000))
    return KitchenWarnInfo(level: level, text: "剩余\(days)天 · 到期 \(dateText)")
}

// MARK: - 灵活解码与 JSON 数组工具

func kitchenDecodeString<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> String? {
    if let value = try? c.decode(String.self, forKey: key) { return value }
    if let value = try? c.decode(Bool.self, forKey: key) { return value ? "true" : "false" }
    if let value = try? c.decode(Int64.self, forKey: key) { return String(value) }
    if let value = try? c.decode(Double.self, forKey: key) { return KitchenNumberFormat.text(value) }
    return nil
}

func kitchenDecodeDouble<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Double? {
    if let value = try? c.decode(Double.self, forKey: key) { return value }
    if let value = try? c.decode(Int64.self, forKey: key) { return Double(value) }
    if let text = try? c.decode(String.self, forKey: key) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return nil }
        return Double(trimmed)
    }
    return nil
}

func kitchenDecodeInt64<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Int64? {
    if let value = try? c.decode(Int64.self, forKey: key) { return value }
    if let value = try? c.decode(Int.self, forKey: key) { return Int64(value) }
    if let value = try? c.decode(Double.self, forKey: key) { return Int64(value) }
    if let text = try? c.decode(String.self, forKey: key) {
        return Int64(text.trimmingCharacters(in: .whitespacesAndNewlines))
    }
    return nil
}

func kitchenDecodeInt<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Int? {
    if let value = try? c.decode(Int.self, forKey: key) { return value }
    if let value = try? c.decode(Int64.self, forKey: key) { return Int(value) }
    if let value = try? c.decode(Double.self, forKey: key) { return Int(value) }
    if let text = try? c.decode(String.self, forKey: key) {
        return Int(text.trimmingCharacters(in: .whitespacesAndNewlines))
    }
    return nil
}

func kitchenParseJSONArray<T: Decodable>(_ raw: String?, as type: [T].Type) -> [T] {
    guard let raw, !raw.isEmpty, let data = raw.data(using: .utf8) else { return [] }
    return (try? JSONDecoder().decode([T].self, from: data)) ?? []
}

func kitchenEncodeJSONArray<T: Encodable>(_ items: [T]) -> String {
    guard let data = try? JSONEncoder().encode(items), let text = String(data: data, encoding: .utf8) else {
        return "[]"
    }
    return text
}

// MARK: - 路由与回退辅助

@MainActor
func kitchenPush(env: AppEnvironment, route: NativeRoute) {
    if env.layout.isMobileLayout {
        env.router.pushMobile(route)
        return
    }
    if env.theme.theme == .warm {
        env.router.desktopPath.append(route)
        return
    }
    env.router.open(route)
}

/// 保存后替换编辑页，保留上一级，原本从详情进入时避免堆叠相同页面。
@MainActor
func kitchenShowSavedRecipe(env: AppEnvironment, id: String) {
    let detail = NativeRoute.kitchenRecipeDetail(id)
    func updated(_ stack: [NativeRoute]) -> [NativeRoute] {
        var routes = stack
        if case .some(.kitchenRecipeEdit(_)) = routes.last { routes.removeLast() }
        if routes.last != detail { routes.append(detail) }
        return routes
    }
    if env.layout.isMobileLayout {
        env.router.mobilePath = updated(env.router.mobilePath)
    } else if env.theme.theme == .warm {
        env.router.desktopPath = updated(env.router.desktopPath)
    } else {
        env.router.open(detail)
    }
}

/// 删除后回到厨房首页，无法截断时返回 false 由调用方 dismiss。
@MainActor
@discardableResult
func kitchenPopToHome(env: AppEnvironment) -> Bool {
    func isKitchenRoot(_ route: NativeRoute) -> Bool {
        if case .kitchen = route { return true }
        return false
    }
    if env.layout.isMobileLayout {
        if let index = env.router.mobilePath.lastIndex(where: isKitchenRoot) {
            env.router.mobilePath = Array(env.router.mobilePath.prefix(index + 1))
            return true
        }
        return false
    }
    if env.theme.theme == .warm {
        if let index = env.router.desktopPath.lastIndex(where: isKitchenRoot) {
            env.router.desktopPath = Array(env.router.desktopPath.prefix(index + 1))
            return true
        }
        return false
    }
    env.router.open(.kitchen)
    return true
}

/// 返回上一级(取消编辑):手机退栈、暖居桌面退栈,否则 dismiss。
@MainActor
@discardableResult
func kitchenPopLast(env: AppEnvironment) -> Bool {
    if env.layout.isMobileLayout {
        if !env.router.mobilePath.isEmpty {
            env.router.popMobile()
            return true
        }
        return false
    }
    if env.theme.theme == .warm {
        if !env.router.desktopPath.isEmpty {
            env.router.desktopPath.removeLast()
            return true
        }
        return false
    }
    return false
}
