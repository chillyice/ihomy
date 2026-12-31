package top.ihomy.app.nativeclient.features.weather

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------- /public/weather/detail ----------

@Serializable
data class WeatherDetail(
    val locationId: String? = null,
    val now: WeatherNow? = null,
    val nowFull: WeatherNowFull? = null,
    val daily: List<WeatherDaily> = emptyList(),
    val hourly: List<WeatherHourly> = emptyList(),
    val hourly72: List<WeatherHourly> = emptyList(),
    val warning: List<WeatherWarning> = emptyList(),
    val air: WeatherAir? = null,
    val airHourly: List<WeatherAirHour> = emptyList(),
    val airDaily: List<WeatherAirDay> = emptyList(),
    val indices: List<WeatherIndex> = emptyList(),
    val minutely: WeatherMinutely? = null,
)

@Serializable
data class WeatherNow(
    val condition: String? = null,
    val precipLevel: Int? = null,
    val iconCode: String? = null,
    val temp: Int? = null,
    val text: String? = null,
    val city: String? = null,
    val locationId: String? = null,
)

@Serializable
data class WeatherNowFull(
    val temp: Double? = null,
    val feelsLike: Double? = null,
    val icon: String? = null,
    val text: String? = null,
    val wind360: String? = null,
    val windDir: String? = null,
    val windScale: String? = null,
    val windSpeed: Double? = null,
    val humidity: Int? = null,
    val precip: Double? = null,
    val pressure: Double? = null,
    val vis: Double? = null,
    val dew: Double? = null,
    val cloud: Int? = null,
    val uvIndex: String? = null,
)

@Serializable
data class WeatherDaily(
    val fxDate: String? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
    val moonrise: String? = null,
    val moonset: String? = null,
    val moonPhase: String? = null,
    val tempMax: Int? = null,
    val tempMin: Int? = null,
    val iconDay: String? = null,
    val textDay: String? = null,
    val iconNight: String? = null,
    val textNight: String? = null,
    val wind360Day: String? = null,
    val windDirDay: String? = null,
    val windScaleDay: String? = null,
    val windSpeedDay: Double? = null,
    val humidity: Int? = null,
    val precip: Double? = null,
    val pop: Int? = null,
    val uvIndex: String? = null,
)

@Serializable
data class WeatherHourly(
    val fxTime: String? = null,
    val temp: Int? = null,
    val icon: String? = null,
    val text: String? = null,
    val pop: Int? = null,
    val windDir: String? = null,
    val windScale: String? = null,
    val precip: Double? = null,
    val humidity: Int? = null,
)

@Serializable
data class WeatherWarning(
    val id: String? = null,
    val status: String? = null,
    val code: String? = null,
    val title: String? = null,
    val senderName: String? = null,
    val typeName: String? = null,
    val level: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val text: String? = null,
    val severity: String? = null,
    val instruction: String? = null,
)

@Serializable
data class WeatherAir(
    val aqi: String? = null,
    val category: String? = null,
    val level: String? = null,
    val primary: String? = null,
    val adviceGeneral: String? = null,
    val adviceSensitive: String? = null,
    val pm2p5: String? = null,
    val pm10: String? = null,
    val no2: String? = null,
    val so2: String? = null,
    val o3: String? = null,
    val co: String? = null,
)

@Serializable
data class WeatherAirHour(
    val fxTime: String? = null,
    val aqi: String? = null,
    val level: String? = null,
    val category: String? = null,
    val primary: String? = null,
)

@Serializable
data class WeatherAirDay(
    val fxDate: String? = null,
    val aqi: String? = null,
    val level: String? = null,
    val category: String? = null,
    val primary: String? = null,
    val adviceGeneral: String? = null,
    val adviceSensitive: String? = null,
)

@Serializable
data class WeatherIndex(
    val date: String? = null,
    val type: String? = null,
    val name: String? = null,
    val level: String? = null,
    val category: String? = null,
    val text: String? = null,
)

