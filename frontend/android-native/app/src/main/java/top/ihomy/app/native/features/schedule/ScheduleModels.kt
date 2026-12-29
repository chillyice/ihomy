package top.ihomy.app.nativeclient.features.schedule

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

// ---------------------------------------------------------------------------
// 日程分类与表单口径(对齐 web utils/scheduleType.js、scheduleCalendar.js)
// ---------------------------------------------------------------------------

internal const val SCHEDULE_REPEAT_NONE = "NONE"
internal const val SCHEDULE_REPEAT_DAILY = "DAILY"
internal const val SCHEDULE_REPEAT_WEEKLY = "WEEKLY"
internal const val SCHEDULE_REPEAT_MONTHLY = "MONTHLY"
internal const val SCHEDULE_REPEAT_YEARLY = "YEARLY"

internal const val SCHEDULE_REMIND_NONE = "NONE"
internal const val SCHEDULE_REMIND_ON_TIME = "ON_TIME"
internal const val SCHEDULE_REMIND_ADVANCE = "ADVANCE"

internal val SCHEDULE_REPEAT_OPTIONS = listOf(
    SCHEDULE_REPEAT_NONE,
    SCHEDULE_REPEAT_DAILY,
    SCHEDULE_REPEAT_WEEKLY,
    SCHEDULE_REPEAT_MONTHLY,
    SCHEDULE_REPEAT_YEARLY,
)

internal val SCHEDULE_REMIND_OPTIONS = listOf(
    SCHEDULE_REMIND_NONE,
    SCHEDULE_REMIND_ON_TIME,
    SCHEDULE_REMIND_ADVANCE,
)

internal val NOTIFY_CHANNELS = listOf("EMAIL", "APP")
internal const val NOTIFY_CHANNELS_KEY = "ihomy:schedule:notifyChannels:v1"

internal const val DEVICE_CAL_KEY = "ihomy:deviceCalendar:v1"
internal const val DEVICE_CAL_PREF = "device_calendar_enabled"
internal const val SCHEDULE_SOURCE_PREF = "ihomy_schedule_sources"
internal const val SOURCE_DEVICE_CALENDAR = "DEVICE_CALENDAR"
internal const val OWN_CALENDAR_NAME = "ihomy 提醒"

internal fun pad2(n: Int): String = if (n < 10) "0$n" else n.toString()

internal fun schedToday(): String = LocalDate.now().toString()

internal fun isDateString(value: String?): Boolean {
    val text = value ?: return false
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(text)) return false
    return runCatching { LocalDate.parse(text).toString() == text }.getOrDefault(false)
}

internal fun scheduleClassify(hasDate: Boolean, repeat: String, remind: String): String {
    if (!hasDate) return "PLAN"
    val recurring = repeat.isNotBlank() && repeat != SCHEDULE_REPEAT_NONE
    if (recurring) return if (remind == SCHEDULE_REMIND_ON_TIME) "TASK" else "ANNIVERSARY"
    return if (remind == SCHEDULE_REMIND_ON_TIME) "REMINDER" else "ITEM"
}

internal fun scheduleTypeLabel(type: String): String = when (type) {
    "ANNIVERSARY" -> "纪念日"
    "REMINDER" -> "提醒"
    "TASK" -> "每日任务"
    "ITEM" -> "事项"
    "PLAN" -> "计划"
    "RECORD" -> "记一笔"
    else -> "事项"
}

internal fun scheduleRepeatText(repeat: String, calendar: String): String = when {
    calendar == "lunar" && repeat == SCHEDULE_REPEAT_MONTHLY -> "农历每月"
    calendar == "lunar" && repeat == SCHEDULE_REPEAT_YEARLY -> "农历每年"
    repeat == SCHEDULE_REPEAT_DAILY -> "每天"
    repeat == SCHEDULE_REPEAT_WEEKLY -> "每周"
    repeat == SCHEDULE_REPEAT_MONTHLY -> "每月"
    repeat == SCHEDULE_REPEAT_YEARLY -> "每年"
    else -> "不重复"
}

internal fun scheduleRemindText(remind: String): String = when (remind) {
    SCHEDULE_REMIND_ON_TIME -> "当天提醒"
    SCHEDULE_REMIND_ADVANCE -> "提前提醒"
    else -> "不提醒"
}

