import Foundation

// MARK: - 接口模型(字段对齐 Web `stores/chat.js` 与后端 ChatController)

struct ChatRoomSummary: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let familyName: String?
    let coverImage: String?
    let alias: String?
    let selfRoom: Bool?
    let unread: Int?
    let lastMsgId: Int64?

    var id: Int64 { familyId }

    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "家庭"
    }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, coverImage, alias, unread, lastMsgId
        case selfRoom = "self"
    }
}

struct ChatDMRef: Decodable, Hashable {
    let userId: Int64?
}

struct ChatMessage: Decodable, Identifiable, Hashable {
    let id: Int64
    let familyId: Int64?
    let senderId: Int64?
    let recipientId: Int64?
    let senderName: String?
    let senderAvatar: String?
    let senderFamilyName: String?
    let content: String?
    let msgType: String?
    let payload: String?
    let createdAt: String?
    let dm: ChatDMRef?

    var type: String { (msgType ?? "TEXT").uppercased() }

    var isText: Bool { type == "TEXT" || type.isEmpty }

    /// 消息归属的家庭房间(私聊返回 nil)
    func roomId(ownFamilyId: Int64?) -> Int64? {
        if dm?.userId != nil { return nil }
        return familyId ?? ownFamilyId
    }
}

struct ChatDMUnread: Decodable, Identifiable, Hashable {
    let peerId: Int64?
    let userId: Int64?
    let name: String?
    let avatar: String?
    let unread: Int?
    let lastMsg: ChatMessage?

    var id: Int64 { peerId ?? userId ?? 0 }

    var displayName: String {
        if let name, !name.isEmpty { return name }
        return "家人"
    }
}

struct ChatUnreadResult: Decodable {
    let unread: Int?
    let lastMsgId: Int64?
}

struct ChatReadRequest: Encodable {
    let msgId: Int64?
    let familyId: Int64?

    init(msgId: Int64? = nil, familyId: Int64? = nil) {
        self.msgId = msgId
        self.familyId = familyId
    }
}

struct ChatDMReadRequest: Encodable {
    let peerId: Int64
}

struct ChatUnfurlRequest: Encodable {
    let url: String
}

struct ChatUnfurlResult: Decodable {
    let preview: ChatLinkPreview?
}

struct ChatLinkPreview: Decodable {
    let title: String?
    let description: String?
    let image: String?
    let siteName: String?
}

// MARK: - 消息负载与常量

enum ChatMsgType {
    static let text = "TEXT"
    static let image = "IMAGE"
    static let link = "LINK"
    static let card = "CARD"
    static let gameInvite = "GAME_INVITE"
    static let call = "CALL"
}

enum ChatRules {
    static let draftMax = 2000
    static let imageMaxBytes = 20 * 1024 * 1024
    static let payloadMaxBytes = 4096
    static let keepMessages = 200
    static let callMaxParticipants = 8
    static let heartbeatSeconds: UInt64 = 25
    static let connectTimeoutSeconds: UInt64 = 10
    static let baseRetrySeconds: UInt64 = 3
    static let maxRetrySeconds: UInt64 = 60
}

/// 预设文字颜色(对齐 `utils/chatStyle.js`)
enum ChatStyleOptions {
    static let fontMin = 12
    static let fontMax = 20
    static let fontDefault = 14
    static let colors: [String] = ["", "#d94b3f", "#e07b21", "#2f9b62", "#2f7fe0", "#7a5af5", "#d6417f"]
}

/// 常用表情(对齐 `utils/chatEmoji.js`,取前 72 个常用项)
enum ChatEmojiCatalog {
    static let values: [String] = [
        "😀", "😄", "😁", "😊", "😉", "😍", "🥰", "😘", "😜", "🤪", "🤗", "🤔",
        "😐", "😴", "😪", "🥱", "😅", "😂", "🤣", "😭", "🥲", "😮", "😱", "😤",
        "😡", "🥺", "😇", "🫠", "👍", "👎", "👌", "✌️", "🤝", "👏", "🙌", "🙏",
        "💪", "❤️", "💛", "💚", "💙", "💜", "🎉", "🎂", "🌹", "🍀", "🌟", "✨",
        "🔥", "🎁", "☕", "🍵", "🍜", "🍉", "🍎", "🌈", "☀️", "🌙", "⛅", "❄️",
        "🐱", "🐶", "🐰", "🐻", "🐼", "🌸", "🍃", "🎵", "📷", "🏠", "🚗", "✈️"
    ]
}

/// H5 小游戏邀请目录(对齐 `utils/chatMsg.js` 的 H5_GAMES)
struct ChatGameOption: Identifiable, Hashable {
    let code: String
    let title: String
    let symbol: String
    let route: String

