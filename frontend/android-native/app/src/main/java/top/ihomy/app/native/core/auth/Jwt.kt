package top.ihomy.app.nativeclient.core.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Base64

/**
 * 只读 JWT 载荷的 exp,用于发请求前判断 access 是否过期。
 * 不能解析时返回 false(视为未过期),交给服务端 401 流程裁决。
 */
object Jwt {
    val DEFAULT_SKEW_MS = 30_000L

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun expiresAtMillis(token: String): Long? {
        val payload = payload(token) ?: return null
        val exp = payload["exp"]?.jsonPrimitive?.longOrNull ?: return null
        return exp * 1000L
    }

    fun isExpired(
        token: String,
        nowMillis: Long = System.currentTimeMillis(),
        skewMillis: Long = DEFAULT_SKEW_MS,
    ): Boolean {
        if (token.isBlank()) return true
        val exp = expiresAtMillis(token) ?: return false
        return nowMillis + skewMillis >= exp
    }

    private fun payload(token: String): JsonObject? {
        val parts = token.split('.')
        if (parts.size < 2) return null
        return try {
            val decoded = Base64.getUrlDecoder().decode(parts[1].trimEnd('='))
            json.parseToJsonElement(String(decoded, Charsets.UTF_8)).jsonObject
        } catch (_: Exception) {
            null
        }
    }
}
