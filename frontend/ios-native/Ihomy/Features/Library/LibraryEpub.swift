import Foundation
import zlib

// MARK: - EPUB 解析(无外部依赖:ZIP 中央目录 + zlib 解压 + OPF/NCX 解析 + 纯文本章节)

struct LibraryEpubChapter: Sendable {
    let title: String
    let href: String
    let text: String
    let tocDepth: Int
}

struct LibraryEpubBook: Sendable {
    let title: String
    let chapters: [LibraryEpubChapter]
}

enum LibraryEpubError: LocalizedError {
    case invalidArchive
    case missingContainer
    case missingOPF
    case emptySpine

    var errorDescription: String? {
        switch self {
        case .invalidArchive: return "EPUB 文件损坏或不是有效的压缩包"
        case .missingContainer: return "EPUB 缺少 META-INF/container.xml"
        case .missingOPF: return "EPUB 缺少内容清单(OPF)"
        case .emptySpine: return "EPUB 里没有可阅读的正文"
        }
    }
}

// MARK: - 最小 ZIP 读取器

struct LibraryZipArchive {
    private struct Entry {
        let method: UInt16
        let localHeaderOffset: Int
        let compressedSize: Int
        let uncompressedSize: Int
    }

    private let bytes: Data
    private let entries: [String: Entry]

    init?(data: Data) {
        let input = data
        guard input.count >= 22 else { return nil }
        let count = input.count

        func u16(_ offset: Int) -> Int {
            guard offset >= 0, offset + 2 <= count else { return 0 }
            return Int(input[input.startIndex + offset]) | (Int(input[input.startIndex + offset + 1]) << 8)
        }
        func u32(_ offset: Int) -> Int {
            guard offset >= 0, offset + 4 <= count else { return 0 }
            let a = Int(input[input.startIndex + offset])
            let b = Int(input[input.startIndex + offset + 1]) << 8
            let c = Int(input[input.startIndex + offset + 2]) << 16
            let d = Int(input[input.startIndex + offset + 3]) << 24
            return a | b | c | d
        }

        // 从尾部找 End of Central Directory(0x06054b50),最多回退 65557 字节(含注释)
        var eocd = -1
        let lower = max(0, count - 65557)
        var cursor = count - 22
        while cursor >= lower {
            if u32(cursor) == 0x06054b50 {
                eocd = cursor
                break
            }
            cursor -= 1
        }
        guard eocd >= 0 else { return nil }

        let totalEntries = u16(eocd + 10)
        let directoryOffset = u32(eocd + 16)
        let directorySize = u32(eocd + 12)
        guard totalEntries != 0xFFFF, directoryOffset != 0xFFFFFFFF, directoryOffset >= 0, directoryOffset < count else {
            return nil
        }

        var parsed: [String: Entry] = [:]
        var pointer = directoryOffset
        let directoryEnd = min(count, directoryOffset + max(0, directorySize))
        var index = 0
        while index < totalEntries && pointer + 46 <= directoryEnd {
            guard u32(pointer) == 0x02014b50 else { break }
            let method = UInt16(u16(pointer + 10))
            let compressedSize = u32(pointer + 20)
            let uncompressedSize = u32(pointer + 24)
            let nameLength = u16(pointer + 28)
            let extraLength = u16(pointer + 30)
            let commentLength = u16(pointer + 32)
            let localOffset = u32(pointer + 42)
            let nameStart = pointer + 46
            let nameEnd = nameStart + nameLength
            guard nameEnd <= count else { break }
            let nameData = input.subdata(in: (input.startIndex + nameStart)..<(input.startIndex + nameEnd))
            let rawName = String(data: nameData, encoding: .utf8)
                ?? String(data: nameData, encoding: .isoLatin1)
                ?? ""
            let name = LibraryZipArchive.normalize(rawName)
            if !name.isEmpty {
                parsed[name] = Entry(
                    method: method,
                    localHeaderOffset: localOffset,
                    compressedSize: compressedSize,
                    uncompressedSize: uncompressedSize
                )
            }
            pointer = nameEnd + extraLength + commentLength
            index += 1
        }
        guard !parsed.isEmpty else { return nil }
        self.bytes = input
        self.entries = parsed
    }

