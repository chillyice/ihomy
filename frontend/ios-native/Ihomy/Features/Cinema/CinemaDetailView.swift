import SwiftUI
import UIKit

/// 放映厅作品详情（媒体引擎）：电影显示元数据 + 播放；剧集分季分集与逐集观看状态。
/// 对应 Web `CinemaDetail.vue`；播放回调后重新拉取观看状态。
struct CinemaDetailView: View {
    @Environment(AppEnvironment.self) private var env

    let itemId: String
    let initialEpisodeId: String?

    init(itemId: String, initialEpisodeId: String? = nil) {
        self.itemId = itemId
        self.initialEpisodeId = initialEpisodeId
    }

    @State private var detail: CinemaMediaWork?
    @State private var familyVideo: CinemaVideo?
    @State private var playingVideo: CinemaVideo?
    @State private var loading = false
    @State private var loadError = false
    @State private var markingId: String?
    @State private var season: Int?
    @State private var playerItem: CinemaPlaybackItem?
    @State private var wishOpen = false
    @State private var systemShareOpen = false
    @State private var appliedInitialEpisode: String?

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isLoggedIn: Bool { env.session.isLoggedIn }

    private var currentEpisodes: [CinemaMediaWork] {
        let eps = detail?.episodes ?? []
        guard let season else { return eps }
        return eps.filter { ($0.seasonNumber ?? 0) == season }
    }

    private var resumeLabel: String {
        guard let detail else { return "播放" }
        if detail.isSeries { return "开始观看" }
        return (detail.positionTicks ?? 0) > 0 ? "继续观看" : "播放"
    }

    private var shareURL: URL? {
        AppConfig.webURL("/cinema/\(itemId)")
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if loading && detail == nil {
                    LoadingBlock()
                } else if !isLoggedIn {
                    EmptyStateView(icon: "person.crop.circle", title: "登录后可以浏览家里的放映厅")
                } else if let detail {
                    detailHead(detail)
                    if detail.isSeries {
                        episodesCard(detail)
                    }
                } else {
                    EmptyStateView(icon: "film", title: "作品不存在或已下架")
                    if loadError {
                        Button("重试") {
                            Task { await load() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette))
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: isMobile ? .infinity : 1000)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(detail?.displayName ?? "作品详情")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: itemId) {
            season = nil
            detail = nil
            familyVideo = nil
            playingVideo = nil
            appliedInitialEpisode = nil
            await load()
        }
        .onChange(of: initialEpisodeId) { _, id in
            if let detail { selectEpisode(id, in: detail) }
        }
        .refreshable { await load() }
        .sheet(isPresented: $systemShareOpen) {
            if let url = shareURL { ToolsShareSheet(items: [url]) }
        }
        .sheet(item: $playingVideo) { video in
            CinemaVideoPlayerSheet(video: video)
        }
        .sheet(item: $playerItem) { item in
            CinemaMediaPlayerView(item: item, workId: itemId) { _ in
                Task { await load() }
            }
        }
        .sheet(isPresented: $wishOpen) {
            CinemaDetailWishSheet(
                itemId: itemId,
                defaultTitle: detail?.displayName ?? "",
                sourceTitle: detail?.displayName ?? ""
            )
        }
    }

    // MARK: - 顶部信息卡

