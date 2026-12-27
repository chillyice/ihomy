import SwiftUI

// MARK: - 模型

struct DiaryPage: Decodable {
    let records: [DiaryItem]?
    let total: Int?
    let current: Int?
    let pages: Int?
}

struct DiaryItem: Decodable, Identifiable {
    let id: Int64
    let content: String?
    let mood: String?
    let weather: String?
    let images: String?
    let doodle: String?
    let likeCount: Int?
    let authorId: Int64?
    let authorName: String?
    let visibility: String?
    let createdAt: String?
    let sharedFrom: [String: JSONValue]?
    let readOnly: Bool?

    var dateKey: String {
        guard let createdAt, createdAt.count >= 10 else { return "" }
        return String(createdAt.prefix(10))
    }

    var timeKey: String {
        guard let createdAt, createdAt.count >= 16 else { return "" }
        let normalized = createdAt.replacingOccurrences(of: "T", with: " ")
        return String(normalized.dropFirst(11).prefix(5))
    }

    var imagePaths: [String] { DiaryPhotos.decode(images) }
}

enum DiaryPhotos {
    static func decode(_ value: String?) -> [String] {
        guard let raw = value?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return [] }
        if raw.hasPrefix("[") {
            guard let array = try? JSONSerialization.jsonObject(with: Data(raw.utf8)) as? [Any] else { return [] }
            return normalized(array.compactMap { $0 as? String })
        }
        return normalized(raw.components(separatedBy: ","))
    }

    static func normalized(_ paths: [String]) -> [String] {
        let formats: Set<String> = ["jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"]
        return paths.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { path in
            guard path.hasPrefix("/files/"), path.rangeOfCharacter(from: .controlCharacters) == nil,
                  path.rangeOfCharacter(from: CharacterSet(charactersIn: "\\?#%")) == nil,
                  path.dropFirst().split(separator: "/", omittingEmptySubsequences: false)
                    .allSatisfy({ !$0.isEmpty && $0 != "." && $0 != ".." }) else { return false }
            return formats.contains((path as NSString).pathExtension.lowercased())
        }
    }

    static func changes(_ paths: [String], from original: [String]) -> String? {
        guard paths != original else { return nil }
        guard let data = try? JSONEncoder().encode(paths) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

struct DiaryRequest: Encodable {
    let content: String
    let mood: String?
    let weather: String?
    let visibility: String?
    let images: String?
    let doodle: String?
    let date: String?
}

// MARK: - 常量与口径

enum DiaryConstants {
    static let lineHeight: CGFloat = 28
    static let linesPerPage = 18
    static let pageHeight: CGFloat = 504
    static let contentWidth: CGFloat = 448
    static let paperWidth: CGFloat = 496
    static let spreadWidth: CGFloat = 1002
}

/// 与 diaryPaper.css 的纸纹洗色、页边印线和 28 点横线保持一致。
struct DiaryPaperBackground: View {
    let palette: ThemePalette

    var body: some View {
        ZStack(alignment: .leading) {
            palette.card
            if palette.isWarm {
                Image("PaperGrain").resizable(resizingMode: .tile).opacity(0.09)
                HStack(spacing: 3) {
                    Rectangle().frame(width: 1)
                    Rectangle().frame(width: 1)
                }
                .foregroundStyle(palette.danger.opacity(0.3))
                .padding(.leading, 13)
            } else {
                Rectangle().fill(palette.brand.opacity(0.29)).frame(width: 1).padding(.leading, 16)
            }
        }
        .allowsHitTesting(false)
    }
}

struct DiaryPaperLines: View {
    let palette: ThemePalette
    var breaks = false

    var body: some View {
        Canvas { context, size in
            var y = DiaryConstants.lineHeight
            while y <= size.height {
                let rect = CGRect(x: 24, y: y - 1, width: max(0, size.width - 48), height: 1)
                context.fill(Path(rect), with: .color(palette.brand.opacity(0.21)))
                y += DiaryConstants.lineHeight
            }
            if breaks {
                var boundary = DiaryConstants.pageHeight
                while boundary <= size.height {
                    let rect = CGRect(x: 12, y: boundary - 2, width: max(0, size.width - 24), height: 2)
                    context.fill(Path(rect), with: .color(palette.brand.opacity(0.42)))
                    boundary += DiaryConstants.pageHeight
                }
            }
        }
        .allowsHitTesting(false)
    }
}

struct DiaryMood: Hashable {
    let emoji: String
    let label: String
}

struct DiaryWeather: Hashable {
    let emoji: String
    let label: String
}

enum DiaryCatalog {
    static let moods: [DiaryMood] = [
        DiaryMood(emoji: "😊", label: "开心"),
        DiaryMood(emoji: "😌", label: "平静"),
        DiaryMood(emoji: "😢", label: "难过"),
        DiaryMood(emoji: "😡", label: "生气"),
        DiaryMood(emoji: "😰", label: "焦虑"),
        DiaryMood(emoji: "🥰", label: "温馨"),
        DiaryMood(emoji: "😴", label: "疲倦"),
        DiaryMood(emoji: "🤔", label: "思考"),
        DiaryMood(emoji: "🥳", label: "兴奋"),
        DiaryMood(emoji: "😎", label: "得意"),
        DiaryMood(emoji: "🥺", label: "感动"),
        DiaryMood(emoji: "😔", label: "失落")
    ]

    static let weathers: [DiaryWeather] = [
        DiaryWeather(emoji: "☀️", label: "晴"),
        DiaryWeather(emoji: "⛅", label: "多云"),
        DiaryWeather(emoji: "☁️", label: "阴"),
        DiaryWeather(emoji: "🌧️", label: "雨"),
        DiaryWeather(emoji: "⛈️", label: "雷雨"),
        DiaryWeather(emoji: "❄️", label: "雪"),
        DiaryWeather(emoji: "🌫️", label: "雾"),
        DiaryWeather(emoji: "🌪️", label: "大风")
    ]

    static func mood(_ raw: String?) -> DiaryMood? {
        guard let raw, !raw.isEmpty else { return nil }
        if let hit = moods.first(where: { $0.emoji == raw || $0.label == raw || "\($0.emoji)\($0.label)" == raw || "\($0.emoji) \($0.label)" == raw }) {
            return hit
        }
        return nil
    }

    static func weather(_ raw: String?) -> DiaryWeather? {
        guard let raw, !raw.isEmpty else { return nil }
        if let hit = weathers.first(where: { $0.emoji == raw || $0.label == raw || "\($0.emoji)\($0.label)" == raw || "\($0.emoji) \($0.label)" == raw }) {
            return hit
        }
        return nil
    }

    /// 与 warmMaterials.journalArt 共用进程种子。同一作者翻页回来后封面不变。
    static func coverVariant(_ authorId: Int64, seed: UInt32 = WarmPaperMaterial.materialSeed) -> Int {
        Int(WarmPaperMaterial.keyedDraw("journal:\(authorId)", seed: seed) * 3)
    }

    static let inkColors: [String] = [
        "#1A1A1A", "#3A2E22", "#6B5C4A", "#9AA0A6", "#C8CDD2", "#F5F2EA", "#EFE6D0",
        "#A8483A", "#C05B4D", "#D97B29", "#E8963C", "#E3B23C", "#E8CC5A", "#F0E4A0",
        "#7BA05B", "#5B8C5A", "#3D6B4F", "#4A9E8F", "#7FB3D5", "#4A7FB5", "#2E5A8F",
        "#1E3A5F", "#7B5EA7", "#A98FC9", "#C96A8B", "#E8B4C8", "#8B6F47", "#B5976B"
    ]

    static func defaultInk(dusk: Bool) -> String {
        dusk ? "#F5F2EA" : inkColors[0]
    }

    /// 解析 "#RRGGBB" / "#RRGGBBAA" 笔迹颜色；无法解析时回退到默认墨色。
    static func color(from hex: String) -> Color {
        let raw = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        let text = raw.hasPrefix("#") ? String(raw.dropFirst()) : raw
        guard let value = UInt64(text, radix: 16), text.count == 6 || text.count == 8 else {
            return Color(hex: 0x3A2E22)
        }
        if text.count == 6 {
            return Color(hex: UInt32(value))
        }
        let red = Double((value >> 24) & 0xFF) / 255
        let green = Double((value >> 16) & 0xFF) / 255
        let blue = Double((value >> 8) & 0xFF) / 255
        let alpha = Double(value & 0xFF) / 255
        return Color(.sRGB, red: red, green: green, blue: blue, opacity: alpha)
    }

    static let brushLabels: [(id: String, label: String)] = [
        ("gel", "签字笔"),
        ("pencil", "铅笔"),
        ("crayon", "蜡笔"),
        ("marker", "荧光笔"),
        ("brush", "画笔"),
        ("eraserP", "像素橡皮"),
        ("eraserO", "对象橡皮")
    ]
}

// MARK: - 分页 / 排版口径

struct DiaryBookPage: Identifiable, Hashable {
    let entryIndex: Int
    let pageIndex: Int
    let first: Bool
    var id: String { "\(entryIndex)-\(pageIndex)" }
}

enum DiaryLayout {
    /// 中文/全角按 2 个单位、其余按 1 个单位，每行 56 个单位（约 28 个汉字）。
    static func wrappedLineCount(_ content: String) -> Int {
        let maxUnits = 56
        var lines = 0
        let paragraphs = content.components(separatedBy: "\n")
        for paragraph in paragraphs {
            if paragraph.isEmpty {
                lines += 1
                continue
            }
            var units = 0
            var lineCount = 1
            for ch in paragraph {
                let scalar = ch.unicodeScalars.first?.value ?? 0
                let width = scalar > 0x2E7F && scalar < 0x10000 ? 2 : 1
                if units + width > maxUnits {
                    lineCount += 1
                    units = width
                } else {
                    units += width
                }
            }
            lines += lineCount
        }
        return max(1, lines)
    }

    static func textPageCount(for entry: DiaryItem) -> Int {
        Int(ceil(Double(wrappedLineCount(entry.content ?? "")) / Double(DiaryConstants.linesPerPage)))
    }

    static func imagePageCount(for entry: DiaryItem) -> Int {
        let count = entry.imagePaths.count
        return count == 0 ? 0 : Int(ceil(Double(count) / 4.0))
    }

    static func paperCount(content: String, strokes: [DiaryDoodleStroke]) -> Int {
        let text = (wrappedLineCount(content) + DiaryConstants.linesPerPage - 1) / DiaryConstants.linesPerPage
        let drawn = Int(ceil(DiaryDoodleDrawing.extent(strokes) / DiaryConstants.pageHeight))
        return max(1, text, drawn)
    }

    static func paperCount(for entry: DiaryItem) -> Int {
        paperCount(content: entry.content ?? "", strokes: DiaryDoodleData.parse(entry.doodle).strokes)
    }

    static func pageCount(for entry: DiaryItem) -> Int {
        paperCount(for: entry) + imagePageCount(for: entry)
    }

    /// 双页模式只在排版时留白，手机不会多出没有内容的一页。
    static func bookPages(_ entries: [DiaryItem]) -> [DiaryBookPage] {
        var pages: [DiaryBookPage] = []
        for (index, entry) in entries.enumerated() {
            let count = pageCount(for: entry)
            for p in 0..<count {
                pages.append(DiaryBookPage(entryIndex: index, pageIndex: p, first: p == 0))
            }
        }
        return pages
    }

    /// 条目在整本书中的起始位置（按逻辑页序号，每个条目占其页数）。
    static func startPage(of entryIndex: Int, in entries: [DiaryItem]) -> Int {
        var total = 0
        for i in 0..<entryIndex {
            total += pageCount(for: entries[i])
        }
        return total
    }

    static func entryIndex(forPage pageNo: Int, in entries: [DiaryItem]) -> Int? {
        var cursor = 0
        for (i, entry) in entries.enumerated() {
            let count = pageCount(for: entry)
            if pageNo >= cursor && pageNo < cursor + count { return i }
            cursor += count
        }
        return nil
    }
}

enum DiaryFormat {
    @MainActor
    static func canEdit(_ item: DiaryItem, session: SessionStore) -> Bool {
        guard session.isLoggedIn, item.readOnly != true else { return false }
        guard let userId = session.user?.id else { return false }
        return item.authorId == userId
    }

    @MainActor
    static func canDelete(_ item: DiaryItem, session: SessionStore) -> Bool {
        guard session.isLoggedIn, item.readOnly != true else { return false }
        return session.isOwner || canEdit(item, session: session)
    }

    static func dateLabel(_ item: DiaryItem) -> String {
        item.dateKey.isEmpty ? "未记录日期" : item.dateKey
    }

    static func visibilityLabel(_ raw: String?) -> String {
        BlogVisibilityOption.label(raw)
    }

    static func shareText(_ item: DiaryItem, authorId: Int64) -> String {
        let url = AppConfig.webURL("diary/book/\(authorId)?entry=\(item.id)")?.absoluteString ?? ""
        let date = item.dateKey
        let content = item.content ?? ""
        return [date, content, url].filter { !$0.isEmpty }.joined(separator: "\n")
    }

    static func sharedFromText(_ item: DiaryItem) -> String {
        guard let shared = item.sharedFrom else { return "" }
        let alias = shared["alias"]
        let familyName = shared["familyName"]
        var name = "亲友家庭"
        if case .string(let value) = alias, !value.isEmpty { name = value }
        else if case .string(let value) = familyName, !value.isEmpty { name = value }
        return "来自 \(name)"
    }

    static func excerpt(_ item: DiaryItem, length: Int = 36) -> String {
        let text = (item.content ?? "")
            .replacingOccurrences(of: "\n+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard text.count > length else { return text }
        return String(text.prefix(length)) + "…"
    }
}

// MARK: - 草稿（对应 Web sessionStorage ihomy:diary-draft:{id|new}:{userId}）

struct DiaryDraft: Codable {
    var c: String
    var m: String
    var w: String
    var d: String
    var t: String
    var v: String
    var s: [DiaryDoodleStroke]?
    var images: [String]? = nil

    var hasContent: Bool {
        !c.isEmpty || !m.isEmpty || !w.isEmpty || !(s?.isEmpty ?? true) || !(images?.isEmpty ?? true)
    }
}

enum DiaryDraftStore {
    static func key(id: String?, userId: Int64?) -> String {
        let owner = userId.map { String($0) } ?? "guest"
        return "ihomy:diary-draft:\(id ?? "new"):\(owner)"
    }

    static func load(id: String?, userId: Int64?) -> DiaryDraft? {
        let key = key(id: id, userId: userId)
        guard let data = UserDefaults.standard.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(DiaryDraft.self, from: data)
    }

    static func save(_ draft: DiaryDraft, id: String?, userId: Int64?) {
        let key = key(id: id, userId: userId)
        if let data = try? JSONEncoder().encode(draft) {
            UserDefaults.standard.set(data, forKey: key)
        }
    }

    static func clear(id: String?, userId: Int64?) {
        UserDefaults.standard.removeObject(forKey: key(id: id, userId: userId))
    }
}

// MARK: - 路由

enum DiaryListRoute: Hashable {
    case book(String)
    case edit(String?)
}
