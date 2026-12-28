package top.ihomy.app.nativeclient.features.kitchen

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser

class RecipeGuideTest {
    @Test fun mealOwnerAndOccurrenceIdentity() {
        val first = MealBell("fish", 2000, "蒸鱼", 60, 2)
        val p = MealBellPlan("2026-12-29","DINNER",2,"a",listOf(first,first,MealBell("paused",0,"饭")))
        assertTrue(p.pending("b",1000).isEmpty())
        assertEquals(listOf(2000L,62000L,122000L),p.pending("a",1000).map { it.end })
        assertEquals(listOf(62000L,122000L),p.pending("a",2000).map { it.end })
        assertTrue(p.copy(alarms=emptyList()).pending("a",1000).isEmpty())
        assertEquals("蒸鱼",cookCommand("切换到蒸鱼")?.target)
    }

    @Test
    fun dishesKeepTheirOwnDeadlinesAndPausedTasksComeLast() {
        val now = 1800000000000L
        val due = DishTask(1, "汤", 0, now, 0, now)
        val later = DishTask(2, "饭", 1, now + 60000, 0, now)
        val paused = DishTask(3, "虾", 2, 0, 15, now)
        assertEquals(listOf(due, later, paused), orderedDishes(listOf(paused, later, due), now))
        assertTrue(due.label(now).contains("汤，第1步，时间到"))
        assertEquals(15, paused.remaining(now + 60000))
        assertEquals(CookAction.DISHES, cookCommand("哪个菜快好了")?.action)
        assertNull(cookCommand("不要问哪个菜快好了"))
    }

    @Test
    fun restoresTheSameStepChecksAndTimerAcrossDevices() {
        assertEquals("1013807329", cookingRevision("[]", "[]", "[]"))
        assertNotEquals(cookingRevision("", "", "盐"), cookingRevision("", "", "糖"))
        val now = 1800000000000L
        val raw = """[{"key":"7.73001","rev":"1013807329","at":$now,"state":{"step":2,"checked":[0,3],"owner":1,"end":1800000030100,"left":0,"lead":15}}]"""
        val entry = CookingHistory.decode(raw).single()
        assertTrue(entry.state.fits(3, 4))
        assertFalse(entry.state.fits(2, 4))
        assertFalse(entry.state.fits(3, 3))
        assertEquals(31, entry.state.remaining(now))
        assertEquals(0, entry.state.remaining(now + 60000))
        assertEquals(24, entry.state.copy(end = 0, left = 24).remaining(now + 60000))
        val done = entry.copy(at = now + 1, state = CookingState(step = -1))
        assertEquals(listOf(done), CookingHistory.merge(listOf(entry, done), now))
        assertTrue(CookingHistory.merge(listOf(entry), now + 604800001).isEmpty())
        assertEquals(12, CookingHistory.merge((1..15).map { entry.copy(key = "7.$it", at = now - it) }, now).size)
    }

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
