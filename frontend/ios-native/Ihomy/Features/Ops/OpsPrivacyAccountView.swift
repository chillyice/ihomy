import SwiftUI

private struct OpsAccountExportRequest: Encodable {
    let password: String
}

private struct OpsAccountReceiptRequest: Encodable {
    let receipt: String
}

struct OpsPrivacyAccountView: View {
    @Environment(AppEnvironment.self) private var env

    let profile: OpsJSON
    let disabled: Bool
    let onWithdraw: () -> Void
    let onReload: () -> Void

    private let ticketKey = "ihomy.store.receipt"

    @State private var mode = ""
    @State private var plan: OpsJSON?
    @State private var secret = ""
    @State private var exportSecret = ""
    @State private var busy = false
    @State private var message = ""
    @State private var status = ""
    @State private var ticket = ""
    @State private var confirm: OpsConfirm?
    @State private var shareFile: OpsShareFile?
    @State private var lastSharedURL: URL?

    private var isLocked: Bool { disabled || busy }

    private var pending: Bool {
        profile.arr("cases").contains { item in
            item.strOrEmpty("kind") == "DELETION" && item.strOrEmpty("state") == "PENDING"
        }
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            if !message.isEmpty && mode.isEmpty {
                OpsNotice(
                    text: message,
                    style: message == "已完成" ? .success : .warning
                )
            }

            OpsCardBox(title: "个人数据") {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("导出个人数据与照片")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Text(OpsStoreText.exportHint)
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 6)
                        OpsActionButton(title: "导出数据", disabled: isLocked) {
                            open("export")
                        }
                    }

                    Divider().overlay(palette.border.opacity(0.5))