    static func normalize(_ path: String) -> String {
        var value = path.replacingOccurrences(of: "\\", with: "/")
        while value.hasPrefix("/") { value.removeFirst() }
        while value.contains("//") { value = value.replacingOccurrences(of: "//", with: "/") }
        return value
    }

    var paths: [String] { Array(entries.keys) }

    func contains(_ path: String) -> Bool {
        entries[LibraryZipArchive.normalize(path)] != nil
    }

    func data(for path: String) -> Data? {
        let normalized = LibraryZipArchive.normalize(path)
        guard let entry = entries[normalized] else { return nil }
        let total = bytes.count
        let start = entry.localHeaderOffset
        guard start >= 0, start + 30 <= total else { return nil }
        let base = bytes.startIndex
        func u16(_ offset: Int) -> Int {
            Int(bytes[base + offset]) | (Int(bytes[base + offset + 1]) << 8)
        }
        func u32(_ offset: Int) -> Int {
            let a = Int(bytes[base + offset])
            let b = Int(bytes[base + offset + 1]) << 8
            let c = Int(bytes[base + offset + 2]) << 16
            let d = Int(bytes[base + offset + 3]) << 24
            return a | b | c | d
        }
        guard u32(start) == 0x04034b50 else { return nil }
        let nameLength = u16(start + 26)
        let extraLength = u16(start + 28)
        let dataStart = start + 30 + nameLength + extraLength
        let dataEnd = min(total, dataStart + entry.compressedSize)
        guard dataStart <= dataEnd, dataStart >= 0 else { return nil }
        let compressed = bytes.subdata(in: (base + dataStart)..<(base + dataEnd))
        switch entry.method {
        case 0:
            return compressed
        case 8:
            return LibraryZipArchive.inflateRaw(compressed)
        default:
            return nil
        }
    }

    private static func inflateRaw(_ input: Data) -> Data? {
        if input.isEmpty { return Data() }
        var stream = z_stream()
        let initStatus = inflateInit2_(&stream, -MAX_WBITS, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
        guard initStatus == Z_OK else { return nil }
        defer { inflateEnd(&stream) }

        var output = Data()
        let chunkSize = 64 * 1024
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        var status: Int32 = Z_OK

        input.withUnsafeBytes { rawInput in
            guard let inputBase = rawInput.bindMemory(to: Bytef.self).baseAddress else { return }
            stream.next_in = UnsafeMutablePointer(mutating: inputBase)
            stream.avail_in = uInt(input.count)
            repeat {
                let written: Int = buffer.withUnsafeMutableBytes { rawOutput in
                    guard let outputBase = rawOutput.bindMemory(to: Bytef.self).baseAddress else { return 0 }
                    stream.next_out = outputBase
                    stream.avail_out = uInt(chunkSize)
                    status = inflate(&stream, Z_NO_FLUSH)
                    return chunkSize - Int(stream.avail_out)
                }
                if written > 0 {
                    output.append(buffer, count: written)
                }
                if status == Z_BUF_ERROR && written == 0 {
                    break
                }
            } while status == Z_OK
        }
        return status == Z_STREAM_END ? output : nil
    }
}

// MARK: - HTML → 纯文本

enum LibraryHTMLText {
    static func extract(_ html: String) -> String {
        var text = html
        let stripPatterns = [
            "(?is)<script[^>]*>.*?</script>",
            "(?is)<style[^>]*>.*?</style>",
            "(?is)<head[^>]*>.*?</head>",
            "(?is)<!--.*?-->",
            "(?is)<svg[^>]*>.*?</svg>"
        ]
        for pattern in stripPatterns {
            text = text.replacingOccurrences(of: pattern, with: "", options: .regularExpression)
        }
        text = text.replacingOccurrences(of: "(?i)<br\\s*/?>", with: "\n", options: .regularExpression)
        text = text.replacingOccurrences(of: "(?i)</(p|div|h[1-6]|li|tr|section|article|blockquote|pre|dd|dt)>", with: "\n", options: .regularExpression)
        text = text.replacingOccurrences(of: "(?i)<hr\\s*/?>", with: "\n\n", options: .regularExpression)
        text = text.replacingOccurrences(of: "(?is)<[^>]+>", with: "", options: .regularExpression)
        text = decodeEntities(text)

        let lines = text.components(separatedBy: .newlines).map { line -> String in
            // Unicode 转义由 Swift 处理。把 \u{00A0} 传给 ICU 会使整段替换失败，丢失正文。
            let cleaned = line.replacingOccurrences(of: "[\t \u{00A0}]+", with: " ", options: .regularExpression)
            return cleaned.trimmingCharacters(in: .whitespaces)
        }
        var result: [String] = []
        var blankRun = 0
        for line in lines {
            if line.isEmpty {
                blankRun += 1
                if blankRun <= 1 && !result.isEmpty {
                    result.append("")
                }
            } else {
                blankRun = 0
                result.append(line)
            }
        }
        while let last = result.last, last.isEmpty { result.removeLast() }
        return result.joined(separator: "\n")
    }

