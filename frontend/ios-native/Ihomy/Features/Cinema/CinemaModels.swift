import Foundation

// 两类详情共用 /cinema/:itemId。媒体库 GUID 可能只含数字，必须先于整数判断。
enum CinemaItemSource: Equatable {
    case media(String)
    case video(Int64)

    init?(_ value: String) {
        let pattern = #"^(?:[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12})$"#
        if value.range(of: pattern, options: .regularExpression) == (value.startIndex..<value.endIndex) {
            self = .media(value)
        } else if let id = Int64(value), id > 0, String(id) == value {
            self = .video(id)
        } else {
            return nil
        }
    }
}

// MARK: - 放映厅：媒体引擎数据模型

struct CinemaActor: Decodable, Hashable {
    let name: String?
    let role: String?

    var displayText: String {
        let n = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !n.isEmpty else { return "" }
        if let role, !role.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return "\(n)(\(role))"
        }
        return n
    }
}

struct CinemaSeason: Decodable, Identifiable, Hashable {
    let id: String
    let name: String?
    let seasonNumber: Int?
    let unplayedCount: Int?

    private enum CodingKeys: String, CodingKey {
        case id, name, seasonNumber, unplayedCount
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let rawID = CinemaDecode.flexString(c, .id)
        let number = CinemaDecode.flexInt(c, .seasonNumber)
        seasonNumber = number
        id = rawID ?? "season-\(number ?? 0)"
        name = try? c.decodeIfPresent(String.self, forKey: .name)
        unplayedCount = CinemaDecode.flexInt(c, .unplayedCount)
    }
}

/// 媒体引擎条目（电影、剧集、分集通用）。字段对应 Web `MediaPlayer` / `Cinema.vue` 使用的结构。
struct CinemaMediaWork: Decodable, Identifiable, Hashable {
    let rawID: String
    let name: String?
    let originalTitle: String?
    let type: String?
    let year: Int?
    let premiereDate: String?
    let rating: Double?
    let genres: [String]?
    let studios: [String]?
    let countries: [String]?
    let overview: String?
    let runtimeMinutes: Double?
    let seasonCount: Int?
    let seriesId: String?
    let seriesName: String?
    let episodeNumber: Int?
    let seasonNumber: Int?
    let imageUrl: String?
    let played: Bool?
    let unplayedCount: Int?
    let positionTicks: Int64?
    let playedPercentage: Double?
    let officialRating: String?
    let directors: [String]?
    let actors: [CinemaActor]?
    let seasons: [CinemaSeason]?
    let episodes: [CinemaMediaWork]?

    // 用作品卡已有的展示字段承载家庭视频，实际播放仍通过 CinemaVideoPlayerSheet 现取地址。
    init(video: CinemaVideo) {
        func pieces(_ value: String?) -> [String] {
            (value ?? "").split(whereSeparator: { $0 == "," || $0 == "，" })
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
        }
        rawID = String(video.id)
        name = video.displayTitle
        originalTitle = video.originalTitle
        type = "Video"
        year = video.year
        premiereDate = nil
        rating = video.rating
        genres = pieces(video.genres)
        studios = nil
        countries = pieces(video.region)
        overview = video.intro
        runtimeMinutes = video.duration.map { Double($0) }
        seasonCount = nil
        seriesId = nil
        seriesName = nil
        episodeNumber = nil
        seasonNumber = nil
        imageUrl = video.poster
        played = nil
        unplayedCount = nil
        positionTicks = nil
        playedPercentage = nil
        officialRating = nil
        directors = pieces(video.director)
        actors = pieces(video.actors).map { CinemaActor(name: $0, role: nil) }
        seasons = nil
        episodes = nil
    }

