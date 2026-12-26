package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.settings.windowProjection
import top.ihomy.app.nativeclient.features.settings.windowShade

class WindowProjectionTest {
    @Test
    fun equinoxNoonMatchesWebCalibration() {
        val p = requireNotNull(windowProjection(1280, 800, 53.35, 180.0, 53.35, false))
        assertEquals(1216.0, p.width, 0.0001)
        assertEquals(32.0, p.left, 0.0001)
        assertEquals(40.0, p.top, 0.0001)
        assertEquals(720.0, p.depth, 0.0001)
        assertEquals(0.0, p.shear, 0.0001)
    }

    @Test
    fun obliqueSunPreservesBearingAndRealScale() {
        val morning = requireNotNull(windowProjection(1280, 800, 45.0, 135.0, 53.35, true))
        val afternoon = requireNotNull(windowProjection(1280, 800, 45.0, 225.0, 53.35, true))
        assertEquals(1131.37085, morning.depth, 0.0001)
        assertEquals(morning.depth, morning.shear, 0.0001)
        assertEquals(-morning.shear, afternoon.shear, 0.0001)
        assertEquals(0.15 * morning.depth, morning.top, 0.0001)
    }

    @Test
    fun noProjectionWhenFacingAwayOrAtNight() {
        for ((alt, az) in listOf(0 to 180, 90 to 180, 40 to 90, 40 to 270, -1 to 115, 75 to 1)) {
            assertNull(windowProjection(900, 600, alt.toDouble(), az.toDouble(), 60.0, false))
        }
        assertNull(windowProjection(900, 600, Double.NaN, 180.0, 60.0, true))
        assertNull(windowProjection(0, 0, 45.0, 180.0, 60.0, false))
    }

    @Test
    fun depthFollowsWeatherAndWebDaylightCurve() {
        val clear = windowShade(0.82f, 130, "clear")
        assertEquals(0.2435962f, clear, 0.00001f)
        assertEquals(clear * 0.78f, windowShade(0.82f, 130, "cloud"), 0.00001f)
        assertTrue(windowShade(0.82f, 200, "clear") > clear)
        assertEquals(0f, windowShade(1f, 0, "clear"), 0.00001f)
        assertEquals(0f, windowShade(1f, 130, "rain"), 0.00001f)
    }
}
