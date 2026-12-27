package top.ihomy.app.nativeclient.features.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import top.ihomy.app.nativeclient.features.home.homeGet
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.BuildConfig
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.weather.SolarPosition
import top.ihomy.app.nativeclient.features.weather.SunInfo
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import kotlin.math.sin

private const val EFFECT_KEY = "ihomy:effects"

@Composable
internal fun rememberLightPreferences(): LightPrefs =
    rememberSettingsValue(EFFECT_KEY) { parseLightPrefs(it.getString(EFFECT_KEY, null)) }

internal fun SharedPreferences.saveLightPreferences(value: LightPrefs) {
    edit().putString(EFFECT_KEY, lightPrefsToJson(value).toString()).apply()
}

private val LightPrefs.hasPreferences: Boolean
    get() = shadowEnabled || weatherEffectEnabled || blobsEnabled || glassEnabled || lampMode != "off"

internal val LightPrefs.enabled: Boolean get() = masterEnabled && hasPreferences

internal fun LightPrefs.withEffects(enabled: Boolean): LightPrefs =
    if (enabled && !hasPreferences) copy(
        masterEnabled = true, shadowEnabled = true, weatherEffectEnabled = true,
        blobsEnabled = true, glassEnabled = true, lampMode = "auto",
    ) else copy(masterEnabled = enabled)

internal fun SunInfo.positionAt(now: Long): SolarPosition? {
    val slots = timeline.ifEmpty { this.slots }
    val first = slots.firstOrNull()?.epochMillis ?: return current
    if (now < first || now > (nextMidnight?.epochMillis ?: (first + 86_400_000L))) return current
    val currentSlot = slots.lastOrNull { (it.epochMillis ?: Long.MAX_VALUE) <= now } ?: return current
    return SolarPosition(currentSlot.altitude, currentSlot.azimuth ?: current?.azimuth ?: 180.0)
}

internal fun ambientAvailable(tablet: Boolean, debug: Boolean, suppressed: Boolean, routePath: String): Boolean {
    if (!(tablet || debug) || suppressed) return false
    val path = routePath.substringBefore('?').substringBefore('#').trimEnd('/')
    return path != "/tools/color" && path != "/tools/light-lab" && !quietContentRoute(path)
}

