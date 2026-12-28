package top.ihomy.app.nativeclient.features.main

import org.junit.Assert.assertEquals
import org.junit.Test

class MobileTabsLayoutTest {
    @Test
    fun onlySlotsThreeAndFourMayChange() {
        val valid = DEFAULT_MOBILE_TABS + listOf("plan", "blog")
        assertEquals(listOf("home", "more", "capture", "album", "me"), DEFAULT_MOBILE_TABS)
        assertEquals(DEFAULT_MOBILE_TABS, normalizeMobileTabs(listOf("home", "album", "capture", "plan", "me"), valid))
        assertEquals(DEFAULT_MOBILE_TABS, normalizeMobileTabs(listOf("album", "me", "more", "home", "capture"), valid))
        assertEquals(
            listOf("home", "more", "blog", "plan", "me"),
            normalizeMobileTabs(listOf("blog", "album", "blog", "plan", "capture"), valid),
        )
    }
}
