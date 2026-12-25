import SwiftUI

// MARK: - 照片(叠放 / 精选大图 / 轮播)

struct WarmPhotosWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let photos: [PhotoItem]
    let variant: WarmPhotoVariant
    let editMode: Bool
    let stacked: Bool
    let onOpenAlbum: () -> Void

    @State private var index = 0

    private var slides: [PhotoItem] {
        variant == .carousel ? Array(photos.prefix(30)) : photos
    }

    private var current: PhotoItem? {
        guard !slides.isEmpty else { return nil }
        let safe = min(max(index, 0), slides.count - 1)
        return slides[safe]
    }

    private var autoplayKey: String {
        "\(editMode)-\(variantKey)-\(slides.count)"
    }

    private var variantKey: String {
        switch variant {
        case .stack: return "stack"
        case .featured: return "featured"
        case .carousel: return "carousel"
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "照片", chip: 2) {
                WarmMoreLink(title: "相册 →", action: onOpenAlbum)
            }
            if let current {
                photoArea(current)
            } else {
                WarmEmptyText(text: "去相册添加家庭照片", onTap: onOpenAlbum)
            }
        }
        .onChange(of: slides.count) { _, newValue in
            if index >= newValue { index = 0 }
        }
        .task(id: autoplayKey) {
            await autoplayLoop()
        }
    }

    @ViewBuilder
    private func photoArea(_ current: PhotoItem) -> some View {
        if stacked {
            photoSurface(current)
                .frame(height: variant == .stack ? 170 : 220)
        } else {
            photoSurface(current)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func photoSurface(_ current: PhotoItem) -> some View {
        let palette = env.theme.palette
        return GeometryReader { geo in
            ZStack(alignment: .bottom) {
                media(current, size: geo.size)
                    .frame(width: geo.size.width, height: geo.size.height)
                    .contentShape(Rectangle())
                    .onTapGesture { handleTap() }
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 16)
                            .onEnded { value in
                                guard !editMode, slides.count > 1 else { return }
                                let dx = value.translation.width
                                let dy = value.translation.height
                                guard abs(dx) > abs(dy) else { return }
                                let threshold = min(42, geo.size.width / 4)
                                guard abs(dx) >= threshold else { return }
                                advance(dx < 0 ? 1 : -1)
                            }
                    )
                metaBar(current)
            }
            .overlay(alignment: .leading) {
                if showNav {
                    navButton(back: true, palette: palette)
                        .padding(.leading, 8)
                }
            }
            .overlay(alignment: .trailing) {
                if showNav {
                    navButton(back: false, palette: palette)
                        .padding(.trailing, 8)
                }
            }
            .overlay(alignment: .bottom) {
                if showDots {
                    dotsView(palette: palette)
                        .padding(.bottom, 38)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .clipShape(RoundedRectangle(cornerRadius: variant == .featured ? 10 : 12, style: .continuous))
            .background(palette.line, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    @ViewBuilder
    private func media(_ current: PhotoItem, size: CGSize) -> some View {
        if variant == .stack {
            stackView(current: current, size: size)
        } else {
            RemoteImage(path: current.url, contentMode: .fill, thumbnail: false)
                .frame(width: size.width, height: size.height)
                .clipped()
                .id(current.id)
        }
    }

    private func stackView(current: PhotoItem, size: CGSize) -> some View {
        let count = slides.count
        let frameSize = min(count, 4)
        return ZStack {
            ForEach(0..<frameSize, id: \.self) { i in
                stackPrint(photo: slides[(index + i) % max(count, 1)], slot: i, frameSize: frameSize, size: size)
            }
        }
    }

    private func stackPrint(photo: PhotoItem, slot: Int, frameSize: Int, size: CGSize) -> some View {
        let spread = Double(slot) - Double(frameSize - 1) / 2
        return RemoteImage(path: photo.url, contentMode: .fill, thumbnail: false)
            .frame(width: size.width * 0.72, height: size.height * 0.76)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .shadow(color: .black.opacity(0.16), radius: 15, x: 0, y: 7)
            .rotationEffect(.degrees(spread * 5))
            .offset(x: CGFloat(spread) * 12, y: CGFloat(abs(spread)) * 8)
            .zIndex(Double(10 - slot))
            .id("\(photo.id)-\(slot)")
    }

    private func metaBar(_ current: PhotoItem) -> some View {
        HStack(spacing: 10) {
            Text(caption(current))
                .font(.system(size: variant == .featured ? 15 : 12.5, weight: .semibold))
                .foregroundStyle(.white)
                .lineLimit(variant == .featured ? nil : 1)
                .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            Text("\(min(index + 1, max(slides.count, 1))) / \(slides.count)")
                .font(.system(size: 11))
                .foregroundStyle(.white.opacity(0.85))
                .monospacedDigit()
        }
        .padding(.horizontal, variant == .featured ? 16 : 14)
        .padding(.top, variant == .featured ? 48 : 28)
        .padding(.bottom, variant == .featured ? 14 : 10)
        .background(
            LinearGradient(
                colors: [.clear, .black.opacity(0.62)],
                startPoint: .top,
                endPoint: .bottom
            )
        )
        .allowsHitTesting(false)
    }

    private func caption(_ photo: PhotoItem) -> String {
        if let description = photo.description, !description.isEmpty { return description }
        let date = WarmDate.photoText(photo.takenAt ?? photo.createdAt)
        return date.isEmpty ? "家庭照片" : date
    }

    private var showNav: Bool {
        slides.count > 1 && !editMode
    }

    private var showDots: Bool {
        variant == .carousel && slides.count > 1 && slides.count <= 12 && !editMode
    }

    private func navButton(back: Bool, palette: ThemePalette) -> some View {
        Button {
            advance(back ? -1 : 1)
        } label: {
            Image(systemName: back ? "chevron.left" : "chevron.right")
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 28, height: 28)
                .background(Color.black.opacity(0.35), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(back ? "上一张" : "下一张")
    }

    private func dotsView(palette: ThemePalette) -> some View {
        HStack(spacing: 5) {
            ForEach(slides.indices, id: \.self) { dot in
                Button {
                    go(dot)
                } label: {
                    Circle()
                        .fill(dot == index ? Color.white : Color.white.opacity(0.45))
                        .frame(width: 6, height: 6)
                        .scaleEffect(dot == index ? 1.25 : 1)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(dot + 1)")
            }
        }
    }

    private func handleTap() {
        guard !editMode else { return }
        if variant == .carousel {
            onOpenAlbum()
        } else {
            advance(1)
        }
    }

    private func advance(_ delta: Int) {
        let count = slides.count
        guard count > 1 else { return }
        let next = (index + delta + count) % count
        if reduceMotion {
            index = next
        } else {
            withAnimation(.easeInOut(duration: 0.45)) { index = next }
        }
    }

    private func go(_ target: Int) {
        guard slides.indices.contains(target) else { return }
        if reduceMotion {
            index = target
        } else {
            withAnimation(.easeInOut(duration: 0.25)) { index = target }
        }
    }

    @MainActor
    private func autoplayLoop() async {
        guard !editMode, !reduceMotion, slides.count > 1 else { return }
        let interval: UInt64 = variant == .carousel ? 4_000_000_000 : 5_000_000_000
        while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: interval)
            if Task.isCancelled { return }
            advance(1)
        }
    }
}

// MARK: - 家人动态(列表 / 横向卡片)

struct WarmFeedListWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let items: [FeedItem]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(items.prefix(warmFeedLimit(row: widget.row, featured: widget.featured)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "家人动态", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无动态")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        feedRow(pair.element, featured: widget.featured, palette: palette)
                        if pair.offset < rows.count - 1 {
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func feedRow(_ item: FeedItem, featured: Bool, palette: ThemePalette) -> some View {
        Button {
            if let route = WarmFeed.route(item) { onOpen(route) }
        } label: {
            HStack(spacing: 8) {
                WarmCardChip(emoji: WarmFeed.icon(item.type), chip: WarmFeed.chip(item.type))
                if featured {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(WarmFeed.summary(item))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Text(warmAuthor(item))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                } else {
                    Text(warmAuthor(item))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brand)
                        .lineLimit(1)
                    Spacer(minLength: 6)
                    Text(WarmFeed.summary(item))
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            .padding(.vertical, featured ? 7 : 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func warmAuthor(_ item: FeedItem) -> String {
        if let name = item.authorName, !name.isEmpty { return name }
        return "家人"
    }
}

struct WarmFeedCardsWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let items: [FeedItem]
    let editMode: Bool
    let stacked: Bool
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let list = Array(items.prefix(12))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "家人动态", chip: 3) { EmptyView() }
            if list.isEmpty {
                WarmEmptyText(text: "暂无动态")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.offset) { pair in
                            feedCard(pair.element, palette: palette)
                        }
                    }
                    .padding(.bottom, 2)
                }
                .frame(height: stacked ? CGFloat(146) : CGFloat(206), alignment: .top)
            }
        }
    }

    private func feedCard(_ item: FeedItem, palette: ThemePalette) -> some View {
        let chip = WarmFeed.chip(item.type)
        let chipColor = warmChipColor(chip, palette: palette)
        return Button {
            if let route = WarmFeed.route(item) { onOpen(route) }
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topLeading) {
                    if let cover = WarmFeed.cover(item) {
                        RemoteImage(path: cover, thumbnail: true)
                            .frame(width: 168, height: 78)
                            .clipped()
                            .overlay(
                                LinearGradient(
                                    colors: [.clear, .black.opacity(0.35)],
                                    startPoint: UnitPoint(x: 0.5, y: 0.55),
                                    endPoint: .bottom
                                )
                            )
                    } else {
                        ZStack {
                            palette.cardSecondary
                            chipColor.opacity(0.22)
                            Text(WarmFeed.icon(item.type))
                                .font(.system(size: 26))
                        }
                        .frame(width: 168, height: 78)
                    }
                    Text(WarmFeed.typeLabel(item.type))
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.vertical, 2)
                        .padding(.horizontal, 8)
                        .background {
                            ZStack {
                                Capsule().fill(chipColor)
                                Capsule().fill(Color.black.opacity(0.22))
                            }
                        }
                        .padding(8)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(WarmFeed.summary(item))
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(item.authorName?.isEmpty == false ? item.authorName! : "家人")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                .padding(.top, 8)
                .padding(.horizontal, 10)
                .padding(.bottom, 9)
                Spacer(minLength: 0)
            }
            .frame(width: 168, height: stacked ? CGFloat(140) : CGFloat(200), alignment: .topLeading)
            .background(palette.cardSecondary)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 今日(计划 + 提醒)

struct WarmReminderWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let today: PlanTodayResponse?
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(WarmAgenda.build(today).prefix(warmReminderLimit(row: widget.row, featured: widget.featured)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "今日", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "今日没有安排")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        reminderRow(pair.element, palette: palette)
                        if pair.offset < rows.count - 1 {
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func reminderRow(_ row: WarmAgendaItem, palette: ThemePalette) -> some View {
        Button {
            onOpen(.plan)
        } label: {
            HStack(spacing: 8) {
                WarmCardChip(emoji: row.icon, chip: widget.chip)
                Text(row.title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                Spacer(minLength: 6)
                if !row.meta.isEmpty {
                    Text(row.meta)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            .padding(.vertical, widget.featured ? 7 : 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 纪念日(倒计时 / 横向卡片)

struct WarmAnniWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let events: [WarmUpcomingEvent]

    var body: some View {
        let palette = env.theme.palette
        let limit = warmAnniLimit(row: widget.row)
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "纪念日", chip: widget.chip) { EmptyView() }
            if let first = events.first {
                Text(first.label)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                    .padding(.bottom, 4)
                if let shared = first.sharedFrom {
                    WarmSharedPill(text: sharedText(shared))
                        .padding(.bottom, 4)
                }
                HStack(spacing: 0) {
                    Text("\(first.date) · ")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                    Text("还有 \(first.days) 天")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(palette.accent)
                }
                meter(days: first.days, palette: palette)
                    .padding(.top, 8)
                if limit > 1 && events.count > 1 {
                    VStack(spacing: 0) {
                        ForEach(Array(events.dropFirst().prefix(limit - 1).enumerated()), id: \.offset) { pair in
                            moreRow(pair.element, palette: palette)
                        }
                    }
                    .padding(.top, 8)
                }
            } else {
                WarmEmptyText(text: "暂无纪念日")
            }
        }
    }

    private func moreRow(_ event: WarmUpcomingEvent, palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                WarmCardChip(emoji: "🎂", chip: widget.chip)
                Text(event.label)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                if let shared = event.sharedFrom {
                    WarmSharedPill(text: sharedText(shared))
                }
                Spacer(minLength: 6)
                Text("\(event.days) 天")
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(1)
            }
            .padding(.vertical, 9)
            Rectangle()
                .fill(palette.line)
                .frame(height: 1)
        }
    }

    private func meter(days: Int, palette: ThemePalette) -> some View {
        let pct = min(100, max(0, days))
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(palette.line)
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(palette.accent)
                    .frame(width: geo.size.width * CGFloat(pct) / 100)
            }
        }
        .frame(height: 10)
    }

    private func sharedText(_ shared: SharedFromInfo) -> String {
        let name = (shared.alias?.isEmpty == false ? shared.alias : shared.familyName) ?? ""
        return "来自 \(name)"
    }
}

struct WarmAnniCardsWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let events: [WarmUpcomingEvent]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let list = Array(events.prefix(20))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "纪念日", chip: widget.chip) {
                WarmMoreLink(title: "纪念日 →") { onOpen(.anniversary) }
            }
            if list.isEmpty {
                WarmEmptyText(text: "暂无纪念日")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.offset) { pair in
                            anniCard(pair.element, palette: palette)
                        }
                    }
                }
            }
        }
    }

    private func anniCard(_ event: WarmUpcomingEvent, palette: ThemePalette) -> some View {
        let chipColor = warmChipColor(widget.chip, palette: palette)
        return Button {
            onOpen(.anniversary)
        } label: {
            VStack(alignment: .leading, spacing: 1) {
                Text("\(event.days)")
                    .font(.system(size: 30, weight: .bold))
                    .foregroundStyle(chipColor)
                    .monospacedDigit()
                    .lineLimit(1)
                Text("天")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                Text(event.label)
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .padding(.top, 6)
                Text(event.date)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                    .monospacedDigit()
                    .lineLimit(1)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(palette.line)
                        Capsule()
                            .fill(chipColor)
                            .frame(width: geo.size.width * CGFloat(min(100, max(0, event.days))) / 100)
                    }
                }
                .frame(height: 4)
                .padding(.top, 6)
            }
            .padding(.top, 10)
            .padding(.horizontal, 12)
            .padding(.bottom, 11)
            .frame(width: 150, alignment: .leading)
            .background(palette.cardSecondary)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 本月收支(概览 / 近半年趋势)

