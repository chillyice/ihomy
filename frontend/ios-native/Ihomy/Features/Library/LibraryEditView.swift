import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// 上传/编辑图书:文件上传、封面、分类多选/新建、标签、可见范围与亲友圈分享对象。
/// 对应 Web `LibraryEdit.vue`。
struct LibraryEditView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let bookId: String?

    @State private var title = ""
    @State private var author = ""
    @State private var bookDescription = ""
    @State private var coverUrl = ""
    @State private var fileUrl = ""
    @State private var fileFormat = ""
    @State private var fileSize: Int64?
    @State private var categoryIds: Set<Int64> = []
    @State private var tags = ""
    @State private var status = "PUBLISHED"
    @State private var visibility = "FAMILY"

    @State private var categories: [LibraryCategory] = []
    @State private var audience = CinemaAudienceStore()

    @State private var loading = false
    @State private var uploading = false
    @State private var coverUploading = false
    @State private var loadFailed = false
    @State private var errorText: String?
    @State private var didLoad = false

    @State private var showFileImporter = false
    @State private var showCategoryPicker = false
    @State private var showCategoryDialog = false
    @State private var coverItem: PhotosPickerItem?

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isEdit: Bool { bookId != nil }
    private var numericBookId: Int64? {
        guard let bookId else { return nil }
        return Int64(bookId)
    }

    private var fileTypes: [UTType] {
        var types: [UTType] = [.pdf, .plainText, .data]
        for ext in ["epub", "mobi"] {
            if let type = UTType(filenameExtension: ext), !types.contains(type) {
                types.append(type)
            }
        }
        return types
    }

    private var sizeText: String {
        guard let fileSize, fileSize > 0 else { return "" }
        if fileSize < 1024 { return "\(fileSize) B" }
        if fileSize < 1024 * 1024 { return String(format: "%.1f KB", Double(fileSize) / 1024.0) }
        return String(format: "%.1f MB", Double(fileSize) / 1024.0 / 1024.0)
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if loadFailed {
                    ErrorBanner(message: "图书详情加载失败") {
                        Task { await loadAll() }
                    }
                }
                if let errorText {
                    ErrorBanner(message: errorText)
                }
                if loading && isEdit {
                    LoadingBlock()
                } else {
                    formCard(palette)
                }
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, 12)
            .padding(.bottom, 32)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(isEdit ? "编辑图书" : "上传图书")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            await loadAll()
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: fileTypes, allowsMultipleSelection: false) { result in
            handleFilePick(result)
        }
        .onChange(of: coverItem) { _, item in
            guard let item else { return }
            coverItem = nil
            Task { await uploadCover(item) }
        }
        .sheet(isPresented: $showCategoryPicker) {
            LibraryCategoryMultiPickerSheet(categories: categories, selection: $categoryIds)
        }
        .sheet(isPresented: $showCategoryDialog) {
            LibraryCategoryDialog(categories: categories) { saved in
                Task {
                    await loadCategories()
                    if saved.id > 0 {
                        categoryIds.insert(saved.id)
                    }
                }
            }
        }
    }

    // MARK: - 表单

    private func formCard(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("书名", palette)
                TextField("请输入书名", text: $title)
                    .textInputAutocapitalization(.never)
                    .libraryEditorInput(palette)
            }
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("作者", palette)
                TextField("请输入作者", text: $author)
                    .libraryEditorInput(palette)
            }
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("电子书文件", palette)
                HStack(spacing: 8) {
                    Text(fileUrl.isEmpty ? "点击右侧按钮上传文件" : fileUrl)
                        .font(.system(size: 14))
                        .foregroundStyle(fileUrl.isEmpty ? palette.textTertiary : palette.text)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                    Button(uploading ? "上传中…" : "上传") {
                        showFileImporter = true
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(uploading)
                    .opacity(uploading ? 0.55 : 1)
                }
                if !fileFormat.isEmpty {
                    Text(sizeText.isEmpty ? fileFormat : "\(fileFormat) · \(sizeText)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("封面图片", palette)
                HStack(spacing: 8) {
                    TextField("封面图片URL或点击上传", text: $coverUrl)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .libraryEditorInput(palette)
                    PhotosPicker(selection: $coverItem, matching: .images) {
                        Text(coverUploading ? "上传中…" : "上传")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(coverUploading)
                }
                if !coverUrl.isEmpty {
                    RemoteImage(path: coverUrl, contentMode: .fit, thumbnail: true)
                        .frame(width: 96, height: 128)
                        .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("简介", palette)
                ZStack(alignment: .topLeading) {
                    if bookDescription.isEmpty {
                        Text("请输入图书简介")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                    }
                    TextEditor(text: $bookDescription)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .scrollContentBackground(.hidden)
                        .frame(minHeight: 96)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                }
                .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            categorySection(palette)
            VStack(alignment: .leading, spacing: 6) {
                fieldLabel("标签", palette)
                TextField("标签，逗号分隔", text: $tags)
                    .libraryEditorInput(palette)
            }
            VStack(alignment: .leading, spacing: 8) {
                fieldLabel("可见范围", palette)
                LibraryVisibilityPicker(selection: $visibility)
            }
            if visibility == LibraryVisibility.circle.rawValue {
                audienceSection(palette)
            }
            HStack {
                Spacer(minLength: 0)
                Button(loading ? "保存中…" : "保存") {
                    Task { await onSave() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(loading)
                .opacity(loading ? 0.6 : 1)
                .frame(maxWidth: isMobile ? .infinity : nil)
            }
            .padding(.top, 4)
        }
        .padding(isMobile ? 14 : 20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 12, x: 0, y: 8)
    }

    private func categorySection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            fieldLabel("所属分类", palette)
            if !categoryIds.isEmpty {
                CinemaAudienceFlowLayout(spacing: 6) {
                    ForEach(Array(categoryIds).sorted(), id: \.self) { id in
                        let name = libraryCategoryName(id, categories: categories)
                        Button {
                            categoryIds.remove(id)
                        } label: {
                            HStack(spacing: 4) {
                                Text(name.isEmpty ? "分类 \(id)" : name)
                                Image(systemName: "xmark")
                                    .font(.system(size: 8, weight: .bold))
                            }
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            HStack(spacing: 8) {
                Button {
                    showCategoryPicker = true
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "folder")
                        Text(categoryIds.isEmpty ? "选择分类(可多选)" : "已选 \(categoryIds.count) 个分类")
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button {
                    showCategoryDialog = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("新建分类")
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        }
    }

    private func audienceSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if audience.loading {
                HStack(spacing: 6) {
                    ProgressView().controlSize(.small)
                    Text("加载分享设置…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            } else if audience.canShare {
                CinemaAudiencePicker(store: audience)
            } else {
                Text("当前设置下，你不能再把这条内容分享到圈外。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(0.25), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func fieldLabel(_ text: String, _ palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
    }

    // MARK: - 加载

    @MainActor
    private func loadAll() async {
        loading = isEdit
        loadFailed = false
        errorText = nil
        if let id = numericBookId {
            if let fetched: LibraryBook = try? await env.api.get("/library/\(id)") {
                title = fetched.title
                author = fetched.author ?? ""
                bookDescription = fetched.description ?? ""
                coverUrl = fetched.coverUrl ?? ""
                fileUrl = fetched.fileUrl ?? ""
                fileFormat = fetched.fileFormat ?? ""
                fileSize = fetched.fileSize
                categoryIds = Set(fetched.categoryIds)
                tags = fetched.tags ?? ""
                status = fetched.status ?? "PUBLISHED"
                visibility = fetched.visibility ?? "FAMILY"
            } else {
                loadFailed = true
            }
        }
        await loadCategories()
        await audience.load(env: env, type: "book", contentId: numericBookId, applyDefaults: !isEdit)
        loading = false
    }

    @MainActor
    private func loadCategories() async {
        if let list: [LibraryCategory] = try? await env.api.get("/library/categories") {
            categories = list
        }
    }

    // MARK: - 上传

    private func handleFilePick(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let error):
            if (error as NSError).code != NSUserCancelledError {
                env.showMobileToast("上传失败", style: .error)
            }
        case .success(let urls):
            guard let url = urls.first else { return }
            let filename = url.lastPathComponent
            let ext = (filename as NSString).pathExtension.lowercased()
            let mime: String
            switch ext {
            case "epub": mime = "application/epub+zip"
            case "pdf": mime = "application/pdf"
            case "txt": mime = "text/plain"
            case "mobi": mime = "application/x-mobipocket-ebook"
            default: mime = "application/octet-stream"
            }
            uploading = true
            errorText = nil
            Task {
                let scoped = url.startAccessingSecurityScopedResource()
                let data: Data? = await Task.detached(priority: .userInitiated) {
                    try? Data(contentsOf: url)
                }.value
                if scoped { url.stopAccessingSecurityScopedResource() }
                guard let data, !data.isEmpty else {
                    uploading = false
                    env.showMobileToast("上传失败", style: .error)
                    return
                }
                do {
                    let file = MultipartFile(field: "file", filename: filename, mimeType: mime, data: data)
                    let response: LibraryUploadResponse = try await env.api.upload("/library/upload", files: [file])
                    fileUrl = response.url ?? ""
                    fileFormat = response.fileFormat ?? ext.uppercased()
                    fileSize = response.fileSize ?? Int64(data.count)
                    if title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        let base = (filename as NSString).deletingPathExtension
                        title = base
                    }
                    env.showMobileToast("上传成功", style: .success)
                } catch {
                    errorText = apiMessage(error)
                    env.showMobileToast(apiMessage(error), style: .error)
                }
                uploading = false
            }
        }
    }

    private func uploadCover(_ item: PhotosPickerItem) async {
        coverUploading = true
        defer { coverUploading = false }
        do {
            guard let data = try await item.loadTransferable(type: Data.self), !data.isEmpty else {
                env.showMobileToast("图片读取失败", style: .error)
                return
            }
            let file = MultipartFile(field: "file", filename: "cover.jpg", mimeType: "image/jpeg", data: data)
            let response: LibraryUploadResponse = try await env.api.upload("/file/upload", files: [file])
            if let url = response.url, !url.isEmpty {
                coverUrl = url
                env.showMobileToast("封面上传成功", style: .success)
            }
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 保存

    private func trimmed(_ value: String) -> String {
        value.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func optional(_ value: String) -> String? {
        let value = trimmed(value)
        return value.isEmpty ? nil : value
    }

    @MainActor
    private func onSave() async {
        let cleanTitle = trimmed(title)
        guard !cleanTitle.isEmpty else {
            errorText = "请输入书名"
            env.showMobileToast("请输入书名", style: .warning)
            return
        }
        let cleanFileUrl = trimmed(fileUrl)
        guard !cleanFileUrl.isEmpty else {
            errorText = "请上传文件"
            env.showMobileToast("请上传文件", style: .warning)
            return
        }
        guard !loading else { return }
        loading = true
        errorText = nil
        defer { loading = false }
        let payload = LibraryBookSaveRequest(
            title: cleanTitle,
            author: optional(author),
            description: optional(bookDescription),
            coverUrl: optional(coverUrl),
            fileUrl: cleanFileUrl,
            fileFormat: optional(fileFormat),
            fileSize: fileSize,
            categoryIds: Array(categoryIds).sorted(),
            tags: optional(tags),
            status: status,
            visibility: visibility
        )
        do {
            let savedId: Int64
            if let existingId = numericBookId {
                let _: LibraryBook = try await env.api.put("/library/\(existingId)", body: payload)
                savedId = existingId
            } else {
                let created: LibraryBook = try await env.api.post("/library", body: payload)
                savedId = created.id
            }
            await saveAudienceIfNeeded(bookId: savedId)
            env.showMobileToast("保存成功", style: .success)
            exitAfterSave()
        } catch {
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func saveAudienceIfNeeded(bookId: Int64) async {
        guard audience.loaded && audience.canShare, bookId > 0 else { return }
        let needsAudience = visibility == LibraryVisibility.circle.rawValue
        if !needsAudience {
            audience.selected = []
        }
        do {
            let targetCount = try await audience.save(env: env, type: "book", contentId: bookId)
            if !audience.selectedIDs.isEmpty, targetCount == 0 {
                env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
            }
        } catch {
            env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
        }
    }

    private func exitAfterSave() {
        let route = NativeRoute.libraryEdit(bookId: bookId)
        if env.layout.isMobileLayout {
            if env.router.mobilePath.last == route {
                env.router.popMobile()
                return
            }
        } else if env.theme.theme == .warm {
            if env.router.desktopPath.last == route {
                env.router.desktopPath.removeLast()
                return
            }
        }
        dismiss()
    }
}

// MARK: - 编辑页输入框样式

private extension View {
    func libraryEditorInput(_ palette: ThemePalette) -> some View {
        self
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}
