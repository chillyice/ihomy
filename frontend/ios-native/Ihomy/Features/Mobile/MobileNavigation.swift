import Foundation

// MARK: - 手机导航 / 底部栏 / 页头标题
// 逐条翻译 Web:
// - `utils/navModules.js`(模块路径、图标、四组归并、虚拟入口、稳定排序与儿童白名单)
// - `utils/mobileTabs.js`(默认五格、归一化、解析与激活判定)
// - `utils/mobileNav.js`(首页判据、游戏沉浸路由与页头标题表)

struct RemoteHomeModule: Decodable, Identifiable, Hashable {
    let id: Int64?
    let code: String
    let title: String?
    let icon: String?
    let path: String?
    let category: String?
    let sortOrder: Int?
    let enabled: Int?

    var identity: String { id.map(String.init) ?? code }
}

struct MobileNavItem: Identifiable, Hashable {
    let code: String
    let title: String
    let path: String
    let category: String
    let sortOrder: Int

    var id: String { code }
}

struct MobileNavGroup: Identifiable {
    let category: String
    let label: String
    let items: [MobileNavItem]

    var id: String { category }
}

struct MobileTabCandidate: Identifiable, Hashable {
    let code: String
    let title: String?
    let titleKey: String?
    let path: String

    var id: String { code }
}

struct ResolvedMobileTab: Identifiable, Hashable {
    let code: String
    let title: String?
    let titleKey: String?
    let path: String
    let shellTab: String?

    var id: String { code }

    var capture: Bool { code == "capture" }

    var displayTitle: String {
        if let title, !title.isEmpty { return title }
        if let titleKey, let translated = ResolvedMobileTab.title(forKey: titleKey) { return translated }
        return code
    }

    static func title(forKey key: String) -> String? {
        switch key {
        case "mobile.home": return "首页"
        case "mobile.more": return "更多"
        case "mobile.me": return "我的"
        case "mobile.capture": return "拍摄"
        default: return nil
        }
    }
}

enum MobileNavigation {
    static let tabCount = 5
    static let defaultTabs = ["home", "more", "capture", "album", "me"]
    static let editableSlots = 1...3
    private static let legacyTabs = ["home", "album", "capture", "plan", "me"]
    static let localTabsKey = "ihomy:mobile:tabs:v1"
    static let serverTabsKey = "mobile.tabs.v1"

    static let groupOrder = ["content", "life", "family", "system"]
    static let categoryLabels = ["content": "内容", "life": "生活", "family": "家庭", "system": "系统"]

    /// Web `NAV_PATHS`
    static let navPaths: [String: String] = [
        "blog": "/blog",
        "diary": "/diary",
        "album": "/album",
        "anniversary": "/anniversary",
        "cinema": "/cinema",
        "music": "/music",
        "member": "/member",
        "points": "/points",
        "achievement": "/achievements",
        "task": "/task",
        "reminder": "/reminder",
        "plan": "/plan",
        "wish": "/wish",
        "book": "/book",
        "chat": "/chat",
        "tree": "/tree",
        "item": "/item",
        "kitchen": "/kitchen",
        "touch": "/touch",
        "library": "/library",
        "settings": "/settings",
        "ops": "/ops",
        "storage": "/storage/files",
        "tools": "/tools",
        "games": "/games",
        "vault": "/vault",
        "health": "/health",
        "iot": "/iot",
        "help": "/help",
        "announcement": "/announcement",
        "recycle": "/recycle"
    ]

    /// Web `ICON_MAP` 的 SF Symbols 近似(模块本身仍按 Element Plus 线性图标的语义取形)。
    static let iconSymbols: [String: String] = [
        "blog": "doc.text",
        "diary": "book.closed",
        "album": "photo.on.rectangle",
        "anniversary": "calendar",
        "cinema": "play.rectangle",
        "music": "headphones",
        "points": "trophy",
        "achievement": "medal",
        "task": "scope",
        "reminder": "alarm",
        "plan": "list.bullet",
        "wish": "star",
        "book": "wallet.pass",
        "tree": "square.and.arrow.up",
        "member": "person",
        "storage": "shippingbox",
        "item": "mappin.and.ellipse",
        "chat": "bubble.left.and.bubble.right",
        "kitchen": "fork.knife",
        "touch": "wave.3.right.circle",
        "library": "book",
        "settings": "gearshape",
        "ops": "desktopcomputer",
        "tools": "wrench.and.screwdriver",
        "weather": "sun.max",
        "games": "gamecontroller",
        "vault": "lock",
        "health": "cross.case",
        "iot": "wand.and.stars",
        "help": "questionmark.circle",
        "announcement": "megaphone",
        "recycle": "trash"
    ]

