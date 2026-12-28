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
    @State private var profile: StoreProfile?
    @State private var impact: StorePreview?
    @State private var reporting: ChatMessage?
    @State private var uploadTarget: AlbumSummary?
    @State private var ticket = ""
    @State private var exportSecret = ""
    @State private var deleteSecret = ""
    @State private var acknowledged = false
    @State private var confirmDeletion = false
    @State private var notice: String?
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
                accountSection
                chatSection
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
        .alert("原生演示", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
            Button("知道了") { notice = nil }
        } message: { Text(notice ?? "") }
        .confirmationDialog("上传一张本机生成的示例图，不访问照片图库。", isPresented: Binding(
            get: { uploadTarget != nil }, set: { if !$0 { uploadTarget = nil } }),
            titleVisibility: .visible, presenting: uploadTarget) { album in
                Button("上传到「\(album.name)」") { upload(album) }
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

    private var accountSection: some View {
        Section("账号与数据") {
            if let profile {
                Text(workspace?.displayName ?? "")
                Text("演示家庭 · \(profile.familyId ?? 0)").foregroundStyle(.secondary)
                SecureField("演示账号密码，仅用于本次导出", text: $exportSecret)
                Button("验证导出 · 不保存文件") {
                    run { current in
                        let secret = exportSecret
                        exportSecret = ""
                        let count = try await current.checkExport(password: secret)
                        notice = "已接收 \(count) 字节，ZIP 文件头尾符合预期。未保存或分享。"
                    }
                }.disabled(exportSecret.isEmpty)
                Button("查看注销影响") {
                    run { current in impact = try await current.impact() }
                }
                if let impact {
                    ForEach(impact.plan) { entry in Text(entry.outcomeLabel) }
                    Text("涉及照片 \(impact.photos ?? 0) 张").font(.footnote)
                    if impact.reviewDisposable == true && impact.plan.count == 1 && impact.plan.first?.outcome == "LEAVE" {
                        if ticket.isEmpty {
                            SecureField("注销专用演示账号密码", text: $deleteSecret)
                            Toggle("已了解影响，申请注销此演示账号", isOn: $acknowledged)
                            Button("提交注销申请", role: .destructive) { confirmDeletion = true }
                                .disabled(deleteSecret.isEmpty || !acknowledged)
                                .confirmationDialog("确认申请注销专用演示账号？", isPresented: $confirmDeletion,
                                                    titleVisibility: .visible) {
                                    Button("确认提交", role: .destructive) {
                                        run { current in
                                            let secret = deleteSecret
                                            deleteSecret = ""
                                            ticket = StoreAccountContent.makeReceipt()
                                            try await current.submitDeletion(impact, password: secret, receipt: ticket)
                                            notice = "申请已提交，仍需独立审核。请在退出前记下回执。"
                                        }
                                    }
                                }
                        } else {
                            Text("回执仅本次显示，退出或进入后台即清除。").font(.footnote)
                            Text(ticket).font(.caption.monospaced())
                        }
                    } else {
                        Text("请使用本批次的注销专用成员提交申请。").font(.footnote)
                    }
                }
            } else {
                Button("查看演示账号资料") { run { current in profile = try await current.profile() } }
            }
        }
    }

    private var chatSection: some View {
        Section("聊天与通信保护") {
            Button("查看家庭群聊") { showChat(nil) }
            if let profile {
                ForEach(members.filter { $0.id != profile.userId }) { member in
                    DisclosureGroup(member.displayName) {
                        Button("查看私聊") { showChat(member.id) }
                        CommunicationChoices(profile: profile, peer: member.id) { kind, note in
                            run { current in
                                try await current.protect(kind, peer: member.id, note: note)
                                self.profile = try await current.profile()
                                current.chat.close()
                                notice = "通信保护已更新，重新打开对话查看。"
                            }
                        }
                    }
                }
                if let chat = workspace?.chat, let status = chat.status {
                    Text(status).font(.footnote).foregroundStyle(.secondary)
                }
                if let chat = workspace?.chat, let channel = chat.title {
                    Text(channel).font(.headline)
                    Text("仅发送演示文字，不接通音视频。").font(.footnote).foregroundStyle(.secondary)
                    if chat.canDecline {
                        Button("回复忙线") { Task { await chat.decline() } }
                    }
                    if chat.rows.isEmpty { Text("暂无消息") }
                    ForEach(chat.rows) { message in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(message.senderName ?? "家人").font(.caption).foregroundStyle(.secondary)
                            Text(verbatim: message.isText ? (message.content ?? "") : "非文字消息")
                            if let sender = message.senderId, sender != profile.userId {
                                Button("举报这条消息") { reporting = message }.buttonStyle(.borderless)
                            }
                        }
                    }
                    TextField("输入演示消息", text: Binding(get: { chat.draft }, set: { chat.draft = $0 }),
                              axis: .vertical)
                        .autocorrectionDisabled().lineLimit(1...4)
                    HStack {
                        Button("发送") { Task { await chat.send() } }
                            .disabled(chat.sending || chat.draft.utf16.count > ChatRules.draftMax ||
                                      chat.draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        Spacer()
                        Button("关闭对话") { chat.close() }
                    }.buttonStyle(.borderless)
                }
            } else {
                Button("查看私聊与保护设置") { run { current in profile = try await current.profile() } }
            }
        }
        .confirmationDialog("仅提交消息编号与原因，不自动处罚。", isPresented: Binding(
            get: { reporting != nil }, set: { if !$0 { reporting = nil } }),
            titleVisibility: .visible, presenting: reporting) { message in
                Button("骚扰") { report(message, "ABUSE") }
                Button("垃圾信息") { report(message, "SPAM") }
                Button("泄露隐私") { report(message, "PRIVACY") }
                Button("危险内容") { report(message, "HARM") }
            }
    }

    private func showChat(_ peer: Int64?) {
        run { current in
            profile = try await current.profile()
            let label = peer == nil ? "家庭群聊" : "私聊 · \(members.first(where: { $0.id == peer })?.displayName ?? "家人")"
            try await current.openChat(peer: peer, label: label)
        }
    }

    private func report(_ message: ChatMessage, _ reason: String) {
        run { current in
            try await current.report(message, reason: reason)
            notice = "举报已提交，等待独立处理。"
        }
    }

    private func upload(_ album: AlbumSummary) {
        run { current in
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            format.opaque = true
            let size = CGSize(width: 720, height: 480)
            let data = UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.85) { canvas in
                UIColor.systemTeal.setFill()
                canvas.fill(CGRect(origin: .zero, size: size))
                UIColor.systemYellow.setFill()
                canvas.cgContext.fillEllipse(in: CGRect(x: 478, y: 58, width: 124, height: 124))
                ("ihomy · 演示相册" as NSString).draw(at: CGPoint(x: 50, y: 350),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 44), .foregroundColor: UIColor.white])
            }
            try await current.uploadSample(data, to: album)
            preview = nil
            photos = try await current.photos(in: album)
            notice = "已上传示例图，未读取设备照片。"
        }
    }

    private func clearSensitive() {
        workspace?.chat.close()
        profile = nil
        impact = nil
        ticket = ""
        exportSecret = ""
        deleteSecret = ""
        acknowledged = false
        confirmDeletion = false
        reporting = nil
        uploadTarget = nil
        notice = nil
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
                    if workspace?.mayUpload(album) == true {
                        Button("上传示例图到「\(album.name)」") { uploadTarget = album }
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
        if !consent.accepted { clearSensitive() }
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
        clearSensitive()
        clearForm()
        clearAlbum()
        pending = nil
        checked = false
        members = []
        plans = []
        loaded = false
    }
}
