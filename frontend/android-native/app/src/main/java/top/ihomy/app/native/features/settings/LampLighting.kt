package top.ihomy.app.nativeclient.features.settings

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** 与 Web 的 windowLight、useSunLight 共用同一组量纲。只在更换太阳时隙或偏好时计光。 */
internal object LampLighting {
    private val workspaces = setOf("/album", "/cinema", "/plan", "/chat", "/book", "/health", "/item", "/ops", "/settings", "/storage/files")
    private val work = setOf("login", "reset-password", "vault", "loan", "tools", "task", "member", "iot")
    private val dim = setOf("overcast", "fog", "rain", "snow", "thunder")
    private val album = Regex("/album/[0-9]+")

    fun scene(path: String): Float {
        val clean = path.substringBefore('?').substringBefore('#')
        return when (clean.removePrefix("/").substringBefore('/')) {
            "blog", "diary", "library" -> 0.35f
            in work -> 0.58f
            else -> if (clean in workspaces || album.matches(clean)) 0.58f else 1f
        }
    }

    fun color(temperature: Int): Color {
        val t = temperature.coerceIn(0, 100) / 100.0
        return Color((255 - 35 * t).roundToInt(), (180 + 50 * t).roundToInt(), (100 + 155 * t).roundToInt())
    }

    data class Meter(val daylight: Double, val level: Double) {
        fun automatic(previous: Boolean?): Boolean = when {
            level <= 0.44 -> true
            level >= 0.56 -> false
            else -> previous ?: (level < 0.5)
        }

        fun power(mode: String, idle: Boolean, weather: String?, automatic: Boolean = true): Float {
            if (mode == "on") return 1f
            if (mode != "auto" || idle) return 0f
            if (weather in dim) return 1f
            if (!automatic) return 0f
            val t = ((0.56 - level) / 0.36).coerceIn(0.0, 1.0)
            val ceiling = 1 - 0.55 * ((daylight - 0.15) / 0.85).coerceIn(0.0, 1.0)
            return min(t * t * (3 - 2 * t), ceiling).toFloat()
        }
    }

    fun meter(altitude: Double, azimuth: Double, weather: String?, shade: Float, lit: Float): Meter {
        val rad = Math.PI / 180.0
        val angle = 90 - abs(azimuth - 180)
        val direct = altitude > 0 && altitude < 90 && angle > 0
        val sine = sin(altitude * rad).coerceAtLeast(0.0)
        val transmission = sine / (0.12 + 0.88 * sine)
        val flux = if (direct) transmission * cos(altitude * rad) * sin(angle * rad) else 0.0
        val cloud = weather == "cloudy" || weather == "cloud"
        val diffuse = skyForAltitude(altitude).level * (if (cloud) 0.89 else 1.0)
        val daylight = (diffuse + 0.14 * flux * (if (cloud) 0.78 else 1.0)).coerceIn(0.0, 1.0)
        val coverage = if (direct) 1 - lit.coerceIn(0f, 1f) else 1f
        val level = if (shade <= 0f) daylight else min(daylight, 0.65 - 1.8 * shade * coverage).coerceAtLeast(0.0)
        return Meter(daylight, level)
    }

    // Web 的亮度调节透光区半径，色温与亮度互不影响。
    fun maskRadius(brightness: Int, power: Float): Float =
        (0.03f + 0.97f * brightness.coerceIn(0, 100) / 100f) * 0.65f * power
}
