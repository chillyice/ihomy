package top.ihomy.app.nativeclient.features.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.features.main.LocalNavGates
import top.ihomy.app.nativeclient.features.settings.isModuleEnabled
import top.ihomy.app.nativeclient.features.settings.rememberSettingsLanguage

@Composable
internal fun GamesScreen(category: String?, onBack: () -> Unit, onOpen: (String, String) -> Unit) {
    val env = LocalEnvironment.current
    val generation = env.session.sessionGeneration
    val language = rememberSettingsLanguage()
    val gates = LocalNavGates.current
    val group = GameCategory.find(category)
    val title = group?.let { language(it.zh, it.en) } ?: language("小游戏", "Games")
    val palette = LocalPalette.current
    var library by remember(generation) { mutableStateOf<List<GameCard>>(emptyList()) }
    var rooms by remember(generation) { mutableStateOf<List<GameRoom>>(emptyList()) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember(generation, attempt) { mutableStateOf(true) }
    var failed by remember(generation, attempt) { mutableStateOf(false) }

    // 两次读取独立完成。网络不通或房间接口暂不可用时，仍能浏览本机清单。
    LaunchedEffect(generation, attempt) {
        suspend fun load(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        if (group == null) launch {
            load { rooms = env.api.get<List<GameRoom>>("/game/room").filter { it.active }.take(4) }
        }
        load { library = env.api.get<List<LibraryGame>>("/game").mapNotNull { it.card() } }
        loading = false
    }
    val sections = remember(gates, library) {
        (BUILTIN_GAMES.filter { isModuleEnabled(gates, it.id) } + library).groupBy { it.category }
    }

    EpScaffold(title = title, onBack = onBack, onRefresh = { attempt++ }) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(title, Modifier.weight(1f))
            EpButton(
                text = language("一起玩与管理", "Multiplayer & library"),
                onClick = { onOpen("/games?manage=1", language("游戏管理", "Game library")) },
                kind = EpButtonKind.Primary,
                small = true,
            )
        }
        rooms.forEach { room ->
            val status = if (room.status == "PLAYING") language("进行中", "Playing") else language("等待中", "Waiting")
            GameTile(room.gameName, status, EpGlyph.User) { onOpen(room.path, room.gameName) }
        }
        if (group == null) {
            GameGrid(GameCategory.entries.filter { it in sections }) { entry ->
                val games = sections.getValue(entry)
                val label = language(entry.zh, entry.en)
                val names = games.take(2).joinToString(language("、", ", ")) { language(it.title, it.english) }
                GameTile("$label · ${games.size}", names, entry.icon()) {
                    onOpen("/games?category=" + entry.name, label)
                }
            }
        } else {
            val games = sections[group].orEmpty()
            GameGrid(games) { game ->
                val name = language(game.title, game.english)
                GameTile(name, null, EpGlyph.VideoPlay) { onOpen(game.path, name) }
            }
        }
        if (failed) {
            EpButton(language("部分内容加载失败，点此重试", "Some items failed to load. Retry"), { attempt++ }, kind = EpButtonKind.Text)
        } else if (loading) {
            LoadingState()
        } else if (sections.isEmpty() || (group != null && group !in sections)) {
            EmptyState(language("暂无游戏", "No games yet"))
        }
    }
}

@Composable
private fun <T> GameGrid(items: List<T>, cell: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / 160.dp).toInt().coerceIn(1, 4)
        Column {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { item -> Column(Modifier.weight(1f)) { cell(item) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun GameTile(name: String, detail: String?, icon: EpGlyph, onClick: () -> Unit) {
    val palette = LocalPalette.current
    EpCard(modifier = Modifier.padding(vertical = 5.dp).epClickable(onClick = onClick), padding = PaddingValues(12.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (detail == null) 36.dp else 54.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpGlyphIcon(glyph = icon, tint = palette.accent, size = 22.dp)
            Column(Modifier.weight(1f)) {
                Text(name, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, color = palette.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun GameCategory.icon() = when (this) {
    GameCategory.ACTION -> EpGlyph.Aim
    GameCategory.PUZZLE -> EpGlyph.MagicStick
    GameCategory.BOARD -> EpGlyph.Grid
    GameCategory.CARD -> EpGlyph.DocumentCopy
    GameCategory.CASUAL -> EpGlyph.Sunny
    GameCategory.SIMULATION -> EpGlyph.HomeFilled
    GameCategory.ADVENTURE -> EpGlyph.MapLocation
    GameCategory.RPG -> EpGlyph.Medal
    GameCategory.STRATEGY -> EpGlyph.Trophy
    GameCategory.ARCADE -> EpGlyph.Monitor
    GameCategory.OTHER -> EpGlyph.Box
}