    /// Web `CHILD_ALLOWED_PATHS`
    static let childAllowedPaths = [
        "/", "/home", "/blog", "/diary", "/album", "/library", "/cinema", "/music",
        "/games", "/weather", "/help", "/points", "/achievements", "/login",
        "/reset-password", "/app"
    ]

    static func iconSymbol(for code: String) -> String {
        iconSymbols[code] ?? "doc.text"
    }

    static func categoryLabel(_ category: String) -> String {
        categoryLabels[category] ?? "功能"
    }

    static func normalizeCategory(_ raw: String?) -> String {
        let value = raw ?? ""
        if value == "album" { return "content" }
        if value == "social" { return "family" }
        return value.isEmpty ? "life" : value
    }

    static func isChildAllowedPath(_ path: String) -> Bool {
        let clean = path.split(separator: "?", maxSplits: 1).first.map(String.init) ?? path
        let noHash = clean.split(separator: "#", maxSplits: 1).first.map(String.init) ?? clean
        let target = noHash.isEmpty ? "/" : noHash
        return childAllowedPaths.contains { base in
            target == base || target.hasPrefix(base + "/")
        }
    }

    // MARK: - 模块 → 导航项

    static func rawNavItems(_ modules: [RemoteHomeModule], hasOps: Bool) -> [MobileNavItem] {
        var entries: [(item: MobileNavItem, order: Int)] = []
        for module in modules {
            guard let path = navPaths[module.code], module.enabled != 0 else { continue }
            let title = module.title ?? module.code
            entries.append((
                MobileNavItem(
                    code: module.code,
                    title: title,
                    path: path,
                    category: module.category ?? "life",
                    sortOrder: module.sortOrder ?? 99
                ),
                entries.count
            ))
        }
        entries.append((
            MobileNavItem(code: "settings", title: "设置", path: "/settings", category: "system", sortOrder: 90),
            entries.count
        ))
        entries.append((
            MobileNavItem(code: "help", title: "帮助", path: "/help", category: "system", sortOrder: 92),
            entries.count
        ))
        entries.append((
            MobileNavItem(code: "weather", title: "天气", path: "/weather", category: "life", sortOrder: 15),
            entries.count
        ))
        if hasOps {
            entries.append((
                MobileNavItem(code: "ops", title: "运维管理", path: "/ops", category: "system", sortOrder: 95),
                entries.count
            ))
        }
        entries.sort { lhs, rhs in
            if lhs.item.sortOrder != rhs.item.sortOrder {
                return lhs.item.sortOrder < rhs.item.sortOrder
            }
            return lhs.order < rhs.order
        }
        return entries.map(\.item)
    }

    static func buildNavItems(
        modules: [RemoteHomeModule],
        hasOps: Bool,
        child: Bool = false,
        isVisible: (String) -> Bool = { _ in true }
    ) -> [MobileNavItem] {
        rawNavItems(modules, hasOps: hasOps).filter { item in
            (!child || isChildAllowedPath(item.path)) && isVisible(item.code)
        }
    }

    static func groupNavItems(_ items: [MobileNavItem]) -> [MobileNavGroup] {
        var buckets: [String: [MobileNavItem]] = [:]
        for item in items {
            buckets[normalizeCategory(item.category), default: []].append(item)
        }
        return groupOrder.compactMap { category in
            guard let list = buckets[category], !list.isEmpty else { return nil }
            return MobileNavGroup(
                category: category,
                label: categoryLabel(category),
                items: list
            )
        }
    }

