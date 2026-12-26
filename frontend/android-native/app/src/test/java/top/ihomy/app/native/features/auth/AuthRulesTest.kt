package top.ihomy.app.nativeclient.features.auth

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthRulesTest {
    private val origin = "https://example.test"

    @Test
    fun registrationChecksSizeAndConfirmationWithoutChangingLoginRules() {
        assertNull(authInputError(AuthInput.Password, "short"))
        assertNotNull(authInputError(AuthInput.NewPassword, "short"))
        assertNotNull(authInputError(AuthInput.NewPassword, " ".repeat(6)))
        assertNull(authInputError(AuthInput.NewPassword, "a".repeat(6)))
        assertNull(authInputError(AuthInput.NewPassword, "a".repeat(30)))
        assertNotNull(authInputError(AuthInput.NewPassword, "a".repeat(31)))
        assertNull(authInputError(AuthInput.Confirm, "abc123", "abc123"))
        assertNotNull(authInputError(AuthInput.Confirm, "abc123 ", "abc123"))
    }

    @Test
    fun emailAndFamilyInputsAreValidatedAfterTrimming() {
        assertNull(authInputError(AuthInput.Email, "  person@example.test  "))
        assertNotNull(authInputError(AuthInput.Email, "person@"))
        assertNotNull(authInputError(AuthInput.NewEmail, "a".repeat(100) + "@example.test"))
        for (kind in listOf(AuthInput.InviteCode, AuthInput.FamilyName, AuthInput.Captcha, AuthInput.Token)) {
            assertNotNull(authInputError(kind, "  "))
            assertNull(authInputError(kind, "  ABC234  "))
        }
    }

    @Test
    fun manualResetAcceptsOneTokenOnlyFromResetPage() {
        assertEquals("abc123", normalizeResetToken(" abc123 ", origin))
        assertEquals("abc123", normalizeResetToken("$origin/reset-password?t=0&token=abc%31%32%33#note", origin))
        assertEquals("abc123", normalizeResetToken("ihomy://reset-password?token=abc123", origin))
        for (invalid in listOf(
            "$origin/login?token=secret",
            "$origin/reset-password?token=abc&token=xyz",
            "$origin/reset-password?not_token=secret",
            "$origin/reset-password?token=",
            "https://example.test.invalid/reset-password?token=secret",
            "https://bad@example.test/reset-password?token=secret",
            "https://example.test:999/reset-password?token=secret",
            "not a link",
        )) assertEquals("", normalizeResetToken(invalid, origin))
    }

    @Test
    fun receiptReadsServerStringAndOlderObjectFormats() {
        assertEquals("PENDING", parseReceiptStatus(JsonPrimitive("PENDING")))
        assertEquals("COMPLETED", parseReceiptStatus(buildJsonObject { put("status", "COMPLETED") }))
        assertEquals("RETRY", parseReceiptStatus(buildJsonObject { put("state", "RETRY") }))
        assertEquals("UNKNOWN", parseReceiptStatus(JsonNull))
    }
}
