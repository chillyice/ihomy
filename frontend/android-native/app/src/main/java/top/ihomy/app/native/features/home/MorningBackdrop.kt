package top.ihomy.app.nativeclient.features.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import java.util.Locale
import kotlin.math.sin
import kotlin.random.Random

/** 与 utils/morningWeather.js 共用类型约定。只拼接本地公开素材白名单。 */
internal fun morningScene(detail: WeatherDetail?): String = when (detail?.now?.iconCode ?: detail?.nowFull?.icon) {
    "104" -> "overcast"
    "150" -> "clear"
    "302", "303", "304" -> "thunder"
    else -> detail?.now?.condition?.lowercase(Locale.ROOT)
        ?.takeIf { it in setOf("clear", "cloud", "overcast", "rain", "snow", "fog", "thunder") } ?: "clear"
}

internal fun sceneAsset(scene: String, night: Boolean, alternate: Boolean = false): String {
    val period = if (night) "night" else "day"
    val variant = if (alternate) "-alt" else ""
    return "file:///android_asset/$scene-$period$variant.webp"
}

@Composable
internal fun MorningBackdrop(scene: String, night: Boolean, animate: Boolean, wind: Double) {
    val alternate = remember(scene, night) { Random.nextBoolean() }
    var failed by remember(scene, night) { mutableStateOf(false) }
    val bright = !night && (scene == "clear" || scene == "cloud")
    val shade = when {
        night -> listOf(Color(0x26050A16), Color(0x21050A16), Color(0x73050A16))
        bright -> listOf(Color(0x590B1724), Color(0x610B1724), Color(0x9108101C))
        else -> listOf(Color(0x820B1724), Color(0x780B1724), Color(0xAB08101C))
    }
    Box(Modifier.fillMaxSize().background(if (night) Color(0xFF101B2D) else Color(0xFF3E7395))) {
        AsyncImage(
            model = sceneAsset(scene, night, alternate && !failed),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onError = { failed = true },
        )
        if (animate) SceneMotion(scene, bright, wind)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade[0], 0.55f to shade[1], 1f to shade[2])))
    }
}

@Composable
private fun SceneMotion(scene: String, bright: Boolean, wind: Double) {
    val wet = scene == "rain" || scene == "thunder"
    val snow = scene == "snow"
    val phase by rememberInfiniteTransition(label = "早安天气").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (wet) 1250 else if (snow) 9000 else 16000, easing = LinearEasing),
            repeatMode = if (wet || snow) RepeatMode.Restart else RepeatMode.Reverse,
        ),
        label = "云与降水",
    )
    Canvas(Modifier.fillMaxSize()) {
        val fraction = phase
        if (wet || snow) {
            val windOffset = (wind.coerceIn(0.0, 10.0) + 1).toFloat() * 14.dp.toPx()
            repeat(if (wet) 92 else 48) { i ->
                val t = (fraction + i * 0.371f) % 1f
                val x = ((i * 0.618f % 1f) * (size.width + windOffset)) - t * windOffset
                val y = size.height * t
                val ink = Color.White.copy(alpha = 0.20f + (i % 7) * 0.05f)
                if (snow) {
                    drawCircle(ink, (1f + i % 3 * 0.4f).dp.toPx(), Offset(x + sin(t * 6.28f) * 9.dp.toPx(), y))
                } else {
                    drawLine(ink, Offset(x, y), Offset(x - windOffset * 0.025f, y + size.height * 0.025f), 0.7.dp.toPx())
                }
            }
        } else {
            val center = Offset(size.width * (0.25f + 0.4f * fraction), size.height * 0.12f)
            drawRect(Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (bright) 0.23f else 0.10f), Color.Transparent),
                center,
                size.maxDimension * 0.6f,
            ))
        }
    }
}
