package top.ihomy.app.nativeclient.features.diary

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlinx.serialization.encodeToString
import top.ihomy.app.nativeclient.core.models.DiaryItem
import top.ihomy.app.nativeclient.core.models.DoodleDoc
import top.ihomy.app.nativeclient.core.models.DoodleStroke
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** 与 Web utils/diary.js 保持一致的纸张度量(单位 dp,对齐网页 CSS px)。 */
const val DIARY_LINE_H = 28
const val DIARY_LINES_PER_PAGE = 18
const val DIARY_PAGE_H = DIARY_LINE_H * DIARY_LINES_PER_PAGE // 504
const val DIARY_CONTENT_W = 448
const val DIARY_PAPER_W = DIARY_CONTENT_W + 48 // 496
const val DIARY_DESKTOP_SPREAD_W = DIARY_PAPER_W * 2 + 10 // 1002
const val DIARY_CHARS_PER_LINE = 46 // 448 / (16 * 0.6)

val DIARY_MOODS = listOf(
    "😊" to "开心", "😌" to "平静", "😢" to "难过", "😡" to "生气",
    "😰" to "焦虑", "🥰" to "温馨", "😴" to "疲倦", "🤔" to "思考",
    "🥳" to "兴奋", "😎" to "得意", "🥺" to "感动", "😔" to "失落",
)

val DIARY_WEATHERS = listOf(
    "☀️" to "晴", "⛅" to "多云", "☁️" to "阴", "🌧️" to "雨",
    "⛈️" to "雷雨", "❄️" to "雪", "🌫️" to "雾", "🌪️" to "大风",
)

fun diaryMoodLabel(icon: String?): String = DIARY_MOODS.firstOrNull { it.first == icon }?.second ?: "心情"

fun diaryWeatherLabel(icon: String?): String = DIARY_WEATHERS.firstOrNull { it.first == icon }?.second ?: "天气"

/** 画笔定义(顺序与 Web BRUSHES 一致),单位 dp。 */
data class DiaryBrush(val id: String, val label: String)

val DIARY_BRUSHES = listOf(
    DiaryBrush("gel", "签字笔"),
    DiaryBrush("pencil", "铅笔"),
    DiaryBrush("crayon", "蜡笔"),
    DiaryBrush("marker", "荧光笔"),
    DiaryBrush("brush", "画笔"),
    DiaryBrush("eraserP", "像素橡皮"),
    DiaryBrush("eraserO", "对象橡皮"),
)

val DIARY_INK_COLORS = listOf(
    "#1A1A1A", "#3A2E22", "#6B5C4A", "#9AA0A6", "#C8CDD2", "#F5F2EA", "#EFE6D0",
    "#A8483A", "#C05B4D", "#D97B29", "#E8963C", "#E3B23C", "#E8CC5A", "#F0E4A0",
    "#7BA05B", "#5B8C5A", "#3D6B4F", "#4A9E8F", "#7FB3D5", "#4A7FB5", "#2E5A8F",
    "#1E3A5F", "#7B5EA7", "#A98FC9", "#C96A8B", "#E8B4C8", "#8B6F47", "#B5976B",
)

/** 暖居封面三种(与 Web journals 变体一致):journal / journal-linen / journal-floral。 */
fun diaryJournalArt(authorId: Long?): String {
    val key = "journal:${authorId ?: 0}"
    var hash = 0
    for (ch in key) hash = (hash xor ch.code) * 16777619
    val rnd = mulberry32(hash)
    return when ((rnd() * 3).toInt().coerceIn(0, 2)) {
        1 -> "journal-linen"
        2 -> "journal-floral"
        else -> "journal"
    }
}

fun diaryShortDate(value: String?): String = value.orEmpty().take(10)

/** 对齐 Web utils/diary.js measureDiaryLines(按 448dp 宽等宽 16sp 折行估算,分页与翻书共用)。 */
fun measureDiaryLines(text: String?): Int {
    val raw = text.orEmpty()
    if (raw.isEmpty()) return 1
    var lines = 0
    raw.split('\n').forEach { seg ->
        lines += max(1, ceil(seg.length / DIARY_CHARS_PER_LINE.toDouble()).toInt())
    }
    return max(1, lines)
}

