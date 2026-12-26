package top.ihomy.app.nativeclient.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.config.sameSiteOrigin

class MediaOriginTest {
    @Test
    fun onlySendSiteCredentialsToMatchingOrigin() {
        val site = "https://family.example"
        assertTrue(sameSiteOrigin("https://FAMILY.example:443/files/a", site))
        assertTrue(sameSiteOrigin("http://127.0.0.1:8000/files/a", "http://127.0.0.1:8000"))
        for (url in listOf(
            "https://media.example/files/a", "http://family.example/files/a",
            "https://family.example:9443/files/a", "https://family.example.other.example/files/a",
            "https://member@family.example/files/a", "file:///data/example", "data:image/png;base64,",
        )) assertFalse(url, sameSiteOrigin(url, site))
    }
}
