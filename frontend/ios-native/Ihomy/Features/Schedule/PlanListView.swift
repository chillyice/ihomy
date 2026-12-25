import SwiftUI

struct PlanListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [PlanItem] = []
    @State private var filter = "ALL"
    @State private var loading = false
    @State private var errorText: String?
    @State private var editing: PlanItem?
    @State private var showCreate = false
    @State private var pendingDelete: PlanItem?
    @State private var taskPlan: PlanItem?
    @State private var newTaskTitle = ""
    @State private var busyTaskIds: Set<Int64> = []
    @State private var highlightDate: String?

    private let filters = ["ALL", "ACTIVE", "DONE", "CANCELLED"]

    private var visibleItems: [PlanItem] {
        var list = filter == "ALL" ? items : items.filter { $0.status == filter }
        if let highlightDate {
            list.sort { ($0.targetDate == highlightDate ? 0 : 1) < ($1.targetDate == highlightDate ? 0 : 1) }
        }
        return list
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                filterChips(palette: palette)
                if let highlightDate {
                    HStack(spacing: 8) {
                        Image(systemName: "calendar.badge.clock")
                            .font(.caption)
                            .foregroundStyle(palette.brand)
                        Text("优先显示目标日期为 \(highlightDate) 的计划")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 4)
                        Button("清除") { self.highlightDate = nil }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if visibleItems.isEmpty && errorText == nil {
                    EmptyStateView(icon: "target", title: "暂无计划", message: "点右上角「+」新建一个计划,再拆成子任务。")
                } else {
                    ForEach(visibleItems) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("计划")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建计划")
            }
        }
        .task {
            await load()
            if let date = env.router.pendingScheduleDate {
                highlightDate = date
                filter = "ALL"
                env.router.pendingScheduleDate = nil
            }
        }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            PlanEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            PlanEditorView(existing: item) { Task { await load() } }
        }
        .alert("添加子任务", isPresented: Binding(get: { taskPlan != nil }, set: { if !$0 { taskPlan = nil } }), presenting: taskPlan) { plan in
            TextField("子任务标题", text: $newTaskTitle)
            Button("添加") { Task { await addTask(to: plan) } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确认删除这个计划？子任务与关联提醒会一并删除。", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { plan in
            Button("删除", role: .destructive) { Task { await delete(plan) } }
            Button("取消", role: .cancel) {}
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
                        Text(filterLabel(value))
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

    private func filterLabel(_ value: String) -> String {
        switch value {
        case "ACTIVE": return "进行中"
        case "DONE": return "已完成"
        case "CANCELLED": return "已取消"
        default: return "全部"
        }
    }

    private func card(_ item: PlanItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 8) {
                    Button {
                        editing = item
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(item.title)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.text)
                            if let description = item.description, !description.isEmpty {
                                Text(description)
                                    .font(.footnote)
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(2)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    TagChip(
                        text: item.statusLabel,
                        tint: item.status == "DONE" ? palette.green : (item.status == "CANCELLED" ? palette.textTertiary : palette.brand)
                    )
                }

                HStack(spacing: 8) {
                    if let targetDate = item.targetDate, !targetDate.isEmpty {
                        Label(IhomyFormat.dayTitle(targetDate), systemImage: "calendar")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    if let remind = item.remindTime, !remind.isEmpty {
                        Label(IhomyFormat.clock(remind), systemImage: "bell")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    if let assignee = item.assigneeName, !assignee.isEmpty {
                        Label(assignee, systemImage: "person")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                }

                let total = item.totalCount ?? item.tasks?.count ?? 0
                if total > 0 {
                    VStack(alignment: .leading, spacing: 4) {
                        ProgressView(value: item.progress)
                            .tint(palette.green)
                        Text("\(item.doneCount ?? 0)/\(total) 子任务完成")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }

                if let tasks = item.tasks, !tasks.isEmpty {
                    Divider().overlay(palette.border)
                    VStack(spacing: 6) {
                        ForEach(tasks) { task in
                            HStack(spacing: 8) {
                                Button {
                                    Task { await toggleTask(task) }
                                } label: {
                                    if busyTaskIds.contains(task.id) {
                                        ProgressView().controlSize(.small)
                                    } else {
                                        Image(systemName: task.isDone ? "checkmark.circle.fill" : "circle")
                                            .foregroundStyle(task.isDone ? palette.green : palette.textTertiary)
                                    }
                                }
                                .buttonStyle(.plain)
                                Text(task.title)
                                    .font(.footnote)
                                    .foregroundStyle(task.isDone ? palette.textTertiary : palette.text)
                                    .strikethrough(task.isDone, color: palette.textTertiary)
                                Spacer(minLength: 4)
                                if let due = task.dueDate, !due.isEmpty {
                                    Text(IhomyFormat.dayTitle(due, relative: false))
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            .contextMenu {
                                Button(role: .destructive) {
                                    Task { await deleteTask(task) }
                                } label: {
                                    Label("删除子任务", systemImage: "trash")
                                }
                            }
                        }
                    }
                }

                if item.status != "CANCELLED" {
                    HStack(spacing: 8) {
                        Button {
                            newTaskTitle = ""
                            taskPlan = item
                        } label: {
                            Label("添加子任务", systemImage: "plus.circle")
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(palette.brand)
                        }
                        .buttonStyle(.plain)
                        Spacer()
                        if item.status == "ACTIVE" {
                            Button("标记完成") {
                                Task { await updateStatus(item, "DONE") }
                            }
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(palette.green)
                            .buttonStyle(.plain)
                            Button("取消计划") {
                                Task { await updateStatus(item, "CANCELLED") }
                            }
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(palette.textTertiary)
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
        .contextMenu {
            Button {
                editing = item
            } label: {
                Label("编辑", systemImage: "pencil")
            }
            Button(role: .destructive) {
                pendingDelete = item
            } label: {
                Label("删除", systemImage: "trash")
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/plan/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func addTask(to plan: PlanItem) async {
        let title = newTaskTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        let request = PlanTaskRequest(title: title, assigneeId: nil, dueDate: nil, done: 0)
        do {
            let _: EmptyData = try await env.api.post("/plan/\(plan.id)/task", body: request)
            newTaskTitle = ""
            taskPlan = nil
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func toggleTask(_ task: PlanTaskItem) async {
        busyTaskIds.insert(task.id)
        defer { busyTaskIds.remove(task.id) }
        do {
            let request = PlanTaskRequest(title: nil, assigneeId: nil, dueDate: nil, done: task.isDone ? 0 : 1)
            try await env.api.putVoid("/plan/task/\(task.id)", body: request)
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteTask(_ task: PlanTaskItem) async {
        do {
            try await env.api.deleteVoid("/plan/task/\(task.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func updateStatus(_ plan: PlanItem, _ status: String) async {
        let request = PlanRequest(title: nil, description: nil, targetDate: nil, calendar: nil, status: status, remindTime: nil)
        do {
            try await env.api.putVoid("/plan/\(plan.id)", body: request)
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ plan: PlanItem) async {
        do {
            try await env.api.deleteVoid("/plan/\(plan.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
