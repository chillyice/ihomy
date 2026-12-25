import Foundation

/// 站内 Web 路径 → `NativeRoute` 的唯一解析器。
/// 严格对齐 `frontend/src/router/index.js`:静态页、动态参数页、旧路径重定向都在这里归一,
/// 只有游戏等本身就是 Web 内容的运行路径才落到 `.web`。
enum WebRouteResolver {
    static func route(for rawPath: String, query: URL? = nil) -> NativeRoute? {
        let path = cleanPath(rawPath)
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
            if parts.count == 3, parts[1] == "shared" { return .albumShared(parts[2]) }
            if parts.count == 2, let id = Int64(parts[1]) { return .albumDetail(id) }
            return parts.count == 1 ? .album : .album
        case "cascade":
            return .album
        case "cinema":
            return parts.count >= 2 ? .cinemaDetail(parts[1]) : .cinema
        case "music":
            return .music
        case "blog":
            if parts.count == 1 { return .blog }
            if parts[1] == "edit" { return .blogEdit(blogId: parts.count > 2 ? parts[2] : nil) }
            return .blogDetail(blogId: parts[1])
        case "diary":
            if parts.count == 1 { return .diary }
            if parts[1] == "book", parts.count >= 3 { return .diaryBook(authorId: parts[2]) }
            if parts[1] == "edit" { return .diaryEdit(diaryId: parts.count > 2 ? parts[2] : nil) }
            return .diary
        case "anniversary":
            return .anniversary
        case "announcement", "announcements":
            return .announcements
        case "recycle":
            return .recycle
        case "member", "members":
            return .member
        case "points":
            return .points
        case "achievements":
            return .achievements
        case "task":
            return .task
        case "reminder":
            return .reminder
        case "plan", "schedule", "calendar":
            return .schedule
        case "wish":
            return .wish
        case "book", "ledger":
            return .book
        case "iot":
            return .iot
        case "vault":
            return .vault
        case "health":
            if parts.count >= 3, parts[1] == "shared" { return .healthShared(parts[2]) }
            return .health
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
            return .settings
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
            return .item
        case "kitchen":
            if parts.count == 2, parts[1] == "ingredients" { return .kitchenIngredients }
            if parts.count >= 3, parts[1] == "recipe" {
                if parts[2] == "new" { return .kitchenRecipeEdit(recipeId: nil) }
                if parts.count >= 4, parts[3] == "edit" { return .kitchenRecipeEdit(recipeId: parts[2]) }
                return .kitchenRecipeDetail(recipeId: parts[2])
            }
            return .kitchen
        case "library":
            if parts.count >= 2, parts[1] == "edit" {
                return .libraryEdit(bookId: parts.count > 2 ? parts[2] : nil)
            }
            return .library
        case "tools":
            if parts.count == 1 { return .tools }
            let id = parts[1]
            if id == "bit-pouch" { return .bitPouch }
            // Web 旧地址重定向到比特口袋在线工具;这些工具页当前仍走 Web 运行时容器。
            if Self.bitPouchLegacyToolIds.contains(id) {
                return .web(path: "/bit-pouch/tools/\(id)", title: "")
            }
            if parts.count > 2 {
                // 脑图编辑等带 id 的子路径保留完整 URL,不丢参数。
                return .web(path: path, title: "")
            }
            return .tool(id)
        case "games":
            if parts.count == 1 { return .games }
            if parts.count >= 2, parts[1] == "homestead" { return .homestead }
            if parts.count >= 2, parts[1] == "garden" { return .garden }
            return .web(path: path, title: "")
        case "garden":
            return .garden
        case "ops":
            return .ops
        case "kada":
            return .kada
        case "bit-pouch":
            if parts.count >= 2, parts[1] == "tools" {
                if parts.count == 2 { return .bitPouch }
                return .web(path: path, title: "")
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

    static func cleanPath(_ raw: String) -> String {
        let noQuery = raw.split(separator: "?", maxSplits: 1).first.map(String.init) ?? raw
        let noHash = noQuery.split(separator: "#", maxSplits: 1).first.map(String.init) ?? noQuery
        if noHash.count > 1 && noHash.hasSuffix("/") {
            return String(noHash.dropLast())
        }
        return noHash.isEmpty ? "/" : noHash
    }
}
