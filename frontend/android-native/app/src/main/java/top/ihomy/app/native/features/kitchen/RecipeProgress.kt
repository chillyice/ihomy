package top.ihomy.app.nativeclient.features.kitchen

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig

// 三端共用毫秒时间戳和从零开始的索引。运行中只保存截止时间，不逐秒上传。
@Serializable
internal data class CookingState(
    val step: Int = 0, val checked: List<Int> = emptyList(),
    val owner: Int = -1, val end: Long = 0, val left: Int = 0, val lead: Int = 0,
) {
    fun remaining(now: Long) = if (end > 0) stepTimeLeft(end, now) else left
    fun fits(steps: Int, items: Int) = step in 0 until steps && checked.all { it in 0 until items } &&
        checked.distinct().size == checked.size && owner in -1 until steps &&
        (owner >= 0 || (end == 0L && left == 0 && lead == 0))
}

@Serializable
internal data class CookingEntry(val key: String, val rev: String, val at: Long, val state: CookingState)

// 原始 JSON 来自同一个详情接口。用 UTF-8 字节做 FNV-1a 变更检查，避免错用重排前的勾选。
internal fun cookingRevision(ingredients: String?, equipment: String?, steps: String?): String {
    val raw = listOf(ingredients, equipment, steps).joinToString("\u0000") { it.orEmpty() }
    var hash = 0x811c9dc5.toInt()
    for (byte in raw.toByteArray()) hash = (hash xor (byte.toInt() and 255)) * 16777619
    return hash.toUInt().toString()
}

internal object CookingHistory {
    private const val KEY = "kitchen.follow.v1"
    private const val WEEK = 604800000L
    private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val validKey = Regex("[0-9]{1,20}\\.[0-9]{1,20}")

    fun decode(raw: String?): List<CookingEntry> = runCatching {
        format.decodeFromString<List<CookingEntry>>(raw ?: "[]")
    }.getOrDefault(emptyList())

    fun merge(rows: List<CookingEntry>, now: Long) = rows.filter { row ->
        val s = row.state
        row.at in (now - WEEK)..(now + 300000L) && validKey.matches(row.key) &&
            row.rev.toUIntOrNull() != null && s.step in -1..9999 && s.checked.size <= 200 &&
            s.checked.all { it in 0..9999 } && s.owner in -1..9999 && s.left in 0..86400 &&
            s.end in 0..(row.at + 86400000L) && s.lead in listOf(0, 15, 30)
    }.sortedWith(compareByDescending<CookingEntry> { it.at }.thenBy { it.key }).distinctBy { it.key }.take(12)

    class Store(context: Context, private val env: AppEnvironment, recipe: RecipeDetail) {
        private val app = context.applicationContext
        private val id = recipe.id
        private val name = recipe.name
        private val prefs = context.applicationContext.getSharedPreferences("kitchen_progress", Context.MODE_PRIVATE)
        private val generation = env.session.sessionGeneration
        private val user = env.session.currentUserSnapshot()
        private val uid = if (env.session.isLoggedIn) user?.id else null
        private val local = "${AppConfig.apiBase}:$KEY:${uid ?: "guest"}"
        private val key = "${user?.familyId ?: 0}.${recipe.id}"
        private val rev = cookingRevision(recipe.ingredients, recipe.equipment, recipe.steps)
        private fun current() = generation == env.session.sessionGeneration &&
            uid == (if (env.session.isLoggedIn) env.session.currentUserSnapshot()?.id else null)
        private fun rows() = merge(decode(prefs.getString(local, null)), System.currentTimeMillis())
        private fun write(entries: List<CookingEntry>) {
            prefs.edit().putString(local, format.encodeToString(entries)).apply()
        }
        fun read(steps: Int, items: Int) = rows().firstOrNull { it.key == key && it.rev == rev }
            ?.state?.takeIf { it.fits(steps, items) }

        fun registerTimer() {
            if (current()) DishTimers.update(app, env, id, name, rows().firstOrNull { it.key == key && it.rev == rev })
        }

        fun save(state: CookingState) {
            if (!current()) return
            val old = rows()
            val now = System.currentTimeMillis()
            val at = maxOf(now, (old.firstOrNull { it.key == key }?.at ?: 0L) + 1)
            write(merge(listOf(CookingEntry(key, rev, at, state)) + old, now))
            registerTimer()
            if (uid != null) env.scope.launch {
                delay(240)
                if (rows().firstOrNull { it.key == key }?.at == at) sync()
            }
        }

        suspend fun sync() {
            if (uid == null || !current()) return
            lock.withLock {
                if (!current()) return
                try {
                    val raw = env.api.get<Map<String, String>>("/user-pref")[KEY]
                    if (!current()) return
                    val remote = decode(raw)
                    val combined = merge(remote + rows(), System.currentTimeMillis())
                    write(combined)
                    registerTimer()
                    if (combined != remote) env.api.put<Unit, Map<String, String>>("/user-pref",
                        mapOf("key" to KEY, "value" to format.encodeToString(combined)))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 本机进度已落盘，下次进入详情重新合并。
                }
            }
        }
    }
}
