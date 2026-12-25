import SwiftUI

struct WishItem: Decodable, Identifiable {
    let id: Int64
    let title: String
    let reason: String?
    let category: String?
    let sourceType: String?
    let sourceId: Int64?
    let sourceTitle: String?
    let status: String?
    let requesterName: String?
    let achievedAt: String?
    let createdAt: String?
    let visibility: String?
    let readOnly: Bool?
    let sharedFrom: SharedFromInfo?

    var statusLabel: String {
        switch status {
        case "ACHIEVED": return "已实现"
        case "ABANDONED": return "已放弃"
        default: return "心愿中"
        }
    }

    var visibilityLabel: String {
        switch visibility {
        case "PRIVATE": return "仅自己"
        case "CIRCLE": return "圈子"
        case "PUBLIC": return "公开"
        default: return "家庭"
        }
    }
}

struct WishRequest: Encodable {
    var title: String?
    var reason: String?
    var category: String?
    var status: String?
    var visibility: String?
}

struct WishListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [WishItem] = []
    @State private var filter = "ALL"
    @State private var loading = false
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var editing: WishItem?
    @State private var pendingDelete: WishItem?

    private let filters = ["ALL", "PENDING", "ACHIEVED", "ABANDONED"]

    private var visibleItems: [WishItem] {
        guard filter != "ALL" else { return items }
        return items.filter { ($0.status ?? "PENDING") == filter }
    }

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
                    EmptyStateView(icon: "star.circle", title: "还没有愿望", message: "点右上角「+」记下一个心愿吧。")
                } else {
                    ForEach(visibleItems) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("愿望")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新增愿望")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            WishEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            WishEditorView(existing: item) { Task { await load() } }
        }
        .confirmationDialog("确认删除这个愿望？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { wish in
            Button("删除", role: .destructive) { Task { await delete(wish) } }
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
        case "PENDING": return "心愿中"
        case "ACHIEVED": return "已实现"
        case "ABANDONED": return "已放弃"
        default: return "全部"
        }
    }

    private func card(_ item: WishItem, palette: ThemePalette) -> some View {
        let readOnly = item.readOnly == true
        let tint: Color = {
            switch item.status {
            case "ACHIEVED": return palette.green
            case "ABANDONED": return palette.textSecondary
            default: return palette.warning
            }
        }()
        return CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    Text(item.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.text)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    TagChip(text: item.statusLabel, tint: tint)
                }
                if let reason = item.reason, !reason.isEmpty {
                    Text(reason)
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 8) {
                    if let category = item.category, !category.isEmpty {
                        TagChip(text: category, tint: palette.brand)
                    }
                    if let sourceTitle = item.sourceTitle, !sourceTitle.isEmpty {
                        TagChip(text: "来自:\(sourceTitle)", tint: palette.leaf)
                    }
                    TagChip(text: item.visibilityLabel, tint: palette.textSecondary)
                    Spacer(minLength: 0)
                }
                HStack(spacing: 8) {
                    if let requester = item.requesterName, !requester.isEmpty {
                        Text("许愿人:\(requester)")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if let achievedAt = item.achievedAt, !achievedAt.isEmpty {
                        Text("实现于 \(IhomyFormat.dateTime(achievedAt))")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 0)
                }
                if readOnly {
                    if let shared = item.sharedFrom, let name = shared.name, !name.isEmpty {
                        Text("来自家庭「\(name)」· 只读")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                } else {
                    HStack(spacing: 14) {
                        if item.status != "ACHIEVED" {
                            Button("实现它") { Task { await updateStatus(item, status: "ACHIEVED") } }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.green)
                        }
                        if item.status != "PENDING" {
                            Button("恢复心愿中") { Task { await updateStatus(item, status: "PENDING") } }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                        if item.status == "PENDING" {
                            Button("放弃") { Task { await updateStatus(item, status: "ABANDONED") } }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer(minLength: 0)
                        Button {
                            editing = item
                        } label: {
                            Image(systemName: "square.and.pencil")
                                .foregroundStyle(palette.brand)
                        }
                        .accessibilityLabel("编辑愿望")
                        Button {
                            pendingDelete = item
                        } label: {
                            Image(systemName: "trash")
                                .foregroundStyle(palette.danger)
                        }
                        .accessibilityLabel("删除愿望")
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
            items = try await env.api.get("/wish/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func updateStatus(_ item: WishItem, status: String) async {
        do {
            try await env.api.putVoid("/wish/\(item.id)", body: WishRequest(status: status))
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ item: WishItem) async {
        do {
            try await env.api.deleteVoid("/wish/\(item.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct WishEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var existing: WishItem?
    var onSaved: () -> Void

    @State private var title = ""
    @State private var reason = ""
    @State private var category = ""
    @State private var visibility = "FAMILY"
    @State private var status = "PENDING"
    @State private var saving = false
    @State private var errorText: String?

    private let visibilityOptions = ["FAMILY", "PRIVATE", "CIRCLE", "PUBLIC"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("愿望") {
                    TextField("标题", text: $title)
                    TextField("原因 / 描述", text: $reason, axis: .vertical)
                        .lineLimit(2...5)
                    TextField("分类(如 旅行、数码)", text: $category)
                }
                .listRowBackground(palette.card)

                Section("可见性与状态") {
                    Picker("可见性", selection: $visibility) {
                        ForEach(visibilityOptions, id: \.self) { value in
                            Text(visibilityLabel(value)).tag(value)
                        }
                    }
                    if existing != nil {
                        Picker("状态", selection: $status) {
                            Text("心愿中").tag("PENDING")
                            Text("已实现").tag("ACHIEVED")
                            Text("已放弃").tag("ABANDONED")
                        }
                    }
                }
                .listRowBackground(palette.card)

                if let errorText {
                    Section {
                        Text(errorText)
                            .font(.footnote)
                            .foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新增愿望" : "编辑愿望")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                if let existing {
                    title = existing.title
                    reason = existing.reason ?? ""
                    category = existing.category ?? ""
                    visibility = existing.visibility ?? "FAMILY"
                    status = existing.status ?? "PENDING"
                }
            }
        }
    }

    private func visibilityLabel(_ value: String) -> String {
        switch value {
        case "PRIVATE": return "仅自己"
        case "CIRCLE": return "圈子"
        case "PUBLIC": return "公开"
        default: return "家庭"
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = WishRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            reason: reason.trimmingCharacters(in: .whitespacesAndNewlines),
            category: category.trimmingCharacters(in: .whitespacesAndNewlines),
            status: status,
            visibility: visibility
        )
        do {
            if let existing {
                try await env.api.putVoid("/wish/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/wish", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