@Serializable
data class WeatherMinutely(
    val summary: String? = null,
)

// ---------- /public/weather/locations(家庭天气地区搜索) ----------

@Serializable
data class WeatherLocation(
    val id: String? = null,
    val name: String? = null,
    val adm1: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
)

// ---------- /public/sun-info ----------

@Serializable
data class SunInfo(
    val lat: Double? = null,
    val lng: Double? = null,
    val timezone: String? = null,
    val date: String? = null,
    val nextMidnight: SolarSlot? = null,
    val city: String? = null,
    val generatedAt: String? = null,
    val subsolar: SolarSubsolar? = null,
    val current: SolarPosition? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
    val solarNoon: String? = null,
    val solarMidnight: String? = null,
    val civilDawn: String? = null,
    val civilDusk: String? = null,
    val nauticalDawn: String? = null,
    val nauticalDusk: String? = null,
    val astronomicalDawn: String? = null,
    val astronomicalDusk: String? = null,
    val moonrise: String? = null,
    val moonset: String? = null,
    val moonTransit: String? = null,
    val moonUnderfoot: String? = null,
    val moonPhase: Double? = null,
    val moonPhaseCode: String? = null,
    val moonIllumination: Int? = null,
    val moonAge: Double? = null,
    val moonDays: List<SolarMoonDay> = emptyList(),
    val slots: List<SolarSlot> = emptyList(),
    val timeline: List<SolarSlot> = emptyList(),
    val twilightEvents: List<SolarEvent>? = null,
)

@Serializable
data class SolarEvent(
    val key: String,
    val time: String,
    val epochMillis: Long,
)

@Serializable
data class SolarSubsolar(
    val lat: Double = 0.0,
    val lng: Double = 0.0,
)

@Serializable
data class SolarPosition(
    val altitude: Double = 0.0,
    val azimuth: Double = 0.0,
)

@Serializable
data class SolarSlot(
    val slot: Int? = null,
    val epochMillis: Long? = null,
    val time: String? = null,
    val altitude: Double = 0.0,
    val azimuth: Double? = null,
)

@Serializable
data class SolarMoonDay(
    val fxDate: String? = null,
    val moonPhase: Double? = null,
    val moonPhaseCode: String? = null,
    val moonIllumination: Int? = null,
    val moonAge: Double? = null,
)

// ---------- /weather/credentials ----------

@Serializable
data class WeatherCredentialView(
    val id: Long = 0,
    val env: String? = null,
    val name: String? = null,
    val provider: String? = null,
    val apiHost: String? = null,
    val projectId: String? = null,
    val keyId: String? = null,
    val status: Int? = null,
    val privateKeySet: Boolean = false,
    val publicKeySet: Boolean = false,
    val apiKeySet: Boolean = false,
    val remark: String? = null,
)

data class WeatherCredentialForm(
    val id: Long? = null,
    val name: String = "",
    val env: String = "prod",
    val provider: String = "QWEATHER",
    val apiHost: String = "",
    val projectId: String = "",
    val keyId: String = "",
    val privateKey: String = "",
    val publicKey: String = "",
    val apiKey: String = "",
    val remark: String = "",
    val privateKeySet: Boolean = false,
    val publicKeySet: Boolean = false,
    val apiKeySet: Boolean = false,
) {
    val isQWeather: Boolean get() = provider == "QWEATHER"
}

// ---------- 字典 / 颜色(对齐 web utils/dict.js) ----------

internal val WARN_LEVEL_ORDER = listOf("白色", "蓝色", "黄色", "橙色", "红色")

internal fun warnLevelColor(level: String?): Color = when (level) {
    "白色" -> Color(0xFF9A9A9A)
    "蓝色" -> Color(0xFF4A90D9)
    "黄色" -> Color(0xFFD4A13F)
    "橙色" -> Color(0xFFE0862F)
    "红色" -> Color(0xFFD94A3F)
    else -> Color(0xFFE0862F)
}

