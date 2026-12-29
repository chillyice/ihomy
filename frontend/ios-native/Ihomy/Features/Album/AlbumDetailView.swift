import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// 分享链接只读入口:对应 Web `/album/shared/:token`,复用相册详情页令牌数据源。
struct AlbumSharedView: View {
    let token: String
    var photoShareId: String? = nil

    var body: some View {
        SharedAlbumBrowser(token: token, photoShareId: photoShareId)
            .id("\(token)|\(photoShareId ?? "")")
    }
}

/// 子相册仍以访客身份读取，返回时不再次打开已浏览的分享照片。
private struct SharedAlbumBrowser: View {
    let token: String
    let photoShareId: String?
    @State private var nested: [Int64] = []
    @State private var openedChild = false

    var body: some View {
        VStack(spacing: 0) {
            if !nested.isEmpty {
                Button {
                    if !nested.isEmpty { nested.removeLast() }
                } label: {
                    Label("返回上级相册", systemImage: "chevron.left")
                        .frame(minHeight: 44)
                }
                .padding(.horizontal)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            AlbumDetailView(
                albumId: nested.last,
                shareToken: nested.isEmpty ? token : "",
                photoShareId: openedChild ? nil : photoShareId,
                sharedView: true,
                onOpenAlbum: { id in
                    guard id > 0, !nested.contains(id) else { return }
                    openedChild = true
                    nested.append(id)
                }
            )
            .id(nested.last)
        }
    }
}

/// 相册详情页:照片墙 / 列表、子相册、上传、多选移动/删除、封面、备注、AI 标题描述、照片分享范围与只读分享态。
/// 宽屏双栏时由 AlbumListView 以 inline 方式嵌入右栏。
struct AlbumDetailView: View {
    @Environment(AppEnvironment.self) private var env

    let albumId: Int64?
    let shareToken: String
    let photoShareId: String?
    let sharedView: Bool
    let inline: Bool
    let reloadToken: Int
    let externalToast: AlbumToastState?
    let onOpenAlbum: ((Int64) -> Void)?
    let onClose: (() -> Void)?
    let onEditAlbum: (() -> Void)?
    let onDeleteAlbum: (() -> Void)?

    @State private var album: AlbumEntity?
    @State private var photos: [PhotoItem] = []
    @State private var children: [AlbumChild] = []
    @State private var parents: [AlbumParent] = []
    @State private var sharedFrom: SharedFromInfo?
    @State private var readOnly = true
    @State private var loading = false
    @State private var loadError = false
    @State private var loadSequence = 0
    @State private var refreshing = false
    @State private var refreshTask: Task<Void, Never>?
    @State private var uploading = false
    @State private var uploadedCount = 0
    @State private var dropBusy = false
    @AccessibilityFocusState private var uploadFocused: Bool
    @AccessibilityFocusState private var focusedPhoto: Int64?
    @State private var lastViewed: Int64?
    @State private var returnToPhoto: Int64?
    @State private var capturing = false
    @State private var coverUploading = false
    @State private var pickerMode: AlbumPickerMode = .photos
    @State private var showPicker = false
    @State private var pickerTarget = ""
    @State private var pickedItems: [PhotosPickerItem] = []
    @State private var activeCover: AlbumDetailCover?
    @State private var viewerIndex = 0
    @State private var consumedPhotoShareId: String?
    @State private var selectMode = false
    @State private var selectedIds: [Int64] = []
    @State private var selectedChildIds: [Int64] = []
    @State private var batchDeleting = false
    @State private var photoView: AlbumViewMode
    @State private var childView: AlbumViewMode
    @State private var hoveredPhotoId: Int64?
    @State private var hoveredChildId: Int64?
    @State private var swallowUntil = Date.distantPast
    @State private var activeSheet: AlbumDetailSheet?
    @State private var moveLoading = false
    @State private var moveMoving = false
    @State private var moveAlbumId: Int64?
    @State private var moveAlbums: [AlbumSummary] = []
    @State private var moveError: String?
    @State private var descCurrentId: Int64?
    @State private var descTitle = ""
    @State private var descValue = ""
    @State private var descGenerating = false
    @State private var descSaving = false
    @State private var descError: String?
    @State private var aiAvailable = false
    @State private var aiEnabled = false
    @State private var aiCaptionLoaded = false
    @State private var aiBatchRunning = false
    @State private var photoShare = AlbumAudienceStore()
    @State private var photoAudienceLoading = false
    @State private var photoAudienceSaving = false
    @State private var photoAudiencePhotoId: Int64?
    @State private var audienceError: String?
    @State private var confirm: AlbumDetailConfirm?
    @State private var localToast = AlbumToastState()

    init(
        albumId: Int64? = nil,
        shareToken: String = "",
        photoShareId: String? = nil,
        sharedView: Bool = false,
        inline: Bool = false,
        reloadToken: Int = 0,
        toastState: AlbumToastState? = nil,
        onOpenAlbum: ((Int64) -> Void)? = nil,
        onClose: (() -> Void)? = nil,
        onEditAlbum: (() -> Void)? = nil,
        onDeleteAlbum: (() -> Void)? = nil
    ) {
        self.albumId = albumId
        self.shareToken = shareToken
        self.photoShareId = photoShareId
        self.sharedView = sharedView
        self.inline = inline
        self.reloadToken = reloadToken
        self.externalToast = toastState
        self.onOpenAlbum = onOpenAlbum
        self.onClose = onClose
        self.onEditAlbum = onEditAlbum
        self.onDeleteAlbum = onDeleteAlbum
        _photoView = State(initialValue: AlbumMemory.viewMode("album-photos"))
        _childView = State(initialValue: AlbumMemory.childView())
    }

    // MARK: - 派生状态

    private var toast: AlbumToastState { externalToast ?? localToast }
    private var loggedIn: Bool { env.session.isLoggedIn }
    private var user: AuthUser? { env.session.user }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var token: String { shareToken }
    private var currentAlbumId: Int64? { albumId }
    private var publicAccess: Bool { sharedView || !loggedIn || !token.isEmpty }
    private var albumVisibility: String { album?.normalizedVisibility ?? "PUBLIC" }
    private var isMapped: Bool { album?.sourceDeviceId != nil }
    private func canEditPhotoAudience(_ photo: PhotoItem) -> Bool {
        canManagePhoto(photo) && AlbumAccess.canSharePhotos(visibility: albumVisibility) && photo.visibility?.uppercased() != "PRIVATE"
    }
    private var shareBase: String {
        guard albumVisibility == "PUBLIC" else { return "" }
        return AlbumShareLink.base(token: album?.shareToken)
    }
    private var canCapture: Bool { MobileQuickCapture.isCameraAvailable }
    private var canUpload: Bool { loggedIn && token.isEmpty && !isMapped && !readOnly }
    private var canTakePhoto: Bool { canCapture && loggedIn && token.isEmpty && !isMapped && !readOnly }
    private var taskKey: String {
        "\(env.session.sessionGeneration)|\(albumId.map(String.init) ?? "none")|\(shareToken)|\(photoShareId ?? "")"
    }

    private var sharedFromText: String {
        guard let sharedFrom else { return "" }
        return "来自 \(sharedFrom.displayName)"
    }

    private var statusText: String {
        switch (album?.syncStatus ?? "").uppercased() {
        case "VALID": return "可访问"
        case "OFFLINE": return "设备离线或未授权"
        case "MISSING": return "设备目录已不存在"
        case "SYNCING": return "同步中"
        default: return ""
        }
    }

    private var canManageAlbum: Bool {
        guard token.isEmpty, !readOnly, loggedIn else { return false }
        if env.session.isOwner { return true }
        guard let uid = user?.id, let creator = album?.createdBy else { return false }
        return uid == creator
    }