    var id: String { code }

    static let all: [ChatGameOption] = [
        ChatGameOption(code: "game_eight_ball", title: "台球", symbol: "circle.grid.cross", route: "/games/eight-ball"),
        ChatGameOption(code: "game_bubble", title: "泡泡龙", symbol: "bubbles.and.sparkles", route: "/games/embed/bubble"),
        ChatGameOption(code: "game_2048", title: "2048", symbol: "square.grid.3x3", route: "/games/2048"),
        ChatGameOption(code: "game_sudoku", title: "数独", symbol: "tablecells", route: "/games/sudoku"),
        ChatGameOption(code: "game_minesweeper", title: "扫雷", symbol: "flag", route: "/games/minesweeper"),
        ChatGameOption(code: "game_petlink", title: "连连看", symbol: "link", route: "/games/petlink"),
        ChatGameOption(code: "game_tetris", title: "俄罗斯方块", symbol: "square.grid.2x2", route: "/games/tetris"),
        ChatGameOption(code: "game_snake", title: "贪吃蛇", symbol: "scribble.variable", route: "/games/snake"),
        ChatGameOption(code: "game_mahjong", title: "麻将", symbol: "rectangle.3.group", route: "/games/mahjong"),
        ChatGameOption(code: "game_ludo", title: "飞行棋", symbol: "airplane", route: "/games/ludo"),
        ChatGameOption(code: "game_solitaire", title: "纸牌", symbol: "suit.spade", route: "/games/cards/klondike"),
        ChatGameOption(code: "game_spider", title: "蜘蛛纸牌", symbol: "suit.club", route: "/games/cards/spider"),
        ChatGameOption(code: "game_freecell", title: "空当接龙", symbol: "suit.diamond", route: "/games/cards/freecell")
    ]

    static func find(_ code: String?) -> ChatGameOption? {
        guard let code else { return nil }
        return all.first { $0.code == code }
    }
}

/// 待发送的卡片草稿(站内对象 / 游戏邀请 / 分享注入)
struct ChatPendingCard: Identifiable, Equatable {
    let id = UUID()
    let msgType: String
    let content: String
    let payload: [String: Any]

    static func == (lhs: ChatPendingCard, rhs: ChatPendingCard) -> Bool { lhs.id == rhs.id }
}

/// 站内对象选择器条目
struct ChatObjectItem: Identifiable, Hashable {
    let objType: String
    let objId: String
    let title: String
    let sub: String
    let url: String
    let cover: String
    let kindLabel: String

    var id: String { "\(objType)-\(objId)" }
}

/// 亲友圈家庭成员(接口 `/circle/family-members` 只返回 id/name/avatar/online/presenceStatus)
struct ChatCircleMember: Decodable, Identifiable, Hashable {
    let id: Int64
    let name: String?
    let avatar: String?
    let online: Bool?
    let presenceStatus: String?

    var displayName: String {
        if let name, !name.isEmpty { return name }
        return "家人"
    }
}

struct ChatCircleFamilyItem: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let familyName: String?
    let familyCoverImage: String?
    let alias: String?
    let selfFamily: Bool?
    let owner: Bool?

    var id: Int64 { familyId }

    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "家庭"
    }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, familyCoverImage, alias, owner
        case selfFamily = "self"
    }
}

struct ChatCircleItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let coverImage: String?
    let families: [ChatCircleFamilyItem]?

    var displayName: String { (name?.isEmpty == false) ? name! : "亲友圈" }
}

// MARK: - 站内对象选择器 DTO(字段对齐 Web ChatObjectPicker)

struct ChatPageDTO<T: Decodable>: Decodable {
    let records: [T]?
    let total: Int?
}

/// `/file/upload` 返回(不同上传接口字段略有差异,按需取 url / fileFormat / fileSize)
struct ChatUploadResult: Decodable {
    let url: String?
    let fileFormat: String?
    let fileSize: Int64?
}

struct ChatAlbumDTO: Decodable {
    let id: Int64
    let name: String?
    let type: String?
    let coverUrl: String?
    let coverPhotoUrl: String?
}

struct ChatVideoDTO: Decodable {
    let id: Int64
    let title: String?
    let year: Int?
    let visibility: String?
    let poster: String?
}

struct ChatBookDTO: Decodable {
    let id: Int64
    let title: String?
    let author: String?
    let visibility: String?
    let coverUrl: String?
}

struct ChatDiaryDTO: Decodable {
    let id: Int64
    let content: String?
    let visibility: String?
    let authorId: Int64?
}

