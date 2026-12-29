package top.ihomy.app.nativeclient.features.touch

import org.junit.Assert.*
import org.junit.Test
import top.ihomy.app.nativeclient.features.settings.FeatureGates
import top.ihomy.app.nativeclient.features.settings.isPathEnabled

class TouchLinkTest {
    private val site = "https://ihomy.top"
    private val code = "Qwerty1234567890_ab-CD"
    private val link = "$site/n/$code"

    @Test fun deviceGateAppliesToBothRoutes() {
        val hidden = FeatureGates(mapOf("touch" to "off"), "normal")
        assertFalse(isPathEnabled(hidden, "/n/$code"))
        assertFalse(isPathEnabled(hidden, "/touch?new=1"))
        assertTrue(isPathEnabled(hidden, "/notification"))
    }

    @Test fun exactRoundTrip() {
        assertEquals(link, TouchLink.url(site, code))
        assertEquals(code, TouchLink.code(link, site))
        assertEquals(code, TouchLink.code("https://192.168.10.2:19447/n/$code", "https://192.168.10.2:19447"))
    }

    @Test fun rejectsAlternateOriginsAndCommands() {
        listOf("$link?delete=1", "$link#", "$link/", link.dropLast(1), "$site/n/../n/$code",
            "https://ihomy.top@fake.test/n/$code", "https://ihomy.top.fake.test/n/$code",
            "ihomy://n/$code", "http://ihomy.top/n/$code", "$site/n/%2f$code",
        ).forEach { assertNull(it, TouchLink.code(it, site)) }
        assertNull(TouchLink.url("http://ihomy.top", code))
        assertNull(TouchLink.url(site, "a".repeat(21) + "/"))
    }

    @Test fun protectExistingAndReadOnlyTags() {
        assertEquals("readOnly", TouchLink.writeBlock(false, 144, 40, true, true))
        assertEquals("small", TouchLink.writeBlock(true, 32, 40, true, true))
        assertEquals("occupied", TouchLink.writeBlock(true, 144, 40, true, false))
        assertNull(TouchLink.writeBlock(true, 144, 40, true, true))
        assertNull(TouchLink.writeBlock(true, 40, 40, false, false))
    }
}