internal fun maxDayFor(calendar: String, month: Int, monthlyDayOnly: Boolean): Int {
    if (calendar == "lunar") return 30
    if (monthlyDayOnly) return 31
    return runCatching { YearMonth.of(2024, month.coerceIn(1, 12)).lengthOfMonth() }.getOrDefault(31)
}

/** 阳历每年提醒的锚定日:从今年起找第一个存在且不早于今天的年份 */
internal fun anchorSolar(month: Int, day: Int): String {
    val today = schedToday()
    val baseYear = today.substring(0, 4).toIntOrNull() ?: LocalDate.now().year
    for (i in 0..8) {
        val candidate = "${baseYear + i}-${pad2(month)}-${pad2(day)}"
        if (isDateString(candidate) && candidate >= today) return candidate
    }
    return ""
}

/** 阳历每月提醒的锚定日:从本月起找第一个存在该日号且不早于今天的月份 */
internal fun anchorSolarMonthly(day: Int): String {
    val today = schedToday()
    val base = runCatching { YearMonth.from(LocalDate.parse(today)) }.getOrNull() ?: YearMonth.now()
    for (i in 0..12) {
        val ym = base.plusMonths(i.toLong())
        if (day > ym.lengthOfMonth()) continue
        val candidate = ym.atDay(day).toString()
        if (candidate >= today) return candidate
    }
    return ""
}

internal fun jsonStringOrNull(value: String?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)
internal fun jsonIntOrNull(value: Int?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)
internal fun jsonLongOrNull(value: Long?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)

internal fun schedulePlanPayload(
    title: String,
    description: String,
    targetDate: String?,
    calendar: String,
    lunarMonth: Int?,
    lunarDay: Int?,
    isLeap: Int,
): JsonObject = JsonObject(
    mapOf(
        "title" to JsonPrimitive(title),
        "description" to JsonPrimitive(description),
        "targetDate" to jsonStringOrNull(targetDate),
        "calendar" to JsonPrimitive(calendar),
        "lunarMonth" to jsonIntOrNull(lunarMonth),
        "lunarDay" to jsonIntOrNull(lunarDay),
        "isLeap" to JsonPrimitive(isLeap),
        "remindTime" to JsonNull,
    ),
)

internal fun scheduleReminderPayload(
    title: String,
    content: String,
    remindDate: String,
    remindTime: String,
    repeatType: String,
    calendar: String,
    lunarMonth: Int?,
    lunarDay: Int?,
    isLeap: Int,
    notifyChannels: List<String>,
): JsonObject = JsonObject(
    mapOf(
        "title" to JsonPrimitive(title),
        "content" to JsonPrimitive(content),
        "remindDate" to JsonPrimitive(remindDate),
        "remindTime" to JsonPrimitive(remindTime),
        "repeatType" to JsonPrimitive(repeatType),
        "calendar" to JsonPrimitive(calendar),
        "lunarMonth" to jsonIntOrNull(lunarMonth),
        "lunarDay" to jsonIntOrNull(lunarDay),
        "isLeap" to JsonPrimitive(isLeap),
        "notifyChannels" to JsonArray(notifyChannels.map { JsonPrimitive(it) }),
    ),
)

internal fun scheduleAnniversaryPayload(
    name: String,
    calendar: String,
    month: Int,
    day: Int,
    isLeap: Int,
    memberIds: List<Long>,
    recurring: Int,
    repeatType: String,
    remindDaysBefore: Int,
    remindTime: String?,
): JsonObject = JsonObject(
    mapOf(
        "name" to JsonPrimitive(name),
        "calendar" to JsonPrimitive(calendar),
        "month" to JsonPrimitive(month),
        "day" to JsonPrimitive(day),
        "isLeap" to JsonPrimitive(isLeap),
        "memberIds" to JsonArray(memberIds.map { JsonPrimitive(it) }),
        "recurring" to JsonPrimitive(recurring),
        "repeatType" to JsonPrimitive(repeatType),
        "remindDaysBefore" to JsonPrimitive(remindDaysBefore),
        "remindTime" to jsonStringOrNull(remindTime),
    ),
)

