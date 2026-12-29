import SwiftUI
import PhotosUI
import UIKit

struct ProfileInfo: Decodable {
    let id: Int64?
    let username: String?
    let nickname: String?
    let avatar: String?
    let email: String?
    let birthday: String?
    let gender: Int?
    let role: String?
    let familyId: Int64?
    let presenceStatus: String?
    let label: String?
    let labelColor: String?
    let language: String?
}

/// 个人资料独立路由入口(保留公开入口名),内容与设置面板共用。
struct ProfileView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            SettingsProfilePanel(onOpenPrivacy: nil)
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 32)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("个人资料")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// 个人资料面板:头像上传、昵称/生日/性别、在线状态、身份标签、语言、隐私入口与退出登录。
struct SettingsProfilePanel: View {
    @Environment(AppEnvironment.self) private var env

    var onOpenPrivacy: (() -> Void)?
    var showsLogout: Bool = true

    @State private var profile: ProfileInfo?
    @State private var loadedGeneration: Int?
    @State private var loading = false
    @State private var saving = false
    @State private var presenceSaving = false
    @State private var labelSaving = false
    @State private var uploadingAvatar = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var nickname = ""
    @State private var avatar = ""
    @State private var birthday = ""
    @State private var gender = 0
    @State private var presence = "ONLINE"
    @State private var label = ""
    @State private var labelColor = UserLabelRequest.defaultColor
    @State private var savedLabel: UserLabelRequest?
    @State private var showCustomLabel = false
    @State private var customLabel = ""
    @State private var customLabels: [String] = []
    @State private var pickedAvatar: PhotosPickerItem?
    @State private var cropSource: AvatarSource?
    @State private var showBirthday = false
    @State private var pendingBirthday = Date()
    @AppStorage(MobileLocale.storageKey) private var language = ""
    @State private var showPasswordSheet = false
    @State private var showLogoutConfirm = false

    private struct AvatarSource: Identifiable {
        let id = UUID()
        let data: Data
        let generation: Int
    }

    private var busy: Bool {
        loading || saving || presenceSaving || labelSaving || uploadingAvatar
    }

