package top.ihomy.app.nativeclient.features.home

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.features.schedule.SchedItem
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import java.time.LocalDateTime

private const val HOME_DISPLAY_PREFS = "ihomy_settings"
private const val HOME_LEGACY_DISPLAY_KEY = "ihomy:display-mode:v1"

private fun homeDisplayModeKey(userId: Long?): String =
    "ihomy:display-mode:u${userId?.toString() ?: "guest"}:v1"

private fun parseHomeDisplayMode(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching { HomeJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
    val mode = (obj["mode"] as? JsonPrimitive)?.contentOrNull
    return mode?.takeIf { it == "normal" || it == "elder" || it == "child" }
}

/** 读取本机显示模式:与 web composables/useDisplayMode 及原生设置页同一套账号分桶键。 */
internal fun readHomeDisplayMode(context: Context, userId: Long?): String {
    val prefs = context.getSharedPreferences(HOME_DISPLAY_PREFS, Context.MODE_PRIVATE)
    val raw = prefs.getString(homeDisplayModeKey(userId), null)
    if (!raw.isNullOrEmpty()) return parseHomeDisplayMode(raw) ?: "normal"
    return parseHomeDisplayMode(prefs.getString(HOME_LEGACY_DISPLAY_KEY, null)) ?: "normal"
}

/** 显示模式变化时实时刷新,设置页切换后无需重启主页。 */
@Composable
internal fun rememberHomeDisplayMode(userId: Long?): String {
    val context = LocalContext.current
    var mode by remember(userId) { mutableStateOf(readHomeDisplayMode(context, userId)) }
    DisposableEffect(context, userId) {
        val prefs = context.getSharedPreferences(HOME_DISPLAY_PREFS, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("ihomy:display-mode")) {
                mode = readHomeDisplayMode(context, userId)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        mode = readHomeDisplayMode(context, userId)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode
}

/** 三态功能开关在当前显示模式下是否可见:off 恒隐藏,adult 仅未成年模式隐藏。 */
internal fun homeGateVisible(state: String?, mode: String): Boolean = when (state) {
    "off" -> false
    "adult" -> mode != "child"
    else -> true
}

private data class ElderTile(val path: String, val title: String, val icon: String, val label: String)

private val ELDER_TILES = listOf(
    ElderTile("/album", "相册", "🖼️", "看相册"),
    ElderTile("/book", "记账本", "🧾", "记一笔"),
    ElderTile("/plan?tab=today", "家庭计划", "🗓️", "日程提醒"),
    ElderTile("/cinema", "放映厅", "🎬", "看电影"),
    ElderTile("/music", "音乐", "🎵", "听音乐"),
    ElderTile("/chat", "聊天室", "💬", "和家人聊天"),
)

private val ELDER_WEEKDAYS = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

private data class ElderAgendaRow(val key: String, val time: String, val title: String)

/**
 * 老人模式首页:1:1 移植 web components/ElderHome.vue。
 * 大字高对比,只保留问候/日期/天气、今日安排与 6 个常用大入口,不加载自由布局仪表盘。
 */
@Composable
internal fun ElderHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val compact = LocalConfiguration.current.screenWidthDp <= 520
    val now = LocalDateTime.now()
    val today = now.toLocalDate().toString()

    var weather by remember { mutableStateOf<WeatherNow?>(null) }
    var todayItems by remember { mutableStateOf<List<ElderAgendaRow>>(emptyList()) }

    LaunchedEffect(user?.id) {
        weather = runCatching { env.api.get<WeatherNow>("/public/weather") }.getOrNull()
        if (user != null) {
            val list = runCatching {
                env.api.get<List<SchedItem>>("/schedule/upcoming", mapOf("days" to "3"))
            }.getOrDefault(emptyList())
            todayItems = list
                .filter { it.date == today && it.title.isNotBlank() }
                .take(5)
                .map { row ->
                    ElderAgendaRow(
                        key = "${row.kind}:${row.id}:${row.date}",
                        time = row.time?.takeIf { t -> t.isNotBlank() }?.take(5) ?: "全天",
                        title = row.title,
                    )
                }
        } else {
            todayItems = emptyList()
        }
    }

    val name = user?.nickname?.takeIf { it.isNotBlank() } ?: user?.username ?: ""
    val greeting = when {
        now.hour < 11 -> if (name.isNotBlank()) "早上好,$name" else "早上好"
        now.hour < 18 -> if (name.isNotBlank()) "下午好,$name" else "下午好"
        else -> if (name.isNotBlank()) "晚上好,$name" else "晚上好"
    }
    val weekday = ELDER_WEEKDAYS[now.dayOfWeek.value % 7]
    val dateText = "${now.monthValue} 月 ${now.dayOfMonth} 日 · $weekday"

    val open: (String, String) -> Unit = { path, title -> onOpenWeb(path, title) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 960.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 48.dp),
        ) {
            Text(
                text = greeting,
                color = palette.text,
                fontSize = 34.sp,
                lineHeight = 42.5.sp,
                fontWeight = FontWeight(700),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = dateText,
                color = palette.text2,
                fontSize = 20.sp,
            )
            val w = weather
            if (w != null) {
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${w.temp ?: 0}°",
                        color = palette.text,
                        fontSize = 32.sp,
                        fontWeight = FontWeight(700),
                    )
                    Text(
                        text = w.text.orEmpty(),
                        color = palette.text,
                        fontSize = 22.sp,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.card)
                    .border(2.dp, palette.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = "今天的安排",
                    color = palette.text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight(700),
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                if (todayItems.isNotEmpty()) {
                    todayItems.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = item.time,
                                color = palette.accent,
                                fontSize = 20.sp,
                                fontWeight = FontWeight(700),
                                modifier = Modifier.widthIn(min = 64.dp),
                            )
                            Text(
                                text = item.title,
                                color = palette.text,
                                fontSize = 20.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (index < todayItems.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(palette.border),
                            )
                        }
                    }
                } else {
                    Text(
                        text = "今天没有安排",
                        color = palette.text2,
                        fontSize = 20.sp,
                        modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.primary)
                        .clickable { open("/plan?tab=today", "家庭计划") }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "看全部日程",
                        color = palette.brandText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight(600),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            val columns = if (compact) 2 else 3
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ELDER_TILES.chunked(columns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        row.forEach { tile ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = if (compact) 116.dp else 128.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(palette.card)
                                    .border(2.dp, palette.border, RoundedCornerShape(16.dp))
                                    .clickable { open(tile.path, tile.title) }
                                    .padding(horizontal = 10.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(tile.icon, fontSize = 38.sp, color = palette.text)
                                Text(
                                    text = tile.label,
                                    color = palette.text,
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight(600),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = "设置",
                color = palette.text2,
                fontSize = 18.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { open("/settings?tab=display", "设置") }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
}
