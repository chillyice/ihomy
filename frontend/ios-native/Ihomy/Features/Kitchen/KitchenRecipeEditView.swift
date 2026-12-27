import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// 新增/编辑菜谱:基础信息、封面、素材、设备与步骤(步骤图/视频上传)。
/// 对应 Web `RecipeEdit.vue`。
struct KitchenRecipeEditView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let recipeId: String?

    @State private var name = ""
    @State private var coverImage = ""
    @State private var cuisine = "OTHER"
    @State private var category = "HOT"
    @State private var flavor = ""
    @State private var summary = ""
    @State private var ingredients: [KitchenRecipeIngredient] = []
    @State private var equipment: [KitchenRecipeEquipment] = []
    @State private var steps: [KitchenRecipeStep] = []

    @State private var loading = false
    @State private var saving = false
    @State private var loadFailed = false
    @State private var loadedRecipe: KitchenRecipeDetail?
    @State private var coverUploading = false
    @State private var coverItem: PhotosPickerItem?
    @State private var uploadingMediaKey: String?

    @State private var showStepFileImporter = false
    @State private var stepImportIndex = 0
    @State private var stepImportField = "image_url"

    @State private var didLoad = false
    @State private var revision = 0

    private var palette: ThemePalette { env.theme.palette }
    private var isEdit: Bool { recipeId != nil }
    private var isCompact: Bool { env.layout.size.width <= 700 }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var busy: Bool { saving || coverUploading || uploadingMediaKey != nil }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                if isEdit && (loading || !didLoad) {
                    LoadingBlock()
                        .padding(.top, 24)
                } else if let loadedRecipe, !loadedRecipe.canEdit(viewer: env.session.user?.id, owner: env.session.isOwner) {
                    EmptyStateView(icon: "lock", title: "只有菜谱作者或家长可以编辑")
                } else if isEdit && loadFailed {
                    VStack(spacing: 10) {
                        ErrorBanner(message: "菜谱加载失败") {
                            Task { await load() }
                        }
                        Button("返回") {
                            if !kitchenPopLast(env: env) { dismiss() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette))
                    }
                    .padding(.top, 20)
                } else {
                    basicSection(palette)
                    ingredientsSection(palette)
                    equipmentSection(palette)
                    stepsSection(palette)
                    footer(palette)
                }
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, 16)
            .padding(.bottom, 34)
            .frame(maxWidth: 920)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(isEdit ? "编辑菜谱" : "添加菜谱")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            if isEdit { await load() }
        }
        .fileImporter(
            isPresented: $showStepFileImporter,
            allowedContentTypes: stepImportField == "image_url" ? [.image] : [.movie, .video],
            allowsMultipleSelection: false
        ) { result in
            switch result {
            case .success(let urls):
                guard let url = urls.first else { return }
                let index = stepImportIndex
                let field = stepImportField
                Task { await uploadStepFile(url: url, index: index, field: field) }
            case .failure(let error):
                env.showMobileToast(error.localizedDescription, style: .error)
            }
        }
    }

    // MARK: - 基础信息

    private func basicSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            fieldLabel("菜名", required: true, palette: palette)
            TextField("菜名", text: $name)
                .kitchenEditorInput(palette)
                .onChange(of: name) { _, value in
                    if value.count > 100 { name = String(value.prefix(100)) }
                }
            HStack {
                Spacer(minLength: 0)
                Text("\(name.count)/100")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.top, -8)

            fieldLabel("封面图", palette: palette)
            PhotosPicker(selection: $coverItem, matching: .images) {
                if !coverImage.isEmpty {
                    ZStack(alignment: .bottomTrailing) {
                        RemoteImage(path: coverImage, contentMode: .fill, thumbnail: true)
                            .frame(width: 200, height: 140)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        if coverUploading {
                            Color.black.opacity(0.32)
                                .frame(width: 200, height: 140)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            ProgressView()
                                .tint(.white)
                                .padding(8)
                        }
                    }
                } else {
                    HStack(spacing: 5) {
                        if coverUploading {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "plus")
                        }
                        Text(coverUploading ? "上传中…" : "封面图")
                    }
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
            }
            .buttonStyle(.plain)
            .disabled(coverUploading)
            .onChange(of: coverItem) { _, item in
                guard let item else { return }
                Task {
                    await uploadCover(item)
                    coverItem = nil
                }
            }

            Group {
                if isCompact {
                    VStack(alignment: .leading, spacing: 14) {
                        selectField("菜系", value: KitchenDict.cuisine(cuisine).isEmpty ? "—" : KitchenDict.cuisine(cuisine), palette: palette) {
                            Button("未设置") { cuisine = "" }
                            ForEach(KitchenDict.cuisines, id: \.self) { code in
                                Button(KitchenDict.cuisine(code)) { cuisine = code }
                            }
                        }
                        selectField("类别", value: KitchenDict.category(category), palette: palette) {
                            ForEach(KitchenDict.categories, id: \.self) { code in
                                Button(KitchenDict.category(code)) { category = code }
                            }
                        }
                        selectField("风味", value: KitchenDict.flavor(flavor).isEmpty ? "—" : KitchenDict.flavor(flavor), palette: palette) {
                            Button("未设置") { flavor = "" }
                            ForEach(KitchenDict.flavors, id: \.self) { code in
                                Button(KitchenDict.flavor(code)) { flavor = code }
                            }
                        }
                    }
                } else {
                    HStack(alignment: .top, spacing: 12) {
                        selectField("菜系", value: KitchenDict.cuisine(cuisine).isEmpty ? "—" : KitchenDict.cuisine(cuisine), palette: palette) {
                            Button("未设置") { cuisine = "" }
                            ForEach(KitchenDict.cuisines, id: \.self) { code in
                                Button(KitchenDict.cuisine(code)) { cuisine = code }
                            }
                        }
                        selectField("类别", value: KitchenDict.category(category), palette: palette) {
                            ForEach(KitchenDict.categories, id: \.self) { code in
                                Button(KitchenDict.category(code)) { category = code }
                            }
                        }
                        selectField("风味", value: KitchenDict.flavor(flavor).isEmpty ? "—" : KitchenDict.flavor(flavor), palette: palette) {
                            Button("未设置") { flavor = "" }
                            ForEach(KitchenDict.flavors, id: \.self) { code in
                                Button(KitchenDict.flavor(code)) { flavor = code }
                            }
                        }
                    }
                }
            }

            fieldLabel("简介", palette: palette)
            ZStack(alignment: .topLeading) {
                if summary.isEmpty {
                    Text("简介")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $summary)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: 70, maxHeight: 120)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .onChange(of: summary) { _, value in
                        if value.count > 500 { summary = String(value.prefix(500)) }
                    }
            }
            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            HStack {
                Spacer(minLength: 0)
                Text("\(summary.count)/500")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.top, -8)
        }
        .kitchenEditorSection(palette)
    }

    // MARK: - 素材

    private func ingredientsSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionHeader("素材", addLabel: "添加素材", palette: palette) {
                ingredients.append(KitchenRecipeIngredient())
            }
            ForEach(ingredients.indices, id: \.self) { index in
                HStack(spacing: 8) {
                    TextField("食材名", text: $ingredients[index].name)
                        .kitchenEditorInput(palette)
                        .frame(maxWidth: .infinity)
                    TextField("用量", text: $ingredients[index].quantity)
                        .kitchenEditorInput(palette)
                        .frame(width: isMobile ? 68 : 110)
                    TextField("单位", text: $ingredients[index].unit)
                        .kitchenEditorInput(palette)
                        .frame(width: isMobile ? 54 : 78)
                    removeRowButton(palette) {
                        if ingredients.indices.contains(index) {
                            ingredients.remove(at: index)
                        }
                    }
                }
            }
        }
        .kitchenEditorSection(palette)
    }

    // MARK: - 设备

    private func equipmentSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionHeader("设备", addLabel: "添加设备", palette: palette) {
                equipment.append(KitchenRecipeEquipment())
            }
            ForEach(equipment.indices, id: \.self) { index in
                HStack(spacing: 8) {
                    TextField("设备名", text: $equipment[index].name)
                        .kitchenEditorInput(palette)
                        .frame(maxWidth: .infinity)
                    removeRowButton(palette) {
                        if equipment.indices.contains(index) {
                            equipment.remove(at: index)
                        }
                    }
                }
            }
        }
        .kitchenEditorSection(palette)
    }

    // MARK: - 步骤

    private func stepsSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionHeader("步骤", addLabel: "添加步骤", palette: palette) {
                steps.append(KitchenRecipeStep())
            }
            ForEach(steps.indices, id: \.self) { index in
                HStack(alignment: .top, spacing: 12) {
                    Text("\(index + 1)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                        .frame(width: 28, height: 28)
                        .background(palette.brand, in: Circle())
                        .padding(.top, 4)
                    VStack(alignment: .leading, spacing: 10) {
                        ZStack(alignment: .topLeading) {
                            if steps[index].content.isEmpty {
                                Text("步骤说明")
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.textTertiary)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 10)
                                    .allowsHitTesting(false)
                            }
                            TextEditor(text: $steps[index].content)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .scrollContentBackground(.hidden)
                                .frame(minHeight: 64, maxHeight: 130)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 4)
                        }
                        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 9, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                        if isCompact {
                            VStack(alignment: .leading, spacing: 10) {
                                stepMediaCell(index: index, field: "image_url", label: "步骤图", palette: palette)
                                stepMediaCell(index: index, field: "video_url", label: "步骤视频", palette: palette)
                            }
                        } else {
                            HStack(alignment: .top, spacing: 16) {
                                stepMediaCell(index: index, field: "image_url", label: "步骤图", palette: palette)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                stepMediaCell(index: index, field: "video_url", label: "步骤视频", palette: palette)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    removeRowButton(palette) {
                        if !busy, steps.indices.contains(index) {
                            steps.remove(at: index)
                        }
                    }
                    .disabled(busy)
                    .padding(.top, 4)
                }
            }
        }
        .kitchenEditorSection(palette)
    }

    private func stepMediaCell(index: Int, field: String, label: String, palette: ThemePalette) -> some View {
        let key = "\(index):\(field)"
        let uploading = uploadingMediaKey == key
        let value = field == "image_url" ? steps[index].image_url : steps[index].video_url
        return VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Button {
                stepImportIndex = index
                stepImportField = field
                showStepFileImporter = true
            } label: {
                if !value.isEmpty {
                    ZStack {
                        if field == "image_url" {
                            RemoteImage(path: value, contentMode: .fill, thumbnail: false)
                                .frame(maxWidth: 200)
                                .frame(height: 140)
                                .clipped()
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        } else {
                            HStack(spacing: 6) {
                                Image(systemName: "play.rectangle.fill")
                                    .font(.system(size: 16))
                                    .foregroundStyle(palette.brand)
                                Text("步骤视频")
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(palette.text)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 9)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        }
                        if uploading {
                            Color.black.opacity(0.32)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            ProgressView()
                                .tint(.white)
                        }
                    }
                } else {
                    HStack(spacing: 4) {
                        if uploading {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "plus")
                        }
                        Text(uploading ? "上传中…" : (field == "image_url" ? "步骤图" : "步骤视频"))
                    }
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
            }
            .buttonStyle(.plain)
            .disabled(uploadingMediaKey != nil || coverUploading)
        }
    }

    // MARK: - 底部操作

    private func footer(_ palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Spacer(minLength: 0)
            Button("取消") {
                if !kitchenPopLast(env: env) { dismiss() }
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette))
            .disabled(saving)
            Button(saving ? "保存中…" : "保存") {
                Task { await onSave() }
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            .disabled(busy)
        }
        .padding(.top, 4)
    }

    // MARK: - 小组件

    private func fieldLabel(_ text: String, required: Bool = false, palette: ThemePalette) -> some View {
        HStack(spacing: 3) {
            if required {
                Text("*")
                    .foregroundStyle(palette.danger)
            }
            Text(text)
                .foregroundStyle(palette.text)
        }
        .font(.system(size: 14, weight: .medium))
    }

    private func selectField<Content: View>(_ label: String, value: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Menu {
                content()
            } label: {
                HStack {
                    Text(value)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity)
                .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func sectionHeader(_ title: String, addLabel: String, palette: ThemePalette, add: @escaping () -> Void) -> some View {
        HStack {
            Text(title)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            Button {
                add()
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                    Text(addLabel)
                }
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        }
    }

    private func removeRowButton(_ palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "xmark.circle.fill")
                .font(.system(size: 20))
                .foregroundStyle(palette.danger)
                .frame(width: 30, height: 30)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("删除")
    }

    // MARK: - 数据

    @MainActor
    private func load() async {
        guard let recipeId else { return }
        revision += 1
        let token = revision
        loading = true
        loadFailed = false
        let encoded = recipeId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? recipeId
        do {
            let r: KitchenRecipeDetail = try await env.api.get("/kitchen/recipe/\(encoded)")
            guard token == revision else { return }
            loadedRecipe = r
            name = r.name
            coverImage = r.coverImage ?? ""
            cuisine = (r.cuisine?.isEmpty == false) ? (r.cuisine ?? "OTHER") : "OTHER"
            category = (r.category?.isEmpty == false) ? (r.category ?? "HOT") : "HOT"
            flavor = r.flavor ?? ""
            summary = r.description ?? ""
            ingredients = r.ingredientList
            equipment = r.equipmentList
            steps = r.stepList
            loading = false
        } catch {
            guard token == revision else { return }
            loading = false
            loadFailed = true
        }
    }

    @MainActor
    private func onSave() async {
        guard !busy, !loading, !loadFailed, env.session.isLoggedIn else { return }
        if isEdit {
            guard let loadedRecipe, loadedRecipe.canEdit(viewer: env.session.user?.id, owner: env.session.isOwner) else { return }
        }
        guard !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            env.showMobileToast("请填写菜名", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        let filteredIngredients = ingredients.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let filteredEquipment = equipment.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let filteredSteps = steps.filter {
            !$0.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !$0.image_url.isEmpty || !$0.video_url.isEmpty
        }
        let payload = KitchenRecipeSaveRequest(
            name: name,
            coverImage: coverImage,
            cuisine: cuisine,
            category: category,
            flavor: flavor,
            description: summary,
            ingredients: kitchenEncodeJSONArray(filteredIngredients),
            equipment: kitchenEncodeJSONArray(filteredEquipment),
            steps: kitchenEncodeJSONArray(filteredSteps)
        )
        do {
            if let recipeId {
                let encoded = recipeId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? recipeId
                try await env.api.putVoid("/kitchen/recipe/\(encoded)", body: payload)
            } else {
                try await env.api.postVoid("/kitchen/recipe", body: payload)
            }
            env.showMobileToast("已保存", style: .success)
            if !kitchenPopToHome(env: env) {
                dismiss()
            }
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func uploadCover(_ item: PhotosPickerItem) async {
        guard !coverUploading else { return }
        coverUploading = true
        defer { coverUploading = false }
        do {
            guard let data = try await item.loadTransferable(type: Data.self), !data.isEmpty else {
                env.showMobileToast("图片读取失败", style: .error)
                return
            }
            let file = MultipartFile(field: "file", filename: "cover.jpg", mimeType: "image/jpeg", data: data)
            let response: KitchenUploadResponse = try await env.api.upload("/file/upload", files: [file])
            guard let url = response.url, !url.isEmpty else {
                env.showMobileToast("上传失败", style: .error)
                return
            }
            coverImage = url
            env.showMobileToast("封面上传成功", style: .success)
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func uploadStepFile(url: URL, index: Int, field: String) async {
        let key = "\(index):\(field)"
        guard uploadingMediaKey == nil else { return }
        uploadingMediaKey = key
        defer { uploadingMediaKey = nil }
        let scoped = url.startAccessingSecurityScopedResource()
        defer {
            if scoped { url.stopAccessingSecurityScopedResource() }
        }
        do {
            let data = try Data(contentsOf: url)
            guard !data.isEmpty else {
                env.showMobileToast("文件读取失败", style: .error)
                return
            }
            let filename = url.lastPathComponent.isEmpty ? (field == "image_url" ? "step.jpg" : "step.mp4") : url.lastPathComponent
            let file = MultipartFile(field: "file", filename: filename, mimeType: kitchenMimeType(filename), data: data)
            let response: KitchenUploadResponse = try await env.api.upload("/file/upload", files: [file])
            guard let uploaded = response.url, !uploaded.isEmpty else {
                env.showMobileToast("上传失败", style: .error)
                return
            }
            guard steps.indices.contains(index) else { return }
            if field == "image_url" {
                steps[index].image_url = uploaded
            } else {
                steps[index].video_url = uploaded
            }
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 样式与 MIME

private func kitchenMimeType(_ filename: String) -> String {
    switch (filename as NSString).pathExtension.lowercased() {
    case "jpg", "jpeg": return "image/jpeg"
    case "png": return "image/png"
    case "gif": return "image/gif"
    case "webp": return "image/webp"
    case "heic": return "image/heic"
    case "heif": return "image/heif"
    case "mp4": return "video/mp4"
    case "mov": return "video/quicktime"
    case "m4v": return "video/x-m4v"
    case "avi": return "video/x-msvideo"
    case "mkv": return "video/x-matroska"
    default: return "application/octet-stream"
    }
}

private extension View {
    func kitchenEditorSection(_ palette: ThemePalette) -> some View {
        self
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .shadow(color: palette.isWarm ? WarmPaper.softShadow(palette) : Color.black.opacity(0.04), radius: 8, x: 0, y: 4)
    }

    func kitchenEditorInput(_ palette: ThemePalette) -> some View {
        self
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}
