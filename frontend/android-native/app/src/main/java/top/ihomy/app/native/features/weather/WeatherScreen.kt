@file:OptIn(ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.weather

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.core.theme.Palette
import androidx.compose.ui.text.input.ImeAction
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlin.math.max

private suspend fun <T> safeCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun WeatherScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit = { _, _ -> },
    onOpenAiPlayground: (anchor: String?) -> Unit = {},
) {
    val env = LocalEnvironment.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val screenW = config.screenWidthDp
    val loggedIn = env.session.isLoggedIn
    val canManage = loggedIn && env.session.currentUserSnapshot()?.permissions?.contains("family:manage") == true

    var detail by remember { mutableStateOf<WeatherDetail?>(null) }
    var astro by remember { mutableStateOf<SunInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var todayLabel by remember { mutableStateOf(fmtTodayLabel()) }
    val prefs = remember { context.getSharedPreferences("ihomy", Context.MODE_PRIVATE) }
    var hourlyView by rememberSaveable {
        mutableStateOf(prefs.getString("ihomy:hourly-view", "chart") ?: "chart")
    }
    var hourlyRange by rememberSaveable {
        mutableStateOf(if (prefs.getString("ihomy:hourly-range", null) == "72h") "72h" else "24h")
    }
    var openDate by rememberSaveable { mutableStateOf("") }
    var airOpen by rememberSaveable { mutableStateOf(false) }
    var activeWarn by remember { mutableStateOf<WeatherWarning?>(null) }
    var activeIndex by remember { mutableStateOf<WeatherIndex?>(null) }
    var showCred by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun fetchDetail(): WeatherDetail =
        if (env.session.isLoggedIn) {
            env.api.get<WeatherDetail>("/public/weather/detail")
        } else {
            decodeEnvelopeData<WeatherDetail>(env.http.get("/public/weather/detail"))
        }

    suspend fun fetchSun(): SunInfo =
        if (env.session.isLoggedIn) {
            env.api.get<SunInfo>("/public/sun-info")
        } else {
            decodeEnvelopeData<SunInfo>(env.http.get("/public/sun-info"))
        }

    suspend fun load(background: Boolean): Boolean {
        if (!background) loading = true
        var ok = false
        try {
            coroutineScope {
                val detailDef = async { safeCall { fetchDetail() } }
                val sunDef = async { safeCall { fetchSun() } }
                val dr = detailDef.await()
                val sr = sunDef.await()
                val d = dr.getOrNull()
                val s = sr.getOrNull()
                if (d != null) detail = d
                if (s != null) astro = s
                val errs = listOfNotNull(dr.exceptionOrNull(), sr.exceptionOrNull())
                    .filterNot { it is ApiError.EmptyData }
                ok = d != null || s != null || errs.isEmpty()
                error = if (detail == null && astro == null && errs.isNotEmpty()) {
                    errs.first().let { (it as? ApiError)?.userMessage ?: "加载失败，请稍后重试" }
                } else {
                    null
                }
            }
        } finally {
            loading = false
        }
        return ok
    }

    fun refreshNow() {
        if (refreshing || loading) return
        refreshing = true
        scope.launch {
            val ok = load(false)
            refreshing = false
            if (!ok) toast("刷新失败，请稍后重试")
        }
    }

    LaunchedEffect(Unit) {
        load(false)
        while (true) {
            delay(30 * 60 * 1000L)
            load(true)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val next = fmtTodayLabel()
            if (next != todayLabel) {
                todayLabel = next
                load(true)
            }
        }
    }

    EpScaffold(
        title = "天气",
        onBack = onBack,
        onRefresh = { refreshNow() },
    ) {
        when {
            loading && detail == null && astro == null -> {
                LoadingState(modifier = Modifier.fillMaxWidth().padding(top = 48.dp))
            }
            error != null && detail == null && astro == null -> {
                ErrorState(
                    message = error.orEmpty(),
                    onRetry = {
                        scope.launch { load(false) }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                )
            }
            else -> {
                WeatherBody(
                    detail = detail,
                    astro = astro,
                    todayLabel = todayLabel,
                    loading = loading,
                    refreshing = refreshing,
                    loggedIn = loggedIn,
                    canManage = canManage,
                    isTablet = device.isTablet,
                    screenW = screenW,
                    hourlyView = hourlyView,
                    onHourlyViewChange = {
                        hourlyView = it
                        prefs.edit().putString("ihomy:hourly-view", it).apply()
                    },
                    hourlyRange = hourlyRange,
                    onHourlyRangeChange = {
                        hourlyRange = it
                        prefs.edit().putString("ihomy:hourly-range", it).apply()
                    },
                    openDate = openDate,
                    onOpenDateChange = { openDate = it },
                    airOpen = airOpen,
                    onAirOpenChange = { airOpen = it },
                    onRefresh = { refreshNow() },
                    onOpenBackground = {
                        onOpenAiPlayground("weather-background")
                    },
                    onOpenCredentials = { showCred = true },
                    onOpenSettings = { showSettings = true },
                    onWarningClick = { activeWarn = it },
                    onIndexClick = { activeIndex = it },
                )
            }
        }
    }

    activeWarn?.let { w ->
        WarningDialog(warning = w, onDismiss = { activeWarn = null })
    }
    activeIndex?.let { ix ->
        IndexDialog(index = ix, onDismiss = { activeIndex = null })
    }
    if (showCred) {
        WeatherCredentialDialog(
            onDismiss = { showCred = false },
            onChanged = {
                scope.launch { load(true) }
            },
        )
    }
    if (showSettings) {
        WeatherSettingsDialog(
            onDismiss = { showSettings = false },
            onChanged = {
                scope.launch { load(true) }
            },
        )
    }
}

// MARK: - 页面主体

@Composable
private fun WeatherBody(
    detail: WeatherDetail?,
    astro: SunInfo?,
    todayLabel: String,
    loading: Boolean,
    refreshing: Boolean,
    loggedIn: Boolean,
    canManage: Boolean,
    isTablet: Boolean,
    screenW: Int,
    hourlyView: String,
    onHourlyViewChange: (String) -> Unit,
    hourlyRange: String,
    onHourlyRangeChange: (String) -> Unit,
    openDate: String,
    onOpenDateChange: (String) -> Unit,
    airOpen: Boolean,
    onAirOpenChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenBackground: () -> Unit,
    onOpenCredentials: () -> Unit,
    onOpenSettings: () -> Unit,
    onWarningClick: (WeatherWarning) -> Unit,
    onIndexClick: (WeatherIndex) -> Unit,
) {
    val palette = LocalPalette.current
    val narrow = screenW <= 768
    val stackHero = screenW <= 900

    val warnings = remember(detail?.warning) {
        (detail?.warning ?: emptyList()).sortedByDescending { WARN_LEVEL_ORDER.indexOf(it.level.orEmpty()) }
    }
    val now = detail?.now
    val nowFull = detail?.nowFull
    val daily = detail?.daily ?: emptyList()
    val hourly = detail?.hourly ?: emptyList()
    val hourly72 = detail?.hourly72 ?: emptyList()
    val effRange = if (hourlyRange == "72h" && hourly72.isNotEmpty()) "72h" else "24h"
    val hourPoints = if (effRange == "72h") hourly72 else hourly
    val minutelySummary = detail?.minutely?.summary.orEmpty()
    val indices = detail?.indices ?: emptyList()
    val todayHigh = daily.firstOrNull()?.tempMax?.toString() ?: "—"
    val todayLow = daily.firstOrNull()?.tempMin?.toString() ?: "—"

    Column(modifier = Modifier.fillMaxWidth()) {
        // ── L1 现在 ──
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NowZoneHeading(
                refreshing = refreshing,
                loggedIn = loggedIn,
                canManage = canManage,
                isTablet = isTablet,
                onRefresh = onRefresh,
                onOpenBackground = onOpenBackground,
                onOpenCredentials = onOpenCredentials,
                onOpenSettings = onOpenSettings,
            )
            HeroCard(
                now = now,
                nowFull = nowFull,
                todayHigh = todayHigh,
                todayLow = todayLow,
                todayLabel = todayLabel,
                warnings = warnings,
                stacked = stackHero,
                screenW = screenW,
                onWarningClick = onWarningClick,
            )
        }

        // ── L2 未来 ──
        if (hourPoints.isNotEmpty() || daily.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ZoneLabel("未来")
                if (hourPoints.isNotEmpty()) {
                    HourlyCard(
                        points = hourPoints,
                        effRange = effRange,
                        minutelySummary = minutelySummary,
                        view = hourlyView,
                        onViewChange = onHourlyViewChange,
                        range = hourlyRange,
                        onRangeChange = onHourlyRangeChange,
                        narrow = narrow,
                    )
                }
                if (daily.isNotEmpty()) {
                    DailyCard(
                        daily = daily,
                        openDate = openDate,
                        onOpenDateChange = onOpenDateChange,
                        screenW = screenW,
                    )
                }
            }
        }

        // ── L3 空气与天空 ──
        val air = detail?.air
        if (air != null || astro != null || indices.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ZoneLabel("空气与天空")
                if (air != null) {
                    AirCard(
                        air = air,
                        airHourly = detail?.airHourly.orEmpty(),
                        airDaily = detail?.airDaily.orEmpty(),
                        open = airOpen,
                        onToggle = { onAirOpenChange(!airOpen) },
                        narrow = narrow,
                    )
                }
                if (astro != null) {
                    QuietCard {
                        QuietSectionLabel("日月与晨昏", Modifier.padding(bottom = 12.dp))
                        WeatherTerminatorMap(astro = astro, city = astro.city.orEmpty())
                    }
                }
                if (indices.isNotEmpty()) {
                    IndicesCard(indices = indices, onClick = onIndexClick)
                }
            }
        }

        if (!loading && detail == null) {
            EmptyState(
                text = "天气数据暂不可用(未配置凭证或服务异常)",
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
    }
}

@Composable
private fun ZoneLabel(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text3,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp,
    )
}

