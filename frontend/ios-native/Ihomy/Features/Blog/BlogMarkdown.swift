import SwiftUI

// MARK: - Markdown 解析（口径对齐 Web utils/markdown.js + styles/markdown.css）

struct BlogHeading: Identifiable, Hashable {
    let id: String
    let text: String
    let level: Int
}

enum BlogMarkdownBlock: Identifiable {
    case heading(id: String, level: Int, text: String)
    case paragraph(String)
    case list(ordered: Bool, items: [BlogListItem])
    case quote(String)
    case code(language: String, code: String)
    case table(headers: [String], rows: [[String]])
    case image(alt: String, url: String)
    case rule

    var id: String {
        switch self {
        case .heading(let id, _, _): return "h-\(id)"
        case .paragraph(let text): return "p-\(abs(text.hashValue))"
        case .list(_, let items): return "l-\(abs(items.map(\.text).joined().hashValue))"
        case .quote(let text): return "q-\(abs(text.hashValue))"
        case .code(let language, let code): return "c-\(abs((language + code).hashValue))"
        case .table(let headers, _): return "t-\(abs(headers.joined().hashValue))"
        case .image(let alt, let url): return "i-\(abs((alt + url).hashValue))"
        case .rule: return "rule-\(UUID().uuidString)"
        }
    }
}

struct BlogListItem: Identifiable {
    let id = UUID()
    let text: String
    let level: Int
    let ordered: Bool
    let index: Int
}

struct BlogMarkdownDocument {
    let blocks: [BlogMarkdownBlock]
    let toc: [BlogHeading]
}

