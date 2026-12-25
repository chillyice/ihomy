package top.ihomy.app.nativeclient.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData

class ApiEnvelopeTest {
    @Serializable
    data class Sample(val id: Long = 0, val name: String? = null, val tags: List<String> = emptyList())

    @Test
    fun successUnwrapsDataElement() {
        val element = ApiEnvelopeParser.unwrap(200, """{"code":0,"message":"ok","data":{"id":7}}""")
        assertEquals("7", element?.jsonObject?.get("id")?.jsonPrimitive?.content)
    }

    @Test
    fun successWithNullDataReturnsNull() {
        assertNull(ApiEnvelopeParser.unwrap(200, """{"code":0,"message":"ok","data":null}"""))
        assertNull(ApiEnvelopeParser.unwrap(200, """{"code":0,"message":"ok"}"""))
    }

    @Test
    fun businessNonZeroCodeThrowsBusinessErrorWithServerMessage() {
        val error = assertThrows(ApiError.Business::class.java) {
            ApiEnvelopeParser.unwrap(200, """{"code":401,"message":"登录已过期，请重新登录"}""")
        }
        assertEquals(401, error.code)
        assertEquals("登录已过期，请重新登录", error.message)
        assertTrue(error.isUnauthorized)
        assertEquals("登录已过期，请重新登录", error.userMessage)
    }

    @Test
    fun businessCodeWithoutMessageFallsBackToCodeText() {
        val error = assertThrows(ApiError.Business::class.java) {
            ApiEnvelopeParser.unwrap(200, """{"code":500}""")
        }
        assertEquals("请求失败（500）", error.message)
        assertFalse(error.isUnauthorized)
    }

    @Test
    fun httpErrorWithoutEnvelopeThrowsHttpError() {
        val error = assertThrows(ApiError.Http::class.java) {
            ApiEnvelopeParser.unwrap(401, "")
        }
        assertEquals(401, error.status)
        assertTrue(error.isUnauthorized)
    }

    @Test
    fun httpErrorWithEnvelopeCodeZeroStillThrowsHttpError() {
        val error = assertThrows(ApiError.Http::class.java) {
            ApiEnvelopeParser.unwrap(500, """{"code":0,"message":"boom","data":1}""")
        }
        assertEquals(500, error.status)
        assertEquals("boom", error.message)
        assertFalse(error.isUnauthorized)
    }

    @Test
    fun nonJsonSuccessBodyThrowsDecoding() {
        assertThrows(ApiError.Decoding::class.java) {
            ApiEnvelopeParser.unwrap(200, "<html>gateway</html>")
        }
    }

    @Test
    fun emptySuccessBodyReturnsNull() {
        assertNull(ApiEnvelopeParser.unwrap(200, "   "))
    }

    @Test
    fun unitTargetToleratesNullData() {
        val element = ApiEnvelopeParser.unwrap(200, """{"code":0,"data":null}""")
        val unit = decodeEnvelopeData<Unit>(element)
        assertEquals(Unit, unit)
    }

    @Test
    fun nonUnitTargetRejectsNullData() {
        assertThrows(ApiError.EmptyData::class.java) {
            decodeEnvelopeData<Sample>(null)
        }
    }

    @Test
    fun decodeIgnoresUnknownKeysAndUsesDefaults() {
        val element = ApiEnvelopeParser.unwrap(
            200,
            """{"code":0,"data":{"id":3,"unknown":"ignored","extra":{"nested":true}}}""",
        )
        val sample = decodeEnvelopeData<Sample>(element)
        assertEquals(3L, sample.id)
        assertNull(sample.name)
        assertTrue(sample.tags.isEmpty())
    }

    @Test
    fun decodeFailureThrowsDecoding() {
        val element = ApiEnvelopeParser.unwrap(200, """{"code":0,"data":{"id":"not-a-number"}}""")
        assertThrows(ApiError.Decoding::class.java) {
            decodeEnvelopeData<Sample>(element)
        }
    }

    @Test
    fun transportErrorExposesUserMessageAndIsNetwork() {
        val error = ApiError.Transport()
        assertTrue(error.isNetwork)
        assertEquals("网络连接失败，请检查网络后重试", error.userMessage)
        assertFalse(error.isUnauthorized)
    }
}
