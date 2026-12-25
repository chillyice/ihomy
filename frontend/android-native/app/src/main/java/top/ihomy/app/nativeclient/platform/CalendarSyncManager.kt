package top.ihomy.app.nativeclient.platform

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone

/**
 * 系统日历单向导出(端口自旧壳 CalendarSyncPlugin.java):
 * 把服务端算好的提醒/纪念日/还款日逐条写进本机「ihomy」日历。
 * 每次导出先清空本日历再全量插入(幂等);全天按 UTC 零点 + ALL_DAY=1,
 * 定时事项写 30 分钟块并挂 0 分钟提醒。
 */
data class CalendarExportItem(
    val key: String,
    val title: String,
    val description: String,
    val date: String,
    val time: String?,
    val timeZone: String?,
    val link: String?,
)

data class CalendarExportResult(
    val calendarId: Long,
    val inserted: Int,
    val removed: Int,
    val skipped: Int,
)

data class CalendarStatusInfo(
    val granted: Boolean,
    val calendarId: Long?,
    val count: Int,
)

object CalendarSyncManager {
    private const val ACCOUNT_NAME = "ihomy"
    private const val ACCOUNT_TYPE = "com.ihomy"
    private const val CALENDAR_NAME = "ihomy"
    private const val CALENDAR_COLOR = 0xFF1F3A5F.toInt()
    private const val EVENT_DURATION_MS = 30L * 60L * 1000L

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Capacitor 的 calendar alias 要读写都授予才算 granted */
    fun granted(context: Context): Boolean = hasReadPermission(context) && hasWritePermission(context)

    fun status(context: Context): CalendarStatusInfo {
        val ok = granted(context)
        if (!ok) return CalendarStatusInfo(false, null, 0)
        val id = findCalendarId(context)
        return CalendarStatusInfo(true, id.takeIf { it > 0 }, if (id > 0) countEvents(context, id) else 0)
    }

    @Throws(SecurityException::class)
    fun export(context: Context, displayName: String, items: List<CalendarExportItem>): CalendarExportResult {
        if (!granted(context)) throw SecurityException("PERMISSION_DENIED")
        val resolver = context.contentResolver
        val calendarId = ensureCalendar(context, displayName.ifBlank { CALENDAR_NAME })
        if (calendarId <= 0) throw IllegalStateException("创建日历失败")
        val removed = resolver.delete(
            CalendarContract.Events.CONTENT_URI,
            "${CalendarContract.Events.CALENDAR_ID}=?",
            arrayOf(calendarId.toString()),
        ).coerceAtLeast(0)
        var inserted = 0
        var skipped = 0
        items.forEach { item ->
            if (writeEvent(resolver, calendarId, item)) inserted++ else skipped++
        }
        return CalendarExportResult(calendarId, inserted, removed, skipped)
    }

    @Throws(SecurityException::class)
    fun clear(context: Context): Int {
        if (!granted(context)) throw SecurityException("PERMISSION_DENIED")
        val id = findCalendarId(context)
        if (id <= 0) return 0
        return context.contentResolver.delete(
            CalendarContract.Events.CONTENT_URI,
            "${CalendarContract.Events.CALENDAR_ID}=?",
            arrayOf(id.toString()),
        ).coerceAtLeast(0)
    }

    private fun findCalendarId(context: Context): Long {
        val selection = "${CalendarContract.Calendars.ACCOUNT_NAME}=? AND " +
            "${CalendarContract.Calendars.ACCOUNT_TYPE}=? AND " +
            "${CalendarContract.Calendars.NAME}=?"
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                selection,
                arrayOf(ACCOUNT_NAME, ACCOUNT_TYPE, CALENDAR_NAME),
                null,
            )?.use { c ->
                if (c.moveToFirst()) return c.getLong(0)
            }
        } catch (_: Exception) {
        }
        return -1L
    }

    private fun ensureCalendar(context: Context, displayName: String): Long {
        val existing = findCalendarId(context)
        if (existing > 0) return existing
        val cv = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
            put(CalendarContract.Calendars.NAME, CALENDAR_NAME)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, displayName)
            put(CalendarContract.Calendars.CALENDAR_COLOR, CALENDAR_COLOR)
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, ACCOUNT_NAME)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
            .build()
        val created = context.contentResolver.insert(uri, cv) ?: return -1L
        return try {
            ContentUris.parseId(created)
        } catch (_: Exception) {
            findCalendarId(context)
        }
    }

    private fun countEvents(context: Context, calendarId: Long): Int {
        return try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events._ID),
                "${CalendarContract.Events.CALENDAR_ID}=? AND ${CalendarContract.Events.DELETED}=0",
                arrayOf(calendarId.toString()),
                null,
            )?.use { it.count } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun writeEvent(resolver: ContentResolver, calendarId: Long, item: CalendarExportItem): Boolean {
        val date = item.date.trim().takeIf { it.isNotEmpty() } ?: return false
        val title = item.title.trim().takeIf { it.isNotEmpty() } ?: return false
        val time = item.time?.trim()?.takeIf { it.isNotEmpty() }
        val tz = item.timeZone?.trim()?.takeIf { it.isNotEmpty() }
        val allDay = time == null
        val ev = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            item.description.trim().takeIf { it.isNotEmpty() }?.let { put(CalendarContract.Events.DESCRIPTION, it) }
            item.link?.trim()?.takeIf { it.isNotEmpty() }?.let { put(CalendarContract.Events.CUSTOM_APP_URI, it) }
        }
        try {
            val day = LocalDate.parse(date)
            if (allDay) {
                val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                ev.put(CalendarContract.Events.ALL_DAY, 1)
                ev.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                ev.put(CalendarContract.Events.DTSTART, start)
                ev.put(CalendarContract.Events.DTEND, start + 24L * 60L * 60L * 1000L)
            } else {
                val zone = if (tz == null) ZoneId.systemDefault() else runCatching { ZoneId.of(tz) }.getOrElse { ZoneId.systemDefault() }
                val at = ZonedDateTime.of(day, LocalTime.parse(time), zone)
                val start = at.toInstant().toEpochMilli()
                ev.put(CalendarContract.Events.ALL_DAY, 0)
                ev.put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
                ev.put(CalendarContract.Events.DTSTART, start)
                ev.put(CalendarContract.Events.DTEND, start + EVENT_DURATION_MS)
            }
        } catch (_: Exception) {
            return false
        }
        val eventUri = resolver.insert(CalendarContract.Events.CONTENT_URI, ev) ?: return false
        val eventId = try {
            ContentUris.parseId(eventUri)
        } catch (_: Exception) {
            return true
        }
        if (!allDay) {
            try {
                val rem = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, 0)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                resolver.insert(CalendarContract.Reminders.CONTENT_URI, rem)
            } catch (_: Exception) {
            }
        }
        return true
    }
}
