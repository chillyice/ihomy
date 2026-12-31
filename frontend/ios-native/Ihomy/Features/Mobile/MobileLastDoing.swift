import SwiftUI
import Foundation

// MARK: - 数据模型 / 解析(对齐 Web `utils/lastDoing.js`)

struct MobileDoingEntry: Equatable {
    let kind: String
    let targetId: String
    let title: String
    let at: Double
    let progress: Int?
    let episodeId: String?
    let episodeCode: String?
    let authorId: Int64?

    var identity: String { "\(kind):\(targetId)" }

    var isGame: Bool { kind == "GAME" }
}

enum MobileLastDoingStore {
    static let storageKey = "ihomy:last-doing:v1"
    static let maxEntries = 8
    static let maxIdLength = 64
    static let maxTitleLength = 120
    static let maxEpisodeCodeLength = 16
    static let visibleInterval: TimeInterval = 24 * 60 * 60
    static let futureTolerance: TimeInterval = 5 * 60

    static let validKinds: Set<String> = [
        "BOOK", "CINEMA", "GAME", "BLOG_READ", "BLOG", "DIARY"
    ]

    // MARK: 值归一化

    private static func stringValue(_ any: Any?) -> String? {
        if let text = any as? String { return text }
        if let number = any as? NSNumber { return number.stringValue }
        return nil
    }

    private static func numberValue(_ any: Any?) -> Double? {
        if let number = any as? NSNumber { return number.doubleValue }
        if let text = any as? String, let value = Double(text), value.isFinite { return value }
        return nil
    }

    /// 和原生分类页、设置页共用游戏清单。
    private static let builtinGamePaths = Set(SettingsFeatureCatalog.games.map(\.gamePath))

