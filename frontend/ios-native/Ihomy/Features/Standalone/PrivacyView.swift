import SwiftUI

/// 隐私协议与注销进度(对应 Web `views/LoginPrivacy.vue` + `Account.vue` 回执区)。
/// 协议读取 `/public/store/policy`,与 Web `validPolicy` 一致校验版本/版本号/双语章节;
/// 回执查询 `POST /public/store/receipt { receipt }`,本机回执保存在 UserDefaults。
struct PrivacyView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: PrivacyTab = .policy
    @State private var policy: AuthStorePolicy?
    @State private var failed = false
    @State private var ticket = ""
    @State private var receiptStatus: String?
    @State private var querying = false
    @State private var receiptError: String?

    private let ticketKey = "ihomy.store.receipt"

    private enum PrivacyTab: Hashable {
        case policy, receipt
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette: palette)
                tabBar(palette: palette)
                Group {
                    switch tab {
                    case .policy:
                        policyContent(palette: palette)
                    case .receipt:
                        receiptContent(palette: palette)
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
                .padding(.vertical, 18)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(cardBackground(palette))
                .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.vertical, 14)
            .frame(maxWidth: 760, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .background { pageBackground(palette) }
        .navigationTitle("隐私协议与注销进度")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            ticket = UserDefaults.standard.string(forKey: ticketKey) ?? ""
            await loadPolicy()
        }
    }

    @ViewBuilder
    private func pageBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func toolbar(palette: ThemePalette) -> some View {
        HStack {
            Text("隐私协议与注销进度")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14)
        .frame(height: 42)
        .background(palette.isWarm ? AnyView(WarmClothBackground(palette: palette)) : AnyView(palette.card))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func cardBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmPaperSurfaceBackground(palette: palette)
        } else {
            palette.card
        }
    }

    private func tabBar(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                tabButton("隐私协议", value: .policy, palette: palette)
                tabButton("查询注销进度", value: .receipt, palette: palette)
            }
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    private func tabButton(_ title: String, value: PrivacyTab, palette: ThemePalette) -> some View {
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

    @ViewBuilder
    private func policyContent(palette: ThemePalette) -> some View {
        if let policy {
            AuthAgreementTextView(policy: policy)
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

    @ViewBuilder
    private func receiptContent(palette: ThemePalette) -> some View {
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
                    let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 12, style: .continuous)
                    Text(AuthReceiptStatusLabels.label(receiptStatus))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(palette.brand.opacity(0.12), in: shape)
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
                                ProgressView().controlSize(.small).tint(palette.brand)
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
        UserDefaults.standard.removeObject(forKey: ticketKey)
        ticket = ""
        receiptStatus = nil
        receiptError = nil
    }
}
