import SwiftUI

/// 首次登录强制改密(对应 Web `ChangePasswordDialog.vue`)。
struct ForcePasswordChangeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var oldPassword = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @State private var fieldErrors: [Field: String] = [:]
    @FocusState private var focusedField: Field?

    private enum Field: Hashable {
        case old, new, confirm
    }

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            AuthLoginBackground()
            GeometryReader { proxy in
                ScrollView {
                    card(palette: palette)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 24)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: proxy.size.height, alignment: .center)
                }
                .scrollDismissesKeyboard(.interactively)
            }
        }
    }

    private func card(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("首次登录需修改密码")
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(palette.text)
            Text("为保障账号安全，请设置新密码后继续使用。")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
                .padding(.bottom, 16)

            VStack(alignment: .leading, spacing: 18) {
                AuthField(label: "原密码", error: fieldErrors[.old]) {
                    SecureField("", text: $oldPassword, prompt: prompt("请输入密码", palette))
                        .textContentType(.password)
                        .focused($focusedField, equals: .old)
                        .submitLabel(.next)
                        .onSubmit { focusedField = .new }
                        .onChange(of: oldPassword) { _, _ in clearError(.old) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("原密码")
                }

                AuthField(label: "新密码", error: fieldErrors[.new]) {
                    SecureField("", text: $newPassword, prompt: prompt("密码长度 6-30 位", palette))
                        .textContentType(.newPassword)
                        .focused($focusedField, equals: .new)
                        .submitLabel(.next)
                        .onSubmit { focusedField = .confirm }
                        .onChange(of: newPassword) { _, _ in
                            clearError(.new)
                            if fieldErrors[.confirm] != nil {
                                fieldErrors[.confirm] = nil
                            }
                        }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("新密码")
                }

                AuthField(label: "确认新密码", error: fieldErrors[.confirm]) {
                    SecureField("", text: $confirmPassword)
                        .textContentType(.newPassword)
                        .focused($focusedField, equals: .confirm)
                        .submitLabel(.go)
                        .onSubmit { Task { await submit() } }
                        .onChange(of: confirmPassword) { _, _ in clearError(.confirm) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("确认新密码")
                }

                if let errorMessage {
                    Text(errorMessage)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }

                HStack(spacing: 12) {
                    Button {
                        Task { await env.signOut() }
                    } label: {
                        Text("退出登录")
                    }
                    .buttonStyle(AuthSecondaryButtonStyle(palette: palette))
                    .disabled(isSubmitting)
                    .opacity(isSubmitting ? 0.55 : 1)

                    Button {
                        Task { await submit() }
                    } label: {
                        HStack(spacing: 8) {
                            if isSubmitting {
                                ProgressView()
                                    .tint(palette.brandText)
                            }
                            Text("确定修改")
                        }
                    }
                    .buttonStyle(PrimaryActionButtonStyle(palette: palette))
                    .disabled(isSubmitting)
                    .opacity(isSubmitting ? 0.55 : 1)
                }
                .padding(.top, 4)
            }
        }
        .padding(20)
        .frame(maxWidth: 420, alignment: .leading)
        .authLoginCardSurface(palette: palette, cornerRadius: 16)
    }

    private func prompt(_ text: String, _ palette: ThemePalette) -> Text {
        Text(text).foregroundStyle(palette.textTertiary)
    }

    private func clearError(_ field: Field) {
        if fieldErrors[field] != nil {
            fieldErrors[field] = nil
        }
        if errorMessage != nil {
            errorMessage = nil
        }
    }

    private func validate() -> Bool {
        var errors: [Field: String] = [:]
        if oldPassword.isEmpty {
            errors[.old] = "请输入原密码"
        }
        if newPassword.isEmpty {
            errors[.new] = "请输入新密码"
        } else if newPassword.count < 6 || newPassword.count > 30 {
            errors[.new] = "密码长度 6-30 位"
        }
        if confirmPassword.isEmpty {
            errors[.confirm] = "请再次输入新密码"
        } else if confirmPassword != newPassword {
            errors[.confirm] = "两次输入的密码不一致"
        }

        fieldErrors = errors
        if let first = [Field.old, .new, .confirm].first(where: { errors[$0] != nil }) {
            focusedField = first
            return false
        }
        return true
    }

    private func submit() async {
        guard !isSubmitting else { return }
        errorMessage = nil
        guard validate() else { return }
        isSubmitting = true
        defer { isSubmitting = false }
        do {
            try await env.session.changePassword(oldPassword: oldPassword, newPassword: newPassword)
            oldPassword = ""
            newPassword = ""
            confirmPassword = ""
            fieldErrors = [:]
            focusedField = nil
            env.showMobileToast("密码修改成功", style: .success)
        } catch {
            errorMessage = apiMessage(error)
        }
    }
}

private struct AuthSecondaryButtonStyle: ButtonStyle {
    let palette: ThemePalette

    func makeBody(configuration: Configuration) -> some View {
        let radius: CGFloat = palette.isWarm ? 11 : 14
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return configuration.label
            .font(palette.isWarm ? .system(size: 15, weight: .semibold) : .headline)
            .foregroundStyle(palette.text)
            .frame(maxWidth: .infinity)
            .padding(.vertical, palette.isWarm ? 11 : 13)
            .background(
                configuration.isPressed ? palette.cardSecondary : palette.card,
                in: shape
            )
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }
}
