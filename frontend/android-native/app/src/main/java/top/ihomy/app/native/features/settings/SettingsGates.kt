package top.ihomy.app.nativeclient.features.settings

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import top.ihomy.app.nativeclient.features.main.NavCatalog

/** 同一设备切换账号、修改偏好时实时重读，避免旧账号的入口规则沿用到新账号。 */
@Composable
internal fun <T> rememberSettingsValue(vararg keys: String, read: (SharedPreferences) -> T): T {
    val context = LocalContext.current
    val prefs = remember(context) { settingsPrefs(context) }
    val observed = keys.toList()
    var value by remember(prefs, observed) { mutableStateOf(read(prefs)) }
    DisposableEffect(prefs, observed) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed in observed) value = read(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        value = read(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

internal data class FeatureGates(val values: Map<String, String>, val displayMode: String)

@Composable
internal fun rememberFeatureGates(userId: Long?): FeatureGates {
    val context = LocalContext.current
    return rememberSettingsValue(featureGateKey(userId), displayModeKey(userId), LEGACY_DISPLAY_MODE_KEY) {
        FeatureGates(readFeatureGates(context, userId), currentDisplayMode(it, userId))
    }
}

// 仅管本机入口，服务端权限另行校验。adult 与 Web 一致，依据当前显示模式。
internal fun isModuleEnabled(gates: FeatureGates, code: String): Boolean {
    if (code == "settings" || code == "ops") return true
    if (code.startsWith("game:") && !isModuleEnabled(gates, "games")) return false
    return when (gates.values[code]) {
        "off" -> false
        "adult" -> gates.displayMode != "child"
        else -> true
    }
}

private val gatePaths by lazy {
    (NavCatalog.NAV_PATHS.entries.associate { it.value to it.key } + gameGatePaths)
        .entries.sortedByDescending { it.key.length }
}

internal fun isPathEnabled(gates: FeatureGates, path: String): Boolean {
    val route = path.substringBefore('?').substringBefore('#')
    if (route.startsWith("/n/")) return isModuleEnabled(gates, "touch")
    val hit = gatePaths.firstOrNull { (prefix, _) -> route == prefix || route.startsWith("$prefix/") }
    return hit == null || isModuleEnabled(gates, hit.value)
}

internal data class SettingsLanguage(val locale: String) {
    operator fun invoke(zh: String, en: String): String = if (locale == "en") en else zh
}

@Composable
internal fun rememberSettingsLanguage(): SettingsLanguage =
    rememberSettingsValue("locale") { SettingsLanguage(it.getString("locale", null) ?: "zh-CN") }
