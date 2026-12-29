import SwiftUI

struct AiConsentPage: Decodable {
    let userId: Int64
    let familyId: Int64
    let options: [AiConsentOption]

    func matches(user: Int64, family: Int64) -> Bool {
        user > 0 && family > 0 && userId == user && familyId == family
            && options.allSatisfy(\.valid) && Set(options.map(\.id)).count == options.count
    }

    var batchRows: [AiConsentOption] {
        options.filter { $0.batchable == true && $0.canAllow && $0.feature != "ASSISTANT_CONTEXT" }
    }

    func allowAll(user: Int64, family: Int64) -> AiConsentAll? {
        guard matches(user: user, family: family) else { return nil }
        let entries = batchRows.map { AiConsentAll.Entry(feature: $0.feature, fallback: $0.fallback, revision: $0.revision) }
        return entries.isEmpty ? nil : AiConsentAll(userId: user, familyId: family, entries: entries)
    }
}

struct AiConsentAll: Encodable, Equatable {
    struct Entry: Encodable, Equatable {
        let feature: String
        let fallback: Bool
        let revision: String
    }

    let userId: Int64
    let familyId: Int64
    let entries: [Entry]
}

struct AiConsentOption: Decodable, Identifiable {
    let feature: String
    let fallback: Bool
    let purpose: String
    let purposeEn: String
    let data: String
    let dataEn: String
    let name: String
    let origin: String
    let status: String
    let canAllow: Bool
    let canRevoke: Bool
    let revision: String

    let batchable: Bool?

    var id: String { feature + (fallback ? "/backup" : "/main") }
    var valid: Bool {
        guard !feature.isEmpty, !purpose.isEmpty, !data.isEmpty, !purposeEn.isEmpty, !dataEn.isEmpty,
              revision.utf8.count == 64, revision.utf8.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) }),
              !canAllow || (!name.isEmpty && !origin.isEmpty) else { return false }
        switch status {
        case "ASK", "REVOKED": return canAllow && !canRevoke
        case "ALLOWED": return !canAllow && canRevoke
        case "CHANGED": return canAllow && canRevoke
        case "UNAVAILABLE": return !canAllow
        default: return false
        }
    }

    func change(user: Int64, family: Int64, allow: Bool) -> AiConsentChange? {
        guard user > 0, family > 0, valid, (allow ? canAllow : canRevoke) else { return nil }
        return AiConsentChange(userId: user, familyId: family, feature: feature, fallback: fallback,
                               action: allow ? "ALLOW" : "REVOKE", revision: revision)
    }
}

struct AiConsentChange: Encodable {
    let userId: Int64
    let familyId: Int64
    let feature: String
    let fallback: Bool
    let action: String
    let revision: String
}

@MainActor
struct AiConsentCard: View {
    @Environment(AppEnvironment.self) private var env
    let userID: Int64
    let familyID: Int64
    let generation: Int

    private struct Pending: Identifiable {
        let row: AiConsentOption
        let allow: Bool
        var id: String { row.id + (allow ? "/allow" : "/revoke") }
    }

    private struct BatchReview: Identifiable {
        let id = UUID()
        let page: AiConsentPage
    }

    @State private var reviewing: BatchReview?
    @State private var rows: [AiConsentOption]?
    @State private var loading = false
    @State private var failed = false
    @State private var pending: Pending?

    private var current: Bool {
        !env.session.isReview && env.session.sessionGeneration == generation
            && env.session.user?.id == userID && env.session.user?.familyId == familyID
            && userID > 0 && familyID > 0
    }

    private var effects: String {
        IhomyL10n.t("撤回会停止后续发送，保留历史记录，已发出的内容无法收回。",
                    "Withdrawal stops future sharing. Your history stays available. It cannot recall data already sent.")
    }

    private var batchHint: String {
        IhomyL10n.t("仅同意清单中列出的用途和模型。助手敏感上下文仍需单独授权。",
                    "Only the listed uses and models are included. Sensitive assistant context requires separate permission.")
    }

