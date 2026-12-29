import Foundation

/// 原生页面的统一路由标识:`NavigationStack` 目的地、首页 / 我的入口、深链与小组件跳转都收敛到这里。
enum NativeRoute: Hashable {
    // 阶段 1 · 家庭核心
    case album
    case photoCascade
    case albumDetail(Int64, photo: String? = nil)
    case albumShared(String, photo: String? = nil)
    case schedulePage(filter: String?, viewMode: String, date: String?, create: Bool, focus: String?)
    case schedule
    case task
    case reminder
    case plan
    case anniversary
    case member
    case family
    case familySwitch
    case settings
    case settingsSection(String)
    case profile
    case storeAccount
    case recycle
    // 阶段 2 · 系统入口
    case chat
    case notifications
    case announcements
    case shareInbox
    case points
    case achievements
    case sharedThings
    // 阶段 3 · 生活模块
    case book
    case bookAction(tab: String?, intent: String?)
    case wish
    case shopping
    case loan
    case item
    case itemAction(search: Bool, map: Bool, itemId: Int64? = nil)
    case iot
    case health
    case healthPane(HealthTab, metric: String?)
    case healthShared(String)
    case weather
    case vault
    case storageFiles
    case baiduCallback
    case blog
    case blogDetail(String)
    case blogEdit(String?)
    case diary
    case diaryBook(String, entry: String? = nil)
    case diaryEdit(String?)
    case tree
    case circle
    // 阶段 4 · 娱乐与工具
    case music
    case cinema
    case cinemaDetail(String, episode: String? = nil)
    case libraryBook(Int64)
    case library
    case libraryEdit(String?)
    case kitchen
    case kitchenIngredients
    case kitchenRecipeDetail(String)
    case kitchenRecipeEdit(String?)
    case games
    case homestead
    case garden
    case tools
    case tool(String)
    case ops
    case kada
    case bitPouch
    case bitPouchTools
    case wallpaper
    case help
    case appDownload
    case resetPassword
    case privacy
    // Web 运行时容器(游戏 / 模拟器等本身就是 Web 内容的页面)
    case web(path: String, title: String)
}

extension NativeRoute {
    /// 页面标题:导航栏、侧栏与返回按钮统一取这里。
    var title: String {
        switch self {
        case .album: return "相册"
        case .photoCascade: return "照片瀑布"
        case .albumDetail: return "相册详情"
        case .albumShared: return "共享相册"
        case .schedule, .schedulePage: return "日程"
        case .task: return "任务"
        case .reminder: return "提醒"
        case .plan: return "家庭计划"
        case .anniversary: return "纪念日"
        case .member: return "家庭成员"
        case .family: return "家庭设置"
        case .familySwitch: return "我的家庭"
        case .settings, .settingsSection: return "设置"
        case .profile: return "个人资料"
        case .storeAccount: return "账号与数据"
        case .recycle: return "回收站"
        case .chat: return "聊天"
        case .notifications: return "通知中心"
        case .announcements: return "家庭公告"
        case .shareInbox: return "分享收件箱"
        case .points: return "积分商城"
        case .achievements: return "成就墙"
        case .sharedThings: return "共享物品"
        case .book, .bookAction: return "记账"
        case .wish, .shopping: return "愿望"
        case .loan: return "贷款"
        case .item, .itemAction: return "物品"
        case .iot: return "智能家居"
        case .health, .healthPane: return "健康"
        case .healthShared: return "健康分享"
        case .weather: return "天气"
        case .vault: return "家庭保险箱"
        case .storageFiles: return "存储管理"
        case .baiduCallback: return "百度网盘授权"
        case .blog: return "小窝"
        case .blogDetail: return "博客详情"
        case .blogEdit(let id): return id == nil ? "写博客" : "编辑博客"
        case .diary: return "日记本"
        case .diaryBook: return "日记本"
        case .diaryEdit(let id): return id == nil ? "写日记" : "编辑日记"
        case .tree: return "家族树"
        case .circle: return "亲友圈"
        case .music: return "音乐"
        case .cinema: return "放映厅"
        case .cinemaDetail: return "作品详情"
        case .library, .libraryBook: return "图书"
        case .libraryEdit(let id): return id == nil ? "新增图书" : "编辑图书"
        case .kitchen: return "厨房"
        case .kitchenIngredients: return "食材"
        case .kitchenRecipeDetail: return "菜谱详情"
        case .kitchenRecipeEdit(let id): return id == nil ? "新建菜谱" : "编辑菜谱"
        case .games: return "游戏"
        case .homestead: return "瓦舍炊烟"
        case .garden: return "家圃时光"
        case .tools: return "工具箱"
        case .tool(let id): return ToolsToolCatalog.title(for: id)
        case .ops: return "运维管理"
        case .kada: return "咔哒"
        case .bitPouch, .bitPouchTools: return "比特口袋"
        case .wallpaper: return "壁纸"
        case .help: return "帮助"
        case .appDownload: return "下载 App"
        case .resetPassword: return "重置密码"
        case .privacy: return "隐私政策"
        case .web(_, let title): return title
        }
    }
}

