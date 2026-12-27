import Foundation

// MARK: - 公共模型(保留现有名称,供首页、随手拍、愿望等模块复用)

struct SharedFromInfo: Decodable, Hashable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let familyCoverImage: String?
    let contentId: Int64?

    /// 圈内称呼优先,其次家庭名(对应 Web `s.alias || s.familyName`)。
    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return ""
    }
}

struct AlbumSummary: Decodable, Identifiable {
    let id: Int64
    let name: String
    let type: String?
    let visibility: String?
    let coverPhotoUrl: String?
    let cover: String?
    let photoCount: Int?
    let totalPhotoCount: Int?
    let childCount: Int?
    let parentId: Int64?
    let sourceDeviceId: Int64?
    let sourceDeviceName: String?
    let sourcePath: String?
    let syncStatus: String?
    let lastSyncedAt: String?
    let createdBy: Int64?
    let createdAt: String?
    let sharedFrom: SharedFromInfo?
    let readOnly: Bool?

    var coverPath: String? {
        if let cover, !cover.isEmpty { return cover }
        if let coverPhotoUrl, !coverPhotoUrl.isEmpty { return coverPhotoUrl }
        return nil
    }

    /// 与 Web `albumVis` 同口径:新列优先,老数据按 type 推导。
    var normalizedVisibility: String {
        if let visibility, !visibility.isEmpty { return visibility.uppercased() }
        return type == "private" ? "PRIVATE" : "PUBLIC"
    }

    var displayPhotoCount: Int { totalPhotoCount ?? photoCount ?? 0 }

    var isMapped: Bool { sourceDeviceId != nil }

    /// 管理权限:已登录 && 非只读 && (家长 || 创建者本人)。
    func canManage(user: AuthUser?, isLoggedIn: Bool, isOwner: Bool) -> Bool {
        guard isLoggedIn, readOnly != true, sharedFrom == nil else { return false }
        if isOwner { return true }
        return createdBy != nil && createdBy == user?.id
    }
}

struct AlbumEntity: Decodable {
    let id: Int64
    let name: String?
    let type: String?
    let visibility: String?
    let description: String?
    let coverPhotoUrl: String?
    let coverUrl: String?
    let shareToken: String?
    let familyId: Int64?
    let parentId: Int64?
    let sourceDeviceId: Int64?
    let sourceDeviceName: String?
    let sourcePath: String?
    let backupKey: String?
    let syncStatus: String?
    let lastSyncedAt: String?
    let createdBy: Int64?
    let createdAt: String?
    let updatedAt: String?
    let deleted: Int?
    let deletedAt: String?

    var coverPath: String? {
        if let coverPhotoUrl, !coverPhotoUrl.isEmpty { return coverPhotoUrl }
        if let coverUrl, !coverUrl.isEmpty { return coverUrl }
        return nil
    }

    var normalizedVisibility: String {
        if let visibility, !visibility.isEmpty { return visibility.uppercased() }
        return type == "private" ? "PRIVATE" : "PUBLIC"
    }
}

struct AlbumDetailResponse: Decodable {
    let album: AlbumEntity
    let photos: [PhotoItem]
    let children: [AlbumChild]?
    let parents: [AlbumParent]?
    let sharedFrom: SharedFromInfo?
    let readOnly: Bool?
}

struct AlbumChild: Decodable, Identifiable {
    let id: Int64
    let name: String
    let cover: String?
    let photoCount: Int?
    let childCount: Int?
    let createdBy: Int64?
    let syncStatus: String?
    let lastSyncedAt: String?
    let sourceDeviceName: String?

    var coverPath: String? {
        guard let cover, !cover.isEmpty else { return nil }
        return cover
    }
}

struct AlbumParent: Decodable, Identifiable {
    let id: Int64
    let name: String
}

struct PhotoItem: Decodable, Identifiable, Hashable {
    let id: Int64
    var familyId: Int64? = nil
    let albumId: Int64?
    let url: String
    let title: String?
    let description: String?
    let takenAt: String?
    let location: String?
    let authorId: Int64?
    let visibility: String?
    let liveVideoUrl: String?
    let createdAt: String?
    let uploaderName: String?
    let sharedFrom: SharedFromInfo?
    let readOnly: Bool?
}

/// 普通选片/拍照一张一请求。带 shareId 的收件重试允许返回 []，不使用这里的校验。
struct AlbumUploadReceipt: Decodable {
    let id: Int64
    let albumId: Int64

    static func verifyOne(_ saved: [Self], albumId: Int64) throws {
        guard saved.count == 1, saved[0].id > 0, saved[0].albumId == albumId else {
            throw APIError.business(code: -1, message: "未确认照片已保存到目标相册")
        }
    }

    @MainActor
    static func upload(_ file: MultipartFile, albumId: Int64, api: APIClient) async throws {
        let saved: [Self] = try await api.upload("/album/\(albumId)/photos", files: [file])
        try verifyOne(saved, albumId: albumId)
    }
}

struct AlbumRequest: Encodable {
    var name: String
    var type: String?
    var visibility: String?
}

