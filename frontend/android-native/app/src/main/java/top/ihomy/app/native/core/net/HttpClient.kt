package top.ihomy.app.nativeclient.core.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 不含登录态的传输层:拼接基址、发送请求、按统一响应包解包。
 * 业务请求的令牌预检 / 401 重放由 [ApiClient] 负责,会话端点由 SessionStore 直接调用。
 */
class HttpClient(
    private val baseUrl: String,
    private val okHttp: OkHttpClient = defaultOkHttp(),
    @PublishedApi internal val json: Json = ApiEnvelopeParser.json,
) {
    /** 上传接口不限时(对齐 Web photoApi/videoApi/libraryApi timeout:0) */
    private val longOkHttp: OkHttpClient by lazy {
        okHttp.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }
    suspend fun get(path: String, query: Map<String, String?> = emptyMap(), token: String? = null): JsonElement? =
        execute(requestBuilder("GET", path, query, token).get().build())

    suspend fun delete(path: String, query: Map<String, String?> = emptyMap(), token: String? = null): JsonElement? =
        execute(requestBuilder("DELETE", path, query, token).delete().build())

    /** DELETE 带 JSON 请求体(批量删除等端点),后端与 Web 均按此发送。 */
    suspend fun deleteJson(
        path: String,
        bodyJson: String = "{}",
        query: Map<String, String?> = emptyMap(),
        token: String? = null,
    ): JsonElement? =
        execute(requestBuilder("DELETE", path, query, token).delete(bodyJson.toRequestBody(JSON_MEDIA)).build())

    suspend fun postJson(
        path: String,
        bodyJson: String = "{}",
        query: Map<String, String?> = emptyMap(),
        token: String? = null,
    ): JsonElement? =
        execute(requestBuilder("POST", path, query, token).post(bodyJson.toRequestBody(JSON_MEDIA)).build())

    suspend fun putJson(
        path: String,
        bodyJson: String = "{}",
        query: Map<String, String?> = emptyMap(),
        token: String? = null,
    ): JsonElement? =
        execute(requestBuilder("PUT", path, query, token).put(bodyJson.toRequestBody(JSON_MEDIA)).build())

    suspend fun postMultipart(
        path: String,
        parts: List<MultipartBody.Part>,
        query: Map<String, String?> = emptyMap(),
        token: String? = null,
    ): JsonElement? {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .apply { parts.forEach { addPart(it) } }
            .build()
        return execute(requestBuilder("POST", path, query, token).post(body).build())
    }

    suspend fun postMultipartLong(
        path: String,
        parts: List<MultipartBody.Part>,
        query: Map<String, String?> = emptyMap(),
        token: String? = null,
    ): JsonElement? {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .apply { parts.forEach { addPart(it) } }
            .build()
        return executeWith(longOkHttp, requestBuilder("POST", path, query, token).post(body).build())
    }

    suspend fun execute(request: Request): JsonElement? = executeWith(okHttp, request)

    private suspend fun executeWith(client: OkHttpClient, request: Request): JsonElement? = withContext(Dispatchers.IO) {
        val status: Int
        val bodyText: String
        try {
            client.newCall(request).execute().use { response ->
                status = response.code
                bodyText = response.body?.string().orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw ApiError.Transport(cause = e)
        }
        ApiEnvelopeParser.unwrap(status, bodyText, json)
    }

    private fun requestBuilder(
        method: String,
        path: String,
        query: Map<String, String?>,
        token: String?,
    ): Request.Builder {
        val builder = Request.Builder().url(buildUrl(path, query))
        if (method == "GET" || method == "DELETE") {
            builder.header("Accept", "application/json")
        } else {
            builder.header("Accept", "application/json")
        }
        if (!token.isNullOrEmpty()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder
    }

    private fun buildUrl(path: String, query: Map<String, String?>): HttpUrl {
        val normalizedBase = baseUrl.trimEnd('/')
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val builder = (normalizedBase + normalizedPath).toHttpUrlOrNull()?.newBuilder()
            ?: throw ApiError.Transport(message = "无效的接口地址")
        query.forEach { (key, value) ->
            if (value != null) builder.addQueryParameter(key, value)
        }
        return builder.build()
    }

    companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultOkHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
