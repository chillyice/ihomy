import Foundation

struct SharedFromInfo: Decodable, Hashable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let familyCoverImage: String?
    let contentId: Int64?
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
    let createdBy: Int64?
    let createdAt: String?
    let sharedFrom: SharedFromInfo?
    let readOnly: Bool?

    var coverPath: String? {
        if let cover, !cover.isEmpty { return cover }
        if let coverPhotoUrl, !coverPhotoUrl.isEmpty { return coverPhotoUrl }
        return nil
    }
}

struct AlbumEntity: Decodable {
    let id: Int64
    let name: String?
    let type: String?
    let visibility: String?
    let coverPhotoUrl: String?
    let coverUrl: String?
    let shareToken: String?
    let familyId: Int64?
    let parentId: Int64?
    let createdBy: Int64?
    let createdAt: String?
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
}

struct AlbumParent: Decodable, Identifiable {
    let id: Int64
    let name: String
}

struct PhotoItem: Decodable, Identifiable, Hashable {
    let id: Int64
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

enum AlbumVisibility {
    static let options = ["FAMILY", "PRIVATE", "CIRCLE", "PUBLIC"]

    static func label(_ code: String?) -> String {
        switch code {
        case "PUBLIC": return "公开"
        case "CIRCLE": return "圈子"
        case "PRIVATE": return "仅自己"
        case "FAMILY": return "家庭"
        default: return "家庭"
        }
    }
}
