import SwiftUI

struct AnnouncementItem: Decodable, Identifiable {
    let id: Int64
    let title: String?
    let imageUrl: String?
    let linkUrl: String?
    let sortOrder: Int?
    let enabled: Int?
    let startDate: String?
    let endDate: String?
    let createdAt: String?
}

struct AnnouncementRequest: Encodable {
    let title: String
    let imageUrl: String?
    let linkUrl: String?
    let sortOrder: Int?
    let enabled: Int?
    let startDate: String?
    let endDate: String?
}

/// 公告列表:家庭成员只读展示;家长(OWNER)可新增、编辑、启停与删除。
struct AnnouncementListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [AnnouncementItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var showEditor = false
    @State private var editingItem: AnnouncementItem?
    @State private var confirmDeleteId: Int64?

    private var isOwner: Bool { env.session.isOwner }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if isOwner {
                    HStack {
                        Spacer()
                        Button {
                            editingItem = nil
                            showEditor = true
                        } label: {
                            Label("发布公告", systemImage: "plus")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.brandText)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(palette.brand, in: Capsule())
                        }
                    }
                }
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty {
                    EmptyStateView(icon: "megaphone", title: "暂无公告", message: isOwner ? "点右上角发布第一条家庭公告。" : "家庭公告会出现在这里。")
                } else {
                    ForEach(items) { item in
                        announcementCard(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("公告")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showEditor) {
            AnnouncementEditorView(existing: editingItem) {
                Task { await load() }
            }
        }
        .confirmationDialog("删除这条公告?", isPresented: Binding(get: { confirmDeleteId != nil }, set: { if !$0 { confirmDeleteId = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let id = confirmDeleteId { Task { await deleteItem(id) } }
                confirmDeleteId = nil
            }
            Button("取消", role: .cancel) { confirmDeleteId = nil }
        }
    }

    private func announcementCard(_ item: AnnouncementItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(item.title ?? "公告")
                                .font(.headline)
                                .foregroundStyle(palette.text)
                            if item.enabled == 0 {
                                TagChip(text: "已停用", tint: palette.textSecondary)
                            }
                        }
                        if let start = item.startDate, let end = item.endDate {
                            Text("\(start) 至 \(end)")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        } else if let start = item.startDate {
                            Text("\(start) 起")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        } else if let end = item.endDate {
                            Text("至 \(end)")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                    Spacer(minLength: 0)
                    if let imageUrl = item.imageUrl, !imageUrl.isEmpty {
                        RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: true)
                            .frame(width: 72, height: 72)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                }
                if let link = item.linkUrl, !link.isEmpty {
                    Text(link)
                        .font(.caption2)
                        .foregroundStyle(palette.brand)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
                if isOwner {
                    HStack(spacing: 14) {
                        Button("编辑") {
                            editingItem = item
                            showEditor = true
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        Button(item.enabled == 0 ? "启用" : "停用") {
                            Task { await toggle(item) }
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        Spacer()
                        Button("删除") { confirmDeleteId = item.id }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.danger)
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
            items = try await env.api.get("/announcement/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func toggle(_ item: AnnouncementItem) async {
        let request = AnnouncementRequest(
            title: item.title ?? "",
            imageUrl: item.imageUrl,
            linkUrl: item.linkUrl,
            sortOrder: item.sortOrder,
            enabled: item.enabled == 0 ? 1 : 0,
            startDate: item.startDate,
            endDate: item.endDate
        )
        do {
            let _: AnnouncementItem = try await env.api.put("/announcement/\(item.id)", body: request)
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteItem(_ id: Int64) async {
        do {
            try await env.api.deleteVoid("/announcement/\(id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 发布/编辑公告(仅 OWNER 可见入口,接口仍按 OWNER 校验)。
struct AnnouncementEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: AnnouncementItem?
    var onSaved: () -> Void

    @State private var title = ""
    @State private var imageUrl = ""
    @State private var linkUrl = ""
    @State private var sortOrder = 0
    @State private var enabled = true
    @State private var startDate = ""
    @State private var endDate = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("公告内容") {
                    TextField("标题", text: $title)
                    TextField("图片地址(可选)", text: $imageUrl)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    TextField("跳转链接(可选)", text: $linkUrl)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                .listRowBackground(palette.card)
                Section("展示设置") {
                    Toggle("启用", isOn: $enabled)
                    Stepper("排序权重:\(sortOrder)", value: $sortOrder, in: -99...99)
                    TextField("开始日期(yyyy-MM-dd,可选)", text: $startDate)
                        .keyboardType(.numbersAndPunctuation)
                    TextField("结束日期(yyyy-MM-dd,可选)", text: $endDate)
                        .keyboardType(.numbersAndPunctuation)
                }
                .listRowBackground(palette.card)
                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "发布公告" : "编辑公告")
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
                guard !loaded else { return }
                loaded = true
                if let existing {
                    title = existing.title ?? ""
                    imageUrl = existing.imageUrl ?? ""
                    linkUrl = existing.linkUrl ?? ""
                    sortOrder = existing.sortOrder ?? 0
                    enabled = existing.enabled != 0
                    startDate = existing.startDate ?? ""
                    endDate = existing.endDate ?? ""
                }
            }
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        func optional(_ value: String) -> String? {
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            return trimmed.isEmpty ? nil : trimmed
        }
        let request = AnnouncementRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            imageUrl: optional(imageUrl),
            linkUrl: optional(linkUrl),
            sortOrder: sortOrder,
            enabled: enabled ? 1 : 0,
            startDate: optional(startDate),
            endDate: optional(endDate)
        )
        do {
            if let existing {
                let _: AnnouncementItem = try await env.api.put("/announcement/\(existing.id)", body: request)
            } else {
                let _: AnnouncementItem = try await env.api.post("/announcement", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
