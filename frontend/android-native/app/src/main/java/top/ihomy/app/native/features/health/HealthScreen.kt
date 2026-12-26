@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.health

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

private const val CARD_PREF_LOCAL = "ihomy:health:report:v1"
private const val CARD_PREF_SERVER = "health.report.v1"
private const val PREF_NAME = "ihomy_health"

private val TABS = listOf("report", "sleep", "vitals", "activity", "body")
private val PANES = listOf("vitals", "activity", "body")
private val PANE_GROUP = mapOf("vitals" to "VITAL", "activity" to "ACTIVITY", "body" to "BODY")

private data class SeriesData(
    val labels: List<String>,
    val values: List<Double?>,
    val points: List<ChartBand?> = emptyList(),
)

private val EMPTY_SERIES = SeriesData(emptyList(), emptyList(), emptyList())

private fun buildStatsSeries(rows: List<HealthSleepBucket>, range: DayRange, bucket: String): SeriesData {
    if (bucket == "DAY") {
        val map = rows.associate { (it.date ?: "") to it.totalMin?.toDouble() }
        val labels = mutableListOf<String>()
        val values = mutableListOf<Double?>()
        for (key in dateGrid(range.from, range.to)) {
            labels.add(dayLabel(key))
            values.add(map[key])
        }
        return SeriesData(labels, values)
    }
    val map = rows.associate { (it.month ?: "") to it.avgMin?.toDouble() }
    val labels = mutableListOf<String>()
    val values = mutableListOf<Double?>()
    val start = runCatching { LocalDate.parse(range.from.take(10)) }.getOrNull() ?: return SeriesData(emptyList(), emptyList())
    val end = runCatching { LocalDate.parse(range.to.take(10)) }.getOrNull() ?: return SeriesData(emptyList(), emptyList())
    var cur = start.withDayOfMonth(1)
    while (!cur.isAfter(end)) {
        val key = String.format(Locale.US, "%04d-%02d", cur.year, cur.monthValue)
        labels.add(monthLabel(key))
        values.add(map[key])
        cur = cur.plusMonths(1)
    }
    return SeriesData(labels, values)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialTab: String? = null,
    initialMetric: String? = null,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId) {
        HealthContent(onBack, onOpenWeb, initialTab, initialMetric)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthContent(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialTab: String?,
    initialMetric: String?,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) }
    val today = remember { todayIso() }

    val normalizedTab = remember(initialTab) {
        val raw = initialTab?.lowercase(Locale.US).orEmpty()
        when {
            raw == "overview" -> "report"
            raw in TABS -> raw
            else -> "report"
        }
    }
    val normalizedMetric = remember(normalizedTab, initialMetric) {
        if (normalizedTab in PANES) {
            val codes = TAB_METRICS[PANE_GROUP[normalizedTab].orEmpty()].orEmpty()
            initialMetric?.uppercase(Locale.US)?.takeIf { it in codes }
        } else {
            null
        }
    }
    var tab by remember(normalizedTab, normalizedMetric) { mutableStateOf(normalizedTab) }

    var loading by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<HealthReport?>(null) }
    var reportLoading by remember { mutableStateOf(true) }
    var reportRequest by remember { mutableIntStateOf(0) }
    var reportFailed by remember { mutableStateOf(false) }
    var requestedDate by remember { mutableStateOf<String?>(null) }
    var reportPick by remember { mutableStateOf("") }
    var reportCards by remember { mutableStateOf(DEFAULT_CARDS) }
    var cardDialog by remember { mutableStateOf(false) }
    var shareVisible by remember { mutableStateOf(false) }
    var consentOn by remember { mutableStateOf(false) }

    var sleepRange by remember { mutableStateOf(makeSleepRange("d30", today)) }
    var nights by remember { mutableStateOf<List<HealthSleepNight>>(emptyList()) }
    var nightsKey by remember { mutableStateOf("") }
    var sleepFailed by remember { mutableStateOf(false) }
    var statsRows by remember { mutableStateOf<List<HealthSleepBucket>>(emptyList()) }
    var statsKey by remember { mutableStateOf("") }
    var statsLoading by remember { mutableStateOf(false) }
    var pickedId by remember { mutableStateOf<Long?>(null) }
    var sleepDetail by remember { mutableStateOf<HealthSleepStagesResponse?>(null) }
    var detailLoading by remember { mutableStateOf(false) }

    var selected by remember(normalizedTab, normalizedMetric) {
        mutableStateOf(
            mapOf("vitals" to "HEART_RATE", "activity" to "STEPS", "body" to "WEIGHT").let { base ->
                if (normalizedMetric != null) base + (normalizedTab to normalizedMetric) else base
            },
        )
    }
    var metricRanges by remember {
        mutableStateOf(
            mapOf(
                "vitals" to makeRange("d14", 14, today),
                "activity" to makeRange("d14", 14, today),
                "body" to makeRange("d14", 14, today),
            ),
        )
    }
    var series by remember { mutableStateOf<Map<String, SeriesData>>(emptyMap()) }
    var metricErrors by remember { mutableStateOf<Set<String>>(emptySet()) }
    var workouts by remember { mutableStateOf<List<HealthWorkoutItem>>(emptyList()) }
    var workoutKey by remember { mutableStateOf("") }
    var workoutFailed by remember { mutableStateOf(false) }
    var workoutLoading by remember { mutableStateOf(false) }
    var customTarget by remember { mutableStateOf<String?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun resetDetail() {
        pickedId = null
        sleepDetail = null
    }

    fun cacheKeyFor(metric: String, range: DayRange): String =
        "$metric|${range.from}|${range.to}|${bucketFor(periodOf(metric), range.from, range.to)}"

    // ===================== 报表 =====================
    suspend fun loadReport(date: String?) {
        val requestId = ++reportRequest
        requestedDate = date?.take(10)
        reportFailed = false
        reportLoading = true
        try {
            val query = mutableMapOf<String, String?>()
            if (reportCards.isNotEmpty()) query["cards"] = reportCards.joinToString(",")
            val target = date?.takeIf { it.isNotBlank() }
            if (target != null) query["date"] = target
            val data = env.api.get<HealthReport>("/health/report", query)
            if (requestId != reportRequest) return
            report = data
            reportPick = data.anchorDate?.take(10).orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (requestId == reportRequest) {
                reportFailed = true
                report = null
            }
        } finally {
            if (requestId == reportRequest) reportLoading = false
        }
    }

    suspend fun loadConsent() {
        consentOn = runCatching {
            env.api.get<HealthConsent>("/health/consent").reproductive
        }.getOrDefault(false)
    }

    // ===================== 睡眠 =====================
    suspend fun loadNights() {
        val from = sleepRange.from
        val to = sleepRange.to
        val key = "$from|$to"
        if (nightsKey == key) return
        val data = try {
            env.api.get<HealthSleepListResponse>("/health/sleep", mapOf("from" to from, "to" to to))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (sleepRange.from == from && sleepRange.to == to) sleepFailed = true
            return
        }
        if (sleepRange.from != from || sleepRange.to != to) return
        val items = data.items.sortedBy { it.sleepDate.orEmpty() }
        nights = items
        nightsKey = key
        if (pickedId != null && items.none { it.id == pickedId }) resetDetail()
    }

    suspend fun loadStats() {
        val from = sleepRange.from
        val to = sleepRange.to
        val bucket = if (spanDays(from, to) > SESSION_MAX_DAYS) "MONTH" else "DAY"
        val key = "$from|$to|$bucket"
        if (statsKey == key) return
        statsLoading = true
        try {
            val data = env.api.get<HealthSleepStatsResponse>(
                "/health/sleep/stats",
                mapOf("from" to from, "to" to to, "bucket" to bucket),
            )
            if (sleepRange.from != from || sleepRange.to != to) return
            statsRows = data.buckets
            statsKey = key
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (sleepRange.from == from && sleepRange.to == to) sleepFailed = true
        } finally {
            if (sleepRange.from == from && sleepRange.to == to) statsLoading = false
        }
    }

    suspend fun loadStages(night: HealthSleepNight) {
        pickedId = night.id
        sleepDetail = null
        detailLoading = true
        try {
            val data = env.api.get<HealthSleepStagesResponse>("/health/sleep/${night.id}/stages")
            if (pickedId == night.id) sleepDetail = data
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (pickedId == night.id) sleepFailed = true
        } finally {
            if (pickedId == night.id) detailLoading = false
        }
    }

    suspend fun ensurePickedDetail() {
        if (nights.isEmpty()) {
            resetDetail()
            return
        }
        val target = nights.firstOrNull { it.id == pickedId } ?: nights.last()
        if (pickedId != target.id) pickedId = target.id
        if (sleepDetail != null && pickedId == target.id) return
        loadStages(target)
    }

    suspend fun loadSleep(force: Boolean = false) {
        val requestedRange = sleepRange
        sleepFailed = false
        statsLoading = false
        if (force) {
            nightsKey = ""
            statsKey = ""
        }
        val span = spanDays(sleepRange.from, sleepRange.to)
        val dayMode = sleepRange.key == "night" || span == 1
        if (dayMode) {
            loadNights()
            if (sleepRange == requestedRange && !sleepFailed) ensurePickedDetail()
            return
        }
        val hasSessions = span <= SESSION_MAX_DAYS
        coroutineScope {
            launch { loadStats() }
            if (hasSessions) launch { loadNights() }
        }
        if (sleepRange != requestedRange || sleepFailed) return
        if (!hasSessions) {
            nights = emptyList()
            nightsKey = ""
            resetDetail()
        }
        ensurePickedDetail()
    }

    fun onSleepDates(from: String, to: String) {
        val out = clampRange(from, to, today)
        if (out.clamped) toast("区间最多 $MAX_RANGE_DAYS 天，已取最近的这一段")
        sleepRange = DayRange("custom", spanDays(out.from, out.to), out.from, out.to)
        resetDetail()
        scope.launch { loadSleep() }
    }

    // ===================== 指标趋势 =====================
    fun buildDaySeries(points: List<HealthMetricPoint>, from: String, to: String): SeriesData {
        val byDate = mutableMapOf<String, HealthMetricPoint>()
        for (p in points) {
            val date = (p.date ?: p.startTime ?: p.endTime).orEmpty().take(10)
            val value = p.value
            if (date.isNotEmpty() && value != null && value.isFinite()) byDate[date] = p
        }
        val labels = mutableListOf<String>()
        val values = mutableListOf<Double?>()
        val bands = mutableListOf<ChartBand?>()
        for (key in dateGrid(from, to)) {
            labels.add(dayLabel(key))
            val hit = byDate[key]
            values.add(hit?.value)
            bands.add(hit?.let { ChartBand(it.min, it.max) } ?: ChartBand(null, null))
        }
        return SeriesData(labels, values, bands)
    }

    fun buildPointSeries(points: List<HealthMetricPoint>, range: DayRange): SeriesData {
        val dense = spanDays(range.from, range.to) <= 1
        val list = points.mapNotNull { p ->
            val at = p.startTime ?: p.endTime ?: ""
            val value = p.value
            if (at.isEmpty() || value == null || !value.isFinite()) {
                null
            } else {
                Triple(at, value, p)
            }
        }.sortedBy { it.first }
        return SeriesData(
            labels = list.map { if (dense) clockText(it.first) else "${dayLabel(it.first)} ${clockText(it.first)}" },
            values = list.map { it.second },
            points = list.map { ChartBand(it.third.min, it.third.max) },
        )
    }

    suspend fun refreshSeries(metric: String, pane: String, force: Boolean = false) {
        val range = metricRanges[pane] ?: return
        val key = cacheKeyFor(metric, range)
        if (!force && series.containsKey(key)) return
        val period = periodOf(metric)
        val bucket = bucketFor(period, range.from, range.to)
        val query = mutableMapOf<String, String?>(
            "metric" to metric,
            "from" to range.from,
            "to" to range.to,
        )
        if (period == "POINT" && bucket == "DAY") query["bucket"] = "DAY"
        val data = try {
            env.api.get<HealthMetricResponse>("/health/metric", query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            metricErrors = metricErrors + key
            return
        }
        metricErrors = metricErrors - key
        val points = data.points
        val built = if (period == "POINT" && bucket == "POINT") {
            buildPointSeries(points, range)
        } else {
            buildDaySeries(points, range.from, range.to)
        }
        series = series + (key to built)
    }

    suspend fun loadWorkouts(force: Boolean = false) {
        val range = metricRanges["activity"] ?: return
        val key = "${range.from}|${range.to}"
        if (!force && workoutKey == key) return
        workoutLoading = true
        try {
            val data = env.api.get<HealthWorkoutResponse>(
                "/health/workout", mapOf("from" to range.from, "to" to range.to),
            )
            if (range != metricRanges["activity"]) return
            workouts = data.items
            workoutKey = key
            workoutFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (range == metricRanges["activity"]) workoutFailed = true
        } finally {
            if (range == metricRanges["activity"]) workoutLoading = false
        }
    }

    fun selectMetricRange(pane: String, key: String) {
        val preset = RANGE_PRESETS.firstOrNull { it.key == key } ?: return
        metricRanges = metricRanges + (pane to makeRange(preset.key, preset.days, today))
        scope.launch {
            refreshSeries(selected[pane].orEmpty(), pane, force = true)
            if (pane == "activity") loadWorkouts(force = true)
        }
    }

    fun onMetricDates(pane: String, from: String, to: String) {
        val out = clampRange(from, to, today)
        if (out.clamped) toast("区间最多 $MAX_RANGE_DAYS 天，已取最近的这一段")
        metricRanges = metricRanges + (pane to DayRange("custom", spanDays(out.from, out.to), out.from, out.to))
        scope.launch {
            refreshSeries(selected[pane].orEmpty(), pane, force = true)
            if (pane == "activity") loadWorkouts(force = true)
        }
    }

    suspend fun loadCardPref() {
        val localKey = "$CARD_PREF_LOCAL:${env.session.currentUserSnapshot()?.id ?: return}"
        val local = prefs.getString(localKey, null)
        val remoteMap = runCatching { env.api.get<Map<String, String>>("/user-pref") }.getOrNull()
        val remote = remoteMap?.get(CARD_PREF_SERVER)
        val raw = remote ?: local
        reportCards = parseCardsPref(raw)
        if (remote != null) {
            prefs.edit().putString(localKey, remote).apply()
        } else if (remoteMap != null && !local.isNullOrBlank()) {
            runCatching {
                env.api.put<Unit, Map<String, String>>(
                    "/user-pref",
                    mapOf("key" to CARD_PREF_SERVER, "value" to local),
                )
            }
        }
    }

    fun saveCards(draft: List<String>) {
        val picked = sanitizeCards(draft)
        reportCards = picked
        val json = ApiEnvelopeParser.json.encodeToString(picked)
        env.session.currentUserSnapshot()?.id?.let { prefs.edit().putString("$CARD_PREF_LOCAL:$it", json).apply() }
        cardDialog = false
        scope.launch {
            runCatching {
                env.api.put<Unit, Map<String, String>>(
                    "/user-pref",
                    mapOf("key" to CARD_PREF_SERVER, "value" to json),
                )
            }
            loadReport(reportPick.takeIf { it.isNotBlank() })
        }
    }

    suspend fun reloadAll() {
        loading = true
        try {
            series = emptyMap()
            statsKey = ""
            nightsKey = ""
            workoutKey = ""
            resetDetail()
            coroutineScope {
                launch { loadReport(requestedDate) }
                launch { refreshSeries("STEPS", "activity", force = true) }
                launch { loadWorkouts(force = true) }
                if (tab == "sleep") {
                    launch { loadSleep(force = true) }
                } else if (tab in PANES) {
                    val pane = tab
                    val metric = selected[pane].orEmpty()
                    if (pane != "activity" || metric != "STEPS") {
                        launch { refreshSeries(metric, pane, force = true) }
                    }
                }
            }
        } finally {
            loading = false
        }
    }

    fun onTabSelect(next: String) {
        tab = next
        when {
            next == "sleep" -> scope.launch { loadSleep() }
            next in PANES -> scope.launch { refreshSeries(selected[next].orEmpty(), next) }
        }
    }

    fun goDetail(nextTab: String?, nextMetric: String?) {
        if (nextTab == null || nextTab !in TABS || nextTab == "report") return
        tab = nextTab
        if (nextTab == "sleep") {
            scope.launch { loadSleep() }
            return
        }
        val codes = TAB_METRICS[PANE_GROUP[nextTab].orEmpty()].orEmpty()
        val metric = nextMetric?.uppercase(Locale.US)?.takeIf { it in codes }
        if (metric != null) selected = selected + (nextTab to metric)
        scope.launch { refreshSeries(selected[nextTab].orEmpty(), nextTab) }
    }

    LaunchedEffect(Unit) {
        launch { loadConsent() }
        loadCardPref()
        reloadAll()
    }

    PullToRefreshBox(
        isRefreshing = loading,
        onRefresh = { scope.launch { reloadAll() } },
        modifier = Modifier.fillMaxSize(),
    ) {
        EpScaffold(
            title = "健康数据",
            onBack = onBack,
        ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                ToolbarRight {
                    HealthButton(
                        text = "分享",
                        onClick = { shareVisible = true },
                        enabled = report != null && !reportLoading && !reportFailed,
                        leadingIcon = { tint ->
                            HealthElementIconView(
                                icon = HealthElementIcon.Share,
                                tint = tint,
                                size = 14.dp,
                            )
                        },
                    )
                    HealthButton(
                        text = "刷新",
                        onClick = { scope.launch { reloadAll() } },
                        loading = loading,
                        leadingIcon = { tint ->
                            EpGlyphIcon(glyph = EpGlyph.Refresh, tint = tint, size = 14.dp)
                        },
                    )
                    Text(
                        text = "同步设置",
                        color = palette.primary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable { onOpenWeb("/settings?tab=health", "同步设置") }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
            }
        }

        EpTabs(
            tabs = listOf(
                "report" to "报表",
                "sleep" to "睡眠",
                "vitals" to "体征",
                "activity" to "活动",
                "body" to "身体",
            ),
            selected = tab,
            onSelect = { onTabSelect(it) },
        )

        when (tab) {
            "report" -> ReportTabContent(
                report = report,
                reportLoading = reportLoading,
                reportFailed = reportFailed,
                onRetry = { scope.launch { loadReport(requestedDate) } },
                reportPick = reportPick,
                today = today,
                onLoadLatest = { scope.launch { loadReport(null) } },
                onPickDate = { date -> scope.launch { loadReport(date.take(10)) } },
                onStep = { delta ->
                    val anchor = report?.anchorDate?.take(10).orEmpty()
                    if (anchor.isNotEmpty()) {
                        val next = shiftDay(delta, anchor)
                        if (next <= today) scope.launch { loadReport(next) }
                    }
                },
                onCustomize = { cardDialog = true },
                onDetail = { detailTab, detailMetric -> goDetail(detailTab, detailMetric) },
                onSetup = { onOpenWeb("/settings?tab=health", "同步设置") },
            )

            "sleep" -> if (sleepFailed) {
                ErrorState(message = "睡眠数据加载失败", onRetry = { scope.launch { loadSleep(force = true) } })
            } else SleepTabContent(
                sleepRange = sleepRange,
                nights = nights,
                statsRows = statsRows,
                statsLoading = statsLoading,
                pickedId = pickedId,
                sleepDetail = sleepDetail,
                detailLoading = detailLoading,
                onSelectPreset = { key ->
                    sleepRange = makeSleepRange(key, today)
                    resetDetail()
                    scope.launch { loadSleep() }
                },
                onCustomDates = { customTarget = "sleep" },
                onPickNight = { index ->
                    nights.getOrNull(index)?.let { night ->
                        scope.launch { loadStages(night) }
                    }
                },
            )

            "vitals", "activity", "body" -> {
                val pane = tab
                val range = metricRanges[pane] ?: makeRange("d14", 14, today)
                val code = selected[pane].orEmpty()
                val key = cacheKeyFor(code, range)
                val data = series[key] ?: EMPTY_SERIES
                if (key in metricErrors || (pane == "activity" && workoutFailed)) {
                    ErrorState(message = "部分健康数据加载失败", onRetry = {
                        scope.launch {
                            if (key in metricErrors) refreshSeries(code, pane, force = true)
                            if (pane == "activity" && workoutFailed) loadWorkouts(force = true)
                        }
                    })
                }
                MetricTabContent(
                    pane = pane,
                    selectedCode = code,
                    range = range,
                    data = data,
                    workouts = if (workoutKey == "${range.from}|${range.to}") workouts else emptyList(),
                    workoutLoading = workoutLoading,
                    onSelectCode = { next ->
                        selected = selected + (pane to next)
                        scope.launch { refreshSeries(next, pane) }
                    },
                    onSelectRange = { key -> selectMetricRange(pane, key) },
                    onCustomRange = { customTarget = pane },
                )
            }
        }
        }
    }

    CardCustomizeDialog(
        visible = cardDialog,
        currentCards = reportCards,
        consentOn = consentOn,
        onDismiss = { cardDialog = false },
        onSave = { saveCards(it) },
    )

    HealthShareDialog(
        visible = shareVisible,
        report = report,
        onDismiss = { shareVisible = false },
        onToast = { toast(it) },
    )

    customTarget?.let { target ->
        val range = if (target == "sleep") sleepRange else metricRanges[target] ?: sleepRange
        CustomRangeDialog(
            visible = true,
            initialFrom = range.from,
            initialTo = range.to,
            onDismiss = { customTarget = null },
            onApply = { from, to ->
                customTarget = null
                if (target == "sleep") {
                    onSleepDates(from, to)
                } else {
                    onMetricDates(target, from, to)
                }
            },
        )
    }
}

// ===================== 报表 tab =====================

@Composable
private fun ReportTabContent(
    report: HealthReport?,
    reportLoading: Boolean,
    reportFailed: Boolean,
    onRetry: () -> Unit,
    reportPick: String,
    today: String,
    onLoadLatest: () -> Unit,
    onPickDate: (String) -> Unit,
    onStep: (Int) -> Unit,
    onCustomize: () -> Unit,
    onDetail: (String, String?) -> Unit,
    onSetup: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    var datePickerVisible by remember { mutableStateOf(false) }
    if (reportFailed) {
        ErrorState(message = "健康报表加载失败，请重试", onRetry = onRetry)
        return
    }
    val reportHasData = report?.hasSyncedData() == true
    if (!reportHasData && !reportLoading) {
        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 20.dp, vertical = 40.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = "还没有同步过健康数据", color = palette.text2, fontSize = 14.sp)
                EpButton(
                    text = "去配置手机同步",
                    onClick = onSetup,
                    kind = EpButtonKind.Primary,
                )
            }
        }
        return
    }
    val anchor = report?.anchorDate?.take(10).orEmpty()
    val canNext = anchor.isNotEmpty() && anchor < today
    val dateEnabled = anchor.isNotEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DateNavButton(
                        glyph = EpGlyph.ArrowLeft,
                        enabled = dateEnabled,
                        onClick = { onStep(-1) },
                    )
                    HealthDatePickerField(
                        value = reportPick,
                        onOpen = { datePickerVisible = true },
                        enabled = dateEnabled,
                        modifier = Modifier.width(if (device.isTablet) 140.dp else 120.dp),
                    )
                    DateNavButton(
                        glyph = EpGlyph.ArrowRight,
                        enabled = canNext,
                        onClick = { onStep(1) },
                    )
                    EpButton(
                        text = "最新",
                        onClick = onLoadLatest,
                        kind = EpButtonKind.Text,
                        small = true,
                        enabled = dateEnabled && reportPick != today,
                    )
                }
                HealthButton(
                    text = "自定义卡片",
                    onClick = onCustomize,
                    kind = EpButtonKind.Text,
                    leadingIcon = { tint ->
                        HealthElementIconView(
                            icon = HealthElementIcon.Setting,
                            tint = tint,
                            size = 14.dp,
                        )
                    },
                )
            }
            if (reportLoading) {
                val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(shape)
                        .background(palette.card.copy(alpha = 0.78f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = palette.brand,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
        if (report != null) {
            HealthReportView(
                report = report,
                readOnly = false,
                onDetail = onDetail,
            )
        }
    }
    if (datePickerVisible) {
        HealthDatePickerDialog(
            initial = reportPick.ifBlank { today },
            onDismiss = { datePickerVisible = false },
            onPick = { picked ->
                datePickerVisible = false
                onPickDate(picked)
            },
        )
    }
}

@Composable
private fun DateNavButton(
    glyph: EpGlyph,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(
            glyph = glyph,
            tint = if (enabled) palette.text2 else palette.text3,
            size = 16.dp,
        )
    }
}

