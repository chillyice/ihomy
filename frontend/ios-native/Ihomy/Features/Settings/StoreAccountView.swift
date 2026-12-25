import SwiftUI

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

/// 账号隐私与数据(App Store 5.1.1(v) 账号注销 / 数据导出 / 隐私协议)。
struct StoreAccountView: View {
    @Environment(AppEnvironment.self) private var env

    private let ticketKey = "ihomy.store.receipt"

    @State private var preview: StorePreview?
    @State private var agreement: AgreementResponse?
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var deletePassword = ""
    @State private var exportPassword = ""
    @State private var busy = false
    @State private var confirmDelete = false
    @State private var ticket = ""
    @State private var receiptStatus: String?
    @State private var exportURL: URL?
    @State private var showAgreement = false

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && preview == nil && agreement == nil {
                    LoadingBlock()
                } else {
                    agreementCard(palette: palette)
                    exportCard(palette: palette)
                    deletionCard(palette: palette)
                    receiptCard(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("账号与数据")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            ticket = UserDefaults.standard.string(forKey: ticketKey) ?? ""
            await load()
        }
        .refreshable { await load() }
        .sheet(isPresented: $showAgreement) {
            AgreementSheet(response: agreement)
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .confirmationDialog("确认申请注销账号？提交后将按页面所列影响处理家庭与个人数据,且无法撤销申请。", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("申请注销账号", role: .destructive) { Task { await requestDeletion() } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 隐私协议

    private func agreementCard(palette: ThemePalette) -> some View {
        let doc = agreement?.policy?.agreement
        let accepted = agreement?.accepted == true
        return CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    SectionTitle(title: "隐私协议")
                    TagChip(text: accepted ? "已同意" : "待同意", tint: accepted ? palette.green : palette.warning)
                }
                if let doc, let version = doc.version {
                    Text("版本:\(doc.edition ?? version)")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                Text("ihomy 的个人信息处理规则、数据留存与注销说明。")
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)
                HStack(spacing: 14) {
                    if doc != nil {
                        Button("查看协议") { showAgreement = true }
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                    if !accepted, let version = doc?.version {
                        Button("同意当前协议") { Task { await acceptAgreement(version) } }
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
            }
        }
    }

    // MARK: - 数据导出

    private func exportCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "导出我的数据")
                Text("验证当前密码后,服务端会生成包含个人资料、内容与设置的 zip 压缩包,由系统分享面板保存或发送。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                SecureField("当前登录密码", text: $exportPassword)
                    .textContentType(.password)
                    .font(.subheadline)
                    .ihomyField(palette: palette)
                Button {
                    Task { await exportData() }
                } label: {
                    if busy {
                        ProgressView().tint(palette.brandText)
                    } else {
                        Text("导出数据")
                    }
                }
                .buttonStyle(PrimaryActionButtonStyle(palette: palette))
                .disabled(busy || exportPassword.isEmpty)

                if let exportURL {
                    ShareLink(item: exportURL) {
                        Label("保存 / 分享导出文件", systemImage: "square.and.arrow.up")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
            }
        }
    }

    // MARK: - 账号注销

    private func deletionCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "注销账号")
                Text("注销不可撤销。提交前请确认下面各家庭的处理结果,并确认不再需要账号中的数据。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                if let preview {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(preview.plan) { entry in
                            HStack(spacing: 8) {
                                Image(systemName: "house")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                Text("家庭 #\(entry.family)")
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
                } else {
                    Button("查看注销影响") { Task { await loadPreview() } }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
                SecureField("当前登录密码", text: $deletePassword)
                    .textContentType(.password)
                    .font(.subheadline)
                    .ihomyField(palette: palette)
                Button {
                    confirmDelete = true
                } label: {
                    Text("申请注销账号")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.danger)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(palette.danger.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .disabled(busy || preview == nil || deletePassword.isEmpty)
            }
        }
    }

    // MARK: - 注销回执

    @ViewBuilder
    private func receiptCard(palette: ThemePalette) -> some View {
        if !ticket.isEmpty {
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    SectionTitle(title: "注销回执")
                    Text("提交注销申请时生成的回执编号。重新安装 App 或退出登录后仍会保留在本机,用于查询处理进度。")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                    Text(ticket)
                        .font(.caption2.monospaced())
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                        .truncationMode(.middle)
                    if let receiptStatus {
                        TagChip(text: receiptStatusLabel(receiptStatus), tint: palette.brand)
                    }
                    HStack(spacing: 14) {
                        Button("查询进度") { Task { await queryReceipt() } }
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                        Button("忘记回执") { forgetReceipt() }
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.danger)
                    }
                }
            }
        }
    }

    // MARK: - 数据操作

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        await loadPreview()
        if let result: AgreementResponse = try? await env.api.get("/store/agreement") {
            agreement = result
        }
    }

    private func loadPreview() async {
        do {
            preview = try await env.api.get("/store/preview")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func acceptAgreement(_ version: String) async {
        do {
            try await env.api.postVoid("/store/agreement", body: AgreementAcceptRequest(accepted: true, version: version))
            infoMessage = "已同意当前版本的隐私协议"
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
            let data = try await env.api.postRaw("/store/export", body: StoreSecretRequest(password: exportPassword))
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-\(Int(Date().timeIntervalSince1970)).zip")
            try data.write(to: url, options: .atomic)
            exportURL = url
            exportPassword = ""
            infoMessage = "导出完成,点下方按钮保存或分享文件"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func requestDeletion() async {
        guard let preview else { return }
        busy = true
        errorText = nil
        defer { busy = false }
        let receipt = Self.makeReceipt()
        let previous = ticket
        // 先落盘再发请求:响应丢失时仍能找到唯一回执。
        UserDefaults.standard.set(receipt, forKey: ticketKey)
        ticket = receipt
        receiptStatus = nil
        let body = StoreDeletionRequest(password: deletePassword, version: preview.version, receipt: receipt)
        do {
            try await env.api.postVoid("/store/deletion", body: body)
            deletePassword = ""
            infoMessage = "注销申请已提交,可凭回执查询进度"
        } catch {
            if isDefinitive(error) {
                if previous.isEmpty {
                    UserDefaults.standard.removeObject(forKey: ticketKey)
                } else {
                    UserDefaults.standard.set(previous, forKey: ticketKey)
                }
                ticket = previous
            }
            errorText = apiMessage(error)
        }
    }

    private func queryReceipt() async {
        guard !ticket.isEmpty else { return }
        do {
            let status: String = try await env.http.post("/public/store/receipt", body: ReceiptQueryRequest(receipt: ticket))
            receiptStatus = status
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func forgetReceipt() {
        UserDefaults.standard.removeObject(forKey: ticketKey)
        ticket = ""
        receiptStatus = nil
    }

    private func isDefinitive(_ error: Error) -> Bool {
        guard let apiError = error as? APIError else { return false }
        switch apiError {
        case .business:
            return true
        case .http(let status, _):
            return status < 500
        default:
            return false
        }
    }

    private func receiptStatusLabel(_ raw: String) -> String {
        switch raw {
        case "PENDING": return "处理中"
        case "APPROVED", "DONE", "COMPLETED": return "已处理"
        case "REJECTED": return "已驳回"
        case "UNKNOWN": return "未找到该回执"
        default: return raw
        }
    }

    private static func makeReceipt() -> String {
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
