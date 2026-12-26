import SwiftUI

private struct OpsPairTarget: Identifiable {
    let id: Int
}

struct OpsPrivacySafetyView: View {
    @Environment(AppEnvironment.self) private var env

    let profile: OpsJSON
    let disabled: Bool
    let onAct: (_ action: String, _ target: Int?, _ note: String?) -> Void
    let onReload: () -> Void

    @State private var busy = false
    @State private var message = ""
    @State private var reason = "ABUSE"
    @State private var invite = ""
    @State private var code = ""
    @State private var appeal = ""
    @State private var pairTarget: OpsPairTarget?
    @State private var password = ""
    @State private var checked = false
    @State private var expandedMemberID: Int?
    @State private var confirm: OpsConfirm?

    private var isLocked: Bool { disabled || busy }

    private var uid: Int? {
        env.session.user?.id.map { Int($0) }
    }

    private var members: [OpsJSON] {
        profile.arr("members")
    }

    private var other: [OpsJSON] {
        members.filter { member in
            guard let uid else { return true }
            return member.int("id") != uid
        }
    }

    private var me: OpsJSON? {
        guard let uid else { return nil }
        return members.first { $0.int("id") == uid }
    }

    private var records: [OpsJSON] {
        profile.arr("cases").filter { item in
            ["OFFER", "GUARDIAN", "REPORT", "DELETION", "AGE", "APPEAL"].contains(item.strOrEmpty("kind"))
        }
    }

    private var history: [OpsJSON] {
        profile.arr("history")
    }

    private var meIsOwnerAdult: Bool {
        me?.strOrEmpty("role") == "OWNER" && me?.boolOrFalse("adult") == true
    }