    static func buildNavGroups(
        modules: [RemoteHomeModule],
        hasOps: Bool,
        child: Bool = false,
        isVisible: (String) -> Bool = { _ in true }
    ) -> [MobileNavGroup] {
        groupNavItems(buildNavItems(modules: modules, hasOps: hasOps, child: child, isVisible: isVisible))
    }

    // MARK: - 底部导航配置

    static func buildTabCandidates(
        modules: [RemoteHomeModule],
        hasOps: Bool,
        child: Bool = false,
        isVisible: (String) -> Bool = { _ in true }
    ) -> [MobileTabCandidate] {
        let nav = buildNavItems(modules: modules, hasOps: hasOps, child: child, isVisible: isVisible).map {
            MobileTabCandidate(code: $0.code, title: $0.title, titleKey: nil, path: $0.path)
        }
        let virtual: [MobileTabCandidate] = [
            MobileTabCandidate(code: "home", title: nil, titleKey: "mobile.home", path: "/home"),
            MobileTabCandidate(code: "more", title: nil, titleKey: "mobile.more", path: "/home"),
            MobileTabCandidate(code: "me", title: nil, titleKey: "mobile.me", path: "/home"),
            MobileTabCandidate(code: "capture", title: nil, titleKey: "mobile.capture", path: "")
        ]
        var seen = Set<String>()
        return (virtual + nav).filter { item in
            if item.code.isEmpty || seen.contains(item.code) { return false }
            if item.code != "capture" && item.path.isEmpty { return false }
            seen.insert(item.code)
            return true
        }
    }

    static func normalizeMobileTabs(_ codes: [String]?, validCodes: [String] = defaultTabs) -> [String] {
        let valid = validCodes.isEmpty ? defaultTabs : validCodes
        let validSet = Set(valid)
        var out: [String?] = Array(repeating: nil, count: tabCount)
        var used = Set<String>()

        for index in defaultTabs.indices where !editableSlots.contains(index) {
            out[index] = defaultTabs[index]
            used.insert(defaultTabs[index])
        }
        if let input = codes {
            for index in editableSlots {
                guard index < input.count else { continue }
                let code = input[index]
                if validSet.contains(code) && !used.contains(code) {
                    out[index] = code
                    used.insert(code)
                }
            }
        }
        for index in 0..<tabCount where out[index] == nil {
            let code = defaultTabs[index]
            if validSet.contains(code) && !used.contains(code) {
                out[index] = code
                used.insert(code)
            }
        }
        let fillers = (defaultTabs + ["plan"]).filter(validSet.contains) + valid
        for code in fillers {
            guard let empty = out.firstIndex(where: { $0 == nil }) else { break }
            if used.contains(code) { continue }
            out[empty] = code
            used.insert(code)
        }
        return out.map { $0 ?? "capture" }
    }

    static func parseMobileTabs(_ raw: String?) -> [String]? {
        guard let raw, let data = raw.data(using: .utf8) else { return nil }
        guard let object = try? JSONSerialization.jsonObject(with: data), let array = object as? [Any] else {
            return nil
        }
        let slots = array.prefix(tabCount).map { $0 as? String ?? "" }
        return array.count == tabCount && slots == legacyTabs ? defaultTabs : slots
    }

    static func serializeMobileTabs(_ codes: [String]) -> String {
        var list = Array(codes.filter { !$0.isEmpty }.prefix(tabCount))
        if list == legacyTabs { list.append("v2") } // 主动选回旧默认顺序
        guard let data = try? JSONSerialization.data(withJSONObject: list),
              let text = String(data: data, encoding: .utf8) else {
            return "[]"
        }
        return text
    }

    static func resolveMobileTab(_ code: String, candidates: [MobileTabCandidate]) -> ResolvedMobileTab? {
        if code == "capture" {
            return ResolvedMobileTab(code: "capture", title: nil, titleKey: "mobile.capture", path: "", shellTab: nil)
        }
        guard let hit = candidates.first(where: { $0.code == code }) else { return nil }
        let shellTab: String? = ["home", "more", "me"].contains(hit.code) ? hit.code : nil
        return ResolvedMobileTab(
            code: hit.code,
            title: hit.title,
            titleKey: hit.titleKey,
            path: hit.path.isEmpty ? (navPaths[hit.code] ?? "") : hit.path,
            shellTab: shellTab
        )
    }