// ---------------------------------------------------------------------------
// 后端完整记录模型(用于编辑/详情/子任务)
// ---------------------------------------------------------------------------

@Serializable
internal data class CalendarConvertResponse(
    val date: String? = null,
    val lunarYear: Int? = null,
    val lunarMonth: Int? = null,
    val lunarDay: Int? = null,
    val isLeap: Int? = null,
)

@Serializable
internal data class AnniversaryRecord(
    val id: Long = 0,
    val name: String = "",
    val calendar: String? = null,
    val month: Int? = null,
    val day: Int? = null,
    val isLeap: Int? = null,
    val recurring: String? = null,
    val remindDaysBefore: Int? = null,
    val remindTime: String? = null,
    val memberIds: List<Long> = emptyList(),
    val memberNames: List<String> = emptyList(),
    val readOnly: Boolean = false,
    val sharedFrom: JsonElement? = null,
)

@Serializable
internal data class PlanTaskRecord(
    val id: Long = 0,
    val title: String = "",
    val assigneeId: Long? = null,
    val dueDate: String? = null,
    val done: Int = 0,
)

@Serializable
internal data class PlanRecord(
    val id: Long = 0,
    val title: String = "",
    val description: String? = null,
    val targetDate: String? = null,
    val calendar: String? = null,
    val lunarMonth: Int? = null,
    val lunarDay: Int? = null,
    val isLeap: Int? = null,
    val status: String? = null,
    val createdBy: Long? = null,
    val remindTime: String? = null,
    val assigneeName: String? = null,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val tasks: List<PlanTaskRecord> = emptyList(),
)

@Serializable
internal data class ReminderRecord(
    val id: Long = 0,
    val title: String = "",
    val content: String? = null,
    val remindDate: String? = null,
    val remindTime: String? = null,
    val repeatType: String? = null,
    val calendar: String? = null,
    val lunarMonth: Int? = null,
    val lunarDay: Int? = null,
    val isLeap: Int? = null,
    val done: Int = 0,
    val notifyChannels: List<String> = emptyList(),
    val planId: Long? = null,
    val createdBy: Long? = null,
    val readOnly: Boolean = false,
    val sharedFrom: JsonElement? = null,
)

@Serializable
internal data class RecordItem(
    val id: Long = 0,
    val itemKey: String = "",
    val itemName: String = "",
    val recordedAt: String = "",
    // 仅 POST 返回。服务端命中幂等键或快速重复点击时，不能把旧记录交给撤销操作。
    val created: Boolean = true,
)

@Serializable
internal data class RecordDayStat(
    val date: String = "",
    val count: Int = 0,
)

@Serializable
internal data class RecordItemStat(
    val itemKey: String = "",
    val itemName: String = "",
    val count: Int = 0,
    val lastRecordedAt: String? = null,
)

@Serializable
internal data class RecordReport(
    val from: String? = null,
    val to: String? = null,
    val total: Int = 0,
    val activeDays: Int = 0,
    val lastRecordedAt: String? = null,
    val days: List<RecordDayStat> = emptyList(),
    val items: List<RecordItemStat> = emptyList(),
    val records: List<RecordItem> = emptyList(),
)

@Serializable
internal data class BlesserItem(
    val familyName: String? = null,
    val alias: String? = null,
    val memberName: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class RecordTimePayload(
    val recordedAt: String,
)

internal data class ScheduleWriteResult(
    val kind: String,
    val id: Long,
)

internal data class ScheduleEditTarget(
    val kind: String,
    val anniversary: AnniversaryRecord? = null,
    val plan: PlanRecord? = null,
    val reminder: ReminderRecord? = null,
)

internal data class ScheduleDetailRecord(
    val kind: String,
    val anniversary: AnniversaryRecord? = null,
    val plan: PlanRecord? = null,
    val reminder: ReminderRecord? = null,
)

internal fun formatClock(value: String?): String {
    val text = value.orEmpty()
    return if (text.length >= 5) text.substring(0, 5) else text
}

internal fun formatRelativeTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val instant = parseServerInstant(iso) ?: return ""
    val diff = (System.currentTimeMillis() - instant.toEpochMilli()) / 1000
    return when {
        diff < 60 -> "刚才"
        diff < 3600 -> "${diff / 60} 分钟前"
        diff < 86400 -> "${diff / 3600} 小时前"
        else -> "${diff / 86400} 天前"
    }
}

