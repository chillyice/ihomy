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
    @Environment(\.chatDockInset) private var chatDockInset
    @State private var imported: [GameDirectoryEntry] = []
    @State private var rooms: [GameRoomSummary] = []
    @State private var failed = false
    @State private var fetching = false
    @State private var reload = 0

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let userId = env.session.user?.id
        if env.session.isLoggedIn && WarmFeatureGateVisibility.isVisible(featureId: "games", userId: userId) {
            let entries = GameDirectoryEntry.builtins {
                WarmFeatureGateVisibility.isVisible(featureId: $0, userId: userId)
            } + imported
            let groups = Dictionary(grouping: entries, by: \.category)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    HStack {
                        if fetching { ProgressView().tint(palette.brand) }
                        if failed {
                            Button("重新加载", systemImage: "arrow.clockwise") { reload += 1 }
                                .disabled(fetching)
                        }
                        Spacer()
                        NavigationLink(value: NativeRoute.web(path: "/games?manage=1", title: "游戏管理")) {
                            Label("一起玩和游戏管理", systemImage: "slider.horizontal.3")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                    if failed {
                        Text("部分家庭游戏或房间未能加载")
                            .font(.subheadline)
                            .foregroundStyle(palette.textSecondary)
                    }
                    ForEach(rooms) { room in
                        NavigationLink(value: NativeRoute.web(path: "/games/room/\(room.id)", title: room.gameName)) {
                            HStack {
                                Label(room.gameName, systemImage: "person.2")
                                Spacer()
                                Text(room.status == "PLAYING" ? "进行中" : "等待加入")
                                Image(systemName: "chevron.right")
                            }
                            .frame(minHeight: 44)
                        }
                    }
                    ForEach(GameCategory.allCases, id: \.self) { category in
                        if let games = groups[category] {
                            Text(category.title)
                                .font(.headline)
                                .foregroundStyle(palette.text)
                                .accessibilityAddTraits(.isHeader)
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 146), spacing: 12)], spacing: 12) {
                                ForEach(games) { game in
                                    gameLink(game)
                                }
                            }
                        }
                    }
                    if entries.isEmpty && !fetching && !failed {
                        ContentUnavailableView("暂无游戏", systemImage: "gamecontroller")
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
                .padding(.vertical, 12)
                .padding(.bottom, chatDockInset)
            }
            .background {
                if palette.isWarm {
                    WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
            .tint(palette.brand)
            .navigationTitle("小游戏")
            .task(id: reload) { await load() }
            .refreshable { await load() }
        } else {
            ContentUnavailableView("小游戏暂不可用", systemImage: "gamecontroller")
        }
    }

    private func gameLink(_ game: GameDirectoryEntry) -> some View {
        NavigationLink(value: MobileNavigation.route(forPath: game.path)) {
            HStack(spacing: 10) {
                Image(systemName: game.icon)
                    .font(.title3)
                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
                    .frame(width: 38, height: 38)
                    .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
                Text(game.title)
                    .foregroundStyle(palette.text)
                    .font(.subheadline.weight(.semibold))
                    .multilineTextAlignment(.leading)
            }
            .padding(12)
            .frame(maxWidth: .infinity, minHeight: 70, alignment: .leading)
            .background {
                if palette.isWarm {
                    WarmPaintedCardBackground(palette: palette, surface: .normal)
                } else {
                    RoundedRectangle(cornerRadius: 16).fill(palette.card)
                }
            }
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(palette.border))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("games-open-\(game.path)")
    }

    @MainActor
    private func load() async {
        guard !fetching, env.session.isLoggedIn else { return }
        let generation = env.session.sessionGeneration
        let scope = env.session.familyScopeKey
        fetching = true
        defer { fetching = false }
        async let library: [ImportedGame]? = try? env.api.get("/game")
        async let active: [GameRoomSummary]? = try? env.api.get("/game/room")
        let (games, matches) = await (library, active)
        guard !Task.isCancelled, generation == env.session.sessionGeneration,
              scope == env.session.familyScopeKey, env.session.isLoggedIn else { return }
        failed = games == nil || matches == nil
        imported = games?.compactMap(\.entry) ?? []
        rooms = Array((matches ?? []).filter(\.active).prefix(4))
    }
}
