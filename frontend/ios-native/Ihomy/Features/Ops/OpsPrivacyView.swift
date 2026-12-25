import SwiftUI

enum OpsPrivacyError: Error {
    case scope
}

enum OpsStoreText {
    static let policyVersion = "2026-12-21.2"
    static let retry = "操作未完成，请重试"
    static let saved = "已保存"
    static let pendingPolicy = "暂时无法获取服务信息，可稍后刷新重试。"
    static let impact = "注销影响这个账号的所有客户端和家庭。审核前可撤回。批准后将永久删除账号、私人保险箱条目、个人健康记录及本人上传的本地照片等。家庭账本、共用日程、已发送的消息、外部存储及仍有其他引用的文件保留。接任意向 48 小时内有效。"
    static let exportHint = "ZIP 含账号、家庭关系、日程、本人上传的本地原图、健康记录、个人内容和申请记录等。请妥善保管。密码、保险箱内容、家庭账本及外部存储原件不包含在内。"
    static let scope = "屏蔽后，在当前家庭的日程、任务列表和相册中隐藏这位家人的内容。其他页面和聊天不受影响。"
    static let restrictedInvite = "邀请儿童时选择未成年成员。对方从注册页加入家庭后，由监护人当面配对。"
    static let familyHint = "开启后可按年龄组建立监护关系、处理家庭成员的安全申请。"
    static let accountIntro = "查看当前协议，管理家庭授权与个人数据。"
    static let minorTerms = "未成年成员由家人按年龄组邀请。由实际监护人当面确认配对，单独同意处理家庭关系、日程、任务和主动分享的照片，可随时撤回。仅记录家庭账号、同意版本和处理结论，无需提供身份证件或人脸。"
    static let pairing = "由监护人在自己的设备打开家庭安全页，选择孩子并输入此码。配对码 10 分钟内有效，仅可使用一次。"
    static let guardianConsent = "我是该成员的实际监护人，已当面确认，单独同意按隐私说明处理其家庭数据"
    static let reviewHint = "仅限认识的家人。核对申请人与关系，处理说明将反馈给当事人。批准注销会立即使账号失效，无法撤销。"
    static let reasonPlaceholder = "说明原因，请勿填写证件、密码或他人联系方式"

    static func photoTotal(_ count: Int) -> String {
        "本人本地照片 \(count) 张，含回收站"
    }

    static func kind(_ code: String) -> String {
        switch code {
        case "OFFER": return "邀请接任"
        case "GUARDIAN": return "我是其法定监护人，同意其使用并申请核验"
        case "REPORT": return "举报"
        case "DELETION": return "账号注销"
        case "AGE": return "年龄组确认"
        case "APPEAL": return "申诉"
        case "BLOCK": return "屏蔽"
        case "NOTICE": return "处理通知"
        case "OUTCOME": return "处理结果"
        case "": return "—"
        default: return code
        }
    }

    static func action(_ code: String) -> String {
        switch code {
        case "BLOCK": return "屏蔽"
        case "UNBLOCK": return "解除屏蔽"
        case "REPORT": return "举报"
        case "OFFER": return "邀请接任"
        case "RETRACT": return "撤回监护同意"
        case "CANCEL": return "撤回接任邀请"
        case "DECLINE": return "拒绝"
        case "ACCEPT": return "同意接任"
        case "REVOKE": return "撤回家庭安全授权并退出"
        case "WITHDRAW": return "撤回注销申请"
        case "CONSENT": return "开启家庭安全"
        case "AGE": return "年龄组确认"
        case "": return "确认"
        default: return code
        }
    }

    static func state(_ code: String) -> String {
        switch code {
        case "PENDING": return "等待复核或回应"
        case "APPROVED": return "已核验"
        case "ACCEPTED": return "已同意，尚未移交"
        case "DECLINED": return "已拒绝"
        case "REVOKED": return "已撤回"
        case "CANCELLED": return "已取消"
        case "DISMISSED": return "未采纳"
        case "RESOLVED": return "已处理"
        case "SUSPENDED": return "已限制访问"
        case "ACTIVE": return "生效中"
        case "RESTORED": return "恢复访问"
        case "UPHELD": return "维持处理"
        case "COMPLETED": return "注销已完成"
        case "COMPLETE": return "完成"
        case "UNKNOWN": return "回执无效或已过期"
        case "": return "—"
        default: return code
        }
    }

