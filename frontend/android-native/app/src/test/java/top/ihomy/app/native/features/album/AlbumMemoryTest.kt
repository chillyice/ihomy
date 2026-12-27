package top.ihomy.app.nativeclient.features.album

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumMemoryTest {
    private val first = AlbumRow(id = 1, photoCount = 0)
    private val other = AlbumRow(id = 2, totalPhotoCount = 4)
    private val parents = listOf(first, other)

    @Test
    fun returnsSavedChildOnlyWithinVisibleRoot() {
        val albums = parents + AlbumRow(id = 3, parentId = 1) + AlbumRow(id = 4, parentId = 3)
        assertEquals(4L, preferredAlbumId(albums, parents, 4L))
        assertEquals(2L, preferredAlbumId(albums, listOf(other), 4L))
        assertEquals(1L, preferredAlbumId(albums, parents, 1L))
        assertNull(preferredAlbumId(albums, emptyList(), 4L))
    }

    @Test
    fun ignoresStaleOrCyclicMemoryAndPrefersPhotos() {
        val albums = parents + AlbumRow(id = 3, parentId = 4) + AlbumRow(id = 4, parentId = 3) +
            AlbumRow(id = 5, parentId = 9)
        for (saved in listOf(3L, 5L, 99L, null)) {
            assertEquals(2L, preferredAlbumId(albums, parents, saved))
        }
    }
}
