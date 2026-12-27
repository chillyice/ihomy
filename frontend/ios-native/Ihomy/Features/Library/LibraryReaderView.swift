import SwiftUI
import UIKit
import PDFKit

/// 原生电子书阅读器:PDF(PDFKit)、TXT/EPUB(3000 字分页纯文本阅读)、目录/书签/样式设置/进度保存。
/// 对应 Web `LibraryReader.vue`;EPUB 由内置 ZIP + OPF/NCX 解析器抽取章节文本(无外部依赖)。
struct LibraryReaderView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let book: LibraryBook
    let categories: [LibraryCategory]
    var onChanged: () -> Void = {}

    @State private var borrow: LibraryBorrow?
    @State private var bookmarks: [LibraryBookmark] = []
    @State private var toc: [LibraryEpubTOCItem] = []
    @State private var pages: [LibraryTextPage] = []
    @State private var pageIndex = 0
    @State private var restoredPosition: String?
    @State private var pdfDocument: PDFDocument?
    @State private var pdfPageIndex = 0
    @State private var pdfPageCount = 0
    @State private var pdfZoom: CGFloat = 1

    @State private var contentLoading = true
    @State private var contentError: String?
    @State private var didLoad = false

    @State private var showToc = false
    @State private var showSidebar = false
    @State private var activePanel: LibraryReaderPanel = .metadata
    @State private var isFullscreen = false

    @State private var downloading = false
    @State private var shareItem: LibraryShareItem?
    @State private var pendingSaveTask: Task<Void, Never>?
    @State private var closing = false
    @State private var readerGeneration: Int?

    @AppStorage("ihomy:reader:fontSize") private var fontSize: Int = 16
    @AppStorage("ihomy:reader:lineHeight") private var lineHeight: Double = 1.8
    @AppStorage("ihomy:reader:margin") private var margin: Int = 40

    private var palette: ThemePalette { env.theme.palette }
    private var format: String { book.formatUpper }
    private var supportsPaged: Bool { format == "TXT" || format == "EPUB" }
    private var supportsBookmark: Bool { supportsPaged || format == "PDF" }

    private var readingPage: LibraryReadingPage {
        let title = format == "EPUB" ? toc.first(where: { $0.firstPage == pageIndex })?.label : nil
        let text = pages.indices.contains(pageIndex) ? pages[pageIndex].text : ""
        return LibraryReadingPage(text: text, chapterTitle: title)
    }

    private var pageIndicatorText: String {
        if format == "PDF" {
            return pdfPageCount > 0 ? "\(min(pdfPageIndex + 1, pdfPageCount)) / \(pdfPageCount)" : ""
        }
        guard !pages.isEmpty else { return "" }
        return "\(min(pageIndex + 1, pages.count)) / \(pages.count)"
    }

    var body: some View {
        let palette = self.palette
        GeometryReader { geo in
            ZStack {
                VStack(spacing: 0) {
                    if !isFullscreen {
                        topBar
                    }
                    contentArea
                }
                if showToc {
                    Color.black.opacity(0.22)
                        .ignoresSafeArea()
                        .onTapGesture { showToc = false }
                    HStack(spacing: 0) {
                        tocDrawer(palette)
                            .frame(width: min(300, geo.size.width * 0.82))
                        Spacer(minLength: 0)
                    }
                    .ignoresSafeArea(edges: .bottom)
                }
                if showSidebar {
                    Color.black.opacity(0.22)
                        .ignoresSafeArea()
                        .onTapGesture { showSidebar = false }
                    HStack(spacing: 0) {
                        Spacer(minLength: 0)
                        sidebarDrawer(palette)
                            .frame(width: min(300, geo.size.width * 0.82))
                    }
                    .ignoresSafeArea(edges: .bottom)
                }
                if isFullscreen {
                    floatingCloseButton(palette)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .background(palette.background.ignoresSafeArea())
        .sheet(item: $shareItem) { item in
            LibraryShareSheet(items: [item.url])
        }
        .task {
            guard !didLoad else { return }
            didLoad = true
            readerGeneration = env.session.sessionGeneration
            await loadContent()
        }
        .onChange(of: pageIndex) { _, _ in scheduleProgressSave() }
        .onChange(of: pdfPageIndex) { _, _ in scheduleProgressSave() }
        .onDisappear {
            pendingSaveTask?.cancel()
            if !closing { Task { await saveProgress() } }
            guard let generation = readerGeneration, !contentLoading, contentError == nil,
                  let cfi = currentCFI() else { return }
            // EPUB 近似定位未发生翻页时保留服务端的进度，不用本地分页重新估算。
            let progress = format == "EPUB" && cfi == restoredPosition ? borrow?.progress : currentProgress()
            RecentDoingSync.record(env, generation: generation, kind: "BOOK", id: String(book.id),
                                   title: book.title, progress: progress)
        }
    }

    // MARK: - 顶栏

    private var topBar: some View {
        let palette = self.palette
        return HStack(spacing: 6) {
            Button {
                showToc.toggle()
                if showToc { showSidebar = false }
            } label: {
                readerIcon("list.bullet", palette: palette)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("目录")
            Text(book.title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 8)
            if format == "PDF" && pdfPageCount > 0 {
                HStack(spacing: 2) {
                    Button { changePdfZoom(-1) } label: { readerIcon("minus", palette: palette) }
                        .buttonStyle(.plain)
                        .accessibilityLabel("缩小")
                    Text("\(min(pdfPageIndex + 1, pdfPageCount)) / \(pdfPageCount)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .monospacedDigit()
                    Button { changePdfZoom(1) } label: { readerIcon("plus", palette: palette) }
                        .buttonStyle(.plain)
                        .accessibilityLabel("放大")
                }
            }
            if supportsPaged {
                Button {
                    openSidebar(.settings)
                } label: {
                    readerIcon("character", palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("阅读设置")
            }
            if supportsBookmark {
                Button {
                    openSidebar(.bookmarks)
                } label: {
                    readerIcon("bookmark", palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("书签")
                Button {
                    Task { await addBookmark() }
                } label: {
                    readerIcon("bookmark.fill", palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("添加书签")
            }
            Button {
                isFullscreen.toggle()
                if isFullscreen {
                    showToc = false
                    showSidebar = false
                }
            } label: {
                readerIcon(isFullscreen ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right", palette: palette)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isFullscreen ? "退出全屏" : "全屏")
            Button {
                closeReader()
            } label: {
                readerIcon("xmark", palette: palette)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭")
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 48)
        .background(palette.card)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    private func readerIcon(_ name: String, palette: ThemePalette) -> some View {
        Image(systemName: name)
            .font(.system(size: 15, weight: .medium))
            .foregroundStyle(palette.textSecondary)
            .frame(width: 34, height: 34)
            .contentShape(Rectangle())
    }

    private func floatingCloseButton(_ palette: ThemePalette) -> some View {
        VStack {
            HStack {
                Spacer()
                Button {
                    closeReader()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .frame(width: 36, height: 36)
                        .background(palette.card.opacity(0.92), in: Circle())
                        .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                        .shadow(color: Color.black.opacity(0.12), radius: 6, x: 0, y: 2)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
                .padding(.trailing, 14)
                .padding(.top, 10)
            }
            Spacer()
        }
    }

    // MARK: - 正文区域

    private var contentArea: some View {
        let palette = self.palette
        return ZStack {
            if contentLoading {
                LoadingBlock()
            } else if let contentError {
                VStack(spacing: 12) {
                    EmptyStateView(icon: "book.closed", title: "加载失败", message: contentError)
                    HStack(spacing: 10) {
                        Button("重试") {
                            Task { await reloadContent() }
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette))
                        if book.canDownload {
                            Button(downloading ? "下载中…" : "下载") { downloadBook() }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                                .disabled(downloading)
                        }
                    }
                }
            } else if format == "PDF" {
                if let pdfDocument {
                    LibraryPDFKitView(
                        document: pdfDocument,
                        pageIndex: $pdfPageIndex,
                        zoom: $pdfZoom
                    )
                    .background(palette.background)
                    navArrow(.left, palette: palette) { prevPage() }
                    navArrow(.right, palette: palette) { nextPage() }
                } else {
                    EmptyStateView(icon: "doc.richtext", title: "加载失败", message: "PDF 文件无法打开")
                    Button("重试") {
                        Task { await reloadContent() }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
            } else if supportsPaged {
                VStack(spacing: 0) {
                    GeometryReader { area in
                        ScrollView {
                            pageText
                        }
                        // 翻页或按目录跳转后滚回新页顶部。
                        .id(pageIndex)
                        .contentShape(Rectangle())
                        .onTapGesture(coordinateSpace: .local) { location in
                            switch LibraryReadingPage.turn(x: location.x, width: area.size.width) {
                            case -1: prevPage()
                            case 1: nextPage()
                            default: break
                            }
                        }
                    }
                    .overlay(alignment: .leading) {
                        navArrow(.left, palette: palette) { prevPage() }
                    }
                    .overlay(alignment: .trailing) {
                        navArrow(.right, palette: palette) { nextPage() }
                    }
                    pagerBar(palette)
                }
            } else {
                VStack(spacing: 12) {
                    EmptyStateView(icon: "book.closed", title: "该格式不支持在线阅读，请下载")
                    if book.canDownload {
                        Button(downloading ? "下载中…" : "下载") { downloadBook() }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                            .disabled(downloading)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var pageText: some View {
        let page = readingPage
        return VStack(alignment: .leading, spacing: CGFloat(fontSize)) {
            if let heading = page.heading {
                Text(verbatim: heading)
                    .font(.system(size: CGFloat(fontSize) * 1.4, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
            }
            Text(verbatim: page.body)
                .font(.system(size: CGFloat(fontSize)))
                .lineSpacing(max(0, CGFloat(lineHeight - 1.0) * CGFloat(fontSize)))
        }
        .foregroundStyle(palette.text)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, CGFloat(margin))
        .padding(.vertical, 16)
        .textSelection(.enabled)
    }

    private enum ArrowSide { case left, right }

    private func navArrow(_ side: ArrowSide, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: side == .left ? "chevron.left" : "chevron.right")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 32, height: 48)
                .background(palette.card.opacity(0.78), in: Capsule())
                .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 6)
        .keyboardShortcut(side == .left ? .leftArrow : .rightArrow, modifiers: [])
        .disabled(showSidebar || showToc)
        .opacity(canGoNextOrPrev(side) ? 1 : 0.25)
        .disabled(!canGoNextOrPrev(side))
        .accessibilityLabel(side == .left ? "上一页" : "下一页")
    }

    private func canGoNextOrPrev(_ side: ArrowSide) -> Bool {
        if format == "PDF" {
            return side == .left ? pdfPageIndex > 0 : pdfPageIndex < pdfPageCount - 1
        }
        return side == .left ? pageIndex > 0 : pageIndex < pages.count - 1
    }

    private func pagerBar(_ palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            Button("上一页") { prevPage() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(pageIndex <= 0)
                .opacity(pageIndex <= 0 ? 0.45 : 1)
            Spacer(minLength: 0)
            Text(pageIndicatorText)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .monospacedDigit()
            Spacer(minLength: 0)
            Button("下一页") { nextPage() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(pageIndex >= pages.count - 1)
                .opacity(pageIndex >= pages.count - 1 ? 0.45 : 1)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.card)
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    // MARK: - 抽屉

    private func openSidebar(_ panel: LibraryReaderPanel) {
        activePanel = panel
        showSidebar = true
        showToc = false
    }

    private func tocDrawer(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("目录")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            Rectangle().fill(palette.border).frame(height: 1)
            if toc.isEmpty {
                EmptyStateView(icon: "list.bullet", title: "暂无目录")
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 2) {
                        ForEach(toc) { item in
                            let active = isTocActive(item)
                            Button {
                                goToToc(item)
                            } label: {
                                HStack(spacing: 0) {
                                    if item.depth > 0 {
                                        Spacer().frame(width: CGFloat(min(item.depth, 4)) * 12)
                                    }
                                    Text(item.label)
                                        .font(.system(size: 13, weight: active ? .semibold : .regular))
                                        .foregroundStyle(active ? palette.brand : palette.text)
                                        .multilineTextAlignment(.leading)
                                        .lineLimit(2)
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 9)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(
                                    active ? palette.brand.opacity(0.08) : Color.clear,
                                    in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(8)
                }
            }
        }
        .frame(maxHeight: .infinity, alignment: .top)
        .background(palette.card)
        .shadow(color: Color.black.opacity(0.16), radius: 16, x: 4, y: 0)
    }

    private func sidebarDrawer(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(panelTitle)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 8)
                Button {
                    showSidebar = false
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    switch activePanel {
                    case .settings:
                        settingRow("字号", value: "\(fontSize)px", palette: palette, canDec: fontSize > 12, canInc: fontSize < 28, dec: { fontSize = max(12, fontSize - 1) }, inc: { fontSize = min(28, fontSize + 1) })
                        settingRow("行间距", value: String(format: "%.1f", lineHeight), palette: palette, canDec: lineHeight > 1.2, canInc: lineHeight < 3.0, dec: { lineHeight = max(1.2, (lineHeight * 10 - 1).rounded() / 10) }, inc: { lineHeight = min(3.0, (lineHeight * 10 + 1).rounded() / 10) })
                        settingRow("页边距", value: "\(margin)px", palette: palette, canDec: margin > 0, canInc: margin < 100, dec: { margin = max(0, margin - 10) }, inc: { margin = min(100, margin + 10) })
                    case .bookmarks:
                        if bookmarks.isEmpty {
                            Text("暂无书签")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textTertiary)
                                .frame(maxWidth: .infinity, alignment: .center)
                                .padding(.vertical, 28)
                        } else {
                            ForEach(bookmarks) { bm in
                                HStack(spacing: 8) {
                                    Button {
                                        goToBookmark(bm)
                                    } label: {
                                        Text(bm.label?.isEmpty == false ? bm.label! : "书签")
                                            .font(.system(size: 13))
                                            .foregroundStyle(palette.text)
                                            .lineLimit(2)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                            .padding(.vertical, 8)
                                    }
                                    .buttonStyle(.plain)
                                    Button {
                                        Task { await deleteBookmark(bm) }
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.system(size: 12))
                                            .foregroundStyle(palette.textTertiary)
                                            .frame(width: 30, height: 30)
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("删除书签")
                                }
                                .padding(.horizontal, 10)
                                .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            }
                        }
                    case .metadata:
                        metaRow("书名", book.title, palette: palette)
                        if let author = book.author, !author.isEmpty {
                            metaRow("作者", author, palette: palette)
                        }
                        metaRow("格式", format, palette: palette)
                        if !book.sizeText.isEmpty {
                            metaRow("文件大小", book.sizeText, palette: palette)
                        }
                        metaRow("所属分类", categoryNamesText, palette: palette)
                    }
                }
                .padding(14)
            }
        }
        .frame(maxHeight: .infinity, alignment: .top)
        .background(palette.card)
        .shadow(color: Color.black.opacity(0.16), radius: 16, x: -4, y: 0)
    }

    private var panelTitle: String {
        switch activePanel {
        case .settings: return "阅读设置"
        case .bookmarks: return "书签"
        case .metadata: return "元数据"
        }
    }

    private var categoryNamesText: String {
        guard !book.categoryIds.isEmpty else { return "未分类" }
        let names = book.categoryIds.map { libraryCategoryName($0, categories: categories) }.filter { !$0.isEmpty }
        return names.isEmpty ? "\(book.categoryIds.count) 个分类" : names.joined(separator: "、")
    }

    private func settingRow(_ label: String, value: String, palette: ThemePalette, canDec: Bool, canInc: Bool, dec: @escaping () -> Void, inc: @escaping () -> Void) -> some View {
        HStack(spacing: 8) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 8)
            Button(action: dec) {
                Text(label == "字号" ? "A-" : "−")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .frame(width: 34, height: 28)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!canDec)
            .opacity(canDec ? 1 : 0.4)
            Text(value)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.text)
                .frame(minWidth: 46)
                .monospacedDigit()
            Button(action: inc) {
                Text(label == "字号" ? "A+" : "+")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .frame(width: 34, height: 28)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!canInc)
            .opacity(canInc ? 1 : 0.4)
        }
        .padding(.vertical, 4)
    }

    private func metaRow(_ label: String, _ value: String, palette: ThemePalette) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textTertiary)
                .frame(width: 64, alignment: .leading)
            Text(value)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func isTocActive(_ item: LibraryEpubTOCItem) -> Bool {
        if format == "PDF" {
            return pdfPageIndex == item.firstPage
        }
        if pages.indices.contains(pageIndex), let chapter = pages[pageIndex].chapterIndex {
            return chapter == item.chapterIndex
        }
        return false
    }

    // MARK: - 导航与设置

    private func prevPage() {
        if format == "PDF" {
            pdfPageIndex = max(0, pdfPageIndex - 1)
        } else if supportsPaged, pageIndex > 0 {
            pageIndex -= 1
        }
    }

    private func nextPage() {
        if format == "PDF" {
            pdfPageIndex = min(max(0, pdfPageCount - 1), pdfPageIndex + 1)
        } else if supportsPaged, pageIndex < pages.count - 1 {
            pageIndex += 1
        }
    }

    private func changePdfZoom(_ step: CGFloat) {
        pdfZoom = max(0.5, min(3.0, (pdfZoom + step * 0.2) * 100).rounded() / 100)
    }

    private func goToToc(_ item: LibraryEpubTOCItem) {
        if format == "PDF" {
            pdfPageIndex = max(0, min(pdfPageCount - 1, item.firstPage))
        } else if pages.indices.contains(item.firstPage) {
            pageIndex = item.firstPage
        }
        showToc = false
    }

    // MARK: - 数据加载

    private func reloadContent() async {
        contentLoading = true
        contentError = nil
        pages = []
        pageIndex = 0
        toc = []
        pdfDocument = nil
        pdfPageCount = 0
        pdfPageIndex = 0
        pdfZoom = 1
        await loadContent()
    }

    private func loadContent() async {
        contentLoading = true
        contentError = nil
        switch format {
        case "PDF":
            await loadPDF()
        case "TXT":
            await loadTXT()
        case "EPUB":
            await loadEPUB()
        default:
            break
        }
        await loadBorrowAndBookmarks()
        restoredPosition = currentCFI()
        contentLoading = false
    }

    private func loadPDF() async {
        guard let path = book.fileUrl, !path.isEmpty else {
            contentError = "缺少文件地址"
            return
        }
        do {
            let data = try await libraryLoadFileData(env: env, path: path)
            guard let document = PDFDocument(data: data) else {
                contentError = "PDF 文件无法解析"
                return
            }
            pdfDocument = document
            pdfPageCount = document.pageCount
            pdfPageIndex = 0
            pdfZoom = 1
            toc = (0..<document.pageCount).map { index in
                LibraryEpubTOCItem(id: index, label: "第 \(index + 1) 页", depth: 0, chapterIndex: index, firstPage: index)
            }
        } catch {
            contentError = apiMessage(error)
        }
    }

    private func loadTXT() async {
        guard let path = book.fileUrl, !path.isEmpty else {
            contentError = "缺少文件地址"
            return
        }
        do {
            let data = try await libraryLoadFileData(env: env, path: path)
            guard let text = libraryDecodeText(data) else {
                contentError = "TXT 文件解码失败"
                return
            }
            pages = libraryPaginate(text: text, chapterIndex: 0)
            pageIndex = 0
            toc = [LibraryEpubTOCItem(id: 0, label: "正文", depth: 0, chapterIndex: 0, firstPage: 0)]
        } catch {
            contentError = apiMessage(error)
        }
    }

    private func loadEPUB() async {
        guard let path = book.fileUrl, !path.isEmpty else {
            contentError = "缺少文件地址"
            return
        }
        do {
            let data = try await libraryLoadFileData(env: env, path: path)
            let parsed = try await Task.detached(priority: .userInitiated) {
                try LibraryEpubParser.parse(data: data)
            }.value
            var builtPages: [LibraryTextPage] = []
            var builtToc: [LibraryEpubTOCItem] = []
            for (index, chapter) in parsed.chapters.enumerated() {
                let firstPage = builtPages.count
                let chapterPages = libraryPaginate(text: chapter.text, chapterIndex: index)
                builtPages.append(contentsOf: chapterPages)
                builtToc.append(
                    LibraryEpubTOCItem(
                        id: index,
                        label: chapter.title,
                        depth: chapter.tocDepth,
                        chapterIndex: index,
                        firstPage: firstPage
                    )
                )
            }
            pages = builtPages
            toc = builtToc
            pageIndex = 0
        } catch {
            contentError = (error as? LocalizedError)?.errorDescription ?? apiMessage(error)
        }
    }

    private func loadBorrowAndBookmarks() async {
        guard env.session.isLoggedIn else { return }
        if let fetched: LibraryBorrow = try? await env.api.get("/library/\(book.id)/borrow") {
            borrow = fetched
            applyBorrowPosition(fetched)
        }
        if let list: [LibraryBookmark] = try? await env.api.get("/library/\(book.id)/bookmarks") {
            bookmarks = list
        }
        if borrow?.status != "READING" {
            if let updated: LibraryBorrow = try? await env.api.put("/library/\(book.id)/borrow", body: LibraryBorrowRequest(status: "READING")) {
                borrow = updated
            }
        }
    }

    private func applyBorrowPosition(_ value: LibraryBorrow) {
        if format == "EPUB" {
            pageIndex = LibraryEpubPosition.restore(value.cfi, progress: value.progress, pages: pages) ?? 0
            return
        }
        guard let raw = value.cfi, let target = Int(raw.trimmingCharacters(in: .whitespacesAndNewlines)) else { return }
        if format == "PDF" {
            if target >= 1 && target <= pdfPageCount {
                pdfPageIndex = target - 1
            }
        } else if supportsPaged {
            if target >= 0 && target < pages.count {
                pageIndex = target
            }
        }
    }

    // MARK: - 进度/书签/关闭

    private func currentCFI() -> String? {
        if format == "PDF" {
            guard pdfDocument != nil, pdfPageCount > 0 else { return nil }
            return String(pdfPageIndex + 1)
        }
        if supportsPaged {
            guard !pages.isEmpty else { return nil }
            if format == "EPUB" { return LibraryEpubPosition.encode(pages: pages, page: pageIndex) }
            return String(pageIndex)
        }
        return nil
    }

    private func currentProgress() -> Int? {
        if format == "PDF" {
            guard pdfPageCount > 0 else { return nil }
            return Int((Double(pdfPageIndex + 1) / Double(pdfPageCount) * 100).rounded())
        }
        if supportsPaged {
            guard !pages.isEmpty else { return nil }
            return Int((Double(pageIndex + 1) / Double(pages.count) * 100).rounded())
        }
        return nil
    }

    private func scheduleProgressSave() {
        guard env.session.isLoggedIn else { return }
        pendingSaveTask?.cancel()
        pendingSaveTask = Task {
            try? await Task.sleep(nanoseconds: 500_000_000)
            guard !Task.isCancelled else { return }
            await saveProgress()
        }
    }

    private func saveProgress() async {
        // 打开即关闭时保留原始 Web CFI，不让近似页码覆盖更精确的位置。
        guard !contentLoading, contentError == nil, env.session.isLoggedIn,
              readerGeneration == env.session.sessionGeneration, let cfi = currentCFI(), cfi != restoredPosition,
              let progress = currentProgress() else { return }
        if let updated: LibraryBorrow = try? await env.api.put("/library/\(book.id)/borrow", body: LibraryBorrowRequest(progress: progress, cfi: cfi)) {
            restoredPosition = cfi
            borrow = updated
        }
    }

    private func closeReader() {
        guard !closing else { return }
        closing = true
        pendingSaveTask?.cancel()
        Task {
            await saveProgress()
            onChanged()
            dismiss()
        }
    }

    private func addBookmark() async {
        guard env.session.isLoggedIn else {
            env.showMobileToast("登录后可添加书签", style: .warning)
            return
        }
        guard let cfi = currentCFI() else {
            env.showMobileToast("当前没有可添加书签的位置", style: .warning)
            return
        }
        do {
            let _: EmptyData = try await env.api.post("/library/\(book.id)/bookmarks", body: LibraryBookmarkRequest(cfi: cfi, label: ""))
            env.showMobileToast("已添加书签", style: .success)
            await reloadBookmarks()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func reloadBookmarks() async {
        guard env.session.isLoggedIn else { return }
        if let list: [LibraryBookmark] = try? await env.api.get("/library/\(book.id)/bookmarks") {
            bookmarks = list
        }
    }

    private func deleteBookmark(_ bookmark: LibraryBookmark) async {
        do {
            try await env.api.deleteVoid("/library/bookmarks/\(bookmark.id)")
            await reloadBookmarks()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func goToBookmark(_ bookmark: LibraryBookmark) {
        if format == "EPUB" {
            if let target = LibraryEpubPosition.restore(bookmark.cfi, progress: nil, pages: pages) {
                pageIndex = target
                showSidebar = false
            }
            return
        }
        guard let raw = bookmark.cfi, let target = Int(raw.trimmingCharacters(in: .whitespacesAndNewlines)) else { return }
        if format == "PDF" {
            if target >= 1 && target <= pdfPageCount {
                pdfPageIndex = target - 1
            }
        } else if supportsPaged {
            if target >= 0 && target < pages.count {
                pageIndex = target
            }
        }
        showSidebar = false
    }

    private func downloadBook() {
        guard !downloading else { return }
        downloading = true
        Task {
            do {
                let url = try await libraryDownloadTemporaryFile(env: env, book: book)
                shareItem = LibraryShareItem(url: url)
            } catch {
                env.showMobileToast(apiMessage(error), style: .error)
            }
            downloading = false
        }
    }
}