internal fun warnInkColor(level: String?): Color =
    if (level == "黄色" || level == "白色") Color(0xFF3A2E22) else Color.White

internal fun aqiColor(level: String?): Color = when (level?.trim()?.toIntOrNull()) {
    1 -> Color(0xFF6B9B6B)
    2 -> Color(0xFFC9A227)
    3 -> Color(0xFFE0862F)
    4 -> Color(0xFFD94A3F)
    5 -> Color(0xFF9B5A9E)
    6 -> Color(0xFF7D3C4A)
    else -> Color(0xFFC9A227)
}

internal fun aqiLevelOf(level: String?): Int = level?.trim()?.toIntOrNull() ?: 1

private val INDEX_TONE_GOOD = listOf("适宜", "较适宜", "舒适", "较舒适", "不易发", "少发", "最弱", "弱", "优", "良", "良好")
private val INDEX_TONE_FAIR = listOf("一般", "中等", "中", "较冷", "较热")
private val INDEX_TONE_POOR = listOf("较不宜", "较不适宜", "较不舒适", "较易发", "较差", "热", "冷")
private val INDEX_TONE_BAD = listOf("不宜", "不适宜", "很不舒适", "极易发", "易发", "很差", "差", "强", "很强", "炎热", "寒冷")

internal fun indexCatTone(category: String?): String {
    val c = category?.trim().orEmpty()
    if (c.isEmpty()) return ""
    return when {
        INDEX_TONE_GOOD.contains(c) -> "good"
        INDEX_TONE_FAIR.contains(c) -> "fair"
        INDEX_TONE_POOR.contains(c) -> "poor"
        INDEX_TONE_BAD.contains(c) -> "bad"
        else -> ""
    }
}

internal val MOON_PHASE_CODES = listOf(
    "new-moon",
    "waxing-crescent",
    "first-quarter",
    "waxing-gibbous",
    "full-moon",
    "waning-gibbous",
    "last-quarter",
    "waning-crescent",
)

private val MOON_PHASE_NAMES = mapOf(
    "new-moon" to "新月",
    "waxing-crescent" to "蛾眉月",
    "first-quarter" to "上弦月",
    "waxing-gibbous" to "盈凸月",
    "full-moon" to "满月",
    "waning-gibbous" to "亏凸月",
    "last-quarter" to "下弦月",
    "waning-crescent" to "残月",
)

internal fun moonPhaseName(code: String?): String = MOON_PHASE_NAMES[code].orEmpty()

/** 月面明暗分界比例:优先接口给的照明百分比,回退八档代表值(对齐 MoonDisc.vue) */
internal fun moonFraction(code: String?, illumination: Double?, phase: Double?): Double? {
    val index = MOON_PHASE_CODES.indexOf(code)
    if (illumination != null && illumination.isFinite()) {
        return illumination.coerceIn(0.0, 100.0) / 100.0
    }
    val representative = doubleArrayOf(0.0, 0.15, 0.5, 0.85, 1.0, 0.85, 0.5, 0.15)
    return if (index in representative.indices) representative[index] else null
}

internal fun moonIsWaning(code: String?, phase: Double?): Boolean {
    val index = MOON_PHASE_CODES.indexOf(code)
    return if (phase != null && phase.isFinite()) phase > 0.5 else index > 4
}

// ---------- 格式化工具(对齐 Weather.vue) ----------

private val DATE_PREFIX = Regex("""^(\d{4})-(\d{2})-(\d{2})""")
private val WEEKDAY_LABELS = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

internal fun fmtNum(value: Double?): String {
    if (value == null || !value.isFinite()) return "—"
    // 与 JS 数字字符串化一致：去掉无意义尾零，不用固定两位小数
    val bd = java.math.BigDecimal.valueOf(value).stripTrailingZeros()
    return if (bd.scale() < 0) bd.setScale(0).toPlainString() else bd.toPlainString()
}

