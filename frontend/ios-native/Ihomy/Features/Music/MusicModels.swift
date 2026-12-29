import Foundation

// MARK: - 音乐模块数据模型

struct MusicTrack: Decodable, Identifiable, Equatable {
    let id: Int64
    let title: String?
    let artist: String?
    let album: String?
    let coverUrl: String?
    let duration: Double?
    let bitrate: Int?
    let url: String?
    let sourceDeviceId: Int64?
    let sourceDeviceName: String?
    let syncStatus: String?

    var displayTitle: String {
        let value = title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未知曲目" : value
    }

    var durationText: String {
        guard let duration, duration > 0 else { return "" }
        let total = Int(duration.rounded())
        return String(format: "%d:%02d", total / 60, total % 60)
    }

    var isExternalLink: Bool {
        guard let url else { return false }
        return url.lowercased().hasPrefix("http://") || url.lowercased().hasPrefix("https://")
    }
}

struct MusicPlaylist: Decodable, Identifiable, Equatable {
    let id: Int64
    let name: String?
    let coverUrl: String?
    let trackCount: Int?
    let isBackground: Bool?

    var displayName: String {
        let value = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? "未命名歌单" : value
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, coverUrl, trackCount, isBackground
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(Int64.self, forKey: .id)
        name = try container.decodeIfPresent(String.self, forKey: .name)
        coverUrl = try container.decodeIfPresent(String.self, forKey: .coverUrl)
        trackCount = try? container.decodeIfPresent(Int.self, forKey: .trackCount)
        if let boolValue = try? container.decodeIfPresent(Bool.self, forKey: .isBackground) {
            isBackground = boolValue
        } else if let intValue = try? container.decodeIfPresent(Int.self, forKey: .isBackground) {
            isBackground = intValue != 0
        } else {
            isBackground = false
        }
    }
}

struct MusicAlbum: Identifiable, Equatable {
    let album: String
    let tracks: [MusicTrack]
    let coverUrl: String?

    var id: String { album }
    var count: Int { tracks.count }
}

struct MusicBackgroundResponse: Decodable {
    let tracks: [MusicTrack]?
}

struct MusicPlayUrlResponse: Decodable {
    let url: String?
}

struct MusicUploadResponse: Decodable {
    let url: String?
}

// MARK: - 请求体

struct MusicAddRequest: Encodable {
    let url: String
    let title: String?
    let artist: String?
    let album: String?
}

struct MusicPlaylistCreateRequest: Encodable {
    let name: String
}

struct MusicPlaylistTracksRequest: Encodable {
    let musicIds: [Int64]
}

struct MusicBatchRequest: Encodable {
    let ids: [Int64]
}

struct MusicMapRequest: Encodable {
    let deviceId: Int64
    let paths: [String]
}

struct MusicMapResponse: Decodable {
    let taskId: String?

    private enum CodingKeys: String, CodingKey {
        case taskId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let value = try? c.decodeIfPresent(String.self, forKey: .taskId) {
            taskId = value
        } else if let value = try? c.decodeIfPresent(Int64.self, forKey: .taskId) {
            taskId = String(value)
        } else {
            taskId = nil
        }
    }
}

// MARK: - 页面状态辅助

enum MusicTab: String, CaseIterable, Identifiable {
    case all
    case album
    case playlist

    var id: String { rawValue }

    var title: String {
        switch self {
        case .all: return "全部曲目"
        case .album: return "按专辑"
        case .playlist: return "歌单"
        }
    }
}

enum MusicViewMode: String {
    case grid
    case list
}

struct MusicSourceOption: Identifiable, Hashable {
    let value: String
    let label: String
    var id: String { value }
}

struct MusicLinkForm {
    var url = ""
    var title = ""
    var artist = ""
    var album = ""
}

struct MusicSelectedFile {
    let filename: String
    let mimeType: String
    let data: Data

    static func read(_ url: URL) async -> MusicSelectedFile? {
        let accessing = url.startAccessingSecurityScopedResource()
        defer { if accessing { url.stopAccessingSecurityScopedResource() } }
        guard !Task.isCancelled, let data = try? Data(contentsOf: url) else { return nil }
        let mime: String
        switch url.pathExtension.lowercased() {
        case "mp3": mime = "audio/mpeg"
        case "m4a", "aac": mime = "audio/mp4"
        case "flac": mime = "audio/flac"
        case "wav": mime = "audio/wav"
        case "aiff", "aif": mime = "audio/aiff"
        case "ogg", "oga": mime = "audio/ogg"
        case "opus": mime = "audio/opus"
        default: mime = "application/octet-stream"
        }
        return MusicSelectedFile(filename: url.lastPathComponent, mimeType: mime, data: data)
    }
}