enum BlogMarkdownParser {
    private static let imageLine = try? NSRegularExpression(pattern: #"^!\[([^\]]*)\]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$"#)
    private static let orderedLine = try? NSRegularExpression(pattern: #"^(\s*)(\d+)\.\s+(.*)$"#)

    static func parse(_ raw: String) -> BlogMarkdownDocument {
        let normalized = raw.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        let lines = normalized.components(separatedBy: "\n")
        var blocks: [BlogMarkdownBlock] = []
        var toc: [BlogHeading] = []
        var slugCounts: [String: Int] = [:]
        var paragraph: [String] = []
        var index = 0

        func flushParagraph() {
            guard !paragraph.isEmpty else { return }
            let joined = paragraph.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
            paragraph.removeAll()
            guard !joined.isEmpty else { return }
            blocks.append(.paragraph(joined))
        }

        while index < lines.count {
            let line = lines[index]
            let trimmed = line.trimmingCharacters(in: .whitespaces)

            if trimmed.hasPrefix("```") {
                flushParagraph()
                let info = String(trimmed.dropFirst(3)).trimmingCharacters(in: .whitespaces)
                let language = BlogSyntaxHighlighter.normalizeLanguage(info.split(separator: " ").first.map { String($0) } ?? "")
                var codeLines: [String] = []
                index += 1
                while index < lines.count, !lines[index].trimmingCharacters(in: .whitespaces).hasPrefix("```") {
                    codeLines.append(lines[index])
                    index += 1
                }
                if index < lines.count { index += 1 }
                blocks.append(.code(language: language, code: codeLines.joined(separator: "\n")))
                continue
            }

            if trimmed.isEmpty {
                flushParagraph()
                index += 1
                continue
            }

            if let heading = parseHeading(trimmed) {
                flushParagraph()
                let base = slug(heading.text)
                let count = slugCounts[base] ?? 0
                slugCounts[base] = count + 1
                let id = count == 0 ? base : "\(base)-\(count)"
                blocks.append(.heading(id: id, level: heading.level, text: heading.text))
                toc.append(BlogHeading(id: id, text: heading.plain, level: heading.level))
                index += 1
                continue
            }

            if isRule(trimmed) {
                flushParagraph()
                blocks.append(.rule)
                index += 1
                continue
            }

            if trimmed.hasPrefix(">") {
                flushParagraph()
                var quoteLines: [String] = []
                while index < lines.count {
                    let q = lines[index].trimmingCharacters(in: .whitespaces)
                    if q.hasPrefix(">") {
                        var value = String(q.dropFirst())
                        if value.hasPrefix(" ") { value.removeFirst() }
                        quoteLines.append(value)
                        index += 1
                    } else if !q.isEmpty {
                        quoteLines.append(q)
                        index += 1
                    } else {
                        break
                    }
                }
                blocks.append(.quote(quoteLines.joined(separator: "\n")))
                continue
            }

            if let image = parseImageLine(trimmed) {
                flushParagraph()
                blocks.append(.image(alt: image.alt, url: image.url))
                index += 1
                continue
            }

            if isTableStart(lines: lines, at: index) {
                flushParagraph()
                let headers = splitRow(lines[index])
                index += 2
                var rows: [[String]] = []
                while index < lines.count {
                    let rowLine = lines[index].trimmingCharacters(in: .whitespaces)
                    if rowLine.isEmpty || !rowLine.contains("|") { break }
                    rows.append(splitRow(rowLine))
                    index += 1
                }
                blocks.append(.table(headers: headers, rows: rows))
                continue
            }

            if let firstList = parseListLine(line) {
                flushParagraph()
                var items: [BlogListItem] = []
                let ordered = firstList.ordered
                var counter = firstList.index
                while index < lines.count {
                    let current = lines[index]
                    let currentTrimmed = current.trimmingCharacters(in: .whitespaces)
                    if currentTrimmed.isEmpty { break }
                    if let item = parseListLine(current) {
                        if item.ordered != ordered { break }
                        items.append(BlogListItem(text: item.text, level: item.level, ordered: ordered, index: ordered ? counter : 0))
                        counter += 1
                        index += 1
                    } else if current.hasPrefix("  "), !items.isEmpty {
                        let last = items.removeLast()
                        items.append(BlogListItem(text: last.text + "\n" + currentTrimmed, level: last.level, ordered: last.ordered, index: last.index))
                        index += 1
                    } else {
                        break
                    }
                }
                blocks.append(.list(ordered: ordered, items: items))
                continue
            }

            paragraph.append(trimmed)
            index += 1
        }
        flushParagraph()
        return BlogMarkdownDocument(blocks: blocks, toc: toc)
    }

    private static func parseHeading(_ line: String) -> (level: Int, text: String, plain: String)? {
        guard line.hasPrefix("#") else { return nil }
        var hashCount = 0
        for ch in line {
            if ch == "#" { hashCount += 1 } else { break }
        }
        guard hashCount >= 1, hashCount <= 6 else { return nil }
        let rest = line.dropFirst(hashCount)
        guard rest.first == " " else { return nil }
        let text = rest.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty else { return nil }
        let level = min(max(hashCount, 2), 4)
        let plain = text.replacingOccurrences(of: #"[*_`~]"#, with: "", options: .regularExpression)
        return (level, text, plain)
    }

    private static func isRule(_ line: String) -> Bool {
        let compact = line.replacingOccurrences(of: " ", with: "")
        guard compact.count >= 3 else { return false }
        let unique = Set(compact)
        return unique.count == 1 && (unique.contains("-") || unique.contains("*") || unique.contains("_"))
    }

    private static func parseImageLine(_ line: String) -> (alt: String, url: String)? {
        guard let regex = imageLine, let match = regex.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)) else { return nil }
        guard let altRange = Range(match.range(at: 1), in: line), let urlRange = Range(match.range(at: 2), in: line) else { return nil }
        let url = String(line[urlRange])
        guard BlogMarkdownSanitizer.safeURL(url) != nil else { return nil }
        return (String(line[altRange]), url)
    }

    private static func parseListLine(_ line: String) -> (ordered: Bool, level: Int, text: String, index: Int)? {
        let leading = line.prefix { $0 == " " || $0 == "\t" }.count
        let level = leading / 2
        let trimmed = line.trimmingCharacters(in: .whitespaces)
        if trimmed.hasPrefix("- ") || trimmed.hasPrefix("* ") || trimmed.hasPrefix("+ ") {
            return (false, level, String(trimmed.dropFirst(2)), 0)
        }
        if let regex = orderedLine,
           let match = regex.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)),
           let textRange = Range(match.range(at: 3), in: trimmed),
           let numRange = Range(match.range(at: 2), in: trimmed) {
            return (true, level, String(trimmed[textRange]), Int(trimmed[numRange]) ?? 1)
        }
        return nil
    }

    private static func isTableStart(lines: [String], at index: Int) -> Bool {
        guard index + 1 < lines.count, lines[index].contains("|") else { return false }
        let separator = lines[index + 1].trimmingCharacters(in: .whitespaces)
        guard separator.contains("|") || separator.contains("-") else { return false }
        let cells = splitRow(separator)
        guard !cells.isEmpty else { return false }
        return cells.allSatisfy { cell in
            let trimmed = cell.trimmingCharacters(in: .whitespaces)
            return !trimmed.isEmpty && trimmed.allSatisfy { $0 == "-" || $0 == ":" || $0 == " " }
        }
    }

    private static func splitRow(_ line: String) -> [String] {
        var value = line.trimmingCharacters(in: .whitespaces)
        if value.hasPrefix("|") { value.removeFirst() }
        if value.hasSuffix("|") { value.removeLast() }
        var cells: [String] = []
        var current = ""
        var escaped = false
        var inCode = false
        for ch in value {
            if escaped {
                current.append(ch)
                escaped = false
                continue
            }
            if ch == "\\" {
                escaped = true
                continue
            }
            if ch == "`" {
                inCode.toggle()
                current.append(ch)
                continue
            }
            if ch == "|" && !inCode {
                cells.append(current.trimmingCharacters(in: .whitespaces))
                current = ""
            } else {
                current.append(ch)
            }
        }
        cells.append(current.trimmingCharacters(in: .whitespaces))
        return cells
    }

    /// 与 Web renderMarkdown 的标题 id 同口径：非字母数字/下划线/中文 → '-'，去首尾 '-'，截 50，重复加序号。
    private static func slug(_ text: String) -> String {
        var out = ""
        for scalar in text.lowercased().unicodeScalars {
            let v = scalar.value
            let isASCIIWord = (v >= 48 && v <= 57) || (v >= 97 && v <= 122) || v == 95
            let isCJK = (v >= 0x4E00 && v <= 0x9FFF)
            if isASCIIWord || isCJK {
                out.unicodeScalars.append(scalar)
            } else if out.last != "-" {
                out.append("-")
            }
        }
        while out.hasPrefix("-") { out.removeFirst() }
        while out.hasSuffix("-") { out.removeLast() }
        if out.isEmpty { out = "section" }
        if out.count > 50 { out = String(out.prefix(50)) }
        while out.hasSuffix("-") { out.removeLast() }
        return out.isEmpty ? "section" : out
    }
}