    static func isMobileTabActive(_ item: ResolvedMobileTab?, path: String) -> Bool {
        guard let item, !item.capture, !item.path.isEmpty, item.shellTab == nil else { return false }
        if path == item.path { return true }
        let base = item.path.hasSuffix("/") ? item.path : item.path + "/"
        return path.hasPrefix(base)
    }

    // MARK: - 首页 / 游戏 / 聊天判据

    static func isMobileHomePath(_ path: String) -> Bool {
        path == "/" || path == "/home"
    }

    private static let mobileGamePrefixes = [
        "/games/embermoon", "/games/petlink", "/games/sudoku", "/games/arrow-escape", "/games/huarong",
        "/games/2048", "/games/minesweeper", "/games/cards", "/games/tetris",
        "/games/chinese-checkers", "/games/gomoku", "/games/eight-ball", "/games/snake",
        "/games/mahjong", "/games/mahjong3d", "/games/ludo", "/games/doudizhu",
        "/games/guandan", "/games/baohuang", "/games/gouji", "/games/play",
        "/games/web", "/games/embed", "/tools/gba", "/tools/flash"
    ]

    static func isMobileGamePath(_ path: String?) -> Bool {
        guard let path, !path.isEmpty else { return false }
        if path == "/games" || path == "/games/room" || path.hasPrefix("/games/room/") || path == "/games/match" {
            return false
        }
        return mobileGamePrefixes.contains { prefix in
            path == prefix || path.hasPrefix(prefix + "/") || path.hasPrefix(prefix + "?")
        }
    }

    // MARK: - Web 路径 → 原生目的地

    static func route(forPath rawPath: String) -> NativeRoute {
        let clean = cleanPath(rawPath)
        if let route = WebRouteResolver.route(for: rawPath) {
            return route
        }
        let title = mobileHeaderTitle(forPath: clean)
        return .web(path: clean, title: title)
    }

    static func mobileHeaderTitle(for route: NativeRoute) -> String {
        if case .web(let path, let title) = route {
            if !title.isEmpty && title != "ihomy" {
                return title
            }
            return mobileHeaderTitle(forPath: path)
        }
        return mobileHeaderTitle(forPath: route.mobileWebPath)
    }

    /// 去掉查询串 / hash 并归一末尾斜杠:对齐 Vue `route.path`(不含 query)。
    static func cleanPath(_ raw: String) -> String {
        let noQuery = raw.split(separator: "?", maxSplits: 1).first.map(String.init) ?? raw
        let noHash = noQuery.split(separator: "#", maxSplits: 1).first.map(String.init) ?? noQuery
        if noHash.count > 1 && noHash.hasSuffix("/") {
            return String(noHash.dropLast())
        }
        return noHash.isEmpty ? "/" : noHash
    }

    private static func isFormPath(_ path: String) -> Bool {
        path.split(separator: "/").contains { $0 == "edit" || $0 == "new" }
    }