private fun parseServerInstant(raw: String): Instant? {
    val text = raw.trim()
    return runCatching { Instant.parse(text) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(text.replace('T', ' ').take(19), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull()
        ?: runCatching { LocalDate.parse(text.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant() }.getOrNull()
}

// ---------------------------------------------------------------------------
// 提醒方式偏好(本机 SharedPreferences;对齐 utils/notifyChannels.js)
// ---------------------------------------------------------------------------

internal fun normalizeChannels(list: List<String>?): List<String> {
    val raw = list.orEmpty()
    return NOTIFY_CHANNELS.filter { it in raw }
}

internal fun loadLastChannels(context: Context): List<String> {
    val prefs = context.getSharedPreferences(SCHEDULE_SOURCE_PREF, Context.MODE_PRIVATE)
    val raw = prefs.getString("notify_channels_v1", null) ?: return emptyList()
    return runCatching {
        val el = ApiEnvelopeParser.json.parseToJsonElement(raw)
        if (el !is JsonArray) emptyList() else normalizeChannels(el.mapNotNull { it.jsonPrimitive.contentOrNull })
    }.getOrDefault(emptyList())
}

internal fun saveLastChannels(context: Context, list: List<String>) {
    val prefs = context.getSharedPreferences(SCHEDULE_SOURCE_PREF, Context.MODE_PRIVATE)
    val value = ApiEnvelopeParser.json.encodeToString(normalizeChannels(list))
    prefs.edit().putString("notify_channels_v1", value).apply()
}

// ---------------------------------------------------------------------------
// 记一笔纯逻辑(对齐 web utils/quickRecord.js)
// ---------------------------------------------------------------------------

internal const val QUICK_ITEMS_LOCAL_KEY = "ihomy:schedule:quick-items:v1"
internal const val QUICK_ITEMS_SERVER_KEY = "schedule.quick.items.v1"
internal const val MAX_QUICK_ITEMS = 20
internal const val MAX_QUICK_NAME_LENGTH = 20

@Serializable
internal data class QuickItem(
    val key: String = "",
    val name: String = "",
)

internal fun defaultQuickItems(): List<QuickItem> = listOf(
    QuickItem("default-poop", "拉屎"),
    QuickItem("default-period", "姨妈"),
    QuickItem("default-water", "喝水"),
    QuickItem("default-shower", "洗澡"),
)

internal fun normalizeQuickName(raw: String?): String =
    raw.orEmpty().replace(Regex("\\s+"), " ").trim()

internal fun sanitizeQuickItems(raw: List<QuickItem>): List<QuickItem> {
    val out = mutableListOf<QuickItem>()
    val seenKeys = mutableSetOf<String>()
    val seenNames = mutableSetOf<String>()
    for (it in raw) {
        val key = it.key.trim()
        val name = normalizeQuickName(it.name)
        if (key.isEmpty() || name.isEmpty() || key.length > 64 || name.length > MAX_QUICK_NAME_LENGTH) continue
        if (!seenKeys.add(key) || !seenNames.add(name)) continue
        out.add(QuickItem(key, name))
        if (out.size >= MAX_QUICK_ITEMS) break
    }
    return out
}

/** null/空串/坏 JSON/非数组 → 默认四项;合法数组(含空数组)按规范化结果保留 */
internal fun parseQuickItems(raw: String?): List<QuickItem> {
    if (raw == null || raw.isEmpty()) return defaultQuickItems()
    return runCatching {
        val el = ApiEnvelopeParser.json.parseToJsonElement(raw)
        if (el !is JsonArray) return defaultQuickItems()
        val list = ApiEnvelopeParser.json.decodeFromString<List<QuickItem>>(el.toString())
        sanitizeQuickItems(list)
    }.getOrDefault(defaultQuickItems())
}

internal data class QuickItemsResult(
    val ok: Boolean,
    val items: List<QuickItem>,
    val code: String = "",
    val item: QuickItem? = null,
)

internal fun addQuickItem(items: List<QuickItem>, rawName: String?): QuickItemsResult {
    val list = sanitizeQuickItems(items)
    val name = normalizeQuickName(rawName)
    if (name.isEmpty()) return QuickItemsResult(false, list, "empty")
    if (name.length > MAX_QUICK_NAME_LENGTH) return QuickItemsResult(false, list, "tooLong")
    if (list.any { it.name == name }) return QuickItemsResult(false, list, "duplicate")
    if (list.size >= MAX_QUICK_ITEMS) return QuickItemsResult(false, list, "full")
    val item = QuickItem(UUID.randomUUID().toString().replace("-", "").lowercase(), name)
    return QuickItemsResult(true, list + item, item = item)
}

internal fun renameQuickItem(items: List<QuickItem>, key: String, rawName: String?): QuickItemsResult {
    val list = sanitizeQuickItems(items)
    val name = normalizeQuickName(rawName)
    if (name.isEmpty()) return QuickItemsResult(false, list, "empty")
    if (name.length > MAX_QUICK_NAME_LENGTH) return QuickItemsResult(false, list, "tooLong")
    val index = list.indexOfFirst { it.key == key }
    if (index < 0) return QuickItemsResult(false, list, "missing")
    if (list.any { it.key != key && it.name == name }) return QuickItemsResult(false, list, "duplicate")
    val next = list.mapIndexed { i, it -> if (i == index) it.copy(name = name) else it }
    return QuickItemsResult(true, next)
}

internal fun removeQuickItem(items: List<QuickItem>, key: String): List<QuickItem> =
    sanitizeQuickItems(items).filter { it.key != key }

internal fun canLogDay(date: String, today: String): Boolean =
    isDateString(date) && date >= "1000-01-01" && date <= today

internal fun quickRecordDate(raw: String?, today: LocalDate): LocalDate =
    raw?.takeIf { canLogDay(it, today.toString()) }?.let { LocalDate.parse(it) } ?: today

internal fun quickBackfillTime(date: LocalDate, time: String, now: LocalDateTime): String? {
    val parsed = runCatching { date.atTime(java.time.LocalTime.parse(time)) }.getOrNull() ?: return null
    if (date.year < 1000 || parsed.isAfter(now)) return null
    return parsed.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT))
}

internal fun quickRangeOf(kind: String, today: LocalDate = LocalDate.now()): Pair<String, String> {
    val end = today
    val start = if (kind == "month") end.withDayOfMonth(1) else {
        val days = if (kind == "30") 30L else 7L
        end.minusDays(days - 1)
    }
    return start.toString() to end.toString()
}

internal fun splitRecordedAt(value: String?): Pair<String, String> {
    val text = value.orEmpty()
    return text.take(10) to if (text.length >= 16) text.substring(11, 16) else ""
}

internal fun quickTimeOf(value: String?): String = splitRecordedAt(value).second

internal fun countRecordsByItem(records: List<RecordItem>): Map<String, Int> {
    val map = mutableMapOf<String, Int>()
    records.forEach { r -> if (r.itemKey.isNotBlank()) map[r.itemKey] = (map[r.itemKey] ?: 0) + 1 }
    return map
}

internal data class QuickBar(val date: String, val label: String, val count: Int)

internal fun trendBars(days: List<RecordDayStat>): List<QuickBar> = days.map { d ->
    val parts = d.date.split("-")
    val label = if (parts.size == 3) {
        "${parts[1].toIntOrNull() ?: parts[1]}/${parts[2].toIntOrNull() ?: parts[2]}"
    } else d.date
    QuickBar(d.date, label, d.count)
}

internal fun groupRecordsByDay(records: List<RecordItem>): List<Pair<String, List<RecordItem>>> {
    val groups = linkedMapOf<String, MutableList<RecordItem>>()
    records.forEach { r ->
        val date = splitRecordedAt(r.recordedAt).first
        if (date.isNotEmpty()) groups.getOrPut(date) { mutableListOf() }.add(r)
    }
    return groups.entries.sortedByDescending { it.key }.map { (date, list) ->
        date to list.sortedWith { a, b ->
            val at = a.recordedAt
            val bt = b.recordedAt
            if (at != bt) bt.compareTo(at) else b.id.compareTo(a.id)
        }
    }
}

internal fun quickItemsErrorText(code: String): String = when (code) {
    "tooLong" -> "名称不能超过 20 个字"
    "duplicate" -> "已有同名事件"
    "full" -> "最多只能有 20 个事件"
    else -> "请输入事件名称"
}

// ---------------------------------------------------------------------------
// 系统日历读取(仅展示;排除本 App 导出的 ihomy 日历;需要 READ_CALENDAR)
// ---------------------------------------------------------------------------

internal data class DeviceCalendarEvent(
    val id: String,
    val title: String,
    val date: String,
    val time: String,
    val allDay: Boolean,
)

internal fun deviceCalendarEnabled(context: Context): Boolean {
    val prefs = context.getSharedPreferences(SCHEDULE_SOURCE_PREF, Context.MODE_PRIVATE)
    return prefs.getBoolean(DEVICE_CAL_PREF, false)
}

internal fun setDeviceCalendarEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences(SCHEDULE_SOURCE_PREF, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(DEVICE_CAL_PREF, enabled).apply()
}

internal fun hasCalendarPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

internal fun readDeviceCalendarEvents(
    context: Context,
    from: LocalDate,
    to: LocalDate,
): List<DeviceCalendarEvent>? {
    if (!deviceCalendarEnabled(context)) return null
    if (!hasCalendarPermission(context)) return null
    return try {
        val zone = ZoneId.systemDefault()
        val beginMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val calendarNames = mutableMapOf<Long, String>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
            val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (idIdx >= 0 && nameIdx >= 0) {
                    calendarNames[cursor.getLong(idIdx)] = cursor.getString(nameIdx).orEmpty()
                }
            }
        }
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, beginMs)
            ContentUris.appendId(it, endMs)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
        )
        val out = mutableListOf<DeviceCalendarEvent>()
        context.contentResolver.query(
            uri,
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
            val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
            val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
            val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
            val calIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
            while (cursor.moveToNext()) {
                val calId = if (calIdx >= 0) cursor.getLong(calIdx) else 0L
                val calName = calendarNames[calId].orEmpty()
                if (calName == OWN_CALENDAR_NAME) continue
                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else 0L
                if (title.isBlank() || begin <= 0L) continue
                val allDay = allDayIdx >= 0 && cursor.getInt(allDayIdx) == 1
                val eventId = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                val dt: LocalDateTime
                val date: String
                val time: String
                if (allDay) {
                    val d = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                    date = d.toString()
                    time = ""
                } else {
                    val d = Instant.ofEpochMilli(begin).atZone(zone).toLocalDateTime()
                    date = d.toLocalDate().toString()
                    time = "${pad2(d.hour)}:${pad2(d.minute)}"
                }
                out.add(DeviceCalendarEvent("dev:$eventId:$begin", title, date, time, allDay))
            }
        }
        out
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }
}

internal fun mergeDeviceCalendarEvents(
    days: Map<String, List<SchedItem>>,
    device: List<DeviceCalendarEvent>?,
): Map<String, List<SchedItem>> {
    if (device.isNullOrEmpty()) return days
    val seen = mutableSetOf<String>()
    days.values.forEach { list ->
        list.forEach { it ->
            val timeKey = it.time.orEmpty().take(5)
            seen.add("${it.title}|${it.date.orEmpty()}|$timeKey")
        }
    }
    val out = days.mapValues { it.value.toMutableList() }.toMutableMap()
    device.forEach { d ->
        val key = "${d.title}|${d.date}|${d.time.take(5)}"
        if (!seen.add(key)) return@forEach
        val item = SchedItem(
            kind = SOURCE_DEVICE_CALENDAR,
            id = (d.id.hashCode().toLong() and 0x7fffffffL),
            title = d.title,
            date = d.date,
            time = d.time.ifBlank { null },
            source = SOURCE_DEVICE_CALENDAR,
            readOnly = true,
        )
        val list = out.getOrPut(d.date) { mutableListOf() }
        list.add(item)
    }
    return out
}

internal fun scheduleTimeToSeconds(time: String): Int {
    val parts = time.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return h * 3600 + m * 60
}
