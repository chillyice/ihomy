import SwiftUI
import Observation

// MARK: - 愿望单模型

/// 愿望单条目。字段与 Web `wishApi.list()` 返回保持一致；`sourceId` 后端为字符串快照。
struct WishItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let reason: String?
    let category: String?
    let sourceType: String?
    let sourceId: String?
    let sourceTitle: String?
    let status: String?
    let requesterName: String?
    let achievedAt: String?
    let createdAt: String?
    let visibility: String?
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?

    var normalizedStatus: String { status ?? "PENDING" }

    var statusLabel: String {
        switch normalizedStatus {
        case "ACHIEVED": return "已实现"
        case "ABANDONED": return "已放弃"
        default: return "待实现"
        }
    }

    var visibilityLabel: String {
        switch visibility {
        case "PUBLIC": return "公开"
        case "CIRCLE": return "亲友圈"
        case "PRIVATE": return "仅自己"
        default: return "家庭"
        }
    }
}

struct WishRequest: Encodable {
    var title: String?
    var reason: String?
    var category: String?
    var status: String?
    var sourceType: String?
    var sourceId: String?
    var sourceTitle: String?
    var visibility: String?
}

private struct WishCreatedResponse: Decodable {
    let id: Int64?
}

private struct WishShareFamily: Decodable, Identifiable {
    let familyId: Int64?
    let familyName: String?
    let familyCoverImage: String?
    let alias: String?
    let circleId: Int64?
    let circleName: String?

    var id: Int64 { familyId ?? 0 }
    var displayName: String {
        if let alias, !alias.isEmpty { return alias }
        return familyName ?? "家庭"
    }
    /// 家庭名可能与圈名重复，只在有圈名时做小字补充，不暴露成员。
    var circleLabel: String {
        let name = alias?.isEmpty == false ? familyName : nil
        return [name, circleName].compactMap { value -> String? in
            guard let value, !value.isEmpty else { return nil }
            return value
        }.joined(separator: " · ")
    }
}

private struct WishShareDefaults: Decodable {
    let families: [WishShareFamily]?
    let targetFamilyIds: [Int64]?
}

private struct WishAudienceResponse: Decodable {
    let selectedFamilyIds: [Int64]?
    let canShare: Bool?
}

private struct WishAudienceSaveRequest: Encodable {
    let targetFamilyIds: [Int64]
}

private struct WishAudienceSaveResponse: Decodable {
    let targetCount: Int?
}

/// 「给谁看」面板状态，对应 Web `useAudience()`：家庭清单来自 `/family/share-default`，
/// 新建套默认分享家庭，编辑读本条内容已经分享的家庭；不勾任何家庭 = 只给自家人。
@MainActor
@Observable
private final class WishAudienceStore {
    var families: [WishShareFamily] = []
    var selected: Set<Int64> = []
    var defaults: Set<Int64> = []
    var canShare = true
    var loaded = false
    var loading = false
    var errorText: String?

    func load(env: AppEnvironment, contentId: Int64?, applyDefaults: Bool) async {
        loading = true
        errorText = nil
        defer {
            loading = false
            loaded = true
        }
        var defaults: [Int64] = []
        if env.session.isLoggedIn {
            do {
                let data: WishShareDefaults = try await env.api.get("/family/share-default")
                families = data.families ?? []
                defaults = data.targetFamilyIds ?? []
                self.defaults = Set(defaults)
            } catch {
                families = []
                canShare = false
                errorText = apiMessage(error)
            }
            if let contentId {
                do {
                    let data: WishAudienceResponse = try await env.api.get("/wish/\(contentId)/audience")
                    selected = Set(data.selectedFamilyIds ?? [])
                    canShare = data.canShare ?? canShare
                } catch {
                    canShare = false
                    errorText = apiMessage(error)
                }
            } else if applyDefaults {
                selected = Set(defaults)
            }
        }
    }

    func toggle(_ familyId: Int64) {
        if selected.contains(familyId) {
            selected.remove(familyId)
        } else {
            selected.insert(familyId)
        }
    }
}

