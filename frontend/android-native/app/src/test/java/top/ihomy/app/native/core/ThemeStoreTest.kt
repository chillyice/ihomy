package top.ihomy.app.nativeclient.core

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.theme.InMemoryThemePreferences
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.core.theme.ThemeStore
import top.ihomy.app.nativeclient.features.weather.SolarSlot
import top.ihomy.app.nativeclient.features.weather.SunInfo
import top.ihomy.app.nativeclient.features.weather.isNightAt
import java.time.LocalDate
import java.time.ZoneId

class ThemeStoreTest {
    @Test
    fun secondaryTextRemainsLegibleOnEveryPaperSurface() {
        val palettes = listOf(
            ThemePalettes.warmDawn, ThemePalettes.warmDusk,
            ThemePalettes.guangchenDawn, ThemePalettes.guangchenDusk,
        )
        for (palette in palettes) {
            for (text in listOf(palette.text2, palette.text3)) {
                for (paper in listOf(palette.bg, palette.bg2, palette.card, palette.card2)) {
                    val a = text.luminance()
                    val b = paper.luminance()
                    assertTrue((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
                }
            }
        }
    }

    @Test
    fun usesSolarTimelineAndIgnoresLateSamplesAfterManualSwitch() {
        val now = millisAtHour(18)
        val info = SunInfo(
            timeline = listOf(SolarSlot(epochMillis = now, altitude = 0.0)),
            nextMidnight = SolarSlot(epochMillis = now + 300_000, altitude = -2.0),
        )
        val store = ThemeStore(InMemoryThemePreferences()) { now }
        store.refreshAutoMode(info.isNightAt(now + 60_000))
        assertEquals(ThemePalettes.DAWN, store.mode.value)
        store.refreshAutoMode(info.isNightAt(now + 240_000))
        assertEquals(ThemePalettes.DUSK, store.mode.value)
        assertEquals(null, info.isNightAt(now + 300_000))
        store.setMode(ThemePalettes.DAWN)
        store.refreshAutoMode(isNight = true)
        assertEquals(ThemePalettes.DAWN, store.mode.value)
    }

    private fun millisAtHour(hour: Int): Long =
        LocalDate.of(2026, 12, 25)
            .atTime(hour, 30)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    @Test
    fun autoModeHourBoundaries() {
        assertEquals(ThemePalettes.DUSK, ThemeStore.autoModeForHour(5))
        assertEquals(ThemePalettes.DAWN, ThemeStore.autoModeForHour(6))
        assertEquals(ThemePalettes.DAWN, ThemeStore.autoModeForHour(12))
        assertEquals(ThemePalettes.DAWN, ThemeStore.autoModeForHour(17))
        assertEquals(ThemePalettes.DUSK, ThemeStore.autoModeForHour(18))
        assertEquals(ThemePalettes.DUSK, ThemeStore.autoModeForHour(23))
        assertEquals(ThemePalettes.DUSK, ThemeStore.autoModeForHour(0))
    }

    @Test
    fun defaultsToWarmThemeAndAutoMode() {
        val store = ThemeStore(InMemoryThemePreferences()) { millisAtHour(9) }
        assertEquals(ThemePalettes.WARM, store.theme.value)
        assertTrue(store.autoMode.value)
        assertEquals(ThemePalettes.DAWN, store.mode.value)
    }

    @Test
    fun initialAutoModeResolvesDuskAtNight() {
        val store = ThemeStore(InMemoryThemePreferences()) { millisAtHour(22) }
        assertEquals(ThemePalettes.DUSK, store.mode.value)
    }

    @Test
    fun invalidStoredThemeFallsBackToWarm() {
        val prefs = InMemoryThemePreferences()
        prefs.putString(ThemeStore.KEY_THEME, "unknown-theme")
        val store = ThemeStore(prefs) { millisAtHour(9) }
        assertEquals(ThemePalettes.WARM, store.theme.value)
    }

    @Test
    fun retiredGlassThemeMigratesWithoutChangingManualDusk() {
        val prefs = InMemoryThemePreferences()
        prefs.putString(ThemeStore.KEY_THEME, "liquid")
        prefs.putString(ThemeStore.KEY_MODE, ThemePalettes.DUSK)
        prefs.putBoolean(ThemeStore.KEY_AUTO_MODE, false)
        val store = ThemeStore(prefs) { millisAtHour(9) }
        assertEquals(listOf("warm", "guangchen"), ThemePalettes.themes.map { it.id })
        assertEquals(ThemePalettes.WARM, store.theme.value)
        assertEquals(ThemePalettes.WARM, prefs.getString(ThemeStore.KEY_THEME, null))
        assertEquals(ThemePalettes.DUSK, store.mode.value)
        assertFalse(store.autoMode.value)
        store.setTheme(ThemePalettes.GUANGCHEN)
        store.setTheme("liquid")
        assertEquals(ThemePalettes.GUANGCHEN, store.theme.value)
        assertEquals(ThemePalettes.warmDusk, ThemePalettes.palette("liquid", ThemePalettes.DUSK))
    }

    @Test
    fun setThemeIgnoresUnknownAndPersistsValid() {
        val prefs = InMemoryThemePreferences()
        val store = ThemeStore(prefs) { millisAtHour(9) }
        store.setTheme("nope")
        assertEquals(ThemePalettes.WARM, store.theme.value)
        store.setTheme(ThemePalettes.GUANGCHEN)
        assertEquals(ThemePalettes.GUANGCHEN, store.theme.value)
        assertEquals(ThemePalettes.GUANGCHEN, prefs.getString(ThemeStore.KEY_THEME, null))
    }

    @Test
    fun setModeDisablesAutoModeAndPersists() {
        val prefs = InMemoryThemePreferences()
        val store = ThemeStore(prefs) { millisAtHour(9) }
        store.setMode(ThemePalettes.DUSK)
        assertEquals(ThemePalettes.DUSK, store.mode.value)
        assertFalse(store.autoMode.value)
        assertEquals(ThemePalettes.DUSK, prefs.getString(ThemeStore.KEY_MODE, null))
        assertFalse(prefs.getBoolean(ThemeStore.KEY_AUTO_MODE, true))

        // 重新创建 Store 仍保持手动暮色
        val reloaded = ThemeStore(prefs) { millisAtHour(9) }
        assertEquals(ThemePalettes.DUSK, reloaded.mode.value)
        assertFalse(reloaded.autoMode.value)
    }

    @Test
    fun setAutoModeRecomputesFromClock() {
        val prefs = InMemoryThemePreferences()
        var now = millisAtHour(9)
        val store = ThemeStore(prefs) { now }
        store.setMode(ThemePalettes.DUSK)
        now = millisAtHour(21)
        store.setAutoMode(true)
        assertTrue(store.autoMode.value)
        assertEquals(ThemePalettes.DUSK, store.mode.value)
        assertTrue(prefs.getBoolean(ThemeStore.KEY_AUTO_MODE, false))
        assertEquals(ThemePalettes.DUSK, prefs.getString(ThemeStore.KEY_MODE, null))
    }

    @Test
    fun refreshAutoModeOnlyAppliesWhenAutoModeEnabled() {
        var now = millisAtHour(8)
        val store = ThemeStore(InMemoryThemePreferences()) { now }
        assertEquals(ThemePalettes.DAWN, store.mode.value)
        now = millisAtHour(20)
        store.refreshAutoMode()
        assertEquals(ThemePalettes.DUSK, store.mode.value)

        // 手动模式后 refresh 不再改动
        store.setMode(ThemePalettes.DAWN)
        store.refreshAutoMode()
        assertEquals(ThemePalettes.DAWN, store.mode.value)
    }
}
