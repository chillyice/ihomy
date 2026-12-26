package top.ihomy.app.nativeclient.features.settings

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LampLightingTest {
    @Test
    fun savedIdleMinutesHaveTheirOwnRangeAndResetOnInput() {
        assertEquals(5, parseLightPrefs("{}").lampIdleMinutes)
        val prefs = LightPrefs(lampIdleMinutes = 90, lampBrightness = 0)
        assertEquals(prefs, parseLightPrefs(lightPrefsToJson(prefs).toString()))
        assertEquals(1, parseLightPrefs("""{"lampIdleMinutes":0}""").lampIdleMinutes)
        assertEquals(120, parseLightPrefs("""{"lampIdleMinutes":140}""").lampIdleMinutes)
        assertEquals(3_600_000L, lampIdleDelay(1L, 400L, 400L, 60))
        assertEquals(20_000L, lampIdleDelay(1L, 40_000L, 80_000L, 1))
        assertEquals(0L, lampIdleDelay(100L, 0L, 60_100L, 1))
        assertEquals(1_800_000L, screensaverDelay(1L, 400L, 400L, 60))
    }

    @Test
    fun webScenesRetainPageBoundariesAndTheFullColorRange() {
        assertEquals(0.35f, LampLighting.scene("/library?book=73001"))
        assertEquals(0.35f, LampLighting.scene("/diary/new"))
        assertEquals(0.58f, LampLighting.scene("/album/123#photo"))
        assertEquals(0.58f, LampLighting.scene("/settings?tab=content"))
        assertEquals(1f, LampLighting.scene("/album/shared/123"))
        assertEquals(1f, LampLighting.scene("/home"))
        assertEquals(Color(255, 180, 100), LampLighting.color(0))
        assertEquals(Color(245, 195, 147), LampLighting.color(30))
        assertEquals(Color(220, 230, 255), LampLighting.color(100))
        assertEquals(0.33475f, LampLighting.maskRadius(50, 1f), 0.00001f)
    }

    @Test
    fun automaticModeRespondsToInputWeatherAndTheShadedWindow() {
        val night = LampLighting.meter(-12.0, 180.0, null, 0f, 1f)
        val day = LampLighting.meter(35.0, 180.0, null, 0f, 1f)
        val shadow = LampLighting.meter(35.0, 180.0, null, 0.24f, 0.1f)
        assertEquals(1f, night.power("auto", false, null))
        assertEquals(0f, night.power("auto", true, null))
        assertEquals(0f, day.power("auto", false, null))
        assertEquals(1f, day.power("auto", false, "fog"))
        assertEquals(1f, day.power("on", true, null))
        assertEquals(0f, night.power("off", false, "rain"))
        assertTrue(shadow.power("auto", false, null) in 0.4f..0.55f)
        val edge = LampLighting.Meter(0.5, 0.5)
        assertTrue(edge.automatic(true))
        assertFalse(edge.automatic(false))
        assertFalse(edge.automatic(null))
    }
}
