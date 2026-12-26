import SwiftUI
import PhotosUI
import UIKit

/// 博客编辑：标题、封面（上传 / AI 生成）、Markdown 正文、分类、发布状态、可见性与亲友圈分享范围。
struct BlogEditView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let blogId: String?
    var onSaved: () -> Void

    @State private var title = ""
    @State private var content = ""
    @State private var coverImage = ""
    @State private var category = ""
    @State private var status = "PUBLISHED"
    @State private var visibility = "FAMILY"
    @State private var tags = ""

    @State private var categories: [BlogCategoryItem] = []
    @State private var audience = BlogAudienceState()
    @State private var aiStatus: BlogAiCoverStatus?
    @State private var generatingCover = false
    @State private var uploadingCover = false

    @State private var loading = false
    @State private var loaded = false
    @State private var saving = false
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var titleAlert = false
    @State private var photoItem: PhotosPickerItem?

    @State private var showCategorySheet = false
    @State private var newCategoryName = ""
    @State private var newCategoryParentId: Int64?
    @State private var creatingCategory = false

    init(blogId: String?, onSaved: @escaping () -> Void = {}) {
        self.blogId = blogId
        self.onSaved = onSaved
    }

    private var mobile: Bool { env.layout.isMobileLayout }
    private var isNew: Bool { blogId == nil }
    private var showAudience: Bool { status == "PUBLISHED" && visibility == "CIRCLE" }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if loading {
                    LoadingBlock().padding(.top, 40)
                }
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                if !loading {
                    basicCard(palette: palette)
                    contentCard(palette: palette)
                    settingsCard(palette: palette)
                    if showAudience {
                        audienceCard(palette: palette)
                    }
                    saveBar(palette: palette)
                }
            }
            .padding(.horizontal, mobile ? 12 : 22)
            .padding(.top, 12)
            .padding(.bottom, 32)
            .frame(maxWidth: 860)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(isNew ? "写博客" : "编辑博客")
        .navigationBarTitleDisplayMode(.inline)
        .task { await initialLoad() }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            Task { await handlePhoto(item) }
        }
        .sheet(isPresented: $showCategorySheet) {
            newCategorySheet(palette: palette)
        }
        .alert("请输入标题", isPresented: $titleAlert) {
            Button("好", role: .cancel) {}
        }
    }

    // MARK: - 基础信息

    private func basicCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 12) {
            Text("标题")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            TextField("请输入标题", text: $title)
                .font(.system(size: 16, weight: .semibold))
                .ihomyField(palette: palette)

            Text("封面")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            if !coverImage.isEmpty {
                ZStack(alignment: .topTrailing) {
                    RemoteImage(path: coverImage, contentMode: .fill, thumbnail: true)
                        .frame(maxWidth: .infinity)
                        .frame(height: 170)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                    Button {
                        coverImage = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 22))
                            .foregroundStyle(.white, .black.opacity(0.55))
                            .padding(8)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("移除封面")
                }
            }
            HStack(spacing: 8) {
                PhotosPicker(selection: $photoItem, matching: .images, photoLibrary: .shared()) {
                    HStack(spacing: 5) {
                        if uploadingCover {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "photo.badge.plus").font(.system(size: 12))
                        }
                        Text(uploadingCover ? "上传中…" : "上传封面").font(.system(size: 13))
                    }
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                .disabled(uploadingCover)

                if let aiStatus, aiStatus.available == true || aiStatus.enabled == true {
                    Button {
                        Task { await generateAiCover() }
                    } label: {
                        HStack(spacing: 5) {
                            if generatingCover {
                                ProgressView().controlSize(.small)
                            } else {
                                Image(systemName: "wand.and.stars").font(.system(size: 12))
                            }
                            Text(generatingCover ? "生成中…" : "AI 生成封面").font(.system(size: 13))
                        }
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.accent.opacity(0.3), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .disabled(generatingCover)
                }
                if uploadingCover || generatingCover {
                    ProgressView().controlSize(.small)
                }
            }

            Text("标签")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            TextField("用逗号分隔，例如：日常, 摄影", text: $tags)
                .font(.system(size: 14))
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .ihomyField(palette: palette)
        }
        .padding(mobile ? 14 : 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    // MARK: - 正文

    private func contentCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("正文 (Markdown)")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                Text("\(content.count) 字")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            }
            ZStack(alignment: .topLeading) {
                if content.isEmpty {
                    Text("支持 Markdown：标题、列表、代码块、引用、链接、图片、表格…")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 14)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $content)
                    .font(.system(size: 14, design: .monospaced))
                    .lineSpacing(4)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: mobile ? 260 : 360)
                    .padding(8)
            }
            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
        }
        .padding(mobile ? 14 : 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    // MARK: - 分类 / 状态 / 可见性

    private func settingsCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 8) {
                Text("分类")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 4)
                Menu {
                    Button("无分类") { category = "" }
                    if !categories.isEmpty {
                        Divider()
                        ForEach(categories.filter { $0.id != nil || !($0.path ?? "").isEmpty }, id: \.identity) { item in
                            let path = item.path ?? item.name ?? ""
                            Button("\(String(repeating: "　", count: item.depth ?? 0))\(item.name ?? "")") {
                                category = path
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Text(category.isEmpty ? "选择分类" : category)
                            .font(.system(size: 14))
                            .foregroundStyle(category.isEmpty ? palette.textTertiary : palette.text)
                            .lineLimit(1)
                        Image(systemName: "chevron.down").font(.system(size: 10))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .padding(.horizontal, 11)
                    .padding(.vertical, 7)
                    .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                Button {
                    newCategoryName = ""
                    newCategoryParentId = nil
                    showCategorySheet = true
                } label: {
                    Image(systemName: "folder.badge.plus")
                        .font(.system(size: 15))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 32, height: 32)
                        .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("新建分类")
            }

            Divider().overlay(palette.line)

            HStack(spacing: 8) {
                Text("发布状态")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 4)
                HStack(spacing: 6) {
                    statusButton("PUBLISHED", title: "发布", palette: palette)
                    statusButton("DRAFT", title: "草稿", palette: palette)
                }
            }

            Divider().overlay(palette.line)

            VStack(alignment: .leading, spacing: 8) {
                Text("可见范围")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                if mobile {
                    BlogVisibilityPicker(selection: $visibility, compact: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    BlogVisibilityPicker(selection: $visibility)
                }
            }
        }
        .padding(mobile ? 14 : 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private func statusButton(_ value: String, title: String, palette: ThemePalette) -> some View {
        let active = status == value
        return Button {
            status = value
        } label: {
            Text(title)
                .font(.system(size: 13, weight: active ? .semibold : .regular))
                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 6)
                .background(active ? palette.brand : palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 999))
                .overlay(RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 999).strokeBorder(active ? palette.brand : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 分享范围

    private func audienceCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 10) {
            if !audience.loaded {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("正在读取分享设置…").font(.system(size: 13)).foregroundStyle(palette.textSecondary)
                }
            } else if audience.canShare {
                BlogAudiencePicker(families: audience.families, selected: $audience.selected)
            } else {
                Text("当前设置下，你不能再把这条内容分享到圈外。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(mobile ? 14 : 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private func saveBar(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Spacer(minLength: 0)
            BlogActionButton(title: "取消") { dismiss() }
                .disabled(saving)
            BlogActionButton(title: "保存", icon: "checkmark", primary: true, loading: saving) {
                Task { await save() }
            }
            .disabled(saving)
        }
    }

    // MARK: - 新建分类弹窗

    private func newCategorySheet(palette: ThemePalette) -> some View {
        let choices = BlogFormat.parentChoices(categories)
        return VStack(alignment: .leading, spacing: 14) {
            Text("新建分类")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Text("父分类")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Menu {
                Button("顶级分类") { newCategoryParentId = nil }
                Divider()
                ForEach(choices, id: \.identity) { item in
                    if let id = item.id {
                        Button("\(String(repeating: "　", count: item.depth ?? 0))\(item.name ?? "")") { newCategoryParentId = id }
                    }
                }
            } label: {
                HStack {
                    Text(newCategoryParentId.flatMap { pid in choices.first(where: { $0.id == pid })?.path ?? choices.first(where: { $0.id == pid })?.name } ?? "顶级分类")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Spacer()
                    Image(systemName: "chevron.down").font(.system(size: 11)).foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 11)
                .padding(.vertical, 9)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
            }
            TextField("分类名称", text: $newCategoryName)
                .font(.system(size: 14))
                .ihomyField(palette: palette)
            Spacer(minLength: 0)
            HStack(spacing: 10) {
                Spacer()
                BlogActionButton(title: "取消") { showCategorySheet = false }
                BlogActionButton(title: "创建", primary: true, loading: creatingCategory) {
                    Task { await createCategory(parentId: newCategoryParentId) }
                }
                .disabled(newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || creatingCategory)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
        .presentationDetents([.height(320)])
        .presentationBackground(palette.card)
    }

    // MARK: - 数据

    private func initialLoad() async {
        loading = true
        errorText = nil
        await load()
        loading = false
    }

    private func load() async {
        errorText = nil
        async let categoriesTask: [BlogCategoryItem] = (try? env.api.get("/blog/categories")) ?? []
        async let aiTask: BlogAiCoverStatus? = try? env.api.get("/blog/ai-cover")
        let (loadedCategories, aiState) = await (categoriesTask, aiTask)
        categories = loadedCategories
        aiStatus = aiState

        if let blogId {
            do {
                let post: BlogPost = try await env.api.get("/blog/\(blogId)")
                title = post.title ?? ""
                content = post.content ?? ""
                coverImage = post.coverImage ?? ""
                category = post.category ?? ""
                tags = post.tags ?? ""
                status = post.status ?? "PUBLISHED"
                visibility = post.visibility ?? "FAMILY"
                loaded = true
            } catch {
                errorText = apiMessage(error)
            }
        } else {
            visibility = "FAMILY"
            loaded = true
        }
        let audienceState = await BlogAudienceState.load(
            env: env,
            type: "blog",
            contentId: blogId,
            applyDefaults: blogId == nil
        )
        audience = audienceState
    }

    private func handlePhoto(_ item: PhotosPickerItem) async {
        defer { photoItem = nil }
        uploadingCover = true
        actionError = nil
        do {
            guard let data = try await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data),
                  let jpeg = image.jpegData(compressionQuality: 0.85) else {
                throw BlogEditLocalError.message("照片读取失败")
            }
            let result: BlogUploadResult = try await env.api.upload(
                "/file/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: "cover-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: jpeg)]
            )
            guard let url = result.url, !url.isEmpty else {
                throw BlogEditLocalError.message("照片上传失败")
            }
            coverImage = url
        } catch {
            actionError = apiMessage(error)
        }
        uploadingCover = false
    }

    private func generateAiCover() async {
        guard !generatingCover else { return }
        generatingCover = true
        actionError = nil
        do {
            let result: BlogAiCoverResult = try await env.api.post(
                "/blog/ai-cover",
                body: BlogAiCoverRequest(title: title.trimmingCharacters(in: .whitespacesAndNewlines), content: content)
            )
            guard let url = result.url, !url.isEmpty else {
                throw BlogEditLocalError.message("AI 封面生成失败")
            }
            coverImage = url
        } catch {
            actionError = apiMessage(error)
        }
        generatingCover = false
    }

    private func createCategory(parentId: Int64?) async {
        let trimmed = newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !creatingCategory else { return }
        creatingCategory = true
        actionError = nil
        do {
            try await env.api.postVoid("/blog/categories", body: BlogCategoryRequest(name: trimmed, parentId: parentId))
            if let list: [BlogCategoryItem] = try? await env.api.get("/blog/categories") {
                categories = list
            }
            if let parent = categories.first(where: { $0.id != nil && $0.id == parentId }), let parentPath = parent.path, !parentPath.isEmpty {
                category = "\(parentPath)/\(trimmed)"
            } else {
                category = trimmed
            }
            showCategorySheet = false
            env.showMobileToast("分类已创建", style: .success)
        } catch {
            actionError = apiMessage(error)
        }
        creatingCategory = false
    }

    private func save() async {
        guard !saving else { return }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else {
            titleAlert = true
            return
        }
        saving = true
        actionError = nil
        let generation = env.session.sessionGeneration
        let payload = BlogRequest(
            title: trimmedTitle,
            content: content,
            coverImage: coverImage.isEmpty ? nil : coverImage,
            tags: tags.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : tags.trimmingCharacters(in: .whitespacesAndNewlines),
            category: category,
            status: status,
            visibility: visibility
        )
        do {
            let savedId: String
            if let blogId {
                try await env.api.putVoid("/blog/\(blogId)", body: payload)
                savedId = blogId
            } else {
                let created: BlogIdResult = try await env.api.post("/blog", body: payload)
                guard let newId = created.id else {
                    throw BlogEditLocalError.message("保存失败")
                }
                savedId = String(newId)
            }
            guard generation == env.session.sessionGeneration else { return }
            RecentDoingSync.record(env, generation: generation, kind: "BLOG", id: savedId, title: trimmedTitle)
            var shareFailed = false
            if loaded && audience.canShare && status == "PUBLISHED", let numericId = Int64(savedId) {
                let picked = visibility == "CIRCLE" ? audience.selected : []
                do {
                    let result = try await BlogAudienceState.save(env: env, type: "blog", contentId: numericId, familyIds: picked)
                    if !picked.isEmpty && (result.targetCount ?? 0) == 0 {
                        env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
                    }
                } catch {
                    shareFailed = true
                }
            }
            if shareFailed {
                env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            saving = false
            onSaved()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            saving = false
        }
    }
}

private enum BlogEditLocalError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self {
        case .message(let text): return text
        }
    }
}
