import SwiftUI

struct FeedItem: Decodable, Identifiable {
    let type: String
    let rawId: Int64?
    let authorName: String?
    let authorAvatar: String?
    let createdAt: String?
    let title: String?
    let summary: String?
    let content: String?
    let coverImage: String?
    let images: String?
    let urls: [String]?
    // 后端为每张照片预留位置，未写说明时返回 null。按原下标保留空项，避免整页解码失败。
    private let photoDescriptions: [String?]?
    var descriptions: [String]? { photoDescriptions?.map { $0 ?? "" } }
    let count: Int?
    let mood: String?
    let status: String?
    let rewardType: String?
    let rewardPoints: Int?
    let viewCount: Int?
    let likeCount: Int?
    let commentCount: Int?

    enum CodingKeys: String, CodingKey {
        case type, authorName, authorAvatar, createdAt, title, summary, content, coverImage, images, urls, count
        case photoDescriptions = "descriptions"
        case mood, status, rewardType, rewardPoints, viewCount, likeCount, commentCount
        case rawId = "id"
    }

    var id: String { "\(type)-\(rawId ?? 0)" }

    var typeLabel: String {
        switch type {
        case "blog": return "博客"
        case "diary": return "日记"
        case "photo": return "照片"
        case "video": return "放映厅"
        case "wish": return "愿望"
        case "task": return "任务"
        case "recipe": return "菜谱"
        case "book": return "图书"
        default: return type
        }
    }

    var typeIcon: String {
        switch type {
        case "blog": return "text.book.closed"
        case "diary": return "book.closed"
        case "photo": return "photo"
        case "video": return "play.rectangle"
        case "wish": return "star.circle"
        case "task": return "checklist"
        case "recipe": return "fork.knife"
        case "book": return "books.vertical"
        default: return "sparkles"
        }
    }

    /// 列表标题:照片分组不带标题,用数量表达。
    var displayTitle: String {
        if type == "photo" {
            return "\(authorName ?? "家人") 上传了 \((count ?? urls?.count ?? 1)) 张照片"
        }
        if let title, !title.isEmpty { return title }
        if let content, !content.isEmpty { return content }
        return typeLabel
    }

    var displaySubtitle: String? {
        if type == "photo" { return nil }
        if let summary, !summary.isEmpty { return summary }
        if let content, !content.isEmpty { return content }
        return nil
    }

    var coverPath: String? {
        if let coverImage, !coverImage.isEmpty { return coverImage }
        return urls?.first
    }
}