    private var ready: Bool {
        profile != nil && loadedGeneration == env.session.sessionGeneration && env.session.state == .authenticated
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if !ready {
                if let errorText, !loading {
                    ErrorBanner(message: errorText) { Task { await load() } }
                } else {
                    LoadingBlock()
                }
            } else {
                profileForm(palette: palette)
                    .disabled(busy)

                if let onOpenPrivacy {
                    SettingsSectionCard(title: "隐私与数据") {
                        Button {
                            onOpenPrivacy()
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: "hand.raised")
                                    .foregroundStyle(palette.brand)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("账号与数据")
                                        .font(.system(size: 14, weight: .medium))
                                        .foregroundStyle(palette.text)
                                    Text("隐私协议、安全守护、数据导出与注销")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                Spacer(minLength: 6)
                                Image(systemName: "chevron.right")
                                    .font(.footnote)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                SettingsSectionCard(title: "账号安全") {
                    Button {
                        showPasswordSheet = true
                    } label: {
                        HStack {
                            Label("修改登录密码", systemImage: "lock.rotation")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.footnote)
                                .foregroundStyle(palette.textTertiary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                if showsLogout {
                    Button {
                        showLogoutConfirm = true
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "rectangle.portrait.and.arrow.right")
                            Text("退出登录")
                                .font(.system(size: 14, weight: .semibold))
                        }
                        .foregroundStyle(palette.danger)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.danger.opacity(0.25), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .task(id: env.session.sessionGeneration) {
            if !ready { await load() }
        }
        .refreshable { if !busy { await load() } }
        .sheet(isPresented: $showBirthday) { birthdaySheet(palette: palette) }
        .sheet(item: $cropSource) { source in
            ProfileAvatarCropper(data: source.data) {
                cropSource = nil
            } onConfirm: { png in
                cropSource = nil
                guard source.generation == env.session.sessionGeneration, ready, !busy else { return }
                uploadingAvatar = true
                Task { await uploadAvatar(data: png, generation: source.generation) }
            }
        }
        .onChange(of: pickedAvatar) { _, selected in
            guard let selected, ready, !busy else { return }
            let generation = env.session.sessionGeneration
            uploadingAvatar = true
            Task {
                let image = await SettingsUpload.imageFromPickerItem(selected)
                guard generation == env.session.sessionGeneration, selected == pickedAvatar else { return }
                pickedAvatar = nil
                uploadingAvatar = false
                if let image {
                    cropSource = AvatarSource(data: image.0, generation: generation)
                } else {
                    infoMessage = "无法读取所选图片，请重新选择。"
                }
            }
        }
        .sheet(isPresented: $showPasswordSheet) { ChangePasswordSheet() }
        .alert("新建标签", isPresented: $showCustomLabel) {
            TextField("标签文字（最多 20 字）", text: $customLabel)
            Button("取消", role: .cancel) {}
            Button("确定") {
                let trimmed = customLabel.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty && trimmed.utf16.count <= 20 {
                    label = trimmed
                    if !labelOptions.contains(trimmed) { customLabels.append(trimmed) }
                }
            }
            .disabled(customLabel.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                      customLabel.trimmingCharacters(in: .whitespacesAndNewlines).utf16.count > 20)
        } message: {
            Text("标签只在当前家庭内展示，例如「爸爸」「妈妈」。")
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .confirmationDialog("确定退出登录吗?", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) { Task { await env.signOut() } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 卡片

    private func profileForm(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "个人资料", trailing: profile?.username.map { "@\($0)" }) {
            VStack(alignment: .leading, spacing: 16) {
                field("昵称", palette: palette) {
                    TextField("昵称", text: $nickname)
                        .font(.subheadline)
                        .foregroundStyle(palette.text)
                        .textContentType(.nickname)
                        .editorInput(palette, filled: false)
                        .accessibilityIdentifier("profile.nickname")
                }
                field("头像", palette: palette) { avatarPicker(palette: palette) }
                field("生日", palette: palette) { birthdayField(palette: palette) }
                field("性别", palette: palette) {
                    EditorRadioGroup(
                        selection: Binding(get: { String(gender) }, set: { gender = Int($0) ?? 0 }),
                        options: [("0", "保密"), ("1", "男"), ("2", "女")]
                    )
                }
                field("我的状态", palette: palette) {
                    EditorRadioGroup(
                        selection: Binding(get: { presence }, set: { updatePresence($0) }),
                        options: [("ONLINE", "在线"), ("BUSY", "忙碌"), ("AWAY", "离开")]
                    )
                }
                field("身份标签", palette: palette) { labelPicker(palette: palette) }
                field("语言", palette: palette) {
                    EditorRadioGroup(
                        selection: Binding(get: { MobileLocale.resolve(language) }, set: { language = $0 }),
                        options: [("zh-CN", "中文"), ("en", "English")]
                    )
                }
                SettingsActionButton(title: "保存资料", busy: saving, disabled: busy && !saving) {
                    Task { await saveProfile() }
                }
                .accessibilityIdentifier("profile.save")
            }
        }
    }

    private func field<Content: View>(_ title: String, palette: ThemePalette,
                                      @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.subheadline).foregroundStyle(palette.text)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func avatarPicker(palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            PhotosPicker(selection: $pickedAvatar, matching: .images) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.1))
                    if !avatar.isEmpty {
                        RemoteImage(path: avatar, thumbnail: true)
                            .frame(width: 80, height: 80)
                            .clipShape(Circle())
                    } else {
                        Text("点击上传头像")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    if uploadingAvatar {
                        Circle().fill(.black.opacity(0.35))
                        ProgressView().tint(.white)
                    }
                }
                .frame(width: 80, height: 80)
                .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("选择并裁剪头像")
            .accessibilityIdentifier("profile.avatar")
            VStack(alignment: .leading, spacing: 4) {
                if let email = profile?.email, !email.isEmpty {
                    Text(email).font(.caption).foregroundStyle(palette.textSecondary)
                }
                if !avatar.isEmpty {
                    Button("移除") { avatar = "" }
                        .font(.subheadline)
                        .foregroundStyle(palette.danger)
                        .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                        .accessibilityLabel("移除头像")
                }
            }
        }
    }

    private func birthdayField(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Button {
                pendingBirthday = IhomyDate.date(birthday) ?? Date()
                showBirthday = true
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "calendar").foregroundStyle(palette.textSecondary)
                    Text(birthday).foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 34)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("选择生日")
            .accessibilityValue(birthday)
            if !birthday.isEmpty {
                Button { birthday = "" } label: {
                    Image(systemName: "xmark.circle")
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 34)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空生日")
            }
        }
        .font(.subheadline)
        .editorInput(palette, filled: false)
    }

    private func birthdaySheet(palette: ThemePalette) -> some View {
        NavigationStack {
            ScrollView {
                DatePicker("生日", selection: $pendingBirthday, displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .tint(palette.brand)
                    .padding(.horizontal)
            }
            .navigationTitle("选择生日")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showBirthday = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("确定") {
                        birthday = IhomyDate.string(pendingBirthday)
                        showBirthday = false
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private var labelOptions: [String] {
        var items = ["爸爸", "妈妈"]
        for title in [savedLabel?.label ?? ""] + customLabels where !title.isEmpty && !items.contains(title) {
            items.append(title)
        }
        return items
    }

    @ViewBuilder
    private func labelPicker(palette: ThemePalette) -> some View {
        if let savedLabel {
            WarmFlowLayout(spacing: 8) {
                IhomyMenu("选择标签") {
                    ForEach(labelOptions, id: \.self) { option in
                        IhomyMenuButton(option) { label = option }
                    }
                    if !label.isEmpty { IhomyMenuButton("清空选择") { label = "" } }
                } label: {
                    HStack(spacing: 8) {
                        Text(label.isEmpty ? "选择标签" : label)
                            .lineLimit(1)
                            .foregroundStyle(label.isEmpty ? palette.textSecondary : palette.text)
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.down").font(.caption).foregroundStyle(palette.textSecondary)
                    }
                    .font(.subheadline)
                    .frame(width: 120, height: 34)
                    .editorInput(palette, filled: false)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("profile.label")
                Button {
                    customLabel = ""
                    showCustomLabel = true
                } label: {
                    Label("新建标签", systemImage: "plus")
                        .font(.subheadline)
                        .foregroundStyle(palette.text)
                        .frame(minHeight: 34)
                        .editorInput(palette, filled: false)
                }
                .buttonStyle(.plain)
                ColorPicker("标签颜色", selection: labelTint, supportsOpacity: false)
                    .labelsHidden()
                    .frame(width: 44, height: 44)
                if !label.isEmpty || !savedLabel.label.isEmpty {
                    Button("取消标签") { Task { await deleteLabel() } }
                        .font(.subheadline)
                        .foregroundStyle(palette.danger)
                        .frame(minHeight: 44)
                }
            }
        } else {
            SettingsTipText(text: "暂时无法读取本家庭的身份标签，其他资料仍可保存。")
            Button("重试") { Task { await reloadLabel() } }
                .frame(minHeight: 44)
                .tint(palette.brand)
        }
    }

    private var labelTint: Binding<Color> {
        Binding(
            get: { Color(hex: UInt32(labelColor.dropFirst(), radix: 16) ?? 0xC9807A) },
            set: { color in
                var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
                guard UIColor(color).getRed(&red, green: &green, blue: &blue, alpha: &alpha) else { return }
                let rgb = [red, green, blue].map { Int((min(1, max(0, $0)) * 255).rounded()) }
                labelColor = String(format: "#%02X%02X%02X", rgb[0], rgb[1], rgb[2])
            }
        )
    }

    // MARK: - 读写与账号隔离

    private func load() async {
        guard env.session.state == .authenticated else { return }
        let generation = env.session.sessionGeneration
        if !ready {
            profile = nil
            savedLabel = nil
            cropSource = nil
            pickedAvatar = nil
            showCustomLabel = false
            showBirthday = false
            infoMessage = nil
            customLabels.removeAll()
            saving = false
            presenceSaving = false
            labelSaving = false
            uploadingAvatar = false
        }
        loading = true
        errorText = nil
        defer { if generation == env.session.sessionGeneration { loading = false } }
        do {
            async let familyLabel = readLabel()
            let info: ProfileInfo = try await env.api.get("/profile")
            let currentLabel = await familyLabel
            guard generation == env.session.sessionGeneration else { return }
            guard info.id == env.session.user?.id, info.id != nil else {
                throw APIError.decoding("无法确认个人资料所属账号")
            }
            profile = info
            loadedGeneration = generation
            nickname = info.nickname ?? ""
            avatar = info.avatar ?? ""
            birthday = info.birthday ?? ""
            gender = info.gender ?? 0
            presence = info.presenceStatus ?? env.session.user?.presenceStatus ?? "ONLINE"
            applyLabel(currentLabel)
            if language.isEmpty, let code = info.language, MobileLocale.isSupported(code) { language = code }
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            if ready { infoMessage = apiMessage(error) }
            else { errorText = apiMessage(error) }
        }
    }

    private func readLabel() async -> UserLabelRequest? {
        do {
            let item: UserLabelInfo = try await env.api.get("/profile/label")
            return UserLabelRequest(label: item.label, color: item.color)
        } catch APIError.emptyData {
            // 未设置时服务端按约定返回 code=0、data=null。
            return UserLabelRequest(label: nil, color: nil)
        } catch {
            return nil
        }
    }

    private func applyLabel(_ value: UserLabelRequest?) {
        savedLabel = value
        label = value?.label ?? ""
        labelColor = value?.color ?? UserLabelRequest.defaultColor
    }

    private func reloadLabel() async {
        guard ready, !busy else { return }
        let generation = env.session.sessionGeneration
        labelSaving = true
        let result = await readLabel()
        guard generation == env.session.sessionGeneration else { return }
        applyLabel(result)
        labelSaving = false
    }

    private func saveProfile() async {
        guard ready, !busy else { return }
        let edit: ProfileEdit
        do {
            edit = try ProfileEdit(nickname: nickname, avatar: avatar, birthday: birthday, gender: gender,
                                   label: UserLabelRequest(label: label, color: labelColor), savedLabel: savedLabel)
        } catch ProfileEditIssue.label {
            infoMessage = "身份标签最多 20 个字符"
            return
        } catch {
            infoMessage = "昵称需要 1 至 50 个字符"
            return
        }
        let generation = env.session.sessionGeneration
        saving = true
        var committed = false
        defer { if generation == env.session.sessionGeneration { saving = false } }
        do {
            let updated: ProfileInfo = try await env.api.put("/profile", body: edit.profile)
            guard generation == env.session.sessionGeneration, updated.id == env.session.user?.id else { return }
            profile = updated
            nickname = updated.nickname ?? edit.profile.nickname
            avatar = updated.avatar ?? edit.profile.avatar
            birthday = updated.birthday ?? ""
            gender = updated.gender ?? edit.profile.gender
            syncSession(nickname: nickname, avatar: avatar)
            committed = true
            switch edit.labelChange {
            case .unchanged: break
            case let .save(value):
                let _: UserLabelInfo = try await env.api.put("/profile/label", body: value)
                guard generation == env.session.sessionGeneration else { return }
                applyLabel(value)
            case .remove:
                try await env.api.deleteVoid("/profile/label")
                guard generation == env.session.sessionGeneration else { return }
                applyLabel(UserLabelRequest(label: nil, color: nil))
            }
            infoMessage = "资料已保存"
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            infoMessage = committed ? "资料已保存，身份标签未保存。请重试。" : apiMessage(error)
        }
    }

    private func updatePresence(_ next: String) {
        guard ready, !busy, next != presence else { return }
        let generation = env.session.sessionGeneration
        let previous = presence
        presenceSaving = true
        presence = next
        Task {
            defer { if generation == env.session.sessionGeneration { presenceSaving = false } }
            guard generation == env.session.sessionGeneration else { return }
            do {
                try await env.api.putVoid("/member/presence", body: PresenceRequest(status: next))
                guard generation == env.session.sessionGeneration, let user = env.session.user else { return }
                env.session.updateUser(AuthUser(
                    id: user.id, username: user.username, nickname: user.nickname, avatar: user.avatar,
                    role: user.role, familyId: user.familyId, presenceStatus: next,
                    mustChangePassword: user.mustChangePassword, isOps: user.isOps,
                    permissions: user.permissions, bookLevel: user.bookLevel
                ))
            } catch {
                guard generation == env.session.sessionGeneration else { return }
                presence = previous
                infoMessage = "状态更新失败，\(apiMessage(error))"
            }
        }
    }

    private func deleteLabel() async {
        guard ready, !busy, let savedLabel else { return }
        let generation = env.session.sessionGeneration
        labelSaving = true
        defer { if generation == env.session.sessionGeneration { labelSaving = false } }
        do {
            if !savedLabel.label.isEmpty { try await env.api.deleteVoid("/profile/label") }
            guard generation == env.session.sessionGeneration else { return }
            applyLabel(UserLabelRequest(label: nil, color: nil))
        } catch {
            if generation == env.session.sessionGeneration { infoMessage = apiMessage(error) }
        }
    }

    private func uploadAvatar(data: Data, generation: Int) async {
        guard generation == env.session.sessionGeneration else { return }
        defer { if generation == env.session.sessionGeneration { uploadingAvatar = false } }
        do {
            let path = try await SettingsUpload.image(env: env, data: data, filename: "avatar.png", mimeType: "image/png")
            guard generation == env.session.sessionGeneration else { return }
            guard !path.isEmpty else { throw APIError.decoding("上传结果缺少地址") }
            avatar = path
            infoMessage = "头像已上传，点击保存资料生效"
        } catch {
            if generation == env.session.sessionGeneration { infoMessage = apiMessage(error) }
        }
    }

    private func syncSession(nickname: String, avatar: String) {
        guard let user = env.session.user else { return }
        env.session.updateUser(AuthUser(
            id: user.id,
            username: user.username,
            nickname: nickname,
            avatar: avatar,
            role: user.role,
            familyId: user.familyId,
            presenceStatus: user.presenceStatus,
            mustChangePassword: user.mustChangePassword,
            isOps: user.isOps,
            permissions: user.permissions,
            bookLevel: user.bookLevel
        ))
    }
}

// MARK: - 修改密码

struct ChangePasswordSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var oldPassword = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var done = false

    private var canSave: Bool {
        !saving && !oldPassword.isEmpty && newPassword.count >= 8 && newPassword == confirmPassword
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    SettingsSectionCard(title: "修改密码") {
                        SettingsFormLabel(text: "当前密码")
                        SecureField("当前密码", text: $oldPassword)
                            .textContentType(.password)
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "新密码")
                        SecureField("新密码(至少 8 位)", text: $newPassword)
                            .textContentType(.newPassword)
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "确认新密码")
                        SecureField("确认新密码", text: $confirmPassword)
                            .textContentType(.newPassword)
                            .ihomyField(palette: palette)
                        if !newPassword.isEmpty && newPassword.count < 8 {
                            SettingsErrorText(text: "新密码至少 8 位")
                        }
                        if !confirmPassword.isEmpty && confirmPassword != newPassword {
                            SettingsErrorText(text: "两次输入的新密码不一致")
                        }
                        SettingsErrorText(text: errorText)
                        SettingsActionButton(title: "保存", busy: saving, disabled: !canSave) {
                            Task { await save() }
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("修改密码")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
            .alert("密码已修改", isPresented: $done) {
                Button("好") { dismiss() }
            } message: {
                Text("下次登录请使用新密码。")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        errorText = nil
        do {
            try await env.session.changePassword(oldPassword: oldPassword, newPassword: newPassword)
            done = true
        } catch {
            errorText = apiMessage(error)
        }
    }
}
