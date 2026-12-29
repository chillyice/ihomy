import SwiftUI

// MARK: - 账号与数据模型(保留原有公开模型名并扩充)

struct StorePlanEntry: Decodable, Identifiable {
    let family: Int64
    let outcome: String
    let next: Int64?

    var id: Int64 { family }

    var outcomeLabel: String {
        switch outcome {
        case "LEAVE": return "退出家庭"
        case "CLOSE": return "家庭关闭"
        case "FREEZE": return "家庭保留但无人管理"
        case "TRANSFER": return "家长移交给下一位成员"
        default: return outcome
        }
    }
}

struct StorePreview: Decodable {
    var reviewDisposable: Bool? = nil
    let version: String
    let plan: [StorePlanEntry]
    let photos: Int?
}

struct StoreDeletionRequest: Encodable {
    let password: String
    let version: String
    let receipt: String
}

struct StoreSecretRequest: Encodable {
    let password: String
}

struct ReceiptQueryRequest: Encodable {
    let receipt: String
}

struct AgreementSection: Decodable {
    let title: String
    let paragraphs: [String]?
    let retention: String?
}

struct AgreementDocument: Decodable {
    let version: String?
    let edition: String?
    let sections: [String: [AgreementSection]]?
}

struct StorePolicy: Decodable {
    let version: String?
    let dedicated: Bool?
    let region: String?
    let backupDays: Int?
    let agreement: AgreementDocument?
}

struct AgreementResponse: Decodable {
    let userId: Int64?
    let accepted: Bool?
    let policy: StorePolicy?
}

struct AgreementAcceptRequest: Encodable {
    let accepted: Bool
    let version: String
}

struct StoreFamilyRef: Decodable, Identifiable {
    let familyId: Int64?
    let name: String?
    var id: Int64 { familyId ?? 0 }
    enum CodingKeys: String, CodingKey { case familyId = "id", name }
}

struct StoreMember: Decodable, Identifiable {
    let memberId: Int64?
    let nickname: String?
    let role: String?
    let adult: Bool?
    let minor: Bool?

    var id: Int64 { memberId ?? 0 }
    var displayName: String {
        if let nickname, !nickname.isEmpty { return nickname }
        return "成员 #\(id)"
    }
    var roleLabel: String {
        switch role {
        case "OWNER": return "家长"
        case "CHILD": return "孩子"
        case "GUEST": return "访客"
        default: return "成员"
        }
    }

    enum CodingKeys: String, CodingKey {
        case memberId = "id", nickname, role, adult, minor
    }
}

struct StoreProfileCase: Decodable {
    let rawId: Int64?
    let kind: String?
    let state: String?
    let actorId: Int64?
    let subjectId: Int64?
    let note: String?

    var id: Int64 { rawId ?? 0 }

    enum CodingKeys: String, CodingKey {
        case rawId = "id", kind, state, actorId, subjectId, note
    }
}

struct StoreHistoryRecord: Decodable {
    let rawId: Int64?
    let kind: String?
    let state: String?
    let reference: SettingsJSONValue?
    let note: String?

    var id: Int64 { rawId ?? 0 }
    var referenceText: String { reference?.stringValue ?? "" }

    enum CodingKeys: String, CodingKey {
        case rawId = "id", kind, state, reference, note
    }
}

struct StoreProfile: Decodable {
    let version: String?
    let userId: Int64?
    let familyId: Int64?
    let open: Bool?
    let suspended: Bool?
    let member: Bool?
    let consent: Bool?
    let verified: Bool?
    let minor: Bool?
    let hasReviewer: Bool?
    let canQueueDeletion: Bool?
    let families: [StoreFamilyRef]?
    let members: [StoreMember]?
    let cases: [StoreProfileCase]?
    let history: [StoreHistoryRecord]?
}

struct StoreActionRequest: Encodable {
    let action: String
    let target: Int64?
    let note: String?
    let password: String?
}

struct StorePairRequest: Encodable {
    let child: Int64
    let password: String
    let version: String
    let code: String
}

struct StoreAppealRequest: Encodable {
    let report: String
    let reason: String
}

// MARK: - 独立路由入口

/// 账号隐私与数据(App Store 5.1.1(v) 账号注销 / 数据导出 / 隐私协议 / 安全守护)。
struct StoreAccountView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            StoreAccountContent()
                .id(env.session.familyScopeKey)
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 32)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("隐私与数据")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// 设置面板内嵌的账号隐私与数据内容(协议、安全守护、导出、注销、回执)。
struct StoreAccountContent: View {
    @Environment(AppEnvironment.self) private var env

