import SwiftUI

// MARK: - 放映厅卡片与列表行

private extension View {
    func cinemaCardSurface(_ palette: ThemePalette) -> some View {
        self
            .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}

private func cinemaImageThumbnail(_ path: String) -> Bool {
    !(path.hasPrefix("http://") || path.hasPrefix("https://"))
}

// MARK: - 媒体库：继续观看卡片

struct CinemaResumeCard: View {
    @Environment(AppEnvironment.self) private var env
    let item: CinemaMediaWork
    var onTap: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        let progress = item.progressPercent
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottomLeading) {
                    if let imageUrl = item.imageUrl, !imageUrl.isEmpty {
                        RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: cinemaImageThumbnail(imageUrl))
                            .frame(width: 160, height: 96)
                            .clipped()
                    } else {
                        ZStack {
                            palette.backgroundSecondary
                            Text("🎬").font(.system(size: 26))
                        }
                        .frame(width: 160, height: 96)
                    }
                    if progress > 0 {
                        GeometryReader { proxy in
                            ZStack(alignment: .leading) {
                                Color.black.opacity(0.35)
                                palette.accent.frame(width: max(3, proxy.size.width * CGFloat(progress / 100.0)))
                            }
                        }
                        .frame(width: 160, height: 4)
                    }
                }
                .frame(width: 160, height: 96)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )

                Text(item.seriesName?.isEmpty == false ? item.seriesName! : item.displayName)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .frame(width: 160, alignment: .leading)
                HStack(spacing: 4) {
                    if item.seriesName?.isEmpty == false {
                        Text(item.episodeCode)
                    }
                    if progress > 0 {
                        Text("已看 \(Int(progress.rounded()))%")
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                .frame(width: 160, alignment: .leading)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 媒体库：海报卡片

struct CinemaMediaCard: View {
    @Environment(AppEnvironment.self) private var env
    let work: CinemaMediaWork

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        let progress = work.progressPercent
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topLeading) {
                if let imageUrl = work.imageUrl, !imageUrl.isEmpty {
                    RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: cinemaImageThumbnail(imageUrl))
                        .frame(maxWidth: .infinity)
                        .aspectRatio(2.0 / 3.0, contentMode: .fit)
                        .clipped()
                } else {
                    ZStack {
                        palette.backgroundSecondary
                        Text("🎬").font(.system(size: 34))
                    }
                    .frame(maxWidth: .infinity)
                    .aspectRatio(2.0 / 3.0, contentMode: .fit)
                }
                HStack {
                    Text(work.isSeries ? "剧集" : "电影")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(work.isSeries ? palette.leafInk : palette.brandText)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(work.isSeries ? palette.leafWash : palette.brand, in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                    Spacer(minLength: 0)
                    if work.isSeries, let unplayed = work.unplayedCount, unplayed > 0 {
                        Text("\(unplayed)")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 3)
                            .background(palette.danger, in: Capsule())
                    } else if work.played == true {
                        Text("✓")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.brandText)
                            .frame(width: 20, height: 20)
                            .background(palette.green, in: Circle())
                    }
                }
                .padding(8)
            }
            .overlay(alignment: .bottomLeading) {
                if progress > 0 {
                    GeometryReader { proxy in
                        ZStack(alignment: .leading) {
                            Color.black.opacity(0.25)
                            palette.accent.frame(width: max(2, proxy.size.width * CGFloat(progress / 100.0)))
                        }
                    }
                    .frame(height: 4)
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(work.displayName)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                HStack(spacing: 6) {
                    if let year = work.year {
                        Text(String(year))
                    }
                    if let rating = work.rating, rating > 0 {
                        Text("⭐ \(cinemaFormatRating(rating))")
                    }
                    if let seasons = work.seasonCount, seasons > 0, work.isSeries {
                        Text("\(seasons)季")
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                if let genres = work.genres, !genres.isEmpty {
                    Text(genres.prefix(3).joined(separator: " · "))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card)
        }
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.06), radius: 12, x: 0, y: 8)
    }
}

func cinemaFormatRating(_ value: Double) -> String {
    if value == value.rounded() { return String(format: "%.0f", value) }
    return String(format: "%.1f", value)
}

// MARK: - 视频库：网格卡片

