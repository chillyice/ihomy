import SwiftUI

enum AiConsentBatch: String {
    case allow = "/store/ai-consent/all"
    case revoke = "/store/ai-consent/revoke-all"
}

struct AiConsentPage: Decodable {
    let userId: Int64
    let familyId: Int64
    let options: [AiConsentOption]

    func matches(user: Int64, family: Int64) -> Bool {
        user > 0 && family > 0 && userId == user && familyId == family
            && options.allSatisfy(\.valid) && Set(options.map(\.id)).count == options.count
    }

    func batchRows(_ action: AiConsentBatch) -> [AiConsentOption] {
        switch action {
        case .allow:
            return options.filter { $0.batchable == true && $0.canAllow && $0.feature != "ASSISTANT_CONTEXT" }
        case .revoke:
            return options.filter(\.canRevoke)
        }
    }

    func batch(_ action: AiConsentBatch, user: Int64, family: Int64) -> AiConsentAll? {
        guard matches(user: user, family: family) else { return nil }
        let entries = batchRows(action).map { AiConsentAll.Entry(feature: $0.feature, fallback: $0.fallback, revision: $0.revision) }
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
        let action: AiConsentBatch
    }

    @State private var reviewing: BatchReview?
    @State private var rows: [AiConsentOption]?
    @State private var loading = false
    @State private var failed = false
    @State private var showGuide = false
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

