package top.ihomy.app.nativeclient.platform

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 本机客户端偏好(对应 Web 壳 localStorage 的几项安全/体验开关)。
 * 键名与 Web 保持同一口径,方便从旧壳迁移时语义一致。
 */
object LocalPrefs {
    private const val FILE = "ihomy_client_prefs"

    const val HAPTICS_KEY = "ihomy:haptics:v1"
    const val VAULT_LOCK_KEY = "ihomy:vault:bio:on"
    const val VAULT_UNTIL_KEY = "ihomy:vault:bio:until"
    const val APP_LOCK_KEY = "ihomy:app:lock:on"
    const val CALENDAR_LAST_KEY = "ihomy:calendar:lastExport"
    const val MOTION_KEY = "ihomy:motion"
    const val LARGER_KEY = "ihomy:larger"

    const val VAULT_GRACE_MS = 5 * 60 * 1000L
    const val APP_LOCK_AFTER_MS = 5 * 60 * 1000L

    private val _readingVersion = MutableStateFlow(0)
    val readingVersion: StateFlow<Int> = _readingVersion

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // 触觉反馈:默认开;只影响语义动作的轻震
    fun hapticsEnabled(context: Context): Boolean {
        val raw = prefs(context).getString(HAPTICS_KEY, null)
        return raw == null || raw == "1"
    }

    fun setHapticsEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putString(HAPTICS_KEY, if (on) "1" else "0").apply()
    }

    // 保险箱指纹门
    fun vaultLockEnabled(context: Context): Boolean =
        prefs(context).getString(VAULT_LOCK_KEY, null) == "1"

    fun setVaultLockEnabled(context: Context, on: Boolean) {
        val edit = prefs(context).edit()
        if (on) {
            edit.putString(VAULT_LOCK_KEY, "1")
        } else {
            edit.remove(VAULT_LOCK_KEY).remove(VAULT_UNTIL_KEY)
        }
        edit.apply()
    }

    fun vaultLockFresh(context: Context): Boolean =
        prefs(context).getLong(VAULT_UNTIL_KEY, 0L) > System.currentTimeMillis()

    fun markVaultUnlocked(context: Context) {
        prefs(context).edit()
            .putLong(VAULT_UNTIL_KEY, System.currentTimeMillis() + VAULT_GRACE_MS)
            .apply()
    }

    fun clearVaultUnlock(context: Context) {
        prefs(context).edit().remove(VAULT_UNTIL_KEY).apply()
    }

    // 应用锁
    fun appLockEnabled(context: Context): Boolean =
        prefs(context).getString(APP_LOCK_KEY, null) == "1"

    fun setAppLockEnabled(context: Context, on: Boolean) {
        val edit = prefs(context).edit()
        if (on) edit.putString(APP_LOCK_KEY, "1") else edit.remove(APP_LOCK_KEY)
        edit.apply()
    }

    // 系统日历上次导出记录
    fun calendarLastExport(context: Context): String? =
        prefs(context).getString(CALENDAR_LAST_KEY, null)

    fun setCalendarLastExport(context: Context, raw: String?) {
        val edit = prefs(context).edit()
        if (raw == null) edit.remove(CALENDAR_LAST_KEY) else edit.putString(CALENDAR_LAST_KEY, raw)
        edit.apply()
    }

    // 阅读偏好(与 Web DeviceSettings 的 localStorage 键一致)
    fun motionPref(context: Context): Boolean = prefs(context).getString(MOTION_KEY, null) == "1"

    fun setMotionPref(context: Context, on: Boolean) {
        prefs(context).edit().putString(MOTION_KEY, if (on) "1" else "0").apply()
        _readingVersion.value = _readingVersion.value + 1
    }

    fun largerPref(context: Context): Boolean = prefs(context).getString(LARGER_KEY, null) == "1"

    fun setLargerPref(context: Context, on: Boolean) {
        prefs(context).edit().putString(LARGER_KEY, if (on) "1" else "0").apply()
        _readingVersion.value = _readingVersion.value + 1
    }
}