struct WarmFinanceWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let summary: WarmBookSummary?

    var body: some View {
        let palette = env.theme.palette
        let income = summary?.income ?? 0
        let expense = summary?.expense ?? 0
        let total = income + expense
        let pct = total > 0 ? income / total * 100 : 0
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "本月收支", chip: widget.chip) {
                if let month = summary?.month, !month.isEmpty {
                    Text(month)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                }
            }
            HStack(alignment: .lastTextBaseline) {
                Text("¥ \(warmMoney(summary?.balance ?? 0))")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .monospacedDigit()
                Spacer(minLength: 8)
                Text("\(summary?.count ?? 0) 笔")
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.bottom, 10)
            HStack(spacing: 14) {
                Text("+\(warmMoney(income))")
                    .foregroundStyle(palette.green)
                    .monospacedDigit()
                Text("-\(warmMoney(expense))")
                    .foregroundStyle(palette.accent)
                    .monospacedDigit()
            }
            .font(.system(size: 12.5))
            if total > 0 {
                GeometryReader { geo in
                    HStack(spacing: 0) {
                        Rectangle()
                            .fill(palette.green)
                            .frame(width: geo.size.width * CGFloat(pct) / 100)
                        Rectangle()
                            .fill(palette.accent)
                    }
                }
                .frame(height: 8)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                .background(palette.line, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                .padding(.top, 12)
            } else {
                WarmEmptyText(text: "本月还没有记账", verticalPadding: 8)
            }
        }
    }
}

