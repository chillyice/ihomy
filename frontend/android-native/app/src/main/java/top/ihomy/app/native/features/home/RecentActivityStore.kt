package top.ihomy.app.nativeclient.features.home

import android.content.Context
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.AppEnvironment

private fun JsonObject.at() = (get("at") as? JsonPrimitive)?.longOrNull ?: 0L

/** 与 lastDoing.js 一样按 kind + id 取新，保留其他设备的记录与未更新的附加字段。 */
internal fun mergeRecentRecords(uid: Long, local: String?, remote: String?, next: JsonObject? = null): String {
    val items = mutableMapOf<Pair<String, String>, JsonObject>()
    fun merge(item: JsonObject) {
        val kind = (item["kind"] as? JsonPrimitive)?.contentOrNull?.uppercase() ?: return
        val id = (item["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return
        if (kind !in setOf("BOOK", "CINEMA", "GAME", "BLOG_READ", "BLOG", "DIARY") ||
            id.isBlank() || id.length > 64 || item.at() <= 0 ||
            (item["title"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()
        ) return
        val key = kind to id
        val old = items[key]
        items[key] = when {
            old == null -> item
            old.at() > item.at() -> JsonObject(item + old)
            else -> JsonObject(old + item)
        }
    }
    for (raw in listOfNotNull(remote, local)) {
        val doc = runCatching { HomeJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: continue
        if ((doc["uid"] as? JsonPrimitive)?.longOrNull != uid) continue
        (doc["items"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach(::merge)
    }
    next?.let(::merge)
    return buildJsonObject {
        put("v", 1)
        put("uid", uid)
        put("items", JsonArray(items.values.sortedByDescending { it.at() }.take(8)))
    }.toString()
}

internal object RecentActivityStore {
    private const val KEY = "recent.doing.v1"
    private val lock = Mutex()
    val revision = mutableLongStateOf(0L)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("ihomy_recent", Context.MODE_PRIVATE)

    fun read(context: Context, uid: Long) = prefs(context).getString(HomePrefs.cacheKey(KEY, uid), null)

    /** 先落本地再合并远端。GET 失败只能留待下次重试，不能用单台设备记录覆盖完整偏好。 */
    fun record(
        context: Context,
        env: AppEnvironment,
        generation: Long,
        kind: String,
        id: String,
        title: String,
        progress: Int? = null,
        episodeId: String? = null,
        episodeCode: String? = null,
        authorId: Long? = null,
    ) {
        val uid = env.session.currentUserSnapshot()?.id ?: return
        if (env.session.sessionGeneration != generation || title.isBlank() || id.isBlank()) return
        val next = buildJsonObject {
            put("kind", kind)
            put("id", id)
            put("title", title.trim().take(120))
            put("at", System.currentTimeMillis())
            progress?.let { put("progress", it.coerceIn(0, 100)) }
            episodeId?.let { put("episodeId", it) }
            episodeCode?.let { put("episodeCode", it.take(16)) }
            authorId?.takeIf { it > 0L }?.let { put("authorId", it) }
        }
        val app = context.applicationContext
        val sp = prefs(app)
        val key = HomePrefs.cacheKey(KEY, uid)
        val value = mergeRecentRecords(uid, sp.getString(key, null), null, next)
        sp.edit().putString(key, value).putBoolean("$key:pending", true).apply()
        revision.longValue++
        env.scope.launch { sync(app, env, uid, generation) }
    }

    suspend fun sync(context: Context, env: AppEnvironment, uid: Long, generation: Long) = lock.withLock {
        fun current() = env.session.sessionGeneration == generation && env.session.currentUserSnapshot()?.id == uid
        if (!current()) return@withLock
        val map = HomePrefs.accountValues(env, uid) ?: return@withLock
        if (!current()) return@withLock
        val sp = prefs(context)
        val key = HomePrefs.cacheKey(KEY, uid)
        val local = sp.getString(key, null)
        val remote = map[KEY]
        if (local == null && remote == null) return@withLock
        val merged = mergeRecentRecords(uid, local, remote)
        if (merged != local) {
            sp.edit().putString(key, merged).apply()
            revision.longValue++
        }
        if (!sp.getBoolean("$key:pending", false)) return@withLock
        try {
            if (merged != remote) env.api.put<Unit, Map<String, String>>("/user-pref", mapOf("key" to KEY, "value" to merged))
            HomePrefs.invalidateAccountValues()
            if (current() && sp.getString(key, null) == merged) sp.edit().remove("$key:pending").apply()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 下次回首页时重试。
        }
    }
}