    var id: String { rawID }
    var displayName: String {
        let value = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名作品" : value
    }
    var isSeries: Bool { type == "Series" }
    var episodeCode: String {
        String(format: "S%02dE%02d", seasonNumber ?? 1, episodeNumber ?? 1)
    }
    var episodeOnlyCode: String {
        String(format: "E%02d", episodeNumber ?? 0)
    }
    /// 媒体服务器给了百分比就用它，否则按位置/片长估算；看过的片子不再显示进度条。
    var progressPercent: Double {
        guard played != true else { return 0 }
        if let playedPercentage, playedPercentage > 0 {
            return min(99, playedPercentage)
        }
        guard let ticks = positionTicks, ticks > 0, let runtime = runtimeMinutes, runtime > 0 else { return 0 }
        let minutes = Double(ticks) / 10_000_000.0 / 60.0
        return min(99, minutes / runtime * 100.0)
    }
    var runtimeText: String? {
        guard let runtimeMinutes, runtimeMinutes > 0 else { return nil }
        let total = Int(runtimeMinutes.rounded())
        return "\(total)分钟"
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, originalTitle, type, year, premiereDate, rating, genres, studios, countries
        case overview, runtimeMinutes, seasonCount, seriesId, seriesName, episodeNumber, seasonNumber
        case imageUrl, played, unplayedCount, positionTicks, playedPercentage, officialRating
        case directors, actors, seasons, episodes
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        rawID = CinemaDecode.flexString(c, .id) ?? ""
        name = try? c.decodeIfPresent(String.self, forKey: .name)
        originalTitle = try? c.decodeIfPresent(String.self, forKey: .originalTitle)
        type = try? c.decodeIfPresent(String.self, forKey: .type)
        year = CinemaDecode.flexInt(c, .year)
        premiereDate = try? c.decodeIfPresent(String.self, forKey: .premiereDate)
        rating = CinemaDecode.flexDouble(c, .rating)
        genres = CinemaDecode.stringList(c, .genres)
        studios = CinemaDecode.stringList(c, .studios)
        countries = CinemaDecode.stringList(c, .countries)
        overview = try? c.decodeIfPresent(String.self, forKey: .overview)
        runtimeMinutes = CinemaDecode.flexDouble(c, .runtimeMinutes)
        seasonCount = CinemaDecode.flexInt(c, .seasonCount)
        seriesId = CinemaDecode.flexString(c, .seriesId)
        seriesName = try? c.decodeIfPresent(String.self, forKey: .seriesName)
        episodeNumber = CinemaDecode.flexInt(c, .episodeNumber)
        seasonNumber = CinemaDecode.flexInt(c, .seasonNumber)
        imageUrl = try? c.decodeIfPresent(String.self, forKey: .imageUrl)
        played = CinemaDecode.flexBool(c, .played)
        unplayedCount = CinemaDecode.flexInt(c, .unplayedCount)
        positionTicks = CinemaDecode.flexInt64(c, .positionTicks)
        playedPercentage = CinemaDecode.flexDouble(c, .playedPercentage)
        officialRating = try? c.decodeIfPresent(String.self, forKey: .officialRating)
        directors = CinemaDecode.stringList(c, .directors)
        actors = try? c.decodeIfPresent([CinemaActor].self, forKey: .actors)
        seasons = try? c.decodeIfPresent([CinemaSeason].self, forKey: .seasons)
        episodes = try? c.decodeIfPresent([CinemaMediaWork].self, forKey: .episodes)
    }
}

/// 播放器入参：电影 / 剧集 / 分集压缩后的播放目标。
/// 对应 Web `MediaPlayer` 的 item（分集带 seriesName 时标题显示「剧名 SxxExx」）。
struct CinemaPlaybackItem: Identifiable, Hashable {
    let id: String
    let name: String?
    let seriesId: String?
    let seriesName: String?
    let seasonNumber: Int?
    let episodeNumber: Int?
    let positionTicks: Int64?

    init(work: CinemaMediaWork, seriesNameOverride: String? = nil) {
        id = work.id
        name = work.name
        seriesId = work.seriesId
        let override = seriesNameOverride?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !override.isEmpty {
            seriesName = override
        } else {
            seriesName = work.seriesName
        }
        seasonNumber = work.seasonNumber
        episodeNumber = work.episodeNumber
        positionTicks = work.positionTicks
    }

    var displayName: String {
        let value = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名作品" : value
    }

    var workId: String { seriesId ?? id }
}

struct CinemaMediaStatus: Decodable {
    let configured: Bool?
    let connected: Bool?
    let enabled: Bool?
}

struct CinemaMediaPlayResponse: Decodable {
    let url: String?
    let mode: String?
    let hlsUrl: String?
    let subtitles: [CinemaSubtitleTrack]?
    let burnInSubtitle: Int?
}

struct CinemaSubtitleTrack: Decodable, Identifiable, Hashable {
    let index: Int
    let language: String?
    let title: String?
    let codec: String?
    let text: Bool?
    let burnIn: Bool?
    let isDefault: Bool?
    let isForced: Bool?
    let url: String?

    var id: Int { index }
    var label: String {
        let raw = title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !raw.isEmpty { return raw }
        let lang = language?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return lang.isEmpty ? "字幕 \(index)" : CinemaLanguage.label(lang)
    }

    private enum CodingKeys: String, CodingKey {
        case index, language, title, codec, text, burnIn, isDefault, isForced, url
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        index = CinemaDecode.flexInt(c, .index) ?? 0
        language = try? c.decodeIfPresent(String.self, forKey: .language)
        title = try? c.decodeIfPresent(String.self, forKey: .title)
        codec = try? c.decodeIfPresent(String.self, forKey: .codec)
        text = CinemaDecode.flexBool(c, .text)
        burnIn = CinemaDecode.flexBool(c, .burnIn)
        isDefault = CinemaDecode.flexBool(c, .isDefault)
        isForced = CinemaDecode.flexBool(c, .isForced)
        url = try? c.decodeIfPresent(String.self, forKey: .url)
    }
}

