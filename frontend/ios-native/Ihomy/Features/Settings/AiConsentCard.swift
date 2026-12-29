import SwiftUI

struct AiConsentPage: Decodable {
    let userId: Int64
    let familyId: Int64
    let options: [AiConsentOption]

    func matches(user: Int64, family: Int64) -> Bool {
        user > 0 && family > 0 && userId == user && familyId == family
            && options.allSatisfy(\.valid) && Set(options.map(\.id)).count == options.count
    }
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

    private func load(_ change: AiConsentChange? = nil) async {
        guard current, !loading else { return }
        loading = true
        failed = false
        rows = nil
        defer { loading = false }
        do {
            if let change {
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
