import SwiftUI

// MARK: - 隐私协议 DTO(与 Web `storeApi.policy()` 返回结构对齐,模块前缀 Auth)

struct AuthPolicySection: Decodable {
    let title: String
    let paragraphs: [String]?
    let retention: String?
}

struct AuthPolicyDocument: Decodable {
    let version: String?
    let edition: String?
    let sections: [String: [AuthPolicySection]]?
}

struct AuthStorePolicy: Decodable {
    let appIcp: String?
    let appPolice: String?
    let region: String?
    let backupDays: Int?
    let agreement: AuthPolicyDocument?
}

enum AuthPolicyValidator {
    /// 与 Web `validPolicy` 一致:version、edition 非空,且 zh-CN / en 两套章节均非空。
    static func valid(_ policy: AuthStorePolicy?) -> Bool {
        guard let doc = policy?.agreement,
              let version = doc.version, !version.isEmpty,
              let edition = doc.edition, !edition.isEmpty,
              let zh = doc.sections?["zh-CN"], !zh.isEmpty,
              let en = doc.sections?["en"], !en.isEmpty
        else { return false }
        return true
    }

    static func sections(_ policy: AuthStorePolicy, locale: String = "") -> [AuthPolicySection] {
        let preferred = MobileLocale.resolve(locale)
        return policy.agreement?.sections?[preferred]
            ?? policy.agreement?.sections?["zh-CN"]
            ?? []
    }
}

// MARK: - 协议正文(对应 Web `AgreementText.vue`)

struct AuthAgreementTextView: View {
    @AppStorage(MobileLocale.storageKey) private var storedLocale = ""
    @Environment(AppEnvironment.self) private var env
    let policy: AuthStorePolicy

    private var editionLine: String {
        let edition = policy.agreement?.edition ?? ""
        var line = "版本 \(edition)"
        if let region = policy.region?.trimmingCharacters(in: .whitespacesAndNewlines), !region.isEmpty {
            line += " · \(region)"
        }
        return line
    }

    var body: some View {
        let palette = env.theme.palette
        let sections = AuthPolicyValidator.sections(policy, locale: storedLocale)
        VStack(alignment: .leading, spacing: 0) {
            Text(editionLine)
                .font(.system(size: 12))
                .foregroundStyle(palette.leafInk)
            ForEach(Array(sections.enumerated()), id: \.offset) { _, section in
                VStack(alignment: .leading, spacing: 0) {
                    Text(section.title)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .padding(.top, 17)
                        .padding(.bottom, 4)
                        .fixedSize(horizontal: false, vertical: true)
                    if let retention = section.retention, let days = policy.backupDays, days > 0 {
                        Text(retention.replacingOccurrences(of: "{days}", with: "\(days)"))
                            .font(.system(size: 14))
                            .lineSpacing(8)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    } else {
                        ForEach(Array((section.paragraphs ?? []).enumerated()), id: \.offset) { _, paragraph in
                            Text(paragraph)
                                .font(.system(size: 14))
                                .lineSpacing(8)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .textSelection(.enabled)
    }
}

// MARK: - 注册页协议勾选(对应 Web `RegistrationAgreement.vue`)

struct RegistrationAgreementView: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var privacyVersion: String
    var reloadTrigger: Int = 0

    @State private var policy: AuthStorePolicy?
    @State private var failed = false
    @State private var showPreview = false

    var body: some View {
        let palette = env.theme.palette
        let boxShape = RoundedRectangle(cornerRadius: 3, style: .continuous)
        let version = policy?.agreement?.version ?? ""
        let checked = privacyVersion == version
        Group {
            if policy != nil, !version.isEmpty {
                HStack(spacing: 3) {
                    Button {
                        privacyVersion = checked ? "" : version
                    } label: {
                        HStack(spacing: 7) {
                            ZStack {
                                boxShape
                                    .fill(checked ? palette.leafInk : Color.clear)
                                boxShape
                                    .strokeBorder(checked ? palette.leafInk : palette.textSecondary.opacity(0.6), lineWidth: 1)
                                if checked {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundStyle(palette.card)
                                }
                            }
                            .frame(width: 17, height: 17)
                            Text("我已阅读并同意")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .frame(minHeight: 36)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("我已阅读并同意")
                    .accessibilityAddTraits(checked ? .isSelected : [])

                    Button {
                        showPreview = true
                    } label: {
                        Text("《隐私协议》")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.leafInk)
                            .frame(minHeight: 36)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            } else if failed {
                HStack(spacing: 3) {
                    Text("暂时无法确认协议版本，请检查网络后重试。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Button {
                        Task { await load() }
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
        .task(id: reloadTrigger) {
            await load()
        }
        .sheet(isPresented: $showPreview) {
            if let policy {
                AuthAgreementPreviewSheet(policy: policy)
            }
        }
    }

    private func load() async {
        privacyVersion = ""
        policy = nil
        showPreview = false
        failed = false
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
}

// MARK: - 协议预览弹层(对应 Web `AgreementDialog.vue` 的 preview 模式)

private struct AuthAgreementPreviewSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let policy: AuthStorePolicy

    var body: some View {
        let palette = env.theme.palette
        let readingShape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        let buttonShape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 10) {
                AuthAppIcon(size: 38, palette: palette, cornerRadius: 10)
                Text("隐私协议")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
            }
            ScrollView {
                AuthAgreementTextView(policy: policy)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.background, in: readingShape)
                    .overlay(readingShape.strokeBorder(palette.border, lineWidth: 1))
            }
            .frame(minHeight: 84)
            Button {
                dismiss()
            } label: {
                Text("返回注册")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.card)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(palette.leafInk, in: buttonShape)
            }
            .buttonStyle(.plain)
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.large])
        .presentationCornerRadius(18)
    }
}
