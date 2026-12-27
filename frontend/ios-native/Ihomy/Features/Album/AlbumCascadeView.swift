import SwiftUI

/// 照片瀑布(相册内沉浸式浏览):对应 Web `PhotoCascade.vue`。
/// 保留落叶式飘落/摆动/翻飞参数与 5 张首批 + 每 3 秒补一张、最多 20 张的节奏;
/// 悬停(触屏按住)暂停并显示信息,点击进入全屏查看器。
struct AlbumCascadeView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var photos: [PhotoItem] = []
    @State private var cards: [AlbumCascadeCard] = []
    @State private var fadingKeys: Set<Int> = []
    @State private var pausedAt: [Int: Date] = [:]
    @State private var loading = true
    @State private var loadFailed = false
    @State private var retry = 0
    @State private var loadedGeneration: Int?
    @State private var stageSize: CGSize = .zero
    @State private var cardSeq = 0
    @State private var spawnTask: Task<Void, Never>?
    @State private var toastState = AlbumToastState()

    @State private var viewerOpen = false
    @State private var viewerIndex = 0

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                env.theme.palette.background
                    .ignoresSafeArea()

                if reduceMotion {
                    photoGrid
                } else {
                    TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
                        stage(at: timeline.date, size: proxy.size)
                    }
                    .frame(width: proxy.size.width, height: proxy.size.height)
                    .clipped()
                }

                if loading {
                    LoadingBlock()
                } else if loadFailed {
                    AlbumLoadErrorView { retry += 1 }
                } else if photos.isEmpty {
                    EmptyStateView(icon: "photo.on.rectangle.angled", title: "还没有照片，去相册上传几张吧")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }

                VStack(spacing: 0) {
                    header
                    Spacer(minLength: 0)
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
            .onAppear {
                stageSize = proxy.size
            }
            .onChange(of: proxy.size) { _, next in
                stageSize = next
                guard !viewerOpen, !loading, !photos.isEmpty, next.width > 0 else { return }
                resetCards()
                startSpawning()
            }
        }
        .task(id: "\(env.session.sessionGeneration):\(retry):\(viewerOpen)") {
            guard !viewerOpen else { return }
            if loadedGeneration != env.session.sessionGeneration || loadFailed {
                await load()
            } else if cards.isEmpty && !photos.isEmpty {
                startSpawning()
            }
        }
        .onChange(of: reduceMotion) { _, _ in
            resetCards()
            if !loading && !viewerOpen { startSpawning() }
        }
        .onDisappear { resetCards() }
        .fullScreenCover(isPresented: $viewerOpen) {
            if !photos.isEmpty {
                AlbumPhotoViewer(
                    photos: $photos,
                    initialIndex: viewerIndex,
                    shareOf: { _ in nil },
                    publicAccess: !env.session.isLoggedIn,
                    canDelete: { _ in false },
                    onDelete: { _ in false },
                    toastState: toastState,
                    palette: env.theme.palette
                )
            }
        }
    }

    // MARK: - 头部

    private var header: some View {
        let palette = env.theme.palette
        return HStack(spacing: 12) {
            Text("照片瀑布")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .padding(.horizontal, palette.isWarm ? 8 : 0)
                .padding(.vertical, palette.isWarm ? 2 : 0)
                .background(
                    palette.isWarm ? palette.card : Color.clear,
                    in: RoundedRectangle(cornerRadius: 4, style: .continuous)
                )
                .fixedSize()
            if !reduceMotion && stageSize.width > 768 {
                Text("照片随风飘落，按住查看信息，点击进入全屏浏览")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                Spacer(minLength: 0)
            }
            Button {
                close()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 44, height: 44)
                    .background(palette.card, in: Circle())
                    .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭")
        }
        .padding(.top, 14)
        .padding(.horizontal, 20)
    }

    // 系统减少动态效果时使用全部照片，停掉计时任务和逐帧重绘。
    private var photoGrid: some View {
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
                ForEach(photos) { photo in
                    Button {
                        viewerIndex = photos.firstIndex(where: { $0.id == photo.id }) ?? 0
                        viewerOpen = true
                    } label: {
                        Color.clear
                            .aspectRatio(1.3, contentMode: .fit)
                            .overlay {
                                AlbumThumbnailView(url: photo.url, alt: photo.description ?? "",
                                                   publicAccess: !env.session.isLoggedIn)
                            }
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(photo.description ?? photo.title ?? "查看照片")
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 16)
        }
        .padding(.top, 72)
    }

    // MARK: - 飘落舞台

    private func stage(at date: Date, size: CGSize) -> some View {
        ZStack {
            ForEach(cards) { card in
                let now = pausedAt[card.key] ?? date
                let paused = pausedAt[card.key] != nil
                let motion = motion(for: card, now: now, stageHeight: size.height)
                let fading = fadingKeys.contains(card.key)

                cardView(card, paused: paused, at: now)
                    .frame(width: card.size, height: card.size)
                    .rotationEffect(
                        .degrees(card.rot + motion.swingRotation + motion.flutterRotation),
                        anchor: UnitPoint(x: 0.48, y: 0.35)
                    )
                    .scaleEffect(
                        x: motion.flutterScaleX * (paused ? 1.15 : 1),
                        y: paused ? 1.15 : 1
                    )
                    .opacity(fading ? 0 : 1)
                    .animation(.easeInOut(duration: 0.3), value: paused)
                    .animation(.easeInOut(duration: 1.5), value: fading)
                    .position(
                        x: card.x + card.size / 2 + motion.swingX + motion.flutterDX,
                        y: motion.topY + card.size / 2 + motion.flutterDY
                    )
                    .allowsHitTesting(!fading)
            }
        }
        .frame(width: size.width, height: size.height)
        .clipped()
    }

    private func cardView(_ card: AlbumCascadeCard, paused: Bool, at now: Date) -> some View {
        let palette = env.theme.palette
        let fading = fadingKeys.contains(card.key)
        return ZStack(alignment: .bottomTrailing) {
            AlbumThumbnailView(
                url: card.photo.url,
                alt: card.photo.description ?? "",
                size: 36,
                publicAccess: !env.session.isLoggedIn
            )
            if paused && !fading {
                infoOverlay(card.photo, width: card.size, palette: palette)
            }
        }
        .frame(width: card.size, height: card.size)
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .shadow(
            color: Color.black.opacity(paused ? 0.35 : 0.15),
            radius: paused ? 20 : 8,
            x: 0,
            y: paused ? 12 : 4
        )
        .contentShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .onTapGesture {
            openViewer(card)
        }
        .onLongPressGesture(minimumDuration: 0.28, maximumDistance: 30) {
            // 触屏按住只暂停并展示信息,不打开查看器;轻点仍由 onTapGesture 进入全屏。
        } onPressingChanged: { pressing in
            setPaused(card, pressing)
        }
        .onHover { hovering in
            setPaused(card, hovering)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(card.photo.description?.isEmpty == false ? card.photo.description ?? "照片" : "照片")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction {
            openViewer(card)
        }
    }

    private func infoOverlay(_ photo: PhotoItem, width: CGFloat, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if let desc = photo.description, !desc.isEmpty {
                Text(desc)
                    .font(.system(size: 11))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.leading)
                    .lineLimit(3)
            }
            if photo.sharedFrom != nil || !(photo.uploaderName ?? "").isEmpty || !(photo.takenAt ?? "").isEmpty {
                VStack(alignment: .leading, spacing: 1) {
                    if let shared = photo.sharedFrom {
                        Text("来自 \(shared.displayName)")
                            .font(.system(size: 11))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    if let uploader = photo.uploaderName, !uploader.isEmpty {
                        Text(uploader)
                            .font(.system(size: 11))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    if let taken = photo.takenAt, !taken.isEmpty {
                        Text(AlbumDate.isoDay(taken))
                            .font(.system(size: 11))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                }
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .frame(maxWidth: max(width - 12, 40), alignment: .leading)
        .background(Color.black.opacity(0.75), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
        .padding(6)
    }

    // MARK: - 飘落参数(与 Web 常量、区间一致)

    private func motion(for card: AlbumCascadeCard, now: Date, stageHeight: CGFloat) -> AlbumCascadeMotion {
        let elapsed = max(0, now.timeIntervalSince(card.spawnedAt))
        let duration = max(card.duration, 1)
        let fallProgress = elapsed.truncatingRemainder(dividingBy: duration) / duration
        let topY = -200 + CGFloat(fallProgress) * (stageHeight + 260)

        // 左右摆荡:alternate 往返,近似 cubic-bezier(0.5,0,0.5,1) 的柔和往复。
        let swingElapsed = elapsed - card.phase
        let swingOmega = (2 * Double.pi) / (max(card.swing, 0.5) * 2)
        let swingU = (sin(swingElapsed * swingOmega) + 1) / 2
        let swingX = -card.leftSwing + (card.leftSwing + card.rightSwing) * CGFloat(swingU)
        let swingRotation = -6 + 12 * swingU

        // 翻飞:按 Web keyframes(0/24/60/100%)分段平滑插值。
        let flutterElapsed = elapsed - card.flutterPhase
        let flutterDuration = max(card.flutter, 0.5)
        var cycle = flutterElapsed.truncatingRemainder(dividingBy: flutterDuration) / flutterDuration
        if cycle < 0 { cycle += 1 }

        let k0 = (dx: CGFloat(0), dy: CGFloat(0), rot: CGFloat(0), sx: CGFloat(0.99))
        let k1 = (dx: card.breeze, dy: CGFloat(-7), rot: CGFloat(7), sx: CGFloat(0.93))
        let k2 = (dx: card.breeze * 0.3, dy: CGFloat(5), rot: CGFloat(-5), sx: CGFloat(1.0))

        let segment: (from: (dx: CGFloat, dy: CGFloat, rot: CGFloat, sx: CGFloat), to: (dx: CGFloat, dy: CGFloat, rot: CGFloat, sx: CGFloat), t: Double)
        if cycle < 0.24 {
            segment = (k0, k1, cycle / 0.24)
        } else if cycle < 0.60 {
            segment = (k1, k2, (cycle - 0.24) / 0.36)
        } else {
            segment = (k2, k0, (cycle - 0.60) / 0.40)
        }
        let t = segment.t * segment.t * (3 - 2 * segment.t)
        let flutterDX = segment.from.dx + (segment.to.dx - segment.from.dx) * CGFloat(t)
        let flutterDY = segment.from.dy + (segment.to.dy - segment.from.dy) * CGFloat(t)
        let flutterRotation = Double(segment.from.rot + (segment.to.rot - segment.from.rot) * CGFloat(t))
        let flutterScaleX = segment.from.sx + (segment.to.sx - segment.from.sx) * CGFloat(t)

        return AlbumCascadeMotion(
            topY: topY,
            swingX: swingX,
            swingRotation: swingRotation,
            flutterDX: flutterDX,
            flutterDY: flutterDY,
            flutterRotation: flutterRotation,
            flutterScaleX: flutterScaleX
        )
    }

    // MARK: - 数据与生成

    @MainActor
    private func load() async {
        let generation = env.session.sessionGeneration
        loading = true
        loadFailed = false
        loadedGeneration = nil
        photos = []
        resetCards()
        do {
            let list: [PhotoItem] = try await env.api.get(
                "/photo/cascade",
                query: [URLQueryItem(name: "limit", value: "60")]
            )
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            loadedGeneration = generation
            photos = list
            if !list.isEmpty {
                startSpawning()
            }
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            loadFailed = true
        }
        loading = false
    }

    private func resetCards() {
        spawnTask?.cancel()
        spawnTask = nil
        cards = []
        fadingKeys = []
        pausedAt = [:]
    }

    @MainActor
    private func startSpawning() {
        spawnTask?.cancel()
        guard !reduceMotion, !photos.isEmpty else { return }
        let initial = min(3, photos.count)
        for index in 0..<initial { spawnCard(index: index) }
        spawnTask = Task { @MainActor in
            for _ in initial..<5 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                guard !Task.isCancelled else { return }
                spawnCard()
            }
            while !Task.isCancelled {
                do {
                    try await Task.sleep(nanoseconds: 3_000_000_000)
                } catch {
                    break
                }
                guard !Task.isCancelled else { break }
                spawnCard()
            }
        }
    }

    @MainActor
    private func spawnCard(index: Int? = nil) {
        guard !photos.isEmpty else { return }
        let photo = photos[index ?? Int.random(in: 0..<photos.count)]
        let lane = index.map { photos.count == 1 ? 0.5 : [CGFloat(0.2), 0.8, 0.45][$0] } ?? CGFloat.random(in: 0...1)
        let progress = index.map { photos.count == 1 ? 0.53 : 0.36 + Double($0) * 0.17 } ?? 0
        let duration = 20 + Double.random(in: 0...1) * 12
        let width = stageSize.width > 0 ? stageSize.width : max(env.layout.size.width, 320)
        let narrow = width < 768
        let maxSize: CGFloat = narrow ? 150 : 220
        let minSize: CGFloat = narrow ? 90 : 130
        let size = minSize + CGFloat.random(in: 0...1) * (maxSize - minSize)
        let room = max(0, width - size)
        let reach = min(room * 0.35, narrow ? 65 : 145)
        let x = reach + lane * max(0, room - 2 * reach)

        cardSeq += 1
        let key = cardSeq
        let card = AlbumCascadeCard(
            key: key,
            photo: photo,
            x: x,
            size: size,
            duration: duration,
            rot: (Double.random(in: 0...1) - 0.5) * 14,
            reach: reach,
            leftSwing: swingDistance(reach),
            rightSwing: swingDistance(reach),
            swing: 3.2 + Double.random(in: 0...1) * 1.8,
            phase: -Double.random(in: 0...1) * 1.5,
            breeze: reach * (Bool.random() ? -0.2 : 0.2),
            flutter: 6 + Double.random(in: 0...1) * 4,
            flutterPhase: -Double.random(in: 0...1) * 6,
            spawnedAt: Date().addingTimeInterval(-duration * progress)
        )
        if cards.count >= 20, let old = cards.first {
            fadingKeys.insert(old.key)
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 1_500_000_000)
                cards.removeAll { $0.key == old.key }
                fadingKeys.remove(old.key)
                pausedAt.removeValue(forKey: old.key)
            }
        }
        cards.append(card)
    }

    private func swingDistance(_ limit: CGFloat) -> CGFloat {
        limit * (0.4 + CGFloat.random(in: 0...1) * 0.4)
    }

    private func setPaused(_ card: AlbumCascadeCard, _ pressing: Bool) {
        if pressing {
            if pausedAt[card.key] == nil {
                pausedAt[card.key] = Date()
            }
        } else if let since = pausedAt.removeValue(forKey: card.key),
                  let index = cards.firstIndex(where: { $0.key == card.key }) {
            cards[index].spawnedAt.addTimeInterval(max(0, Date().timeIntervalSince(since)))
        }
    }

    private func openViewer(_ card: AlbumCascadeCard) {
        setPaused(card, false)
        let idx = photos.firstIndex(where: { $0.id == card.photo.id }) ?? 0
        viewerIndex = max(0, idx)
        viewerOpen = true
    }

    private func close() {
        spawnTask?.cancel()
        spawnTask = nil
        cards = []
        pausedAt = [:]
        fadingKeys = []
        dismiss()
    }
}

private struct AlbumCascadeCard: Identifiable {
    var id: Int { key }
    let key: Int
    let photo: PhotoItem
    let x: CGFloat
    let size: CGFloat
    let duration: Double
    let rot: Double
    let reach: CGFloat
    let leftSwing: CGFloat
    let rightSwing: CGFloat
    let swing: Double
    let phase: Double
    let breeze: CGFloat
    let flutter: Double
    let flutterPhase: Double
    var spawnedAt: Date
}

private struct AlbumCascadeMotion {
    let topY: CGFloat
    let swingX: CGFloat
    let swingRotation: Double
    let flutterDX: CGFloat
    let flutterDY: CGFloat
    let flutterRotation: Double
    let flutterScaleX: CGFloat
}
