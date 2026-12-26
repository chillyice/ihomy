import SwiftUI

// MARK: - 弹窗/确认状态

private struct CircleInviteSheetState: Identifiable {
    let id = UUID()
    let code: String
    let expiresAt: String?
}

private enum CircleConfirmAction: Identifiable {
    case leave(CircleItem)
    case disband(CircleItem)
    case remove(CircleItem, CircleFamily)
    case revokeAll

    var id: String {
        switch self {
        case .leave(let c): return "leave-\(c.id)"
        case .disband(let c): return "disband-\(c.id)"
        case .remove(let c, let f): return "remove-\(c.id)-\(f.familyId)"
        case .revokeAll: return "revoke-all"
        }
    }

    var confirmTitle: String {
        switch self {
        case .leave: return "退出"
        case .disband: return "解散"
        case .remove: return "移出"
        case .revokeAll: return "全部收回"
        }
    }

    var message: String {
        switch self {
        case .leave(let c):
            return "确认退出「\(c.displayName)」？之后不再收到这个圈的新分享，已分享的内容会收回。"
        case .disband(let c):
            return "确认解散「\(c.displayName)」？圈内家庭都会被移出，通过它分享出去的内容会全部收回。"
        case .remove(_, let f):
            return "确认把「\(f.displayName)」移出这个圈？之后它看不到这个圈分享的内容。"
        case .revokeAll:
            return "确认收回本家庭分享出去的全部内容？其他家庭会立即看不到。"
        }
    }
}

// MARK: - 亲友圈页面