struct PhotoUpdateRequest: Encodable {
    var title: String?
    var description: String?
}

struct RecycleEntry: Decodable, Identifiable {
    let id: Int64
    let deletedAt: String?
    let title: String
    let url: String?
}

struct RecycleEmptyResult: Decodable {
    let count: Int
}

// MARK: - 可见范围

enum AlbumVisibility {
    static let options = ["PUBLIC", "CIRCLE", "FAMILY", "PRIVATE"]

    static func label(_ code: String?) -> String {
        switch (code ?? "FAMILY").uppercased() {
        case "PUBLIC": return "公开"
        case "CIRCLE": return "亲友圈"
        case "PRIVATE": return "私密"
        case "FAMILY": return "家庭"
        default: return "家庭"
        }
    }

    static func needsAudience(_ code: String?) -> Bool {
        (code ?? "").uppercased() == "CIRCLE"
    }
}

// MARK: - 身份 / 权限小工具(只读当前会话,不修改全局状态)

enum AlbumAccess {
    static func canSharePhotos(visibility: String?) -> Bool {
        (visibility ?? "").uppercased() == "CIRCLE"
    }
}

// MARK: - 分享范围(亲友圈)

struct AlbumShareFamily: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let familyName: String?
    let familyCoverImage: String?
    let alias: String?
    let circleId: Int64?
    let circleName: String?

    var id: Int64 { familyId }

    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "亲友家庭"
    }

    /// 家庭名可能与圈名重复,仅在圈内称呼存在时以小字补充。
    var circleLabel: String {
        var parts: [String] = []
        if alias != nil, let familyName, !familyName.isEmpty { parts.append(familyName) }
        if let circleName, !circleName.isEmpty { parts.append(circleName) }
        return parts.joined(separator: " · ")
    }
}

struct AlbumShareDefaultsResponse: Decodable {
    let families: [AlbumShareFamily]?
    let targetFamilyIds: [Int64]?
}

struct AlbumAudienceViewResponse: Decodable {
    let selectedCircleIds: [Int64]?
    let selectedFamilyIds: [Int64]?
    let canShare: Bool?
}

struct AlbumAudienceSaveResult: Decodable {
    let targetCount: Int?
}

struct AlbumAudienceRequest: Encodable {
    let targetFamilyIds: [Int64]
}

// MARK: - AI 标题描述

struct AlbumAiStatusResponse: Decodable {
    let available: Bool?
    let enabled: Bool?
}

struct AlbumAiPreviewResponse: Decodable {
    let title: String?
    let description: String?
}

struct AlbumAiBatchResponse: Decodable {
    let updated: Int?
    let failed: Int?
}

struct AlbumAiBatchRequest: Encodable {
    let photoIds: [Int64]
}

// MARK: - 照片移动

struct AlbumMoveRequest: Encodable {
    let photoIds: [Int64]
    let albumId: Int64
}

// MARK: - 从设备同步

struct AlbumStorageDevice: Decodable, Identifiable {
    let id: Int64
    let name: String
    let deviceType: String?
    let rootPath: String?
    let status: String?

    var typeLabel: String {
        let raw = deviceType ?? ""
        return raw.isEmpty ? "设备" : raw
    }

    var icon: String {
        switch (deviceType ?? "").uppercased() {
        case "BAIDU", "NEXTCLOUD": return "☁️"
        case "WEBDAV": return "🔗"
        case "NAS": return "🗄️"
        case "MOUNT": return "📁"
        case "REMOTE": return "🌐"
        default: return "💾"
        }
    }
}

struct AlbumStorageBrowseItem: Decodable {
    let name: String
    let isDir: Bool?
    let size: Int64?
    let modified: String?
}

struct AlbumStorageMapRequest: Encodable {
    let deviceId: Int64
    let paths: [String]
}

struct AlbumStorageMapResponse: Decodable {
    let taskId: Int64?
}

struct AlbumStorageProgress: Decodable {
    let totalDirs: Int?
    let doneDirs: Int?
    let status: String?
    let lastAlbum: String?
    let message: String?
}

// MARK: - 日期 / 分享 ID / 相册记忆

@MainActor
enum AlbumDate {
    private static let formatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.timeZone = .current
        return formatter
    }()

    static func parse(_ raw: String?) -> Date? {
        guard let raw else { return nil }
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = iso.date(from: text) { return date }
        iso.formatOptions = [.withInternetDateTime]
        if let date = iso.date(from: text) { return date }
        let patterns = [
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        ]
        for pattern in patterns {
            formatter.dateFormat = pattern
            if let date = formatter.date(from: text) { return date }
        }
        return nil
    }

    /// Web `formatDate`:本地化日期(中文环境如 2026/12/25)。
    static func shortDate(_ raw: String?) -> String {
        guard let date = parse(raw) else { return raw ?? "" }
        formatter.dateFormat = "yyyy/M/d"
        return formatter.string(from: date)
    }

    /// Web `formatDateTime`:本地化日期时间。
    static func dateTime(_ raw: String?) -> String {
        guard let date = parse(raw) else { return raw ?? "" }
        formatter.dateFormat = "yyyy/M/d HH:mm"
        return formatter.string(from: date)
    }

    static func isoDay(_ raw: String?) -> String {
        guard let date = parse(raw) else { return raw ?? "" }
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    /// Web `formatRelativeTime`。
    static func relative(_ raw: String?, now: Date = Date()) -> String {
        guard let date = parse(raw) else { return raw ?? "" }
        let diff = now.timeIntervalSince(date)
        if diff < 60 { return "刚才" }
        if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
        if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
        return "\(Int(diff / 86400)) 天前"
    }
}