enum BlogMarkdownSanitizer {
    /// 只放行 http/https 与站内相对路径，屏蔽 javascript: 等危险协议。
    static func safeURL(_ raw: String) -> URL? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let lower = trimmed.lowercased()
        if lower.hasPrefix("javascript:") || lower.hasPrefix("data:") || lower.hasPrefix("vbscript:") { return nil }
        if lower.hasPrefix("http://") || lower.hasPrefix("https://") || lower.hasPrefix("mailto:") {
            return URL(string: trimmed)
        }
        if trimmed.hasPrefix("/#") { return nil }
        if trimmed.hasPrefix("/") {
            return URL(string: trimmed, relativeTo: AppConfig.serverOrigin)?.absoluteURL
        }
        return URL(string: trimmed)
    }

    static func safeImagePath(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let lower = trimmed.lowercased()
        if lower.hasPrefix("javascript:") || lower.hasPrefix("data:") || lower.hasPrefix("vbscript:") { return nil }
        return trimmed
    }

    static func stripHTML(_ raw: String) -> String {
        raw.replacingOccurrences(of: "<br\\s*/?>", with: "\n", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: "</p>", with: "\n", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
    }
}

// MARK: - 行内 Markdown → AttributedString

enum BlogMarkdownInline {
    static func render(_ text: String, fontSize: CGFloat, palette: ThemePalette, bold: Bool = false, italic: Bool = false, link: URL? = nil) -> AttributedString {
        let clean = BlogMarkdownSanitizer.stripHTML(text)
        return parse(clean, fontSize: fontSize, palette: palette, bold: bold, italic: italic, link: link)
    }

