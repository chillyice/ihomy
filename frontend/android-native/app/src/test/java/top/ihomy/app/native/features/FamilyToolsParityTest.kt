package top.ihomy.app.nativeclient.features

import java.time.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.models.TaskItem
import top.ihomy.app.nativeclient.features.book.BookRecord
import top.ihomy.app.nativeclient.features.book.LoanEvent
import top.ihomy.app.nativeclient.features.book.LoanItem
import top.ihomy.app.nativeclient.features.book.UNASSIGNED_FILTER
import top.ihomy.app.nativeclient.features.book.accountRecords
import top.ihomy.app.nativeclient.features.book.bookStartTab
import top.ihomy.app.nativeclient.features.book.loanAccountOfPeriod
import top.ihomy.app.nativeclient.features.book.periodDate
import top.ihomy.app.nativeclient.features.book.periodsPaid
import top.ihomy.app.nativeclient.features.schedule.SchedItem
import top.ihomy.app.nativeclient.features.schedule.isSourceReadOnly
import top.ihomy.app.nativeclient.features.schedule.scheduleClassify
import top.ihomy.app.nativeclient.features.schedule.scheduleInitialFilter
import top.ihomy.app.nativeclient.features.schedule.scheduleListFilter
import top.ihomy.app.nativeclient.features.tasks.taskActions
import top.ihomy.app.nativeclient.features.wish.mergeWishCategories
import top.ihomy.app.nativeclient.features.wish.wishCategories

class FamilyToolsParityTest {
    @Test
    fun onlyWritingShortcutsOverrideBookTab() {
        for (tab in listOf("book", "ledger", "loan", "finance")) {
            assertEquals(tab, bookStartTab(tab, null))
            assertEquals("book", bookStartTab(tab, "new"))
            assertEquals("book", bookStartTab(tab, "voice"))
        }
        assertEquals("book", bookStartTab("unknown", null))
    }

    @Test
    fun transfersBelongToBothAccountsButNotUnassigned() {
        val transfer = BookRecord(id = 7, type = "TRANSFER", fromAccountId = 2, toAccountId = 3)
        val unassigned = BookRecord(id = 8, type = "EXPENSE")
        val records = listOf(transfer, unassigned)
        assertEquals(records, accountRecords(records, null))
        assertEquals(listOf(transfer), accountRecords(records, 2))
        assertEquals(listOf(transfer), accountRecords(records, 3))
        assertEquals(listOf(unassigned), accountRecords(records, UNASSIGNED_FILTER))
    }

    @Test
    fun oldServerRepaymentDatesKeepOriginalMonthEndAndRespectLeapDay() {
        val firstPayDate = "2024-01-31"
        assertEquals("2024-02-29", periodDate(firstPayDate, 2))
        assertEquals("2024-03-31", periodDate(firstPayDate, 3))
        assertEquals("2025-02-28", periodDate(firstPayDate, 14))
        assertEquals(1, periodsPaid(firstPayDate, LocalDate.of(2024, 2, 28)))
        assertEquals(2, periodsPaid(firstPayDate, LocalDate.of(2024, 2, 29)))
    }

    @Test
    fun repaymentAccountChangesAfterTheRecordedPeriod() {
        val loan = LoanItem(
            accountId = 9,
            events = listOf(
                LoanEvent(type = "ACCOUNT_CHANGE", effectivePeriod = 6, accountId = null),
                LoanEvent(type = "ACCOUNT_CHANGE", effectivePeriod = 2, accountId = 12),
                LoanEvent(type = "RATE_CHANGE", effectivePeriod = 3),
            ),
        )
        assertEquals(9L, loanAccountOfPeriod(loan, 2))
        assertEquals(12L, loanAccountOfPeriod(loan, 3))
        assertEquals(12L, loanAccountOfPeriod(loan, 6))
        assertNull(loanAccountOfPeriod(loan, 7))
    }

    @Test
    fun scheduleRouteStartsWithCorrectCalendarOrList() {
        assertEquals("ANNIVERSARY", scheduleListFilter("anniversary", null, null, false))
        assertEquals("PLAN", scheduleListFilter("plan", "PLAN", null, false))
        assertEquals("RECENT", scheduleListFilter("plan", null, null, false))
        assertNull(scheduleListFilter("plan", "PLAN", "2026-03-01", false))
        assertNull(scheduleListFilter("anniversary", null, null, true))
        assertNull(scheduleListFilter("today", null, null, false))
    }

    @Test
    fun scheduleFiltersMatchWebAndLegacyAll() {
        listOf("REMINDER", "ANNIVERSARY", "TASK", "ITEM", "PLAN", "RECORD").forEach {
            assertEquals(it, scheduleInitialFilter(it))
        }
        listOf(null, "ALL", "other", "").forEach { assertEquals("RECENT", scheduleInitialFilter(it)) }
        assertEquals("PLAN", scheduleClassify(false, "NONE", "NONE"))
        assertEquals("ITEM", scheduleClassify(true, "NONE", "NONE"))
        assertEquals("REMINDER", scheduleClassify(true, "NONE", "ON_TIME"))
        assertEquals("TASK", scheduleClassify(true, "DAILY", "ON_TIME"))
        assertEquals("ANNIVERSARY", scheduleClassify(true, "YEARLY", "ADVANCE"))
    }

    @Test
    fun sharedAndExternalScheduleRowsCannotExposeWriteGestures() {
        listOf("LOAN", "FINANCE", "ITEM_EXPIRY", "DEVICE_CALENDAR").forEach {
            assertTrue(isSourceReadOnly(SchedItem(kind = it)))
            assertTrue(isSourceReadOnly(SchedItem(kind = "REMINDER", source = it)))
        }
        assertTrue(isSourceReadOnly(SchedItem(kind = "REMINDER", sharedFrom = JsonPrimitive("家庭"))))
        assertTrue(isSourceReadOnly(SchedItem(kind = "ANNIVERSARY", readOnly = true)))
        assertFalse(isSourceReadOnly(SchedItem(kind = "TASK", sharedFrom = JsonNull)))
        assertFalse(isSourceReadOnly(SchedItem(kind = "PLAN_TASK")))
    }

    @Test
    fun onlyEligibleMemberSeesTaskActions() {
        fun actions(status: String, me: Long?) = taskActions(
            TaskItem(status = status, createdBy = 1, assigneeId = 2),
            me,
        ).map { it.key }
        assertTrue(actions("OPEN", null).isEmpty())
        assertEquals(listOf("claim"), actions("OPEN", 3))
        assertEquals(listOf("cancel"), actions("OPEN", 1))
        assertEquals(listOf("finish", "abandon"), actions("IN_PROGRESS", 2))
        assertTrue(actions("IN_PROGRESS", 3).isEmpty())
        assertTrue(actions("REVIEW", 2).isEmpty())
        assertEquals(listOf("confirm"), actions("REVIEW", 1))
        assertTrue(actions("DONE", 1).isEmpty())
        assertTrue(actions("unknown", 1).isEmpty())
    }

    @Test
    fun shoppingAndCustomCategoriesSurviveEditingWithoutDuplicates() {
        assertEquals(
            listOf("购物清单", "茶叶", "春游"),
            mergeWishCategories(listOf("购物清单", "茶叶"), " 茶叶， 春游 ,购物清单 "),
        )
        assertEquals(listOf("购物清单"), mergeWishCategories(listOf("购物清单"), ",， "))
        assertTrue(wishCategories(null).isEmpty())
        assertEquals(listOf("购物清单", "自定义"), wishCategories(" 购物清单, 自定义，购物清单,, "))
    }
}
