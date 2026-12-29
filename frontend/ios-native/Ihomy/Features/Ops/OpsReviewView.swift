import SwiftUI

private struct OpsReviewTarget: Identifiable {
    let id = UUID()
    let row: OpsJSON
}

struct OpsReviewView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var rows: [OpsJSON] = []
    @State private var busy = false
    @State private var more = false
    @State private var issue = false

    @State private var selected: OpsReviewTarget?
    @State private var choice = ""
    @State private var reason = ""
    @State private var password = ""
    @State private var successor = ""
    @State private var confirm: OpsConfirm?

    private let decisions: [String: [String]] = [
        "REPORT": ["RESOLVED", "DISMISSED", "SUSPENDED"],
        "APPEAL": ["RESTORED", "UPHELD"],
        "AGE": ["ADULT", "MINOR", "DECLINED"],
        "GUARDIAN": ["APPROVED", "DECLINED"],
        "DELETION": ["DECLINED", "ERASE"],
        "RECOVERY": ["RESTORED"]
    ]

    private let kindLabels: [String: String] = [
        "REPORT": "举报", "APPEAL": "申诉", "AGE": "年龄组确认",
        "GUARDIAN": "我是其法定监护人，同意其使用并申请核验",
        "DELETION": "账号注销", "RECOVERY": "恢复家庭管理"
    ]

    private let stateLabels: [String: String] = [
        "PENDING": "等待复核或回应", "APPROVED": "已核验", "ACCEPTED": "已同意，尚未移交",
        "DECLINED": "已拒绝", "REVOKED": "已撤回", "CANCELLED": "已取消",
        "DISMISSED": "未采纳", "RESOLVED": "已处理", "SUSPENDED": "已限制访问",
        "RETRY": "继续清理文件", "COMPLETED": "注销已完成", "COMPLETE": "完成",
        "UNKNOWN": "回执无效或已过期", "ACTIVE": "生效中"
    ]

    private let decisionLabels: [String: String] = [
        "RESOLVED": "已处理", "DISMISSED": "未采纳", "SUSPENDED": "已限制访问",
        "RESTORED": "恢复访问", "UPHELD": "维持处理",
        "ADULT": "成年人", "MINOR": "未成年人", "DECLINED": "已拒绝",
        "APPROVED": "已核验", "ERASE": "批准注销并清理"
    ]

    private let noteLabels: [String: String] = [
        "ADULT": "成年人", "MINOR": "未成年人",
        "ABUSE": "骚扰", "PRIVACY": "泄露隐私", "HARM": "危险内容", "SPAM": "垃圾信息",
        "PENDING": "等待复核或回应", "APPROVED": "已核验", "DECLINED": "已拒绝",
        "REVOKED": "已撤回", "CANCELLED": "已取消", "DISMISSED": "未采纳",
        "RESOLVED": "已处理", "SUSPENDED": "已限制访问", "ACCEPTED": "已同意，尚未移交"
    ]

    private let reviewHint = "仅限认识的家人。核对申请人与关系，处理说明将反馈给当事人。批准注销会立即使账号失效，无法撤销。"

    private func kindLabel(_ kind: String) -> String { kindLabels[kind] ?? (kind.isEmpty ? "事项" : kind) }
    private func stateLabel(_ state: String) -> String { stateLabels[state] ?? (state.isEmpty ? "—" : state) }
    private func decisionLabel(_ key: String) -> String { decisionLabels[key] ?? key }
    private func noteLabel(_ note: String) -> String { noteLabels[note] ?? note }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                CardBox(padding: 12) {
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("家庭审核台")
                                .font(.headline.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Text("处理监护申请、举报与申诉")
                                .font(.caption2)
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer(minLength: 4)
                        OpsActionButton(
                            title: busy ? "刷新中…" : "刷新",
                            systemImage: "arrow.clockwise",
                            disabled: busy
                        ) {
                            Task { await load() }
                        }
                    }
                }

                if issue && selected == nil {
                    OpsNotice(text: "操作未完成，请重试", style: .warning)
                }

                OpsCardBox(title: "待处理", trailing: "\(rows.count)\(more ? "+" : "") 项") {
                    if busy && rows.isEmpty && !issue {
                        LoadingBlock()
                    } else if rows.isEmpty && !issue {
                        EmptyStateView(icon: "checkmark.circle", title: "没有待处理事项")
                    } else if rows.isEmpty && issue {
                        OpsNotice(text: "加载失败，点击右上角刷新重试", style: .warning)
                    } else {
                        ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                            if index > 0 {
                                Divider().overlay(palette.border.opacity(0.5))
                            }
                            reviewRow(row)
                        }
                    }
                    if more {
                        HStack {
                            Spacer()
                            OpsActionButton(title: busy ? "加载中…" : "查看更多", disabled: busy) {
                                Task { await load(append: true) }
                            }
                            Spacer()
                        }
                        .padding(.top, 8)
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await load() }
        .task { await load() }
        .sheet(item: $selected) { target in
            reviewSheet(target)
        }
    }

    private func reviewRow(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let id = row.strOrEmpty("id")
        let kind = row.strOrEmpty("kind")
        let state = row.strOrEmpty("state")
        let overdue = (row.int("overdue") ?? 0) != 0
        let household = row.strOrEmpty("household")
        let applicant = row.str("applicant") ?? "#\(row.strOrEmpty("actor"))"
        let member = row.strOrEmpty("member")
        let subject = row.int("subject") ?? 0
        let created = String(row.strOrEmpty("createdAt").replacingOccurrences(of: "T", with: " ").prefix(16))
        let disabled = busy || isOwn(row)
        return Button {
            select(row)
        } label: {
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("\(kindLabel(kind)) · #\(id)")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                        .multilineTextAlignment(.leading)
                    Text("\(household) · \(applicant)\(subject != 0 ? " → \(member)" : "")")
                        .font(.caption2)
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(created)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 4)
                TagChip(text: overdue ? "已超过 24 小时" : stateLabel(state), tint: overdue ? palette.danger : palette.warning)
                Image(systemName: "chevron.right")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.55 : 1)
    }

    private func reviewSheet(_ target: OpsReviewTarget) -> some View {
        let palette = env.theme.palette
        let row = target.row
        let id = row.strOrEmpty("id")
        let kind = row.strOrEmpty("kind")
        let state = row.strOrEmpty("state")
        let choices = decisions[kind] ?? []
        let note = row.strOrEmpty("note")
        let displayNote = (kind == "AGE" || kind == "REPORT") ? noteLabel(note) : note
        let household = row.strOrEmpty("household")
        let applicant = row.str("applicant") ?? ""
        let member = row.strOrEmpty("member")
        let actor = row.strOrEmpty("actor")
        let subject = row.int("subject") ?? 0
        let subjectText = row.strOrEmpty("subject")
        return OpsDetailSheet(
            title: "\(kindLabel(kind)) · #\(id)",
            closeDisabled: busy
        ) {
            VStack(alignment: .leading, spacing: 4) {
                Text("\(household) \(applicant) #\(actor)\(subject != 0 ? " → \(member) #\(subjectText)" : "")")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                if kind == "REPORT", let ref = row.str("contentRef") {
                    let type = row.strOrEmpty("contentType")
                    let label = type == "BLOG" ? "博客" : (type == "PHOTO" ? "照片" : "评论")
                    Text("\(label) · #\(ref) · 未附原文或照片")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                        .textSelection(.enabled)
                }
                if kind == "REPORT", let ref = row.str("messageRef") {
                    let channel = row.strOrEmpty("messageChannel") == "DM" ? "私聊" : "家庭房间"
                    Text("\(channel) · 消息 #\(ref) · 未附正文")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                        .textSelection(.enabled)
                }
                if !displayNote.isEmpty {
                    Text(displayNote)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }

            OpsNotice(text: reviewHint, style: .info)

            if state != "RETRY" {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(choices.enumerated()), id: \.offset) { _, key in
                        Button {
                            choice = key
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: choice == key ? "largecircle.fill.circle" : "circle")
                                    .font(.footnote)
                                    .foregroundStyle(choice == key ? palette.brand : palette.textTertiary)
                                Text(decisionLabel(key))
                                    .font(.footnote)
                                    .foregroundStyle(palette.text)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 9)
                            .background(choice == key ? palette.brand.opacity(0.10) : palette.cardSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(choice == key ? palette.brand.opacity(0.5) : palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }

                if kind == "RECOVERY" {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("已核实的接任成员编号")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                        TextField("已核实的接任成员编号", text: $successor)
                            .textFieldStyle(.plain)
                            .font(.footnote)
                            .keyboardType(.numberPad)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                            .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    ZStack(alignment: .topLeading) {
                        if reason.isEmpty {
                            Text("说明原因，请勿填写证件、密码或他人联系方式")
                                .font(.footnote)
                                .foregroundStyle(palette.textTertiary)
                                .padding(.top, 8)
                                .padding(.leading, 5)
                                .allowsHitTesting(false)
                        }
                        TextEditor(text: $reason)
                            .font(.footnote)
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 90)
                            .padding(4)
                    }
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    .onChange(of: reason) { _, newValue in
                        if newValue.count > 180 { reason = String(newValue.prefix(180)) }
                    }
                    HStack {
                        Spacer()
                        Text("\(reason.count)/180")
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(palette.textTertiary)
                    }
                }

                if choice == "ERASE" || kind == "RECOVERY" {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("再次输入密码")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                        SecureField("再次输入密码", text: $password)
                            .textFieldStyle(.plain)
                            .font(.footnote)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                            .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                    }
                }
            }

            if issue {
                OpsNotice(text: "操作未完成，请重试", style: .warning)
            }

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                OpsActionButton(title: "取消", disabled: busy) {
                    closeSheet()
                }
                OpsActionButton(
                    title: busy ? "提交中…" : (state == "RETRY" ? "继续清理文件" : "提交处理结果"),
                    systemImage: "checkmark",
                    primary: true,
                    disabled: busy || !canSubmit
                ) {
                    askSubmit()
                }
            }
        }
        .opsConfirmAlert($confirm)
        .interactiveDismissDisabled(busy)
    }

    private var currentRow: OpsJSON? { selected?.row }

    private var canSubmit: Bool {
        guard let row = currentRow else { return false }
        let state = row.strOrEmpty("state")
        if state == "RETRY" { return true }
        guard !choice.isEmpty, !reason.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return false }
        let kind = row.strOrEmpty("kind")
        if kind == "RECOVERY" {
            return opsParseInt(successor) != nil && !password.isEmpty
        }
        if choice == "ERASE" {
            return !password.isEmpty
        }
        return true
    }

    private func isOwn(_ row: OpsJSON) -> Bool {
        guard let raw = env.session.user?.id else { return false }
        let uid = Int(raw)
        return row.int("actor") == uid || row.int("subject") == uid
    }

    private func select(_ row: OpsJSON) {
        selected = OpsReviewTarget(row: row)
        choice = ""
        password = ""
        reason = ""
        successor = ""
        issue = false
    }

    private func closeSheet() {
        password = ""
        selected = nil
    }

    private func askSubmit() {
        confirm = OpsConfirm(
            title: "提交处理结果",
            message: "确认此操作？",
            actionTitle: "确认",
            destructive: false
        ) {
            Task { await submitDecision() }
        }
    }

    @MainActor
    private func load(append: Bool = false) async {
        if busy { return }
        busy = true
        issue = false
        let cursor: String
        if append {
            cursor = rows.last?.str("id") ?? "0"
        } else {
            cursor = "0"
        }
        do {
            let page: [OpsJSON] = try await OpsAPI(env: env).list("/store/inbox", query: ["cursor": cursor])
            rows = append ? rows + page : page
            more = page.count == 50
        } catch is CancellationError {
            busy = false
            return
        } catch {
            issue = true
        }
        busy = false
    }

    @MainActor
    private func submitDecision() async {
        guard let target = selected, !busy else { return }
        let row = target.row
        guard let id = row.str("id"), !id.isEmpty else { return }
        busy = true
        issue = false
        let api = OpsAPI(env: env)
        do {
            if row.str("state") == "RETRY" {
                try await api.postVoid("/store/retry/\(id)")
            } else {
                var payload: [String: OpsJSON] = [
                    "decision": .string(choice),
                    "reason": .string(reason.trimmingCharacters(in: .whitespacesAndNewlines))
                ]
                if !password.isEmpty { payload["password"] = .string(password) }
                if let successorID = opsParseInt(successor) { payload["successor"] = .number(Double(successorID)) }
                try await api.postVoid("/store/review/\(id)", body: .object(payload))
            }
            selected = nil
            password = ""
            busy = false
            await load()
        } catch is CancellationError {
            password = ""
            busy = false
            return
        } catch {
            issue = true
            password = ""
            busy = false
        }
    }
}
