package top.ihomy.app.nativeclient.features.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.models.DiaryItem

class DiaryParityTest {
    @Test
    fun onlyAuthorCanEditAndOwnerCanModerateInOwnFamily() {
        val entry = DiaryItem(id = 3, authorId = 9)
        assertTrue(canEditDiary(entry, 9L))
        assertTrue(canDeleteDiary(entry, 9L, owner = false))
        assertFalse(canEditDiary(entry, 7L))
        assertFalse(canDeleteDiary(entry, 7L, owner = false))
        assertTrue(canDeleteDiary(entry, 7L, owner = true))
        assertFalse(canDeleteDiary(entry, null, owner = true))
        assertFalse(canEditDiary(DiaryItem(), null))
        assertFalse(canEditDiary(entry.copy(readOnly = true), 9L))
        assertFalse(canDeleteDiary(entry.copy(readOnly = true), 7L, owner = true))
    }

    @Test
    fun pagesFollowTheLongestLayerIncludingTextScaleAndHandwriting() {
        assertEquals(1, diaryPaperCount(0, 0f))
        assertEquals(1, diaryPaperCount(18, 504f))
        assertEquals(2, diaryPaperCount(19, 0f))
        assertEquals(2, diaryPaperCount(18, 530f))
        assertEquals(2, diaryPaperCount(18, 0f, fontScale = 2f))
        assertEquals(3, diaryPaperCount(19, 1009f))
    }

    @Test
    fun acceptsPercentageAndFractionalOpacityAndRetainsExplicitErasure() {
        for (opacity in listOf("0.35", "35")) {
            val encoded = """{"v":1,"strokes":[{"a":$opacity,"pts":[[12,530]]}]}"""
            val stroke = parseDiaryDoodle(encoded).single()
            assertEquals(0.35f, stroke.a, 0.0001f)
            assertEquals(listOf(stroke), parseDiaryDoodle(encodeDiaryDoodle(listOf(stroke))))
        }
        assertEquals(1f, diaryStrokeOpacity(Float.NaN), 0.0f)
        assertEquals("""{"v":1,"strokes":[]}""", encodeDiaryDoodle(emptyList()))
        assertTrue(parseDiaryDoodle("not-json").isEmpty())
    }
}
