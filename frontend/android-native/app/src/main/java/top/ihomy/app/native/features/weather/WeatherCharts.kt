package top.ihomy.app.nativeclient.features.weather

import android.graphics.Bitmap
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================================
// 通用绘制工具
// ============================================================================

private fun DrawScope.drawCanvasText(
    text: String,
    x: Float,
    y: Float,
    color: Color,
    size: Float,
    align: AndroidPaint.Align = AndroidPaint.Align.LEFT,
    bold: Boolean = false,
) {
    if (text.isEmpty()) return
    val paint = AndroidPaint().apply {
        this.color = color.toArgb()
        textSize = size
        textAlign = align
        isAntiAlias = true
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }
    drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
}

private fun DrawScope.drawDashedLine(
    start: Offset,
    end: Offset,
    color: Color,
    width: Float,
    dash: FloatArray,
) {
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = width,
        pathEffect = PathEffect.dashPathEffect(dash, 0f),
    )
}

@Composable
internal fun WeatherGlyph(
    glyph: String,
    fontSize: TextUnit,
    lineHeight: TextUnit = fontSize,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
) {
    val font = remember { FontFamily(Font(R.font.qweather_icons)) }
    Text(
        text = glyph,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontFamily = font,
        modifier = modifier,
        maxLines = 1,
        textAlign = textAlign,
    )
}

@Composable
internal fun WeatherIcon(
    code: String?,
    fontSize: TextUnit,
    lineHeight: TextUnit = fontSize,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    WeatherGlyph(
        glyph = qweatherGlyph(code),
        fontSize = fontSize,
        lineHeight = lineHeight,
        color = color,
        modifier = modifier,
    )
}

// ============================================================================
// 世界陆地轮廓路径解析(仅 M/L/Z,数据源与 web 一致)
// ============================================================================

private val PATH_TOKEN = Regex("""[MLZ]|-?\d+(?:\.\d+)?""")

private val WORLD_LAND: Path by lazy {
    val path = Path()
    var cmd = 'M'
    var first = true
    var x = 0f
    var y = 0f
    for (m in PATH_TOKEN.findAll(WORLD_LAND_PATH)) {
        val v = m.value
        when (v) {
            "M" -> cmd = 'M'
            "L" -> cmd = 'L'
            "Z" -> {
                path.close()
                cmd = 'M'
                first = true
            }
            else -> {
                if (first) {
                    x = v.toFloat()
                    first = false
                } else {
                    y = v.toFloat()
                    if (cmd == 'M') {
                        path.moveTo(x, y)
                        cmd = 'L'
                    } else {
                        path.lineTo(x, y)
                    }
                    first = true
                }
            }
        }
    }
    path
}

// ============================================================================
// 逐小时温度折线图(24h 铺满;72h 点位固定 46dp 后横向滚动,顶部/底部留白与 web 一致)
// ============================================================================

private data class HourlyPoint(val x: Float, val y: Float, val temp: Int)

private data class HourlyGeo(
    val points: List<HourlyPoint>,
    val rawMin: Int,
    val rawMax: Int,
    val dayMarks: List<Pair<Float, String>>,
    val maxIdx: Int,
    val minIdx: Int,
)

private fun smoothLinePath(pts: List<HourlyPoint>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 1) return path
    val tension = 0.35f
    for (i in 0 until pts.size - 1) {
        val p0 = pts[max(i - 1, 0)]
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = pts[minOf(i + 2, pts.size - 1)]
        val cp1x = p1.x + (p2.x - p0.x) * tension
        val cp1y = p1.y + (p2.y - p1.y) * tension
        val cp2x = p2.x - (p3.x - p1.x) * tension
        val cp2y = p2.y - (p3.y - p1.y) * tension
        path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
    }
    return path
}

private fun buildHourlyGeo(
    items: List<WeatherHourly>,
    range72: Boolean,
    chartW: Float,
    chartH: Float,
    pl: Float,
    pr: Float,
    pt: Float,
    pb: Float,
): HourlyGeo {
    val temps = items.map { it.temp ?: 0 }
    val rawMin = temps.minOrNull() ?: 0
    val rawMax = temps.maxOrNull() ?: 0
    val tMin = rawMin - 1
    val tMax = rawMax + 1
    val n = items.size
    val plotW = chartW - pl - pr
    val plotH = chartH - pt - pb
    val span = (tMax - tMin).toFloat().coerceAtLeast(1f)
    fun xOf(i: Int): Float = if (n <= 1) pl + plotW / 2f else pl + i.toFloat() / (n - 1).toFloat() * plotW
    fun yOf(t: Int): Float = pb + (1f - (t - tMin).toFloat() / span) * plotH
    val pts = items.mapIndexed { i, h ->
        val t = h.temp ?: 0
        HourlyPoint(xOf(i), yOf(t), t)
    }
    var maxIdx = 0
    var minIdx = 0
    for (i in pts.indices) {
        if (pts[i].temp > pts[maxIdx].temp) maxIdx = i
        if (pts[i].temp < pts[minIdx].temp) minIdx = i
    }
    val marks = if (range72 && n > 0) {
        buildList {
            for (i in 1 until n) {
                val cur = items[i].fxTime.orEmpty().take(10)
                val prev = items[i - 1].fxTime.orEmpty().take(10)
                if (cur != prev) add(pts[i].x to fmtMD(items[i].fxTime))
            }
        }
    } else {
        emptyList()
    }
    return HourlyGeo(pts, rawMin, rawMax, marks, maxIdx, minIdx)
}

