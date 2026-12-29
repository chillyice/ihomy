import SwiftUI
import UIKit

/// 使用实际内容栏宽度，避免侧栏、分屏和辅助字号挤压书架详情。
enum LibraryColumnLayout {
    static func canSplit(width: CGFloat, wideWindow: Bool, accessibility: Bool) -> Bool {
        // 左侧书架至少 400，详情 320，栏间距 16，页面左右各留 24。
        wideWindow && !accessibility && width.isFinite && width >= 400 + 320 + 16 + 48
    }
}

/// 家庭书架:搜索/筛选/排序、网格与列表视图、宽屏双栏或手机详情弹窗、批量移动/删除、上传与阅读入口。
/// 对应 Web `LibraryList.vue`。
struct LibraryHomeView: View {
    @Environment(AppEnvironment.self) private var env
    let initialBookId: Int64?

    init(initialBookId: Int64? = nil) {
        self.initialBookId = initialBookId
    }

    @State private var books: [LibraryBook] = []
    @State private var total = 0
    @State private var page = 1
    @State private var loading = true
    @State private var loadError = false
    @State private var categories: [LibraryCategory] = []

    @State private var activeCategoryId: Int64?
    @State private var searchText = ""
    @FocusState private var searchFocused: Bool
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var shelfWidth: CGFloat?
    @State private var appliedKeyword = ""
    @State private var sortBy = "created"
    @State private var filterFormat = ""
    @State private var filterStatus = ""

    @AppStorage("ihomy.library.viewMode") private var viewMode = "grid"

    @State private var detailBookId: Int64?
    @State private var detailSheetTarget: LibraryDetailTarget?
    @State private var readerBook: LibraryBook?

    @State private var batchMode = false
    @State private var selectedIds: Set<Int64> = []
    @State private var lastLongPressAt = Date.distantPast

    @State private var showFilters = false
    @State private var showCategoryDialog = false
    @State private var moveTarget: LibraryMoveTarget?
    @State private var pendingDelete: LibraryBook?
    @State private var showDeleteConfirm = false
    @State private var showBatchDeleteConfirm = false

    @State private var shareBook: LibraryBook?
    @State private var showShareDialog = false
    @State private var shareSheetItem: LibraryShareItem?

    @State private var didLoad = false
    @State private var openedInitialBookId: Int64?
    @State private var listRevision = 0

    private let pageSize = 48
    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isLoggedIn: Bool { env.session.isLoggedIn }
    private var bookWide: Bool {
        !batchMode && LibraryColumnLayout.canSplit(
            width: shelfWidth ?? env.layout.size.width, wideWindow: env.layout.isWide,
            accessibility: typeSize.isAccessibilitySize
        )
    }

    private var activeFilterCount: Int {
        [activeCategoryId != nil, !filterFormat.isEmpty, !filterStatus.isEmpty].filter { $0 }.count
    }

    private var hasQuery: Bool {
        !appliedKeyword.isEmpty || activeFilterCount > 0
    }

    private var lastPage: Int {
        max(1, Int(ceil(Double(total) / Double(pageSize))))
    }