/// 自适应换行布局：分类标签、操作按钮与家庭勾选项在窄屏自动折行。
private struct WishFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = max(proposal.width ?? 320, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(ProposedViewSize(width: width, height: nil))
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            maxX = max(maxX, x + size.width)
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxX, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = max(bounds.width, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(ProposedViewSize(width: width, height: nil))
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - 愿望单页

func wishCategories(_ raw: String, pending: String = "") -> [String] {
    var seen = Set<String>()
    return (raw + "," + pending).components(separatedBy: CharacterSet(charactersIn: ",，"))
        .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        .filter { !$0.isEmpty && seen.insert($0).inserted }
}

struct WishListView: View {
    @Environment(AppEnvironment.self) private var env
    private let initialShopping: Bool
    @State private var shoppingHandled = false
    @State private var shoppingDraft = false

    init(initialShopping: Bool = false) {
        self.initialShopping = initialShopping
    }

    @State private var items: [WishItem] = []
    @State private var filter = "all"
    @State private var loading = false
    @State private var loadError: String?
    @State private var showCreate = false
    @State private var editing: WishItem?
    @State private var pendingDelete: WishItem?
    @State private var shareTarget: WishItem?
    @State private var busyIds: Set<Int64> = []

    private let filters = ["all", "open", "done"]
    private let categories = ["生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他"]
    private let responsiveColumns = [GridItem(.adaptive(minimum: 220), spacing: 14, alignment: .top)]

    private var visibleItems: [WishItem] {
        switch filter {
        case "open":
            return items.filter { ($0.status ?? "PENDING") == "PENDING" }
        case "done":
            return items.filter { ($0.status ?? "PENDING") == "ACHIEVED" }
        default:
            return items
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette: palette)
                if let loadError, !items.isEmpty {
                    ErrorBanner(message: loadError) { Task { await load() } }
                }
                content(palette: palette)
            }
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 20)
            .padding(.top, 12)
            .padding(.bottom, 28)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("愿望单")
        .onReceive(NotificationCenter.default.publisher(for: .familyQuickChange)) { notice in
            guard !env.session.isReview, notice.object as? String == env.session.familyScopeKey else { return }
            Task { await load() }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task(id: env.session.familyScopeKey) {
            if initialShopping, env.session.isLoggedIn, !shoppingHandled {
                shoppingHandled = true
                shoppingDraft = true
                showCreate = true
            }
            await load()
        }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            WishEditorView(categories: categories, initialShopping: shoppingDraft) { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            WishEditorView(existing: item, categories: categories) { Task { await load() } }
        }
        .sheet(item: $shareTarget) { item in
            WishShareSheet(item: item) { await load() }
        }
        .confirmationDialog(
            "确认删除这个愿望？",
            isPresented: Binding(
                get: { pendingDelete != nil },
                set: { if !$0 { pendingDelete = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingDelete
        ) { wish in
            Button("删除", role: .destructive) { Task { await delete(wish) } }
            Button("取消", role: .cancel) {}
        } message: { wish in
            Text("确定删除愿望「\(wish.title)」吗？")
        }
    }

    // MARK: 工具栏与筛选

    private func toolbar(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if env.session.isLoggedIn {
                HStack {
                    Spacer(minLength: 0)
                    Button {
                        shoppingDraft = false
                        showCreate = true
                    } label: {
                        Label("添加愿望", systemImage: "plus")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                }
                .warmPageToolbar(palette)
            }
            HStack(spacing: 22) {
                ForEach(filters, id: \.self) { value in
                    let active = filter == value
                    Button {
                        filter = value
                    } label: {
                        VStack(spacing: 6) {
                            Text(filterLabel(value))
                                .font(.system(size: 14, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                            Rectangle().fill(active ? palette.brand : Color.clear).frame(height: 2)
                        }
                        .fixedSize(horizontal: true, vertical: false)
                        .frame(minHeight: 44, alignment: .bottom)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
                Spacer(minLength: 0)
            }
            .background(alignment: .bottom) {
                Rectangle().fill(palette.line).frame(height: 1)
            }
        }
    }

    private func filterLabel(_ value: String) -> String {
        switch value {
        case "open": return "待实现"
        case "done": return "已实现"
        default: return "全部"
        }
    }

    // MARK: 内容区

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        if loading && items.isEmpty {
            LoadingBlock()
        } else if let loadError, items.isEmpty {
            ErrorBanner(message: loadError) { Task { await load() } }
        } else if visibleItems.isEmpty {
            EmptyStateView(
                icon: "star.circle",
                title: "还没有愿望",
                message: "许一个全家一起实现的吧"
            )
        } else {
            LazyVGrid(columns: responsiveColumns, alignment: .leading, spacing: 14) {
                ForEach(visibleItems) { item in
                    wishCard(item, palette: palette)
                }
            }
        }
    }

    private func wishCard(_ item: WishItem, palette: ThemePalette) -> some View {
        let status = item.normalizedStatus
        let readOnly = item.readOnly == true
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
        return VStack(alignment: .leading, spacing: 8) {
            topRow(item, palette: palette, status: status)
            if let shared = item.sharedFrom, shared.familyName != nil || shared.alias != nil {
                HStack(spacing: 4) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 10))
                    Text(sharedFromText(shared))
                        .font(.system(size: 11))
                }
                .foregroundStyle(palette.accent)
            }
            if let sourceType = item.sourceType, !sourceType.isEmpty {
                sourceRow(item, sourceType: sourceType, palette: palette)
            }
            if let reason = item.reason, !reason.isEmpty {
                Text(reason)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let category = item.category, !category.isEmpty {
                WishFlowLayout(spacing: 6) {
                    ForEach(categoryTags(category), id: \.self) { tag in
                        TagChip(text: tag, tint: palette.textSecondary, wash: palette.cardSecondary)
                    }
                }
            }
            metaRow(item, palette: palette, status: status)
            if env.session.isLoggedIn && !readOnly {
                actionsRow(item, palette: palette, status: status)
            }
        }
        .padding(.vertical, 16)
        .padding(.horizontal, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .warmShadowIfNeeded(palette)
        .opacity(status == "ACHIEVED" ? 0.65 : status == "ABANDONED" ? 0.45 : 1)
        .contentShape(shape)
        .contextMenu {
            if env.session.isLoggedIn && !readOnly {
                Button {
                    editing = item
                } label: {
                    Label("编辑", systemImage: "square.and.pencil")
                }
                if item.visibility == "CIRCLE" {
                    Button {
                        shareTarget = item
                    } label: {
                        Label("分享给哪些家庭", systemImage: "square.and.arrow.up")
                    }
                }
                Button(role: .destructive) {
                    pendingDelete = item
                } label: {
                    Label("删除", systemImage: "trash")
                }
            }
        }
    }

    private func topRow(_ item: WishItem, palette: ThemePalette, status: String) -> some View {
        HStack(alignment: .center, spacing: 8) {
            Text(item.title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .strikethrough(status == "ACHIEVED")
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
            TagChip(text: item.statusLabel, tint: statusTint(status, palette: palette), wash: statusTint(status, palette: palette).opacity(0.12))
        }
    }

    private func statusTint(_ status: String, palette: ThemePalette) -> Color {
        switch status {
        case "ACHIEVED": return palette.green
        case "ABANDONED": return palette.textSecondary
        default: return palette.warning
        }
    }

    private func sharedFromText(_ shared: SharedFromInfo) -> String {
        let name = [shared.alias, shared.familyName].compactMap { value -> String? in
            guard let value, !value.isEmpty else { return nil }
            return value
        }.first ?? ""
        return "来自 \(name)"
    }

    private func sourceRow(_ item: WishItem, sourceType: String, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Button {
                goSource(sourceType)
            } label: {
                TagChip(
                    text: "来自\(sourceLabel(sourceType))",
                    tint: palette.brand,
                    wash: palette.cardSecondary.opacity(0.8)
                )
            }
            .buttonStyle(.plain)
            if let sourceTitle = item.sourceTitle, !sourceTitle.isEmpty {
                Text(sourceTitle)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
        }
    }

    private func sourceLabel(_ type: String) -> String {
        switch type {
        case "CINEMA": return "放映厅"
        case "ANNIVERSARY": return "纪念日"
        case "GAME": return "小游戏"
        case "PLAN": return "家庭计划"
        default: return "来源"
        }
    }

    private func goSource(_ type: String) {
        switch type {
        case "CINEMA": env.router.open(.cinema)
        case "ANNIVERSARY": env.router.open(.anniversary)
        case "GAME": env.router.open(.games)
        case "PLAN": env.router.open(.plan)
        default: break
        }
    }

    private func categoryTags(_ raw: String) -> [String] {
        raw.components(separatedBy: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }

    private func metaRow(_ item: WishItem, palette: ThemePalette, status: String) -> some View {
        let trailing: String = {
            if status == "ACHIEVED", let achievedAt = item.achievedAt, !achievedAt.isEmpty {
                return "达成于 \(String(achievedAt.prefix(10)))"
            }
            return String((item.createdAt ?? "").prefix(10))
        }()
        return Group {
            if env.layout.isMobileLayout {
                VStack(alignment: .leading, spacing: 4) {
                    requesterText(item, palette: palette)
                    if !trailing.isEmpty {
                        Text(trailing)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
            } else {
                HStack(spacing: 8) {
                    requesterText(item, palette: palette)
                    Spacer(minLength: 6)
                    if !trailing.isEmpty {
                        Text(trailing)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
            }
        }
    }

    private func requesterText(_ item: WishItem, palette: ThemePalette) -> some View {
        Text("\(item.requesterName ?? "家人") 许下")
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
    }

    private func actionsRow(_ item: WishItem, palette: ThemePalette, status: String) -> some View {
        let busy = busyIds.contains(item.id)
        return WishFlowLayout(spacing: 6) {
            if status == "PENDING" {
                wishActionButton("已实现", tint: palette.green, filled: false) {
                    Task { await updateStatus(item, status: "ACHIEVED") }
                }
                wishActionButton("放弃", tint: palette.textSecondary, filled: false) {
                    Task { await updateStatus(item, status: "ABANDONED") }
                }
            } else {
                wishActionButton("恢复", tint: palette.textSecondary, filled: true) {
                    Task { await updateStatus(item, status: "PENDING") }
                }
            }
            if item.visibility == "CIRCLE" {
                wishIconButton("square.and.arrow.up", accessibility: "分享给哪些家庭", tint: palette.brand) {
                    shareTarget = item
                }
            }
            wishIconButton("square.and.pencil", accessibility: "编辑愿望", tint: palette.brand) {
                editing = item
            }
            wishIconButton("trash", accessibility: "删除愿望", tint: palette.danger) {
                pendingDelete = item
            }
        }
        .opacity(busy ? 0.55 : 1)
        .disabled(busy)
    }

    private func wishActionButton(_ title: String, tint: Color, filled: Bool, action: @escaping () -> Void) -> some View {
        let palette = env.theme.palette
        return Button(action: action) {
            Text(title)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(tint)
                .padding(.horizontal, 11)
                .padding(.vertical, 5)
                .background(filled ? palette.cardSecondary : Color.clear, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(filled ? palette.border : tint.opacity(0.35), lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }

    private func wishIconButton(_ systemName: String, accessibility: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(tint)
                .frame(width: 30, height: 28)
                .background(env.theme.palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(accessibility)
    }

    // MARK: 数据

    private func load() async {
        guard env.session.isLoggedIn else {
            items = []
            loadError = nil
            return
        }
        loading = true
        loadError = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/wish/list")
        } catch is CancellationError {
            return
        } catch {
            loadError = apiMessage(error)
        }
    }

    private func updateStatus(_ item: WishItem, status: String) async {
        guard !busyIds.contains(item.id) else { return }
        busyIds.insert(item.id)
        defer { busyIds.remove(item.id) }
        do {
            try await env.api.putVoid("/wish/\(item.id)", body: WishRequest(status: status))
            let message: String
            switch status {
            case "ACHIEVED": message = "愿望达成了，恭喜！"
            case "ABANDONED": message = "已放弃"
            default: message = "已恢复"
            }
            env.showMobileToast(message, style: .success)
            await load()
        } catch {
            loadError = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func delete(_ item: WishItem) async {
        guard !busyIds.contains(item.id) else { return }
        busyIds.insert(item.id)
        defer { busyIds.remove(item.id) }
        do {
            try await env.api.deleteVoid("/wish/\(item.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
        } catch {
            loadError = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

private extension View {
    @ViewBuilder
    func warmShadowIfNeeded(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            warmShadow(palette)
        } else {
            self
        }
    }
}

// MARK: - 编辑愿望

struct WishEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    var existing: WishItem?
    var categories: [String] = ["生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他"]
    var initialShopping = false
    var onSaved: () -> Void
    @State private var populated = false

    @State private var title = ""
    @State private var reason = ""
    @State private var selectedCats: [String] = []
    @State private var customCategory = ""
    @State private var categoriesExpanded = false
    @State private var visibility = "FAMILY"
    @State private var saving = false
    @State private var errorText: String?
    @State private var audience = WishAudienceStore()

    private let visibilityOptions: [(value: String, label: String)] = [("PUBLIC", "公开"), ("CIRCLE", "亲友圈"), ("FAMILY", "家庭"), ("PRIVATE", "私密")]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    editorField("愿望", palette: palette) {
                        TextField("如：全家去看一场极光", text: $title)
                            .textFieldStyle(.plain)
                            .font(.subheadline)
                            .foregroundStyle(palette.text)
                            .editorInput(palette)
                    }
                    editorField("理由", palette: palette) {
                        TextField("为什么想实现它（可选）", text: $reason, axis: .vertical)
                            .lineLimit(2...4)
                            .textFieldStyle(.plain)
                            .font(.subheadline)
                            .foregroundStyle(palette.text)
                            .editorInput(palette)
                    }
                    editorField("分类", palette: palette) {
                        categoryEditor(palette: palette)
                    }
                    editorField("可见范围", palette: palette) {
                        EditorRadioGroup(selection: $visibility, options: visibilityOptions, hint: visibilityHint)
                    }
                    if visibility == "CIRCLE" {
                        audienceSection(palette: palette)
                    }
                    if let errorText {
                        Text(errorText)
                            .font(.footnote)
                            .foregroundStyle(palette.danger)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .modifier(EditorSheetStyle(
                title: existing == nil ? "添加愿望" : "编辑愿望",
                saving: saving,
                canSave: !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && (visibility != "CIRCLE" || audience.loaded)
            ) {
                Task { await save() }
            })
            .onAppear { populate() }
            .task(id: existing?.id) {
                await audience.load(env: env, contentId: existing?.id, applyDefaults: existing == nil)
            }
        }
    }

    private func editorField<Content: View>(_ label: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            content()
        }
    }

    private func categoryEditor(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .leading) {
                Button {
                    if categoriesExpanded { addCustomCategory() }
                    categoriesExpanded.toggle()
                } label: {
                    HStack {
                        if selectedCats.isEmpty {
                            Text("选择或输入分类")
                                .font(.subheadline)
                                .foregroundStyle(palette.textTertiary)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: categoriesExpanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .frame(minHeight: 44)
                    .padding(.horizontal, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("wish.categories")
                .accessibilityLabel(categoriesExpanded ? "收起分类" : "展开分类")
                .accessibilityValue(selectedCats.joined(separator: "、"))
                if !selectedCats.isEmpty {
                    WishFlowLayout(spacing: 4) {
                        ForEach(selectedCats, id: \.self) { value in
                            Button { selectedCats.removeAll { $0 == value } } label: {
                                HStack(spacing: 6) {
                                    Text(value)
                                        .font(.footnote)
                                        .foregroundStyle(palette.text)
                                    Image(systemName: "xmark")
                                        .font(.system(size: 10, weight: .medium))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                .padding(.horizontal, 8)
                                .padding(.vertical, 5)
                                .background(palette.text.opacity(0.06), in: RoundedRectangle(cornerRadius: 7))
                                .frame(minWidth: 44, minHeight: 44)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("移除分类\(value)")
                        }
                    }
                    .padding(.leading, 5)
                    .padding(.trailing, 44)
                }
            }
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))

            if categoriesExpanded {
                HStack(spacing: 8) {
                    TextField("选择或输入分类", text: $customCategory)
                        .textFieldStyle(.plain)
                        .font(.subheadline)
                        .foregroundStyle(palette.text)
                        .editorInput(palette)
                        .onSubmit { addCustomCategory() }
                    Button("添加") { addCustomCategory() }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette))
                        .disabled(customCategory.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                WishFlowLayout(spacing: 6) {
                    ForEach(filteredCategories, id: \.self) { value in
                        let active = selectedCats.contains(value)
                        Button {
                            if active {
                                selectedCats.removeAll { $0 == value }
                            } else {
                                selectedCats.append(value)
                            }
                            customCategory = ""
                        } label: {
                            Text(value)
                                .font(.footnote)
                                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(active ? palette.brand.opacity(0.12) : palette.line, in: RoundedRectangle(cornerRadius: 8))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8)
                                        .strokeBorder(active ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1)
                                )
                                .frame(minWidth: 44, minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(active ? .isSelected : [])
                    }
                }
            }
        }
    }

    private var filteredCategories: [String] {
        let query = customCategory.trimmingCharacters(in: .whitespacesAndNewlines)
        return query.isEmpty ? categories : categories.filter { $0.localizedCaseInsensitiveContains(query) }
    }

    private func visibilityHint(_ value: String) -> String {
        switch value {
        case "PUBLIC": return "所有访问者都能看到"
        case "CIRCLE": return "可进一步勾选分享给哪些亲友圈家庭"
        case "PRIVATE": return "只有自己能看到"
        default: return "只有本家庭成员能看到"
        }
    }

    private func audienceSection(palette: ThemePalette) -> some View {
        WishAudiencePickerView(store: audience)
            .padding(12)
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }

    private func populate() {
        guard !populated else { return }
        populated = true
        guard let existing else {
            if initialShopping { selectedCats = ["购物清单"] }
            return
        }
        title = existing.title
        reason = existing.reason ?? ""
        selectedCats = wishCategories(existing.category ?? "")
        visibility = existing.visibility ?? "FAMILY"
    }

    private func addCustomCategory() {
        let value = customCategory.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        selectedCats = wishCategories(selectedCats.joined(separator: ","), pending: value)
        customCategory = ""
    }

    private func save() async {
        guard !saving, visibility != "CIRCLE" || audience.loaded else { return }
        let generation = env.session.sessionGeneration
        addCustomCategory()
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else {
            errorText = "请填写愿望内容"
            env.showMobileToast("请填写愿望内容", style: .warning)
            return
        }
        if trimmedTitle.utf16.count > 100 || reason.utf16.count > 500 || selectedCats.joined(separator: ",").utf16.count > 50 {
            errorText = "愿望限 100 字、理由限 500 字、分类合计限 50 字"
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        let request = WishRequest(
            title: trimmedTitle,
            reason: reason.trimmingCharacters(in: .whitespacesAndNewlines),
            category: selectedCats.joined(separator: ","),
            status: nil,
            sourceType: nil,
            sourceId: nil,
            sourceTitle: nil,
            visibility: visibility
        )
        let picked = audience.loaded && audience.canShare
            ? (visibility == "CIRCLE" ? Array(audience.selected).sorted() : [Int64]())
            : nil
        do {
            var wishId = existing?.id
            if let id = existing?.id {
                try await env.api.putVoid("/wish/\(id)", body: request)
            } else {
                let created: WishCreatedResponse = try await env.api.post("/wish", body: request)
                wishId = created.id
            }
            // 亲友圈：保存勾选的家庭；其余档位清空受众（取消分享）。
            guard generation == env.session.sessionGeneration else { return }
            if let wishId, let picked {
                do {
                    let response: WishAudienceSaveResponse = try await env.api.put(
                        "/wish/\(wishId)/audience",
                        body: WishAudienceSaveRequest(targetFamilyIds: picked)
                    )
                    guard generation == env.session.sessionGeneration else { return }
                    if !picked.isEmpty, response.targetCount == 0 {
                        env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .warning)
                    } else {
                        env.showMobileToast("保存成功", style: .success)
                    }
                } catch {
                    guard generation == env.session.sessionGeneration else { return }
                    env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
                }
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            onSaved()
            dismiss()
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

/// 分享范围弹窗（CIRCLE 愿望卡片上的分享按钮）。
private struct WishShareSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: WishItem
    let onSaved: () async -> Void

    @State private var store = WishAudienceStore()
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if store.loading {
                        LoadingBlock()
                    } else {
                        WishAudiencePickerView(store: store)
                        if let errorText {
                            Text(errorText)
                                .font(.footnote)
                                .foregroundStyle(palette.danger)
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("分享给哪些家庭")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .foregroundStyle(palette.textSecondary)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .fontWeight(.semibold)
                        .disabled(saving || store.loading || !store.canShare)
                }
            }
            .tint(palette.brand)
            .task {
                await store.load(env: env, contentId: item.id, applyDefaults: false)
            }
        }
    }

    private func save() async {
        guard store.canShare, !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let picked = Array(store.selected).sorted()
        do {
            let response: WishAudienceSaveResponse = try await env.api.put(
                "/wish/\(item.id)/audience",
                body: WishAudienceSaveRequest(targetFamilyIds: picked)
            )
            if !picked.isEmpty, response.targetCount == 0 {
                env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .warning)
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            await onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
            env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
        }
    }
}

/// 分享家庭选择器：不勾任何家庭 = 只给自家人；可选家庭来自家庭设置里的亲友圈。
private struct WishAudiencePickerView: View {
    @Environment(AppEnvironment.self) private var env
    let store: WishAudienceStore

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            if store.loading {
                LoadingBlock()
            } else if !store.canShare {
                Text("暂不可分享至圈外")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            } else {
                Text("分享给哪些家庭")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                HStack(spacing: 6) {
                    Image(systemName: "lock")
                        .font(.system(size: 11))
                    Text("只给自家人")
                        .font(.system(size: 13))
                        .foregroundStyle(store.selected.isEmpty ? palette.text : palette.textSecondary)
                    Text("默认仅本家庭可见")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(store.selected.isEmpty ? palette.brand.opacity(0.35) : palette.border, lineWidth: 1)
                )
                if !store.families.isEmpty {
                    WishFlowLayout(spacing: 8) {
                        ForEach(store.families) { family in
                            if family.id != 0 {
                                let active = store.selected.contains(family.id)
                                Button {
                                    store.toggle(family.id)
                                } label: {
                                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                                        Image(systemName: active ? "checkmark.square.fill" : "square")
                                            .font(.system(size: 12))
                                            .foregroundStyle(active ? palette.brand : palette.textTertiary)
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(family.displayName)
                                                .font(.system(size: 13))
                                                .foregroundStyle(palette.text)
                                            if !family.circleLabel.isEmpty {
                                                Text(family.circleLabel)
                                                    .font(.system(size: 11))
                                                    .foregroundStyle(palette.textSecondary)
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 11)
                                    .padding(.vertical, 7)
                                    .background(active ? palette.brand.opacity(0.10) : palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                                            .strokeBorder(active ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                Text(store.families.isEmpty
                     ? "请先加入亲友圈"
                     : "选中的家庭也可见")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}
