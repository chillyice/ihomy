package top.ihomy.app.nativeclient.features.health

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import top.ihomy.app.nativeclient.core.config.AppConfig
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * 健康数据同步内核:读 Health Connect / HMS Health Kit → 按 ≤7 天切窗 → POST /health/ingest。
 * 前台「立即同步」与每日后台任务(WorkManager)共用这一份,避免两套窗口/重试口径。
 *
 * 增量口径:上次成功同步时刻往前多取 1 小时重发(服务端按整窗删插,重发幂等),
 * 首次没记录时回填 days 天(默认 90,上限 90);不用 changesToken——服务端不接受增量补丁。
 */
object HealthSyncer {
    /** 单次请求窗口:7 天以内保证「心率小时桶 + 日聚合 + 睡眠区间」远低于后端 2000 条/请求 */
    private const val CHUNK_DAYS = 7
    private const val MAX_BACKFILL_DAYS = 90
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** 同步结果:{accepted, duplicated, rejected, skipped, requests, from, to} */
    @Synchronized
    @Throws(Exception::class)
    fun run(context: Context, token: String?, groups: List<String>?, days: Int, provider: String): JSONObject {
        if (token.isNullOrBlank()) throw IllegalStateException("未配置上传令牌")
        if (groups.isNullOrEmpty()) throw IllegalStateException("尚未授权任何权限分组")

        val owner = HealthPrefs.owner(context)
        fun checkAccount() {
            check(owner == HealthPrefs.owner(context)) { "账号已切换" }
            if (token.startsWith("hk_")) {
                check(owner.isNotBlank() && HealthPrefs.autoSync(context) && HealthPrefs.token(context) == token) { "自动同步已关闭" }
            }
        }
        checkAccount()
        val now = Instant.now()
        val backfill = days.coerceIn(1, MAX_BACKFILL_DAYS)
        val earliest = now.minus(Duration.ofDays(backfill.toLong()))
        val lastAt = HealthPrefs.lastSyncAt(context)
        var from = if (lastAt > 0) Instant.ofEpochMilli(lastAt).minus(Duration.ofHours(1)) else earliest
        if (from.isBefore(earliest)) from = earliest
        if (from.isAfter(now)) from = earliest

        // 日汇总从当地零点重算，避免用最后一小时的步数覆盖全天。
        val zone = java.time.ZoneId.systemDefault()
        from = from.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
        var accepted = 0
        var duplicated = 0
        var rejected = 0
        var skipped = 0
        var requests = 0
        var cursor = from
        while (cursor.isBefore(now)) {
            checkAccount()
            var chunkEnd = cursor.atZone(zone).plusDays(CHUNK_DAYS.toLong()).toInstant()
            if (chunkEnd.isAfter(now)) chunkEnd = now
            val payload = if (HuaweiHealthReader.PROVIDER == provider) {
                HuaweiHealthReader.buildPayloadBlocking(context, groups, cursor, chunkEnd)
            } else {
                HealthConnectReader.buildPayloadBlocking(context, groups, cursor, chunkEnd)
            }
            // 空窗不请求:没戴表/没授权那几天不该在服务端留下一次「0 条」的审计噪音
            if (!isEmpty(payload)) {
                checkAccount()
                val body = postJson(AppConfig.apiBase.trimEnd('/') + "/health/ingest", token, payload)
                val res = JSONObject(body)
                if (res.optInt("code", -1) != 0) {
                    throw IllegalStateException(res.optString("message", "上报失败"))
                }
                val data = res.optJSONObject("data")
                if (data != null) {
                    accepted += data.optInt("accepted", 0)
                    duplicated += data.optInt("duplicated", 0)
                    rejected += data.optInt("rejected", 0)
                    skipped += data.optInt("skipped", 0)
                }
                requests++
            }
            cursor = chunkEnd
        }

        val result = JSONObject()
        result.put("accepted", accepted)
        result.put("duplicated", duplicated)
        result.put("rejected", rejected)
        result.put("skipped", skipped)
        result.put("requests", requests)
        result.put("from", from.toString())
        result.put("to", now.toString())
        checkAccount()
        HealthPrefs.markSync(context, rejected == 0, if (rejected > 0) "部分数据未同步" else if (requests == 0) "暂无数据" else "同步完成")
        return result
    }

    private fun postJson(url: String, token: String, body: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(body.toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(text).optString("message") }.getOrNull()
                throw IOException(if (message.isNullOrBlank()) "HTTP ${response.code}" else message)
            }
            return text
        }
    }

    /** 请求体里 samples/sleep 都空 = 这段窗口没有数据 */
    private fun isEmpty(payload: String): Boolean {
        return try {
            val json = JSONObject(payload)
            val samples = json.optJSONArray("samples")
            samples == null || (samples.length() == 0 && (json.optJSONArray("sleep")?.length() ?: 0) == 0)
        } catch (_: Exception) {
            false
        }
    }
}
