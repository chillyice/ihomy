import SwiftUI

struct DiaryPage: Decodable {
    let records: [DiaryItem]?
    let total: Int?
    let current: Int?
    let pages: Int?
}

struct DiaryItem: Decodable, Identifiable {
    let id: Int64
    let content: String?
    let mood: String?
    let weather: String?
    let images: String?
    let doodle: String?
    let likeCount: Int?
    let authorName: String?
    let visibility: String?
    let createdAt: String?
    let readOnly: Bool?

    var imagePaths: [String] {
        guard let images, !images.isEmpty else { return [] }
        return images
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }
}

struct DiaryRequest: Encodable {
    let content: String
    let mood: String?
    let weather: String?
    let visibility: String?
    let images: String?
    let doodle: String?
    let date: String?
}

/// 生活日志(日记):按月/分页浏览,支持写日记与删除。
struct DiaryListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [DiaryItem] = []
    @State private var current = 1
    @State private var pages = 1
    @State private var loading = false
    @State private var errorText: String?
    @State private var showEditor = false
    @State private var editingItem: DiaryItem?
    @State private var confirmDeleteId: Int64?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await reload() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty {
                    EmptyStateView(icon: "book.closed", title: "还没有日记", message: "记下今天的心情与天气。")
                } else {
                    ForEach(items) { item in
                        diaryCard(item, palette: palette)
                    }
                    paginationBar(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("日记")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    editingItem = nil
                    showEditor = true
                } label: {
                    Image(systemName: "square.and.pencil")
                }
                .accessibilityLabel("写日记")
            }
        }
        .task { await reload() }
        .refreshable { await reload() }
        .sheet(isPresented: $showEditor) {
            DiaryEditorView(existing: editingItem) {
                Task { await reload() }
            }
        }
        .confirmationDialog("删除这篇日记?", isPresented: Binding(get: { confirmDeleteId != nil }, set: { if !$0 { confirmDeleteId = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let id = confirmDeleteId { Task { await deleteItem(id) } }
                confirmDeleteId = nil
            }
            Button("取消", role: .cancel) { confirmDeleteId = nil }
        }
    }

    private func diaryCard(_ item: DiaryItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 6) {
                    if let author = item.authorName, !author.isEmpty {
                        Text(author)
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.text)
                    }
                    if let mood = item.mood, !mood.isEmpty {
                        TagChip(text: mood)
                    }
                    if let weather = item.weather, !weather.isEmpty {
                        TagChip(text: weather, tint: palette.textSecondary)
                    }
                    Spacer()
                    if let createdAt = item.createdAt {
                        Text(createdAt)
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                if let content = item.content, !content.isEmpty {
                    Text(content)
                        .font(.body)
                        .foregroundStyle(palette.text)
                        .fixedSize(horizontal: false, vertical: true)
                }
                let paths = item.imagePaths
                if !paths.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(paths, id: \.self) { path in
                                RemoteImage(path: path, contentMode: .fill, thumbnail: true)
                                    .frame(width: 96, height: 96)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            }
                        }
                    }
                }
                HStack(spacing: 12) {
                    if item.likeCount ?? 0 > 0 {
                        Text("喜欢 \(item.likeCount ?? 0)")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if item.readOnly == true {
                        Text("只读共享")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer()
                    if item.readOnly != true {
                        Button("编辑") {
                            editingItem = item
                            showEditor = true
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        Button("删除") { confirmDeleteId = item.id }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.danger)
                    }
                }
            }
        }
    }

    private func paginationBar(palette: ThemePalette) -> some View {
        HStack {
            Button("上一页") { Task { await go(current - 1) } }
                .disabled(current <= 1 || loading)
            Spacer()
            Text("第 \(current)/\(max(pages, 1)) 页")
                .font(.caption)
                .foregroundStyle(palette.textSecondary)
            Spacer()
            Button("下一页") { Task { await go(current + 1) } }
                .disabled(current >= pages || loading)
        }
        .font(.footnote.weight(.semibold))
        .foregroundStyle(palette.brand)
        .padding(.vertical, 6)
    }

    private func go(_ page: Int) async {
        guard page >= 1 else { return }
        current = page
        await load()
    }

    private func reload() async {
        current = 1
        await load()
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let page: DiaryPage = try await env.api.get("/diary/list", query: [
                URLQueryItem(name: "current", value: "\(current)"),
                URLQueryItem(name: "size", value: "20")
            ])
            items = page.records ?? []
            pages = max(page.pages ?? 1, 1)
            if let serverCurrent = page.current { current = serverCurrent }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteItem(_ id: Int64) async {
        do {
            try await env.api.deleteVoid("/diary/\(id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 写日记/编辑日记。
struct DiaryEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: DiaryItem?
    var onSaved: () -> Void

    @State private var content = ""
    @State private var mood = ""
    @State private var weather = ""
    @State private var images = ""
    @State private var visibility = "FAMILY"
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    private let moods = ["开心", "平静", "难过", "生气", "期待", "疲惫"]
    private let visibilityOptions = ["PUBLIC", "CIRCLE", "FAMILY", "PRIVATE"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("今天") {
                    TextField("心情", text: $mood)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(moods, id: \.self) { value in
                                Button(value) { mood = value }
                                    .font(.caption.weight(mood == value ? .semibold : .regular))
                                    .foregroundStyle(mood == value ? palette.brandText : palette.textSecondary)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .background(mood == value ? palette.brand : palette.background, in: Capsule())
                            }
                        }
                    }
                    TextField("天气", text: $weather)
                }
                .listRowBackground(palette.card)
                Section("正文") {
                    TextEditor(text: $content)
                        .frame(minHeight: 200)
                        .scrollContentBackground(.hidden)
                        .background(palette.background, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .listRowBackground(palette.card)
                Section("图片与可见范围") {
                    TextField("图片地址(逗号分隔,可选)", text: $images)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Picker("可见范围", selection: $visibility) {
                        ForEach(visibilityOptions, id: \.self) { value in
                            Text(visibilityText(value)).tag(value)
                        }
                    }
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
            .navigationTitle(existing == nil ? "写日记" : "编辑日记")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                if let existing {
                    content = existing.content ?? ""
                    mood = existing.mood ?? ""
                    weather = existing.weather ?? ""
                    images = existing.images ?? ""
                    visibility = existing.visibility ?? "FAMILY"
                }
            }
        }
    }

    private func visibilityText(_ raw: String) -> String {
        switch raw {
        case "PUBLIC": return "公开"
        case "CIRCLE": return "圈子"
        case "FAMILY": return "家庭"
        case "PRIVATE": return "仅自己"
        default: return raw
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = DiaryRequest(
            content: content,
            mood: mood.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : mood,
            weather: weather.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : weather,
            visibility: visibility,
            images: images.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : images,
            doodle: existing?.doodle,
            date: existing == nil ? IhomyFormat.todayISO() : nil
        )
        do {
            if let existing {
                let _: DiaryItem = try await env.api.put("/diary/\(existing.id)", body: request)
            } else {
                let _: DiaryItem = try await env.api.post("/diary", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
