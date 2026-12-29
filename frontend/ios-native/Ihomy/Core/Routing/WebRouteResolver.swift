import Foundation

/// 站内 Web 路径 → `NativeRoute` 的唯一解析器。
/// 严格对齐 `frontend/src/router/index.js`:静态页、动态参数页、旧路径重定向都在这里归一,
/// 只有游戏等本身就是 Web 内容的运行路径才落到 `.web`。
enum WebRouteResolver {
    /// 把原生 Scheme 与同源网页解析到同一路径，避免把相册、厨房等子页面落回根页。
    static func internalPath(for url: URL, origin: URL = AppConfig.serverOrigin) -> String? {
        let absolute = url.absoluteURL
        guard absolute.user == nil, absolute.password == nil else { return nil }
        if absolute.scheme?.lowercased() == "ihomy" {
            let host = (absolute.host ?? "").lowercased()
            guard absolute.port == nil,
                  host.rangeOfCharacter(from: CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyz0123456789-").inverted) == nil
            else { return nil }
            let prefix = host.isEmpty ? "" : "/" + host
            let raw = absolute.path
            return cleanPath(prefix + (raw.isEmpty || raw.hasPrefix("/") ? raw : "/" + raw))
        }
        if absolute.scheme == nil {
            guard absolute.host == nil, absolute.path.hasPrefix("/"), !absolute.path.hasPrefix("//") else { return nil }
        } else {
            guard AppConfig.isSameOrigin(absolute, origin: origin) else { return nil }
        }
        let path = cleanPath(absolute.path)
        return path.hasPrefix("//") ? nil : path
    }

    static func route(for rawPath: String, query: URL? = nil) -> NativeRoute? {
        let path = cleanPath(rawPath)
        guard path.hasPrefix("/"), !path.hasPrefix("//"), !path.contains("\\") else { return nil }
        let components = query.flatMap { URLComponents(url: $0, resolvingAgainstBaseURL: true) }
            ?? URLComponents(string: rawPath)
        let items = components?.queryItems ?? []
        func value(_ key: String) -> String? {
            guard let text = items.first(where: { $0.name == key })?.value,
                  !text.isEmpty, text.utf8.count <= 128,
                  text.rangeOfCharacter(from: .controlCharacters) == nil else { return nil }
            return text
        }
        func numericId(_ key: String) -> String? {
            guard let text = value(key), let id = Int64(text), id > 0 else { return nil }
            return String(id)
        }
        func web(_ destination: String) -> NativeRoute {
            var result = destination
            if let query = components?.percentEncodedQuery, !query.isEmpty { result += "?" + query }
            if let hash = components?.percentEncodedFragment, !hash.isEmpty { result += "#" + hash }
            return .web(path: result, title: "")
        }
        if path == "/" || path == "/home" { return nil }
        let parts = path.split(separator: "/").map(String.init)
        guard let first = parts.first else { return nil }

        switch first {
        case "privacy":
            return .privacy
        case "login":
            return .web(path: "/login", title: "登录")
        case "reset-password":
            return .resetPassword
        case "album":
            let photo = value("p").flatMap { candidate -> String? in
                candidate.range(of: "^[a-zA-Z0-9]{1,7}$", options: .regularExpression) == nil ? nil : candidate.lowercased()
            }
            if parts.count == 3, parts[1] == "shared", validShareToken(parts[2]) {
                return .albumShared(parts[2], photo: photo)
            }
            if parts.count == 2, let id = Int64(parts[1]), id > 0 { return .albumDetail(id, photo: photo) }
            return value("cascade") == "1" ? .photoCascade : .album
        case "cascade":
            return .photoCascade
        case "cinema":
            guard parts.count >= 2 else { return .cinema }
            let episode = value("ep").flatMap { candidate -> String? in
                candidate.range(of: "^(?:[1-9][0-9]*|[0-9a-fA-F]{32})$", options: .regularExpression) == nil ? nil : candidate
            }
            return .cinemaDetail(parts[1], episode: episode)
        case "music":
            return .music
        case "blog":
            if parts.count == 1 { return .blog }
            if parts[1] == "edit" { return .blogEdit(parts.count > 2 ? parts[2] : nil) }
            return .blogDetail(parts[1])
        case "diary":
            if parts.count == 1 { return .diary }
            if parts[1] == "book", parts.count >= 3 { return .diaryBook(parts[2], entry: numericId("entry")) }
            if parts[1] == "edit" { return .diaryEdit(parts.count > 2 ? parts[2] : nil) }
            return .diary
        case "anniversary":
            return .anniversary
        case "announcement", "announcements":
            return .announcements
        case "recycle":
            return .recycle
        case "member", "members":
            return value("tab") == "tree" ? .tree : .member
        case "points":
            return .points
        case "achievements":
            return .achievements
        case "task":
            return .task
        case "reminder":
            return .reminder
        case "plan", "schedule", "calendar":
            let tab = value("tab")
            let filter: String?
            switch tab {
            case "anniversary": filter = "ANNIVERSARY"
            case "plan": filter = value("type")?.uppercased() ?? "RECENT"
            default: filter = nil
            }
            let date = value("date")
            let create = value("new") == "1"
            let focus = numericId("focus")
            if filter == nil && date == nil && !create && focus == nil { return .schedule }
            return .schedulePage(filter: filter, viewMode: filter == nil ? "calendar" : "list",
                                 date: date, create: create, focus: focus)
        case "wish":
            return value("shopping") == "1" ? .shopping : .wish
        case "book", "ledger":
            let tab = value("tab")
            let intent = value("new") == "1" ? "new" : (value("voice") == "1" ? "voice" : nil)
            return tab == nil && intent == nil ? .book : .bookAction(tab: tab, intent: intent)
        case "iot":
            return .iot
        case "vault":
            return .vault
        case "health":
            if parts.count == 3, parts[1] == "shared", validShareToken(parts[2]) {
                return .healthShared(parts[2])
            }
            guard parts.count == 1, let pane = HealthTab(rawValue: value("tab") ?? ""), pane != .report else {
                return .health
            }
            return .healthPane(pane, metric: pane.validMetric(value("metric")))
        case "tree":
            return .tree
        case "weather":
            return .weather
        case "chat":
            return .chat
        case "notification", "notifications":
            return .notifications
        case "shared":
            return .sharedThings
        case "share":
            return .shareInbox
        case "settings":
            return value("tab").map(NativeRoute.settingsSection) ?? .settings
        case "profile":
            return .profile
        case "family":
            return parts.count >= 2 && parts[1] == "switch" ? .familySwitch : .family
        case "store", "store-account":
            return .storeAccount
        case "storage":
            if parts.count >= 3, parts[1] == "baidu", parts[2] == "callback" { return .baiduCallback }
            return .storageFiles
        case "item", "items":
            let search = value("focus") == "search"
            let map = value("view") == "map"
            if let raw = value("itemId"), let id = Int64(raw), id > 0 {
                return .itemAction(search: true, map: map, itemId: id)
            }
            return search || map ? .itemAction(search: search, map: map) : .item
        case "timer":
            return .kitchen
        case "touch":
            return parts.count == 1 ? web("/touch") : nil
        case "n":
            guard parts.count == 2, TouchLink.validCode(String(parts[1])),
                  components?.query == nil, components?.fragment == nil else { return nil }
            return web(path)
        case "kitchen":
            if parts.count == 2, parts[1] == "ingredients" { return .kitchenIngredients }
            if parts.count >= 3, parts[1] == "recipe" {
                if parts[2] == "new" { return .kitchenRecipeEdit(nil) }
                if parts.count >= 4, parts[3] == "edit" { return .kitchenRecipeEdit(parts[2]) }
                return .kitchenRecipeDetail(parts[2])
            }
            return .kitchen
        case "library":
            if parts.count >= 2, parts[1] == "edit" {
                return .libraryEdit(parts.count > 2 ? parts[2] : nil)
            }
            if let text = numericId("book"), let id = Int64(text) { return .libraryBook(id) }
            return .library
        case "tools":
            if parts.count == 1 { return .tools }
            let id = parts[1]
            if id == "bit-pouch" { return .bitPouchTools }
            if id == "light-lab" { return web(path) }
            // Web 旧地址重定向到比特口袋在线工具;这些工具页当前仍走 Web 运行时容器。
            if Self.bitPouchLegacyToolIds.contains(id) {
                return web("/bit-pouch/tools/\(id)")
            }
            if parts.count > 2 {
                // 脑图编辑等带 id 的子路径保留完整 URL,不丢参数。
                return web(path)
            }
            return .tool(id)
        case "games":
            if parts.count == 1 { return value("manage") == "1" ? web(path) : .games }
            if parts.count >= 2, parts[1] == "homestead" { return .homestead }
            if parts.count >= 2, parts[1] == "garden" { return .garden }
            return web(path)
        case "garden":
            return .garden
        case "ops":
            return .ops
        case "kada":
            return .kada
        case "bit-pouch":
            if parts.count >= 2, parts[1] == "tools" {
                if parts.count == 2 || (parts.count == 3 && parts[2] == "markdown") { return .bitPouchTools }
                return web(path)
            }
            return .bitPouch
        case "wallpaper":
            return .wallpaper
        case "help":
            return .help
        case "app":
            return .appDownload
        case "loan":
            return .loan
        default:
            return nil
        }
    }

    /// 只存在于比特口袋在线工具里的旧 ihomy `/tools/*` 路由(Web 侧为 redirect)。
    static let bitPouchLegacyToolIds: Set<String> = [
        "json", "codec", "base", "packet", "subnet", "hash",
        "generator", "time", "regex", "text", "ops", "jwt"
    ]

    static func validShareToken(_ value: String) -> Bool {
        (1...256).contains(value.utf8.count) && value.utf8.allSatisfy {
            switch $0 {
            case 45, 48...57, 65...90, 95, 97...122: return true
            default: return false
            }
        }
    }

    /// 与 router/index.js 的 meta.standalone 一致。这些页面自带顶栏或返回按钮。
    static func isStandalone(_ raw: String) -> Bool {
        let path = cleanPath(raw)
        switch path {
        case "/kada", "/bit-pouch", "/bit-pouch/tools", "/wallpaper", "/games/homestead":
            return true
        default:
            return path.hasPrefix("/bit-pouch/tools/")
        }
    }

    static func isKitchenOrTouch(_ raw: String) -> Bool {
        let path = cleanPath(raw)
        return path == "/kitchen" || path.hasPrefix("/kitchen/") ||
            path == "/touch" || path.hasPrefix("/n/")
    }

    static func cleanPath(_ raw: String) -> String {
        let noHash = String(raw.prefix { $0 != "?" && $0 != "#" })
        if noHash.count > 1 && noHash.hasSuffix("/") {
            return String(noHash.dropLast())
        }
        return noHash.isEmpty ? "/" : noHash
    }
}
