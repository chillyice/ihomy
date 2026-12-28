import SwiftUI

/// 登录页「隐私协议与注销进度」弹层(对应 Web `LoginPrivacy.vue`)。
struct LoginPrivacyView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var tab: Tab = .policy
    @State private var policy: AuthStorePolicy?
    @State private var failed = false
    @State private var ticket = ""
    @State private var receiptStatus: String?
    @State private var querying = false
    @State private var receiptError: String?

    private let receipts = PrivacyReceiptStore()
    @State private var ticketKey: String?

    private enum Tab: Hashable {
        case policy
        case receipt
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 0) {
                tabBar(palette: palette)
                ScrollView {
                    Group {
                        switch tab {
                        case .policy:
                            policyContent(palette: palette)
                        case .receipt:
                            receiptContent(palette: palette)
                        }
                    }
                    .frame(maxWidth: 540, alignment: .leading)
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                }
                .id(tab)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("隐私协议与注销进度")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(palette.background, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .task {
            ticketKey = receipts.latestKey
            ticket = receipts.read(ticketKey)
            await loadPolicy()
        }
        .presentationDetents([.large])
    }

    // MARK: - 标签栏

    private func tabBar(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                tabButton("隐私协议", value: .policy, palette: palette)
                tabButton("查询注销进度", value: .receipt, palette: palette)
            }
            .padding(.horizontal, 16)
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    private func tabButton(_ title: String, value: Tab, palette: ThemePalette) -> some View {
        let active = tab == value
        return Button {
            tab = value
        } label: {
            VStack(spacing: 8) {
                Text(title)
                    .font(.system(size: 14, weight: active ? .semibold : .regular))
                    .foregroundStyle(active ? palette.brand : palette.textSecondary)
                Rectangle()
                    .fill(active ? palette.brand : Color.clear)
                    .frame(height: 2)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    // MARK: - 隐私协议页签

    @ViewBuilder
    private func policyContent(palette: ThemePalette) -> some View {
        if let url = AppConfig.webURL("/support") {
            Link(IhomyL10n.t("隐私与技术支持", "Privacy and support"), destination: url)
                .padding(.vertical, 10)
        }
        if let policy {
            AuthAgreementTextView(policy: policy)
            if let number = policy.appIcp, !number.isEmpty, let site = URL(string: "https://beian.miit.gov.cn/") {
                Link(number, destination: site).padding(.vertical, 8)
            }
            if let number = policy.appPolice, !number.isEmpty, let site = URL(string: "https://beian.mps.gov.cn/") {
                Link(number, destination: site).padding(.vertical, 8)
            }
        } else if failed {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text("暂时无法确认协议版本，请检查网络后重试。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button {
                    Task { await loadPolicy() }
                } label: {
                    Text("重新加载")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.leafInk)
                        .frame(minHeight: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("重新加载隐私协议")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            Text("正在获取隐私协议…")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 8)
        }
    }

    private func loadPolicy() async {
        failed = false
        policy = nil
        do {
            let result: AuthStorePolicy = try await env.http.get("/public/store/policy")
            if AuthPolicyValidator.valid(result) {
                policy = result
            } else {
                failed = true
            }
        } catch {
            failed = true
        }
    }

    // MARK: - 注销进度页签(对应 Web `Account.vue` 的回执区)

    @ViewBuilder
    private func receiptContent(palette: ThemePalette) -> some View {
        let tagShape = RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 12, style: .continuous)
        VStack(alignment: .leading, spacing: 10) {
            Text("查询注销进度")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
            if ticket.isEmpty {
                Text("这台设备上没有注销回执。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            } else {
                if let receiptStatus {
                    Text(AuthReceiptStatusLabels.label(receiptStatus))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(palette.brand.opacity(0.12), in: tagShape)
                        .accessibilityLabel("回执状态：\(AuthReceiptStatusLabels.label(receiptStatus))")
                }
                HStack(spacing: 16) {
                    Button {
                        forgetReceipt()
                    } label: {
                        Text("移除本机回执")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.danger)
                            .frame(minHeight: 36)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(querying)

                    Button {
                        Task { await queryReceipt() }
                    } label: {
                        HStack(spacing: 6) {
                            if querying {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(palette.brand)
                            }
                            Text("查询注销进度")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                        }
                        .padding(.horizontal, 10)
                        .frame(minHeight: 36)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 6, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(querying)
                }
            }
            if let receiptError {
                Text(receiptError)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func queryReceipt() async {
        guard !ticket.isEmpty, !querying else { return }
        querying = true
        receiptError = nil
        defer { querying = false }
        do {
            let status: String = try await env.http.post(
                "/public/store/receipt",
                body: AuthReceiptRequest(receipt: ticket)
            )
            receiptStatus = status
        } catch {
            receiptError = apiMessage(error)
        }
    }

    private func forgetReceipt() {
        receipts.remove(ticketKey, matching: ticket)
        ticket = ""
        receiptStatus = nil
        receiptError = nil
    }
}

struct AuthReceiptRequest: Encodable {
    let receipt: String
}

enum AuthReceiptStatusLabels {
    static func label(_ raw: String) -> String {
        switch raw {
        case "PENDING": return "等待复核或回应"
        case "APPROVED": return "已核验"
        case "ACCEPTED": return "已同意，尚未移交"
        case "DECLINED": return "已拒绝"
        case "REVOKED": return "已撤回"
        case "CANCELLED": return "已取消"
        case "DISMISSED": return "未采纳"
        case "RESOLVED": return "已处理"
        case "SUSPENDED": return "已限制访问"
        case "COMPLETED": return "注销已完成"
        case "RECOVERY": return "恢复家庭管理"
        case "RETRY": return "继续清理文件"
        case "UNKNOWN": return "回执无效或已过期"
        default: return raw
        }
    }
}
