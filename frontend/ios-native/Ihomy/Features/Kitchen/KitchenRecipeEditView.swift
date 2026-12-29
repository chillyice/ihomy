import SwiftUI
import PhotosUI

/// 新增/编辑菜谱，按步骤记录用料、火候、计时及照片、视频和语音。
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
    @State private var steps = [KitchenRecipeStep()]

    @State private var loading = false
    @State private var saving = false
    @State private var loadFailed = false
    @State private var loadedRecipe: KitchenRecipeDetail?
    @State private var coverUploading = false
    @State private var coverItem: PhotosPickerItem?
    private struct StepTarget: Identifiable { let id: Int }
    @State private var target: StepTarget?
    @State private var removal: StepTarget?
    @State private var activeMedia: String?
    @State private var layoutOwner = UUID()
    @State private var baseline: KitchenRecipeDraft?
    @State private var confirmDiscard = false

    @State private var didLoad = false
    @State private var revision = 0

    private var palette: ThemePalette { env.theme.palette }
    private var isEdit: Bool { recipeId != nil }
    private var isCompact: Bool { env.layout.size.width <= 700 }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var busy: Bool { saving || coverUploading || target != nil }
    private var draft: KitchenRecipeDraft {
        KitchenRecipeDraft(
            name: name, coverImage: coverImage, cuisine: cuisine, category: category, flavor: flavor, description: summary,
            ingredients: ingredients.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty },
            equipment: equipment.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty },
            steps: steps.filter(\.hasContent)
        )
    }
    private var draftStatus: MobileDraftPreference.Status {
        if saving { return .saving }
        if coverUploading || (baseline != nil && baseline != draft) { return .edited }
        return .clean
    }
    private func back() {
        if !kitchenPopLast(env: env) { dismiss() }
    }
    private func cancel() {
        if draftStatus == .clean { back() }
        else if !saving { confirmDiscard = true }
    }

    private var form: some View {
        let palette = self.palette
        return ScrollView {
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
    }

    @ToolbarContentBuilder
    private func editorToolbar(_ status: MobileDraftPreference.Status) -> some ToolbarContent {
        if !isMobile && status != .clean {
            ToolbarItem(placement: .topBarLeading) {
                Button("返回") { cancel() }.disabled(saving)
            }
        }
        if !loading && !loadFailed && (!isEdit || loadedRecipe?.canEdit(viewer: env.session.user?.id, owner: env.session.isOwner) == true) {
            ToolbarItem(placement: .topBarTrailing) {
                Button("保存") { Task { await onSave() } }.disabled(busy)
            }
        }
    }

    var body: some View {
        let status = draftStatus
        form
        .navigationTitle(isEdit ? "编辑菜谱" : "添加菜谱")
        .navigationBarTitleDisplayMode(.inline)
        .preference(key: MobileDraftPreference.self, value: status)
        .navigationBarBackButtonHidden(isMobile || status != .clean)
        .toolbar { editorToolbar(status) }
        .alert("放弃本次修改？", isPresented: $confirmDiscard) {
            Button("继续编辑", role: .cancel) {}
            Button("放弃修改", role: .destructive) { back() }
        }
        .task {
            guard !didLoad else { return }
            didLoad = true
            if isEdit { await load() } else { baseline = draft }
        }
        .onAppear { env.layout.holdRecipeShell(layoutOwner) }
        .onDisappear {
            activeMedia = nil
            env.layout.releaseRecipeShell(layoutOwner)
        }
        .sheet(item: $target) { item in
            if steps.indices.contains(item.id) {
                KitchenRecipeStepTools(index: item.id, step: steps[item.id], ingredients: ingredients) { updated in
                    if steps.indices.contains(item.id) { steps[item.id] = updated }
                }
            }
        }
        .confirmationDialog("删除这一步和附加内容？", isPresented: Binding(
            get: { removal != nil }, set: { if !$0 { removal = nil } }
        ), titleVisibility: .visible, presenting: removal) { item in
            Button("删除步骤", role: .destructive) {
                activeMedia = nil
                if steps.indices.contains(item.id) { steps.remove(at: item.id) }
            }
            Button("取消", role: .cancel) {}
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

            DisclosureGroup("封面、分类和简介") {
                recipeDetails(palette)
            }
            .font(.subheadline.weight(.medium))
            .tint(palette.leafInk)
        }
        .kitchenEditorSection(palette)
    }

    private func recipeDetails(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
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
                            IhomyMenuButton("未设置") { cuisine = "" }
                            ForEach(KitchenDict.cuisines, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.cuisine(code)) { cuisine = code }
                            }
                        }
                        selectField("类别", value: KitchenDict.category(category), palette: palette) {
                            ForEach(KitchenDict.categories, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.category(code)) { category = code }
                            }
                        }
                        selectField("风味", value: KitchenDict.flavor(flavor).isEmpty ? "—" : KitchenDict.flavor(flavor), palette: palette) {
                            IhomyMenuButton("未设置") { flavor = "" }
                            ForEach(KitchenDict.flavors, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.flavor(code)) { flavor = code }
                            }
                        }
                    }
                } else {
                    HStack(alignment: .top, spacing: 12) {
                        selectField("菜系", value: KitchenDict.cuisine(cuisine).isEmpty ? "—" : KitchenDict.cuisine(cuisine), palette: palette) {
                            IhomyMenuButton("未设置") { cuisine = "" }
                            ForEach(KitchenDict.cuisines, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.cuisine(code)) { cuisine = code }
                            }
                        }
                        selectField("类别", value: KitchenDict.category(category), palette: palette) {
                            ForEach(KitchenDict.categories, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.category(code)) { category = code }
                            }
                        }
                        selectField("风味", value: KitchenDict.flavor(flavor).isEmpty ? "—" : KitchenDict.flavor(flavor), palette: palette) {
                            IhomyMenuButton("未设置") { flavor = "" }
                            ForEach(KitchenDict.flavors, id: \.self) { code in
                                IhomyMenuButton(KitchenDict.flavor(code)) { flavor = code }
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
        .padding(.top, 8)
    }

    // MARK: - 用料

    private func ingredientsSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionHeader("用料", addLabel: "添加用料", palette: palette) {
                ingredients.append(KitchenRecipeIngredient())
            }
            ForEach(ingredients.indices, id: \.self) { index in
                HStack(spacing: 8) {
                    TextField("食材名", text: $ingredients[index].name)
                        .kitchenEditorInput(palette)
                        .frame(maxWidth: .infinity)
                    TextField("用量", text: $ingredients[index].quantity)
                        .kitchenEditorInput(palette)
                        .frame(width: isMobile ? 58 : 110)
                    TextField("单位", text: $ingredients[index].unit)
                        .kitchenEditorInput(palette)
                        .frame(width: isMobile ? 50 : 78)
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

    // MARK: - 厨具

    private func equipmentSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionHeader("厨具", addLabel: "添加厨具", palette: palette) {
                equipment.append(KitchenRecipeEquipment())
            }
            ForEach(equipment.indices, id: \.self) { index in
                HStack(spacing: 8) {
                    TextField("厨具名", text: $equipment[index].name)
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
            Text("步骤").font(.headline).foregroundStyle(palette.text)
            ForEach(steps.indices, id: \.self) { index in
                if index > 0 { Divider() }
                stepEditor(index, palette)
            }
            Button {
                steps.append(KitchenRecipeStep())
            } label: {
                Label("添加步骤", systemImage: "plus").frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette))
        }
        .kitchenEditorSection(palette)
    }

    private func stepEditor(_ index: Int, _ palette: ThemePalette) -> some View {
        let step = steps[index]
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("第 \(index + 1) 步").font(.headline).foregroundStyle(palette.text)
                Spacer()
                Button {
                    if step.hasContent { removal = StepTarget(id: index) }
                    else { steps.remove(at: index) }
                } label: {
                    Image(systemName: "trash").frame(width: 44, height: 44)
                }
                .foregroundStyle(palette.textSecondary)
                .accessibilityLabel("删除第 \(index + 1) 步")
            }
            TextField("写做法或点加号录制", text: $steps[index].content, axis: .vertical)
                .lineLimit(2...8)
                .kitchenEditorInput(palette)
            KitchenStepNotes(step: step)
            if !step.image_url.isEmpty {
                RemoteImage(path: step.image_url, contentMode: .fit, thumbnail: false)
                    .frame(maxWidth: .infinity).frame(height: 170).clipped()
                removeMedia("照片", palette) { steps[index].image_url = "" }
            }
            if !step.video_url.isEmpty {
                KitchenStepPlayback(path: step.video_url, video: true, active: $activeMedia, height: 190)
                removeMedia("视频", palette) { steps[index].video_url = "" }
            }
            if !step.audio_url.isEmpty {
                KitchenStepPlayback(path: step.audio_url, video: false, active: $activeMedia)
                removeMedia("语音", palette) { steps[index].audio_url = "" }
            }
            Button {
                activeMedia = nil
                target = StepTarget(id: index)
            } label: {
                Label("添加内容", systemImage: "plus.circle.fill")
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette))
            .accessibilityLabel("第 \(index + 1) 步，录制或添加内容")
        }
    }

    private func removeMedia(_ label: String, _ palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button("移除\(label)") {
            activeMedia = nil
            action()
        }
        .foregroundStyle(palette.danger)
        .frame(minHeight: 44)
    }

    // MARK: - 底部操作

    private func footer(_ palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Button { cancel() } label: { Text("取消").frame(maxWidth: .infinity, minHeight: 34) }
            .buttonStyle(WarmGhostButtonStyle(palette: palette))
            .disabled(saving)
            Button { Task { await onSave() } } label: {
                Text(saving ? "保存中…" : "保存").frame(maxWidth: .infinity, minHeight: 34)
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
            IhomyMenu(label) {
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
            steps = r.stepList.isEmpty ? [KitchenRecipeStep()] : r.stepList
            baseline = draft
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
        let payload = draft.request
        do {
            let savedID: String?
            if let recipeId {
                let encoded = recipeId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? recipeId
                try await env.api.putVoid("/kitchen/recipe/\(encoded)", body: payload)
                savedID = recipeId
            } else {
                let saved: KitchenRecipeBrief = try await env.api.post("/kitchen/recipe", body: payload)
                savedID = saved.id > 0 ? String(saved.id) : nil
            }
            env.showMobileToast("已保存", style: .success)
            if let savedID {
                kitchenShowSavedRecipe(env: env, id: savedID)
            } else if !kitchenPopToHome(env: env) {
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
