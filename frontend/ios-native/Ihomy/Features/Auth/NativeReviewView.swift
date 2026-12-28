import SwiftUI

/// The daily AppEnvironment is never used for account data or routing.
@MainActor
struct NativeReviewView: View {
    let origin: URL
    @Environment(\.scenePhase) private var scenePhase
    @State private var workspace: NativeReviewWorkspace?
    @State private var captcha: CaptchaResponse?
    @State private var email = ""
    @State private var password = ""
    @State private var code = ""
    @State private var checked = false
    @State private var pending: AuthStorePolicy?
    @State private var members: [MemberItem] = []
    @State private var albums: [AlbumSummary]?
    @State private var photos: [PhotoItem] = []
    @State private var preview: UIImage?
    @State private var plans: [PlanItem] = []
    @State private var loaded = false
    @State private var stopped = false
    @State private var busy = true
    @State private var job: Task<Void, Never>?

    var body: some View {
        List {
            Section {
                Label("原生演示 · 仅使用虚构数据", systemImage: "person.2")
                Text(origin.absoluteString).font(.footnote).foregroundStyle(.secondary)
            }
            if stopped {
                Text("演示已停止。请退出演示，核对环境、账号与验证码后重新进入。")
            } else if busy {
                ProgressView("正在验证演示工作区…")
            } else if let pending {
                Section("协议更新") {
                    AuthAgreementTextView(policy: pending)
                    Toggle("我已阅读并同意以上协议", isOn: $checked)
                    Button("同意并继续") {
                        run { current in
                            guard checked, let version = pending.agreement?.version else { throw APIError.invalidURL }
                            try await reload(current, accepting: version)
                        }
                    }.disabled(!checked)
                }
            } else if loaded {
                Section("家庭成员") {
                    ForEach(members) { member in
                        Label(member.displayName, systemImage: "person.crop.circle")
                    }
                }
                albumSection
                Section("家庭计划") {
                    ForEach(plans) { plan in
                        Button {
                            run { current in
                                try await current.save(plan)
                                try await reload(current)
                            }
                        } label: {
                            Label(plan.title, systemImage: plan.status == "DONE" ? "checkmark.circle.fill" : "circle")
                        }
                        .disabled(plan.readOnly == true || !["ACTIVE", "DONE"].contains(plan.status))
                    }
                    Button("添加计划「一起准备周末早餐」") {
                        run { current in
                            try await current.save(nil)
                            try await reload(current)
                        }
                    }
                    Button("刷新家庭数据") { run { try await reload($0) } }
                }
            } else if let captcha {
                Section("演示账号") {
                    TextField("演示邮箱", text: $email)
                        .keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("演示密码", text: $password)
                    Button {
                        run { current in
                            code = ""
                            self.captcha = try await current.captcha()
                        }
                    } label: {
                        if let data = Data(base64Encoded: String(captcha.image.split(separator: ",").last ?? "")),
                           let image = UIImage(data: data) {
                            Image(uiImage: image).accessibilityLabel("验证码，点击刷新")
                        } else {
                            Text("重新获取验证码")
                        }
                    }
                    TextField("验证码", text: $code).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("登录演示工作区") {
                        run { current in
                            let input = LoginRequest(email: email, password: password,
                                                     captchaId: captcha.captchaId, captchaCode: code)
                            clearForm()
                            try await current.login(input)
                            try await reload(current)
                        }
                    }.disabled(email.isEmpty || password.isEmpty || code.isEmpty)
                }
            }
        }
        .privacySensitive()
        .redacted(reason: scenePhase == .active ? [] : .privacy)
        .onAppear {
            guard job == nil, !stopped else { return }
            job = Task {
                do {
                    let connection = try await NativeReviewConnection.open(origin)
                    guard !stopped, !Task.isCancelled else {
                        connection.network.invalidateAndCancel()
                        return
                    }
                    let current = NativeReviewWorkspace(connection)
                    workspace = current
                    let image = try await current.captcha()
                    try Task.checkCancellation()
                    captcha = image
                    busy = false
                } catch { stop() }
            }
        }
        .onDisappear { stop() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { stop() }
        }
    }

    private var albumSection: some View {
        Section("家庭相册") {
            if let albums {
                ForEach(albums) { album in
                    Button(album.name) {
                        run { current in
                            preview = nil
                            photos = try await current.photos(in: album)
                        }
                    }
                }
                ForEach(photos) { photo in
                    Button(photo.title ?? "查看照片 \(photo.id)") {
                        run { current in
                            let data = try await current.preview(photo)
                            guard let image = UIImage(data: data) else { throw APIError.invalidURL }
                            preview = image
                        }
                    }
                }
                if let preview {
                    Image(uiImage: preview).resizable().scaledToFit().accessibilityLabel("演示相册照片")
                }
                Button("收起相册") { clearAlbum() }
            } else {
                Button("浏览演示相册") {
                    run { current in albums = try await current.albums() }
                }
            }
        }
    }

    private func clearAlbum() {
        albums = nil
        photos = []
        preview = nil
    }

    private func run(_ action: @escaping @MainActor (NativeReviewWorkspace) async throws -> Void) {
        guard let workspace, !busy, !stopped else { return }
        busy = true
        job = Task {
            do {
                try await action(workspace)
                try Task.checkCancellation()
                busy = false
            } catch { stop() }
        }
    }

    private func reload(_ current: NativeReviewWorkspace, accepting version: String? = nil) async throws {
        let consent = try await current.consent(accept: version)
        checked = false
        loaded = false
        members = []
        plans = []
        clearAlbum()
        pending = consent.accepted ? nil : consent.policy
        guard consent.accepted else { return }
        let result = try await current.dashboard()
        members = result.0
        plans = result.1
        loaded = true
    }

    private func clearForm() {
        captcha = nil
        password = ""
        code = ""
        email = ""
    }

    private func stop() {
        stopped = true
        job?.cancel()
        job = nil
        workspace?.close()
        workspace = nil
        clearForm()
        clearAlbum()
        pending = nil
        checked = false
        members = []
        plans = []
        loaded = false
    }
}
