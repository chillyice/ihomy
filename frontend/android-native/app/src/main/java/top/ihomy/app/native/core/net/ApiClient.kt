package top.ihomy.app.nativeclient.core.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MultipartBody
import top.ihomy.app.nativeclient.core.auth.SessionStore

/**
 * 带登录态的接口层:发请求前经 SessionStore 预检续期,遇业务码 401 或 HTTP 401 续期后重放一次。
 * `/auth` 下的会话端点不走这里(由 SessionStore 直接调用 [HttpClient])。
 */
class ApiClient(
    @PublishedApi internal val http: HttpClient,
    @PublishedApi internal val session: SessionStore,
    @PublishedApi internal val json: Json = ApiEnvelopeParser.json,
) {
    suspend inline fun <reified T> get(path: String, query: Map<String, String?> = emptyMap()): T =
        authorized { token -> http.get(path, query, token = token) }

    suspend inline fun <reified T, reified B> post(path: String, body: B): T =
        authorized { token -> http.postJson(path, json.encodeToString(body), token = token) }

    suspend inline fun <reified T> post(path: String): T =
        authorized { token -> http.postJson(path, "{}", token = token) }

    suspend inline fun <reified T> post(path: String, query: Map<String, String?>): T =
        authorized { token -> http.postJson(path, "{}", query, token = token) }

    suspend inline fun <reified T, reified B> put(path: String, body: B): T =
        authorized { token -> http.putJson(path, json.encodeToString(body), token = token) }

    suspend inline fun <reified T> put(path: String): T =
        authorized { token -> http.putJson(path, "{}", token = token) }

    suspend inline fun <reified T> delete(path: String, query: Map<String, String?> = emptyMap()): T =
        authorized { token -> http.delete(path, query, token = token) }

    suspend inline fun <reified T, reified B> deleteJson(path: String, body: B): T =
        authorized { token -> http.deleteJson(path, json.encodeToString(body), token = token) }

    suspend inline fun <reified T> deleteJson(path: String, query: Map<String, String?>): T =
        authorized { token -> http.deleteJson(path, "{}", query, token = token) }

    suspend inline fun <reified T> postMultipart(path: String, parts: List<MultipartBody.Part>): T =
        authorized { token -> http.postMultipart(path, parts, token = token) }

    suspend inline fun <reified T> postMultipartLong(path: String, parts: List<MultipartBody.Part>): T =
        authorized { token -> http.postMultipartLong(path, parts, token = token) }

    // 按会话合并并发的协议/受限提示。旧家庭的迟到响应不能影响新会话。
    private val pendingBoundary = MutableStateFlow<Pair<Long, Int>?>(null)
    internal val accountBoundary = pendingBoundary.asStateFlow()

    internal fun resolveBoundary(generation: Long, code: Int) {
        pendingBoundary.compareAndSet(generation to code, null)
    }

    @PublishedApi
    internal suspend inline fun <reified T> authorized(
        crossinline operation: suspend (String) -> JsonElement?,
    ): T = decodeEnvelopeData<T>(sessionRequest { token -> operation(token) })

    @PublishedApi
    internal suspend fun sessionRequest(operation: suspend (String) -> JsonElement?): JsonElement? {
        val generation = session.sessionGeneration
        fun checkSession() {
            if (session.sessionGeneration != generation) throw ApiError.Business(409, "登录状态已变化")
        }
        val sent = session.accessTokenForRequest()
            ?: throw ApiError.Business(401, "登录状态已失效，请重新登录")
        checkSession()
        try {
            val result = try {
                operation(sent)
            } catch (e: ApiError) {
                if (!e.isUnauthorized || session.sessionGeneration != generation) throw e
                val renewed = session.refreshForRequest(sent) ?: throw e
                checkSession()
                try {
                    operation(renewed)
                } catch (e2: ApiError) {
                    if (e2.isUnauthorized) session.clearLocalSession(generation, renewed)
                    throw e2
                }
            }
            checkSession()
            return result
        } catch (e: ApiError.Business) {
            if ((e.code == 40322 || e.code == 40321) && session.sessionGeneration == generation) {
                pendingBoundary.value = generation to e.code
            }
            throw e
        }
    }
}
