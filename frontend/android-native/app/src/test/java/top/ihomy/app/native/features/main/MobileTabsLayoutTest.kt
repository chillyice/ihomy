package top.ihomy.app.nativeclient.features.main

import org.junit.Assert.assertEquals
import org.junit.Test

class MobileTabsLayoutTest {
    @Test
    fun upwardPullRejectsShortOrSidewaysDrags() {
        assertEquals(true, opensMore(60f, 12f, 400))
        assertEquals(true, opensMore(32f, 2f, 120))
        assertEquals(false, opensMore(32f, 2f, 350))
        assertEquals(false, opensMore(60f, 55f, 100))
        assertEquals(false, opensMore(-60f, 0f, 100))
    }

    @Test
    fun onlyMiddleThreeSlotsMayChange() {
        val valid = DEFAULT_MOBILE_TABS + listOf("plan", "blog")
        assertEquals(listOf("home", "more", "capture", "album", "me"), DEFAULT_MOBILE_TABS)
        val custom = listOf("home", "blog", "capture", "album", "me")
        assertEquals(custom, normalizeMobileTabs(custom, valid))
        assertEquals(listOf("home", "capture", "more", "album", "me"), normalizeMobileTabs(listOf("album", "me", "more", "home", "capture"), valid))
        assertEquals(
            listOf("home", "album", "blog", "plan", "me"),
            normalizeMobileTabs(listOf("blog", "album", "blog", "plan", "capture"), valid),
        )
    }
}
