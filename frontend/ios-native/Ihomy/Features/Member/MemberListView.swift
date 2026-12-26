import SwiftUI

private struct MemberEmptyBody: Encodable {}

private enum MemberPageTab: String, CaseIterable {
    case members
    case tree

    var label: String {
        switch self {
        case .members: return "成员列表"
        case .tree: return "家谱"
        }
    }
}

/// 家庭成员页:成员列表/角色调整/移出 + OWNER 专属邀请码、入家申请审核、搜索加入新家庭,以及家谱标签。
struct MemberListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var activeTab: MemberPageTab
    @State private var loadRequest = UUID()

    init(initialTree: Bool = false) {
        _activeTab = State(initialValue: initialTree ? .tree : .members)
    }
    @State private var members: [MemberItem] = []
    @State private var loading = false
    @State private var loadError = false
    @State private var errorText: String?
    @State private var busyIds: Set<Int64> = []
    @State private var pendingRemove: MemberItem?
    @State private var inviteCodes: [InviteCodeItem] = []
    @State private var inviteRole = "MEMBER"
    @State private var generatingInvite = false
    @State private var applies: [FamilyApplyItem] = []
    @State private var handlingApplyId: Int64?
    @State private var infoMessage: String?
    @State private var showSearch = false

    private var isOwner: Bool { env.session.user?.role == "OWNER" }

    var body: some View {
        let palette = env.theme.palette
        Group {
            if activeTab == .tree {
                TreeView()
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 12) {
                        if let errorText {
                            ErrorBanner(message: errorText) { self.errorText = nil }
                        }
                        if let infoMessage, !infoMessage.isEmpty {
                            SettingsInfoBanner(text: infoMessage)
                        }
                        if isOwner {
                            inviteCard(palette: palette)
                            if !applies.isEmpty {
                                applyCard(palette: palette)
                            }
                        }
                        if loadError && members.isEmpty {
                            EmptyStateView(icon: "exclamationmark.triangle", title: "加载失败", message: "请检查网络后重试") {
                                Task { await load() }
                            }
                        } else if loading && members.isEmpty {
                            LoadingBlock()
                        } else if members.isEmpty {
                            EmptyStateView(icon: "person.2", title: "还没有家庭成员", message: "邀请家人加入,一起共享家庭内容。")
                        } else {
                            VStack(spacing: 10) {
                                ForEach(members) { member in
                                    memberRow(member, palette: palette)
                                }
                            }
                        }
                    }
                    .ihomyCardList()
                }
                .ihomyPageBackground(palette)
                .refreshable { await load() }
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            VStack(spacing: 0) {
                tabBar(palette: palette)
                if activeTab == .members {
                    HStack {
                        Spacer()
                        Button {
                            openSearch()
                        } label: {
                            Label("加入新家庭", systemImage: "person.badge.plus")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.brand)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 8)
                }
            }
            .background(palette.background)
        }
        .navigationTitle(activeTab == .tree ? "家谱" : "家庭成员")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: activeTab) {
            if activeTab == .members { await load() }
        }
        .sheet(isPresented: $showSearch) {
            MemberFamilySearchSheet { message in
                infoMessage = message
            }
        }
        .confirmationDialog("确认将这位成员移出家庭？", isPresented: Binding(get: { pendingRemove != nil }, set: { if !$0 { pendingRemove = nil } }), titleVisibility: .visible, presenting: pendingRemove) { member in
            Button("移出家庭", role: .destructive) { Task { await remove(member) } }
            Button("取消", role: .cancel) {}
        } message: { member in
            Text("移出后「\(member.displayName)」将无法访问本家庭内容。")
        }
    }

    // MARK: - 标签栏

    private func tabBar(palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            ForEach(MemberPageTab.allCases, id: \.self) { tab in
                let active = activeTab == tab
                Button {
                    activeTab = tab
                } label: {
                    VStack(spacing: 6) {
                        Text(tab.label)
                            .font(.system(size: 14, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brand : palette.textSecondary)
                        Rectangle()
                            .fill(active ? palette.brand : Color.clear)
                            .frame(height: 2)
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 6)
        .background(palette.background)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    // MARK: - 邀请卡

    private func inviteCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("邀请新成员")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.brand)
                HStack(spacing: 10) {
                    Menu {
                        ForEach(Array([("MEMBER", "成员"), ("CHILD", "孩子")].enumerated()), id: \.offset) { _, option in
                            Button {
                                inviteRole = option.0
                            } label: {
                                if inviteRole == option.0 {
                                    Label(option.1, systemImage: "checkmark")
                                } else {
                                    Text(option.1)
                                }
                            }
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Text(inviteRole == "CHILD" ? "孩子" : "成员")
                                .font(.subheadline)
                                .foregroundStyle(palette.text)
                            Image(systemName: "chevron.up.chevron.down")
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 38)
                        .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }
                    SettingsActionButton(title: "邀请", busy: generatingInvite, disabled: generatingInvite) {
                        Task { await generateInvite() }
                    }
                    .frame(maxWidth: 120)
                }
                if !inviteCodes.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(inviteCodes) { code in
                            let layout = env.layout.isMobileLayout
                                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 5))
                                : AnyLayout(HStackLayout(spacing: 8))
                            layout {
                                Text(code.code)
                                    .font(.system(size: 13, weight: .semibold, design: .monospaced))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                    .privacySensitive()
                                HStack(spacing: 8) {
                                    Text("已用 \(code.usedCount ?? 0)/\(code.maxUses ?? 0)")
                                    if let expiresAt = code.expiresAt {
                                        Text("到期 \(IhomyFormat.dateTime(expiresAt))")
                                    }
                                }
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                                if !env.layout.isMobileLayout { Spacer(minLength: 4) }
                                Button("复制邀请链接") {
                                    copyInviteLink(code)
                                }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.brand)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                    .padding(.top, 2)
                }
            }
        }
    }

    // MARK: - 入家申请

    private func applyCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                Text("入家申请（\(applies.count)）")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.brand)
                ForEach(applies) { apply in
                    HStack(spacing: 10) {
                        ZStack {
                            Circle().fill(palette.brand.opacity(0.14))
                            Text(String((apply.applicantName ?? "U").prefix(1)))
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                        .frame(width: 36, height: 36)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(apply.applicantName ?? "申请人")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                            if let message = apply.message, !message.isEmpty {
                                Text(message)
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                            }
                            Text(IhomyFormat.dateTime(apply.createdAt))
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer(minLength: 4)
                        if handlingApplyId == apply.id {
                            ProgressView().controlSize(.small)
                        } else {
                            Button("通过") { Task { await handleApply(apply, approve: true) } }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.green)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 5)
                                .background(palette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                .buttonStyle(.plain)
                            Button("拒绝") { Task { await handleApply(apply, approve: false) } }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.danger)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 5)
                                .background(palette.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 6)
                    if apply.id != applies.last?.id {
                        Rectangle().fill(palette.line).frame(height: 1)
                    }
                }
            }
        }
    }

    // MARK: - 成员行

    private func memberRow(_ member: MemberItem, palette: ThemePalette) -> some View {
        let isSelf = member.id == env.session.user?.id
        return CardBox(padding: 14) {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.14))
                    if let avatar = member.avatar, !avatar.isEmpty {
                        RemoteImage(path: avatar, thumbnail: true)
                            .frame(width: 40, height: 40)
                            .clipShape(Circle())
                    } else {
                        Text(String((member.nickname ?? member.username ?? "U").prefix(1)))
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
                .frame(width: 40, height: 40)
                .overlay(alignment: .bottomTrailing) {
                    Circle()
                        .fill(member.online == true ? palette.green : palette.textTertiary)
                        .frame(width: 10, height: 10)
                        .overlay(Circle().strokeBorder(palette.card, lineWidth: 2))
                }

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(member.displayName)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        if let label = member.label, !label.isEmpty {
                            Text(label)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(memberLabelColor(member.labelColor, fallback: palette.accent), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                        }
                    }
                    if let username = member.username, !username.isEmpty {
                        Text("@\(username)")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                Spacer(minLength: 0)

                if busyIds.contains(member.id) {
                    ProgressView().controlSize(.small)
                } else if isOwner && !isSelf {
                    HStack(spacing: 8) {
                        Menu {
                            ForEach(Array([("OWNER", "家长"), ("MEMBER", "成员"), ("CHILD", "孩子")].enumerated()), id: \.offset) { _, option in
                                Button {
                                    Task { await setRole(member, option.0) }
                                } label: {
                                    if member.roleCode == option.0 {
                                        Label(option.1, systemImage: "checkmark")
                                    } else {
                                        Text(option.1)
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text(member.roleLabel)
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(palette.text)
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.system(size: 9))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(.horizontal, 9)
                            .padding(.vertical, 6)
                            .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        Button("移出") {
                            pendingRemove = member
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.danger)
                        .buttonStyle(.plain)
                    }
                } else {
                    TagChip(text: member.roleLabel, tint: palette.brand)
                }
            }
        }
    }

    private func memberLabelColor(_ hex: String?, fallback: Color) -> Color {
        guard let hex else { return fallback }
        let raw = (hex.hasPrefix("#") ? String(hex.dropFirst()) : hex).trimmingCharacters(in: .whitespacesAndNewlines)
        guard raw.count == 6 || raw.count == 8, let value = UInt64(raw, radix: 16) else { return fallback }
        if raw.count == 6 {
            return Color(
                red: Double((value >> 16) & 0xFF) / 255,
                green: Double((value >> 8) & 0xFF) / 255,
                blue: Double(value & 0xFF) / 255
            )
        }
        return Color(
            red: Double((value >> 24) & 0xFF) / 255,
            green: Double((value >> 16) & 0xFF) / 255,
            blue: Double((value >> 8) & 0xFF) / 255,
            opacity: Double(value & 0xFF) / 255
        )
    }

    // MARK: - 操作

    private func openSearch() {
        showSearch = true
    }

    private func copyInviteLink(_ item: InviteCodeItem) {
        let base = AppConfig.serverOrigin.absoluteString.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let url = "\(base)/login?invite=\(item.code.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.code)"
        if SettingsPasteboard.copy(url) {
            infoMessage = "邀请链接已复制"
        } else if SettingsPasteboard.copy(item.code) {
            infoMessage = "复制失败,已复制邀请码"
        } else {
            errorText = "复制失败，请长按邀请码手动复制"
        }
    }

    private func load() async {
        let request = UUID()
        loadRequest = request
        loading = true
        loadError = false
        errorText = nil
        defer { if request == loadRequest { loading = false } }
        do {
            let loadedMembers: [MemberItem] = try await env.api.get("/member/list")
            guard !Task.isCancelled, request == loadRequest else { return }
            members = loadedMembers
            if isOwner {
                async let inviteTask: [InviteCodeItem]? = try? env.api.get("/member/invite")
                async let applyTask: [FamilyApplyItem]? = try? env.api.get("/family/apply/list")
                let (invites, applications) = await (inviteTask, applyTask)
                guard !Task.isCancelled, request == loadRequest, isOwner else { return }
                inviteCodes = invites ?? []
                applies = applications ?? []
                if invites == nil || applications == nil {
                    errorText = "部分邀请或申请加载失败，下拉刷新可重试"
                }
            }
        } catch {
            guard !Task.isCancelled, request == loadRequest else { return }
            loadError = true
            if members.isEmpty { errorText = apiMessage(error) }
        }
    }

    private func generateInvite() async {
        guard !generatingInvite else { return }
        generatingInvite = true
        errorText = nil
        defer { generatingInvite = false }
        do {
            let created: InviteCreated = try await env.api.post("/member/invite", body: InviteCreateRequest(roleCode: inviteRole))
            infoMessage = "邀请码已生成：\(created.code)"
            inviteCodes = (try? await env.api.get("/member/invite")) ?? inviteCodes
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func setRole(_ member: MemberItem, _ roleCode: String) async {
        busyIds.insert(member.id)
        errorText = nil
        defer { busyIds.remove(member.id) }
        do {
            try await env.api.putVoid("/member/\(member.id)/role", body: RoleUpdateRequest(roleCode: roleCode))
            if let index = members.firstIndex(where: { $0.id == member.id }) {
                let old = members[index]
                members[index] = MemberItem(
                    id: old.id,
                    username: old.username,
                    nickname: old.nickname,
                    avatar: old.avatar,
                    gender: old.gender,
                    birthday: old.birthday,
                    presenceStatus: old.presenceStatus,
                    roleCode: roleCode,
                    label: old.label,
                    labelColor: old.labelColor,
                    online: old.online
                )
            }
            infoMessage = "角色已更新"
        } catch {
            errorText = "角色更新失败：\(apiMessage(error))"
        }
    }

    private func remove(_ member: MemberItem) async {
        pendingRemove = nil
        busyIds.insert(member.id)
        errorText = nil
        defer { busyIds.remove(member.id) }
        do {
            try await env.api.deleteVoid("/member/\(member.id)")
            infoMessage = "成员已移出"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func handleApply(_ item: FamilyApplyItem, approve: Bool) async {
        handlingApplyId = item.id
        errorText = nil
        defer { handlingApplyId = nil }
        do {
            try await env.api.putVoid(
                "/family/apply/\(item.id)",
                query: [URLQueryItem(name: "action", value: approve ? "approve" : "reject")],
                body: MemberEmptyBody()
            )
            infoMessage = approve ? "已通过入家申请" : "已拒绝入家申请"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 加入家庭 / 搜索公开家庭

private struct MemberFamilySearchSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onMessage: (String) -> Void

    @State private var joinCode = ""
    @State private var joining = false
    @State private var keyword = ""
    @State private var searchLoading = false
    @State private var results: [FamilySearchItem] = []
    @State private var searched = false
    @State private var applyingIds: Set<Int64> = []
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText) { self.errorText = nil }
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        Text("邀请码加入")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                        HStack(spacing: 8) {
                            TextField("请输入家庭邀请码", text: $joinCode)
                                .font(.subheadline)
                                .foregroundStyle(palette.text)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .ihomyField(palette: palette)
                                .onChange(of: joinCode) { _, value in
                                    if value.count > 40 { joinCode = String(value.prefix(40)) }
                                }
                            Button {
                                Task { await joinByCode() }
                            } label: {
                                if joining {
                                    ProgressView().tint(.white)
                                } else {
                                    Text("加入")
                                }
                            }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 42)
                            .background((joinCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || joining) ? palette.brand.opacity(0.5) : palette.brand, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .disabled(joinCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || joining)
                        }
                        SettingsTipText(text: "私密家庭无法被搜索,请向对方家长索取邀请码后直接加入。")
                    }
                    .padding(12)
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                    Rectangle().fill(palette.line).frame(height: 1)

                    VStack(alignment: .leading, spacing: 8) {
                        Text("搜索公开家庭")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                        HStack(spacing: 8) {
                            TextField("输入家庭名称或关键字", text: $keyword)
                                .font(.subheadline)
                                .foregroundStyle(palette.text)
                                .submitLabel(.search)
                                .onSubmit { Task { await search() } }
                                .ihomyField(palette: palette)
                            Button("搜索") { Task { await search() } }
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.brand)
                                .padding(.horizontal, 14)
                                .frame(height: 42)
                                .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .disabled(keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || searchLoading)
                        }
                    }

                    if searchLoading && results.isEmpty {
                        LoadingBlock()
                    } else if results.isEmpty && searched {
                        EmptyStateView(icon: "magnifyingglass", title: "没有找到公开家庭", message: "换个关键字试试,或使用邀请码直接加入。")
                    } else {
                        VStack(spacing: 8) {
                            ForEach(results) { family in
                                searchRow(family, palette: palette)
                            }
                        }
                    }
                }
                .padding(14)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("加入家庭")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .presentationDetents([.large])
    }

    private func searchRow(_ family: FamilySearchItem, palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(palette.brand.opacity(0.12))
                if let cover = family.coverImage, !cover.isEmpty {
                    RemoteImage(path: cover, contentMode: .fill)
                        .frame(width: 56, height: 56)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                } else {
                    Text(String((family.name ?? "F").prefix(1)))
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
            }
            .frame(width: 56, height: 56)

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(family.name ?? "家庭")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    if (family.isDemo ?? 0) != 0 {
                        TagChip(text: "演示家庭", tint: palette.warning)
                    }
                }
                Text(family.description?.isEmpty == false ? (family.description ?? "") : (family.coverText?.isEmpty == false ? (family.coverText ?? "") : "暂无简介"))
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                Text("\(family.memberCount ?? 0) 位成员")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
            }
            Spacer(minLength: 4)

            Button {
                Task { await applyFamily(family) }
            } label: {
                if applyingIds.contains(family.id) {
                    ProgressView().controlSize(.small)
                } else {
                    Text((family.joined == true) ? "已加入" : ((family.pending == true) ? "已申请" : "申请加入"))
                }
            }
            .font(.caption.weight(.semibold))
            .foregroundStyle((family.joined == true || family.pending == true) ? palette.textTertiary : palette.brandText)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background((family.joined == true || family.pending == true) ? palette.backgroundSecondary : palette.brand, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .disabled(family.joined == true || family.pending == true || applyingIds.contains(family.id))
        }
        .padding(12)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func joinByCode() async {
        let code = joinCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !code.isEmpty, !joining else { return }
        joining = true
        errorText = nil
        defer { joining = false }
        do {
            try await env.api.postVoid("/auth/join", body: JoinFamilyRequest(inviteCode: code))
            onMessage("已通过邀请码加入家庭")
            joinCode = ""
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func search() async {
        let value = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, !searchLoading else { return }
        searchLoading = true
        errorText = nil
        defer {
            searchLoading = false
            searched = true
        }
        do {
            results = try await env.api.get("/family/search", query: [URLQueryItem(name: "keyword", value: value)])
        } catch {
            results = []
            errorText = apiMessage(error)
        }
    }

    private func applyFamily(_ family: FamilySearchItem) async {
        guard !applyingIds.contains(family.id) else { return }
        applyingIds.insert(family.id)
        errorText = nil
        defer { applyingIds.remove(family.id) }
        do {
            try await env.api.postVoid("/family/apply", body: FamilyApplyRequest(familyId: family.id, message: ""))
            if let index = results.firstIndex(where: { $0.id == family.id }) {
                let old = results[index]
                results[index] = FamilySearchItem(
                    id: old.id,
                    name: old.name,
                    coverImage: old.coverImage,
                    coverText: old.coverText,
                    coverSubtitle: old.coverSubtitle,
                    description: old.description,
                    isDemo: old.isDemo,
                    memberCount: old.memberCount,
                    joined: old.joined,
                    pending: true
                )
            }
            onMessage("入家申请已提交,等待对方家长审核")
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 邀请码列表(独立入口保留)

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
                        EmptyStateView(icon: "ticket", title: "还没有邀请码", message: "返回成员页生成邀请码。")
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
                                        Button("复制链接") {
                                            let base = AppConfig.serverOrigin.absoluteString.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
                                            let url = "\(base)/login?invite=\(item.code.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.code)"
                                            _ = SettingsPasteboard.copy(url)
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
