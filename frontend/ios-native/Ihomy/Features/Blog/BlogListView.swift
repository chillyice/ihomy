import SwiftUI

struct BlogPage: Decodable {
    let records: [BlogPost]?
    let total: Int?
    let size: Int?
    let current: Int?
    let pages: Int?
}

struct BlogPost: Decodable, Identifiable {
    let id: Int64
    let title: String?
    let content: String?
    let coverImage: String?
    let tags: String?
    let category: String?
    let status: String?
    let visibility: String?
    let viewCount: Int?
    let likeCount: Int?
    let createdAt: String?
    let sharedFrom: [String: JSONValue]?
    let readOnly: Bool?
}

struct BlogCategoryItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let parentId: Int64?
    let path: String?
    let depth: Int?
    let childCount: Int?
}

struct BlogRequest: Encodable {
    let title: String
    let content: String?
    let coverImage: String?
    let tags: String?
    let category: String?
    let status: String?
    let visibility: String?
}

struct BlogCategoryRequest: Encodable {
    let name: String
    let parentId: Int64?
}

/// 博客列表:分页、搜索、分类筛选;点开详情,可进入编辑/新建。
struct BlogListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var posts: [BlogPost] = []
    @State private var categories: [BlogCategoryItem] = []
    @State private var current = 1
    @State private var pages = 1
    @State private var total = 0
    @State private var keyword = ""
    @State private var category = ""
    @State private var loading = false
    @State private var errorText: String?
    @State private var showEditor = false
    @State private var editingPost: BlogPost?
    @State private var showCategoryEditor = false
    @State private var newCategoryName = ""

    private var visibilityLabel: (String?) -> String {
        { raw in
            switch raw {
            case "PUBLIC": return "公开"
            case "CIRCLE": return "圈子"
            case "FAMILY": return "家庭"
            case "PRIVATE": return "仅自己"
            default: return raw ?? "—"
            }
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    TextField("搜索标题或正文", text: $keyword)
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                        .submitLabel(.search)
                        .onSubmit { Task { await reload() } }
                    Button {
                        showEditor = true
                    } label: {
                        Image(systemName: "square.and.pencil")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(palette.brandText)
                            .padding(10)
                            .background(palette.brand, in: Circle())
                    }
                    .accessibilityLabel("写博客")
                }
                categoryBar(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await reload() } }
                }
                if loading && posts.isEmpty {
                    LoadingBlock()
                } else if posts.isEmpty {
                    EmptyStateView(icon: "text.book.closed", title: "还没有博客", message: "写一篇记录家庭的新鲜事。")
                } else {
                    ForEach(posts) { post in
                        NavigationLink {
                            BlogDetailView(postId: post.id, onChanged: { Task { await reload() } })
                        } label: {
                            blogCard(post, palette: palette)
                        }
                        .buttonStyle(.plain)
                    }
                    paginationBar(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("博客")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    newCategoryName = ""
                    showCategoryEditor = true
                } label: {
                    Image(systemName: "folder.badge.plus")
                }
                .accessibilityLabel("管理分类")
            }
        }
        .task { await reload() }
        .refreshable { await reload() }
        .sheet(isPresented: $showEditor) {
            BlogEditorView(existing: editingPost, categories: categories) {
                Task { await reload() }
            }
        }
        .alert("新建分类", isPresented: $showCategoryEditor) {
            TextField("分类名称", text: $newCategoryName)
            Button("取消", role: .cancel) {}
            Button("创建") { Task { await createCategory() } }
        }
    }

    private func categoryBar(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                categoryChip(title: "全部", selected: category.isEmpty, palette: palette) {
                    category = ""
                    Task { await reload() }
                }
                ForEach(categories) { item in
                    categoryChip(title: item.path ?? item.name ?? "分类", selected: category == (item.path ?? item.name ?? ""), palette: palette) {
                        category = item.path ?? item.name ?? ""
                        Task { await reload() }
                    }
                }
            }
        }
    }

    private func categoryChip(title: String, selected: Bool, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(selected ? .semibold : .regular))
                .foregroundStyle(selected ? palette.brandText : palette.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(selected ? palette.brand : palette.card, in: Capsule())
                .overlay(Capsule().stroke(palette.border, lineWidth: selected ? 0 : 1))
        }
        .buttonStyle(.plain)
    }

    private func blogCard(_ post: BlogPost, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(post.title ?? "未命名")
                            .font(.headline)
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                        if let summary = post.content, !summary.isEmpty {
                            Text(summary.plainSummary)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(2)
                        }
                    }
                    Spacer(minLength: 0)
                    if let cover = post.coverImage, !cover.isEmpty {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                            .frame(width: 74, height: 74)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                }
                HStack(spacing: 6) {
                    if let status = post.status, status != "PUBLISHED" {
                        TagChip(text: status == "DRAFT" ? "草稿" : "已隐藏", tint: palette.warning)
                    }
                    if let postCategory = post.category, !postCategory.isEmpty {
                        TagChip(text: postCategory, tint: palette.brand)
                    }
                    TagChip(text: visibilityLabel(post.visibility), tint: palette.textSecondary)
                    Spacer()
                    Text("\(post.viewCount ?? 0) 阅读 · \(post.likeCount ?? 0) 喜欢")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                if let date = post.createdAt {
                    Text(date)
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
            }
        }
    }

    private func paginationBar(palette: ThemePalette) -> some View {
        HStack {
            Button("上一页") { Task { await go(current - 1) } }
                .disabled(current <= 1 || loading)
            Spacer()
            Text("第 \(current)/\(max(pages, 1)) 页 · 共 \(total) 篇")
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
        await loadCategories()
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        var query = [
            URLQueryItem(name: "current", value: "\(current)"),
            URLQueryItem(name: "size", value: "20")
        ]
        let trimmed = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { query.append(URLQueryItem(name: "keyword", value: trimmed)) }
        if !category.isEmpty { query.append(URLQueryItem(name: "category", value: category)) }
        do {
            let page: BlogPage = try await env.api.get("/blog/list", query: query)
            posts = page.records ?? []
            total = page.total ?? posts.count
            pages = max(page.pages ?? 1, 1)
            if let serverCurrent = page.current { current = serverCurrent }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadCategories() async {
        if let list: [BlogCategoryItem] = try? await env.api.get("/blog/categories") {
            categories = list
        }
    }

    private func createCategory() async {
        let name = newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return }
        do {
            try await env.api.postVoid("/blog/categories", body: BlogCategoryRequest(name: name, parentId: nil))
            await loadCategories()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 博客详情:正文只读展示;可按权限重试加载,并支持编辑/删除。
struct BlogDetailView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let postId: Int64
    var onChanged: () -> Void

    @State private var post: BlogPost?
    @State private var loading = false
    @State private var errorText: String?
    @State private var showEditor = false
    @State private var confirmDelete = false

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && post == nil {
                    LoadingBlock()
                } else if let post {
                    CardBox(padding: 16) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(post.title ?? "未命名")
                                .font(.title3.weight(.bold))
                                .foregroundStyle(palette.text)
                            HStack(spacing: 6) {
                                if let category = post.category, !category.isEmpty {
                                    TagChip(text: category, tint: palette.brand)
                                }
                                if let status = post.status, status != "PUBLISHED" {
                                    TagChip(text: status == "DRAFT" ? "草稿" : "已隐藏", tint: palette.warning)
                                }
                                if let createdAt = post.createdAt {
                                    Text(createdAt)
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            if let cover = post.coverImage, !cover.isEmpty {
                                RemoteImage(path: cover, contentMode: .fill)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 180)
                                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                            }
                            Text((post.content ?? "").isEmpty ? "（正文为空）" : post.content!)
                                .font(.body)
                                .foregroundStyle(palette.text)
                                .textSelection(.enabled)
                                .fixedSize(horizontal: false, vertical: true)
                            if let tags = post.tags, !tags.isEmpty {
                                Text("标签:\(tags)")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            if let shared = post.sharedFrom, !shared.isEmpty {
                                Text("来自共享,只读展示")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("博客详情")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let post, post.readOnly != true {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button("编辑") { showEditor = true }
                        Button("删除", role: .destructive) { confirmDelete = true }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                }
            }
        }
        .task { await load() }
        .sheet(isPresented: $showEditor) {
            BlogEditorView(existing: post, categories: []) {
                Task {
                    await load()
                    onChanged()
                }
            }
        }
        .confirmationDialog("删除这篇博客?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除", role: .destructive) { Task { await deletePost() } }
            Button("取消", role: .cancel) {}
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            post = try await env.api.get("/blog/\(postId)")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deletePost() async {
        do {
            try await env.api.deleteVoid("/blog/\(postId)")
            onChanged()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 新建/编辑博客。
struct BlogEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: BlogPost?
    let categories: [BlogCategoryItem]
    var onSaved: () -> Void

    @State private var title = ""
    @State private var content = ""
    @State private var coverImage = ""
    @State private var tags = ""
    @State private var category = ""
    @State private var status = "PUBLISHED"
    @State private var visibility = "FAMILY"
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    private let visibilityOptions = ["PUBLIC", "CIRCLE", "FAMILY", "PRIVATE"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("基本信息") {
                    TextField("标题", text: $title)
                    TextField("分类", text: $category)
                    if !categories.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach(categories) { item in
                                    let path = item.path ?? item.name ?? ""
                                    Button(path) { category = path }
                                        .font(.caption.weight(category == path ? .semibold : .regular))
                                        .foregroundStyle(category == path ? palette.brandText : palette.textSecondary)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(category == path ? palette.brand : palette.background, in: Capsule())
                                }
                            }
                        }
                    }
                    TextField("标签(逗号分隔)", text: $tags)
                    TextField("封面图片地址(可选)", text: $coverImage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                .listRowBackground(palette.card)
                Section("状态与可见范围") {
                    Picker("状态", selection: $status) {
                        Text("发布").tag("PUBLISHED")
                        Text("草稿").tag("DRAFT")
                        Text("隐藏").tag("HIDDEN")
                    }
                    Picker("可见范围", selection: $visibility) {
                        ForEach(visibilityOptions, id: \.self) { value in
                            Text(visibilityText(value)).tag(value)
                        }
                    }
                }
                .listRowBackground(palette.card)
                Section("正文") {
                    TextEditor(text: $content)
                        .frame(minHeight: 220)
                        .scrollContentBackground(.hidden)
                        .background(palette.background, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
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
            .navigationTitle(existing == nil ? "写博客" : "编辑博客")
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
                    content = existing.content ?? ""
                    coverImage = existing.coverImage ?? ""
                    tags = existing.tags ?? ""
                    category = existing.category ?? ""
                    status = existing.status ?? "PUBLISHED"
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
        let request = BlogRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            content: content.isEmpty ? nil : content,
            coverImage: coverImage.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : coverImage,
            tags: tags.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : tags,
            category: category.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : category,
            status: status,
            visibility: visibility
        )
        do {
            if let existing {
                let _: BlogPost = try await env.api.put("/blog/\(existing.id)", body: request)
            } else {
                let _: BlogPost = try await env.api.post("/blog", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

extension String {
    /// 去掉常见 Markdown 记号后的简短预览文本。
    var plainSummary: String {
        var text = self
        for token in ["```", "**", "__", "`", "#", "> ", "- ", "* "] {
            text = text.replacingOccurrences(of: token, with: "")
        }
        text = text.replacingOccurrences(of: "\n", with: " ")
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