    private var batchPage: AiConsentPage? {
        guard let rows else { return nil }
        return AiConsentPage(userId: userID, familyId: familyID, options: rows)
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: IhomyL10n.t("AI 数据授权", "AI data permissions")) {
            Text(IhomyL10n.t("家庭自行配置模型。只有你同意后，ihomy 才会把相应用途的数据发往所示地址。备用模型也需授权。",
                            "Your household configures its models. ihomy shares data with the address shown only with your permission for that purpose. Backup models also require permission."))
                .font(.footnote).foregroundStyle(palette.textSecondary)
            Text(effects).font(.footnote).foregroundStyle(palette.textSecondary)
            if loading {
                ProgressView()
            } else {
                Button(rows == nil && !failed ? IhomyL10n.t("查看授权", "View permissions") : IhomyL10n.t("刷新授权", "Refresh")) {
                    Task { await load() }
                }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.brand)
                .disabled(!current)
            }
            if failed {
                Text(IhomyL10n.t("暂时无法确认授权状态，请刷新后核对。", "Permission status is unavailable. Refresh to check again."))
                    .font(.footnote).foregroundStyle(palette.warning)
            }
            if current, let page = batchPage, !page.batchRows.isEmpty {
                Button(IhomyL10n.t("同意全部（\(page.batchRows.count) 项）", "Allow all (\(page.batchRows.count))")) {
                    if current && !loading { reviewing = BatchReview(page: page) }
                }
                .buttonStyle(.bordered)
                .tint(palette.brand)
                Text(batchHint).font(.footnote).foregroundStyle(palette.textSecondary)
            }
            if let rows, current {
                if rows.isEmpty {
                    Text(IhomyL10n.t("当前家庭没有绑定外部模型。", "No external model is linked to this household."))
                        .font(.footnote).foregroundStyle(palette.textSecondary)
                }
                ForEach(rows) { row in
                    Divider()
                    option(row, palette: palette)
                }
            }
        }
        .sheet(item: $reviewing) { review in
            reviewAll(review, palette: palette)
        }
        .alert(item: $pending) { item in
            let row = item.row
            let detail = [label(row), recipient(row), IhomyL10n.t(row.data, row.dataEn), effects]
                .filter { !$0.isEmpty }.joined(separator: "\n")
            let title = item.allow ? IhomyL10n.t("同意发送给此模型？", "Allow sharing with this model?")
                                   : IhomyL10n.t("撤回此项授权？", "Withdraw this permission?")
            let submit = {
                guard current, rows?.contains(where: { $0.id == row.id && $0.revision == row.revision }) == true,
                      let decision = row.change(user: userID, family: familyID, allow: item.allow) else { return }
                Task { await load(decision) }
            }
            return Alert(title: Text(title), message: Text(verbatim: detail),
                         primaryButton: item.allow
                            ? .default(Text(IhomyL10n.t("同意发送", "Allow sharing")), action: submit)
                            : .destructive(Text(IhomyL10n.t("撤回授权", "Withdraw permission")), action: submit),
                         secondaryButton: .cancel(Text(IhomyL10n.t("取消", "Cancel"))))
        }
    }

    private func reviewAll(_ review: BatchReview, palette: ThemePalette) -> some View {
        let items = review.page.batchRows
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(batchHint).font(.subheadline)
                    if items.contains(where: { $0.status == "REVOKED" }) {
                        Text(IhomyL10n.t("这会重新授权清单中已撤回的项目。",
                                        "Previously withdrawn items on this list will be enabled again."))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.warning)
                    }
                    ForEach(items) { row in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(verbatim: label(row)).font(.subheadline.weight(.semibold))
                            Text(status(row)).font(.footnote.weight(.medium))
                            Text(verbatim: recipient(row)).font(.footnote)
                            Text(verbatim: IhomyL10n.t(row.data, row.dataEn)).font(.footnote)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(palette.backgroundSecondary.opacity(0.7),
                                    in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    Text(effects).font(.footnote).foregroundStyle(palette.textSecondary)
                }
                .foregroundStyle(palette.text)
                .padding()
            }
            .navigationTitle(IhomyL10n.t("同意以下全部用途？", "Allow all listed uses?"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(IhomyL10n.t("取消", "Cancel")) { reviewing = nil }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(IhomyL10n.t("同意全部", "Allow all")) {
                        guard reviewing?.id == review.id else { return }
                        reviewing = nil
                        guard current, !loading,
                              let body = review.page.allowAll(user: userID, family: familyID),
                              body == batchPage?.allowAll(user: userID, family: familyID) else { return }
                        Task { await load(all: body) }
                    }
                    .disabled(!current || loading)
                }
            }
        }
        .tint(palette.brand)
    }

    private func label(_ row: AiConsentOption) -> String {
        IhomyL10n.t(row.purpose, row.purposeEn) + " · "
            + (row.fallback ? IhomyL10n.t("备用模型", "Backup model") : IhomyL10n.t("主模型", "Primary model"))
    }

    private func recipient(_ row: AiConsentOption) -> String {
        [row.name, row.origin].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func status(_ row: AiConsentOption) -> String {
        switch row.status {
        case "ALLOWED": return IhomyL10n.t("已同意", "Allowed")
        case "ASK": return IhomyL10n.t("未授权", "Not authorized")
        case "REVOKED": return IhomyL10n.t("已撤回", "Withdrawn")
        case "CHANGED": return IhomyL10n.t("配置或说明已变更，请重新确认", "Configuration or disclosure changed. Review it again.")
        default: return IhomyL10n.t("当前不可用", "Currently unavailable")
        }
    }

    private func option(_ row: AiConsentOption, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: label(row)).font(.subheadline.weight(.semibold)).foregroundStyle(palette.text)
            if !recipient(row).isEmpty {
                Text(verbatim: recipient(row)).font(.footnote).foregroundStyle(palette.textSecondary)
            }
            Text(verbatim: IhomyL10n.t(row.data, row.dataEn)).font(.footnote).foregroundStyle(palette.textSecondary)
            Text(status(row)).font(.footnote.weight(.medium))
                .foregroundStyle(row.status == "ALLOWED" ? palette.green : palette.textSecondary)
            if row.canAllow {
                Button(IhomyL10n.t("同意发送", "Allow sharing")) { pending = Pending(row: row, allow: true) }
                    .foregroundStyle(palette.brand).accessibilityHint(Text(label(row)))
            }
            if row.canRevoke {
                Button(IhomyL10n.t("撤回授权", "Withdraw permission"), role: .destructive) {
                    pending = Pending(row: row, allow: false)
                }
                .accessibilityHint(Text(label(row)))
            }
        }
        .font(.subheadline)
        .fixedSize(horizontal: false, vertical: true)
    }

    private func load(_ change: AiConsentChange? = nil, all: AiConsentAll? = nil) async {
        guard current, !loading else { return }
        reviewing = nil
        pending = nil
        loading = true
        failed = false
        rows = nil
        defer { loading = false }
        do {
            if let all {
                try await env.api.postVoid("/store/ai-consent/all", body: all)
            } else if let change {
                try await env.api.postVoid("/store/ai-consent", body: change)
            }
            guard current, !Task.isCancelled else { return }
            let page: AiConsentPage = try await env.api.get("/store/ai-consent")
            guard current, !Task.isCancelled else { return }
            guard page.matches(user: userID, family: familyID) else {
                failed = true
                return
            }
            rows = page.options
        } catch {
            if current && !Task.isCancelled { failed = true }
        }
    }
}
