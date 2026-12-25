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

/// 首页模块分组:与 Web 端 `navModules.js` 的模块 code 一一对应。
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
        HomeModuleGroup(id: "family", title: "家庭", modules: [
            HomeModule(id: "album", title: "相册", icon: "photo.on.rectangle", route: .album),
            HomeModule(id: "schedule", title: "日程", icon: "calendar", route: .schedule),
            HomeModule(id: "task", title: "任务", icon: "checklist", route: .task),
            HomeModule(id: "reminder", title: "提醒", icon: "bell", route: .reminder),
            HomeModule(id: "plan", title: "计划", icon: "target", route: .plan),
            HomeModule(id: "anniversary", title: "纪念日", icon: "gift", route: .anniversary),
            HomeModule(id: "member", title: "成员", icon: "person.2", route: .member),
            HomeModule(id: "chat", title: "聊天", icon: "bubble.left.and.bubble.right", route: .chat),
            HomeModule(id: "notification", title: "通知", icon: "bell.badge", route: .notifications),
            HomeModule(id: "announcement", title: "公告", icon: "megaphone", route: .announcements)
        ]),
        HomeModuleGroup(id: "life", title: "生活", modules: [
            HomeModule(id: "book", title: "记账", icon: "yensign.circle", route: .book),
            HomeModule(id: "wish", title: "愿望", icon: "star.circle", route: .wish),
            HomeModule(id: "loan", title: "贷款", icon: "banknote", route: .loan),
            HomeModule(id: "item", title: "物品", icon: "shippingbox", route: .item),
            HomeModule(id: "iot", title: "智能家居", icon: "house.and.flag", route: .iot),
            HomeModule(id: "health", title: "健康", icon: "heart.text.square", route: .health),
            HomeModule(id: "blog", title: "小窝", icon: "text.book.closed", route: .blog),
            HomeModule(id: "diary", title: "日记", icon: "book.closed", route: .diary),
            HomeModule(id: "tree", title: "亲友圈", icon: "person.3", route: .tree),
            HomeModule(id: "circle", title: "圈子", icon: "circle.hexagongrid", route: .circle)
        ]),
        HomeModuleGroup(id: "leisure", title: "休闲", modules: [
            HomeModule(id: "music", title: "音乐", icon: "music.note", route: .music),
            HomeModule(id: "cinema", title: "放映厅", icon: "play.rectangle", route: .cinema),
            HomeModule(id: "library", title: "图书", icon: "books.vertical", route: .library),
            HomeModule(id: "kitchen", title: "厨房", icon: "fork.knife", route: .kitchen),
            HomeModule(id: "games", title: "游戏", icon: "gamecontroller", route: .games),
            HomeModule(id: "homestead", title: "瓦舍炊烟", icon: "leaf", route: .homestead),
            HomeModule(id: "garden", title: "家圃时光", icon: "camera.macro", route: .garden)
        ]),
        HomeModuleGroup(id: "tools", title: "工具", modules: [
            HomeModule(id: "tools", title: "工具箱", icon: "hammer", route: .tools),
            HomeModule(id: "ai", title: "AI 助手", icon: "sparkles", route: .assistant),
            HomeModule(id: "settings", title: "设置", icon: "gearshape", route: .settings)
        ])
    ]
}
