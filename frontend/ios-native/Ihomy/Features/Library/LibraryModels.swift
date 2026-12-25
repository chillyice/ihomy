import Foundation

// MARK: - 家庭书架数据模型

struct LibrarySharedFrom: Decodable, Equatable {
    let familyName: String?
    let alias: String?

    private enum CodingKeys: String, CodingKey { case familyName, alias }

    init(from decoder: Decoder) throws {
        if let single = try? decoder.singleValueContainer(), let text = try? single.decode(String.self) {
            familyName = text
            alias = nil
            return
        }
        let c = try decoder.container(keyedBy: CodingKeys.self)
        familyName = try? c.decodeIfPresent(String.self, forKey: .familyName)
        alias = try? c.decodeIfPresent(String.self, forKey: .alias)
    }

    var displayName: String {
        let aliasValue = alias?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !aliasValue.isEmpty { return aliasValue }
        return familyName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    var label: String {
        let name = displayName
        return name.isEmpty ? "共享图书" : "来自 \(name)"
    }
}

struct LibraryBook: Decodable, Identifiable, Equatable {
    let id: Int64
    let title: String
    let author: String?
    let description: String?
    let coverUrl: String?
    let fileUrl: String?
    let fileFormat: String?
    let fileSize: Int64?
    let category: String?
    let categoryIds: [Int64]
    let tags: String?
    let status: String?
    let visibility: String?
    let uploaderId: Int64?
    let familyId: Int64?
    let viewCount: Int?
    let likeCount: Int?
    let createdAt: String?
    let updatedAt: String?
    let readOnly: Bool
    let sharedFrom: LibrarySharedFrom?

    private enum CodingKeys: String, CodingKey {
        case id, title, author, description, coverUrl, fileUrl, fileFormat, fileSize
        case category, categoryIds, tags, status, visibility, uploaderId, familyId
        case viewCount, likeCount, createdAt, updatedAt, readOnly, sharedFrom
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decodeIfPresent(Int64.self, forKey: .id)) ?? 0
        title = ((try? c.decodeIfPresent(String.self, forKey: .title)) ?? nil) ?? "未命名图书"
        author = try? c.decodeIfPresent(String.self, forKey: .author)
        description = try? c.decodeIfPresent(String.self, forKey: .description)
        coverUrl = try? c.decodeIfPresent(String.self, forKey: .coverUrl)
        fileUrl = try? c.decodeIfPresent(String.self, forKey: .fileUrl)
        fileFormat = try? c.decodeIfPresent(String.self, forKey: .fileFormat)
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .fileSize) {
            fileSize = value
        } else if let value = try? c.decodeIfPresent(Double.self, forKey: .fileSize) {
            fileSize = Int64(value)
        } else {
            fileSize = nil
        }
        category = try? c.decodeIfPresent(String.self, forKey: .category)
        if let list = try? c.decodeIfPresent([Int64].self, forKey: .categoryIds) {
            categoryIds = list ?? []
        } else if let list = try? c.decodeIfPresent([Int].self, forKey: .categoryIds) {
            categoryIds = (list ?? []).map { Int64($0) }
        } else {
            categoryIds = []
        }
        tags = try? c.decodeIfPresent(String.self, forKey: .tags)
        status = try? c.decodeIfPresent(String.self, forKey: .status)
        visibility = try? c.decodeIfPresent(String.self, forKey: .visibility)
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .uploaderId) {
            uploaderId = value
        } else if let value = try? c.decodeIfPresent(Int.self, forKey: .uploaderId) {
            uploaderId = Int64(value)
        } else {
            uploaderId = nil
        }
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .familyId) {
            familyId = value
        } else if let value = try? c.decodeIfPresent(Int.self, forKey: .familyId) {
            familyId = Int64(value)
        } else {
            familyId = nil
        }
        viewCount = try? c.decodeIfPresent(Int.self, forKey: .viewCount)
        likeCount = try? c.decodeIfPresent(Int.self, forKey: .likeCount)
        createdAt = try? c.decodeIfPresent(String.self, forKey: .createdAt)
        updatedAt = try? c.decodeIfPresent(String.self, forKey: .updatedAt)
        if let boolValue = try? c.decodeIfPresent(Bool.self, forKey: .readOnly) {
            readOnly = boolValue ?? false
        } else if let intValue = try? c.decodeIfPresent(Int.self, forKey: .readOnly) {
            readOnly = (intValue ?? 0) != 0
        } else {
            readOnly = false
        }
        sharedFrom = try? c.decodeIfPresent(LibrarySharedFrom.self, forKey: .sharedFrom)
    }

    var idString: String { String(id) }
    var formatUpper: String { (fileFormat ?? "").uppercased() }
    var canReadOnline: Bool {
        guard let fileUrl, !fileUrl.isEmpty else { return false }
        return ["PDF", "EPUB", "TXT"].contains(formatUpper)
    }
    var canDownload: Bool {
        guard let fileUrl, !fileUrl.isEmpty else { return false }
        return true
    }
    var tagList: [String] {
        (tags ?? "").split(separator: ",").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    }
    var sizeText: String {
        guard let fileSize, fileSize > 0 else { return "" }
        if fileSize < 1024 { return "\(fileSize) B" }
        if fileSize < 1024 * 1024 { return String(format: "%.1f KB", Double(fileSize) / 1024.0) }
        return String(format: "%.1f MB", Double(fileSize) / 1024.0 / 1024.0)
    }
    var dateText: String {
        guard let createdAt, !createdAt.isEmpty else { return "" }
        return String(createdAt.prefix(10))
    }

    func canEdit(env: AppEnvironment) -> Bool {
        guard env.session.isLoggedIn, !readOnly else { return false }
        if env.session.isOwner { return true }
        return uploaderId != nil && uploaderId == env.session.user?.id
    }
}

