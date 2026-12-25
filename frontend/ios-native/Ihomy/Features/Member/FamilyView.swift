import SwiftUI

/// 当前家庭设置:复用设置页的家庭面板(基本信息、封面、分享链接、亲友圈、分享记录/收回、默认分享目标、BGM、我的家庭与加入/创建)。
struct FamilyView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            SettingsFamilyPanel()
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 32)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("家庭设置")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// 我的家庭列表:切换当前家庭、设置默认家庭、凭邀请码加入、搜索并申请公开家庭。
struct FamilySwitchView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var families: [FamilyMembership] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var busyFamilyId: Int64?
    @State private var inviteCode = ""
    @State private var joining = false
    @State private var keyword = ""
    @State private var searchResults: [FamilySearchItem]?
    @State private var searching = false
    @State private var applyTarget: FamilySearchItem?
    @State private var applyMessage = ""
    @State private var infoMessage: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if let infoMessage, !infoMessage.isEmpty {
                    SettingsInfoBanner(text: infoMessage)
                }
                myFamiliesSection(palette: palette)
                joinSection(palette: palette)
                searchSection(palette: palette)
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("我的家庭")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .alert("申请加入", isPresented: Binding(get: { applyTarget != nil }, set: { if !$0 { applyTarget = nil } }), presenting: applyTarget) { target in
            TextField("申请留言(可选)", text: $applyMessage)
            Button("提交申请") { Task { await submitApply(target) } }
            Button("取消", role: .cancel) { applyMessage = "" }
        } message: { target in
            Text("向「\(target.name ?? "该家庭")」的家主提交入家申请")
        }
    }

    private func myFamiliesSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle(title: "已加入的家庭", trailing: "\(families.count) 个")
            if loading && families.isEmpty {
                LoadingBlock()
            } else if families.isEmpty && errorText == nil {
                EmptyStateView(icon: "house", title: "还没有加入家庭", message: "凭邀请码加入,或搜索公开家庭提交申请。")
            }
            ForEach(families) { item in
                CardBox(padding: 12) {
                    HStack(spacing: 12) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(palette.brand.opacity(0.12))
                            if let cover = item.coverImage, !cover.isEmpty {
                                RemoteImage(path: cover, thumbnail: true)
                                    .frame(width: 48, height: 48)
                                    .clipped()
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            } else {
                                Image(systemName: "house")
                                    .foregroundStyle(palette.brand)
                            }
                        }
                        .frame(width: 48, height: 48)

                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(item.name ?? "家庭")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                if item.isCurrent == true {
                                    TagChip(text: "当前")
                                }
                                if item.isDefault == true {
                                    TagChip(text: "默认", tint: palette.warning)
                                }
                            }
                            Text(item.roleLabel)
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer(minLength: 0)
                        if busyFamilyId == item.familyId {
                            ProgressView().controlSize(.small)
                        } else if item.isCurrent != true {
                            Menu {
                                Button("切换到该家庭") { Task { await switchFamily(item, setDefault: false) } }
                                Button("切换并设为默认") { Task { await switchFamily(item, setDefault: true) } }
                            } label: {
                                Image(systemName: "arrow.left.arrow.right.circle")
                                    .font(.title3)
                                    .foregroundStyle(palette.brand)
                            }
                        }
                    }
                }
            }
        }
    }

    private func joinSection(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle(title: "凭邀请码加入家庭")
                HStack(spacing: 8) {
                    TextField("输入 12 位邀请码", text: $inviteCode)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                    Button {
                        Task { await join() }
                    } label: {
                        if joining {
                            ProgressView().controlSize(.small)
                        } else {
                            Text("加入")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.brandText)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 11)
                                .background(palette.brand, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }
                    .disabled(joining || inviteCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                Text("加入后可在上方家庭列表中切换过去。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
            }
        }
    }

    private func searchSection(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle(title: "发现公开家庭")
                HStack(spacing: 8) {
                    TextField("家庭名称或 ID", text: $keyword)
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                    Button {
                        Task { await search() }
                    } label: {
                        if searching {
                            ProgressView().controlSize(.small)
                        } else {
                            Text("搜索")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                    .disabled(searching || keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                if let results = searchResults {
                    if results.isEmpty {
                        Text("没有找到匹配的公开家庭")
                            .font(.footnote)
                            .foregroundStyle(palette.textTertiary)
                            .padding(.vertical, 6)
                    } else {
                        VStack(spacing: 8) {
                            ForEach(results) { item in
                                HStack(spacing: 10) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.name ?? "家庭")
                                            .font(.subheadline.weight(.medium))
                                            .foregroundStyle(palette.text)
                                        Text("\(item.memberCount ?? 0) 位成员" + ((item.description?.isEmpty == false) ? " · \(item.description!)" : ""))
                                            .font(.caption)
                                            .foregroundStyle(palette.textTertiary)
                                            .lineLimit(1)
                                    }
                                    Spacer(minLength: 0)
                                    if item.joined == true {
                                        TagChip(text: "已加入")
                                    } else if item.pending == true {
                                        TagChip(text: "待审核", tint: palette.warning)
                                    } else {
                                        Button("申请加入") {
                                            applyMessage = ""
                                            applyTarget = item
                                        }
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(palette.brand)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            families = try await env.api.get("/auth/families")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func switchFamily(_ item: FamilyMembership, setDefault: Bool) async {
        busyFamilyId = item.familyId
        defer { busyFamilyId = nil }
        do {
            let response: TokenResponse = try await env.api.post(
                "/auth/family/switch",
                body: FamilySwitchRequest(familyId: item.familyId, setDefault: setDefault)
            )
            env.session.applySessionResponse(response)
            env.router.reset()
            infoMessage = "已切换到「\(item.name ?? "家庭")」"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func join() async {
        joining = true
        errorText = nil
        defer { joining = false }
        do {
            try await env.api.postVoid("/auth/join", body: JoinFamilyRequest(inviteCode: inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)))
            inviteCode = ""
            infoMessage = "已加入家庭,可切换到新家庭"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func search() async {
        let value = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        searching = true
        errorText = nil
        defer { searching = false }
        do {
            searchResults = try await env.api.get("/family/search", query: [URLQueryItem(name: "keyword", value: value)])
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func submitApply(_ target: FamilySearchItem) async {
        let message = applyMessage
        applyTarget = nil
        applyMessage = ""
        do {
            try await env.api.postVoid("/family/apply", body: FamilyApplyRequest(familyId: target.id, message: message.isEmpty ? nil : message))
            infoMessage = "申请已提交,等待对方家主审核"
            await search()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
