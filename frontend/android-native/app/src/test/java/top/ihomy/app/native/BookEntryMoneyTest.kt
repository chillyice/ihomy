package top.ihomy.app.nativeclient.features.book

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
