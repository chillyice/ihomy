package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.library.EpubBookInfo
import top.ihomy.app.nativeclient.features.library.EpubChapter
import top.ihomy.app.nativeclient.features.library.EpubLegacyPage
import top.ihomy.app.nativeclient.features.library.EpubLocation
import top.ihomy.app.nativeclient.features.library.parseEpubBridgeMessage
import top.ihomy.app.nativeclient.features.library.parseEpubCfiChapterOffset
import top.ihomy.app.nativeclient.features.library.resolveEpubLocation
import java.io.File

class LibraryPositionTest {
    private val book = EpubBookInfo(
        rootDir = File("."),
        chapters = listOf(EpubChapter(0, "a", "a", 100), EpubChapter(1, "b", "b", 100)),
        toc = emptyList(),
        totalChars = 200,
        legacyPages = listOf(EpubLegacyPage(0, 0), EpubLegacyPage(1, 25)),
    )

    @Test
    fun keepsLegacyPagesAndRecognizesWebSpineIds() {
        for (cfi in listOf("1", "epub:1", "epubcfi(/6/4!/4/1:25)", "epubcfi(/4/4[chapter-2]!/4/2/1:25)")) {
            assertEquals(cfi, EpubLocation(1, 25), resolveEpubLocation(book, cfi, 0))
        }
    }

    @Test
    fun invalidChapterFallsBackToProgressInsteadOfLastChapter() {
        for (cfi in listOf("epubcfi(/6/8!/4/1:6)", "epubcfi(/6/3!/4/1:6)", "epub:1000", "future-format")) {
            assertNull(parseEpubCfiChapterOffset(book, cfi))
            assertEquals(EpubLocation(0, 49), resolveEpubLocation(book, cfi, 25))
        }
    }

    @Test
    fun automaticRelayoutDoesNotCountAsReading() {
        assertFalse(parseEpubBridgeMessage("""{"type":"relocate","cfi":"approximate"}""")!!.userNavigation)
        assertTrue(parseEpubBridgeMessage("""{"type":"relocate","userNavigation":true}""")!!.userNavigation)
    }
}
