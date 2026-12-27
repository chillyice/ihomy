import SwiftUI

// MARK: - 博客 / 分类 / 评论 / 分享范围模型

struct BlogPage: Decodable {
    let records: [BlogPost]?
    let total: Int?
    let size: Int?
    let current: Int?
    let pages: Int?
}

struct BlogPost: Decodable, Identifiable {
    let id: Int64
    let title: String?
    let content: String?
    let coverImage: String?
    let tags: String?
    let category: String?
    let status: String?
    let visibility: String?
    let viewCount: Int?
    let likeCount: Int?
    let createdAt: String?
    let authorId: Int64?
    let authorName: String?
    let summary: String?
    let sharedFrom: [String: JSONValue]?
    let readOnly: Bool?
}

struct BlogCategoryItem: Decodable, Identifiable {
    let id: Int64?
    let name: String?
    let parentId: Int64?
    let path: String?
    let depth: Int?
    let childCount: Int?
    let cnt: Int?

    var identity: String { id.map { String($0) } ?? "legacy-\(path ?? name ?? "")" }
}

struct BlogRequest: Encodable {
    let title: String
    let content: String?
    // 编辑时必须明确提交空串。缺省字段在后端代表保留原值，无法清空旧封面、旧标签。
    let coverImage: String
    let tags: String
    let category: String
    let status: String?
    let visibility: String?
}

struct BlogCategoryRequest: Encodable {
    let name: String
    let parentId: Int64?
}

struct BlogCategoryRenameRequest: Encodable {
    let id: Int64
    let name: String
    let parentId: Int64?
}

struct BlogIdResult: Decodable {
    let id: Int64?
}

struct BlogUploadResult: Decodable {
    let url: String?
}

struct BlogAiCoverStatus: Decodable {
    let enabled: Bool?
    let available: Bool?
}

struct BlogAiCoverRequest: Encodable {
    let title: String
    let content: String?
}

struct BlogAiCoverResult: Decodable {
    let url: String?
}

struct BlogComment: Decodable, Identifiable {
    let id: Int64
    let content: String?
    let authorId: Int64?
    let authorName: String?
    let replyToUserId: Int64?
    let replyToName: String?
    let createdAt: String?
    let replies: [BlogComment]?
}

struct BlogCommentRequest: Encodable {
    let contentType: String
    let contentId: Int64
    let content: String
    let parentId: Int64?
    let replyToUserId: Int64?
}

struct BlogLikeRequest: Encodable {
    let contentType: String
    let contentId: Int64
}

struct BlogLikeState: Decodable {
    let liked: Bool?
    let likeCount: Int?
}

struct BlogVisibilityOption: Identifiable, Hashable {
    let value: String
    let label: String
    var id: String { value }

    static let all: [BlogVisibilityOption] = [
        BlogVisibilityOption(value: "PUBLIC", label: "公开"),
        BlogVisibilityOption(value: "CIRCLE", label: "亲友圈"),
        BlogVisibilityOption(value: "FAMILY", label: "家庭"),
        BlogVisibilityOption(value: "PRIVATE", label: "私密")
    ]

    static func label(_ value: String?) -> String {
        all.first(where: { $0.value == value })?.label ?? "家庭"
    }
}

// MARK: - 亲友圈分享范围（与 Web useAudience / AudiencePicker 对齐）

struct BlogAudienceFamily: Decodable, Identifiable, Hashable {
    let familyId: Int64
    let familyName: String?
    let alias: String?
    let circleId: Int64?
    let circleName: String?

    var id: Int64 { familyId }
    var displayName: String { alias ?? familyName ?? "亲友家庭" }
    var circleLabel: String {
        [alias != nil ? familyName : nil, circleName]
            .compactMap { $0 }
            .filter { !$0.isEmpty }
            .joined(separator: " · ")
    }
}

struct BlogShareDefaults: Decodable {
    let families: [BlogAudienceFamily]?
    let targetFamilyIds: [Int64]?
}

struct BlogAudienceView: Decodable {
    let selectedFamilyIds: [Int64]?
    let canShare: Bool?
}

