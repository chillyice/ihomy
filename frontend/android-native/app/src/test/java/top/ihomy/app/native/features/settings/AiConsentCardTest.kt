package top.ihomy.app.nativeclient.features.settings

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AiConsentCardTest {
    private val first = AiConsentOption(
        "CHAT", false, "对话", "输入", "家庭", "https://example.invalid", "ASK", true, false, "a".repeat(64), "Chat", "Input",
    )

    @Test
    fun onlyCurrentMemberAndFamilyCanUseTheResponse() {
        val page = AiConsentPage(1, 2, listOf(first, first.copy(fallback = true)))
        assertTrue(page.matches(1, 2))
        assertEquals("Chat · Primary model", first.label(SettingsLanguage("en")))
        assertEquals("未授权", first.statusText(SettingsLanguage("zh-CN")))
        assertFalse(page.matches(3, 2))
        assertFalse(page.matches(1, 3))
        assertFalse(page.copy(options = listOf(first, first)).matches(1, 2))
        assertFalse(first.copy(origin = "").valid())
        assertFalse(first.copy(revision = "old").valid())
        assertFalse(first.copy(status = "UNKNOWN").valid())
        assertFalse(first.copy(canRevoke = true).valid())
    }

    @Test
    fun sendsOnlyTheChoiceForTheDisplayedSlot() {
        val body = first.copy(fallback = true).change(1, 2, true)
        assertEquals("ALLOW", body.action)
        assertTrue(body.fallback)
        assertEquals(first.revision, body.revision)
        assertFalse(Json.encodeToString(body).contains("example.invalid"))
        assertTrue(runCatching { first.change(1, 2, false) }.isFailure)
        val missing = first.copy(status = "UNAVAILABLE", origin = "", name = "", canAllow = false, canRevoke = true)
        assertEquals("REVOKE", missing.change(1, 2, false).action)
        assertTrue(runCatching { missing.change(1, 2, true) }.isFailure)
    }
}
