import SwiftUI

/// 菜谱详情、计时与分步跟做。
/// 对应 Web `RecipeDetail.vue`。
struct KitchenRecipeDetailView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let recipeId: String

    @State private var recipe: KitchenRecipeDetail?
    @State private var loading = true
    @State private var loadFailed = false
    @State private var deleting = false
    @State private var showDeleteConfirm = false
    @State private var didLoad = false
    @State private var revision = 0
    @State private var guide: KitchenGuideStart?
    @Environment(\.scenePhase) private var phase
    @State private var saved: CookingState?
    @State private var history: KitchenCookingHistory?
    @State private var restarting = false

    private var palette: ThemePalette { env.theme.palette }
    private var isCompact: Bool { env.layout.size.width <= 700 }
    private var isLoggedIn: Bool { env.session.isLoggedIn }

    private var ingredients: [KitchenRecipeIngredient] { recipe?.ingredientList ?? [] }
    private var equipment: [KitchenRecipeEquipment] { recipe?.equipmentList ?? [] }
    private var steps: [KitchenRecipeStep] { recipe?.stepList.filter(\.hasContent) ?? [] }

    private var canEdit: Bool {
        guard isLoggedIn, let recipe else { return false }
        return recipe.canEdit(viewer: env.session.user?.id, owner: env.session.isOwner)
    }

    private var timerText: String? {
        guard let recipe else { return nil }
        let lines = ([recipe.name] + steps.map { $0.content }).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        return lines.isEmpty ? nil : lines.joined(separator: "\n")
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if loading && recipe == nil {
                    LoadingBlock()
                        .padding(.top, 30)
                } else if let recipe {
                    headerCard(recipe, palette: palette)
                        TouchBindButton(kind: "RECIPE", id: recipeId)
                        .padding(.top, isCompact ? 14 : 20)
                    if !steps.isEmpty {
                        HStack {
                            Button { guide = KitchenGuideStart(index: saved?.step ?? 0, restored: saved) } label: {
                                Label(saved.map { "继续做菜 · 第\($0.step + 1)步" } ?? "开始做菜", systemImage: "play.fill")
                                    .frame(maxWidth: .infinity, minHeight: 36)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                            if saved != nil {
                                Button("从头开始") { restarting = true }.frame(minHeight: 44)
                                    .confirmationDialog("清空已勾选的备料和本次计时？", isPresented: $restarting, titleVisibility: .visible) {
                                        Button("从头开始", role: .destructive) {
                                            persist(CookingState(step: -1))
                                            guide = KitchenGuideStart(index: 0)
                                        }
                                    }
                            }
                        }
                        .padding(.top, 14)
                    }
                    if isLoggedIn {
                        KitchenTimerView(recipe: timerText)
                            .padding(.top, 16)
                    }
                    sections(recipe, palette: palette)
                        .padding(.top, 16)
                } else if !loading {
                    VStack(spacing: 10) {
                        if loadFailed {
                            ErrorBanner(message: "加载失败") {
                                Task { await load() }
                            }
                            .padding(.top, 14)
                        }
                        EmptyStateView(icon: "fork.knife", title: "菜谱不存在")
                    }
                }
            }
            .padding(.horizontal, isCompact ? 14 : 24)
            .padding(.bottom, 34)
            .frame(maxWidth: 1120)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("菜谱详情")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            let fromTag = env.router.pendingTaggedRecipe == recipeId
            let generation = env.session.sessionGeneration
            if fromTag { env.router.pendingTaggedRecipe = nil }
            await load()
            if fromTag, !Task.isCancelled, env.session.sessionGeneration == generation,
               guide == nil, !steps.isEmpty, env.session.isLoggedIn {
                guide = KitchenGuideStart(index: saved?.step ?? 0, restored: saved, readOnStart: true)
            }
        }
        .refreshable {
            await load()
        }
        .onChange(of: phase) { _, value in
            if value == .active, guide == nil { Task { await refreshProgress() } }
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in
            guide = nil
            history = nil
            saved = nil
            recipe = nil
            Task { await load() }
        }
        .fullScreenCover(item: $guide) { start in
            if let recipe, !steps.isEmpty {
                KitchenRecipeFollow(recipeId: recipe.id, scope: KitchenDishTasks.scope(env), name: recipe.name, steps: steps, ingredients: ingredients, equipment: equipment, start: start, onSave: persist)
                    .onAppear { history?.registerTimer() }
            }
        }
        .confirmationDialog("确定删除这道菜谱吗？", isPresented: $showDeleteConfirm, titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                Task { await deleteRecipe() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 顶部信息

    private func headerCard(_ recipe: KitchenRecipeDetail, palette: ThemePalette) -> some View {
        Group {
            if isCompact {
                VStack(alignment: .leading, spacing: 14) {
                    coverView(recipe, palette: palette)
                        .frame(maxWidth: .infinity)
                        .frame(height: 200)
                    infoView(recipe, palette: palette)
                }
            } else {
                HStack(alignment: .top, spacing: 24) {
                    coverView(recipe, palette: palette)
                        .frame(width: 280, height: 220)
                    infoView(recipe, palette: palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
        .padding(isCompact ? 14 : 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 10, x: 0, y: 6)
    }

    private func coverView(_ recipe: KitchenRecipeDetail, palette: ThemePalette) -> some View {
        Group {
            if let cover = recipe.coverImage, !cover.isEmpty {
                RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
            } else {
                ZStack {
                    palette.backgroundSecondary.opacity(0.45)
                    Image(systemName: "fork.knife")
                        .font(.system(size: 58))
                        .foregroundStyle(palette.brand.opacity(0.42))
                }
            }
        }
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func infoView(_ recipe: KitchenRecipeDetail, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(recipe.name)
                .font(.system(size: isCompact ? 24 : 28, weight: .semibold))
                .foregroundStyle(palette.text)
                .fixedSize(horizontal: false, vertical: true)
            CinemaAudienceFlowLayout(spacing: 16) {
                metaItem("菜系:", KitchenDict.cuisine(recipe.cuisine), palette: palette)
                metaItem("类别:", KitchenDict.category(recipe.category), palette: palette)
                if let flavor = recipe.flavor, !flavor.isEmpty {
                    metaItem("风味:", KitchenDict.flavor(flavor), palette: palette)
                }
            }
            if let description = recipe.description, !description.isEmpty {
                Text(description)
                    .font(.system(size: 14))
                    .lineSpacing(5)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let author = recipe.authorName, !author.isEmpty {
                HStack(spacing: 5) {
                    Image(systemName: "person")
                        .font(.system(size: 12))
                    Text("作者: \(author)")
                        .font(.system(size: 13))
                }
                .foregroundStyle(palette.textSecondary)
            }
            if canEdit {
                CinemaAudienceFlowLayout(spacing: 8) {
                    Button {
                        didLoad = false
                        kitchenPush(env: env, route: .kitchenRecipeEdit(String(recipe.id)))
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "pencil")
                            Text("编辑")
                        }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    Button {
                        showDeleteConfirm = true
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "trash")
                            Text(deleting ? "删除中…" : "删除")
                        }
                        .foregroundStyle(palette.danger)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(deleting)
                }
                .padding(.top, 2)
            }
        }
    }

    private func metaItem(_ label: String, _ value: String, palette: ThemePalette) -> some View {
        HStack(spacing: 3) {
            Text(label)
                .foregroundStyle(palette.textSecondary)
            Text(value.isEmpty ? "—" : value)
                .foregroundStyle(palette.textSecondary)
        }
        .font(.system(size: 14))
    }

    // MARK: - 用料 / 厨具 / 步骤

    @ViewBuilder
    private func sections(_ recipe: KitchenRecipeDetail, palette: ThemePalette) -> some View {
        let hasInfoBlocks = !ingredients.isEmpty || !equipment.isEmpty
        if env.layout.isWide && hasInfoBlocks {
            HStack(alignment: .top, spacing: 24) {
                VStack(alignment: .leading, spacing: 0) {
                    if !ingredients.isEmpty {
                        ingredientsBlock(palette)
                    }
                    if !equipment.isEmpty {
                        equipmentBlock(palette)
                    }
                }
                .frame(width: min(320, env.layout.size.width * 0.3), alignment: .leading)
                if !steps.isEmpty {
                    stepsBlock(palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 0) {
                if !ingredients.isEmpty {
                    ingredientsBlock(palette)
                }
                if !equipment.isEmpty {
                    equipmentBlock(palette)
                }
                if !steps.isEmpty {
                    stepsBlock(palette)
                }
            }
        }
    }

    private func blockTitle(icon: String, title: String, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: icon)
                .font(.system(size: 16))
                .foregroundStyle(palette.text)
            Text(title)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(palette.text)
        }
        .padding(.bottom, 14)
    }

    private func glassBackground(_ palette: ThemePalette) -> some View {
        RoundedRectangle(cornerRadius: 10, style: .continuous)
            .fill(palette.isWarm ? palette.card : palette.card.opacity(0.65))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.isWarm ? palette.border : Color.white.opacity(0.15), lineWidth: 1)
            )
            .shadow(color: Color.black.opacity(0.04), radius: 4, x: 0, y: 2)
    }

    private func ingredientsBlock(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            blockTitle(icon: "fork.knife", title: "用料", palette: palette)
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: isCompact ? 140 : 180), spacing: 10)],
                spacing: 10
            ) {
                ForEach(Array(ingredients.enumerated()), id: \.offset) { _, ing in
                    HStack(spacing: 6) {
                        Text(ing.name)
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(palette.text)
                        Spacer(minLength: 4)
                        if !ing.quantity.isEmpty {
                            Text(ing.quantity + ing.unit)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(glassBackground(palette))
                }
            }
        }
        .padding(.bottom, 30)
    }

    private func equipmentBlock(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            blockTitle(icon: "frying.pan", title: "厨具", palette: palette)
            CinemaAudienceFlowLayout(spacing: 10) {
                ForEach(Array(equipment.enumerated()), id: \.offset) { _, eq in
                    HStack(spacing: 6) {
                        Image(systemName: "cpu")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Text(eq.name)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(glassBackground(palette))
                }
            }
        }
        .padding(.bottom, 30)
    }

    private func stepsBlock(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            blockTitle(icon: "list.number", title: "步骤", palette: palette)
            VStack(spacing: 16) {
                ForEach(Array(steps.enumerated()), id: \.offset) { index, step in
                    HStack(alignment: .top, spacing: 14) {
                        Text("\(index + 1)")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.brandText)
                            .frame(width: 32, height: 32)
                            .background(palette.brand, in: Circle())
                        VStack(alignment: .leading, spacing: 8) {
                            KitchenStepNotes(step: step)
                            if !step.content.isEmpty {
                                Text(step.content)
                                    .font(.system(size: 14))
                                    .lineSpacing(5)
                                    .foregroundStyle(palette.text)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            if !step.image_url.isEmpty {
                                RemoteImage(path: step.image_url, contentMode: .fill, thumbnail: false)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 220)
                                    .clipped()
                                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            if !step.video_url.isEmpty {
                                guideButton("播放视频", icon: "play.rectangle", index: index, media: step.video_url)
                            }
                            if !step.audio_url.isEmpty {
                                guideButton("播放语音", icon: "waveform", index: index, media: step.audio_url)
                            }
                            guideButton("从这一步跟做", icon: "arrow.right.circle", index: index)
                        }
                        .padding(.horizontal, 18)
                        .padding(.vertical, 14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(glassBackground(palette))
                    }
                }
            }
        }
        .padding(.bottom, 30)
    }

    private func guideButton(_ title: String, icon: String, index: Int, media: String? = nil) -> some View {
        Button { guide = KitchenGuideStart(index: index, media: media, restored: saved) } label: {
            Label(title, systemImage: icon)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.leafInk)
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 数据与操作

    @MainActor
    private func persist(_ state: CookingState) {
        history?.save(state)
        saved = history?.read(steps: steps.count, items: ingredients.count + equipment.count)
    }

    private func refreshProgress() async {
        guard let history, guide == nil else { return }
        saved = history.read(steps: steps.count, items: ingredients.count + equipment.count)
        await history.sync()
        if self.history === history, guide == nil {
            saved = history.read(steps: steps.count, items: ingredients.count + equipment.count)
        }
    }

    private func load() async {
        revision += 1
        let token = revision
        if recipe == nil { loading = true }
        loadFailed = false
        let encoded = recipeId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? recipeId
        do {
            let fetched: KitchenRecipeDetail = try await env.api.get("/kitchen/recipe/\(encoded)")
            guard token == revision else { return }
            recipe = fetched
            history = KitchenCookingHistory(env, recipe: fetched)
            loading = false
            await refreshProgress()
        } catch {
            guard token == revision else { return }
            if recipe == nil { loadFailed = true }
            loading = false
        }
    }

    @MainActor
    private func deleteRecipe() async {
        guard !deleting, let recipe else { return }
        deleting = true
        defer { deleting = false }
        let encoded = String(recipe.id).addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? String(recipe.id)
        do {
            try await env.api.deleteVoid("/kitchen/recipe/\(encoded)")
            env.showMobileToast("已删除", style: .success)
            if !kitchenPopToHome(env: env) {
                dismiss()
            }
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}
