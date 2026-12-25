import SwiftUI
import UIKit

/// 家庭成员页:角色调整、邀请码、移除成员与本人状态偏好。
struct MemberListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var members: [MemberItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var busyIds: Set<Int64> = []
    @State private var pendingRemove: MemberItem?
    @State private var showInvite = false
    @State private var newInviteCode: String?
    @State private var infoMessage: String?

    private var isOwnerOrManager: Bool {
        let role = env.session.user?.role
        if role == "OWNER" { return true }
        let perms = env.session.user?.permissions ?? []
        return perms.contains("member:manage") || perms.contains("invite:create")
    }

    private var canInvite: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("invite:create") ?? false)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                presencePicker(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && members.isEmpty {
                    LoadingBlock()
                } else {
                    ForEach(members) { member in
                        memberCard(member, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("家庭成员")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if canInvite {
                    Button {
                        Task { await createInvite() }
                    } label: {
                        Image(systemName: "person.badge.plus")
                    }
                    .accessibilityLabel("生成邀请码")
                    Button {
                        showInvite = true
                    } label: {
                        Image(systemName: "list.bullet.rectangle")
                    }
                    .accessibilityLabel("邀请码列表")
                }
                NavigationLink(value: NativeRoute.profile) {
                    Image(systemName: "person.crop.circle")
                }
                .accessibilityLabel("个人资料")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showInvite) {
            InviteListView()
        }
        .alert("邀请码", isPresented: Binding(get: { newInviteCode != nil }, set: { if !$0 { newInviteCode = nil } }), presenting: newInviteCode) { code in
            Button("复制") {
                UIPasteboard.general.string = code
                infoMessage = "邀请码已复制"
            }
            Button("好", role: .cancel) {}
        } message: { code in
            Text("把下面的邀请码发给家人,对方在「我的家庭」中输入即可加入:\n\(code)")
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .confirmationDialog("确认将这位成员移出家庭？", isPresented: Binding(get: { pendingRemove != nil }, set: { if !$0 { pendingRemove = nil } }), titleVisibility: .visible, presenting: pendingRemove) { member in
            Button("移出家庭", role: .destructive) { Task { await remove(member) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func presencePicker(palette: ThemePalette) -> some View {
        let current = env.session.user?.presenceStatus ?? "ONLINE"
        return CardBox(padding: 12) {
            HStack(spacing: 10) {
                Text("我的状态")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                ForEach(["ONLINE", "BUSY", "AWAY"], id: \.self) { value in
                    let active = current == value
                    Button {
                        Task { await setPresence(value) }
                    } label: {
                        Text(presenceLabel(value))
                            .font(.caption.weight(active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(active ? palette.brand : palette.backgroundSecondary, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func memberCard(_ member: MemberItem, palette: ThemePalette) -> some View {
        let isSelf = member.id == env.session.user?.id
        return CardBox(padding: 12) {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.14))
                    if let avatar = member.avatar, !avatar.isEmpty {
                        RemoteImage(path: avatar, thumbnail: true)
                            .frame(width: 46, height: 46)
                            .clipShape(Circle())
                    } else {
                        Text(String(member.displayName.prefix(1)))
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
                .frame(width: 46, height: 46)
                .overlay(alignment: .bottomTrailing) {
                    Circle()
                        .fill(member.online == true ? palette.green : palette.textTertiary)
                        .frame(width: 11, height: 11)
                        .overlay(Circle().strokeBorder(palette.card, lineWidth: 2))
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(member.displayName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        if isSelf {
                            TagChip(text: "我")
                        }
                        if let label = member.label, !label.isEmpty {
                            TagChip(text: label, tint: palette.warning)
                        }
                    }
                    HStack(spacing: 8) {
                        Text(member.roleLabel)
                            .font(.caption)
                            .foregroundStyle(palette.brand)
                        Text(member.online == true ? member.presenceLabel : "离线")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                        if let username = member.username, !username.isEmpty {
                            Text("@\(username)")
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                }
                Spacer(minLength: 0)

                if busyIds.contains(member.id) {
                    ProgressView().controlSize(.small)
                } else if isOwnerOrManager && !isSelf {
                    Menu {
                        Menu("调整角色") {
                            ForEach(["OWNER", "MEMBER", "CHILD", "GUEST"], id: \.self) { role in
                                Button {
                                    Task { await setRole(member, role) }
                                } label: {
                                    if member.roleCode == role {
                                        Label(roleLabel(role), systemImage: "checkmark")
                                    } else {
                                        Text(roleLabel(role))
                                    }
                                }
                            }
                        }
                        Button(role: .destructive) {
                            pendingRemove = member
                        } label: {
                            Label("移出家庭", systemImage: "person.badge.minus")
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                            .foregroundStyle(palette.textSecondary)
                    }
                }
            }
        }
    }

    private func roleLabel(_ code: String) -> String {
        switch code {
        case "OWNER": return "家长"
        case "MEMBER": return "成员"
        case "CHILD": return "孩子"
        case "GUEST": return "访客"
        default: return code
        }
    }

    private func presenceLabel(_ code: String) -> String {
        switch code {
        case "BUSY": return "忙碌"
        case "AWAY": return "离开"
        default: return "在线"
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            members = try await env.api.get("/member/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func setRole(_ member: MemberItem, _ roleCode: String) async {
        busyIds.insert(member.id)
        defer { busyIds.remove(member.id) }
        do {
            try await env.api.putVoid("/member/\(member.id)/role", body: RoleUpdateRequest(roleCode: roleCode))
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func remove(_ member: MemberItem) async {
        busyIds.insert(member.id)
        defer { busyIds.remove(member.id) }
        do {
            try await env.api.deleteVoid("/member/\(member.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func setPresence(_ status: String) async {
        do {
            try await env.api.putVoid("/member/presence", body: PresenceRequest(status: status))
            if let user = env.session.user {
                env.session.updateUser(AuthUser(
                    id: user.id,
                    username: user.username,
                    nickname: user.nickname,
                    avatar: user.avatar,
                    role: user.role,
                    familyId: user.familyId,
                    presenceStatus: status,
                    mustChangePassword: user.mustChangePassword,
                    isOps: user.isOps,
                    permissions: user.permissions,
                    bookLevel: user.bookLevel
                ))
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createInvite() async {
        do {
            let created: InviteCreated = try await env.api.post("/member/invite", body: InviteCreateRequest(roleCode: "MEMBER"))
            newInviteCode = created.code
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 邀请码列表

struct InviteListView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var items: [InviteCodeItem] = []
    @State private var loading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                    }
                    if loading && items.isEmpty {
                        LoadingBlock()
                    } else if items.isEmpty && errorText == nil {
                        EmptyStateView(icon: "ticket", title: "还没有邀请码", message: "返回成员页点右上角邀请按钮生成。")
                    } else {
                        ForEach(items) { item in
                            CardBox(padding: 12) {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text(item.code)
                                            .font(.body.monospaced().weight(.semibold))
                                            .foregroundStyle(palette.text)
                                        Spacer()
                                        TagChip(text: item.isValid ? "可用" : "已失效", tint: item.isValid ? palette.green : palette.textTertiary)
                                    }
                                    HStack(spacing: 10) {
                                        Text("已用 \(item.usedCount ?? 0)/\(item.maxUses ?? 0)")
                                            .font(.caption)
                                            .foregroundStyle(palette.textSecondary)
                                        if let expiresAt = item.expiresAt {
                                            Text("到期 \(IhomyFormat.dateTime(expiresAt))")
                                                .font(.caption)
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                        Spacer()
                                        Button("复制") {
                                            UIPasteboard.general.string = item.code
                                        }
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(palette.brand)
                                    }
                                }
                            }
                        }
                    }
                }
                .ihomyCardList()
            }
            .ihomyPageBackground(palette)
            .navigationTitle("邀请码")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .task { await load() }
            .refreshable { await load() }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/member/invite")
        } catch {
            errorText = apiMessage(error)
        }
    }
}