/// 亲友圈:外分享策略、圈子列表(创建/邀请码加入/邀请/圈内称呼/退出/解散/移出家庭/成员)、默认分享与分享记录。
struct CircleListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var circles: [CircleItem] = []
    @State private var circlesLoading = true
    @State private var circlesError: String?

    @State private var circleEnabled = true
    @State private var sharePolicy = "SELF_ONLY"
    @State private var policyLoading = true
    @State private var policyLoaded = false
    @State private var policySaving = false
    @State private var policyError: String?

    @State private var defaultFamilies: [CircleShareFamily] = []
    @State private var defaultSelected: Set<Int64> = []
    @State private var defaultsLoading = false
    @State private var defaultsSaving = false
    @State private var defaultsError: String?

    @State private var auditItems: [CircleAuditRow] = []
    @State private var auditTotal = 0
    @State private var auditPage = 1
    @State private var auditSize = 10
    @State private var auditLoading = true
    @State private var auditError: String?
    @State private var revokingAll = false

    @State private var actionError: String?
    @State private var inviteLoadingId: Int64?

    @State private var showCreate = false
    @State private var showJoin = false
    @State private var pendingInvite: CircleInviteResult?
    @State private var inviteState: CircleInviteSheetState?

    @State private var aliasTarget: CircleItem?
    @State private var aliasText = ""

    @State private var membersTarget: CircleMembersTarget?
    @State private var confirmAction: CircleConfirmAction?
    @State private var showShared = false

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var loggedIn: Bool { env.session.isLoggedIn }
    private var canManageFamily: Bool {
        env.session.isOwner || (env.session.user?.permissions?.contains("family:manage") ?? false)
    }
    private var auditPageCount: Int {
        max(1, Int(ceil(Double(auditTotal) / Double(max(1, auditSize)))))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                if !loggedIn {
                    CardBox(padding: 16) {
                        EmptyStateView(icon: "circle.dashed", title: "登录后即可查看亲友圈")
                    }
                } else {
                    policyCard
                    circlesCard
                    if canManageFamily {
                        defaultsCard
                    }
                    auditCard
                }
            }
            .padding(.horizontal, mobile ? 12 : 16)
            .padding(.top, 12)
            .padding(.bottom, 32)
            .frame(maxWidth: 980)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("亲友圈")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if loggedIn {
                    Button {
                        showShared = true
                    } label: {
                        Image(systemName: "tray.and.arrow.down")
                    }
                    .accessibilityLabel("分享给我的")
                }
                Button {
                    Task { await loadAll() }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("刷新")
            }
        }
        .navigationDestination(isPresented: $showShared) {
            CircleSharedView()
        }
        .task(id: env.session.familyScopeKey) {
            if loggedIn {
                await loadAll()
            } else {
                resetState()
            }
        }
        .refreshable {
            if loggedIn { await loadAll() }
        }
        .sheet(isPresented: $showCreate, onDismiss: presentPendingInvite) {
            CircleTextInputSheet(
                title: "新建亲友圈",
                hint: "给圈子起个名字，例如「姥姥家」「周末搭子」。",
                placeholder: "亲友圈名称",
                confirmTitle: "创建",
                requiredMessage: "请填写亲友圈名称",
                maxLength: 30
            ) { name in
                await createCircle(name: name)
            }
        }
        .sheet(isPresented: $showJoin) {
            CircleTextInputSheet(
                title: "用邀请码加入",
                hint: "向对方要 8 位邀请码，填进来就能入圈。",
                placeholder: "邀请码",
                confirmTitle: "确认",
                requiredMessage: "请填写邀请码",
                maxLength: 8
            ) { code in
                await joinCircle(code: code)
            }
        }
        .sheet(item: $inviteState) { state in
            CircleInviteSheet(code: state.code, expiresAt: state.expiresAt)
        }
        .sheet(item: $aliasTarget) { circle in
            CircleTextInputSheet(
                title: "圈内称呼",
                hint: "其他家庭会看到这个称呼，留空就用家庭名。",
                placeholder: "圈内称呼",
                initial: aliasText,
                confirmTitle: "保存",
                maxLength: 30,
                allowsEmpty: true
            ) { value in
                await saveAlias(circle: circle, value: value)
            }
        }
        .sheet(item: $membersTarget) { target in
            CircleFamilyMembersSheet(target: target)
        }
        .alert(item: $confirmAction) { item in
            Alert(
                title: Text("提示"),
                message: Text(item.message),
                primaryButton: .destructive(Text(item.confirmTitle)) {
                    let action = item
                    Task { await handleConfirm(action) }
                },
                secondaryButton: .cancel(Text("取消"))
            )
        }
    }

    // MARK: - 外分享设置

    private var policyCard: some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("外分享设置")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                if let policyError {
                    ErrorBanner(message: policyError) {
                        Task { await loadPolicy() }
                    }
                }
                if !canManageFamily {
                    Text("只有家长可以管理亲友圈")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                } else if policyLoading && !policyLoaded {
                    LoadingBlock()
                } else {
                    Toggle(isOn: Binding(get: { circleEnabled }, set: { next in
                        circleEnabled = next
                        Task { await savePolicy(enabled: next) }
                    })) {
                        Text("允许使用亲友圈")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                    }
                    .tint(palette.brand)
                    .disabled(policySaving)

                    VStack(alignment: .leading, spacing: 6) {
                        Text("谁能把内容分享到圈外")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Menu {
                            ForEach(CircleCatalog.policies) { option in
                                Button {
                                    sharePolicy = option.code
                                    Task { await savePolicy(policy: option.code) }
                                } label: {
                                    HStack {
                                        Text(option.label)
                                        if option.code == sharePolicy { Image(systemName: "checkmark") }
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Text(CircleCatalog.policyLabel(sharePolicy))
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.text)
                                Spacer(minLength: 0)
                                if policySaving {
                                    ProgressView().controlSize(.small)
                                } else {
                                    Image(systemName: "chevron.up.chevron.down")
                                        .font(.system(size: 11, weight: .semibold))
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            .ihomyField(palette: palette)
                        }
                        .disabled(policySaving)
                    }

                    Text("关闭只影响之后能不能分享；已经分享出去的内容可以在下面收回。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    // MARK: - 亲友圈列表

    private var circlesCard: some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline) {
                    Text("亲友圈")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 8)
                    if !circles.isEmpty {
                        Text("\(circles.count) 个")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Text("亲友圈只决定「可以和谁互相分享」，入圈本身不会共享任何内容。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)

                HStack(spacing: 8) {
                    if canManageFamily {
                        Button {
                            showCreate = true
                        } label: {
                            CircleMiniButtonLabel(title: "新建亲友圈", icon: "plus", primary: true)
                        }
                        .buttonStyle(.plain)
                        Button {
                            showJoin = true
                        } label: {
                            CircleMiniButtonLabel(title: "用邀请码加入", icon: "key")
                        }
                        .buttonStyle(.plain)
                    } else {
                        Text("只有家长可以管理亲友圈")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 0)
                    Button {
                        showShared = true
                    } label: {
                        CircleMiniButtonLabel(title: "分享给我的", icon: "tray.and.arrow.down")
                    }
                    .buttonStyle(.plain)
                }
                if canManageFamily && circles.count >= CircleCatalog.maxCircles {
                    Text("最多同时加入 3 个亲友圈")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
                if let circlesError {
                    ErrorBanner(message: circlesError) {
                        Task { await loadCircles() }
                    }
                }
                if circlesLoading && circles.isEmpty {
                    LoadingBlock()
                } else if circles.isEmpty {
                    EmptyStateView(icon: "circle.dashed", title: "还没有亲友圈，可以新建一个，或用邀请码加入。")
                } else {
                    VStack(spacing: 10) {
                        ForEach(circles) { circle in
                            circleRow(circle)
                        }
                    }
                }
            }
        }
    }

    private func circleRow(_ circle: CircleItem) -> some View {
        let families = circle.families ?? []
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Text(circle.displayName)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                if circle.mine == true {
                    TagChip(text: "我发起的", tint: palette.green)
                }
                Spacer(minLength: 6)
                Text("\(families.count) 个家庭")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            }
            if families.isEmpty {
                Text("还没有其他家庭加入")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 112), spacing: 8)], alignment: .leading, spacing: 8) {
                    ForEach(families) { family in
                        familyChip(family)
                    }
                }
            }
            if canManageFamily {
                HStack(spacing: 8) {
                    if circle.mine == true {
                        Button {
                            Task { await generateInvite(circle) }
                        } label: {
                            CircleMiniButtonLabel(
                                title: "邀请家庭",
                                icon: "person.badge.plus",
                                loading: inviteLoadingId == circle.id
                            )
                        }
                        .buttonStyle(.plain)
                        .disabled(inviteLoadingId != nil)
                    }
                    Button {
                        aliasText = circle.myAlias ?? ""
                        aliasTarget = circle
                    } label: {
                        CircleMiniButtonLabel(title: "圈内称呼", icon: "pencil")
                    }
                    .buttonStyle(.plain)
                    Spacer(minLength: 0)
                    if circle.mine == true {
                        Button {
                            confirmAction = .disband(circle)
                        } label: {
                            CircleMiniButtonLabel(title: "解散", icon: "trash", destructive: true)
                        }
                        .buttonStyle(.plain)
                    } else {
                        Button {
                            confirmAction = .leave(circle)
                        } label: {
                            CircleMiniButtonLabel(title: "退出", icon: "rectangle.portrait.and.arrow.right", destructive: true)
                        }
                        .buttonStyle(.plain)
                    }
                }
                if circle.mine == true {
                    let others = families.filter { $0.selfFamily != true }
                    if !others.isEmpty {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 132), spacing: 8)], alignment: .leading, spacing: 8) {
                            ForEach(others) { family in
                                Button {
                                    confirmAction = .remove(circle, family)
                                } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "minus.circle")
                                            .font(.system(size: 11))
                                        Text("移出 \(family.displayName)")
                                            .font(.system(size: 11, weight: .medium))
                                            .lineLimit(1)
                                    }
                                    .foregroundStyle(palette.danger)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 5)
                                    .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(0.32), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border.opacity(0.85), lineWidth: 1)
        )
    }

    @ViewBuilder
    private func familyChip(_ family: CircleFamily) -> some View {
        let isSelf = family.selfFamily == true
        let content = HStack(spacing: 4) {
            Image(systemName: isSelf ? "house.fill" : "person.2.fill")
                .font(.system(size: 10))
            Text(isSelf ? "我家" : family.displayName)
                .font(.system(size: 12, weight: isSelf ? .semibold : .regular))
                .lineLimit(1)
            if family.owner == true {
                Image(systemName: "star.fill")
                    .font(.system(size: 8))
                    .foregroundStyle(palette.warning)
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(isSelf ? palette.brand : palette.text)
        .padding(.horizontal, 9)
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            (isSelf ? palette.brand.opacity(0.10) : palette.card),
            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(isSelf ? palette.brand.opacity(0.35) : palette.border, lineWidth: 1)
        )

        if isSelf {
            content
        } else {
            Button {
                membersTarget = CircleMembersTarget(
                    familyId: family.familyId,
                    familyName: family.displayName
                )
            } label: {
                content
            }
            .buttonStyle(.plain)
            .accessibilityLabel("查看 \(family.displayName) 的成员")
        }
    }

    // MARK: - 默认分享

    private var defaultsCard: some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center) {
                    Text("默认分享")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 8)
                    if !defaultFamilies.isEmpty {
                        Button {
                            Task { await saveDefaults() }
                        } label: {
                            CircleMiniButtonLabel(
                                title: defaultsSaving ? "保存中…" : "保存",
                                icon: "checkmark",
                                primary: true,
                                loading: defaultsSaving
                            )
                        }
                        .buttonStyle(.plain)
                        .disabled(defaultsSaving || defaultsLoading)
                    }
                }
                Text("发内容选「亲友圈」时，默认勾选这些家庭；每次发布都可以临时改。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let defaultsError {
                    ErrorBanner(message: defaultsError) {
                        Task { await loadDefaults() }
                    }
                }
                if defaultsLoading && defaultFamilies.isEmpty {
                    LoadingBlock()
                } else if defaultFamilies.isEmpty {
                    Text("还没有可选的圈内家庭，先创建或加入亲友圈。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                } else {
                    VStack(spacing: 6) {
                        ForEach(defaultFamilies) { family in
                            defaultFamilyRow(family)
                        }
                    }
                }
            }
        }
    }

    private func defaultFamilyRow(_ family: CircleShareFamily) -> some View {
        let selected = defaultSelected.contains(family.familyId)
        return Button {
            if selected {
                defaultSelected.remove(family.familyId)
            } else {
                defaultSelected.insert(family.familyId)
            }
        } label: {
            HStack(spacing: 8) {
                Image(systemName: selected ? "checkmark.square.fill" : "square")
                    .font(.system(size: 15))
                    .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                Text(family.displayName)
                    .font(.system(size: 13, weight: selected ? .medium : .regular))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                if let circleName = family.circleName, !circleName.isEmpty {
                    Text(circleName)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(selected ? palette.brand.opacity(0.35) : Color.clear, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(defaultsSaving)
    }

    // MARK: - 分享记录

    private var auditCard: some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("分享记录")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("本家庭分享给其他家庭的内容都记在这里，随时可以收回。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let auditError {
                    ErrorBanner(message: auditError) {
                        Task { await loadAudit(page: auditPage) }
                    }
                }
                if auditLoading && auditItems.isEmpty {
                    LoadingBlock()
                } else if auditItems.isEmpty {
                    EmptyStateView(icon: "tray", title: "还没有分享给其他家庭的内容")
                } else {
                    VStack(spacing: 0) {
                        ForEach(auditItems.indices, id: \.self) { index in
                            let row = auditItems[index]
                            auditRow(row)
                            if index < auditItems.count - 1 {
                                Rectangle()
                                    .fill(palette.line)
                                    .frame(height: 1)
                            }
                        }
                    }
                    if auditTotal > auditSize {
                        HStack(spacing: 12) {
                            Button {
                                Task { await loadAudit(page: max(1, auditPage - 1)) }
                            } label: {
                                Image(systemName: "chevron.left")
                                    .font(.system(size: 12, weight: .semibold))
                                    .frame(width: 30, height: 30)
                                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .disabled(auditPage <= 1 || auditLoading)
                            .foregroundStyle(auditPage <= 1 ? palette.textTertiary : palette.brand)

                            Text("第 \(auditPage) / \(auditPageCount) 页")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)

                            Button {
                                Task { await loadAudit(page: min(auditPageCount, auditPage + 1)) }
                            } label: {
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 12, weight: .semibold))
                                    .frame(width: 30, height: 30)
                                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .disabled(auditPage >= auditPageCount || auditLoading)
                            .foregroundStyle(auditPage >= auditPageCount ? palette.textTertiary : palette.brand)
                            Spacer(minLength: 0)
                        }
                    }
                    if canManageFamily {
                        Button {
                            confirmAction = .revokeAll
                        } label: {
                            CircleMiniButtonLabel(
                                title: "全部收回",
                                icon: "arrow.uturn.backward",
                                destructive: true,
                                loading: revokingAll
                            )
                        }
                        .buttonStyle(.plain)
                        .disabled(revokingAll)
                        .padding(.top, 2)
                    }
                }
            }
        }
    }

    private func auditRow(_ row: CircleAuditRow) -> some View {
        HStack(alignment: .top, spacing: 9) {
            TagChip(text: CircleCatalog.auditKindLabel(row.contentType), tint: palette.brand)
            VStack(alignment: .leading, spacing: 2) {
                Text("分享给 \(row.targetFamilyName ?? "—")")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                HStack(spacing: 6) {
                    if let circleName = row.circleName, !circleName.isEmpty {
                        Text(circleName)
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    Text(CircleFormat.dateTime(row.createdAt))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 8)
    }

    // MARK: - 数据加载

    private func resetState() {
        circles = []
        circlesLoading = false
        circlesError = nil
        policyLoaded = false
        policyLoading = false
        policyError = nil
        defaultFamilies = []
        defaultSelected = []
        defaultsLoading = false
        auditItems = []
        auditTotal = 0
        auditPage = 1
        auditLoading = false
        auditError = nil
    }

    private func loadAll() async {
        await loadCircles()
        await loadPolicy()
        if canManageFamily {
            await loadDefaults()
        } else {
            defaultFamilies = []
            defaultSelected = []
            defaultsError = nil
        }
        await loadAudit(page: 1)
    }

    private func loadCircles() async {
        circlesLoading = true
        circlesError = nil
        defer { circlesLoading = false }
        do {
            let list: [CircleItem] = try await env.api.get("/circle/list")
            circles = list
        } catch {
            circlesError = apiMessage(error)
        }
    }

    private func loadPolicy() async {
        guard canManageFamily else {
            policyLoaded = true
            policyLoading = false
            return
        }
        policyLoading = true
        policyError = nil
        defer {
            policyLoading = false
            policyLoaded = true
        }
        do {
            let settings: CircleFamilySettings = try await env.api.get("/family")
            circleEnabled = (settings.circleEnabled ?? 1) != 0
            let raw = (settings.sharePolicy ?? "SELF_ONLY").uppercased()
            sharePolicy = CircleCatalog.policies.contains(where: { $0.code == raw }) ? raw : "SELF_ONLY"
        } catch {
            policyError = apiMessage(error)
        }
    }

    private func loadDefaults() async {
        guard canManageFamily else { return }
        defaultsLoading = true
        defaultsError = nil
        defer { defaultsLoading = false }
        do {
            let data: CircleShareDefaults = try await env.api.get("/family/share-default")
            defaultFamilies = data.families ?? []
            defaultSelected = Set(data.targetFamilyIds ?? [])
        } catch {
            defaultsError = apiMessage(error)
        }
    }

    private func loadAudit(page: Int) async {
        auditLoading = true
        auditError = nil
        defer { auditLoading = false }
        do {
            let data: CircleAuditResponse = try await env.api.get("/family/share-audit", query: [
                URLQueryItem(name: "page", value: String(max(1, page))),
                URLQueryItem(name: "size", value: String(auditSize))
            ])
            auditItems = data.items ?? []
            auditTotal = data.total ?? 0
            auditPage = max(1, data.page ?? page)
            if let size = data.size, size > 0 { auditSize = size }
        } catch {
            auditError = apiMessage(error)
        }
    }

    // MARK: - 操作

    private func presentPendingInvite() {
        guard let invite = pendingInvite else { return }
        pendingInvite = nil
        if let code = invite.code, !code.isEmpty {
            inviteState = CircleInviteSheetState(code: code, expiresAt: invite.expiresAt)
        }
    }

    private func createCircle(name: String) async -> String? {
        actionError = nil
        do {
            let created: CircleItem = try await env.api.post("/circle", body: CircleRequest(name: name, coverImage: nil))
            env.showMobileToast("亲友圈已创建", style: .success)
            await loadCircles()
            await loadDefaults()
            if let code = created.inviteCode, !code.isEmpty {
                pendingInvite = CircleInviteResult(code: code, expiresAt: created.inviteExpiresAt, circleId: created.id)
            }
            return nil
        } catch {
            return apiMessage(error)
        }
    }

    private func joinCircle(code: String) async -> String? {
        actionError = nil
        do {
            let _: CircleItem = try await env.api.post(
                "/circle/join",
                body: CircleJoinRequest(code: code.uppercased())
            )
            env.showMobileToast("已加入亲友圈", style: .success)
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
            return nil
        } catch {
            return apiMessage(error)
        }
    }

    private func savePolicy(enabled: Bool? = nil, policy: String? = nil) async {
        guard !policySaving else { return }
        let nextEnabled = enabled ?? circleEnabled
        let nextPolicy = policy ?? sharePolicy
        circleEnabled = nextEnabled
        sharePolicy = nextPolicy
        policySaving = true
        policyError = nil
        defer { policySaving = false }
        do {
            try await env.api.putVoid(
                "/family",
                body: CirclePolicyRequest(circleEnabled: nextEnabled ? 1 : 0, sharePolicy: nextPolicy)
            )
            env.showMobileToast("设置已保存", style: .success)
        } catch {
            let message = apiMessage(error)
            let previous = await fetchPolicySnapshot()
            if let previous {
                circleEnabled = previous.enabled
                sharePolicy = previous.policy
            }
            policyError = message
        }
    }

    private func fetchPolicySnapshot() async -> (enabled: Bool, policy: String)? {
        do {
            let settings: CircleFamilySettings = try await env.api.get("/family")
            let raw = (settings.sharePolicy ?? "SELF_ONLY").uppercased()
            let policy = CircleCatalog.policies.contains(where: { $0.code == raw }) ? raw : "SELF_ONLY"
            return ((settings.circleEnabled ?? 1) != 0, policy)
        } catch {
            return nil
        }
    }

    private func generateInvite(_ circle: CircleItem) async {
        guard inviteLoadingId == nil else { return }
        actionError = nil
        inviteLoadingId = circle.id
        defer { inviteLoadingId = nil }
        do {
            let data: CircleInviteResult = try await env.api.post(
                "/circle/\(circle.id)/invite",
                body: EmptyBody()
            )
            if let code = data.code, !code.isEmpty {
                inviteState = CircleInviteSheetState(code: code, expiresAt: data.expiresAt)
                await loadCircles()
            } else {
                actionError = "生成邀请码失败，请稍后重试"
            }
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func saveAlias(circle: CircleItem, value: String) async -> String? {
        actionError = nil
        do {
            try await env.api.putVoid(
                "/circle/\(circle.id)/alias",
                body: CircleAliasRequest(alias: value)
            )
            env.showMobileToast("称呼已保存", style: .success)
            await loadCircles()
            await loadDefaults()
            return nil
        } catch {
            return apiMessage(error)
        }
    }

    private func saveDefaults() async {
        guard !defaultsSaving else { return }
        defaultsSaving = true
        defaultsError = nil
        actionError = nil
        defer { defaultsSaving = false }
        do {
            let data: CircleShareDefaults = try await env.api.put(
                "/family/share-default",
                body: CircleShareDefaultsRequest(targetFamilyIds: Array(defaultSelected).sorted())
            )
            defaultFamilies = data.families ?? []
            defaultSelected = Set(data.targetFamilyIds ?? [])
            env.showMobileToast("默认分享家庭已保存", style: .success)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func handleConfirm(_ action: CircleConfirmAction) async {
        confirmAction = nil
        switch action {
        case .leave(let circle):
            await leaveCircle(circle)
        case .disband(let circle):
            await disbandCircle(circle)
        case .remove(let circle, let family):
            await removeFamily(circle, family)
        case .revokeAll:
            await revokeAllShares()
        }
    }

    private func leaveCircle(_ circle: CircleItem) async {
        actionError = nil
        do {
            try await env.api.postVoid("/circle/\(circle.id)/leave", body: EmptyBody())
            env.showMobileToast("已退出亲友圈", style: .success)
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func disbandCircle(_ circle: CircleItem) async {
        actionError = nil
        do {
            try await env.api.deleteVoid("/circle/\(circle.id)")
            env.showMobileToast("亲友圈已解散", style: .success)
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func removeFamily(_ circle: CircleItem, _ family: CircleFamily) async {
        actionError = nil
        do {
            try await env.api.deleteVoid("/circle/\(circle.id)/family/\(family.familyId)")
            env.showMobileToast("已移出", style: .success)
            await loadCircles()
            await loadDefaults()
            await loadAudit(page: 1)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func revokeAllShares() async {
        guard !revokingAll else { return }
        revokingAll = true
        actionError = nil
        defer { revokingAll = false }
        do {
            let data: CircleRevokeResult = try await env.api.post(
                "/family/share-audit/revoke-all",
                body: EmptyBody()
            )
            env.showMobileToast("已收回 \(data.revoked ?? 0) 条分享", style: .success)
            await loadAudit(page: 1)
        } catch {
            actionError = apiMessage(error)
        }
    }
}

// MARK: - 小按钮样式

private struct CircleMiniButtonLabel: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let icon: String
    var primary: Bool = false
    var destructive: Bool = false
    var loading: Bool = false

    var body: some View {
        let palette = env.theme.palette
        let foreground: Color = primary ? palette.brandText : (destructive ? palette.danger : palette.textSecondary)
        let background: Color = primary ? palette.brand : (destructive ? palette.danger.opacity(0.08) : palette.backgroundSecondary.opacity(0.65))
        HStack(spacing: 4) {
            if loading {
                ProgressView()
                    .controlSize(.mini)
                    .tint(foreground)
            } else {
                Image(systemName: icon)
                    .font(.system(size: 11, weight: .medium))
            }
            Text(title)
                .font(.system(size: 12, weight: primary ? .semibold : .medium))
                .lineLimit(1)
        }
        .foregroundStyle(foreground)
        .padding(.horizontal, 9)
        .padding(.vertical, 6)
        .background(background, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(primary ? Color.clear : palette.border.opacity(0.85), lineWidth: 1)
        )
        .opacity(loading ? 0.75 : 1)
    }
}