    /// Web `mobileHeaderTitleKey` + zh-CN 文案;无匹配返回空串(与 Web 一样只显示返回按钮)。
    static func mobileHeaderTitle(forPath rawPath: String) -> String {
        let path = cleanPath(rawPath)
        if path.hasPrefix("/blog/") {
            return isFormPath(path) ? "编辑博客" : "博客详情"
        }
        if path.hasPrefix("/diary") {
            return isFormPath(path) ? "写日记" : "日记本"
        }
        if path.hasPrefix("/album/shared/") { return "共享相册" }
        if path.hasPrefix("/album/") { return "相册详情" }
        if path.hasPrefix("/health/shared/") { return "健康分享" }
        if path.hasPrefix("/storage/baidu/callback") { return "百度网盘授权" }
        if path.hasPrefix("/storage") { return "存储管理" }
        if path.hasPrefix("/shared") { return "分享给我的" }
        if path.hasPrefix("/library/") {
            return isFormPath(path) ? "编辑图书" : "图书详情"
        }
        if path.hasPrefix("/kitchen/recipe/") {
            return isFormPath(path) ? "编辑菜谱" : "菜谱详情"
        }
        if path.hasPrefix("/kitchen/ingredients") { return "食材" }
        if path.hasPrefix("/cinema/") { return "作品详情" }
        if path.hasPrefix("/tools/loan") { return "贷款计算器" }
        if path.hasPrefix("/tools/hash") { return "哈希与校验" }
        if path.hasPrefix("/tools/generator") { return "随机生成器" }
        if path.hasPrefix("/tools/time") { return "时间工具箱" }
        if path.hasPrefix("/tools/regex") { return "正则测试" }
        if path.hasPrefix("/tools/text") { return "文本清洗与对比" }
        if path.hasPrefix("/tools/ops") { return "咔哒卡带" }
        if path.hasPrefix("/tools/image") { return "图片工具" }
        if path.hasPrefix("/tools/file") { return "文件工具" }
        if path.hasPrefix("/tools/jwt") { return "JWT 与密钥" }
        if path.hasPrefix("/tools/color") { return "颜色与前端设计" }
        if path.hasPrefix("/tools/unit") { return "单位换算" }
        if path.hasPrefix("/tools/world-time") { return "世界时间" }
        if path.hasPrefix("/tools/almanac") { return "老黄历" }
        if path.hasPrefix("/tools/markdown") { return "Markdown 阅读器" }
        if path.hasPrefix("/tools/pdf") { return "PDF 转换" }
        if path.hasPrefix("/tools/mindmap") { return "脑图设计" }
        if path.hasPrefix("/tools/ai-playground") { return "AI 聊天" }
        if path.hasPrefix("/tools/light-lab") { return "光影实验台" }
        if path.hasPrefix("/tools/flash") { return "Flash 播放器" }
        if path.hasPrefix("/tools/gba") { return "模拟器" }
        if path.hasPrefix("/games/embermoon") { return "烬月" }
        if path.hasPrefix("/games/petlink") { return "宠物连连看-ihomy版" }
        if path.hasPrefix("/games/chinese-checkers") { return "跳棋" }
        if path.hasPrefix("/games/gomoku") { return "五子棋" }
        if path.hasPrefix("/games/eight-ball") { return "双人八球" }
        if path.hasPrefix("/games/sudoku") { return "数独" }
        if path.hasPrefix("/games/arrow-escape") { return "箭头出逃" }
        if path.hasPrefix("/games/huarong") { return "华容道" }
        if path.hasPrefix("/games/2048") { return "2048" }
        if path.hasPrefix("/games/match/") || path.hasPrefix("/games/room/") { return "小游戏" }
        if path.hasPrefix("/games/play") || path.hasPrefix("/games/web") { return "小游戏" }
        if path.hasPrefix("/games/homestead") { return "瓦舍炊烟" }
        if path.hasPrefix("/games/garden") { return "家圃时光" }

        switch path {
        case "/blog": return "博客"
        case "/diary": return "日记本"
        case "/album", "/cascade": return "相册"
        case "/anniversary": return "日程提醒"
        case "/announcement": return "家庭公告"
        case "/notification", "/notifications": return "通知"
        case "/share": return "分享到家庭"
        case "/health": return "健康数据"
        case "/cinema": return "放映厅"
        case "/music": return "背景音乐"
        case "/member": return "家庭成员"
        case "/points": return "积分商城"
        case "/achievements": return "成就墙"
        case "/task": return "任务悬赏"
        case "/reminder": return "日程提醒"
        case "/plan": return "日程提醒"
        case "/wish": return "愿望单"
        case "/book": return "记账本"
        case "/chat": return "聊天室"
        case "/tree": return "家庭成员"
        case "/item": return "物品定位"
        case "/kitchen": return "厨房"
        case "/touch": return "一碰即达"
        case "/library": return "书架"
        case "/settings": return "设置"
        case "/ops": return "运维管理"
        case "/vault": return "家庭保险箱"
        case "/login": return "登录"
        case "/app": return "获取 App"
        case "/recycle": return "回收站"
        case "/iot": return "智能家居"
        case "/weather": return "天气"
        case "/storage/files": return "存储管理"
        case "/kada": return "咔哒"
        case "/bit-pouch", "/bit-pouch/tools": return "比特口袋"
        case "/wallpaper": return "壁纸"
        case "/privacy": return "隐私政策"
        case "/tools": return "工具箱"
        case "/games": return "小游戏"
        case "/help": return "帮助"
        case "/reset-password": return "设置新密码"
        default: return ""
        }
    }
}

