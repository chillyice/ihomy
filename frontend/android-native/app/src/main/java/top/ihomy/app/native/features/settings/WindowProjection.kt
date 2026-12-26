package top.ihomy.app.nativeclient.features.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.features.weather.SolarPosition
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// Web windowProjection.js 中的固定窗型。蒙版含上下各 0.036 的横档和玻璃边距。
internal const val EQUINOX_ALTITUDE = 53.35
private const val FRAME_SILL = -0.03875
private const val FRAME_HEIGHT = 1.0775
private const val RAD = PI / 180.0

internal data class WindowProjection(
    val width: Double,
    val shear: Double,
    val depth: Double,
    val left: Double,
    val top: Double,
)

internal fun windowProjection(
    width: Int,
    height: Int,
    altitude: Double,
    azimuth: Double,
    noonAltitude: Double,
    real: Boolean,
): WindowProjection? {
    if (width <= 0 || height <= 0 || !(altitude > 0 && altitude < 90 && azimuth > 90 && azimuth < 270)) return null
    val noon = if (noonAltitude.isFinite() && noonAltitude > 0) min(noonAltitude, EQUINOX_ALTITUDE + 23.44) else EQUINOX_ALTITUDE
    val phase = (EQUINOX_ALTITUDE - noon) / 23.44
    val referenceReach = height * 0.9 * (1 + phase / 6)
    val windowHeight = if (real) height * 2.0 else referenceReach * tan(noon * RAD)
    val reach = windowHeight / tan(altitude * RAD)
    val bearing = (180 - azimuth) * RAD
    val depth = if (real) cos(bearing) * reach else reach
    val shear = if (real) sin(bearing) * reach else tan(bearing) * reach
    val paneWidth = width * 0.95
    val wall = if (real) 0.0 else height * (0.05 + 0.04 * phase) - 0.15 * referenceReach
    val left = (width - paneWidth) / 2 + 0.15 * shear
    val top = wall + 0.15 * depth
    if (!left.isFinite() || !top.isFinite() || top + FRAME_SILL * depth >= height) return null
    return WindowProjection(paneWidth, shear, depth, left, top)
}

internal fun windowShade(level: Float, shadowDepth: Int, condition: String?): Float {
    val direct = when (condition) {
        "cloudy", "cloud" -> 0.78f
        "overcast" -> 0.04f
        "fog" -> 0.10f
        "rain", "snow", "thunder" -> 0f
        else -> 1f
    }
    val sky = level.coerceIn(0f, 1f)
    val alpha = ((shadowDepth / 70f) * (0.7f - 0.4f * sky)).coerceIn(0f, 1f)
    val extra = ((shadowDepth - 130) / 70f).coerceIn(0f, 1f)
    return alpha * min(0.82f, sky) * direct * (0.43f + 0.1f * extra)
}

internal data class WindowShade(val image: ImageBitmap, val lit: Float)

private fun renderShade(
    aperture: Bitmap,
    size: IntSize,
    position: SolarPosition,
    noon: Double,
    real: Boolean,
    feather: Int,
    condition: String?,
): WindowShade {
    // 与 Web 一样分散光源采样。在后台每个日表时隙只画一次，缓存上限 640×640。
    val scale = 640.0 / maxOf(640, size.width, size.height)
    val w = maxOf(1, (size.width * scale).roundToInt())
    val h = maxOf(1, (size.height * scale).roundToInt())
    val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        alpha = 16
    }
    val softness = when (condition) {
        "cloud", "cloudy" -> 0.25
        "overcast" -> 0.65
        "fog" -> 0.85
        else -> 0.0
    }
    val radius = tan((0.266 + 2 * softness) * 3.0.pow((feather.coerceIn(0, 100) - 50) / 50.0) * RAD)
    val alt = position.altitude * RAD
    val bearing = (180 - position.azimuth) * RAD
    val up = sin(alt)
    val horizontal = cos(alt)
    val matrix = Matrix()
    for (i in 0 until 8) {
        val angle = i * PI * (3 - sqrt(5.0))
        val r = radius * sqrt((i + 0.5) / 8.0)
        for (sign in listOf(-1, 1)) {
            val tangent = sign * r * cos(angle)
            val vertical = sign * r * sin(angle)
            val length = horizontal - vertical * up
            val dx = sin(bearing) * length + cos(bearing) * tangent
            val dy = cos(bearing) * length - sin(bearing) * tangent
            val rayAlt = atan2(up + vertical * horizontal, hypot(dx, dy)) / RAD
            val rayAz = 180.0 - atan2(dx, dy) / RAD
            val p = windowProjection(w, h, rayAlt, rayAz, noon, real) ?: continue
            matrix.setValues(floatArrayOf(
                (p.width / aperture.width).toFloat(),
                (p.shear * FRAME_HEIGHT / aperture.height).toFloat(),
                (p.left + p.shear * FRAME_SILL).toFloat(),
                0f, (p.depth * FRAME_HEIGHT / aperture.height).toFloat(),
                (p.top + p.depth * FRAME_SILL).toFloat(),
                0f, 0f, 1f,
            ))
            canvas.drawBitmap(aperture, matrix, paint)
        }
    }
    // 在原有的后台绘制任务里完成 24 × 24 采样，保留窗格和枝叶的实际遮挡率。
    val meter = Bitmap.createScaledBitmap(output, 24, 24, true)
    val pixels = IntArray(24 * 24)
    meter.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    val lit = pixels.sumOf { it ushr 24 } / (255f * pixels.size)
    canvas.drawColor(android.graphics.Color.BLACK, PorterDuff.Mode.SRC_OUT)
    return WindowShade(output.asImageBitmap(), lit)
}

@Composable
internal fun rememberWindowShade(
    size: IntSize,
    position: SolarPosition?,
    noon: Double,
    prefs: LightPrefs,
    condition: String?,
): WindowShade? {
    if (position == null || size.width == 0 || size.height == 0 ||
        !(position.altitude > 0 && position.altitude < 90 && position.azimuth > 90 && position.azimuth < 270)
    ) return null
    val assets = LocalContext.current.applicationContext.assets
    val mask by produceState<Bitmap?>(null, assets) {
        value = withContext(Dispatchers.IO) {
            assets.open("window-aperture.png").use { BitmapFactory.decodeStream(it) }
        }
    }
    val aperture = mask ?: return null
    val real = prefs.projectionStandard == "real"
    val feather = prefs.featherStrength
    val result by produceState<WindowShade?>(null, aperture, size, position, noon, real, feather, condition) {
        value = withContext(Dispatchers.Default) { renderShade(aperture, size, position, noon, real, feather, condition) }
    }
    return result
}
