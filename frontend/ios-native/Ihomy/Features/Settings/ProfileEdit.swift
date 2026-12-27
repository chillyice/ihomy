import Foundation

/// 资料保存时明确编码空生日。省略键表示保留旧日期，null 才表示清除。
struct ProfileUpdateRequest: Encodable {
    let nickname: String
    let avatar: String
    let birthday: String?
    let gender: Int

    private enum CodingKeys: String, CodingKey { case nickname, avatar, birthday, gender }

    func encode(to encoder: Encoder) throws {
        var fields = encoder.container(keyedBy: CodingKeys.self)
        try fields.encode(nickname, forKey: .nickname)
        try fields.encode(avatar, forKey: .avatar)
        try fields.encode(birthday, forKey: .birthday)
        try fields.encode(gender, forKey: .gender)
    }
}

struct UserLabelInfo: Decodable {
    let label: String?
    let color: String?
}

struct UserLabelRequest: Encodable, Equatable {
    static let defaultColor = "#C9807A"
    let label: String
    let color: String

    init(label: String?, color: String?) {
        self.label = label?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if let color, color.range(of: "^#[a-fA-F0-9]{6}$", options: .regularExpression) != nil {
            self.color = color.uppercased()
        } else {
            self.color = Self.defaultColor
        }
    }

    /// nil 表示尚未读到本家庭的标签。成功读取且无标签时用空字符串。
    func change(from saved: UserLabelRequest?) -> ProfileLabelChange {
        guard let saved else { return .unchanged }
        if label.isEmpty { return saved.label.isEmpty ? .unchanged : .remove }
        return self == saved ? .unchanged : .save(self)
    }
}

enum ProfileLabelChange: Equatable {
    case unchanged
    case save(UserLabelRequest)
    case remove
}

enum ProfileEditIssue: Error {
    case nickname
    case label
}

struct ProfileEdit {
    let profile: ProfileUpdateRequest
    let labelChange: ProfileLabelChange

    init(nickname: String, avatar: String, birthday: String, gender: Int,
         label: UserLabelRequest, savedLabel: UserLabelRequest?) throws {
        let name = nickname.trimmingCharacters(in: .whitespacesAndNewlines)
        guard (1...50).contains(name.utf16.count) else { throw ProfileEditIssue.nickname }
        if savedLabel != nil && label.label.utf16.count > 20 { throw ProfileEditIssue.label }
        profile = ProfileUpdateRequest(nickname: name, avatar: avatar, birthday: birthday.isEmpty ? nil : birthday, gender: gender)
        labelChange = label.change(from: savedLabel)
    }
}