    private func detailHead(_ detail: CinemaMediaWork) -> some View {
        let palette = self.palette
        return Group {
            if isMobile {
                VStack(alignment: .leading, spacing: 24) {
                    posterBox(detail)
                    metaBlock(detail)
                }
            } else {
                HStack(alignment: .top, spacing: 24) {
                    posterBox(detail)
                    metaBlock(detail)
                }
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 12, x: 0, y: 8)
    }

    private let widePosterHeight: CGFloat = 330

    private func posterBox(_ detail: CinemaMediaWork) -> some View {
        Color(hex: 0x1C2B3A)
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .frame(width: isMobile ? nil : 220)
            .frame(maxWidth: isMobile ? .infinity : 220, maxHeight: isMobile ? 420 : widePosterHeight)
            .overlay {
                if let url = detail.imageUrl, !url.isEmpty {
                    RemoteImage(path: url, contentMode: .fill, thumbnail: false)
                } else {
                    Text("🎬").font(.system(size: 54)).opacity(0.25)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func metaBlock(_ detail: CinemaMediaWork) -> some View {
        let palette = self.palette
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(detail.displayName)
                    .font(.system(size: 22, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                if let year = detail.year {
                    Text(String(year))
                        .font(.system(size: 15))
                        .foregroundStyle(palette.textSecondary)
                }
                if detail.played == true {
                    TagChip(text: "已看", tint: palette.leafInk, wash: palette.leafWash)
                } else if detail.isSeries, let unplayed = detail.unplayedCount, unplayed > 0 {
                    TagChip(text: "\(unplayed) 集未看", tint: palette.warning, wash: palette.warning.opacity(0.12))
                }
                Spacer(minLength: 4)
                if isLoggedIn {
                    shareMenu(detail)
                }
            }
            if let original = detail.originalTitle, !original.isEmpty {
                Text(original)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            CinemaAudienceFlowLayout(spacing: 8) {
                if familyVideo?.sharedFrom == nil {
                    TouchBindButton(kind: familyVideo == nil ? "MEDIA" : "VIDEO", id: itemId)
                }
                if let video = familyVideo {
                    Text(video.mediaTypeLabel)
                    if let language = video.language, !language.isEmpty { Text(language) }
                    if let count = video.episodes, count > 0 { Text("\(count)集") }
                }
                if let rating = detail.rating, rating > 0 {
                    Text("⭐ \(cinemaFormatRating(rating))")
                }
                if let official = detail.officialRating, !official.isEmpty {
                    Text(official)
                }
                if let premiere = detail.premiereDate, !premiere.isEmpty {
                    Text(premiere)
                }
                if let runtime = detail.runtimeText {
                    Text(runtime)
                }
                if detail.isSeries, let seasons = detail.seasonCount, seasons > 0 {
                    Text("\(seasons)季")
                }
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)

            if let genres = detail.genres, !genres.isEmpty {
                CinemaAudienceFlowLayout(spacing: 6) {
                    ForEach(genres, id: \.self) { genre in
                        Text("#\(genre)")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 3)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    }
                }
            }

            VStack(alignment: .leading, spacing: 3) {
                if let countries = detail.countries, !countries.isEmpty {
                    Text("地区：\(countries.joined(separator: " / "))")
                }
                if let studios = detail.studios, !studios.isEmpty {
                    Text("出品：\(studios.joined(separator: " / "))")
                }
                if let directors = detail.directors, !directors.isEmpty {
                    Text("导演：\(directors.joined(separator: " / "))")
                }
                if let actors = detail.actors, !actors.isEmpty {
                    let names = actors.map { $0.displayText }.filter { !$0.isEmpty }
                    if !names.isEmpty {
                        Text("主演：\(names.joined(separator: " / "))")
                    }
                }
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .fixedSize(horizontal: false, vertical: true)

            if let overview = detail.overview, !overview.isEmpty {
                Text(overview)
                    .font(.system(size: 13))
                    .lineSpacing(4)
                    .foregroundStyle(palette.text.opacity(0.9))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 2)
            }

            // Web 的操作行靠海报下沿。内容超出海报高度时保持全文可读。
            if !isMobile { Spacer(minLength: 0) }
            CinemaAudienceFlowLayout(spacing: 8) {
                Button {
                    if let video = familyVideo {
                        playingVideo = video
                    } else if let target = primaryTarget() {
                        openPlayer(target)
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "play.fill")
                        Text(resumeLabel)
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(primaryTargetMissing)

                if familyVideo == nil {
                    Button {
                        Task { await togglePlayed(primaryTarget(), played: detail.played != true) }
                    } label: {
                        Text(detail.played == true ? "取消看过" : "标记看过")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                    .disabled(markingId != nil || primaryTargetMissing)
                }

                if isLoggedIn && familyVideo == nil {
                    Button {
                        wishOpen = true
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "star")
                            Text("想看")
                        }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
            }
            .padding(.top, 4)
        }
        .frame(maxWidth: .infinity, minHeight: isMobile ? nil : widePosterHeight, alignment: .leading)
    }

    private var primaryTargetMissing: Bool {
        guard let detail else { return true }
        if detail.isSeries {
            let eps = detail.episodes ?? []
            if eps.isEmpty { return false }
        }
        return false
    }

    private func shareMenu(_ detail: CinemaMediaWork) -> some View {
        let palette = self.palette
        return IhomyMenu("分享") {
            if env.session.isLoggedIn {
                IhomyMenuButton {
                    ChatShareDraft.prepare(
                        ChatObjectItem(objType: "VIDEO", objId: itemId, title: detail.displayName,
                                       sub: detail.year.map(String.init) ?? "", url: "/cinema/\(itemId)",
                                       cover: detail.imageUrl ?? "", kindLabel: "放映厅"),
                        env: env
                    )
                } label: {
                    Label("分享到聊天", systemImage: "bubble.left.and.bubble.right")
                }
            }
            IhomyMenuButton {
                UIPasteboard.general.string = shareURL?.absoluteString ?? ""
                env.showMobileToast("分享链接已复制", style: .success)
            } label: {
                Label("复制分享链接", systemImage: "link")
            }
            if shareURL != nil {
                IhomyMenuButton("系统分享", systemImage: "square.and.arrow.up") { systemShareOpen = true }
            }
        } label: {
            Image(systemName: "bubble.left.and.bubble.right")
                .font(.system(size: 15))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 32, height: 32)
                .background(palette.backgroundSecondary.opacity(0.6), in: Circle())
        }
        .accessibilityLabel("分享")
    }

    // MARK: - 分集列表

    private func episodesCard(_ detail: CinemaMediaWork) -> some View {
        let palette = self.palette
        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Text("分集")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                if let seasons = detail.seasons, !seasons.isEmpty {
                    IhomyMenu("选择季") {
                        ForEach(seasons) { item in
                            IhomyMenuButton {
                                season = item.seasonNumber
                            } label: {
                                if season == item.seasonNumber {
                                    Label(seasonLabel(item), systemImage: "checkmark")
                                } else {
                                    Text(seasonLabel(item))
                                }
                            }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(currentSeasonLabel(detail))
                                .lineLimit(1)
                            Image(systemName: "chevron.up.chevron.down")
                                .font(.system(size: 9, weight: .semibold))
                        }
                        .font(.system(size: 12))
                        .foregroundStyle(palette.text)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                    }
                }
            }
            if currentEpisodes.isEmpty {
                EmptyStateView(icon: "list.bullet.rectangle", title: "这部剧还没有分集")
            } else {
                VStack(spacing: 8) {
                    ForEach(currentEpisodes) { episode in
                        episodeRow(episode, seriesName: detail.name ?? "放映厅")
                    }
                }
            }
        }
        .padding(isMobile ? 12 : 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func seasonLabel(_ item: CinemaSeason) -> String {
        let name = item.name?.isEmpty == false ? item.name! : "第 \(item.seasonNumber ?? 0) 季"
        if let unplayed = item.unplayedCount, unplayed > 0 {
            return "\(name) · \(unplayed) 集未看"
        }
        return name
    }

    private func currentSeasonLabel(_ detail: CinemaMediaWork) -> String {
        if let seasons = detail.seasons, let hit = seasons.first(where: { $0.seasonNumber == season }) {
            return seasonLabel(hit)
        }
        return "选择季度"
    }

    private func episodeRow(_ episode: CinemaMediaWork, seriesName: String) -> some View {
        let palette = self.palette
        let progress = episode.progressPercent
        return HStack(alignment: .top, spacing: 10) {
            Button {
                openPlayer(episode)
            } label: {
                ZStack(alignment: .bottomLeading) {
                    if let url = episode.imageUrl, !url.isEmpty {
                        RemoteImage(path: url, contentMode: .fill, thumbnail: false)
                            .frame(width: isMobile ? 96 : 120, height: isMobile ? 56 : 68)
                            .clipped()
                    } else {
                        ZStack {
                            palette.backgroundSecondary
                            Text("▶")
                                .font(.system(size: 18))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .frame(width: isMobile ? 96 : 120, height: isMobile ? 56 : 68)
                    }
                    if progress > 0 {
                        GeometryReader { proxy in
                            ZStack(alignment: .leading) {
                                Color.black.opacity(0.3)
                                palette.accent.frame(width: max(2, proxy.size.width * CGFloat(progress / 100.0)))
                            }
                        }
                        .frame(width: isMobile ? 96 : 120, height: 3)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 5) {
                    Text(episode.episodeOnlyCode)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.brand)
                    Text(episode.displayName)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                    if episode.played == true {
                        TagChip(text: "已看", tint: palette.leafInk, wash: palette.leafWash)
                    }
                }
                HStack(spacing: 8) {
                    if let runtime = episode.runtimeText {
                        Text(runtime)
                    }
                    if progress > 0 {
                        Text("已看 \(Int(progress.rounded()))%")
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                if let overview = episode.overview, !overview.isEmpty {
                    Text(overview)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 8) {
                    Button("播放") {
                        openPlayer(episode)
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    Button(episode.played == true ? "取消看过" : "标记看过") {
                        Task { await togglePlayed(episode, played: episode.played != true, seriesName: seriesName) }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(markingId != nil)
                }
                .padding(.top, 2)
            }
            Spacer(minLength: 0)
        }
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            (episode.played == true ? palette.backgroundSecondary.opacity(0.35) : palette.card),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 逻辑

    private func primaryTarget() -> CinemaMediaWork? {
        guard let detail else { return nil }
        if !detail.isSeries { return detail }
        let eps = detail.episodes ?? []
        if let target = eps.first(where: { $0.played != true }) ?? eps.first {
            return target
        }
        return detail
    }

    private func openPlayer(_ item: CinemaMediaWork) {
        guard !item.id.isEmpty else { return }
        let override = item.seriesName?.isEmpty == false ? item.seriesName : detail?.name
        playerItem = CinemaPlaybackItem(work: item, seriesNameOverride: detail?.isSeries == true ? override : nil)
    }

    @MainActor
    private func selectEpisode(_ episodeId: String?, in work: CinemaMediaWork) {
        appliedInitialEpisode = initialEpisodeId
        guard let episodeId, !episodeId.isEmpty else { return }
        if let hit = work.episodes?.first(where: { $0.id == episodeId }) {
            season = hit.seasonNumber
        }
    }

    @MainActor
    private func load() async {
        guard isLoggedIn else { return }
        loading = true
        loadError = false
        defer { loading = false }
        do {
            guard let source = CinemaItemSource(itemId) else {
                detail = nil
                familyVideo = nil
                return
            }
            switch source {
            case .video(let id):
                let list: [CinemaVideo] = try await env.api.get("/video/list")
                guard !Task.isCancelled else { return }
                let match = list.first { $0.id == id }
                familyVideo = match
                detail = match.map { CinemaMediaWork(video: $0) }
                return
            case .media:
                familyVideo = nil
            }
            let work: CinemaMediaWork = try await env.api.get("/media/works/\(itemId)")
            guard !Task.isCancelled else { return }
            detail = work
            // 继续观看 `?ep=` 深链:定位到该集所在季度。
            if initialEpisodeId != appliedInitialEpisode {
                selectEpisode(initialEpisodeId, in: work)
            }
            if season == nil {
                if let hit = work.seasons?.first?.seasonNumber {
                    season = hit
                } else if let firstEp = work.episodes?.first {
                    season = firstEp.seasonNumber
                }
            } else if let current = season, !(work.seasons ?? []).contains(where: { $0.seasonNumber == current }),
                      let episodes = work.episodes, !episodes.contains(where: { $0.seasonNumber == current }) {
                season = work.seasons?.first?.seasonNumber ?? work.episodes?.first?.seasonNumber
            }
        } catch {
            guard !Task.isCancelled else { return }
            familyVideo = nil
            detail = nil
            loadError = true
        }
    }

    @MainActor
    private func togglePlayed(_ item: CinemaMediaWork?, played: Bool, seriesName: String? = nil) async {
        guard let item, !item.id.isEmpty else { return }
        markingId = item.id
        defer { markingId = nil }
        do {
            let body = CinemaPlayedRequest(played: played)
            let _: EmptyData = try await env.api.post("/media/works/\(item.id)/played", body: body)
            env.showMobileToast(played ? "已标记看过" : "已取消看过", style: .success)
            await load()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 加入愿望单弹窗

/// 「想看」：对应 Web `AddToWishDialog.vue`（来源 = 媒体引擎条目，默认分类「影视」）。
private struct CinemaDetailWishSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let itemId: String
    let defaultTitle: String
    let sourceTitle: String

    @State private var title = ""
    @State private var reason = ""
    @State private var categories: [String] = ["影视"]
    @State private var categoryInput = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var hydrated = false

    private var palette: ThemePalette { env.theme.palette }
    private let categoryOptions = ["生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他"]

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text("加入愿望单")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 20)
            .padding(.top, 16)
            .padding(.bottom, 12)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("来源")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        HStack(spacing: 8) {
                            TagChip(text: "影视", tint: palette.brand, wash: palette.brand.opacity(0.10))
                            Text(sourceTitle)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("名称")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        TextField("愿望名称", text: $title)
                            .cinemaInputStyle(palette)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("备注")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        TextEditor(text: $reason)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 72)
                            .padding(8)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("分类")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        if !categories.isEmpty {
                            CinemaAudienceFlowLayout(spacing: 6) {
                                ForEach(categories, id: \.self) { category in
                                    Button {
                                        categories.removeAll { $0 == category }
                                    } label: {
                                        HStack(spacing: 4) {
                                            Text(category)
                                            Image(systemName: "xmark").font(.system(size: 8, weight: .bold))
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
                        CinemaAudienceFlowLayout(spacing: 6) {
                            ForEach(categoryOptions, id: \.self) { option in
                                let on = categories.contains(option)
                                Button {
                                    if on {
                                        categories.removeAll { $0 == option }
                                    } else {
                                        categories.append(option)
                                    }
                                } label: {
                                    Text(option)
                                        .font(.system(size: 12))
                                        .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                                        .padding(.horizontal, 9)
                                        .padding(.vertical, 5)
                                        .background(
                                            (on ? palette.brand : palette.backgroundSecondary.opacity(0.6)),
                                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        )
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        HStack(spacing: 8) {
                            TextField("选择或输入分类", text: $categoryInput)
                                .cinemaInputStyle(palette)
                            Button("添加") {
                                let value = categoryInput.trimmingCharacters(in: .whitespacesAndNewlines)
                                guard !value.isEmpty else { return }
                                if !categories.contains(value) { categories.append(value) }
                                categoryInput = ""
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "保存中…" : "保存") {
                    Task { await save() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(saving)
                .opacity(saving ? 0.6 : 1)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
        .background(palette.card.ignoresSafeArea())
        .task {
            guard !hydrated else { return }
            hydrated = true
            title = defaultTitle
        }
    }

    @MainActor
    private func save() async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            errorText = "请输入愿望名称"
            env.showMobileToast("请输入愿望名称", style: .warning)
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let body = CinemaWishSaveRequest(
                title: trimmed,
                reason: reason.trimmingCharacters(in: .whitespacesAndNewlines).nilIfBlank,
                category: categories.joined(separator: ","),
                sourceType: "CINEMA",
                sourceId: itemId,
                sourceTitle: sourceTitle.nilIfBlank
            )
            let _: EmptyData = try await env.api.post("/wish", body: body)
            env.showMobileToast("已加入愿望单", style: .success)
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
