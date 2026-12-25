import Foundation

// MARK: - 家庭成员

struct MemberItem: Decodable, Identifiable, Hashable {
    let id: Int64
    let username: String?
    let nickname: String?
    let avatar: String?
    let gender: Int?
    let birthday: String?
    let presenceStatus: String?
    let roleCode: String?
    let label: String?
    let labelColor: String?
    let online: Bool?

    var displayName: String {
        if let nickname, !nickname.isEmpty { return nickname }
        if let username, !username.isEmpty { return username }
        return "家人"
    }

    var roleLabel: String {
        switch roleCode {
        case "OWNER": return "家长"
        case "MEMBER": return "成员"
        case "CHILD": return "孩子"
        case "GUEST": return "访客"
        default: return roleCode ?? "成员"
        }
    }

    var presenceLabel: String {
        switch presenceStatus {
        case "BUSY": return "忙碌"
        case "AWAY": return "离开"
        default: return "在线"
        }
    }
}

struct RoleUpdateRequest: Encodable {
    let roleCode: String
}

struct PresenceRequest: Encodable {
    let status: String
}

struct InviteCreateRequest: Encodable {
    let roleCode: String?
}

struct InviteCreated: Decodable {
    let code: String
    let expiresAt: String?
}

struct InviteCodeItem: Decodable, Identifiable {
    let id: Int64
    let code: String
    let expiresAt: String?
    let usedCount: Int?
    let maxUses: Int?
    let status: String?

    var isValid: Bool { status == "UNUSED" || status == nil }
}

// MARK: - 家庭

struct FamilyInfo: Decodable {
    let id: Int64
    let name: String?
    let coverImage: String?
    let coverText: String?
    let coverSubtitle: String?
    let description: String?
    let isPublic: Int?
    let circleEnabled: Int?
    let sharePolicy: String?
    let musicUrl: String?
    let musicTitle: String?
    let weatherCity: String?
    let shareToken: String?
    let weatherLat: Double?
    let weatherLng: Double?
}

/// 家庭设置更新:只提交本次修改的字段(可选字段为 nil 时不会编码)。
struct FamilyUpdateRequest: Encodable {
    var name: String?
    var description: String?
    var coverImage: String?
    var coverText: String?
    var coverSubtitle: String?
    var isPublic: Int?
    var circleEnabled: Int?
    var sharePolicy: String?
    var musicUrl: String?
    var musicTitle: String?
    var weatherCity: String?
    var weatherLat: Double?
    var weatherLng: Double?

    init(
        name: String? = nil,
        description: String? = nil,
        coverImage: String? = nil,
        coverText: String? = nil,
        coverSubtitle: String? = nil,
        isPublic: Int? = nil,
        circleEnabled: Int? = nil,
        sharePolicy: String? = nil,
        musicUrl: String? = nil,
        musicTitle: String? = nil,
        weatherCity: String? = nil,
        weatherLat: Double? = nil,
        weatherLng: Double? = nil
    ) {
        self.name = name
        self.description = description
        self.coverImage = coverImage
        self.coverText = coverText
        self.coverSubtitle = coverSubtitle
        self.isPublic = isPublic
        self.circleEnabled = circleEnabled
        self.sharePolicy = sharePolicy
        self.musicUrl = musicUrl
        self.musicTitle = musicTitle
        self.weatherCity = weatherCity
        self.weatherLat = weatherLat
        self.weatherLng = weatherLng
    }
}

struct WeatherAlertPushSetting: Decodable {
    let enabled: Bool?
}

struct FamilyApplyItem: Decodable, Identifiable {
    let id: Int64
    let message: String?
    let status: String?
    let createdAt: String?
    let applicantId: Int64?
    let applicantName: String?

    var statusLabel: String {
        switch status {
        case "APPROVED": return "已通过"
        case "REJECTED": return "已拒绝"
        case "PENDING": return "待处理"
        default: return status ?? "待处理"
        }
    }
}

struct FamilyApplyRequest: Encodable {
    let familyId: Int64
    let message: String?
}

struct FamilySearchItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let coverImage: String?
    let coverText: String?
    let coverSubtitle: String?
    let description: String?
    let isDemo: Int?
    let memberCount: Int?
    let joined: Bool?
    let pending: Bool?
}

struct JoinFamilyRequest: Encodable {
    let inviteCode: String
}

// MARK: - 我的家庭(多家庭切换)

struct FamilyMembership: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let name: String?
    let coverImage: String?
    let isDemo: Int?
    let role: String?
    let isPrimary: Bool?
    let isDefault: Bool?
    let isCurrent: Bool?

    var id: Int64 { familyId }

    var roleLabel: String {
        switch role {
        case "OWNER": return "家长"
        case "MEMBER": return "成员"
        case "CHILD": return "孩子"
        case "GUEST": return "访客"
        default: return role ?? "成员"
        }
    }
}

struct FamilySwitchRequest: Encodable {
    let familyId: Int64
    let setDefault: Bool?
}