    private static func decodeEntities(_ text: String) -> String {
        let mutable = NSMutableString(string: text)
        let numericPatterns: [(String, Int)] = [
            ("&#x([0-9a-fA-F]+);", 16),
            ("&#([0-9]+);", 10)
        ]
        for (pattern, radix) in numericPatterns {
            guard let regex = try? NSRegularExpression(pattern: pattern) else { continue }
            let matches = regex.matches(in: mutable as String, range: NSRange(location: 0, length: mutable.length))
            for match in matches.reversed() {
                guard match.numberOfRanges >= 2 else { continue }
                let valueRange = match.range(at: 1)
                let raw = mutable.substring(with: valueRange)
                if let code = UInt32(raw, radix: radix), let scalar = UnicodeScalar(code) {
                    mutable.replaceCharacters(in: match.range, with: String(Character(scalar)))
                }
            }
        }
        let named: [(String, String)] = [
            ("&nbsp;", " "),
            ("&amp;", "&"),
            ("&lt;", "<"),
            ("&gt;", ">"),
            ("&quot;", "\""),
            ("&apos;", "'"),
            ("&#39;", "'"),
            ("&mdash;", "—"),
            ("&ndash;", "–"),
            ("&hellip;", "…"),
            ("&ldquo;", "“"),
            ("&rdquo;", "”"),
            ("&lsquo;", "‘"),
            ("&rsquo;", "’"),
            ("&middot;", "·"),
            ("&copy;", "©")
        ]
        var result = mutable as String
        for (entity, replacement) in named {
            result = result.replacingOccurrences(of: entity, with: replacement)
            result = result.replacingOccurrences(of: entity.uppercased(), with: replacement)
        }
        return result
    }
}

// MARK: - OPF / NCX 解析

private final class LibraryContainerXMLParser: NSObject, XMLParserDelegate {
    var rootPath: String?

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        let local = elementName.split(separator: ":").last.map(String.init) ?? elementName
        if local == "rootfile", rootPath == nil {
            rootPath = attributeDict["full-path"]
        }
    }
}

private final class LibraryOPFXMLParser: NSObject, XMLParserDelegate {
    struct ManifestItem {
        let href: String
        let mediaType: String
        let properties: String
    }

    var title: String?
    var manifest: [String: ManifestItem] = [:]
    var spineIDs: [String] = []
    var tocID: String?

    private var capturingTitle = false
    private var titleBuffer = ""