    private func canManagePhoto(_ photo: PhotoItem) -> Bool {
        guard !isMapped, !readOnly, loggedIn else { return false }
        if env.session.isOwner { return true }
        guard let uid = user?.id, let authorId = photo.authorId else { return false }
        return uid == authorId
    }

    private var canSelectContent: Bool {
        canManageAlbum && ((!photos.isEmpty && !isMapped) || !children.isEmpty)
    }

    private var selectSummary: String {
        let albumCount = selectedChildIds.count
        let photoCount = selectedIds.count
        if albumCount > 0 && photoCount > 0 {
            return "已选 \(albumCount) 个相册、\(photoCount) 张照片"
        }
        if albumCount > 0 {
            return "已选 \(albumCount) 个相册"
        }
        return "已选 \(photoCount) 张照片"
    }

    private var navTitle: String {
        if let name = album?.name, !name.isEmpty { return name }
        return "相册"
    }

    private var emptyPhotoText: String {
        loggedIn ? "相册还是空的，上传第一张照片吧" : "相册暂无公开照片"
    }

    // MARK: - 页面骨架

    var body: some View {
        let palette = env.theme.palette
        Group {
            if inline {
                content(palette: palette)
            } else {
                ScrollViewReader { reader in
                    ScrollView {
                        content(palette: palette)
                            .padding(.horizontal, mobile ? 12 : 16)
                            .padding(.top, 12)
                            .padding(.bottom, 28)
                            .frame(maxWidth: 1100, alignment: .leading)
                            .frame(maxWidth: .infinity)
                    }
                    .onChange(of: returnToPhoto) { _, id in
                        guard let id, photos.contains(where: { $0.id == id }) else { return }
                        reader.scrollTo(id, anchor: .center)
                        returnToPhoto = nil
                    }
                }
                .scrollDismissesKeyboard(.immediately)
                .refreshable { await load() }
                .ihomyPageBackground(palette)
                // 双栏右侧的相册名只在卡片内展示，保留列表页的导航标题。
                .navigationTitle(navTitle)
                .navigationBarTitleDisplayMode(.inline)
            }
        }
        .overlay(alignment: .top) {
            if externalToast == nil {
                AlbumToastView(state: localToast, palette: palette)
                    .padding(.top, 8)
                    .allowsHitTesting(false)
            }
        }
        .modifier(AlbumDropTarget(albumID: currentAlbumId, title: navTitle,
                                  available: canUpload && !publicAccess && currentAlbumId == album?.id &&
                                      !showPicker && !uploading && !capturing && !coverUploading && !selectMode,
                                  toast: toast, reload: { await load() }, busy: $dropBusy))
        .onChange(of: dropBusy) { old, new in if old && !new { uploadFocused = true } }
        .task(id: taskKey) {
            refreshTask?.cancel()
            refreshTask = nil
            await resetAndLoad()
        }
        .onDisappear {
            refreshTask?.cancel()
            refreshTask = nil
        }
        .onChange(of: reloadToken) { _, _ in
            Task { await load() }
        }
        .onChange(of: photoView) { _, next in
            AlbumMemory.setViewMode("album-photos", next)
        }
        .onChange(of: childView) { _, next in
            AlbumMemory.setChildView(next)
        }
        .onChange(of: pickedItems) { _, items in
            guard !items.isEmpty else { return }
            let mode = pickerMode
            if mode == .cover {
                if let first = items.first {
                    Task { await uploadCover(first) }
                } else {
                    pickedItems = []
                }
            } else {
                Task { await uploadPhotos(items) }
            }
        }
        .photosPicker(
            isPresented: $showPicker,
            selection: $pickedItems,
            maxSelectionCount: pickerMode == .cover ? 1 : nil,
            // 单张上传没有同请求、同名的静态图搭档，独立视频会得到空的成功响应。
            matching: PHPickerFilter.images,
            photoLibrary: .shared()
        )
        .sheet(item: $activeSheet) { sheet in
            sheetContent(sheet, palette: palette)
        }
        .fullScreenCover(item: $activeCover, onDismiss: restorePhotoFocus) { cover in
            coverContent(cover, palette: palette)
        }
        .alert(
            "提示",
            isPresented: Binding(
                get: { confirm != nil },
                set: { if !$0 { confirm = nil } }
            ),
            presenting: confirm
        ) { item in
            Button("取消", role: .cancel) { confirm = nil }
            Button("确定", role: .destructive) {
                Task { await performConfirm(item) }
            }
        } message: { item in
            Text(confirmMessage(item))
        }
    }

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if !sharedView && !inline && !mobile && !palette.isWarm {
                detailBreadcrumb(palette: palette)
                    .padding(.bottom, 12)
            }
            if let album {
                header(album, palette: palette)
                    .padding(.bottom, 16)
            }
            if !children.isEmpty {
                childrenSection(palette: palette)
                    .padding(.bottom, 20)
            }
            albumBody(palette: palette)
                .padding(.top, album == nil ? 20 : (children.isEmpty ? 4 : 0))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - 面包屑

    private func detailBreadcrumb(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                Button {
                    AlbumNavigator.push(.album, env: env)
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "house")
                            .font(.system(size: 12))
                        Text("家庭相册")
                            .font(.system(size: 13))
                    }
                    .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)

                ForEach(parents) { parent in
                    Text("/")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                    Button(parent.name) {
                        AlbumNavigator.push(.albumDetail(parent.id), env: env)
                    }
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .buttonStyle(.plain)
                }

