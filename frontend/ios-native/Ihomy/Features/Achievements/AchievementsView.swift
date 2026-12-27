import SwiftUI

enum AchievementsTab: Hashable {
    case wall
    case ranking
}

/// 成就墙(对应 Web `views/achievements/Achievements.vue`):
/// 等级卡 + 成就图鉴(分类筛选) + 家庭成就榜,进入即结算惰性解锁并提示新成就。
struct AchievementsView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var activeTab: AchievementsTab = .wall
    @State private var filter = "ALL"
    @State private var summary = AchievementSummary.empty
    @State private var items: [AchievementItem] = []
    @State private var ranking: [AchievementRankingRow] = []
    @State private var loading = false
    @State private var loadError = false

    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .normal
    @State private var toastTask: Task<Void, Never>?
    @State private var toastQueue: [AchievementsToastItem] = []

    private var isLoggedIn: Bool { env.session.isLoggedIn }

    private var filters: [AchievementFilterOption] {
        var result: [AchievementFilterOption] = [AchievementFilterOption(value: "ALL", label: "全部")]
        for category in AchievementCatalog.categoryOrder where items.contains(where: { $0.category == category }) {
            result.append(
                AchievementFilterOption(
                    value: category,
                    label: AchievementCatalog.categoryName(category)
                )
            )
        }
        return result
    }

    private var visibleItems: [AchievementItem] {
        if filter == "ALL" { return items }
        return items.filter { $0.category == filter }
    }

    init() {}

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if !isLoggedIn {
                    AchievementsPaperCard(padding: 0, cornerRadius: 14) {
                        EmptyStateView(icon: "trophy", title: "登录后即可查看并解锁你的成就")
                    }
                } else {
                    AchievementsLevelCard(summary: summary, loading: loading)
                        .padding(.bottom, 12)

                    AchievementsHintText(text: "成就随日常使用自动解锁，进本页即结算最新进度")
                        .padding(.bottom, 12)

                    if loadError {
                        HStack(spacing: 4) {
                            Text("加载失败")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                            Button("重试") {
                                Task { await load() }
                            }
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .buttonStyle(.plain)
                        }
                        .padding(.vertical, 12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }

                    AchievementsTabBar(
                        tabs: [
                            AchievementsTabEntry(id: .wall, title: "成就图鉴"),
                            AchievementsTabEntry(id: .ranking, title: "家庭成就榜")
                        ],
                        selection: $activeTab
                    )
                    .padding(.bottom, 12)

                    switch activeTab {
                    case .wall:
                        wallContent(palette: palette)
                    case .ranking:
                        rankingContent(palette: palette)
                    }
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.vertical, 14)
            .frame(maxWidth: 1100, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("成就墙")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load() }
        .task {
            await load()
        }
        .onChange(of: isLoggedIn) { _, loggedIn in
            if loggedIn {
                Task { await load() }
            } else {
                summary = .empty
                items = []
                ranking = []
                loadError = false
            }
        }
        .achievementsToast(toastText, style: toastStyle)
        .onDisappear {
            toastTask?.cancel()
            toastTask = nil
            toastQueue.removeAll()
            toastText = nil
        }
    }

    // MARK: - 成就图鉴

    @ViewBuilder
    private func wallContent(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            AchievementsCategoryChips(options: filters, selection: $filter)
            if visibleItems.isEmpty {
                AchievementsEmptyBlock(icon: "sparkles", message: "这个分类暂无成就")
            } else {
                AchievementsWallGrid(items: visibleItems)
            }
        }
    }

    // MARK: - 家庭成就榜

    @ViewBuilder
    private func rankingContent(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            AchievementsHintText(text: "按成就分排序，同分时解锁多的在前")
            if ranking.isEmpty {
                AchievementsEmptyBlock(icon: "person.3", message: "还没有家庭成员解锁成就")
            } else {
                AchievementsRankingTable(ranking: ranking)
            }
        }
    }

    // MARK: - 数据加载

    private func load() async {
        guard isLoggedIn, !loading else { return }
        loading = true
        loadError = false
        defer { loading = false }
        do {
            let data: AchievementsOverview = try await env.api.get("/achievements")
            guard !Task.isCancelled else { return }
            if let newSummary = data.summary {
                summary = newSummary
            }
            items = data.items ?? []
            ranking = data.ranking ?? []
            notifyUnlocked(data.newlyUnlocked ?? [])
        } catch {
            loadError = true
        }
    }

    private func notifyUnlocked(_ list: [AchievementUnlocked]) {
        guard !list.isEmpty else { return }
        var toasts: [(String, MobileToastStyle)] = []
        for achievement in list.prefix(3) {
            toasts.append(("解锁成就「\(AchievementCatalog.name(for: achievement.code))」", .success))
        }
        if list.count > 3 {
            toasts.append(("另有 \(list.count - 3) 个成就一起解锁了", .success))
        }
        enqueueToasts(toasts)
    }

    // MARK: - Toast

    private func enqueueToasts(_ items: [(String, MobileToastStyle)]) {
        guard !items.isEmpty else { return }
        toastQueue.append(contentsOf: items.map { AchievementsToastItem(text: $0.0, style: $0.1) })
        guard toastTask == nil else { return }
        toastTask = Task { @MainActor in
            while !toastQueue.isEmpty {
                if Task.isCancelled { break }
                let next = toastQueue.removeFirst()
                if env.layout.isMobileLayout {
                    env.showMobileToast(next.text, style: next.style)
                    try? await Task.sleep(nanoseconds: 2_200_000_000)
                } else {
                    toastStyle = next.style
                    withAnimation(.easeOut(duration: 0.18)) { toastText = next.text }
                    try? await Task.sleep(nanoseconds: 2_200_000_000)
                    if !Task.isCancelled {
                        if toastText == next.text {
                            withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
                        }
                    }
                    try? await Task.sleep(nanoseconds: 150_000_000)
                }
            }
            toastTask = nil
        }
    }
}

private struct AchievementsToastItem {
    let text: String
    let style: MobileToastStyle
}
