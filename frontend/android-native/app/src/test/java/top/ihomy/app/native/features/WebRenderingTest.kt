package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.web.needsRunwayLayer

class WebRenderingTest {
    @Test
    fun onlySinglePlayerRunwayGetsASeparatePhoneLayer() {
        assertTrue(needsRunwayLayer("/games/ludo", true))
        assertTrue(needsRunwayLayer("/games/ludo/?from=home#room", true))
        assertFalse(needsRunwayLayer("/games/ludo", false))
        assertFalse(needsRunwayLayer("/games/ludo?from=games&room=21", true))
        assertFalse(needsRunwayLayer("/games/ludo/new", true))
        assertFalse(needsRunwayLayer("/games/mahjong3d", true))
    }
}
