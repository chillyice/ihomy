package top.ihomy.app.nativeclient.features.health

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.decodeFromJsonElement
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// ===================== 接口模型(只保留页面消费的字段,未知字段忽略) =====================

@Serializable
internal data class HealthReport(
    val latestDate: String? = null,
    val anchorDate: String? = null,
    val generatedAt: String? = null,
    val cards: List<HealthReportCardData> = emptyList(),
)

// 所选日期或所选卡片可能没有数据。服务端 latestDate 非空时仍应保留日期切换和自定义入口。
internal fun HealthReport.hasSyncedData(): Boolean = !latestDate.isNullOrBlank() || cards.any { it.hasData }

@Serializable
internal data class HealthReportCardData(
    val id: String = "",
    val hasData: Boolean = false,
    val metric: String? = null,
    val unit: String? = null,
    val date: String? = null,
    val from: String? = null,
    val to: String? = null,
    val total: Double? = null,
    val avg: Double? = null,
    val latest: Double? = null,
    val change: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val ok: Boolean? = null,
    val sleep: HealthSleepNight? = null,
    val stages: List<HealthSleepStage> = emptyList(),
    val points: List<HealthReportPoint> = emptyList(),
    /** 序列卡是 [{date,value}],提醒卡是 [{metric,level,...}];两种形状同名,按卡片 id 分开解 */
    val items: JsonElement? = null,
)

@Serializable
internal data class HealthReportPoint(
    val startTime: String? = null,
    val value: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
)

@Serializable
internal data class HealthSeriesItem(
    val date: String? = null,
    val value: Double? = null,
)

@Serializable
internal data class HealthAlertItem(
    val metric: String = "",
    val level: String = "",
    val value: Double? = null,
    val unit: String? = null,
    val refLow: Double? = null,
    val refHigh: Double? = null,
    val baseline: Double? = null,
    val reason: String? = null,
)

internal fun HealthReportCardData.seriesItems(): List<HealthSeriesItem> {
    val raw = items ?: return emptyList()
    if (raw is JsonNull) return emptyList()
    return runCatching {
        ApiEnvelopeParser.json.decodeFromJsonElement<List<HealthSeriesItem>>(raw)
    }.getOrDefault(emptyList())
}

internal fun HealthReportCardData.alertItems(): List<HealthAlertItem> {
    val raw = items ?: return emptyList()
    if (raw is JsonNull) return emptyList()
    return runCatching {
        ApiEnvelopeParser.json.decodeFromJsonElement<List<HealthAlertItem>>(raw)
    }.getOrDefault(emptyList())
}

@Serializable
internal data class HealthSleepNight(
    val id: Long = 0,
    val sleepDate: String? = null,
    val kind: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val totalMin: Int? = null,
    val deepMin: Int? = null,
    val lightMin: Int? = null,
    val remMin: Int? = null,
    val awakeMin: Int? = null,
    // FamilyHealthSleep.stageLevel 是分期精度枚举，报表、睡眠列表和公开快照共用。
    val stageLevel: String? = null,
    val source: String? = null,
    val provider: String? = null,
)

@Serializable
internal data class HealthSleepStage(
    val stage: String = "",
    val startTime: String? = null,
    val endTime: String? = null,
    val durationMin: Int? = null,
)

@Serializable
internal data class HealthSleepListResponse(
    val items: List<HealthSleepNight> = emptyList(),
)

@Serializable
internal data class HealthSleepStagesResponse(
    val sleep: HealthSleepNight? = null,
    val stages: List<HealthSleepStage> = emptyList(),
)

@Serializable
internal data class HealthSleepBucket(
    val date: String? = null,
    val totalMin: Int? = null,
    val nights: Int? = null,
    val month: String? = null,
    val avgMin: Int? = null,
)

@Serializable
internal data class HealthSleepStatsResponse(
    val bucket: String? = null,
    val buckets: List<HealthSleepBucket> = emptyList(),
)

@Serializable
internal data class HealthMetricPoint(
    val date: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val value: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val count: Int? = null,
)

@Serializable
internal data class HealthMetricResponse(
    val metric: String? = null,
    val unit: String? = null,
    val period: String? = null,
    val bucket: String? = null,
    val points: List<HealthMetricPoint> = emptyList(),
)

@Serializable
internal data class HealthWorkoutItem(
    val id: Long = 0,
    val type: String = "",
    val startTime: String? = null,
    val endTime: String? = null,
    val durationMin: Double? = null,
    val distanceKm: Double? = null,
    val energyKcal: Double? = null,
    val avgHr: Double? = null,
    val source: String? = null,
    val provider: String? = null,
)

@Serializable
internal data class HealthWorkoutResponse(
    val items: List<HealthWorkoutItem> = emptyList(),
)

@Serializable
internal data class HealthConsent(
    val reproductive: Boolean = false,
)

@Serializable
internal data class HealthShareItem(
    val id: Long = 0,
    val token: String = "",
    val path: String? = null,
    val cards: List<String> = emptyList(),
    val includeSensitive: Boolean = false,
    val anchorDate: String? = null,
    val createdAt: String? = null,
    val expireAt: String? = null,
    val remainingDays: Int = 0,
    val viewCount: Int = 0,
    val lastViewedAt: String? = null,
)

@Serializable
internal data class HealthSharePayload(
    val cards: List<String>,
    val includeSensitive: Boolean,
    val date: String? = null,
)

@Serializable
internal data class HealthTokenItem(
    val id: Long = 0,
    val name: String? = null,
    val tokenPrefix: String? = null,
    val lastUsedAt: String? = null,
    val lastIngestAt: String? = null,
    val revoked: Boolean = false,
    val createdAt: String? = null,
)

