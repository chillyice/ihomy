package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Test
import top.ihomy.app.nativeclient.features.diary.DIARY_INK_COLORS
import top.ihomy.app.nativeclient.features.diary.diaryJournalArt

class DiaryMaterialTest {
    @Test
    fun journalVariantsAndBrushColorsMatchWeb() {
        val authors = listOf(1L, 2L, 3L, 7L, 73001L)
        val variants = listOf("journal-linen", "journal-floral", "journal", "journal-linen", "journal-floral")
        assertEquals(variants, authors.map { diaryJournalArt(it, seed = 47) })
        assertEquals(28, DIARY_INK_COLORS.size)
        assertEquals("#1A1A1A", DIARY_INK_COLORS.first())
        assertEquals(diaryJournalArt(73001L), diaryJournalArt(73001L))
    }
}