                    VStack(alignment: .leading, spacing: 6) {
                        Text("账号注销")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.text)
                        Text(OpsStoreText.impact)
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)

                        if profile.bool("hasReviewer") == false && profile.bool("canQueueDeletion") == true {
                            Text("当前没有其他可用的系统管理员。可先登记、查询或撤回，须经另一位管理员复核后才能删除。请保留回执，超过 7 天未处理请联系 chillyice@live.com，勿发送密码或回执。")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        if pending {
                            HStack(alignment: .center, spacing: 8) {
                                Text("等待管理员审核，可在审核前撤回。")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                    .fixedSize(horizontal: false, vertical: true)
                                Spacer(minLength: 6)
                                OpsActionButton(title: "撤回注销申请", disabled: isLocked) {
                                    onWithdraw()
                                }
                            }
                        } else if profile.bool("hasReviewer") == false && profile.bool("canQueueDeletion") != true {
                            Text("需由另一位系统管理员复核，请先安排审核人。")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        } else {
                            HStack {
                                Spacer(minLength: 0)
                                OpsActionButton(
                                    title: busy ? "加载中…" : "核对注销影响",
                                    destructive: true,
                                    disabled: isLocked
                                ) {
                                    Task {
                                        await run {
                                            try await loadPlan()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if !ticket.isEmpty {
                OpsCardBox(title: "查询注销进度") {
                    VStack(alignment: .leading, spacing: 10) {
                        if !status.isEmpty {
                            TagChip(text: OpsStoreText.state(status), tint: palette.brand)
                        }
                        HStack(spacing: 8) {
                            OpsActionButton(title: "移除本机回执", destructive: true, disabled: isLocked) {
                                Task {
                                    await run {
                                        forget()
                                    }
                                }
                            }
                            OpsActionButton(title: "查询注销进度", disabled: isLocked) {
                                Task {
                                    await run {
                                        status = try await queryReceipt()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .task {
            ticket = UserDefaults.standard.string(forKey: ticketKey) ?? ""
        }
        .sheet(isPresented: dialogPresented) {
            dialogContent(palette)
                .sheet(item: $shareFile, onDismiss: finishShare) { file in
                    OpsShareSheet(items: [file.url])
                }
        }
    }

    private var dialogPresented: Binding<Bool> {
        Binding(
            get: { !mode.isEmpty },
            set: { presented in
                if !presented { close() }
            }
        )
    }

    private func dialogContent(_ palette: ThemePalette) -> some View {
        let isDelete = mode == "delete"
        return OpsDetailSheet(
            title: isDelete ? "账号注销" : "导出个人数据与照片",
            closeDisabled: busy
        ) {
            VStack(alignment: .leading, spacing: 12) {
                if !message.isEmpty {
                    OpsNotice(text: message, style: .warning)
                }

                if isDelete, let plan {
                    let families = profile.arr("families")
                    ForEach(Array(plan.arr("plan").enumerated()), id: \.offset) { _, entry in
                        let familyID = entry.int("family") ?? 0
                        let familyName = families.first { $0.int("id") == familyID }?.strOrEmpty("name") ?? ""
                        let next = entry.str("next") ?? ""
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(familyName.isEmpty ? "家庭" : familyName) · #\(familyID)")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Text(OpsStoreText.outcome(entry.strOrEmpty("outcome"), next: next))
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    Text(OpsStoreText.photoTotal(plan.int("photos") ?? 0))
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    SecureField("再次输入密码", text: $secret)
                        .textContentType(.password)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .font(.footnote)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                } else {
                    Text(OpsStoreText.exportHint)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    SecureField("再次输入密码", text: $exportSecret)
                        .textContentType(.password)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .font(.footnote)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }

                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    OpsActionButton(title: "取消", disabled: busy) {
                        close()
                    }
                    OpsActionButton(
                        title: busy ? "处理中…" : (isDelete ? "提交注销申请" : "导出数据"),
                        primary: !isDelete,
                        destructive: isDelete,
                        disabled: busy || (isDelete ? secret.isEmpty : exportSecret.isEmpty)
                    ) {
                        submit()
                    }
                }
            }
        }
        .interactiveDismissDisabled(busy)
        .opsConfirmAlert($confirm)
    }

    private func submit() {
        if mode == "delete" {
            confirm = OpsConfirm(
                title: "账号注销",
                message: OpsStoreText.impact,
                actionTitle: "确认",
                destructive: true
            ) {
                Task {
                    await run {
                        try await remove()
                    }
                }
            }
        } else {
            Task {
                await run {
                    try await download()
                }
            }
        }
    }

    private func open(_ next: String) {
        message = ""
        mode = next
    }

    private func close() {
        mode = ""
        secret = ""
        exportSecret = ""
        plan = nil
    }

    private func finishShare() {
        if let url = lastSharedURL {
            OpsFileExport.clean(url)
        }
        lastSharedURL = nil
        close()
        message = "已完成"
    }

    @MainActor
    private func run(_ operation: @MainActor () async throws -> Void) async {
        if busy { return }
        busy = true
        message = ""
        do {
            try await operation()
        } catch is CancellationError {
            secret = ""
            exportSecret = ""
            busy = false
            return
        } catch {
            message = OpsStoreText.retry
        }
        secret = ""
        exportSecret = ""
        busy = false
    }

    @MainActor
    private func loadPlan() async throws {
        let value: OpsJSON = try await OpsAPI(env: env).get("/store/preview")
        plan = value
        open("delete")
    }

    @MainActor
    private func remove() async throws {
        guard let plan else { return }
        let receipt = Self.makeReceipt()
        let previous = ticket
        let defaults = UserDefaults.standard
        // Persist before sending, so a dropped response cannot lose the only copy.
        defaults.set(receipt, forKey: ticketKey)
        ticket = receipt
        status = ""
        let body: OpsJSON = .object([
            "password": .string(secret),
            "version": .string(plan.strOrEmpty("version")),
            "receipt": .string(receipt)
        ])
        do {
            try await OpsAPI(env: env).postVoid("/store/deletion", body: body)
        } catch {
            if Self.isDefinitive(error) {
                if previous.isEmpty {
                    defaults.removeObject(forKey: ticketKey)
                } else {
                    defaults.set(previous, forKey: ticketKey)
                }
                ticket = previous
            }
            throw error
        }
        close()
        onReload()
    }

    private func forget() {
        UserDefaults.standard.removeObject(forKey: ticketKey)
        ticket = ""
        status = ""
    }

    @MainActor
    private func queryReceipt() async throws -> String {
        guard !ticket.isEmpty else { return "" }
        let body = OpsAccountReceiptRequest(receipt: ticket)
        let value: String = try await env.http.post("/public/store/receipt", body: body)
        return value
    }

    @MainActor
    private func download() async throws {
        let data = try await env.api.postRaw("/store/export", body: OpsAccountExportRequest(password: exportSecret))
        let name = "ihomy-\(Int(Date().timeIntervalSince1970 * 1000)).zip"
        let url = try OpsFileExport.writeTemp(name: name, data: data)
        lastSharedURL = url
        shareFile = OpsShareFile(url: url)
    }

    private static func isDefinitive(_ error: Error) -> Bool {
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

    private static func makeReceipt() -> String {
        var generator = SystemRandomNumberGenerator()
        var bytes = [UInt8](repeating: 0, count: 32)
        for index in bytes.indices {
            bytes[index] = UInt8.random(in: 0...255, using: &generator)
        }
        return bytes.map { String(format: "%02x", $0) }.joined()
    }
}