    private static func parse(_ text: String, fontSize: CGFloat, palette: ThemePalette, bold: Bool, italic: Bool, link: URL?) -> AttributedString {
        var result = AttributedString()
        let chars = Array(text)
        var i = 0

        func appendStyled(_ value: String, extraBold: Bool = false, extraItalic: Bool = false, extraLink: URL? = nil, code: Bool = false, strike: Bool = false, color: Color? = nil) {
            var piece = AttributedString(value)
            let weight: Font.Weight = (bold || extraBold) ? .semibold : .regular
            if code {
                piece.font = .system(size: max(11, fontSize - 1.5), weight: weight, design: .monospaced)
                piece.foregroundColor = color ?? palette.text
                piece.backgroundColor = palette.cardSecondary.opacity(palette.isWarm ? 0.85 : 0.6)
            } else {
                var font = Font.system(size: fontSize, weight: weight)
                if italic || extraItalic { font = font.italic() }
                piece.font = font
                piece.foregroundColor = color ?? (extraLink != nil ? palette.accent : palette.text)
            }
            if strike { piece.strikethroughStyle = .single }
            if let target = extraLink ?? link {
                piece.link = target
                piece.underlineStyle = .single
            }
            result.append(piece)
        }

        while i < chars.count {
            let ch = chars[i]
            if ch == "\\", i + 1 < chars.count {
                appendStyled(String(chars[i + 1]))
                i += 2
                continue
            }
            if ch == "`" {
                if let end = find(chars, from: i + 1, token: "`") {
                    let code = String(chars[(i + 1)..<end])
                    appendStyled(code, code: true, color: palette.accent)
                    i = end + 1
                    continue
                }
            }
            if ch == "!" && i + 1 < chars.count && chars[i + 1] == "[" {
                if let parsed = parseLink(chars, from: i + 1), let url = BlogMarkdownSanitizer.safeURL(parsed.url) {
                    appendStyled(parsed.label.isEmpty ? "[图片]" : parsed.label, extraLink: url, color: palette.accent)
                    i = parsed.end
                    continue
                }
            }
            if ch == "[" {
                if let parsed = parseLink(chars, from: i), let url = BlogMarkdownSanitizer.safeURL(parsed.url) {
                    let inner = parse(parsed.label, fontSize: fontSize, palette: palette, bold: bold, italic: italic, link: url)
                    result.append(inner)
                    i = parsed.end
                    continue
                }
            }
            if ch == "<" {
                if let end = find(chars, from: i + 1, token: ">") {
                    let inner = String(chars[(i + 1)..<end])
                    if let url = BlogMarkdownSanitizer.safeURL(inner), inner.contains("://") || inner.hasPrefix("mailto:") {
                        appendStyled(inner, extraLink: url)
                        i = end + 1
                        continue
                    }
                }
            }
            if (ch == "*" || ch == "_" || ch == "~") {
                let double = i + 1 < chars.count && chars[i + 1] == ch
                let token = double ? String([ch, ch]) : String(ch)
                if let end = find(chars, from: i + token.count, token: token), end > i + token.count {
                    let innerText = String(chars[(i + token.count)..<end])
                    if ch == "~" {
                        if double {
                            let inner = parse(innerText, fontSize: fontSize, palette: palette, bold: bold, italic: italic, link: link)
                            var struck = inner
                            for run in struck.runs {
                                struck[run.range].strikethroughStyle = .single
                            }
                            result.append(struck)
                            i = end + token.count
                            continue
                        }
                    } else {
                        let inner = parse(innerText, fontSize: fontSize, palette: palette, bold: bold || double, italic: italic || !double, link: link)
                        result.append(inner)
                        i = end + token.count
                        continue
                    }
                }
            }
            // 收集普通文本到下一个可能触发标记的字符
            var buffer = String(ch)
            i += 1
            while i < chars.count {
                let next = chars[i]
                if "\\`![<*_~".contains(next) { break }
                buffer.append(next)
                i += 1
            }
            appendStyled(buffer)
        }
        return result
    }

    private static func find(_ chars: [Character], from start: Int, token: String) -> Int? {
        let tokenChars = Array(token)
        guard !tokenChars.isEmpty, start <= chars.count - tokenChars.count else { return nil }
        var i = start
        while i <= chars.count - tokenChars.count {
            var matched = true
            for offset in 0..<tokenChars.count where chars[i + offset] != tokenChars[offset] {
                matched = false
                break
            }
            if matched { return i }
            i += 1
        }
        return nil
    }

    private static func parseLink(_ chars: [Character], from start: Int) -> (label: String, url: String, end: Int)? {
        guard start < chars.count, chars[start] == "[" else { return nil }
        guard let close = find(chars, from: start + 1, token: "]") else { return nil }
        guard close + 1 < chars.count, chars[close + 1] == "(" else { return nil }
        guard let paren = find(chars, from: close + 2, token: ")") else { return nil }
        let label = String(chars[(start + 1)..<close])
        var url = String(chars[(close + 2)..<paren]).trimmingCharacters(in: .whitespaces)
        if let titleStart = url.firstIndex(of: " ") { url = String(url[..<titleStart]) }
        return (label, url, paren + 1)
    }
}

// MARK: - 代码块高亮（无外部依赖；颜色与 Web highlight.js 主题一致）

enum BlogSyntaxHighlighter {
    struct Colors {
        static let comment = Color(hex: 0x8B9BB0)
        static let keyword = Color(hex: 0xFF7B72)
        static let string = Color(hex: 0xA5D6FF)
        static let number = Color(hex: 0x79C0FF)
        static let title = Color(hex: 0xD2A8FF)
        static let type = Color(hex: 0xFFA657)
        static let tag = Color(hex: 0x7EE787)
        static let plain = Color(hex: 0xE8DCC8)
        static let added = Color(hex: 0x7EE787)
        static let removed = Color(hex: 0xFF7B72)
    }