struct BlogAudiencePayload: Encodable {
    let targetFamilyIds: [Int64]
}

struct BlogAudienceSaveResult: Decodable {
    let targetCount: Int?
}

struct BlogAudienceState {
    var loaded = false
    var canShare = true
    var selected: [Int64] = []
    var families: [BlogAudienceFamily] = []
    var defaults: [Int64] = []

    @MainActor
    static func load(env: AppEnvironment, type: String, contentId: String?, applyDefaults: Bool) async -> BlogAudienceState {
        var state = BlogAudienceState()
        guard env.session.isLoggedIn else {
            state.loaded = true
            return state
        }
        do {
            let defaultsResponse: BlogShareDefaults = try await env.api.get("/family/share-default")
            state.families = defaultsResponse.families ?? []
            state.defaults = defaultsResponse.targetFamilyIds ?? []
            if let contentId {
                let data: BlogAudienceView = try await env.api.get("/\(type)/\(contentId)/audience")
                state.selected = data.selectedFamilyIds ?? []
                state.canShare = data.canShare ?? false
            } else if applyDefaults {
                state.selected = state.defaults
            }
        } catch {
            state.canShare = false
        }
        state.loaded = true
        return state
    }

    @MainActor
    static func save(env: AppEnvironment, type: String, contentId: Int64, familyIds: [Int64]) async throws -> BlogAudienceSaveResult {
        try await env.api.put("/\(type)/\(contentId)/audience", body: BlogAudiencePayload(targetFamilyIds: familyIds))
    }
}

enum BlogListRoute: Hashable {
    case detail(Int64)
    case edit(Int64?)
}

// MARK: - 纯工具

extension String {
    /// 与 Web BlogList.getSummary 同口径：优先摘要，否则剥离常见 Markdown 标记后截 80 字。
    var plainSummary: String {
        let stripped = replacingOccurrences(of: "[#*`>\\-_()!\\[\\]]", with: "", options: .regularExpression)
            .replacingOccurrences(of: "\n+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return stripped
    }
}

enum BlogFormat {
    static func summary(_ post: BlogPost) -> String {
        if let summary = post.summary, !summary.isEmpty { return summary }
        guard let content = post.content, !content.isEmpty else { return "" }
        let text = content.plainSummary
        guard text.count > 80 else { return text }
        return String(text.prefix(80)) + "..."
    }

    static func tags(_ post: BlogPost) -> [String] {
        guard let raw = post.tags, !raw.isEmpty else { return [] }
        return raw.split(separator: ",").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    }

    static func sharedFromText(_ shared: [String: JSONValue]?) -> String {
        guard let shared else { return "" }
        let alias = shared.string("alias")
        let familyName = shared.string("familyName")
        let name = alias ?? familyName ?? "亲友家庭"
        return "来自 \(name)"
    }

    @MainActor
    static func canEdit(_ post: BlogPost, session: SessionStore) -> Bool {
        guard session.isLoggedIn, post.readOnly != true else { return false }
        return session.isOwner || post.authorId == session.user?.id
    }

    @MainActor
    static func canDeleteComment(_ comment: BlogComment, session: SessionStore) -> Bool {
        guard session.isLoggedIn else { return false }
        return session.isOwner || comment.authorId == session.user?.id
    }

    static func flattenTree(_ flat: [BlogCategoryItem]) -> [BlogCategoryItem] {
        flat.filter { ($0.depth ?? 0) >= 0 && ($0.id != nil || !($0.path ?? "").isEmpty) }
    }

    static func countWithChildren(_ item: BlogCategoryItem, all: [BlogCategoryItem]) -> Int {
        var sum = item.cnt ?? 0
        guard let id = item.id else { return sum }
        for child in all where child.parentId == id {
            sum += countWithChildren(child, all: all)
        }
        return sum
    }