struct ChatWishDTO: Decodable {
    let id: Int64
    let title: String?
    let reason: String?
    let visibility: String?
}

// MARK: - JSON 负载工具

func chatParsePayload(_ raw: String?) -> [String: Any] {
    guard let raw, let data = raw.data(using: .utf8),
          let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return [:] }
    return object
}

/// 与 Web `serializePayload` 同口径:对象序列化超过 4096 字节视为非法。
func chatSerializePayload(_ object: [String: Any]) -> String? {
    guard JSONSerialization.isValidJSONObject(object),
          let data = try? JSONSerialization.data(withJSONObject: object, options: [.sortedKeys]),
          data.count <= ChatRules.payloadMaxBytes,
          let text = String(data: data, encoding: .utf8) else { return nil }
    return text
}

func chatString(_ value: Any?) -> String {
    if let text = value as? String { return text }
    if let number = value as? NSNumber { return number.stringValue }
    return ""
}

func chatInt64(_ value: Any?) -> Int64? {
    if let number = value as? NSNumber { return number.int64Value }
    if let text = value as? String { return Int64(text) }
    return nil
}

func chatInt(_ value: Any?) -> Int? {
    if let number = value as? NSNumber { return number.intValue }
    if let text = value as? String { return Int(text) }
    return nil
}

func chatDouble(_ value: Any?) -> Double? {
    if let number = value as? NSNumber { return number.doubleValue }
    if let text = value as? String { return Double(text) }
    return nil
}

func chatClip(_ value: String, _ max: Int) -> String {
    value.count > max ? String(value.prefix(max)) : value
}

func chatCardURL(_ raw: String) -> URL? {
    guard raw.hasPrefix("/"), !raw.hasPrefix("//"), !raw.contains("\\"),
          let url = AppConfig.webURL(raw), AppConfig.isSameOrigin(url) else { return nil }
    return url
}

/// 站内对象卡负载
func chatBuildCardPayload(_ item: ChatObjectItem) -> [String: Any]? {
    let allowed = ["ALBUM", "PHOTO", "VIDEO", "BLOG", "DIARY", "BOOK", "WISH", "MATCH"]
    guard allowed.contains(item.objType),
          !item.objId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
          item.objId.count <= 64,
          item.url.count <= 200, chatCardURL(item.url) != nil else { return nil }
    var payload: [String: Any] = [
        "objType": item.objType,
        "objId": item.objId,
        "url": item.url
    ]
    if !item.sub.isEmpty { payload["sub"] = chatClip(item.sub, 200) }
    if !item.cover.isEmpty { payload["cover"] = chatClip(item.cover, 1000) }
    return payload
}

/// 链接卡负载(对齐 `buildLinkPayload`;全空返回 nil,发送纯链接)
func chatBuildLinkPayload(_ preview: ChatLinkPreview?) -> [String: Any]? {
    guard let preview else { return nil }
    var payload: [String: Any] = [:]
    if let title = preview.title, !title.isEmpty { payload["title"] = chatClip(title, 200) }
    if let desc = preview.description, !desc.isEmpty { payload["description"] = chatClip(desc, 500) }
    if let image = preview.image, !image.isEmpty { payload["image"] = chatClip(image, 1000) }
    if let site = preview.siteName, !site.isEmpty { payload["siteName"] = chatClip(site, 100) }
    return payload.isEmpty ? nil : payload
}

func chatBuildGamePayload(_ code: String) -> [String: Any]? {
    guard ChatGameOption.find(code) != nil else { return nil }
    return ["gameCode": code]
}

/// 与 Web `mergeMessages` 同口径:按 id 去重、升序、保留最近 keep 条。
func chatMergeMessages(_ cached: [ChatMessage], _ incoming: [ChatMessage], keep: Int = ChatRules.keepMessages) -> [ChatMessage] {
    var byId: [Int64: ChatMessage] = [:]
    for item in cached { byId[item.id] = item }
    for item in incoming { byId[item.id] = item }
    let sorted = byId.values.sorted { $0.id < $1.id }
    return sorted.count > keep ? Array(sorted.suffix(keep)) : sorted
}

/// 时间格式化:消息元信息 `MM-DD HH:mm`(对齐 ChatMessages 的 `fmtTime`)
func chatMessageTime(_ raw: String?) -> String {
    guard let raw, !raw.isEmpty else { return "" }
    let normalized = raw.replacingOccurrences(of: "T", with: " ")
    guard normalized.count >= 16 else { return normalized }
    let start = normalized.index(normalized.startIndex, offsetBy: 5)
    let end = normalized.index(normalized.startIndex, offsetBy: 16)
    return String(normalized[start..<end])
}
