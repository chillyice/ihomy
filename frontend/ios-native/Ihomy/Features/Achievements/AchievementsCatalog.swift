import Foundation

/// 成就墙展示用目录:等级档位、分类顺序与名称、成就名称/说明。
/// 与 Web `utils/achievements.js` + `i18n/zh-CN.js`、后端 `common/AchievementCatalog.java` 同口径。
enum AchievementCatalog {

    struct Entry {
        let name: String
        let desc: String
    }

    // MARK: 等级档位(后端 AchievementCatalog.LEVELS 同口径)

    static let levels: [(level: Int, minScore: Int)] = [
        (1, 0),
        (2, 100),
        (3, 250),
        (4, 450),
        (5, 650),
        (6, 800)
    ]

    static let levelNames: [Int: String] = [
        1: "初见",
        2: "常客",
        3: "熟手",
        4: "老友",
        5: "达人",
        6: "传奇"
    ]

    static func levelName(_ level: Int) -> String {
        levelNames[level] ?? ""
    }

    /// 累计成就分 → 下一档起始分;已满级返回 -1。
    static func nextLevelScore(_ score: Int) -> Int {
        for level in levels where score < level.minScore {
            return level.minScore
        }
        return -1
    }

    // MARK: 分类

    static let categoryOrder = ["CHECKIN", "POINTS", "CONTENT", "TASK", "GAME"]

    static let categoryNames: [String: String] = [
        "CHECKIN": "签到",
        "POINTS": "积分",
        "CONTENT": "内容",
        "TASK": "任务",
        "GAME": "游戏"
    ]

    static func categoryName(_ category: String) -> String {
        categoryNames[category] ?? category
    }

    // MARK: 成就目录(code 与后端 AchievementCatalog 对齐)

    static let entries: [String: Entry] = [
        "checkin_first": Entry(name: "初次打卡", desc: "完成第一次签到"),
        "checkin_week": Entry(name: "七日之约", desc: "连续签到 7 天"),
        "checkin_month": Entry(name: "月度坚持", desc: "连续签到 30 天"),
        "checkin_100": Entry(name: "百日之约", desc: "累计签到 100 天"),
        "points_100": Entry(name: "小有积蓄", desc: "累计获得 100 积分"),
        "points_1000": Entry(name: "积分能手", desc: "累计获得 1000 积分"),
        "points_5000": Entry(name: "家底殷实", desc: "累计获得 5000 积分"),
        "blog_first": Entry(name: "第一篇博客", desc: "发布第一篇博客"),
        "blog_10": Entry(name: "笔耕不辍", desc: "累计发布 10 篇博客"),
        "diary_first": Entry(name: "翻开日记", desc: "写下第一篇日记"),
        "diary_50": Entry(name: "日记常客", desc: "累计写下 50 篇日记"),
        "photo_first": Entry(name: "第一张照片", desc: "上传第一张照片"),
        "photo_100": Entry(name: "影像档案", desc: "累计上传 100 张照片"),
        "video_first": Entry(name: "第一段视频", desc: "上传第一段视频"),
        "video_20": Entry(name: "影像收藏家", desc: "累计上传 20 段视频"),
        "book_first": Entry(name: "添书上架", desc: "上架第一本图书"),
        "wish_first": Entry(name: "许下心愿", desc: "记录第一个愿望"),
        "task_first": Entry(name: "初次帮手", desc: "完成第一个任务"),
        "task_10": Entry(name: "家务能手", desc: "累计完成 10 个任务"),
        "game_first": Entry(name: "第一局游戏", desc: "完成第一局游戏"),
        "game_5": Entry(name: "五花八门", desc: "玩过 5 款不同的游戏"),
        "game_10": Entry(name: "游戏收藏家", desc: "玩过 10 款不同的游戏"),
        "game_50": Entry(name: "五十连击", desc: "累计完成 50 局游戏"),
        "game_room_win": Entry(name: "一起玩赢家", desc: "一起玩房间获胜 10 次"),
        "mahjong_master": Entry(name: "麻将宗师", desc: "麻将系（含立体麻将）获胜 10 次"),
        "homestead_first": Entry(name: "第一锄", desc: "在小院完成第一次劳作"),
        "homestead_skills": Entry(name: "样样上手", desc: "17 门生活技能都动过手"),
        "homestead_level": Entry(name: "田园熟手", desc: "17 门生活技能等级合计 400 级"),
        "homestead_expert": Entry(name: "老把式", desc: "有一门生活技能练到 50 级"),
        "homestead_boss": Entry(name: "初破关隘", desc: "在瓦舍炊烟击败一名副本首领"),
        "homestead_veteran": Entry(name: "慢生活长客", desc: "在小院累计劳作 5000 次")
    ]

    static func name(for code: String) -> String {
        entries[code]?.name ?? code
    }

    static func desc(for code: String) -> String {
        entries[code]?.desc ?? ""
    }
}
