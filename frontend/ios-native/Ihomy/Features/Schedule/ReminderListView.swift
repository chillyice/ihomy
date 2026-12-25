import SwiftUI

struct ReminderListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [ReminderItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var editing: ReminderItem?
    @State private var showCreate = false
    @State private var pendingDelete: ReminderItem?
    @State private var busyIds: Set<Int64> = []

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty && errorText == nil {
                    EmptyStateView(icon: "bell", title: "暂无提醒", message: "点右上角「+」新建一次性或循环提醒。")
                } else {
                    ForEach(items) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("提醒")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建提醒")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            ReminderEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            ReminderEditorView(existing: item) { Task { await load() } }
        }
        .confirmationDialog("确认删除这条提醒？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { item in
            Button("删除", role: .destructive) { Task { await delete(item) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func card(_ item: ReminderItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            HStack(alignment: .top, spacing: 12) {
                Button {
                    if item.readOnly != true { editing = item }
                } label: {
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 6) {
                            Text(item.title)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.text)
                                .strikethrough(item.isDone, color: palette.textTertiary)
                            if item.isDone {
                                TagChip(text: "已完成", tint: palette.green)
                            }
                            if item.planId != nil {
                                TagChip(text: "计划提醒")
                            }
                            if item.readOnly == true {
                                TagChip(text: "只读")
                            }
                        }
                        if let content = item.content, !content.isEmpty {
                            Text(content)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(2)
                        }
                        HStack(spacing: 6) {
                            Text("\(IhomyFormat.dayTitle(item.remindDate, relative: false)) \(IhomyFormat.clock(item.remindTime))")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                            if (item.repeatType ?? "ONCE") != "ONCE" {
                                TagChip(text: item.repeatLabel)
                            }
                            if item.calendar == "lunar" {
                                TagChip(text: "农历")
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                if item.readOnly != true, item.planId == nil {
                    Button {
                        Task { await toggle(item) }
                    } label: {
                        if busyIds.contains(item.id) {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: item.isDone ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(item.isDone ? palette.green : palette.textTertiary)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(item.isDone ? "标记未完成" : "标记完成")
                }
            }
        }
        .contextMenu {
            if item.readOnly != true {
                Button {
                    editing = item
                } label: {
                    Label("编辑", systemImage: "pencil")
                }
                if item.planId == nil {
                    Button(role: .destructive) {
                        pendingDelete = item
                    } label: {
                        Label("删除", systemImage: "trash")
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
            items = try await env.api.get("/reminder/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func toggle(_ item: ReminderItem) async {
        busyIds.insert(item.id)
        defer { busyIds.remove(item.id) }
        do {
            let query = [URLQueryItem(name: "date", value: IhomyFormat.todayISO())]
            try await env.api.postVoid("/reminder/\(item.id)/toggle-done", query: query, body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ item: ReminderItem) async {
        do {
            try await env.api.deleteVoid("/reminder/\(item.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