    /// Web `isGameDestination`:固定小游戏入口,或 `/games/(play|web)/<正整数>`,以及内嵌游戏 `/games/embed/<slug>`。
    static func isGameDestination(_ path: String) -> Bool {
        if builtinGamePaths.contains(path) { return true }
        if path.hasPrefix("/games/embed/") {
            let slug = String(path.dropFirst("/games/embed/".count))
            return !slug.isEmpty && slug.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }
        }
        let prefixes = ["/games/play/", "/games/web/"]
        for prefix in prefixes where path.hasPrefix(prefix) {
            let tail = String(path.dropFirst(prefix.count))
            guard let first = tail.first, first != "0" else { return false }
            return tail.allSatisfy { $0.isASCII && $0.isNumber }
        }
        return false
    }

    private static func normalizedNumericId(_ raw: String) -> String? {
        // 对齐 Web:纯数字 id 归一化为 Number,≤0 视为无效。
        guard raw.allSatisfy({ $0.isASCII && $0.isNumber }) else { return raw }
        guard let value = Int64(raw) else { return nil }
        guard value > 0 else { return nil }
        return String(value)
    }

    static func normalize(raw: [String: Any]) -> MobileDoingEntry? {
        let kind = (stringValue(raw["kind"]) ?? "").uppercased()
        guard validKinds.contains(kind) else { return nil }

        let idRaw = (stringValue(raw["id"]) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !idRaw.isEmpty, idRaw.count <= maxIdLength else { return nil }
        guard let id = normalizedNumericId(idRaw) else { return nil }

        let at = numberValue(raw["at"]) ?? 0
        guard at.isFinite, at > 0 else { return nil }

        let title = String(
            (stringValue(raw["title"]) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                .prefix(maxTitleLength)
        )
        guard !title.isEmpty else { return nil }

        if kind == "GAME" && !isGameDestination(id) { return nil }

        var progress: Int?
        if let rawProgress = numberValue(raw["progress"]), rawProgress.isFinite {
            // 先夹取再转 Int,避免极大 Double 转换溢出。
            let clamped = min(100, max(0, rawProgress.rounded()))
            progress = Int(clamped)
        }

        var episodeId: String?
        if let rawEpisode = stringValue(raw["episodeId"]), !rawEpisode.isEmpty {
            episodeId = rawEpisode
        }

        var episodeCode: String?
        if let rawCode = stringValue(raw["episodeCode"]), !rawCode.isEmpty {
            episodeCode = String(rawCode.prefix(maxEpisodeCodeLength))
        }

        var authorId: Int64?
        if let rawAuthor = numberValue(raw["authorId"]), rawAuthor.isFinite, rawAuthor > 0 {
            // Double 超过 Int64 上限时直接转换会触发运行时陷阱,先夹取到 Int64.max。
            authorId = rawAuthor >= Double(Int64.max) ? Int64.max : Int64(rawAuthor.rounded(.down))
        }

        return MobileDoingEntry(
            kind: kind,
            targetId: id,
            title: title,
            at: at,
            progress: progress,
            episodeId: episodeId,
            episodeCode: episodeCode,
            authorId: authorId
        )
    }

    private static func merge(previous: MobileDoingEntry, next: MobileDoingEntry) -> MobileDoingEntry {
        // Web `{ ...prev, ...next }`:新记录缺失的可选字段保留旧值。
        MobileDoingEntry(
            kind: next.kind,
            targetId: next.targetId,
            title: next.title,
            at: next.at,
            progress: next.progress ?? previous.progress,
            episodeId: next.episodeId ?? previous.episodeId,
            episodeCode: next.episodeCode ?? previous.episodeCode,
            authorId: next.authorId ?? previous.authorId
        )
    }

    /// 解析并按 kind+id 合并(新 at 优先,同 at 合并可选字段),取最近 8 条。
    static func parse(raw: String?, uid: Int64) -> [MobileDoingEntry] {
        guard let raw, !raw.isEmpty, let data = raw.data(using: .utf8) else { return [] }
        return parse(data: data, uid: uid)
    }

    static func parse(data: Data, uid: Int64) -> [MobileDoingEntry] {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return []
        }
        // 对齐 Web `parseDoingStore`:不强制检查 v,但 uid 必须与当前登录用户一致。
        guard let storedUid = numberValue(object["uid"]), storedUid == Double(uid) else { return [] }
        guard let items = object["items"] as? [Any] else { return [] }

        var byIdentity: [String: MobileDoingEntry] = [:]
        for candidate in items {
            guard let rawItem = candidate as? [String: Any],
                  let entry = normalize(raw: rawItem) else { continue }
            if let previous = byIdentity[entry.identity] {
                guard entry.at >= previous.at else { continue }
                byIdentity[entry.identity] = merge(previous: previous, next: entry)
            } else {
                byIdentity[entry.identity] = entry
            }
        }

        return byIdentity.values
            .sorted { $0.at > $1.at }
            .prefix(maxEntries)
            .map { $0 }
    }

    /// 从本机缓存读取。支持 Web 写入的字符串以及原生直接存 Data 两种形态。
    static func load(uid: Int64, defaults: UserDefaults = .standard) -> [MobileDoingEntry] {
        if let text = defaults.string(forKey: storageKey), !text.isEmpty {
            return parse(raw: text, uid: uid)
        }
        if let data = defaults.data(forKey: storageKey), !data.isEmpty {
            return parse(data: data, uid: uid)
        }
        return []
    }

    /// Web `isDoingVisible`:24 小时窗口,允许 5 分钟时钟偏差。
    static func isVisible(_ entry: MobileDoingEntry, now: Date) -> Bool {
        let nowMs = now.timeIntervalSince1970 * 1000
        return entry.at >= nowMs - visibleInterval * 1000 && entry.at <= nowMs + futureTolerance * 1000
    }

    static func visible(_ entries: [MobileDoingEntry], now: Date) -> [MobileDoingEntry] {
        entries.filter { isVisible($0, now: now) }
    }

    // MARK: 跳转路径

    private static let uriComponentAllowed: CharacterSet = {
        var allowed = CharacterSet()
        allowed.insert(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_.!~*'()")
        return allowed
    }()

    private static func encoded(_ raw: String) -> String {
        raw.addingPercentEncoding(withAllowedCharacters: uriComponentAllowed) ?? raw
    }

    /// 对齐 Web `buildDoingPath`。
    static func buildPath(for entry: MobileDoingEntry) -> String {
        let id = encoded(entry.targetId)
        switch entry.kind {
        case "BOOK":
            return "/library?book=\(id)"
        case "CINEMA":
            if let episodeId = entry.episodeId, !episodeId.isEmpty {
                return "/cinema/\(id)?ep=\(encoded(episodeId))"
            }
            return "/cinema/\(id)"
        case "GAME":
            return isGameDestination(entry.targetId) ? entry.targetId : "/"
        case "BLOG_READ":
            return "/blog/\(id)"
        case "BLOG":
            return "/blog/edit/\(id)"
        case "DIARY":
            return "/diary/edit/\(id)"
        default:
            return "/"
        }
    }

    /// `deskPathAllowed` 的本机近似:隐藏/子模式/模块开关。
    /// 注意:Web 完整逻辑还应检查 pathIndex 级隐藏;原生先按首段 featureId 与模块清单判定。
    static func isPathAllowed(
        _ path: String,
        modules: [RemoteHomeModule],
        isChild: Bool,
        isFeatureVisible: (String) -> Bool
    ) -> Bool {
        let clean = MobileNavigation.cleanPath(path)
        let segments = clean.split(separator: "/").map(String.init)
        guard let code = segments.first, !code.isEmpty else { return false }
        if !isFeatureVisible(code) { return false }
        if isChild && !MobileNavigation.isChildAllowedPath(clean) { return false }
        if code == "weather" || code == "notification" { return true }
        guard let module = modules.first(where: { $0.code == code }) else { return false }
        return (module.enabled ?? 1) != 0
    }

    /// Web `canResume`:登录、非纯运维、未强制改密、正常显示模式(非儿童/长辈)、非游戏/沉浸页。
    @MainActor
    static func shouldShow(env: AppEnvironment) -> Bool {
        guard env.session.isLoggedIn, let user = env.session.user else { return false }
        if user.role == "OPS" { return false }
        if env.session.mustChangePassword { return false }
        let mode = WarmFeatureGateVisibility.displayMode(userId: user.id)
        if mode == "child" || mode == "elder" { return false }
        if env.router.mobilePath.contains(where: { route in
            switch route {
            case .web(let path, _): return MobileNavigation.isMobileGamePath(path)
            case .homestead: return true
            default: return false
            }
        }) {
            return false
        }
        return true
    }

    @MainActor
    // 仅清理本机首页。时间戳随账号记录一起比较，重新打开内容后仍可继续。
    static func dismiss(_ entry: MobileDoingEntry, uid: Int64, defaults: UserDefaults = .standard) {
        let key = "ihomy:last-doing:dismissed:\(uid)"
        var hidden = defaults.dictionary(forKey: key) as? [String: Double] ?? [:]
        let current = Set(load(uid: uid, defaults: defaults).map(\.identity))
        hidden = hidden.filter { current.contains($0.key) }
        hidden[entry.identity] = entry.at
        defaults.set(hidden, forKey: key)
    }

    @MainActor
    static func visibleForHome(env: AppEnvironment, now: Date = Date()) -> [MobileDoingEntry] {
        guard shouldShow(env: env), let uid = env.session.user?.id else { return [] }
        let hidden = UserDefaults.standard.dictionary(forKey: "ihomy:last-doing:dismissed:\(uid)") as? [String: Double] ?? [:]
        let entries = visible(load(uid: uid), now: now).filter { $0.at > (hidden[$0.identity] ?? 0) }
        let modules = env.mobileTabs.modules
        let isChild = WarmFeatureGateVisibility.displayMode(userId: uid) == "child"
        return entries.filter { entry in
            let path = buildPath(for: entry)
            guard path != "/" else { return false }
            return isPathAllowed(
                path,
                modules: modules,
                isChild: isChild,
                isFeatureVisible: { code in
                    WarmFeatureGateVisibility.isVisible(featureId: code, userId: uid)
                }
            )
        }
    }

    /// 读书和观影的定位参数随原生路由一起保存，避免页面之间共用待处理 ID。
    static func route(for entry: MobileDoingEntry) -> NativeRoute {
        switch entry.kind {
        case "BOOK":
            guard let id = Int64(entry.targetId), id > 0 else { return .library }
            return .libraryBook(id)
        case "CINEMA":
            return .cinemaDetail(entry.targetId, episode: entry.episodeId)
        case "BLOG_READ":
            return .blogDetail(entry.targetId)
        case "BLOG":
            return .blogEdit(entry.targetId)
        case "DIARY":
            return .diaryEdit(entry.targetId)
        default:
            return MobileNavigation.route(forPath: buildPath(for: entry))
        }
    }
}

// MARK: - 文案

enum MobileLastDoingStrings {
    static func title(_ locale: Locale) -> String {
        MobileLocale.t("上次在做", "Pick up where you left off", locale: locale)
    }

    static func activityLabel(kind: String, locale: Locale) -> String {
        switch kind {
        case "BOOK": return MobileLocale.t("在读书", "Reading a book", locale: locale)
        case "CINEMA": return MobileLocale.t("在看影视", "Watching", locale: locale)
        case "GAME": return MobileLocale.t("在玩游戏", "Playing", locale: locale)
        case "BLOG_READ": return MobileLocale.t("在读博客", "Reading a post", locale: locale)
        case "BLOG": return MobileLocale.t("在写博客", "Writing a post", locale: locale)
        case "DIARY": return MobileLocale.t("在写日记", "Writing a diary entry", locale: locale)
        default: return ""
        }
    }

    static func relativeTime(at ms: Double, now: Date, locale: Locale) -> String {
        let diff = now.timeIntervalSince1970 - ms / 1000
        if diff < 60 { return MobileLocale.t("刚才", "just now", locale: locale) }
        if diff < 3600 {
            let minutes = Int(diff / 60)
            return MobileLocale.t("\(minutes) 分钟前", "\(minutes) min ago", locale: locale)
        }
        if diff < 86400 {
            let hours = Int(diff / 3600)
            return MobileLocale.t("\(hours) 小时前", "\(hours) h ago", locale: locale)
        }
        let days = Int(diff / 86400)
        return MobileLocale.t("\(days) 天前", "\(days) d ago", locale: locale)
    }

    static func detail(for entry: MobileDoingEntry, locale: Locale) -> String? {
        if entry.kind == "BOOK", let progress = entry.progress {
            return MobileLocale.t("读到 \(progress)%", "\(progress)% read", locale: locale)
        }
        if let code = entry.episodeCode, !code.isEmpty { return code }
        return nil
    }

    static func meta(for entry: MobileDoingEntry, now: Date, locale: Locale) -> String {
        var parts: [String] = []
        let label = activityLabel(kind: entry.kind, locale: locale)
        if !label.isEmpty { parts.append(label) }
        if let detail = detail(for: entry, locale: locale) { parts.append(detail) }
        parts.append(relativeTime(at: entry.at, now: now, locale: locale))
        return parts.joined(separator: " · ")
    }
}

// MARK: - 手机版卡片(对齐 Web `LastDoingCard.vue variant="mobile"`)

/// 手机只显示最近 1 条;标题 + 单行(17pt 品牌图标 / 13pt 粗标题 / 11.5pt 元信息 / 右箭头)。
struct MobileLastDoingCard: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    let entry: MobileDoingEntry
    let now: Date
    let onTap: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let card = VStack(alignment: .leading, spacing: 0) {
            Text(MobileLastDoingStrings.title(locale))
                .font(.system(size: 12, weight: .semibold))
                .tracking(0.48)
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 2)
                .padding(.bottom, 6)

            Button(action: onTap) {
                HStack(spacing: 8) {
                    Image(systemName: iconName)
                        .font(.system(size: 17))
                        .foregroundStyle(palette.brand)
                        .frame(width: 20)

                    VStack(alignment: .leading, spacing: 1) {
                        Text(entry.title)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                            .truncationMode(.tail)
                        Text(MobileLastDoingStrings.meta(for: entry, now: now, locale: locale))
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    Image(systemName: "arrow.right")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.vertical, 4)
                .contentShape(Rectangle())
            }
            .buttonStyle(MobileLastDoingRowButtonStyle())
            .accessibilityLabel("\(MobileLastDoingStrings.activityLabel(kind: entry.kind, locale: locale)) · \(entry.title)")
        }
        .padding(.top, 8)
        .padding(.leading, 10)
        .padding(.trailing, 12)
        .padding(.bottom, 8)
        .background {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [palette.brand.opacity(0.1), palette.card],
                        startPoint: UnitPoint(x: 0.04, y: 0.12),
                        endPoint: UnitPoint(x: 0.96, y: 0.88)
                    )
                )
        }
        .overlay {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.isWarm ? palette.line : palette.border, lineWidth: 1)
        }

        card.mobileStandardShadow(palette)
    }

    private var iconName: String {
        switch entry.kind {
        case "BOOK": return "book"
        case "CINEMA": return "play.rectangle"
        case "GAME": return "gamecontroller"
        case "BLOG_READ": return "doc.text"
        case "BLOG": return "square.and.pencil"
        case "DIARY": return "book.closed"
        default: return "clock.arrow.circlepath"
        }
    }
}

private struct MobileLastDoingRowButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.72 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}
