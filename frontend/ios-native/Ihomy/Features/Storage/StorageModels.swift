import Foundation

// MARK: - 存储设备

struct StorageDevice: Decodable, Identifiable, Equatable {
    var id: Int64
    var name: String
    var deviceType: String
    var rootPath: String?
    var status: String?

    enum CodingKeys: String, CodingKey { case id, name, deviceType, rootPath, status }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = StorageDecode.int64(c, .id) ?? 0
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? "未命名设备"
        deviceType = (try? c.decodeIfPresent(String.self, forKey: .deviceType)) ?? "NAS"
        rootPath = try? c.decodeIfPresent(String.self, forKey: .rootPath)
        status = try? c.decodeIfPresent(String.self, forKey: .status)
    }

    init(id: Int64, name: String, deviceType: String, rootPath: String?, status: String? = nil) {
        self.id = id
        self.name = name
        self.deviceType = deviceType
        self.rootPath = rootPath
        self.status = status
    }

    var isCustom: Bool { id != 0 }
    var isBaidu: Bool { deviceType.uppercased() == "BAIDU" }
    var isWebDav: Bool {
        let t = deviceType.uppercased()
        return t == "WEBDAV" || t == "NEXTCLOUD"
    }

    var typeLabel: String {
        switch deviceType.uppercased() {
        case "BAIDU": return "百度网盘"
        case "NEXTCLOUD": return "Nextcloud"
        case "WEBDAV": return "WebDAV"
        case "NAS": return "NAS"
        case "REMOTE": return "REMOTE"
        case "MOUNT": return "MOUNT"
        default: return deviceType
        }
    }

    var icon: String {
        switch deviceType.uppercased() {
        case "BAIDU", "NEXTCLOUD": return "☁️"
        case "WEBDAV": return "🔗"
        case "NAS": return "🗄️"
        case "MOUNT": return "📁"
        case "REMOTE": return "🌐"
        default: return "💾"
        }
    }

    /// 不在设置页暴露真实根路径的展示值(对齐 Web:系统设备与百度显示占位符)。
    var displayRootPath: String {
        if id == 0 || isBaidu { return "—" }
        return rootPath ?? ""
    }
}

// MARK: - 文件条目 / 家庭文件

struct StorageEntry: Decodable, Identifiable, Equatable {
    var name: String
    var isDir: Bool
    var size: Int64?
    var modified: Double?
    var signedUrl: String?
    var fsId: String?

    var id: String { name }

    enum CodingKeys: String, CodingKey { case name, isDir, size, modified, signedUrl, fsId }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        if let b = try? c.decodeIfPresent(Bool.self, forKey: .isDir) {
            isDir = b
        } else if let i = try? c.decodeIfPresent(Int.self, forKey: .isDir) {
            isDir = i != 0
        } else {
            isDir = false
        }
        size = StorageDecode.int64(c, .size)
        if let d = try? c.decodeIfPresent(Double.self, forKey: .modified) {
            modified = d
        } else if let i = StorageDecode.int64(c, .modified) {
            modified = Double(i)
        } else {
            modified = nil
        }
        signedUrl = try? c.decodeIfPresent(String.self, forKey: .signedUrl)
        if let s = try? c.decodeIfPresent(String.self, forKey: .fsId) {
            fsId = s
        } else if let i = StorageDecode.int64(c, .fsId) {
            fsId = String(i)
        } else {
            fsId = nil
        }
    }

    init(name: String, isDir: Bool, size: Int64? = nil, modified: Double? = nil, signedUrl: String? = nil, fsId: String? = nil) {
        self.name = name
        self.isDir = isDir
        self.size = size
        self.modified = modified
        self.signedUrl = signedUrl
        self.fsId = fsId
    }
}

