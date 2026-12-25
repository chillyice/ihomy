package top.ihomy.app.nativeclient.core.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class ApiEnvelope<T>(
    val code: Int = 0,
    val message: String? = null,
    val data: T? = null,
)

/**
 * 后端统一响应 `{code,message,data}`(成功码 0)的解包规则。
 * 服务端新增字段不破坏旧客户端:统一 ignoreUnknownKeys + coerceInputValues。
 */
object ApiEnvelopeParser {
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    /**
     * 解包响应体:业务码非 0 抛 [ApiError.Business](优先透传服务端 message);
     * HTTP 非 2xx 抛 [ApiError.Http];成功返回 data 元素(缺失或 null 返回 null)。
     */
    fun unwrap(status: Int, body: String, json: Json = this.json): JsonElement? {
        val trimmed = body.trim()
        val root = if (trimmed.startsWith("{")) {
            try {
                json.parseToJsonElement(trimmed).jsonObject
            } catch (_: Exception) {
                null
            }
        } else null
        if (root != null && root["code"] != null) {
            val code = root["code"]?.jsonPrimitive?.intOrNull
            if (code != null) {
                val message = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (code != 0) {
                    throw ApiError.Business(code, message.ifBlank { "请求失败（$code）" })
                }
                if (status in 200..299) {
                    val data = root["data"]
                    return if (data == null || data is JsonNull) null else data
                }
                throw ApiError.Http(status, message.ifBlank { "请求失败（HTTP $status）" })
            }
        }
        if (status !in 200..299) {
            throw ApiError.Http(status, trimmed.take(200).ifBlank { "请求失败（HTTP $status）" })
        }
        if (trimmed.isEmpty()) return null
        throw ApiError.Decoding()
    }
}

/** 把解包后的 data 元素解码成目标类型;void 接口用 Unit,data 为空对 Unit 宽容 */
inline fun <reified T> decodeEnvelopeData(element: JsonElement?): T {
    if (T::class == Unit::class) {
        @Suppress("UNCHECKED_CAST")
        return Unit as T
    }
    if (element == null || element is JsonNull) throw ApiError.EmptyData()
    return try {
        ApiEnvelopeParser.json.decodeFromJsonElement<T>(element)
    } catch (e: Exception) {
        throw ApiError.Decoding(e)
    }
}
