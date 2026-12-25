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

/// 个人资料:昵称、头像地址、生日、性别、个性标签,以及修改密码入口。
struct ProfileView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var profile: ProfileInfo?
    @State private var loading = false
    @State private var saving = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var nickname = ""
    @State private var avatar = ""
    @State private var birthday = ""
    @State private var hasBirthday = false
    @State private var gender = 0

    @State private var label = ""
    @State private var labelColor = "#866448"
    @State private var hasLabel = false

    @State private var showPasswordSheet = false

    private let labelColors = ["#866448", "#B4544C", "#7C8B6C", "#96681A", "#2F6FED", "#6D7F40"]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && profile == nil {
                    LoadingBlock()
                } else {
                    headerCard(palette: palette)
                    basicCard(palette: palette)
                    labelCard(palette: palette)
                    securityCard(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("个人资料")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("保存") { Task { await saveProfile() } }
                    .disabled(saving || nickname.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showPasswordSheet) {
            ChangePasswordSheet()
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
    }

    private func headerCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            HStack(spacing: 14) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.16))
                    if !avatar.isEmpty {
                        RemoteImage(path: avatar, thumbnail: true)
                            .frame(width: 64, height: 64)
                            .clipShape(Circle())
                    } else {
                        Text(String((nickname.isEmpty ? (env.session.user?.displayName ?? "家") : nickname).prefix(1)))
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
                .frame(width: 64, height: 64)
                VStack(alignment: .leading, spacing: 4) {
                    Text(nickname.isEmpty ? (profile?.username ?? "家人") : nickname)
                        .font(.headline)
                        .foregroundStyle(palette.text)
                    if let username = profile?.username, !username.isEmpty {
                        Text("@\(username)")
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                    }
                    if let email = profile?.email, !email.isEmpty {
                        Text(email)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer(minLength: 0)
            }
        }
    }

    private func basicCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "基本信息")
                fieldLabel("昵称")
                TextField("昵称", text: $nickname)
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)

                fieldLabel("头像地址(/files/... 或 https://...)")
                TextField("头像地址", text: $avatar)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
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
                        selection: Binding(get: { IhomyDate.date(birthday) ?? Date() }, set: { birthday = IhomyDate.string($0) }),
                        displayedComponents: .date
                    )
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                }

                Picker("性别", selection: $gender) {
                    Text("不公开").tag(0)
                    Text("男").tag(1)
                    Text("女").tag(2)
                }
                .pickerStyle(.segmented)
            }
        }
    }

    private func labelCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "家庭成员标签", trailing: hasLabel ? "已设置" : "未设置")
                Text("标签只在当前家庭内展示,例如「爸爸」「妈妈」。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                TextField("标签文字(最多 10 字)", text: $label)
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
                                .overlay(
                                    Circle().strokeBorder(palette.text, lineWidth: labelColor == hex ? 2 : 0)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
                HStack(spacing: 14) {
                    Button("保存标签") { Task { await saveLabel() } }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        .disabled(label.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    if hasLabel {
                        Button("删除标签") { Task { await deleteLabel() } }
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.danger)
                    }
                }
            }
        }
    }

    private func securityCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            Button {
                showPasswordSheet = true
            } label: {
                HStack {
                    Label("修改登录密码", systemImage: "lock.rotation")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.footnote)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .buttonStyle(.plain)
        }
    }

    private func fieldLabel(_ text: String) -> some View {
        Text(text)
            .font(.caption)
            .foregroundStyle(env.theme.palette.textTertiary)
    }

    private func load() async {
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
            if let current: UserLabelInfo = try? await env.api.get("/profile/label") {
                label = current.label ?? ""
                labelColor = current.color ?? "#866448"
                hasLabel = !(current.label ?? "").isEmpty
            } else {
                hasLabel = false
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveProfile() async {
        saving = true
        defer { saving = false }
        let request = ProfileUpdateRequest(
            nickname: nickname.trimmingCharacters(in: .whitespacesAndNewlines),
            avatar: avatar.trimmingCharacters(in: .whitespacesAndNewlines),
            birthday: hasBirthday ? birthday : "",
            gender: gender
        )
        do {
            let updated: ProfileInfo = try await env.api.put("/profile", body: request)
            profile = updated
            if let user = env.session.user {
                env.session.updateUser(AuthUser(
                    id: user.id,
                    username: user.username,
                    nickname: updated.nickname ?? user.nickname,
                    avatar: updated.avatar ?? user.avatar,
                    role: user.role,
                    familyId: user.familyId,
                    presenceStatus: user.presenceStatus,
                    mustChangePassword: user.mustChangePassword,
                    isOps: user.isOps,
                    permissions: user.permissions,
                    bookLevel: user.bookLevel
                ))
            }
            infoMessage = "资料已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveLabel() async {
        let trimmed = label.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            let _: UserLabelInfo = try await env.api.put("/profile/label", body: UserLabelRequest(label: trimmed, color: labelColor))
            hasLabel = true
            infoMessage = "标签已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteLabel() async {
        do {
            try await env.api.deleteVoid("/profile/label")
            label = ""
            hasLabel = false
            infoMessage = "标签已删除"
        } catch {
            errorText = apiMessage(error)
        }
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

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("修改密码") {
                    SecureField("当前密码", text: $oldPassword)
                    SecureField("新密码(至少 8 位)", text: $newPassword)
                    SecureField("确认新密码", text: $confirmPassword)
                }
                .listRowBackground(palette.card)
                if let errorText {
                    Section {
                        Text(errorText)
                            .font(.footnote)
                            .foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("修改密码")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || oldPassword.isEmpty || newPassword.count < 8 || newPassword != confirmPassword)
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