struct HomeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var today: PlanTodayResponse?
    @State private var upcoming: [ScheduleItem] = []
    @State private var feed: [FeedItem] = []
    @State private var loading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                greeting(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && today == nil && feed.isEmpty {
                    LoadingBlock()
                } else {
                    todayCard(palette: palette)
                    upcomingCard(palette: palette)
                    feedSection(palette: palette)
                    modulesSection(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("ihomy")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: NativeRoute.notifications) {
                    Image(systemName: "bell")
                }
                .accessibilityLabel("通知")
            }
        }
        .task { await load() }
        .refreshable { await load() }
    }

    // MARK: - 问候

    private func greeting(palette: ThemePalette) -> some View {
        let user = env.session.user
        return VStack(alignment: .leading, spacing: 6) {
            Text("\(greetingText())，\(user?.displayName ?? "家人")")
                .font(.title2.weight(.bold))
                .foregroundStyle(palette.text)
            Text("\(user?.roleDisplayName ?? "成员") · 家庭空间")
                .font(.subheadline)
                .foregroundStyle(palette.textSecondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func greetingText() -> String {
        let hour = Calendar.current.component(.hour, from: Date())
        switch hour {
        case 5..<11: return "早上好"
        case 11..<13: return "中午好"
        case 13..<18: return "下午好"
        case 18..<23: return "晚上好"
        default: return "夜深了"
        }
    }

    // MARK: - 今日

    @ViewBuilder
    private func todayCard(palette: ThemePalette) -> some View {
        let plans = today?.plans ?? []
        let reminders = today?.reminders ?? []
        let events = today?.events ?? []
        let undated = today?.undated ?? []
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "今日", trailing: dateLabel())

                if plans.isEmpty && reminders.isEmpty && events.isEmpty && undated.isEmpty {
                    Text("今天没有安排,享受清闲时光。")
                        .font(.subheadline)
                        .foregroundStyle(palette.textSecondary)
                }

                if !plans.isEmpty {
                    todayGroup(title: "计划", icon: "target", palette: palette) {
                        ForEach(plans) { plan in
                            NavigationLink(value: NativeRoute.plan) {
                                todayRow(
                                    title: plan.title,
                                    meta: planMeta(plan),
                                    tint: (plan.overdue == true) ? palette.danger : palette.brand,
                                    palette: palette
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if !reminders.isEmpty {
                    todayGroup(title: "提醒", icon: "bell", palette: palette) {
                        ForEach(reminders) { reminder in
                            NavigationLink(value: NativeRoute.reminder) {
                                todayRow(
                                    title: reminder.title,
                                    meta: reminder.remindTime,
                                    tint: palette.warning,
                                    palette: palette
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if !events.isEmpty {
                    todayGroup(title: "纪念日与日程", icon: "gift", palette: palette) {
                        ForEach(events, id: \.identity) { event in
                            NavigationLink(value: NativeRoute.schedule) {
                                todayRow(
                                    title: event.label,
                                    meta: event.days > 0 ? "还有 \(event.days) 天" : (event.days == 0 ? "就是今天" : "已过 \(-event.days) 天"),
                                    tint: palette.leaf,
                                    palette: palette
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if !undated.isEmpty {
                    todayGroup(title: "待安排", icon: "tray", palette: palette) {
                        ForEach(undated) { item in
                            NavigationLink(value: NativeRoute.task) {
                                todayRow(title: item.title ?? "未命名", meta: item.planTitle, tint: palette.textSecondary, palette: palette)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    private func todayGroup<Content: View>(title: String, icon: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                Text(title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.textSecondary)
            }
            content()
        }
    }

    private func todayRow(title: String, meta: String?, tint: Color, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Circle()
                .fill(tint)
                .frame(width: 6, height: 6)
            Text(title)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 4)
            if let meta, !meta.isEmpty {
                Text(meta)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
    }

    private func planMeta(_ plan: TodayPlan) -> String? {
        if plan.overdue == true, let days = plan.overdueDays {
            return "逾期 \(days) 天"
        }
        if let total = plan.totalCount, total > 0 {
            return "\(plan.doneCount ?? 0)/\(total)"
        }
        return plan.remindTime
    }

    private func dateLabel() -> String {
        let components = Calendar.current.dateComponents([.month, .day, .weekday], from: Date())
        let weekdays = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"]
        let weekday = weekdays[((components.weekday ?? 1) - 1) % 7]
        return "\(components.month ?? 0)月\(components.day ?? 0)日 \(weekday)"
    }

    // MARK: - 近期日程

    @ViewBuilder
    private func upcomingCard(palette: ThemePalette) -> some View {
        if !upcoming.isEmpty {
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    SectionTitle(title: "近期日程")
                    ForEach(upcoming.prefix(12)) { item in
                        NavigationLink(value: NativeRoute.schedule) {
                            HStack(spacing: 10) {
                                Text(item.date ?? "—")
                                    .font(.caption.weight(.semibold).monospacedDigit())
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 78, alignment: .leading)
                                Text(item.time ?? "全天")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                                    .frame(width: 48, alignment: .leading)
                                Text(item.title ?? "未命名")
                                    .font(.subheadline)
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Spacer(minLength: 0)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: - 家人动态

    private func feedSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(title: "家人动态")
            if feed.isEmpty {
                CardBox(padding: 16) {
                    EmptyStateView(icon: "sparkles", title: "暂无动态", message: "家人分享的照片、日记、博客会出现在这里。")
                }
            } else {
                ForEach(feed) { item in
                    feedCard(item, palette: palette)
                }
            }
        }
    }

    private func feedCard(_ item: FeedItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    ZStack {
                        Circle().fill(palette.brand.opacity(0.14))
                        if let avatar = item.authorAvatar, !avatar.isEmpty {
                            RemoteImage(path: avatar, thumbnail: true)
                                .frame(width: 26, height: 26)
                                .clipShape(Circle())
                        } else {
                            Text(String((item.authorName ?? "家").prefix(1)))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                    .frame(width: 26, height: 26)
                    Text(item.authorName ?? "家人")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    TagChip(text: item.typeLabel, tint: palette.textSecondary)
                    Spacer(minLength: 4)
                    if let createdAt = item.createdAt {
                        Text(IhomyFormat.dateTime(createdAt))
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                HStack(alignment: .top, spacing: 10) {
                    if let cover = item.coverPath, !cover.isEmpty {
                        RemoteImage(path: cover, thumbnail: true)
                            .frame(width: 64, height: 64)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.displayTitle)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                        if let subtitle = item.displaySubtitle {
                            Text(subtitle)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(2)
                        }
                    }
                    Spacer(minLength: 0)
                }
                HStack(spacing: 12) {
                    if let likeCount = item.likeCount, likeCount > 0 {
                        Label("\(likeCount)", systemImage: "heart")
                    }
                    if let commentCount = item.commentCount, commentCount > 0 {
                        Label("\(commentCount)", systemImage: "bubble.right")
                    }
                    if let viewCount = item.viewCount, viewCount > 0 {
                        Label("\(viewCount)", systemImage: "eye")
                    }
                    Spacer()
                }
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
            }
        }
    }

    // MARK: - 模块入口

    private func modulesSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(ModuleCatalog.groups) { group in
                VStack(alignment: .leading, spacing: 10) {
                    SectionTitle(title: group.title)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 10)], spacing: 10) {
                        ForEach(group.modules) { module in
                            NavigationLink(value: module.route) {
                                moduleCard(module, palette: palette)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    private func moduleCard(_ module: HomeModule, palette: ThemePalette) -> some View {
        VStack(spacing: 8) {
            ZStack {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(palette.brand.opacity(0.12))
                Image(systemName: module.icon)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 40, height: 40)
            Text(module.title)
                .font(.caption.weight(.medium))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
        .padding(.vertical, 12)
        .padding(.horizontal, 6)
        .frame(maxWidth: .infinity)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 数据

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        async let todayTask: PlanTodayResponse? = try? await env.api.get("/plan/today")
        async let upcomingTask: [ScheduleItem]? = try? await env.api.get("/schedule/upcoming", query: [URLQueryItem(name: "days", value: "7")])
        async let feedTask: [FeedItem]? = try? await env.api.get("/home/feed", query: [URLQueryItem(name: "limit", value: "20")])
        let (todayResult, upcomingResult, feedResult) = await (todayTask, upcomingTask, feedTask)
        if let todayResult { today = todayResult }
        if let upcomingResult { upcoming = upcomingResult }
        if let feedResult { feed = feedResult }
        if todayResult == nil && upcomingResult == nil && feedResult == nil {
            errorText = "首页数据加载失败，下拉重试"
        }
    }
}
