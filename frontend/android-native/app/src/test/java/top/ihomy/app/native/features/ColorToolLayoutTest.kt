package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.tools.ColorToolLogic
import top.ihomy.app.nativeclient.features.tools.colorToolTwoPanes

class ColorToolLayoutTest {
    @Test
    fun wideTabletAccountsForSideBarAndLargerFonts() {
        assertTrue(colorToolTwoPanes(true, 1280, 880f, 1f))
        assertTrue(colorToolTwoPanes(true, 1024, 736f, 1f))
        assertFalse(colorToolTwoPanes(true, 900, 800f, 1f))
        assertFalse(colorToolTwoPanes(true, 1024, 730f, 1f))
        assertFalse(colorToolTwoPanes(true, 1280, 880f, 1.4f))
        assertFalse(colorToolTwoPanes(false, 940, 900f, 1f))
    }

    @Test
    fun sampleAndTranslucentHslMatchWebConversions() {
        val sample = requireNotNull(ColorToolLogic.parseColor("#4f8cff"))
        assertEquals("#ffc24f", ColorToolLogic.harmonize(sample).first().colors.single())
        val translucent = requireNotNull(ColorToolLogic.parseColor("hsl(120deg 100% 50% / 0.5)"))
        assertEquals("#00ff0080", ColorToolLogic.rgbToHex(translucent))
    }
}
