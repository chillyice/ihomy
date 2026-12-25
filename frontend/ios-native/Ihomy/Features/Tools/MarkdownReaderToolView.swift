import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Markdown 阅读器:本地选择 .md/.markdown/.txt 文件,原生解析渲染标题、代码块、列表、引用、表格、链接等语法。
/// 文件大小上限 10MB;全部在本机处理,不上传。
struct MarkdownReaderToolView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var showImporter = false
    @State private var fileName = ""
    @State private var document: ToolsMarkdownDocument?

    private let maxFileSize = 10 * 1024 * 1024

    private var palette: ThemePalette { env.theme.palette }

    private var allowedTypes: [UTType] {
        var types: [UTType] = [.plainText, .text]
        for ext in ["md", "markdown"] {
            if let type = UTType(filenameExtension: ext) { types.append(type) }
        }
        return types
    }

    var body: some View {
        VStack(spacing: 16) {
            toolbar
            if let document, !document.blocks.isEmpty {
                ScrollView {
                    ToolsMarkdownBlocksView(blocks: document.blocks, palette: palette)
                        .padding(env.layout.isMobileLayout ? 12 : 16)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            } else {
                emptyCard
                Spacer(minLength: 0)
            }
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
        .padding(.top, 10)
        .padding(.bottom, 18)
        .frame(maxWidth: 1200)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background { pageBackground }
        .navigationTitle("Markdown 阅读器")
        .fileImporter(isPresented: $showImporter, allowedContentTypes: allowedTypes, allowsMultipleSelection: false) { result in
            switch result {
            case .success(let urls):
                if let url = urls.first { load(url: url) }
            case .failure:
                env.showMobileToast("文件加载失败", style: .error)
            }
        }
    }

    @ViewBuilder
    private var pageBackground: some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    // MARK: 工具栏

    @ViewBuilder
    private var toolbar: some View {
        if env.layout.isMobileLayout {
            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    fileNameField
                    clearButton
                }
                HStack(spacing: 8) {
                    openButton
                    Spacer(minLength: 4)
                    copyHtmlButton
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(toolbarBackground)
            .overlay(toolbarBorder)
        } else {
            HStack(spacing: 10) {
                fileNameField
                    .frame(width: 240)
                openButton
                clearButton
                Spacer(minLength: 8)
                copyHtmlButton
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(toolbarBackground)
            .overlay(toolbarBorder)
        }
    }

    @ViewBuilder
    private var toolbarBackground: some View {
        if palette.isWarm {
            WarmPaperHeaderBackground(palette: palette)
        } else {
            RoundedRectangle(cornerRadius: 16, style: .continuous).fill(palette.card)
        }
    }

    private var toolbarBorder: some View {
        RoundedRectangle(cornerRadius: palette.isWarm ? 5 : 16, style: .continuous)
            .strokeBorder(palette.border.opacity(0.6), lineWidth: 1)
    }

    private var fileNameField: some View {
        HStack(spacing: 6) {
            Image(systemName: "doc.text")
                .font(.system(size: 12))
                .foregroundStyle(palette.textTertiary)
            Text(fileName.isEmpty ? "文件名" : fileName)
                .font(.system(size: 13))
                .foregroundStyle(fileName.isEmpty ? palette.textTertiary : palette.text)
                .lineLimit(1)
                .truncationMode(.middle)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.45 : 0.35), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private var openButton: some View {
        Button {
            showImporter = true
        } label: {
            Label("打开文件", systemImage: "folder")
        }
        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
    }

    private var clearButton: some View {
        Button {
            clearContent()
        } label: {
            Text("清空")
        }
        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        .disabled(fileName.isEmpty && document == nil)
        .opacity(fileName.isEmpty && document == nil ? 0.45 : 1)
    }

    private var copyHtmlButton: some View {
        Button {
            copyHtml()
        } label: {
            Text("复制 HTML")
        }
        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        .disabled(document?.html.isEmpty ?? true)
        .opacity((document?.html.isEmpty ?? true) ? 0.45 : 1)
    }

    private var emptyCard: some View {
        VStack(spacing: 16) {
            Image(systemName: "doc.text")
                .font(.system(size: 44, weight: .regular))
                .foregroundStyle(palette.textSecondary)
            Text("暂无内容")
                .font(.system(size: 16))
                .foregroundStyle(palette.text)
            Text("点击「打开文件」选择 .md 或 .txt 文件，或粘贴 Markdown 文本")
                .font(.system(size: 14))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
                .lineSpacing(4)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 60)
        .frame(maxWidth: .infinity, alignment: .center)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    // MARK: 行为

    private func clearContent() {
        document = nil
        fileName = ""
        env.showMobileToast("已清空", style: .normal)
    }

    private func copyHtml() {
        guard let html = document?.html, !html.isEmpty else { return }
        UIPasteboard.general.string = html
        env.showMobileToast("已复制", style: .success)
    }

    private func load(url: URL) {
        let name = url.lastPathComponent
        fileName = name
        let ext = url.pathExtension.lowercased()
        guard ["md", "markdown", "txt"].contains(ext) else {
            document = nil
            env.showMobileToast("无法识别的文件格式，请选择 .md、.markdown 或 .txt 文件", style: .error)
            return
        }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let values = try? url.resourceValues(forKeys: [.fileSizeKey])
            if let size = values?.fileSize, size > maxFileSize {
                document = nil
                env.showMobileToast("文件过大，最大支持 10MB", style: .error)
                return
            }
            let data = try Data(contentsOf: url)
            if data.count > maxFileSize {
                document = nil
                env.showMobileToast("文件过大，最大支持 10MB", style: .error)
                return
            }
            let raw = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            document = raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : ToolsMarkdownParser.parse(raw)
            env.showMobileToast("文件加载成功", style: .success)
        } catch {
            document = nil
            env.showMobileToast("文件读取失败", style: .error)
        }
    }
}

// MARK: - 文档模型

private enum ToolsMarkdownAlign {
    case leading, center, trailing
}

private indirect enum ToolsMarkdownBlock {
    case heading(level: Int, text: String)
    case paragraph(String)
    case code(language: String, code: String)
    case quote([ToolsMarkdownBlock])
    case list(ordered: Bool, start: Int, items: [[ToolsMarkdownBlock]])
    case table(headers: [String], aligns: [ToolsMarkdownAlign], rows: [[String]])
    case rule
}

private struct ToolsMarkdownDocument {
    let blocks: [ToolsMarkdownBlock]
    let html: String
}

// MARK: - 解析器

private enum ToolsMarkdownParser {
    static func parse(_ source: String) -> ToolsMarkdownDocument {
        let normalized = source
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        let lines = normalized.components(separatedBy: "\n")
        let blocks = parseBlocks(lines)
        return ToolsMarkdownDocument(blocks: blocks, html: renderHTML(blocks))
    }

    private static func parseBlocks(_ lines: [String]) -> [ToolsMarkdownBlock] {
        var blocks: [ToolsMarkdownBlock] = []
        var i = 0
        while i < lines.count {
            let raw = lines[i]
            let trimmed = raw.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty {
                i += 1
                continue
            }
            if let fence = fenceOpen(raw) {
                var codeLines: [String] = []
                i += 1
                while i < lines.count {
                    let t = lines[i].trimmingCharacters(in: .whitespaces)
                    if isFenceClose(t, fence: fence) { break }
                    codeLines.append(lines[i])
                    i += 1
                }
                if i < lines.count { i += 1 }
                blocks.append(.code(language: fence.language, code: codeLines.joined(separator: "\n")))
                continue
            }
            if i + 1 < lines.count, !trimmed.isEmpty, let level = setextLevel(lines[i + 1]), !isListLine(raw), atxHeading(raw) == nil, !isHr(trimmed) {
                blocks.append(.heading(level: level, text: trimmed))
                i += 2
                continue
            }
            if let heading = atxHeading(raw) {
                blocks.append(.heading(level: heading.level, text: heading.text))
                i += 1
                continue
            }
            if isHr(trimmed) {
                blocks.append(.rule)
                i += 1
                continue
            }
            if trimmed.hasPrefix(">") {
                var quoteLines: [String] = []
                while i < lines.count {
                    let t = lines[i].trimmingCharacters(in: .whitespaces)
                    if t.hasPrefix(">") {
                        var content = String(t.dropFirst())
                        if content.hasPrefix(" ") { content.removeFirst() }
                        quoteLines.append(content)
                        i += 1
                    } else {
                        break
                    }
                }
                blocks.append(.quote(parseBlocks(quoteLines)))
                continue
            }
            if i + 1 < lines.count, raw.contains("|"), isTableSeparator(lines[i + 1]) {
                let headers = splitTableRow(raw)
                let aligns = tableAligns(lines[i + 1])
                i += 2
                var rows: [[String]] = []
                while i < lines.count {
                    let t = lines[i].trimmingCharacters(in: .whitespaces)
                    if t.isEmpty || !t.contains("|") { break }
                    rows.append(splitTableRow(lines[i]))
                    i += 1
                }
                blocks.append(.table(headers: headers, aligns: aligns, rows: rows))
                continue
            }
            if let firstMarker = listMarker(raw) {
                let baseIndent = firstMarker.indent
                let ordered = firstMarker.ordered
                let startNumber = firstMarker.number
                var items: [[ToolsMarkdownBlock]] = []
                var itemIndexLine = i

                while itemIndexLine < lines.count, let marker = listMarker(lines[itemIndexLine]),
                      marker.indent == baseIndent, marker.ordered == ordered {
                    var itemLines: [String] = [marker.content]
                    var cursor = itemIndexLine + 1
                    while cursor < lines.count {
                        let line = lines[cursor]
                        let t = line.trimmingCharacters(in: .whitespaces)
                        if t.isEmpty {
                            var j = cursor
                            while j < lines.count, lines[j].trimmingCharacters(in: .whitespaces).isEmpty { j += 1 }
                            if j >= lines.count { break }
                            let nextLine = lines[j]
                            let nextMarker = listMarker(nextLine)
                            if let nextMarker, nextMarker.indent == baseIndent, nextMarker.ordered == ordered {
                                break
                            }
                            if leadingSpaces(nextLine) > baseIndent {
                                itemLines.append("")
                                cursor += 1
                                continue
                            }
                            break
                        }
                        if let nm = listMarker(line) {
                            if nm.indent == baseIndent {
                                break
                            }
                            if nm.indent < baseIndent {
                                break
                            }
                            itemLines.append(line)
                            cursor += 1
                            continue
                        }
                        let indent = leadingSpaces(line)
                        if indent > baseIndent {
                            itemLines.append(line)
                            cursor += 1
                            continue
                        }
                        if fenceOpen(line) != nil || atxHeading(line) != nil || isHr(t) || t.hasPrefix(">") {
                            break
                        }
                        if cursor + 1 < lines.count, line.contains("|"), isTableSeparator(lines[cursor + 1]) {
                            break
                        }
                        // 惰性续行
                        itemLines.append(t)
                        cursor += 1
                    }
                    items.append(parseBlocks(itemLines))

                    var j = cursor
                    while j < lines.count, lines[j].trimmingCharacters(in: .whitespaces).isEmpty { j += 1 }
                    if j < lines.count, let nextMarker = listMarker(lines[j]), nextMarker.indent == baseIndent, nextMarker.ordered == ordered {
                        itemIndexLine = j
                    } else {
                        itemIndexLine = cursor
                        break
                    }
                }
                blocks.append(.list(ordered: ordered, start: startNumber, items: items))
                i = max(itemIndexLine, i + 1)
                // 跳过列表项之间遗留的空行(紧随其后的内容交给外层循环)
                while i < lines.count, lines[i].trimmingCharacters(in: .whitespaces).isEmpty { i += 1 }
                continue
            }
            if trimmed.hasPrefix("<!--") {
                // HTML 注释块直接丢弃
                while i < lines.count {
                    if lines[i].contains("-->") { i += 1; break }
                    i += 1
                }
                continue
            }
            var paraLines: [String] = []
            while i < lines.count {
                let line = lines[i]
                let t = line.trimmingCharacters(in: .whitespaces)
                if t.isEmpty { break }
                if !paraLines.isEmpty, isBlockStart(lines, at: i) { break }
                paraLines.append(line)
                i += 1
            }
            if !paraLines.isEmpty {
                blocks.append(.paragraph(joinParagraph(paraLines)))
            } else {
                i += 1
            }
        }
        return blocks
    }

    private static func joinParagraph(_ lines: [String]) -> String {
        var out = ""
        for (idx, raw) in lines.enumerated() {
            let hardBreak = raw.hasSuffix("  ")
            let t = raw.trimmingCharacters(in: .whitespaces)
            if idx == 0 {
                out = t
            } else {
                out += t
            }
            if idx < lines.count - 1 {
                out += hardBreak ? "\n" : " "
            }
        }
        return out
    }

    private static func isBlockStart(_ lines: [String], at index: Int) -> Bool {
        let raw = lines[index]
        let t = raw.trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return true }
        if fenceOpen(raw) != nil { return true }
        if atxHeading(raw) != nil { return true }
        if isHr(t) { return true }
        if t.hasPrefix(">") { return true }
        if listMarker(raw) != nil { return true }
        if index + 1 < lines.count, raw.contains("|"), isTableSeparator(lines[index + 1]) { return true }
        return false
    }

    private static func isListLine(_ raw: String) -> Bool {
        listMarker(raw) != nil
    }

    private struct FenceInfo {
        let char: Character
        let count: Int
        let language: String
    }

    private static func fenceOpen(_ raw: String) -> FenceInfo? {
        let indent = leadingSpaces(raw)
        guard indent <= 3 else { return nil }
        let t = raw.trimmingCharacters(in: .whitespaces)
        guard let first = t.first, first == "`" || first == "~" else { return nil }
        var count = 0
        for ch in t {
            if ch == first { count += 1 } else { break }
        }
        guard count >= 3 else { return nil }
        let rest = String(t.dropFirst(count)).trimmingCharacters(in: .whitespaces)
        if first == "`" && rest.contains("`") { return nil }
        let lang = rest.split(separator: " ").first.map(String.init) ?? ""
        return FenceInfo(char: first, count: count, language: lang)
    }

    private static func isFenceClose(_ trimmed: String, fence: FenceInfo) -> Bool {
        guard !trimmed.isEmpty, trimmed.allSatisfy({ $0 == fence.char }), trimmed.count >= fence.count else { return false }
        return true
    }

    private static func setextLevel(_ raw: String) -> Int? {
        let t = raw.trimmingCharacters(in: .whitespaces)
        guard t.count >= 1 else { return nil }
        if t.allSatisfy({ $0 == "=" }) { return 1 }
        if t.allSatisfy({ $0 == "-" }) { return 2 }
        return nil
    }

    private static func atxHeading(_ raw: String) -> (level: Int, text: String)? {
        let indent = leadingSpaces(raw)
        guard indent <= 3 else { return nil }
        let t = raw.trimmingCharacters(in: .whitespaces)
        var level = 0
        for ch in t {
            if ch == "#" { level += 1 } else { break }
        }
        guard level >= 1, level <= 6 else { return nil }
        let rest = String(t.dropFirst(level))
        guard rest.isEmpty || rest.first == " " || rest.first == "\t" else { return nil }
        var text = rest.trimmingCharacters(in: .whitespaces)
        // 去掉可选的收尾 #
        while text.hasSuffix("#") {
            text.removeLast()
        }
        text = text.trimmingCharacters(in: .whitespaces)
        return (min(level, 4), text)
    }

    private static func isHr(_ trimmed: String) -> Bool {
        let compact = trimmed.replacingOccurrences(of: " ", with: "")
        guard compact.count >= 3 else { return false }
        guard let first = compact.first, first == "-" || first == "*" || first == "_" else { return false }
        return compact.allSatisfy { $0 == first }
    }

    private static func leadingSpaces(_ raw: String) -> Int {
        var count = 0
        for ch in raw {
            if ch == " " { count += 1 }
            else if ch == "\t" { count += 4 }
            else { break }
        }
        return count
    }

    private struct ListMarkerInfo {
        let indent: Int
        let ordered: Bool
        let number: Int
        let content: String
    }

    private static func listMarker(_ raw: String) -> ListMarkerInfo? {
        let indent = leadingSpaces(raw)
        var rest = raw
        var removed = 0
        while removed < indent, let first = rest.first, first == " " || first == "\t" {
            rest.removeFirst()
            removed += first == "\t" ? 4 : 1
        }
        guard let first = rest.first else { return nil }
        if first == "-" || first == "*" || first == "+" {
            let after = rest.dropFirst()
            guard after.isEmpty || after.first == " " || after.first == "\t" else { return nil }
            let content = after.trimmingCharacters(in: .whitespaces)
            return ListMarkerInfo(indent: indent, ordered: false, number: 0, content: content)
        }
        if first.isNumber {
            var digits = ""
            var idx = rest.startIndex
            while idx < rest.endIndex, rest[idx].isNumber {
                digits.append(rest[idx])
                idx = rest.index(after: idx)
            }
            guard idx < rest.endIndex, rest[idx] == "." || rest[idx] == ")" else { return nil }
            let afterPunct = rest.index(after: idx)
            guard afterPunct == rest.endIndex || rest[afterPunct] == " " || rest[afterPunct] == "\t" else { return nil }
            let content = String(rest[afterPunct...]).trimmingCharacters(in: .whitespaces)
            return ListMarkerInfo(indent: indent, ordered: true, number: Int(digits) ?? 1, content: content)
        }
        return nil
    }

    private static func isTableSeparator(_ raw: String) -> Bool {
        let t = raw.trimmingCharacters(in: .whitespaces)
        guard t.contains("-") else { return false }
        var stripped = t
        if stripped.hasPrefix("|") { stripped.removeFirst() }
        if stripped.hasSuffix("|") { stripped.removeLast() }
        let cells = stripped.split(separator: "|", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
        guard !cells.isEmpty else { return false }
        for cell in cells {
            guard !cell.isEmpty else { return false }
            var body = cell
            if body.hasPrefix(":") { body.removeFirst() }
            if body.hasSuffix(":") { body.removeLast() }
            guard !body.isEmpty, body.allSatisfy({ $0 == "-" }) else { return false }
        }
        return true
    }

    private static func splitTableRow(_ raw: String) -> [String] {
        var t = raw.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("|") { t.removeFirst() }
        if t.hasSuffix("|") && !t.hasSuffix("\\|") { t.removeLast() }
        var cells: [String] = []
        var current = ""
        var escaped = false
        for ch in t {
            if escaped {
                current.append(ch)
                escaped = false
                continue
            }
            if ch == "\\" {
                escaped = true
                continue
            }
            if ch == "|" {
                cells.append(current.trimmingCharacters(in: .whitespaces))
                current = ""
            } else {
                current.append(ch)
            }
        }
        cells.append(current.trimmingCharacters(in: .whitespaces))
        return cells
    }

    private static func tableAligns(_ raw: String) -> [ToolsMarkdownAlign] {
        let cells = splitTableRow(raw)
        return cells.map { cell in
            let left = cell.hasPrefix(":")
            let right = cell.hasSuffix(":")
            if left && right { return .center }
            if right { return .trailing }
            return .leading
        }
    }

    // MARK: 安全 HTML 输出(复制 HTML 用)

    private static func renderHTML(_ blocks: [ToolsMarkdownBlock]) -> String {
        blocks.map { block in
            switch block {
            case .heading(let level, let text):
                let tag = "h\(max(2, min(4, level == 1 ? 2 : level)))"
                return "<\(tag)>\(inlineHTML(text))</\(tag)>"
            case .paragraph(let text):
                return "<p>\(inlineHTML(text))</p>"
            case .code(let language, let code):
                let cls = normalizedLanguage(language).isEmpty ? "" : " class=\"language-\(escapeAttr(normalizedLanguage(language)))\""
                return "<pre><code\(cls)>\(escapeHTML(code))</code></pre>"
            case .quote(let children):
                return "<blockquote>\n\(renderHTML(children))\n</blockquote>"
            case .list(let ordered, let start, let items):
                let tag = ordered ? "ol" : "ul"
                let startAttr = ordered && start != 1 ? " start=\"\(start)\"" : ""
                let body = items.map { item in
                    "<li>\(renderHTML(item))</li>"
                }.joined(separator: "\n")
                return "<\(tag)\(startAttr)>\n\(body)\n</\(tag)>"
            case .table(let headers, let aligns, let rows):
                let head = headers.enumerated().map { idx, cell in
                    "<th\(alignAttr(aligns, idx))>\(inlineHTML(cell))</th>"
                }.joined()
                let body = rows.map { row in
                    let cells = headers.indices.map { idx in
                        "<td\(alignAttr(aligns, idx))>\(inlineHTML(idx < row.count ? row[idx] : ""))</td>"
                    }.joined()
                    return "<tr>\(cells)</tr>"
                }.joined(separator: "\n")
                return "<table>\n<thead><tr>\(head)</tr></thead>\n<tbody>\n\(body)\n</tbody>\n</table>"
            case .rule:
                return "<hr>"
            }
        }.joined(separator: "\n")
    }

    private static func alignAttr(_ aligns: [ToolsMarkdownAlign], _ idx: Int) -> String {
        guard idx < aligns.count else { return "" }
        switch aligns[idx] {
        case .leading: return ""
        case .center: return " style=\"text-align:center\""
        case .trailing: return " style=\"text-align:right\""
        }
    }

    private static func normalizedLanguage(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    private static func escapeHTML(_ text: String) -> String {
        text.replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
    }

    private static func escapeAttr(_ text: String) -> String {
        escapeHTML(text)
            .replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&#39;")
    }

    private static func safeURL(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let lower = trimmed.lowercased()
        if lower.hasPrefix("http://") || lower.hasPrefix("https://") || lower.hasPrefix("mailto:") || lower.hasPrefix("/") || lower.hasPrefix("#") || lower.hasPrefix("./") || lower.hasPrefix("../") {
            return trimmed
        }
        return nil
    }

    /// 行内 Markdown → 安全 HTML(转义全部 HTML 标签,只放行安全链接)。
    private static func inlineHTML(_ text: String) -> String {
        let chars = Array(text)
        var out = ""
        var i = 0
        while i < chars.count {
            let ch = chars[i]
            if ch == "\\", i + 1 < chars.count {
                out += escapeHTML(String(chars[i + 1]))
                i += 2
                continue
            }
            if ch == "`" {
                var run = 0
                while i + run < chars.count, chars[i + run] == "`" { run += 1 }
                let fence = String(repeating: "`", count: run)
                let searchStart = i + run
                if let close = findFence(chars, from: searchStart, fence: fence) {
                    var content = String(chars[searchStart..<close])
                    if content.hasPrefix(" ") && content.hasSuffix(" ") && content.count > 1 {
                        content = String(content.dropFirst().dropLast())
                    }
                    out += "<code>\(escapeHTML(content))</code>"
                    i = close + run
                    continue
                }
            }
            if ch == "<" {
                if let end = chars[i...].firstIndex(of: ">") {
                    let inside = String(chars[(i + 1)..<end])
                    if inside.lowercased().hasPrefix("http://") || inside.lowercased().hasPrefix("https://") {
                        let url = escapeAttr(inside)
                        out += "<a href=\"\(url)\">\(escapeHTML(inside))</a>"
                        i = end + 1
                        continue
                    }
                    // 原始 HTML 标签一律剥离,避免脚本或事件属性进入复制结果
                    if inside.first == "/" || inside.first?.isLetter == true || inside.first == "!" {
                        i = end + 1
                        continue
                    }
                }
            }
            if ch == "!", i + 1 < chars.count, chars[i + 1] == "[" {
                if let parsed = parseLink(chars, bracketStart: i + 1) {
                    let alt = escapeAttr(plainInline(parsed.label))
                    if let url = safeURL(parsed.url) {
                        out += "<img src=\"\(escapeAttr(url))\" alt=\"\(alt)\">"
                    } else {
                        out += alt
                    }
                    i = parsed.end
                    continue
                }
            }
            if ch == "[" {
                if let parsed = parseLink(chars, bracketStart: i) {
                    let inner = inlineHTML(parsed.label)
                    if let url = safeURL(parsed.url) {
                        out += "<a href=\"\(escapeAttr(url))\">\(inner)</a>"
                    } else {
                        out += inner
                    }
                    i = parsed.end
                    continue
                }
            }
            if (ch == "*" || ch == "_"), i + 1 < chars.count, chars[i + 1] == ch {
                let fence = String(repeating: ch, count: 2)
                if let close = findFence(chars, from: i + 2, fence: fence), close > i + 2 {
                    let inner = inlineHTML(String(chars[(i + 2)..<close]))
                    out += "<strong>\(inner)</strong>"
                    i = close + 2
                    continue
                }
            }
            if ch == "~", i + 1 < chars.count, chars[i + 1] == "~" {
                if let close = findFence(chars, from: i + 2, fence: "~~"), close > i + 2 {
                    let inner = inlineHTML(String(chars[(i + 2)..<close]))
                    out += "<del>\(inner)</del>"
                    i = close + 2
                    continue
                }
            }
            if ch == "*" || ch == "_" {
                if let close = findSingleFence(chars, from: i + 1, char: ch), close > i + 1 {
                    let inner = inlineHTML(String(chars[(i + 1)..<close]))
                    out += "<em>\(inner)</em>"
                    i = close + 1
                    continue
                }
            }
            if ch == "\n" {
                out += "<br>"
                i += 1
                continue
            }
            out += escapeHTML(String(ch))
            i += 1
        }
        return out
    }

    private static func plainInline(_ text: String) -> String {
        var out = ""
        var i = 0
        let chars = Array(text)
        while i < chars.count {
            let ch = chars[i]
            if ch == "\\", i + 1 < chars.count {
                out.append(chars[i + 1])
                i += 2
                continue
            }
            if ch == "`" || ch == "*" || ch == "_" || ch == "~" || ch == "[" || ch == "]" || ch == "!" {
                i += 1
                continue
            }
            out.append(ch)
            i += 1
        }
        return out
    }

    private static func findFence(_ chars: [Character], from start: Int, fence: String) -> Int? {
        let fenceChars = Array(fence)
        let count = fenceChars.count
        guard count > 0, start <= chars.count - count else { return nil }
        var i = start
        while i <= chars.count - count {
            var match = true
            for k in 0..<count where chars[i + k] != fenceChars[k] {
                match = false
                break
            }
            if match { return i }
            i += 1
        }
        return nil
    }

    private static func findSingleFence(_ chars: [Character], from start: Int, char: Character) -> Int? {
        guard start < chars.count else { return nil }
        var i = start
        while i < chars.count {
            if chars[i] == char {
                if i + 1 < chars.count, chars[i + 1] == char {
                    i += 2
                    continue
                }
                if i > start, chars[i - 1] != " " {
                    return i
                }
            }
            i += 1
        }
        return nil
    }

    private static func parseLink(_ chars: [Character], bracketStart: Int) -> (label: String, url: String, end: Int)? {
        var i = bracketStart + 1
        var label = ""
        var depth = 0
        while i < chars.count {
            let c = chars[i]
            if c == "\\", i + 1 < chars.count {
                label.append(c)
                label.append(chars[i + 1])
                i += 2
                continue
            }
            if c == "[" { depth += 1; label.append(c); i += 1; continue }
            if c == "]" {
                if depth == 0 { break }
                depth -= 1
                label.append(c)
                i += 1
                continue
            }
            label.append(c)
            i += 1
        }
        guard i < chars.count, chars[i] == "]", i + 1 < chars.count, chars[i + 1] == "(" else { return nil }
        i += 2
        while i < chars.count, chars[i] == " " { i += 1 }
        var url = ""
        if i < chars.count, chars[i] == "<" {
            i += 1
            while i < chars.count, chars[i] != ">" { url.append(chars[i]); i += 1 }
            if i < chars.count { i += 1 }
        } else {
            var paren = 0
            while i < chars.count {
                let c = chars[i]
                if c == " " || c == "\t" || c == "\n" { break }
                if c == "(" { paren += 1 }
                if c == ")" {
                    if paren == 0 { break }
                    paren -= 1
                }
                url.append(c)
                i += 1
            }
        }
        while i < chars.count, chars[i] == " " { i += 1 }
        if i < chars.count, chars[i] == "\"" || chars[i] == "'" {
            let quote = chars[i]
            i += 1
            while i < chars.count, chars[i] != quote { i += 1 }
            if i < chars.count { i += 1 }
        }
        while i < chars.count, chars[i] == " " { i += 1 }
        guard i < chars.count, chars[i] == ")" else { return nil }
        return (label, url, i + 1)
    }
}

// MARK: - 行内富文本

private enum ToolsMarkdownInline {
    static func attributed(_ text: String, palette: ThemePalette, baseSize: CGFloat) -> AttributedString {
        let cleaned = sanitizeRawHTML(text)
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        var result = (try? AttributedString(markdown: cleaned, options: options)) ?? AttributedString(cleaned)
        let runs = Array(result.runs)
        for run in runs {
            if let link = run.link {
                let scheme = link.scheme?.lowercased() ?? ""
                if scheme != "http" && scheme != "https" && scheme != "mailto" {
                    result[run.range].link = nil
                }
            }
            if let intent = run.inlinePresentationIntent, intent.contains(.code) {
                result[run.range].font = .system(size: max(11, baseSize - 1), design: .monospaced)
            }
        }
        return result
    }

    static func sanitizeRawHTML(_ text: String) -> String {
        var s = text
        // 去掉 HTML 注释
        s = s.replacingOccurrences(of: "<!--[\\s\\S]*?-->", with: "", options: .regularExpression)
        // 去掉标签,但保留 <https://...> 自动链接
        s = s.replacingOccurrences(of: "<(?!https?://)[a-zA-Z/!][^>]*>", with: "", options: .regularExpression)
        return s
    }
}

// MARK: - 块渲染

private struct ToolsMarkdownBlocksView: View {
    let blocks: [ToolsMarkdownBlock]
    let palette: ThemePalette

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                blockView(block)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func blockView(_ block: ToolsMarkdownBlock) -> some View {
        switch block {
        case .heading(let level, let text):
            headingView(level: level, text: text)
        case .paragraph(let text):
            let attr = ToolsMarkdownInline.attributed(text, palette: palette, baseSize: 15)
            Text(attr)
                .font(.system(size: 15))
                .foregroundStyle(palette.text)
                .lineSpacing(6)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        case .code(let language, let code):
            VStack(alignment: .leading, spacing: 4) {
                if !language.isEmpty {
                    Text(language.lowercased())
                        .font(ToolsUI.mono(10.5))
                        .foregroundStyle(palette.textTertiary)
                }
                ScrollView(.horizontal, showsIndicators: true) {
                    Text(code.isEmpty ? " " : code)
                        .font(ToolsUI.mono(12.5))
                        .foregroundStyle(palette.text)
                        .textSelection(.enabled)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border.opacity(0.7), lineWidth: 1))
            }
        case .quote(let children):
            HStack(alignment: .top, spacing: 10) {
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(palette.brand.opacity(0.55))
                    .frame(width: 3)
                AnyView(ToolsMarkdownBlocksView(blocks: children, palette: palette))
                    .foregroundStyle(palette.textSecondary)
            }
            .padding(.vertical, 2)
            .frame(maxWidth: .infinity, alignment: .leading)
        case .list(let ordered, let start, let items):
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Array(items.enumerated()), id: \.offset) { idx, item in
                    HStack(alignment: .top, spacing: 6) {
                        Text(ordered ? "\(start + idx)." : "•")
                            .font(.system(size: 15, weight: .regular))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 24, alignment: .trailing)
                            .padding(.top, 1)
                        AnyView(ToolsMarkdownBlocksView(blocks: item, palette: palette))
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        case .table(let headers, let aligns, let rows):
            tableView(headers: headers, aligns: aligns, rows: rows)
        case .rule:
            Rectangle()
                .fill(palette.line)
                .frame(height: 1)
                .padding(.vertical, 6)
        }
    }

    @ViewBuilder
    private func headingView(level: Int, text: String) -> some View {
        let capped = max(2, min(4, level == 1 ? 2 : level))
        let size: CGFloat = capped == 2 ? 20 : (capped == 3 ? 17 : 15.5)
        let attr = ToolsMarkdownInline.attributed(text, palette: palette, baseSize: size)
        Text(attr)
            .font(.system(size: size, weight: .semibold))
            .foregroundStyle(palette.text)
            .lineSpacing(3)
            .textSelection(.enabled)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 6)
            .overlay(alignment: .bottom) {
                if capped == 2 {
                    Rectangle().fill(palette.line).frame(height: 1).offset(y: 5)
                }
            }
            .padding(.bottom, capped == 2 ? 4 : 0)
    }

    private func columnWidths(headers: [String], rows: [[String]]) -> [CGFloat] {
        let count = headers.count
        var widths = [CGFloat](repeating: 64, count: count)
        for col in 0..<count {
            var maxLen = displayLength(headers[col])
            for row in rows where col < row.count {
                maxLen = max(maxLen, displayLength(row[col]))
            }
            widths[col] = min(300, max(64, CGFloat(maxLen) * 7.6 + 22))
        }
        return widths
    }

    private func displayLength(_ text: String) -> Int {
        var len = 0
        for scalar in text.unicodeScalars {
            if scalar.value >= 0x2E80 { len += 2 } else { len += 1 }
        }
        return len
    }

    private func tableView(headers: [String], aligns: [ToolsMarkdownAlign], rows: [[String]]) -> some View {
        let widths = columnWidths(headers: headers, rows: rows)
        let total = widths.reduce(0, +)
        return ScrollView(.horizontal, showsIndicators: true) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    ForEach(Array(headers.enumerated()), id: \.offset) { idx, cell in
                        cellText(cell, width: widths[idx], align: aligns.indices.contains(idx) ? aligns[idx] : .leading, bold: true)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                    }
                }
                .background(palette.backgroundSecondary.opacity(0.65))
                ForEach(Array(rows.enumerated()), id: \.offset) { rowIdx, row in
                    HStack(spacing: 0) {
                        ForEach(Array(headers.enumerated()), id: \.offset) { idx, _ in
                            cellText(idx < row.count ? row[idx] : "", width: widths[idx], align: aligns.indices.contains(idx) ? aligns[idx] : .leading, bold: false)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 7)
                        }
                    }
                    .background(rowIdx.isMultiple(of: 2) ? Color.clear : palette.backgroundSecondary.opacity(0.28))
                    Rectangle().fill(palette.line).frame(height: 1)
                }
            }
            .frame(minWidth: total, alignment: .leading)
            .background(palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func cellText(_ text: String, width: CGFloat, align: ToolsMarkdownAlign, bold: Bool) -> some View {
        let attr = ToolsMarkdownInline.attributed(text, palette: palette, baseSize: 13)
        return Text(attr)
            .font(.system(size: 13, weight: bold ? .semibold : .regular))
            .foregroundStyle(bold ? palette.text : palette.text.opacity(0.92))
            .lineSpacing(3)
            .multilineTextAlignment(align == .leading ? .leading : (align == .center ? .center : .trailing))
            .frame(width: width, alignment: align == .leading ? .leading : (align == .center ? .center : .trailing))
    }
}
