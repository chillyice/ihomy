import SwiftUI
import UIKit
import Observation

// MARK: - 亲友圈模型

struct CircleFamily: Decodable, Identifiable {
    let familyId: Int64
    let familyName: String?
    let familyCoverImage: String?
    let coverImage: String?
    let alias: String?
    let joinedAt: String?
    let selfFamily: Bool?
    let owner: Bool?

    var id: Int64 { familyId }

    var displayName: String {
        if selfFamily == true { return "我家" }
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "家庭"
    }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, familyCoverImage, coverImage, alias, joinedAt, owner
        case selfFamily = "self"
    }
}

struct CircleItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let coverImage: String?
    let ownerFamilyId: Int64?
    let mine: Bool?
    let maxFamilies: Int?
    let status: String?
    let families: [CircleFamily]?
    let myAlias: String?
    let inviteCode: String?
    let inviteExpiresAt: String?

    var displayName: String {
        if let name, !name.isEmpty { return name }
        return "亲友圈"
    }
}

struct CircleInviteResult: Decodable {
    let code: String?
    let expiresAt: String?
    let circleId: Int64?
}

struct CircleRequest: Encodable {
    let name: String
    let coverImage: String?
}

struct CircleJoinRequest: Encodable {
    let code: String
}

struct CircleAliasRequest: Encodable {
    let alias: String
}

/// 两个入口共享已确认的策略。跨会话不展示旧值，写入时使之前发出的读取失效。
@MainActor @Observable
final class CirclePolicyStore {
    private var generation: Int?
    private var family: FamilyInfo?
    private(set) var revision = 0
    private(set) var saving = false

    func current(for generation: Int) -> FamilyInfo? {
        self.generation == generation ? family : nil
    }

    func receive(_ value: FamilyInfo, generation: Int, revision: Int) {
        guard self.generation != generation || (!saving && self.revision == revision) else { return }
        self.generation = generation
        family = value
        saving = false
    }

    func save(enabled: Bool? = nil, code: String? = nil, generation: Int,
              send: (FamilyUpdateRequest) async throws -> FamilyInfo) async throws -> Bool {
        guard !saving, let previous = current(for: generation) else { return false }
        saving = true
        revision += 1
        defer {
            if self.generation == generation {
                saving = false
                revision += 1
            }
        }
        // PUT /family 对未传的天气字段也会置空。保留原位置，只更新本次选择的策略或开关。
        let updated = try await send(FamilyUpdateRequest(
            circleEnabled: enabled.map { $0 ? 1 : 0 }, sharePolicy: code,
            weatherCity: previous.weatherCity, weatherLat: previous.weatherLat, weatherLng: previous.weatherLng
        ))
        guard self.generation == generation, updated.id == previous.id else { return false }
        family = updated
        return true
    }
}

struct CircleShareFamily: Decodable, Identifiable {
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
        return "家庭"
    }
}

struct CircleShareDefaults: Decodable {
    let families: [CircleShareFamily]?
    let targetFamilyIds: [Int64]?
}

struct CircleShareDefaultsRequest: Encodable {
    let targetFamilyIds: [Int64]
}

struct CircleAuditRow: Decodable, Identifiable {
    let rawId: Int64?
    let contentType: String?
    let contentId: Int64?
    let targetFamilyId: Int64?
    let targetFamilyName: String?
    let circleName: String?
    let createdAt: String?

    var id: Int64 { rawId ?? 0 }

    enum CodingKeys: String, CodingKey {
        case rawId = "id", contentType, contentId, targetFamilyId, targetFamilyName, circleName, createdAt
    }
}

struct CircleAuditResponse: Decodable {
    let items: [CircleAuditRow]?
    let total: Int?
    let page: Int?
    let size: Int?
}

struct CircleRevokeResult: Decodable {
    let revoked: Int?
}

struct CircleFamilyMember: Decodable, Identifiable {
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

struct CircleMembersTarget: Identifiable, Hashable {
    let familyId: Int64
    let familyName: String
    var id: Int64 { familyId }
}

struct CircleSharedSummaryItem: Decodable, Identifiable {
    let type: String
    let count: Int
    var id: String { type }
}

struct CircleSharedSource: Decodable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let familyCoverImage: String?

    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        if let familyName, !familyName.isEmpty { return familyName }
        return "亲友家庭"
    }
}

struct CircleSharedItem: Decodable, Identifiable {
    let type: String
    let contentId: Int64
    let title: String?
    let summary: String?
    let coverUrl: String?
    let createdAt: String?
    let sharedAt: String?
    let sharedFrom: CircleSharedSource?
    let readOnly: Bool?

    var id: String { "\(type)-\(contentId)" }
    var timeText: String? { sharedAt ?? createdAt }
}

struct CircleSharedResponse: Decodable {
    let type: String?
    let page: Int?
    let size: Int?
    let total: Int?
    let items: [CircleSharedItem]?
}

// MARK: - 常量与格式化

struct CirclePolicyOption: Identifiable, Hashable {
    let code: String
    let label: String
    var id: String { code }
}

