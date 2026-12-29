import SwiftUI
import UIKit

/// 相册列表页:对应 Web `views/album/Album.vue`。
/// - 桌面:搜索/来源/可见范围筛选 + 网格/列表切换 + 宽屏双栏(左 280px 相册行、右内嵌详情);
/// - 手机:搜索独占一行、两个筛选并排、操作收进「更多」,长按相册进多选;
/// - 创建/编辑/删除/解除映射/批量删除、从设备同步、照片瀑布、手机备份入口、分享收件箱与回收站入口。
struct AlbumListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var albums: [AlbumSummary] = []
    @State private var loading = false
    @State private var loadError = false
    @State private var searchKeyword = ""
    @State private var sourceFilter = ""
    @State private var visibilityFilter = ""
    @State private var viewMode: AlbumViewMode
    @Environment(\.chatDockInset) private var chatDockInset
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var selectMode = false
    @State private var selectedIds: [Int64] = []
    @State private var batchDeleting = false

    @State private var activeAlbumId: Int64?
    @State private var panelClosed = false
    @State private var hoveredAlbumId: Int64?
    @State private var hoveredPaneId: Int64?

    @State private var editorTarget: AlbumEditorTarget?
    @State private var showSync = false
    @State private var showCascade = false
    @State private var confirm: AlbumListConfirm?
    @State private var detailReload = 0
    @State private var toast = AlbumToastState()

    init(initialCascade: Bool = false) {
        _showCascade = State(initialValue: initialCascade)
        _viewMode = State(initialValue: AlbumMemory.viewMode("album"))
    }

    // MARK: - 派生数据(与 Web computed 同口径)

    private var loggedIn: Bool { env.session.isLoggedIn }
    private var isOwner: Bool { env.session.isOwner }
    private var user: AuthUser? { env.session.user }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var wideList: Bool { env.layout.isWide && !selectMode }
    private var narrowDetail: Bool {
        !wideList && !selectMode && activeAlbumId != nil && env.router.albumPanel == activeAlbumId
    }
    private var backupAvailable: Bool { loggedIn } // 原生壳恒为真:与 Web `isNativeApp() && isLoggedIn` 一致

    private var topAlbums: [AlbumSummary] {
        let keyword = searchKeyword.lowercased()
        return albums.filter { album in
            guard album.parentId == nil else { return false }
            if !keyword.isEmpty, !album.name.lowercased().contains(keyword) { return false }
            if !visibilityFilter.isEmpty, album.normalizedVisibility != visibilityFilter { return false }
            if sourceFilter == "LOCAL" {
                if album.sourceDeviceId != nil { return false }
            } else if !sourceFilter.isEmpty {
                if album.sourceDeviceId.map(String.init) != sourceFilter { return false }
            }
            return true
        }
    }

    private var sourceFilterOptions: [AlbumFilterOption] {
        var options = [
            AlbumFilterOption(value: "", label: "全部来源"),
            AlbumFilterOption(value: "LOCAL", label: "本地上传")
        ]
        var seen = Set<String>()
        for album in albums {
            guard let id = album.sourceDeviceId, id != 0,
                  let name = album.sourceDeviceName, !name.isEmpty else { continue }
            let key = String(id)
            if seen.insert(key).inserted {
                options.append(AlbumFilterOption(value: key, label: name))
            }
        }
        return options
    }

    private var visibilityFilterOptions: [AlbumFilterOption] {
        var options = [AlbumFilterOption(value: "", label: "全部类型")]
        for code in AlbumVisibility.options {
            options.append(AlbumFilterOption(value: code, label: AlbumVisibility.label(code)))
        }
        return options
    }

    private var activeAlbum: AlbumSummary? {
        guard let activeAlbumId else { return nil }
        return albums.first(where: { $0.id == activeAlbumId })
    }

    private var emptyText: String {
        loggedIn ? "还没有相册，去创建一个吧" : "暂无公开相册"
    }

    private func canManage(_ album: AlbumSummary) -> Bool {
        album.canManage(user: user, isLoggedIn: loggedIn, isOwner: isOwner)
    }

    // MARK: - 页面

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .top) {
            if wideList || narrowDetail {
                wideLayout(palette: palette)
            } else {
                nonWideLayout(palette: palette)
            }

            VStack(spacing: 0) {
                AlbumToastView(state: toast, palette: palette)
                Spacer(minLength: 0)
            }
            .padding(.top, 8)
            .zIndex(50)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("相册")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .onChange(of: viewMode) { _, next in
            AlbumMemory.setViewMode("album", next)
        }
        .onChange(of: wideList) { _, wide in
            if wide { syncWideSelection() }
        }
        .onChange(of: activeAlbumId) { old, next in
            if old != nil, old != next {
                env.router.albumPhotoAnchor = nil
                if env.router.albumPanel != nil { env.router.albumPanel = next }
            }
        }
        .onChange(of: topAlbums.map(\.id)) { _, _ in
            if wideList { syncWideSelection() }
        }
        .sheet(item: $editorTarget) { target in
            AlbumEditorView(existing: target.album, toastState: toast) {
                detailReload += 1
                Task {
                    await load()
                    if wideList { syncWideSelection() }
                }
            }
        }
        .sheet(isPresented: $showSync) {
            AlbumSyncDialog(toastState: toast) {
                detailReload += 1
                Task {
                    await load()
                    if wideList { syncWideSelection() }
                }
            }
        }
        .fullScreenCover(isPresented: $showCascade) {
            AlbumCascadeView()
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

    // MARK: - 宽屏双栏

    private func wideLayout(palette: ThemePalette) -> some View {
        @Bindable var router = env.router
        return VStack(spacing: 0) {
            if wideList {
                VStack(alignment: .leading, spacing: 12) {
                    if !palette.isWarm {
                        breadcrumb(palette: palette)
                    }
                    toolbarContainer(palette: palette)
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .frame(maxWidth: 1560)
                .frame(maxWidth: .infinity)
            } else {
                Button(action: clearActive) {
                    Label("全部相册", systemImage: "chevron.left")
                        .font(.subheadline)
                        .foregroundStyle(palette.brand)
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .frame(maxWidth: .infinity, alignment: .leading)
            }

            GeometryReader { geo in
                HStack(alignment: .top, spacing: 16) {
                    if wideList {
                        ScrollView {
                            widePane(palette: palette)
                        }
                        .frame(width: min(280, max(196, geo.size.width * 0.26)))
                        .frame(maxHeight: .infinity)
                        .scrollIndicators(.hidden)
                    }

                    ScrollView {
                        wideDetailPane(palette: palette)
                    }
                    .scrollPosition(id: $router.albumPhotoAnchor, anchor: .top)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .scrollIndicators(.hidden)
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 12)
                .frame(maxWidth: 1560)
                .frame(maxWidth: .infinity)
                .frame(width: geo.size.width, height: geo.size.height)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    @ViewBuilder
    private func widePane(palette: ThemePalette) -> some View {
        if !topAlbums.isEmpty {
            LazyVStack(alignment: .leading, spacing: 4) {
                ForEach(topAlbums) { album in
                    paneRow(album, palette: palette)
                }
            }
            .padding(.bottom, 8)
        } else if loadError {
            AlbumLoadErrorView {
                Task { await load() }
            }
        } else if loading && albums.isEmpty {
            LoadingBlock()
        } else if !loading {
            emptyBlock(emptyText, compact: true, palette: palette)
        }
    }

    private func paneRow(_ album: AlbumSummary, palette: ThemePalette) -> some View {
        let active = album.id == activeAlbumId
        let hovered = hoveredPaneId == album.id
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        return Button {
            selectAlbum(album.id)
        } label: {
            HStack(spacing: 10) {
                AlbumThumbnailView(
                    url: album.coverPath,
                    alt: album.name,
                    size: 28,
                    publicAccess: !loggedIn
                )
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    Text(album.name)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    if let shared = album.sharedFrom, !shared.displayName.isEmpty {
                        Text("来自 \(shared.displayName)")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.accent)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                    Text("\(album.displayPhotoCount) 张")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, 7)
            .padding(.horizontal, 9)
            .background {
                if active {
                    shape.fill(palette.leafWash)
                } else if hovered {
                    shape.fill(palette.brand.opacity(0.06))
                } else {
                    shape.fill(Color.clear)
                }
            }
            .overlay(
                shape.strokeBorder(active ? palette.leaf : Color.clear, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { inside in
            if inside {
                hoveredPaneId = album.id
            } else if hoveredPaneId == album.id {
                hoveredPaneId = nil
            }
        }
        .accessibilityLabel("\(album.name)，\(album.displayPhotoCount) 张")
        .accessibilityAddTraits(active ? [.isSelected] : [])
    }

    @ViewBuilder
    private func wideDetailPane(palette: ThemePalette) -> some View {
        if let id = activeAlbumId {
            let active = activeAlbum
            let manageable = active.map { canManage($0) } ?? false
            AlbumDetailView(
                albumId: id,
                inline: true,
                reloadToken: detailReload,
                toastState: toast,
                onOpenAlbum: { childId in
                    selectAlbum(childId)
                },
                onClose: {
                    clearActive()
                },
                onEditAlbum: manageable ? {
                    if let album = activeAlbum { openEditor(album) }
                } : nil,
                onDeleteAlbum: manageable ? {
                    if let album = activeAlbum { confirm = .delete(album) }
                } : nil
            )
        } else {
            let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
            ZStack {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    palette.card
                }
                Text("从左侧选择一个相册")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            .frame(maxWidth: .infinity, minHeight: 240)
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
    }

    // MARK: - 非宽屏(手机 / 窄桌面)

    private func nonWideLayout(palette: ThemePalette) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if !mobile && !palette.isWarm {
                    breadcrumb(palette: palette)
                }
                toolbarContainer(palette: palette)
                    .padding(.horizontal, mobile ? 0 : 0)
                nonWideContent(palette: palette)
            }
            .padding(.horizontal, mobile ? 12 : 16)
            .padding(.top, 12)
            .padding(.bottom, 28)
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.immediately)
        .refreshable { await load() }
    }

    @ViewBuilder
    private func nonWideContent(palette: ThemePalette) -> some View {
        if !topAlbums.isEmpty {
            if viewMode == .list {
                LazyVStack(alignment: .leading, spacing: 6) {
                    ForEach(topAlbums) { album in
                        albumListRow(album, palette: palette)
                    }
                }
            } else {
                albumGrid(palette: palette)
            }
        } else if loadError {
            AlbumLoadErrorView {
                Task { await load() }
            }
            .padding(.vertical, 8)
        } else if loading && albums.isEmpty {
            LoadingBlock()
        } else {
            emptyBlock(emptyText, compact: false, palette: palette)
        }
    }

    private func albumGrid(palette: ThemePalette) -> some View {
        let spacing: CGFloat = palette.isWarm ? 18 : (mobile ? 10 : 16)
        let columns: [GridItem] = mobile
            ? [
                GridItem(.flexible(), spacing: spacing, alignment: .top),
                GridItem(.flexible(), spacing: spacing, alignment: .top)
            ]
            : [GridItem(.adaptive(minimum: 220, maximum: .infinity), spacing: spacing, alignment: .top)]
        let items = topAlbums
        // 手机双列右下角的删除按钮需能完整滚到浮标上方。
        let clearDock = mobile && !selectMode && items.count.isMultiple(of: 2)
            && items.last.map { canManage($0) } == true
        return LazyVGrid(columns: columns, alignment: .leading, spacing: spacing) {
            ForEach(items) { album in
                albumGridCell(album, palette: palette)
            }
        }
        .padding(.bottom, clearDock ? max(0, chatDockInset - 28) : 0)
    }

    // MARK: - 网格卡片

    @ViewBuilder
    private func albumGridCell(_ album: AlbumSummary, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedIds.contains(album.id)
        let hovered = hoveredAlbumId == album.id && !mobile
        let manageable = canManage(album)
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        let card = VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 0) {
                albumCover(album, selected: selected, palette: palette)
                VStack(alignment: .leading, spacing: 0) {
                    Text(album.name)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .truncationMode(.tail)
                    Text(AlbumDate.shortDate(album.createdAt))
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 4)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, palette.isWarm ? 4 : 14)
                .padding(.top, 14)
                .padding(.bottom, 6)
            }
            .contentShape(Rectangle())
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityAddTraits(selected ? .isSelected : [])
            .modifier(ExclusivePress(
                canHold: mobile && !selectMode,
                tap: { onAlbumClick(album) }, hold: { handleLongPress(album) }
            ))

            if !selectMode && manageable {
                HStack(spacing: 4) {
                    Button {
                        openEditor(album)
                    } label: {
                        Image(systemName: "pencil")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("编辑")
                    Button {
                        confirm = .delete(album)
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.danger)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除")
                }
                .frame(maxWidth: .infinity, alignment: mobile ? .center : .trailing)
                .padding(.horizontal, palette.isWarm ? 0 : 8)
                .padding(.vertical, 2)
            }
        }
        .padding(palette.isWarm ? (mobile ? 12 : 20) : 0)
        .background {
            if selected {
                shape.fill(palette.leafWash)
            } else if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(shape)
            } else {
                shape.fill(palette.card)
            }
        }
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(selected ? Color.clear : palette.border, lineWidth: 1)
        )
        .overlay {
            if selected {
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .inset(by: 1)
                    .strokeBorder(palette.leaf, lineWidth: 2)
            }
        }
        .offset(y: hovered && !selectMode && !reduceMotion ? -3 : 0)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.15), value: hovered)
        .onHover { inside in
            if inside {
                hoveredAlbumId = album.id
            } else if hoveredAlbumId == album.id {
                hoveredAlbumId = nil
            }
        }

        if palette.isWarm {
            card.warmShadow(palette, hover: hovered && !selectMode)
        } else if hovered && !selectMode {
            card.shadow(
                color: Color(red: 31 / 255, green: 58 / 255, blue: 95 / 255).opacity(0.15),
                radius: 24,
                x: 0,
                y: 8
            )
        } else {
            card
        }
    }

    @ViewBuilder
    private func albumCover(_ album: AlbumSummary, selected: Bool, palette: ThemePalette) -> some View {
        let aspect: CGFloat = palette.isWarm ? 1 : 4.0 / 3.0
        Color.clear
            .aspectRatio(aspect, contentMode: .fit)
            .overlay {
                AlbumThumbnailView(
                    url: album.coverPath,
                    alt: album.name,
                    size: 64,
                    publicAccess: !loggedIn
                )
            }
            .clipped()
            .overlay(alignment: .topLeading) {
                if selectMode {
                    AlbumPickBadge(on: selected, size: 24)
                        .padding(10)
                } else {
                    AlbumVisibilityBadge(code: album.normalizedVisibility)
                        .padding(10)
                }
            }
            .overlay(alignment: .topTrailing) {
                if let device = album.sourceDeviceName, !device.isEmpty {
                    HStack(spacing: 5) {
                        AlbumStatusDot(status: album.syncStatus, size: 7)
                        Text(device)
                            .font(.system(size: 11))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 2)
                    .background(Color.black.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .padding(10)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                Text("\(album.displayPhotoCount) 张")
                    .font(.system(size: 12))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 2)
                    .background(Color.black.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .padding(10)
            }
            .overlay(alignment: .bottomLeading) {
                if album.sharedFrom != nil || (album.childCount ?? 0) > 0 {
                    HStack(spacing: 4) {
                        if let shared = album.sharedFrom, !shared.displayName.isEmpty {
                            AlbumSharedFromBadge(shared: shared)
                        } else if let childCount = album.childCount, childCount > 0 {
                            Text("\(childCount) 个子相册")
                                .font(.system(size: 11))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 2)
                                .background(Color.black.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                    .padding(10)
                }
            }
    }

    // MARK: - 列表行

    private func albumListRow(_ album: AlbumSummary, palette: ThemePalette) -> some View {
        let selected = selectMode && selectedIds.contains(album.id)
        let hovered = hoveredAlbumId == album.id && !mobile
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        var meta = "\(album.displayPhotoCount) 张 · \(AlbumDate.shortDate(album.createdAt))"
        if let device = album.sourceDeviceName, !device.isEmpty {
            meta += " · \(device)"
        }

        let row = HStack(spacing: 12) {
            if selectMode {
                AlbumPickBadge(on: selected, size: 22)
            }
            AlbumThumbnailView(
                url: album.coverPath,
                alt: album.name,
                size: 28,
                publicAccess: !loggedIn
            )
            .frame(width: 56, height: 56)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text(album.name)
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text(meta)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if !selectMode {
                AlbumVisibilityBadge(code: album.normalizedVisibility)
            }
        }
        .padding(.vertical, 8)
        .padding(.horizontal, 12)
        .background {
            ZStack {
                if selected {
                    palette.leafWash
                } else {
                    if palette.isWarm {
                        WarmPaperSurfaceBackground(palette: palette)
                    } else {
                        palette.card
                    }
                    if hovered {
                        palette.brand.opacity(0.06)
                    }
                }
            }
        }
        .clipShape(shape)
        .overlay(
            shape.strokeBorder(
                selected ? palette.leaf : palette.border,
                lineWidth: selected ? 1.5 : 1
            )
        )
        .contentShape(Rectangle())
        .onHover { inside in
            if inside {
                hoveredAlbumId = album.id
            } else if hoveredAlbumId == album.id {
                hoveredAlbumId = nil
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .modifier(ExclusivePress(
            canHold: mobile && !selectMode,
            tap: { onAlbumClick(album) }, hold: { handleLongPress(album) }
        ))

        return row
    }

    // MARK: - 工具栏

    @ViewBuilder
    private func toolbarContainer(palette: ThemePalette) -> some View {
        Group {
            if selectMode {
                selectionToolbar(palette: palette)
            } else if mobile {
                mobileToolbar(palette: palette)
            } else {
                desktopToolbar(palette: palette)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperHeaderBackground(palette: palette)
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(palette.card)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
            }
        }
    }

    private func selectionToolbar(palette: ThemePalette) -> some View {
        let summary = "已选 \(selectedIds.count) 个相册"
        return Group {
            if mobile {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        Text(summary)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 0)
                        if batchDeleting {
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.brand)
                        }
                    }
                    HStack(spacing: 8) {
                        actionButton("全选", palette: palette, disabled: batchDeleting) {
                            selectAllVisible()
                        }
                        actionButton("取消选择", palette: palette, disabled: batchDeleting) {
                            exitSelect()
                        }
                        Spacer(minLength: 0)
                        actionButton("删除所选", kind: .danger, palette: palette, disabled: batchDeleting || selectedIds.isEmpty) {
                            requestBatchDelete()
                        }
                    }
                }
            } else {
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    Text(summary)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.trailing, 4)
                    if batchDeleting {
                        ProgressView()
                            .controlSize(.small)
                            .tint(palette.brand)
                    }
                    actionButton("全选", palette: palette, disabled: batchDeleting) {
                        selectAllVisible()
                    }
                    actionButton("取消选择", palette: palette, disabled: batchDeleting) {
                        exitSelect()
                    }
                    actionButton("删除所选", kind: .danger, palette: palette, disabled: batchDeleting || selectedIds.isEmpty) {
                        requestBatchDelete()
                    }
                }
            }
        }
    }

    private func mobileToolbar(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            searchField(palette: palette)
            HStack(spacing: 8) {
                filterMenu(
                    placeholder: "来源",
                    options: sourceFilterOptions,
                    selection: $sourceFilter,
                    width: nil,
                    palette: palette
                )
                filterMenu(
                    placeholder: "类型",
                    options: visibilityFilterOptions,
                    selection: $visibilityFilter,
                    width: nil,
                    palette: palette
                )
            }
            compactActions(palette: palette)
        }
    }

    private func compactActions(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Spacer(minLength: 0)
            moreMenu(palette: palette)
            if loggedIn {
                actionButton("新建相册", kind: .primary, palette: palette) {
                    openEditor(nil)
                }
            }
        }
    }

    private func desktopToolbar(palette: ThemePalette) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 10) {
                desktopFilters(palette: palette)
                Spacer(minLength: 8)
                desktopActions(palette: palette)
            }
            HStack(spacing: 10) {
                desktopFilters(palette: palette)
                compactActions(palette: palette)
            }
            // 平板窄分屏和带侧栏的竖屏按卡片实际可用宽度回退，保留「更多」里的完整操作。
            mobileToolbar(palette: palette)
        }
    }

    private func desktopFilters(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            searchField(palette: palette, width: 200)
            filterMenu(
                placeholder: "来源",
                options: sourceFilterOptions,
                selection: $sourceFilter,
                width: 150,
                palette: palette
            )
            filterMenu(
                placeholder: "类型",
                options: visibilityFilterOptions,
                selection: $visibilityFilter,
                width: 120,
                palette: palette
            )
        }
    }

    private func desktopActions(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            if !wideList {
                AlbumViewToggle(mode: $viewMode)
            }
            if loggedIn {
                actionButton("照片瀑布", palette: palette) {
                    showCascade = true
                }
            }
            if loggedIn && !topAlbums.isEmpty {
                actionButton("选择", palette: palette) {
                    toggleSelect()
                }
            }
            if isOwner {
                actionButton("从设备同步", palette: palette) {
                    showSync = true
                }
            }
            if backupAvailable {
                actionButton("手机备份", palette: palette) {
                    openBackupSettings()
                }
            }
            Button {
                openRecycle()
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.text)
                    .frame(width: 44, height: 44)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("回收站")
            if loggedIn {
                actionButton("分享到家庭", palette: palette) {
                    openShareInbox()
                }
            }
            if loggedIn {
                actionButton("新建相册", kind: .primary, palette: palette) {
                    openEditor(nil)
                }
            }
        }
    }

    private func moreMenu(palette: ThemePalette) -> some View {
        IhomyMenu("相册操作") {
            if loggedIn {
                IhomyMenuButton("照片瀑布") { showCascade = true }
                if !topAlbums.isEmpty {
                    IhomyMenuButton("选择") { toggleSelect() }
                }
                IhomyMenuButton("分享到家庭") { openShareInbox() }
            }
            if !wideList {
                IhomyMenuButton(viewMode == .grid ? "列表视图" : "网格视图") {
                    viewMode = viewMode == .grid ? .list : .grid
                }
            }
            if isOwner {
                IhomyMenuButton("从设备同步") { showSync = true }
            }
            if backupAvailable {
                IhomyMenuButton("手机备份") { openBackupSettings() }
            }
            IhomyMenuButton("回收站") { openRecycle() }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
                .frame(width: 44, height: 44)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
        }
        .accessibilityLabel("更多")
    }

    @ViewBuilder
    private func searchField(palette: ThemePalette, width: CGFloat? = nil) -> some View {
        let field = HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            TextField("搜索相册", text: $searchKeyword)
                .textFieldStyle(.plain)
                .font(.body)
                .frame(minHeight: 44)
                .foregroundStyle(palette.text)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
            if !searchKeyword.isEmpty {
                Button {
                    searchKeyword = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清除搜索")
            }
        }
        .padding(.horizontal, 10)
        .frame(minHeight: 44)
        .background(
            palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 1),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )

        if let width {
            field.frame(width: width)
        } else {
            field.frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder
    private func filterMenu(
        placeholder: String,
        options: [AlbumFilterOption],
        selection: Binding<String>,
        width: CGFloat?,
        palette: ThemePalette
    ) -> some View {
        let currentLabel = options.first(where: { $0.value == selection.wrappedValue })?.label ?? placeholder
        let menu = IhomyMenu(placeholder) {
            ForEach(options) { option in
                IhomyMenuButton {
                    selection.wrappedValue = option.value
                } label: {
                    if selection.wrappedValue == option.value {
                        Label(option.label, systemImage: "checkmark")
                    } else {
                        Text(option.label)
                    }
                }
            }
        } label: {
            HStack(spacing: 4) {
                Text(currentLabel)
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Spacer(minLength: 0)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
            }
            .padding(.horizontal, 10)
            .frame(minHeight: 44)
            .background(
                palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 1),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
        }
        .accessibilityLabel("\(placeholder)：\(currentLabel)")

        if let width {
            menu.frame(width: width)
        } else {
            menu.frame(maxWidth: .infinity)
        }
    }

    private func actionButton(
        _ title: String,
        kind: AlbumButtonKind = .ghost,
        palette: ThemePalette,
        disabled: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .frame(minHeight: 32)
        }
        .buttonStyle(AlbumButtonStyle(palette: palette, kind: kind, compact: true))
        .disabled(disabled)
        .opacity(disabled ? 0.45 : 1)
    }

    // MARK: - 空状态 / 面包屑

    private func emptyBlock(_ text: String, compact: Bool, palette: ThemePalette) -> some View {
        VStack(spacing: 10) {
            Image(systemName: "photo.on.rectangle.angled")
                .font(.system(size: compact ? 28 : 36, weight: .regular))
                .foregroundStyle(palette.textTertiary)
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, compact ? 28 : 40)
        .padding(.horizontal, 16)
    }

    private func breadcrumb(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "house.fill")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text("首页")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Text("/")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
            Text("相册")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.leafInk)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
        .padding(.horizontal, -16)
        .padding(.top, -12)
        .padding(.bottom, -2)
    }

    // MARK: - 数据加载 / 宽屏选中

    private func load() async {
        loading = true
        loadError = false
        do {
            let list: [AlbumSummary] = try await env.api.get("/album/list")
            albums = list
            if activeAlbumId == nil, !panelClosed, let saved = env.router.albumPanel,
               list.contains(where: { $0.id == saved }) { activeAlbumId = saved }
        } catch {
            loadError = true
        }
        loading = false
        if wideList {
            syncWideSelection()
        }
    }

    private func syncWideSelection() {
        guard wideList, !panelClosed else { return }
        let saved = activeAlbumId ?? AlbumMemory.readActive(user: user)
        activeAlbumId = AlbumMemory.preferredAlbum(albums: albums, roots: topAlbums, saved: saved)
    }

    private func selectAlbum(_ id: Int64) {
        panelClosed = false
        env.router.albumPanel = id
        if activeAlbumId == id { return }
        activeAlbumId = id
    }

    private func clearActive() {
        panelClosed = true
        env.router.albumPanel = nil
        env.router.albumPhotoAnchor = nil
        activeAlbumId = nil
    }

    // MARK: - 点击 / 长按 / 多选

    private func onAlbumClick(_ album: AlbumSummary) {
        if selectMode {
            togglePick(album)
        } else {
            AlbumNavigator.push(.albumDetail(album.id), env: env)
        }
    }

    private func handleLongPress(_ album: AlbumSummary) {
        guard mobile, !selectMode else { return }
        UISelectionFeedbackGenerator().selectionChanged()
        selectMode = true
        selectedIds = [album.id]
    }

    private func toggleSelect() {
        if selectMode {
            exitSelect()
        } else {
            selectMode = true
            selectedIds = []
        }
    }

    private func exitSelect() {
        selectMode = false
        selectedIds = []
    }

    private func togglePick(_ album: AlbumSummary) {
        guard album.readOnly != true else { return }
        if let index = selectedIds.firstIndex(of: album.id) {
            selectedIds.remove(at: index)
        } else {
            selectedIds.append(album.id)
        }
    }

    private func selectAllVisible() {
        selectedIds = topAlbums.filter { $0.readOnly != true }.map(\.id)
    }

    private func requestBatchDelete() {
        guard !selectedIds.isEmpty else { return }
        let targets = topAlbums.filter { selectedIds.contains($0.id) }
        let hasMapped = targets.contains { $0.sourceDeviceId != nil }
        confirm = .batchDelete(ids: selectedIds, count: selectedIds.count, hasMapped: hasMapped)
    }

    private func confirmMessage(_ item: AlbumListConfirm) -> String {
        switch item {
        case .delete(let album):
            if album.sourceDeviceId != nil {
                return "确认解除「\(album.name)」的映射？仅取消与\(album.sourceDeviceName ?? "")的关联，设备上的文件不受影响"
            }
            return "确认删除相册「\(album.name)」？相册内照片将一并删除"
        case .batchDelete(_, let count, let hasMapped):
            if hasMapped {
                return "所选 \(count) 项含映射相册：解除映射仅取消与设备的关联，设备文件不受影响；普通相册将连同照片删除。确定继续？"
            }
            return "确定删除所选 \(count) 项？相册内照片将一并删除，不可恢复"
        }
    }

    private func performConfirm(_ item: AlbumListConfirm) async {
        switch item {
        case .delete(let album):
            await deleteAlbum(album)
        case .batchDelete(let ids, _, _):
            await batchDelete(ids)
        }
    }

    private func deleteAlbum(_ album: AlbumSummary) async {
        do {
            try await env.api.deleteVoid("/album/\(album.id)")
            toast.show("已删除", style: .success)
            if activeAlbumId == album.id {
                clearActive()
            }
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    private func batchDelete(_ ids: [Int64]) async {
        batchDeleting = true
        defer { batchDeleting = false }
        do {
            for id in ids {
                try await env.api.deleteVoid("/album/\(id)")
            }
            toast.show("已删除", style: .success)
            if let activeAlbumId, ids.contains(activeAlbumId) {
                clearActive()
            }
            exitSelect()
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    // MARK: - 入口动作

    private func openEditor(_ album: AlbumSummary?) {
        editorTarget = AlbumEditorTarget(album: album)
    }

    private func openBackupSettings() {
        // Web 为 `/settings?tab=client`;原生路由无 tab 参数,进入设置页(见交付说明)。
        AlbumNavigator.push(.settings, env: env)
    }

    private func openShareInbox() {
        AlbumNavigator.push(.shareInbox, env: env)
    }

    private func openRecycle() {
        AlbumNavigator.push(.recycle, env: env)
    }
}

// MARK: - 列表页私有辅助类型

private struct AlbumFilterOption: Identifiable {
    let value: String
    let label: String
    var id: String { value }
}

private struct AlbumEditorTarget: Identifiable {
    let id = UUID()
    let album: AlbumSummary?
}

private enum AlbumListConfirm {
    case delete(AlbumSummary)
    case batchDelete(ids: [Int64], count: Int, hasMapped: Bool)
}