                Text("/")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textTertiary)
                Text(album?.name ?? "相册")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.leafInk)
                    .lineLimit(1)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
        }
        .background {
            cardBackground(palette, radius: 12)
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 头部

    @ViewBuilder
    private func header(_ album: AlbumEntity, palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let base = Group {
            if mobile || inline {
                VStack(alignment: .leading, spacing: 10) {
                    headerInfo(album, palette: palette)
                    headerActions(album, palette: palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            } else {
                HStack(alignment: .center, spacing: 16) {
                    headerInfo(album, palette: palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    headerActions(album, palette: palette)
                }
            }
        }
        .padding(.horizontal, mobile ? 12 : 16)
        .padding(.vertical, mobile ? 12 : 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            cardBackground(palette, radius: 16)
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))

        if palette.isWarm {
            base.warmShadow(palette)
        } else {
            base
        }
    }

    private func headerInfo(_ album: AlbumEntity, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            AlbumFlowLayout(spacing: mobile ? 10 : 16) {
                Text(album.name ?? "")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(2)
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityIdentifier("album-detail-name")

                AlbumVisibilityBadge(code: album.normalizedVisibility)

                if sharedFrom != nil {
                    Text(sharedFromText)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 3)
                        .background(palette.brand, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                }

                if isMapped {
                    mappedBadge(album, palette: palette)
                }

                Text("\(photos.count) 张照片")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }

            if let desc = album.description, !desc.isEmpty {
                Text(desc)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func mappedBadge(_ album: AlbumEntity, palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            AlbumStatusDot(status: album.syncStatus, size: 8)
                .accessibilityLabel(statusText)
            Text("只读映射 · \(album.sourceDeviceName ?? "")")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            if let last = album.lastSyncedAt, !last.isEmpty {
                Text("· 更新于 \(AlbumDate.relative(last))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .opacity(0.7)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 3)
        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    @ViewBuilder
    private func headerActions(_ album: AlbumEntity, palette: ThemePalette) -> some View {
        if selectMode {
            AlbumFlowLayout(spacing: mobile ? 6 : 8) {
                Text(selectSummary)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)

                hButton("全选", palette: palette, disabled: batchDeleting || moveMoving) {
                    selectAllPhotos()
                }
                hButton("取消选择", palette: palette, disabled: batchDeleting || moveMoving) {
                    toggleSelect()
                }

                if !isMapped && !readOnly {
                    hButton("移动到相册", loading: moveMoving, palette: palette, disabled: selectedIds.isEmpty) {
                        openMoveDialog()
                    }
                }

                if aiAvailable && !isMapped && !readOnly {
                    hButton("AI 生成标题描述", loading: aiBatchRunning, palette: palette, disabled: selectedIds.isEmpty) {
                        Task { await onAiCaptionSelected() }
                    }
                }

                hButton(
                    "删除所选",
                    kind: .danger,
                    loading: batchDeleting,
                    palette: palette,
                    disabled: selectedChildIds.isEmpty && selectedIds.isEmpty
                ) {
                    requestBatchDelete()
                }
            }
        } else {
            AlbumFlowLayout(spacing: mobile ? 6 : 8) {
                if !photos.isEmpty {
                    AlbumViewToggle(mode: $photoView)
                }
                if !children.isEmpty {
                    AlbumViewToggle(mode: $childView, gridTitle: "方块视图", listTitle: "列表视图")
                }
                if !readOnly && token.isEmpty {
                    TouchBindButton(kind: "ALBUM", id: String(album.id))
                }
                if isMapped && !readOnly && env.session.isOwner {
                    hButton("刷新", symbol: "arrow.clockwise", loading: refreshing, palette: palette, disabled: refreshing) {
                        guard !refreshing else { return }
                        refreshTask = Task { await onRefresh() }
                    }
                }

                if !mobile {
                    if canManageAlbum {
                        hButton("设置封面", loading: coverUploading, palette: palette, disabled: coverUploading || dropBusy) {
                            openCoverPicker()
                        }
                    }
                    if canSelectContent {
                        hButton("选择", palette: palette) {
                            toggleSelect()
                        }
                    }
                    if !shareBase.isEmpty {
                        hButton("分享", palette: palette) {
                            copyAlbumShare()
                        }
                    }
                } else {
                    mobileMoreMenu(album, palette: palette)
                }

                if canUpload {
                    hButton(uploading ? "已上传 \(uploadedCount)/\(pickedItems.count)" : "上传照片", kind: .primary, loading: uploading, palette: palette, disabled: uploading || dropBusy) {
                        openPhotoPicker()
                    }
                    .keyboardShortcut("u", modifiers: .command)
                    .accessibilityFocused($uploadFocused)
                    .accessibilityHint("也可将图片拖入当前相册，确认后上传")
                }
                if canTakePhoto {
                    hButton("拍照上传", loading: capturing, palette: palette, disabled: capturing || dropBusy) {
                        onCapture()
                    }
                }
                if inline {
                    inlineActions(palette: palette)
                }
            }
        }
    }

    @ViewBuilder
    private func mobileMoreMenu(_ album: AlbumEntity, palette: ThemePalette) -> some View {
        let showCover = canManageAlbum
        let showSelect = canSelectContent
        let showShare = !shareBase.isEmpty
        if showCover || showSelect || showShare {
            Menu {
                if showCover {
                    Button("设置封面") { openCoverPicker() }
                        .disabled(coverUploading || dropBusy)
                }
                if showSelect {
                    Button("选择") { toggleSelect() }
                }
                if showShare {
                    Button("分享") { copyAlbumShare() }
                }
            } label: {
                Text("更多")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .frame(minHeight: 44)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
            }
        }
    }

    @ViewBuilder
    private func inlineActions(palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            if let onEditAlbum {
                Button {
                    onEditAlbum()
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑")
                .accessibilityIdentifier("album-embedded-edit")
            }
            if let onDeleteAlbum {
                Button {
                    onDeleteAlbum()
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除")
                .accessibilityIdentifier("album-embedded-delete")
            }
            if let onClose {
                Button {
                    onClose()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
                .accessibilityIdentifier("album-embedded-close")
            }
        }
    }

    private func hButton(
        _ title: String,
        symbol: String? = nil,
        kind: AlbumButtonKind = .ghost,
        loading: Bool = false,
        palette: ThemePalette,
        disabled: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                if loading {
                    ProgressView()
                        .controlSize(.small)
                        .tint(kind == .primary || kind == .danger ? palette.brandText : palette.brand)
                        .scaleEffect(0.72)
                        .frame(width: 12, height: 12)
                } else if let symbol {
                    Image(systemName: symbol)
                        .font(.system(size: 12, weight: .semibold))
                }
                Text(title)
            }
            .frame(minHeight: 32)
        }
        .buttonStyle(AlbumButtonStyle(palette: palette, kind: kind, compact: true))
        .disabled(disabled || loading)
        .opacity(disabled ? 0.45 : 1)
    }

    // MARK: - 子相册

    @ViewBuilder
    private func childrenSection(palette: ThemePalette) -> some View {
        if childView == .grid {
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: 150, maximum: .infinity), spacing: 14, alignment: .top)],
                alignment: .leading,
                spacing: 14
            ) {
                ForEach(children) { child in
                    childTile(child, palette: palette)
                }
            }
        } else {
            LazyVStack(alignment: .leading, spacing: 10) {
                ForEach(children) { child in
                    childListRow(child, palette: palette)
                }
            }
        }
    }

    @ViewBuilder
    private func childTile(_ child: AlbumChild, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedChildIds.contains(child.id)
        let hovered = hoveredChildId == child.id && !selectMode
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let base = VStack(spacing: 0) {
            Color.clear
                .aspectRatio(4 / 3, contentMode: .fit)
                .overlay {
                    AlbumThumbnailView(url: child.coverPath, alt: child.name, size: 56, publicAccess: publicAccess)
                }
                .clipped()
                .overlay(alignment: .topTrailing) {
                    AlbumStatusDot(status: child.syncStatus, size: 8, bordered: true)
                        .padding(8)
                }
                .overlay(alignment: .topLeading) {
                    if selectMode {
                        AlbumPickBadge(on: selected, size: 22)
                            .padding(8)
                    }
                }

            VStack(alignment: .leading, spacing: 3) {
                Text(child.name)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text(childMeta(child))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
        }
        .background {
            cardBackground(palette, radius: 16)
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .overlay {
            if selected {
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .inset(by: 1)
                    .strokeBorder(palette.leaf, lineWidth: 2)
            }
        }
        .offset(y: hovered ? -3 : 0)
        .animation(.easeOut(duration: 0.16), value: hovered)
        .contentShape(Rectangle())
        .onTapGesture {
            if selectMode {
                togglePickChild(child)
            } else {
                openChild(child)
            }
        }
        .onHover { inside in
            if inside {
                hoveredChildId = child.id
            } else if hoveredChildId == child.id {
                hoveredChildId = nil
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAddTraits(selected ? .isSelected : [])

        if palette.isWarm {
            base.warmShadow(palette, hover: hovered)
        } else {
            base.shadow(
                color: Color(red: 31 / 255, green: 58 / 255, blue: 95 / 255).opacity(hovered ? 0.15 : 0),
                radius: hovered ? 24 : 0,
                x: 0,
                y: hovered ? 8 : 0
            )
        }
    }

    @ViewBuilder
    private func childListRow(_ child: AlbumChild, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedChildIds.contains(child.id)
        let hovered = hoveredChildId == child.id && !selectMode
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let base = HStack(spacing: 12) {
            ZStack(alignment: .bottomTrailing) {
                AlbumThumbnailView(url: child.coverPath, alt: child.name, size: 30, publicAccess: publicAccess)
                    .frame(width: 52, height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(alignment: .topLeading) {
                        if selectMode {
                            AlbumPickBadge(on: selected, size: 22)
                                .padding(8)
                        }
                    }
                AlbumStatusDot(status: child.syncStatus, size: 8, bordered: true)
                    .offset(x: 2, y: 2)
            }
            .frame(width: 54, height: 54)

            VStack(alignment: .leading, spacing: 3) {
                Text(child.name)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text(childMeta(child))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background {
            cardBackground(palette, radius: 16)
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .overlay {
            if selected {
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .inset(by: 1)
                    .strokeBorder(palette.leaf, lineWidth: 2)
            }
        }
        .offset(y: hovered ? -2 : 0)
        .animation(.easeOut(duration: 0.16), value: hovered)
        .contentShape(Rectangle())
        .onTapGesture {
            if selectMode {
                togglePickChild(child)
            } else {
                openChild(child)
            }
        }
        .onHover { inside in
            if inside {
                hoveredChildId = child.id
            } else if hoveredChildId == child.id {
                hoveredChildId = nil
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAddTraits(selected ? .isSelected : [])

        if palette.isWarm {
            base.warmShadow(palette, hover: hovered)
        } else {
            base.shadow(
                color: Color(red: 31 / 255, green: 58 / 255, blue: 95 / 255).opacity(hovered ? 0.12 : 0),
                radius: hovered ? 18 : 0,
                x: 0,
                y: hovered ? 6 : 0
            )
        }
    }

    private func childMeta(_ child: AlbumChild) -> String {
        var text = "\(child.photoCount ?? 0) 张"
        if let sub = child.childCount, sub > 0 {
            text += " · \(sub) 个子相册"
        }
        return text
    }

    private func togglePickChild(_ child: AlbumChild) {
        if let index = selectedChildIds.firstIndex(of: child.id) {
            selectedChildIds.remove(at: index)
        } else {
            selectedChildIds.append(child.id)
        }
    }

    private func openChild(_ child: AlbumChild) {
        if inline || sharedView {
            onOpenAlbum?(child.id)
        } else {
            AlbumNavigator.push(.albumDetail(child.id), env: env)
        }
    }

    // MARK: - 照片区

    @ViewBuilder
    private func albumBody(palette: ThemePalette) -> some View {
        ZStack {
            VStack(alignment: .leading, spacing: 0) {
                if !photos.isEmpty {
                    if photoView == .list {
                        photoList(palette: palette)
                    } else {
                        photoWall(palette: palette)
                    }
                }

                if loadError {
                    AlbumLoadErrorView {
                        Task { await load() }
                    }
                } else if !loading && photos.isEmpty && children.isEmpty {
                    photoEmpty(palette: palette)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if loading {
                ZStack {
                    Color.black.opacity(0.001)
                    ProgressView()
                        .controlSize(.regular)
                        .tint(palette.brand)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .frame(maxWidth: .infinity, minHeight: loading && photos.isEmpty ? 160 : 0, alignment: .leading)
    }

    private func photoEmpty(palette: ThemePalette) -> some View {
        VStack(spacing: 10) {
            Image(systemName: "photo.on.rectangle.angled")
                .font(.system(size: 36, weight: .light))
                .foregroundStyle(palette.textTertiary)
            Text(emptyPhotoText)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 44)
        .padding(.horizontal, 16)
    }

    private func photoWall(palette: ThemePalette) -> some View {
        let columns: [GridItem]
        let spacing: CGFloat
        if mobile {
            columns = [
                GridItem(.flexible(), spacing: 6, alignment: .top),
                GridItem(.flexible(), spacing: 6, alignment: .top)
            ]
            spacing = 6
        } else {
            columns = [GridItem(.adaptive(minimum: 200, maximum: .infinity), spacing: 14, alignment: .top)]
            spacing = 14
        }
        return LazyVGrid(columns: columns, alignment: .leading, spacing: spacing) {
            ForEach(photos) { photo in
                photoWallCard(photo, palette: palette)
                    .accessibilityFocused($focusedPhoto, equals: photo.id)
            }
        }
    }

    @ViewBuilder
    private func photoWallCard(_ photo: PhotoItem, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedIds.contains(photo.id)
        let hovered = hoveredPhotoId == photo.id && !mobile
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        let cover = Color.clear
            .aspectRatio(1, contentMode: .fit)
            .overlay {
                AlbumThumbnailView(url: photo.url, alt: photoAlt(photo), size: 64, publicAccess: publicAccess)
                    .scaleEffect(hovered ? 1.05 : 1)
            }
            .overlay(alignment: .topTrailing) {
                if let live = photo.liveVideoUrl, !live.isEmpty {
                    liveBadge
                        .padding(8)
                }
            }
            .overlay(alignment: .topLeading) {
                if selectMode {
                    AlbumPickBadge(on: selected, size: 22)
                        .padding(8)
                }
            }
            .overlay {
                if hovered && !selectMode {
                    photoHoverOverlay(photo, palette: palette)
                }
            }
            .clipped()
            .clipShape(shape)
            .overlay {
                if selected {
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .inset(by: 1)
                        .strokeBorder(palette.leaf, lineWidth: 2)
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { onPhotoClick(photo) }
            .onLongPressGesture(minimumDuration: 0.45, maximumDistance: 30) {
                handlePhotoLongPress(photo)
            }
            .onHover { inside in
                if inside {
                    hoveredPhotoId = photo.id
                } else if hoveredPhotoId == photo.id {
                    hoveredPhotoId = nil
                }
            }

        VStack(alignment: .leading, spacing: 0) {
            cover
                .animation(.easeOut(duration: 0.2), value: hovered)

            if let title = photo.title, !title.isEmpty {
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .padding(.top, 6)
            }

            if let desc = photo.description, !desc.isEmpty {
                Text(desc)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 6)
            }

            if hasPhotoMeta(photo) {
                photoMetaRow(photo, palette: palette)
                    .padding(.top, 2)
            }
        }
    }

    private var liveBadge: some View {
        Text("LIVE")
            .font(.system(size: 10, weight: .bold))
            .tracking(0.5)
            .foregroundStyle(.white)
            .padding(.horizontal, 7)
            .padding(.vertical, 1)
            .background(Color.black.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func photoHoverOverlay(_ photo: PhotoItem, palette: ThemePalette) -> some View {
        ZStack {
            Color.black.opacity(0.45)
            AlbumFlowLayout(spacing: 6) {
                if canManagePhoto(photo) {
                    hoverChip(icon: "pencil", title: "备注") {
                        swallowNextTap()
                        openDesc(photo)
                    }
                }
                if canManagePhoto(photo) && aiAvailable {
                    hoverChip(icon: "sparkles", title: "AI 生成") {
                        swallowNextTap()
                        openAiCaption(photo)
                    }
                }
                if canEditPhotoAudience(photo) {
                    hoverChip(icon: "square.and.arrow.up", title: "分享") {
                        swallowNextTap()
                        openPhotoAudience(photo)
                    }
                }
                if canManagePhoto(photo) {
                    hoverChip(icon: "trash", title: "删除") {
                        swallowNextTap()
                        requestPhotoDelete(photo)
                    }
                }
            }
            .padding(6)
        }
    }

    private func hoverChip(icon: String, title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 3) {
                Image(systemName: icon)
                    .font(.system(size: 11, weight: .semibold))
                Text(title)
                    .font(.system(size: 12))
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(Color.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }

    private func photoMetaRow(_ photo: PhotoItem, palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            if let location = photo.location, !location.isEmpty {
                HStack(spacing: 2) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 10))
                    Text(location)
                        .font(.system(size: 11))
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
            }
            if let takenAt = photo.takenAt, !takenAt.isEmpty {
                HStack(spacing: 2) {
                    Image(systemName: "clock")
                        .font(.system(size: 10))
                    Text(AlbumDate.dateTime(takenAt))
                        .font(.system(size: 11))
                        .lineLimit(1)
                }
            }
        }
        .foregroundStyle(palette.textSecondary)
    }

    private func hasPhotoMeta(_ photo: PhotoItem) -> Bool {
        let hasLocation = !(photo.location ?? "").isEmpty
        let hasTime = !(photo.takenAt ?? "").isEmpty
        return hasLocation || hasTime
    }

    private func photoList(palette: ThemePalette) -> some View {
        LazyVStack(alignment: .leading, spacing: 6) {
            ForEach(photos) { photo in
                photoListRow(photo, palette: palette)
                    .accessibilityFocused($focusedPhoto, equals: photo.id)
            }
        }
    }

    @ViewBuilder
    private func photoListRow(_ photo: PhotoItem, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedIds.contains(photo.id)
        let hovered = hoveredPhotoId == photo.id && !mobile
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        let base = HStack(spacing: 12) {
            if selectMode {
                AlbumPickBadge(on: selected, size: 22)
            }

            ZStack(alignment: .topTrailing) {
                AlbumThumbnailView(url: photo.url, alt: photoAlt(photo), size: 28, publicAccess: publicAccess)
                    .frame(width: 56, height: 56)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                if let live = photo.liveVideoUrl, !live.isEmpty {
                    liveBadge
                        .padding(8)
                }
            }
            .frame(width: 56, height: 56)

            VStack(alignment: .leading, spacing: 2) {
                Text(photoRowTitle(photo))
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text(photoRowMeta(photo))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if !selectMode && canManagePhoto(photo) {
                Button {
                    swallowNextTap()
                    requestPhotoDelete(photo)
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .frame(width: 28, height: 28)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除")
            }
        }
        .padding(.vertical, 8)
        .padding(.horizontal, 12)
        .background {
            if selected {
                palette.leafWash
            } else {
                ZStack {
                    cardBackground(palette, radius: 12)
                    if hovered {
                        palette.brand.opacity(0.06)
                    }
                }
            }
        }
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(selected ? palette.leaf : palette.border, lineWidth: selected ? 1.5 : 1)
        )
        .contentShape(Rectangle())
        .onTapGesture { onPhotoClick(photo) }
        .onLongPressGesture(minimumDuration: 0.45, maximumDistance: 30) {
            handlePhotoLongPress(photo)
        }
        .onHover { inside in
            if inside {
                hoveredPhotoId = photo.id
            } else if hoveredPhotoId == photo.id {
                hoveredPhotoId = nil
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAddTraits(selected ? .isSelected : [])

        base
    }

    private func photoRowTitle(_ photo: PhotoItem) -> String {
        if let title = photo.title, !title.isEmpty { return title }
        if let desc = photo.description, !desc.isEmpty { return desc }
        return "未命名照片"
    }

    private func photoRowMeta(_ photo: PhotoItem) -> String {
        var parts: [String] = []
        if let uploader = photo.uploaderName, !uploader.isEmpty {
            parts.append(uploader)
        }
        let time = AlbumDate.dateTime(photo.takenAt)
        if !time.isEmpty {
            parts.append(time)
        } else if let location = photo.location, !location.isEmpty {
            parts.append(location)
        }
        return parts.joined(separator: " · ")
    }

    private func photoAlt(_ photo: PhotoItem) -> String {
        if let title = photo.title, !title.isEmpty { return title }
        if let desc = photo.description, !desc.isEmpty { return desc }
        return album?.name ?? ""
    }

    // MARK: - 多选与长按

    private func toggleSelect() {
        if selectMode {
            exitSelect()
        } else {
            selectMode = true
            selectedIds = []
        }
        selectedChildIds = []
    }

    private func exitSelect() {
        selectMode = false
        selectedIds = []
    }

    private func selectAllPhotos() {
        selectedIds = photos.map(\.id)
    }

    private func togglePickPhoto(_ id: Int64) {
        if let index = selectedIds.firstIndex(of: id) {
            selectedIds.remove(at: index)
        } else {
            selectedIds.append(id)
        }
    }

    private func swallowClick() -> Bool {
        if Date() < swallowUntil {
            swallowUntil = Date.distantPast
            return true
        }
        return false
    }

    private func swallowNextTap() {
        swallowUntil = Date().addingTimeInterval(0.5)
    }

    private func onPhotoClick(_ photo: PhotoItem) {
        if swallowClick() { return }
        if selectMode {
            togglePickPhoto(photo.id)
        } else {
            openViewer(photo)
        }
    }

    private func handlePhotoLongPress(_ photo: PhotoItem) {
        guard mobile, !isMapped, !readOnly, !selectMode else { return }
        UISelectionFeedbackGenerator().selectionChanged()
        swallowUntil = Date().addingTimeInterval(0.7)
        selectMode = true
        selectedIds = [photo.id]
        selectedChildIds = []
    }

    private func restorePhotoFocus() {
        defer { lastViewed = nil }
        guard let id = lastViewed, photos.contains(where: { $0.id == id }) else { return }
        // 双栏由外部相册列表保管滚动位置。独立窗口翻页后回到最后看的那张。
        if !inline, (!photos.indices.contains(viewerIndex) || photos[viewerIndex].id != id) {
            returnToPhoto = id
        }
        focusedPhoto = id
    }

    private func openViewer(_ photo: PhotoItem) {
        lastViewed = photo.id
        viewerIndex = max(photos.firstIndex(where: { $0.id == photo.id }) ?? 0, 0)
        activeCover = .viewer
    }

    // MARK: - 删除

    private func requestPhotoDelete(_ photo: PhotoItem) {
        confirm = .photo(photo)
    }

    private func requestBatchDelete() {
        let childIds = selectedChildIds
        let photoIds = selectedIds
        guard !childIds.isEmpty || !photoIds.isEmpty else { return }
        confirm = .batch(childIds: childIds, photoIds: photoIds)
    }

    private func confirmMessage(_ item: AlbumDetailConfirm) -> String {
        switch item {
        case .photo:
            return "确认删除这张照片？"
        case .batch(let childIds, let photoIds):
            return "确定删除所选 \(childIds.count) 个相册和 \(photoIds.count) 张照片？相册将连同内部照片一并删除（映射相册仅解除映射，设备文件不受影响），不可恢复。"
        }
    }

    @MainActor
    private func performConfirm(_ item: AlbumDetailConfirm) async {
        confirm = nil
        switch item {
        case .photo(let photo):
            await deletePhotoFromList(photo)
        case .batch(let childIds, let photoIds):
            await performBatchDelete(childIds: childIds, photoIds: photoIds)
        }
    }

    @MainActor
    private func deletePhotoFromList(_ photo: PhotoItem) async {
        do {
            try await env.api.deleteVoid("/photo/\(photo.id)")
            toast.show("已删除", style: .success)
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func deletePhotoFromViewer(_ target: PhotoItem) async -> Bool {
        do {
            try await env.api.deleteVoid("/photo/\(target.id)")
            toast.show("已删除", style: .success)
            Task { await load() }
            return true
        } catch {
            toast.show(apiMessage(error), style: .error)
            return false
        }
    }

    @MainActor
    private func performBatchDelete(childIds: [Int64], photoIds: [Int64]) async {
        batchDeleting = true
        defer { batchDeleting = false }
        do {
            for id in childIds {
                try await env.api.deleteVoid("/album/\(id)")
            }
            for id in photoIds {
                try await env.api.deleteVoid("/photo/\(id)")
            }
            toast.show("已删除", style: .success)
            selectedIds = []
            selectedChildIds = []
            selectMode = false
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    // MARK: - 移动

    private func openMoveDialog() {
        guard !isMapped && !readOnly else { return }
        moveAlbumId = nil
        moveAlbums = []
        moveError = nil
        moveLoading = true
        activeSheet = .move
        Task { await loadMoveAlbums() }
    }

    @MainActor
    private func loadMoveAlbums() async {
        moveLoading = true
        moveError = nil
        defer { moveLoading = false }
        do {
            let list: [AlbumSummary] = try await env.api.get("/album/list")
            let current = currentAlbumId
            moveAlbums = list.filter { $0.id != current }
        } catch {
            moveAlbums = []
            moveError = apiMessage(error)
        }
    }

    @MainActor
    private func onBatchMove() async {
        guard !moveMoving, !selectedIds.isEmpty, let targetId = moveAlbumId else { return }
        moveMoving = true
        moveError = nil
        defer { moveMoving = false }
        do {
            let moved: Int = try await env.api.put(
                "/photo/batch/move",
                body: AlbumMoveRequest(photoIds: Array(selectedIds), albumId: targetId)
            )
            toast.show("已移动 \(moved) 张照片", style: .success)
            activeSheet = nil
            exitSelect()
            selectedChildIds = []
            await load()
        } catch {
            moveError = apiMessage(error)
        }
    }

    // MARK: - 备注与 AI 标题描述

    private func openDesc(_ photo: PhotoItem) {
        descCurrentId = photo.id
        descTitle = photo.title ?? ""
        descValue = photo.description ?? ""
        descError = nil
        activeSheet = .desc
    }

    private func openAiCaption(_ photo: PhotoItem) {
        openDesc(photo)
        Task { await generateIntoEditor() }
    }

    @MainActor
    private func generateIntoEditor() async {
        guard let id = descCurrentId, !descGenerating else { return }
        descGenerating = true
        descError = nil
        defer { descGenerating = false }
        do {
            let result: AlbumAiPreviewResponse = try await env.api.post(
                "/photo/\(id)/ai-caption",
                query: [URLQueryItem(name: "preview", value: "true")],
                body: EmptyBody()
            )
            if let title = result.title, !title.isEmpty {
                descTitle = title
            }
            if let desc = result.description, !desc.isEmpty {
                descValue = desc
            }
        } catch {
            descError = apiMessage(error)
        }
    }

    @MainActor
    private func saveDesc() async {
        guard !descSaving, let id = descCurrentId else { return }
        descSaving = true
        descError = nil
        defer { descSaving = false }
        do {
            try await env.api.putVoid(
                "/photo/\(id)",
                body: PhotoUpdateRequest(title: descTitle, description: descValue)
            )
            toast.show("已保存", style: .success)
            activeSheet = nil
            await load()
        } catch {
            descError = apiMessage(error)
        }
    }

    @MainActor
    private func onAiCaptionSelected() async {
        guard !selectedIds.isEmpty, !aiBatchRunning else { return }
        if selectedIds.count > 20 {
            toast.show("一次最多生成 20 张，请分批选择", style: .warning)
            return
        }
        aiBatchRunning = true
        defer { aiBatchRunning = false }
        do {
            let result: AlbumAiBatchResponse = try await env.api.post(
                "/photo/batch/ai-caption",
                body: AlbumAiBatchRequest(photoIds: Array(selectedIds))
            )
            let updated = result.updated ?? 0
            let failed = result.failed ?? 0
            if failed > 0 {
                toast.show("生成完成 \(updated) 张，\(failed) 张失败", style: .warning)
            } else {
                toast.show("已为 \(updated) 张照片生成标题描述", style: .success)
            }
            exitSelect()
            selectedChildIds = []
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func loadAiCaptionState() async {
        guard loggedIn, token.isEmpty, !readOnly else {
            aiAvailable = false
            return
        }
        do {
            let state: AlbumAiStatusResponse = try await env.api.get("/photo/ai-caption")
            aiAvailable = state.available ?? false
            aiEnabled = state.enabled ?? false
        } catch {
            aiAvailable = false
        }
    }

    private func ensureAiCaptionState() {
        guard !aiCaptionLoaded else { return }
        aiCaptionLoaded = true
        Task { await loadAiCaptionState() }
    }

    // MARK: - 照片分享范围(亲友圈)

    private func openPhotoAudience(_ photo: PhotoItem) {
        guard canEditPhotoAudience(photo) else { return }
        photoAudiencePhotoId = photo.id
        photoAudienceLoading = true
        audienceError = nil
        activeSheet = .audience
        let store = photoShare
        Task {
            await store.load(env: env, contentId: photo.id, type: "photo", applyDefaults: false)
            if photoAudiencePhotoId == photo.id { photoAudienceLoading = false }
        }
    }

    @MainActor
    private func savePhotoAudience() async {
        guard !photoAudienceSaving, !photoAudienceLoading, photoShare.canShare, let id = photoAudiencePhotoId,
              let photo = photos.first(where: { $0.id == id }), canEditPhotoAudience(photo) else { return }
        photoAudienceSaving = true
        audienceError = nil
        defer { photoAudienceSaving = false }
        let picked = Array(photoShare.selected).sorted()
        do {
            let count = try await photoShare.save(env: env, type: "photo", id: id, targetIds: picked)
            activeSheet = nil
            await load()
            if !picked.isEmpty && count == 0 {
                toast.show("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
            } else {
                toast.show("已保存", style: .success)
            }
        } catch {
            audienceError = apiMessage(error)
        }
    }

    // MARK: - 映射刷新 / 分享链接

    @MainActor
    private func onRefresh() async {
        guard !refreshing, !readOnly, env.session.isOwner, let id = currentAlbumId else { return }
        refreshing = true
        defer { refreshing = false }
        do {
            let generation = env.session.sessionGeneration
            let run: AlbumRefreshTask = try await env.api.post("/album/\(id)/refresh", body: EmptyBody())
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            guard let taskId = run.taskId else {
                toast.show("未获得刷新任务编号，请重试", style: .error)
                return
            }
            toast.show("刷新已开始", style: .success)
            while !Task.isCancelled, generation == env.session.sessionGeneration, id == currentAlbumId {
                let progress: StorageSyncProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                guard !Task.isCancelled, generation == env.session.sessionGeneration, id == currentAlbumId else { return }
                if progress.isDone {
                    await load()
                    guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
                    toast.show(progress.message?.isEmpty == false ? progress.message! : "刷新完成", style: .success)
                    return
                }
                if progress.isFailed {
                    toast.show(progress.message?.isEmpty == false ? progress.message! : "刷新失败", style: .error)
                    return
                }
                try await Task.sleep(nanoseconds: 1_000_000_000)
            }
        } catch is CancellationError {
            return
        } catch {
            guard !Task.isCancelled else { return }
            toast.show(apiMessage(error), style: .error)
        }
    }

    private func copyAlbumShare() {
        guard !shareBase.isEmpty else { return }
        UIPasteboard.general.string = shareBase
        if UIPasteboard.general.string == shareBase {
            toast.show("分享链接已复制", style: .success)
        } else {
            toast.show("复制失败，请手动复制", style: .error)
        }
    }

    // MARK: - 上传(相册封面 / 照片 / 相机)

    private func openCoverPicker() {
        guard canManageAlbum, !coverUploading, !dropBusy else { return }
        pickerMode = .cover
        pickedItems = []
        pickerTarget = taskKey
        showPicker = true
    }

    private func openPhotoPicker() {
        guard canUpload, !uploading, !dropBusy else { return }
        pickerMode = .photos
        pickedItems = []
        pickerTarget = taskKey
        showPicker = true
    }

    private func onCapture() {
        guard canTakePhoto, !capturing, !dropBusy else { return }
        capturing = true
        pickerTarget = taskKey
        activeCover = .camera
    }

    @MainActor
    private func uploadPhotos(_ items: [PhotosPickerItem]) async {
        guard !uploading, pickerTarget == taskKey, let id = currentAlbumId, album?.id == id, canUpload else {
            pickedItems = []
            return
        }
        uploading = true
        let generation = env.session.sessionGeneration
        uploadedCount = 0
        defer {
            if generation == env.session.sessionGeneration, album?.id == id {
                uploading = false
                pickedItems = []
            }
        }
        // 普通上传没有按内容去重契约。逐张确认，结果不明时停止并由用户核对。
        for item in items {
            guard generation == env.session.sessionGeneration, id == album?.id, canUpload else { return }
            guard let file = await multipartFile(from: item, field: "files", prefix: "photo") else {
                guard generation == env.session.sessionGeneration, id == album?.id else { return }
                toast.show("已上传 \(uploadedCount) 张，下一张无法读取，请重新选择。", style: .error)
                break
            }
            guard generation == env.session.sessionGeneration, id == album?.id, canUpload else { return }
            do {
                try await AlbumUploadReceipt.upload(file, albumId: id, api: env.api)
                guard generation == env.session.sessionGeneration, id == album?.id else { return }
                uploadedCount += 1
            } catch {
                guard generation == env.session.sessionGeneration, id == album?.id else { return }
                toast.show("已确认 \(uploadedCount) 张，请核对相册后再上传剩余照片。\(apiMessage(error))", style: .error)
                break
            }
        }
        if uploadedCount == items.count { toast.show("上传成功", style: .success) }
        await load()
    }

    @MainActor
    private func uploadCover(_ item: PhotosPickerItem) async {
        guard !coverUploading, pickerTarget == taskKey, let id = currentAlbumId, album?.id == id, canManageAlbum else {
            pickedItems = []
            return
        }
        let generation = env.session.sessionGeneration
        coverUploading = true
        defer {
            if generation == env.session.sessionGeneration, album?.id == id {
                coverUploading = false
                pickedItems = []
                pickerMode = .photos
            }
        }
        guard let file = await multipartFile(from: item, field: "file", prefix: "cover") else {
            guard generation == env.session.sessionGeneration, id == album?.id else { return }
            toast.show("上传失败", style: .error)
            return
        }
        guard generation == env.session.sessionGeneration, album?.id == id, canManageAlbum else { return }
        do {
            try await env.api.uploadVoid("/album/\(id)/cover", files: [file])
            guard generation == env.session.sessionGeneration, album?.id == id else { return }
            toast.show("保存成功", style: .success)
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func uploadCaptured(_ image: UIImage) async {
        let generation = env.session.sessionGeneration
        defer {
            if generation == env.session.sessionGeneration, currentAlbumId == album?.id { capturing = false }
        }
        guard pickerTarget == taskKey, canTakePhoto, let id = currentAlbumId, album?.id == id,
              let jpeg = image.jpegData(compressionQuality: 0.85) else {
            toast.show("拍照上传没有成功，请再试一次", style: .error)
            return
        }
        let file = MultipartFile(
            field: "files",
            filename: "photo-\(UUID().uuidString).jpg",
            mimeType: "image/jpeg",
            data: jpeg
        )
        do {
            try await AlbumUploadReceipt.upload(file, albumId: id, api: env.api)
            guard generation == env.session.sessionGeneration, id == album?.id else { return }
            toast.show("上传成功", style: .success)
        } catch {
            guard generation == env.session.sessionGeneration, id == album?.id else { return }
            toast.show("未确认上传，请先核对相册。\(apiMessage(error))", style: .error)
        }
        await load()
    }

    private func multipartFile(from item: PhotosPickerItem, field: String, prefix: String) async -> MultipartFile? {
        guard let type = item.supportedContentTypes.first(where: { $0.conforms(to: .image) }),
              let data = try? await item.loadTransferable(type: Data.self), !data.isEmpty else { return nil }
        let ext = type.preferredFilenameExtension ?? "jpg"
        let mime = type.preferredMIMEType ?? "image/jpeg"
        return MultipartFile(
            field: field,
            filename: "\(prefix)-\(UUID().uuidString).\(ext)",
            mimeType: mime,
            data: data
        )
    }

    // MARK: - 加载

    @MainActor
    private func resetAndLoad() async {
        album = nil
        photos = []
        children = []
        parents = []
        sharedFrom = nil
        readOnly = true
        loadError = false
        selectMode = false
        selectedIds = []
        selectedChildIds = []
        activeCover = nil
        lastViewed = nil
        returnToPhoto = nil
        focusedPhoto = nil
        activeSheet = nil
        showPicker = false
        pickerTarget = ""
        pickedItems = []
        uploading = false
        capturing = false
        coverUploading = false
        hoveredPhotoId = nil
        hoveredChildId = nil
        aiAvailable = false
        aiEnabled = false
        aiCaptionLoaded = false
        aiBatchRunning = false
        descGenerating = false
        descSaving = false
        moveLoading = false
        moveMoving = false
        moveError = nil
        photoAudiencePhotoId = nil
        photoAudienceLoading = false
        photoAudienceSaving = false
        audienceError = nil
        consumedPhotoShareId = nil
        await load()
    }

    @MainActor
    private func load() async {
        loadSequence += 1
        let sequence = loadSequence
        loading = true
        loadError = false
        defer {
            if sequence == loadSequence {
                loading = false
            }
        }
        do {
            let data: AlbumDetailResponse
            if !token.isEmpty {
                data = try await env.http.get("/album/shared/\(token)")
            } else if let id = currentAlbumId {
                if publicAccess {
                    data = try await env.http.get("/album/\(id)")
                } else {
                    data = try await env.api.get("/album/\(id)")
                }
            } else {
                loadError = true
                return
            }
            guard !Task.isCancelled, sequence == loadSequence else { return }
            album = data.album
            photos = data.photos
            children = data.children ?? []
            parents = data.parents ?? []
            sharedFrom = data.sharedFrom
            readOnly = publicAccess || data.readOnly == true || data.sharedFrom != nil
            if data.album.id != 0, !publicAccess {
                AlbumMemory.writeActive(data.album.id, user: user)
            }
            openPhotoQueryIfNeeded()
            ensureAiCaptionState()
        } catch {
            if sequence == loadSequence {
                loadError = true
            }
        }
    }

    private func openPhotoQueryIfNeeded() {
        guard let shareId = photoShareId, !shareId.isEmpty, !inline else { return }
        guard consumedPhotoShareId != shareId else { return }
        guard let index = photos.firstIndex(where: { AlbumShareLink.shareId($0.id) == shareId }) else { return }
        consumedPhotoShareId = shareId
        viewerIndex = index
        activeCover = .viewer
    }

    // MARK: - Sheet / Cover 内容

    @ViewBuilder
    private func sheetContent(_ sheet: AlbumDetailSheet, palette: ThemePalette) -> some View {
        switch sheet {
        case .move:
            moveSheet(palette: palette)
        case .desc:
            descSheet(palette: palette)
        case .audience:
            audienceSheet(palette: palette)
        }
    }

    private func moveSheet(palette: ThemePalette) -> some View {
        AlbumMoveDialogView(
            albums: moveAlbums,
            loading: moveLoading,
            moving: moveMoving,
            errorText: moveError,
            selectedId: $moveAlbumId,
            onCancel: {
                guard !moveMoving else { return }
                activeSheet = nil
            },
            onConfirm: {
                Task { await onBatchMove() }
            }
        )
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(moveMoving)
    }

    private func descSheet(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            Text("编辑照片备注")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity)
                .padding(.top, 18)
                .padding(.bottom, 12)

            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    VStack(alignment: .trailing, spacing: 4) {
                        TextField("给这张照片起个标题（可选）", text: $descTitle)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 9)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                            .onChange(of: descTitle) { _, next in
                                if next.count > 100 {
                                    descTitle = String(next.prefix(100))
                                }
                            }
                        Text("\(descTitle.count)/100")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                    }

                    ZStack(alignment: .topLeading) {
                        if descValue.isEmpty {
                            Text("写点什么吧")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.textTertiary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 12)
                                .allowsHitTesting(false)
                        }
                        TextEditor(text: $descValue)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 96, maxHeight: 140)
                            .padding(6)
                    }
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )

                    if let descError, !descError.isEmpty {
                        Text(descError)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            }

            HStack(spacing: 8) {
                if aiAvailable {
                    hButton(
                        "AI 生成",
                        symbol: "sparkles",
                        loading: descGenerating,
                        palette: palette,
                        disabled: descGenerating || descSaving
                    ) {
                        Task { await generateIntoEditor() }
                    }
                    Spacer(minLength: 8)
                } else {
                    Spacer(minLength: 0)
                }
                hButton("取消", palette: palette, disabled: descSaving) {
                    activeSheet = nil
                }
                hButton("保存", kind: .primary, loading: descSaving, palette: palette, disabled: descGenerating) {
                    Task { await saveDesc() }
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .frame(maxWidth: 480, maxHeight: .infinity, alignment: .top)
        .frame(maxWidth: .infinity)
        .background {
            sheetBackground(palette)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(descSaving)
    }

    private func audienceSheet(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            Text("分享给哪些家庭")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity)
                .padding(.top, 18)
                .padding(.bottom, 12)

            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if photoAudienceLoading {
                        HStack {
                            Spacer()
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.brand)
                            Spacer()
                        }
                        .padding(.vertical, 30)
                    } else if photoShare.canShare {
                        AlbumAudiencePickerView(store: photoShare, disabled: photoAudienceSaving)
                        if let err = photoShare.errorText, !err.isEmpty {
                            Text(err)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.danger)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    } else {
                        Text("暂不可分享至圈外")
                            .font(.system(size: 13))
                            .lineSpacing(3)
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                        if let err = photoShare.errorText, !err.isEmpty {
                            Text(err)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.danger)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }

                    if let audienceError, !audienceError.isEmpty {
                        Text(audienceError)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            }

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                hButton("取消", palette: palette, disabled: photoAudienceSaving) {
                    activeSheet = nil
                }
                hButton(
                    "保存",
                    kind: .primary,
                    loading: photoAudienceSaving,
                    palette: palette,
                    disabled: photoAudienceLoading || !photoShare.canShare
                ) {
                    Task { await savePhotoAudience() }
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .frame(maxWidth: 420, maxHeight: .infinity, alignment: .top)
        .frame(maxWidth: .infinity)
        .background {
            sheetBackground(palette)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(photoAudienceSaving)
    }

    @ViewBuilder
    private func coverContent(_ cover: AlbumDetailCover, palette: ThemePalette) -> some View {
        switch cover {
        case .camera:
            MobileCameraPicker { image in
                activeCover = nil
                if let image {
                    Task { await uploadCaptured(image) }
                } else {
                    capturing = false
                }
            }
            .ignoresSafeArea()
        case .viewer:
            if photos.isEmpty {
                Color.black
                    .ignoresSafeArea()
                    .onAppear { activeCover = nil }
            } else {
                AlbumPhotoViewer(
                    photos: $photos,
                    initialIndex: viewerIndex,
                    shareOf: { AlbumShareLink.destination(album: album, photo: $0, sharedLink: !token.isEmpty) },
                    publicAccess: publicAccess,
                    canDelete: { canManagePhoto($0) },
                    onDelete: { target in await deletePhotoFromViewer(target) },
                    toastState: toast,
                    palette: palette,
                    onViewed: { lastViewed = $0 }
                )
            }
        }
    }

    @ViewBuilder
    private func cardBackground(_ palette: ThemePalette, radius: CGFloat) -> some View {
        if palette.isWarm {
            WarmPaperSurfaceBackground(palette: palette)
        } else {
            palette.card
        }
    }

    @ViewBuilder
    private func sheetBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmPaperBackground(palette: palette, washOpacity: 0.88)
                .ignoresSafeArea()
        } else {
            palette.background.ignoresSafeArea()
        }
    }
}

// MARK: - 弹窗选择器

private struct AlbumMoveDialogView: View {
    @Environment(AppEnvironment.self) private var env

    let albums: [AlbumSummary]
    let loading: Bool
    let moving: Bool
    let errorText: String?
    @Binding var selectedId: Int64?
    let onCancel: () -> Void
    let onConfirm: () -> Void

    @State private var query = ""

    private var filtered: [AlbumSummary] {
        let keyword = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if keyword.isEmpty { return albums }
        return albums.filter { $0.name.lowercased().contains(keyword) }
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            Text("移动到相册")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity)
                .padding(.top, 18)
                .padding(.bottom, 12)

            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 6) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        TextField("选择目标相册", text: $query)
                            .textFieldStyle(.plain)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                        if !query.isEmpty {
                            Button {
                                query = ""
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("清除")
                        }
                    }
                    .padding(.horizontal, 10)
                    .frame(height: 34)
                    .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )

                    if let errorText, !errorText.isEmpty {
                        Text(errorText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                            .fixedSize(horizontal: false, vertical: true)
                    }

                    if loading {
                        HStack {
                            Spacer()
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.brand)
                            Spacer()
                        }
                        .padding(.vertical, 28)
                    } else if filtered.isEmpty {
                        Text("暂无数据")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 28)
                    } else {
                        LazyVStack(spacing: 0) {
                            ForEach(filtered) { album in
                                Button {
                                    selectedId = album.id
                                } label: {
                                    HStack(spacing: 8) {
                                        Text(album.name)
                                            .font(.system(size: 14))
                                            .foregroundStyle(selectedId == album.id ? palette.leafInk : palette.text)
                                            .lineLimit(1)
                                            .truncationMode(.tail)
                                        Spacer(minLength: 0)
                                        if selectedId == album.id {
                                            Image(systemName: "checkmark")
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundStyle(palette.leafInk)
                                        }
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 9)
                                    .background(
                                        selectedId == album.id ? palette.leafWash : Color.clear,
                                        in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                                    )
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(selectedId == album.id ? [.isSelected] : [])
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            }

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                Button("取消", action: onCancel)
                    .buttonStyle(AlbumButtonStyle(palette: palette, kind: .ghost, compact: true))
                    .disabled(moving)
                Button(action: onConfirm) {
                    HStack(spacing: 5) {
                        if moving {
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.brandText)
                                .scaleEffect(0.72)
                                .frame(width: 12, height: 12)
                        }
                        Text("确定")
                    }
                }
                .buttonStyle(AlbumButtonStyle(palette: palette, kind: .primary, compact: true))
                .disabled(loading || moving || selectedId == nil)
                .opacity(selectedId == nil ? 0.45 : 1)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .frame(maxWidth: 420, maxHeight: .infinity, alignment: .top)
        .frame(maxWidth: .infinity)
        .background {
            if palette.isWarm {
                WarmPaperBackground(palette: palette, washOpacity: 0.88)
                    .ignoresSafeArea()
            } else {
                palette.background.ignoresSafeArea()
            }
        }
    }
}

// MARK: - 私有类型

private enum AlbumPickerMode {
    case photos
    case cover
}

private enum AlbumDetailSheet: String, Identifiable {
    case move
    case desc
    case audience

    var id: String { rawValue }
}

private enum AlbumDetailCover: String, Identifiable {
    case viewer
    case camera

    var id: String { rawValue }
}

private enum AlbumDetailConfirm {
    case photo(PhotoItem)
    case batch(childIds: [Int64], photoIds: [Int64])
}

private struct AlbumRefreshTask: Decodable {
    let taskId: Int64?
}
