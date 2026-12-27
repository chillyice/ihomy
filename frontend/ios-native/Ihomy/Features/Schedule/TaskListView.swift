import SwiftUI

/// 家庭任务悬赏页,对应 Web `views/task/Task.vue`。
/// 三个页签:全部 / 我发布的 / 我领取的;卡片含标题、状态、描述、发布者、领取人、奖励、发布时间;
/// 按身份与状态显示 领取 / 完成任务 / 放弃 / 确认完成并结算 / 取消任务;发布弹窗复用 TaskEditorView。
struct TaskListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [TaskItem] = []
    @State private var filter = "all"
    @State private var loading = false
    @State private var loadRequest = UUID()
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var busyIds: Set<Int64> = []
    @State private var pendingAction: TaskPendingAction?
    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .success
    @State private var toastTask: Task<Void, Never>?

    private let filters: [(key: String, label: String)] = [
        ("all", "全部"),
        ("mine", "我发布的"),
        ("claim", "我领取的")
    ]

    private var currentUserId: Int64? { env.session.user?.id }

    private var filtered: [TaskItem] {
        let uid = currentUserId
        switch filter {
        case "mine":
            return items.filter { item in uid != nil && item.createdBy == uid }
        case "claim":
            return items.filter { item in uid != nil && item.assigneeId == uid }
        default:
            return items
        }
    }

    private var actionDialogBinding: Binding<Bool> {
        Binding(get: { pendingAction != nil }, set: { if !$0 { pendingAction = nil } })
    }

    var body: some View {
        let palette = env.theme.palette
        let mobile = env.layout.isMobileLayout
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if env.session.isLoggedIn {
                    topBar(palette: palette).warmPageToolbar(palette)
                }
                tabBar(palette: palette)
                if let errorText, !errorText.isEmpty {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if filtered.isEmpty && errorText == nil {
                    EmptyStateView(
                        icon: "checklist",
                        title: env.session.isLoggedIn ? "还没有任务，发布第一个悬赏吧" : "登录后即可发布与领取家庭任务"
                    )
                } else {
                    if loading {
                        HStack(spacing: 6) {
                            Spacer()
                            ProgressView().controlSize(.small)
                            Text("加载中…")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                    VStack(alignment: .leading, spacing: 14) {
                        ForEach(filtered) { item in
                            card(item, palette: palette, mobile: mobile)
                        }
                    }
                }
            }
            .padding(.horizontal, mobile ? 12 : 16)
            .padding(.top, 10)
            .padding(.bottom, 28)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("任务悬赏")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load() }
        .task { await load() }
        .onChange(of: env.session.isLoggedIn) { _, _ in
            Task { await load() }
        }
        .modifier(ScheduleToastOverlay(text: toastText, style: toastStyle))
        .sheet(isPresented: $showCreate) {
            TaskEditorView {
                Task {
                    await load()
                    showToast("任务已发布", style: .success)
                }
            }
            .environment(env)
        }
        .confirmationDialog(
            "提示",
            isPresented: actionDialogBinding,
            titleVisibility: .visible,
            presenting: pendingAction
        ) { action in
            Button(action.confirmLabel, role: action.isDestructive ? .destructive : nil) {
                Task { await run(action.verb, on: action.task) }
            }
            Button("取消", role: .cancel) {}
        } message: { action in
            Text(action.message)
        }
        .onDisappear {
            toastTask?.cancel()
        }
    }

    // MARK: - 顶栏 / 页签

    private func topBar(palette: ThemePalette) -> some View {
        HStack {
            Spacer(minLength: 0)
            if env.session.isLoggedIn {
                Button {
                    showCreate = true
                } label: {
                    Label("发布任务", systemImage: "plus")
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func tabBar(palette: ThemePalette) -> some View {
        HStack(spacing: 18) {
            ForEach(filters, id: \.key) { item in
                let active = filter == item.key
                Button {
                    filter = item.key
                } label: {
                    VStack(spacing: 6) {
                        Text(item.label)
                            .font(.system(size: 14, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brand : palette.textSecondary)
                        Rectangle()
                            .fill(active ? palette.brand : Color.clear)
                            .frame(height: 2)
                    }
                    .padding(.top, 4)
                    .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
            Spacer(minLength: 0)
        }
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    // MARK: - 任务卡片

    private func card(_ item: TaskItem, palette: ThemePalette, mobile: Bool) -> some View {
        let me = currentUserId
        let isCreator = me != nil && me == item.createdBy
        let isAssignee = me != nil && me == item.assigneeId
        return CardBox(padding: mobile ? 14 : 18) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .center, spacing: 12) {
                    Text(item.title)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    TagChip(text: statusText(item.status), tint: statusTint(item.status, palette: palette))
                }
                if let description = item.description, !description.isEmpty {
                    Text(description)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(2)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 8)
                }
                AlbumFlowLayout(spacing: 12) {
                    if let creator = item.creatorName, !creator.isEmpty {
                        Text("发布者 \(creator)")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    if let assignee = item.assigneeName, !assignee.isEmpty {
                        Text("领取人 \(assignee)")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    Text(rewardText(item))
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.warning)
                    if !formatTime(item.createdAt).isEmpty {
                        Text(formatTime(item.createdAt))
                            .font(.system(size: 12).monospacedDigit())
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                .padding(.top, 10)

                let actions = actionList(item, isCreator: isCreator, isAssignee: isAssignee)
                if !actions.isEmpty {
                    if mobile {
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], alignment: .leading, spacing: 8) {
                            ForEach(actions) { action in
                                actionButton(action, item, palette: palette, fillWidth: true)
                            }
                        }
                        .padding(.top, 12)
                    } else {
                        HStack(spacing: 8) {
                            ForEach(actions) { action in
                                actionButton(action, item, palette: palette, fillWidth: false)
                            }
                        }
                        .padding(.top, 12)
                    }
                }
            }
        }
    }

    private func actionList(_ item: TaskItem, isCreator: Bool, isAssignee: Bool) -> [TaskAction] {
        guard env.session.isLoggedIn, !busyIds.contains(item.id) else { return [] }
        var list: [TaskAction] = []
        if item.status == "OPEN" && !isCreator {
            list.append(TaskAction(key: "claim", label: "领取", tint: env.theme.palette.brand, confirm: nil, confirmLabel: "", isDestructive: false))
        }
        if item.status == "IN_PROGRESS" && isAssignee {
            list.append(TaskAction(key: "finish", label: "完成任务", tint: env.theme.palette.brand, confirm: "确认已完成该任务并提交给发布者验收吗？", confirmLabel: "确认提交", isDestructive: false))
            list.append(TaskAction(key: "abandon", label: "放弃", tint: env.theme.palette.textSecondary, confirm: nil, confirmLabel: "", isDestructive: false))
        }
        if item.status == "REVIEW" && isCreator {
            list.append(TaskAction(key: "confirm", label: "确认完成并结算", tint: env.theme.palette.green, confirm: "确认任务完成吗？积分奖励将发放给领取人。", confirmLabel: "确认完成", isDestructive: false))
        }
        if (item.status == "OPEN" || item.status == "IN_PROGRESS") && isCreator {
            list.append(TaskAction(key: "cancel", label: "取消任务", tint: env.theme.palette.danger, confirm: "确定取消该任务吗？", confirmLabel: "取消任务", isDestructive: true))
        }
        return list
    }

    private func actionButton(_ action: TaskAction, _ item: TaskItem, palette: ThemePalette, fillWidth: Bool) -> some View {
        Button {
            if let message = action.confirm {
                pendingAction = TaskPendingAction(
                    task: item,
                    verb: action.key,
                    message: message,
                    confirmLabel: action.confirmLabel,
                    isDestructive: action.isDestructive
                )
            } else {
                Task { await run(action.key, on: item) }
            }
        } label: {
            Text(action.label)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(action.tint)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .frame(maxWidth: fillWidth ? .infinity : nil)
                .background(action.tint.opacity(0.10), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(action.tint.opacity(0.35), lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(busyIds.contains(item.id))
    }

    // MARK: - 状态与格式化

    private func statusText(_ status: String) -> String {
        switch status {
        case "OPEN": return "待领取"
        case "IN_PROGRESS": return "进行中"
        case "REVIEW": return "待确认"
        case "DONE": return "已完成"
        case "CANCELLED": return "已取消"
        default: return status
        }
    }

    private func statusTint(_ status: String, palette: ThemePalette) -> Color {
        switch status {
        case "OPEN": return palette.danger
        case "IN_PROGRESS": return palette.warning
        case "REVIEW": return palette.textSecondary
        case "DONE": return palette.green
        case "CANCELLED": return palette.textTertiary
        default: return palette.textSecondary
        }
    }

    private func rewardText(_ item: TaskItem) -> String {
        if item.rewardType == "POINTS" {
            return "奖励 \(item.rewardPoints ?? 0) 积分"
        }
        if item.rewardType == "ITEM" {
            return "奖励 \(item.rewardItem ?? "")"
        }
        return "无奖励"
    }

    private func formatTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        return String(normalized.prefix(16))
    }

    // MARK: - 数据与动作

    private func load() async {
        let request = UUID()
        loadRequest = request
        guard env.session.isLoggedIn else {
            items = []
            errorText = nil
            loading = false
            return
        }
        loading = true
        errorText = nil
        defer { if loadRequest == request { loading = false } }
        do {
            let result: [TaskItem] = try await env.api.get("/task/list")
            guard !Task.isCancelled, loadRequest == request else { return }
            items = result
        } catch {
            guard !Task.isCancelled, loadRequest == request else { return }
            errorText = apiMessage(error)
        }
    }

    @MainActor
    private func run(_ verb: String, on item: TaskItem) async {
        guard let me = currentUserId, let current = items.first(where: { $0.id == item.id }),
              actionList(current, isCreator: current.createdBy == me, isAssignee: current.assigneeId == me)
                .contains(where: { $0.key == verb }) else { return }
        busyIds.insert(item.id)
        defer { busyIds.remove(item.id) }
        do {
            try await env.api.postVoid("/task/\(item.id)/\(verb)", body: EmptyBody())
            showToast("操作成功", style: .success)
            await load()
        } catch {
            showToast(apiMessage(error), style: .error)
            errorText = apiMessage(error)
        }
    }

    private func showToast(_ text: String, style: MobileToastStyle) {
        if env.layout.isMobileLayout {
            env.showMobileToast(text, style: style)
            return
        }
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            if toastText == text {
                withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
            }
        }
    }
}

// MARK: - 文件私有辅助

private struct TaskAction: Identifiable {
    let key: String
    let label: String
    let tint: Color
    let confirm: String?
    let confirmLabel: String
    let isDestructive: Bool
    var id: String { key }
}

private struct TaskPendingAction: Identifiable {
    let task: TaskItem
    let verb: String
    let message: String
    let confirmLabel: String
    let isDestructive: Bool
    var id: String { "\(task.id)-\(verb)" }
}
