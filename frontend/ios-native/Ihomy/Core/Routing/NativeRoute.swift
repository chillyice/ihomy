import Foundation

/// 原生页面的统一路由标识:`NavigationStack` 目的地、首页 / 我的入口、深链与小组件跳转都收敛到这里。
enum NativeRoute: Hashable {
    // 阶段 1 · 家庭核心
    case album
    case albumDetail(Int64)
    case schedule
    case task
    case reminder
    case plan
    case anniversary
    case member
    case family
    case familySwitch
    case settings
    case profile
    case storeAccount
    case recycle
    // 阶段 2 · 系统入口
    case chat
    case notifications
    case announcements
    case shareInbox
    // 阶段 3 · 生活模块
    case book
    case wish
    case loan
    case item
    case iot
    case health
    case blog
    case diary
    case tree
    case circle
    // 阶段 4 · 娱乐与工具
    case music
    case cinema
    case library
    case kitchen
    case games
    case homestead
    case garden
    case tools
    case assistant
    case ops
    // Web 运行时容器(游戏 / 模拟器等本身就是 Web 内容的页面)
    case web(path: String, title: String)
}

extension NativeRoute {
    /// 页面标题:导航栏、侧栏与返回按钮统一取这里。
    var title: String {
        switch self {
        case .album: return "相册"
        case .albumDetail: return "相册详情"
        case .schedule: return "日程"
        case .task: return "任务"
        case .reminder: return "提醒"
        case .plan: return "家庭计划"
        case .anniversary: return "纪念日"
        case .member: return "家庭成员"
        case .family: return "家庭设置"
        case .familySwitch: return "我的家庭"
        case .settings: return "设置"
        case .profile: return "个人资料"
        case .storeAccount: return "账号与数据"
        case .recycle: return "回收站"
        case .chat: return "聊天"
        case .notifications: return "通知中心"
        case .announcements: return "家庭公告"
        case .shareInbox: return "分享收件箱"
        case .book: return "记账"
        case .wish: return "愿望"
        case .loan: return "贷款"
        case .item: return "物品"
        case .iot: return "智能家居"
        case .health: return "健康"
        case .blog: return "小窝"
        case .diary: return "日记"
        case .tree: return "家族树"
        case .circle: return "亲友圈"
        case .music: return "音乐"
        case .cinema: return "放映厅"
        case .library: return "图书"
        case .kitchen: return "厨房"
        case .games: return "游戏"
        case .homestead: return "瓦舍炊烟"
        case .garden: return "家圃时光"
        case .tools: return "工具箱"
        case .assistant: return "AI 助手"
        case .ops: return "运维管理"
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
    static let groups: [HomeModuleGroup] = [
        HomeModuleGroup(id: "content", title: "内容", modules: [
            HomeModule(id: "blog", title: "小窝", icon: "text.book.closed", route: .blog),
            HomeModule(id: "diary", title: "日记", icon: "book.closed", route: .diary),
            HomeModule(id: "album", title: "相册", icon: "photo.on.rectangle", route: .album),
            HomeModule(id: "cinema", title: "放映厅", icon: "play.rectangle", route: .cinema),
            HomeModule(id: "music", title: "音乐", icon: "music.note", route: .music),
            HomeModule(id: "library", title: "图书", icon: "books.vertical", route: .library)
        ]),
        HomeModuleGroup(id: "life", title: "生活", modules: [
            HomeModule(id: "plan", title: "家庭计划", icon: "target", route: .plan),
            HomeModule(id: "schedule", title: "日程", icon: "calendar", route: .schedule),
            HomeModule(id: "task", title: "任务", icon: "checklist", route: .task),
            HomeModule(id: "reminder", title: "提醒", icon: "bell", route: .reminder),
            HomeModule(id: "anniversary", title: "纪念日", icon: "gift", route: .anniversary),
            HomeModule(id: "wish", title: "愿望单", icon: "star.circle", route: .wish),
            HomeModule(id: "book", title: "记账", icon: "yensign.circle", route: .book),
            HomeModule(id: "kitchen", title: "厨房", icon: "fork.knife", route: .kitchen),
            HomeModule(id: "health", title: "健康", icon: "heart.text.square", route: .health),
            HomeModule(id: "weather", title: "天气", icon: "cloud.sun", route: .web(path: "/weather", title: "天气")),
            HomeModule(id: "games", title: "游戏", icon: "gamecontroller", route: .games),
            HomeModule(id: "homestead", title: "瓦舍炊烟", icon: "leaf", route: .homestead),
            HomeModule(id: "garden", title: "家圃时光", icon: "camera.macro", route: .garden),
            HomeModule(id: "tools", title: "工具箱", icon: "hammer", route: .tools),
            HomeModule(id: "ai", title: "AI 助手", icon: "sparkles", route: .assistant)
        ]),
        HomeModuleGroup(id: "family", title: "家庭", modules: [
            HomeModule(id: "member", title: "家庭成员", icon: "person.2", route: .member),
            HomeModule(id: "tree", title: "家族树", icon: "person.3", route: .tree),
            HomeModule(id: "circle", title: "亲友圈", icon: "circle.hexagongrid", route: .circle),
            HomeModule(id: "chat", title: "聊天", icon: "bubble.left.and.bubble.right", route: .chat),
            HomeModule(id: "item", title: "物品", icon: "shippingbox", route: .item),
            HomeModule(id: "iot", title: "智能家居", icon: "house.and.flag", route: .iot),
            HomeModule(id: "notification", title: "通知中心", icon: "bell.badge", route: .notifications),
            HomeModule(id: "announcement", title: "家庭公告", icon: "megaphone", route: .announcements),
            HomeModule(id: "shareInbox", title: "分享收件箱", icon: "tray.and.arrow.down", route: .shareInbox),
            HomeModule(id: "loan", title: "贷款", icon: "banknote", route: .loan)
        ]),
        HomeModuleGroup(id: "system", title: "系统", modules: [
            HomeModule(id: "settings", title: "设置", icon: "gearshape", route: .settings),
            HomeModule(id: "profile", title: "个人资料", icon: "person.crop.circle", route: .profile),
            HomeModule(id: "familySwitch", title: "我的家庭", icon: "arrow.left.arrow.right", route: .familySwitch),
            HomeModule(id: "family", title: "家庭设置", icon: "house", route: .family),
            HomeModule(id: "storeAccount", title: "账号与数据", icon: "hand.raised", route: .storeAccount),
            HomeModule(id: "recycle", title: "回收站", icon: "trash", route: .recycle),
            HomeModule(id: "help", title: "帮助", icon: "questionmark.circle", route: .web(path: "/help", title: "帮助")),
            HomeModule(id: "ops", title: "运维管理", icon: "wrench.and.screwdriver", route: .ops)
        ])
    ]

    static func module(for code: String) -> HomeModule? {
        for group in groups {
            if let hit = group.modules.first(where: { $0.id == code }) { return hit }
        }
        return nil
    }
}