extension NativeRoute {
    /// 该原生页面在 Web 路由里的等价路径(供手机页头标题、游戏沉浸与底栏高亮判定)。
    var mobileWebPath: String {
        switch self {
        case .album: return "/album"
        case .photoCascade: return "/cascade"
        case .albumDetail(let id, _): return "/album/\(id)"
        case .albumShared(let token, _): return "/album/shared/\(token)"
        case .schedule, .plan, .schedulePage: return "/plan"
        case .task: return "/task"
        case .reminder: return "/reminder"
        case .anniversary: return "/anniversary"
        case .member: return "/member"
        case .family: return "/family"
        case .familySwitch: return "/family/switch"
        case .settings, .profile, .storeAccount, .settingsSection: return "/settings"
        case .recycle: return "/recycle"
        case .chat: return "/chat"
        case .notifications: return "/notification"
        case .announcements: return "/announcement"
        case .shareInbox: return "/share"
        case .points: return "/points"
        case .achievements: return "/achievements"
        case .sharedThings: return "/shared"
        case .book, .bookAction: return "/book"
        case .wish, .shopping: return "/wish"
        case .loan: return "/tools/loan"
        case .item, .itemAction: return "/item"
        case .iot: return "/iot"
        case .health, .healthPane: return "/health"
        case .healthShared(let token): return "/health/shared/\(token)"
        case .weather: return "/weather"
        case .vault: return "/vault"
        case .storageFiles: return "/storage/files"
        case .baiduCallback: return "/storage/baidu/callback"
        case .blog: return "/blog"
        case .blogDetail(let id): return "/blog/\(id)"
        case .blogEdit(let id): return id.map { "/blog/edit/\($0)" } ?? "/blog/edit"
        case .diary: return "/diary"
        case .diaryBook(let authorId, _): return "/diary/book/\(authorId)"
        case .diaryEdit(let id): return id.map { "/diary/edit/\($0)" } ?? "/diary/edit"
        case .tree: return "/tree"
        case .circle: return "/circle"
        case .music: return "/music"
        case .cinema: return "/cinema"
        case .cinemaDetail(let itemId, _): return "/cinema/\(itemId)"
        case .library, .libraryBook: return "/library"
        case .libraryEdit(let id): return id.map { "/library/edit/\($0)" } ?? "/library/edit"
        case .kitchen: return "/kitchen"
        case .kitchenIngredients: return "/kitchen/ingredients"
        case .kitchenRecipeDetail(let id): return "/kitchen/recipe/\(id)"
        case .kitchenRecipeEdit(let id): return id.map { "/kitchen/recipe/\($0)/edit" } ?? "/kitchen/recipe/new"
        case .games: return "/games"
        case .homestead: return "/games/homestead"
        case .garden: return "/games/garden"
        case .tools: return "/tools"
        case .tool(let id): return "/tools/\(id)"
        case .ops: return "/ops"
        case .kada: return "/kada"
        case .bitPouch: return "/bit-pouch"
        case .bitPouchTools: return "/bit-pouch/tools"
        case .wallpaper: return "/wallpaper"
        case .help: return "/help"
        case .appDownload: return "/app"
        case .resetPassword: return "/reset-password"
        case .privacy: return "/privacy"
        // Web 侧 `route.path` 不含 query:底栏高亮 / 页头标题 / 沉浸判据都按纯路径匹配。
        case .web(let path, _): return MobileNavigation.cleanPath(path)
        }
    }
}
