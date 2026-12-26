package top.ihomy.app.nativeclient.core.net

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

    @PublishedApi
    internal suspend inline fun <reified T> authorized(
        crossinline operation: suspend (String) -> JsonElement?,
    ): T {
        val generation = session.sessionGeneration
        val sent = session.validAccessToken()
            ?: throw ApiError.Business(401, "登录状态已失效，请重新登录")
        return try {
            decodeEnvelopeData<T>(operation(sent))
        } catch (e: ApiError) {
            if (!e.isUnauthorized) throw e
            if (session.sessionGeneration != generation) throw e
            val renewed = session.refreshAfterUnauthorized(sent) ?: throw e
            if (session.sessionGeneration != generation) throw e
            val data = try {
                operation(renewed)
            } catch (e2: ApiError) {
                if (e2.isUnauthorized && generation == session.sessionGeneration && session.accessTokenSnapshot() == renewed) session.clearLocalSession()
                throw e2
            }
            decodeEnvelopeData<T>(data)
        }
    }
}