    static func reason(_ code: String) -> String {
        switch code {
        case "ABUSE": return "骚扰"
        case "PRIVACY": return "泄露隐私"
        case "HARM": return "危险内容"
        case "SPAM": return "垃圾信息"
        default: return code
        }
    }

    static func outcome(_ code: String, next: String) -> String {
        switch code {
        case "LEAVE": return "退出家庭"
        case "CLOSE": return "关闭仅有你一人的家庭"
        case "FREEZE": return "暂停管理，保留其他成员的数据"
        case "TRANSFER": return next.isEmpty ? "管理权转给成员" : "管理权转给成员 #\(next)"
        default: return code
        }
    }
}

struct OpsPrivacyCheckRow: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    @Binding var isOn: Bool
    var disabled: Bool = false

    var body: some View {
        let palette = env.theme.palette
        Button {
            isOn.toggle()
        } label: {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: isOn ? "checkmark.square.fill" : "square")
                    .font(.footnote)
                    .foregroundStyle(isOn ? palette.brand : palette.textTertiary)
                Text(title)
                    .font(.footnote)
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.55 : 1)
    }
}

private struct OpsFamilySwitchRequest: Encodable {
    let familyId: Int64
    let setDefault: Bool
}

struct OpsPrivacyView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var policyData: OpsJSON?
    @State private var reading = false
    @State private var profile: OpsJSON?
    @State private var busy = false
    @State private var notice = ""
    @State private var agreed = false
    @State private var code = ""
    @State private var codeExpiry: Date?
    @State private var generation = 0
    @State private var confirm: OpsConfirm?

    private var scopeKey: String {
        "\(env.session.isLoggedIn):\(env.session.user?.id ?? 0):\(env.session.user?.familyId ?? 0)"
    }

    private var infoLabel: String {
        let nickname = env.session.user?.nickname ?? ""
        if !nickname.isEmpty { return nickname }
        let username = env.session.user?.username ?? ""
        if !username.isEmpty { return username }
        return "当前账号"
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                agreementCard(palette)
                if let profile {
                    protectionCard(palette, profile)
                    OpsPrivacySafetyView(
                        profile: profile,
                        disabled: busy,
                        onAct: { action, target, note in
                            act(action, target: target, note: note)
                        },
                        onReload: { Task { await reload() } }
                    )
                    .id(scopeKey)
                    OpsPrivacyAccountView(
                        profile: profile,
                        disabled: busy,
                        onWithdraw: { act("WITHDRAW") },
                        onReload: { Task { await reload() } }
                    )
                    .id(scopeKey)
                }
            }
            .ihomyCardList()
        }
        .refreshable { await reload() }
        .task(id: scopeKey) { await scopeChanged() }
        .task(id: codeExpiry) { await expireCodeIfNeeded() }
        .sheet(isPresented: $reading) {
            OpsDetailSheet(title: "隐私协议") {
                OpsPrivacyAgreementText(policy: policyData)
            }
        }
        .opsConfirmAlert($confirm)
    }

    @ViewBuilder
    private func agreementCard(_ palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 8) {
                    Text("隐私协议")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                    Button {
                        Task { await reload() }
                    } label: {
                        HStack(spacing: 4) {
                            if busy {
                                ProgressView().controlSize(.mini)
                            } else {
                                Image(systemName: "arrow.clockwise").font(.caption2.weight(.semibold))
                            }
                            Text("刷新").font(.caption.weight(.semibold))
                        }
                        .foregroundStyle(palette.brand)
                    }
                    .buttonStyle(.plain)
                    .disabled(busy)
                }

                if !notice.isEmpty {
                    OpsNotice(text: notice, style: notice == OpsStoreText.saved ? .success : .warning)
                }

                if busy && profile == nil {
                    Text("正在读取账号状态…")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }

                if let policy = policyData, policy.has("agreement") {
                    let agreement = policy.obj("agreement")
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 5) {
                                Image(systemName: "doc.text")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                Text("版本 \(agreement.strOrEmpty("edition"))")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.text)
                            }
                            Text(OpsStoreText.accountIntro)
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 6)
                        OpsActionButton(title: "查看全文", disabled: busy) {
                            reading = true
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func protectionCard(_ palette: ThemePalette, _ profile: OpsJSON) -> some View {
        let families = profile.arr("families")
        let member = profile.boolOrFalse("member")
        let suspended = profile.boolOrFalse("suspended")
        if member || suspended || !families.isEmpty {
            let currentFamily = families.first { $0.int("id") == profile.int("familyId") }
            let open = profile.boolOrFalse("open")
            let consent = profile.boolOrFalse("consent")
            let verified = profile.boolOrFalse("verified")
            let minor = profile.boolOrFalse("minor")
            let pendingAge = profile.arr("cases").contains { $0.str("kind") == "AGE" && $0.str("state") == "PENDING" }
            let restricted = suspended || (minor && !open)
            OpsCardBox(title: "家庭安全授权") {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(alignment: .center, spacing: 8) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(currentFamily?.str("name") ?? infoLabel)
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.text)
                            if currentFamily != nil {
                                Text(infoLabel)
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                        Spacer(minLength: 6)
                        if families.count > 1 {
                            familyPicker(profile, families: families)
                        }
                        if open {
                            TagChip(text: "已完成确认", tint: palette.green)
                        }
                    }

                    if suspended {
                        OpsNotice(text: "访问已受限，可在家庭安全页申诉。", style: .warning)
                    } else if member && !consent {
                        Text(OpsStoreText.familyHint)
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        OpsPrivacyCheckRow(
                            title: "我同意开启当前家庭的安全与监护功能",
                            isOn: Binding(get: { agreed }, set: { agreed = $0 }),
                            disabled: busy
                        )
                        OpsActionButton(title: "开启家庭安全", primary: true, disabled: !agreed || busy) {
                            act("CONSENT", note: OpsStoreText.policyVersion)
                        }
                    } else if member && !verified {
                        Text(pendingAge ? "等待家人确认" : "选择年龄组后，系统管理员会核对申请。儿童需由监护人当面配对。")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        if !pendingAge {
                            HStack(spacing: 8) {
                                OpsActionButton(title: "成年人", disabled: busy) {
                                    act("AGE", note: "ADULT")
                                }
                                OpsActionButton(title: "未成年人", disabled: busy) {
                                    act("AGE", note: "MINOR")
                                }
                            }
                        }
                    } else if minor && !open {
                        Text(OpsStoreText.pairing)
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                        HStack(spacing: 10) {
                            if !code.isEmpty {
                                Text(code)
                                    .font(.title3.weight(.bold).monospacedDigit())
                                    .foregroundStyle(palette.text)
                                    .textSelection(.enabled)
                            }
                            OpsActionButton(title: "生成配对码", primary: true, disabled: busy) {
                                issue()
                            }
                        }
                    }

                    if restricted || consent {
                        HStack(spacing: 8) {
                            if consent {
                                OpsActionButton(title: "撤回家庭安全授权并退出", destructive: true, disabled: busy) {
                                    act("REVOKE")
                                }
                            }
                            if restricted {
                                OpsActionButton(title: "退出登录", disabled: busy) {
                                    Task { await env.signOut() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func familyPicker(_ profile: OpsJSON, families: [OpsJSON]) -> some View {
        let options: [(label: String, value: String)] = families.map { family in
            let name = family.strOrEmpty("name").isEmpty ? "家庭 #\(family.int("id") ?? 0)" : family.strOrEmpty("name")
            return (name, String(family.int("id") ?? 0))
        }
        return OpsChoiceField(
            label: "",
            value: Binding(
                get: { String(profile.int("familyId") ?? 0) },
                set: { value in
                    guard let id = Int(value), id != profile.int("familyId") else { return }
                    Task { await switchHousehold(id) }
                }
            ),
            options: options,
            placeholder: "切换家庭"
        )
        .frame(maxWidth: 190)
        .disabled(busy)
        .opacity(busy ? 0.55 : 1)
    }

    @MainActor
    private func scopeChanged() async {
        generation += 1
        busy = false
        reset()
        await reload()
    }

    private func reset() {
        reading = false
        policyData = nil
        profile = nil
        agreed = false
        clearCode()
        notice = ""
    }

    private func clearCode() {
        code = ""
        codeExpiry = nil
    }

    @MainActor
    private func expireCodeIfNeeded() async {
        guard let expiry = codeExpiry else { return }
        let seconds = expiry.timeIntervalSinceNow
        if seconds > 0 {
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
        }
        guard !Task.isCancelled else { return }
        if let current = codeExpiry, current <= Date() {
            code = ""
            codeExpiry = nil
        }
    }

    @MainActor
    private func reload(_ operation: (@MainActor () async throws -> Void)? = nil) async {
        if busy { return }
        generation += 1
        let run = generation
        busy = true
        notice = ""
        do {
            if let operation {
                try await operation()
            }
            guard run == generation else { return }
            let api = OpsAPI(env: env)
            let policy = try await api.get("/public/store/policy")
            var data: OpsJSON? = nil
            if env.session.isLoggedIn {
                let fetched: OpsJSON = try await api.get("/store/profile")
                data = fetched.isNull ? nil : fetched
            }
            guard run == generation else { return }
            let versionOK = policy.str("version") == OpsStoreText.policyVersion
            let dedicatedOK = !(policy["dedicated"].bool == false)
            var scopeOK = true
            if let data {
                let uid = env.session.user?.id.map { Int($0) }
                let fid = env.session.user?.familyId.map { Int($0) } ?? 0
                scopeOK = data.int("userId") == uid && (data.int("familyId") ?? 0) == fid
            }
            guard versionOK, dedicatedOK, scopeOK else { throw OpsPrivacyError.scope }
            policyData = policy
            profile = data
            if data?.boolOrFalse("open") == true || data?.boolOrFalse("suspended") == true {
                clearCode()
            }
            if operation != nil && code.isEmpty {
                notice = OpsStoreText.saved
            }
        } catch is CancellationError {
            if run == generation { busy = false }
            return
        } catch {
            if run == generation {
                notice = OpsStoreText.pendingPolicy
            }
        }
        if run == generation {
            busy = false
        }
    }

    private func act(_ action: String, target: Int? = nil, note: String? = nil) {
        if action == "REVOKE" {
            confirm = OpsConfirm(
                title: "撤回家庭安全授权并退出",
                message: "确认此操作？",
                actionTitle: "确认",
                destructive: true
            ) {
                Task { await performAct(action, target: target, note: note) }
            }
            return
        }
        Task { await performAct(action, target: target, note: note) }
    }

    @MainActor
    private func performAct(_ action: String, target: Int?, note: String?) async {
        await reload {
            var payload: [String: OpsJSON] = ["action": .string(action)]
            if let target { payload["target"] = .number(Double(target)) }
            if let note { payload["note"] = .string(note) }
            try await OpsAPI(env: env).postVoid("/store/actions", body: .object(payload))
            if action == "REVOKE" {
                await env.signOut()
                throw CancellationError()
            }
        }
    }

    private func issue() {
        let previous = scopeKey
        Task { @MainActor in
            await reload {
                let next: String = try await env.api.post("/store/code", body: EmptyBody())
                if previous == scopeKey {
                    clearCode()
                    code = next
                    codeExpiry = Date().addingTimeInterval(600)
                }
            }
        }
    }

    @MainActor
    private func switchHousehold(_ id: Int) async {
        guard id != profile?.int("familyId") else { return }
        await reload {
            let request = OpsFamilySwitchRequest(familyId: Int64(id), setDefault: false)
            let response: TokenResponse = try await env.api.post("/auth/family/switch", body: request)
            env.session.applySessionResponse(response)
        }
    }
}

struct OpsPrivacyAgreementText: View {
    @Environment(AppEnvironment.self) private var env
    let policy: OpsJSON?

    private var agreement: OpsJSON { policy?.obj("agreement") ?? .null }

    private var sections: [OpsJSON] {
        let grouped = agreement.obj("sections")
        let preferred = grouped.obj("zh-CN")
        if !preferred.isNull {
            return preferred.array
        }
        return grouped.obj("en").array
    }

    var body: some View {
        let palette = env.theme.palette
        let edition = agreement.strOrEmpty("edition")
        let region = policy?.strOrEmpty("region") ?? ""
        let backupDays = policy?.int("backupDays") ?? 0
        VStack(alignment: .leading, spacing: 12) {
            Text("版本 \(edition)\(region.isEmpty ? "" : " · \(region)")")
                .font(.caption2)
                .foregroundStyle(palette.leafInk)
            ForEach(Array(sections.enumerated()), id: \.offset) { _, section in
                let title = section.strOrEmpty("title")
                let retention = section.strOrEmpty("retention")
                let paragraphs = section.arr("paragraphs")
                VStack(alignment: .leading, spacing: 4) {
                    Text(title)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    if !retention.isEmpty && backupDays != 0 {
                        Text(retention.replacingOccurrences(of: "{days}", with: "\(backupDays)"))
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    } else {
                        ForEach(Array(paragraphs.enumerated()), id: \.offset) { _, paragraph in
                            Text(paragraph.stringValue)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
