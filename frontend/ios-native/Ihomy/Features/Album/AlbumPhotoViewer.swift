import SwiftUI
import UIKit
import AVKit
import AVFoundation

/// 全屏照片查看器:逐段对应 Web `PhotoViewer.vue`。
/// - 支持左右滑动/缩略图/循环切换、幻灯片播放(Ken Burns)、倍速、实况短片;
/// - 分享原图、复制分享链接、删除(由宿主判定权限并落库)、下载(系统分享面板导出文件);
/// - 缩放/平移采用原生手势替代 Web 页面级 pinch zoom。
struct AlbumPhotoViewer: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @Binding var photos: [PhotoItem]
    let initialIndex: Int
    let shareOf: (PhotoItem) -> AlbumShareLink.Destination?
    let publicAccess: Bool
    let canDelete: (PhotoItem) -> Bool
    let onDelete: (PhotoItem) async -> Bool
    let toastState: AlbumToastState
    let palette: ThemePalette
    var onViewed: ((Int64) -> Void)? = nil

    @State private var index = 0
    @State private var didSetup = false
    @State private var playing = false
    @State private var speed = 5
    @State private var slideDir = "next"
    @State private var playTask: Task<Void, Never>?

    @State private var progress: CGFloat = 0
    @State private var progressKey = 0

    @State private var viewerImage: UIImage?
    @State private var imageLoading = false
    @State private var imageFailed = false
    @State private var retryToken = 0
    @State private var livePlaying = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var kenBurns = false
    @State private var zoomScale: CGFloat = 1
    @State private var lastZoom: CGFloat = 1
    @State private var panOffset: CGSize = .zero
    @State private var lastPan: CGSize = .zero

    @State private var deleteTarget: PhotoItem?
    @State private var sharePayload: AlbumSharePayload?
    @State private var exporting = false

    private let speeds: [(label: String, value: Int)] = [("3s", 3), ("5s", 5), ("8s", 8)]

    private var current: PhotoItem? {
        guard photos.indices.contains(index) else { return nil }
        return photos[index]
    }

    private var hasMeta: Bool {
        guard let p = current else { return false }
        return !(p.title ?? "").isEmpty
            || !(p.description ?? "").isEmpty
            || !(p.uploaderName ?? "").isEmpty
            || !(p.location ?? "").isEmpty
            || !(p.takenAt ?? "").isEmpty
    }

    var body: some View {
        GeometryReader { proxy in
            let mobile = env.layout.isMobileLayout
            let topInset = proxy.safeAreaInsets.top
            let bottomInset = proxy.safeAreaInsets.bottom

            ZStack {
                Color.black.opacity(0.93)
                    .ignoresSafeArea()

                stage(proxy: proxy, mobile: mobile)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)

                // 顶部信息栏
                VStack(spacing: 0) {
                    topBar(mobile: mobile)
                        .padding(.top, topInset + (mobile ? 12 : 16))
                        .padding(.horizontal, mobile ? 16 : 24)
                        .padding(.bottom, 30)
                        .background(
                            LinearGradient(
                                colors: [Color.black.opacity(0.55), Color.black.opacity(0)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                    Spacer(minLength: 0)
                }
                .ignoresSafeArea()

                // 进度条
                if playing {
                    VStack(spacing: 0) {
                        GeometryReader { bar in
                            ZStack(alignment: .leading) {
                                Color.white.opacity(0.08)
                                LinearGradient(
                                    colors: [
                                        Color(hex: 0xB88C6E).opacity(0.9),
                                        Color(hex: 0xD4B298).opacity(0.9)
                                    ],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                                .frame(width: bar.size.width * max(0, min(progress, 1)))
                            }
                        }
                        .frame(height: 3)
                        .ignoresSafeArea(edges: .top)
                        Spacer(minLength: 0)
                    }
                }

                // 底部信息 + 缩略图条
                VStack {
                    Spacer(minLength: 0)
                    bottomBar(mobile: mobile)
                        .padding(.top, 44)
                        .padding(.horizontal, mobile ? 16 : 24)
                        .padding(.bottom, bottomInset + 16)
                        .background(
                            LinearGradient(
                                colors: [Color.black.opacity(0), Color.black.opacity(0.72)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                            .ignoresSafeArea(edges: .bottom)
                        )
                }

                // 页面内轻提示(盖在查看器上方)
                VStack {
                    AlbumToastView(state: toastState, palette: palette)
                    Spacer(minLength: 0)
                }
                .padding(.top, topInset)
                .zIndex(30)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .ignoresSafeArea()
        }
        .background(Color.black.ignoresSafeArea())
        .task {
            guard !didSetup else { return }
            didSetup = true
            if photos.isEmpty {
                dismiss()
                return
            }
            index = min(max(initialIndex, 0), photos.count - 1)
        }
        .task(id: "\(env.session.sessionGeneration)|\(current?.id ?? -1)|\(retryToken)|\(publicAccess ? "p" : "a")") {
            await loadViewerImage()
        }
        .onChange(of: current?.id) { _, id in
            if didSetup, let id { onViewed?(id) }
        }
        .onChange(of: index) { _, _ in
            livePlaying = false
            resetZoom()
            if playing { startKenBurns() } else { kenBurns = false }
        }
        .onChange(of: photos.map(\.id)) { _, _ in
            if photos.isEmpty {
                stopPlay()
                playing = false
                dismiss()
                return
            }
            if index >= photos.count { index = max(photos.count - 1, 0) }
        }
        .onChange(of: playing) { _, on in
            if on {
                if !livePlaying { startKenBurns() }
            } else {
                withAnimation(.easeInOut(duration: 0.3)) { kenBurns = false }
            }
        }
        .onChange(of: livePlaying) { _, on in
            if !on && playing { startKenBurns() }
        }
        .onChange(of: speed) { _, _ in
            if playing { startPlay() }
        }
        .onDisappear {
            stopPlay()
            playing = false
            livePlaying = false
        }
        .alert(
            "确认删除这张照片？",
            isPresented: Binding(
                get: { deleteTarget != nil },
                set: { if !$0 { deleteTarget = nil } }
            )
        ) {
            Button("取消", role: .cancel) { deleteTarget = nil }
            Button("删除", role: .destructive) {
                if let target = deleteTarget {
                    Task { await performDelete(target) }
                }
                deleteTarget = nil
            }
        }
        .sheet(item: $sharePayload) { payload in
            AlbumShareSheet(items: payload.items)
        }
    }

    // MARK: - 照片舞台

    @ViewBuilder
    private func stage(proxy: GeometryProxy, mobile: Bool) -> some View {
        let maxW = proxy.size.width * (mobile ? 0.96 : 0.88)
        let maxH = proxy.size.height * (mobile ? 0.70 : 0.78)

        ZStack {
            if let photo = current {
                let liveURL = AlbumImageResolver.originalURL(photo.liveVideoUrl)

                if let liveURL, livePlaying {
                    AlbumLiveVideoView(url: liveURL)
                        .frame(
                            width: min(maxW, maxH * 16 / 9),
                            height: min(maxH, maxW * 9 / 16)
                        )
                        .background(Color.black)
                } else if let image = viewerImage {
                    let size = fittedSize(image: image, maxW: maxW, maxH: maxH)
                    let activeKenBurns = kenBurns && zoomScale <= 1.01
                    let scale = max(zoomScale, activeKenBurns ? 1.12 : 1)
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFit()
                        .frame(width: size.width, height: size.height)
                        .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                        .shadow(color: Color.black.opacity(0.6), radius: 40, x: 0, y: 20)
                        .overlay(
                            RoundedRectangle(cornerRadius: 4, style: .continuous)
                                .strokeBorder(Color.white.opacity(0.06), lineWidth: 1)
                        )
                        .scaleEffect(scale)
                        .offset(
                            x: panOffset.width + (activeKenBurns ? -maxW * 0.02 : 0),
                            y: panOffset.height + (activeKenBurns ? -maxH * 0.015 : 0)
                        )
                        .onTapGesture(count: 2) {
                            toggleZoom()
                        }

                    if let liveURL, !livePlaying {
                        Button {
                            playLive(liveURL: liveURL)
                        } label: {
                            HStack(spacing: 5) {
                                Circle()
                                    .fill(Color(hex: 0xFF453A))
                                    .frame(width: 7, height: 7)
                                Text("LIVE")
                                    .font(.system(size: 11, weight: .bold))
                                    .kerning(0.5)
                                    .foregroundStyle(.white)
                            }
                            .padding(.horizontal, 9)
                            .padding(.vertical, 3)
                            .background(Color.black.opacity(0.5), in: Capsule())
                        }
                        .buttonStyle(.plain)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                        .padding(10)
                        .accessibilityLabel("播放实况照片")
                    }
                }
            }

            if imageLoading && !livePlaying {
                ProgressView()
                    .controlSize(.large)
                    .tint(.white)
            } else if imageFailed && !livePlaying {
                HStack(spacing: 12) {
                    Text("加载失败")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(.white)
                    Button("重试") {
                        retryToken += 1
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(Color.black.opacity(0.72), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            if photos.count > 1 {
                HStack {
                    navButton(symbol: "chevron.left", mobile: mobile, label: "上一张") { prev() }
                        .keyboardShortcut(.leftArrow, modifiers: [])
                    Spacer(minLength: 0)
                    navButton(symbol: "chevron.right", mobile: mobile, label: "下一张") { next() }
                        .keyboardShortcut(.rightArrow, modifiers: [])
                }
                .padding(.horizontal, mobile ? 8 : 20)
            }
        }
        .contentShape(Rectangle())
        .simultaneousGesture(
            MagnifyGesture(minimumScaleDelta: 0.01)
                .onChanged { value in
                    guard !livePlaying else { return }
                    zoomScale = min(max(lastZoom * value.magnification, 1), 4)
                }
                .onEnded { _ in
                    guard !livePlaying else { return }
                    lastZoom = zoomScale
                    if zoomScale <= 1.01 { resetZoom() }
                }
        )
        .gesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    guard zoomScale > 1.01, !livePlaying else { return }
                    panOffset = CGSize(
                        width: lastPan.width + value.translation.width,
                        height: lastPan.height + value.translation.height
                    )
                }
                .onEnded { value in
                    if zoomScale > 1.01 {
                        lastPan = panOffset
                        return
                    }
                    guard abs(value.translation.width) > 50,
                          abs(value.translation.width) > abs(value.translation.height) else { return }
                    if value.translation.width < 0 { next() } else { prev() }
                }
        )
    }

    private func navButton(symbol: String, mobile: Bool, label: String, action: @escaping () -> Void) -> some View {
        let size: CGFloat = mobile ? 40 : 52
        return Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: mobile ? 20 : 26, weight: .semibold))
                .foregroundStyle(Color.white.opacity(0.85))
                .frame(width: size, height: size)
                .background(Color.black.opacity(0.35), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 顶部栏

    @ViewBuilder
    private func topBar(mobile: Bool) -> some View {
        HStack(alignment: .center, spacing: 8) {
            counterView
            Spacer(minLength: 4)
            if mobile {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        actionButtons
                    }
                }
                .frame(height: 38)
            } else {
                HStack(spacing: 8) {
                    actionButtons
                }
            }
        }
    }

    private var counterView: some View {
        let currentNumber = photos.isEmpty ? 0 : index + 1
        return HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text("\(currentNumber)")
                .font(.system(size: 22, weight: .semibold))
            Text("/")
                .font(.system(size: 15, weight: .semibold))
                .padding(.horizontal, 4)
                .opacity(0.5)
            Text("\(photos.count)")
                .font(.system(size: 15, weight: .semibold))
                .opacity(0.6)
        }
        .monospacedDigit()
        .foregroundStyle(palette.isWarm ? palette.text : Color.white.opacity(0.9))
        .padding(.horizontal, palette.isWarm ? 8 : 0)
        .padding(.vertical, palette.isWarm ? 2 : 0)
        .background(
            palette.isWarm ? palette.card : Color.clear,
            in: RoundedRectangle(cornerRadius: 4, style: .continuous)
        )
        .fixedSize()
        .accessibilityLabel("第 \(currentNumber) 张，共 \(photos.count) 张")
    }

    @ViewBuilder
    private var actionButtons: some View {
        if playing {
            HStack(spacing: 2) {
                ForEach(speeds, id: \.value) { item in
                    Button {
                        speed = item.value
                    } label: {
                        Text(item.label)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(speed == item.value ? Color.white : Color.white.opacity(0.5))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(
                                speed == item.value ? Color.white.opacity(0.18) : Color.clear,
                                in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(item.value) 秒切换")
                }
            }
            .padding(2)
            .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .padding(.trailing, 4)
        }

        if env.session.isLoggedIn, let current, !current.url.isEmpty {
            ContentReportButton(kind: "PHOTO", id: current.id, author: current.authorId)
                .foregroundStyle(.white)
                .id(current.id)
            iconButton(symbol: "square.and.arrow.up", label: "分享", busy: exporting) {
                exportCurrent(isDownload: false)
            }
        }

        if let current, let destination = shareOf(current) {
            if env.session.isLoggedIn {
                iconButton(symbol: "bubble.left.and.bubble.right", label: "分享到聊天") {
                    shareToChat(current, destination: destination)
                }
            }
            if let link = destination.publicLink {
                iconButton(symbol: "link", label: "复制分享链接") {
                    copyShare(link)
                }
            }
        }

        if let current, env.session.isLoggedIn, canDelete(current) {
            iconButton(symbol: "trash", label: "删除", danger: true) {
                deleteTarget = current
            }
        }

        iconButton(symbol: "arrow.down.to.line", label: "下载", busy: exporting) {
            exportCurrent(isDownload: true)
        }

        if photos.count > 1 {
            iconButton(
                symbol: playing ? "pause.fill" : "play.fill",
                label: playing ? "暂停幻灯片" : "播放幻灯片"
            ) {
                togglePlay()
            }
        }

        iconButton(symbol: "xmark", label: "关闭") {
            close()
        }
        .keyboardShortcut(.cancelAction)
    }

    private func iconButton(symbol: String, label: String, danger: Bool = false, busy: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            ZStack {
                if busy {
                    ProgressView()
                        .controlSize(.small)
                        .tint(.white)
                } else {
                    Image(systemName: symbol)
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(danger ? Color.white.opacity(0.78) : Color.white.opacity(0.88))
                }
            }
            .frame(width: 38, height: 38)
            .background(Color.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(busy)
        .accessibilityLabel(label)
    }

    // MARK: - 底部栏

    @ViewBuilder
    private func bottomBar(mobile: Bool) -> some View {
        VStack(spacing: 12) {
            if hasMeta, let current {
                metaView(current)
            }
            if photos.count > 1 {
                thumbStrip(mobile: mobile)
            }
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder
    private func metaView(_ photo: PhotoItem) -> some View {
        VStack(spacing: 0) {
            if let title = photo.title, !title.isEmpty {
                Text(title)
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .shadow(color: Color.black.opacity(0.5), radius: 2, x: 0, y: 1)
                    .padding(.bottom, 4)
            }
            if let desc = photo.description, !desc.isEmpty {
                Text(desc)
                    .font(.system(size: 15))
                    .foregroundStyle(Color.white.opacity(0.95))
                    .multilineTextAlignment(.center)
                    .shadow(color: Color.black.opacity(0.5), radius: 2, x: 0, y: 1)
                    .padding(.bottom, 8)
            }
            HStack(spacing: 14) {
                if let uploader = photo.uploaderName, !uploader.isEmpty {
                    metaItem(symbol: "person.fill", text: uploader)
                }
                if let location = photo.location, !location.isEmpty {
                    metaItem(symbol: "mappin", text: location)
                }
                if let taken = photo.takenAt, !taken.isEmpty {
                    metaItem(symbol: "clock", text: AlbumDate.isoDay(taken))
                }
            }
        }
        .frame(maxWidth: 600)
    }

    private func metaItem(symbol: String, text: String) -> some View {
        HStack(spacing: 4) {
            Image(systemName: symbol)
                .font(.system(size: 11, weight: .medium))
            Text(text)
                .font(.system(size: 12))
                .lineLimit(1)
        }
        .foregroundStyle(Color.white.opacity(0.65))
    }

    @ViewBuilder
    private func thumbStrip(mobile: Bool) -> some View {
        let side: CGFloat = mobile ? 44 : 56
        ScrollViewReader { reader in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(Array(photos.enumerated()), id: \.element.id) { idx, photo in
                        let active = idx == index
                        Button {
                            goTo(idx)
                        } label: {
                            AlbumThumbnailView(
                                url: photo.url,
                                alt: photo.description ?? "",
                                size: 24,
                                publicAccess: publicAccess
                            )
                            .frame(width: side, height: side)
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 6, style: .continuous)
                                    .strokeBorder(
                                        active ? Color(hex: 0xD4B298).opacity(0.9) : Color.clear,
                                        lineWidth: 2
                                    )
                            )
                            .opacity(active ? 1 : 0.45)
                            .scaleEffect(active ? 1.08 : 1)
                        }
                        .buttonStyle(.plain)
                        .id(photo.id)
                        .accessibilityLabel("第 \(idx + 1) 张")
                    }
                }
                .padding(4)
            }
            .frame(maxWidth: mobile ? .infinity : 640)
            .onChange(of: index) { _, newIndex in
                guard photos.indices.contains(newIndex) else { return }
                withAnimation(.easeInOut(duration: 0.25)) {
                    reader.scrollTo(photos[newIndex].id, anchor: .center)
                }
            }
            .onAppear {
                guard photos.indices.contains(index) else { return }
                reader.scrollTo(photos[index].id, anchor: .center)
            }
        }
    }

    // MARK: - 图片加载与导出

    @MainActor
    private func loadViewerImage() async {
        guard let photo = current, let url = AlbumImageResolver.originalURL(photo.url) else {
            viewerImage = nil
            imageLoading = false
            imageFailed = true
            return
        }
        if let cached = AlbumImageLoader.cached(url, publicAccess: publicAccess, env: env) {
            viewerImage = cached
            imageLoading = false
            imageFailed = false
            return
        }
        viewerImage = nil
        imageLoading = true
        imageFailed = false
        do {
            let image = try await AlbumImageLoader.load(url: url, publicAccess: publicAccess, env: env)
            guard !Task.isCancelled else { return }
            viewerImage = image
            imageLoading = false
            imageFailed = false
        } catch is CancellationError {
            // 切图/离开
        } catch {
            guard !Task.isCancelled else { return }
            viewerImage = nil
            imageLoading = false
            imageFailed = true
            playing = false
            stopPlay()
        }
    }

    @MainActor
    private func exportCurrent(isDownload: Bool) {
        guard !exporting, let photo = current, !photo.url.isEmpty else { return }
        exporting = true
        Task { @MainActor in
            defer { exporting = false }
            if let fileURL = await exportFile(photo) {
                sharePayload = AlbumSharePayload(items: [fileURL])
            } else {
                toastState.show(isDownload ? "下载失败" : "分享失败", style: .error)
            }
        }
    }

    @MainActor
    private func exportFile(_ photo: PhotoItem) async -> URL? {
        guard let url = AlbumImageResolver.originalURL(photo.url) else { return nil }
        do {
            let data: Data
        let external = !AppConfig.isSameOrigin(url)
            if external || publicAccess || !env.session.isLoggedIn {
                data = try await env.http.rawData(url)
            } else {
                data = try await env.api.rawFileData(url: url)
            }
            var ext = url.pathExtension.lowercased()
            if ext.isEmpty {
                ext = "jpg"
            }
            ext = String(ext.filter { $0.isLetter || $0.isNumber }.prefix(8))
            if ext.isEmpty { ext = "jpg" }
            let destination = FileManager.default.temporaryDirectory
                .appendingPathComponent("ihomy-photo-\(photo.id).\(ext)")
            try data.write(to: destination, options: .atomic)
            return destination
        } catch {
            return nil
        }
    }

    // MARK: - 交互

    private func fittedSize(image: UIImage, maxW: CGFloat, maxH: CGFloat) -> CGSize {
        let w = image.size.width
        let h = image.size.height
        guard w > 0, h > 0 else { return CGSize(width: maxW, height: maxH) }
        let ratio = min(maxW / w, maxH / h, 1)
        return CGSize(width: w * ratio, height: h * ratio)
    }

    private func toggleZoom() {
        guard !livePlaying else { return }
        if zoomScale > 1.01 {
            resetZoom()
        } else {
            withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.22)) {
                zoomScale = 2.5
                lastZoom = 2.5
                panOffset = .zero
                lastPan = .zero
            }
        }
    }

    private func resetZoom() {
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) {
            zoomScale = 1
            lastZoom = 1
            panOffset = .zero
            lastPan = .zero
        }
    }

    private func goTo(_ target: Int) {
        guard target != index, photos.indices.contains(target) else { return }
        slideDir = target > index ? "next" : "prev"
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.4)) {
            index = target
        }
    }

    private func changeIndex(_ delta: Int) {
        guard photos.count > 1 else { return }
        slideDir = delta > 0 ? "next" : "prev"
        let next = (index + delta + photos.count) % photos.count
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.45)) {
            index = next
        }
    }

    private func next() {
        guard photos.count > 1 else { return }
        changeIndex(1)
        if playing { startPlay() }
    }

    private func prev() {
        guard photos.count > 1 else { return }
        changeIndex(-1)
        if playing { startPlay() }
    }

    private func togglePlay() {
        guard photos.count > 1 else { return }
        if playing {
            playing = false
            stopPlay()
        } else {
            playing = true
            startPlay()
        }
    }

    private func startPlay() {
        stopPlay()
        resetProgress()
        playTask = Task { @MainActor in
            while !Task.isCancelled {
                let seconds = UInt64(max(speed, 1)) * 1_000_000_000
                do {
                    try await Task.sleep(nanoseconds: seconds)
                } catch {
                    break
                }
                guard !Task.isCancelled else { break }
                changeIndex(1)
                resetProgress()
            }
        }
    }

    private func stopPlay() {
        playTask?.cancel()
        playTask = nil
    }

    private func resetProgress() {
        progress = 0
        progressKey += 1
        let key = progressKey
        Task { @MainActor in
            await Task.yield()
            guard progressKey == key else { return }
            withAnimation(.linear(duration: Double(max(speed, 1)))) {
                progress = 1
            }
        }
    }

    private func startKenBurns() {
        kenBurns = false
        guard !reduceMotion else { return }
        Task { @MainActor in
            await Task.yield()
            guard playing, !livePlaying else { return }
            withAnimation(.easeOut(duration: 8)) {
                kenBurns = true
            }
        }
    }

    private func playLive(liveURL: URL) {
        imageLoading = false
        imageFailed = false
        livePlaying = true
    }

    private func close() {
        playing = false
        livePlaying = false
        stopPlay()
        dismiss()
    }

    private func shareToChat(_ photo: PhotoItem, destination: AlbumShareLink.Destination) {
        let text = photo.description?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let item = ChatObjectItem(objType: "PHOTO", objId: String(photo.id), title: text.isEmpty ? "照片" : text,
                                  sub: "", url: destination.path, cover: destination.cover, kindLabel: "照片")
        if ChatShareDraft.prepare(item, visibility: photo.visibility, env: env) { close() }
    }

    private func copyShare(_ link: String) {
        guard URL(string: link) != nil else {
            toastState.show("复制失败，请手动复制", style: .error)
            return
        }
        UIPasteboard.general.string = link
        toastState.show("分享链接已复制", style: .success)
    }

    @MainActor
    private func performDelete(_ target: PhotoItem) async {
        let ok = await onDelete(target)
        guard ok else { return }
        // Web `onViewerDelete`:删除成功后关闭查看器,由相册页刷新照片列表并提示。
        stopPlay()
        playing = false
        livePlaying = false
        dismiss()
    }
}

/// 实况照片短片:AVQueuePlayer + AVPlayerLooper 循环播放,带系统控件(对应 Web `<video loop controls>`)。
struct AlbumLiveVideoView: View {
    let url: URL

    @State private var player: AVQueuePlayer?
    @State private var looper: AVPlayerLooper?

    var body: some View {
        VideoPlayer(player: player)
            .onAppear {
                guard player == nil else { return }
                let item = AVPlayerItem(url: url)
                let queue = AVQueuePlayer()
                let loop = AVPlayerLooper(player: queue, templateItem: item)
                player = queue
                looper = loop
                queue.play()
            }
            .onDisappear {
                player?.pause()
                player?.removeAllItems()
                player = nil
                looper = nil
            }
    }
}