    private func guide(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(IhomyL10n.t("家庭自行配置模型。只有你同意后，ihomy 才会把相应用途的数据发往所示地址。备用模型也需授权。",
                            "Your household configures its models. ihomy shares data with the address shown only with your permission for that purpose. Backup models also require permission."))
            Text(effects)
        }
        .font(.footnote)
        .foregroundStyle(palette.textSecondary)
        .fixedSize(horizontal: false, vertical: true)
    }

    private var batchPage: AiConsentPage? {
        guard let rows else { return nil }
        return AiConsentPage(userId: userID, familyId: familyID, options: rows)
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: IhomyL10n.t("AI 数据授权", "AI data permissions")) {
            HStack {
                Button {
                    showGuide.toggle()
                } label: {
                    Label(showGuide ? IhomyL10n.t("收起说明", "Hide info") : IhomyL10n.t("授权说明", "About"),
                          systemImage: showGuide ? "chevron.down" : "info.circle")
                        .font(.subheadline)
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer()
                if loading {
                    ProgressView()
                } else {
                    Button(rows == nil && !failed ? IhomyL10n.t("查看授权", "View permissions") : IhomyL10n.t("刷新", "Refresh")) {
                        Task { await load() }
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.brand)
                    .disabled(!current)
                }
            }
            if showGuide { guide(palette) }
            if failed {
                Text(IhomyL10n.t("暂时无法确认授权状态，请刷新后核对。", "Permission status is unavailable. Refresh to check again."))
                    .font(.footnote).foregroundStyle(palette.warning)
            }
            if current, let page = batchPage {
                let allows = page.batchRows(.allow).count
                let revokes = page.batchRows(.revoke).count
                if allows > 0 || revokes > 0 {
                    HStack(spacing: 8) {
                        Button {
                            if current && !loading && allows > 0 { reviewing = BatchReview(page: page, action: .allow) }
                        } label: {
                            Text(IhomyL10n.t("同意全部 (\(allows))", "Allow all (\(allows))"))
                                .frame(maxWidth: .infinity, minHeight: 32)
                        }
                        .tint(palette.brand)
                        .disabled(loading || allows == 0)
                        Button(role: .destructive) {
                            if current && !loading && revokes > 0 { reviewing = BatchReview(page: page, action: .revoke) }
                        } label: {
                            Text(IhomyL10n.t("全部撤回 (\(revokes))", "Withdraw all (\(revokes))"))
                                .frame(maxWidth: .infinity, minHeight: 32)
                        }
                        .tint(palette.danger)
                        .disabled(loading || revokes == 0)
                    }
                    .buttonStyle(.bordered)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                }
            }
            if let rows, current {
                if rows.isEmpty {
                    Text(IhomyL10n.t("当前家庭没有绑定外部模型。", "No external model is linked to this household."))
                        .font(.footnote).foregroundStyle(palette.textSecondary)
                }
                VStack(spacing: 0) {
                    ForEach(rows) { row in
                        Divider()
                        option(row, palette: palette)
                    }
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
        let items = review.page.batchRows(review.action)
        let withdraw = review.action == .revoke
        let title = withdraw ? IhomyL10n.t("撤回以下全部授权？", "Withdraw all listed permissions?")
            : IhomyL10n.t("同意以下全部用途？", "Allow all listed uses?")
        let confirm = withdraw ? IhomyL10n.t("确认撤回", "Withdraw") : IhomyL10n.t("同意全部", "Allow all")
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if withdraw {
                        Text(effects)
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.bottom, 12)
                    } else {
                        DisclosureGroup {
                            guide(palette).padding(.bottom, 12)
                        } label: {
                            Text(IhomyL10n.t("助手敏感上下文需单独授权", "Sensitive context requires separate permission"))
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .frame(minHeight: 44)
                        }
                        if items.contains(where: { $0.status == "REVOKED" }) {
                            Text(IhomyL10n.t("已撤回项将重新授权。", "Withdrawn items will be enabled again."))
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(palette.warning)
                                .padding(.bottom, 10)
                        }
                    }
                    ForEach(items) { row in
                        Divider()
                        option(row, palette: palette, inReview: true)
                    }
                }
                .foregroundStyle(palette.text)
                .padding()
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(IhomyL10n.t("取消", "Cancel")) { reviewing = nil }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(confirm, role: withdraw ? .destructive : nil) {
                        guard reviewing?.id == review.id else { return }
                        reviewing = nil
                        guard current, !loading,
                              let body = review.page.batch(review.action, user: userID, family: familyID),
                              body == batchPage?.batch(review.action, user: userID, family: familyID) else { return }
                        Task { await load(all: (review.action, body)) }
                    }
                    .tint(withdraw ? palette.danger : palette.brand)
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

    private func shortStatus(_ row: AiConsentOption) -> String {
        switch row.status {
        case "ASK": return IhomyL10n.t("未授权", "Pending")
        case "CHANGED": return IhomyL10n.t("已变更", "Changed")
        case "UNAVAILABLE": return IhomyL10n.t("不可用", "Unavailable")
        default: return status(row)
        }
    }

    private func option(_ row: AiConsentOption, palette: ThemePalette, inReview: Bool = false) -> some View {
        DisclosureGroup {
            VStack(alignment: .leading, spacing: 8) {
                Text(verbatim: label(row)).fontWeight(.medium)
                if !recipient(row).isEmpty {
                    Text(verbatim: recipient(row))
                }
                Text(verbatim: IhomyL10n.t(row.data, row.dataEn))
                if row.status == "CHANGED" { Text(status(row)) }
                if !inReview {
                    if row.canAllow {
                        Button(IhomyL10n.t("同意发送", "Allow sharing")) { pending = Pending(row: row, allow: true) }
                            .foregroundStyle(palette.brand).font(.subheadline).frame(minHeight: 44).accessibilityHint(Text(label(row)))
                    }
                    if row.canRevoke {
                        Button(IhomyL10n.t("撤回授权", "Withdraw permission"), role: .destructive) {
                            pending = Pending(row: row, allow: false)
                        }
                        .font(.subheadline).frame(minHeight: 44).accessibilityHint(Text(label(row)))
                    }
                }
            }
            .font(.footnote)
            .foregroundStyle(palette.textSecondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.bottom, 12)
        } label: {
            HStack(spacing: 6) {
                Text(verbatim: IhomyL10n.t(row.purpose, row.purposeEn))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text(row.fallback ? IhomyL10n.t("备用", "Backup") : IhomyL10n.t("主用", "Main"))
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 5).padding(.vertical, 2)
                    .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 4))
                    .layoutPriority(1)
                Text(shortStatus(row))
                    .font(.caption)
                    .foregroundStyle(row.status == "ALLOWED" ? palette.green : palette.textSecondary)
                    .layoutPriority(1)
            }
            .lineLimit(1)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: label(row) + " · " + status(row)))
        }
        .tint(palette.brand)
    }

    private func load(_ change: AiConsentChange? = nil,
                      all: (action: AiConsentBatch, body: AiConsentAll)? = nil) async {
        guard current, !loading else { return }
        reviewing = nil
        pending = nil
        loading = true
        failed = false
        rows = nil
        defer { loading = false }
        do {
            if let all {
                try await env.api.postVoid(all.action.rawValue, body: all.body)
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
