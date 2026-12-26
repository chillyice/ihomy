package top.ihomy.app.nativeclient.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublicShareLinksTest {
    @Test
    fun keepsPhotoSelectionSeparateFromPublicAlbumCredentials() {
        assertEquals(
            PublicShareTarget.Album("a", "sk3"),
            parsePublicShareLink("ihomy://album/shared/a?source=chat&p=sk3"),
        )
        assertEquals(
            PublicShareTarget.Album("a"),
            parsePublicShareLink("https://ihomy.top/album/shared/a?p=%2F"),
        )
    }

    @Test
    fun parsesHealthShareLinksForWebAndCustomSchemes() {
        assertEquals(
            PublicShareTarget.Health("tok_123"),
            parsePublicShareLink("https://ihomy.top/health/shared/tok_123"),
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
            parsePublicShareLink("https://ihomy.top/album/shared/album-token"),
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
        assertNull(parsePublicShareLink("https://ihomy.top/login"))
        assertNull(parsePublicShareLink("https://ihomy.top/health/shared/"))
        assertNull(parsePublicShareLink("https://ihomy.top/health/shared/a/b"))
        assertNull(parsePublicShareLink("javascript:alert(1)"))
    }
}