enum CinemaLanguage {
    private static let map: [String: String] = [
        "chi": "中文", "zho": "中文", "zh": "中文", "cmn": "中文", "yue": "粤语",
        "eng": "英语", "en": "英语", "jpn": "日语", "ja": "日语", "kor": "韩语", "ko": "韩语",
        "fra": "法语", "fre": "法语", "fr": "法语", "deu": "德语", "ger": "德语", "de": "德语",
        "spa": "西班牙语", "es": "西班牙语", "ita": "意大利语", "it": "意大利语",
        "rus": "俄语", "ru": "俄语", "por": "葡萄牙语", "pt": "葡萄牙语",
        "tha": "泰语", "th": "泰语", "ara": "阿拉伯语", "ar": "阿拉伯语",
        "hin": "印地语", "hi": "印地语", "und": "未知"
    ]

    static func label(_ code: String) -> String {
        let key = code.lowercased()
        if let hit = map[key] { return hit }
        // "zh-CN" / "en-US" 等带地区码的取主语言
        let primary = key.split(separator: "-").first.map(String.init) ?? key
        return map[primary] ?? code
    }
}

// MARK: - 放映厅：本地视频库 / 想看列表

struct CinemaVideo: Decodable, Identifiable, Hashable {
    let id: Int64
    let title: String?
    let originalTitle: String?
    let poster: String?
    let videoUrl: String?
    let mediaType: String?
    let genres: String?
    let region: String?
    let year: Int?
    let language: String?
    let duration: Int?
    let episodes: Int?
    let director: String?
    let actors: String?
    let rating: Double?
    let intro: String?
    let sourceDeviceId: Int64?
    let sourceDeviceName: String?
    let syncStatus: String?
    let uploaderName: String?
    let visibility: String?
    let readOnly: Bool?
    let createdAt: String?
    let sharedFrom: CinemaSharedFrom?

    var displayTitle: String {
        let value = title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名视频" : value
    }
    var genreList: [String] {
        (genres ?? "").split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }
    var mediaTypeLabel: String {
        switch mediaType {
        case "series": return "剧集"
        case "other": return "其他"
        default: return "电影"
        }
    }
    var isReadOnly: Bool { readOnly == true }
}

struct CinemaSharedFrom: Decodable, Hashable {
    let familyName: String?
    let alias: String?

    var displayName: String {
        let aliasValue = alias?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !aliasValue.isEmpty { return aliasValue }
        let fam = familyName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return fam.isEmpty ? "亲友圈家庭" : fam
    }
    var displayText: String { "来自 \(displayName)" }
}

struct CinemaWishItem: Decodable, Identifiable, Hashable {
    let id: Int64
    let title: String?
    let genres: String?
    let reason: String?
    let status: String?
    let requesterName: String?
    let createdAt: String?

    var displayTitle: String {
        let value = title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名" : value
    }
    var genreList: [String] {
        (genres ?? "").split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }
    var isImported: Bool { status == "IMPORTED" }
    var createdText: String {
        IhomyFormat.dateTime(createdAt)
    }
}

struct CinemaVideoPlayURLResponse: Decodable {
    let url: String?
}

struct CinemaUploadResponse: Decodable {
    let url: String?
}

struct CinemaWishCreateRequest: Encodable {
    let title: String
    let genres: String?
    let reason: String?
}

struct CinemaVideoSaveRequest: Encodable {
    let title: String
    let originalTitle: String?
    let mediaType: String
    let genres: String?
    let region: String?
    let year: Int?
    let language: String?
    let duration: Int?
    let episodes: Int?
    let director: String?
    let actors: String?
    let rating: Double?
    let intro: String?
    let poster: String?
    let videoUrl: String?
    let visibility: String
}

struct CinemaVideoCreatedResponse: Decodable {
    let id: Int64?
}

struct CinemaProgressRequest: Encodable {
    let positionTicks: Int64
    let played: Bool?

    init(positionTicks: Int64, played: Bool? = nil) {
        self.positionTicks = positionTicks
        self.played = played
    }
}

struct CinemaPlayedRequest: Encodable {
    let played: Bool
}

struct CinemaMediaConfigResponse: Decodable {}

struct CinemaWishSaveRequest: Encodable {
    let title: String
    let reason: String?
    let category: String?
    let sourceType: String?
    let sourceId: String?
    let sourceTitle: String?
}

// MARK: - 放映厅：设备同步（storage）

struct CinemaStorageDevice: Decodable, Identifiable, Hashable {
    let id: Int64
    let name: String?
    let deviceType: String?