struct WarmFinanceTrendWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let rows: [WarmTrendRow]
    let stacked: Bool

    var body: some View {
        let palette = env.theme.palette
        let income = rows.reduce(0) { $0 + $1.income }
        let expense = rows.reduce(0) { $0 + $1.expense }
        VStack(alignment: .leading, spacing: 4) {
            WarmCardTitleRow(title: "本月收支", chip: widget.chip) {
                Text("趋势")
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
            }
            chart(palette: palette)
                .frame(height: stacked ? CGFloat(118) : nil)
                .frame(maxHeight: stacked ? nil : .infinity)
            HStack(spacing: 12) {
                Spacer(minLength: 0)
                Text("+\(warmMoney(income))")
                    .foregroundStyle(palette.green)
                    .monospacedDigit()
                Text("-\(warmMoney(expense))")
                    .foregroundStyle(palette.accent)
                    .monospacedDigit()
            }
            .font(.system(size: 12, weight: .semibold))
        }
    }

    private func chart(palette: ThemePalette) -> some View {
        let maxValue = rows.reduce(0.0) { max($0, max($1.income, $1.expense)) }
        return GeometryReader { geo in
            HStack(alignment: .bottom, spacing: 6) {
                ForEach(rows) { row in
                    VStack(spacing: 4) {
                        HStack(alignment: .bottom, spacing: 2) {
                            RoundedRectangle(cornerRadius: 2, style: .continuous)
                                .fill(palette.green)
                                .frame(width: 8, height: barHeight(row.income, maxValue: maxValue, total: geo.size.height))
                            RoundedRectangle(cornerRadius: 2, style: .continuous)
                                .fill(palette.accent)
                                .frame(width: 8, height: barHeight(row.expense, maxValue: maxValue, total: geo.size.height))
                        }
                        .frame(maxWidth: .infinity)
                        Text(row.label)
                            .font(.system(size: 10.5))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
        }
    }

    private func barHeight(_ value: Double, maxValue: Double, total: CGFloat) -> CGFloat {
        guard value > 0, maxValue > 0 else { return 0 }
        let available = max(0, total - 18)
        return max(2, CGFloat(value / maxValue) * available)
    }
}

// MARK: - 寻物 / 悬赏任务 / 愿望单

struct WarmItemWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let items: [ItemRow]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let limit = widget.row >= 3 ? 5 : warmItemLimit(row: widget.row)
        let rows = Array(items.prefix(limit))
        let houseName = items.first?.houseName ?? ""
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "寻物", chip: widget.chip) {
                HStack(spacing: 10) {
                    if !houseName.isEmpty {
                        Text(houseName)
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                    WarmMoreLink(title: "管理") { onOpen(.item) }
                }
            }
            if rows.isEmpty {
                WarmEmptyText(text: "尚未登记物品 · 去添加", onTap: { onOpen(.item) })
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        itemRow(pair.element, palette: palette)
                        if pair.offset < rows.count - 1 {
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func itemRow(_ item: ItemRow, palette: ThemePalette) -> some View {
        Button {
            onOpen(.item)
        } label: {
            HStack(spacing: 8) {
                WarmCardChip(emoji: "📦", chip: widget.chip)
                Text(item.name ?? "")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                Spacer(minLength: 6)
                WarmTag(text: item.roomName ?? item.houseName ?? "—")
            }
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct WarmTaskWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let tasks: [TaskItem]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(tasks.prefix(warmTaskLimit(row: widget.row)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "悬赏任务", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无任务")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        taskRow(pair.element, palette: palette)
                        if pair.offset < rows.count - 1 {
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func taskRow(_ task: TaskItem, palette: ThemePalette) -> some View {
        Button {
            onOpen(.task)
        } label: {
            HStack(spacing: 8) {
                WarmCardChip(emoji: taskIcon(task.rewardType), chip: widget.chip)
                Text(task.title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                Spacer(minLength: 6)
                WarmTag(text: task.statusLabel, style: taskTagStyle(task.status))
            }
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func taskIcon(_ type: String?) -> String {
        switch type {
        case "POINTS": return "🎁"
        case "ITEM": return "📦"
        default: return "⭕"
        }
    }

    private func taskTagStyle(_ status: String) -> WarmTagStyle {
        switch status {
        case "IN_PROGRESS": return .brand
        case "REVIEW": return .accent
        case "DONE": return .green
        default: return .normal
        }
    }
}

struct WarmWishWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let wishes: [WishItem]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(wishes.prefix(warmWishLimit(row: widget.row)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "愿望单", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无愿望")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        wishRow(pair.element, palette: palette)
                        if pair.offset < rows.count - 1 {
                            Rectangle()
                                .fill(palette.line)
                                .frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func wishRow(_ wish: WishItem, palette: ThemePalette) -> some View {
        let achieved = wish.status == "ACHIEVED"
        return Button {
            onOpen(.wish)
        } label: {
            HStack(spacing: 8) {
                WarmCardChip(emoji: "⭐", chip: widget.chip)
                Text(wish.title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(achieved ? palette.textTertiary : palette.brand)
                    .strikethrough(achieved)
                    .lineLimit(1)
                Spacer(minLength: 6)
                if achieved {
                    WarmTag(text: "已实现", style: .green)
                }
            }
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 天气活窗 / 每日一图 / 快捷入口 / 紧凑图标档

struct WarmWeatherWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let weather: WarmWeather?

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "天气活窗", chip: 1) { EmptyView() }
            if let weather, weather.temp != nil {
                HStack(alignment: .center, spacing: 16) {
                    Image(systemName: weather.symbol)
                        .font(.system(size: 34, weight: .medium))
                        .foregroundStyle(palette.brand)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(weather.tempText)°")
                            .font(.system(size: 32, weight: .semibold))
                            .foregroundStyle(palette.brand)
                            .monospacedDigit()
                        Text(weather.text ?? "")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Text(weather.city ?? "")
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.top, 4)
            } else {
                WarmEmptyText(text: "暂无天气数据")
            }
        }
    }
}

struct WarmDailyWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let prefs: WarmDailyPrefs
    let image: WarmDailyImage?
    let knowledge: String?
    let stacked: Bool
    let onReload: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let title = prefs.imageOn ? "每日一图" : "每日知识"
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: title, chip: 2) {
                if prefs.knowledgeOn {
                    WarmMoreLink(title: "↻", action: onReload)
                }
            }
            if image != nil || (knowledge?.isEmpty == false) {
                VStack(alignment: .leading, spacing: 8) {
                    if let image, let url = image.url, !url.isEmpty {
                        dailyPic(url: url, copyright: image.copyright)
                            .frame(maxWidth: .infinity)
                            .frame(height: stacked ? CGFloat(170) : nil)
                            .frame(minHeight: stacked ? nil : 72, maxHeight: stacked ? nil : .infinity)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    if let knowledge, !knowledge.isEmpty {
                        Text(knowledge)
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(stacked ? nil : 4)
                            .multilineTextAlignment(.leading)
                    }
                }
            } else {
                WarmEmptyText(text: (prefs.imageOn || prefs.knowledgeOn) ? "加载中…" : "去设置开启每日内容")
            }
        }
    }

    private func dailyPic(url: String, copyright: String?) -> some View {
        RemoteImage(path: url, contentMode: .fill, thumbnail: false)
            .overlay(alignment: .bottomLeading) {
                if let copyright, !copyright.isEmpty {
                    Text(copyright)
                        .font(.system(size: 11))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            LinearGradient(
                                colors: [.clear, .black.opacity(0.55)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                }
            }
    }
}

struct WarmLinkWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let code: String
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
            Button {
                if let meta = WarmLinkMeta.meta(for: code) { onOpen(meta.route) }
            } label: {
                HStack(spacing: 10) {
                    Text(widget.icon)
                        .font(.system(size: 22))
                        .frame(width: 42, height: 42)
                        .background(
                            warmChipColor(widget.chip, palette: palette).opacity(warmChipAlpha(palette)),
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                    Text("打开\(widget.label)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                    Text("→")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.top, 10)
                .padding(.horizontal, 4)
                .padding(.bottom, 4)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }
}

/// span ≤ 2 的紧凑图标档:1 列只显示图标,2 列再加最简名称。
struct WarmTileContentView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 3) {
            Text(widget.icon)
                .font(.system(size: 24))
                .lineLimit(1)
            if widget.span >= 2 {
                Text(widget.label)
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
