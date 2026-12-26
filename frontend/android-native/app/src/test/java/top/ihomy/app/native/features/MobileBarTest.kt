package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Test
import top.ihomy.app.nativeclient.features.main.MobileTabItem
import top.ihomy.app.nativeclient.features.main.phoneActiveCode

class MobileBarTest {
    private val tabs = listOf(
        MobileTabItem("home", "首页", "/home", shellTab = "home"),
        MobileTabItem("album", "相册", "/album"),
        MobileTabItem("capture", "拍照", "", capture = true),
        MobileTabItem("plan", "日程", "/plan"),
        MobileTabItem("me", "我的", "/home", shellTab = "me"),
    )

    @Test
    fun routeWithParametersKeepsParentHighlighted() {
        assertEquals("album", phoneActiveCode("/album?cascade=1", tabs))
        assertEquals("album", phoneActiveCode("/album/123?p=4", tabs))
        assertEquals("plan", phoneActiveCode("/plan#details", tabs))
        assertEquals("me", phoneActiveCode("/me", tabs))
    }

    @Test
    fun unrelatedPathDoesNotLightUpTheFirstTab() {
        assertEquals("", phoneActiveCode("/album-other", tabs))
        assertEquals("", phoneActiveCode("/settings?tab=profile", tabs))
        assertEquals("", phoneActiveCode("/album", tabs.filterNot { it.code == "album" }))
    }
}
