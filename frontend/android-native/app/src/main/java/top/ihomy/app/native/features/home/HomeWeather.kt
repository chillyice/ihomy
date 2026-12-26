package top.ihomy.app.nativeclient.features.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import top.ihomy.app.nativeclient.features.weather.weatherNeedsRefresh
import java.time.LocalDate

/** 仅供首页公开读取。游客使用匿名端点，已登录请求失败不降级为演示家庭数据。 */
internal suspend inline fun <reified T> AppEnvironment.homeGet(
    path: String,
    query: Map<String, String?> = emptyMap(),
): T = if (session.isLoggedIn) api.get(path, query) else decodeEnvelopeData(http.get(path, query))

/** 明细已包含实况。仅显示问候栏时取实况，离开前台暂停刷新，恢复后检查跨日。 */
@Composable
internal fun rememberHomeWeather(retryKey: Int, forecast: Boolean): WeatherDetail? {
    val env = LocalEnvironment.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val user = env.session.currentUserSnapshot()
    var data by remember(user?.id, user?.familyId) { mutableStateOf<WeatherDetail?>(null) }
    var lastAttempt by remember(user?.id, user?.familyId, forecast, retryKey) { mutableStateOf<Long?>(null) }
    var lastDate by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(user?.id, user?.familyId, focused, forecast, retryKey) {
        if (!focused) return@LaunchedEffect
        while (true) {
            val today = LocalDate.now()
            val now = System.currentTimeMillis()
            if (weatherNeedsRefresh(now, lastAttempt, lastDate != today)) {
                val detail = if (forecast) fetch { env.homeGet<WeatherDetail>("/public/weather/detail") } else null
                val current = detail?.now ?: fetch { env.homeGet<WeatherNow>("/public/weather") }
                if (detail != null || current != null) data = (detail ?: WeatherDetail()).copy(now = current)
                lastAttempt = now
                lastDate = today
            }
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    return data
}

private suspend fun <T> fetch(request: suspend () -> T): T? = try {
    request()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