@Composable
internal fun HourlyTempChart(
    items: List<WeatherHourly>,
    effRange: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    var selected by remember(items, effRange) { mutableStateOf<Int?>(null) }
    var tipSize by remember { mutableStateOf(IntSize.Zero) }

    val chartHeightDp = 230.dp
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val boxWidth = maxWidth
        val n = items.size
        val chartWidthDp = if (effRange == 72 && n > 0) maxOf(boxWidth, 46.dp * n) else maxOf(boxWidth, 320.dp)
        val chartWidthPx = with(density) { chartWidthDp.toPx() }
        val chartHeightPx = with(density) { chartHeightDp.toPx() }
        val pl = with(density) { 14.dp.toPx() }
        val pr = with(density) { 14.dp.toPx() }
        val pt = with(density) { 34.dp.toPx() }
        val pb = with(density) { 40.dp.toPx() }

        val geo = remember(items, effRange, chartWidthPx, chartHeightPx) {
            buildHourlyGeo(items, effRange == 72, chartWidthPx, chartHeightPx, pl, pr, pt, pb)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll),
        ) {
            Box(modifier = Modifier.width(chartWidthDp).height(chartHeightDp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(items, effRange, chartWidthPx) {
                            detectTapGestures { tap ->
                                if (n > 0) {
                                    val frac = if (n == 1) 0f else (tap.x - pl) / (chartWidthPx - pl - pr)
                                    selected = (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                }
                            }
                        },
                ) {
                    val pts = geo.points
                    if (pts.isEmpty()) return@Canvas
                    val bottomY = chartHeightPx - pb
                    val tempMaxColor = tempColor(geo.rawMax.toDouble())
                    val tempMinColor = tempColor(geo.rawMin.toDouble())
                    val tempMidColor = tempColor((geo.rawMin + geo.rawMax) / 2.0)

                    // 面积渐变(顶部暖色微透、底部淡出)
                    val linePath = smoothLinePath(pts)
                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, bottomY)
                        lineTo(pts.first().x, bottomY)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            0f to tempMaxColor.copy(alpha = 0.16f),
                            1f to tempMinColor.copy(alpha = 0.03f),
                            startY = pt,
                            endY = bottomY,
                        ),
                    )
                    // 折线:颜色随高度(温度)变化
                    if (pts.size > 1) {
                        drawPath(
                            path = linePath,
                            brush = Brush.verticalGradient(
                                0f to tempMaxColor,
                                0.5f to tempMidColor,
                                1f to tempMinColor,
                                startY = pt,
                                endY = bottomY,
                            ),
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    } else {
                        drawCircle(tempMaxColor, 4.dp.toPx(), Offset(pts[0].x, pts[0].y))
                    }

                    // 72h 按天分隔线
                    val dashPx = 4.dp.toPx()
                    for ((x, label) in geo.dayMarks) {
                        drawDashedLine(
                            start = Offset(x, pt - 8.dp.toPx()),
                            end = Offset(x, bottomY),
                            color = palette.border,
                            width = 1.dp.toPx(),
                            dash = floatArrayOf(dashPx, dashPx),
                        )
                        drawCanvasText(
                            text = label,
                            x = x + 5.dp.toPx(),
                            y = pt - 14.dp.toPx(),
                            color = palette.text2,
                            size = 10.sp.toPx(),
                            bold = true,
                        )
                    }

                    // 最高 / 最低标注
                    val maxP = pts[geo.maxIdx]
                    drawCanvasText(
                        text = "${maxP.temp}°",
                        x = maxP.x,
                        y = maxP.y - 10.dp.toPx(),
                        color = Color(0xFFC07A4A),
                        size = 11.sp.toPx(),
                        align = AndroidPaint.Align.CENTER,
                        bold = true,
                    )
                    if (geo.minIdx != geo.maxIdx) {
                        val minP = pts[geo.minIdx]
                        drawCanvasText(
                            text = "${minP.temp}°",
                            x = minP.x,
                            y = minP.y + 16.dp.toPx(),
                            color = Color(0xFF6A8AB0),
                            size = 11.sp.toPx(),
                            align = AndroidPaint.Align.CENTER,
                            bold = true,
                        )
                    }

                    // 底部时间标签(每 3 小时)
                    val labelY = chartHeightPx - 10.dp.toPx()
                    for (i in pts.indices) {
                        if (i % 3 == 0) {
                            drawCanvasText(
                                text = fmtHour(items[i].fxTime),
                                x = pts[i].x,
                                y = labelY,
                                color = palette.text,
                                size = 11.sp.toPx(),
                                align = AndroidPaint.Align.CENTER,
                            )
                        }
                    }

                    // 点击选中的竖向虚线与圆点
                    selected?.let { idx ->
                        if (idx in pts.indices) {
                            val p = pts[idx]
                            drawDashedLine(
                                start = Offset(p.x, 32.dp.toPx()),
                                end = Offset(p.x, chartHeightPx - 36.dp.toPx()),
                                color = palette.text2.copy(alpha = 0.4f),
                                width = 1.dp.toPx(),
                                dash = floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                            )
                            drawCircle(Color(0xFFFFFDF8), 5.dp.toPx(), Offset(p.x, p.y))
                            drawCircle(palette.brand, 5.dp.toPx(), Offset(p.x, p.y))
                            drawCircle(Color(0xFFFFFDF8), 5.dp.toPx(), Offset(p.x, p.y), style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                }

                selected?.let { idx ->
                    if (idx in geo.points.indices && idx in items.indices) {
                        val p = geo.points[idx]
                        val item = items[idx]
                        val xDp = with(density) { p.x.toDp() }
                        val yDp = with(density) { p.y.toDp() }
                        val tipW = with(density) { tipSize.width.toDp() }
                        val tipH = with(density) { tipSize.height.toDp() }
                        val left = (xDp - tipW / 2).coerceIn(0.dp, (chartWidthDp - tipW).coerceAtLeast(0.dp))
                        val top = (yDp - tipH * 1.2f).coerceAtLeast(0.dp)
                        Column(
                            modifier = Modifier
                                .offset(x = left, y = top)
                                .onSizeChanged { tipSize = it }
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.card2, RoundedCornerShape(10.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(text = fmtHour(item.fxTime), color = palette.text2, fontSize = 11.sp, maxLines = 1)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeatherIcon(code = item.icon, fontSize = 16.sp, lineHeight = 16.sp, color = palette.text)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${item.temp ?: "—"}° ${item.text.orEmpty()}",
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                            val pop = item.pop ?: 0
                            if (pop > 0) {
                                Text(text = "💧 ${item.pop}%", color = palette.text2, fontSize = 11.sp, maxLines = 1)
                            }
                            Text(
                                text = "${item.windDir.orEmpty()} ${item.windScale.orEmpty()}级",
                                color = palette.text2,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 24 小时空气质量走势(直线折线 + 峰值色 + 面积淡填充)
// ============================================================================

private data class AirPoint(val x: Float, val y: Float, val value: Double, val hour: WeatherAirHour)

private const val AIR_W = 720f
private const val AIR_H = 150f
private const val AIR_PT = 20f
private const val AIR_PB = 26f
private const val AIR_PL = 16f
private const val AIR_PR = 16f

@Composable
internal fun AirTrendChart(
    hours: List<WeatherAirHour>,
    modifier: Modifier = Modifier,
) {
    if (hours.size < 2) return
    val palette = LocalPalette.current
    val density = LocalDensity.current
    var selected by remember(hours) { mutableStateOf<Int?>(null) }
    var tipSize by remember { mutableStateOf(IntSize.Zero) }

    val vals = hours.map { it.aqi?.toDoubleOrNull() ?: 0.0 }
    val minV = vals.minOrNull() ?: 0.0
    val maxV = vals.maxOrNull() ?: 0.0
    val lo = max(0.0, minV - 10.0)
    val hi = maxV + 10.0
    val peakLevel = hours.maxOfOrNull { aqiLevelOf(it.level) } ?: 1
    val peakColor = aqiColor(peakLevel.toString())
    val n = hours.size
    val plotW = AIR_W - AIR_PL - AIR_PR
    val plotH = AIR_H - AIR_PT - AIR_PB
    val span = (hi - lo).coerceAtLeast(1e-6)
    fun xOf(i: Int): Float = AIR_PL + i.toFloat() / (n - 1).toFloat() * plotW
    fun yOf(v: Double): Float = AIR_PB + (1.0 - (v - lo) / span).toFloat() * plotH
    val pts = hours.mapIndexed { i, h -> AirPoint(xOf(i), yOf(vals[i]), vals[i], h) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "24 小时空气质量", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(text = "AQI ${fmtNum(minV)} ~ ${fmtNum(maxV)}", color = palette.text2, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val chartWidthDp = maxWidth
            val chartHeightDp = chartWidthDp * (AIR_H / AIR_W)
            Box(modifier = Modifier.width(chartWidthDp).height(chartHeightDp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(hours) {
                            detectTapGestures { tap ->
                                val nx = if (size.width > 0) tap.x / size.width.toFloat() else 0f
                                val vx = nx * AIR_W
                                val idx = ((vx - AIR_PL) / plotW * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                selected = idx
                            }
                        },
                ) {
                    val unit = size.width / AIR_W
                    if (unit <= 0f) return@Canvas
                    withTransform({ scale(unit, unit, pivot = Offset.Zero) }) {
                        val bottomY = AIR_H - AIR_PB
                        val linePath = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        }
                        val areaPath = Path().apply {
                            addPath(linePath)
                            lineTo(pts.last().x, bottomY)
                            lineTo(pts.first().x, bottomY)
                            close()
                        }
                        drawPath(areaPath, color = peakColor.copy(alpha = 0.12f))
                        drawPath(
                            path = linePath,
                            color = peakColor,
                            style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        // 时间标签(每 6 小时)
                        for (i in pts.indices) {
                            if (i % 6 == 0) {
                                drawCanvasText(
                                    text = fmtHour(pts[i].hour.fxTime),
                                    x = pts[i].x,
                                    y = AIR_H - 8f,
                                    color = palette.text,
                                    size = 11f,
                                    align = AndroidPaint.Align.CENTER,
                                )
                            }
                        }
                        selected?.let { idx ->
                            if (idx in pts.indices) {
                                val p = pts[idx]
                                drawDashedLine(
                                    start = Offset(p.x, AIR_PT - 8f),
                                    end = Offset(p.x, bottomY),
                                    color = palette.text2.copy(alpha = 0.4f),
                                    width = 1f,
                                    dash = floatArrayOf(3f, 3f),
                                )
                                drawCircle(aqiColor(p.hour.level), 4f, Offset(p.x, p.y))
                                drawCircle(palette.card, 4f, Offset(p.x, p.y), style = Stroke(width = 2f))
                            }
                        }
                    }
                }

                selected?.let { idx ->
                    if (idx in pts.indices) {
                        val p = pts[idx]
                        val xCenter = chartWidthDp * (p.x / AIR_W)
                        val yCenter = chartHeightDp * (p.y / AIR_H)
                        val tipW = with(density) { tipSize.width.toDp() }
                        val tipH = with(density) { tipSize.height.toDp() }
                        val left = (xCenter - tipW / 2).coerceIn(0.dp, (chartWidthDp - tipW).coerceAtLeast(0.dp))
                        val top = (yCenter - tipH * 1.2f).coerceAtLeast(0.dp)
                        Column(
                            modifier = Modifier
                                .offset(x = left, y = top)
                                .onSizeChanged { tipSize = it }
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.card2, RoundedCornerShape(10.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(text = fmtHour(p.hour.fxTime), color = palette.text2, fontSize = 11.sp, maxLines = 1)
                            Text(
                                text = "AQI ${fmtNum(p.value)} · ${p.hour.category.orEmpty()}",
                                color = aqiColor(p.hour.level),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            if (!p.hour.primary.isNullOrBlank()) {
                                Text(
                                    text = "首要污染物: ${p.hour.primary}",
                                    color = palette.text2,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 月面圆盘(64×64 viewBox,SVG 渐变/月海/环形山/阴影路径 1:1 迁移)
// ============================================================================

private val MOON_SEA_PATHS: List<Path> by lazy {
    listOf(
        "M12 23q1-8 9-9 5-2 7 3 2 3 0 5 7 3 3 8-2 4-9 1-3 6-7 3-5-3-3-11Z",
        "M35 14q4-3 7 1l2 5q5-1 7 4 2 5-2 7-5 1-7-3-5 3-7-1-2-4 1-6-4-4-1-7Z",
    ).map { PathParser().parsePathString(it).toPath() }
}

private fun buildMoonShadowPath(fraction: Double): Path {
    val radius = 29f * (1f - 2f * fraction.toFloat())
    val path = Path()
    path.moveTo(32f, 3f)
    path.arcTo(Rect(3f, 3f, 61f, 61f), -90f, -180f, false)
    if (radius == 0f) {
        path.lineTo(32f, 3f)
    } else {
        val rx = abs(radius)
        val rect = Rect(32f - rx, 3f, 32f + rx, 61f)
        if (radius > 0f) {
            path.arcTo(rect, 90f, -180f, false)
        } else {
            path.arcTo(rect, 90f, 180f, false)
        }
    }
    path.close()
    return path
}

@Composable
internal fun MoonDisc(
    code: String?,
    phase: Double? = null,
    illumination: Double? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val fraction = moonFraction(code, illumination, phase)
    val waning = moonIsWaning(code, phase)
    Box(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        if (fraction == null) {
            Text(text = "—", color = palette.text3, fontSize = 14.sp)
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val s = size.minDimension / 64f
                if (s <= 0f) return@Canvas
                withTransform({ scale(s, s, pivot = Offset.Zero) }) {
                    val center = Offset(32f, 32f)
                    val clip = Path().apply { addOval(Rect(3f, 3f, 61f, 61f)) }
                    // 月面径向渐变
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color(0xFFFFF5DB),
                            0.65f to Color(0xFFE6D6B3),
                            1f to Color(0xFFAE9E84),
                            center = Offset(25.04f, 23.3f),
                            radius = 40.6f,
                        ),
                        radius = 29f,
                        center = center,
                    )
                    clipPath(clip) {
                        // 月海
                        val sea = Color(0x57857E72)
                        for (seaPath in MOON_SEA_PATHS) {
                            drawPath(seaPath, color = sea)
                        }
                        drawCircle(color = sea, radius = 2.4f, center = Offset(51f, 19f))
                        drawCircle(color = sea, radius = 3.3f, center = Offset(38f, 41f))
                        // 环形山
                        val craterFill = Color(0xFFBCAF96)
                        val craterStroke = Color(0xFFF8EBD1)
                        for ((cx, cy, r) in listOf(Triple(21f, 43f, 3.4f), Triple(29f, 51f, 2f), Triple(46f, 37f, 1.5f))) {
                            drawCircle(craterFill, r, Offset(cx, cy))
                            drawCircle(craterStroke, r, Offset(cx, cy), style = Stroke(width = 0.85f))
                        }
                        // 背光面阴影(亏月时水平镜像)
                        if (fraction == 0.0) {
                            drawCircle(Color(0xEB232E41), 29f, center)
                        } else if (fraction < 1.0) {
                            val shadow = buildMoonShadowPath(fraction)
                            withTransform({
                                if (waning) scale(-1f, 1f, pivot = Offset(32f, 32f))
                            }) {
                                drawPath(shadow, color = Color(0xEB232E41))
                            }
                        }
                    }
                    // 外轮廓
                    drawCircle(
                        color = Color(0x7AAAB1B9),
                        radius = 29f,
                        center = center,
                        style = Stroke(width = 1f),
                    )
                }
            }
        }
    }
}

// ============================================================================
// 月亮面板(观测 + 五天月相 + 月相图谱)
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoonPanel(
    astro: SunInfo,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth <= 550.dp
        val days = astro.moonDays.take(5)
        val phaseName = moonPhaseName(astro.moonPhaseCode).ifEmpty { "—" }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card2, RoundedCornerShape(12.dp))
                .border(1.dp, palette.border, RoundedCornerShape(12.dp)),
        ) {
            // 观测头(深色夜空底)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawRect(Color(0xFF222E41))
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF3C4659), Color(0x003C4659)),
                                center = Offset(size.width * 0.02f, size.height * 0.55f),
                                radius = hypot(size.width * 0.98f, size.height * 0.55f) * 0.56f,
                            ),
                        )
                    }
                    .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 12.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val nowContent: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MoonDisc(
                            code = astro.moonPhaseCode,
                            phase = astro.moonPhase,
                            illumination = astro.moonIllumination?.toDouble(),
                            modifier = Modifier.width(64.dp),
                        )
                        Spacer(Modifier.width(13.dp))
                        Column {
                            Text(
                                text = phaseName,
                                color = Color(0xFFFAF2DF),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 25.sp,
                            )
                            Spacer(Modifier.height(5.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                MoonReading(label = "月出", value = astro.moonrise ?: "—")
                                MoonReading(label = "月落", value = astro.moonset ?: "—")
                                if (astro.moonIllumination != null) {
                                    MoonReading(label = "照明度", value = "${astro.moonIllumination}%")
                                }
                            }
                        }
                    }
                }
                val daysContent: @Composable () -> Unit = {
                    if (days.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (compact) {
                                        Modifier
                                            .drawBehind {
                                                drawLine(
                                                    color = Color(0x25FFFFFF),
                                                    start = Offset(0f, 0f),
                                                    end = Offset(size.width, 0f),
                                                    strokeWidth = 1.dp.toPx(),
                                                )
                                            }
                                            .padding(top = 10.dp)
                                    } else {
                                        Modifier
                                    },
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            days.forEach { day ->
                                Column(
                                    modifier = if (compact) Modifier.weight(1f) else Modifier.width(34.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    MoonDisc(
                                        code = day.moonPhaseCode,
                                        phase = day.moonPhase,
                                        illumination = day.moonIllumination?.toDouble(),
                                        modifier = Modifier.width(28.dp),
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = fmtMD(day.fxDate),
                                        color = Color(0xFFD3DAE2),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                if (compact) {
                    nowContent()
                    daysContent()
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        nowContent()
                        daysContent()
                    }
                }
            }

            // 月相图谱
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = "月相图谱",
                    color = palette.text2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                val columns = if (compact) 4 else 8
                val rows = MOON_PHASE_CODES.chunked(columns)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    rows.forEach { rowCodes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            rowCodes.forEach { code ->
                                val current = code == astro.moonPhaseCode
                                val shape = RoundedCornerShape(8.dp)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(shape)
                                        .background(if (current) palette.card else Color.Transparent, shape)
                                        .then(
                                            if (current) {
                                                Modifier.border(1.dp, palette.brand, shape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .padding(horizontal = 2.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    MoonDisc(code = code, modifier = Modifier.width(34.dp))
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = moonPhaseName(code),
                                        color = if (current) palette.text else palette.text2,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoonReading(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, color = Color(0xFFD3DAE2), fontSize = 12.sp, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(
            text = value,
            color = Color(0xFFFAF2DF),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

// ============================================================================
// 日月与晨昏:世界地图 + 晨昏色带 + 太阳高度曲线 + 月亮面板
// ============================================================================

private data class LatLng(val lat: Double, val lng: Double)

private val BAND_ALPHA = mapOf("civil" to 0.12f, "nautical" to 0.30f, "astronomical" to 0.48f, "night" to 0.66f)
private val BAND_ALPHA_DARK = mapOf("civil" to 0.18f, "nautical" to 0.38f, "astronomical" to 0.56f, "night" to 0.74f)

private fun bandRgb(isWarm: Boolean, isLiquid: Boolean, key: String): IntArray {
    val warm = mapOf(
        "civil" to intArrayOf(124, 108, 88),
        "nautical" to intArrayOf(86, 98, 126),
        "astronomical" to intArrayOf(56, 66, 96),
        "night" to intArrayOf(28, 32, 48),
    )
    val guangchen = mapOf(
        "civil" to intArrayOf(96, 116, 154),
        "nautical" to intArrayOf(64, 88, 134),
        "astronomical" to intArrayOf(40, 60, 104),
        "night" to intArrayOf(16, 26, 52),
    )
    val liquid = mapOf(
        "civil" to intArrayOf(96, 140, 210),
        "nautical" to intArrayOf(64, 104, 176),
        "astronomical" to intArrayOf(36, 62, 118),
        "night" to intArrayOf(12, 22, 42),
    )
    val table = when {
        isWarm -> warm
        isLiquid -> liquid
        else -> guangchen
    }
    return table[key] ?: warm.getValue("civil")
}

private fun bandColor(key: String, palette: Palette): Color {
    if (key == "day") return Color.Transparent
    val rgb = bandRgb(palette.isWarm, palette.isLiquid, key)
    val alpha = (if (palette.isDark) BAND_ALPHA_DARK else BAND_ALPHA)[key] ?: 0.2f
    return Color(rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f, alpha)
}

private fun buildBandBitmap(ss: SolarSubsolar, isWarm: Boolean, isLiquid: Boolean, isDark: Boolean): Bitmap {
    val w = MAP_W.toInt()
    val h = MAP_H.toInt()
    val pixels = IntArray(w * h)
    val decR = Math.toRadians(ss.lat)
    val sinDec = sin(decR)
    val cosDec = cos(decR)
    val thresholds = doubleArrayOf(-0.833, -6.0, -12.0, -18.0).map { sin(Math.toRadians(it)) }
    val cosH = DoubleArray(w) { x ->
        val lng = MAP_LNG_MIN + (x.toDouble() / (w - 1).toDouble()) * (MAP_LNG_MAX - MAP_LNG_MIN)
        cos(Math.toRadians(lng - ss.lng))
    }
    val keys = arrayOf("civil", "nautical", "astronomical", "night")
    val cols = keys.map { bandRgb(isWarm, isLiquid, it) }
    val alphas = keys.map { key ->
        ((if (isDark) BAND_ALPHA_DARK else BAND_ALPHA)[key] ?: 0f) * 255f
    }
    for (y in 0 until h) {
        val lat = MAP_LAT_MAX - (y.toDouble() / (h - 1).toDouble()) * (MAP_LAT_MAX - MAP_LAT_MIN)
        val latR = Math.toRadians(lat)
        val sinLat = sin(latR) * sinDec
        val cosLat = cos(latR) * cosDec
        var idx = y * w
        for (x in 0 until w) {
            val s = sinLat + cosLat * cosH[x]
            val lv = when {
                s > thresholds[0] -> -1
                s > thresholds[1] -> 0
                s > thresholds[2] -> 1
                s > thresholds[3] -> 2
                else -> 3
            }
            if (lv >= 0) {
                val c = cols[lv]
                pixels[idx] = (alphas[lv].roundToInt() shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
            }
            idx++
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

private fun fmtCoord(p: LatLng): String =
    String.format(
        Locale.US,
        "%.1f°%s %.1f°%s",
        abs(p.lat),
        if (p.lat >= 0) "N" else "S",
        abs(p.lng),
        if (p.lng >= 0) "E" else "W",
    )

private fun solarSlotPosition(list: List<SolarSlot>, epochMillis: Long, fallbackMin: Double): Double {
    if (list.isEmpty()) return 0.0
    val start = list[0].epochMillis
    if (start != null && start > 0L) {
        val t = (epochMillis - start) / 300_000.0
        // 与 web solarSamples.js 一致：上界为 slots.length，用于插值到下一格
        return t.coerceIn(0.0, list.size.toDouble())
    }
    return fallbackMin.coerceIn(0.0, maxOf(0, list.size - 1).toDouble())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeatherTerminatorMap(
    astro: SunInfo,
    city: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val screenW = LocalConfiguration.current.screenWidthDp
    val narrow = screenW <= 400
    val mid = screenW <= 900
    val scope = rememberCoroutineScope()
    val panelRequester = remember { BringIntoViewRequester() }
    fun revealPanel() {
        if (screenW <= 900) {
            scope.launch {
                delay(60)
                runCatching { panelRequester.bringIntoView() }
            }
        }
    }

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }
    LaunchedEffect(astro.generatedAt, astro.subsolar) {
        now = System.currentTimeMillis()
    }
    val baseTs = remember(astro.generatedAt, astro.subsolar) {
        astro.generatedAt?.let { raw ->
            runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
        } ?: System.currentTimeMillis()
    }
    val elapsed = ((now - baseTs) / 60_000.0).coerceAtLeast(0.0)
    val ss = astro.subsolar?.let { driftSubsolar(it, elapsed) } ?: SolarSubsolar()
    val mapReady = astro.subsolar != null

    var focus by remember(astro.lat, astro.lng) {
        mutableStateOf(
            if (astro.lat != null && astro.lng != null) LatLng(astro.lat, astro.lng) else null,
        )
    }
    val isCityFocus = focus != null && astro.lat != null && astro.lng != null &&
        abs(focus!!.lat - astro.lat) < 0.5 && abs(focus!!.lng - astro.lng) < 0.5
    val focusLabel = when {
        focus == null -> city.ifEmpty { "—" }
        isCityFocus -> city.ifEmpty { fmtCoord(focus!!) }
        else -> fmtCoord(focus!!)
    }
    val focusPos = focus?.let { solarPosition(it.lat, it.lng, ss) } ?: SunPos(0.0, 0.0)
    val stage = twilightStage(focusPos.altitude)
    val stageTint = stageColor(stage)
    val bandImage: ImageBitmap = remember(ss.lat, ss.lng, palette.isWarm, palette.isLiquid, palette.isDark) {
        buildBandBitmap(ss, palette.isWarm, palette.isLiquid, palette.isDark).asImageBitmap()
    }

    val nowMin = localNowMinutes(astro.timezone, now)
    val nextEvent = nextTwilightEvent(astro, nowMin)
    val nextInText = nextEvent?.let { e ->
        val d = e.minutes - nowMin
        if (d >= 60) "${d / 60} 小时 ${d % 60} 分后" else "${d} 分后"
    }.orEmpty()
    val marks = TWILIGHT_KEYS.mapNotNull { key ->
        val t = astroTimeOf(astro, key)
        if (t.isBlank()) null else key to t
    }
    val curveList = if (astro.timeline.isNotEmpty()) astro.timeline else astro.slots

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (mapReady) {
          Column(modifier = Modifier.fillMaxWidth()) {
            // 地图
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(MAP_W / MAP_H)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .background(palette.card2, RoundedCornerShape(12.dp))
                    .semantics { contentDescription = "点击地图上的地点，查看那里此刻的晨昏" }
                    .pointerInput(screenW) {
                        detectTapGestures { tap ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            if (w > 0f && h > 0f) {
                                val nx = (tap.x / w).coerceIn(0f, 1f)
                                val ny = (tap.y / h).coerceIn(0f, 1f)
                                focus = LatLng(unprojectLat(ny * MAP_H), unprojectLng(nx * MAP_W))
                                revealPanel()
                            }
                        }
                    },
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    if (size.width <= 0f || size.height <= 0f) return@Canvas
                    val sx = size.width / MAP_W
                    val sy = size.height / MAP_H
                    withTransform({ scale(sx, sy, pivot = Offset.Zero) }) {
                        drawRect(color = palette.card2, size = Size(MAP_W, MAP_H))
                        drawPath(path = WORLD_LAND, color = palette.card)
                        // 晨昏色带必须压在陆地填充之上、海岸线之下
                        drawImage(
                            image = bandImage,
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(MAP_W.toInt(), MAP_H.toInt()),
                            filterQuality = FilterQuality.Low,
                        )
                        drawPath(
                            path = WORLD_LAND,
                            color = palette.text3.copy(alpha = 0.85f),
                            style = Stroke(width = 0.6f, join = StrokeJoin.Round),
                        )
                        // 经纬网
                        val gridColor = palette.text3.copy(alpha = 0.35f)
                        var lng = -150
                        while (lng <= 150) {
                            val gx = projectToMapX(lng.toDouble())
                            drawLine(gridColor, Offset(gx, 0f), Offset(gx, MAP_H), strokeWidth = 0.4f)
                            lng += 30
                        }
                        var lat = -30
                        while (lat <= 60) {
                            val gy = projectToMapY(lat.toDouble())
                            drawLine(gridColor, Offset(0f, gy), Offset(MAP_W, gy), strokeWidth = 0.4f)
                            lat += 30
                        }
                        // 赤道与本初子午线略重
                        val heavy = palette.text3.copy(alpha = 0.6f)
                        val eqY = projectToMapY(0.0)
                        val eqX = projectToMapX(0.0)
                        drawLine(heavy, Offset(0f, eqY), Offset(MAP_W, eqY), strokeWidth = 0.4f)
                        drawLine(heavy, Offset(eqX, 0f), Offset(eqX, MAP_H), strokeWidth = 0.4f)
                        // 城市点
                        if (astro.lat != null && astro.lng != null) {
                            drawCircle(
                                color = palette.brand,
                                radius = 2.4f,
                                center = Offset(projectToMapX(astro.lng), projectToMapY(astro.lat)),
                            )
                        }
                    }
                }
                if (astro.lat != null && astro.lng != null) {
                    val mx = maxWidth * (projectToMapX(astro.lng) / MAP_W)
                    val my = maxHeight * (projectToMapY(astro.lat) / MAP_H)
                    Box(
                        modifier = Modifier
                            .offset(x = mx - 12.dp, y = my - 12.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, palette.brand.copy(alpha = 0.5f), CircleShape)
                            .epClickable {
                                focus = LatLng(astro.lat, astro.lng)
                                revealPanel()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(palette.brand, CircleShape)
                                .border(2.dp, palette.card, CircleShape),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // 图例
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (s in STAGE_ORDER) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 16.dp, height = 11.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(bandColor(s, palette), RoundedCornerShape(2.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(2.dp)),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(text = stageLabel(s), color = palette.text2, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "点击地图上的地点，查看那里此刻的晨昏",
                color = palette.text3,
                fontSize = 11.sp,
            )
          }
        }

        // 面板
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(panelRequester),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (mapReady) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(stageTint.copy(alpha = 0x22 / 255f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stageLabel(stage),
                            color = stageTint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(text = "此刻 · $focusLabel", color = palette.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MapFig(
                        label = "太阳高度",
                        value = String.format(Locale.US, "%.1f°", focusPos.altitude),
                        modifier = Modifier.weight(1f),
                    )
                    MapFig(
                        label = "方位",
                        value = String.format(Locale.US, "%.1f°", focusPos.azimuth),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (marks.isNotEmpty()) {
                Text(
                    text = "当地今日" + if (city.isNotBlank()) " · $city" else "",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "下一阶段", color = palette.text2, fontSize = 11.sp)
                    Spacer(Modifier.width(10.dp))
                    if (nextEvent != null) {
                        Text(
                            text = "${twilightLabel(nextEvent.key)} ${nextEvent.time}",
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (nextInText.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Text(text = nextInText, color = palette.text2, fontSize = 11.sp)
                        }
                    } else {
                        Text(text = "—", color = palette.text, fontSize = 15.sp)
                    }
                }
                // 9 个晨昏时刻(3 列)
                val gap = if (mid) 5.dp else 6.dp
                val cellPadH = if (narrow) 5.dp else if (mid) 6.dp else 8.dp
                val cellPadV = if (narrow) 4.dp else if (mid) 5.dp else 6.dp
                val timeFont = if (mid) 12.5.sp else 13.sp
                val labelFont = if (narrow) 9.sp else if (mid) 9.5.sp else 10.sp
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    marks.chunked(3).forEach { rowMarks ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            for (i in 0 until 3) {
                                val m = rowMarks.getOrNull(i)
                                if (m == null) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val isSun = m.first in SUN_KEYS
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSun) palette.brand.copy(alpha = 0.1f) else palette.card2,
                                                RoundedCornerShape(8.dp),
                                            )
                                            .padding(horizontal = cellPadH, vertical = cellPadV),
                                    ) {
                                        Text(
                                            text = m.second,
                                            color = palette.text,
                                            fontSize = timeFont,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = twilightLabel(m.first),
                                            color = palette.text2,
                                            fontSize = labelFont,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 今日太阳高度曲线
            if (curveList.size >= 2) {
                Text(
                    text = "今日太阳高度",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                SunAltitudeCurve(
                    list = curveList,
                    nowMillis = now,
                    nowMin = nowMin,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth().aspectRatio(720f / 90f),
                )
            }

            if (!astro.moonPhaseCode.isNullOrBlank()) {
                MoonPanel(astro = astro)
            }
        }
    }
}

@Composable
private fun MapFig(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card2, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(text = value, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SunAltitudeCurve(
    list: List<SolarSlot>,
    nowMillis: Long,
    nowMin: Int,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (size.width <= 0f) return@Canvas
        val unit = size.width / 720f
        val curveW = 720f
        val curveH = 90f
        val lo = -30f
        val hi = 90f
        fun yOf(a: Double): Float {
            val clamped = a.toFloat().coerceIn(lo, hi)
            return curveH - 16f - ((clamped - lo) / (hi - lo)) * (curveH - 32f)
        }
        fun xOf(t: Double): Float = 16f + (t.toFloat() / (list.size - 1).toFloat()) * (curveW - 32f)
        val t = minOf(
            (list.size - 1).toDouble(),
            solarSlotPosition(list, nowMillis, nowMin / 5.0),
        )
        val i0 = floor(t).toInt().coerceIn(0, list.size - 1)
        val i1 = minOf(i0 + 1, list.size - 1)
        val alt = list[i0].altitude + (list[i1].altitude - list[i0].altitude) * (t - i0)
        val sunBelow = alt < -0.833
        val sunColor = if (sunBelow) palette.text2 else if (palette.isDark) Color(0xFFEFBD65) else Color(0xFFB77627)
        val brand = palette.brand

        withTransform({ scale(unit, unit, pivot = Offset.Zero) }) {
            // 晨昏档位背景带(民用/航海/天文)
            val bandKeys = listOf("civil", "nautical", "astronomical")
            val bandValues = listOf(-6.0, -12.0, -18.0)
            for (i in bandKeys.indices) {
                val by = yOf(bandValues[i])
                drawRect(
                    color = bandColor(bandKeys[i], palette),
                    topLeft = Offset(0f, by),
                    size = Size(curveW, curveH - by),
                )
                drawLine(
                    color = palette.text3.copy(alpha = 0.5f),
                    start = Offset(0f, by),
                    end = Offset(curveW, by),
                    strokeWidth = 0.5f,
                )
            }
            // 0° 地平线
            val horizonY = yOf(0.0)
            drawDashedLine(
                start = Offset(0f, horizonY),
                end = Offset(curveW, horizonY),
                color = palette.text3.copy(alpha = 0.55f),
                width = 1f,
                dash = floatArrayOf(6f, 4f),
            )
            // 面积 + 曲线
            val linePath = Path()
            for (i in list.indices) {
                val x = xOf(i.toDouble())
                val y = yOf(list[i].altitude)
                if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
            }
            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(xOf((list.size - 1).toDouble()), curveH)
                lineTo(xOf(0.0), curveH)
                close()
            }
            drawPath(areaPath, color = brand.copy(alpha = 0.12f))
            drawPath(
                path = linePath,
                color = brand,
                style = Stroke(width = 1.8f, join = StrokeJoin.Round),
            )
            // 此刻太阳
            val nowX = xOf(t)
            val nowY = yOf(alt)
            drawCircle(sunColor.copy(alpha = 0.14f), 15f, Offset(nowX, nowY))
            for (i in 1..8) {
                val outer = if (i % 2 == 0) 11f else 13f
                rotate(degrees = i * 45f, pivot = Offset(nowX, nowY)) {
                    drawLine(
                        color = sunColor,
                        start = Offset(nowX, nowY - 9f),
                        end = Offset(nowX, nowY - outer),
                        strokeWidth = 1.7f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            if (sunBelow) {
                drawCircle(color = palette.card2, radius = 6.1f, center = Offset(nowX, nowY))
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color(0xFFFFF5C3),
                            0.62f to Color(0xFFFFD169),
                            1f to Color(0xFFE9973B),
                        ),
                        center = Offset(nowX - 1.464f, nowY - 2.196f),
                        radius = 9.15f,
                    ),
                    radius = 6.1f,
                    center = Offset(nowX, nowY),
                )
            }
            drawCircle(
                color = sunColor,
                radius = 6.1f,
                center = Offset(nowX, nowY),
                style = Stroke(width = 1.1f),
            )
        }
    }
}
