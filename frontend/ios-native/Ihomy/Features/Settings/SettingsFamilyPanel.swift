import SwiftUI
import UniformTypeIdentifiers

// MARK: - 亲友圈 / 分享记录 / BGM 模型

struct SettingsCircleFamily: Decodable, Identifiable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let isSelf: Bool?

    var id: Int64 { familyId ?? 0 }
    var displayName: String {
        if isSelf == true { return "本家庭" }
        if let alias, !alias.isEmpty { return alias }
        return familyName ?? "家庭 #\(id)"
    }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, alias
        case isSelf = "self"
    }
}

struct SettingsCircleItem: Decodable, Identifiable {
    let circleId: Int64?
    let name: String?
    let mine: Bool?
    let isOwner: Bool?
    let families: [SettingsCircleFamily]?

    var id: Int64 { circleId ?? 0 }
    var owns: Bool { mine == true || isOwner == true }
    enum CodingKeys: String, CodingKey {
        case circleId = "id", name, mine, isOwner, families
    }
}

struct SettingsCircleInvite: Decodable {
    let id: Int64?
    let inviteCode: String?
    let inviteExpiresAt: String?
    let code: String?
    let expiresAt: String?
}

struct SettingsCircleCreateRequest: Encodable { let name: String }
struct SettingsCircleJoinRequest: Encodable { let code: String }
struct SettingsCircleAliasRequest: Encodable { let alias: String }

struct SettingsShareAuditRow: Decodable, Identifiable {
    let rawId: Int64?
    let contentType: String?
    let targetFamilyName: String?
    let circleName: String?
    let createdAt: String?
    var id: Int64 { rawId ?? 0 }
    enum CodingKeys: String, CodingKey { case rawId = "id", contentType, targetFamilyName, circleName, createdAt }
}

struct SettingsShareAuditResponse: Decodable {
    let items: [SettingsShareAuditRow]?
    let total: Int?
    let page: Int?
    let size: Int?
}

struct SettingsShareDefaultFamily: Decodable, Identifiable {
    let familyId: Int64?
    let familyName: String?
    let alias: String?
    let circleName: String?
    var id: Int64 { familyId ?? 0 }
    var displayName: String { (alias?.isEmpty == false ? alias : nil) ?? familyName ?? "家庭 #\(id)" }
}

struct SettingsShareDefaultsResponse: Decodable {
    let families: [SettingsShareDefaultFamily]?
    let targetFamilyIds: [Int64]?
}

struct SettingsShareDefaultsRequest: Encodable { let targetFamilyIds: [Int64] }

struct SettingsBgmPlaylist: Decodable, Identifiable {
    let rawId: Int64?
    let name: String?
    let trackCount: Int?
    let isBackground: Bool?
    let coverUrl: String?
    var id: Int64 { rawId ?? 0 }
    enum CodingKeys: String, CodingKey { case rawId = "id", name, trackCount, isBackground, coverUrl }
}

struct SettingsPlaylistNameRequest: Encodable { let name: String }

private struct SettingsEmptyBody: Encodable {}

// MARK: - 家庭设置内容(设置面板与 FamilyView 共用)

