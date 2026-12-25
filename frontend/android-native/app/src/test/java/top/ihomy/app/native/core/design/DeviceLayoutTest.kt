package top.ihomy.app.nativeclient.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLayoutTest {

    @Test
    fun phonePortraitUsesMobileShell() {
        val layout = classifyDeviceLayout(widthDp = 392, heightDp = 850, smallestWidthDp = 392)
        assertFalse(layout.isTablet)
        assertTrue(layout.isPhone)
        assertEquals(16, layout.pagePadding.value.toInt())
        assertEquals(4, layout.moduleColumns)
        assertEquals(1, layout.feedColumns)
        assertEquals(2, layout.albumColumns)
    }

    @Test
    fun phoneLandscapeStaysMobileShell() {
        // 手机横屏:窗口宽 >768 但短边不足 600,仍走手机外壳
        val layout = classifyDeviceLayout(widthDp = 850, heightDp = 392, smallestWidthDp = 392)
        assertTrue(layout.isPhone)
    }

    @Test
    fun tabletLandscapeUsesDesktopShell() {
        val layout = classifyDeviceLayout(widthDp = 1280, heightDp = 800, smallestWidthDp = 800)
        assertTrue(layout.isTablet)
        assertEquals(24, layout.pagePadding.value.toInt())
        assertEquals(6, layout.moduleColumns)
        assertEquals(2, layout.feedColumns)
        assertEquals(4, layout.albumColumns)
    }

    @Test
    fun tabletSplitWindowFallsBackToMobileShell() {
        // 平板分屏:短边够但当前窗口宽 ≤768,退回手机外壳
        val layout = classifyDeviceLayout(widthDp = 600, heightDp = 800, smallestWidthDp = 800)
        assertTrue(layout.isPhone)
    }

    @Test
    fun smallestWidthMissingFallsBackToMinSide() {
        val tablet = classifyDeviceLayout(widthDp = 1280, heightDp = 800, smallestWidthDp = 0)
        assertTrue(tablet.isTablet)
        val phone = classifyDeviceLayout(widthDp = 392, heightDp = 850, smallestWidthDp = 0)
        assertTrue(phone.isPhone)
    }
}
