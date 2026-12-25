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