internal fun fmtNum(value: Int?): String = value?.toString() ?: "—"

/** ISO 本地时间 → HH:mm(与 web `s.slice(11,16)` 同口径) */
internal fun fmtHour(value: String?): String {
    val v = value.orEmpty()
    return if (v.length >= 16) v.substring(11, 16) else v
}

/** "2026-09-25" / ISO 串 → "9/25"(按字符串取,避免时区偏移) */
internal fun fmtMD(value: String?): String {
    val m = DATE_PREFIX.find(value.orEmpty()) ?: return ""
    return "${m.groupValues[2].toInt()}/${m.groupValues[3].toInt()}"
}

internal fun fmtWeekday(value: String?): String {
    val m = DATE_PREFIX.find(value.orEmpty()) ?: return ""
    return runCatching {
        val date = LocalDate.of(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
        )
        WEEKDAY_LABELS[date.dayOfWeek.value % 7]
    }.getOrDefault("")
}

/** "2026-12-25T06:30" → "12-25 06:30"(与 web `s.replace('T',' ').slice(5,16)` 同口径) */
internal fun fmtDateTime(value: String?): String {
    val v = value.orEmpty().replace('T', ' ')
    if (v.length <= 5) return ""
    return v.substring(5, minOf(16, v.length))
}

internal fun fmtTodayLabel(nowMillis: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = nowMillis
    val y = cal.get(Calendar.YEAR)
    val m = cal.get(Calendar.MONTH) + 1
    val d = cal.get(Calendar.DAY_OF_MONTH)
    return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m, d)
}

/** 对齐 Weather.vue 的 30 分钟缓存窗口，跨日/校时后立刻换新。 */
internal fun weatherNeedsRefresh(now: Long, lastAttempt: Long?, changedDay: Boolean): Boolean =
    lastAttempt == null || changedDay || now < lastAttempt || now - lastAttempt >= 30 * 60_000L

/** repeat(auto-fill, minmax(150px, 1fr)) 的最后一格右侧没有 10px 间距。 */
internal fun weatherMetricColumns(viewportDp: Int, availableDp: Float): Int =
    if (viewportDp <= 768) 2 else ((availableDp + 10f) / 160f).toInt().coerceAtLeast(1)

/** 当地时区当前分钟数(0..1439);时区缺失/非法时退回设备本地时区 */
internal fun localNowMinutes(timezone: String?, nowMillis: Long): Int {
    return try {
        val zone = if (timezone.isNullOrBlank()) ZoneId.systemDefault() else ZoneId.of(timezone)
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        zdt.hour * 60 + zdt.minute
    } catch (_: Exception) {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }
}

// ---------- 温度色带(7 段,-20° 冷蓝 → 42° 暖红) ----------

private data class TempStop(val t: Double, val r: Int, val g: Int, val b: Int)

private val TEMP_STOPS = listOf(
    TempStop(-20.0, 74, 111, 212),
    TempStop(-5.0, 95, 159, 224),
    TempStop(5.0, 98, 184, 201),
    TempStop(15.0, 143, 201, 143),
    TempStop(22.0, 224, 201, 95),
    TempStop(28.0, 224, 155, 95),
    TempStop(34.0, 224, 120, 69),
    TempStop(42.0, 216, 74, 58),
)

internal fun tempColor(t: Double): Color {
    val stops = TEMP_STOPS
    if (t <= stops.first().t) return Color(stops.first().r, stops.first().g, stops.first().b)
    for (i in 0 until stops.size - 1) {
        val a = stops[i]
        val b = stops[i + 1]
        if (t <= b.t) {
            val f = (t - a.t) / (b.t - a.t)
            return Color(
                (a.r + (b.r - a.r) * f).roundToInt(),
                (a.g + (b.g - a.g) * f).roundToInt(),
                (a.b + (b.b - a.b) * f).roundToInt(),
            )
        }
    }
    val last = stops.last()
    return Color(last.r, last.g, last.b)
}