    static func normalizeLanguage(_ raw: String) -> String {
        let key = raw.lowercased()
        let aliases: [String: String] = [
            "js": "javascript", "jsx": "javascript", "mjs": "javascript", "cjs": "javascript",
            "ts": "typescript", "tsx": "typescript",
            "html": "xml", "htm": "xml", "svg": "xml", "vue": "xml",
            "sh": "bash", "zsh": "bash", "shell": "bash", "console": "bash",
            "yml": "yaml", "md": "markdown", "py": "python", "docker": "dockerfile",
            "jsonc": "json", "toml": "ini", "text": "plaintext", "txt": "plaintext"
        ]
        let language = aliases[key] ?? key
        let supported: Set<String> = [
            "bash", "css", "diff", "dockerfile", "go", "ini", "java", "javascript", "json",
            "kotlin", "less", "markdown", "nginx", "plaintext", "python", "scss", "sql",
            "typescript", "xml", "yaml"
        ]
        return supported.contains(language) ? language : "plaintext"
    }

    static func highlight(code: String, language: String) -> AttributedString {
        let normalized = normalizeLanguage(language)
        var result = AttributedString()
        func add(_ text: String, _ color: Color, italic: Bool = false) {
            guard !text.isEmpty else { return }
            var piece = AttributedString(text)
            piece.font = .system(size: 13, weight: .regular, design: .monospaced)
            piece.foregroundColor = color
            if italic { piece.font = .system(size: 13, weight: .regular, design: .monospaced).italic() }
            result.append(piece)
        }
        if normalized == "plaintext" {
            add(code, Colors.plain)
            return result
        }
        if normalized == "diff" {
            for line in code.components(separatedBy: "\n") {
                let trimmed = line.trimmingCharacters(in: .whitespaces)
                let color: Color = trimmed.hasPrefix("+") ? Colors.added : (trimmed.hasPrefix("-") ? Colors.removed : Colors.plain)
                let isComment = trimmed.hasPrefix("@@")
                add(line + "\n", isComment ? Colors.comment : color)
            }
            return trimTrailingNewline(result)
        }

        let lineCommentPrefixes: [String]
        switch normalized {
        case "python", "bash", "yaml", "ini", "dockerfile", "nginx": lineCommentPrefixes = ["#"]
        case "sql": lineCommentPrefixes = ["--"]
        case "xml": lineCommentPrefixes = []
        default: lineCommentPrefixes = ["//"]
        }
        let keywords = keywordSet(normalized)
        let types = typeSet(normalized)
        let chars = Array(code)
        var i = 0
        while i < chars.count {
            let ch = chars[i]
            // 多行 / 单行注释
            if normalized == "xml", starts(chars, at: i, with: "<!--"), let end = findSequence(chars, from: i + 4, sequence: "-->") {
                add(String(chars[i..<(end + 3)]), Colors.comment, italic: true)
                i = end + 3
                continue
            }
            if starts(chars, at: i, with: "/*"), let end = findSequence(chars, from: i + 2, sequence: "*/") {
                add(String(chars[i..<(end + 2)]), Colors.comment, italic: true)
                i = end + 2
                continue
            }
            if lineCommentPrefixes.contains(where: { starts(chars, at: i, with: $0) }) {
                var end = i
                while end < chars.count && chars[end] != "\n" { end += 1 }
                add(String(chars[i..<end]), Colors.comment, italic: true)
                i = end
                continue
            }
            if ch == "\"" || ch == "'" || ch == "`" {
                var end = i + 1
                var escaped = false
                while end < chars.count {
                    let c = chars[end]
                    if escaped { escaped = false; end += 1; continue }
                    if c == "\\" { escaped = true; end += 1; continue }
                    if c == ch { end += 1; break }
                    if c == "\n" && ch != "`" { break }
                    end += 1
                }
                add(String(chars[i..<min(end, chars.count)]), Colors.string)
                i = end
                continue
            }
            if normalized == "xml", ch == "<" {
                var end = i
                while end < chars.count && chars[end] != ">" && chars[end] != "\n" { end += 1 }
                if end < chars.count && chars[end] == ">" { end += 1 }
                add(String(chars[i..<end]), Colors.tag)
                i = end
                continue
            }
            if ch.isNumber {
                var end = i
                while end < chars.count && (chars[end].isNumber || chars[end] == "." || chars[end] == "x" || chars[end].isHexDigit) { end += 1 }
                add(String(chars[i..<end]), Colors.number)
                i = end
                continue
            }
            if ch.isLetter || ch == "_" || ch == "$" || ch == "@" {
                var end = i
                while end < chars.count && (chars[end].isLetter || chars[end].isNumber || chars[end] == "_" || chars[end] == "-" || chars[end] == "$") { end += 1 }
                let word = String(chars[i..<end])
                let lower = word.lowercased()
                var color = Colors.plain
                if keywords.contains(lower) { color = Colors.keyword }
                else if types.contains(lower) || (word.first?.isUppercase == true && word.count > 1) { color = Colors.type }
                else if normalized == "yaml", nextNonSpace(chars, from: end) == ":" { color = Colors.title }
                else if normalized == "css" || normalized == "scss" || normalized == "less", nextNonSpace(chars, from: end) == ":" { color = Colors.number }
                add(word, color)
                i = end
                continue
            }
            // 普通字符（连续空白/标点）
            var end = i + 1
            while end < chars.count {
                let c = chars[end]
                if c == "\"" || c == "'" || c == "`" || c.isNumber || c.isLetter || c == "_" { break }
                if c == "#" || c == "/" || c == "-" || c == "<" || c == "$" || c == "@" { break }
                end += 1
            }
            add(String(chars[i..<end]), Colors.plain)
            i = end
        }
        return result
    }

