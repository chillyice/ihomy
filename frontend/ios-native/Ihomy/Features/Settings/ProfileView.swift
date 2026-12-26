import SwiftUI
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

struct ProfileUpdateRequest: Encodable {
    var nickname: String?
    var avatar: String?
    var birthday: String?
    var gender: Int?
}

struct UserLabelInfo: Decodable {
    let label: String?
    let color: String?
}

struct UserLabelRequest: Encodable {
    let label: String
    let color: String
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
    @State private var hasBirthday = false
    @State private var gender = 0
    @State private var presence = "ONLINE"

    @State private var label = ""
    @State private var labelColor = "#C9807A"
    @State private var hasLabel = false
    @State private var showCustomLabel = false
    @State private var customLabel = ""
    @State private var customLabelColor = "#C9807A"
    @State private var language = "zh-CN"

    @State private var showPasswordSheet = false
    @State private var showLogoutConfirm = false

    private let presetLabels: [(String, String)] = [("爸爸", "#866448"), ("妈妈", "#C9807A")]
    private let labelColors = ["#C9807A", "#866448", "#B4544C", "#7C8B6C", "#96681A", "#2F6FED", "#6D7F40"]

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await load() } }
            }
            if loading && profile == nil {
                LoadingBlock()
            } else {
                headerCard(palette: palette)
                basicCard(palette: palette)
                presenceCard(palette: palette)
                labelCard(palette: palette)
                languageCard(palette: palette)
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
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showPasswordSheet) { ChangePasswordSheet() }
        .alert("新建标签", isPresented: $showCustomLabel) {
            TextField("标签文字（最多 20 字）", text: $customLabel)
            Button("取消", role: .cancel) {}
            Button("确定") {
                let trimmed = customLabel.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty {
                    label = String(trimmed.prefix(20))
                    labelColor = customLabelColor
                }
            }
        } message: {
            Text("标签只在当前家庭内展示,例如「爸爸」「妈妈」。")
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

    private func headerCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "个人资料", trailing: profile?.username.map { "@\($0)" }) {
            HStack(spacing: 14) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.14))
                    if !avatar.isEmpty {
                        RemoteImage(path: avatar, thumbnail: true)
                            .frame(width: 80, height: 80)
                            .clipShape(Circle())
                    } else {
                        Text(String((nickname.isEmpty ? (profile?.username ?? "家") : nickname).prefix(1)))
                            .font(.title.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                    if uploadingAvatar {
                        Circle().fill(Color.black.opacity(0.35))
                        ProgressView().tint(.white)
                    }
                }
                .frame(width: 80, height: 80)
                VStack(alignment: .leading, spacing: 7) {
                    SettingsPhotoPickerButton(title: "点击上传头像") { data, filename in
                        Task { await uploadAvatar(data: data, filename: filename) }
                    }
                    if let email = profile?.email, !email.isEmpty {
                        Text(email)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Text("头像将上传到家庭文件库,保存后生效。")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
            }
        }
    }

    private func basicCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "基本资料") {
            SettingsFormLabel(text: "昵称")
            TextField("昵称", text: $nickname)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)

            Toggle("设置生日", isOn: $hasBirthday)
                .tint(palette.brand)
                .font(.subheadline)
                .foregroundStyle(palette.text)
            if hasBirthday {
                DatePicker(
                    "生日",
                    selection: Binding(
                        get: { IhomyDate.date(birthday) ?? Date() },
                        set: { birthday = IhomyDate.string($0) }
                    ),
                    displayedComponents: .date
                )
                .font(.subheadline)
                .foregroundStyle(palette.text)
            }

            SettingsFormLabel(text: "性别")
            SettingsSegmentedPicker(options: [("保密", 0), ("男", 1), ("女", 2)], selection: $gender)

            SettingsActionButton(title: "保存资料", busy: saving, disabled: nickname.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
                Task { await saveProfile() }
            }
        }
    }

    private func presenceCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "我的状态") {
            SettingsSegmentedPicker(options: [("在线", "ONLINE"), ("忙碌", "BUSY"), ("离开", "AWAY")], selection: $presence)
            SettingsActionButton(title: "保存状态", busy: presenceSaving) {
                Task { await savePresence() }
            }
        }
    }

    private func labelCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "身份标签", trailing: hasLabel ? "已设置" : "未设置") {
            SettingsTipText(text: "标签只在当前家庭内展示,例如「爸爸」「妈妈」。")
            HStack(spacing: 8) {
                ForEach(presetLabels.indices, id: \.self) { index in
                    let item = presetLabels[index]
                    Button {
                        label = item.0
                        labelColor = item.1
                    } label: {
                        Text(item.0)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(label == item.0 && labelColor == item.1 ? palette.brandText : Color(hex: UInt32(item.1.dropFirst(), radix: 16) ?? 0x866448))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(
                                (label == item.0 && labelColor == item.1 ? Color(hex: UInt32(item.1.dropFirst(), radix: 16) ?? 0x866448) : Color(hex: UInt32(item.1.dropFirst(), radix: 16) ?? 0x866448).opacity(0.12)),
                                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    customLabel = label.isEmpty ? "" : label
                    customLabelColor = labelColor
                    showCustomLabel = true
                } label: {
                    Label("新建标签", systemImage: "plus")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 7)
                }
                .buttonStyle(.plain)
            }
            TextField("选择标签", text: $label)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)
            HStack(spacing: 8) {
                ForEach(labelColors, id: \.self) { hex in
                    Button {
                        labelColor = hex
                    } label: {
                        Circle()
                            .fill(Color(hex: UInt32(hex.dropFirst(), radix: 16) ?? 0x866448))
                            .frame(width: 26, height: 26)
                            .overlay(Circle().strokeBorder(palette.text, lineWidth: labelColor == hex ? 2 : 0))
                    }
                    .buttonStyle(.plain)
                }
            }
            HStack(spacing: 10) {
                SettingsActionButton(title: "保存标签", busy: labelSaving, disabled: label.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
                    Task { await saveLabel() }
                }
                if hasLabel {
                    Button("取消标签") { Task { await deleteLabel() } }
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.danger)
                }
            }
        }
    }

    private func languageCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "语言") {
            SettingsSegmentedPicker(options: [("中文", "zh-CN"), ("English", "en")], selection: $language)
                .onChange(of: language) { _, value in
                    SettingsLocalStore.setString(value, key: "ihomy-lang")
                }
            SettingsTipText(text: "语言偏好保存在本机,与 Web 端共用同一键值。")
        }
    }

    // MARK: - 数据操作

    private func load() async {
        guard env.session.state == .authenticated else { return }
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let info: ProfileInfo = try await env.api.get("/profile")
            profile = info
            nickname = info.nickname ?? ""
            avatar = info.avatar ?? ""
            birthday = info.birthday ?? ""
            hasBirthday = !(info.birthday ?? "").isEmpty
            gender = info.gender ?? 0
            presence = info.presenceStatus ?? env.session.user?.presenceStatus ?? "ONLINE"
            if let current: UserLabelInfo = try? await env.api.get("/profile/label") {
                label = current.label ?? ""
                labelColor = current.color ?? "#C9807A"
                hasLabel = !(current.label ?? "").isEmpty
            } else {
                hasLabel = false
            }
            language = SettingsLocalStore.string("ihomy-lang") ?? (info.language ?? "zh-CN")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveProfile() async {
        let trimmed = nickname.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            errorText = "请输入昵称"
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let generation = env.session.sessionGeneration
            let request = ProfileUpdateRequest(
                nickname: trimmed,
                avatar: avatar.trimmingCharacters(in: .whitespacesAndNewlines),
                birthday: hasBirthday ? birthday : "",
                gender: gender
            )
            let updated: ProfileInfo = try await env.api.put("/profile", body: request)
            guard generation == env.session.sessionGeneration else { return }
            profile = updated
            syncSession(nickname: updated.nickname ?? trimmed, avatar: updated.avatar ?? avatar)
            infoMessage = "资料已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func savePresence() async {
        presenceSaving = true
        errorText = nil
        defer { presenceSaving = false }
        do {
            let generation = env.session.sessionGeneration
            let submitted = presence
            try await env.api.putVoid("/member/presence", body: PresenceRequest(status: submitted))
            guard generation == env.session.sessionGeneration else { return }
            if let user = env.session.user {
                env.session.updateUser(AuthUser(
                    id: user.id,
                    username: user.username,
                    nickname: user.nickname,
                    avatar: user.avatar,
                    role: user.role,
                    familyId: user.familyId,
                    presenceStatus: submitted,
                    mustChangePassword: user.mustChangePassword,
                    isOps: user.isOps,
                    permissions: user.permissions,
                    bookLevel: user.bookLevel
                ))
            }
            infoMessage = "状态已更新"
        } catch {
            errorText = "状态更新失败:\(apiMessage(error))"
        }
    }

    private func saveLabel() async {
        let trimmed = label.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        labelSaving = true
        errorText = nil
        defer { labelSaving = false }
        do {
            let _: UserLabelInfo = try await env.api.put("/profile/label", body: UserLabelRequest(label: String(trimmed.prefix(20)), color: labelColor))
            label = String(trimmed.prefix(20))
            hasLabel = true
            infoMessage = "标签已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteLabel() async {
        labelSaving = true
        errorText = nil
        defer { labelSaving = false }
        do {
            try await env.api.deleteVoid("/profile/label")
            label = ""
            hasLabel = false
            infoMessage = "已取消身份标签"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func uploadAvatar(data: Data, filename: String) async {
        uploadingAvatar = true
        errorText = nil
        defer { uploadingAvatar = false }
        do {
            let mime = filename.lowercased().hasSuffix(".png") ? "image/png" : "image/jpeg"
            let url = try await SettingsUpload.image(env: env, data: data, filename: filename, mimeType: mime)
            guard !url.isEmpty else { throw APIError.decoding("上传结果缺少地址") }
            avatar = url
            infoMessage = "头像已上传，点击保存资料生效"
        } catch {
            errorText = "上传失败:\(apiMessage(error))"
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
