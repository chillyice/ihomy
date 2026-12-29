package top.ihomy.app.nativeclient.features.games

import kotlinx.serialization.Serializable

internal enum class GameCategory(val zh: String, val en: String) {
    ACTION("动作", "Action"),
    PUZZLE("益智", "Puzzle"),
    BOARD("棋类", "Board"),
    CARD("纸牌", "Cards"),
    CASUAL("休闲", "Casual"),
    SIMULATION("模拟养成", "Simulation"),
    ADVENTURE("冒险", "Adventure"),
    RPG("角色扮演", "Role-playing"),
    STRATEGY("策略", "Strategy"),
    ARCADE("街机", "Arcade"),
    OTHER("其他", "Other");

    companion object {
        fun find(raw: String?) = entries.firstOrNull { it.name == raw?.trim()?.uppercase() }
    }
}

internal data class GameCard(
    val id: String,
    val title: String,
    val english: String,
    val category: GameCategory,
    val path: String = "/games/" + id.removePrefix("game:"),
)

// 功能开关、上次在玩和大厅共用 Web gameEntries.js 的入口。这里不加载游戏资源。
internal val BUILTIN_GAMES = listOf(
    GameCard("game:embermoon", "烬月", "Embermoon", GameCategory.ACTION),
    GameCard("game:homestead", "瓦舍炊烟", "Hearthside Village", GameCategory.SIMULATION),
    GameCard("game:petlink", "宠物连连看-ihomy版", "Pet Link", GameCategory.PUZZLE),
    GameCard("game:sudoku", "数独", "Sudoku", GameCategory.PUZZLE),
    GameCard("game:arrow-escape", "箭头出逃", "Arrow Escape", GameCategory.PUZZLE),
    GameCard("game:huarong", "华容道", "Huarong Pass", GameCategory.PUZZLE),
    GameCard("game:2048", "2048", "2048", GameCategory.PUZZLE),
    GameCard("game:minesweeper", "扫雷", "Minesweeper", GameCategory.PUZZLE),
    GameCard("game:solitaire", "纸牌接龙", "Klondike", GameCategory.CARD, "/games/cards/klondike"),
    GameCard("game:spider", "蜘蛛纸牌", "Spider Solitaire", GameCategory.CARD, "/games/cards/spider"),
    GameCard("game:freecell", "空当接龙", "FreeCell", GameCategory.CARD, "/games/cards/freecell"),
    GameCard("game:tetris", "俄罗斯方块", "Tetris", GameCategory.ARCADE),
    GameCard("game:snake", "贪吃蛇", "Snake", GameCategory.ARCADE),
    GameCard("game:chinese-checkers", "跳棋", "Chinese Checkers", GameCategory.BOARD),
    GameCard("game:gomoku", "五子棋", "Gomoku", GameCategory.BOARD),
    GameCard("game:eight_ball", "双人八球", "8-Ball", GameCategory.CASUAL, "/games/eight-ball"),
    GameCard("game:mahjong", "麻将", "Mahjong", GameCategory.CASUAL),
    GameCard("game:ludo", "飞行棋", "Ludo", GameCategory.CASUAL),
    GameCard("game:doudizhu", "斗地主", "Dou Dizhu", GameCategory.CARD),
    GameCard("game:mahjong3d", "立体麻将", "3D Mahjong", GameCategory.CASUAL),
    GameCard("game:guandan", "掼蛋", "Guandan", GameCategory.CARD),
    GameCard("game:baohuang", "保皇", "Baohuang", GameCategory.CARD),
    GameCard("game:gouji", "够级", "Gouji", GameCategory.CARD),
    GameCard("game:xiangqi", "中国象棋", "Chinese Chess", GameCategory.BOARD, "/games/embed/xiangqi"),
    GameCard("game:reversi", "黑白棋", "Reversi", GameCategory.BOARD, "/games/embed/reversi"),
    GameCard("game:match3", "消消乐", "Match 3", GameCategory.PUZZLE, "/games/embed/match3"),
    GameCard("game:bubble", "泡泡龙", "Bubble Shooter", GameCategory.ARCADE, "/games/embed/bubble"),
    GameCard("game:space-cadet", "三维弹球·太空军校生", "Space Cadet Pinball", GameCategory.ARCADE, "/games/embed/space-cadet"),
    GameCard("game:trex", "小恐龙快跑", "T-Rex Run", GameCategory.ARCADE, "/games/embed/trex"),
)

@Serializable
internal data class LibraryGame(
    val id: Long,
    val name: String,
    val type: String,
    val category: String? = null,
) {
    // LINK 的外部地址由 Web 游戏页负责嵌入，不能直接交给带有宿主会话的 WebView。
    fun card(): GameCard? {
        if (id <= 0 || name.isBlank()) return null
        val route = if (type == "LINK") "web" else "play"
        val group = GameCategory.find(category) ?: GameCategory.OTHER
        return GameCard("import:$id", name, name, group, "/games/$route/$id?category=" + group.name)
    }
}

@Serializable
internal data class GameRoom(val id: Long, val gameName: String, val status: String) {
    val active: Boolean get() = id > 0 && (status == "WAITING" || status == "PLAYING")
    val path: String get() = "/games/room/$id"
}
