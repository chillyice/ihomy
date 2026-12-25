import SwiftUI

struct TaskListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [TaskItem] = []
    @State private var filter = "ALL"
    @State private var loading = false
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var busyIds: Set<Int64> = []
    @State private var pendingCancel: TaskItem?

    private let filters = ["ALL", "OPEN", "IN_PROGRESS", "REVIEW", "DONE", "CANCELLED"]

    private var visibleItems: [TaskItem] {
        guard filter != "ALL" else { return items }
        return items.filter { $0.status == filter }
    }

    private var currentUserId: Int64? { env.session.user?.id }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                filterChips(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if visibleItems.isEmpty && errorText == nil {
                    EmptyStateView(icon: "checklist", title: "暂无家庭任务", message: "点右上角「+」发布任务,完成后可获得积分或物品奖励。")
                } else {
                    ForEach(visibleItems) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("家庭任务")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建任务")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            TaskEditorView { Task { await load() } }
        }
        .confirmationDialog("确认取消这个任务？", isPresented: Binding(get: { pendingCancel != nil }, set: { if !$0 { pendingCancel = nil } }), titleVisibility: .visible, presenting: pendingCancel) { item in
            Button("取消任务", role: .destructive) { Task { await action(item, "cancel") } }
            Button("再想想", role: .cancel) {}
        }
    }

    private func filterChips(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters, id: \.self) { value in
                    let active = value == filter
                    Button {
                        filter = value
                    } label: {
                        Text(statusLabel(value))
                            .font(.footnote.weight(active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 8)
                            .background(active ? palette.brand : palette.card, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.vertical, 2)
        }
    }

    private func statusLabel(_ value: String) -> String {
        switch value {
        case "ALL": return "全部"
        case "OPEN": return "待领取"
        case "IN_PROGRESS": return "进行中"
        case "REVIEW": return "待确认"
        case "DONE": return "已完成"
        case "CANCELLED": return "已取消"
        default: return value
        }
    }

    private func card(_ item: TaskItem, palette: ThemePalette) -> some View {
        let me = currentUserId
        let isCreator = me != nil && me == item.createdBy
        let isAssignee = me != nil && me == item.assigneeId
        return CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        if let description = item.description, !description.isEmpty {
                            Text(description)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(3)
                        }
                    }
                    Spacer(minLength: 4)
                    TagChip(
                        text: item.statusLabel,
                        tint: item.status == "DONE" ? palette.green : (item.status == "CANCELLED" ? palette.textTertiary : palette.brand)
                    )
                }

                HStack(spacing: 8) {
                    if let creator = item.creatorName, !creator.isEmpty {
                        Text("发布:\(creator)")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if let assignee = item.assigneeName, !assignee.isEmpty {
                        Text("领取:\(assignee)")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if let reward = item.rewardText {
                        TagChip(text: "奖励 \(reward)", tint: palette.warning)
                    }
                }

                actionRow(item, isCreator: isCreator, isAssignee: isAssignee, palette: palette)
            }
        }
    }

    @ViewBuilder
    private func actionRow(_ item: TaskItem, isCreator: Bool, isAssignee: Bool, palette: ThemePalette) -> some View {
        if busyIds.contains(item.id) {
            ProgressView().controlSize(.small)
        } else {
            HStack(spacing: 14) {
                switch item.status {
                case "OPEN":
                    if !isCreator {
                        actionButton("领取任务", tint: palette.brand) { Task { await action(item, "claim") } }
                    }
                    if isCreator {
                        actionButton("取消任务", tint: palette.danger) { pendingCancel = item }
                    }
                case "IN_PROGRESS":
                    if isAssignee {
                        actionButton("完成并提交", tint: palette.brand) { Task { await action(item, "finish") } }
                        actionButton("放弃", tint: palette.textSecondary) { Task { await action(item, "abandon") } }
                    }
                    if isCreator {
                        actionButton("取消任务", tint: palette.danger) { pendingCancel = item }
                    }
                case "REVIEW":
                    if isCreator {
                        actionButton("确认完成", tint: palette.green) { Task { await action(item, "confirm") } }
                        actionButton("取消任务", tint: palette.danger) { pendingCancel = item }
                    } else {
                        Text("等待发布人确认")
                            .font(.footnote)
                            .foregroundStyle(palette.textTertiary)
                    }
                default:
                    EmptyView()
                }
            }
            .padding(.top, 2)
        }
    }

    private func actionButton(_ title: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(tint)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(tint.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/task/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func action(_ item: TaskItem, _ verb: String) async {
        busyIds.insert(item.id)
        defer { busyIds.remove(item.id) }
        do {
            try await env.api.postVoid("/task/\(item.id)/\(verb)", body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