// ---------- 天气图标(与 web qweather-icons 字体及 .qi-<code> unicode 映射完全一致) ----------

private data class QWeatherRun(val start: Int, val end: Int, val codepoint: Int)

/**
 * qweather-icons 数字图标码到 unicode 字形的压缩分段(来自 qweather-icons.json，共 443 个)。
 * 分段内代码与字形码均连续递增，避免在源码里堆 443 行映射；非数字的 -fill 变体接口不会下发。
 */
private val QWEATHER_RUNS = listOf(
    QWeatherRun(100, 104, 61697),
    QWeatherRun(150, 153, 61702),
    QWeatherRun(300, 318, 61706),
    QWeatherRun(350, 351, 61725),
    QWeatherRun(399, 410, 61727),
    QWeatherRun(456, 457, 61739),
    QWeatherRun(499, 504, 61741),
    QWeatherRun(507, 515, 61747),
    QWeatherRun(800, 807, 61756),
    QWeatherRun(900, 901, 61764),
    QWeatherRun(999, 999, 61766),
    QWeatherRun(1001, 1069, 61767),
    QWeatherRun(1071, 1082, 61836),
    QWeatherRun(1084, 1089, 61848),
    QWeatherRun(1201, 1219, 62149),
    QWeatherRun(1221, 1221, 62168),
    QWeatherRun(1241, 1251, 62169),
    QWeatherRun(1271, 1274, 62198),
    QWeatherRun(1601, 1607, 61857),
    QWeatherRun(1608, 1610, 61964),
    QWeatherRun(1701, 1703, 61864),
    QWeatherRun(1704, 1710, 62221),
    QWeatherRun(1801, 1805, 61967),
    QWeatherRun(2001, 2007, 61867),
    QWeatherRun(2029, 2033, 61972),
    QWeatherRun(2050, 2051, 61977),
    QWeatherRun(2052, 2054, 61895),
    QWeatherRun(2070, 2085, 61979),
    QWeatherRun(2100, 2109, 61995),
    QWeatherRun(2111, 2111, 62005),
    QWeatherRun(2120, 2135, 62006),
    QWeatherRun(2150, 2166, 62022),
    QWeatherRun(2167, 2167, 62228),
    QWeatherRun(2190, 2193, 62039),
    QWeatherRun(2200, 2205, 62180),
    QWeatherRun(2207, 2218, 62186),
    QWeatherRun(2300, 2309, 62043),
    QWeatherRun(2311, 2328, 62053),
    QWeatherRun(2330, 2333, 62071),
    QWeatherRun(2341, 2341, 62075),
    QWeatherRun(2343, 2343, 62076),
    QWeatherRun(2345, 2346, 62077),
    QWeatherRun(2348, 2400, 62079),
    QWeatherRun(2409, 2409, 62132),
    QWeatherRun(2411, 2426, 62133),
    QWeatherRun(2501, 2502, 62202),
    QWeatherRun(2521, 2532, 62204),
    QWeatherRun(2550, 2554, 62216),
    QWeatherRun(9999, 9999, 61899),
)

private val QWEATHER_GLYPHS: Map<Int, Int> by lazy {
    buildMap {
        for (run in QWEATHER_RUNS) {
            for (code in run.start..run.end) {
                put(code, run.codepoint + (code - run.start))
            }
        }
    }
}

/** 按和风图标码取字体字形；未知代码回退到 9999(通用未知图标)，与 web 降级视觉一致。 */
internal fun qweatherGlyph(code: String?): String {
    val n = code?.trim()?.toIntOrNull()
    val cp = n?.let { QWEATHER_GLYPHS[it] } ?: QWEATHER_GLYPHS[9999] ?: 0xF101
    return String(Character.toChars(cp))
}

