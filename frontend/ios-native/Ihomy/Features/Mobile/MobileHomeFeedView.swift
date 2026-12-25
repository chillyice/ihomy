import SwiftUI

/// 手机壳首页(暖居 Web `MobileHomeFeed.vue` 的原生复刻):
/// 顶部「家庭动态」+ 布纹吸顶筛选条 + 手绘纸卡动态列表。
struct MobileHomeFeedView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [FeedItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var filter = "all"

    private struct FeedFilter: Identifiable {
        let code: String
        let title: String
        var id: String { code }
    }

    private let filters: [FeedFilter] = [
        FeedFilter(code: "all", title: "全部"),
        FeedFilter(code: "blog", title: "小窝"),
        FeedFilter(code: "diary", title: "日记"),
        FeedFilter(code: "photo", title: "照片"),
        FeedFilter(code: "video", title: "视频"),
        FeedFilter(code: "wish", title: "愿望"),
        FeedFilter(code: "task", title: "任务"),
        FeedFilter(code: "recipe", title: "菜谱"),
        FeedFilter(code: "book", title: "图书")
    ]

    private var filtered: [FeedItem] {
        filter == "all" ? items : items.filter { $0.type == filter }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                Text("家庭动态")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 16)
                    .padding(.top, 14)
                    .padding(.bottom, 8)

                Section {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                            .padding(.horizontal, 16)
                            .padding(.top, 8)
                    }
                    if loading && items.isEmpty {
                        LoadingBlock()
                    } else if filtered.isEmpty {
                        EmptyStateView(
                            icon: "sparkles",
                            title: "暂无动态",
                            message: "家人分享的照片、日记、博客会出现在这里。"
                        )
                        .padding(.horizontal, 16)
                    } else {
                        LazyVStack(spacing: 12) {
                            ForEach(filtered) { item in
                                feedCard(item, palette: palette)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.top, 8)
                        .padding(.bottom, 24)
                    }
                } header: {
                    filterBar(palette: palette)
                }
            }
        }
        .background(palette.isWarm ? AnyView(WarmPaperBackground(palette: palette)) : AnyView(palette.background.ignoresSafeArea()))
        .toolbar(.hidden, for: .navigationBar)
        .task { await load() }
        .refreshable { await load() }
    }

    // MARK: - 吸顶筛选条

    private func filterBar(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters) { entry in
                    let active = filter == entry.code
                    Button {
                        filter = entry.code
                    } label: {
                        VStack(spacing: 4) {
                            Text(entry.title)
                                .font(.system(size: 15, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.text : palette.textSecondary)
                                .frame(minHeight: 30)
                            Capsule()
                                .fill(active ? palette.leaf.opacity(0.6) : .clear)
                                .frame(width: 28, height: 2.5)
                        }
                        .padding(.horizontal, 4)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
        }
        .frame(maxWidth: .infinity)
        .warmCloth(palette)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.line)
                .frame(height: 1)
        }
    }

    // MARK: - 动态卡片

    private func feedCard(_ item: FeedItem, palette: ThemePalette) -> some View {
        let photoUrls = (item.type == "photo" ? item.urls ?? [] : []).filter { !$0.isEmpty }
        let multiPhoto = photoUrls.count > 1
        return VStack(alignment: .leading, spacing: 10) {
            header(item, palette: palette)

            if multiPhoto {
                photoStrip(photoUrls, palette: palette)
                if let title = item.title, !title.isEmpty {
                    Text(title)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                }
                if let summary = item.displaySubtitle, !summary.isEmpty {
                    Text(summary)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(3)
                }
            } else if let cover = item.coverPath, !cover.isEmpty {
                HStack(alignment: .top, spacing: 12) {
                    RemoteImage(path: cover, thumbnail: true)
                        .frame(width: 80, height: 80)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.displayTitle)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                        if let subtitle = item.displaySubtitle, !subtitle.isEmpty {
                            Text(subtitle)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(3)
                        }
                    }
                    Spacer(minLength: 0)
                }
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    Text(item.displayTitle)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                    if let subtitle = item.displaySubtitle, !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(3)
                    }
                }
            }

            if let likes = item.likeCount, likes > 0,
               let comments = item.commentCount {
                HStack(spacing: 12) {
                    Label("\(likes)", systemImage: "heart")
                    if comments > 0 {
                        Label("\(comments)", systemImage: "bubble.right")
                    }
                    Spacer()
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .warmPaintedCard(palette)
    }

    private func header(_ item: FeedItem, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            ZStack {
                Circle().fill(palette.brand.opacity(0.14))
                if let avatar = item.authorAvatar, !avatar.isEmpty {
                    RemoteImage(path: avatar, thumbnail: true)
                        .frame(width: 32, height: 32)
                        .clipShape(Circle())
                } else {
                    Text(String((item.authorName ?? "家").prefix(1)))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brand)
                }
            }
            .frame(width: 32, height: 32)
            Text(item.authorName ?? "家人")
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            TagChip(text: item.typeLabel, tint: palette.brand, wash: palette.brand.opacity(0.10))
            Spacer(minLength: 4)
            Text(Self.relativeTime(item.createdAt))
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
        }
    }

    private func photoStrip(_ urls: [String], palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(urls.prefix(9).enumerated()), id: \.offset) { _, url in
                    RemoteImage(path: url, thumbnail: true)
                        .frame(width: 220, height: 138)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
        }
    }

    // MARK: - 数据与时间

    private static let inputFormatters: [DateFormatter] = {
        let formats = ["yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"]
        return formats.map { format in
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.dateFormat = format
            return formatter
        }
    }()

    static func relativeTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        let head = String(normalized.prefix(19))
        var parsed: Date?
        for formatter in inputFormatters {
            if let date = formatter.date(from: head) {
                parsed = date
                break
            }
        }
        guard let date = parsed else { return String(raw.prefix(10)) }
        let seconds = Date().timeIntervalSince(date)
        if seconds < 60 { return "刚刚" }
        if seconds < 3600 { return "\(Int(seconds / 60)) 分钟前" }
        if seconds < 86400 { return "\(Int(seconds / 3600)) 小时前" }
        if seconds < 172800 { return "昨天" }
        let components = Calendar.current.dateComponents([.month, .day], from: date)
        return "\(components.month ?? 1)月\(components.day ?? 1)日"
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let result: [FeedItem] = try await env.api.get(
                "/home/feed",
                query: [URLQueryItem(name: "limit", value: "20")]
            )
            items = result
        } catch {
            if items.isEmpty {
                errorText = apiMessage(error)
            }
        }
    }
}
