package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.models.ShareReceivedItem
import top.ihomy.app.nativeclient.features.announcement.announcementQuery
import top.ihomy.app.nativeclient.features.item.FloorItem
import top.ihomy.app.nativeclient.features.item.FloorPlanData
import top.ihomy.app.nativeclient.features.item.canModifyHouseItem
import top.ihomy.app.nativeclient.features.item.floorItemToSeed
import top.ihomy.app.nativeclient.features.kitchen.IngredientItem
import top.ihomy.app.nativeclient.features.kitchen.RecipeDetail
import top.ihomy.app.nativeclient.features.kitchen.RecipeStep
import top.ihomy.app.nativeclient.features.kitchen.canEditRecipe
import top.ihomy.app.nativeclient.features.kitchen.encodeRecipeSteps
import top.ihomy.app.nativeclient.features.kitchen.ingredientWarnInfo
import top.ihomy.app.nativeclient.features.kitchen.parseRecipeSteps
import top.ihomy.app.nativeclient.features.shared.pagerItems
import top.ihomy.app.nativeclient.features.shared.sharedTargetPath

class HouseholdParityTest {
    @Test
    fun announcementLinksPreferHidAndStillAcceptLegacyHomeId() {
        assertEquals(mapOf("hid" to "ab"), announcementQuery("ab", "123"))
        assertEquals(mapOf("home_id" to "123"), announcementQuery("", "123"))
        assertTrue(announcementQuery(null, null).isEmpty())
    }

    @Test
    fun viewingAnItemFromAnotherFamilyDoesNotGrantWriteAccess() {
        fun writable(house: Long?, author: Long, visibility: String) =
            canModifyHouseItem(1, 7, true, 9, author, visibility, house, setOf(22L))
        assertFalse(writable(null, 8, "CIRCLE"))
        assertFalse(writable(21, 8, "CIRCLE"))
        assertTrue(writable(22, 8, "FAMILY"))
        assertFalse(writable(22, 8, "PRIVATE"))
        assertTrue(writable(22, 1, "PRIVATE"))
    }

    @Test
    fun sameFamilyPrivateItemsAreLimitedToTheCreatorAndOwner() {
        fun writable(viewer: Long?, owner: Boolean) =
            canModifyHouseItem(viewer, 7, owner, 7, 1, "PRIVATE", null, emptySet())
        assertFalse(writable(null, true))
        assertFalse(writable(2, false))
        assertTrue(writable(1, false))
        assertTrue(writable(2, true))
    }

    @Test
    fun editingFromFurniturePreservesStockAndShelfLife() {
        val ingredient = FloorItem(
            id = 6, name = "牛奶", aliases = "鲜奶", quantity = 1.5, unit = "瓶",
            storedAt = "2026-12-01 09:00:00", shelfLife = 7, shelfLifeUnit = "DAY",
            visibility = "PRIVATE", type = "INGREDIENT",
        )
        val seed = floorItemToSeed(ingredient, 45, FloorPlanData())
        assertEquals(ingredient.aliases, seed.aliases)
        assertEquals(ingredient.quantity, seed.quantity)
        assertEquals(ingredient.unit, seed.unit)
        assertEquals(ingredient.storedAt, seed.storedAt)
        assertEquals(ingredient.shelfLife, seed.shelfLife)
        assertEquals(ingredient.shelfLifeUnit, seed.shelfLifeUnit)
        assertEquals("PRIVATE", seed.visibility)
    }

    @Test
    fun recipeEditorChecksTheAuthorEvenForDirectLinks() {
        val recipe = RecipeDetail(authorId = 7)
        assertFalse(recipe.canEditRecipe(null, true))
        assertFalse(recipe.canEditRecipe(8, false))
        assertTrue(recipe.canEditRecipe(7, false))
        assertTrue(recipe.canEditRecipe(8, true))
    }

    @Test
    fun recipeMediaFieldsRoundTrip() {
        val steps = listOf(RecipeStep("翻炒", "/files/example.jpg", "/files/example.mp4"))
        assertEquals(steps, parseRecipeSteps(encodeRecipeSteps(steps)))
    }

    @Test
    fun ingredientExpiryAcceptsBothApiDateFormats() {
        val item = IngredientItem(storedAt = "2024-01-31 02:00:00", shelfLife = 48, shelfLifeUnit = "HOUR")
        assertEquals("yellow", ingredientWarnInfo(item, 0L)?.level)
        assertEquals(
            ingredientWarnInfo(item, 0L),
            ingredientWarnInfo(item.copy(storedAt = "2024-01-31T02:00:00"), 0L),
        )
    }

    @Test
    fun sharedContentRetainsTheOriginalDestinationAndIdentifier() {
        fun path(type: String) = sharedTargetPath(ShareReceivedItem(type = type, contentId = 35))
        assertEquals("/plan?kind=REMINDER&id=35", path("reminder"))
        assertEquals("/plan?kind=ANNIVERSARY&id=35", path("anniversary"))
        assertEquals("/library?book=35", path("book"))
        assertEquals("/kitchen/ingredients", path("item"))
    }

    @Test
    fun pagerKeepsTheCurrentAndBoundaryPagesReachable() {
        assertEquals(listOf(1, 2, 3), pagerItems(1, 3))
        assertEquals(listOf(1, null, 5, 6, 7, null, 11), pagerItems(6, 11))
        assertEquals(listOf(1, null, 7, 8, 9, 10, 11), pagerItems(11, 11))
    }
}
