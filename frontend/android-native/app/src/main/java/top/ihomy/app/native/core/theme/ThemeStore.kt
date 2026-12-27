package top.ihomy.app.nativeclient.core.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 主题偏好的最小存储抽象(单测用内存实现,运行时用 SharedPreferences) */
interface ThemePreferences {
    fun getString(key: String, defaultValue: String?): String?
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
}

private class SharedPrefsThemePreferences(private val prefs: SharedPreferences) : ThemePreferences {
    override fun getString(key: String, defaultValue: String?): String? = prefs.getString(key, defaultValue)
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = prefs.getBoolean(key, defaultValue)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

class InMemoryThemePreferences : ThemePreferences {
    private val values = mutableMapOf<String, Any>()

    override fun getString(key: String, defaultValue: String?): String? = values[key] as? String ?: defaultValue
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = values[key] as? Boolean ?: defaultValue
    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun putBoolean(key: String, value: Boolean) {
        values[key] = value
    }
}

/**
 * 主题状态:theme(warm / guangchen)× mode(dawn / dusk)+ autoMode。
 * 自动模式使用 /public/sun-info 日表。日表不可用时按设备时间 06:00–18:00 兜底。
 */
class ThemeStore(
    private val prefs: ThemePreferences,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _theme = MutableStateFlow(
        prefs.getString(KEY_THEME, ThemePalettes.WARM)?.takeIf(ThemePalettes::isValidTheme)
            ?: ThemePalettes.WARM.also { prefs.putString(KEY_THEME, it) },
    )
    val theme: StateFlow<String> = _theme.asStateFlow()

    private val _autoMode = MutableStateFlow(prefs.getBoolean(KEY_AUTO_MODE, true))
    val autoMode: StateFlow<Boolean> = _autoMode.asStateFlow()

    private val _mode = MutableStateFlow(
        prefs.getString(KEY_MODE, ThemePalettes.DAWN).let { if (it == ThemePalettes.DUSK) ThemePalettes.DUSK else ThemePalettes.DAWN },
    )
    val mode: StateFlow<String> = _mode.asStateFlow()

    init {
        if (_autoMode.value) {
            _mode.value = autoModeForHour(hourOf(clock()))
        }
    }

    fun setTheme(id: String) {
        if (!ThemePalettes.isValidTheme(id)) return
        _theme.value = id
        prefs.putString(KEY_THEME, id)
    }

    /** 手动选晨/暮:同时关闭自动模式(与 Web 端 stores/theme.js 一致) */
    fun setMode(mode: String) {
        val normalized = if (mode == ThemePalettes.DUSK) ThemePalettes.DUSK else ThemePalettes.DAWN
        _mode.value = normalized
        _autoMode.value = false
        prefs.putString(KEY_MODE, normalized)
        prefs.putBoolean(KEY_AUTO_MODE, false)
    }

    fun setAutoMode(enabled: Boolean) {
        _autoMode.value = enabled
        prefs.putBoolean(KEY_AUTO_MODE, enabled)
        if (enabled) {
            val derived = autoModeForHour(hourOf(clock()))
            _mode.value = derived
            prefs.putString(KEY_MODE, derived)
        }
    }

    /** 手动切换优先，晚到的日表不能覆盖用户刚选的模式。 */
    fun refreshAutoMode(isNight: Boolean? = null) {
        if (!_autoMode.value) return
        val derived = when (isNight) {
            true -> ThemePalettes.DUSK
            false -> ThemePalettes.DAWN
            null -> autoModeForHour(hourOf(clock()))
        }
        if (derived != _mode.value) {
            _mode.value = derived
        }
    }

    private fun hourOf(nowMillis: Long): Int {
        val calendar = java.util.Calendar.getInstance()
        calendar.timeInMillis = nowMillis
        return calendar.get(java.util.Calendar.HOUR_OF_DAY)
    }

    companion object {
        const val KEY_THEME = "ihomy.theme"
        const val KEY_MODE = "ihomy.mode"
        const val KEY_AUTO_MODE = "ihomy.autoMode"

        fun autoModeForHour(hour: Int): String =
            if (hour in 6 until 18) ThemePalettes.DAWN else ThemePalettes.DUSK

        fun from(context: Context): ThemeStore {
            val prefs = context.getSharedPreferences("ihomy.theme", Context.MODE_PRIVATE)
            return ThemeStore(SharedPrefsThemePreferences(prefs))
        }
    }
}
