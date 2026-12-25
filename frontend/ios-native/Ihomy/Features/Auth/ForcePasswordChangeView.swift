import SwiftUI

struct ForcePasswordChangeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var oldPassword = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var isSubmitting = false
    @State private var errorMessage: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("首次登录请修改密码")
                    .font(.title2.weight(.bold))
                    .foregroundStyle(palette.text)
                Text("修改密码后才能继续使用 ihomy。")
                    .font(.subheadline)
                    .foregroundStyle(palette.textSecondary)

                SecureField("原密码", text: $oldPassword)
                    .textContentType(.password)
                    .ihomyField(palette: palette)
                SecureField("新密码（6–30 位）", text: $newPassword)
                    .textContentType(.newPassword)
                    .ihomyField(palette: palette)
                SecureField("确认新密码", text: $confirmPassword)
                    .textContentType(.newPassword)
                    .ihomyField(palette: palette)

                if let errorMessage {
                    Text(errorMessage)
                        .font(.footnote)
                        .foregroundStyle(palette.danger)
                        .fixedSize(horizontal: false, vertical: true)
                }

                Button {
                    Task { await submit() }
                } label: {
                    HStack(spacing: 8) {
                        if isSubmitting {
                            ProgressView()
                                .tint(palette.brandText)
                        }
                        Text(isSubmitting ? "提交中…" : "修改密码并继续")
                    }
                }
                .buttonStyle(PrimaryActionButtonStyle(palette: palette))
                .disabled(isSubmitting)

                Button("退出登录") {
                    Task { await env.session.logout() }
                }
                .buttonStyle(.plain)
                .font(.subheadline)
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.top, 4)
            }
            .padding(24)
            .glassSurface(cornerRadius: 28, fill: palette.card)
            .padding(.horizontal, 20)
            .padding(.vertical, 40)
            .frame(maxWidth: 480)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(palette.background.ignoresSafeArea())
    }

    private func submit() async {
        guard !isSubmitting else { return }
        errorMessage = nil
        guard !oldPassword.isEmpty else {
            errorMessage = "请输入原密码"
            return
        }
        guard newPassword.count >= 6 && newPassword.count <= 30 else {
            errorMessage = "新密码长度需为 6–30 位"
            return
        }
        guard newPassword == confirmPassword else {
            errorMessage = "两次输入的新密码不一致"
            return
        }
        guard newPassword != oldPassword else {
            errorMessage = "新密码不能与原密码相同"
            return
        }
        isSubmitting = true
        defer { isSubmitting = false }
        do {
            try await env.session.changePassword(oldPassword: oldPassword, newPassword: newPassword)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
