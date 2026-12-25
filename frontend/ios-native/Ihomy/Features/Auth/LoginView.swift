import SwiftUI
import UIKit

struct LoginView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var email = ""
    @State private var password = ""
    @State private var captchaCode = ""
    @State private var captcha: CaptchaResponse?
    @State private var isLoadingCaptcha = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @FocusState private var focusedField: Field?

    private enum Field: Hashable {
        case email, password, captcha
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(spacing: 24) {
                header(palette: palette)
                formCard(palette: palette)
                footer(palette: palette)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 32)
            .frame(maxWidth: 480)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(palette.background.ignoresSafeArea())
        .task { await loadCaptcha() }
    }

    private func header(palette: ThemePalette) -> some View {
        VStack(spacing: 10) {
            ZStack {
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(palette.brand.opacity(0.14))
                Image(systemName: "house.fill")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 68, height: 68)
            Text("ihomy")
                .font(.largeTitle.weight(.bold))
                .foregroundStyle(palette.text)
            Text("家庭内容共享空间")
                .font(.subheadline)
                .foregroundStyle(palette.textSecondary)
        }
    }

    private func formCard(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("登录")
                .font(.title3.weight(.semibold))
                .foregroundStyle(palette.text)

            TextField("邮箱", text: $email)
                .textContentType(.username)
                .keyboardType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .focused($focusedField, equals: .email)
                .submitLabel(.next)
                .onSubmit { focusedField = .password }
                .ihomyField(palette: palette)

            SecureField("密码", text: $password)
                .textContentType(.password)
                .focused($focusedField, equals: .password)
                .submitLabel(.next)
                .onSubmit { focusedField = .captcha }
                .ihomyField(palette: palette)

            HStack(spacing: 12) {
                TextField("图形验证码", text: $captchaCode)
                    .textContentType(.oneTimeCode)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focusedField, equals: .captcha)
                    .submitLabel(.go)
                    .onSubmit { Task { await submit() } }
                    .ihomyField(palette: palette)

                Button {
                    Task { await loadCaptcha() }
                } label: {
                    captchaThumb(palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("刷新图形验证码")
            }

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
                    Text(isSubmitting ? "登录中…" : "登录")
                }
            }
            .buttonStyle(PrimaryActionButtonStyle(palette: palette))
            .disabled(isSubmitting)
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glassSurface(cornerRadius: 28, fill: palette.card)
    }

    private func captchaThumb(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        return ZStack {
            shape.fill(palette.card)
            if let captcha, let image = decodeCaptchaImage(captcha.image) {
                Image(uiImage: image)
                    .resizable()
                    .interpolation(.none)
                    .scaledToFit()
                    .padding(4)
            } else if isLoadingCaptcha {
                ProgressView()
                    .tint(palette.brand)
            } else {
                Image(systemName: "arrow.clockwise")
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .frame(width: 112, height: 44)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private func footer(palette: ThemePalette) -> some View {
        Text("V\(AppConfig.appVersion) (\(AppConfig.buildNumber))")
            .font(.caption)
            .foregroundStyle(palette.textTertiary)
    }

    private func decodeCaptchaImage(_ dataURL: String) -> UIImage? {
        let base64: String
        if let comma = dataURL.firstIndex(of: ",") {
            base64 = String(dataURL[dataURL.index(after: comma)...])
        } else {
            base64 = dataURL
        }
        guard let data = Data(base64Encoded: base64) else { return nil }
        return UIImage(data: data)
    }

    private func loadCaptcha() async {
        guard !isLoadingCaptcha else { return }
        isLoadingCaptcha = true
        defer { isLoadingCaptcha = false }
        do {
            captcha = try await env.session.fetchCaptcha()
            captchaCode = ""
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func submit() async {
        guard !isSubmitting else { return }
        errorMessage = nil
        guard !email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, !password.isEmpty else {
            errorMessage = "请输入邮箱和密码"
            return
        }
        guard let captcha else {
            errorMessage = "验证码尚未加载，请点击图片刷新"
            return
        }
        guard !captchaCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            errorMessage = "请输入图形验证码"
            return
        }
        isSubmitting = true
        defer { isSubmitting = false }
        do {
            try await env.session.login(email: email, password: password, captchaId: captcha.captchaId, captchaCode: captchaCode)
        } catch {
            errorMessage = error.localizedDescription
            await loadCaptcha()
        }
    }
}