    var displayName: String {
        let value = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名设备" : value
    }
    var typeLabel: String { deviceType ?? "" }
    var icon: String {
        switch (deviceType ?? "").uppercased() {
        case "BAIDU": return "☁️"
        case "NEXTCLOUD": return "☁️"
        case "WEBDAV": return "🔗"
        case "NAS": return "🗄️"
        case "MOUNT": return "📁"
        case "REMOTE": return "🌐"
        default: return "💾"
        }
    }
}

struct CinemaStorageEntry: Decodable, Hashable {
    let name: String?
    let path: String?
    let isDir: Bool?
}

struct CinemaStorageNode: Identifiable, Hashable {
    let name: String
    let path: String
    var id: String { path }
}

struct CinemaSyncVisibleRow: Identifiable, Hashable {
    let node: CinemaStorageNode
    let level: Int
    var id: String { node.path }
}

struct CinemaStorageMapRequest: Encodable {
    let deviceId: Int64
    let paths: [String]
}

struct CinemaStorageMapResponse: Decodable {
    let taskId: String?

    private enum CodingKeys: String, CodingKey {
        case taskId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        taskId = CinemaDecode.flexString(c, .taskId)
    }
}

struct CinemaStorageProgress: Decodable {
    let status: String?
    let doneDirs: Int?
    let totalDirs: Int?
    let lastAlbum: String?
    let message: String?
}

// MARK: - 放映厅：可见范围 / 观众

enum CinemaVisibility {
    static let all: [(value: String, label: String)] = [
        ("PUBLIC", "公开"),
        ("CIRCLE", "亲友圈"),
        ("FAMILY", "家庭"),
        ("PRIVATE", "私密")
    ]

    static func label(_ value: String?) -> String {
        let key = value ?? "FAMILY"
        return all.first(where: { $0.value == key })?.label ?? "家庭"
    }

    static func needsAudience(_ value: String) -> Bool {
        value == "CIRCLE"
    }
}

struct CinemaShareFamily: Decodable, Identifiable, Hashable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let circleName: String?

    var id: Int64 { familyId ?? 0 }
    var displayName: String {
        let aliasValue = alias?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !aliasValue.isEmpty { return aliasValue }
        return familyName ?? "家庭"
    }
    var circleLabel: String {
        let name = (alias?.isEmpty == false) ? familyName : nil
        return [name, circleName].compactMap { (value: String?) -> String? in
            guard let value, !value.isEmpty else { return nil }
            return value
        }.joined(separator: " · ")
    }
}

struct CinemaShareDefaults: Decodable {
    let families: [CinemaShareFamily]?
    let targetFamilyIds: [Int64]?
}

struct CinemaAudienceState: Decodable {
    let selectedFamilyIds: [Int64]?
    let canShare: Bool?
}

struct CinemaAudienceSaveRequest: Encodable {
    let targetFamilyIds: [Int64]
}

struct CinemaAudienceSaveResponse: Decodable {
    let targetCount: Int?
}

// MARK: - 解码辅助

enum CinemaDecode {
    static func flexString<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> String? {
        if let value = try? c.decodeIfPresent(String.self, forKey: key) { return value }
        if let value = try? c.decodeIfPresent(Int64.self, forKey: key) { return String(value) }
        if let value = try? c.decodeIfPresent(Double.self, forKey: key) { return String(value) }
        return nil
    }

    static func flexInt<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Int? {
        if let value = try? c.decodeIfPresent(Int.self, forKey: key) { return value }
        if let value = try? c.decodeIfPresent(Double.self, forKey: key) { return Int(value) }
        if let value = try? c.decodeIfPresent(String.self, forKey: key) { return Int(value) }
        return nil
    }

    static func flexInt64<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Int64? {
        if let value = try? c.decodeIfPresent(Int64.self, forKey: key) { return value }
        if let value = try? c.decodeIfPresent(Double.self, forKey: key) { return Int64(value) }
        if let value = try? c.decodeIfPresent(String.self, forKey: key) { return Int64(value) }
        return nil
    }

    static func flexDouble<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Double? {
        if let value = try? c.decodeIfPresent(Double.self, forKey: key) { return value }
        if let value = try? c.decodeIfPresent(Int.self, forKey: key) { return Double(value) }
        if let value = try? c.decodeIfPresent(String.self, forKey: key) { return Double(value) }
        return nil
    }

    static func flexBool<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Bool? {
        if let value = try? c.decodeIfPresent(Bool.self, forKey: key) { return value }
        if let value = try? c.decodeIfPresent(Int.self, forKey: key) { return value != 0 }
        if let value = try? c.decodeIfPresent(String.self, forKey: key) {
            if ["true", "1"].contains(value.lowercased()) { return true }
            if ["false", "0"].contains(value.lowercased()) { return false }
        }
        return nil
    }

    static func stringList<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> [String]? {
        if let value = try? c.decodeIfPresent([String].self, forKey: key) { return value }
        return nil
    }
}
