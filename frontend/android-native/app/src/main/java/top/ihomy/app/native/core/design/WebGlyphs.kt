package top.ihomy.app.nativeclient.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 对照 web Element Plus / 自定义 SVG 的线性图标(WebGlyphs 为底栏/页头/暖居外壳所需的小图标)。
 * 形状按 web 源码的 viewBox 与描边粗细手写,颜色由调用方传入主题色。
 */
enum class WebGlyph {
    Picture,
    Camera,
    Back,
    Forward,
    ChevronRight,
    ChevronDown,
    Check,
    Search,
    Sun,
    Moon,
    Refresh,
}

@Composable
fun WebGlyphIcon(
    glyph: WebGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    strokeWidth: Float = 2f,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            when (glyph) {
                WebGlyph.Picture -> drawPicture(tint, strokeWidth)
                WebGlyph.Camera -> drawCamera(tint, strokeWidth)
                WebGlyph.Back -> drawBack(tint, strokeWidth)
                WebGlyph.Forward -> drawForward(tint, strokeWidth)
                WebGlyph.ChevronRight -> drawChevron(tint, strokeWidth, down = false)
                WebGlyph.ChevronDown -> drawChevron(tint, strokeWidth, down = true)
                WebGlyph.Check -> drawCheck(tint, strokeWidth)
                WebGlyph.Search -> drawSearch(tint, strokeWidth)
                WebGlyph.Sun -> drawSun(tint, strokeWidth)
                WebGlyph.Moon -> drawMoon(tint)
                WebGlyph.Refresh -> drawRefresh(tint, strokeWidth)
            }
        }
    }
}

private fun DrawScope.strokePaint(color: Color, width: Float) =
    Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawPicture(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    drawRoundRect(
        color = tint,
        topLeft = Offset(3f, 4f),
        size = Size(18f, 16f),
        cornerRadius = CornerRadius(3f, 3f),
        style = paint,
    )
    drawCircle(tint, radius = 1.9f, center = Offset(8.2f, 9.2f), style = Stroke(width = w))
    val path = Path().apply {
        moveTo(3.8f, 17.2f)
        lineTo(9f, 12.2f)
        lineTo(13f, 15.8f)
        lineTo(16f, 12.8f)
        lineTo(20.2f, 17f)
    }
    drawPath(path, tint, style = paint)
}

private fun DrawScope.drawCamera(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    drawRoundRect(
        color = tint,
        topLeft = Offset(2.2f, 6.4f),
        size = Size(19.6f, 14f),
        cornerRadius = CornerRadius(3.2f, 3.2f),
        style = paint,
    )
    val bump = Path().apply {
        moveTo(7f, 6.4f)
        lineTo(9f, 3.8f)
        lineTo(15f, 3.8f)
        lineTo(17f, 6.4f)
    }
    drawPath(bump, tint, style = paint)
    drawCircle(tint, radius = 3.2f, center = Offset(12f, 13.4f), style = Stroke(width = w))
}

private fun DrawScope.drawBack(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    val path = Path().apply {
        moveTo(19f, 12f)
        lineTo(5f, 12f)
        moveTo(12f, 19f)
        lineTo(5f, 12f)
        lineTo(12f, 5f)
    }
    drawPath(path, tint, style = paint)
}

private fun DrawScope.drawForward(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    val path = Path().apply {
        moveTo(5f, 12f)
        lineTo(19f, 12f)
        moveTo(12f, 5f)
        lineTo(19f, 12f)
        lineTo(12f, 19f)
    }
    drawPath(path, tint, style = paint)
}

private fun DrawScope.drawChevron(tint: Color, w: Float, down: Boolean) {
    val paint = strokePaint(tint, w)
    val path = Path().apply {
        if (down) {
            moveTo(6f, 9f)
            lineTo(12f, 15f)
            lineTo(18f, 9f)
        } else {
            moveTo(9f, 5f)
            lineTo(15f, 12f)
            lineTo(9f, 19f)
        }
    }
    drawPath(path, tint, style = paint)
}

private fun DrawScope.drawCheck(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    val path = Path().apply {
        moveTo(5f, 12.6f)
        lineTo(10f, 17.6f)
        lineTo(19f, 6.8f)
    }
    drawPath(path, tint, style = paint)
}

private fun DrawScope.drawSearch(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    drawCircle(tint, radius = 7f, center = Offset(11f, 11f), style = paint)
    drawLine(tint, Offset(16.2f, 16.2f), Offset(21f, 21f), strokeWidth = w, cap = StrokeCap.Round)
}

