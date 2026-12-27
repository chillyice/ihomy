package top.ihomy.app.nativeclient.features

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.book.BookAccount
import top.ihomy.app.nativeclient.features.book.BookRecord
import top.ihomy.app.nativeclient.features.book.UNASSIGNED_FILTER
import top.ihomy.app.nativeclient.features.book.accountRecords
import top.ihomy.app.nativeclient.features.book.putBookText
import top.ihomy.app.nativeclient.features.book.putRecurringEndDate
import top.ihomy.app.nativeclient.features.book.retainedBookFilter
import top.ihomy.app.nativeclient.features.wish.WishShareRequest

class BookWishParityTest {
    @Test
    fun cancelledWishShareCannotOverwriteNextWishOrReopenedDialog() {
        val first = WishShareRequest(wishId = 12L, generation = 1L)
        val next = WishShareRequest(wishId = 13L, generation = 1L)
        val reopened = WishShareRequest(wishId = 12L, generation = 1L)
        assertFalse(first.isCurrent(null, 1L))
        assertFalse(first.isCurrent(next, 1L))
        assertFalse(first.isCurrent(reopened, 1L))
        assertTrue(reopened.isCurrent(reopened, 1L))
    }

    @Test
    fun wishShareResponseExpiresWhenFamilyOrAccountChanges() {
        val request = WishShareRequest(wishId = 12L, generation = 3L)
        assertTrue(request.isCurrent(request, 3L))
        assertFalse(request.isCurrent(request, 4L))
    }

    @Test
    fun unassignedFilterSurvivesMonthContainingOnlyAssignedRecords() {
        val account = BookAccount(id = 7L)
        val assigned = BookRecord(id = 3L, accountId = account.id)
        val transfer = BookRecord(id = 4L, type = "TRANSFER", toAccountId = account.id)
        val unassigned = BookRecord(id = 5L)
        val filter = retainedBookFilter(UNASSIGNED_FILTER, listOf(account))
        assertTrue(accountRecords(listOf(assigned, transfer), filter).isEmpty())
        assertEquals(listOf(unassigned), accountRecords(listOf(assigned, unassigned), filter))
        assertEquals(UNASSIGNED_FILTER, retainedBookFilter(filter, emptyList()))
    }

    @Test
    fun accountFilterClearsOnlyWhenRealAccountDisappears() {
        val account = BookAccount(id = 7L)
        assertEquals(7L, retainedBookFilter(7L, listOf(account)))
        assertNull(retainedBookFilter(9L, listOf(account)))
        assertNull(retainedBookFilter(null, listOf(account)))
    }

    @Test
    fun clearedAccountBudgetAndRecurringTextIsSubmittedAsAnEmptyString() {
        for (key in listOf("institution", "cardTail", "note", "remark")) {
            val cleared = buildJsonObject { putBookText(key, "  ", editing = true) }
            val filled = buildJsonObject { putBookText(key, " 0123 ", editing = true) }
            val created = buildJsonObject { putBookText(key, "", editing = false) }
            assertEquals(JsonPrimitive(""), cleared[key])
            assertEquals(JsonPrimitive("0123"), filled[key])
            assertFalse(created.containsKey(key))
        }
    }

    @Test
    fun recurringEndDateDistinguishesClearingFromOmission() {
        val cleared = buildJsonObject { putRecurringEndDate(null, editing = true) }
        val created = buildJsonObject { putRecurringEndDate(null, editing = false) }
        assertEquals(JsonNull, cleared["endDate"])
        assertFalse(created.containsKey("endDate"))
        for (editing in listOf(true, false)) {
            val dated = buildJsonObject { putRecurringEndDate("2028-02-29", editing) }
            assertEquals(JsonPrimitive("2028-02-29"), dated["endDate"])
        }
    }
}