struct CinemaVideoCard: View {
    @Environment(AppEnvironment.self) private var env
    let video: CinemaVideo
    let selectMode: Bool
    let selected: Bool
    let showActions: Bool
    var onTap: () -> Void
    var onLongPress: () -> Void
    var onShare: () -> Void
    var onEdit: () -> Void
    var onDelete: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topLeading) {
                if let poster = video.poster, !poster.isEmpty {
                    RemoteImage(path: poster, contentMode: .fill, thumbnail: cinemaImageThumbnail(poster))
                        .frame(maxWidth: .infinity)
                        .aspectRatio(16.0 / 9.0, contentMode: .fit)
                        .clipped()
                } else {
                    ZStack {
                        palette.backgroundSecondary
                        Text("🎬").font(.system(size: 32))
                    }
                    .frame(maxWidth: .infinity)
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                }
                if !selectMode {
                    VStack {
                        Spacer()
                        HStack {
                            Spacer()
                            Text("▶ 播放")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(Color.black.opacity(0.55), in: Capsule())
                        }
                    }
                    .padding(8)
                }
                VStack(alignment: .leading, spacing: 4) {
                    if let shared = video.sharedFrom, !selectMode {
                        Text(shared.displayText)
                            .font(.system(size: 10, weight: .medium))
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 3)
                            .background(palette.brand.opacity(0.88), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                    }
                    if let deviceName = video.sourceDeviceName, !deviceName.isEmpty, !selectMode {
                        HStack(spacing: 4) {
                            Circle()
                                .fill(syncDotColor(video.syncStatus))
                                .frame(width: 6, height: 6)
                            Text(deviceName)
                                .font(.system(size: 10))
                                .foregroundStyle(.white)
                                .lineLimit(1)
                        }
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(Color.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                    }
                }
                .padding(8)
                if selectMode {
                    ZStack {
                        Circle()
                            .fill(selected ? palette.brand : Color.black.opacity(0.35))
                            .frame(width: 24, height: 24)
                        Circle()
                            .strokeBorder(selected ? palette.brand : Color.white.opacity(0.85), lineWidth: 1.5)
                            .frame(width: 24, height: 24)
                        if selected {
                            Image(systemName: "checkmark")
                                .font(.system(size: 11, weight: .bold))
                                .foregroundStyle(palette.brandText)
                        }
                    }
                    .padding(8)
                }
            }
            .frame(maxWidth: .infinity)
            .background(palette.backgroundSecondary)
            .clipped()

            VStack(alignment: .leading, spacing: 5) {
                Text(video.displayTitle)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(2)
                if let original = video.originalTitle, !original.isEmpty {
                    Text(original)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                if !video.genreList.isEmpty {
                    CinemaAudienceFlowLayout(spacing: 4) {
                        ForEach(video.genreList, id: \.self) { genre in
                            Text("#\(genre)")
                                .font(.system(size: 10))
                                .foregroundStyle(palette.textSecondary)
                                .padding(.horizontal, 5)
                                .padding(.vertical, 2)
                                .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                        }
                    }
                }
                HStack(spacing: 4) {
                    if let year = video.year {
                        Text(String(year))
                    }
                    if let region = video.region, !region.isEmpty {
                        Text("· \(region)")
                    }
                    if let rating = video.rating, rating > 0 {
                        Text("· ⭐ \(cinemaFormatRating(rating))")
                    }
                    if video.mediaType == "series" {
                        Text("· \(video.episodes ?? 0)集")
                    } else if let duration = video.duration, duration > 0 {
                        Text("· \(duration)分钟")
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                if let director = video.director, !director.isEmpty {
                    Text("导演:\(director)")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                if let actors = video.actors, !actors.isEmpty {
                    Text("主演:\(actors)")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                HStack(spacing: 6) {
                    Text(video.uploaderName ?? "")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    if showActions {
                        if video.visibility == "CIRCLE" {
                            Button(action: onShare) {
                                Image(systemName: "square.and.arrow.up")
                                    .font(.system(size: 13))
                                    .frame(width: 28, height: 28)
                            }
                            .buttonStyle(.plain)
                            .foregroundStyle(palette.textSecondary)
                            .accessibilityLabel("分享范围")
                        }
                        Button(action: onEdit) {
                            Image(systemName: "pencil")
                                .font(.system(size: 13))
                                .frame(width: 28, height: 28)
                        }
                        .buttonStyle(.plain)
                        .foregroundStyle(palette.textSecondary)
                        .accessibilityLabel("编辑")
                        Button(action: onDelete) {
                            Image(systemName: "trash")
                                .font(.system(size: 13))
                                .frame(width: 28, height: 28)
                        }
                        .buttonStyle(.plain)
                        .foregroundStyle(palette.danger)
                        .accessibilityLabel("删除")
                    }
                }
            }
            .padding(11)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .cinemaCardSurface(palette)
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                .strokeBorder(selected && selectMode ? palette.brand : Color.clear, lineWidth: 2)
        )
        .contentShape(Rectangle())
        .onTapGesture(perform: onTap)
        .onLongPressGesture(minimumDuration: 0.45, perform: onLongPress)
    }
}

private func syncDotColor(_ status: String?) -> Color {
    switch (status ?? "").uppercased() {
    case "ONLINE", "SYNCED", "DONE": return .green
    case "SYNCING", "RUNNING": return .yellow
    default: return .gray
    }
}

// MARK: - 视频库：列表行

struct CinemaVideoRow: View {
    @Environment(AppEnvironment.self) private var env
    let video: CinemaVideo
    let selectMode: Bool
    let selected: Bool
    var onTap: () -> Void
    var onLongPress: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        HStack(spacing: 10) {
            if selectMode {
                ZStack {
                    Circle()
                        .fill(selected ? palette.brand : Color.clear)
                        .frame(width: 22, height: 22)
                    Circle()
                        .strokeBorder(selected ? palette.brand : palette.border, lineWidth: 1.5)
                        .frame(width: 22, height: 22)
                    if selected {
                        Image(systemName: "checkmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.brandText)
                    }
                }
            }
            ZStack {
                if let poster = video.poster, !poster.isEmpty {
                    RemoteImage(path: poster, contentMode: .fill, thumbnail: cinemaImageThumbnail(poster))
                        .frame(width: 92, height: 58)
                        .clipped()
                } else {
                    ZStack {
                        palette.backgroundSecondary
                        Text("🎬").font(.system(size: 20))
                    }
                    .frame(width: 92, height: 58)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )

            VStack(alignment: .leading, spacing: 4) {
                Text(video.displayTitle)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                HStack(spacing: 4) {
                    if let year = video.year {
                        Text(String(year))
                    }
                    if !video.genreList.isEmpty {
                        Text("· \(video.genreList.prefix(3).joined(separator: " / "))")
                    }
                    if let uploader = video.uploaderName, !uploader.isEmpty {
                        Text("· \(uploader)")
                    }
                    if let device = video.sourceDeviceName, !device.isEmpty {
                        Text("· \(device)")
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                if let shared = video.sharedFrom {
                    Text(shared.displayText)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.brand)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            (selected && selectMode ? palette.brand.opacity(0.08) : palette.card),
            in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 16, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 16, style: .continuous)
                .strokeBorder(selected && selectMode ? palette.brand : palette.border, lineWidth: selected && selectMode ? 1.5 : 1)
        )
        .contentShape(Rectangle())
        .onTapGesture(perform: onTap)
        .onLongPressGesture(minimumDuration: 0.45, perform: onLongPress)
    }
}

// MARK: - 想看列表条目

struct CinemaWishRow: View {
    @Environment(AppEnvironment.self) private var env
    let wish: CinemaWishItem
    let canAct: Bool
    var onDone: () -> Void
    var onDelete: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    Text(wish.displayTitle)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                    TagChip(
                        text: wish.isImported ? "已入库" : "待入库",
                        tint: wish.isImported ? palette.leafInk : palette.textSecondary,
                        wash: wish.isImported ? palette.leafWash : palette.backgroundSecondary
                    )
                }
                if !wish.genreList.isEmpty {
                    CinemaAudienceFlowLayout(spacing: 4) {
                        ForEach(wish.genreList, id: \.self) { genre in
                            Text("#\(genre)")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                                .padding(.horizontal, 5)
                                .padding(.vertical, 2)
                                .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                        }
                    }
                }
                if let reason = wish.reason, !reason.isEmpty {
                    Text(reason)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Text("\(wish.requesterName ?? "") · \(wish.createdText)")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
            }
            Spacer(minLength: 6)
            VStack(alignment: .trailing, spacing: 6) {
                if canAct && !wish.isImported {
                    Button("标记已入库", action: onDone)
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
                if canAct {
                    Button(action: onDelete) {
                        Image(systemName: "trash")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.danger)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除想看")
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 18, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }
}

// MARK: - 搜索输入框

struct CinemaSearchField: View {
    @Environment(AppEnvironment.self) private var env
    let placeholder: String
    @Binding var text: String

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
            TextField(placeholder, text: $text)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !text.isEmpty {
                Button {
                    text = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空搜索")
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }
}