private fun DrawScope.drawSun(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    drawCircle(tint, radius = 4.2f, center = Offset(12f, 12f), style = paint)
    for (i in 0 until 8) {
        val rad = Math.toRadians(i * 45.0)
        val cx = 12f + kotlin.math.cos(rad).toFloat()
        val cy = 12f + kotlin.math.sin(rad).toFloat()
        drawLine(
            tint,
            Offset(cx * 1.0f + (cx - 12f) * 0.9f, cy + (cy - 12f) * 0.9f),
            Offset(12f + (cx - 12f) * 2.0f, 12f + (cy - 12f) * 2.0f),
            strokeWidth = w,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawMoon(tint: Color) {
    val path = Path().apply {
        moveTo(18.4f, 4.4f)
        cubicTo(10.2f, 6.2f, 5.6f, 12.2f, 7.6f, 18.2f)
        cubicTo(9f, 22.2f, 13.4f, 24.2f, 17.2f, 22.6f)
        cubicTo(12.4f, 21.4f, 9.2f, 17.4f, 10.2f, 12.6f)
        cubicTo(11f, 8.8f, 14f, 6f, 18.4f, 4.4f)
        close()
    }
    drawPath(path, tint)
}

private fun DrawScope.drawRefresh(tint: Color, w: Float) {
    val paint = strokePaint(tint, w)
    drawArc(
        color = tint,
        startAngle = -60f,
        sweepAngle = 300f,
        useCenter = false,
        topLeft = Offset(4f, 4f),
        size = Size(16f, 16f),
        style = paint,
    )
    val head = Path().apply {
        moveTo(16.6f, 3.4f)
        lineTo(19.6f, 6.8f)
        lineTo(15.6f, 8.4f)
    }
    drawPath(head, tint, style = paint)
}

// ---------- 暖居 SettingsIcon(对照 views/settings/SettingsIcon.vue 的 32x32 插画) ----------

private data class SvgOp(
    val d: String,
    val fill: String? = null,
    val stroke: Boolean = true,
    val fillAlpha: Float? = null,
)

private val SETTINGS_INK = Color(0xFF674D36)
private val SETTINGS_PAPER = Color(0xFFF7E9CA)
private val SETTINGS_CLAY = Color(0xFFCE8B77)
private val SETTINGS_HONEY = Color(0xFFD7B17B)
private val SETTINGS_SAGE = Color(0xFFA4B18B)
private const val INK = "ink"
private const val PAPER = "paper"
private const val CLAY = "clay"
private const val HONEY = "honey"
private const val SAGE = "sage"

private fun colorOf(key: String?, dark: Boolean): Color? = when (key) {
    INK -> if (dark) Color(0xFFEFDCC0) else SETTINGS_INK
    PAPER -> if (dark) Color(0xFF735D48) else SETTINGS_PAPER
    CLAY -> if (dark) Color(0xFF955F51) else SETTINGS_CLAY
    HONEY -> if (dark) Color(0xFF8C6B40) else SETTINGS_HONEY
    SAGE -> if (dark) Color(0xFF606F51) else SETTINGS_SAGE
    else -> null
}

private val SETTINGS_OPS: Map<String, List<SvgOp>> = mapOf(
    "profile" to listOf(
        SvgOp("M6 4h21a3 3 0 0 1 3 3v18a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3Z", fill = PAPER),
        SvgOp("M10 4v25M4.5 9h3.8m-3.8 7h3.8m-3.8 7h3.8"),
        SvgOp("M15.2 12.5a3.3 3.3 0 1 0 6.6 0a3.3 3.3 0 1 0-6.6 0Z", fill = HONEY),
        SvgOp("M12.9 23c.3-3.1 2.4-5.3 5.6-5.3s5.3 2.2 5.5 5.3Z", fill = CLAY),
    ),
    "family" to listOf(
        SvgOp("M6.5 14.5 16 6l10 8v13H6.5Z", fill = PAPER),
        SvgOp("M21 9V4.5h3.5v7", fill = HONEY),
        SvgOp("m3 14.1 12-10a1.6 1.6 0 0 1 2 0L29 14l-2.2 2.8L16 8 5.2 17Z", fill = CLAY),
        SvgOp("M10 27v-8a3.4 3.4 0 0 1 6.8 0v8Z", fill = HONEY),
        SvgOp("M19.5 16.5h4v4h-4Z", fill = SAGE),
        SvgOp("M4.5 27.5h23"),
    ),
    "dawn" to listOf(
        SvgOp("M16 3v3m8.8.8-2 2.2m5.7 6.7h-3.1m-20.8 0H2.9m3.7-9 2.2 2.2"),
        SvgOp("M9 16a7 7 0 1 0 14 0a7 7 0 1 0-14 0Z", fill = HONEY),
        SvgOp("M3.3 20.8q5-2.8 11.6-.8 7.1 2.3 13.8-1.6l-.6 5q-5.3 3.2-13 1Q8.4 22.2 4.3 25Z", fill = SAGE),
    ),
    "dusk" to listOf(
        SvgOp("M18.4 4.2A11.7 11.7 0 1 0 27.1 21a10.5 10.5 0 0 1-8.7-16.8Z", fill = HONEY),
        SvgOp("m24.7 5.3 1.1 3.3 3.2 1.2-3.2 1.1-1.1 3.3-1.2-3.3-3.1-1.1 3.1-1.2Z", fill = PAPER),
    ),
    "appearance" to listOf(
        SvgOp(
            "M16.5 4.2C9.2 3.7 4.2 9.8 4.1 16.5S9.9 28 16.4 27.6c2.8-.2 4.3-1.4 3.5-3.7-.7-2-.6-3.3.8-4.2 1.6-1 3.4.1 5.1-1 2-1.3 2.2-4.2 1.3-6.5-1.4-4.1-5.6-7.6-10.6-8Z",
            fill = PAPER,
        ),
        SvgOp("M8.3 13.8a2 2 0 1 0 4 0a2 2 0 1 0-4 0Z", fill = CLAY),
        SvgOp("M14 9.6a2 2 0 1 0 4 0a2 2 0 1 0-4 0Z", fill = HONEY),
        SvgOp("M20 12.8a2 2 0 1 0 4 0a2 2 0 1 0-4 0Z", fill = SAGE),
        SvgOp("M10.5 21a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0Z"),
    ),
    "language" to listOf(
        SvgOp("M23 3.8A12 12 0 0 1 10.3 24m5.5.9v2.5m-6 1.1q6.1-2.4 12.1 0Z", fill = HONEY),
        SvgOp("M6 13.4a9.5 9.5 0 1 0 19 0a9.5 9.5 0 1 0-19 0Z", fill = SAGE),
        SvgOp("M11.5 13.4a4 9.4 0 1 0 8 0a4 9.4 0 1 0-8 0Z"),
        SvgOp("M6 13.4h19"),
    ),
    "client" to listOf(
        SvgOp("M7.5 2.8h17a3.2 3.2 0 0 1 3.2 3.2v20a3.2 3.2 0 0 1-3.2 3.2h-17a3.2 3.2 0 0 1-3.2-3.2V6a3.2 3.2 0 0 1 3.2-3.2Z", fill = CLAY),
        SvgOp("M9.7 6h12.6a1.3 1.3 0 0 1 1.3 1.3v14.9a1.3 1.3 0 0 1-1.3 1.3H9.7a1.3 1.3 0 0 1-1.3-1.3V7.3A1.3 1.3 0 0 1 9.7 6Z", fill = PAPER),
        SvgOp("M13.7 26.1h4.5m-5.9-8.5 7.4-7.4m-5.2 8.5 4.1-4.1"),
    ),
    "settings" to listOf(
        SvgOp("M5 4h22a3 3 0 0 1 3 3v18a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3Z", fill = PAPER),
        SvgOp("M9 10.5h14m-14 5.7h14m-14 5.7h14"),
        SvgOp("M9.7 10.5a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0-4.6 0Z", fill = CLAY),
        SvgOp("M17.7 16.2a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0-4.6 0Z", fill = HONEY),
        SvgOp("M11.7 21.9a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0-4.6 0Z", fill = SAGE),
    ),
    "members" to listOf(
        SvgOp("M17.2 10.3a4.3 4.3 0 1 0 8.6 0a4.3 4.3 0 1 0-8.6 0Z", fill = HONEY),
        SvgOp("M14.4 25.8v-3.1c.3-4.3 2.7-7.1 7.2-7.1s7.2 3.3 7.3 7.5v2.7Z", fill = SAGE),
        SvgOp("M6.7 12.2a4.8 4.8 0 1 0 9.6 0a4.8 4.8 0 1 0-9.6 0Z", fill = PAPER),
        SvgOp("M3.2 27.7v-2.4c.2-4.8 3.7-7.6 8.3-7.6s8.1 2.8 8.3 7.6v2.4Z", fill = CLAY),
    ),
)

@Composable
fun SettingsIcon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    dark: Boolean = LocalPalette.current.isDark,
) {
    val ops = SETTINGS_OPS[name] ?: SETTINGS_OPS.getValue("settings")
    val parsed = remember(name) {
        ops.map { op -> op to runCatching { PathParser().parsePathString(op.d).toPath() }.getOrNull() }
    }
    val ink = colorOf(INK, dark) ?: SETTINGS_INK
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 32f
        scale(s, s, pivot = Offset.Zero) {
            parsed.forEach { (op, path) ->
                if (path == null) return@forEach
                val fill = colorOf(op.fill, dark)
                if (fill != null) {
                    drawPath(path, fill)
                }
                if (op.stroke) {
                    drawPath(
                        path = path,
                        color = ink,
                        style = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

// ---------- Element Plus 线性/面性图标(@element-plus/icons-vue 的 1024 viewBox 路径,原样搬过来) ----------

enum class EpGlyph(val paths: List<String>) {
    HomeFilled(listOf("M512 128 128 447.936V896h255.936V640H640v256h255.936V447.936z")),
    List(
        listOf(
            "M704 192h160v736H160V192h160v64h384zM288 512h448v-64H288zm0 256h448v-64H288zm96-576V96h256v96z",
        ),
    ),
    Picture(
        listOf(
            "M160 160v704h704V160zm-32-64h768a32 32 0 0 1 32 32v768a32 32 0 0 1-32 32H128a32 32 0 0 1-32-32V128a32 32 0 0 1 32-32",
            "M384 288q64 0 64 64t-64 64-64-64 64-64M185.408 876.992l-50.816-38.912L350.72 556.032a96 96 0 0 1 134.592-17.856l1.856 1.472 122.88 99.136a32 32 0 0 0 44.992-4.864l216-269.888 49.92 39.936-215.808 269.824-.256.32a96 96 0 0 1-135.04 14.464l-122.88-99.072-.64-.512a32 32 0 0 0-44.8 5.952z",
        ),
    ),
    User(
        listOf(
            "M512 512a192 192 0 1 0 0-384 192 192 0 0 0 0 384m0 64a256 256 0 1 1 0-512 256 256 0 0 1 0 512m320 320v-96a96 96 0 0 0-96-96H288a96 96 0 0 0-96 96v96a32 32 0 1 1-64 0v-96a160 160 0 0 1 160-160h448a160 160 0 0 1 160 160v96a32 32 0 1 1-64 0",
        ),
    ),
    UserFilled(
        listOf(
            "M288 320a224 224 0 1 0 448 0 224 224 0 1 0-448 0m544 608H160a32 32 0 0 1-32-32v-96a160 160 0 0 1 160-160h448a160 160 0 0 1 160 160v96a32 32 0 0 1-32 32z",
        ),
    ),
    Camera(
        listOf(
            "M896 256H128v576h768zm-199.424-64-32.064-64h-304.96l-32 64zM96 192h160l46.336-92.608A64 64 0 0 1 359.552 64h304.96a64 64 0 0 1 57.216 35.328L768.192 192H928a32 32 0 0 1 32 32v640a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V224a32 32 0 0 1 32-32m416 512a160 160 0 1 0 0-320 160 160 0 0 0 0 320m0 64a224 224 0 1 1 0-448 224 224 0 0 1 0 448",
        ),
    ),
    ArrowLeft(
        listOf(
            "M609.408 149.376 277.76 489.6a32 32 0 0 0 0 44.672l331.648 340.352a29.12 29.12 0 0 0 41.728 0 30.59 30.59 0 0 0 0-42.752L339.264 511.936l311.872-319.872a30.59 30.59 0 0 0 0-42.688 29.12 29.12 0 0 0-41.728 0",
        ),
    ),
    ArrowRight(
        listOf(
            "M340.864 149.312a30.59 30.59 0 0 0 0 42.752L652.736 512 340.864 831.872a30.59 30.59 0 0 0 0 42.752 29.12 29.12 0 0 0 41.728 0L714.24 534.336a32 32 0 0 0 0-44.672L382.592 149.376a29.12 29.12 0 0 0-41.728 0z",
        ),
    ),
    ArrowDown(
        listOf(
            "M831.872 340.864 512 652.672 192.128 340.864a30.59 30.59 0 0 0-42.752 0 29.12 29.12 0 0 0 0 41.6L489.664 714.24a32 32 0 0 0 44.672 0l340.288-331.712a29.12 29.12 0 0 0 0-41.728 30.59 30.59 0 0 0-42.752 0z",
        ),
    ),
    Check(
        listOf(
            "M406.656 706.944 195.84 496.256a32 32 0 1 0-45.248 45.248l256 256 512-512a32 32 0 0 0-45.248-45.248L406.592 706.944z",
        ),
    ),
    Search(
        listOf(
            "m795.904 750.72 124.992 124.928a32 32 0 0 1-45.248 45.248L750.656 795.904a416 416 0 1 1 45.248-45.248zM480 832a352 352 0 1 0 0-704 352 352 0 0 0 0 704",
        ),
    ),
    Refresh(
        listOf(
            "M771.776 794.88A384 384 0 0 1 128 512h64a320 320 0 0 0 555.712 216.448H654.72a32 32 0 1 1 0-64h149.056a32 32 0 0 1 32 32v148.928a32 32 0 1 1-64 0v-50.56zM276.288 295.616h92.992a32 32 0 0 1 0 64H220.16a32 32 0 0 1-32-32V178.56a32 32 0 0 1 64 0v50.56A384 384 0 0 1 896.128 512h-64a320 320 0 0 0-555.776-216.384z",
        ),
    ),
    View(
        listOf(
            "M512 160c320 0 512 352 512 352S832 864 512 864 0 512 0 512s192-352 512-352m0 64c-225.28 0-384.128 208.064-436.8 288 52.608 79.872 211.456 288 436.8 288 225.28 0 384.128-208.064 436.8-288-52.608-79.872-211.456-288-436.8-288m0 64a224 224 0 1 1 0 448 224 224 0 0 1 0-448m0 64a160.19 160.19 0 0 0-160 160c0 88.192 71.744 160 160 160s160-71.808 160-160-71.744-160-160-160",
        ),
    ),
    Hide(
        listOf(
            "M876.8 156.8c0-9.6-3.2-16-9.6-22.4s-12.8-9.6-22.4-9.6-16 3.2-22.4 9.6L736 220.8c-64-32-137.6-51.2-224-60.8-160 16-288 73.6-377.6 176S0 496 0 512s48 73.6 134.4 176c22.4 25.6 44.8 48 73.6 67.2l-86.4 89.6c-6.4 6.4-9.6 12.8-9.6 22.4s3.2 16 9.6 22.4 12.8 9.6 22.4 9.6 16-3.2 22.4-9.6l704-710.4c3.2-6.4 6.4-12.8 6.4-22.4m-646.4 528Q115.2 579.2 76.8 512q43.2-72 153.6-172.8C304 272 400 230.4 512 224c64 3.2 124.8 19.2 176 44.8l-54.4 54.4C598.4 300.8 560 288 512 288c-64 0-115.2 22.4-160 64s-64 96-64 160c0 48 12.8 89.6 35.2 124.8L256 707.2c-9.6-6.4-19.2-16-25.6-22.4m140.8-96Q352 555.2 352 512c0-44.8 16-83.2 48-112s67.2-48 112-48c28.8 0 54.4 6.4 73.6 19.2zM889.599 336c-12.8-16-28.8-28.8-41.6-41.6l-48 48c73.6 67.2 124.8 124.8 150.4 169.6q-43.2 72-153.6 172.8c-73.6 67.2-172.8 108.8-284.8 115.2-51.2-3.2-99.2-12.8-140.8-28.8l-48 48c57.6 22.4 118.4 38.4 188.8 44.8 160-16 288-73.6 377.6-176S1024 528 1024 512s-48.001-73.6-134.401-176",
            "M511.998 672c-12.8 0-25.6-3.2-38.4-6.4l-51.2 51.2c28.8 12.8 57.6 19.2 89.6 19.2 64 0 115.2-22.4 160-64 41.6-41.6 64-96 64-160 0-32-6.4-64-19.2-89.6l-51.2 51.2c3.2 12.8 6.4 25.6 6.4 38.4 0 44.8-16 83.2-48 112s-67.2 48-112 48",
        ),
    ),
    DocumentCopy(
        listOf(
            "M128 320v576h576V320zm-32-64h640a32 32 0 0 1 32 32v640a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V288a32 32 0 0 1 32-32M960 96v704a32 32 0 0 1-32 32h-96v-64h64V128H384v64h-64V96a32 32 0 0 1 32-32h576a32 32 0 0 1 32 32M256 672h320v64H256zm0-192h320v64H256z",
        ),
    ),
    Edit(
        listOf(
            "M832 512a32 32 0 1 1 64 0v352a32 32 0 0 1-32 32H160a32 32 0 0 1-32-32V160a32 32 0 0 1 32-32h352a32 32 0 0 1 0 64H192v640h640z",
            "m469.952 554.24 52.8-7.552L847.104 222.4a32 32 0 1 0-45.248-45.248L477.44 501.44l-7.552 52.8zm422.4-422.4a96 96 0 0 1 0 135.808l-331.84 331.84a32 32 0 0 1-18.112 9.088L436.8 623.68a32 32 0 0 1-36.224-36.224l15.104-105.6a32 32 0 0 1 9.024-18.112l331.904-331.84a96 96 0 0 1 135.744 0z",
        ),
    ),
    Delete(
        listOf(
            "M160 256H96a32 32 0 0 1 0-64h256V95.936a32 32 0 0 1 32-32h256a32 32 0 0 1 32 32V192h256a32 32 0 1 1 0 64h-64v672a32 32 0 0 1-32 32H192a32 32 0 0 1-32-32zm448-64v-64H416v64zM224 896h576V256H224zm192-128a32 32 0 0 1-32-32V416a32 32 0 0 1 64 0v320a32 32 0 0 1-32 32m192 0a32 32 0 0 1-32-32V416a32 32 0 0 1 64 0v320a32 32 0 0 1-32 32",
        ),
    ),
    Lock(
        listOf(
            "M224 448a32 32 0 0 0-32 32v384a32 32 0 0 0 32 32h576a32 32 0 0 0 32-32V480a32 32 0 0 0-32-32zm0-64h576a96 96 0 0 1 96 96v384a96 96 0 0 1-96 96H224a96 96 0 0 1-96-96V480a96 96 0 0 1 96-96",
            "M512 544a32 32 0 0 1 32 32v192a32 32 0 1 1-64 0V576a32 32 0 0 1 32-32m192-160v-64a192 192 0 1 0-384 0v64zM512 64a256 256 0 0 1 256 256v128H256V320A256 256 0 0 1 512 64",
        ),
    ),
    Plus(
        listOf(
            "M480 480V128a32 32 0 0 1 64 0v352h352a32 32 0 1 1 0 64H544v352a32 32 0 1 1-64 0V544H128a32 32 0 0 1 0-64z",
        ),
    ),
    Document(listOf(
        "M832 384H576V128H192v768h640zm-26.496-64L640 154.496V320zM160 64h480l256 256v608a32 32 0 0 1-32 32H160a32 32 0 0 1-32-32V96a32 32 0 0 1 32-32m160 448h384v64H320zm0-192h160v64H320zm0 384h384v64H320z",
    )),
    Notebook(listOf(
        "M192 128v768h640V128zm-32-64h704a32 32 0 0 1 32 32v832a32 32 0 0 1-32 32H160a32 32 0 0 1-32-32V96a32 32 0 0 1 32-32",
        "M672 128h64v768h-64zM96 192h128q32 0 32 32t-32 32H96q-32 0-32-32t32-32m0 192h128q32 0 32 32t-32 32H96q-32 0-32-32t32-32m0 192h128q32 0 32 32t-32 32H96q-32 0-32-32t32-32m0 192h128q32 0 32 32t-32 32H96q-32 0-32-32t32-32",
    )),
    Calendar(listOf(
        "M128 384v512h768V192H768v32a32 32 0 1 1-64 0v-32H320v32a32 32 0 0 1-64 0v-32H128v128h768v64zm192-256h384V96a32 32 0 1 1 64 0v32h160a32 32 0 0 1 32 32v768a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V160a32 32 0 0 1 32-32h160V96a32 32 0 0 1 64 0zm-32 384h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64",
    )),
    VideoPlay(listOf(
        "M512 64a448 448 0 1 1 0 896 448 448 0 0 1 0-896m0 832a384 384 0 0 0 0-768 384 384 0 0 0 0 768m-48-247.616L668.608 512 464 375.616zm10.624-342.656 249.472 166.336a48 48 0 0 1 0 79.872L474.624 718.272A48 48 0 0 1 400 678.336V345.6a48 48 0 0 1 74.624-39.936z",
    )),
    Headset(listOf(
        "M896 529.152V512a384 384 0 1 0-768 0v17.152A128 128 0 0 1 320 640v128a128 128 0 1 1-256 0V512a448 448 0 1 1 896 0v256a128 128 0 1 1-256 0V640a128 128 0 0 1 192-110.848M896 640a64 64 0 0 0-128 0v128a64 64 0 0 0 128 0zm-768 0v128a64 64 0 0 0 128 0V640a64 64 0 1 0-128 0",
    )),
    Trophy(listOf(
        "M480 896V702.08A256.26 256.26 0 0 1 264.064 512h-32.64a96 96 0 0 1-91.968-68.416L93.632 290.88a76.8 76.8 0 0 1 73.6-98.88H256V96a32 32 0 0 1 32-32h448a32 32 0 0 1 32 32v96h88.768a76.8 76.8 0 0 1 73.6 98.88L884.48 443.52A96 96 0 0 1 792.576 512h-32.64A256.26 256.26 0 0 1 544 702.08V896h128a32 32 0 1 1 0 64H352a32 32 0 1 1 0-64zm224-448V128H320v320a192 192 0 1 0 384 0m64 0h24.576a32 32 0 0 0 30.656-22.784l45.824-152.768A12.8 12.8 0 0 0 856.768 256H768zm-512 0V256h-88.768a12.8 12.8 0 0 0-12.288 16.448l45.824 152.768A32 32 0 0 0 231.424 448z",
    )),
    Medal(listOf(
        "M512 896a256 256 0 1 0 0-512 256 256 0 0 0 0 512m0 64a320 320 0 1 1 0-640 320 320 0 0 1 0 640",
        "M576 128H448v200a286.7 286.7 0 0 1 64-8c19.52 0 40.832 2.688 64 8zm64 0v219.648c24.448 9.088 50.56 20.416 78.4 33.92L757.44 128zm-256 0H266.624l39.04 253.568c27.84-13.504 53.888-24.832 78.336-33.92zM229.312 64h565.376a32 32 0 0 1 31.616 36.864L768 480c-113.792-64-199.104-96-256-96s-142.208 32-256 96l-58.304-379.136A32 32 0 0 1 229.312 64",
    )),
    Aim(listOf(
        "M512 896a384 384 0 1 0 0-768 384 384 0 0 0 0 768m0 64a448 448 0 1 1 0-896 448 448 0 0 1 0 896",
        "M512 96a32 32 0 0 1 32 32v192a32 32 0 0 1-64 0V128a32 32 0 0 1 32-32m0 576a32 32 0 0 1 32 32v192a32 32 0 1 1-64 0V704a32 32 0 0 1 32-32M96 512a32 32 0 0 1 32-32h192a32 32 0 0 1 0 64H128a32 32 0 0 1-32-32m576 0a32 32 0 0 1 32-32h192a32 32 0 1 1 0 64H704a32 32 0 0 1-32-32",
    )),
    AlarmClock(listOf(
        "M512 832a320 320 0 1 0 0-640 320 320 0 0 0 0 640m0 64a384 384 0 1 1 0-768 384 384 0 0 1 0 768",
        "m292.288 824.576 55.424 32-48 83.136a32 32 0 1 1-55.424-32zm439.424 0-55.424 32 48 83.136a32 32 0 1 0 55.424-32zM512 512h160a32 32 0 1 1 0 64H480a32 32 0 0 1-32-32V320a32 32 0 0 1 64 0zM90.496 312.256A160 160 0 0 1 312.32 90.496l-46.848 46.848a96 96 0 0 0-128 128L90.56 312.256zm835.264 0A160 160 0 0 0 704 90.496l46.848 46.848a96 96 0 0 1 128 128z",
    )),
    Star(listOf(
        "m512 747.84 228.16 119.936a6.4 6.4 0 0 0 9.28-6.72l-43.52-254.08 184.512-179.904a6.4 6.4 0 0 0-3.52-10.88l-255.104-37.12L517.76 147.904a6.4 6.4 0 0 0-11.52 0L392.192 379.072l-255.104 37.12a6.4 6.4 0 0 0-3.52 10.88L318.08 606.976l-43.584 254.08a6.4 6.4 0 0 0 9.28 6.72zM313.6 924.48a70.4 70.4 0 0 1-102.144-74.24l37.888-220.928L88.96 472.96A70.4 70.4 0 0 1 128 352.896l221.76-32.256 99.2-200.96a70.4 70.4 0 0 1 126.208 0l99.2 200.96 221.824 32.256a70.4 70.4 0 0 1 39.04 120.064L774.72 629.376l37.888 220.928a70.4 70.4 0 0 1-102.144 74.24L512 820.096l-198.4 104.32z",
    )),
    Wallet(listOf(
        "M640 288h-64V128H128v704h384v32a32 32 0 0 0 32 32H96a32 32 0 0 1-32-32V96a32 32 0 0 1 32-32h512a32 32 0 0 1 32 32z",
        "M128 320v512h768V320zm-32-64h832a32 32 0 0 1 32 32v576a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V288a32 32 0 0 1 32-32",
        "M704 640a64 64 0 1 1 0-128 64 64 0 0 1 0 128",
    )),
    Share(listOf(
        "m679.872 348.8-301.76 188.608a127.8 127.8 0 0 1 5.12 52.16l279.936 104.96a128 128 0 1 1-22.464 59.904l-279.872-104.96a128 128 0 1 1-16.64-166.272l301.696-188.608a128 128 0 1 1 33.92 54.272z",
    )),
    Box(listOf(
        "M317.056 128 128 344.064V896h768V344.064L706.944 128zm-14.528-64h418.944a32 32 0 0 1 24.064 10.88l206.528 236.096A32 32 0 0 1 960 332.032V928a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V332.032a32 32 0 0 1 7.936-21.12L278.4 75.008A32 32 0 0 1 302.528 64",
        "M64 320h896v64H64z",
        "M448 327.872V640h128V327.872L526.08 128h-28.16zM448 64h128l64 256v352a32 32 0 0 1-32 32H416a32 32 0 0 1-32-32V320z",
    )),
    MapLocation(listOf(
        "M800 416a288 288 0 1 0-576 0c0 118.144 94.528 272.128 288 456.576C705.472 688.128 800 534.144 800 416M512 960C277.312 746.688 160 565.312 160 416a352 352 0 0 1 704 0c0 149.312-117.312 330.688-352 544",
        "M512 448a64 64 0 1 0 0-128 64 64 0 0 0 0 128m0 64a128 128 0 1 1 0-256 128 128 0 0 1 0 256m345.6 192L960 960H672v-64H352v64H64l102.4-256zm-68.928 0H235.328l-76.8 192h706.944z",
    )),
    ChatDotRound(listOf(
        "m174.72 855.68 135.296-45.12 23.68 11.84C388.096 849.536 448.576 864 512 864c211.84 0 384-166.784 384-352S723.84 160 512 160 128 326.784 128 512c0 69.12 24.96 139.264 70.848 199.232l22.08 28.8-46.272 115.584zm-45.248 82.56A32 32 0 0 1 89.6 896l58.368-145.92C94.72 680.32 64 596.864 64 512 64 299.904 256 96 512 96s448 203.904 448 416-192 416-448 416a461.06 461.06 0 0 1-206.912-48.384l-175.616 58.56z",
        "M512 563.2a51.2 51.2 0 1 1 0-102.4 51.2 51.2 0 0 1 0 102.4m192 0a51.2 51.2 0 1 1 0-102.4 51.2 51.2 0 0 1 0 102.4m-384 0a51.2 51.2 0 1 1 0-102.4 51.2 51.2 0 0 1 0 102.4",
    )),
    Food(listOf(
        "M128 352.576V352a288 288 0 0 1 491.072-204.224 192 192 0 0 1 274.24 204.48 64 64 0 0 1 57.216 74.24C921.6 600.512 850.048 710.656 736 756.992V800a96 96 0 0 1-96 96H384a96 96 0 0 1-96-96v-43.008c-114.048-46.336-185.6-156.48-214.528-330.496A64 64 0 0 1 128 352.64zm64-.576h64a160 160 0 0 1 320 0h64a224 224 0 0 0-448 0m128 0h192a96 96 0 0 0-192 0m439.424 0h68.544A128.256 128.256 0 0 0 704 192c-15.36 0-29.952 2.688-43.52 7.616 11.328 18.176 20.672 37.76 27.84 58.304A64.128 64.128 0 0 1 759.424 352M672 768H352v32a32 32 0 0 0 32 32h256a32 32 0 0 0 32-32zm-342.528-64h365.056c101.504-32.64 165.76-124.928 192.896-288H136.576c27.136 163.072 91.392 255.36 192.896 288",
    )),
    Reading(listOf(
        "m512 863.36 384-54.848v-638.72L525.568 222.72a96 96 0 0 1-27.136 0L128 169.792v638.72zM137.024 106.432l370.432 52.928a32 32 0 0 0 9.088 0l370.432-52.928A64 64 0 0 1 960 169.792v638.72a64 64 0 0 1-54.976 63.36l-388.48 55.488a32 32 0 0 1-9.088 0l-388.48-55.488A64 64 0 0 1 64 808.512v-638.72a64 64 0 0 1 73.024-63.36",
        "M480 192h64v704h-64z",
    )),
    Setting(listOf(
        "M600.704 64a32 32 0 0 1 30.464 22.208l35.2 109.376c14.784 7.232 28.928 15.36 42.432 24.512l112.384-24.192a32 32 0 0 1 34.432 15.36L944.32 364.8a32 32 0 0 1-4.032 37.504l-77.12 85.12a357 357 0 0 1 0 49.024l77.12 85.248a32 32 0 0 1 4.032 37.504l-88.704 153.6a32 32 0 0 1-34.432 15.296L708.8 803.904c-13.44 9.088-27.648 17.28-42.368 24.512l-35.264 109.376A32 32 0 0 1 600.704 960H423.296a32 32 0 0 1-30.464-22.208L357.696 828.48a352 352 0 0 1-42.56-24.64l-112.32 24.256a32 32 0 0 1-34.432-15.36L79.68 659.2a32 32 0 0 1 4.032-37.504l77.12-85.248a357 357 0 0 1 0-48.896l-77.12-85.248A32 32 0 0 1 79.68 364.8l88.704-153.6a32 32 0 0 1 34.432-15.296l112.32 24.256c13.568-9.152 27.776-17.408 42.56-24.64l35.2-109.312A32 32 0 0 1 423.232 64H600.64zm-23.424 64H446.72l-36.352 113.088-24.512 11.968a294 294 0 0 0-34.816 20.096l-22.656 15.36-116.224-25.088-65.28 113.152 79.68 88.192-1.92 27.136a293 293 0 0 0 0 40.192l1.92 27.136-79.808 88.192 65.344 113.152 116.224-25.024 22.656 15.296a294 294 0 0 0 34.816 20.096l24.512 11.968L446.72 896h130.688l36.48-113.152 24.448-11.904a288 288 0 0 0 34.752-20.096l22.592-15.296 116.288 25.024 65.28-113.152-79.744-88.192 1.92-27.136a293 293 0 0 0 0-40.256l-1.92-27.136 79.808-88.128-65.344-113.152-116.288 24.96-22.592-15.232a288 288 0 0 0-34.752-20.096l-24.448-11.904L577.344 128zM512 320a192 192 0 1 1 0 384 192 192 0 0 1 0-384m0 64a128 128 0 1 0 0 256 128 128 0 0 0 0-256",
    )),
    Monitor(listOf(
        "M544 768v128h192a32 32 0 1 1 0 64H288a32 32 0 1 1 0-64h192V768H192A128 128 0 0 1 64 640V256a128 128 0 0 1 128-128h640a128 128 0 0 1 128 128v384a128 128 0 0 1-128 128zM192 192a64 64 0 0 0-64 64v384a64 64 0 0 0 64 64h640a64 64 0 0 0 64-64V256a64 64 0 0 0-64-64z",
    )),
    Tools(listOf(
        "M764.416 254.72a351.7 351.7 0 0 1 86.336 149.184H960v192.064H850.752a351.7 351.7 0 0 1-86.336 149.312l54.72 94.72-166.272 96-54.592-94.72a352.64 352.64 0 0 1-172.48 0L371.136 936l-166.272-96 54.72-94.72a351.7 351.7 0 0 1-86.336-149.312H64v-192h109.248a351.7 351.7 0 0 1 86.336-149.312L204.8 160l166.208-96h.192l54.656 94.592a352.64 352.64 0 0 1 172.48 0L652.8 64h.128L819.2 160l-54.72 94.72zM704 499.968a192 192 0 1 0-384 0 192 192 0 0 0 384 0",
    )),
    Sunny(listOf(
        "M512 704a192 192 0 1 0 0-384 192 192 0 0 0 0 384m0 64a256 256 0 1 1 0-512 256 256 0 0 1 0 512m0-704a32 32 0 0 1 32 32v64a32 32 0 0 1-64 0V96a32 32 0 0 1 32-32m0 768a32 32 0 0 1 32 32v64a32 32 0 1 1-64 0v-64a32 32 0 0 1 32-32M195.2 195.2a32 32 0 0 1 45.248 0l45.248 45.248a32 32 0 1 1-45.248 45.248L195.2 240.448a32 32 0 0 1 0-45.248m543.104 543.104a32 32 0 0 1 45.248 0l45.248 45.248a32 32 0 0 1-45.248 45.248l-45.248-45.248a32 32 0 0 1 0-45.248M64 512a32 32 0 0 1 32-32h64a32 32 0 0 1 0 64H96a32 32 0 0 1-32-32m768 0a32 32 0 0 1 32-32h64a32 32 0 1 1 0 64h-64a32 32 0 0 1-32-32M195.2 828.8a32 32 0 0 1 0-45.248l45.248-45.248a32 32 0 0 1 45.248 45.248L240.448 828.8a32 32 0 0 1-45.248 0m543.104-543.104a32 32 0 0 1 0-45.248l45.248-45.248a32 32 0 0 1 45.248 45.248l-45.248 45.248a32 32 0 0 1-45.248 0",
    )),
    MagicStick(listOf(
        "M512 64h64v192h-64zm0 576h64v192h-64zM160 480v-64h192v64zm576 0v-64h192v64zM249.856 199.04l45.248-45.184L430.848 289.6 385.6 334.848 249.856 199.104zM657.152 606.4l45.248-45.248 135.744 135.744-45.248 45.248zM114.048 923.2 68.8 877.952l316.8-316.8 45.248 45.248zM702.4 334.848 657.152 289.6l135.744-135.744 45.248 45.248z",
    )),
    QuestionFilled(listOf(
        "M512 64a448 448 0 1 1 0 896 448 448 0 0 1 0-896m23.744 191.488c-52.096 0-92.928 14.784-123.2 44.352-30.976 29.568-45.76 70.4-45.76 122.496h80.256c0-29.568 5.632-52.8 17.6-68.992 13.376-19.712 35.2-28.864 66.176-28.864 23.936 0 42.944 6.336 56.32 19.712 12.672 13.376 19.712 31.68 19.712 54.912 0 17.6-6.336 34.496-19.008 49.984l-8.448 9.856c-45.76 40.832-73.216 70.4-82.368 89.408-9.856 19.008-14.08 42.24-14.08 68.992v9.856h80.96v-9.856c0-16.896 3.52-31.68 10.56-45.76 6.336-12.672 15.488-24.64 28.16-35.2 33.792-29.568 54.208-48.576 60.544-55.616 16.896-22.528 26.048-51.392 26.048-86.592q0-64.416-42.24-101.376c-28.16-25.344-65.472-37.312-111.232-37.312m-12.672 406.208a54.27 54.27 0 0 0-38.72 14.784 49.4 49.4 0 0 0-15.488 38.016c0 15.488 4.928 28.16 15.488 38.016A54.85 54.85 0 0 0 523.072 768c15.488 0 28.16-4.928 38.72-14.784a51.52 51.52 0 0 0 16.192-38.72 51.97 51.97 0 0 0-15.488-38.016 55.94 55.94 0 0 0-39.424-14.784",
    )),
    Promotion(listOf(
        "m64 448 832-320-128 704-446.08-243.328L832 192 242.816 545.472zm256 512V657.024L512 768z",
    )),
    FirstAidKit(listOf(
        "M192 256a64 64 0 0 0-64 64v448a64 64 0 0 0 64 64h640a64 64 0 0 0 64-64V320a64 64 0 0 0-64-64zm0-64h640a128 128 0 0 1 128 128v448a128 128 0 0 1-128 128H192A128 128 0 0 1 64 768V320a128 128 0 0 1 128-128",
        "M544 512h96a32 32 0 0 1 0 64h-96v96a32 32 0 0 1-64 0v-96h-96a32 32 0 0 1 0-64h96v-96a32 32 0 0 1 64 0zM352 128v64h320v-64zm-32-64h384a32 32 0 0 1 32 32v128a32 32 0 0 1-32 32H320a32 32 0 0 1-32-32V96a32 32 0 0 1 32-32",
    )),
    Grid(listOf(
        "M640 384v256H384V384zm64 0h192v256H704zm-64 512H384V704h256zm64 0V704h192v192zm-64-768v192H384V128zm64 0h192v192H704zM320 384v256H128V384zm0 512H128V704h192zm0-768v192H128V128z",
    )),
}

@Composable
fun EpGlyphIcon(
    glyph: EpGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
) {
    val parsed = remember(glyph) {
        glyph.paths.map { d -> runCatching { PathParser().parsePathString(d).toPath() }.getOrNull() }
    }
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 1024f
        scale(s, s, pivot = Offset.Zero) {
            parsed.forEach { path ->
                if (path != null) drawPath(path, tint)
            }
        }
    }
}
