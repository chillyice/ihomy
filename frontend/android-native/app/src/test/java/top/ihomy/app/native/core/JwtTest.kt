package top.ihomy.app.nativeclient.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.auth.Jwt
import java.util.Base64

class JwtTest {
    private fun tokenWithPayload(payloadJson: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString(payloadJson.toByteArray())
        return "$header.$payload.signature"
    }

    @Test
    fun expiresAtMillisConvertsSecondsToMillis() {
        val token = tokenWithPayload("""{"exp":1700003600,"sub":"1"}""")
        assertEquals(1_700_003_600_000L, Jwt.expiresAtMillis(token))
    }

    @Test
    fun blankTokenIsExpired() {
        assertTrue(Jwt.isExpired("", nowMillis = 0L))
        assertTrue(Jwt.isExpired("   ", nowMillis = 0L))
    }

    @Test
    fun futureTokenIsNotExpired() {
        val now = 1_700_000_000_000L
        val token = tokenWithPayload("""{"exp":${now / 1000 + 3600}}""")
        assertFalse(Jwt.isExpired(token, nowMillis = now))
    }

    @Test
    fun tokenInsideSkewWindowIsConsideredExpired() {
        val now = 1_700_000_000_000L
        // exp 比 now 只晚 20 秒,落入默认 30 秒提前量
        val token = tokenWithPayload("""{"exp":${now / 1000 + 20}}""")
        assertTrue(Jwt.isExpired(token, nowMillis = now))
        assertFalse(Jwt.isExpired(token, nowMillis = now, skewMillis = 0L))
    }

    @Test
    fun tokenAtExactBoundaryIsExpired() {
        val now = 1_700_000_000_000L
        val expMillis = now + Jwt.DEFAULT_SKEW_MS
        val token = tokenWithPayload("""{"exp":${expMillis / 1000}}""")
        assertTrue(Jwt.isExpired(token, nowMillis = now))
    }

    @Test
    fun unparseableTokenIsTreatedAsNotExpired() {
        assertFalse(Jwt.isExpired("not-a-jwt", nowMillis = 1_700_000_000_000L))
        assertFalse(Jwt.isExpired("a.!!!invalid-base64!!!.c", nowMillis = 1_700_000_000_000L))
        assertFalse(Jwt.isExpired(tokenWithPayload("""{"sub":"no-exp"}"""), nowMillis = 1_700_000_000_000L))
        assertNull(Jwt.expiresAtMillis("not-a-jwt"))
    }

    @Test
    fun paddedBase64PayloadStillParses() {
        val encoder = Base64.getUrlEncoder()
        val payload = encoder.encodeToString("""{"exp":1700003600}""".toByteArray())
        val token = "header.$payload.sig"
        assertEquals(1_700_003_600_000L, Jwt.expiresAtMillis(token))
    }
}