struct LibraryCategory: Decodable, Identifiable, Equatable {
    let id: Int64
    let name: String
    let parentId: Int64?
    let sortOrder: Int?

    private enum CodingKeys: String, CodingKey { case id, name, parentId, sortOrder }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decodeIfPresent(Int64.self, forKey: .id)) ?? 0
        name = ((try? c.decodeIfPresent(String.self, forKey: .name)) ?? nil) ?? ""
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .parentId) {
            parentId = value
        } else if let value = try? c.decodeIfPresent(Int.self, forKey: .parentId) {
            parentId = Int64(value)
        } else {
            parentId = nil
        }
        sortOrder = try? c.decodeIfPresent(Int.self, forKey: .sortOrder)
    }

    init(id: Int64, name: String, parentId: Int64?) {
        self.id = id
        self.name = name
        self.parentId = parentId
        self.sortOrder = nil
    }
}

struct LibraryPage: Decodable {
    let records: [LibraryBook]?
    let total: Int64?

    private enum CodingKeys: String, CodingKey { case records, total }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        records = try? c.decodeIfPresent([LibraryBook].self, forKey: .records)
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .total) {
            total = value
        } else if let value = try? c.decodeIfPresent(Int.self, forKey: .total) {
            total = Int64(value)
        } else {
            total = nil
        }
    }
}

struct LibraryUploadResponse: Decodable {
    let url: String?
    let fileFormat: String?
    let fileSize: Int64?

    private enum CodingKeys: String, CodingKey { case url, fileFormat, fileSize }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        url = try? c.decodeIfPresent(String.self, forKey: .url)
        fileFormat = try? c.decodeIfPresent(String.self, forKey: .fileFormat)
        if let value = try? c.decodeIfPresent(Int64.self, forKey: .fileSize) {
            fileSize = value
        } else if let value = try? c.decodeIfPresent(Int.self, forKey: .fileSize) {
            fileSize = Int64(value)
        } else {
            fileSize = nil
        }
    }
}

struct LibraryBorrow: Decodable, Equatable {
    let id: Int64?
    let status: String?
    let progress: Int?
    let cfi: String?

    private enum CodingKeys: String, CodingKey { case id, status, progress, cfi }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try? c.decodeIfPresent(Int64.self, forKey: .id)
        status = try? c.decodeIfPresent(String.self, forKey: .status)
        progress = try? c.decodeIfPresent(Int.self, forKey: .progress)
        cfi = try? c.decodeIfPresent(String.self, forKey: .cfi)
    }

    init(status: String?, progress: Int?, cfi: String?) {
        self.id = nil
        self.status = status
        self.progress = progress
        self.cfi = cfi
    }
}

struct LibraryBookmark: Decodable, Identifiable, Equatable {
    let id: Int64
    let cfi: String?
    let label: String?
    let createdAt: String?

