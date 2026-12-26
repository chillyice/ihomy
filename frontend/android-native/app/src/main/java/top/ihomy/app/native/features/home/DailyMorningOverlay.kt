package top.ihomy.app.nativeclient.features.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.features.chat.LocalChatController
import top.ihomy.app.nativeclient.features.settings.MorningPrefs
import top.ihomy.app.nativeclient.features.settings.readMorningPrefs
import top.ihomy.app.nativeclient.features.settings.settingsPrefs
import top.ihomy.app.nativeclient.features.weather.SunInfo
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.isNightAt
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

val LocalMorningSchedule = staticCompositionLocalOf<() -> Unit> { {} }
private const val LAST_SHOWN = "ihomy:morning:last"
internal val morningAgendaRevision = mutableIntStateOf(0)

internal fun shouldShowMorning(
    user: AuthUser?,
    enabled: Boolean,
    lastShown: String?,
    today: String,
    childMode: Boolean,
    inCall: Boolean,
): Boolean = enabled && user != null && user.role != "OPS" && !user.mustChangePassword &&
    !childMode && !inCall && today.isNotBlank() && today != lastShown

/** 外壳只在普通首页挂载，定向入口不抢占。与 Web 一样以设备本地日期计次，预览不写入。 */
@Composable
fun DailyMorningOverlay(onOpenSchedule: () -> Unit, onVisibilityChange: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val user = LocalEnvironment.current.session.currentUserSnapshot() ?: return
    val child = rememberHomeDisplayMode(user.id) == "child"
    val inCall = LocalChatController.current?.callInCall == true
    val focused = LocalWindowInfo.current.isWindowFocused
    var visible by remember(user.id, user.familyId) { mutableStateOf<MorningPrefs?>(null) }
    val notify by rememberUpdatedState(onVisibilityChange)
    LaunchedEffect(user.id, user.familyId, child, inCall, focused) {
        if (child || inCall || user.mustChangePassword || user.role == "OPS") {
            visible = null
            return@LaunchedEffect
        }
        // Dialog 自身获取窗口焦点时不能把已展示的早安页关闭。
        if (!focused || visible != null) return@LaunchedEffect
        delay(400)
        val prefs = readMorningPrefs(context)
        val storage = settingsPrefs(context)
        val today = LocalDate.now().toString()
        if (shouldShowMorning(user, prefs.enabled, storage.getString(LAST_SHOWN, null), today, child, inCall)) {
            visible = prefs
            storage.edit().putString(LAST_SHOWN, today).apply()
        }
    }
    visible?.let { prefs ->
        DisposableEffect(Unit) {
            notify(true)
            onDispose { notify(false) }
        }
        MorningSurface(prefs, onDismiss = { visible = null }, onOpenSchedule = onOpenSchedule)
    }
}

internal fun morningGreeting(hour: Int): String = when (hour) {
    in 5..8 -> "早上好"
    in 9..11 -> "上午好"
    in 12..13 -> "中午好"
    in 14..17 -> "下午好"
    in 18..22 -> "晚上好"
    else -> "夜深了"
}

private fun MorningPrefs.scale(card: String): Float = when (sizes[card]) {
    "sm" -> 0.72f
    "lg" -> 1.25f
    else -> 1f
}