fun diaryEntryPages(entry: DiaryItem): Int {
    val ext = diaryDoodleExtentY(parseDiaryDoodle(entry.doodle))
    val textPages = ceil(measureDiaryLines(entry.content) / DIARY_LINES_PER_PAGE.toDouble()).toInt()
    val doodlePages = ceil(ext / DIARY_PAGE_H.toDouble()).toInt()
    return max(1, max(textPages, doodlePages))
}

fun parseDiaryDoodle(str: String?): List<DoodleStroke> {
    if (str.isNullOrBlank()) return emptyList()
    return try {
        val doc = ApiEnvelopeParser.json.decodeFromString<DoodleDoc>(str)
        doc.strokes.filter { it.pts.isNotEmpty() }
    } catch (_: Exception) {
        emptyList()
    }
}

fun encodeDiaryDoodle(strokes: List<DoodleStroke>): String? {
    if (strokes.isEmpty()) return null
    return try {
        ApiEnvelopeParser.json.encodeToString(DoodleDoc(v = 1, strokes = strokes))
    } catch (_: Exception) {
        null
    }
}

fun diaryDoodleExtentY(strokes: List<DoodleStroke>): Float {
    var maxY = 0f
    strokes.forEach { s -> s.pts.forEach { p -> if (p.size >= 2 && p[1] > maxY) maxY = p[1] } }
    return if (maxY > 0f) maxY + 24f else 0f
}

/** 像素橡皮:按半径切断笔画(对齐 erasePixel)。 */
fun diaryErasePixel(strokes: List<DoodleStroke>, x: Float, y: Float, r: Float): List<DoodleStroke> {
    val out = mutableListOf<DoodleStroke>()
    var changed = false
    strokes.forEach { s ->
        val runs = mutableListOf<MutableList<List<Float>>>()
        var cur = mutableListOf<List<Float>>()
        s.pts.forEach { p ->
            if (p.size >= 2 && dist(p[0], p[1], x, y) > r) {
                cur.add(p)
            } else if (cur.isNotEmpty()) {
                runs.add(cur)
                cur = mutableListOf()
            }
        }
        if (cur.isNotEmpty()) runs.add(cur)
        if (runs.isEmpty()) {
            changed = true
            return@forEach
        }
        if (runs.size == 1 && runs[0].size == s.pts.size) {
            out.add(s)
            return@forEach
        }
        changed = true
        runs.forEach { run -> out.add(s.copy(pts = run.toList())) }
    }
    return if (changed) out else strokes
}

/** 对象橡皮:擦到任何一点的整笔删除。 */
fun diaryEraseObject(strokes: List<DoodleStroke>, x: Float, y: Float, r: Float): List<DoodleStroke> {
    val out = strokes.filter { s -> s.pts.none { p -> p.size >= 2 && dist(p[0], p[1], x, y) < r } }
    return if (out.size == strokes.size) strokes else out
}

fun diaryHexColor(hex: String, fallback: Color = Color(0xFF1A1A1A)): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    fallback
}

private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x1 - x2
    val dy = y1 - y2
    return sqrt(dx * dx + dy * dy)
}