    private static func trimTrailingNewline(_ input: AttributedString) -> AttributedString {
        input
    }

    private static func starts(_ chars: [Character], at index: Int, with token: String) -> Bool {
        let tokenChars = Array(token)
        guard index + tokenChars.count <= chars.count else { return false }
        for offset in 0..<tokenChars.count where chars[index + offset] != tokenChars[offset] { return false }
        return true
    }

    private static func findSequence(_ chars: [Character], from start: Int, sequence: String) -> Int? {
        let tokenChars = Array(sequence)
        guard !tokenChars.isEmpty, start <= chars.count - tokenChars.count else { return nil }
        var i = start
        while i <= chars.count - tokenChars.count {
            if starts(chars, at: i, with: sequence) { return i }
            i += 1
        }
        return nil
    }

    private static func nextNonSpace(_ chars: [Character], from start: Int) -> Character? {
        var i = start
        while i < chars.count {
            if !chars[i].isWhitespace { return chars[i] }
            i += 1
        }
        return nil
    }

    private static func keywordSet(_ language: String) -> Set<String> {
        switch language {
        case "javascript", "typescript", "java", "kotlin", "go":
            return ["const", "let", "var", "function", "return", "if", "else", "for", "while", "do", "switch", "case", "break", "continue", "new", "class", "extends", "implements", "interface", "type", "enum", "import", "export", "from", "default", "public", "private", "protected", "static", "final", "void", "int", "long", "double", "float", "boolean", "string", "true", "false", "null", "nil", "undefined", "this", "super", "async", "await", "try", "catch", "finally", "throw", "throws", "package", "func", "struct", "map", "range", "defer", "go", "val", "fun", "when", "is", "in", "object", "data", "sealed", "override", "open", "lateinit", "suspend"]
        case "python":
            return ["def", "class", "return", "if", "elif", "else", "for", "while", "in", "not", "and", "or", "is", "None", "True", "False", "import", "from", "as", "with", "try", "except", "finally", "raise", "lambda", "yield", "pass", "break", "continue", "async", "await", "self", "global", "nonlocal"]
        case "bash":
            return ["if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac", "function", "echo", "export", "local", "return", "exit", "source", "set", "unset", "cd", "mkdir", "rm", "cp", "mv", "grep", "sed", "awk", "curl", "sudo"]
        case "sql":
            return ["select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create", "table", "alter", "drop", "index", "join", "left", "right", "inner", "outer", "on", "and", "or", "not", "null", "is", "as", "order", "by", "group", "having", "limit", "offset", "distinct", "union", "all", "primary", "key", "foreign", "references", "default", "if", "exists", "case", "when", "then", "else", "end", "asc", "desc"]
        case "yaml", "ini", "dockerfile", "nginx":
            return ["true", "false", "null", "yes", "no", "on", "off", "from", "run", "cmd", "entrypoint", "env", "expose", "workdir", "copy", "add", "volume", "user", "arg", "label", "server", "location", "proxy_pass", "listen", "root", "index", "try_files"]
        case "css", "scss", "less":
            return ["important", "media", "import", "charset", "keyframes", "include", "mixin", "extend", "function", "return", "if", "else", "for", "each", "while"]
        case "json":
            return ["true", "false", "null"]
        default:
            return []
        }
    }

