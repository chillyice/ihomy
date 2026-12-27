package top.ihomy.app.nativeclient.features

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.features.settings.AvatarCrop
import top.ihomy.app.nativeclient.features.settings.ProfileInputError
import top.ihomy.app.nativeclient.features.settings.ProfileLabelAction
import top.ihomy.app.nativeclient.features.settings.avatarCrop
import top.ihomy.app.nativeclient.features.settings.avatarDecodeSize
import top.ihomy.app.nativeclient.features.settings.profileLabelAction
import top.ihomy.app.nativeclient.features.settings.profileMatchesUser
import top.ihomy.app.nativeclient.features.settings.profilePayload
import top.ihomy.app.nativeclient.features.settings.validateProfile

class ProfileEditorTest {
    @Test
    fun startsWithLargestCenteredSquareInPortraitAndLandscape() {
        assertEquals(AvatarCrop(0f, 150f, 600f), avatarCrop(600, 900, 1f))
        assertEquals(AvatarCrop(150f, 0f, 600f), avatarCrop(900, 600, 1.1f))
        assertEquals(AvatarCrop(.5f, 0f, 1f), avatarCrop(2, 1, .2f))
    }

    @Test
    fun zoomKeepsDraggedCenterUntilItTouchesAnEdge() {
        val moved = avatarCrop(1000, 800, .5f, 640f, 340f)
        assertEquals(AvatarCrop(440f, 140f, 400f), moved)
        assertEquals(AvatarCrop(560f, 260f, 160f), avatarCrop(1000, 800, .1f, moved.centerX, moved.centerY))
        assertEquals(AvatarCrop(200f, 0f, 800f), avatarCrop(1000, 800, 1f, moved.centerX, moved.centerY))
        assertEquals(AvatarCrop(0f, 640f, 160f), avatarCrop(1000, 800, .2f, -300f, 4000f))
    }

    @Test
    fun boundsCameraDecodeWithoutUpscalingOrIntegerOverflow() {
        assertEquals(256 to 375, avatarDecodeSize(256, 375))
        val (w, h) = avatarDecodeSize(12000, 9000)
        assertTrue(w * h <= 3_200_000)
        assertTrue(h >= 1280)
        assertEquals(h to w, avatarDecodeSize(9000, 12000))
        assertEquals(3072 to 1, avatarDecodeSize(Int.MAX_VALUE, 1))
        val (x, y) = avatarDecodeSize(Int.MAX_VALUE, Int.MAX_VALUE)
        assertTrue(x in 1..3072 && x == y && x * y <= 3_200_000)
    }

    @Test
    fun rejectsLateProfileOrLabelFromAnotherAccountOrFamily() {
        val user = AuthUser(id = 10L, familyId = 20L)
        val profile = buildJsonObject { put("id", 10L); put("familyId", 20L) }
        val label = buildJsonObject { put("userId", 10L); put("familyId", 20L) }
        assertTrue(profileMatchesUser(user, profile))
        assertTrue(profileMatchesUser(user, label, isLabel = true))
        assertFalse(profileMatchesUser(user.copy(id = 11L), profile))
        assertFalse(profileMatchesUser(user.copy(familyId = 21L), profile))
        assertFalse(profileMatchesUser(user.copy(familyId = 21L), label, isLabel = true))
        assertFalse(profileMatchesUser(user.copy(id = 11L), label, isLabel = true))
        assertFalse(profileMatchesUser(user, profile, isLabel = true))
    }

    @Test
    fun trimsNicknameAndSendsExplicitPhotoAndBirthdayClears() {
        val clear = profilePayload("  昵称  ", "", "", "0")
        assertEquals(JsonPrimitive("昵称"), clear["nickname"])
        assertEquals(JsonPrimitive(""), clear["avatar"])
        assertEquals(JsonNull, clear["birthday"])
        assertEquals(JsonPrimitive(0), clear["gender"])
        val filled = profilePayload("Name", "/files/1.png", "2000-02-29", "2")
        assertEquals(JsonPrimitive("2000-02-29"), filled["birthday"])
        assertEquals(JsonPrimitive("/files/1.png"), filled["avatar"])
    }

    @Test
    fun validatesTrimmedNamesAndSixDigitLabelColors() {
        assertNull(validateProfile(" " + "n".repeat(50) + " ", "字".repeat(20), "#Cc011a"))
        assertNull(validateProfile("A", " ", ""))
        assertEquals(ProfileInputError.NICKNAME, validateProfile("   ", "", ""))
        assertEquals(ProfileInputError.NICKNAME, validateProfile("a".repeat(51), "", ""))
        assertEquals(ProfileInputError.LABEL, validateProfile("A", "a".repeat(21), "#000000"))
        for (color in listOf("", "CC9999", "#fff", "#00000000", "#12345g")) {
            assertEquals(ProfileInputError.COLOR, validateProfile("A", "Mom", color))
        }
    }

    @Test
    fun removesSavedLabelAndRetriesAmbiguousWritesWithoutRewritingUnchangedLabels() {
        val color = "#c9807a"
        assertEquals(ProfileLabelAction.KEEP, profileLabelAction(null, color, "Mom", color))
        assertEquals(ProfileLabelAction.KEEP, profileLabelAction(null, color, "", color))
        assertEquals(ProfileLabelAction.KEEP, profileLabelAction("", color, "", color))
        assertEquals(ProfileLabelAction.KEEP, profileLabelAction("Dad", color, "Dad", "#C9807A"))
        assertEquals(ProfileLabelAction.WRITE, profileLabelAction("Dad", color, "Dad", "#000000"))
        assertEquals(ProfileLabelAction.REMOVE, profileLabelAction("Mom", color, " ", color))
        assertEquals(ProfileLabelAction.REMOVE, profileLabelAction("", color, "", color, uncertain = true))
        assertEquals(ProfileLabelAction.WRITE, profileLabelAction("Dad", color, "Dad", color, uncertain = true))
    }
}