private fun mulberry32(seed: Int): () -> Double {
    var a = seed
    return {
        a += 0x6d2b79f5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        (((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0)
    }
}

private fun jitterPts(pts: List<List<Float>>, rnd: () -> Double, amp: Float): List<List<Float>> =
    pts.map { p ->
        listOf(
            p[0] + ((rnd() - 0.5) * amp).toFloat(),
            p[1] + ((rnd() - 0.5) * amp).toFloat(),
        )
    }

private fun DrawScope.drawPolyline(pts: List<List<Float>>, color: Color, widthDp: Float, alpha: Float, cap: StrokeCap) {
    if (pts.isEmpty()) return
    val k = density
    val path = Path()
    path.moveTo(pts[0][0] * k, pts[0][1] * k)
    if (pts.size == 1) {
        path.lineTo(pts[0][0] * k + 0.01f, pts[0][1] * k)
    } else {
        for (i in 1 until pts.size) path.lineTo(pts[i][0] * k, pts[i][1] * k)
    }
    drawPath(
        path = path,
        color = color,
        alpha = alpha.coerceIn(0f, 1f),
        style = Stroke(width = max(0.5f, widthDp) * k, cap = cap, join = StrokeJoin.Round),
    )
}

/** 渲染单笔(DrawScope 单位换算:笔迹坐标/线宽为 dp)。 */
fun DrawScope.drawDiaryStroke(s: DoodleStroke) {
    val pts = s.pts.filter { it.size >= 2 }
    if (pts.isEmpty()) return
    val color = diaryHexColor(s.c)
    val sa = s.a.let { if (it.isNaN()) 1f else it.coerceIn(0.02f, 1f) }
    val k = density
    when (s.t) {
        "marker" -> drawPolyline(pts, color, max(8f, s.w * 4f), sa, StrokeCap.Butt)
        "gel" -> drawPolyline(pts, color, max(1f, s.w * 0.8f), 0.95f * sa, StrokeCap.Round)
        "pencil" -> {
            val width = max(1f, s.w * 0.5f)
            for (pass in 0 until 2) {
                val rnd = mulberry32((if (s.s == 0) 1 else s.s) + pass * 7919)
                drawPolyline(jitterPts(pts, rnd, s.w * 0.9f), color, width, 0.3f * sa, StrokeCap.Round)
            }
        }
        "crayon" -> {
            val width = max(3f, s.w * 1.7f)
            for (pass in 0 until 3) {
                val rnd = mulberry32((if (s.s == 0) 1 else s.s) + pass * 104729)
                drawPolyline(jitterPts(pts, rnd, s.w * 1.4f), color, width, 0.28f * sa, StrokeCap.Round)
            }
        }
        "brush" -> {
            val base = s.w * 1.2f
            if (pts.size == 1) {
                drawPolyline(pts, color, max(1f, base), 0.9f * sa, StrokeCap.Round)
            } else {
                var w = base
                for (i in 1 until pts.size) {
                    val d = dist(pts[i][0], pts[i][1], pts[i - 1][0], pts[i - 1][1])
                    w = w * 0.7f + s.w * 1.2f * (1.6f - d / 24f).coerceIn(0.3f, 1.6f) * 0.3f
                    drawLine(
                        color = color,
                        start = Offset(pts[i - 1][0] * k, pts[i - 1][1] * k),
                        end = Offset(pts[i][0] * k, pts[i][1] * k),
                        strokeWidth = max(0.8f, w) * k,
                        cap = StrokeCap.Round,
                        alpha = 0.9f * sa,
                    )
                }
            }
        }
        else -> drawPolyline(pts, color, max(1f, s.w * 0.8f), 0.95f * sa, StrokeCap.Round)
    }
}

/** 荧光笔层:multiply(深色 screen)叠加在正文上,整体 opacity 0.55。 */
fun DrawScope.drawDiaryMarkStrokes(strokes: List<DoodleStroke>, dark: Boolean) {
    val markers = strokes.filter { it.t == "marker" }
    if (markers.isEmpty()) return
    drawIntoCanvas { canvas ->
        val paint = Paint().also {
            it.color = Color.White
            it.alpha = 0.55f
            it.blendMode = if (dark) BlendMode.Screen else BlendMode.Multiply
        }
        canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), paint)
        markers.forEach { drawDiaryStroke(it) }
        canvas.restore()
    }
}

/** 墨迹层:除荧光笔外的全部笔画。 */
fun DrawScope.drawDiaryInkStrokes(strokes: List<DoodleStroke>) {
    strokes.forEach { if (it.t != "marker") drawDiaryStroke(it) }
}

