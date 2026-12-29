package top.ihomy.app.nativeclient.features

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.schedule.RecordItem
import top.ihomy.app.nativeclient.features.schedule.SchedItem
import top.ihomy.app.nativeclient.features.schedule.calendarWeekStart
import top.ihomy.app.nativeclient.features.schedule.canLogDay
import top.ihomy.app.nativeclient.features.schedule.hasCalendarSchedule
import top.ihomy.app.nativeclient.features.schedule.quickBackfillTime
import top.ihomy.app.nativeclient.features.schedule.quickRangeOf
import top.ihomy.app.nativeclient.features.schedule.quickRecordDate
import top.ihomy.app.nativeclient.features.tools.AlmanacLogic
import java.time.LocalDate
import java.time.LocalDateTime

class ScheduleCalendarExperienceTest {
    @Test
    fun recordsNeverCreateAnAppointmentMarker() {
        val records = listOf(SchedItem(kind = "RECORD"), SchedItem(kind = "RECORD"))
        assertFalse(hasCalendarSchedule(emptyList()))
        assertFalse(hasCalendarSchedule(records))
        listOf("REMINDER", "ANNIVERSARY", "PLAN", "LOAN", "DEVICE_CALENDAR").forEach {
            assertTrue(hasCalendarSchedule(records + SchedItem(kind = it)))
        }
    }

    @Test
    fun weekSelectionAlwaysStartsOnMondayEvenAcrossYears() {
        assertEquals("2026-12-28", calendarWeekStart("2027-01-03"))
        assertEquals("2027-01-04", calendarWeekStart("2027-01-04"))
        assertEquals("2024-02-26", calendarWeekStart("2024-02-29"))
    }

    @Test
    fun reportEndsOnTheRecordDateEvenWhenNavigatingHistory() {
        val today = LocalDate.of(2026, 12, 26)
        val selected = quickRecordDate("2024-03-01", today)
        assertEquals("2024-02-24" to "2024-03-01", quickRangeOf("7", selected))
        assertEquals("2024-02-01" to "2024-03-01", quickRangeOf("30", selected))
        assertEquals("2024-03-01" to "2024-03-01", quickRangeOf("month", selected))
        assertEquals(today, quickRecordDate("2027-01-01", today))
        assertEquals(today, quickRecordDate("2026-02-29", today))
    }

    @Test
    fun recordEntryIsOnlyAvailableTodayAndInThePast() {
        val today = "2026-12-26"
        assertTrue(canLogDay(today, today))
        assertTrue(canLogDay("2026-12-25", today))
        assertFalse(canLogDay("2026-12-27", today))
        assertFalse(canLogDay("2026-02-29", today))
        assertFalse(canLogDay("0999-12-31", today))
    }

    @Test
    fun backfillPostsLocalTimeAndRefusesFutureMinutes() {
        val now = LocalDateTime.of(2026, 12, 26, 10, 5, 59)
        val today = now.toLocalDate()
        assertEquals("2026-12-25 23:59:00", quickBackfillTime(today.minusDays(1), "23:59", now))
        assertEquals("2026-12-26 10:05:00", quickBackfillTime(today, "10:05", now))
        assertNull(quickBackfillTime(today, "10:06", now))
        assertNull(quickBackfillTime(today, "25:00", now))
    }

    @Test
    fun idempotentReplyCannotOfferUndoForAnExistingRecord() {
        assertFalse(Json.decodeFromString<RecordItem>("""{"id":42,"created":false}""").created)
        assertTrue(Json.decodeFromString<RecordItem>("""{"id":43}""").created)
    }

    @Test
    fun branchAtMidnightAndLunarBoundary() {
        assertEquals(0, AlmanacLogic.hourIndex(23))
        assertEquals(0, AlmanacLogic.hourIndex(0))
        assertEquals(1, AlmanacLogic.hourIndex(1))
        assertEquals(11, AlmanacLogic.hourIndex(22))
        assertEquals("己亥年腊月初一", AlmanacLogic.buildAlmanac("1900-01-01")?.lunar?.fullText)
        assertTrue("除夕" in AlmanacLogic.buildAlmanac("1900-01-30")!!.festivals)
        assertEquals(12, AlmanacLogic.buildAlmanac("2100-12-31")?.hours?.size)
        assertNull(AlmanacLogic.buildAlmanac("2101-01-01"))
    }
}
