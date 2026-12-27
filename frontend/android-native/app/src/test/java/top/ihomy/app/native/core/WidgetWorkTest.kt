package top.ihomy.app.nativeclient.platform

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetWorkTest {
    private val now = 1_800_000_000_000L
    private val scope = "73001:73001"

    private fun token(seconds: Long): String {
        val payload = """{"exp":${now / 1000 + seconds}}"""
        return "test." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".test"
    }

    @Test fun missingOrDifferentScopeMustDiscardOldTasks() {
        for (old in listOf("", "73002:73001", "73001:73002")) {
            assertEquals(WidgetTokenAction.REPLACE, widgetTokenAction(old, scope, token(200000), now))
        }
        assertEquals(WidgetTokenAction.REPLACE, widgetTokenAction("", "", token(200000), now))
    }

    @Test fun expiredOrMissingTokenCannotResumeSchedules() {
        for (old in listOf("", token(-60), token(0))) {
            assertEquals(WidgetTokenAction.REPLACE, widgetTokenAction(scope, scope, old, now))
        }
    }

    @Test fun renewalKeepsExistingAccountWhileTokenIsValid() {
        assertEquals(WidgetTokenAction.RENEW, widgetTokenAction(scope, scope, token(1), now))
        assertEquals(WidgetTokenAction.RENEW, widgetTokenAction(scope, scope, token(86400), now))
        assertEquals(WidgetTokenAction.KEEP, widgetTokenAction(scope, scope, token(86401), now))
    }
}