private suspend fun <T> morningData(fetch: suspend () -> T): T? = try {
    fetch()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** 设置预览与真实首屏复用同一渲染、场景与待办接口。 */
@Composable
internal fun MorningSurface(
    prefs: MorningPrefs,
    onDismiss: () -> Unit,
    onOpenSchedule: () -> Unit,
    sceneCondition: String = "live",
    scenePeriod: String = "live",
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val user = env.session.currentUserSnapshot() ?: return
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var familyName by remember { mutableStateOf("") }
    var weather by remember { mutableStateOf<WeatherDetail?>(null) }
    var sun by remember { mutableStateOf<SunInfo?>(null) }
    var rows by remember { mutableStateOf<List<AgendaRow>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val day = now.toLocalDate()
    val showTodo = prefs.cards["todo"] != false
    val showGreeting = prefs.cards["greeting"] != false
    val showClock = prefs.cards["date"] != false
    val showWeather = prefs.cards["weather"] != false
    val inCall = LocalChatController.current?.callInCall == true
    LaunchedEffect(inCall) { if (inCall) onDismiss() }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    LaunchedEffect(day) {
        if (showGreeting) launch {
            familyName = morningData { env.api.get<PublicHome>("/public/home") }?.family?.name.orEmpty()
        }
        if (showWeather || sceneCondition == "live") launch {
            weather = morningData { env.api.get<WeatherDetail>("/public/weather/detail") }
        }
        if (scenePeriod == "live") launch {
            sun = morningData { env.api.get<SunInfo>("/public/sun-info") }
        }
    }
    LaunchedEffect(day, retry, morningAgendaRevision.intValue) {
        if (!showTodo) return@LaunchedEffect
        failed = false
        rows = null
        val result = morningData { env.api.get<TodayResponse>("/plan/today") }
        rows = result?.let { buildAgenda(it) }
        failed = result == null
    }
    fun toggle(row: AgendaRow) {
        if (writing || !row.canToggle || row.id <= 0L) return
        if (day != LocalDate.now()) {
            now = LocalDateTime.now()
            return
        }
        writing = true
        scope.launch {
            try {
                when (row.kind) {
                    "reminder" -> env.api.post<Unit>("/reminder/${row.id}/toggle-done", mapOf("date" to day.toString()))
                    "task" -> env.api.put<Unit, Map<String, Int>>("/plan/task/${row.id}", mapOf("done" to if (row.done) 0 else 1))
                    else -> env.api.put<Unit, Map<String, String>>("/plan/${row.id}", mapOf("status" to if (row.done) "ACTIVE" else "DONE"))
                }
                rows = null
                morningAgendaRevision.intValue++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "未能更新待办，请稍后重试", Toast.LENGTH_SHORT).show()
            } finally {
                writing = false
            }
        }
    }

    val scene = sceneCondition.takeUnless { it == "live" } ?: morningScene(weather)
    val night = when (scenePeriod) {
        "night" -> true
        "day" -> false
        else -> sun?.isNightAt(System.currentTimeMillis()) ?: (now.hour !in 6..18)
    }
    val greeting = prefs.greeting.trim().ifEmpty { morningGreeting(now.hour) }
    val name = user.displayName
    val palette = LocalPalette.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MorningBackdrop(scene, night, prefs.animation && LocalWindowInfo.current.isWindowFocused, weather?.nowFull?.windScale?.toDoubleOrNull() ?: 0.0)
            BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                val width = maxWidth.value
                val compact = width <= 640f
                val padX = (width * .04f).coerceIn(18f, 40f).dp
                val padY = (width * .04f).coerceIn(20f, 40f).dp
                val gap = (maxHeight.value * .035f).coerceIn(16f, 32f).dp
                val listHeight = minOf(maxHeight * .33f, 300.dp)
                Column(
                    Modifier.widthIn(max = 1080.dp).fillMaxSize().padding(horizontal = padX, vertical = padY),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            if (showGreeting) {
                                val size = (width * .052f).coerceIn(30f, 54f)
                                Text(
                                    text = if (name.isBlank()) greeting else "$greeting,$name",
                                    color = Color.White, fontWeight = FontWeight.Light,
                                    fontSize = size.sp, lineHeight = (size * 1.15f).sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                if (familyName.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(familyName, color = Color.White.copy(alpha = .8f), fontSize = (width * .016f).coerceIn(13f, 16f).sp, letterSpacing = 1.sp, maxLines = 1)
                                }
                            }
                            if (sceneCondition != "live" || scenePeriod != "live") {
                                Text("场景预览", color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                            }
                        }
                        Box(
                            Modifier.size(40.dp).semantics { contentDescription = "关闭早安页" }
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) { Text("×", color = Color.White.copy(alpha = .9f), fontSize = 24.sp) }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                    ) {
                        if (showClock || showWeather) {
                            if (compact) {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (showClock) MorningClock(now, width, prefs.scale("date"))
                                    if (showWeather) MorningWeather(weather, width, prefs.scale("weather"), true)
                                }
                            } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                                    if (showClock) MorningClock(now, width, prefs.scale("date"))
                                    if (showWeather) MorningWeather(weather, width, prefs.scale("weather"), !showClock)
                                }
                            }
                        }
                        if (showTodo) {
                            val shape = RoundedCornerShape(10.dp)
                            Column(
                                Modifier.widthIn(max = 720.dp).fillMaxWidth().clip(shape).background(Color(0x570A1220))
                                    .border(1.dp, Color.White.copy(alpha = .16f), shape).padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Text("今日待办", color = Color.White.copy(alpha = .72f), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, letterSpacing = 1.sp)
                                Spacer(Modifier.height(4.dp))
                                val agenda = rows
                                when {
                                    failed -> Text("加载失败，点击重试", color = Color.White, modifier = Modifier.clickable(role = Role.Button) { retry++ })
                                    agenda == null -> Text("加载中…", color = Color.White.copy(alpha = .7f))
                                    agenda.isEmpty() -> Text("今天没有安排，享受清闲。", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                                    else -> {
                                        Column(Modifier.heightIn(max = listHeight).verticalScroll(rememberScrollState())) {
                                            agenda.take(6).forEach { row ->
                                                MorningTodo(row, (width * .017f).coerceIn(14f, 16f) * prefs.scale("todo"), !writing) { toggle(row) }
                                            }
                                        }
                                        if (agenda.size > 6) Text("还有 ${agenda.size - 6} 项", color = Color.White.copy(alpha = .8f), fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.then(if (compact) Modifier.weight(1f) else Modifier.width(168.dp))
                                .heightIn(min = if (compact) 44.dp else 34.dp).clip(RoundedCornerShape(10.dp))
                                .background(palette.brand).clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) { Text("开始今天", color = palette.brandText, fontSize = 14.sp) }
                        Text(
                            "查看今日日程",
                            color = Color.White.copy(alpha = .84f),
                            fontSize = 14.sp,
                            modifier = Modifier.clickable(role = Role.Button) {
                                onDismiss()
                                onOpenSchedule()
                            }.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MorningClock(now: LocalDateTime, width: Float, scale: Float) {
    val clockSize = (width * .12f).coerceIn(58f, 128f) * scale
    Column {
        Text(
            text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = Color.White,
            fontWeight = FontWeight.ExtraLight,
            fontSize = clockSize.sp,
            lineHeight = clockSize.sp,
        )
        Text(
            text = "${now.year} 年 ${now.monthValue} 月 ${now.dayOfMonth} 日 · 周${"一二三四五六日"[now.dayOfWeek.value - 1]}",
            color = Color.White.copy(alpha = .84f),
            fontSize = ((width * .02f).coerceIn(14f, 19f) * scale).sp,
        )
    }
}

@Composable
private fun MorningWeather(detail: WeatherDetail?, width: Float, scale: Float, left: Boolean) {
    val now = detail?.now
    val full = detail?.nowFull
    val temp = now?.temp ?: full?.temp?.roundToInt()
    val secondary = buildList {
        full?.windScale?.toDoubleOrNull()?.takeIf { it > 0 }?.let { add("${it.roundToInt()} 级风") }
        full?.feelsLike?.let { add("体感 ${it.roundToInt()}°") }
        full?.humidity?.let { add("湿度 $it%") }
    }
    val size = (width * .07f).coerceIn(40f, 76f) * scale
    Column(horizontalAlignment = if (left) Alignment.Start else Alignment.End) {
        Text(
            text = temp?.let { "$it°" } ?: "—",
            color = Color.White, fontWeight = FontWeight.Light, fontSize = size.sp, lineHeight = size.sp,
        )
        val description = listOfNotNull(now?.text ?: full?.text, now?.city).filter { it.isNotBlank() }.joinToString(" · ")
        Text(description.ifBlank { "暂无天气数据" }, color = Color.White.copy(alpha = .9f), fontSize = ((width * .02f).coerceIn(15f, 20f) * scale).sp)
        if (secondary.isNotEmpty()) {
            Text(secondary.joinToString(" · "), color = Color.White.copy(alpha = .75f), fontSize = ((width * .015f).coerceIn(12.5f, 15f) * scale).sp)
        }
    }
}

@Composable
private fun MorningTodo(row: AgendaRow, fontSize: Float, enabled: Boolean, toggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(if (row.canToggle) Modifier.toggleable(row.done, enabled = enabled, role = Role.Checkbox) { toggle() } else Modifier)
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.canToggle) {
            Box(
                Modifier.size(14.dp).border(1.dp, Color.White.copy(alpha = .6f), RoundedCornerShape(3.dp)),
                contentAlignment = Alignment.Center,
            ) { if (row.done) Text("✓", color = Color.White, fontSize = 12.sp) }
        }
        Text(
            row.title, color = Color.White, fontSize = fontSize.sp, maxLines = 2,
            textDecoration = if (row.done) TextDecoration.LineThrough else TextDecoration.None,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        val meta = when {
            row.undated && row.planTitle.isNotBlank() -> row.planTitle
            row.time.isNotBlank() -> row.time
            row.totalCount > 0 -> "${row.doneCount}/${row.totalCount}"
            row.kind == "plan" || row.fromPlan -> "计划"
            else -> ""
        }
        if (meta.isNotEmpty()) {
            Text(meta, color = Color.White.copy(alpha = .75f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.55f, fill = false))
        }
    }
}