@Serializable
internal data class HealthIngestResult(
    val accepted: Int? = null,
    val duplicated: Int? = null,
    val rejected: Int? = null,
    val skipped: Int? = null,
    val at: String? = null,
    val provider: String? = null,
    val firstReason: String? = null,
    val rejectedDetail: List<HealthIngestRejectedDetail> = emptyList(),
)

@Serializable
internal data class HealthIngestRejectedDetail(
    val index: Int = 0,
    val metric: String? = null,
    val reason: String? = null,
)

@Serializable
internal data class HealthTokenListResponse(
    val tokens: List<HealthTokenItem> = emptyList(),
    val lastResult: HealthIngestResult? = null,
)

@Serializable
internal data class HealthTokenCreatePayload(
    val name: String? = null,
)

@Serializable
internal data class HealthTokenCreateResponse(
    val id: Long = 0,
    val name: String? = null,
    val token: String = "",
    val tokenPrefix: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class HealthConsentPayload(
    val reproductive: Boolean,
    val clearData: Boolean = false,
)

@Serializable
internal data class HealthConsentSaveResult(
    val reproductive: Boolean = false,
    val removed: Int = 0,
)

@Serializable
internal data class HealthClearDataResult(
    val stages: Int = 0,
    val sleeps: Int = 0,
    val samples: Int = 0,
    val workouts: Int = 0,
)

@Serializable
internal data class HealthViewLogItem(
    val id: Long = 0,
    val viewerId: Long? = null,
    val viewerName: String? = null,
    val anonymous: Boolean = false,
    val viewerIp: String? = null,
    val scope: String? = null,
    val metric: String? = null,
    val fromDate: String? = null,
    val toDate: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class HealthPingResult(
    val userId: Long? = null,
    val username: String? = null,
    val familyId: Long? = null,
    val tokenPrefix: String? = null,
    val lastUsedAt: String? = null,
    val lastIngestAt: String? = null,
)

@Serializable
internal data class HealthIngestSample(
    val metric: String = "",
    val period: String? = null,
    val date: String? = null,
    val at: String? = null,
    val start: String? = null,
    val end: String? = null,
    val value: Double? = null,
    val avg: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val count: Int? = null,
    val source: String? = null,
    val sourceApp: String? = null,
)

@Serializable
internal data class HealthIngestSleep(
    val start: String = "",
    val end: String = "",
    val stage: String = "",
    val source: String? = null,
    val sourceApp: String? = null,
)

@Serializable
internal data class HealthIngestWorkout(
    val type: String = "",
    val start: String = "",
    val end: String = "",
    val durationMin: Double? = null,
    val distanceKm: Double? = null,
    val energyKcal: Double? = null,
    val avgHr: Double? = null,
    val source: String? = null,
    val sourceApp: String? = null,
)

@Serializable
internal data class HealthIngestPayload(
    val provider: String = "",
    val timezone: String = "+08:00",
    val samples: List<HealthIngestSample> = emptyList(),
    val sleep: List<HealthIngestSleep> = emptyList(),
    val workouts: List<HealthIngestWorkout> = emptyList(),
)

@Serializable
internal data class HealthShareInfo(
    val ownerName: String? = null,
    val ownerAvatar: String? = null,
    val cards: List<String> = emptyList(),
    val includeSensitive: Boolean = false,
    val createdAt: String? = null,
    val expireAt: String? = null,
)

@Serializable
internal data class HealthSharedResponse(
    val report: HealthReport? = null,
    val share: HealthShareInfo? = null,
)

// ===================== 指标目录 =====================

internal data class MetricDef(
    val code: String,
    val period: String,
    val unit: String,
    val digits: Int,
    val label: String,
)

private fun metric(code: String, period: String, unit: String, digits: Int, label: String) =
    MetricDef(code, period, unit, digits, label)

private val HEALTH_METRICS: List<MetricDef> = listOf(
    metric("SLEEP", "SESSION", "min", 0, "睡眠"),
    metric("STEPS", "DAY", "", 0, "步数"),
    metric("DISTANCE", "DAY", "km", 1, "距离"),
    metric("ACTIVE_ENERGY", "DAY", "kcal", 0, "活动能量"),
    metric("TOTAL_ENERGY", "DAY", "kcal", 0, "总能量"),
    metric("FLIGHTS", "DAY", "", 0, "爬楼层数"),
    metric("EXERCISE_MIN", "DAY", "min", 0, "锻炼时长"),
    metric("STAND_HOUR", "DAY", "h", 1, "站立小时"),
    metric("STAND_TIME_MIN", "DAY", "min", 0, "站立分钟"),
    metric("MINDFUL_MIN", "DAY", "min", 0, "正念"),
    metric("HEART_RATE", "POINT", "bpm", 0, "心率"),
    metric("RESTING_HR", "DAY", "bpm", 0, "静息心率"),
    metric("HEART_RATE_RECOVERY", "DAY", "bpm", 0, "运动后 1 分钟心率恢复"),
    metric("HRV", "DAY", "ms", 0, "心率变异性"),
    metric("SPO2", "POINT", "%", 0, "血氧"),
    metric("RESP_RATE", "DAY", "次/分", 1, "呼吸频率"),
    metric("BODY_TEMP", "POINT", "°C", 1, "体温"),
    metric("BASAL_TEMP", "DAY", "°C", 2, "基础体温"),
    metric("BLOOD_GLUCOSE", "POINT", "mmol/L", 1, "血糖"),
    metric("BP_SYSTOLIC", "POINT", "mmHg", 0, "收缩压"),
    metric("BP_DIASTOLIC", "POINT", "mmHg", 0, "舒张压"),
    metric("WEIGHT", "POINT", "kg", 1, "体重"),
    metric("BODY_FAT", "POINT", "%", 1, "体脂率"),
    metric("BMI", "POINT", "", 1, "体质指数"),
    metric("HEIGHT", "POINT", "cm", 0, "身高"),
    metric("WAIST", "POINT", "cm", 1, "腰围"),
    metric("WALKING_SPEED", "DAY", "km/h", 1, "步行速度"),
    metric("WALKING_STEP_LENGTH", "DAY", "cm", 1, "步行步长"),
    metric("WALKING_DOUBLE_SUPPORT", "DAY", "%", 1, "双脚支撑时间"),
    metric("WALKING_ASYMMETRY", "DAY", "%", 1, "步行不对称"),
    metric("WALKING_STEADINESS", "DAY", "%", 1, "步行稳定性"),
    metric("HEADPHONE_AUDIO", "DAY", "dB", 0, "耳机音量"),
    metric("AMBIENT_AUDIO", "DAY", "dB", 0, "环境音量"),
    metric("VO2MAX", "DAY", "ml/kg/min", 1, "最大摄氧量"),
    metric("RUNNING_SPEED", "DAY", "km/h", 2, "跑步速度"),
    metric("RUNNING_POWER", "DAY", "W", 0, "跑步功率"),
    metric("RUNNING_STRIDE_LENGTH", "DAY", "m", 2, "跑步步长"),
    metric("RUNNING_GROUND_CONTACT_TIME", "DAY", "ms", 0, "跑步触地时间"),
    metric("RUNNING_VERTICAL_OSCILLATION", "DAY", "cm", 1, "跑步垂直振幅"),
    metric("RUNNING_CADENCE", "DAY", "步/分", 0, "跑步步频"),
)

private val METRIC_BY_CODE: Map<String, MetricDef> = HEALTH_METRICS.associateBy { it.code }

internal fun metricDef(code: String?): MetricDef? = METRIC_BY_CODE[code?.uppercase(Locale.US).orEmpty()]

internal fun metricName(code: String?): String = metricDef(code)?.label ?: code.orEmpty()

internal fun periodOf(code: String?): String = metricDef(code)?.period ?: "DAY"

private fun metricUnit(code: String?): String = metricDef(code)?.unit.orEmpty()

internal fun formatMetric(code: String?, value: Number?): String {
    if (value == null) return "—"
    val num = value.toDouble()
    if (!num.isFinite()) return "—"
    val digits = metricDef(code)?.digits ?: 0
    return String.format(Locale.US, "%.${digits}f", num)
}

internal fun withUnit(code: String?, text: String): String {
    val unit = metricUnit(code)
    if (unit.isEmpty() || text == "—") return text
    return "$text $unit"
}

internal val TAB_METRICS: Map<String, List<String>> = mapOf(
    "ACTIVITY" to listOf(
        "STEPS", "DISTANCE", "ACTIVE_ENERGY", "TOTAL_ENERGY", "EXERCISE_MIN", "STAND_TIME_MIN",
        "STAND_HOUR", "MINDFUL_MIN", "FLIGHTS", "WALKING_SPEED", "WALKING_STEP_LENGTH",
        "WALKING_DOUBLE_SUPPORT", "WALKING_ASYMMETRY", "WALKING_STEADINESS", "RUNNING_SPEED",
        "RUNNING_POWER", "RUNNING_STRIDE_LENGTH", "RUNNING_CADENCE", "RUNNING_GROUND_CONTACT_TIME",
        "RUNNING_VERTICAL_OSCILLATION",
    ),
    "VITAL" to listOf(
        "HEART_RATE", "RESTING_HR", "HEART_RATE_RECOVERY", "HRV", "SPO2", "BODY_TEMP", "BASAL_TEMP",
        "BLOOD_GLUCOSE", "BP_SYSTOLIC", "BP_DIASTOLIC", "RESP_RATE", "VO2MAX", "HEADPHONE_AUDIO",
        "AMBIENT_AUDIO",
    ),
    "BODY" to listOf("WEIGHT", "BODY_FAT", "BMI", "HEIGHT", "WAIST"),
)

internal val WORKOUT_LABELS: Map<String, String> = mapOf(
    "WALKING" to "步行",
    "RUNNING" to "跑步",
    "CYCLING" to "骑行",
    "HIKING" to "徒步",
    "SWIMMING" to "游泳",
    "BADMINTON" to "羽毛球",
    "BASKETBALL" to "篮球",
    "FOOTBALL" to "足球",
    "STRENGTH" to "力量训练",
    "YOGA" to "瑜伽",
    "CARDIO" to "有氧训练",
    "MIND_BODY" to "身心练习",
    "OTHER" to "其他运动",
)

internal fun workoutLabel(code: String?): String {
    val key = code?.uppercase(Locale.US).orEmpty()
    return WORKOUT_LABELS[key] ?: key.ifEmpty { "—" }
}

// ===================== 睡眠分期与报表卡片目录 =====================

internal data class SleepStageDef(val code: String, val label: String)

internal val SLEEP_STAGES: List<SleepStageDef> = listOf(
    SleepStageDef("AWAKE", "清醒"),
    SleepStageDef("REM", "快速眼动"),
    SleepStageDef("LIGHT", "核心睡眠"),
    SleepStageDef("DEEP", "深睡"),
    SleepStageDef("INBED", "在床"),
    SleepStageDef("UNKNOWN", "未分期"),
)

internal fun stageName(code: String?): String {
    val key = code?.uppercase(Locale.US).orEmpty()
    return SLEEP_STAGES.firstOrNull { it.code == key }?.label ?: "未分期"
}

internal data class ReportCardMeta(
    val id: String,
    val title: String,
    val sensitive: Boolean,
    val group: String,
    val detailTab: String? = null,
    val detailMetric: String? = null,
)

internal val HEALTH_REPORT_CARDS: List<ReportCardMeta> = listOf(
    ReportCardMeta("sleep_last", "最近一晚睡眠", false, "sleep", "sleep"),
    ReportCardMeta("steps_7d", "近 7 天步数", false, "activity", "activity", "STEPS"),
    ReportCardMeta("energy_7d", "近 7 天活动消耗", false, "activity", "activity", "ACTIVE_ENERGY"),
    ReportCardMeta("hr_day", "最近一天心率", false, "vitals", "vitals", "HEART_RATE"),
    ReportCardMeta("alerts", "异常提醒", false, "alerts"),
    ReportCardMeta("sleep_7d", "近 7 天睡眠", false, "sleep", "sleep"),
    ReportCardMeta("exercise_7d", "近 7 天锻炼时长", false, "activity", "activity", "EXERCISE_MIN"),
    ReportCardMeta("distance_7d", "近 7 天距离", false, "activity", "activity", "DISTANCE"),
    ReportCardMeta("resting_hr_7d", "近 7 天静息心率", false, "vitals", "vitals", "RESTING_HR"),
    ReportCardMeta("hrv_7d", "近 7 天心率变异性", false, "vitals", "vitals", "HRV"),
    ReportCardMeta("spo2_day", "最近一天血氧", false, "vitals", "vitals", "SPO2"),
    ReportCardMeta("weight_trend", "体重趋势", false, "body", "body", "WEIGHT"),
    ReportCardMeta("menstrual_7d", "近 7 天经期", true, "body"),
)

internal val REPORT_CARD_BY_ID: Map<String, ReportCardMeta> = HEALTH_REPORT_CARDS.associateBy { it.id }

internal val CARD_GROUPS: List<String> = listOf("sleep", "activity", "vitals", "body", "alerts")

internal val DEFAULT_CARDS: List<String> = listOf("sleep_last", "steps_7d", "energy_7d", "hr_day", "alerts")

internal const val MAX_CARDS = 13

internal fun cardMeta(id: String?): ReportCardMeta? = REPORT_CARD_BY_ID[id.orEmpty()]

internal fun cardTitle(id: String?): String = cardMeta(id)?.title ?: id.orEmpty()

internal fun isSensitiveCard(id: String?): Boolean = cardMeta(id)?.sensitive == true

// 分享不能套用报表的默认卡片，否则清空选择会意外分享其他指标。
internal fun shareableCards(ids: List<String>, allowSensitive: Boolean): List<String> =
    ids.distinct().filter { it in REPORT_CARD_BY_ID && (allowSensitive || !isSensitiveCard(it)) }.take(MAX_CARDS)

internal fun groupLabel(group: String): String = when (group) {
    "sleep" -> "睡眠"
    "activity" -> "活动"
    "vitals" -> "体征"
    "body" -> "身体"
    "alerts" -> "提醒"
    else -> group
}

internal fun sanitizeCards(raw: List<String>): List<String> {
    val out = mutableListOf<String>()
    for (id in raw) {
        if (REPORT_CARD_BY_ID.containsKey(id) && id !in out && out.size < MAX_CARDS) out.add(id)
    }
    return if (out.isEmpty()) DEFAULT_CARDS else out
}

internal fun parseCardsPref(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return DEFAULT_CARDS
    return runCatching {
        val element = ApiEnvelopeParser.json.parseToJsonElement(raw)
        val list = ApiEnvelopeParser.json.decodeFromJsonElement<List<String>>(element)
        sanitizeCards(list)
    }.getOrDefault(DEFAULT_CARDS)
}

internal fun providerText(provider: String?): String = when (provider) {
    "SHORTCUT" -> "iOS 快捷指令"
    "HEALTH_CONNECT" -> "Android 健康连接"
    "IOS_NATIVE" -> "手机应用直连"
    else -> provider.orEmpty()
}

// ===================== 日期与范围(与 Web healthRange.js 同口径) =====================

internal const val MAX_RANGE_DAYS = 366
internal const val SESSION_MAX_DAYS = 62
internal const val POINT_BUCKET_DAYS = 2

internal data class DayRange(val key: String, val days: Int, val from: String, val to: String)

internal data class RangePreset(val key: String, val days: Int)

internal val RANGE_PRESETS: List<RangePreset> = listOf(
    RangePreset("today", 1),
    RangePreset("d7", 7),
    RangePreset("d14", 14),
    RangePreset("d30", 30),
    RangePreset("d90", 90),
    RangePreset("d365", 365),
)

internal val SLEEP_PRESETS: List<Pair<String, Int>> = listOf(
    "night" to 0,
    "d7" to 7,
    "d30" to 30,
    "d90" to 90,
    "d365" to 365,
)

internal fun todayIso(): String = LocalDate.now().toString()

internal fun parseIsoDate(value: String?): LocalDate? {
    val raw = value?.take(10).orEmpty()
    if (raw.isEmpty()) return null
    return runCatching { LocalDate.parse(raw) }.getOrNull()
}

internal fun shiftDay(offset: Int, base: String?): String {
    val d = parseIsoDate(base) ?: LocalDate.now()
    return d.plusDays(offset.toLong()).toString()
}

internal fun spanDays(from: String?, to: String?): Int {
    val a = parseIsoDate(from) ?: LocalDate.now()
    val b = parseIsoDate(to) ?: LocalDate.now()
    return (abs(ChronoUnit.DAYS.between(a, b)) + 1).toInt().coerceAtLeast(1)
}

internal fun presetRange(days: Int, today: String): Pair<String, String> {
    val end = parseIsoDate(today) ?: LocalDate.now()
    val n = max(1, days)
    val start = end.minusDays((n - 1).toLong())
    return start.toString() to end.toString()
}

internal data class ClampedRange(val from: String, val to: String, val clamped: Boolean)

internal fun clampRange(from: String?, to: String?, today: String): ClampedRange {
    var a = from?.take(10).orEmpty()
    var b = to?.take(10).orEmpty()
    val now = today.take(10)
    if (a.isEmpty() && b.isEmpty()) {
        val p = presetRange(14, now)
        return ClampedRange(p.first, p.second, clamped = false)
    }
    if (a.isEmpty()) a = b
    if (b.isEmpty()) b = a
    if (a > b) {
        val t = a
        a = b
        b = t
    }
    var clamped = false
    if (b > now) {
        b = now
        clamped = true
    }
    if (a > b) {
        a = b
        clamped = true
    }
    if (spanDays(a, b) > MAX_RANGE_DAYS) {
        a = shiftDay(-(MAX_RANGE_DAYS - 1), b)
        clamped = true
    }
    return ClampedRange(a, b, clamped)
}

internal fun bucketFor(period: String, from: String, to: String): String {
    if (period != "POINT") return "DAY"
    return if (spanDays(from, to) > POINT_BUCKET_DAYS) "DAY" else "POINT"
}

internal fun dateGrid(from: String, to: String): List<String> {
    val start = parseIsoDate(from) ?: return emptyList()
    val end = parseIsoDate(to) ?: return emptyList()
    if (start > end) return emptyList()
    val out = mutableListOf<String>()
    var cur = start
    while (cur <= end) {
        out.add(cur.toString())
        cur = cur.plusDays(1)
    }
    return out
}

internal fun makeRange(key: String, days: Int, today: String): DayRange {
    val p = presetRange(days, today)
    return DayRange(key, days, p.first, p.second)
}

internal fun makeSleepRange(key: String, today: String): DayRange {
    val days = if (key == "night") 3 else SLEEP_PRESETS.firstOrNull { it.first == key }?.second ?: 30
    val p = presetRange(days, today)
    return DayRange(key, days, p.first, p.second)
}

/** 月网格标签:中文固定「N月」,对应 Web Intl short */
internal fun monthLabel(ym: String): String {
    val m = ym.take(7)
    val d = parseIsoDate(m + "-01") ?: return m
    return "${d.monthValue}月"
}

// ===================== 时间与文案 =====================

private val TIME_IN_TEXT = Regex("""[T ](\d{2}):(\d{2})""")
private val DAY_IN_TEXT = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

internal fun clockText(value: String?): String {
    if (value.isNullOrBlank()) return "—"
    val m = TIME_IN_TEXT.find(value)
    if (m != null) return "${m.groupValues[1]}:${m.groupValues[2]}"
    val ms = parseTimeMillis(value) ?: return "—"
    val z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return String.format(Locale.US, "%02d:%02d", z.hour, z.minute)
}

internal fun dayLabel(date: String?): String {
    if (date.isNullOrBlank()) return ""
    val m = DAY_IN_TEXT.find(date)
    if (m != null) {
        val month = m.groupValues[2].toIntOrNull() ?: 0
        val day = m.groupValues[3].toIntOrNull() ?: 0
        return "$month/$day"
    }
    val d = parseIsoDate(date)
    return if (d != null) "${d.monthValue}/${d.dayOfMonth}" else date
}

internal fun isoDateText(value: String?): String {
    if (value.isNullOrBlank()) return "—"
    return value.take(10)
}

internal fun sleepText(minutes: Number?): String {
    if (minutes == null) return "—"
    val raw = minutes.toDouble()
    if (!raw.isFinite()) return "—"
    val total = max(0, raw.roundToInt())
    val h = total / 60
    val m = total % 60
    return if (h > 0) "$h 小时 $m 分" else "$m 分钟"
}

private fun attemptDateParse(value: String): Long? {
    val s = value.trim()
    if (s.isEmpty()) return null
    runCatching { return Instant.parse(s).toEpochMilli() }
    runCatching { return OffsetDateTime.parse(s).toInstant().toEpochMilli() }
    runCatching {
        return LocalDateTime.parse(s.replace(' ', 'T'))
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }
    runCatching {
        return LocalDate.parse(s.take(10))
            .atTime(0, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }
    return null
}

internal fun parseTimeMillis(value: String?): Long? {
    val s = value?.trim().orEmpty()
    if (s.isEmpty()) return null
    return attemptDateParse(s)
}

/** 对应 Web formatDateTime:d.toLocaleString() 的本地时间文案,统一用 yyyy-MM-dd HH:mm。 */
internal fun healthDateTimeText(value: String?): String {
    val ms = parseTimeMillis(value) ?: return value?.take(16)?.replace('T', ' ') ?: "—"
    val z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return String.format(
        Locale.US,
        "%04d-%02d-%02d %02d:%02d",
        z.year,
        z.monthValue,
        z.dayOfMonth,
        z.hour,
        z.minute,
    )
}

// ===================== 通用数学 =====================

internal fun avgOf(values: List<Double?>): Double? {
    val list = values.filter { it != null && it.isFinite() }.map { it!! }
    return if (list.isEmpty()) null else list.sum() / list.size
}

// ===================== 趋势图几何(对应 healthChart.js,单位是 360×150 viewBox) =====================

internal const val CHART_W = 360f
internal const val CHART_H = 150f
internal const val CHART_PAD_L = 34f
internal const val CHART_PAD_R = 10f
internal const val CHART_PAD_T = 12f
internal const val CHART_PAD_B = 24f
internal const val CHART_INNER_W = CHART_W - CHART_PAD_L - CHART_PAD_R
internal const val CHART_INNER_H = CHART_H - CHART_PAD_T - CHART_PAD_B

internal fun chartAxisMax(values: List<Double>, floorValue: Float = 1f): Float {
    val positive = values.map { if (it.isFinite()) it else 0.0 }
    val maxVal = max(floorValue.toDouble(), positive.maxOrNull() ?: floorValue.toDouble())
    val pow = 10.0.pow(floor(log10(maxVal)))
    val n = maxVal / pow
    val step = when {
        n <= 1 -> 1.0
        n <= 2 -> 2.0
        n <= 5 -> 5.0
        else -> 10.0
    }
    val result = step * pow
    return ((result * 100.0).roundToInt() / 100.0).toFloat()
}

internal fun chartXAt(i: Int, n: Int): Float =
    if (n <= 1) CHART_PAD_L + CHART_INNER_W / 2f
    else CHART_PAD_L + CHART_INNER_W * i.toFloat() / (n - 1).toFloat()

internal fun chartYAt(v: Float, maxValue: Float): Float {
    val cap = if (maxValue == 0f) 1f else maxValue
    val clamped = v.coerceIn(0f, cap)
    return CHART_H - CHART_PAD_B - CHART_INNER_H * clamped / cap
}

internal data class GridLine(val y: Float, val label: String)

internal fun chartGridLines(maxValue: Float): List<GridLine> =
    listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { r ->
        val v = maxValue * r
        val label = if (maxValue >= 100f) {
            v.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.${if (maxValue >= 10f) 0 else 1}f", v)
        }
        GridLine(chartYAt(v, maxValue), label)
    }

internal data class XTick(val x: Float, val label: String)

internal fun chartXTicks(labels: List<String>, count: Int = 7): List<XTick> {
    val n = labels.size
    if (n == 0) return emptyList()
    val step = max(1, ceil(n.toDouble() / count).toInt())
    val idx = mutableListOf<Int>()
    var i = 0
    while (i < n) {
        idx.add(i)
        i += step
    }
    if (idx.lastOrNull() != n - 1) idx.add(n - 1)
    return idx.map { XTick(chartXAt(it, n), labels[it]) }
}

internal fun chartIndexAtX(x: Float, n: Int, mode: String): Int {
    if (n <= 0) return -1
    if (n == 1) return 0
    if (mode == "bar") {
        val slot = CHART_INNER_W / n
        val raw = floor((x - CHART_PAD_L) / slot).toInt()
        return raw.coerceIn(0, n - 1)
    }
    val ratio = (x - CHART_PAD_L) / CHART_INNER_W
    return (ratio * (n - 1)).roundToInt().coerceIn(0, n - 1)
}

internal fun chartSlotCenterX(i: Int, n: Int): Float {
    if (n <= 0) return CHART_PAD_L
    val slot = CHART_INNER_W / n
    return CHART_PAD_L + slot * i + slot / 2f
}

internal data class ChartBar(val i: Int, val x: Float, val y: Float, val w: Float, val h: Float)

internal fun chartBars(values: List<Double?>, maxValue: Float, ratio: Float = 0.55f): List<ChartBar> {
    val n = values.size
    if (n == 0) return emptyList()
    val slot = CHART_INNER_W / n
    val w = max(4f, slot * ratio)
    val out = mutableListOf<ChartBar>()
    values.forEachIndexed { i, raw ->
        if (raw == null || !raw.isFinite()) return@forEachIndexed
        val y = chartYAt(raw.toFloat(), maxValue)
        out.add(ChartBar(i, CHART_PAD_L + slot * i + (slot - w) / 2f, y, w, CHART_H - CHART_PAD_B - y))
    }
    return out
}

internal data class PointRun(val start: Int, val indices: List<Int>)

/** 折线有效点分段([null] 处断开) */
internal fun chartLineRuns(values: List<Double?>): List<PointRun> {
    val runs = mutableListOf<PointRun>()
    var cur = mutableListOf<Int>()
    fun flush() {
        if (cur.isNotEmpty()) {
            runs.add(PointRun(0, cur))
            cur = mutableListOf()
        }
    }
    values.forEachIndexed { i, raw ->
        if (raw == null || !raw.isFinite()) {
            flush()
        } else {
            cur.add(i)
        }
    }
    flush()
    return runs
}

internal data class ChartBand(val min: Double? = null, val max: Double? = null)

internal fun chartBandRuns(points: List<ChartBand?>): List<PointRun> {
    val runs = mutableListOf<PointRun>()
    var cur = mutableListOf<Int>()
    fun flush() {
        if (cur.size > 1) runs.add(PointRun(0, cur))
        cur = mutableListOf()
    }
    points.forEachIndexed { i, band ->
        val bandMin = band?.min
        val bandMax = band?.max
        if (bandMin == null || bandMax == null) {
            flush()
        } else {
            cur.add(i)
        }
    }
    flush()
    return runs
}

internal fun chartPointValues(
    mode: String,
    values: List<Double?>,
    points: List<ChartBand?>,
    scatterValues: List<Double?>,
): List<Double> {
    if (mode == "scatter") return emptyList()
    val pool = mutableListOf<Double>()
    values.forEach { if (it != null && it.isFinite()) pool.add(it) }
    points.forEach { band ->
        val maxV = band?.max
        if (maxV != null && maxV.isFinite()) pool.add(maxV)
    }
    return pool
}

// ===================== 睡眠几何(对应 healthChart.js 的睡眠部分) =====================

internal const val BED_MAX = 720f

internal fun bedtimeOffset(startTime: String?): Float? {
    val m = TIME_IN_TEXT.find(startTime.orEmpty()) ?: return null
    val mins = (m.groupValues[1].toIntOrNull() ?: return null) * 60 + (m.groupValues[2].toIntOrNull() ?: return null)
    return when {
        mins >= 18 * 60 -> (mins - 18 * 60).toFloat()
        mins <= 6 * 60 -> (mins + 6 * 60).toFloat()
        else -> null
    }
}

internal fun bedtimeTicks(): List<Pair<Float, String>> {
    val out = mutableListOf<Pair<Float, String>>()
    var v = 0
    while (v <= BED_MAX.toInt()) {
        val mins = (18 * 60 + v) % (24 * 60)
        out.add(v.toFloat() to String.format(Locale.US, "%02d:%02d", mins / 60, mins % 60))
        v += 120
    }
    return out
}

internal fun endOffset(endTime: String?): Int? {
    val m = TIME_IN_TEXT.find(endTime.orEmpty()) ?: return null
    var mins = (m.groupValues[1].toIntOrNull() ?: return null) * 60 + (m.groupValues[2].toIntOrNull() ?: return null)
    if (mins < 18 * 60) mins += 24 * 60
    return mins - 18 * 60
}

private fun clockFromOffset(offset: Int): String {
    val mins = ((18 * 60 + offset) % (24 * 60) + 24 * 60) % (24 * 60)
    return String.format(Locale.US, "%02d:%02d", mins / 60, mins % 60)
}

internal data class AvgClock(val bed: String?, val wake: String?, val nights: Int)

internal fun avgClock(nights: List<HealthSleepNight>): AvgClock {
    val beds = mutableListOf<Int>()
    val wakes = mutableListOf<Int>()
    for (n in nights) {
        bedtimeOffset(n.startTime)?.let { beds.add(it.roundToInt()) }
        endOffset(n.endTime)?.let { wakes.add(it) }
    }
    val bed = if (beds.isNotEmpty()) beds.sum().toDouble().div(beds.size).roundToInt() else null
    val wake = if (wakes.isNotEmpty()) wakes.sum().toDouble().div(wakes.size).roundToInt() else null
    return AvgClock(
        bed = bed?.let { clockFromOffset(it) },
        wake = wake?.let { clockFromOffset(it) },
        nights = beds.size,
    )
}

internal const val LANE_W = 360f
internal const val LANE_H = 160f
internal const val LANE_PAD_L = 48f
internal const val LANE_PAD_R = 10f
internal const val LANE_PAD_T = 8f
internal const val LANE_PAD_B = 22f
internal const val LANE_ROW_H = 30f
internal const val LANE_ROW_GAP = 2f
internal const val LANE_INNER_W = LANE_W - LANE_PAD_L - LANE_PAD_R
internal val LANE_ROWS = listOf("AWAKE", "REM", "LIGHT", "DEEP")

private const val MINUTE_MS = 60L * 1000L
private const val HOUR_MS = 60L * MINUTE_MS

internal data class SleepAxis(val from: Long, val to: Long) {
    val span: Long get() = to - from
}

private fun floorHour(ms: Long): Long {
    val z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return z.withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
}

private fun ceilHour(ms: Long): Long {
    val f = floorHour(ms)
    return if (f < ms) f + HOUR_MS else f
}

internal fun sleepAxis(startTime: String?, endTime: String?, stages: List<HealthSleepStage>): SleepAxis? {
    val valid = stages.filter { !it.startTime.isNullOrBlank() && !it.endTime.isNullOrBlank() }
    val starts = valid.mapNotNull { parseTimeMillis(it.startTime) }
    val ends = valid.mapNotNull { parseTimeMillis(it.endTime) }
    val t0 = parseTimeMillis(startTime) ?: starts.minOrNull()
    val t1 = parseTimeMillis(endTime) ?: ends.maxOrNull()
    if (t0 == null || t1 == null || t1 <= t0) return null
    val from = floorHour(t0 - 30 * MINUTE_MS)
    val to = ceilHour(t1 + 30 * MINUTE_MS)
    return SleepAxis(from, to)
}

internal data class LaneTick(val x: Float, val label: String)

internal fun sleepAxisTicks(axis: SleepAxis?): List<LaneTick> {
    if (axis == null || axis.span <= 0L) return emptyList()
    val stepH = if (axis.span > 12 * HOUR_MS) 2 else 1
    val out = mutableListOf<LaneTick>()
    var t = axis.from
    while (t <= axis.to) {
        val x = LANE_PAD_L + LANE_INNER_W * ((t - axis.from).toFloat() / axis.span.toFloat())
        val z = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())
        out.add(LaneTick(x, String.format(Locale.US, "%02d:00", z.hour)))
        t += stepH * HOUR_MS
    }
    return out
}

internal data class LaneBar(
    val code: String,
    val x: Float,
    val w: Float,
    val y: Float,
    val h: Float,
    val from: Long,
    val to: Long,
    val minutes: Int?,
)

internal fun sleepLaneBars(stages: List<HealthSleepStage>, axis: SleepAxis?): List<LaneBar> {
    if (axis == null || axis.span <= 0L) return emptyList()
    val out = mutableListOf<LaneBar>()
    for (s in stages) {
        val code = s.stage.uppercase(Locale.US)
        val row = LANE_ROWS.indexOf(code)
        if (row < 0) continue
        val a = parseTimeMillis(s.startTime) ?: continue
        val b = parseTimeMillis(s.endTime) ?: continue
        if (b <= a) continue
        val ratioA = clamp01((a - axis.from).toFloat() / axis.span.toFloat())
        val ratioB = clamp01((b - axis.from).toFloat() / axis.span.toFloat())
        val x0 = LANE_PAD_L + LANE_INNER_W * ratioA
        val x1 = LANE_PAD_L + LANE_INNER_W * ratioB
        if (x1 <= x0) continue
        val y = LANE_PAD_T + row * (LANE_ROW_H + LANE_ROW_GAP)
        out.add(LaneBar(code, x0, max(1.2f, x1 - x0), y, LANE_ROW_H, a, b, s.durationMin))
    }
    return out
}

private fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)

internal fun timeAtX(x: Float, axis: SleepAxis?): Long? {
    if (axis == null || axis.span <= 0L) return null
    val ratio = clamp01((x - LANE_PAD_L) / LANE_INNER_W)
    return axis.from + (axis.span.toDouble() * ratio).toLong()
}

internal fun laneStageAt(bars: List<LaneBar>, ms: Long?): LaneBar? {
    if (ms == null) return null
    return bars.firstOrNull { ms >= it.from && ms <= it.to }
}

internal fun clockAtMillis(ms: Long): String {
    val z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return String.format(Locale.US, "%02d:%02d", z.hour, z.minute)
}

internal fun sleepLaneReadout(
    probeMs: Long?,
    axis: SleepAxis?,
    bars: List<LaneBar>,
): String {
    if (probeMs == null || axis == null || axis.span <= 0L) return ""
    val time = clockAtMillis(probeMs)
    val bar = laneStageAt(bars, probeMs)
    if (bar == null) return "$time · 这一时刻没有数据"
    return "$time · ${stageName(bar.code)}（${clockAtMillis(bar.from)}–${clockAtMillis(bar.to)}，${sleepText(bar.minutes)}）"
}

// ===================== 健康色板(对应 main.css 的 --health-*) =====================

internal data class HealthColors(
    val bar: androidx.compose.ui.graphics.Color,
    val band: androidx.compose.ui.graphics.Color,
    val chipBg: androidx.compose.ui.graphics.Color,
    val track: androidx.compose.ui.graphics.Color,
    val stageDeep: androidx.compose.ui.graphics.Color,
    val stageLight: androidx.compose.ui.graphics.Color,
    val stageRem: androidx.compose.ui.graphics.Color,
    val stageAwake: androidx.compose.ui.graphics.Color,
    val stageInbed: androidx.compose.ui.graphics.Color,
    val stageUnknown: androidx.compose.ui.graphics.Color,
) {
    fun stageColor(code: String?): androidx.compose.ui.graphics.Color = when (code?.uppercase(Locale.US)) {
        "DEEP" -> stageDeep
        "LIGHT" -> stageLight
        "REM" -> stageRem
        "AWAKE" -> stageAwake
        "INBED" -> stageInbed
        "UNKNOWN" -> stageUnknown
        else -> stageUnknown
    }
}

internal fun healthColors(dark: Boolean): HealthColors = if (dark) {
    HealthColors(
        bar = androidx.compose.ui.graphics.Color(0xFF8FC7B4),
        band = androidx.compose.ui.graphics.Color(0xFF8FC7B4),
        chipBg = androidx.compose.ui.graphics.Color(0xFF8FC7B4).copy(alpha = 0.16f),
        track = androidx.compose.ui.graphics.Color(0xFFE8DCC8).copy(alpha = 0.10f),
        stageDeep = androidx.compose.ui.graphics.Color(0xFF4F86B8),
        stageLight = androidx.compose.ui.graphics.Color(0xFF8FBCDA),
        stageRem = androidx.compose.ui.graphics.Color(0xFFA99DD0),
        stageAwake = androidx.compose.ui.graphics.Color(0xFFE2A184),
        stageInbed = androidx.compose.ui.graphics.Color(0xFF8C8779),
        stageUnknown = androidx.compose.ui.graphics.Color(0xFF7D7668),
    )
} else {
    HealthColors(
        bar = androidx.compose.ui.graphics.Color(0xFF4A7A6A),
        band = androidx.compose.ui.graphics.Color(0xFF4A7A6A),
        chipBg = androidx.compose.ui.graphics.Color(0xFF4A7A6A).copy(alpha = 0.10f),
        track = androidx.compose.ui.graphics.Color(0xFF3A2E22).copy(alpha = 0.08f),
        stageDeep = androidx.compose.ui.graphics.Color(0xFF2F4F6F),
        stageLight = androidx.compose.ui.graphics.Color(0xFF6F9BB8),
        stageRem = androidx.compose.ui.graphics.Color(0xFF8A7FB0),
        stageAwake = androidx.compose.ui.graphics.Color(0xFFD08A6A),
        stageInbed = androidx.compose.ui.graphics.Color(0xFFA8A294),
        stageUnknown = androidx.compose.ui.graphics.Color(0xFFB5AB9C),
    )
}