enum CircleCatalog {
    static let maxCircles = 3
    static let policyHint = "此设置只适用于可对外分享的内容。私密内容、保险箱和账本不能对外分享。关闭后，已分享的内容仍可在分享记录中收回。"

    static let policies: [CirclePolicyOption] = [
        CirclePolicyOption(code: "SELF_ONLY", label: "每位家人只能分享自己的内容"),
        CirclePolicyOption(code: "OWNER_ONLY", label: "家人可分享自己的内容，家长还可分享其他家人的内容"),
        CirclePolicyOption(code: "OFF", label: "关闭对外分享")
    ]

    static func policyLabel(_ code: String?) -> String {
        policy(code).label
    }

    static func policy(_ code: String?) -> CirclePolicyOption {
        policies.first(where: { $0.code == code?.uppercased() }) ?? policies[0]
    }

    private static let auditKinds: [String: String] = [
        "photo": "照片",
        "album": "相册",
        "video": "视频",
        "blog": "博客",
        "diary": "日记",
        "wish": "愿望",
        "book": "图书",
        "anniversary": "纪念日",
        "reminder": "提醒"
    ]

    private static let sharedKinds: [String: String] = [
        "photo": "照片",
        "album": "相册",
        "blog": "博客",
        "diary": "日记",
        "video": "视频",
        "wish": "愿望",
        "book": "图书",
        "anniversary": "纪念日",
        "reminder": "提醒",
        "game": "游戏",
        "item": "物品"
    ]

    static func auditKindLabel(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "内容" }
        return auditKinds[code.lowercased()] ?? code
    }

    static func sharedTypeLabel(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "内容" }
        return sharedKinds[code.lowercased()] ?? "内容"
    }
}

enum CircleFormat {
    private static let plainFormatters: [DateFormatter] = {
        let formats = ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"]
        return formats.map { format in
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.timeZone = TimeZone.current
            formatter.dateFormat = format
            return formatter
        }
    }()

    static func parseDate(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let iso = ISO8601DateFormatter().date(from: text) { return iso }
        for formatter in plainFormatters {
            if let date = formatter.date(from: text) { return date }
        }
        return nil
    }

    /// 与 Web `formatRelativeTime` 同口径:刚才 / N 分钟前 / N 小时前 / N 天前。
    static func relativeTime(_ raw: String?) -> String {
        guard let date = parseDate(raw) else { return raw ?? "" }
        let diff = Date().timeIntervalSince(date)
        if diff < 60 { return "刚才" }
        if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
        if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
        return "\(Int(diff / 86400)) 天前"
    }

    static func dateTime(_ raw: String?) -> String {
        if let raw, !raw.isEmpty {
            return IhomyFormat.dateTime(raw)
        }
        return ""
    }

    static func sharedRoute(for item: CircleSharedItem) -> NativeRoute? {
        switch item.type.lowercased() {
        case "blog": return .blogDetail(String(item.contentId))
        case "diary": return .diary
        case "photo", "album": return .album
        case "video": return .cinema
        case "wish": return .wish
        case "book": return .library
        case "anniversary": return .anniversary
        case "reminder": return .reminder
        case "game": return .games
        case "item": return .kitchenIngredients
        default: return nil
        }
    }
}

// MARK: - 通用弹窗

/// 单行文本输入弹窗:新建圈子、邀请码加入、圈内称呼共用；提交出错时保留弹窗并显示错误。
struct CircleTextInputSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let title: String
    let hint: String
    let placeholder: String
    var initial: String = ""
    var confirmTitle: String = "保存"
    var requiredMessage: String?
    var maxLength: Int = 60
    var allowsEmpty: Bool = false
    var submit: (String) async -> String?

    @State private var text: String
    @State private var submitting = false
    @State private var errorText: String?

    init(title: String, hint: String, placeholder: String, initial: String = "", confirmTitle: String = "保存", requiredMessage: String? = nil, maxLength: Int = 60, allowsEmpty: Bool = false, submit: @escaping (String) async -> String?) {
        self.title = title
        self.hint = hint
        self.placeholder = placeholder
        self.initial = initial
        self.confirmTitle = confirmTitle
        self.requiredMessage = requiredMessage
        self.maxLength = maxLength
        self.allowsEmpty = allowsEmpty
        self.submit = submit
        _text = State(initialValue: initial)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var trimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text(hint)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    TextField(placeholder, text: $text)
                        .textInputAutocapitalization(title == "用邀请码加入" ? .characters : .sentences)
                        .autocorrectionDisabled(title == "用邀请码加入")
                        .ihomyField(palette: palette)
                        .onChange(of: text) { _, next in
                            if next.count > maxLength {
                                text = String(next.prefix(maxLength))
                            }
                        }
                    if let errorText {
                        Text(errorText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                    }
                    HStack(spacing: 10) {
                        Button("取消") { dismiss() }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: false))
                        Spacer(minLength: 0)
                        Button {
                            Task { await handleSubmit() }
                        } label: {
                            HStack(spacing: 6) {
                                if submitting {
                                    ProgressView().controlSize(.small).tint(palette.brandText)
                                }
                                Text(confirmTitle).font(.system(size: 14, weight: .semibold))
                            }
                            .padding(.horizontal, 8)
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                        .disabled(submitting)
                    }
                    .padding(.top, 4)
                }
                .padding(.horizontal, 18)
                .padding(.top, 14)
                .padding(.bottom, 24)
                .frame(maxWidth: 520)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("取消") { dismiss() }
                        .disabled(submitting)
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func handleSubmit() async {
        guard !submitting else { return }
        errorText = nil
        if !allowsEmpty, trimmed.isEmpty {
            if let requiredMessage { errorText = requiredMessage }
            return
        }
        submitting = true
        let message = await submit(trimmed)
        submitting = false
        if let message {
            errorText = message
        } else {
            dismiss()
        }
    }
}