private suspend fun <T> readAmbient(request: suspend () -> T): T? = try {
    request()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** 与 Web SunLightLayer 共用日表、天气及光影偏好。整层没有输入处理和语义节点。 */
@Composable
internal fun AmbientLightLayer(routePath: String, suppressed: Boolean, guest: Boolean = false) {
    val tablet = LocalDeviceLayout.current.isTablet
    if (!tablet && !BuildConfig.DEBUG) return
    val env = LocalEnvironment.current
    val user = env.session.currentUserSnapshot()
    if (guest) {
        if (!tablet || env.session.isLoggedIn) return
    } else if (user == null || !env.session.isLoggedIn || user.role == "OPS" || user.mustChangePassword) {
        return
    }
    val prefs = rememberLightPreferences()
    if (!prefs.enabled) return

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var started by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // 跨普通路由保留同一家庭的日表与天气，从后台返回时按有效期重查，无逐帧计时器。
    var sun by remember(user?.id, user?.familyId) { mutableStateOf<SunInfo?>(null) }
    var weather by remember(user?.id, user?.familyId) { mutableStateOf<WeatherNow?>(null) }
    var sunAt by remember(user?.id, user?.familyId) { mutableStateOf(0L) }
    var weatherAt by remember(user?.id, user?.familyId) { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    if (!started || !ambientAvailable(tablet, BuildConfig.DEBUG, suppressed, routePath)) return
    val needSun = prefs.shadowEnabled || prefs.lampMode == "auto"
    LaunchedEffect(user?.id, user?.familyId, needSun, prefs.weatherEffectEnabled) {
        while (true) {
            now = System.currentTimeMillis()
            if (needSun && (now - sunAt !in 0L until 3_600_000L ||
                    (sun?.nextMidnight?.epochMillis ?: Long.MAX_VALUE) in (sunAt + 1)..now)) {
                sun = readAmbient { env.homeGet<SunInfo>("/public/sun-info") }
                sunAt = now
            }
            if (prefs.weatherEffectEnabled && now - weatherAt !in 0L until 600_000L) {
                weather = readAmbient { env.homeGet<WeatherNow>("/public/weather") }
                weatherAt = now
            }
            delay(300_000L - System.currentTimeMillis() % 300_000L)
        }
    }

    val theme by env.themeStore.theme.collectAsState()
    val dark = LocalPalette.current.isDark
    val position = sun?.positionAt(now)
    val cloud = if (prefs.weatherEffectEnabled) weather?.condition?.lowercase() else null
    val dim = when (cloud) {
        "overcast", "rain", "snow", "thunder", "fog" -> 0.62f
        "cloudy", "cloud" -> 0.82f
        else -> 1f
    }
    val altitude = position?.altitude ?: if (dark) -12.0 else 35.0
    var lampIdle by remember(prefs.lampMode, prefs.lampIdleMinutes) { mutableStateOf(false) }
    if (prefs.lampMode == "auto") {
        LaunchedEffect(prefs.lampIdleMinutes) {
            ScreensaverActivity.watchLampIdle(prefs.lampIdleMinutes) { lampIdle = it }
        }
    }
    val warm = theme == ThemePalettes.WARM
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val noon = remember(sun) {
        sun?.run { timeline.ifEmpty { slots }.maxOfOrNull { it.altitude } } ?: EQUINOX_ALTITUDE
    }
    val shade = if (prefs.shadowEnabled && warm) windowShade(skyForAltitude(altitude).level, prefs.shadowDepth, cloud) else 0f
    val projected = if (shade > 0f) rememberWindowShade(viewport, position, noon, prefs, cloud) else null
    val meter = LampLighting.meter(altitude, position?.azimuth ?: 180.0, cloud, shade, projected?.lit ?: 1f)
    var previous by remember(user?.id, user?.familyId) { mutableStateOf<Boolean?>(null) }
    val automatic = meter.automatic(previous)
    if (prefs.lampMode == "auto" && position != null && previous != automatic) {
        SideEffect { previous = automatic }
    }
    val lampPower = meter.power(prefs.lampMode, lampIdle, cloud, automatic)
    val scene = LampLighting.scene(routePath)
    val lift = lampPower > 0.01f && prefs.shadowEnabled && position != null
    Box(
        Modifier.fillMaxSize().onSizeChanged { viewport = it }
            .then(if (lift) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier)
            .drawWithCache {
                val width = size.width
                val height = size.height
                val radius = size.maxDimension.coerceAtLeast(1f)
                val sky = skyForAltitude(altitude)
                val x = sin(Math.toRadians(position?.azimuth ?: 180.0)).toFloat()
                val side = if (prefs.projectionStandard == "real") x else x * 0.72f
                val depth = (prefs.shadowDepth / 130f).coerceIn(0f, 1.6f)
                val feather = (prefs.featherStrength / 100f).coerceIn(0f, 1f)
                val gradients = mutableListOf<Brush>()
                fun glow(color: Color, strength: Float, cx: Float, cy: Float, scale: Float) {
                    if (strength <= 0f) return
                    gradients += Brush.radialGradient(
                        0f to color.copy(alpha = strength * scene),
                        0.48f to color.copy(alpha = strength * scene * 0.45f),
                        1f to color.copy(alpha = 0f),
                        center = Offset(width * cx, height * cy), radius = radius * scale,
                    )
                }
                if (!warm && prefs.blobsEnabled) {
                    glow(Color(0xFF96C5AF), 0.08f, 0f, 0f, 0.48f)
                    glow(Color(0xFFFFB184), 0.06f, 1f, 0.7f, 0.5f)
                }
                if (!warm && prefs.glassEnabled) {
                    glow(Color.White, if (dark) 0.018f else 0.045f, 0.52f, 0f, 0.68f)
                }
                if (prefs.shadowEnabled && position != null) {
                    glow(sky.color, if (dark) 0.05f else 0.08f, 0.5f, 0f, 0.84f)
                    if (altitude > 0) {
                        glow(beamColorForAltitude(altitude), 0.11f * sky.level * dim, 0.5f + side * 0.5f, 0f, 0.62f)
                    }
                    glow(Color(0xFF190F07), 0.07f * depth, 0.5f - side, 1.12f, 0.42f + feather * 0.46f)
                }
                if (dim < 1f) {
                    glow(Color(0xFF526477), (1f - dim) * 0.19f, 0.5f, 0f, 0.97f)
                }
                val origin = Offset(width * 0.382f, height * 0.382f)
                val mask = if (lift) {
                    val inner = LampLighting.maskRadius(prefs.lampBrightness, lampPower) / 0.95f
                    fun hole(distance: Float, fill: Float) = (inner + (1f - inner) * distance) to
                        Color.Black.copy(alpha = lampPower * fill)
                    Brush.radialGradient(
                        hole(0f, 1f), hole(0.3f, 0.85f), hole(0.55f, 0.6f), hole(0.8f, 0.3f), hole(1f, 0f),
                        center = origin, radius = radius * 0.95f,
                    )
                } else null
                val lamp = if (lampPower * 0.3f > 0.01f) {
                    val color = LampLighting.color(prefs.lampTemp)
                    fun stop(distance: Float, alpha: Float) = distance to
                        color.copy(alpha = 0.3f * scene * lampPower * alpha)
                    // CSS circle farthest-corner 在边长 130vmax 的正方形中半径为 65√2 vmax。
                    Brush.radialGradient(
                        stop(0f, 0.6f), stop(0.15f, 0.45f), stop(0.35f, 0.3f),
                        stop(0.55f, 0.18f), stop(0.75f, 0.08f), stop(0.95f, 0f),
                        center = origin, radius = radius * 0.65f * kotlin.math.sqrt(2f),
                    )
                } else null
                onDrawBehind {
                    for (gradient in gradients) drawRect(brush = gradient)
                    if (projected != null) drawImage(projected.image, dstSize = viewport, alpha = shade * scene)
                    if (mask != null) drawRect(brush = mask, blendMode = BlendMode.DstOut)
                    if (lamp != null) drawRect(brush = lamp)
                }
            },
    )
}