    private static func typeSet(_ language: String) -> Set<String> {
        ["String", "Number", "Boolean", "Object", "Array", "Promise", "Map", "Set", "Date", "Error", "List", "Integer", "Long", "Double", "Float", "Void", "Any", "Unit", "Int", "Bool", "Optional", "View", "State"]
    }
}

// MARK: - Markdown 视图

struct BlogZoomImage: Identifiable {
    let id = UUID()
    let url: String
    let alt: String
}

/// 正文块渲染。放在父级 ScrollView 内使用，标题带稳定 id 供目录跳转。
struct BlogMarkdownView: View {
    @Environment(AppEnvironment.self) private var env
    let blocks: [BlogMarkdownBlock]
    var onHeadingsReady: (([BlogHeading]) -> Void)? = nil

    @State private var zoomImage: BlogZoomImage?

    var body: some View {
        let palette = env.theme.palette
        let fontSize: CGFloat = env.layout.isMobileLayout ? 14 : 15
        VStack(alignment: .leading, spacing: 0) {
            ForEach(blocks) { block in
                blockView(block, palette: palette, fontSize: fontSize)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .fullScreenCover(item: $zoomImage) { item in
            BlogImageViewer(path: item.url, alt: item.alt)
        }
    }

    @ViewBuilder
    private func blockView(_ block: BlogMarkdownBlock, palette: ThemePalette, fontSize: CGFloat) -> some View {
        switch block {
        case .heading(let id, let level, let text):
            headingView(id: id, level: level, text: text, palette: palette)
        case .paragraph(let text):
            let attr = BlogMarkdownInline.render(text, fontSize: fontSize, palette: palette)
            Text(attr)
                .lineSpacing(fontSize * 0.8)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 12)
                .textSelection(.enabled)
        case .list(let ordered, let items):
            VStack(alignment: .leading, spacing: 6) {
                ForEach(items) { item in
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(ordered ? "\(item.index)." : "•")
                            .font(.system(size: fontSize))
                            .foregroundStyle(palette.textSecondary)
                            .frame(minWidth: 18, alignment: .trailing)
                        let attr = BlogMarkdownInline.render(item.text, fontSize: fontSize, palette: palette)
                        Text(attr)
                            .lineSpacing(fontSize * 0.7)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .textSelection(.enabled)
                    }
                    .padding(.leading, CGFloat(item.level) * 20)
                }
            }
            .padding(.leading, 10)
            .padding(.vertical, 12)
        case .quote(let text):
            HStack(alignment: .top, spacing: 0) {
                Rectangle().fill(palette.accent).frame(width: 4)
                let attr = BlogMarkdownInline.render(text, fontSize: fontSize, palette: palette)
                Text(attr)
                    .lineSpacing(fontSize * 0.65)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 10)
                    .padding(.horizontal, 16)
            }
            .background(palette.accent.opacity(0.05))
            .clipShape(UnevenRoundedRectangle(topLeadingRadius: 0, bottomLeadingRadius: 0, bottomTrailingRadius: 8, topTrailingRadius: 8))
            .padding(.vertical, 14)
        case .code(let language, let code):
            codeBlock(language: language, code: code, palette: palette)
        case .table(let headers, let rows):
            tableBlock(headers: headers, rows: rows, palette: palette, fontSize: fontSize)
        case .image(let alt, let url):
            if let path = BlogMarkdownSanitizer.safeImagePath(url) {
                Button {
                    zoomImage = BlogZoomImage(url: path, alt: alt)
                } label: {
                    RemoteImage(path: path, contentMode: .fit, thumbnail: false)
                        .frame(maxWidth: .infinity)
                        .frame(maxHeight: 420)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(alt.isEmpty ? "图片" : alt)
                .padding(.vertical, 14)
            }
        case .rule:
            Rectangle()
                .fill(palette.line == .clear ? palette.border : palette.line)
                .frame(height: 1)
                .padding(.vertical, 26)
        }
    }

