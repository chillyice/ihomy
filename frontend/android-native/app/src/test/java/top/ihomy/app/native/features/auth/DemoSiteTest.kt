package top.ihomy.app.nativeclient.features.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoSiteTest {
    private val review = "https://review-rc1.example.invalid"
    private val daily = "https://family.example.invalid"

    @Test
    fun requiresAnExplicitDedicatedOrigin() {
        for (invalid in listOf("", "null", daily, "$review/", "$review:443", "$review?next=1",
            "http://review.example.invalid", "https://review.example.invalid@family.example.invalid")) {
            assertFalse(invalid, DemoSite.valid(invalid))
            assertFalse(invalid, DemoSite.accepts(invalid, "$invalid/login"))
        }
    }

    @Test
    fun navigationAndFilesCannotLeaveTheSelectedReviewInstance() {
        for (path in listOf("", "/login", "/api/public/health", "/files/photo/7.jpg")) {
            assertTrue(path, DemoSite.accepts(review, review + path))
            assertFalse(path, DemoSite.accepts(review, daily + path))
            assertFalse(path, DemoSite.accepts(review, "https://review-other.example.invalid" + path))
        }
        for (other in listOf("$review.example.invalid", "$review@family.example.invalid", "$review:444")) {
            assertFalse(other, DemoSite.accepts(review, "$other/login"))
        }
    }
}
