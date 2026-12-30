import SwiftUI

/// 与 Web 的 gameEntries、gameCategory 对齐，不在列表加载游戏运行时或封面资源。
extension SettingsFeatureGame {
    var gamePath: String {
        switch key {
        case "solitaire": return "/games/cards/klondike"
        case "spider", "freecell": return "/games/cards/\(key)"
        case "eight_ball": return "/games/eight-ball"
        case "xiangqi", "reversi", "match3", "bubble", "space-cadet", "trex": return "/games/embed/\(key)"
        default: return "/games/\(key)"
        }
    }

    var category: GameCategory {
        switch key {
        case "embermoon": return .action
        case "homestead": return .simulation
        case "petlink", "sudoku", "arrow-escape", "huarong", "2048", "minesweeper", "match3": return .puzzle
        case "chinese-checkers", "gomoku", "xiangqi", "reversi": return .board
        case "solitaire", "spider", "freecell", "doudizhu", "guandan", "baohuang", "gouji": return .card
        case "eight_ball", "mahjong", "mahjong3d", "ludo": return .casual
        case "tetris", "snake", "bubble", "space-cadet", "trex": return .arcade
        default: return .other
        }
    }
}

enum GameCategory: String, CaseIterable {
    case action = "ACTION", puzzle = "PUZZLE", board = "BOARD", card = "CARD", casual = "CASUAL"
    case simulation = "SIMULATION", adventure = "ADVENTURE", rpg = "RPG", strategy = "STRATEGY"
    case arcade = "ARCADE", other = "OTHER"

    var title: String {
        switch self {
        case .action: return "动作"
        case .puzzle: return "益智"
        case .board: return "棋类"
        case .card: return "纸牌"
        case .casual: return "休闲"
        case .simulation: return "模拟养成"
        case .adventure: return "冒险"
        case .rpg: return "角色扮演"
        case .strategy: return "策略"
        case .arcade: return "街机"
        case .other: return "其他"
        }
    }
}

struct GameDirectoryEntry: Identifiable {
    let path: String
    let title: String
    let category: GameCategory
    let icon: String
    var id: String { path }

    static func builtins(visible: (String) -> Bool) -> [Self] {
        guard visible("games") else { return [] }
        return SettingsFeatureCatalog.games.compactMap { game in
            guard visible("game:\(game.key)") else { return nil }
            let icon = ChatGameOption.all.first { $0.route == game.gamePath }?.symbol
            return Self(path: game.gamePath, title: game.title, category: game.category,
                        icon: icon ?? (game.key == "homestead" ? "house" : "gamecontroller"))
        }
    }
}

/// 不读取 linkUrl 或文件地址。对外链接仍由站内播放器隔离。
struct ImportedGame: Decodable {
    let id: Int64
    let name: String
    let type: String
    let category: String?

    var entry: GameDirectoryEntry? {
        guard id > 0 else { return nil }
        let code = category?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() ?? ""
        let group = GameCategory(rawValue: code) ?? .other
        let player = type == "LINK" ? "web" : "play"
        return GameDirectoryEntry(path: "/games/\(player)/\(id)?category=\(group.rawValue)", title: name,
                                  category: group, icon: type == "LINK" ? "link" : type == "DESKTOP" ? "desktopcomputer" : "play.circle")
    }
}

struct GameRoomSummary: Identifiable, Decodable {
    let id: Int64
    let gameName: String
    let status: String

    var active: Bool { id > 0 && (status == "WAITING" || status == "PLAYING") }
}

struct GamesHomeView: View {
    @Environment(AppEnvironment.self) private var env
    var body: some View {
        let userId = env.session.user?.id
        if env.session.isLoggedIn && WarmFeatureGateVisibility.isVisible(featureId: "games", userId: userId) {
            // 与浏览器共用图标、分类和房间导航，保留原生会话与返回栈。
            WebModuleView(path: "/games", title: "小游戏")
        } else {
            ContentUnavailableView("小游戏暂不可用", systemImage: "gamecontroller")
        }
    }
}
