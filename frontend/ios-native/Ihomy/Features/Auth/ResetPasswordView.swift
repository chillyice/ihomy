import SwiftUI
import UIKit

/// 找回密码 / 邮件链接重置密码(对应 Web `views/ResetPassword.vue`)。
/// token 模式:设置新密码 → POST /auth/reset-password {token,password}。
/// 无 token 模式:邮箱 + 验证码 → GET /auth/captcha、POST /auth/forgot-password {email,captchaId,captchaCode}。
struct ResetPasswordView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    let token: String?

    @State private var email = ""
    @State private var password = ""
    @State private var confirmPassword = ""
    @State private var captchaCode = ""
    @State private var captchaId = ""
    @State private var captchaImage = ""
    @State private var loading = false
    @State private var errorMessage: String?
    @State private var emailError: String?
    @State private var captchaError: String?
    @State private var passwordError: String?
    @State private var confirmError: String?

    @FocusState private var focus: Field?

    private enum Field: Hashable {
        case email, password, confirm, captcha
    }

    init(token: String? = nil) {
        self.token = token
    }

    private var hasToken: Bool {
        !(token ?? "").isEmpty
    }

    private var compact: Bool {
        horizontalSizeClass == .compact || env.layout.isMobileLayout
    }

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            AuthLoginBackground()
            GeometryReader { proxy in
                ScrollView {
                    card(palette: palette)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 16)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: proxy.size.height, alignment: .center)
                }
                .scrollDismissesKeyboard(.interactively)
            }
        }
        .task {
            if !hasToken { await loadCaptcha() }
        }
    }

    private func card(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            AuthWordmark(fontSize: compact ? 22 : 26)
                .frame(maxWidth: .infinity, alignment: .center)
            Text(hasToken ? "设置新密码" : "找回密码")
                .font(.system(size: 14))
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 8)
                .padding(.bottom, 24)

            if hasToken {
                resetForm(palette: palette)
            } else {
                forgotForm(palette: palette)
            }

            if let errorMessage {
                Text(errorMessage)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 10)
            }

            Button {
                dismiss()
            } label: {
                Text("返回登录")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.leafInk)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 18)
                    .frame(minHeight: 36)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, compact ? 20 : 28)
        .padding(.vertical, compact ? 24 : 32)
        .frame(maxWidth: 400)
        .authLoginCardSurface(palette: palette, cornerRadius: 16)
    }

    // MARK: - token 模式

    private func resetForm(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            AuthField(label: "新密码", error: passwordError) {
                SecureField("", text: $password, prompt: prompt("设置 6-30 位新密码", palette))
                    .textContentType(.newPassword)
                    .focused($focus, equals: .password)
                    .submitLabel(.next)
                    .onSubmit { focus = .confirm }
                    .onChange(of: password) { _, _ in passwordError = nil; errorMessage = nil }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("新密码")
            }
            AuthField(label: "确认新密码", error: confirmError) {
                SecureField("", text: $confirmPassword, prompt: prompt("请再次输入新密码", palette))
                    .textContentType(.newPassword)
                    .focused($focus, equals: .confirm)
                    .submitLabel(.done)
                    .onSubmit { Task { await submitReset() } }
                    .onChange(of: confirmPassword) { _, _ in confirmError = nil; errorMessage = nil }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("确认新密码")
            }
            Button {
                Task { await submitReset() }
            } label: {
                HStack(spacing: 8) {
                    if loading {
                        ProgressView().controlSize(.small).tint(palette.brandText)
                    }
                    Text("确定重置")
                        .font(.system(size: 14, weight: .semibold))
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(loading)
            .padding(.top, 8)
        }
    }

    // MARK: - 无 token 模式

    private func forgotForm(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("输入注册邮箱，我们会发送一封含重置链接的邮件。")
                .font(.system(size: 13))
                .lineSpacing(4)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.bottom, 2)

            AuthField(label: "邮箱", error: emailError) {
                TextField("", text: $email, prompt: prompt("邮箱即登录账号", palette))
                    .keyboardType(.emailAddress)
                    .textContentType(.username)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focus, equals: .email)
                    .submitLabel(.next)
                    .onSubmit { focus = .captcha }
                    .onChange(of: email) { _, _ in emailError = nil; errorMessage = nil }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("邮箱")
            }

            AuthField(label: "验证码", error: captchaError) {
                HStack(spacing: 10) {
                    TextField("", text: $captchaCode, prompt: prompt("输入右侧验证码", palette))
                        .textContentType(.oneTimeCode)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .focused($focus, equals: .captcha)
                        .submitLabel(.go)
                        .onSubmit { Task { await submitForgot() } }
                        .onChange(of: captchaCode) { _, _ in captchaError = nil; errorMessage = nil }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("验证码")
                    captchaButton(palette: palette)
                }
            }

            Button {
                Task { await submitForgot() }
            } label: {
                HStack(spacing: 8) {
                    if loading {
                        ProgressView().controlSize(.small).tint(palette.brandText)
                    }
                    Text("发送重置邮件")
                        .font(.system(size: 14, weight: .semibold))
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(loading)
            .padding(.top, 8)
        }
    }

    private func captchaButton(palette: ThemePalette) -> some View {
        Button {
            Task { await loadCaptcha() }
        } label: {
            ZStack {
                RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 8, style: .continuous)
                    .fill(palette.card)
                if let image = decodeCaptchaImage(captchaImage) {
                    Image(uiImage: image)
                        .resizable()
                        .interpolation(.medium)
                        .scaledToFit()
                        .padding(2)
                } else {
                    Text("刷新验证码")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            .frame(width: 118, height: 42)
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 8, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("验证码，点击刷新")
        .accessibilityHint("点击图片刷新验证码")
    }

    private func prompt(_ text: String, _ palette: ThemePalette) -> Text {
        Text(text).foregroundStyle(palette.textTertiary)
    }

    private func decodeCaptchaImage(_ dataURL: String) -> UIImage? {
        guard let comma = dataURL.firstIndex(of: ",") else { return nil }
        let base64 = String(dataURL[dataURL.index(after: comma)...])
        guard let data = Data(base64Encoded: base64, options: .ignoreUnknownCharacters) else { return nil }
        return UIImage(data: data)
    }

    // MARK: - 请求

    private func loadCaptcha() async {
        do {
            let data: CaptchaResponse = try await env.http.get("/auth/captcha")
            captchaId = data.captchaId
            captchaImage = data.image
            captchaCode = ""
        } catch {
            // Web 端加载失败静默,保持空图可点击重试
        }
    }

    private func submitForgot() async {
        guard !loading else { return }
        errorMessage = nil
        emailError = nil
        captchaError = nil
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCaptcha = captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedEmail.isEmpty {
            emailError = "请输入邮箱"
        } else if trimmedEmail.range(of: "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$", options: .regularExpression) == nil {
            emailError = "邮箱格式不正确"
        }
        if trimmedCaptcha.isEmpty { captchaError = "请输入验证码" }
        guard emailError == nil && captchaError == nil else { return }

        loading = true
        defer { loading = false }
        do {
            try await env.http.postVoid(
                "/auth/forgot-password",
                body: ForgotPasswordRequest(email: trimmedEmail, captchaId: captchaId, captchaCode: trimmedCaptcha)
            )
            env.showMobileToast("若该邮箱已注册，重置邮件已发送，请查收（30 分钟内有效）", style: .success)
            await loadCaptcha()
        } catch {
            // 验证码一次性:失败后刷新
            errorMessage = apiMessage(error)
            await loadCaptcha()
        }
    }

    private func submitReset() async {
        guard !loading, let token else { return }
        errorMessage = nil
        passwordError = nil
        confirmError = nil
        if password.count < 6 || password.count > 30 {
            passwordError = "密码长度 6-30 位"
        }
        if confirmPassword.isEmpty || confirmPassword != password {
            confirmError = "两次输入的密码不一致"
        }
        guard passwordError == nil && confirmError == nil else { return }

        loading = true
        defer { loading = false }
        do {
            try await env.http.postVoid(
                "/auth/reset-password",
                body: ResetPasswordRequest(token: token, password: password)
            )
            env.showMobileToast("密码已重置，请用新密码登录", style: .success)
            dismiss()
        } catch {
            errorMessage = apiMessage(error)
        }
    }
}

private struct ForgotPasswordRequest: Encodable {
    let email: String
    let captchaId: String
    let captchaCode: String
}

private struct ResetPasswordRequest: Encodable {
    let token: String
    let password: String
}