    private func localName(_ name: String) -> String {
        name.split(separator: ":").last.map(String.init) ?? name
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        let local = localName(elementName)
        switch local {
        case "item":
            if let id = attributeDict["id"], let href = attributeDict["href"] {
                manifest[id] = ManifestItem(
                    href: href,
                    mediaType: attributeDict["media-type"] ?? "",
                    properties: attributeDict["properties"] ?? ""
                )
            }
        case "spine":
            if let toc = attributeDict["toc"], !toc.isEmpty { tocID = toc }
        case "itemref":
            if let idref = attributeDict["idref"] { spineIDs.append(idref) }
        case "title":
            if title == nil && !capturingTitle {
                capturingTitle = true
                titleBuffer = ""
            }
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if capturingTitle { titleBuffer += string }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        if localName(elementName) == "title", capturingTitle {
            capturingTitle = false
            let value = titleBuffer.trimmingCharacters(in: .whitespacesAndNewlines)
            if !value.isEmpty, title == nil { title = value }
            titleBuffer = ""
        }
    }
}

private final class LibraryNCXXMLParser: NSObject, XMLParserDelegate {
    struct NavPoint {
        let order: Int
        let depth: Int
        let label: String
        let src: String
    }

    private struct Pending {
        let order: Int
        let depth: Int
        var label: String
        var src: String
    }

    private var pending: [Pending] = []
    private var orderCounter = 0
    private var inNavLabel = false
    private var labelBuffer = ""
    private(set) var points: [NavPoint] = []

    private func localName(_ name: String) -> String {
        name.split(separator: ":").last.map(String.init) ?? name
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        let local = localName(elementName)
        switch local {
        case "navPoint":
            let depth = pending.count
            let order = orderCounter
            orderCounter += 1
            pending.append(Pending(order: order, depth: depth, label: "", src: ""))
        case "navLabel":
            inNavLabel = true
            labelBuffer = ""
        case "content":
            if let src = attributeDict["src"], !pending.isEmpty {
                pending[pending.count - 1].src = src
            }
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inNavLabel { labelBuffer += string }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        let local = localName(elementName)
        if local == "navLabel", inNavLabel {
            inNavLabel = false
            let label = labelBuffer.trimmingCharacters(in: .whitespacesAndNewlines)
            if !pending.isEmpty {
                pending[pending.count - 1].label = label
            }
            labelBuffer = ""
        } else if local == "navPoint", !pending.isEmpty {
            let item = pending.removeLast()
            let label = item.label.isEmpty ? "章节" : item.label
            points.append(NavPoint(order: item.order, depth: item.depth, label: label, src: item.src))
        }
    }
}

// MARK: - EPUB 解析入口

enum LibraryEpubParser {
    static func parse(data: Data) throws -> LibraryEpubBook {
        guard let archive = LibraryZipArchive(data: data) else {
            throw LibraryEpubError.invalidArchive
        }
        guard let containerData = archive.data(for: "META-INF/container.xml"),
              let containerText = decodeText(containerData) else {
            throw LibraryEpubError.missingContainer
        }
        let containerParser = LibraryContainerXMLParser()
        let containerXML = XMLParser(data: Data(containerText.utf8))
        containerXML.delegate = containerParser
        _ = containerXML.parse()
        guard let rawRootPath = containerParser.rootPath, !rawRootPath.isEmpty else {
            throw LibraryEpubError.missingContainer
        }
        let opfPath = resolvePath(baseDir: "", href: rawRootPath)
        guard let opfData = archive.data(for: opfPath), let opfText = decodeText(opfData) else {
            throw LibraryEpubError.missingOPF
        }
        let opfParser = LibraryOPFXMLParser()
        let opfXML = XMLParser(data: Data(opfText.utf8))
        opfXML.delegate = opfParser
        _ = opfXML.parse()

        let opfDir = directory(of: opfPath)

        // NCX 目录(可选)
        var navPoints: [LibraryNCXXMLParser.NavPoint] = []
        if let ncxHref = locateNCX(parser: opfParser) {
            let ncxPath = resolvePath(baseDir: opfDir, href: ncxHref)
            if let ncxData = archive.data(for: ncxPath), let ncxText = decodeText(ncxData) {
                let ncxParser = LibraryNCXXMLParser()
                let ncxXML = XMLParser(data: Data(ncxText.utf8))
                ncxXML.delegate = ncxParser
                _ = ncxXML.parse()
                navPoints = ncxParser.points.sorted { $0.order < $1.order }
            }
        }

        // 目录 href → 标签/层级
        var tocByPath: [String: (label: String, depth: Int)] = [:]
        for point in navPoints {
            guard !point.src.isEmpty else { continue }
            let resolved = resolvePath(baseDir: opfDir, href: point.src)
            if tocByPath[resolved] == nil {
                tocByPath[resolved] = (point.label, point.depth)
            }
        }

        var chapters: [LibraryEpubChapter] = []
        var seen: Set<String> = []
        for idref in opfParser.spineIDs {
            guard let item = opfParser.manifest[idref] else { continue }
            let media = item.mediaType.lowercased()
            let hrefPath = resolvePath(baseDir: opfDir, href: item.href)
            let ext = (hrefPath as NSString).pathExtension.lowercased()
            guard media.contains("html") || media.contains("xml") || ["xhtml", "html", "htm"].contains(ext) else {
                continue
            }
            if seen.contains(hrefPath) { continue }
            seen.insert(hrefPath)
            guard let chapterData = archive.data(for: hrefPath), let html = decodeText(chapterData) else { continue }
            let text = LibraryHTMLText.extract(html)
            let toc = tocByPath[hrefPath]
            var title = toc?.label ?? ""
            if title.isEmpty, let firstLine = text.split(separator: "\n").first {
                let candidate = String(firstLine).trimmingCharacters(in: .whitespacesAndNewlines)
                title = candidate.count > 30 ? String(candidate.prefix(30)) + "…" : candidate
            }
            if title.isEmpty {
                title = "第 \(chapters.count + 1) 章"
            }
            chapters.append(LibraryEpubChapter(title: title, href: hrefPath, text: text, tocDepth: toc?.depth ?? 0))
        }
        guard !chapters.isEmpty else { throw LibraryEpubError.emptySpine }
        return LibraryEpubBook(title: opfParser.title ?? "未命名图书", chapters: chapters)
    }

