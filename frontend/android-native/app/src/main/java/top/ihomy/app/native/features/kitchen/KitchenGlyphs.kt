package top.ihomy.app.nativeclient.features.kitchen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 厨房用到的 Element Plus 图标（Bowl / Sunny / Timer / Goods / Box / Cpu / Location / Play）。
 * 共享的 EpGlyph 没有这些形状，这里用 Canvas 手绘成同样的线性风格。
 */

@Composable
internal fun BowlGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.08f
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.36f),
            size = Size(w * 0.72f, h * 0.5f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.1f, h * 0.61f),
            end = Offset(w * 0.9f, h * 0.61f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        val steam = tint.copy(alpha = tint.alpha * 0.7f)
        drawLine(steam, Offset(w * 0.38f, h * 0.3f), Offset(w * 0.34f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(steam, Offset(w * 0.62f, h * 0.3f), Offset(w * 0.58f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SunnyGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val sw = w * 0.085f
        drawCircle(
            color = tint,
            radius = w * 0.2f,
            center = Offset(cx, cy),
            style = Stroke(width = sw),
        )
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            drawLine(
                color = tint,
                start = Offset(cx + c * w * 0.31f, cy + s * h * 0.31f),
                end = Offset(cx + c * w * 0.43f, cy + s * h * 0.43f),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun TimerGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.085f
        val cx = w * 0.5f
        val cy = h * 0.57f
        drawCircle(
            color = tint,
            radius = w * 0.34f,
            center = Offset(cx, cy),
            style = Stroke(width = sw),
        )
        drawLine(tint, Offset(cx, cy), Offset(cx, h * 0.37f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx, cy), Offset(w * 0.64f, h * 0.63f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.42f, h * 0.11f), Offset(w * 0.58f, h * 0.11f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun GoodsGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.085f
        val left = w * 0.16f
        val right = w * 0.84f
        val top = h * 0.24f
        val bottom = h * 0.86f
        drawRect(
            color = tint,
            topLeft = Offset(left, top),
            size = Size(right - left, bottom - top),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawLine(tint, Offset(left, h * 0.46f), Offset(right, h * 0.46f), strokeWidth = sw)
        drawLine(tint, Offset(w * 0.5f, h * 0.46f), Offset(w * 0.5f, bottom), strokeWidth = sw)
    }
}

@Composable
internal fun CpuGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.085f
        val left = w * 0.26f
        val top = h * 0.26f
        val side = w * 0.48f
        drawRect(
            color = tint,
            topLeft = Offset(left, top),
            size = Size(side, side),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawRect(
            color = tint,
            topLeft = Offset(w * 0.38f, h * 0.38f),
            size = Size(w * 0.24f, h * 0.24f),
            style = Stroke(width = sw),
        )
        val pins = listOf(0.36f, 0.5f, 0.64f)
        pins.forEach { p ->
            drawLine(tint, Offset(w * p, h * 0.12f), Offset(w * p, h * 0.26f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * p, h * 0.74f), Offset(w * p, h * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.12f, h * p), Offset(w * 0.26f, h * p), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.74f, h * p), Offset(w * 0.88f, h * p), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun LocationGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.1f
        drawCircle(
            color = tint,
            radius = w * 0.23f,
            center = Offset(w * 0.5f, h * 0.38f),
            style = Stroke(width = sw),
        )
        drawCircle(color = tint, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.38f))
        drawLine(tint, Offset(w * 0.5f, h * 0.62f), Offset(w * 0.5f, h * 0.9f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun PlayGlyph(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.34f, h * 0.22f)
            lineTo(w * 0.76f, h * 0.5f)
            lineTo(w * 0.34f, h * 0.78f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}
