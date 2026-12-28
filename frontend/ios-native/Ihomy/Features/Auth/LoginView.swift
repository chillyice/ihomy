import SwiftUI
import UIKit

// MARK: - 登录 / 注册

struct LoginView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var isRegister = false
    @State private var regMode: RegMode = .create

    @State private var familyName = ""
    @State private var inviteCode = ""
    @State private var email = ""
    @State private var password = ""
    @State private var confirmPassword = ""
    @State private var captchaCode = ""
    @State private var privacyVersion = ""

    @State private var captcha: CaptchaResponse?
    @State private var isLoadingCaptcha = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @State private var successMessage: String?
    @State private var fieldErrors: [Field: String] = [:]
    @State private var agreementReloadToken = 0

    @State private var showDemo = false
    @State private var showPrivacy = false
    @State private var showAppDownload = false
    @State private var showResetPassword = false
    @State private var resetToken: String?

    @FocusState private var focusedField: Field?

    private enum Field: Hashable {
        case familyName, inviteCode, email, password, confirmPassword, captcha
    }

    private enum RegMode: Hashable {
        case create, join
    }

    var body: some View {
        let palette = env.theme.palette
        AuthVisitorFrame(title: "登录", returnToLogin: isRegister ? {
            if !isSubmitting { toggleMode() }
        } : nil) {
            ZStack {
                AuthLoginBackground()
                GeometryReader { proxy in
                    ScrollView {
                        loginCard(palette: palette)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 16)
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: proxy.size.height, alignment: .center)
                    }
                    .scrollDismissesKeyboard(.interactively)
                }
            }
        }
        .task { await loadCaptcha() }
        .fullScreenCover(isPresented: $showDemo) { DemoWorkspaceView() }
        .sheet(isPresented: $showAppDownload) {
            NavigationStack {
                AppDownloadView()
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("完成") { showAppDownload = false }
                        }
                    }
            }
        }
        .sheet(isPresented: $showPrivacy) {
            LoginPrivacyView()
        }
        .fullScreenCover(isPresented: $showResetPassword, onDismiss: { resetToken = nil }) {
            ResetPasswordView(token: resetToken)
        }
        .onAppear { consumeAuthEntry() }
        .onChange(of: env.router.pendingLoginQuery) { _, _ in consumeAuthEntry() }
        .onChange(of: env.router.pendingResetPassword) { _, _ in consumeAuthEntry() }
    }

    /// 消费未登录深链:对应 Web `Login.vue` 对 `route.query.register / invite / privacy` 的处理。
    private func consumeAuthEntry() {
        let query = env.router.pendingLoginQuery
        if !query.isEmpty {
            let invite = query["invite"] ?? ""
            if query["register"] == "1" || !invite.isEmpty {
                isRegister = true
                regMode = invite.isEmpty ? .create : .join
                if !invite.isEmpty { inviteCode = invite }
            }
            if query["privacy"] == "1" {
                showPrivacy = true
            }
            env.router.pendingLoginQuery = [:]
        }
        if env.router.pendingResetPassword {
            resetToken = env.router.pendingResetToken
            showResetPassword = true
            env.router.pendingResetPassword = false
            env.router.pendingResetToken = nil
        }
    }

    // MARK: - 卡片

    private func loginCard(palette: ThemePalette) -> some View {
        let compact = horizontalSizeClass == .compact
        return VStack(alignment: .leading, spacing: 0) {
            AuthWordmark(fontSize: compact ? 22 : 26)
                .frame(maxWidth: .infinity, alignment: .center)
            Text(isRegister ? "注册 ihomy 账号" : "欢迎回家")
                .font(.system(size: 14))
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 8)
                .padding(.bottom, 24)
            if !isRegister {
                Button {
                    focusedField = nil
                    showDemo = true
                } label: {
                    Label("日常家庭 · 打开演示工作区", systemImage: "rectangle.2.swap")
                        .font(.subheadline)
                        .foregroundStyle(palette.leafInk)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.plain)
                .disabled(isSubmitting)
            }
            form(palette: palette)
            if !isRegister {
                loginLinks(palette: palette)
            }
            Button {
                toggleMode()
            } label: {
                Text(isRegister ? "已有账号？去登录" : "没有账号？立即注册")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.leafInk)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 18)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(isSubmitting)
        }
        .padding(.horizontal, compact ? 20 : 28)
        .padding(.vertical, compact ? 24 : 32)
        .frame(maxWidth: 400)
        .authLoginCardSurface(palette: palette, cornerRadius: 16)
    }

    private func form(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            if isRegister {
                regModeControl(palette: palette)
            }

            if isRegister && regMode == .create {
                AuthField(label: "家庭名称", error: fieldErrors[.familyName]) {
                    TextField("", text: $familyName, prompt: prompt("如：张家的小院", palette))
                        .autocorrectionDisabled()
                        .focused($focusedField, equals: .familyName)
                        .submitLabel(.next)
                        .onSubmit { focusedField = .email }
                        .onChange(of: familyName) { _, _ in clearError(.familyName) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("家庭名称")
                }
            }

            if isRegister && regMode == .join {
                AuthField(label: "邀请码", error: fieldErrors[.inviteCode]) {
                    TextField("", text: $inviteCode, prompt: prompt("输入家人分享给你的邀请码", palette))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .focused($focusedField, equals: .inviteCode)
                        .submitLabel(.next)
                        .onSubmit { focusedField = .email }
                        .onChange(of: inviteCode) { _, _ in clearError(.inviteCode) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("邀请码")
                }
            }

            AuthField(label: "邮箱", error: fieldErrors[.email]) {
                TextField("", text: $email, prompt: prompt("邮箱即登录账号", palette))
                    .keyboardType(.emailAddress)
                    .textContentType(.username)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focusedField, equals: .email)
                    .submitLabel(.next)
                    .onSubmit { focusedField = .password }
                    .onChange(of: email) { _, _ in clearError(.email) }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("邮箱")
            }

            AuthField(label: "密码", error: fieldErrors[.password]) {
                SecureField("", text: $password, prompt: prompt("请输入密码", palette))
                    .textContentType(isRegister ? .newPassword : .password)
                    .focused($focusedField, equals: .password)
                    .submitLabel(.next)
                    .onSubmit {
                        if isRegister {
                            focusedField = .confirmPassword
                        } else {
                            focusedField = .captcha
                        }
                    }
                    .onChange(of: password) { _, _ in
                        clearError(.password)
                        if fieldErrors[.confirmPassword] != nil {
                            fieldErrors[.confirmPassword] = nil
                        }
                    }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("密码")
            }

            if isRegister {
                AuthField(label: "确认密码", error: fieldErrors[.confirmPassword]) {
                    SecureField("", text: $confirmPassword, prompt: prompt("请再次输入密码", palette))
                        .textContentType(.newPassword)
                        .focused($focusedField, equals: .confirmPassword)
                        .submitLabel(.next)
                        .onSubmit { focusedField = .captcha }
                        .onChange(of: confirmPassword) { _, _ in clearError(.confirmPassword) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("确认密码")
                }
            }

            AuthField(label: "验证码", error: fieldErrors[.captcha]) {
                HStack(spacing: 10) {
                    TextField("", text: $captchaCode, prompt: prompt(AuthInputRules.captchaPrompt, palette))
                        .textContentType(.oneTimeCode)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .focused($focusedField, equals: .captcha)
                        .submitLabel(.go)
                        .onSubmit { Task { await submit() } }
                        .onChange(of: captchaCode) { _, _ in clearError(.captcha) }
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .ihomyField(palette: palette)
                        .accessibilityLabel("验证码")
                    captchaButton(palette: palette)
                }
            }

            if isRegister {
                RegistrationAgreementView(
                    privacyVersion: $privacyVersion,
                    reloadTrigger: agreementReloadToken
                )
            }

            if let successMessage {
                HStack(spacing: 8) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.green)
                    Text(successMessage)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(10)
                .background(palette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }

            if let errorMessage {
                Text(errorMessage)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            submitButton(palette: palette)
        }
    }

    // MARK: - 注册模式

    private func regModeControl(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 6, style: .continuous)
        return HStack(spacing: 0) {
            regModeButton("创建新家庭", value: .create, palette: palette)
            regModeButton("用邀请码加入", value: .join, palette: palette)
        }
        .fixedSize(horizontal: false, vertical: true)
        .disabled(isSubmitting)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private func regModeButton(_ title: String, value: RegMode, palette: ThemePalette) -> some View {
        let selected = regMode == value
        return Button {
            guard regMode != value else { return }
            regMode = value
            fieldErrors[.familyName] = nil
            fieldErrors[.inviteCode] = nil
            errorMessage = nil
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(selected ? palette.brandText : palette.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity, minHeight: horizontalSizeClass == .compact ? 44 : 34)
                .background(selected ? palette.brand : palette.card)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    // MARK: - 验证码

    private func captchaButton(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 4, style: .continuous)
        return Button {
            Task { await loadCaptcha() }
        } label: {
            Group {
                if let captcha, let image = decodeCaptchaImage(captcha.image) {
                    Image(uiImage: image)
                        .resizable()
                        .interpolation(.none)
                        .scaledToFit()
                        .frame(height: 32)
                } else if isLoadingCaptcha {
                    ProgressView()
                        .controlSize(.small)
                        .tint(palette.brand)
                        .frame(width: 96, height: 32)
                } else {
                    Text("点击刷新")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 96, height: 32)
                }
            }
            .background(palette.card, in: shape)
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(isLoadingCaptcha || isSubmitting)
        .accessibilityLabel("验证码，点击刷新")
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

    private func loadCaptcha(reportError: Bool = true) async {
        guard !isLoadingCaptcha else { return }
        isLoadingCaptcha = true
        captcha = nil
        captchaCode = ""
        defer { isLoadingCaptcha = false }
        do {
            captcha = try await env.session.fetchCaptcha()
        } catch {
            if reportError {
                errorMessage = apiMessage(error)
            }
        }
    }

    // MARK: - 底部链接

    private func loginLinks(palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            linkButton("忘记密码？", palette: palette) {
                resetToken = nil
                showResetPassword = true
            }
            linkSeparator(palette: palette)
            linkButton("隐私协议与注销进度", palette: palette) {
                showPrivacy = true
            }
            linkSeparator(palette: palette)
            linkButton("获取 App", palette: palette) {
                showAppDownload = true
            }
        }
        .frame(maxWidth: .infinity)
        .disabled(isSubmitting)
        .padding(.top, 5)
    }

    private func linkButton(_ title: String, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .padding(.horizontal, 10)
                .frame(minHeight: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func linkSeparator(palette: ThemePalette) -> some View {
        Rectangle()
            .fill(palette.border)
            .frame(width: 1, height: 14)
    }

    // MARK: - 提交

    private func submitButton(palette: ThemePalette) -> some View {
        let waitingAgreement = isRegister && privacyVersion.isEmpty
        return Button {
            Task { await submit() }
        } label: {
            HStack(spacing: 8) {
                if isSubmitting {
                    ProgressView()
                        .tint(palette.brandText)
                }
                Text(isRegister ? "注册" : "登录")
            }
        }
        .buttonStyle(PrimaryActionButtonStyle(palette: palette))
        .disabled(isSubmitting || waitingAgreement || captcha == nil)
        .opacity(isSubmitting || waitingAgreement || captcha == nil ? 0.55 : 1)
        .padding(.top, 8)
    }

    private func toggleMode() {
        privacyVersion = ""
        isRegister.toggle()
        errorMessage = nil
        successMessage = nil
        fieldErrors = [:]
        focusedField = nil
        email = ""
        password = ""
        confirmPassword = ""
        captchaCode = ""
        if isRegister {
            familyName = ""
            inviteCode = ""
        }
        Task { await loadCaptcha() }
    }

    private func clearError(_ field: Field) {
        if fieldErrors[field] != nil {
            fieldErrors[field] = nil
        }
        if errorMessage != nil {
            errorMessage = nil
        }
    }

    private func prompt(_ text: String, _ palette: ThemePalette) -> Text {
        Text(text).foregroundStyle(palette.textTertiary)
    }

    private func validate() -> Bool {
        var errors: [Field: String] = [:]
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCaptcha = captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)

        if isRegister && regMode == .create,
           familyName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            errors[.familyName] = "请输入家庭名称"
        }
        if isRegister && regMode == .join,
           inviteCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            errors[.inviteCode] = "请输入邀请码"
        }
        if trimmedEmail.isEmpty {
            errors[.email] = "请输入注册邮箱"
        } else if trimmedEmail.utf16.count > 100 || !isValidEmail(trimmedEmail) {
            errors[.email] = "邮箱格式不正确"
        }
        if password.isEmpty {
            errors[.password] = "请输入密码"
        } else if isRegister && !AuthInputRules.validNewPassword(password) {
            errors[.password] = "密码长度 6-30 位"
        }
        if isRegister {
            if confirmPassword.isEmpty {
                errors[.confirmPassword] = "请再次输入密码"
            } else if confirmPassword != password {
                errors[.confirmPassword] = "两次输入的密码不一致"
            }
        }
        if trimmedCaptcha.isEmpty {
            errors[.captcha] = "请输入验证码"
        }

        fieldErrors = errors
        if let first = [Field.familyName, .inviteCode, .email, .password, .confirmPassword, .captcha]
            .first(where: { errors[$0] != nil }) {
            focusedField = first
            return false
        }
        return true
    }

    private func isValidEmail(_ value: String) -> Bool {
        let pattern = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"
        return value.range(of: pattern, options: .regularExpression) != nil
    }

    private func submit() async {
        guard !isSubmitting else { return }
        if isRegister && privacyVersion.isEmpty { return }
        errorMessage = nil
        successMessage = nil
        guard validate() else { return }
        guard let captcha else {
            errorMessage = "验证码尚未加载，请点击图片刷新"
            await loadCaptcha(reportError: false)
            return
        }

        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCaptcha = captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
        isSubmitting = true
        defer { isSubmitting = false }

        do {
            if isRegister {
                let payload = AuthRegisterRequest(
                    privacyAccepted: true,
                    privacyVersion: privacyVersion,
                    email: trimmedEmail,
                    password: password,
                    confirmPassword: confirmPassword,
                    captchaId: captcha.captchaId,
                    captchaCode: trimmedCaptcha,
                    familyName: regMode == .create ? familyName.trimmingCharacters(in: .whitespacesAndNewlines) : "",
                    inviteCode: regMode == .join
                        ? inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
                        : ""
                )
                try await env.http.postVoid("/auth/register", body: payload)
                let hint = regMode == .create ? "家庭创建成功，请登录" : "已加入家庭，请登录"
                successMessage = hint
                env.showMobileToast(hint, style: .success)
                isRegister = false
                privacyVersion = ""
                password = ""
                confirmPassword = ""
                captchaCode = ""
                fieldErrors = [:]
                focusedField = nil
                await loadCaptcha(reportError: false)
            } else {
                try await env.session.login(
                    email: trimmedEmail,
                    password: password,
                    captchaId: captcha.captchaId,
                    captchaCode: trimmedCaptcha
                )
                env.showMobileToast("登录成功", style: .success)
            }
        } catch {
            if isRegister {
                agreementReloadToken += 1
            }
            errorMessage = apiMessage(error)
            await loadCaptcha(reportError: false)
        }
    }
}

// MARK: - 注册请求 DTO(与后端 RegisterDTO 对齐)

struct AuthRegisterRequest: Encodable {
    let privacyAccepted: Bool
    let privacyVersion: String
    let email: String
    let password: String
    let confirmPassword: String
    let captchaId: String
    let captchaCode: String
    let familyName: String
    let inviteCode: String
}

// MARK: - 背景(对应 Web `.login-page` / `.bg-blobs`)

struct AuthLoginBackground: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        let dark = env.theme.mode == .dusk
        ZStack {
            LinearGradient(
                colors: gradientColors(palette: palette, dark: dark),
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            if !palette.isWarm && !palette.isLiquid {
                AuthLoginBlobs(dark: dark)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }

    private func gradientColors(palette: ThemePalette, dark: Bool) -> [Color] {
        if dark || palette.isLiquid {
            return [palette.background, palette.backgroundSecondary, palette.card]
        }
        return [Color(hex: 0xEDE4D3), Color(hex: 0xE2D8C4), Color(hex: 0xD6CBB4)]
    }
}

private struct AuthLoginBlobs: View {
    let dark: Bool

    private struct Blob {
        let color: UInt32
        let top: CGFloat
        let left: CGFloat
        let size: CGFloat
    }

    private static let blobs: [Blob] = [
        Blob(color: 0x9CD0B5, top: 0.08, left: 0.06, size: 340),
        Blob(color: 0xEDDB8C, top: 0.55, left: 0.62, size: 300),
        Blob(color: 0xECC0AC, top: 0.70, left: 0.12, size: 260),
        Blob(color: 0xA8C9DE, top: 0.15, left: 0.70, size: 280)
    ]

    var body: some View {
        GeometryReader { geo in
            ZStack {
                ForEach(Array(Self.blobs.enumerated()), id: \.offset) { _, blob in
                    Circle()
                        .fill(Color(hex: blob.color))
                        .frame(width: blob.size, height: blob.size)
                        .position(
                            x: geo.size.width * blob.left + blob.size / 2,
                            y: geo.size.height * blob.top + blob.size / 2
                        )
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .blur(radius: 60)
            .opacity(dark ? 0.1 : 0.4)
            .clipped()
        }
    }
}

// MARK: - 品牌字标(对应 Web `IhomyWordmark.vue`)

struct AuthWordmark: View {
    @Environment(AppEnvironment.self) private var env
    let fontSize: CGFloat

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .center, spacing: fontSize * 0.3) {
            AuthAppIcon(size: fontSize * 1.25, palette: palette)
            Text("ihomy")
                .font(.system(size: fontSize, weight: .bold))
                .foregroundStyle(env.theme.primaryColor)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("ihomy")
    }
}

struct AuthAppIcon: View {
    let size: CGFloat
    let palette: ThemePalette
    var cornerRadius: CGFloat? = nil

    var body: some View {
        let radius = cornerRadius ?? size * 0.22
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        Image("preview-window-dark")
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: size, height: size)
            .clipShape(shape)
            .accessibilityHidden(true)
    }
}

// MARK: - 登录卡片承托面(纸卡 / 玻璃)

struct AuthLoginCardModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let palette: ThemePalette
    let cornerRadius: CGFloat

    @ViewBuilder
    func body(content: Content) -> some View {
        let radius = palette.isLiquid ? 24 : cornerRadius
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        if palette.isWarm {
            content
                .background {
                    WarmPaperSurfaceBackground(palette: palette)
                }
                .clipShape(shape)
                .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
                .shadow(color: WarmPaper.shadow(palette), radius: 20, x: 0, y: 12)
                .shadow(color: WarmPaper.softShadow(palette), radius: 3, x: 0, y: 2)
        } else if palette.isLiquid {
            content.background(palette.card, in: shape)
        } else {
            content
                .background(palette.card, in: shape)
                .overlay(
                    shape.strokeBorder(
                        env.theme.mode == .dusk ? Color.white.opacity(0.12) : Color.white.opacity(0.5),
                        lineWidth: 1
                    )
                )
        }
    }
}

extension View {
    func authLoginCardSurface(palette: ThemePalette, cornerRadius: CGFloat = 16) -> some View {
        modifier(AuthLoginCardModifier(palette: palette, cornerRadius: cornerRadius))
    }
}

// MARK: - 表单字段(标签置顶 + 字段错误)

struct AuthField<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    var error: String?
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Text("*")
                    .foregroundStyle(palette.danger)
                    .accessibilityHidden(true)
                Text(label)
                    .foregroundStyle(palette.isWarm ? palette.text : palette.textSecondary)
            }
            .font(.system(size: 14))
            .accessibilityElement(children: .combine)
            .accessibilityLabel("\(label)，必填")
            content()
            if let error, !error.isEmpty {
                Text(error)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