    private let receipts = PrivacyReceiptStore()
    @State private var ticketKey: String?
    @State private var loadRevision = 0

    @State private var policy: StorePolicy?
    @State private var agreement: AgreementResponse?
    @State private var profile: StoreProfile?
    @State private var preview: StorePreview?
    @State private var loading = false
    @State private var busy = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var agreed = false
    @State private var pairingCode = ""
    @State private var inviteCode = ""
    @State private var reportReason = "ABUSE"
    @State private var expandedMemberId: Int64?
    @State private var pairTarget: StoreMember?
    @State private var pairCode = ""
    @State private var pairPassword = ""
    @State private var pairChecked = false
    @State private var appealText = ""
    @State private var appealTarget: StoreHistoryRecord?

    @State private var exportPassword = ""
    @State private var deletePassword = ""
    @State private var ticket = ""
    @State private var receiptStatus: String?
    @State private var exportURL: URL?
    @State private var showAgreement = false
    @State private var confirmDelete = false

    static func matchesScope(policy: StorePolicy, profile: StoreProfile, userID: Int64, familyID: Int64?) -> Bool {
        policy.version == OpsStoreText.policyVersion && policy.dedicated == false &&
            profile.version == policy.version && profile.userId == userID && profile.familyId == (familyID ?? 0)
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await load() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            if loading && policy == nil && profile == nil {
                LoadingBlock()
            } else {
                if policy != nil && profile != nil {
                    Group {
                        agreementCard(palette: palette)
                        if !env.session.isReview, let profile, profile.member == true, profile.suspended != true,
                           let userID = profile.userId, let familyID = profile.familyId, familyID > 0,
                           userID == env.session.user?.id, familyID == env.session.user?.familyId {
                            AiConsentCard(userID: userID, familyID: familyID, generation: env.session.sessionGeneration)
                                .id(env.session.familyScopeKey + "/" + String(env.session.sessionGeneration))
                        }
                        protectionCard(palette: palette)
                        safetyCard(palette: palette)
                        exportCard(palette: palette)
                        deletionCard(palette: palette)
                    }
                    .disabled(loading || busy)
                }
                receiptCard(palette: palette)
            }
        }
        .task(id: env.session.familyScopeKey) {
            ticketKey = (env.session.user?.id).map { receipts.key(for: $0) }
            ticket = receipts.read(ticketKey)
            await load()
        }
        .task(id: pairingCode) {
            guard !pairingCode.isEmpty else { return }
            try? await Task.sleep(nanoseconds: 600_000_000_000)
            if !Task.isCancelled { pairingCode = "" }
        }
        .onDisappear {
            if let exportURL { try? FileManager.default.removeItem(at: exportURL) }
            exportURL = nil
            exportPassword = ""
            deletePassword = ""
        }
        .refreshable { await load() }
        .sheet(isPresented: $showAgreement) {
            AgreementSheet(response: agreement ?? AgreementResponse(userId: nil, accepted: nil, policy: policy))
        }
        .sheet(item: $pairTarget, onDismiss: {
            pairPassword = ""
            pairCode = ""
            pairChecked = false
        }) { member in
            pairSheet(member)
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .confirmationDialog("确认申请注销账号？审核前可以撤回，批准后账号与相关个人数据将永久删除。", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("申请注销账号", role: .destructive) { Task { await requestDeletion() } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 协议

    private func agreementCard(palette: ThemePalette) -> some View {
        let doc = agreement?.policy?.agreement ?? policy?.agreement
        let accepted = agreement?.accepted == true
        return SettingsSectionCard(title: "隐私协议") {
            HStack(spacing: 8) {
                TagChip(text: accepted ? "已同意" : "待同意", tint: accepted ? palette.green : palette.warning)
                if let doc {
                    Text("版本:\(doc.edition ?? doc.version ?? "—")")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 0)
                Button("刷新") { Task { await load() } }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.brand)
            }
            Text("ihomy 的个人信息处理规则、数据留存与注销说明。")
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
            HStack(spacing: 10) {
                if doc != nil {
                    SettingsInlineButton(title: "查看协议", icon: "doc.text") { showAgreement = true }
                }
                if !accepted, doc?.version != nil {
                    SettingsInlineButton(title: "阅读并确认协议", icon: "checkmark.seal") {
                        env.session.accountGate.report(.business(code: 40322, message: "请先确认最新隐私协议"))
                    }
                }
            }
        }
    }

    // MARK: - 安全守护

    @ViewBuilder
    private func protectionCard(palette: ThemePalette) -> some View {
        if let profile {
            let currentFamily = (profile.families ?? []).first { $0.id == (profile.familyId ?? 0) }
            let pendingAge = (profile.cases ?? []).contains { $0.kind == "AGE" && $0.state == "PENDING" }
            let restricted = (profile.suspended == true) || (profile.minor == true && profile.open != true)
            SettingsSectionCard(title: "安全守护", trailing: profile.open == true ? "已开启" : nil) {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(currentFamily?.name ?? env.session.user?.displayName ?? "当前账号")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                        if let nickname = env.session.user?.nickname, !nickname.isEmpty {
                            Text(nickname)
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                    Spacer(minLength: 8)
                    if (profile.families ?? []).count > 1 {
                        Menu {
                            ForEach(profile.families ?? []) { family in
                                Button(family.name ?? "家庭 #\(family.id)") {
                                    Task { await switchHousehold(family.id) }
                                }
                            }
                        } label: {
                            Label("切换家庭", systemImage: "arrow.left.arrow.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                    if profile.open == true {
                        TagChip(text: "守护中", tint: palette.green)
                    }
                }
                if profile.suspended == true {
                    SettingsInfoBanner(text: "账号当前处于暂停状态,请查看下方记录或联系家长/审核人员。")
                } else if profile.member == true && profile.consent != true {
                    Text("为保护家庭中的未成年成员,需先开启账号安全守护并同意家庭守护协议。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                    Toggle(isOn: $agreed) {
                        Text("我已阅读并同意家庭守护协议")
                            .font(.footnote)
                            .foregroundStyle(palette.text)
                    }
                    .tint(palette.brand)
                    SettingsActionButton(title: "开启安全守护", disabled: !agreed || busy) {
                        Task { await act("CONSENT", target: nil, note: profile.version) }
                    }
                } else if profile.member == true && profile.verified != true {
                    Text(pendingAge ? "年龄分组审核中,请等待家长或审核人员处理。" : "请确认你的年龄分组,以便应用相应的保护策略。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                    if !pendingAge {
                        HStack(spacing: 10) {
                            SettingsActionButton(title: "我是成年人", disabled: busy) {
                                Task { await act("AGE", target: nil, note: "ADULT") }
                            }
                            SettingsActionButton(title: "我是未成年人", disabled: busy) {
                                Task { await act("AGE", target: nil, note: "MINOR") }
                            }
                        }
                    }
                } else if profile.minor == true && profile.open != true {
                    Text("请在家长设备上进入「家长配对」并输入下方 8 位配对码,由家人完成配对。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                    HStack(spacing: 12) {
                        if !pairingCode.isEmpty {
                            Text(pairingCode)
                                .font(.system(size: 24, weight: .bold, design: .monospaced))
                                .foregroundStyle(palette.text)
                                .textSelection(.enabled)
                        }
                        SettingsInlineButton(title: "生成配对码", icon: "number") {
                            Task { await issuePairingCode() }
                        }
                    }
                }
                if restricted || profile.consent == true {
                    HStack(spacing: 10) {
                        if profile.consent == true {
                            SettingsInlineButton(title: "撤销安全守护", icon: "xmark.shield", destructive: true) {
                                Task { await act("REVOKE", target: nil, note: nil) }
                            }
                        }
                        if restricted {
                            SettingsInlineButton(title: "退出登录", icon: "rectangle.portrait.and.arrow.right", destructive: true) {
                                Task { await env.signOut() }
                            }
                        }
                    }
                }
            }
        }
    }

    // MARK: - 安全守护(成员、举报、配对、申诉)

    @ViewBuilder
    private func safetyCard(palette: ThemePalette) -> some View {
        if let profile {
            let me = (profile.members ?? []).first { $0.id == env.session.user?.id }
            let others = (profile.members ?? []).filter { $0.id != env.session.user?.id }
            let cases = (profile.cases ?? []).filter { ["OFFER", "GUARDIAN", "REPORT", "DELETION", "AGE", "APPEAL"].contains($0.kind ?? "") }

            if me?.role == "OWNER" && me?.adult == true {
                SettingsSectionCard(title: "邀请成员") {
                    Text("家长可生成仅使用一次的成员/孩子邀请码,用于受限家庭的安全加入。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                    HStack(spacing: 10) {
                        SettingsInlineButton(title: "成员邀请", icon: "person.badge.plus") {
                            Task { await createInvite(role: "MEMBER") }
                        }
                        SettingsInlineButton(title: "孩子邀请", icon: "figure.child") {
                            Task { await createInvite(role: "CHILD") }
                        }
                    }
                    if !inviteCode.isEmpty {
                        HStack(spacing: 8) {
                            Text(inviteCode)
                                .font(.system(size: 16, weight: .bold, design: .monospaced))
                                .foregroundStyle(palette.text)
                                .textSelection(.enabled)
                            Spacer()
                            SettingsInlineButton(title: "复制", icon: "doc.on.doc") {
                                if SettingsPasteboard.copy(inviteCode) { infoMessage = "邀请码已复制" }
                            }
                        }
                        SettingsTipText(text: "邀请码仅可使用一次,请通过可信方式发送给对方。")
                    }
                }
            }

            let previous = Set((profile.cases ?? []).compactMap { item -> Int64? in
                guard item.actorId == profile.userId, item.state == "ACTIVE",
                      CommunicationChoices.kinds.contains(item.kind ?? ""), let peer = item.subjectId,
                      !others.contains(where: { $0.id == peer }) else { return nil }
                return peer
            })
            if !previous.isEmpty {
                SettingsSectionCard(title: "通信保护") {
                    ForEach(previous.sorted(), id: \.self) { peer in
                        CommunicationChoices(profile: profile, peer: peer, restoreOnly: true) { kind, note in
                            Task { await act(kind, target: peer, note: note) }
                        }.disabled(busy)
                    }
                }
            }
            if !others.isEmpty {
                SettingsSectionCard(title: "家庭成员") {
                    SettingsTipText(text: "屏蔽只在当前家庭的日程、任务列表和相册中隐藏相关内容，不拦截私聊和来电。举报会提交给系统审核人，不会自动屏蔽。也可在这里移交家长或进行监护配对。")
                    ForEach(others) { member in
                        VStack(alignment: .leading, spacing: 8) {
                            Button {
                                withAnimation(.easeOut(duration: 0.16)) {
                                    expandedMemberId = expandedMemberId == member.id ? nil : member.id
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(member.displayName)
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundStyle(palette.text)
                                        Text("\(member.roleLabel) · #\(member.id)")
                                            .font(.caption)
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    Spacer()
                                    Image(systemName: expandedMemberId == member.id ? "chevron.up" : "chevron.down")
                                        .font(.caption)
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            if expandedMemberId == member.id {
                                CommunicationChoices(profile: profile, peer: member.id) { kind, note in
                                    Task { await act(kind, target: member.id, note: note) }
                                }.disabled(busy)
                                memberActions(member, me: me, palette: palette)
                            }
                            if member.id != others.last?.id {
                                Rectangle().fill(palette.line).frame(height: 1)
                            }
                        }
                    }
                }
            }

            if !cases.isEmpty || (profile.history ?? []).isEmpty == false {
                SettingsSectionCard(title: "处理记录") {
                    ForEach(Array(cases.enumerated()), id: \.offset) { _, item in
                        caseRow(item, others: others, palette: palette)
                    }
                    ForEach(Array((profile.history ?? []).enumerated()), id: \.offset) { _, history in
                        historyRow(history, cases: cases, palette: palette)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func memberActions(_ member: StoreMember, me: StoreMember?, palette: ThemePalette) -> some View {
        let blocked = hasCase("BLOCK", subject: member.id, state: "ACTIVE")
        let guardianPending = hasCase("GUARDIAN", subject: member.id, state: "APPROVED") || hasCase("GUARDIAN", subject: member.id, state: "PENDING")
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                SettingsInlineButton(title: blocked ? "解除屏蔽" : "屏蔽", icon: blocked ? "hand.raised.slash" : "hand.raised") {
                    Task { await act(blocked ? "UNBLOCK" : "BLOCK", target: member.id, note: nil) }
                }
                if me?.role == "OWNER" && me?.adult == true && member.adult == true && member.role == "MEMBER" {
                    SettingsInlineButton(title: "转让家长", icon: "crown") {
                        Task { await act("OFFER", target: member.id, note: nil) }
                    }
                }
                if me?.adult == true && member.minor == true {
                    if guardianPending {
                        SettingsInlineButton(title: "撤回监护", icon: "arrow.uturn.backward", destructive: true) {
                            Task { await act("RETRACT", target: member.id, note: nil) }
                        }
                    } else {
                        SettingsInlineButton(title: "家长配对", icon: "link") {
                            pairCode = ""
                            pairPassword = ""
                            pairChecked = false
                            pairTarget = member
                        }
                    }
                }
            }
            HStack(spacing: 8) {
                Menu {
                    ForEach(["ABUSE", "PRIVACY", "HARM", "SPAM"], id: \.self) { reason in
                        Button(reasonLabel(reason)) { reportReason = reason }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(reasonLabel(reportReason))
                        Image(systemName: "chevron.down").font(.caption2)
                    }
                    .font(.caption.weight(.medium))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                SettingsInlineButton(
                    title: "举报",
                    icon: "exclamationmark.bubble",
                    destructive: true
                ) {
                    Task { await act("REPORT", target: member.id, note: reportReason) }
                }
                .disabled(hasCase("REPORT", subject: member.id, state: "PENDING"))
                .opacity(hasCase("REPORT", subject: member.id, state: "PENDING") ? 0.45 : 1)
            }
        }
    }

    @ViewBuilder
    private func caseRow(_ item: StoreProfileCase, others: [StoreMember], palette: ThemePalette) -> some View {
        let other = others.first { $0.id == (item.actorId == env.session.user?.id ? item.subjectId : item.actorId) }
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(kindLabel(item.kind)) · #\(item.id)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if let other {
                        Text(other.displayName)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer()
                TagChip(text: stateLabel(item.state), tint: palette.textSecondary)
            }
            if item.kind == "OFFER" && ["PENDING", "ACCEPTED"].contains(item.state ?? "") {
                HStack(spacing: 8) {
                    if item.actorId == env.session.user?.id {
                        SettingsInlineButton(title: "取消", icon: "xmark") {
                            Task { await act("CANCEL", target: item.id, note: nil) }
                        }
                    } else if item.state == "PENDING" {
                        SettingsInlineButton(title: "拒绝", icon: "xmark", destructive: true) {
                            Task { await act("DECLINE", target: item.id, note: nil) }
                        }
                        SettingsInlineButton(title: "接受", icon: "checkmark") {
                            Task { await act("ACCEPT", target: item.id, note: nil) }
                        }
                    }
                }
            }
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    @ViewBuilder
    private func historyRow(_ h: StoreHistoryRecord, cases: [StoreProfileCase], palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text("\(historyKindLabel(h.kind)) · #\(h.referenceText)")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                TagChip(text: stateLabel(h.state), tint: palette.textSecondary)
            }
            if let note = h.note, !note.isEmpty {
                Text(note)
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            let appealed = cases.contains { $0.kind == "APPEAL" && ($0.note ?? "").hasPrefix(h.referenceText + " ") }
            if h.kind == "NOTICE" && h.state == "SUSPENDED" && !appealed {
                TextField("申诉理由", text: Binding(
                    get: { appealTarget?.id == h.id ? appealText : "" },
                    set: { value in
                        appealTarget = h
                        appealText = value
                    }
                ), axis: .vertical)
                .lineLimit(2...4)
                .font(.footnote)
                .ihomyField(palette: palette)
                SettingsInlineButton(title: "提交申诉", icon: "paperplane") {
                    Task { await submitAppeal(h) }
                }
                .disabled(appealTarget?.id != h.id || appealText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    private func pairSheet(_ member: StoreMember) -> some View {
        let palette = env.theme.palette
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    SettingsSectionCard(title: "家长配对") {
                        Text(member.displayName)
                            .font(.headline)
                            .foregroundStyle(palette.text)
                        Text("输入孩子设备上显示的 8 位配对码,并验证家长账号密码以建立监护关系。")
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                        TextField("8 位配对码", text: $pairCode)
                            .keyboardType(.numberPad)
                            .font(.system(.body, design: .monospaced))
                            .ihomyField(palette: palette)
                            .onChange(of: pairCode) { _, value in
                                let digits = value.filter(\.isNumber)
                                pairCode = String(digits.prefix(8))
                            }
                        SecureField("家长账号密码", text: $pairPassword)
                            .textContentType(.password)
                            .ihomyField(palette: palette)
                        Toggle(isOn: $pairChecked) {
                            Text("我确认已获得孩子及家庭的监护同意")
                                .font(.footnote)
                                .foregroundStyle(palette.text)
                        }
                        .tint(palette.brand)
                        SettingsErrorText(text: errorText)
                        SettingsActionButton(
                            title: "确认配对",
                            busy: busy,
                            disabled: !pairChecked || pairPassword.isEmpty || pairCode.count != 8
                        ) {
                            Task { await confirmPair(member) }
                        }
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("家长配对")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { pairTarget = nil }
                }
            }
        }
    }

    // MARK: - 数据导出 / 注销 / 回执

    private func exportCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "导出我的数据") {
            Text(OpsStoreText.exportHint)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            SecureField("当前登录密码", text: $exportPassword)
                .textContentType(.password)
                .font(.subheadline)
                .ihomyField(palette: palette)
            SettingsActionButton(title: "导出数据", busy: busy, disabled: exportPassword.isEmpty) {
                Task { await exportData() }
            }
            if let exportURL {
                ShareLink(item: exportURL) {
                    Label("保存 / 分享导出文件", systemImage: "square.and.arrow.up")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
            }
        }
    }

    @ViewBuilder
    private func deletionCard(palette: ThemePalette) -> some View {
        let pending = (profile?.cases ?? []).contains { $0.kind == "DELETION" && $0.state == "PENDING" }
        SettingsSectionCard(title: "注销账号") {
            Text(OpsStoreText.impact)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            if profile?.hasReviewer == false && profile?.canQueueDeletion == true {
                SettingsTipText(text: "当前没有其他可用的系统管理员。可先登记、查询或撤回，须经另一位管理员复核后才能删除。请保留回执，超过 7 天未处理请联系 chillyice@live.com，勿发送密码或回执。")
            }
            if pending {
                Text("已有待审核的注销申请，可以撤回或查询处理进度。")
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)
                SettingsInlineButton(title: "撤回注销申请", icon: "arrow.uturn.backward") {
                    Task { await act("WITHDRAW", target: nil, note: nil) }
                }
            } else if profile?.hasReviewer == false && profile?.canQueueDeletion != true {
                SettingsTipText(text: "当前没有可处理注销申请的审核人,请联系家长或运维人员。")
            } else if let preview {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(preview.plan) { entry in
                        HStack(spacing: 8) {
                            Image(systemName: "house")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                            Text(familyName(entry.family))
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(palette.text)
                            Spacer(minLength: 4)
                            Text(entry.outcomeLabel)
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    if let photos = preview.photos, photos > 0 {
                        Text("将同时清理 \(photos) 个媒体文件。")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                SecureField("当前登录密码", text: $deletePassword)
                    .textContentType(.password)
                    .font(.subheadline)
                    .ihomyField(palette: palette)
                SettingsActionButton(title: "申请注销账号", destructive: true, disabled: busy || deletePassword.isEmpty) {
                    confirmDelete = true
                }
            } else {
                SettingsActionButton(title: "查看注销影响", busy: busy) {
                    Task { await loadPreview() }
                }
            }
        }
    }

    @ViewBuilder
    private func receiptCard(palette: ThemePalette) -> some View {
        if !ticket.isEmpty {
            SettingsSectionCard(title: "注销回执") {
                Text("回执保存在这台设备上，退出登录后仍可查询。移除回执或删除应用后，可能无法再查询进度。")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                if let receiptStatus {
                    TagChip(text: AuthReceiptStatusLabels.label(receiptStatus), tint: palette.brand)
                }
                HStack(spacing: 10) {
                    SettingsInlineButton(title: "查询进度", icon: "magnifyingglass") {
                        Task { await queryReceipt() }
                    }
                    SettingsInlineButton(title: "忘记回执", icon: "trash", destructive: true) {
                        forgetReceipt()
                    }
                }
                .disabled(busy || loading)
            }
        }
    }

    // MARK: - 数据操作

    private func load() async {
        guard let userID = env.session.user?.id else { return }
        let familyID = env.session.user?.familyId
        let generation = env.session.sessionGeneration
        loadRevision += 1
        let revision = loadRevision
        loading = true
        errorText = nil
        preview = nil
        defer { if revision == loadRevision { loading = false } }
        do {
            async let consent: AgreementResponse = env.api.get("/store/agreement")
            async let account: StoreProfile = env.api.get("/store/profile")
            let (response, fetched) = try await (consent, account)
            guard !Task.isCancelled, revision == loadRevision, generation == env.session.sessionGeneration else { return }
            guard response.userId == userID, let current = response.policy,
                  Self.matchesScope(policy: current, profile: fetched, userID: userID, familyID: familyID) else {
                policy = nil
                agreement = nil
                profile = nil
                agreed = false
                pairingCode = ""
                errorText = "协议版本或当前家庭已变更，请刷新后重试。"
                return
            }
            policy = current
            agreement = response
            profile = fetched
            if fetched.open == true || fetched.suspended == true { pairingCode = "" }
        } catch {
            guard !Task.isCancelled, revision == loadRevision, generation == env.session.sessionGeneration else { return }
            errorText = OpsStoreText.pendingPolicy
        }
    }

    private func loadPreview() async {
        guard !busy, profile != nil else { return }
        let generation = env.session.sessionGeneration
        busy = true
        defer { busy = false }
        do {
            let plan: StorePreview = try await env.api.get("/store/preview")
            guard generation == env.session.sessionGeneration else { return }
            preview = plan
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func switchHousehold(_ id: Int64) async {
        guard id != profile?.familyId else { return }
        busy = true
        defer { busy = false }
        do {
            let generation = env.session.sessionGeneration
            let response: TokenResponse = try await env.api.post("/auth/family/switch", body: FamilySwitchRequest(familyId: id, setDefault: true))
            guard generation == env.session.sessionGeneration else { return }
            env.session.applySessionResponse(response)
            env.resetMobileSessionCaches()
            env.router.reset()
            env.showMobileToast("已切换家庭", style: .success)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func act(_ action: String, target: Int64?, note: String?) async {
        busy = true
        defer { busy = false }
        do {
            try await env.api.postVoid("/store/actions", body: StoreActionRequest(action: action, target: target, note: note, password: nil))
            if action == "REVOKE" {
                await env.signOut()
                return
            }
            infoMessage = "操作已提交"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createInvite(role: String) async {
        busy = true
        defer { busy = false }
        do {
            let value: String = try await env.api.post("/store/invite/\(role)", body: EmptyBody())
            inviteCode = value
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func issuePairingCode() async {
        busy = true
        defer { busy = false }
        do {
            let value: String = try await env.api.post("/store/code", body: EmptyBody())
            pairingCode = value
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func confirmPair(_ member: StoreMember) async {
        guard let version = profile?.version, !version.isEmpty else {
            errorText = "缺少策略版本,请刷新后重试"
            return
        }
        busy = true
        defer { busy = false }
        do {
            try await env.api.postVoid("/store/pair", body: StorePairRequest(child: member.id, password: pairPassword, version: version, code: pairCode))
            pairTarget = nil
            pairPassword = ""
            pairCode = ""
            infoMessage = "家长配对已提交"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func submitAppeal(_ history: StoreHistoryRecord) async {
        let reason = appealText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !reason.isEmpty else { return }
        busy = true
        defer { busy = false }
        do {
            try await env.api.postVoid("/store/appeal", body: StoreAppealRequest(report: history.referenceText, reason: reason))
            appealText = ""
            appealTarget = nil
            infoMessage = "申诉已提交"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func exportData() async {
        busy = true
        errorText = nil
        defer { busy = false }
        do {
            let generation = env.session.sessionGeneration
            let data = try await env.api.postRaw("/store/export", body: StoreSecretRequest(password: exportPassword))
            guard generation == env.session.sessionGeneration, !Task.isCancelled else { return }
            guard data.starts(with: [0x50, 0x4B]) else { throw APIError.decoding("zip") }
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-\(UUID().uuidString).zip")
            try data.write(to: url, options: [.atomic, .completeFileProtection])
            if let exportURL { try? FileManager.default.removeItem(at: exportURL) }
            exportURL = url
            exportPassword = ""
            infoMessage = "导出完成,点下方按钮保存或分享文件"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func requestDeletion() async {
        guard !busy, let preview, !preview.version.isEmpty, let ticketKey,
              let userID = env.session.user?.id, ticketKey == receipts.key(for: userID) else { return }
        busy = true
        errorText = nil
        defer { busy = false }
        let receipt = Self.makeReceipt()
        let previous = ticket
        receipts.write(receipt, key: ticketKey)
        ticket = receipt
        receiptStatus = nil
        let body = StoreDeletionRequest(password: deletePassword, version: preview.version, receipt: receipt)
        do {
            try await env.api.postVoid("/store/deletion", body: body)
            deletePassword = ""
            infoMessage = "注销申请已提交,可凭回执查询进度"
            await load()
        } catch {
            if PrivacyReceiptStore.rejected(error), receipts.read(ticketKey) == receipt {
                if previous.isEmpty {
                    receipts.remove(ticketKey, matching: receipt)
                } else {
                    receipts.write(previous, key: ticketKey)
                }
                ticket = previous
            }
            errorText = apiMessage(error)
        }
    }

    private func queryReceipt() async {
        guard !ticket.isEmpty, !busy else { return }
        let receipt = ticket
        busy = true
        defer { busy = false }
        do {
            let status: String = try await env.http.post("/public/store/receipt", body: ReceiptQueryRequest(receipt: receipt))
            if receipt == ticket { receiptStatus = status }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func forgetReceipt() {
        receipts.remove(ticketKey, matching: ticket)
        ticket = ""
        receiptStatus = nil
    }

    // MARK: - 辅助

    private func hasCase(_ kind: String, subject: Int64, state: String) -> Bool {
        (profile?.cases ?? []).contains {
            $0.kind == kind && $0.actorId == env.session.user?.id && $0.subjectId == subject && $0.state == state
        }
    }

    private func familyName(_ id: Int64) -> String {
        if let family = (profile?.families ?? []).first(where: { $0.id == id }), let name = family.name, !name.isEmpty {
            return "\(name) · #\(id)"
        }
        return "家庭 #\(id)"
    }

    private func reasonLabel(_ code: String) -> String {
        switch code {
        case "ABUSE": return "骚扰/辱骂"
        case "PRIVACY": return "隐私泄露"
        case "HARM": return "人身安全"
        case "SPAM": return "垃圾信息"
        default: return code
        }
    }

    private func kindLabel(_ kind: String?) -> String {
        switch kind {
        case "OFFER": return "转让家长"
        case "GUARDIAN": return "监护关系"
        case "REPORT": return "举报"
        case "DELETION": return "注销申请"
        case "AGE": return "年龄分组"
        case "APPEAL": return "申诉"
        case "BLOCK": return "屏蔽"
        default: return kind ?? "记录"
        }
    }

    private func historyKindLabel(_ kind: String?) -> String {
        switch kind {
        case "NOTICE": return "处置通知"
        case "CONSENT": return "守护同意"
        case "AGE": return "年龄分组"
        case "REPORT": return "举报处理"
        case "DELETION": return "注销处理"
        case "APPEAL": return "申诉处理"
        default: return kindLabel(kind)
        }
    }

    private func stateLabel(_ state: String?) -> String {
        switch state {
        case "PENDING": return "待处理"
        case "ACTIVE": return "生效中"
        case "APPROVED": return "已通过"
        case "ACCEPTED": return "已接受"
        case "DECLINED", "REJECTED": return "已拒绝"
        case "CANCELLED", "RETRACTED", "REVOKED": return "已撤回"
        case "SUSPENDED": return "已暂停"
        case "DONE", "COMPLETED": return "已完成"
        default: return state ?? "—"
        }
    }

    static func makeReceipt() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        for index in bytes.indices {
            bytes[index] = UInt8.random(in: 0...255)
        }
        return bytes.map { String(format: "%02x", $0) }.joined()
    }
}

// MARK: - 协议全文

struct AgreementSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let response: AgreementResponse?

    private var document: AgreementDocument? { response?.policy?.agreement }

    private var sections: [AgreementSection] {
        guard let sections = document?.sections else { return [] }
        let preferred = Locale.preferredLanguages.first?.hasPrefix("zh") == true ? "zh-CN" : "en"
        return sections[preferred] ?? sections["zh-CN"] ?? []
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let doc = document {
                        Text("版本:\(doc.edition ?? doc.version ?? "—")")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    ForEach(Array(sections.enumerated()), id: \.offset) { _, section in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(section.title)
                                .font(.headline)
                                .foregroundStyle(palette.text)
                            if let retention = section.retention, let days = response?.policy?.backupDays {
                                Text(retention.replacingOccurrences(of: "{days}", with: "\(days)"))
                                    .font(.subheadline)
                                    .foregroundStyle(palette.textSecondary)
                            }
                            ForEach(Array((section.paragraphs ?? []).enumerated()), id: \.offset) { _, paragraph in
                                Text(paragraph)
                                    .font(.subheadline)
                                    .foregroundStyle(palette.textSecondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    if sections.isEmpty {
                        Text("暂无可展示的协议内容。")
                            .font(.subheadline)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                .ihomyCardList()
            }
            .ihomyPageBackground(palette)
            .navigationTitle("隐私协议")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
    }
}