    private var selectableBooks: [LibraryBook] {
        books.filter { $0.canEdit(env: env) }
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                toolbar(palette)
                summaryBar(palette)
                if bookWide, detailBookId != nil {
                    HStack(alignment: .top, spacing: 16) {
                        bookArea
                            .frame(maxWidth: .infinity)
                        wideDetailColumn(palette)
                            .frame(width: 320)
                    }
                } else {
                    bookArea
                }
                paginationBar(palette)
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: 1240)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("书架")
        .onGeometryChange(for: CGFloat.self) { $0.size.width.rounded(.down) } action: { width in
            if width > 0 { shelfWidth = width }
        }
        .onChange(of: bookWide) { wasWide, wide in
            guard wasWide, !wide, !batchMode, let id = detailBookId, detailSheetTarget == nil,
                  readerBook == nil, !showFilters, !showCategoryDialog, moveTarget == nil,
                  !showDeleteConfirm, !showBatchDeleteConfirm, !showShareDialog, shareSheetItem == nil else { return }
            detailBookId = nil
            detailSheetTarget = LibraryDetailTarget(id: id)
        }
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            await loadCategories()
            await load()
        }
        .task(id: initialBookId) {
            await openInitialBook()
        }
        .refreshable {
            await loadCategories()
            await load()
        }
        .sheet(isPresented: $showFilters) {
            LibraryFilterSheet(
                categories: $categories,
                categoryId: $activeCategoryId,
                format: $filterFormat,
                status: $filterStatus,
                sortBy: $sortBy,
                onChanged: { Task { await goToPage(1) } }
            )
        }
        .sheet(isPresented: $showCategoryDialog) {
            LibraryCategoryDialog(categories: categories) { _ in
                Task { await loadCategories() }
            }
        }
        .sheet(item: $detailSheetTarget) { target in
            LibraryBookDetailSheet(
                bookId: target.id,
                categories: categories,
                onChanged: { Task { await load() } },
                onEdit: { id in
                    detailSheetTarget = nil
                    Task {
                        try? await Task.sleep(nanoseconds: 260_000_000)
                        libraryPush(env: env, route: .libraryEdit(String(id)))
                    }
                }
            )
            .presentationDetents([.large])
        }
        .sheet(item: $moveTarget) { target in
            LibraryMoveCategorySheet(ids: target.ids, categories: categories) {
                Task {
                    if batchMode { exitBatch() }
                    await load()
                }
            }
        }
        .sheet(item: $shareSheetItem) { item in
            LibraryShareSheet(items: [item.url])
        }
        .fullScreenCover(item: $readerBook) { book in
            LibraryReaderView(book: book, categories: categories) {
                Task { await load() }
            }
        }
        .confirmationDialog("确定删除这本书吗？", isPresented: $showDeleteConfirm, titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let book = pendingDelete {
                    Task { await deleteBookNow(book) }
                }
                pendingDelete = nil
            }
            Button("取消", role: .cancel) {
                pendingDelete = nil
            }
        }
        .confirmationDialog(
            "确定删除选中的 \(selectedIds.count) 本书吗？",
            isPresented: $showBatchDeleteConfirm,
            titleVisibility: .visible
        ) {
            Button("删除", role: .destructive) {
                Task { await batchDeleteNow() }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog(
            shareBook.map { "分享「\($0.title)」" } ?? "分享",
            isPresented: $showShareDialog,
            titleVisibility: .visible
        ) {
            if let book = shareBook {
                if isLoggedIn, ChatShareDraft.canShare(book.visibility) {
                    Button("分享到聊天") {
                        ChatShareDraft.prepare(
                            ChatObjectItem(objType: "BOOK", objId: String(book.id), title: book.title,
                                           sub: book.author ?? "", url: "/library?book=\(book.id)",
                                           cover: book.coverUrl ?? "", kindLabel: "图书"),
                            visibility: book.visibility, env: env
                        )
                    }
                }
                Button("复制分享链接") { copyShareLink(book) }
                Button("系统分享") { systemShare(book) }
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 工具栏

    private func toolbar(_ palette: ThemePalette) -> some View {
        Group {
            if isMobile || typeSize.isAccessibilitySize || (shelfWidth ?? env.layout.size.width) <= 768 {
                VStack(alignment: .leading, spacing: 8) {
                    searchField(palette)
                    actionBar(palette)
                }
            } else {
                HStack(spacing: 10) {
                    searchField(palette)
                        .frame(maxWidth: 360)
                    Spacer(minLength: 8)
                    actionBar(palette)
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.04), radius: 10, x: 0, y: 6)
    }

    private func searchField(_ palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            Button { searchFocused = true } label: {
                Image(systemName: "magnifyingglass")
                    .font(.footnote)
                    .foregroundStyle(palette.textTertiary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("定位到书架搜索框")
            .keyboardShortcut("f", modifiers: .command)
            TextField("搜索书名或作者", text: $searchText)
                .focused($searchFocused)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.search)
                .onSubmit { applySearch() }
            if !searchText.isEmpty {
                Button {
                    searchText = ""
                    applySearch()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清除搜索")
            }
            Button {
                applySearch()
            } label: {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 28)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("搜索")
        }
        .padding(.leading, 10)
        .padding(.trailing, 2)
        .padding(.vertical, 3)
        .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func actionBar(_ palette: ThemePalette) -> some View {
        CinemaAudienceFlowLayout(spacing: 8) {
            Button {
                showFilters = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "line.3.horizontal.decrease")
                    Text(activeFilterCount > 0 ? "筛选 · \(activeFilterCount)" : "筛选")
                }
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(activeFilterCount > 0 ? palette.brand : Color.clear, lineWidth: 1)
            )

            viewToggle(palette)

            if !batchMode && isLoggedIn {
                Button("批量操作") { enterBatch() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button {
                    libraryPush(env: env, route: .libraryEdit(nil))
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("上传图书")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
    }

    private func viewToggle(_ palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            viewToggleButton(mode: "grid", icon: "square.grid.2x2", label: "网格视图", palette: palette)
            viewToggleButton(mode: "list", icon: "list.bullet", label: "列表视图", palette: palette)
        }
        .padding(2)
        .background(palette.backgroundSecondary.opacity(0.3), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func viewToggleButton(mode: String, icon: String, label: String, palette: ThemePalette) -> some View {
        let on = viewMode == mode
        return Button {
            viewMode = mode
        } label: {
            Image(systemName: icon)
                .font(.system(size: 14))
                .foregroundStyle(on ? palette.leafInk : palette.textSecondary)
                .frame(width: 32, height: 28)
                .background(on ? palette.leafWash : Color.clear, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 概况与批量操作

    private func summaryBar(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                if batchMode {
                    Text("已选 \(selectedIds.count) 本书")
                } else if !loading && !loadError {
                    Text("\(total) 本书")
                }
                if hasQuery {
                    Button("清除搜索和筛选") { clearFilters() }
                        .buttonStyle(.plain)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.brand)
                }
                Spacer(minLength: 0)
            }
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)

            if batchMode {
                CinemaAudienceFlowLayout(spacing: 6) {
                    Button("本页全选") { selectAllBooks() }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(selectableBooks.isEmpty || loading)
                        .opacity(selectableBooks.isEmpty || loading ? 0.45 : 1)
                    Button("批量移动分类") {
                        guard !selectedIds.isEmpty else { return }
                        moveTarget = LibraryMoveTarget(ids: Array(selectedIds).sorted())
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(selectedIds.isEmpty || loading)
                    .opacity(selectedIds.isEmpty || loading ? 0.45 : 1)
                    Button("批量删除") {
                        guard !selectedIds.isEmpty else { return }
                        showBatchDeleteConfirm = true
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .foregroundStyle(palette.danger)
                    .disabled(selectedIds.isEmpty || loading)
                    .opacity(selectedIds.isEmpty || loading ? 0.45 : 1)
                    Button("退出批量") { exitBatch() }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
        }
        .padding(.top, 2)
        .padding(.bottom, 2)
    }

    // MARK: - 书籍区域

    private var bookArea: some View {
        let palette = self.palette
        return Group {
            if loadError {
                VStack(spacing: 10) {
                    EmptyStateView(icon: "exclamationmark.triangle", title: "加载失败")
                    Button("重试") {
                        Task { await load() }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 30)
            } else if loading && books.isEmpty {
                LoadingBlock()
            } else if books.isEmpty {
                VStack(spacing: 12) {
                    EmptyStateView(
                        icon: "books.vertical",
                        title: hasQuery ? "没有找到符合条件的图书" : (env.session.isLoggedIn ? "书架还是空的，上传第一本书吧" : "暂无公开图书")
                    )
                    if !hasQuery && isLoggedIn {
                        Button("上传图书") {
                            libraryPush(env: env, route: .libraryEdit(nil))
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    }
                }
            } else if viewMode == "list" {
                VStack(spacing: 8) {
                    ForEach(books) { book in
                        bookListRow(book, palette: palette)
                    }
                }
                .overlay(alignment: .top) {
                    if loading {
                        ProgressView().controlSize(.small).padding(.top, 4)
                    }
                }
            } else {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: isMobile ? 120 : 128), spacing: 12, alignment: .top)],
                    spacing: 12
                ) {
                    ForEach(books) { book in
                        bookGridCard(book, palette: palette)
                    }
                }
                .overlay(alignment: .top) {
                    if loading {
                        ProgressView().controlSize(.small).padding(.top, 4)
                    }
                }
            }
        }
    }

    private func coverView(_ book: LibraryBook, palette: ThemePalette, width: CGFloat, height: CGFloat) -> some View {
        Group {
            if let coverUrl = book.coverUrl, !coverUrl.isEmpty {
                RemoteImage(path: coverUrl, contentMode: .fill, thumbnail: true)
                    .frame(width: width, height: height)
                    .clipped()
            } else {
                ZStack {
                    palette.backgroundSecondary
                    Image(systemName: "book")
                        .font(.system(size: max(18, min(width, height) * 0.21), weight: .light))
                        .foregroundStyle(palette.textSecondary)
                }
                .frame(width: width, height: height)
            }
        }
        .overlay(alignment: .leading) {
            LinearGradient(
                colors: [.black.opacity(0.15), .clear], startPoint: .leading, endPoint: .trailing
            )
            .frame(width: 5)
        }
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func bookGridCard(_ book: LibraryBook, palette: ThemePalette) -> some View {
        let selected = batchMode && selectedIds.contains(book.id)
        let editable = book.canEdit(env: env)
        let dimmed = batchMode && !editable
        return VStack(alignment: .leading, spacing: 6) {
            Button {
                onBookClick(book)
            } label: {
                VStack(alignment: .leading, spacing: 6) {
                    ZStack(alignment: .topLeading) {
                        GeometryReader { geo in
                            coverView(book, palette: palette, width: geo.size.width, height: geo.size.height)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .strokeBorder(palette.border, lineWidth: 1)
                                )
                        }
                        .aspectRatio(2.0 / 3.0, contentMode: .fit)
                        if batchMode && editable {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .font(.system(size: 20))
                                .foregroundStyle(selected ? palette.brand : Color.white)
                                .background(Circle().fill(Color.black.opacity(0.28)).padding(2))
                                .padding(6)
                        }
                    }
                    Text(book.title)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if let author = book.author, !author.isEmpty {
                        Text(author)
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    HStack(spacing: 4) {
                        if !book.formatUpper.isEmpty {
                            Text(book.formatUpper)
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                        }
                        if let shared = book.sharedFrom {
                            Text(shared.label)
                                .font(.system(size: 10))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                    }
                }
            }
            .buttonStyle(.plain)
            .disabled(dimmed)
            .opacity(dimmed ? 0.45 : 1)
            .simultaneousGesture(
                LongPressGesture(minimumDuration: 0.45).onEnded { _ in
                    startLongPress(book)
                }
            )
            if !batchMode {
                cardActions(book, palette: palette, fullWidth: true)
            }
        }
        .padding(8)
        .background(selected ? palette.leafWash : Color.clear, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(selected ? palette.leaf : Color.clear, lineWidth: 1)
        )
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func bookListRow(_ book: LibraryBook, palette: ThemePalette) -> some View {
        let selected = batchMode && selectedIds.contains(book.id)
        let editable = book.canEdit(env: env)
        let dimmed = batchMode && !editable
        return HStack(alignment: .center, spacing: 10) {
            Button {
                onBookClick(book)
            } label: {
                HStack(spacing: 10) {
                    ZStack(alignment: .topLeading) {
                        coverView(book, palette: palette, width: 48, height: 64)
                        if batchMode && editable {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .font(.system(size: 17))
                                .foregroundStyle(selected ? palette.brand : Color.white)
                                .background(Circle().fill(Color.black.opacity(0.3)).padding(2))
                                .offset(x: -5, y: -5)
                        }
                    }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(book.title)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                        if let author = book.author, !author.isEmpty {
                            Text(author)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        HStack(spacing: 6) {
                            if !book.formatUpper.isEmpty {
                                Text(book.formatUpper)
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(palette.brand)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 1)
                                    .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                            }
                            if let shared = book.sharedFrom {
                                Text(shared.label)
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(dimmed)
            .opacity(dimmed ? 0.45 : 1)
            .simultaneousGesture(
                LongPressGesture(minimumDuration: 0.45).onEnded { _ in
                    startLongPress(book)
                }
            )
            if !batchMode {
                cardActions(book, palette: palette, fullWidth: false)
            }
        }
        .padding(8)
        .background(selected ? palette.brand.opacity(0.06) : palette.card.opacity(0.72), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(selected ? palette.brand.opacity(0.5) : palette.border.opacity(0.6), lineWidth: 1)
        )
    }

    private func cardActions(_ book: LibraryBook, palette: ThemePalette, fullWidth: Bool) -> some View {
        let editable = book.canEdit(env: env)
        let canShowMenu = isLoggedIn && (editable || (book.visibility ?? "FAMILY") != "PRIVATE")
        return HStack(spacing: 6) {
            if book.canReadOnline {
                Button("阅读") {
                    readerBook = book
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            Spacer(minLength: 0)
            if canShowMenu {
                Menu {
                    if (book.visibility ?? "FAMILY") != "PRIVATE" {
                        Button {
                            shareBook = book
                            showShareDialog = true
                        } label: {
                            Label("分享", systemImage: "square.and.arrow.up")
                        }
                    }
                    if editable {
                        Button {
                            moveTarget = LibraryMoveTarget(ids: [book.id])
                        } label: {
                            Label("移动分类", systemImage: "folder")
                        }
                        Button(role: .destructive) {
                            pendingDelete = book
                            showDeleteConfirm = true
                        } label: {
                            Label("删除", systemImage: "trash")
                        }
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: fullWidth ? 30 : 28, height: 26)
                        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                }
                .accessibilityLabel("\(book.title)的操作")
            }
        }
    }

    // MARK: - 宽屏右栏

    @ViewBuilder
    private func wideDetailColumn(_ palette: ThemePalette) -> some View {
        if let detailBookId {
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text("详情")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    Spacer(minLength: 8)
                    Button {
                        self.detailBookId = nil
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("关闭图书详情")
                    .keyboardShortcut(.cancelAction)
                }
                .padding(.horizontal, 12)
                .padding(.top, 10)
                .padding(.bottom, 8)
                LibraryBookDetailPanel(
                    bookId: detailBookId,
                    categories: categories,
                    onChanged: { Task { await load() } },
                    onEdit: { id in
                        libraryPush(env: env, route: .libraryEdit(String(id)))
                    }
                )
                .padding(.horizontal, 12)
                .padding(.bottom, 12)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 10, x: 0, y: 6)
        }
    }

    // MARK: - 分页

    @ViewBuilder
    private func paginationBar(_ palette: ThemePalette) -> some View {
        if !loadError && lastPage > 1 {
            HStack(spacing: 12) {
                Button("上一页") {
                    Task { await goToPage(page - 1) }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(page <= 1 || loading)
                .opacity(page <= 1 || loading ? 0.45 : 1)
                Spacer(minLength: 0)
                Text("\(page) / \(lastPage)")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .monospacedDigit()
                Spacer(minLength: 0)
                Button("下一页") {
                    Task { await goToPage(page + 1) }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(page >= lastPage || loading)
                .opacity(page >= lastPage || loading ? 0.45 : 1)
            }
            .padding(.top, 6)
        }
    }

    // MARK: - 交互

    private func applySearch() {
        appliedKeyword = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        Task { await goToPage(1) }
    }

    private func clearFilters() {
        searchText = ""
        appliedKeyword = ""
        activeCategoryId = nil
        filterFormat = ""
        filterStatus = ""
        Task { await goToPage(1) }
    }

    private func onBookClick(_ book: LibraryBook) {
        if Date().timeIntervalSince(lastLongPressAt) < 0.6 { return }
        guard !loading else { return }
        if batchMode {
            if book.canEdit(env: env) {
                if selectedIds.contains(book.id) {
                    selectedIds.remove(book.id)
                } else {
                    selectedIds.insert(book.id)
                }
            }
        } else {
            if bookWide {
                detailBookId = book.id
            } else {
                detailSheetTarget = LibraryDetailTarget(id: book.id)
            }
        }
    }

    private func startLongPress(_ book: LibraryBook) {
        guard isLoggedIn, !loading, book.canEdit(env: env), !batchMode else { return }
        lastLongPressAt = Date()
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        detailBookId = nil
        batchMode = true
        selectedIds = [book.id]
    }

    private func enterBatch() {
        detailBookId = nil
        selectedIds = []
        batchMode = true
    }

    private func exitBatch() {
        batchMode = false
        selectedIds = []
    }

    private func selectAllBooks() {
        selectedIds = Set(selectableBooks.map { $0.id })
    }

    private func copyShareLink(_ book: LibraryBook) {
        let url = AppConfig.webURL("/library", query: [URLQueryItem(name: "book", value: String(book.id))])
        UIPasteboard.general.string = url?.absoluteString ?? ""
        env.showMobileToast("链接已复制", style: .success)
    }

    private func systemShare(_ book: LibraryBook) {
        guard let url = AppConfig.webURL("/library", query: [URLQueryItem(name: "book", value: String(book.id))]) else { return }
        shareSheetItem = LibraryShareItem(url: url)
    }

    // MARK: - 数据

    /// 聊天/接续卡 `?book=<id>` 深链:直查详情,不受书架筛选影响;宽屏进右栏,窄屏直接进阅读器。
    @MainActor
    private func openInitialBook() async {
        guard let id = initialBookId, id > 0, openedInitialBookId != id else { return }
        let generation = env.session.sessionGeneration
        guard let book: LibraryBook = try? await env.api.get("/library/\(id)") else { return }
        guard !Task.isCancelled, generation == env.session.sessionGeneration,
              book.id == id, book.visibility != "PRIVATE", book.canReadOnline else { return }
        openedInitialBookId = id
        if bookWide {
            detailBookId = book.id
        } else {
            readerBook = book
        }
    }

    private func loadCategories() async {
        if let list: [LibraryCategory] = try? await env.api.get("/library/categories") {
            categories = list
        }
    }

    @MainActor
    private func goToPage(_ target: Int) async {
        detailBookId = nil
        selectedIds = []
        await load(current: target)
    }

    @MainActor
    private func load(current: Int? = nil) async {
        listRevision += 1
        let revision = listRevision
        let target = max(1, current ?? page)
        loading = true
        loadError = false
        page = target
        var query: [URLQueryItem] = [
            URLQueryItem(name: "current", value: String(target)),
            URLQueryItem(name: "size", value: String(pageSize)),
            URLQueryItem(name: "sortBy", value: sortBy)
        ]
        if let activeCategoryId {
            query.append(URLQueryItem(name: "categoryId", value: String(activeCategoryId)))
        }
        if !appliedKeyword.isEmpty {
            query.append(URLQueryItem(name: "keyword", value: appliedKeyword))
        }
        if !filterFormat.isEmpty {
            query.append(URLQueryItem(name: "fileFormat", value: filterFormat))
        }
        if !filterStatus.isEmpty {
            query.append(URLQueryItem(name: "borrowStatus", value: filterStatus))
        }
        do {
            let data: LibraryPage = try await env.api.get("/library/list", query: query)
            guard revision == listRevision else { return }
            guard let records = data.records else {
                loadError = true
                loading = false
                return
            }
            total = Int(data.total ?? 0)
            let last = max(1, Int(ceil(Double(total) / Double(pageSize))))
            if target > last {
                loading = false
                await load(current: last)
                return
            }
            books = records
            if batchMode {
                let editableIds = Set(records.filter { $0.canEdit(env: env) }.map { $0.id })
                selectedIds = selectedIds.filter { editableIds.contains($0) }
            }
            loading = false
        } catch {
            guard revision == listRevision else { return }
            loadError = true
            loading = false
        }
    }

    @MainActor
    private func deleteBookNow(_ book: LibraryBook) async {
        do {
            try await env.api.deleteVoid("/library/\(book.id)")
            if detailBookId == book.id { detailBookId = nil }
            env.showMobileToast("已删除", style: .success)
            await load()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func batchDeleteNow() async {
        let ids = Array(selectedIds).sorted()
        guard !ids.isEmpty else { return }
        do {
            let failed = try await libraryBatchDelete(env: env, ids: ids)
            if !failed.isEmpty {
                env.showMobileToast("已删除，\(failed.count) 本未能删除", style: .warning)
            } else {
                env.showMobileToast("已删除", style: .success)
            }
            exitBatch()
            await load()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 批量删除(DELETE 带 JSON body,API client 未覆盖)

private func libraryBatchDelete(env: AppEnvironment, ids: [Int64]) async throws -> [Int64] {
    guard let token = await env.session.validAccessToken() else {
        throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
    }
    var request = URLRequest(url: AppConfig.apiBaseURL.appendingPathComponent("library/batch"))
    request.httpMethod = "DELETE"
    request.timeoutInterval = 60
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
    request.httpBody = try JSONEncoder().encode(LibraryBatchRequest(ids: ids))
    let (data, response) = try await env.http.urlSession.data(for: request)
    guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }
    if let envelope = try? JSONDecoder().decode(APIEnvelope<[Int64]>.self, from: data) {
        if envelope.code != 0 {
            let message = (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))"
            throw APIError.business(code: envelope.code, message: message)
        }
        if (200..<300).contains(http.statusCode) {
            return envelope.data ?? []
        }
    }
    if !(200..<300).contains(http.statusCode) {
        throw APIError.http(status: http.statusCode, message: nil)
    }
    return []
}

// MARK: - 辅助目标类型与路由

private struct LibraryDetailTarget: Identifiable {
    let id: Int64
}

private struct LibraryMoveTarget: Identifiable {
    let id = UUID()
    let ids: [Int64]
}

@MainActor
private func libraryPush(env: AppEnvironment, route: NativeRoute) {
    if env.layout.isMobileLayout {
        env.router.pushMobile(route)
        return
    }
    if env.theme.theme == .warm {
        env.router.desktopPath.append(route)
        return
    }
    env.router.open(route)
}

// MARK: - 筛选面板

private struct LibraryFilterSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @Binding var categories: [LibraryCategory]
    @Binding var categoryId: Int64?
    @Binding var format: String
    @Binding var status: String
    @Binding var sortBy: String

    var onChanged: () -> Void

    @State private var showCategoryDialog = false

    private var palette: ThemePalette { env.theme.palette }
    private var nodes: [LibraryCategoryNode] { libraryCategoryNodes(categories) }

    private var categoryLabel: String {
        guard let categoryId else { return "全部分类" }
        let name = libraryCategoryName(categoryId, categories: categories)
        return name.isEmpty ? "全部分类" : name
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack {
                Text("筛选")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button { dismiss() } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    menuRow("分类", value: categoryLabel, palette: palette) {
                        Button("全部分类") {
                            categoryId = nil
                            onChanged()
                        }
                        ForEach(nodes) { node in
                            Button(String(repeating: "　", count: node.depth) + node.category.name) {
                                categoryId = node.category.id
                                onChanged()
                            }
                        }
                    }
                    menuRow("格式", value: format.isEmpty ? "全部格式" : format, palette: palette) {
                        Button("全部格式") {
                            format = ""
                            onChanged()
                        }
                        ForEach(libraryFormats, id: \.self) { item in
                            Button(item) {
                                format = item
                                onChanged()
                            }
                        }
                    }
                    if env.session.isLoggedIn {
                        menuRow("阅读状态", value: statusLabel, palette: palette) {
                            Button("全部状态") {
                                status = ""
                                onChanged()
                            }
                            ForEach(LibraryStatusFilter.allCases) { option in
                                Button(option.label) {
                                    status = option.rawValue
                                    onChanged()
                                }
                            }
                        }
                    }
                    menuRow("排序", value: sortLabel, palette: palette) {
                        if env.session.isLoggedIn {
                            Button("最近阅读") {
                                sortBy = "recent"
                                onChanged()
                            }
                        }
                        Button("添加时间") {
                            sortBy = "created"
                            onChanged()
                        }
                        Button("书名") {
                            sortBy = "title"
                            onChanged()
                        }
                    }
                    if env.session.isLoggedIn {
                        Button {
                            showCategoryDialog = true
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "plus")
                                Text("新建分类")
                            }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .padding(.top, 2)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack {
                Spacer(minLength: 0)
                Button("完成") { dismiss() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.medium])
        .sheet(isPresented: $showCategoryDialog) {
            LibraryCategoryDialog(categories: categories) { _ in
                Task {
                    if let list: [LibraryCategory] = try? await env.api.get("/library/categories") {
                        categories = list
                    }
                }
            }
        }
    }

    private var statusLabel: String {
        LibraryStatusFilter(rawValue: status)?.label ?? "全部状态"
    }

    private var sortLabel: String {
        switch sortBy {
        case "recent": return "最近阅读"
        case "title": return "书名"
        default: return "添加时间"
        }
    }

    private func menuRow<Content: View>(_ label: String, value: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Menu {
                content()
            } label: {
                HStack {
                    Text(value)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Spacer(minLength: 6)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
        }
    }
}
