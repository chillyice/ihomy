package top.ihomy.app.nativeclient.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.features.settings.readFeatureGates
import java.time.Instant
import kotlin.math.roundToInt

internal data class RecentActivity(val path: String, val title: String, val action: String, val at: Long)

private val gameKeys = listOf(
    "homestead", "petlink", "sudoku", "arrow-escape", "huarong", "2048", "minesweeper", "tetris", "snake",
    "chinese-checkers", "gomoku", "mahjong", "ludo", "doudizhu", "mahjong3d", "guandan", "baohuang", "gouji",
).associateBy { "/games/$it" } +
    listOf("xiangqi", "reversi", "match3", "bubble", "space-cadet", "trex").associateBy { "/games/embed/$it" } +
    mapOf("/games/cards/klondike" to "solitaire", "/games/cards/spider" to "spider",
        "/games/cards/freecell" to "freecell", "/games/eight-ball" to "eight_ball")
private val gamePlay = Regex("/games/(?:play|web)/[1-9][0-9]*")
private val mediaId = Regex("(?:[1-9][0-9]*|[0-9a-fA-F]{32})")

private fun JsonObject.field(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

/** 只接受与 lastDoing.js 相同的站内目标。远端偏好不得传递任意 URL 或绕过模块开关。 */
internal fun recentActivities(
    raw: String?,
    userId: Long,
    now: Long,
    allowed: (String) -> Boolean,
): List<RecentActivity> {
    if (raw.isNullOrBlank()) return emptyList()
    val data = runCatching { HomeJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyList()
    if (data.field("uid").toLongOrNull() != userId) return emptyList()
    val entries = data["items"] as? JsonArray ?: return emptyList()
    return entries.mapNotNull { item ->
        val entry = item as? JsonObject ?: return@mapNotNull null
        val at = entry.field("at").toLongOrNull() ?: return@mapNotNull null
        if (at <= 0L || at !in (now - 86_400_000L)..(now + 300_000L)) return@mapNotNull null
        val title = entry.field("title").take(120)
        val id = entry.field("id")
        val kind = entry.field("kind").uppercase()
        if (title.isBlank() || id.isBlank() || id.length > 64) return@mapNotNull null
        if (kind !in setOf("GAME", "CINEMA") && (id.toLongOrNull() ?: 0L) <= 0L) return@mapNotNull null
        val (path, action) = when (kind) {
            "BOOK" -> {
                val percent = entry.field("progress").toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100)
                "/library?book=$id" to if (percent == null) "在读书" else "在读书 · $percent%"
            }
            "BLOG_READ" -> "/blog/$id" to "在读博客"
            "BLOG" -> "/blog/edit/$id" to "在写博客"
            "DIARY" -> "/diary/edit/$id" to "在写日记"
            "CINEMA" -> {
                if (!mediaId.matches(id)) return@mapNotNull null
                val episode = entry.field("episodeId").takeIf { mediaId.matches(it) }
                val ep = entry.field("episodeCode").take(16)
                val target = "/cinema/$id" + (episode?.let { "?ep=$it" } ?: "")
                target to if (ep.isBlank()) "在看影片" else "在看影片 · $ep"
            }
            "GAME" -> {
                val key = gameKeys[id]
                if (key == null && !gamePlay.matches(id)) return@mapNotNull null
                if (key != null && !allowed("game:$key")) return@mapNotNull null
                id to "在玩游戏"
            }
            else -> return@mapNotNull null
        }
        if (!allowed(path.substringAfter('/').substringBefore('/').substringBefore('?'))) return@mapNotNull null
        RecentActivity(path, title, action, at)
    }.sortedByDescending { it.at }.distinctBy { it.path.substringBefore("?ep=") }
}

@Composable
fun RecentlyActiveCard(
    user: AuthUser?,
    modules: List<HomeModule>,
    onOpenWeb: (String, String) -> Unit,
    dock: Boolean = false,
) {
    if (user == null || user.role == "OPS" || modules.isEmpty()) return
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val mode = rememberHomeDisplayMode(user.id)
    val raw = remember(user.id, user.familyId, RecentActivityStore.revision.longValue) {
        RecentActivityStore.read(context, user.id)
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(user.id, user.familyId) {
        RecentActivityStore.sync(context, env, user.id, env.session.sessionGeneration)
    }
    LaunchedEffect(focused, raw) {
        if (!focused || raw == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L)
        }
    }
    val rows = remember(user.id, raw, now, modules, mode, dock) {
        val gates = readFeatureGates(context, user.id)
        recentActivities(raw, user.id, now) { code ->
            (code.startsWith("game:") || modules.any { it.code == code && it.enabled != 0 }) &&
                homeGateVisible(gates[code], mode)
        }.take(if (dock) 2 else 1)
    }
    if (rows.isEmpty()) return
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (dock) 10.dp else 14.dp)
    Column(
        Modifier.fillMaxWidth()
            .then(if (dock) Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                else Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp))
            .clip(shape).background(palette.card.copy(alpha = if (dock) .6f else .94f))
            .border(1.dp, palette.line, shape)
            .padding(horizontal = if (dock) 8.dp else 10.dp, vertical = if (dock) 5.dp else 8.dp),
    ) {
        Text("上次在做", color = palette.text2, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenWeb(row.path, row.title) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(row.title, color = palette.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val elapsed = formatRelativeTime(Instant.ofEpochMilli(row.at).toString(), now)
                    Text("${row.action} · $elapsed", color = palette.text2, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!dock) Text("›", color = palette.text2, fontSize = 18.sp)
            }
        }
    }
}