/// 首页模块分组:与 Web 端 `navModules.js` 的四组(内容 / 生活 / 家庭 / 系统)对齐。
struct HomeModule: Identifiable, Hashable {
    let id: String
    let title: String
    let icon: String
    let route: NativeRoute
}

struct HomeModuleGroup: Identifiable {
    let id: String
    let title: String
    let modules: [HomeModule]
}

enum ModuleCatalog {
    /// 与 `sys_home_module` 有效种子 + `navModules.js` 的分组/组内顺序一致;动态模块列表仍以 `/home/modules` 为准。
    static let groups: [HomeModuleGroup] = [
        HomeModuleGroup(id: "content", title: "内容", modules: [
            HomeModule(id: "blog", title: "博客", icon: "doc.text", route: .blog),
            HomeModule(id: "diary", title: "日记本", icon: "book.closed", route: .diary),
            HomeModule(id: "album", title: "相册", icon: "photo.on.rectangle", route: .album),
            HomeModule(id: "cinema", title: "放映厅", icon: "play.rectangle", route: .cinema),
            HomeModule(id: "music", title: "音乐", icon: "headphones", route: .music),
            HomeModule(id: "library", title: "书架", icon: "books.vertical", route: .library),
            HomeModule(id: "games", title: "小游戏", icon: "gamecontroller", route: .games)
        ]),
        HomeModuleGroup(id: "life", title: "生活", modules: [
            HomeModule(id: "kitchen", title: "厨房", icon: "fork.knife", route: .kitchen),
            HomeModule(id: "plan", title: "日程提醒", icon: "list.bullet", route: .schedule),
            HomeModule(id: "book", title: "记账本", icon: "wallet.pass", route: .book),
            HomeModule(id: "wish", title: "愿望单", icon: "star", route: .wish),
            HomeModule(id: "task", title: "任务悬赏", icon: "scope", route: .task),
            HomeModule(id: "points", title: "积分商城", icon: "trophy", route: .points),
            HomeModule(id: "achievement", title: "成就", icon: "medal", route: .achievements),
            HomeModule(id: "vault", title: "保险箱", icon: "lock", route: .vault),
            HomeModule(id: "health", title: "健康", icon: "heart.text.square", route: .health),
            HomeModule(id: "touch", title: "一碰即达", icon: "wave.3.right.circle", route: .web(path: "/touch", title: "一碰即达")),
            HomeModule(id: "weather", title: "天气", icon: "cloud.sun", route: .weather),
            HomeModule(id: "chat", title: "聊天室", icon: "bubble.left.and.bubble.right", route: .chat),
            HomeModule(id: "tools", title: "工具箱", icon: "wrench.and.screwdriver", route: .tools)
        ]),
        HomeModuleGroup(id: "family", title: "家庭", modules: [
            HomeModule(id: "member", title: "家庭成员", icon: "person.2", route: .member),
            HomeModule(id: "item", title: "物品定位", icon: "mappin.and.ellipse", route: .item),
            HomeModule(id: "announcement", title: "家庭公告", icon: "megaphone", route: .announcements),
            HomeModule(id: "iot", title: "智能家居", icon: "house.and.flag", route: .iot)
        ]),
        HomeModuleGroup(id: "system", title: "系统", modules: [
            HomeModule(id: "storage", title: "文件浏览", icon: "shippingbox", route: .storageFiles),
            HomeModule(id: "recycle", title: "回收站", icon: "trash", route: .recycle),
            HomeModule(id: "settings", title: "设置", icon: "gearshape", route: .settings),
            HomeModule(id: "help", title: "帮助", icon: "questionmark.circle", route: .help),
            HomeModule(id: "ops", title: "运维管理", icon: "desktopcomputer", route: .ops)
        ])
    ]

    static func module(for code: String) -> HomeModule? {
        for group in groups {
            if let hit = group.modules.first(where: { $0.id == code }) { return hit }
        }
        return nil
    }
}