    static func parentChoices(_ all: [BlogCategoryItem], excluding id: Int64? = nil) -> [BlogCategoryItem] {
        guard let excluding = id else { return all.filter { $0.id != nil } }
        var excluded: Set<Int64> = [excluding]
        var changed = true
        while changed {
            changed = false
            for item in all {
                if let pid = item.parentId, excluded.contains(pid), let cid = item.id, !excluded.contains(cid) {
                    excluded.insert(cid)
                    changed = true
                }
            }
        }
        return all.filter { item in
            guard let cid = item.id else { return false }
            return !excluded.contains(cid)
        }
    }
}

private extension Dictionary where Key == String, Value == JSONValue {
    func string(_ key: String) -> String? {
        if case .string(let value) = self[key] { return value }
        return nil
    }
}

// MARK: - 共用小组件

struct BlogVisibilityPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: String
    var compact: Bool = false

    var body: some View {
        let palette = env.theme.palette
        Group {
            if compact {
                Menu {
                    ForEach(BlogVisibilityOption.all) { option in
                        Button(option.label) { selection = option.value }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(BlogVisibilityOption.label(selection))
                        Image(systemName: "chevron.down").font(.system(size: 9, weight: .semibold))
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .overlay(RoundedRectangle(cornerRadius: 7).strokeBorder(palette.border, lineWidth: 1))
                }
            } else {
                HStack(spacing: 6) {
                    ForEach(BlogVisibilityOption.all) { option in
                        Button {
                            selection = option.value
                        } label: {
                            Text(option.label)
                                .font(.system(size: 13, weight: selection == option.value ? .semibold : .regular))
                                .foregroundStyle(selection == option.value ? palette.brandText : palette.textSecondary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(
                                    selection == option.value ? palette.brand : palette.backgroundSecondary.opacity(0.6),
                                    in: RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 999)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }
}

struct BlogAudiencePicker: View {
    @Environment(AppEnvironment.self) private var env
    let families: [BlogAudienceFamily]
    @Binding var selected: [Int64]

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            Text("分享给哪些家庭")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            HStack(spacing: 6) {
                Image(systemName: "lock").font(.system(size: 11))
                Text("只给自家人").font(.system(size: 13))
                Text("不勾选家庭时，只有本家庭成员能看到。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            .foregroundStyle(selected.isEmpty ? palette.text : palette.textSecondary)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(palette.cardSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 10))
            .overlay(
                RoundedRectangle(cornerRadius: 10)
                    .strokeBorder(selected.isEmpty ? palette.brand.opacity(0.35) : palette.border, lineWidth: 1)
            )
            if !families.isEmpty {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), spacing: 8)], alignment: .leading, spacing: 8) {
                    ForEach(families) { family in
                        let isOn = selected.contains(family.familyId)
                        Button {
                            if isOn { selected.removeAll { $0 == family.familyId } }
                            else { selected.append(family.familyId) }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: isOn ? "checkmark.square.fill" : "square")
                                    .foregroundStyle(isOn ? palette.brand : palette.textTertiary)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(family.displayName)
                                        .font(.system(size: 13.5))
                                        .foregroundStyle(palette.text)
                                    if !family.circleLabel.isEmpty {
                                        Text(family.circleLabel)
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textSecondary)
                                    }
                                }
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .strokeBorder(isOn ? palette.brand.opacity(0.55) : palette.border, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Text(families.isEmpty ? "还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。" : "勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

struct BlogActionButton: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var icon: String?
    var primary: Bool = false
    var destructive: Bool = false
    var loading: Bool = false
    var action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            HStack(spacing: 6) {
                if loading {
                    ProgressView().controlSize(.small).tint(primary ? palette.brandText : palette.brand)
                } else if let icon {
                    Image(systemName: icon).font(.system(size: 12, weight: .semibold))
                }
                Text(title).font(.system(size: 13, weight: primary ? .semibold : .medium))
            }
            .foregroundStyle(primary ? palette.brandText : (destructive ? palette.danger : palette.textSecondary))
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(
                primary ? palette.brand : (palette.isWarm ? palette.cardSecondary : palette.backgroundSecondary.opacity(0.6)),
                in: RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 11, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 11, style: .continuous)
                    .strokeBorder(primary ? palette.brand : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(loading)
    }
}