struct SettingsFamilyPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var name = ""
    @State private var description = ""
    @State private var coverImage = ""
    @State private var isPublic = true
    private var policy: FamilyInfo? { env.circlePolicy.current(for: env.session.sessionGeneration) }
    @State private var shareToken = ""
    @State private var weatherCity = ""
    @State private var weatherLat: Double?
    @State private var weatherLng: Double?
    @State private var familySaving = false
    @State private var uploadingCover = false
    @State private var showCoverPicker = false

    @State private var circles: [SettingsCircleItem] = []
    @State private var circleLoading = false
    @State private var showCreateCircle = false
    @State private var newCircleName = ""
    @State private var creatingCircle = false
    @State private var showJoinCircle = false
    @State private var joinCircleCode = ""
    @State private var joiningCircle = false
    @State private var inviteDialogCode = ""
    @State private var inviteDialogExpires = ""
    @State private var showInviteDialog = false
    @State private var aliasTarget: SettingsCircleItem?
    @State private var aliasText = ""
    @State private var pendingCircleDisband: SettingsCircleItem?
    @State private var pendingCircleLeave: SettingsCircleItem?
    @State private var pendingRemoveFamily: (circle: SettingsCircleItem, family: SettingsCircleFamily)?

    @State private var auditItems: [SettingsShareAuditRow] = []
    @State private var auditTotal = 0
    @State private var auditPage = 1
    private let auditSize = 10
    @State private var auditLoading = false
    @State private var confirmRevokeAll = false

    @State private var defaultFamilies: [SettingsShareDefaultFamily] = []
    @State private var defaultSelected: Set<Int64> = []
    @State private var defaultsSaving = false

    @State private var playlists: [SettingsBgmPlaylist] = []
    @State private var playlistLoading = false
    @State private var showAllPlaylists = false
    @State private var showNewPlaylist = false
    @State private var newPlaylistName = ""
    @State private var showAudioPicker = false
    @State private var pickedTracks: [URL] = []
    @State private var albumName = ""
    @State private var uploadingAudio = false

    @State private var families: [FamilyMembership] = []
    @State private var showJoinFamily = false
    @State private var joinFamilyCode = ""
    @State private var joiningFamily = false
    @State private var showCreateFamily = false
    @State private var newFamilyName = ""
    @State private var creatingFamily = false

    private var isOwner: Bool { env.session.user?.role == "OWNER" }
    private var canManageFamily: Bool { isOwner || (env.session.user?.permissions?.contains("family:manage") ?? false) }

    private var shareURL: String {
        guard !shareToken.isEmpty else { return "" }
        let base = AppConfig.serverOrigin.absoluteString.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        return "\(base)/?hid=\(shareToken)"
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await loadAll() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            if loading && name.isEmpty {
                LoadingBlock()
            } else {
                basicCard(palette: palette)
                circleCard(palette: palette)
                auditCard(palette: palette)
                bgmCard(palette: palette)
                switchFamilyCard(palette: palette)
                joinFamilyCard(palette: palette)
                createFamilyCard(palette: palette)
            }
        }
        .task(id: env.session.sessionGeneration) { await loadAll() }
        .refreshable { await loadAll() }
        .photosPicker(isPresented: $showCoverPicker, selection: Binding(get: { nil }, set: { item in
            guard let item else { return }
            Task {
                if let picked = await SettingsUpload.imageFromPickerItem(item) {
                    await uploadCover(data: picked.0, filename: picked.1)
                }
            }
        }), matching: .images)
        .alert("新建亲友圈", isPresented: $showCreateCircle) {
            TextField("亲友圈名称", text: $newCircleName)
            Button("取消", role: .cancel) {}
            Button("创建") { Task { await createCircle() } }
        } message: {
            Text("创建一个亲友圈后,可邀请其他家庭加入并互相分享内容。")
        }
        .alert("加入亲友圈", isPresented: $showJoinCircle) {
            TextField("邀请码", text: $joinCircleCode)
            Button("取消", role: .cancel) {}
            Button("确定") { Task { await joinCircle() } }
        } message: {
            Text("输入亲友圈邀请码加入。")
        }
        .alert("亲友圈邀请码", isPresented: $showInviteDialog) {
            Button("复制") {
                if SettingsPasteboard.copy(inviteDialogCode) { infoMessage = "邀请码已复制" }
            }
            Button("关闭", role: .cancel) {}
        } message: {
            Text("\(inviteDialogCode)\n有效期至 \(SettingsFormat.shortDate(inviteDialogExpires))")
        }
        .alert("修改圈内称呼", isPresented: Binding(get: { aliasTarget != nil }, set: { if !$0 { aliasTarget = nil } })) {
            TextField("圈内称呼", text: $aliasText)
            Button("取消", role: .cancel) { aliasTarget = nil }
            Button("保存") {
                if let circle = aliasTarget { Task { await saveAlias(circle, alias: aliasText) } }
            }
        } message: {
            Text("设置其他家庭在圈内看到的称呼。")
        }
        .alert("新建歌单", isPresented: $showNewPlaylist) {
            TextField("歌单名称", text: $newPlaylistName)
            Button("取消", role: .cancel) {}
            Button("创建") { Task { await createPlaylist() } }
        }
        .alert("加入新家庭", isPresented: $showJoinFamily) {
            TextField("请输入邀请码", text: $joinFamilyCode)
            Button("取消", role: .cancel) {}
            Button("加入") { Task { await joinFamily() } }
        } message: {
            Text("输入邀请码可直接加入另一个家庭,当前家庭不变。")
        }
        .alert("创建新家庭", isPresented: $showCreateFamily) {
            TextField("如:张家的小院", text: $newFamilyName)
            Button("取消", role: .cancel) {}
            Button("创建") { Task { await createFamily() } }
        } message: {
            Text("创建后将切换到新家庭,你将成为新家庭的家长。")
        }
        .fileImporter(isPresented: $showAudioPicker, allowedContentTypes: [.audio], allowsMultipleSelection: true) { result in
            switch result {
            case .success(let urls):
                guard !urls.isEmpty else { return }
                pickedTracks = urls
                albumName = urls.first?.deletingLastPathComponent().lastPathComponent ?? ""
            case .failure:
                errorText = "无法读取所选音频文件"
            }
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in
            showAudioPicker = false
            pickedTracks = []
            albumName = ""
        }
        .confirmationDialog("确定解散亲友圈「\(pendingCircleDisband?.name ?? "")」？", isPresented: Binding(get: { pendingCircleDisband != nil }, set: { if !$0 { pendingCircleDisband = nil } }), titleVisibility: .visible) {
            Button("解散", role: .destructive) {
                if let circle = pendingCircleDisband { Task { await disband(circle) } }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确定退出亲友圈「\(pendingCircleLeave?.name ?? "")」？", isPresented: Binding(get: { pendingCircleLeave != nil }, set: { if !$0 { pendingCircleLeave = nil } }), titleVisibility: .visible) {
            Button("退出", role: .destructive) {
                if let circle = pendingCircleLeave { Task { await leave(circle) } }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确定将「\(pendingRemoveFamily?.family.displayName ?? "")」移出亲友圈？", isPresented: Binding(get: { pendingRemoveFamily != nil }, set: { if !$0 { pendingRemoveFamily = nil } }), titleVisibility: .visible) {
            Button("移出", role: .destructive) {
                if let item = pendingRemoveFamily { Task { await removeFamily(item.family, from: item.circle) } }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确定收回本家庭分享给其他家庭的全部内容？", isPresented: $confirmRevokeAll, titleVisibility: .visible) {
            Button("全部收回", role: .destructive) { Task { await revokeAll() } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 基本信息

    private func basicCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "家庭设置") {
            SettingsFormLabel(text: "家庭名称")
            TextField("家庭名称", text: $name)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)
                .onChange(of: name) { _, value in if value.count > 50 { name = String(value.prefix(50)) } }

            SettingsFormLabel(text: "简介")
            TextField("简介", text: $description, axis: .vertical)
                .lineLimit(2...4)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)
                .onChange(of: description) { _, value in if value.count > 200 { description = String(value.prefix(200)) } }
            HStack {
                Spacer()
                Text("\(description.count)/200")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }

            SettingsFormLabel(text: "封面图片")
            HStack(spacing: 12) {
                Button {
                    showCoverPicker = true
                } label: {
                    Label("上传封面", systemImage: "photo")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
                if !coverImage.isEmpty {
                    ZStack {
                        RoundedRectangle(cornerRadius: 8, style: .continuous).fill(palette.backgroundSecondary)
                        RemoteImage(path: coverImage, contentMode: .fill)
                            .frame(width: 160, height: 90)
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        if uploadingCover {
                            RoundedRectangle(cornerRadius: 8).fill(Color.black.opacity(0.3))
                            ProgressView().tint(.white)
                        }
                    }
                    .frame(width: 160, height: 90)
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
                    Button("移除") { coverImage = "" }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.danger)
                }
            }

            Toggle(isOn: $isPublic) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("对访客公开")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    SettingsTipText(text: "开启后游客可在公开家庭列表中浏览本家庭。")
                }
            }
            .tint(palette.brand)

            SettingsFormLabel(text: "家庭分享链接")
            if shareURL.isEmpty {
                SettingsTipText(text: "保存家庭设置后生成分享链接。")
            } else {
                HStack(spacing: 8) {
                    Text(shareURL)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .textSelection(.enabled)
                    Spacer(minLength: 6)
                    SettingsInlineButton(title: "复制链接", icon: "doc.on.doc") {
                        if SettingsPasteboard.copy(shareURL) { infoMessage = "链接已复制" } else { errorText = "复制失败" }
                    }
                }
                .padding(10)
                .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            SettingsTipText(text: "访客需家庭开启「对访客公开」才能浏览公开内容。")

            SettingsActionButton(title: "保存家庭设置", busy: familySaving, disabled: env.circlePolicy.saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
                Task { await saveFamily() }
            }
        }
    }

    // MARK: - 亲友圈

    private func circleCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "亲友圈") {
            if canManageFamily {
                VStack(alignment: .leading, spacing: 10) {
                    SettingsToggleCard(title: "启用亲友圈", isOn: Binding(get: { policy.map { $0.circleEnabled != 0 } ?? false }, set: { value in
                        Task { await saveCirclePolicy(enabled: value) }
                    }))
                    SettingsFormLabel(text: "分享策略")
                    IhomyMenu("分享策略") {
                        ForEach(CircleCatalog.policies) { option in
                            IhomyMenuButton {
                                Task { await saveCirclePolicy(code: option.code) }
                            } label: {
                                HStack {
                                    Text(option.label)
                                    Spacer()
                                    if option == CircleCatalog.policy(policy?.sharePolicy) { Image(systemName: "checkmark") }
                                }
                            }
                        }
                    } label: {
                        HStack {
                            Text(policy.map { CircleCatalog.policyLabel($0.sharePolicy) } ?? "尚未读取分享策略")
                                .font(.subheadline)
                                .foregroundStyle(palette.text)
                            Spacer()
                            if env.circlePolicy.saving {
                                ProgressView().controlSize(.small)
                            } else {
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                        .ihomyField(palette: palette)
                    }
                    SettingsTipText(text: CircleCatalog.policyHint)
                }
                .disabled(policy == nil || env.circlePolicy.saving || familySaving)
                .padding(11)
                .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            HStack(spacing: 8) {
                if canManageFamily {
                    SettingsInlineButton(title: "创建亲友圈", icon: "plus.circle") {
                        newCircleName = ""
                        showCreateCircle = true
                    }
                    SettingsInlineButton(title: "加入亲友圈", icon: "person.2.badge.plus") {
                        joinCircleCode = ""
                        showJoinCircle = true
                    }
                } else {
                    SettingsTipText(text: "仅家长可创建或加入亲友圈。")
                }
                Spacer(minLength: 0)
                SettingsInlineButton(title: "分享中心", icon: "arrow.up.right.square") {
                    env.router.open(.shareInbox)
                }
            }
            if circleLoading && circles.isEmpty {
                LoadingBlock()
            } else if circles.isEmpty {
                EmptyStateView(icon: "circle.dashed", title: "还没有加入任何亲友圈", message: "创建或凭邀请码加入后,可与亲友家庭互相分享。")
            } else {
                VStack(spacing: 10) {
                    ForEach(circles) { circle in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 8) {
                                Text(circle.name ?? "亲友圈")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                if circle.owns {
                                    TagChip(text: "我创建的", tint: palette.green)
                                }
                                Spacer()
                                Text("\((circle.families ?? []).count) 个家庭")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            FlexibleChips(items: (circle.families ?? []).map { ($0.displayName, $0.isSelf == true) }, palette: palette)
                            HStack(spacing: 6) {
                                if circle.owns && canManageFamily {
                                    SettingsInlineButton(title: "邀请", icon: "person.badge.plus") {
                                        Task { await generateInvite(circle) }
                                    }
                                }
                                if canManageFamily {
                                    SettingsInlineButton(title: "圈内称呼", icon: "pencil") {
                                        aliasText = (circle.families ?? []).first { $0.isSelf == true }?.alias ?? ""
                                        aliasTarget = circle
                                    }
                                }
                                if circle.owns && canManageFamily {
                                    SettingsInlineButton(title: "解散", icon: "trash", destructive: true) {
                                        pendingCircleDisband = circle
                                    }
                                } else if canManageFamily {
                                    SettingsInlineButton(title: "退出", icon: "rectangle.portrait.and.arrow.right", destructive: true) {
                                        pendingCircleLeave = circle
                                    }
                                }
                                Spacer(minLength: 0)
                            }
                            if circle.owns && canManageFamily {
                                let targets = (circle.families ?? []).filter { $0.isSelf != true }
                                if !targets.isEmpty {
                                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), spacing: 6)], alignment: .leading, spacing: 6) {
                                        ForEach(targets) { family in
                                            Button {
                                                pendingRemoveFamily = (circle, family)
                                            } label: {
                                                HStack(spacing: 4) {
                                                    Image(systemName: "minus.circle")
                                                    Text("移出 \(family.displayName)")
                                                        .lineLimit(1)
                                                }
                                                .font(.system(size: 11, weight: .medium))
                                                .foregroundStyle(palette.danger)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }
                            }
                        }
                        .padding(12)
                        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                }
            }
        }
    }

    // MARK: - 分享记录 / 默认目标

    private func auditCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "分享记录") {
            SettingsTipText(text: "本家庭分享给其他家庭的内容,可随时收回。")
            if auditLoading && auditItems.isEmpty {
                LoadingBlock()
            } else if auditItems.isEmpty {
                EmptyStateView(icon: "tray", title: "还没有分享记录", message: "向亲友圈或指定家庭分享内容后会显示在这里。")
            } else {
                ForEach(auditItems) { row in
                    HStack(spacing: 8) {
                        TagChip(text: kindLabel(row.contentType), tint: palette.brand)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("分享给 \(row.targetFamilyName ?? "—")")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(palette.text)
                            HStack(spacing: 6) {
                                if let circle = row.circleName, !circle.isEmpty {
                                    Text(circle).font(.caption).foregroundStyle(palette.textTertiary)
                                }
                                Text(IhomyFormat.dateTime(row.createdAt))
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 3)
                    Rectangle().fill(palette.line).frame(height: 1)
                }
                if auditTotal > auditSize {
                    HStack(spacing: 12) {
                        Button("上一页") { Task { await loadAudit(page: max(1, auditPage - 1)) } }
                            .disabled(auditPage <= 1)
                        Text("第 \(auditPage) / \(max(1, Int(ceil(Double(auditTotal) / Double(auditSize))))) 页")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        Button("下一页") { Task { await loadAudit(page: auditPage + 1) } }
                            .disabled(auditPage * auditSize >= auditTotal)
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.brand)
                }
                if canManageFamily {
                    SettingsActionButton(title: "全部收回", destructive: true) {
                        confirmRevokeAll = true
                    }
                }
            }

            if canManageFamily {
                Rectangle().fill(palette.line).frame(height: 1)
                Text("默认分享目标")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                if defaultFamilies.isEmpty {
                    SettingsTipText(text: "暂无可选的亲友家庭，先加入亲友圈后再设置。")
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(defaultFamilies) { family in
                            Button {
                                if defaultSelected.contains(family.id) {
                                    defaultSelected.remove(family.id)
                                } else {
                                    defaultSelected.insert(family.id)
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: defaultSelected.contains(family.id) ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(defaultSelected.contains(family.id) ? palette.brand : palette.textTertiary)
                                    Text(family.displayName)
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.text)
                                    if let circle = family.circleName, !circle.isEmpty {
                                        Text(circle)
                                            .font(.caption)
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    Spacer()
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    SettingsActionButton(title: "保存默认分享目标", busy: defaultsSaving) {
                        Task { await saveDefaults() }
                    }
                }
            }
        }
    }

    // MARK: - BGM

    private func bgmCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "BGM 设置") {
            SettingsFormLabel(text: "上传音乐")
            HStack(spacing: 8) {
                SettingsInlineButton(title: "上传单曲", icon: "music.note.list") { showAudioPicker = true }
                    .disabled(uploadingAudio)
                SettingsInlineButton(title: "上传专辑文件夹", icon: "folder") { showAudioPicker = true }
                    .disabled(uploadingAudio)
                SettingsInlineButton(title: "新建歌单", icon: "plus") {
                    newPlaylistName = ""
                    showNewPlaylist = true
                }
            }
            if !pickedTracks.isEmpty {
                SettingsFormLabel(text: "已选择 \(pickedTracks.count) 个音乐文件")
                TextField("专辑名称", text: $albumName)
                    .ihomyField(palette: palette)
                    .disabled(uploadingAudio)
                HStack(spacing: 10) {
                    SettingsInlineButton(title: "取消") {
                        pickedTracks = []
                        albumName = ""
                    }
                    .disabled(uploadingAudio)
                    SettingsActionButton(title: "上传专辑", busy: uploadingAudio,
                                         disabled: albumName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
                        Task { await uploadAlbum() }
                    }
                }
            }
            SettingsFormLabel(text: "BGM 歌单")
            if playlistLoading && playlists.isEmpty {
                LoadingBlock()
            } else if playlists.isEmpty {
                EmptyStateView(icon: "music.note", title: "暂无歌单，创建第一个吧", message: "上传音乐并新建歌单后,可将歌单设为家庭背景音乐。")
            } else {
                VStack(spacing: 8) {
                    ForEach(Array(playlists.prefix(showAllPlaylists ? playlists.count : 5))) { playlist in
                        HStack(spacing: 10) {
                            ZStack {
                                RoundedRectangle(cornerRadius: 8).fill(palette.backgroundSecondary)
                                if let cover = playlist.coverUrl, !cover.isEmpty {
                                    RemoteImage(path: cover, contentMode: .fill)
                                        .frame(width: 40, height: 40)
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                } else {
                                    Image(systemName: "music.note")
                                        .foregroundStyle(palette.brand)
                                }
                            }
                            .frame(width: 40, height: 40)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(playlist.name ?? "歌单")
                                    .font(.system(size: 14, weight: .medium))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Text("\(playlist.trackCount ?? 0) 首")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            Spacer(minLength: 6)
                            if playlist.isBackground == true {
                                TagChip(text: "当前BGM", tint: palette.accent)
                            } else {
                                SettingsInlineButton(title: "设为BGM", icon: "play.circle") {
                                    Task { await setBackground(playlist) }
                                }
                            }
                        }
                        .padding(10)
                        .background(
                            (playlist.isBackground == true ? palette.brand.opacity(0.08) : palette.backgroundSecondary.opacity(0.35)),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                    }
                    if playlists.count > 5 && !showAllPlaylists {
                        Button("更多（\(playlists.count - 5)）个歌单") { showAllPlaylists = true }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
            }
        }
    }

    // MARK: - 家庭切换 / 加入 / 创建

    private func switchFamilyCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "我的家庭") {
            if families.isEmpty {
                EmptyStateView(icon: "house", title: "还没有加入家庭", message: nil)
            } else {
                ForEach(families) { family in
                    HStack(spacing: 10) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 12).fill(palette.brand.opacity(0.12))
                            if let cover = family.coverImage, !cover.isEmpty {
                                RemoteImage(path: cover, thumbnail: true)
                                    .frame(width: 48, height: 48)
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                            } else {
                                Text(String((family.name ?? "家").prefix(1)))
                                    .font(.headline.weight(.semibold))
                                    .foregroundStyle(palette.brand)
                            }
                        }
                        .frame(width: 48, height: 48)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(family.name ?? "家庭")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            Text(family.roleLabel)
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                        }
                        Spacer(minLength: 6)
                        if family.isCurrent == true {
                            TagChip(text: "当前家庭", tint: palette.green)
                        } else if env.switchingFamilyId == family.familyId {
                            ProgressView().controlSize(.small)
                        } else {
                            SettingsInlineButton(title: "切换", icon: "arrow.left.arrow.right") {
                                Task { await switchFamily(family) }
                            }
                            .disabled(env.switchingFamilyId != nil || creatingFamily)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }

    private func joinFamilyCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "加入新家庭") {
            SettingsInlineButton(title: "加入新家庭", icon: "person.badge.plus") {
                joinFamilyCode = ""
                showJoinFamily = true
            }
        }
    }

    private func createFamilyCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "创建新家庭") {
            SettingsInlineButton(title: "创建新家庭", icon: "house.badge.plus") {
                newFamilyName = ""
                showCreateFamily = true
            }
            .disabled(env.switchingFamilyId != nil || creatingFamily)
        }
    }

    // MARK: - 加载

    private func loadAll() async {
        guard env.session.state == .authenticated else { return }
        let generation = env.session.sessionGeneration
        let revision = env.circlePolicy.revision
        loading = true
        errorText = nil
        defer { loading = false }
        async let familyTask: FamilyInfo? = try? await env.api.get("/family")
        async let familiesTask: [FamilyMembership] = (try? await env.api.get("/auth/families")) ?? []
        async let circlesTask: [SettingsCircleItem] = (try? await env.api.get("/circle/list")) ?? []
        let (fetchedFamily, fetchedFamilies, fetchedCircles) = await (familyTask, familiesTask, circlesTask)
        guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
        if let fetchedFamily {
            name = fetchedFamily.name ?? ""
            description = fetchedFamily.description ?? ""
            coverImage = fetchedFamily.coverImage ?? ""
            isPublic = (fetchedFamily.isPublic ?? 1) != 0
            env.circlePolicy.receive(fetchedFamily, generation: generation, revision: revision)
            shareToken = fetchedFamily.shareToken ?? ""
            weatherCity = fetchedFamily.weatherCity ?? ""
            weatherLat = fetchedFamily.weatherLat
            weatherLng = fetchedFamily.weatherLng
        } else {
            errorText = "家庭设置加载失败，请重试"
        }
        families = fetchedFamilies
        circles = fetchedCircles
        await loadAudit(page: 1)
        await loadDefaults()
        await loadPlaylists()
    }

    private func saveFamily() async {
        guard !familySaving, !env.circlePolicy.saving else { return }
        let generation = env.session.sessionGeneration
        let revision = env.circlePolicy.revision
        familySaving = true
        errorText = nil
        defer { familySaving = false }
        let request = FamilyUpdateRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            description: description,
            coverImage: coverImage,
            isPublic: isPublic ? 1 : 0,
            weatherCity: weatherCity,
            weatherLat: weatherLat,
            weatherLng: weatherLng
        )
        do {
            let updated: FamilyInfo = try await env.api.put("/family", body: request)
            guard generation == env.session.sessionGeneration else { return }
            env.circlePolicy.receive(updated, generation: generation, revision: revision)
            applyFamily(updated)
            infoMessage = "家庭设置已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func uploadCover(data: Data, filename: String) async {
        uploadingCover = true
        errorText = nil
        defer { uploadingCover = false }
        do {
            let mime = filename.lowercased().hasSuffix(".png") ? "image/png" : "image/jpeg"
            let url = try await SettingsUpload.image(env: env, data: data, filename: filename, mimeType: mime)
            guard !url.isEmpty else { throw APIError.decoding("上传结果缺少地址") }
            coverImage = url
            infoMessage = "封面已上传，点击保存家庭设置生效"
        } catch {
            errorText = "上传失败:\(apiMessage(error))"
        }
    }

    private func applyFamily(_ info: FamilyInfo) {
        name = info.name ?? name
        description = info.description ?? description
        coverImage = info.coverImage ?? coverImage
        isPublic = (info.isPublic ?? (isPublic ? 1 : 0)) != 0
        shareToken = info.shareToken ?? shareToken
        weatherCity = info.weatherCity ?? weatherCity
        weatherLat = info.weatherLat ?? weatherLat
        weatherLng = info.weatherLng ?? weatherLng
    }

    private func saveCirclePolicy(enabled: Bool? = nil, code: String? = nil) async {
        guard !familySaving, !env.circlePolicy.saving else { return }
        let generation = env.session.sessionGeneration
        infoMessage = nil
        errorText = nil
        do {
            let saved = try await env.circlePolicy.save(enabled: enabled, code: code, generation: generation) {
                try await env.api.put("/family", body: $0)
            }
            guard saved, generation == env.session.sessionGeneration else { return }
            infoMessage = "亲友圈策略已保存"
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            errorText = apiMessage(error)
        }
    }

    // MARK: - 亲友圈操作

    private func createCircle() async {
        let trimmed = newCircleName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !creatingCircle else { return }
        creatingCircle = true
        errorText = nil
        defer { creatingCircle = false }
        do {
            let created: SettingsCircleInvite = try await env.api.post("/circle", body: SettingsCircleCreateRequest(name: String(trimmed.prefix(30))))
            infoMessage = "亲友圈已创建"
            if let code = created.inviteCode ?? created.code, !code.isEmpty {
                inviteDialogCode = code
                inviteDialogExpires = created.inviteExpiresAt ?? created.expiresAt ?? ""
                showInviteDialog = true
            }
            await loadCircles()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func joinCircle() async {
        let code = joinCircleCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !code.isEmpty, !joiningCircle else { return }
        joiningCircle = true
        errorText = nil
        defer { joiningCircle = false }
        do {
            try await env.api.postVoid("/circle/join", body: SettingsCircleJoinRequest(code: code))
            infoMessage = "已加入亲友圈"
            await loadCircles()
            await loadDefaults()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func generateInvite(_ circle: SettingsCircleItem) async {
        do {
            let data: SettingsCircleInvite = try await env.api.post("/circle/\(circle.id)/invite", body: SettingsEmptyBody())
            inviteDialogCode = data.code ?? data.inviteCode ?? ""
            inviteDialogExpires = data.expiresAt ?? data.inviteExpiresAt ?? ""
            showInviteDialog = true
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveAlias(_ circle: SettingsCircleItem, alias: String) async {
        aliasTarget = nil
        do {
            try await env.api.putVoid("/circle/\(circle.id)/alias", body: SettingsCircleAliasRequest(alias: alias.trimmingCharacters(in: .whitespacesAndNewlines)))
            infoMessage = "圈内称呼已保存"
            await loadCircles()
            await loadDefaults()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func leave(_ circle: SettingsCircleItem) async {
        pendingCircleLeave = nil
        do {
            try await env.api.postVoid("/circle/\(circle.id)/leave", body: SettingsEmptyBody())
            infoMessage = "已退出亲友圈"
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func disband(_ circle: SettingsCircleItem) async {
        pendingCircleDisband = nil
        do {
            try await env.api.deleteVoid("/circle/\(circle.id)")
            infoMessage = "亲友圈已解散"
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func removeFamily(_ family: SettingsCircleFamily, from circle: SettingsCircleItem) async {
        pendingRemoveFamily = nil
        do {
            try await env.api.deleteVoid("/circle/\(circle.id)/family/\(family.id)")
            infoMessage = "已移出该家庭"
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadCircles() async {
        circleLoading = true
        defer { circleLoading = false }
        do {
            circles = try await env.api.get("/circle/list")
        } catch {
            circles = []
        }
    }

    // MARK: - 分享记录 / 默认目标

    private func loadAudit(page: Int) async {
        auditLoading = true
        defer { auditLoading = false }
        do {
            let data: SettingsShareAuditResponse = try await env.api.get("/family/share-audit", query: [
                URLQueryItem(name: "page", value: "\(page)"),
                URLQueryItem(name: "size", value: "\(auditSize)")
            ])
            auditItems = data.items ?? []
            auditTotal = data.total ?? 0
            auditPage = data.page ?? page
        } catch {
            auditItems = []
            auditTotal = 0
        }
    }

    private func revokeAll() async {
        do {
            let data: SettingsMessageResponse = try await env.api.post("/family/share-audit/revoke-all", body: SettingsEmptyBody())
            infoMessage = "已收回 \(data.message ?? "全部分享")"
            await loadAudit(page: 1)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadDefaults() async {
        guard canManageFamily else {
            defaultFamilies = []
            defaultSelected = []
            return
        }
        do {
            let data: SettingsShareDefaultsResponse = try await env.api.get("/family/share-default")
            defaultFamilies = data.families ?? []
            defaultSelected = Set(data.targetFamilyIds ?? [])
        } catch {
            defaultFamilies = []
            defaultSelected = []
        }
    }

    private func saveDefaults() async {
        defaultsSaving = true
        defer { defaultsSaving = false }
        do {
            let data: SettingsShareDefaultsResponse = try await env.api.put("/family/share-default", body: SettingsShareDefaultsRequest(targetFamilyIds: Array(defaultSelected)))
            defaultFamilies = data.families ?? defaultFamilies
            defaultSelected = Set(data.targetFamilyIds ?? Array(defaultSelected))
            infoMessage = "默认分享目标已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    // MARK: - BGM

    private func loadPlaylists() async {
        playlistLoading = true
        defer { playlistLoading = false }
        do {
            playlists = try await env.api.get("/music/playlist/list")
        } catch {
            playlists = []
        }
    }

    private func createPlaylist() async {
        let trimmed = newPlaylistName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            try await env.api.postVoid("/music/playlist", body: SettingsPlaylistNameRequest(name: trimmed))
            infoMessage = "歌单已创建"
            await loadPlaylists()
        } catch {
            errorText = "创建失败:\(apiMessage(error))"
        }
    }

    private func setBackground(_ playlist: SettingsBgmPlaylist) async {
        do {
            try await env.api.putVoid("/music/playlist/\(playlist.id)/set-background", body: SettingsEmptyBody())
            infoMessage = "已将《\(playlist.name ?? "歌单")》设为BGM"
            await loadPlaylists()
        } catch {
            errorText = "设置失败:\(apiMessage(error))"
        }
    }

    private func uploadAlbum() async {
        let trimmed = albumName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !uploadingAudio, !trimmed.isEmpty, !pickedTracks.isEmpty else { return }
        uploadingAudio = true
        errorText = nil
        defer { uploadingAudio = false }
        do {
            var files: [MultipartFile] = []
            for url in pickedTracks {
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                let data = try Data(contentsOf: url)
                let ext = url.pathExtension.lowercased()
                let mime: String
                switch ext {
                case "mp3": mime = "audio/mpeg"
                case "m4a", "aac": mime = "audio/mp4"
                case "wav": mime = "audio/wav"
                case "flac": mime = "audio/flac"
                default: mime = "application/octet-stream"
                }
                files.append(MultipartFile(field: "files", filename: url.lastPathComponent, mimeType: mime, data: data))
            }
            let _: EmptyData = try await env.api.upload("/music/upload-album", fields: ["album": trimmed], files: files)
            infoMessage = "已上传专辑《\(trimmed)》共 \(files.count) 首"
            pickedTracks = []
            await loadPlaylists()
        } catch {
            errorText = "上传失败:\(apiMessage(error))"
        }
    }

    // MARK: - 家庭切换 / 加入 / 创建

    private func switchFamily(_ membership: FamilyMembership) async {
        do {
            guard try await env.switchFamily(to: membership.familyId, setDefault: nil) else { return }
            env.router.reset()
            infoMessage = "已切换到「\(membership.name ?? "家庭")」"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func joinFamily() async {
        let code = joinFamilyCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !code.isEmpty, !joiningFamily else { return }
        joiningFamily = true
        errorText = nil
        defer { joiningFamily = false }
        do {
            try await env.api.postVoid("/auth/join", body: JoinFamilyRequest(inviteCode: code))
            infoMessage = "已加入该家庭,可在上方切换到新家庭"
            joinFamilyCode = ""
            families = (try? await env.api.get("/auth/families")) ?? families
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createFamily() async {
        let trimmed = newFamilyName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !creatingFamily else { return }
        creatingFamily = true
        errorText = nil
        defer { creatingFamily = false }
        do {
            let generation = env.session.sessionGeneration
            let created: SettingsCreatedID = try await env.api.post("/family", body: SettingsCircleCreateRequest(name: trimmed))
            guard generation == env.session.sessionGeneration else { return }
            guard let id = created.id else {
                infoMessage = "家庭已创建，请在家庭列表中切换"
                await loadAll()
                return
            }
            do {
                guard try await env.switchFamily(to: id, setDefault: true) else { return }
                env.router.reset()
                env.showMobileToast("已切换到新家庭", style: .success)
            } catch {
                infoMessage = "家庭已创建，请在家庭列表中重新切换"
                await loadAll()
            }
        } catch {
            errorText = "创建失败:\(apiMessage(error))"
        }
    }

    // MARK: - 文案

    private func kindLabel(_ code: String?) -> String {
        switch code {
        case "photo": return "照片"
        case "album": return "相册"
        case "video": return "视频"
        case "blog": return "博客"
        case "diary": return "日记"
        case "wish": return "心愿"
        case "book": return "图书"
        case "anniversary": return "纪念日"
        case "reminder": return "提醒"
        default: return code ?? "内容"
        }
    }
}

private struct FlexibleChips: View {
    @Environment(AppEnvironment.self) private var env
    let items: [(String, Bool)]
    let palette: ThemePalette

    var body: some View {
        let rows = stride(from: 0, to: items.count, by: 3).map { start in
            Array(items[start..<min(start + 3, items.count)])
        }
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack(spacing: 6) {
                    ForEach(Array(row.enumerated()), id: \.offset) { _, item in
                        Text(item.0)
                            .font(.system(size: 11, weight: item.1 ? .semibold : .regular))
                            .foregroundStyle(item.1 ? palette.brand : palette.textSecondary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background((item.1 ? palette.brand : palette.textSecondary).opacity(0.1), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
            }
        }
    }
}
