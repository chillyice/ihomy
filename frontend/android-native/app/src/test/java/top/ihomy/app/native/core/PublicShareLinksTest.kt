package top.ihomy.app.nativeclient.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.ihomy.app.nativeclient.core.config.AppConfig

class PublicShareLinksTest {
    @Test
    fun rejectsForeignWebOriginsWhenActivityDataIsUsedDirectly() {
        for (origin in listOf(
            "https://review.invalid", "https://ihomy.top.invalid", "https://ihomy.top:9443",
            "https://other@ihomy.top", "http://ihomy.top",
        )) {
            assertNull(origin, parsePublicShareLink("$origin/album/shared/a?p=sk3"))
            assertNull(origin, parsePublicShareLink("$origin/health/shared/a"))
        }
    }

    @Test
    fun keepsPhotoSelectionSeparateFromPublicAlbumCredentials() {
        assertEquals(
            PublicShareTarget.Album("a", "sk3"),
            parsePublicShareLink("ihomy://album/shared/a?source=chat&p=sk3"),
        )
        assertEquals(
            PublicShareTarget.Album("a"),
            parsePublicShareLink("${AppConfig.webOrigin}/album/shared/a?p=%2F"),
        )
    }

    @Test
    fun parsesHealthShareLinksForWebAndCustomSchemes() {
        assertEquals(
            PublicShareTarget.Health("tok_123"),
            parsePublicShareLink("${AppConfig.webOrigin}/health/shared/tok_123"),
        )
        assertEquals(
            PublicShareTarget.Health("tok_123"),
            parsePublicShareLink("ihomy://health/shared/tok_123?from=chat"),
        )
        assertEquals(
            PublicShareTarget.Health("tok_123"),
            parsePublicShareLink("ihomy-app:///health/shared/tok_123/"),
        )
    }

    @Test
    fun parsesAlbumShareLinksForWebAndCustomSchemes() {
        assertEquals(
            PublicShareTarget.Album("album-token"),
            parsePublicShareLink("${AppConfig.webOrigin}/album/shared/album-token"),
        )
        assertEquals(
            PublicShareTarget.Album("album-token"),
            parsePublicShareLink("ihomy://album/shared/album-token"),
        )
    }

    @Test
    fun rejectsUnrelatedOrMalformedLinks() {
        assertNull(parsePublicShareLink(null))
        assertNull(parsePublicShareLink(""))
        assertNull(parsePublicShareLink("${AppConfig.webOrigin}/login"))
        assertNull(parsePublicShareLink("${AppConfig.webOrigin}/health/shared/"))
        assertNull(parsePublicShareLink("${AppConfig.webOrigin}/health/shared/a/b"))
        assertNull(parsePublicShareLink("javascript:alert(1)"))
    }
}
