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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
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
internal fun MorningBackdrop(scene: String, night: Boolean, hour: Int, animate: Boolean, wind: Double) {
    val alternate = remember(scene, night) { Random.nextBoolean() }
    var failed by remember(scene, night) { mutableStateOf(false) }
    val bright = !night && (scene == "clear" || scene == "cloud")
    val distant = remember { if (Random.nextBoolean()) "skyline" else "ridges" }
    val near = remember { if (Random.nextBoolean()) "park" else "sill" }
    val sky = when {
        night -> Color(0xB411203E)
        hour < 8 -> Color(0x89ED9B76)
        hour < 12 -> Color(0x454CA8E0)
        hour < 17 -> Color(0x393876C5)
        else -> Color(0x99E48156)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(if (night) Color(0xFF101B2D) else Color(0xFF3E7395))) {
        AsyncImage(
            model = sceneAsset(scene, night, alternate && !failed),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onError = { failed = true },
        )
        val horizon = if (night) Color(0xFF263D5A) else Color(0xFF93B7CD)
        val tint = if (!night && scene in setOf("snow", "rain", "fog", "thunder")) Color(0x667493AB) else sky
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            .2f to Color.Transparent, .61f to tint, .78f to horizon,
        )))
        val wide = maxWidth >= maxHeight
        val layers = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.43f)
        Row(layers) {
            val count = if (wide && distant == "skyline") 3 else 1
            repeat(count) {
                AsyncImage(
                    model = "file:///android_asset/$distant.svg",
                    contentDescription = null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        val foreground = if (wide) "$near-wide" else near
        AsyncImage(
            model = "file:///android_asset/$foreground.svg",
            contentDescription = null, contentScale = ContentScale.FillBounds, modifier = layers,
        )
        if (animate) SceneMotion(scene, bright, wind)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0xAE092137), .43f to Color(0x86092137),
            .71f to if (night) Color(0x66142244) else Color.Transparent, 1f to Color(0xB2081627),
        )))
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
