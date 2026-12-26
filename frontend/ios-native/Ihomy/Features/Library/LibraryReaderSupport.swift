import SwiftUI
import UIKit
import PDFKit

// MARK: - 阅读器辅助模型与工具

struct LibraryTextPage: Identifiable {
    let id = UUID()
    let chapterIndex: Int?
    let text: String
}

/// 标题和段首缩进仅用于排版，书签和跨端位置仍由原始文本的 UTF-16 偏移计算。
struct LibraryReadingPage {
    let heading: String?
    let body: String

    init(text: String, chapterTitle: String?) {
        guard let title = chapterTitle, !title.isEmpty,
              text == title || text.hasPrefix(title + "\n") else {
            heading = nil
            body = text
            return
        }
        heading = title
        let paragraphs = text.dropFirst(title.count).drop(while: { $0 == "\n" })
        body = paragraphs.split(separator: "\n", omittingEmptySubsequences: false).map { part in
            guard let first = part.unicodeScalars.first, (0x3400...0x9fff).contains(first.value) else {
                return String(part)
            }
            return "\u{3000}\u{3000}" + part
        }.joined(separator: "\n")
    }

    /// 与 LibraryReader.vue 的 EPUB/TXT 点击区相同。中间区域保留给文字操作。
    static func turn(x: CGFloat, width: CGFloat) -> Int {
        guard width > 0, x >= 0, x <= width else { return 0 }
        if x < width * 0.3 { return -1 }
        if x > width * 0.7 { return 1 }
        return 0
    }
}

struct LibraryEpubTOCItem: Identifiable, Equatable {
    let id: Int
    let label: String
    let depth: Int
    let chapterIndex: Int
    let firstPage: Int
}

struct LibraryShareItem: Identifiable {
    let id = UUID()
    let url: URL
}

enum LibraryReaderPanel {
    case metadata
    case settings
    case bookmarks
}

/// 读取站内受保护文件(`/files/...`):登录后走带鉴权通道,游客/外链走公开通道。
func libraryLoadFileData(env: AppEnvironment, path: String) async throws -> Data {
    guard let url = AppConfig.fileURL(path) else {
        throw NSError(domain: "Library", code: 1, userInfo: [NSLocalizedDescriptionKey: "文件地址无效"])
    }
    let isExternal = !AppConfig.isSameOrigin(url)
    let loggedIn = await env.session.isLoggedIn
    if isExternal || !loggedIn {
        return try await env.http.rawData(url)
    }
    return try await env.api.rawFileData(url: url)
}

/// 下载并写入临时文件,用于系统分享/保存。
func libraryDownloadTemporaryFile(env: AppEnvironment, book: LibraryBook) async throws -> URL {
    guard let path = book.fileUrl, !path.isEmpty else {
        throw NSError(domain: "Library", code: 2, userInfo: [NSLocalizedDescriptionKey: "缺少文件地址"])
    }
    let data = try await libraryLoadFileData(env: env, path: path)
    let ext = book.formatUpper.isEmpty ? "bin" : book.formatUpper.lowercased()
    let safeTitle = sanitizeLibraryFilename(book.title)
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(safeTitle).\(ext)")
    try data.write(to: url, options: .atomic)
    return url
}

func sanitizeLibraryFilename(_ raw: String) -> String {
    let invalid = CharacterSet(charactersIn: "/\\:*?\"<>|\n\r")
    let cleaned = raw.components(separatedBy: invalid).joined(separator: " ")
    let trimmed = cleaned.trimmingCharacters(in: .whitespacesAndNewlines)
    return trimmed.isEmpty ? "book" : trimmed
}

func libraryDecodeText(_ data: Data) -> String? {
    if data.isEmpty { return "" }
    if let utf8 = String(data: data, encoding: .utf8) { return utf8 }
    let gbEncoding = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue)))
    if let gb = String(data: data, encoding: gbEncoding) { return gb }
    if let gbk = String(data: data, encoding: .init(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GBK_95.rawValue)))) {
        return gbk
    }
    return String(data: data, encoding: .isoLatin1)
}

/// TXT / EPUB 按 3000 字分页(对齐 Web `charsPerPage = 3000`)。
func libraryPaginate(text: String, chapterIndex: Int?, charsPerPage: Int = 3000) -> [LibraryTextPage] {
    guard !text.isEmpty else {
        return [LibraryTextPage(chapterIndex: chapterIndex, text: "")]
    }
    var result: [LibraryTextPage] = []
    var start = text.startIndex
    while start < text.endIndex {
        let end = text.index(start, offsetBy: charsPerPage, limitedBy: text.endIndex) ?? text.endIndex
        result.append(LibraryTextPage(chapterIndex: chapterIndex, text: String(text[start..<end])))
        start = end
    }
    if result.isEmpty {
        result.append(LibraryTextPage(chapterIndex: chapterIndex, text: ""))
    }
    return result
}

