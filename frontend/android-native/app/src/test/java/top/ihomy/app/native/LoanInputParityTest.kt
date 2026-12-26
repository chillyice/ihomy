package top.ihomy.app.nativeclient.features.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class LoanInputParityTest {
    @Test
    fun formatsFieldsWithWebPrecision() {
        assertEquals("100.00", toolDecimalLabel("100", 2))
        assertEquals("3.1000", toolDecimalLabel("3.1", 4))
        assertEquals("30", toolDecimalLabel("30.0", 0))
        assertEquals("123456789.13", toolDecimalLabel("123456789.125", 2))
    }

    @Test
    fun optionalOrUnfinishedInputIsNotCoercedToZero() {
        assertEquals("", toolDecimalLabel("", 2))
        assertEquals(".", toolDecimalLabel(".", 2))
        assertEquals("10.00", toolDecimalLabel("10.", 2))
        assertEquals("01", toolDecimalLabel("01", null))
    }
}
