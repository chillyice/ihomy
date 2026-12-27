package top.ihomy.app.nativeclient.features.book

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookEntryMoneyTest {
    @Test
    fun rejectsInvalidTextInsteadOfTurningItIntoAnotherAmount() {
        listOf("", " ", ".", "0", "0.00", "-1.0", "2.345", "1.2.3", "100000000", "1e2", "NaN", "1,23").forEach {
            assertNull(it, BookEntryMoney.parse(it))
        }
        assertNull(BookEntryMoney.step("-10", 10))
        assertNull(BookEntryMoney.step("1.234", 10))
        assertEquals("0.01", BookEntryMoney.parse(" .01 ")?.toPlainString())
        assertEquals("99999999.99", BookEntryMoney.parse("99999999.99")?.toPlainString())
    }

    @Test
    fun openingBalanceAcceptsSignedGroupedAndLocalizedDecimals() {
        assertEquals("0", BookEntryMoney.openingBalance("   ")?.toPlainString())
        assertEquals("-0.50", BookEntryMoney.openingBalance("−。50")?.toPlainString())
        assertEquals("-1234.05", BookEntryMoney.openingBalance(" ￥－1，234．05 ")?.toPlainString())
        assertEquals("999999999999.99", BookEntryMoney.openingBalance("¥+999,999,999,999.99")?.toPlainString())
        assertEquals("-999999999999.99", BookEntryMoney.openingBalance("-999999999999.99")?.toPlainString())
    }

    @Test
    fun invalidBalanceCannotBecomeZeroOrAnotherAmount() {
        listOf(
            "abc", "e", "￥", "-", ".", "-.", "1e3", "100元", "12a34", "0.001", "--3",
            "9.0.1", "12,34", "1,23,456", "1,000,000,000,000", "1000000000000", "NaN", "Infinity",
        ).forEach { raw ->
            assertNull(raw, BookEntryMoney.openingBalance(BookEntryMoney.normalize(raw)))
        }
    }

    @Test
    fun signButtonWorksBeforeTypingAndKeepsCentsAndCurrency() {
        assertEquals("-", BookEntryMoney.toggleOpeningSign(""))
        assertEquals("", BookEntryMoney.toggleOpeningSign("-"))
        assertEquals("-0.00", BookEntryMoney.toggleOpeningSign("0.00"))
        assertEquals("￥-1,200.40", BookEntryMoney.toggleOpeningSign("￥+1,200.40"))
        assertEquals("￥1,200.40", BookEntryMoney.toggleOpeningSign("￥−1,200.40"))
        assertNull(BookEntryMoney.toggleOpeningSign("1,2b3"))
    }

    @Test
    fun budgetAndRecurringAmountsPreservePastedErrorsAndLimitCents() {
        listOf("-12", "－8", "−3.21", "1e3", "600 元", "1，23", "1．234", "100000000").forEach { raw ->
            val typed = BookEntryMoney.normalize(raw)
            assertNull(raw, BookEntryMoney.parse(typed))
            assertNull(raw, BookEntryMoney.step(typed, 100))
        }
        assertEquals("12.34", BookEntryMoney.parse("12。34")?.toPlainString())
        assertEquals("99999999.99", BookEntryMoney.step("99999899.99", 100))
        assertNull(BookEntryMoney.step("99999900.00", 100))
    }

    @Test
    fun validLargeValuesReopenInDecimalNotationAndRoundTripAsJsonNumbers() {
        val expense = plainNumberText(99_999_999.99)
        val balance = plainNumberText(-999_999_999_999.99)
        assertEquals("99999999.99", expense)
        assertEquals("-999999999999.99", balance)
        assertEquals("10000000.01", plainNumberText(10_000_000.01))
        assertEquals(expense, JsonPrimitive(requireNotNull(BookEntryMoney.parse(expense))).toString())
        assertEquals(balance, JsonPrimitive(requireNotNull(BookEntryMoney.openingBalance(balance))).toString())
        assertNull(BookEntryMoney.openingBalance(plainNumberText(Double.NaN)))
    }

    @Test
    fun appliesBothStepsWithoutRoundingErrorsOrAccidentalOneCentStartingValue() {
        assertEquals("10.00", BookEntryMoney.step("", 10))
        assertEquals("100.00", BookEntryMoney.step("0.00", 100))
        assertEquals("100.29", BookEntryMoney.step("0.29", 100))
        assertEquals("0.01", BookEntryMoney.step("9.99", -10))
        assertNull(BookEntryMoney.step("", -10))
        assertNull(BookEntryMoney.step("0.01", -10))
        assertNull(BookEntryMoney.step("99999990.00", 10))
    }
}