    private static func locateNCX(parser: LibraryOPFXMLParser) -> String? {
        if let tocID = parser.tocID, let item = parser.manifest[tocID] {
            return item.href
        }
        for item in parser.manifest.values {
            let media = item.mediaType.lowercased()
            if media.contains("dtbncx") || media.contains("ncx") {
                return item.href
            }
        }
        for item in parser.manifest.values where item.properties.lowercased().contains("nav") {
            return item.href
        }
        return nil
    }

    private static func decodeText(_ data: Data) -> String? {
        if let utf8 = String(data: data, encoding: .utf8) { return utf8 }
        if let utf16 = String(data: data, encoding: .utf16) { return utf16 }
        if let latin = String(data: data, encoding: .isoLatin1) { return latin }
        return nil
    }

    private static func directory(of path: String) -> String {
        guard let range = path.range(of: "/", options: .backwards) else { return "" }
        return String(path[..<range.lowerBound])
    }

    /// 相对 OPF 目录解析 href,支持 ./ ../ 与百分号编码,并去掉 #fragment / ?query。
    static func resolvePath(baseDir: String, href: String) -> String {
        var raw = href
        if let hash = raw.firstIndex(of: "#") { raw = String(raw[..<hash]) }
        if let query = raw.firstIndex(of: "?") { raw = String(raw[..<query]) }
        raw = raw.removingPercentEncoding ?? raw
        raw = raw.replacingOccurrences(of: "\\", with: "/")
        let combined: String
        if raw.hasPrefix("/") {
            combined = String(raw.dropFirst())
        } else if baseDir.isEmpty {
            combined = raw
        } else {
            combined = baseDir + "/" + raw
        }
        var parts: [String] = []
        for component in combined.split(separator: "/") {
            if component == "." || component.isEmpty { continue }
            if component == ".." {
                if !parts.isEmpty { parts.removeLast() }
            } else {
                parts.append(String(component))
            }
        }
        return parts.joined(separator: "/")
    }
}
