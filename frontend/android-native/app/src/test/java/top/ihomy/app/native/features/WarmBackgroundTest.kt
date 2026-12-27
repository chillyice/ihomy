package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import top.ihomy.app.nativeclient.features.home.HomePrefs
import top.ihomy.app.nativeclient.features.main.MOBILE_TABS_LOCAL_KEY
import top.ihomy.app.nativeclient.features.schedule.QUICK_ITEMS_LOCAL_KEY
import top.ihomy.app.nativeclient.features.settings.WarmBgPrefs
import top.ihomy.app.nativeclient.features.settings.parseWarmBg

class WarmBackgroundTest {
    @Test
    fun presetsUseWebDefaultsAndRejectNonImageLocations() {
        assertEquals(WarmBgPrefs(), parseWarmBg("not-json"))
        val photo = parseWarmBg("""{"pick":"upload","url":"/files/paper.png","opacity":130}""")
        assertEquals(100, photo.opacity)
        assertEquals("/files/paper.png", photo.url)
        val invalid = parseWarmBg("""{"url":"data:image/png,invalid","preset":"?","opacity":0}""")
        assertEquals("", invalid.url)
        assertEquals("linen", invalid.preset)
        assertEquals(20, invalid.opacity)
        assertEquals(60, parseWarmBg(null).opacity)
    }

    @Test
    fun cachedPreferencesAreIsolatedByUser() {
        for (key in listOf(MOBILE_TABS_LOCAL_KEY, QUICK_ITEMS_LOCAL_KEY, "ihomy:warm-bg:v1")) {
            assertNotEquals(HomePrefs.cacheKey(key, 1L), HomePrefs.cacheKey(key, 2L))
            assertNotEquals(HomePrefs.cacheKey(key, 1L), HomePrefs.cacheKey(key, null))
        }
    }
}
