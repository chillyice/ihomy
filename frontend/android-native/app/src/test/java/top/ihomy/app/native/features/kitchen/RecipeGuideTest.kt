package top.ihomy.app.nativeclient.features.kitchen

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser

class RecipeGuideTest {
    @Test
    fun recordsUprightAcrossCameraAndDisplayOrientations() {
        assertEquals(90, recipeClipRotation(90, 0, false))
        assertEquals(0, recipeClipRotation(90, 90, false))
        assertEquals(180, recipeClipRotation(90, 270, false))
        assertEquals(0, recipeClipRotation(270, 90, true))
        assertEquals(270, recipeClipRotation(0, 90, false))
    }

    @Test
    fun preservesVoiceOnlyAndIndependentQuantitiesInTheSharedFormat() {
        val raw = """[{"audio_url":"/files/recipes/7/123_abc.m4a"},
            {"heat":"MEDIUM","timer_seconds":90,"ingredients":[{"name":"盐","quantity":1,"unit":"克"}]},
            {"content":"切片","image_url":"/demo/dish.svg"}, {"content":" "}]"""
        val steps = parseRecipeSteps(raw).filter { it.hasContent() }
        assertEquals(3, steps.size)
        assertEquals("/files/recipes/7/123_abc.m4a", steps[0].audioUrl)
        assertEquals(RecipeIngredient("盐", "1", "克"), steps[1].ingredients.single())
        assertEquals("MEDIUM", steps[1].heat)
        assertEquals(90, steps[1].timerSeconds)
        assertEquals(steps, parseRecipeSteps(encodeRecipeSteps(steps)))
        val request = RecipePayload("炒蛋", steps = encodeRecipeSteps(steps))
        assertTrue(ApiEnvelopeParser.json.encodeToString(request).contains("\"stepVersion\":2"))
    }

    @Test
    fun timerUsesElapsedTimeAndIgnoresInvalidValues() {
        assertEquals(3, stepTimeLeft(12_001, 10_000))
        assertEquals(0, stepTimeLeft(12_001, 99_000))
        assertEquals("01:01:01", stepClock(3661))
        assertEquals("00:05", stepClock(5))
        assertFalse(parseRecipeSteps("""[{"timer_seconds":86400,"heat":"?"}]""").single().hasContent())
    }
}
