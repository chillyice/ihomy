package top.ihomy.app.nativeclient.features.health

import android.content.Context
import android.content.SharedPreferences

/**
 * 健康同步本地存储:上传令牌 / 自动同步开关 / 已授权分组 / 上次同步结果。
 * 令牌是 hk_ 长期令牌(只能调 /health/ingest 与 /health/ping),与桌面卡片令牌同样落私有 SharedPreferences;
 * 不存登录态 JWT——前台同步由页面把当前 token 传进来,后台每日任务只认这把长期令牌。
 */
object HealthPrefs {
    private const val FILE = "ihomy_health"
    private const val KEY_TOKEN = "ingest_token"
    private const val KEY_AUTO = "auto_sync"
    private const val KEY_GROUPS = "groups"
    private const val KEY_LAST_SYNC_AT = "last_sync_at"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_MESSAGE = "last_message"
    private const val KEY_AUTO_TOKEN_ID = "auto_token_id"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun owner(context: Context): String = prefs(context).getString("owner", "").orEmpty()

    /** 令牌、授权分组、同步游标不能复用于另一个账号。 */
    fun bindAccount(context: Context, userId: String) {
        if (userId.isNotBlank() && owner(context) == userId) return
        prefs(context).edit().clear().putString("owner", userId).apply()
        HealthSyncWorker.cancel(context)
    }

    fun token(context: Context): String = prefs(context).getString(KEY_TOKEN, "").orEmpty()

    fun setToken(context: Context, token: String?) {
        prefs(context).edit().putString(KEY_TOKEN, token.orEmpty()).apply()
    }

    fun autoSync(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO, false)

    fun setAutoSync(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO, on).apply()
    }

    /** 已授权分组(大写,逗号分隔) */
    fun groups(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_GROUPS, "").orEmpty()
        return raw.split(",").map { it.trim().uppercase() }.filter { it.isNotEmpty() }
    }

    fun setGroups(context: Context, groups: List<String>?) {
        prefs(context).edit().putString(KEY_GROUPS, groups?.joinToString(",").orEmpty()).apply()
    }

    fun lastSyncAt(context: Context): Long = prefs(context).getLong(KEY_LAST_SYNC_AT, 0L)

    fun lastOk(context: Context): Boolean = prefs(context).getBoolean(KEY_LAST_OK, false)

    fun lastMessage(context: Context): String = prefs(context).getString(KEY_LAST_MESSAGE, "").orEmpty()

    /** 同步成功才推进 lastSyncAt(失败重试仍从上次成功点补) */
    fun markSync(context: Context, ok: Boolean, message: String?) {
        val editor = prefs(context).edit()
            .putBoolean(KEY_LAST_OK, ok)
            .putString(KEY_LAST_MESSAGE, message.orEmpty())
        if (ok) editor.putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
        editor.apply()
    }

    /** 自动同步用的服务端令牌 id(关闭时顺手吊销那一条) */
    fun autoTokenId(context: Context): Long =
        prefs(context).getLong(KEY_AUTO_TOKEN_ID, 0L)

    fun setAutoTokenId(context: Context, id: Long?) {
        prefs(context).edit().apply {
            if (id == null || id <= 0L) remove(KEY_AUTO_TOKEN_ID) else putLong(KEY_AUTO_TOKEN_ID, id)
        }.apply()
    }

    /** 取出并清掉本地记的令牌 id */
    fun takeAutoTokenId(context: Context): Long? {
        val id = autoTokenId(context)
        setAutoTokenId(context, null)
        return id.takeIf { it > 0L }
    }
}