    private func headingView(id: String, level: Int, text: String, palette: ThemePalette) -> some View {
        let size: CGFloat = level <= 2 ? 20 : (level == 3 ? 17 : 15)
        let top: CGFloat = level <= 2 ? 26 : (level == 3 ? 22 : 18)
        let bottom: CGFloat = level <= 2 ? 12 : (level == 3 ? 10 : 8)
        let attr = BlogMarkdownInline.render(text, fontSize: size, palette: palette, bold: true)
        return Text(attr)
            .font(.system(size: size, weight: .semibold))
            .foregroundStyle(env.theme.primaryColor)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, top)
            .padding(.bottom, bottom)
            .id(id)
    }

    private func codeBlock(language: String, code: String, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ScrollView(.horizontal, showsIndicators: true) {
                Text(BlogSyntaxHighlighter.highlight(code: code, language: language))
                    .font(.system(size: 13, design: .monospaced))
                    .lineSpacing(7)
                    .textSelection(.enabled)
                    .padding(.vertical, 14)
                    .padding(.horizontal, 18)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(Color(hex: 0x1E2A3A))
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .padding(.vertical, 14)
    }

    private func tableBlock(headers: [String], rows: [[String]], palette: ThemePalette, fontSize: CGFloat) -> some View {
        let columnCount = max(headers.count, rows.map(\.count).max() ?? 0)
        let widths: [CGFloat] = (0..<columnCount).map { column in
            var maxLength = headers.indices.contains(column) ? headers[column].count : 0
            for row in rows where row.indices.contains(column) {
                maxLength = max(maxLength, row[column].count)
            }
            return min(220, max(76, CGFloat(maxLength) * (fontSize - 2) + 28))
        }
        return ScrollView(.horizontal, showsIndicators: true) {
            VStack(alignment: .leading, spacing: 0) {
                tableRow(headers, widths: widths, palette: palette, fontSize: fontSize, isHeader: true)
                ForEach(rows.indices, id: \.self) { index in
                    tableRow(rows[index], widths: widths, palette: palette, fontSize: fontSize, isHeader: false)
                }
            }
            .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .padding(.vertical, 14)
    }

    private func tableRow(_ cells: [String], widths: [CGFloat], palette: ThemePalette, fontSize: CGFloat, isHeader: Bool) -> some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(widths.indices, id: \.self) { column in
                let width = widths[column]
                let value = column < cells.count ? cells[column] : ""
                let attr = BlogMarkdownInline.render(value, fontSize: fontSize, palette: palette, bold: isHeader)
                Text(attr)
                    .lineSpacing(fontSize * 0.65)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(width: width - 26, alignment: .leading)
                    .padding(.vertical, 8)
                    .padding(.horizontal, 13)
                    .overlay(alignment: .trailing) {
                        if column < widths.count - 1 {
                            Rectangle().fill(palette.line == .clear ? palette.border : palette.line).frame(width: 1)
                        }
                    }
            }
        }
        .background(isHeader ? palette.backgroundSecondary.opacity(0.55) : Color.clear)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.line == .clear ? palette.border : palette.line).frame(height: 1)
        }
    }
}

/// 图片全屏缩放：双指捏合 + 拖动 + 双击复位。
struct BlogImageViewer: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppEnvironment.self) private var env
    let path: String
    let alt: String

    @State private var scale: CGFloat = 1
    @State private var lastScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            RemoteImage(path: path, contentMode: .fit, thumbnail: false)
                .scaleEffect(scale)
                .offset(offset)
                .gesture(
                    SimultaneousGesture(
                        MagnificationGesture()
                            .onChanged { value in scale = min(5, max(1, lastScale * value)) }
                            .onEnded { _ in
                                lastScale = scale
                                if scale <= 1 { offset = .zero; lastOffset = .zero }
                            },
                        DragGesture()
                            .onChanged { value in
                                guard scale > 1 else { return }
                                offset = CGSize(width: lastOffset.width + value.translation.width, height: lastOffset.height + value.translation.height)
                            }
                            .onEnded { _ in lastOffset = offset }
                    )
                )
                .onTapGesture(count: 2) {
                    withAnimation(.easeOut(duration: 0.2)) {
                        if scale > 1 { scale = 1; lastScale = 1; offset = .zero; lastOffset = .zero }
                        else { scale = 2; lastScale = 2 }
                    }
                }
            VStack {
                HStack {
                    Text(alt.isEmpty ? "图片" : alt)
                        .font(.footnote)
                        .foregroundStyle(.white.opacity(0.8))
                        .lineLimit(1)
                    Spacer()
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(10)
                            .background(.white.opacity(0.18), in: Circle())
                    }
                    .accessibilityLabel("关闭")
                }
                .padding(.horizontal, 18)
                .padding(.top, 8)
                Spacer()
                if env.session.isLoggedIn {
                    Text("双指缩放 · 拖动查看")
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.55))
                        .padding(.bottom, 14)
                }
            }
        }
        .statusBarHidden()
    }
}