    private enum CodingKeys: String, CodingKey { case id, cfi, label, createdAt }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decodeIfPresent(Int64.self, forKey: .id)) ?? 0
        cfi = try? c.decodeIfPresent(String.self, forKey: .cfi)
        label = try? c.decodeIfPresent(String.self, forKey: .label)
        createdAt = try? c.decodeIfPresent(String.self, forKey: .createdAt)
    }
}

struct LibraryBookCreateResponse: Decodable {
    let id: Int64?
}

// MARK: - 请求体

struct LibraryBookSaveRequest: Encodable {
    let title: String
    let author: String?
    let description: String?
    let coverUrl: String?
    let fileUrl: String
    let fileFormat: String?
    let fileSize: Int64?
    let categoryIds: [Int64]
    let tags: String?
    let status: String
    let visibility: String
}

struct LibraryBatchRequest: Encodable {
    let ids: [Int64]
}

struct LibraryBatchMoveRequest: Encodable {
    let ids: [Int64]
    let categoryId: Int64?
}

struct LibraryBorrowRequest: Encodable {
    let status: String?
    let progress: Int?
    let cfi: String?

    init(status: String? = nil, progress: Int? = nil, cfi: String? = nil) {
        self.status = status
        self.progress = progress
        self.cfi = cfi
    }
}

struct LibraryBookmarkRequest: Encodable {
    let cfi: String
    let label: String
}

struct LibraryCategorySaveRequest: Encodable {
    let name: String
    let parentId: Int64?
}

// MARK: - 分类树与筛选辅助

struct LibraryCategoryNode: Identifiable, Equatable {
    let category: LibraryCategory
    let depth: Int
    var id: Int64 { category.id }
}

enum LibrarySortOption: String, CaseIterable, Identifiable {
    case recent
    case created
    case title

    var id: String { rawValue }
    var label: String {
        switch self {
        case .recent: return "最近阅读"
        case .created: return "添加时间"
        case .title: return "书名"
        }
    }
}

enum LibraryStatusFilter: String, CaseIterable, Identifiable {
    case unread = "UNREAD"
    case reading = "READING"
    case finished = "FINISHED"

    var id: String { rawValue }
    var label: String {
        switch self {
        case .unread: return "未读"
        case .reading: return "在读"
        case .finished: return "已读完"
        }
    }
}

enum LibraryViewMode: String {
    case grid
    case list
}

enum LibraryVisibility: String, CaseIterable, Identifiable {
    case `public` = "PUBLIC"
    case circle = "CIRCLE"
    case family = "FAMILY"
    case `private` = "PRIVATE"

    var id: String { rawValue }
    var label: String {
        switch self {
        case .public: return "公开"
        case .circle: return "亲友圈"
        case .family: return "家庭"
        case .private: return "私密"
        }
    }
    var hint: String {
        switch self {
        case .public: return "所有登录用户和游客都能看到"
        case .circle: return "分享给亲友圈的家庭"
        case .family: return "只有本家庭成员能看到"
        case .private: return "只有自己能看到"
        }
    }
    var needsAudience: Bool { self == .circle }
}

let libraryFormats = ["EPUB", "PDF", "TXT", "MOBI"]

func libraryCategoryNodes(_ categories: [LibraryCategory], excluding: Set<Int64> = []) -> [LibraryCategoryNode] {
    var children: [Int64: [LibraryCategory]] = [:]
    for category in categories {
        let parent = category.parentId ?? 0
        children[parent, default: []].append(category)
    }
    var result: [LibraryCategoryNode] = []
    func walk(_ parent: Int64, _ depth: Int) {
        for category in children[parent] ?? [] {
            if excluding.contains(category.id) { continue }
            result.append(LibraryCategoryNode(category: category, depth: depth))
            walk(category.id, depth + 1)
        }
    }
    walk(0, 0)
    return result
}

func libraryCategoryExclusion(categories: [LibraryCategory], editingId: Int64?) -> Set<Int64> {
    guard let editingId else { return [] }
    var excluded: Set<Int64> = [editingId]
    var changed = true
    while changed {
        changed = false
        for category in categories where category.parentId == editingId || (category.parentId != nil && excluded.contains(category.parentId!)) {
            if !excluded.contains(category.id) {
                excluded.insert(category.id)
                changed = true
            }
        }
    }
    return excluded
}

func libraryCategoryName(_ id: Int64, categories: [LibraryCategory]) -> String {
    categories.first(where: { $0.id == id })?.name ?? ""
}
