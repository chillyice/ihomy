import SwiftUI
import UserNotifications

/// 厨房首页:今日推荐 + 按类别分组的菜谱网格,登录后显示计时、食材库与新建入口。
/// 对应 Web `Kitchen.vue`。
struct KitchenHomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var notificationsDenied = false
    @State private var planner = false
    @Environment(\.dynamicTypeSize) private var textSize
    @State private var groups: [KitchenRecipeGroup] = []
    @State private var recommend: [KitchenRecipeBrief] = []
    @State private var loading = true
    @State private var loadFailed = false
    @State private var didLoad = false
    @State private var revision = 0

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isLoggedIn: Bool { env.session.isLoggedIn }
    private var isEmpty: Bool { groups.isEmpty && recommend.isEmpty }

    private var columnCount: Int {
        let width = env.layout.size.width
        if width <= 600 { return 2 }
        if width <= 900 { return 3 }
        if width <= 1200 { return 4 }
        return 5
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                TimelineView(.periodic(from: .now, by: 1)) { tick in
                    let now = Int64(tick.date.timeIntervalSince1970 * 1000)
                    let tasks = KitchenDishTasks.list(KitchenDishTasks.scope(env), now: now)
                    if !tasks.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("正在烹饪 · \(tasks.count)").font(.headline)
                            if notificationsDenied {
                                Text("通知未开启，锁屏时可能收不到提醒").font(.footnote)
                            }
                            ForEach(tasks) { task in
                                Button { goDetail(task.id) } label: {
                                    HStack {
                                        Image(systemName: "timer")
                                        Text(task.label(now)).multilineTextAlignment(.leading)
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                    }
                                    .frame(minHeight: 48)
                                    .contentShape(Rectangle())
                                }
                                .foregroundStyle(palette.leafInk)
                            }
                        }
                        .padding(.top, 16)
                        .task {
                            let settings = await UNUserNotificationCenter.current().notificationSettings()
                            notificationsDenied = settings.authorizationStatus == .denied
                        }
                    }
                }
                if isLoggedIn {
                    toolbar(palette)
                    KitchenMealsView(planner: $planner)
                        .padding(.top, 8)
                    KitchenTimerView()
                        .padding(.top, 10)
                }
                if loadFailed {
                    ErrorBanner(message: "加载失败") {
                        Task { await load() }
                    }
                    .padding(.top, 16)
                }
                if loading && isEmpty {
                    LoadingBlock()
                        .padding(.top, 24)
                } else if isEmpty {
                    if !loadFailed {
                        EmptyStateView(icon: "fork.knife", title: "暂无菜谱")
                            .padding(.top, 24)
                    }
                } else {
                    if !recommend.isEmpty {
                        recommendSection(palette)
                    }
                    ForEach(groups) { group in
                        menuSection(group, palette: palette)
                    }
                }
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, isMobile ? 10 : 16)
            .padding(.bottom, 32)
            .frame(maxWidth: 1240)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("厨房")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            await load()
        }
        .refreshable {
            await load()
        }
    }

    // MARK: - 工具栏

    private func toolbar(_ palette: ThemePalette) -> some View {
        let layout = textSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 8)) : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            Button { planner = true } label: {
                kitchenAction("安排一餐", icon: "calendar", palette, highlighted: true)
            }
            Button { kitchenPush(env: env, route: .kitchenIngredients) } label: {
                kitchenAction("食材", icon: "basket", palette)
            }
            Button { kitchenPush(env: env, route: .kitchenRecipeEdit(nil)) } label: {
                kitchenAction("添加菜谱", icon: "plus", palette)
            }
        }
        .buttonStyle(.plain)
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.04), radius: 10, x: 0, y: 6)
        .padding(.top, 12)
    }

    private func kitchenAction(_ label: String, icon: String, _ palette: ThemePalette, highlighted: Bool = false) -> some View {
        let layout = isMobile ? AnyLayout(VStackLayout(spacing: 4)) : AnyLayout(HStackLayout(spacing: 6))
        return layout {
            Image(systemName: icon).accessibilityHidden(true)
            Text(label).multilineTextAlignment(.center)
        }
        .font(.subheadline.weight(.semibold))
        .frame(maxWidth: .infinity, minHeight: 46)
        .padding(.vertical, 4)
        .foregroundStyle(highlighted ? palette.leafInk : palette.text)
        .background(highlighted ? palette.leafWash : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 12))
    }

    // MARK: - 今日推荐

    private func recommendSection(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Image(systemName: "sun.max.fill")
                    .font(.system(size: 17))
                    .foregroundStyle(palette.brand)
                Text("今日推荐")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.text)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 16) {
                    ForEach(recommend) { recipe in
                        recommendCard(recipe, palette: palette)
                    }
                }
                .padding(.vertical, 2)
            }
        }
        .padding(.top, 28)
    }

    private func recommendCard(_ recipe: KitchenRecipeBrief, palette: ThemePalette) -> some View {
        Button {
            goDetail(recipe.id)
        } label: {
            VStack(spacing: 0) {
                Group {
                    if let cover = recipe.coverImage, !cover.isEmpty {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                    } else {
                        ZStack {
                            palette.backgroundSecondary.opacity(0.45)
                            Image(systemName: "fork.knife")
                                .font(.system(size: 38))
                                .foregroundStyle(palette.brand.opacity(0.45))
                        }
                    }
                }
                .frame(width: isMobile ? 150 : 220, height: 140)
                .clipped()
                Text(recipe.name)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity)
                    .background(palette.card.opacity(0.86))
            }
            .frame(width: isMobile ? 150 : 220)
            .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
            .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 8, x: 0, y: 4)
        }
        .buttonStyle(.plain)
    }

    // MARK: - 分类菜单

    private func menuSection(_ group: KitchenRecipeGroup, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 10) {
                Text(KitchenDict.category(group.category))
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 4)
                    .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                Text("\(group.items.count)")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 0)
            }
            LazyVGrid(
                columns: Array(repeating: GridItem(.flexible(minimum: 0), spacing: 14), count: columnCount),
                spacing: 16
            ) {
                ForEach(group.items) { recipe in
                    menuCard(recipe, palette: palette)
                }
            }
        }
        .padding(.top, 28)
    }

    private func cardHeight(_ recipe: KitchenRecipeBrief) -> CGFloat {
        guard recipe.coverImage?.isEmpty == false else { return 164 }
        let base: CGFloat = 260
        return base + CGFloat(Int(recipe.id % 3)) * 20
    }

    private func menuCard(_ recipe: KitchenRecipeBrief, palette: ThemePalette) -> some View {
        Button {
            goDetail(recipe.id)
        } label: {
            VStack(spacing: 0) {
                Group {
                    if let cover = recipe.coverImage, !cover.isEmpty {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                    } else {
                        ZStack {
                            palette.backgroundSecondary.opacity(0.45)
                            Image(systemName: "fork.knife")
                                .font(.system(size: 46))
                                .foregroundStyle(palette.brand.opacity(0.42))
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
                VStack(alignment: .leading, spacing: 4) {
                    Text(recipe.name)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if hasMeta(recipe) {
                        CinemaAudienceFlowLayout(spacing: 6) {
                            if let cuisine = recipe.cuisine, !cuisine.isEmpty {
                                Text(KitchenDict.cuisine(cuisine))
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textSecondary)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 1)
                                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            if let flavor = recipe.flavor, !flavor.isEmpty {
                                Text(KitchenDict.flavor(flavor))
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.warning)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 1)
                                    .background(palette.warning.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                        }
                    }
                    if let author = recipe.authorName, !author.isEmpty {
                        Text(author)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.card.opacity(palette.isWarm ? 0.86 : 0.9))
            }
            .frame(height: cardHeight(recipe))
            .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
            .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 8, x: 0, y: 4)
        }
        .buttonStyle(.plain)
    }

    private func hasMeta(_ recipe: KitchenRecipeBrief) -> Bool {
        !(recipe.cuisine ?? "").isEmpty || !(recipe.flavor ?? "").isEmpty
    }

    // MARK: - 交互与数据

    private func goDetail(_ id: Int64) {
        kitchenPush(env: env, route: .kitchenRecipeDetail(String(id)))
    }

    @MainActor
    private func load() async {
        revision += 1
        let token = revision
        if isEmpty { loading = true }
        loadFailed = false
        do {
            let data: KitchenMenuResponse = try await env.api.get("/kitchen/menu")
            guard token == revision else { return }
            groups = data.groups
            recommend = data.todayRecommend
            loading = false
        } catch {
            guard token == revision else { return }
            if isEmpty {
                loadFailed = true
            } else {
                env.showMobileToast(apiMessage(error), style: .error)
            }
            loading = false
        }
    }
}
