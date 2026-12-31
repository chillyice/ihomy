package top.ihomy.app.nativeclient.features.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TwilightEventTest {
    @Test fun rollsOverAtCityMidnight() {
        val day = SunInfo(
            nextMidnight = SolarSlot(epochMillis = 600_000L),
            twilightEvents = listOf(SolarEvent("civilDawn", "05:00", 18_600_000L)),
        )
        assertEquals(TwilightEvent("civilDawn", "05:00", 301, true), nextTwilightEvent(day, 1439, 599_999L))
        assertEquals(TwilightEvent("civilDawn", "05:00", 300), nextTwilightEvent(day, 0, 600_000L))
        assertNull(nextTwilightEvent(day, 300, 18_600_000L))
        assertEquals(5, nextTwilightEvent(SunInfo(sunrise = "06:05"), 360, 0L)?.remaining)
    }
}
