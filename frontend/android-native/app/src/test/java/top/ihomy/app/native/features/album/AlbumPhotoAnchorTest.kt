package top.ihomy.app.nativeclient.features.album

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumPhotoAnchorTest {
    @Test
    fun keepsPhotoInsteadOfRowAcrossColumnChanges() {
        val anchor = requireNotNull(photoAnchorAt(7L, 910, 12) { PhotoCell(100L + it, 140 + it / 2 * 340, 300) })
        assertEquals(104L, anchor.photoId)
        assertEquals(.3f, anchor.fraction, .001f)
        assertEquals(452, anchor.target(7L, PhotoCell(104L, 380, 240)))
        assertEquals(910, anchor.target(7L, PhotoCell(104L, 820, 300)))
    }

    @Test
    fun ignoresHeadersUnavailableGeometryOtherAlbumsAndDeletedPhotos() {
        assertNull(photoAnchorAt(9L, 28, 3) { PhotoCell(it.toLong(), 80, 20) })
        assertNull(photoAnchorAt(9L, 75, 0) { error("empty") })
        assertNull(photoAnchorAt(9L, 75, 3) { null })
        val anchor = AlbumPhotoAnchor(9L, 17L, 0.5f)
        assertNull(anchor.target(11L, PhotoCell(17L, 20, 20)))
        assertNull(anchor.target(9L, PhotoCell(19L, 20, 20)))
        assertNull(anchor.target(9L, null))
    }

    @Test
    fun handlesSingleColumnAndDifferentCaptionLengths() {
        val list = listOf(PhotoCell(8L, 80, 40), PhotoCell(7L, 126, 62), PhotoCell(6L, 194, 80))
        assertEquals(AlbumPhotoAnchor(9L, 7L, .5f), photoAnchorAt(9L, 157, list.size, list::get))
        val grid = listOf(PhotoCell(4L, 90, 200), PhotoCell(5L, 90, 236), PhotoCell(6L, 340, 190))
        assertEquals(AlbumPhotoAnchor(9L, 4L, .9f), photoAnchorAt(9L, 310, grid.size, grid::get))
    }
}