enum AlbumShareLink {
    struct Destination {
        let path: String
        let publicLink: String?
        let cover: String
    }

    /// 改可见范围或移动照片后，只有相册和照片均公开时才能发公开链接。
    /// /album/shared 的精简响应只含公开照片，省略照片 visibility。
    static func destination(album: AlbumEntity?, photo: PhotoItem, sharedLink: Bool) -> Destination? {
        guard let album, album.id > 0, photo.id > 0,
              photo.albumId == nil || photo.albumId == album.id,
              ["PUBLIC", "FAMILY", "CIRCLE"].contains(album.normalizedVisibility),
              photo.visibility?.uppercased() != "PRIVATE" else { return nil }

        let query = "?p=" + shareId(photo.id)
        if album.normalizedVisibility == "PUBLIC",
           photo.visibility?.uppercased() == "PUBLIC" || (sharedLink && photo.visibility == nil),
           let token = album.shareToken, !base(token: token).isEmpty {
            // 避免将临时签名地址保存到消息里。
            let safeCover = photo.url.hasPrefix("/files/") && !photo.url.contains("?") && !photo.url.contains("#")
            return Destination(path: "/album/shared/" + token + query,
                               publicLink: base(token: token) + query, cover: safeCover ? photo.url : "")
        }
        return Destination(path: "/album/\(album.id)" + query, publicLink: nil, cover: "")
    }

    /// 与 Web `shareId` 相同的 Knuth 乘散列 + base36(仅混淆照片 id)。
    static func shareId(_ id: Int64) -> String {
        let value = UInt64(truncatingIfNeeded: id) &* 2_654_435_761
        let low = UInt32(truncatingIfNeeded: value)
        return String(low, radix: 36)
    }

    /// 相册分享链接基准:`{location.origin}/album/shared/{shareToken}`。
    static func base(token: String?) -> String {
        guard let token, !token.isEmpty,
              token.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }) else { return "" }
        var origin = AppConfig.serverOrigin.absoluteString
        while origin.hasSuffix("/") { origin.removeLast() }
        return origin + "/album/shared/\(token)"
    }
}

enum AlbumMemory {
    static func key(user: AuthUser?) -> String {
        "ihomy:album:last:\(user?.id.map(String.init) ?? "guest"):\(user?.familyId.map(String.init) ?? "")"
    }

    static func readActive(user: AuthUser?) -> Int64? {
        let raw = UserDefaults.standard.string(forKey: key(user: user))
        return raw.flatMap(Int64.init)
    }

    static func writeActive(_ id: Int64?, user: AuthUser?) {
        let key = key(user: user)
        if let id {
            UserDefaults.standard.set(String(id), forKey: key)
        } else {
            UserDefaults.standard.removeObject(forKey: key)
        }
    }

    /// Web `preferredAlbum`:记忆的相册须能回溯到当前可见根相册;否则优先有照片的根相册。
    static func preferredAlbum(albums: [AlbumSummary], roots: [AlbumSummary], saved: Int64?) -> Int64? {
        if let saved, let hit = albums.first(where: { $0.id == saved }) {
            var root = hit
            var seen = Set<Int64>()
            while let parentId = root.parentId, !seen.contains(root.id) {
                seen.insert(root.id)
                guard let parent = albums.first(where: { $0.id == parentId }) else { break }
                root = parent
            }
            if roots.contains(where: { $0.id == root.id }) { return hit.id }
        }
        if let withPhotos = roots.first(where: { $0.displayPhotoCount > 0 }) { return withPhotos.id }
        return roots.first?.id
    }

    static func viewMode(_ key: String, default defaultValue: AlbumViewMode = .grid) -> AlbumViewMode {
        let raw = UserDefaults.standard.string(forKey: "ihomy:view:\(key)")
        return AlbumViewMode(rawValue: raw ?? "") ?? defaultValue
    }

    static func setViewMode(_ key: String, _ mode: AlbumViewMode) {
        UserDefaults.standard.set(mode.rawValue, forKey: "ihomy:view:\(key)")
    }

    static func childView() -> AlbumViewMode {
        let raw = UserDefaults.standard.string(forKey: "ihomy:album:childView")
        return AlbumViewMode(rawValue: raw ?? "") ?? .grid
    }

    static func setChildView(_ mode: AlbumViewMode) {
        UserDefaults.standard.set(mode.rawValue, forKey: "ihomy:album:childView")
    }
}

enum AlbumViewMode: String {
    case grid
    case list
}