/** 天气图标字形(兼容旧调用名；页面统一通过 qweatherGlyph 渲染字体)。 */
internal fun weatherIcon(code: String?): String = qweatherGlyph(code)

/** 预警信号图标码：仅 1001-1089 / 2001-2099 使用专属图标，其余回退 9999(对齐 web utils/dict.js)。 */
internal fun warnIconCode(code: String?): String {
    val c = code?.trim().orEmpty()
    return if (Regex("""^(10\d{2}|20\d{2})$""").matches(c)) c else "9999"
}

internal fun warnGlyph(code: String?): String = qweatherGlyph(warnIconCode(code))

// ---------- 晨昏几何(对齐 web utils/terminator.js;纯几何,天文由后端 sun-info 裁决) ----------

internal const val MAP_W = 720f
internal const val MAP_H = 288f
internal const val MAP_LNG_MIN = -180.0
internal const val MAP_LNG_MAX = 180.0
internal const val MAP_LAT_MIN = -60.0
internal const val MAP_LAT_MAX = 84.0

internal val STAGE_ORDER = listOf("day", "civil", "nautical", "astronomical", "night")

internal val TWILIGHT_KEYS = listOf(
    "astronomicalDawn",
    "nauticalDawn",
    "civilDawn",
    "sunrise",
    "solarNoon",
    "sunset",
    "civilDusk",
    "nauticalDusk",
    "astronomicalDusk",
)

internal val SUN_KEYS = listOf("sunrise", "solarNoon", "sunset")

internal fun stageColor(stage: String): Color = when (stage) {
    "day" -> Color(0xFFC9A227)
    "civil" -> Color(0xFFE0862F)
    "nautical" -> Color(0xFF4A90D9)
    "astronomical" -> Color(0xFF3A5F9E)
    else -> Color(0xFF7A6B5A)
}

internal fun stageLabel(stage: String): String = when (stage) {
    "day" -> "白天"
    "civil" -> "民用晨昏"
    "nautical" -> "航海晨昏"
    "astronomical" -> "天文晨昏"
    else -> "夜间"
}

internal fun twilightLabel(key: String): String = when (key) {
    "sunrise" -> "日出"
    "sunset" -> "日落"
    "solarNoon" -> "太阳正午"
    "civilDawn" -> "民用晨光始"
    "nauticalDawn" -> "航海晨光始"
    "astronomicalDawn" -> "天文晨光始"
    "civilDusk" -> "民用昏影终"
    "nauticalDusk" -> "航海昏影终"
    "astronomicalDusk" -> "天文昏影终"
    "moonrise" -> "月出"
    "moonset" -> "月落"
    else -> key
}

internal fun astroTimeOf(astro: SunInfo?, key: String): String = when (key) {
    "sunrise" -> astro?.sunrise
    "sunset" -> astro?.sunset
    "solarNoon" -> astro?.solarNoon
    "civilDawn" -> astro?.civilDawn
    "civilDusk" -> astro?.civilDusk
    "nauticalDawn" -> astro?.nauticalDawn
    "nauticalDusk" -> astro?.nauticalDusk
    "astronomicalDawn" -> astro?.astronomicalDawn
    "astronomicalDusk" -> astro?.astronomicalDusk
    "moonrise" -> astro?.moonrise
    "moonset" -> astro?.moonset
    else -> null
}.orEmpty()

internal fun parseHm(value: String?): Int? {
    val m = Regex("""^(\d{1,2}):(\d{2})$""").find(value.orEmpty().trim()) ?: return null
    return m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
}

internal data class TwilightEvent(val key: String, val time: String, val remaining: Int, val tomorrow: Boolean = false)

