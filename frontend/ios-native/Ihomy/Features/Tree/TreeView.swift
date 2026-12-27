import SwiftUI

private struct TreeEditorContext: Identifiable {
    let id = UUID()
    let member: TreeMemberRow?
}

private struct TreeLinkPair: Identifiable, Hashable {
    let id = UUID()
    let fromId: Int64
    let toId: Int64
}

/// 家谱（家族树）：成员节点图谱、亲属称谓计算、成员编辑、从家庭成员导入、关系建立/解除与删除。
struct TreeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var members: [TreeMemberRow] = []
    @State private var importAccounts: [TreeAccount]?
    @State private var loadSequence = 0
    @State private var loading = true
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var refreshToken = 0

    @State private var selectedIds: [Int64] = []
    @State private var connectFrom: Int64?
    @State private var editorContext: TreeEditorContext?
    @State private var showImport = false
    @State private var linkPair: TreeLinkPair?
    @State private var unlinkTarget: TreeMemberRow?
    @State private var deleteTarget: TreeMemberRow?
    @State private var deleting = false

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var loggedIn: Bool { env.session.isLoggedIn }

    private var model: TreeGraphModel {
        TreeGraphLayout.build(members)
    }

    private var orphanCount: Int {
        TreeSupport.orphanLinkCount(members)
    }

    private var selectedMembers: [TreeMemberRow] {
        selectedIds.compactMap { id in members.first(where: { $0.id == id }) }
    }

    var body: some View {
        GeometryReader { geo in
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let errorText {
                        ErrorBanner(message: errorText) { refreshToken += 1 }
                    }
                    if let actionError {
                        ErrorBanner(message: actionError) { self.actionError = nil }
                    }
                    if !loggedIn {
                        EmptyStateView(icon: "person.3.fill", title: "登录后即可查看家庭家谱")
                            .padding(.top, 60)
                    } else if loading && members.isEmpty {
                        LoadingBlock().padding(.top, 60)
                    } else if members.isEmpty && !loading && errorText == nil {
                        emptyState
                    } else if !members.isEmpty {
                        tipBanner
                        if orphanCount > 0 {
                            orphanBanner
                        }
                        treeActions
                        legendCard
                        if connectFrom != nil {
                            connectBanner
                        }
                        graphCard(screenHeight: geo.size.height)
                        kinshipCard
                    }
                }
                .padding(.horizontal, mobile ? 12 : 22)
                .padding(.top, 12)
                .padding(.bottom, 32)
                .frame(maxWidth: 1180)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
        }
        .navigationTitle("家谱")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load() }
        .task(id: "\(env.session.sessionGeneration):\(refreshToken)") { await load() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    refreshToken += 1
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("刷新")
            }
        }
        .sheet(item: $editorContext) { context in
            NavigationStack {
                TreeMemberEditorView(
                    existing: context.member,
                    members: members,
                    onSaved: {
                        refreshToken += 1
                    },
                    onDeleted: {
                        if let id = context.member?.id {
                            selectedIds.removeAll { $0 == id }
                            if connectFrom == id { connectFrom = nil }
                        }
                        refreshToken += 1
                    }
                )
            }
        }
        .sheet(isPresented: $showImport) {
            NavigationStack {
                TreeImportSheet(members: members, initialAccounts: importAccounts) { count in
                    env.showMobileToast("已导入 \(count) 位成员", style: .success)
                    refreshToken += 1
                }
            }
        }
        .sheet(item: $linkPair) { pair in
            if let source = members.first(where: { $0.id == pair.fromId }),
               let target = members.first(where: { $0.id == pair.toId }) {
                NavigationStack {
                    TreeRelationSheet(source: source, target: target, members: members) {
                        env.showMobileToast("关系已保存", style: .success)
                        refreshToken += 1
                    }
                }
            }
        }
        .sheet(item: $unlinkTarget) { member in
            NavigationStack {
                TreeUnlinkSheet(member: member) {
                    refreshToken += 1
                }
            }
        }
        .alert("确定删除该成员吗？其父/母/配偶关联也会被清除", isPresented: Binding(
            get: { deleteTarget != nil },
            set: { if !$0 { deleteTarget = nil } }
        )) {
            Button("取消", role: .cancel) { deleteTarget = nil }
            Button("删除", role: .destructive) {
                if let target = deleteTarget {
                    deleteTarget = nil
                    Task { await deleteMember(target) }
                }
            }
        }
        .onChange(of: members.map(\.id)) { _, ids in
            let valid = Set(ids)
            selectedIds.removeAll { !valid.contains($0) }
            if let source = connectFrom, !valid.contains(source) { connectFrom = nil }
        }
    }

    // MARK: - 顶部提示

    private var tipBanner: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "hand.tap")
                .font(.system(size: 13))
                .foregroundStyle(palette.brand)
                .padding(.top, 1)
            Text("点击任意两位成员，可查看彼此的称谓；点卡片右上角铅笔编辑资料与关系。")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(RoundedRectangle(cornerRadius: 11))
            } else {
                RoundedRectangle(cornerRadius: 11).fill(palette.card)
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 11).strokeBorder(palette.border, lineWidth: 1))
    }

    private var orphanBanner: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 13))
                .foregroundStyle(palette.warning)
                .padding(.top, 1)
            Text("有 \(orphanCount) 条关系指向已不存在的人，请编辑相关成员修正。")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(palette.warning.opacity(0.10), in: RoundedRectangle(cornerRadius: 11))
        .overlay(RoundedRectangle(cornerRadius: 11).strokeBorder(palette.warning.opacity(0.3), lineWidth: 1))
    }

    private var connectBanner: some View {
        let name = TreeSupport.member(connectFrom, in: members)?.displayName ?? ""
        return HStack(spacing: 8) {
            Image(systemName: "link")
                .font(.system(size: 12))
                .foregroundStyle(palette.accent)
            Text("点另一位成员完成连线，点空白处取消")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.text)
            Spacer(minLength: 0)
            Button("取消连接") {
                connectFrom = nil
            }
            .font(.system(size: 12, weight: .medium))
            .foregroundStyle(palette.brand)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 11))
        .overlay(RoundedRectangle(cornerRadius: 11).strokeBorder(palette.accent.opacity(0.35), lineWidth: 1))
        .accessibilityLabel("已选择「\(name)」，点另一位成员完成连线")
    }

    private var canImport: Bool {
        // 成员列表请求失败时保留重试入口，不影响已加载的家谱。
        guard let importAccounts else { return true }
        return !TreeSupport.unlinkedAccounts(importAccounts, in: members).isEmpty
    }

    @ViewBuilder private var actionButtons: some View {
        if canImport {
            BlogActionButton(title: "从家庭成员导入") { showImport = true }
        }
        BlogActionButton(title: "添加成员", primary: true) {
            editorContext = TreeEditorContext(member: nil)
        }
    }

    private var treeActions: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 10) { actionButtons }
            VStack(alignment: .trailing, spacing: 10) { actionButtons }
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    private var emptyState: some View {
        VStack(spacing: 14) {
            EmptyStateView(icon: "person.3", title: "还没有家谱成员，点击「添加成员」录入第一位家人吧")
            treeActions
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 40)
    }

    // MARK: - 图谱

    private func graphHeight(screenHeight: CGFloat) -> CGFloat {
        if mobile {
            return min(max(340, screenHeight * 0.60), 640)
        }
        return min(max(420, screenHeight * 0.68), 780)
    }

    private func graphCard(screenHeight: CGFloat) -> some View {
        TreeGraphView(
            model: model,
            selectedIds: $selectedIds,
            connectFrom: $connectFrom,
            onRequestLink: { from, to in
                guard from != to else { return }
                linkPair = TreeLinkPair(fromId: from, toId: to)
                connectFrom = nil
            },
            onEdit: { member in
                editorContext = TreeEditorContext(member: member)
            },
            onUnlink: { member in
                unlinkTarget = member
            },
            onDelete: { member in
                deleteTarget = member
            },
            onCanvasAdd: {
                editorContext = TreeEditorContext(member: nil)
            }
        )
        .frame(height: graphHeight(screenHeight: screenHeight))
    }

    // MARK: - 称谓面板

    private var kinshipCard: some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 12, style: .continuous)
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("称谓")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                if !selectedIds.isEmpty {
                    Button("清除选择") {
                        selectedIds = []
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(palette.brand)
                }
            }
            if selectedMembers.isEmpty {
                Text("点击选择，用于计算称谓")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Text("点击任意两位成员，查看彼此的称谓")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else if selectedMembers.count == 1 {
                Text("已选中「\(selectedMembers[0].displayName)」，再点一位成员查看称谓")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            } else {
                let a = selectedMembers[0]
                let b = selectedMembers[1]
                let mutual = TreeKinship.mutual(a, b, in: members)
                VStack(alignment: .leading, spacing: 10) {
                    kinshipRow(title: "\(a.displayName) 称呼 \(b.displayName)", result: mutual.aToB)
                    Divider().overlay(palette.line)
                    kinshipRow(title: "\(b.displayName) 称呼 \(a.displayName)", result: mutual.bToA)
                    if !mutual.aToB.hasRelation && !mutual.bToA.hasRelation {
                        Text("两人在图谱中还没有可连通的关系，可编辑成员补上父/母/配偶。")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .modifier(TreeWarmShadow(palette: palette))
    }

    private func kinshipRow(title: String, result: TreeKinshipResult) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(result.label)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(result.hasRelation ? palette.brand : palette.textSecondary)
                Text(result.typeLabel)
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(result.hasRelation ? palette.accent : palette.textTertiary)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(palette.accent.opacity(result.hasRelation ? 0.12 : 0.06), in: RoundedRectangle(cornerRadius: 6))
                if result.hasRelation && result.distance > 0 {
                    Text("\(result.distance) 步")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 0)
            }
            if !result.chain.isEmpty && result.hasRelation {
                Text(result.chain.joined(separator: " → "))
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(2)
            }
        }
    }

    private var legendCard: some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(spacing: 14) {
                HStack(spacing: 5) {
                    Rectangle().fill(Color(hex: 0xE85D75)).frame(width: 22, height: 2.5)
                    Text("夫妻").font(.system(size: 11.5)).foregroundStyle(palette.textSecondary)
                }
                HStack(spacing: 5) {
                    Rectangle().fill(palette.isWarm ? palette.brand.opacity(0.62) : palette.textSecondary.opacity(0.55)).frame(width: 22, height: 2)
                    Text("亲子").font(.system(size: 11.5)).foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 0)
            }
            Text("悬停或选中成员时，只高亮与 TA 相关的关系线")
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardSecondary.opacity(palette.isWarm ? 0.5 : 0.3), in: RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
    }

    // MARK: - 数据

    private func load() async {
        loadSequence += 1
        let sequence = loadSequence
        let generation = env.session.sessionGeneration
        guard loggedIn else {
            members = []
            importAccounts = nil
            loading = false
            errorText = nil
            return
        }
        if members.isEmpty { loading = true }
        errorText = nil
        let api = env.api
        do {
            async let accounts: [TreeAccount]? = try? api.get("/member/list")
            let list: [TreeMemberRow] = try await api.get("/tree/list")
            let available = await accounts
            guard !Task.isCancelled, sequence == loadSequence, generation == env.session.sessionGeneration else { return }
            members = list.sorted { $0.id < $1.id }
            importAccounts = available
        } catch {
            guard !Task.isCancelled, sequence == loadSequence, generation == env.session.sessionGeneration else { return }
            errorText = apiMessage(error)
        }
        loading = false
    }

    private func deleteMember(_ member: TreeMemberRow) async {
        guard !deleting else { return }
        deleting = true
        actionError = nil
        do {
            try await env.api.deleteVoid("/tree/\(member.id)")
            env.showMobileToast("已删除", style: .success)
            selectedIds.removeAll { $0 == member.id }
            if connectFrom == member.id { connectFrom = nil }
            refreshToken += 1
        } catch {
            actionError = apiMessage(error)
        }
        deleting = false
    }
}

private struct TreeWarmShadow: ViewModifier {
    let palette: ThemePalette
    func body(content: Content) -> some View {
        if palette.isWarm {
            content.warmStandardShadow(palette)
        } else {
            content
        }
    }
}