@Composable
private fun NowZoneHeading(
    refreshing: Boolean,
    loggedIn: Boolean,
    canManage: Boolean,
    isTablet: Boolean,
    onRefresh: () -> Unit,
    onOpenBackground: () -> Unit,
    onOpenCredentials: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ZoneLabel("现在")
        if (loggedIn && !isTablet && refreshing) {
            Text(text = "刷新中…", color = palette.text3, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (isTablet) {
                if (refreshing) {
                    Text(text = "刷新中…", color = palette.text3, fontSize = 13.sp)
                } else {
                    HeadingLink("刷新", onRefresh)
                }
            }
            if (loggedIn) {
                HeadingLink("天气窗背景设置", onOpenBackground)
            }
            if (canManage) {
                HeadingLink("天气设置", onOpenSettings)
                HeadingLink("天气 API 配置", onOpenCredentials)
            }
        }
    }
}

@Composable
private fun HeadingLink(text: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.brand,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .epClickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
    )
}

// MARK: - L1 实况

@Composable
private fun HeroCard(
    now: WeatherNow?,
    nowFull: WeatherNowFull?,
    todayHigh: String,
    todayLow: String,
    todayLabel: String,
    warnings: List<WeatherWarning>,
    stacked: Boolean,
    screenW: Int,
    onWarningClick: (WeatherWarning) -> Unit,
) {
    EpCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(20.dp),
    ) {
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                NowHead(
                    now = now,
                    todayHigh = todayHigh,
                    todayLow = todayLow,
                    todayLabel = todayLabel,
                    screenW = screenW,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (warnings.isNotEmpty()) {
                    WarningsBlock(warnings = warnings, stacked = true, onWarningClick = onWarningClick)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                NowHead(
                    now = now,
                    todayHigh = todayHigh,
                    todayLow = todayLow,
                    todayLabel = todayLabel,
                    screenW = screenW,
                    modifier = Modifier.weight(1f),
                )
                if (warnings.isNotEmpty()) {
                    WarningsBlock(warnings = warnings, stacked = false, onWarningClick = onWarningClick)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        MetricsGrid(nowFull = nowFull, screenW = screenW)
    }
}

@Composable
private fun NowHead(
    now: WeatherNow?,
    todayHigh: String,
    todayLow: String,
    todayLabel: String,
    screenW: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val small = screenW <= 768
    val bigSize = if (small) 44.sp else 56.sp
    Column(modifier = modifier) {
        Text(
            text = "${now?.city?.takeIf { it.isNotBlank() } ?: "—"} · $todayLabel",
            color = palette.text2,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeatherIcon(
                    code = now?.iconCode ?: "100",
                    fontSize = bigSize,
                    lineHeight = bigSize,
                    color = palette.text,
                )
                Spacer(Modifier.width(10.dp))
                Row {
                    Text(
                        text = now?.temp?.toString() ?: "—",
                        color = palette.text,
                        fontSize = bigSize,
                        lineHeight = bigSize,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        text = "°",
                        color = palette.text.copy(alpha = 0.5f),
                        fontSize = 28.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "↑ $todayHigh°",
                        color = Color(0xFFC07A4A),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "↓ $todayLow°",
                        color = Color(0xFF6A8AB0),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = now?.text.orEmpty(),
                    color = palette.text2,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun WarningsBlock(
    warnings: List<WeatherWarning>,
    stacked: Boolean,
    onWarningClick: (WeatherWarning) -> Unit,
) {
    if (warnings.isEmpty()) return
    if (warnings.size == 1) {
        val w = warnings.first()
        val chipModifier = if (stacked) {
            Modifier.fillMaxWidth()
        } else {
            Modifier.width(340.dp)
        }
        WarningChip(
            warning = w,
            modifier = chipModifier,
            onClick = { onWarningClick(w) },
        )
    } else {
        FlowRow(
            modifier = if (stacked) Modifier.fillMaxWidth() else Modifier.widthIn(max = 340.dp),
            horizontalArrangement = Arrangement.spacedBy(
                8.dp,
                if (stacked) Alignment.Start else Alignment.End,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            warnings.forEach { w ->
                val title = warnTitle(w)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .epClickable { onWarningClick(w) }
                        .semantics {
                            contentDescription = "$title · 查看预警详情"
                        },
                ) {
                    WarnSignalBadge(level = w.level, typeName = w.typeName, code = w.code, compact = false)
                }
            }
        }
    }
}

private fun warnTitle(w: WeatherWarning): String =
    listOfNotNull(
        w.typeName?.takeIf { it.isNotBlank() },
        "${w.level.orEmpty()}预警".takeIf { w.level?.isNotBlank() == true },
    ).joinToString(" ").ifBlank { "气象预警" }

@Composable
private fun WarningChip(
    warning: WeatherWarning,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val levelColor = warnLevelColor(warning.level)
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(levelColor.copy(alpha = 0x14 / 255f), shape)
            .drawBehind {
                drawRoundRect(
                    color = levelColor,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                )
            }
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        WarnSignalBadge(level = warning.level, typeName = warning.typeName, code = warning.code, compact = true)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = warnTitle(warning),
                color = levelColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${fmtDateTime(warning.startTime)} ~ ${fmtDateTime(warning.endTime)}",
                color = palette.text2,
                fontSize = 11.sp,
            )
            Text(
                text = warning.text.orEmpty(),
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WarnSignalBadge(
    level: String?,
    typeName: String?,
    compact: Boolean,
    code: String? = null,
    modifier: Modifier = Modifier,
) {
    val boxSize = if (compact) 46.dp else 58.dp
    val shape = RoundedCornerShape(if (compact) 8.dp else 9.dp)
    val ink = warnInkColor(level)
    Column(
        modifier = modifier
            .size(boxSize)
            .clip(shape)
            .background(warnLevelColor(level), shape)
            .padding(
                start = if (compact) 2.dp else 3.dp,
                top = if (compact) 4.dp else 5.dp,
                end = if (compact) 2.dp else 3.dp,
                bottom = if (compact) 3.dp else 4.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            if (compact) 1.dp else 2.dp,
            Alignment.CenterVertically,
        ),
    ) {
        WeatherGlyph(
            glyph = warnGlyph(code),
            color = ink,
            fontSize = if (compact) 20.sp else 25.sp,
            lineHeight = if (compact) 20.sp else 25.sp,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!typeName.isNullOrBlank()) {
            Text(
                text = typeName,
                color = ink,
                fontSize = if (compact) 9.sp else 10.sp,
                lineHeight = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MetricsGrid(nowFull: WeatherNowFull?, screenW: Int) {
    val items = listOf(
        "体感温度" to "${fmtNum(nowFull?.feelsLike)}°",
        "湿度" to "${nowFull?.humidity?.toString() ?: "—"}%",
        "风向风力" to "${nowFull?.windDir ?: "—"} ${nowFull?.windScale ?: "—"}级",
        "风速" to "${fmtNum(nowFull?.windSpeed)} km/h",
        "降水量" to "${fmtNum(nowFull?.precip)} mm",
        "气压" to "${fmtNum(nowFull?.pressure)} hPa",
        "能见度" to "${fmtNum(nowFull?.vis)} km",
        "云量" to "${nowFull?.cloud?.toString() ?: "—"}%",
        "露点温度" to "${fmtNum(nowFull?.dew)}°",
    )
    if (screenW <= 768) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { (label, value) ->
                        MetricCell(label = label, value = value, modifier = Modifier.weight(1f))
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = (((maxWidth - 10.dp) / 160.dp).toInt()).coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.chunked(cols).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { (label, value) ->
                            MetricCell(label = label, value = value, modifier = Modifier.weight(1f))
                        }
                        repeat(cols - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.card2, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp)
        Text(
            text = value,
            color = palette.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// MARK: - L2 逐小时

@Composable
private fun HourlyCard(
    points: List<WeatherHourly>,
    effRange: String,
    minutelySummary: String,
    view: String,
    onViewChange: (String) -> Unit,
    range: String,
    onRangeChange: (String) -> Unit,
    narrow: Boolean,
) {
    val palette = LocalPalette.current
    EpCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel("逐小时预报")
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SegToggle {
                    SegTextButton(
                        text = "24 小时",
                        active = effRange == "24h",
                        onClick = { onRangeChange("24h") },
                    )
                    SegTextButton(
                        text = "72 小时",
                        active = effRange == "72h",
                        onClick = { onRangeChange("72h") },
                    )
                }
                SegToggle {
                    SegIconButton(
                        active = view == "chart",
                        label = "折线",
                        onClick = { onViewChange("chart") },
                    ) { active ->
                        ChartGlyph(palette, active)
                    }
                    SegIconButton(
                        active = view == "cards",
                        label = "卡片",
                        onClick = { onViewChange("cards") },
                    ) { active ->
                        CardsGlyph(palette, active)
                    }
                }
            }
        }
        if (minutelySummary.isNotBlank()) {
            val bannerShape = RoundedCornerShape(8.dp)
            Text(
                text = "💧 $minutelySummary",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(bannerShape)
                    .background(palette.card2, bannerShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        if (view == "cards") {
            HourlyCardsRow(points = points, effRange = effRange)
        } else {
            HourlyTempChart(
                items = points,
                effRange = if (effRange == "72h") 72 else 24,
            )
        }
    }
}

@Composable
private fun SegToggle(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val bg = if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF3A2E22).copy(alpha = 0.06f)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun SegTextButton(
    text: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(shape)
            .background(if (active) palette.leafWash else Color.Transparent, shape)
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> palette.text3
                active -> palette.leafInk
                else -> palette.text2
            },
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun SegIconButton(
    active: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: @Composable (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .background(if (active) palette.leafWash else Color.Transparent, shape)
            .epClickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        icon(active)
    }
}

@Composable
private fun ChartGlyph(palette: Palette, active: Boolean) {
    val tint = if (active) palette.leafInk else palette.text2
    Canvas(modifier = Modifier.size(15.dp)) {
        val k = size.minDimension / 20f
        withTransform({ scale(k, k, pivot = Offset.Zero) }) {
            val path = Path().apply {
                moveTo(2f, 14.5f)
                lineTo(6.2f, 8f)
                lineTo(9.8f, 11f)
                lineTo(14.4f, 4f)
                lineTo(18f, 8.5f)
            }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun CardsGlyph(palette: Palette, active: Boolean) {
    val tint = if (active) palette.leafInk else palette.text2
    Canvas(modifier = Modifier.size(15.dp)) {
        val k = size.minDimension / 20f
        withTransform({ scale(k, k, pivot = Offset.Zero) }) {
            val corners = arrayOf(
                Offset(2.6f, 2.6f),
                Offset(11.2f, 2.6f),
                Offset(2.6f, 11.8f),
                Offset(11.2f, 11.8f),
            )
            corners.forEach { topLeft ->
                drawRoundRect(
                    color = tint,
                    topLeft = topLeft,
                    size = Size(6.2f, 5.6f),
                    cornerRadius = CornerRadius(1.3f),
                    style = Stroke(width = 1.6f),
                )
            }
        }
    }
}

@Composable
private fun HourlyCardsRow(points: List<WeatherHourly>, effRange: String) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var prevDate = ""
        points.forEachIndexed { index, h ->
            val date = h.fxTime?.take(10).orEmpty()
            if (effRange == "72h" && (index == 0 || (date.isNotEmpty() && date != prevDate))) {
                Column(
                    modifier = Modifier
                        .height(128.dp)
                        .drawBehind {
                            val x = 6.dp.toPx()
                            drawLine(
                                color = palette.border,
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                    floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                                ),
                            )
                        }
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = fmtMD(h.fxTime),
                        color = palette.text2,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            prevDate = date
            HourCard(hour = h, shape = shape)
        }
    }
}

@Composable
private fun HourCard(hour: WeatherHourly, shape: RoundedCornerShape) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier
            .widthIn(min = 76.dp)
            .clip(shape)
            .background(palette.card2, shape)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = fmtHour(hour.fxTime),
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        WeatherIcon(
            code = hour.icon ?: "100",
            fontSize = 26.sp,
            lineHeight = 26.sp,
            color = palette.text,
        )
        Text(
            text = "${hour.temp?.toString() ?: "—"}°",
            color = palette.text,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = hour.text.orEmpty(),
            color = palette.text2,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if ((hour.pop ?: 0) > 0) {
            Text(
                text = "💧 ${hour.pop}%",
                color = Color(0xFF6A8AB0),
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Text(
            text = "${hour.windDir.orEmpty()} ${hour.windScale.orEmpty()}级".trim(),
            color = palette.text2,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// MARK: - L2 10 天预报

@Composable
private fun DailyCard(
    daily: List<WeatherDaily>,
    openDate: String,
    onOpenDateChange: (String) -> Unit,
    screenW: Int,
) {
    val palette = LocalPalette.current
    val validMin = daily.mapNotNull { it.tempMin }.minOrNull()
    val validMax = daily.mapNotNull { it.tempMax }.maxOrNull()
    val globalMin = (validMin ?: 0).toDouble()
    val rawMax = (validMax ?: (globalMin.toInt() + 1)).toDouble()
    val globalMax = if (rawMax <= globalMin) globalMin + 1.0 else rawMax
    val span = globalMax - globalMin

    EpCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("10 天预报", Modifier.padding(bottom = 16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            daily.forEach { row ->
                val key = row.fxDate.orEmpty()
                val open = key.isNotEmpty() && openDate == key
                val shape = RoundedCornerShape(10.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (open) palette.card2 else Color.Transparent, shape),
                ) {
                    DailyRow(
                        row = row,
                        open = open,
                        globalMin = globalMin,
                        span = span,
                        screenW = screenW,
                        onClick = {
                            if (key.isNotEmpty()) {
                                onOpenDateChange(if (open) "" else key)
                            }
                        },
                    )
                    if (open) {
                        DailyDetail(row = row, screenW = screenW)
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyRow(
    row: WeatherDaily,
    open: Boolean,
    globalMin: Double,
    span: Double,
    screenW: Int,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val narrow = screenW <= 640
    val extraNarrow = screenW <= 400
    val dateW = when {
        extraNarrow -> 62.dp
        narrow -> 68.dp
        else -> 88.dp
    }
    val gap = when {
        extraNarrow -> 5.dp
        narrow -> 6.dp
        else -> 8.dp
    }
    val hPad = if (narrow) 4.dp else 8.dp
    val chevW = when {
        extraNarrow -> 10.dp
        narrow -> 12.dp
        else -> 16.dp
    }
    val dateFs = if (narrow) 12.5.sp else 13.sp
    val tempFs = if (narrow) 12.5.sp else 13.sp
    val chevRotate by animateFloatAsState(
        targetValue = if (open) -90f else 90f,
        animationSpec = tween(180),
        label = "dayChevronRotate",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val tempFixed: Dp? = when {
            extraNarrow -> 72.dp
            narrow -> maxOf(112.dp, maxWidth * 0.4f)
            else -> null
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .clip(RoundedCornerShape(10.dp))
                .epClickable(onClick = onClick)
                .padding(horizontal = hPad, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            Row(
                modifier = Modifier.width(dateW),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = fmtMD(row.fxDate),
                    color = palette.text,
                    fontSize = dateFs,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = fmtWeekday(row.fxDate),
                    color = palette.text2,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            if (narrow) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    DayWxLine(
                        label = "白天",
                        icon = row.iconDay,
                        text = row.textDay,
                        start = true,
                        hideLabel = extraNarrow,
                    )
                    DayWxLine(
                        label = "夜间",
                        icon = row.iconNight,
                        text = row.textNight,
                        start = true,
                        hideLabel = extraNarrow,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DayWxLine(
                        label = "白天",
                        icon = row.iconDay,
                        text = row.textDay,
                        start = false,
                        hideLabel = false,
                        modifier = Modifier.weight(1f),
                    )
                    DayWxLine(
                        label = "夜间",
                        icon = row.iconNight,
                        text = row.textNight,
                        start = false,
                        hideLabel = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            TempRange(
                row = row,
                globalMin = globalMin,
                span = span,
                narrow = narrow,
                extraNarrow = extraNarrow,
                tempFs = tempFs,
                fixedWidth = tempFixed,
                modifier = if (tempFixed == null) Modifier.weight(1f) else Modifier,
            )
            Box(
                modifier = Modifier.width(chevW),
                contentAlignment = Alignment.Center,
            ) {
                EpGlyphIcon(
                    glyph = EpGlyph.ArrowRight,
                    tint = palette.text2,
                    modifier = Modifier.rotate(chevRotate),
                    size = 12.dp,
                )
            }
        }
    }
}

@Composable
private fun DayWxLine(
    label: String,
    icon: String?,
    text: String?,
    start: Boolean,
    hideLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            if (start) 4.dp else 5.dp,
            if (start) Alignment.Start else Alignment.CenterHorizontally,
        ),
    ) {
        if (!hideLabel) {
            Text(text = label, color = palette.text2, fontSize = 11.sp, maxLines = 1)
        }
        WeatherIcon(
            code = icon ?: "100",
            fontSize = 18.sp,
            lineHeight = 18.sp,
            color = palette.text,
        )
        Text(
            text = text.orEmpty(),
            color = palette.text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (start) Modifier.weight(1f, fill = false) else Modifier,
        )
    }
}

@Composable
private fun TempRange(
    row: WeatherDaily,
    globalMin: Double,
    span: Double,
    narrow: Boolean,
    extraNarrow: Boolean,
    tempFs: androidx.compose.ui.unit.TextUnit,
    fixedWidth: Dp?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val lo = row.tempMin
    val hi = row.tempMax
    val base = if (fixedWidth != null) modifier.width(fixedWidth) else modifier
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp, Alignment.End),
    ) {
        Text(
            text = "${fmtNum(lo)}°",
            color = palette.text2,
            fontSize = tempFs,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = if (narrow) 22.dp else 27.dp),
        )
        if (!extraNarrow) {
            TempBar(
                lo = lo,
                hi = hi,
                globalMin = globalMin,
                span = span,
                modifier = Modifier
                    .weight(1f)
                    .height(12.dp)
                    .widthIn(min = if (narrow) 34.dp else 46.dp),
            )
        }
        Text(
            text = "${fmtNum(hi)}°",
            color = palette.text,
            fontSize = tempFs,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.widthIn(min = if (narrow) 22.dp else 27.dp),
        )
    }
}

@Composable
private fun TempBar(
    lo: Int?,
    hi: Int?,
    globalMin: Double,
    span: Double,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val trackColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFF3A2E22).copy(alpha = 0.10f)
    val dotColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.55f) else Color(0xFF3A2E22).copy(alpha = 0.55f)
    val low = (lo ?: 0).toDouble()
    val high = (hi ?: 0).toDouble()
    val startF = ((low - globalMin) / span).coerceIn(0.0, 1.0).toFloat()
    val endF = ((high - globalMin) / span).coerceIn(0.0, 1.0).toFloat()
    val fillStart = minOf(startF, endF)
    val fillEnd = maxOf(startF, endF)
    val fillWidthF = max(fillEnd - fillStart, 0.02f).coerceAtMost(1f - fillStart)
    val avgF = ((((low + high) / 2.0) - globalMin) / span).coerceIn(0.0, 1.0).toFloat()
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val trackH = 8.dp.toPx()
        val top = (size.height - trackH) / 2f
        val radius = CornerRadius(trackH / 2f, trackH / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, top),
            size = Size(size.width, trackH),
            cornerRadius = radius,
        )
        val x = fillStart * size.width
        val w = fillWidthF * size.width
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(tempColor(low), tempColor(high)),
                startX = x,
                endX = x + w,
            ),
            topLeft = Offset(x, top),
            size = Size(w, trackH),
            cornerRadius = radius,
        )
        drawCircle(
            color = dotColor,
            radius = 2.5.dp.toPx(),
            center = Offset((avgF * size.width).coerceIn(0f, size.width), size.height / 2f),
        )
    }
}

private data class DetailItem(
    val label: String,
    val value: String,
    val icon: String? = null,
)

@Composable
private fun DailyDetail(row: WeatherDaily, screenW: Int) {
    val palette = LocalPalette.current
    val narrow = screenW <= 640
    val items = listOf(
        DetailItem(
            label = "夜间天气",
            value = row.textNight.orEmpty(),
            icon = row.iconNight ?: "150",
        ),
        DetailItem(label = "降水概率", value = "${row.pop?.toString() ?: "—"}%"),
        DetailItem(label = "降水量", value = "${fmtNum(row.precip ?: 0.0)} mm"),
        DetailItem(label = "湿度", value = "${row.humidity?.toString() ?: "—"}%"),
        DetailItem(
            label = "风向风力",
            value = "${row.windDirDay ?: "—"} ${row.windScaleDay ?: "—"}级",
        ),
        DetailItem(label = "紫外线", value = row.uvIndex ?: "—"),
        DetailItem(
            label = "日出 / 日落",
            value = "☀ ${fmtHour(row.sunrise)} / 🌙 ${fmtHour(row.sunset)}",
        ),
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (narrow) 0.dp else 8.dp, end = if (narrow) 0.dp else 8.dp, bottom = 8.dp),
    ) {
        val innerW = maxWidth.value - 28f
        val cols = maxOf(1, ((innerW + 16f) / 156f).toInt())
        val shape = RoundedCornerShape(10.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.card2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    rowItems.forEach { item ->
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(text = item.label, color = palette.text2, fontSize = 11.sp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (item.icon != null) {
                                    WeatherIcon(
                                        code = item.icon,
                                        fontSize = 15.sp,
                                        lineHeight = 15.sp,
                                        color = palette.text,
                                    )
                                }
                                Text(
                                    text = item.value,
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// MARK: - L3 空气质量

@Composable
private fun AirCard(
    air: WeatherAir,
    airHourly: List<WeatherAirHour>,
    airDaily: List<WeatherAirDay>,
    open: Boolean,
    onToggle: () -> Unit,
    narrow: Boolean,
) {
    val palette = LocalPalette.current
    val moreRotate by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = tween(200),
        label = "airMoreRotate",
    )
    QuietCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuietSectionLabel("空气质量")
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable(onClick = onToggle)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (open) "收起空气质量详情" else "展开空气质量详情",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
                Text(
                    text = "▾",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.rotate(moreRotate),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = air.aqi ?: "—",
                    color = palette.text,
                    fontSize = 34.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = air.category.orEmpty(),
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!air.primary.isNullOrBlank()) {
                    Text(
                        text = "首要污染物: ${air.primary}",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
                AirItem(label = "PM2.5", value = air.pm2p5)
            }
            if (!air.adviceGeneral.isNullOrBlank()) {
                HealthAdviceBox(label = "健康提示", text = air.adviceGeneral)
            }
            if (open) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AirItem(label = "PM10", value = air.pm10)
                        AirItem(label = "NO₂", value = air.no2)
                        AirItem(label = "SO₂", value = air.so2)
                        AirItem(label = "O₃", value = air.o3)
                        AirItem(label = "CO", value = air.co)
                    }
                    if (!air.adviceSensitive.isNullOrBlank()) {
                        HealthAdviceBox(label = "敏感人群", text = air.adviceSensitive)
                    }
                    AirTrendChart(hours = airHourly)
                    if (airDaily.isNotEmpty()) {
                        AirDailyBlock(days = airDaily, narrow = narrow)
                    }
                }
            }
        }
    }
}

@Composable
private fun AirItem(label: String, value: String?) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(palette.card2, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp)
        Spacer(Modifier.width(4.dp))
        Text(
            text = value ?: "—",
            color = palette.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun HealthAdviceBox(label: String, text: String) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val content = buildAnnotatedString {
        withStyle(
            androidx.compose.ui.text.SpanStyle(
                color = palette.text,
                fontWeight = FontWeight.SemiBold,
            ),
        ) {
            append(label)
        }
        append("  ")
        withStyle(androidx.compose.ui.text.SpanStyle(color = palette.text2)) {
            append(text)
        }
    }
    Text(
        text = content,
        color = palette.text2,
        fontSize = 12.sp,
        lineHeight = 20.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF6B9B6B).copy(alpha = 0.08f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun AirDailyBlock(days: List<WeatherAirDay>, narrow: Boolean) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "未来 3 天", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (narrow) {
                1
            } else {
                minOf(days.size, maxOf(1, (((maxWidth + 10.dp) / 160.dp).toInt())))
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                days.chunked(cols).forEach { rowDays ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowDays.forEach { d -> AirDayItem(day = d, modifier = Modifier.weight(1f)) }
                        repeat(cols - rowDays.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AirDayItem(day: WeatherAirDay, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val color = aqiColor(day.level)
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(palette.card2, shape)
            .drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                )
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = fmtMD(day.fxDate), color = palette.text2, fontSize = 12.sp)
        Text(
            text = day.aqi ?: "—",
            color = color,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        val chipShape = RoundedCornerShape(6.dp)
        Text(
            text = day.category.orEmpty(),
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(chipShape)
                .background(color.copy(alpha = 0.133f), chipShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        if (!day.primary.isNullOrBlank()) {
            Spacer(Modifier.weight(1f))
            Text(text = day.primary, color = palette.text2, fontSize = 12.sp, maxLines = 1)
        }
    }
}

// MARK: - L3 生活指数

@Composable
private fun IndicesCard(indices: List<WeatherIndex>, onClick: (WeatherIndex) -> Unit) {
    QuietCard {
        QuietSectionLabel("生活指数", Modifier.padding(bottom = 12.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = maxOf(1, (((maxWidth + 10.dp) / 270.dp).toInt()))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                indices.chunked(cols).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { ix ->
                            IndexCell(index = ix, modifier = Modifier.weight(1f), onClick = { onClick(ix) })
                        }
                        repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun IndexCell(index: WeatherIndex, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.card2, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = index.name.orEmpty(),
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (!index.category.isNullOrBlank()) {
                Text(
                    text = index.category,
                    color = indexCatColor(index.category, palette),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            text = index.text.orEmpty(),
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 19.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun indexCatColor(category: String?, palette: Palette): Color {
    return when (indexCatTone(category)) {
        "good" -> palette.green
        "fair" -> if (palette.isDark) Color(0xFFB3A866) else Color(0xFF9A8F55)
        "poor" -> if (palette.isDark) Color(0xFFC98363) else Color(0xFFB06A45)
        "bad" -> palette.accent
        else -> palette.brand
    }
}

// MARK: - 安静块

@Composable
private fun QuietCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        content()
    }
}

@Composable
private fun QuietSectionLabel(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .drawBehind {
                drawRect(
                    color = palette.leaf,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height),
                )
            }
            .padding(start = 13.dp),
    )
}

// MARK: - 预警 / 指数详情弹窗

@Composable
private fun WarningDialog(warning: WeatherWarning, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    EpDialog(
        title = warning.typeName.orEmpty().ifBlank { "气象预警" },
        onDismiss = onDismiss,
        width = 640.dp,
        footer = {
            EpButton(
                text = "关闭",
                onClick = onDismiss,
                kind = EpButtonKind.Default,
                dialog = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WarnSignalBadge(level = warning.level, typeName = warning.typeName, code = warning.code, compact = true)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = warnTitle(warning),
                        color = warnLevelColor(warning.level),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${fmtDateTime(warning.startTime)} ~ ${fmtDateTime(warning.endTime)}",
                        color = palette.text2,
                        fontSize = 11.sp,
                    )
                    if (!warning.senderName.isNullOrBlank()) {
                        Text(text = warning.senderName, color = palette.text2, fontSize = 12.sp)
                    }
                }
            }
            if (!warning.text.isNullOrBlank()) {
                Text(
                    text = warning.text,
                    color = palette.text,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
            if (!warning.instruction.isNullOrBlank()) {
                val shape = RoundedCornerShape(8.dp)
                Text(
                    text = "防御指南：${warning.instruction}",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(palette.brand.copy(alpha = 0.08f), shape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun IndexDialog(index: WeatherIndex, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    EpDialog(
        title = index.name.orEmpty().ifBlank { "生活指数" },
        onDismiss = onDismiss,
        width = 560.dp,
        footer = {
            EpButton(
                text = "关闭",
                onClick = onDismiss,
                kind = EpButtonKind.Default,
                dialog = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!index.category.isNullOrBlank()) {
                Text(
                    text = index.category,
                    color = indexCatColor(index.category, palette),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = index.text.orEmpty(),
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

// MARK: - 天气地区与预警推送设置

@Composable
private fun WeatherSettingsDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var city by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf<Double?>(null) }
    var lng by remember { mutableStateOf<Double?>(null) }
    var keyword by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var savingRegion by remember { mutableStateOf(false) }
    var alertPush by remember { mutableStateOf(true) }
    var savingPush by remember { mutableStateOf(false) }
    var prefsError by remember { mutableStateOf<String?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun loadPrefs() {
        prefsError = null
        val familyResult = safeCall { env.api.get<JsonElement>("/family") }
        familyResult.onSuccess { el ->
            val obj = el as? JsonObject
            if (obj != null) {
                fun field(key: String): String? {
                    val v = obj[key] as? JsonPrimitive ?: return null
                    val c = v.contentOrNull
                    return c?.takeIf { it.isNotBlank() && it != "null" }
                }
                city = field("weatherCity").orEmpty()
                lat = field("weatherLat")?.toDoubleOrNull()
                lng = field("weatherLng")?.toDoubleOrNull()
            }
        }.onFailure {
            prefsError = (it as? ApiError)?.userMessage ?: "家庭信息加载失败"
        }
        val pushResult = safeCall { env.api.get<JsonElement>("/family/weather-alert-push") }
        pushResult.onSuccess { el ->
            val v = (el as? JsonObject)?.get("enabled")
            alertPush = when (v) {
                null, JsonNull -> true
                is JsonPrimitive -> v.booleanOrNull ?: (v.contentOrNull != "false" && v.contentOrNull != "0")
                else -> true
            }
        }
    }

    LaunchedEffect(Unit) { loadPrefs() }

    fun searchLocations() {
        val q = keyword.trim()
        if (q.isEmpty()) {
            results = emptyList()
            searchError = null
            return
        }
        if (searching) return
        searching = true
        searchError = null
        scope.launch {
            val r = safeCall { env.api.get<List<WeatherLocation>>("/public/weather/locations", mapOf("keyword" to q)) }
            searching = false
            r.onSuccess {
                results = it
                if (it.isEmpty()) searchError = "未找到匹配城市"
            }.onFailure {
                results = emptyList()
                searchError = (it as? ApiError)?.userMessage ?: "搜索失败"
            }
        }
    }

    fun persistRegion(nextCity: String?, nextLat: Double?, nextLng: Double?) {
        if (savingRegion) return
        savingRegion = true
        scope.launch {
            val body = buildJsonObject {
                val cityValue: JsonElement = nextCity?.let { JsonPrimitive(it) } ?: JsonNull
                val latValue: JsonElement = nextLat?.let { JsonPrimitive(it) } ?: JsonNull
                val lngValue: JsonElement = nextLng?.let { JsonPrimitive(it) } ?: JsonNull
                put("weatherCity", cityValue)
                put("weatherLat", latValue)
                put("weatherLng", lngValue)
            }
            val r = safeCall { env.api.put<Unit, JsonObject>("/family", body) }
            savingRegion = false
            r.onSuccess {
                city = nextCity.orEmpty()
                lat = nextLat
                lng = nextLng
                keyword = ""
                results = emptyList()
                searchError = null
                toast("天气地区已更新")
                onChanged()
            }.onFailure {
                toast((it as? ApiError)?.userMessage ?: "地区保存失败")
            }
        }
    }

    fun setAlertPush(next: Boolean) {
        if (savingPush) return
        val prev = alertPush
        alertPush = next
        savingPush = true
        scope.launch {
            val r = safeCall { env.api.put<Unit>("/family/weather-alert-push?enabled=$next") }
            savingPush = false
            if (r.isFailure) {
                alertPush = prev
                toast((r.exceptionOrNull() as? ApiError)?.userMessage ?: "预警推送设置失败")
            }
        }
    }

    val resultShape = RoundedCornerShape(8.dp)
    EpDialog(
        title = "天气设置",
        onDismiss = onDismiss,
        width = 560.dp,
        footer = {
            EpButton(
                text = "关闭",
                onClick = onDismiss,
                kind = EpButtonKind.Default,
                dialog = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "天气地区与预警", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            EpField("天气地区") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpInput(
                            value = keyword,
                            onValueChange = {
                                keyword = it
                                if (it.isBlank()) {
                                    results = emptyList()
                                    searchError = null
                                }
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = "搜索城市名(如:济南)",
                            clearable = true,
                            imeAction = ImeAction.Search,
                            onSubmit = { searchLocations() },
                        )
                        EpButton(
                            text = "搜索",
                            onClick = { searchLocations() },
                            loading = searching,
                            dialog = true,
                        )
                    }
                    when {
                        searching -> Text(text = "搜索中…", color = palette.text3, fontSize = 12.sp)
                        searchError != null -> Text(
                            text = searchError.orEmpty(),
                            color = palette.danger,
                            fontSize = 12.sp,
                        )
                        results.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            results.forEach { loc ->
                                val label = listOfNotNull(
                                    loc.name?.takeIf { it.isNotBlank() },
                                    loc.adm1?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Text(
                                    text = label,
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(resultShape)
                                        .background(palette.card2, resultShape)
                                        .border(1.dp, palette.border, resultShape)
                                        .epClickable(enabled = !savingRegion) {
                                            persistRegion(loc.name.orEmpty(), loc.lat, loc.lng)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                    val hasCity = city.isNotBlank() || lat != null || lng != null
                    if (hasCity) {
                        EpButton(
                            text = "使用 IP 定位",
                            onClick = { persistRegion(null, null, null) },
                            loading = savingRegion,
                            dialog = true,
                            kind = EpButtonKind.Default,
                        )
                    }
                    Text(
                        text = "当前地区: ${city.ifBlank { "IP 自动定位" }} · 选择城市后自动保存并生效",
                        color = palette.text2,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                    if (prefsError != null) {
                        Text(
                            text = prefsError.orEmpty(),
                            color = palette.danger,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            Text(text = "气象预警推送", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IhomySwitch(
                    checked = alertPush,
                    onCheckedChange = { setAlertPush(it) },
                    enabled = !savingPush,
                )
                Text(
                    text = "推送到通知铃铛",
                    color = palette.text,
                    fontSize = 13.sp,
                    modifier = Modifier.epClickable(enabled = !savingPush) { setAlertPush(!alertPush) },
                )
            }
            Text(
                text = "当地发布气象预警时通知全家人（可能延迟半小时左右）",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

// MARK: - 天气 API 凭证管理

@Composable
private fun WeatherCredentialDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var creds by remember { mutableStateOf<List<WeatherCredentialView>>(emptyList()) }
    var listing by remember { mutableStateOf(true) }
    var listError by remember { mutableStateOf<String?>(null) }
    var formOpen by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(WeatherCredentialForm()) }
    var saving by remember { mutableStateOf(false) }
    var confirmEnable by remember { mutableStateOf<WeatherCredentialView?>(null) }
    var confirmDelete by remember { mutableStateOf<WeatherCredentialView?>(null) }
    var confirmBusy by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun loadCreds() {
        listing = true
        listError = null
        val result = safeCall { env.api.get<List<WeatherCredentialView>>("/weather/credentials") }
        result.onSuccess { creds = it }
        result.onFailure {
            listError = (it as? ApiError)?.userMessage ?: "加载失败"
        }
        listing = false
    }

    LaunchedEffect(Unit) { loadCreds() }

    fun openCreate() {
        form = WeatherCredentialForm(env = "prod", provider = "QWEATHER")
        formOpen = true
    }

    fun openEdit(row: WeatherCredentialView) {
        form = WeatherCredentialForm(
            id = row.id,
            name = row.name.orEmpty(),
            env = row.env ?: "prod",
            provider = row.provider ?: "QWEATHER",
            apiHost = row.apiHost.orEmpty(),
            projectId = row.projectId.orEmpty(),
            keyId = row.keyId.orEmpty(),
            privateKey = "",
            publicKey = "",
            apiKey = "",
            remark = row.remark.orEmpty(),
            privateKeySet = row.privateKeySet,
            publicKeySet = row.publicKeySet,
            apiKeySet = row.apiKeySet,
        )
        formOpen = true
    }

    fun submit() {
        if (saving) return
        val f = form
        val isQ = f.isQWeather
        val missingBase = f.name.isBlank() || f.env.isBlank() || (isQ && (f.apiHost.isBlank() || f.projectId.isBlank() || f.keyId.isBlank()))
        if (missingBase) {
            toast("请填写凭证名称/环境,和风天气还需 API Host/项目 ID/凭证 ID")
            return
        }
        if (!isQ && f.apiKey.isBlank() && !f.apiKeySet) {
            toast("该天气源需要填写 API Key")
            return
        }
        val data = mutableMapOf(
            "name" to f.name.trim(),
            "env" to f.env,
            "provider" to f.provider,
            "remark" to f.remark.trim(),
        )
        if (isQ) {
            data["apiHost"] = f.apiHost.trim()
            data["projectId"] = f.projectId.trim()
            data["keyId"] = f.keyId.trim()
            if (f.privateKey.isNotBlank()) data["privateKey"] = f.privateKey
            if (f.publicKey.isNotBlank()) data["publicKey"] = f.publicKey
        } else if (f.apiKey.isNotBlank()) {
            data["apiKey"] = f.apiKey
        }
        saving = true
        scope.launch {
            val result = safeCall {
                val id = f.id
                if (id != null) {
                    env.api.put<Unit, Map<String, String>>("/weather/credentials/$id", data)
                } else {
                    env.api.post<Long, Map<String, String>>("/weather/credentials", data)
                }
                Unit
            }
            saving = false
            result.onSuccess {
                toast("已保存")
                formOpen = false
                scope.launch {
                    loadCreds()
                    onChanged()
                }
            }.onFailure {
                toast((it as? ApiError)?.userMessage ?: "保存失败")
            }
        }
    }

    fun enable(row: WeatherCredentialView) {
        if (confirmBusy) return
        confirmBusy = true
        scope.launch {
            val result = safeCall { env.api.put<Unit>("/weather/credentials/${row.id}/enable") }
            confirmBusy = false
            if (result.isSuccess) {
                confirmEnable = null
                toast("已保存")
                loadCreds()
                onChanged()
            } else {
                toast((result.exceptionOrNull() as? ApiError)?.userMessage ?: "操作失败")
            }
        }
    }

    fun delete(row: WeatherCredentialView) {
        if (confirmBusy) return
        confirmBusy = true
        scope.launch {
            val result = safeCall { env.api.delete<Unit>("/weather/credentials/${row.id}") }
            confirmBusy = false
            if (result.isSuccess) {
                confirmDelete = null
                toast("已删除")
                loadCreds()
                onChanged()
            } else {
                toast((result.exceptionOrNull() as? ApiError)?.userMessage ?: "操作失败")
            }
        }
    }

    if (formOpen) {
        CredentialFormDialog(
            form = form,
            onFormChange = { form = it },
            saving = saving,
            onDismiss = { if (!saving) formOpen = false },
            onSubmit = { submit() },
        )
    } else {
        EpDialog(
            title = "天气 API 配置",
            onDismiss = onDismiss,
            width = 680.dp,
            footer = {
                EpButton(
                    text = "关闭",
                    onClick = onDismiss,
                    kind = EpButtonKind.Default,
                    dialog = true,
                )
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "可添加多条，只有默认那条生效；密钥保存后不再显示。",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                EpButton(
                    text = "新增凭证",
                    onClick = { openCreate() },
                    kind = EpButtonKind.Primary,
                    plain = true,
                )
                when {
                    listing && creds.isEmpty() -> {
                        LoadingState(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
                    }
                    listError != null && creds.isEmpty() -> {
                        ErrorState(
                            message = listError.orEmpty(),
                            onRetry = {
                                scope.launch { loadCreds() }
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                    }
                    creds.isEmpty() -> {
                        EmptyState(
                            text = "暂无凭证,点击「新增凭证」添加",
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        )
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            creds.forEach { row ->
                                CredentialRow(
                                    row = row,
                                    onEnable = { confirmEnable = row },
                                    onEdit = { openEdit(row) },
                                    onDelete = { confirmDelete = row },
                                )
                            }
                        }
                    }
                }
                if (listError != null && creds.isNotEmpty()) {
                    Text(text = listError.orEmpty(), color = palette.danger, fontSize = 12.sp)
                }
            }
        }
    }

    confirmEnable?.let { row ->
        EpConfirmDialog(
            title = "设为默认",
            message = "设为默认后,其他凭证将自动变为备用,确定?",
            onDismiss = { if (!confirmBusy) confirmEnable = null },
            onConfirm = { enable(row) },
            busy = confirmBusy,
        )
    }
    confirmDelete?.let { row ->
        EpConfirmDialog(
            title = "删除",
            message = "确定删除该凭证?删除后不可恢复。",
            onDismiss = { if (!confirmBusy) confirmDelete = null },
            onConfirm = { delete(row) },
            busy = confirmBusy,
        )
    }
}

@Composable
private fun CredentialRow(
    row: WeatherCredentialView,
    onEnable: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card2, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = row.name.orEmpty(),
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (row.status == 1) {
            EpTag(text = "默认", kind = EpTagKind.Success)
        }
        if (row.status != 1) {
            Text(
                text = "设为默认",
                color = palette.brand,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable(onClick = onEnable)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .epClickable(onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) {
            EpGlyphIcon(EpGlyph.Edit, palette.text2, size = 18.dp)
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .epClickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            EpGlyphIcon(EpGlyph.Delete, palette.danger, size = 18.dp)
        }
    }
}

@Composable
private fun CredentialFormDialog(
    form: WeatherCredentialForm,
    onFormChange: (WeatherCredentialForm) -> Unit,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = LocalPalette.current
    val isQ = form.isQWeather
    EpDialog(
        title = if (form.id != null) "编辑" else "新增凭证",
        onDismiss = { if (!saving) onDismiss() },
        width = 560.dp,
        footer = {
            EpButton(
                text = "取消",
                onClick = onDismiss,
                kind = EpButtonKind.Default,
                dialog = true,
                enabled = !saving,
            )
            EpButton(
                text = "确定",
                onClick = onSubmit,
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
            )
        },
    ) {
        EpField("凭证名称") {
            EpInput(
                value = form.name,
                onValueChange = { onFormChange(form.copy(name = it)) },
                placeholder = "如:Windows 测试 / Linux 生产",
            )
        }
        EpField("环境") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    text = "test",
                    selected = form.env == "test",
                    onClick = { onFormChange(form.copy(env = "test")) },
                )
                ChoiceChip(
                    text = "prod",
                    selected = form.env == "prod",
                    onClick = { onFormChange(form.copy(env = "prod")) },
                )
            }
        }
        EpField("天气源") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "QWEATHER" to "和风天气",
                    "OPENWEATHER" to "OpenWeather",
                    "AMAP" to "高德地图",
                ).forEach { (value, label) ->
                    ChoiceChip(
                        text = label,
                        selected = form.provider == value,
                        onClick = { onFormChange(form.copy(provider = value)) },
                    )
                }
            }
        }
        if (isQ) {
            EpField("API Host") {
                EpInput(
                    value = form.apiHost,
                    onValueChange = { onFormChange(form.copy(apiHost = it)) },
                    placeholder = "如:xxx.qweatherapi.com",
                )
            }
            EpField("项目 ID") {
                EpInput(
                    value = form.projectId,
                    onValueChange = { onFormChange(form.copy(projectId = it)) },
                    placeholder = "和风控制台的项目 ID(JWT sub)",
                )
            }
            EpField("凭证 ID") {
                EpInput(
                    value = form.keyId,
                    onValueChange = { onFormChange(form.copy(keyId = it)) },
                    placeholder = "和风控制台的凭证 ID(JWT kid)",
                )
            }
            EpField("私钥") {
                EpInput(
                    value = form.privateKey,
                    onValueChange = { onFormChange(form.copy(privateKey = it)) },
                    placeholder = if (form.privateKeySet) {
                        "留空保留原私钥"
                    } else {
                        "Ed25519 私钥 PEM(-----BEGIN PRIVATE KEY-----)"
                    },
                    singleLine = false,
                    minHeight = 96.dp,
                    monospace = true,
                )
            }
            EpField("公钥(可选)") {
                EpInput(
                    value = form.publicKey,
                    onValueChange = { onFormChange(form.copy(publicKey = it)) },
                    placeholder = if (form.publicKeySet) {
                        "留空保留原公钥"
                    } else {
                        "Ed25519 公钥 PEM,仅作对照"
                    },
                    singleLine = false,
                    minHeight = 76.dp,
                    monospace = true,
                )
            }
        } else {
            EpField("API Key") {
                EpInput(
                    value = form.apiKey,
                    onValueChange = { onFormChange(form.copy(apiKey = it)) },
                    placeholder = if (form.apiKeySet) {
                        "留空保留原 API Key"
                    } else {
                        "该天气源的 API Key"
                    },
                    password = true,
                )
            }
        }
        EpField("备注") {
            EpInput(
                value = form.remark,
                onValueChange = { onFormChange(form.copy(remark = it)) },
                placeholder = "可选",
            )
        }
        if (form.privateKeySet || form.publicKeySet || form.apiKeySet) {
            Text(
                text = "已填写的密钥不会回显，留空即保留原值。",
                color = palette.text3,
                fontSize = 12.sp,
            )
        }
    }
}