struct StorageFamilyFile: Decodable, Identifiable, Equatable {
    var id: Int64
    var familyId: Int64?
    var uploaderId: Int64?
    var fileName: String
    var fileUrl: String
    var mimeType: String?
    var fileSize: Int64?
    var createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, familyId, uploaderId, fileName, fileUrl, mimeType, fileSize, createdAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = StorageDecode.int64(c, .id) ?? 0
        familyId = StorageDecode.int64(c, .familyId)
        uploaderId = StorageDecode.int64(c, .uploaderId)
        fileName = (try? c.decodeIfPresent(String.self, forKey: .fileName)) ?? ""
        fileUrl = (try? c.decodeIfPresent(String.self, forKey: .fileUrl)) ?? ""
        mimeType = try? c.decodeIfPresent(String.self, forKey: .mimeType)
        fileSize = StorageDecode.int64(c, .fileSize)
        if let s = try? c.decodeIfPresent(String.self, forKey: .createdAt) {
            createdAt = s
        } else {
            createdAt = nil
        }
    }
}

// MARK: - 百度网盘凭证

struct StorageBaiduCredential: Decodable, Equatable {
    var appId: String?
    var appKey: String?
    var secretKeySet: Bool?
    var signKeySet: Bool?
    var authorized: Bool?
    var tokenExpiresAt: String?
    var updatedAt: String?

    var configured: Bool {
        !(appId ?? "").isEmpty && !(appKey ?? "").isEmpty
    }

    var isAuthorized: Bool { authorized == true }
    var hasSecretKey: Bool { secretKeySet == true }
    var hasSignKey: Bool { signKeySet == true }
}

struct StorageBaiduCredentialPayload: Encodable {
    var appId: String
    var appKey: String
    var secretKey: String
    var signKey: String
}

struct StorageBaiduAuthUrl: Decodable {
    var url: String?
}

struct StorageBaiduCallbackRequest: Encodable {
    var code: String
    var state: String
    var redirectUri: String
}

// MARK: - 设备增改与同步

struct StorageDevicePayload: Encodable {
    var name: String
    var deviceType: String
    var rootPath: String
    var username: String?
    var password: String?

    enum CodingKeys: String, CodingKey { case name, deviceType, rootPath, username, password }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(name, forKey: .name)
        try c.encode(deviceType, forKey: .deviceType)
        try c.encode(rootPath, forKey: .rootPath)
        if let username, !username.isEmpty { try c.encode(username, forKey: .username) }
        if let password, !password.isEmpty { try c.encode(password, forKey: .password) }
    }
}

struct StoragePathPayload: Encodable {
    var deviceId: Int64
    var path: String
}

struct StorageRenamePayload: Encodable {
    var deviceId: Int64
    var path: String
    var newName: String
}

struct StorageDeleteBatchPayload: Encodable {
    var deviceId: Int64
    var paths: [String]
}

struct StorageMapRequest: Encodable {
    var deviceId: Int64
    var paths: [String]
}

struct StorageTaskCreated: Decodable {
    var taskId: Int64

    enum CodingKeys: String, CodingKey { case taskId }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let i = StorageDecode.int64(c, .taskId) {
            taskId = i
        } else if let s = try? c.decodeIfPresent(String.self, forKey: .taskId), let i = Int64(s) {
            taskId = i
        } else {
            throw DecodingError.dataCorrupted(.init(codingPath: c.codingPath, debugDescription: "taskId 缺失"))
        }
    }
}

struct StorageSyncProgress: Decodable, Equatable {
    var status: String?
    var totalDirs: Int?
    var doneDirs: Int?
    var lastAlbum: String?
    var message: String?

    var isDone: Bool { status?.uppercased() == "DONE" }
    var isFailed: Bool { status?.uppercased() == "FAILED" }

    var percent: Int {
        guard let total = totalDirs, total > 0 else { return 0 }
        let done = doneDirs ?? 0
        return min(100, max(0, Int((Double(done) / Double(total) * 100).rounded())))
    }
}

// MARK: - 宽容解码工具

private enum StorageDecode {
    static func int64<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> Int64? {
        if let i = try? c.decodeIfPresent(Int64.self, forKey: key) { return i }
        if let i = try? c.decodeIfPresent(Int.self, forKey: key) { return Int64(i) }
        if let d = try? c.decodeIfPresent(Double.self, forKey: key) { return Int64(d) }
        if let s = try? c.decodeIfPresent(String.self, forKey: key) { return Int64(s) }
        return nil
    }
}