/// 邀请码展示弹窗:复制、有效期提示。
struct CircleInviteSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let code: String
    let expiresAt: String?

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("把邀请码发给对方，7 天内有效；对方入圈后也看不到以前的分享。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 10) {
                        Text(code)
                            .font(.system(size: 22, weight: .semibold, design: .monospaced))
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Button {
                            copyCode()
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "doc.on.doc").font(.system(size: 12))
                                Text("复制").font(.system(size: 13, weight: .semibold))
                            }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 14)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    if let expiresAt, !expiresAt.isEmpty {
                        Text("有效期至 \(CircleFormat.dateTime(expiresAt))")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                    Button("关闭") { dismiss() }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .padding(.top, 4)
                }
                .padding(.horizontal, 18)
                .padding(.top, 14)
                .padding(.bottom, 24)
                .frame(maxWidth: 480)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("邀请家庭")
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium])
    }

    private func copyCode() {
        UIPasteboard.general.string = code
        if UIPasteboard.general.string == code {
            env.showMobileToast("邀请码已复制", style: .success)
        } else {
            env.showMobileToast("复制失败，请手动记下邀请码", style: .error)
        }
    }
}

/// 同圈家庭成员名单(仅姓名/头像/在线态),来自 `/circle/family-members`。
struct CircleFamilyMembersSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let target: CircleMembersTarget

    @State private var members: [CircleFamilyMember] = []
    @State private var loading = true
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                    }
                    if loading {
                        LoadingBlock()
                    } else if members.isEmpty {
                        EmptyStateView(icon: "person.2", title: "这个家庭还没有可见的成员")
                    } else {
                        VStack(spacing: 8) {
                            ForEach(members) { member in
                                HStack(spacing: 10) {
                                    if let avatar = member.avatar, !avatar.isEmpty {
                                        RemoteImage(path: avatar, contentMode: .fill, thumbnail: true)
                                            .frame(width: 40, height: 40)
                                            .clipShape(Circle())
                                    } else {
                                        Circle()
                                            .fill(palette.brand.opacity(0.12))
                                            .frame(width: 40, height: 40)
                                            .overlay {
                                                Image(systemName: "person.fill")
                                                    .font(.system(size: 16))
                                                    .foregroundStyle(palette.brand)
                                            }
                                    }
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(member.displayName)
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        if member.online == true {
                                            Text("在线")
                                                .font(.system(size: 11))
                                                .foregroundStyle(palette.green)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 9)
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 26)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("\(target.familyName) 的成员")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("关闭") { dismiss() }
                }
            }
            .task { await load() }
        }
        .presentationDetents([.medium, .large])
    }

    private func load() async {
        loading = true
        errorText = nil
        do {
            members = try await env.api.get("/circle/family-members", query: [
                URLQueryItem(name: "familyId", value: String(target.familyId))
            ])
        } catch {
            errorText = apiMessage(error)
        }
        loading = false
    }
}

// MARK: - 旧入口兼容:编辑亲友圈名称/封面

/// 新建/编辑亲友圈(保留旧公开入口，供需要改圈名/封面的入口复用)。
struct CircleEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: CircleItem?
    var onSaved: () -> Void

    @State private var name = ""
    @State private var coverImage = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("请输入圈名")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    TextField("亲友圈名称", text: $name)
                        .ihomyField(palette: palette)
                    TextField("封面图片地址(可选)", text: $coverImage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .ihomyField(palette: palette)
                    if let errorText {
                        Text(errorText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(existing == nil ? "新建亲友圈" : "编辑亲友圈")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving)
                }
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                if let existing {
                    name = existing.name ?? ""
                    coverImage = existing.coverImage ?? ""
                }
            }
        }
    }

    private func save() async {
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            errorText = "请填写亲友圈名称"
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        let request = CircleRequest(
            name: trimmedName,
            coverImage: coverImage.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : coverImage
        )
        do {
            if let existing {
                try await env.api.putVoid("/circle/\(existing.id)", body: request)
            } else {
                let _: CircleItem = try await env.api.post("/circle", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
