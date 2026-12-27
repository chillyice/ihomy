package top.ihomy.app.nativeclient.features.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiaryPhotosTest {
    @Test fun compatibleWithAppleAndLegacyLists() {
        val photos = listOf("/files/files/202612/a.jpg", "/files/files/202612/b.PNG")
        assertEquals(photos, DiaryPhotos.decode("""["\/files\/files\/202612\/a.jpg","\/files\/files\/202612\/b.PNG"]"""))
        assertEquals(photos, DiaryPhotos.decode(photos.joinToString(", ")))
        assertEquals(photos, DiaryPhotos.decode(DiaryPhotos.changes(photos, emptyList())))
        assertEquals(emptyList<String>(), DiaryPhotos.decode("[\"/files/b.png\""))
        assertEquals(emptyList<String>(), DiaryPhotos.decode("https://outside.invalid/a.png,/files/../a.jpg,/files/a.svg,/files/%2e%2e/a.jpg"))
        assertEquals(listOf(0, 1, 1, 2, 2, 3), listOf(0, 1, 4, 5, 8, 9).map { DiaryPhotos.pageCount(List(it) { "/files/image.jpg" }) })
    }

    @Test fun omissionAndExplicitRemovalAreDifferent() {
        val original = listOf("/files/test.jpg")
        assertNull(DiaryPhotos.changes(original, original))
        assertEquals("[]", DiaryPhotos.changes(emptyList(), original))
    }
}