/// Web 的 CFI 含 DOM 路径；纯文本阅读器只能按章节近似恢复。
/// 原生端之间使用统一的章节和 UTF-16 偏移，兼容两种旧页码。
enum LibraryEpubPosition {
    static func encode(pages: [LibraryTextPage], page: Int) -> String? {
        guard pages.indices.contains(page), let chapter = pages[page].chapterIndex else { return nil }
        let offset = pages[..<page].reversed().prefix { $0.chapterIndex == chapter }
            .reduce(0) { $0 + $1.text.utf16.count }
        return "epubcfi(/6/\((chapter + 1) * 2)!/4/1:\(offset))"
    }

    static func restore(_ raw: String?, progress: Int?, pages: [LibraryTextPage]) -> Int? {
        guard !pages.isEmpty else { return nil }
        let value = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let legacy = value.lowercased().hasPrefix("epub:") ? String(value.dropFirst(5)) : value
        if let page = Int(legacy), pages.indices.contains(page) { return page }
        let pattern = #"^epubcfi\(\s*/\d+/(\d+)(?:\[[^\]]*\])?!(.+)\)$"#
        if let regex = try? NSRegularExpression(pattern: pattern),
           let match = regex.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)),
           let step = Int((value as NSString).substring(with: match.range(at: 1))), step >= 2, step.isMultiple(of: 2),
           let first = pages.firstIndex(where: { $0.chapterIndex == step / 2 - 1 }) {
            let path = (value as NSString).substring(with: match.range(at: 2))
            var offset = path.hasPrefix("/4/1:") ? Int(path.dropFirst(5)) ?? 0 : 0
            var page = first
            while page + 1 < pages.count, pages[page + 1].chapterIndex == pages[first].chapterIndex,
                  offset >= pages[page].text.utf16.count {
                offset -= pages[page].text.utf16.count
                page += 1
            }
            return page
        }
        guard let progress, (0...100).contains(progress) else { return nil }
        return (pages.count - 1) * progress / 100
    }
}

// MARK: - PDFKit 包装

struct LibraryPDFKitView: UIViewRepresentable {
    let document: PDFDocument
    @Binding var pageIndex: Int
    @Binding var zoom: CGFloat

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIView(context: Context) -> PDFView {
        let view = PDFView()
        view.document = document
        view.displayMode = .singlePage
        view.displayDirection = .horizontal
        view.usePageViewController(false)
        view.autoScales = true
        view.pageShadowsEnabled = true
        view.backgroundColor = .clear
        view.minScaleFactor = 0.25
        view.maxScaleFactor = 6
        context.coordinator.observe(view)
        if let target = document.page(at: max(0, min(pageIndex, document.pageCount - 1))) {
            view.go(to: target)
        }
        return view
    }

    func updateUIView(_ view: PDFView, context: Context) {
        context.coordinator.parent = self
        if view.document !== document {
            view.document = document
            view.autoScales = true
        }
        let safeIndex = max(0, min(pageIndex, max(0, document.pageCount - 1)))
        if let current = view.currentPage {
            let currentIndex = document.index(for: current)
            if currentIndex != safeIndex {
                context.coordinator.isSyncing = true
                if let target = document.page(at: safeIndex) {
                    view.go(to: target)
                }
                context.coordinator.isSyncing = false
            }
        } else if let target = document.page(at: safeIndex) {
            view.go(to: target)
        }
        let baseZoom = view.scaleFactorForSizeToFit
        if baseZoom > 0 {
            let targetScale = max(0.25, min(6, baseZoom * zoom))
            if abs(view.scaleFactor - targetScale) > 0.03 {
                view.scaleFactor = targetScale
            }
        }
    }

    final class Coordinator: NSObject {
        var parent: LibraryPDFKitView
        var isSyncing = false
        private var observer: NSObjectProtocol?

        init(_ parent: LibraryPDFKitView) {
            self.parent = parent
        }

        func observe(_ view: PDFView) {
            observer = NotificationCenter.default.addObserver(
                forName: .PDFViewPageChanged,
                object: view,
                queue: .main
            ) { [weak self, weak view] _ in
                guard let self, let view, let document = view.document, let page = view.currentPage else { return }
                let index = document.index(for: page)
                if index != self.parent.pageIndex {
                    DispatchQueue.main.async {
                        if self.parent.pageIndex != index {
                            self.parent.pageIndex = index
                        }
                    }
                }
            }
        }

        deinit {
            if let observer {
                NotificationCenter.default.removeObserver(observer)
            }
        }
    }
}

// MARK: - 系统分享/保存面板

struct LibraryShareSheet: UIViewControllerRepresentable {
    let items: [URL]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