    private var meIsAdult: Bool {
        me?.boolOrFalse("adult") == true
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !message.isEmpty {
                OpsNotice(text: message, style: .warning)
            }
            if meIsOwnerAdult {
                inviteSection
            }
            if !other.isEmpty {
                membersSection
            }
            if !records.isEmpty || !history.isEmpty {
                casesSection
            }
        }
        .sheet(item: $pairTarget, onDismiss: { selectPair(nil) }) { target in
            pairSheet(target)
        }
        .opsConfirmAlert($confirm)
    }

    private var inviteSection: some View {
        let palette = env.theme.palette
        return OpsCardBox(title: "邀请家人") {
            VStack(alignment: .leading, spacing: 8) {
                Text(OpsStoreText.restrictedInvite)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 8) {
                    OpsActionButton(title: "成年成员", disabled: isLocked) {
                        Task {
                            await run {
                                let value: String = try await env.api.post("/store/invite/MEMBER", body: EmptyBody())
                                invite = value
                            }
                        }
                    }
                    OpsActionButton(title: "未成年成员", disabled: isLocked) {
                        Task {
                            await run {
                                let value: String = try await env.api.post("/store/invite/CHILD", body: EmptyBody())
                                invite = value
                            }
                        }
                    }
                }
                if !invite.isEmpty {
                    HStack(alignment: .center, spacing: 8) {
                        Text(invite)
                            .font(.footnote.weight(.semibold).monospaced())
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                        Text("仅限本人使用，24 小时有效")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
    }

    private var membersSection: some View {
        let palette = env.theme.palette
        return OpsCardBox(title: "成员与举报") {
            VStack(alignment: .leading, spacing: 8) {
                Text(OpsStoreText.scope)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                ForEach(Array(other.enumerated()), id: \.offset) { index, member in
                    let memberID = member.int("id") ?? 0
                    if index > 0 {
                        Divider().overlay(palette.border.opacity(0.5))
                    }
                    let expanded = expandedMemberID == memberID
                    Button {
                        toggleMember(memberID)
                    } label: {
                        HStack(spacing: 6) {
                            HStack(alignment: .firstTextBaseline, spacing: 6) {
                                Text(member.strOrEmpty("nickname").isEmpty ? "成员 #\(memberID)" : member.strOrEmpty("nickname"))
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                Text("#\(memberID)")
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(palette.textTertiary)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: expanded ? "chevron.up" : "chevron.down")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                        .padding(.vertical, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    if expanded {
                        memberActions(member, palette: palette)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func memberActions(_ member: OpsJSON, palette: ThemePalette) -> some View {
        let memberID = member.int("id") ?? 0
        let blocked = find("BLOCK", subject: memberID, state: "ACTIVE")
        let guardianPending = find("GUARDIAN", subject: memberID, state: "APPROVED") || find("GUARDIAN", subject: memberID, state: "PENDING")
        let reportPending = find("REPORT", subject: memberID, state: "PENDING")
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                if blocked {
                    OpsActionButton(title: "解除屏蔽", disabled: isLocked) {
                        askAct("UNBLOCK", target: memberID)
                    }
                } else {
                    OpsActionButton(title: "屏蔽", disabled: isLocked) {
                        askAct("BLOCK", target: memberID)
                    }
                }
                if meIsOwnerAdult && member.boolOrFalse("adult") && member.strOrEmpty("role") == "MEMBER" {
                    OpsActionButton(title: "邀请接任", disabled: isLocked) {
                        askAct("OFFER", target: memberID)
                    }
                }
                if meIsAdult && member.boolOrFalse("minor") {
                    if guardianPending {
                        OpsActionButton(title: "撤回监护同意", disabled: isLocked) {
                            askAct("RETRACT", target: memberID)
                        }
                    } else {
                        OpsActionButton(title: "当面配对", primary: true, disabled: isLocked) {
                            selectPair(memberID)
                        }
                    }
                }
            }
            HStack(spacing: 6) {
                OpsChoiceField(
                    label: "",
                    value: Binding(get: { reason }, set: { reason = $0 }),
                    options: [
                        ("骚扰", "ABUSE"),
                        ("泄露隐私", "PRIVACY"),
                        ("危险内容", "HARM"),
                        ("垃圾信息", "SPAM")
                    ],
                    placeholder: "举报原因"
                )
                .frame(maxWidth: 150)
                .disabled(isLocked)
                .opacity(isLocked ? 0.55 : 1)
                OpsActionButton(
                    title: "举报",
                    systemImage: "exclamationmark.bubble",
                    destructive: true,
                    disabled: isLocked || reportPending
                ) {
                    askAct("REPORT", target: memberID, note: reason)
                }
            }
        }
        .padding(.bottom, 2)
    }

    private var casesSection: some View {
        let palette = env.theme.palette
        return OpsCardBox(title: "申请记录") {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(Array(records.enumerated()), id: \.offset) { index, item in
                    recordRow(item, palette: palette)
                    if index < records.count - 1 || !history.isEmpty {
                        Divider().overlay(palette.border.opacity(0.5))
                    }
                }
                ForEach(Array(history.enumerated()), id: \.offset) { index, item in
                    historyRow(item, palette: palette)
                    if index < history.count - 1 {
                        Divider().overlay(palette.border.opacity(0.5))
                    }
                }
            }
        }
    }

    private func recordRow(_ item: OpsJSON, palette: ThemePalette) -> some View {
        let id = item.int("id") ?? 0
        let kind = item.strOrEmpty("kind")
        let state = item.strOrEmpty("state")
        let actor = item.int("actorId") ?? 0
        let subject = item.int("subjectId") ?? 0
        let otherID = (uid != nil && actor == uid) ? subject : actor
        let nickname = other.first { $0.int("id") == otherID }?.strOrEmpty("nickname") ?? ""
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(OpsStoreText.kind(kind)) · #\(id)")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                        .multilineTextAlignment(.leading)
                    if !nickname.isEmpty {
                        Text(nickname)
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer(minLength: 4)
                TagChip(text: OpsStoreText.state(state), tint: palette.textSecondary)
            }
            if kind == "OFFER" && (state == "PENDING" || state == "ACCEPTED") {
                HStack(spacing: 6) {
                    if let uid, actor == uid {
                        OpsActionButton(title: "撤回接任邀请", disabled: isLocked) {
                            askAct("CANCEL")
                        }
                    } else if state == "PENDING" {
                        OpsActionButton(title: "拒绝", disabled: isLocked) {
                            askAct("DECLINE", target: id)
                        }
                        OpsActionButton(title: "同意接任", primary: true, disabled: isLocked) {
                            askAct("ACCEPT", target: id)
                        }
                    }
                }
            }
        }
    }

    private func historyRow(_ item: OpsJSON, palette: ThemePalette) -> some View {
        let reference = item.str("reference") ?? ""
        let kind = item.strOrEmpty("kind")
        let state = item.strOrEmpty("state")
        let note = item.strOrEmpty("note")
        let appealed = records.contains { record in
            record.strOrEmpty("kind") == "APPEAL" && record.strOrEmpty("note").hasPrefix(reference + " ")
        }
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 8) {
                Text("\(OpsStoreText.kind(kind)) · #\(reference)")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 4)
                TagChip(text: OpsStoreText.state(state), tint: palette.textSecondary)
            }
            if !note.isEmpty {
                Text(note)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if kind == "NOTICE" && state == "SUSPENDED" && !appealed {
                appealForm(reference, palette: palette)
            }
        }
    }

    private func appealForm(_ reference: String, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .topLeading) {
                if appeal.isEmpty {
                    Text(OpsStoreText.reasonPlaceholder)
                        .font(.footnote)
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 8)
                        .padding(.leading, 5)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $appeal)
                    .font(.footnote)
                    .foregroundStyle(palette.text)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: 76)
                    .padding(4)
            }
            .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            .onChange(of: appeal) { _, newValue in
                if newValue.count > 180 { appeal = String(newValue.prefix(180)) }
            }
            HStack {
                Spacer()
                Text("\(appeal.count)/180")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(palette.textTertiary)
            }
            HStack {
                Spacer()
                OpsActionButton(
                    title: "提交申诉",
                    primary: true,
                    disabled: isLocked || appeal.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ) {
                    Task {
                        await run {
                            try await submitAppeal(reference)
                        }
                    }
                }
            }
        }
    }

    private func pairSheet(_ target: OpsPairTarget) -> some View {
        let palette = env.theme.palette
        let member = other.first { $0.int("id") == target.id }
        let nickname = member?.strOrEmpty("nickname") ?? ""
        return OpsDetailSheet(title: "当面配对", closeDisabled: busy) {
            VStack(alignment: .leading, spacing: 12) {
                if !nickname.isEmpty {
                    Text(nickname)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                }
                Text(OpsStoreText.minorTerms)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                TextField("8 位配对码", text: $code)
                    .keyboardType(.numberPad)
                    .font(.footnote.monospacedDigit())
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    .onChange(of: code) { _, value in
                        code = String(value.filter(\.isNumber).prefix(8))
                    }
                SecureField("再次输入密码", text: $password)
                    .textContentType(.password)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .font(.footnote)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                OpsPrivacyCheckRow(title: OpsStoreText.guardianConsent, isOn: $checked, disabled: busy)
                if !message.isEmpty {
                    OpsNotice(text: message, style: .warning)
                }
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    OpsActionButton(title: "取消", disabled: busy) {
                        selectPair(nil)
                    }
                    OpsActionButton(
                        title: busy ? "提交中…" : "当面配对",
                        primary: true,
                        disabled: busy || !checked || password.isEmpty || code.count != 8
                    ) {
                        Task {
                            await run {
                                try await confirmPair(target)
                            }
                        }
                    }
                }
            }
        }
        .interactiveDismissDisabled(busy)
    }

    @MainActor
    private func run(_ operation: @MainActor () async throws -> Void) async {
        if busy { return }
        busy = true
        message = ""
        do {
            try await operation()
        } catch is CancellationError {
            password = ""
            busy = false
            return
        } catch {
            message = OpsStoreText.retry
        }
        password = ""
        busy = false
    }

    private func find(_ kind: String, subject: Int, state: String) -> Bool {
        guard let uid else { return false }
        return profile.arr("cases").contains { item in
            item.strOrEmpty("kind") == kind
                && item.int("actorId") == uid
                && item.int("subjectId") == subject
                && item.strOrEmpty("state") == state
        }
    }

    private func toggleMember(_ id: Int) {
        expandedMemberID = expandedMemberID == id ? nil : id
        selectPair(nil)
        reason = "ABUSE"
    }

    private func askAct(_ action: String, target: Int? = nil, note: String? = nil) {
        confirm = OpsConfirm(
            title: OpsStoreText.action(action),
            message: "确认此操作？",
            actionTitle: "确认",
            destructive: false
        ) {
            onAct(action, target, note)
        }
    }

    private func selectPair(_ id: Int?) {
        pairTarget = id.map(OpsPairTarget.init)
        code = ""
        password = ""
        checked = false
    }

    @MainActor
    private func confirmPair(_ target: OpsPairTarget) async throws {
        guard checked else { return }
        let version = profile.strOrEmpty("version")
        let body: OpsJSON = .object([
            "child": .number(Double(target.id)),
            "password": .string(password),
            "version": .string(version),
            "code": .string(code)
        ])
        try await OpsAPI(env: env).postVoid("/store/pair", body: body)
        selectPair(nil)
        onReload()
    }

    @MainActor
    private func submitAppeal(_ reference: String) async throws {
        let value = appeal.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        try await OpsAPI(env: env).postVoid("/store/appeal", body: .object([
            "report": .string(reference),
            "reason": .string(value)
        ]))
        appeal = ""
        onReload()
    }
}
