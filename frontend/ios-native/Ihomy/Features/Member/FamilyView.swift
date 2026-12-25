import SwiftUI

/// 当前家庭设置:基本信息、天气预警推送开关、入家申请审核、生成邀请码。
struct FamilyView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var family: FamilyInfo?
    @State private var weatherPush = true
    @State private var applies: [FamilyApplyItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var saving = false
    @State private var infoMessage: String?

    @State private var name = ""
    @State private var description = ""
    @State private var coverText = ""
    @State private var coverSubtitle = ""
    @State private var isPublic = true
    @State private var circleEnabled = true
    @State private var sharePolicy = "SELF_ONLY"

    private var canManage: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("family:manage") ?? false)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && family == nil {
                    LoadingBlock()
                } else if let family {
                    basicCard(family, palette: palette)
                    if canManage {
                        weatherCard(palette: palette)
                        appliesSection(palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("家庭设置")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                if canManage {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
    }

    private func basicCard(_ family: FamilyInfo, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "家庭信息", trailing: family.name)
                if canManage {
                    field("家庭名称", text: $name)
                    field("家庭简介", text: $description, axis: .vertical)
                    field("封面文字", text: $coverText)
                    field("封面副标题", text: $coverSubtitle)
                    Toggle("公开家庭(可被搜索与申请加入)", isOn: $isPublic)
                        .tint(palette.brand)
                        .font(.subheadline)
                        .foregroundStyle(palette.text)
                    Toggle("参与亲友圈", isOn: $circleEnabled)
                        .tint(palette.brand)
                        .font(.subheadline)
                        .foregroundStyle(palette.text)
                    Picker("外分享策略", selection: $sharePolicy) {
                        Text("仅本人可分享").tag("SELF_ONLY")
                        Text("仅家长可分享").tag("OWNER_ONLY")
                        Text("关闭分享").tag("OFF")
                    }
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                } else {
                    infoRow("家庭名称", family.name ?? "—", palette: palette)
                    infoRow("家庭简介", (family.description?.isEmpty == false ? family.description! : "—"), palette: palette)
                }
            }
        }
    }

    private func weatherCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            Toggle(isOn: Binding(get: { weatherPush }, set: { value in
                weatherPush = value
                Task { await saveWeatherPush(value) }
            })) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("天气预警推送")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(palette.text)
                    Text("关闭后本家庭不再收到天气预警类站内推送")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .tint(palette.brand)
        }
    }

    @ViewBuilder
    private func appliesSection(palette: ThemePalette) -> some View {
        let pending = applies.filter { ($0.status ?? "PENDING") == "PENDING" }
        if !pending.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle(title: "入家申请", trailing: "\(pending.count) 条待处理")
                ForEach(pending) { item in
                    CardBox(padding: 12) {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text(item.applicantName ?? "未知")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                Spacer()
                                if let createdAt = item.createdAt {
                                    Text(IhomyFormat.dateTime(createdAt))
                                        .font(.caption)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            if let message = item.message, !message.isEmpty {
                                Text(message)
                                    .font(.footnote)
                                    .foregroundStyle(palette.textSecondary)
                            }
                            HStack(spacing: 12) {
                                Button("拒绝") { Task { await handleApply(item, approve: false) } }
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.danger)
                                Button("通过") { Task { await handleApply(item, approve: true) } }
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.brand)
                            }
                        }
                    }
                }
            }
        }
    }

    private func field(_ title: String, text: Binding<String>, axis: Axis = .horizontal) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            TextField(title, text: text, axis: axis)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .ihomyField(palette: palette)
        }
    }

    private func infoRow(_ title: String, _ value: String, palette: ThemePalette) -> some View {
        HStack(alignment: .top) {
            Text(title)
                .font(.footnote)
                .foregroundStyle(palette.textTertiary)
            Spacer(minLength: 12)
            Text(value)
                .font(.footnote)
                .foregroundStyle(palette.text)
                .multilineTextAlignment(.trailing)
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let info: FamilyInfo = try await env.api.get("/family")
            family = info
            name = info.name ?? ""
            description = info.description ?? ""
            coverText = info.coverText ?? ""
            coverSubtitle = info.coverSubtitle ?? ""
            isPublic = (info.isPublic ?? 1) != 0
            circleEnabled = (info.circleEnabled ?? 1) != 0
            sharePolicy = info.sharePolicy ?? "SELF_ONLY"
            if canManage {
                if let push: WeatherAlertPushSetting = try? await env.api.get("/family/weather-alert-push") {
                    weatherPush = push.enabled ?? true
                }
                if let list: [FamilyApplyItem] = try? await env.api.get("/family/apply/list") {
                    applies = list
                }
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let request = FamilyUpdateRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            description: description,
            coverText: coverText,
            coverSubtitle: coverSubtitle,
            isPublic: isPublic ? 1 : 0,
            circleEnabled: circleEnabled ? 1 : 0,
            sharePolicy: sharePolicy
        )
        do {
            let _: FamilyInfo = try await env.api.put("/family", body: request)
            infoMessage = "家庭设置已保存"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveWeatherPush(_ enabled: Bool) async {
        do {
            try await env.api.putVoid("/family/weather-alert-push", query: [URLQueryItem(name: "enabled", value: enabled ? "true" : "false")], body: EmptyBody())
        } catch {
            weatherPush = !enabled
            errorText = apiMessage(error)
        }
    }

    private func handleApply(_ item: FamilyApplyItem, approve: Bool) async {
        do {
            try await env.api.putVoid("/family/apply/\(item.id)", query: [URLQueryItem(name: "action", value: approve ? "approve" : "reject")], body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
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
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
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
                    .disabled(searching)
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
        searching = true
        defer { searching = false }
        do {
            searchResults = try await env.api.get("/family/search", query: [URLQueryItem(name: "keyword", value: keyword)])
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