internal fun nextTwilightEvent(astro: SunInfo?, nowMinutes: Int, now: Long): TwilightEvent? {
    if (astro == null) return null
    astro.twilightEvents?.let { events ->
        val event = events.firstOrNull { it.epochMillis > now } ?: return null
        val midnight = astro.nextMidnight?.epochMillis
        val tomorrow = midnight != null && now < midnight && event.epochMillis >= midnight
        val remaining = (event.epochMillis / 60_000L - now / 60_000L).toInt()
        return TwilightEvent(event.key, event.time, remaining, tomorrow)
    }
    for (key in TWILIGHT_KEYS) {
        val time = astroTimeOf(astro, key)
        val minutes = parseHm(time) ?: continue
        if (minutes > nowMinutes) return TwilightEvent(key, time, minutes - nowMinutes)
    }
    return null
}

private const val RAD = Math.PI / 180.0

internal data class SunPos(val altitude: Double, val azimuth: Double)

/** 对齐 Web solarSamples.js 的日表取样与 windowLight.js 的晨暮阈值。 */
internal fun SunInfo.isNightAt(epochMillis: Long): Boolean? {
    val samples = timeline.ifEmpty { slots }
    val start = samples.firstOrNull()?.epochMillis ?: return null
    val slotMs = 300_000L
    val elapsed = epochMillis - start
    if (elapsed < 0 || elapsed >= samples.size * slotMs) return null
    val index = (elapsed / slotMs).toInt()
    val first = samples[index]
    val second = samples.getOrNull(index + 1) ?: nextMidnight ?: return first.altitude < -0.833
    val t = (elapsed % slotMs).toDouble() / slotMs
    val altitude = first.altitude + (second.altitude - first.altitude) * t
    return altitude < -0.833
}

internal fun solarPosition(lat: Double, lng: Double, subsolar: SolarSubsolar): SunPos {
    val latR = lat * RAD
    val decR = subsolar.lat * RAD
    val hR = (lng - subsolar.lng) * RAD
    val sinAlt = (Math.sin(latR) * Math.sin(decR) + Math.cos(latR) * Math.cos(decR) * Math.cos(hR)).coerceIn(-1.0, 1.0)
    val alt = Math.asin(sinAlt)
    val cosAlt = Math.cos(alt)
    if (abs(cosAlt) < 1e-10) return SunPos(alt / RAD, 0.0)
    val east = -Math.cos(decR) * Math.sin(hR)
    val north = Math.cos(latR) * Math.sin(decR) - Math.sin(latR) * Math.cos(decR) * Math.cos(hR)
    val az = Math.atan2(east, north) / RAD
    return SunPos(alt / RAD, if (az < 0) az + 360 else az)
}

internal fun twilightStage(altitude: Double): String = when {
    altitude > -0.833 -> "day"
    altitude > -6 -> "civil"
    altitude > -12 -> "nautical"
    altitude > -18 -> "astronomical"
    else -> "night"
}

internal fun normLng(lng: Double): Double {
    var v = ((lng % 360) + 360) % 360
    if (v > 180) v -= 360
    return v
}

internal fun driftSubsolar(subsolar: SolarSubsolar, elapsedMinutes: Double): SolarSubsolar =
    SolarSubsolar(lat = subsolar.lat, lng = normLng(subsolar.lng - 0.25 * elapsedMinutes))

internal fun projectToMapX(lng: Double): Float =
    (((lng - MAP_LNG_MIN) / (MAP_LNG_MAX - MAP_LNG_MIN)) * MAP_W).toFloat()

internal fun projectToMapY(lat: Double): Float =
    (((MAP_LAT_MAX - lat) / (MAP_LAT_MAX - MAP_LAT_MIN)) * MAP_H).toFloat()

internal fun unprojectLng(x: Float): Double = MAP_LNG_MIN + (x / MAP_W) * (MAP_LNG_MAX - MAP_LNG_MIN)

internal fun unprojectLat(y: Float): Double = MAP_LAT_MAX - (y / MAP_H) * (MAP_LAT_MAX - MAP_LAT_MIN)