// ===================== 睡眠 tab =====================

@Composable
private fun SleepTabContent(
    sleepRange: DayRange,
    nights: List<HealthSleepNight>,
    statsRows: List<HealthSleepBucket>,
    statsLoading: Boolean,
    pickedId: Long?,
    sleepDetail: HealthSleepStagesResponse?,
    detailLoading: Boolean,
    onSelectPreset: (String) -> Unit,
    onCustomDates: () -> Unit,
    onPickNight: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val span = spanDays(sleepRange.from, sleepRange.to)
    val dayMode = sleepRange.key == "night" || span == 1
    val hasSessions = span <= SESSION_MAX_DAYS
    val bucket = if (span > SESSION_MAX_DAYS) "MONTH" else "DAY"
    val spanText = "${dayLabel(sleepRange.from)} – ${dayLabel(sleepRange.to)}"

    val pickedNight = nights.firstOrNull { it.id == pickedId }
    val dayStages = sleepDetail?.stages.orEmpty()
    val nightLabels = nights.map { dayLabel(it.sleepDate) }
    val nightValues: List<Double?> = nights.map { it.totalMin?.toDouble() }
    val nightAvg = avgOf(nightValues)
    val pickedIndex = nights.indexOfFirst { it.id == pickedId }.takeIf { it >= 0 }
    val stageNights = nights.filter {
        (it.deepMin ?: 0) > 0 || (it.lightMin ?: 0) > 0 || (it.remMin ?: 0) > 0
    }
    val avgClk = avgClock(nights)

    val nightsCount = statsRows.sumOf { it.nights ?: 0 }
    val summaryAvg: Int?
    val summaryTotal: Int?
    if (bucket == "DAY") {
        val total = statsRows.sumOf { it.totalMin ?: 0 }
        summaryTotal = total
        summaryAvg = if (nightsCount > 0) (total.toDouble() / nightsCount).roundToInt() else null
    } else {
        summaryTotal = null
        val list = statsRows.mapNotNull { it.avgMin }
        summaryAvg = if (list.isNotEmpty()) (list.sum().toDouble() / list.size).roundToInt() else null
    }
    val statsSeries = remember(statsRows, sleepRange, bucket) {
        buildStatsSeries(statsRows, sleepRange, bucket)
    }
    val statsAvg = avgOf(statsSeries.values)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for ((key, days) in SLEEP_PRESETS) {
                HealthFilterChip(
                    text = if (days > 0) "近 $days 天" else "最近一晚",
                    selected = sleepRange.key == key,
                    onClick = { onSelectPreset(key) },
                    range = true,
                )
            }
            HealthDateRangePickerField(
                from = sleepRange.from,
                to = sleepRange.to,
                onOpen = onCustomDates,
                modifier = if (device.isTablet) Modifier.width(230.dp) else Modifier.fillMaxWidth(),
            )
        }

        // 第一张卡:最近一晚进度轴 / 长范围统计
        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(text = if (dayMode) "睡眠节奏" else "睡眠时间统计")
                Spacer(Modifier.weight(1f))
                Text(text = spanText, color = palette.text2, fontSize = 12.sp)
            }
            if (dayMode) {
                if (pickedNight != null) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "入睡 ${clockText(pickedNight.startTime)}",
                            color = palette.text2,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = "起床 ${clockText(pickedNight.endTime)}",
                            color = palette.text2,
                            fontSize = 13.sp,
                        )
                        Text(text = sleepText(pickedNight.totalMin), color = palette.text2, fontSize = 13.sp)
                    }
                    if (dayStages.isNotEmpty()) {
                        HealthSleepLane(
                            stages = dayStages,
                            startTime = pickedNight.startTime,
                            endTime = pickedNight.endTime,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        HealthEmptyHint(if (detailLoading) "加载中…" else "这一晚只有总时长，没有分期")
                    }
                    SleepStageLegend(modifier = Modifier.padding(top = 10.dp))
                } else {
                    HealthEmptyHint("这段时间没有睡眠记录")
                }
            } else {
                if (summaryAvg != null) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (summaryTotal != null) {
                            StatInline(label = "合计", value = sleepText(summaryTotal))
                        }
                        StatInline(label = "平均每晚", value = sleepText(summaryAvg))
                        Text(text = "共 $nightsCount 晚", color = palette.text2, fontSize = 13.sp)
                        avgClk.bed?.let { StatInline(label = "平均入睡", value = it) }
                        avgClk.wake?.let { StatInline(label = "平均起床", value = it) }
                    }
                }
                if (statsSeries.values.isNotEmpty()) {
                    HealthTrendChart(
                        mode = "bar",
                        values = statsSeries.values,
                        labels = statsSeries.labels,
                        average = statsAvg,
                        averageLabel = "平均",
                        formatValue = { v, _ -> if (v == null) "" else sleepText(v) },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    HealthEmptyHint(if (statsLoading) "加载中…" else "这段时间没有睡眠记录")
                }
                if (!hasSessions) {
                    Text(
                        text = "明细只到最近 $SESSION_MAX_DAYS 天，更早的范围只显示统计图",
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        if (hasSessions) {
            // 每晚时长
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                SectionLabel(text = "每晚时长")
                if (nights.isNotEmpty()) {
                    HealthTrendChart(
                        mode = "bar",
                        values = nightValues,
                        labels = nightLabels,
                        average = nightAvg,
                        averageLabel = "平均",
                        pickedIndex = pickedIndex,
                        formatValue = { v, _ -> if (v == null) "" else sleepText(v) },
                        onPick = onPickNight,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else {
                    HealthEmptyHint("这段时间没有睡眠记录")
                }
            }

            // 睡眠分期堆叠条
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                SectionLabel(text = "睡眠分期")
                if (stageNights.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (night in stageNights) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = dayLabel(night.sleepDate),
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.width(44.dp),
                                )
                                HealthStageStack(
                                    night = night,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    SleepStageLegend(modifier = Modifier.padding(top = 10.dp))
                } else {
                    HealthEmptyHint("这一晚只有总时长，没有分期")
                }
            }

            // 入睡时刻散点
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                SectionLabel(text = "入睡时刻")
                if (nights.isNotEmpty()) {
                    HealthTrendChart(
                        mode = "scatter",
                        values = emptyList(),
                        labels = nightLabels,
                        scatterValues = nights.map { bedtimeOffset(it.startTime)?.toDouble() },
                        formatValue = { _, i ->
                            val night = nights.getOrNull(i)
                            if (night == null) "" else "${clockText(night.startTime)} · ${sleepText(night.totalMin)}"
                        },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else {
                    HealthEmptyHint("这段时间没有睡眠记录")
                }
            }

            // 长范围点柱子后看这一晚
            if (!dayMode) {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    SectionLabel(text = "这一晚")
                    if (pickedNight != null) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "入睡 ${clockText(pickedNight.startTime)}",
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = "起床 ${clockText(pickedNight.endTime)}",
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                            Text(text = sleepText(pickedNight.totalMin), color = palette.text2, fontSize = 13.sp)
                            pickedNight.provider?.takeIf { it.isNotBlank() }?.let { provider ->
                                EpTag(text = providerText(provider), kind = EpTagKind.Info)
                            }
                        }
                        if (dayStages.isNotEmpty()) {
                            HealthSleepLane(
                                stages = dayStages,
                                startTime = pickedNight.startTime,
                                endTime = pickedNight.endTime,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        } else {
                            HealthEmptyHint(if (detailLoading) "加载中…" else "这一晚只有总时长，没有分期")
                        }
                    } else {
                        HealthEmptyHint("点上面的柱子，切换这一晚的进度轴")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatInline(label: String, value: String) {
    val palette = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 13.sp)
        Text(text = value, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HealthEmptyHint(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 13.sp,
        modifier = modifier.padding(top = 10.dp, bottom = 10.dp),
    )
}

// ===================== 体征 / 活动 / 身体 tab =====================

@Composable
private fun MetricTabContent(
    pane: String,
    selectedCode: String,
    range: DayRange,
    data: SeriesData,
    workouts: List<HealthWorkoutItem>,
    workoutLoading: Boolean,
    onSelectCode: (String) -> Unit,
    onSelectRange: (String) -> Unit,
    onCustomRange: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val codes = TAB_METRICS[PANE_GROUP[pane].orEmpty()].orEmpty()
    val rangeText = if (range.key == "custom") {
        "${dayLabel(range.from)} – ${dayLabel(range.to)}"
    } else if (range.days == 1) {
        "今天"
    } else {
        "近 ${range.days} 天"
    }
    val latest = data.values.filterNotNull().lastOrNull()
    val avg = avgOf(data.values)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (code in codes) {
                HealthFilterChip(
                    text = metricName(code),
                    selected = selectedCode == code,
                    onClick = { onSelectCode(code) },
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (preset in RANGE_PRESETS) {
                HealthFilterChip(
                    text = if (preset.days == 1) "今天" else "近 ${preset.days} 天",
                    selected = range.key == preset.key,
                    onClick = { onSelectRange(preset.key) },
                    range = true,
                )
            }
            HealthDateRangePickerField(
                from = range.from,
                to = range.to,
                onOpen = onCustomRange,
                modifier = if (device.isTablet) Modifier.width(230.dp) else Modifier.fillMaxWidth(),
            )
        }

        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(text = metricName(selectedCode))
                Spacer(Modifier.weight(1f))
                Text(text = rangeText, color = palette.text2, fontSize = 12.sp)
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                StatInline(
                    label = "最新",
                    value = withUnit(selectedCode, formatMetric(selectedCode, latest)),
                )
                StatInline(
                    label = "平均",
                    value = withUnit(selectedCode, formatMetric(selectedCode, avg)),
                )
            }
            if (data.values.isNotEmpty()) {
                HealthTrendChart(
                    mode = if (pane == "activity") "bar" else "line",
                    values = data.values,
                    labels = data.labels,
                    points = data.points,
                    average = avg,
                    averageLabel = "平均",
                    formatValue = { v, _ ->
                        if (v == null) "" else withUnit(selectedCode, formatMetric(selectedCode, v))
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                HealthEmptyHint("这段时间没有数据")
            }
        }

        if (pane == "activity") {
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel(text = "训练记录")
                    Spacer(Modifier.weight(1f))
                    Text(text = rangeText, color = palette.text2, fontSize = 12.sp)
                }
                if (workouts.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        workouts.forEachIndexed { index, workout ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(palette.border),
                                )
                            }
                            WorkoutRow(workout)
                        }
                    }
                } else {
                    HealthEmptyHint(if (workoutLoading) "加载中…" else "这段时间没有训练记录")
                }
            }
        }
    }
}

@Composable
private fun WorkoutRow(workout: HealthWorkoutItem) {
    val palette = LocalPalette.current
    val duration = workout.durationMin?.let { value ->
        if (!value.isFinite()) "0" else if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    } ?: "0"
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = workoutLabel(workout.type),
            color = palette.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${dayLabel(workout.startTime)} ${clockText(workout.startTime)}",
                color = palette.text2,
                fontSize = 13.sp,
            )
            Text(text = "$duration 分钟", color = palette.text2, fontSize = 13.sp)
            workout.distanceKm?.let { distance ->
                if (distance.isFinite()) {
                    Text(
                        text = "${String.format(Locale.US, "%.2f", distance)} 公里",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
            }
            workout.energyKcal?.let { energy ->
                if (energy.isFinite()) {
                    Text(
                        text = "${energy.roundToInt()} 千卡",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    range: Boolean = false,
) {
    val palette = LocalPalette.current
    val colors = remember(palette.isDark) { healthColors(palette.isDark) }
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.chipBg else palette.card)
            .border(1.dp, if (selected) colors.bar else palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(
                horizontal = if (range) 10.dp else 12.dp,
                vertical = if (range) 3.dp else 5.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) palette.text else palette.text2,
            fontSize = if (range) 12.sp else 13.sp,
        )
    }
}
