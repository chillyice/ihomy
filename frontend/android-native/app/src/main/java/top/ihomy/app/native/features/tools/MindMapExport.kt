package top.ihomy.app.nativeclient.features.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import android.util.Xml as AndroidXml

// ---------- 连接线几何(供 Canvas / 位图 / SVG 共用起点终点) ----------

private data class MmConnGeom(
    val sx: Float,
    val sy: Float,
    val ex: Float,
    val ey: Float,
    val horizontal: Boolean,
)

private fun mmConnGeom(parent: MmLaidNode, child: MmLaidNode, layoutType: String, rootUid: String): MmConnGeom {
    if (layoutType == MmLayouts.ORGANIZATION || layoutType == MmLayouts.CATALOG) {
        val childIsCatalogNonRoot = layoutType == MmLayouts.CATALOG && parent.uid != rootUid
        return if (childIsCatalogNonRoot) {
            MmConnGeom(parent.x + parent.width * 0.5f, parent.bottom, child.x, child.centerY, horizontal = false)
        } else {
            MmConnGeom(parent.centerX, parent.bottom, child.centerX, child.y, horizontal = false)
        }
    }
    if (layoutType == MmLayouts.FISHBONE) {
        return if (parent.uid == rootUid) {
            val anchorX = min(parent.x, child.centerX + 60f)
            MmConnGeom(anchorX, parent.centerY, child.centerX, child.centerY, horizontal = true)
        } else {
            MmConnGeom(parent.centerX, parent.centerY, child.centerX, child.centerY, horizontal = true)
        }
    }
    val right = child.centerX >= parent.centerX
    return if (right) {
        MmConnGeom(parent.right, parent.centerY, child.x, child.centerY, horizontal = true)
    } else {
        MmConnGeom(parent.x, parent.centerY, child.right, child.centerY, horizontal = true)
    }
}

private fun mmApplyDash(paint: Paint, dash: FloatArray?) {
    paint.pathEffect = if (dash != null && dash.isNotEmpty()) DashPathEffect(dash, 0f) else null
}

private fun mmAndroidDash(raw: String?): FloatArray? = mmDashArray(raw)?.takeIf { it.size >= 2 || it.isNotEmpty() }

// ---------- 位图导出(PNG / 缩略图 / PDF 共用) ----------

internal fun mmRenderBitmap(
    laid: MmLayoutResult,
    layoutType: String,
    theme: MmTheme,
    maxWidthPx: Int? = null,
    maxDimension: Int = 3000,
): Bitmap? {
    val pad = 36f
    val minX = laid.minX - pad
    val minY = laid.minY - pad
    val worldW = laid.width + pad * 2f
    val worldH = laid.height + pad * 2f
    if (worldW <= 0f || worldH <= 0f) return null
    var scale = 2f
    if (maxWidthPx != null) scale = min(scale, maxWidthPx / worldW)
    var bw = ceil(worldW * scale).toInt().coerceAtLeast(1)
    var bh = ceil(worldH * scale).toInt().coerceAtLeast(1)
    val largest = max(bw, bh)
    if (largest > maxDimension) {
        val shrink = maxDimension.toFloat() / largest
        scale *= shrink
        bw = ceil(worldW * scale).toInt().coerceAtLeast(1)
        bh = ceil(worldH * scale).toInt().coerceAtLeast(1)
    }
    val bitmap = runCatching { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
    val canvas = Canvas(bitmap)
    val bgColor = mmParseColor(theme.backgroundColor) ?: androidx.compose.ui.graphics.Color.White
    canvas.drawColor(bgColor.toArgb())

    canvas.save()
    canvas.translate((-minX) * scale, (-minY) * scale)
    canvas.scale(scale, scale)

    val byUid = laid.byUid
    val rootUid = laid.rootUid

    // 鱼骨主刺
    if (layoutType == MmLayouts.FISHBONE) {
        val root = byUid[rootUid]
        if (root != null) {
            val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (mmParseColor(theme.lineColor) ?: androidx.compose.ui.graphics.Color.Gray).toArgb()
                strokeWidth = theme.lineWidth.coerceAtLeast(1f) + 1f
                style = Paint.Style.STROKE
            }
            val leftMost = laid.nodes.filter { it.depth == 1 }.minOfOrNull { it.centerX + 60f } ?: root.x
            canvas.drawLine(min(root.x, leftMost), root.centerY, root.x, root.centerY, spinePaint)
        }
    }

    // 外框
    mmOuterFrameBounds(laid).forEach { frame ->
        val frameObj = (frame.anchor.node.data["outerFrame"] as? JsonObject)
        val fill = mmParseColor(frameObj?.primitiveString("fill") ?: frameObj?.primitiveString("fillColor"))
        val stroke = mmParseColor(frameObj?.primitiveString("strokeColor") ?: frameObj?.primitiveString("borderColor")) ?: mmParseColor(theme.lineColor)
        val strokeW = frameObj?.primitiveString("strokeWidth")?.toFloatOrNull() ?: 2f
        val radius = frameObj?.primitiveString("radius")?.toFloatOrNull() ?: 8f
        val rect = RectF(frame.left, frame.top, frame.right, frame.bottom)
        if (fill != null) {
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fill.toArgb(); style = Paint.Style.FILL
            })
        }
        if (stroke != null && strokeW > 0f) {
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.toArgb(); style = Paint.Style.STROKE; strokeWidth = strokeW
            })
        }
    }

    // 连接线
    laid.nodes.forEach { child ->
        val parent = byUid[child.parentUid] ?: return@forEach
        val g = mmConnGeom(parent, child, layoutType, rootUid)
        val color = (child.visual.lineColor ?: mmParseColor(theme.lineColor) ?: androidx.compose.ui.graphics.Color.Gray).toArgb()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = theme.lineWidth.coerceAtLeast(0.5f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = android.graphics.Path()
        when (theme.lineStyle) {
            "curve" -> {
                path.moveTo(g.sx, g.sy)
                if (g.horizontal) {
                    val mx = (g.sx + g.ex) / 2f
                    path.cubicTo(mx, g.sy, mx, g.ey, g.ex, g.ey)
                } else {
                    val my = (g.sy + g.ey) / 2f
                    path.cubicTo(g.sx, my, g.ex, my, g.ex, g.ey)
                }
                canvas.drawPath(path, paint)
            }
            "direct" -> canvas.drawLine(g.sx, g.sy, g.ex, g.ey, paint)
            else -> {
                path.moveTo(g.sx, g.sy)
                if (g.horizontal) {
                    val mx = (g.sx + g.ex) / 2f
                    path.lineTo(mx, g.sy)
                    path.lineTo(mx, g.ey)
                    path.lineTo(g.ex, g.ey)
                } else {
                    val my = (g.sy + g.ey) / 2f
                    path.lineTo(g.sx, my)
                    path.lineTo(g.ex, my)
                    path.lineTo(g.ex, g.ey)
                }
                canvas.drawPath(path, paint)
            }
        }
    }

    // 关联线
    laid.nodes.forEach { node ->
        node.node.associativeTargets.forEach targetLoop@{ targetUid ->
            val target = byUid[targetUid] ?: return@targetLoop
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (mmParseColor(theme.associativeLineColor) ?: androidx.compose.ui.graphics.Color.Gray).toArgb()
                strokeWidth = theme.associativeLineWidth.coerceAtLeast(1f)
                style = Paint.Style.STROKE
                pathEffect = mmAndroidDash(theme.associativeLineDasharray)?.let { DashPathEffect(it, 0f) }
            }
            canvas.drawLine(node.centerX, node.centerY, target.centerX, target.centerY, paint)
        }
    }

    // 节点
    laid.nodes.forEach { laidNode ->
        val v = laidNode.visual
        val rect = RectF(laidNode.x, laidNode.y, laidNode.right, laidNode.bottom)
        if (v.fill != null) {
            canvas.drawRoundRect(rect, v.radius, v.radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = v.fill.toArgb()
                style = Paint.Style.FILL
            })
        }
        if (v.border != null && v.borderWidth > 0f) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = v.border.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = v.borderWidth
                pathEffect = v.dash?.let { DashPathEffect(it, 0f) }
            }
            canvas.drawRoundRect(rect, v.radius, v.radius, borderPaint)
        }
        // 图标(简化图形)
        val icons = laidNode.node.icons
        val iconSize = theme.iconSize.coerceIn(12f, 30f) * 0.9f
        var cursorX = laidNode.x + v.paddingX
        val iconsBlock = if (icons.isEmpty()) 0f else icons.size * (iconSize + 3f) + 4f
        icons.forEach { iconId ->
            mmDrawAndroidIcon(canvas, iconId, cursorX + iconSize / 2f, laidNode.centerY, iconSize)
            cursorX += iconSize + 3f
        }
        // 文本
        val textX = laidNode.x + v.paddingX + iconsBlock
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = v.textColor.toArgb()
            textSize = v.fontSize
            typeface = Typeface.create(
                Typeface.DEFAULT,
                when {
                    v.bold && v.italic -> Typeface.BOLD_ITALIC
                    v.bold -> Typeface.BOLD
                    v.italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                },
            )
            isUnderlineText = v.underline
            isStrikeThruText = v.strike
        }
        val fm = textPaint.fontMetrics
        val lineHeight = v.fontSize * 1.5f
        val lines = laidNode.exportLines
        val tagsBlock = if (laidNode.node.tags.isNotEmpty()) 21f else 0f
        val totalTextH = lines.size * lineHeight
        val blockTop = laidNode.y + (laidNode.height - tagsBlock - totalTextH) / 2f
        lines.forEachIndexed { index, line ->
            val baseline = blockTop + index * lineHeight - fm.ascent + (lineHeight - (fm.descent - fm.ascent)) / 2f
            canvas.drawText(line, textX, baseline, textPaint)
        }
        // 备注/超链接小标记
        var markX = laidNode.x + v.paddingX + iconsBlock + laidNode.textWidth + 6f
        if (!laidNode.node.note.isNullOrBlank()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = v.textColor.toArgb(); style = Paint.Style.STROKE; strokeWidth = 1.2f
            }
            canvas.drawRect(markX, laidNode.centerY - 5f, markX + 9f, laidNode.centerY + 5f, p)
            markX += 18f
        }
        if (!laidNode.node.hyperlink.isNullOrBlank()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (mmParseColor(theme.lineColor) ?: v.textColor).toArgb(); style = Paint.Style.STROKE; strokeWidth = 1.4f
            }
            canvas.drawLine(markX, laidNode.centerY, markX + 9f, laidNode.centerY, p)
            canvas.drawCircle(markX, laidNode.centerY, 2.2f, p)
            canvas.drawCircle(markX + 9f, laidNode.centerY, 2.2f, p)
        }
        // 标签
        val tags = laidNode.node.tags
        if (tags.isNotEmpty()) {
            var tx = laidNode.x + v.paddingX
            val tagTop = laidNode.bottom - v.paddingY - 18f
            tags.forEach tagLoop@{ tag ->
                val textPaintTag = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = v.textColor.toArgb(); textSize = 10.5f
                }
                val tw = max(22f, tag.length * 10.5f * 0.95f + 12f)
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = (v.fill ?: mmParseColor(theme.lineColor) ?: androidx.compose.ui.graphics.Color.Gray).copy(alpha = 0.16f).toArgb()
                }
                canvas.drawRoundRect(RectF(tx, tagTop, tx + tw, tagTop + 18f), 6f, 6f, bg)
                canvas.drawText(tag, tx + 6f, tagTop + 13f, textPaintTag)
                tx += tw + 4f
                if (tx > laidNode.right - v.paddingX - 10f) return@tagLoop
            }
        }
    }
    canvas.restore()
    return bitmap
}

internal fun mmDrawAndroidIcon(canvas: Canvas, iconId: String, cx: Float, cy: Float, size: Float) {
    val parts = iconId.split('_')
    val type = parts.getOrNull(0) ?: ""
    val index = parts.getOrNull(1)?.toIntOrNull() ?: 1
    val radius = size / 2f
    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = android.graphics.Color.WHITE }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = max(1f, size * 0.08f); color = android.graphics.Color.WHITE
    }
    when (type) {
        "priority" -> {
            bg.color = when (index) {
                1 -> 0xFFE93B30.toInt()
                2 -> 0xFFFA8D2E.toInt()
                3 -> 0xFF2E66FA.toInt()
                else -> 0xFF6D768D.toInt()
            }
            canvas.drawCircle(cx, cy, radius, bg)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = size * 0.62f; textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            canvas.drawText(index.toString(), cx, cy + size * 0.22f, tp)
        }
        "progress" -> {
            bg.color = 0xFF12BB37.toInt()
            canvas.drawCircle(cx, cy, radius, bg)
            if (index >= 8) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeWidth = size * 0.12f
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(cx - size * 0.2f, cy, cx - size * 0.04f, cy + size * 0.16f, p)
                canvas.drawLine(cx - size * 0.04f, cy + size * 0.16f, cx + size * 0.22f, cy - size * 0.15f, p)
            } else {
                val sweep = 360f * (index.coerceIn(1, 7) / 7f) * 0.5f
                canvas.drawArc(RectF(cx - radius, cy - radius, cx + radius, cy + radius), -90f, -sweep, true, fg)
            }
        }
        "expression" -> {
            bg.color = when {
                index % 3 == 0 -> 0xFFF09495.toInt()
                index % 3 == 1 -> 0xFFF4C95D.toInt()
                else -> 0xFF7FB3E8.toInt()
            }
            canvas.drawCircle(cx, cy, radius, bg)
            val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
            canvas.drawCircle(cx - radius * 0.35f, cy - radius * 0.2f, radius * 0.13f, eye)
            canvas.drawCircle(cx + radius * 0.35f, cy - radius * 0.2f, radius * 0.13f, eye)
            canvas.drawArc(
                RectF(cx - radius * 0.55f, cy - radius * 0.2f, cx + radius * 0.55f, cy + radius * 0.62f),
                20f, if (index % 2 == 0) 140f else 100f, false, stroke,
            )
        }
        "sign" -> {
            val colors = intArrayOf(
                0xFF6D768D.toInt(), 0xFFE05C5C.toInt(), 0xFF4F8CFF.toInt(),
                0xFF4CAF7A.toInt(), 0xFFE09A3E.toInt(), 0xFF8E6CE0.toInt(),
            )
            bg.color = colors[(index - 1).coerceAtLeast(0) % colors.size]
            canvas.drawRoundRect(RectF(cx - radius, cy - radius, cx + radius, cy + radius), radius * 0.35f, radius * 0.35f, bg)
            if (index % 3 == 0) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = size * 0.65f; textAlign = Paint.Align.CENTER }
                canvas.drawText("!", cx, cy + size * 0.22f, p)
            } else {
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeWidth = max(1f, size * 0.1f) }
                canvas.drawCircle(cx, cy, radius * 0.42f, inner)
            }
        }
        else -> {
            bg.color = 0xFF8B95A5.toInt()
            canvas.drawCircle(cx, cy, radius, bg)
        }
    }
}

// ---------- 外框区域计算 ----------

internal data class MmOuterFrame(val anchor: MmLaidNode, val left: Float, val top: Float, val right: Float, val bottom: Float)

internal fun mmOuterFrameBounds(laid: MmLayoutResult): List<MmOuterFrame> {
    val byUid = laid.byUid
    val groups = LinkedHashMap<String, MutableList<MmLaidNode>>()
    laid.nodes.forEach { n ->
        if (n.node.hasOuterFrame) {
            val gid = n.node.outerFrameGroupId
            groups.getOrPut(gid) { ArrayList() }.add(n)
        }
    }
    val result = ArrayList<MmOuterFrame>()
    val childrenMap = laid.nodes.groupBy { it.parentUid }
    groups.forEach { (gid, groupNodes) ->
        val anchor = groupNodes.minByOrNull { it.depth } ?: return@forEach
        val included = LinkedHashSet<MmLaidNode>()
        fun includeSelfAndDesc(n: MmLaidNode) {
            included.add(n)
            childrenMap[n.uid]?.forEach { includeSelfAndDesc(it) }
        }
        groupNodes.forEach { includeSelfAndDesc(it) }
        // 同组节点如果不在锚点子树中,也纳入外框;若外框只标在锚点上则自然覆盖整个子树
        val minX = included.minOfOrNull { it.x } ?: anchor.x
        val minY = included.minOfOrNull { it.y } ?: anchor.y
        val maxX = included.maxOfOrNull { it.right } ?: anchor.right
        val maxY = included.maxOfOrNull { it.bottom } ?: anchor.bottom
        val frameObj = (anchor.node.data["outerFrame"] as? JsonObject)
        val padX = frameObj?.primitiveString("paddingX")?.toFloatOrNull() ?: 14f
        val padY = frameObj?.primitiveString("paddingY")?.toFloatOrNull() ?: 14f
        result.add(MmOuterFrame(anchor, minX - padX, minY - padY, maxX + padX, maxY + padY))
    }
    return result
}

// ---------- PNG / 缩略图 ----------

internal fun mmEncodePng(bitmap: Bitmap): ByteArray {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
}

internal fun mmBuildThumbDataUrl(
    laid: MmLayoutResult,
    layoutType: String,
    theme: MmTheme,
    title: String,
): String? {
    return runCatching {
        val bmp = mmRenderBitmap(laid, layoutType, theme, maxWidthPx = 320) ?: return null
        val bytes = mmEncodePng(bmp)
        bmp.recycle()
        "data:image/png;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }.getOrNull()
}

// ---------- SVG ----------

private fun svgEscape(value: String): String =
    value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

internal fun mmBuildSvg(laid: MmLayoutResult, layoutType: String, theme: MmTheme): String {
    val pad = 36f
    val minX = laid.minX - pad
    val minY = laid.minY - pad
    val w = laid.width + pad * 2f
    val h = laid.height + pad * 2f
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
    sb.append(
        """<svg xmlns="http://www.w3.org/2000/svg" width="${fmt(w)}" height="${fmt(h)}" viewBox="${fmt(minX)} ${fmt(minY)} ${fmt(w)} ${fmt(h)}">""",
    ).append('\n')
    val bg = mmColorHex(mmParseColor(theme.backgroundColor)) ?: "#ffffff"
    sb.append("""<rect x="${fmt(minX)}" y="${fmt(minY)}" width="${fmt(w)}" height="${fmt(h)}" fill="$bg"/>""").append('\n')

    val byUid = laid.byUid
    val rootUid = laid.rootUid

    // 外框
    mmOuterFrameBounds(laid).forEach { frame ->
        val frameObj = (frame.anchor.node.data["outerFrame"] as? JsonObject)
        val fill = mmColorHex(mmParseColor(frameObj?.primitiveString("fill") ?: frameObj?.primitiveString("fillColor"))) ?: "none"
        val stroke = mmColorHex(mmParseColor(frameObj?.primitiveString("strokeColor") ?: frameObj?.primitiveString("borderColor")) ?: mmParseColor(theme.lineColor)) ?: "#549688"
        val strokeW = frameObj?.primitiveString("strokeWidth")?.toFloatOrNull() ?: 2f
        val radius = frameObj?.primitiveString("radius")?.toFloatOrNull() ?: 8f
        sb.append(
            """<rect x="${fmt(frame.left)}" y="${fmt(frame.top)}" width="${fmt(frame.right - frame.left)}" height="${fmt(frame.bottom - frame.top)}" rx="${fmt(radius)}" fill="$fill" stroke="$stroke" stroke-width="${fmt(strokeW)}"/>""",
        ).append('\n')
    }

    // 鱼骨主刺
    if (layoutType == MmLayouts.FISHBONE) {
        val root = byUid[rootUid]
        if (root != null) {
            val leftMost = laid.nodes.filter { it.depth == 1 }.minOfOrNull { it.centerX + 60f } ?: root.x
            sb.append(
                """<line x1="${fmt(min(root.x, leftMost))}" y1="${fmt(root.centerY)}" x2="${fmt(root.x)}" y2="${fmt(root.centerY)}" stroke="${svgEscape(theme.lineColor)}" stroke-width="${fmt(theme.lineWidth + 1f)}"/>""",
            ).append('\n')
        }
    }

    // 连接线
    laid.nodes.forEach { child ->
        val parent = byUid[child.parentUid] ?: return@forEach
        val g = mmConnGeom(parent, child, layoutType, rootUid)
        val color = mmColorHex(child.visual.lineColor ?: mmParseColor(theme.lineColor)) ?: "#549688"
        val strokeW = theme.lineWidth.coerceAtLeast(0.5f)
        when (theme.lineStyle) {
            "curve" -> {
                val d = if (g.horizontal) {
                    val mx = (g.sx + g.ex) / 2f
                    "M${fmt(g.sx)} ${fmt(g.sy)} C${fmt(mx)} ${fmt(g.sy)} ${fmt(mx)} ${fmt(g.ey)} ${fmt(g.ex)} ${fmt(g.ey)}"
                } else {
                    val my = (g.sy + g.ey) / 2f
                    "M${fmt(g.sx)} ${fmt(g.sy)} C${fmt(g.sx)} ${fmt(my)} ${fmt(g.ex)} ${fmt(my)} ${fmt(g.ex)} ${fmt(g.ey)}"
                }
                sb.append("""<path d="$d" fill="none" stroke="$color" stroke-width="${fmt(strokeW)}" stroke-linecap="round"/>""").append('\n')
            }
            "direct" -> sb.append(
                """<line x1="${fmt(g.sx)}" y1="${fmt(g.sy)}" x2="${fmt(g.ex)}" y2="${fmt(g.ey)}" stroke="$color" stroke-width="${fmt(strokeW)}" stroke-linecap="round"/>""",
            ).append('\n')
            else -> {
                val d = if (g.horizontal) {
                    val mx = (g.sx + g.ex) / 2f
                    "M${fmt(g.sx)} ${fmt(g.sy)} L${fmt(mx)} ${fmt(g.sy)} L${fmt(mx)} ${fmt(g.ey)} L${fmt(g.ex)} ${fmt(g.ey)}"
                } else {
                    val my = (g.sy + g.ey) / 2f
                    "M${fmt(g.sx)} ${fmt(g.sy)} L${fmt(g.sx)} ${fmt(my)} L${fmt(g.ex)} ${fmt(my)} L${fmt(g.ex)} ${fmt(g.ey)}"
                }
                sb.append("""<path d="$d" fill="none" stroke="$color" stroke-width="${fmt(strokeW)}" stroke-linecap="round" stroke-linejoin="round"/>""").append('\n')
            }
        }
    }

    // 关联线
    laid.nodes.forEach { node ->
        node.node.associativeTargets.forEach targetLoop@{ targetUid ->
            val target = byUid[targetUid] ?: return@targetLoop
            val color = mmColorHex(mmParseColor(theme.associativeLineColor)) ?: "#333333"
            val dash = theme.associativeLineDasharray.takeIf { it.isNotBlank() && it != "none" }
            val dashAttr = if (dash != null) """ stroke-dasharray="$dash"""" else ""
            sb.append(
                """<line x1="${fmt(node.centerX)}" y1="${fmt(node.centerY)}" x2="${fmt(target.centerX)}" y2="${fmt(target.centerY)}" stroke="$color" stroke-width="${fmt(theme.associativeLineWidth)}"$dashAttr/>""",
            ).append('\n')
        }
    }

    // 节点
    laid.nodes.forEach { n ->
        val v = n.visual
        val fill = mmColorHex(v.fill) ?: "none"
        val stroke = mmColorHex(v.border)
        val strokeAttr = if (stroke != null && v.borderWidth > 0f) {
            val dash = v.dash?.takeIf { it.isNotEmpty() }?.joinToString(",") { fmt(it) }
            val dashAttr = if (dash != null) """ stroke-dasharray="$dash"""" else ""
            """ stroke="$stroke" stroke-width="${fmt(v.borderWidth)}"$dashAttr"""
        } else ""
        sb.append(
            """<rect x="${fmt(n.x)}" y="${fmt(n.y)}" width="${fmt(n.width)}" height="${fmt(n.height)}" rx="${fmt(min(v.radius, n.height / 2f))}" fill="$fill"$strokeAttr/>""",
        ).append('\n')
        // 图标简化:圆点 + 序号/符号
        val iconSize = theme.iconSize.coerceIn(12f, 30f) * 0.9f
        val iconsBlock = if (n.node.icons.isEmpty()) 0f else n.node.icons.size * (iconSize + 3f) + 4f
        var ix = n.x + v.paddingX
        n.node.icons.forEach { iconId ->
            val type = iconId.substringBefore('_')
            val idx = iconId.substringAfter('_', "1").toIntOrNull() ?: 1
            val c = when (type) {
                "priority" -> when (idx) { 1 -> "#E93B30"; 2 -> "#FA8D2E"; 3 -> "#2E66FA"; else -> "#6D768D" }
                "progress" -> "#12BB37"
                "expression" -> if (idx % 3 == 0) "#F09495" else if (idx % 3 == 1) "#F4C95D" else "#7FB3E8"
                else -> listOf("#6D768D", "#E05C5C", "#4F8CFF", "#4CAF7A", "#E09A3E", "#8E6CE0")[(idx - 1).coerceAtLeast(0) % 6]
            }
            sb.append("""<circle cx="${fmt(ix + iconSize / 2f)}" cy="${fmt(n.centerY)}" r="${fmt(iconSize / 2f)}" fill="$c"/>""").append('\n')
            if (type == "priority") {
                sb.append(
                    """<text x="${fmt(ix + iconSize / 2f)}" y="${fmt(n.centerY + iconSize * 0.22f)}" text-anchor="middle" font-family="sans-serif" font-size="${fmt(iconSize * 0.62f)}" font-weight="bold" fill="#ffffff">$idx</text>""",
                ).append('\n')
            }
            ix += iconSize + 3f
        }
        val textX = n.x + v.paddingX + iconsBlock
        val lineHeight = v.fontSize * 1.5f
        val tagsBlock = if (n.node.tags.isNotEmpty()) 21f else 0f
        val totalTextH = n.exportLines.size * lineHeight
        val blockTop = n.y + (n.height - tagsBlock - totalTextH) / 2f
        val color = mmColorHex(v.textColor) ?: "#333333"
        val weight = if (v.bold) "bold" else "normal"
        val style = if (v.italic) "italic" else "normal"
        val deco = when {
            v.underline && v.strike -> """ text-decoration="underline line-through""""
            v.underline -> """ text-decoration="underline""""
            v.strike -> """ text-decoration="line-through""""
            else -> ""
        }
        n.exportLines.forEachIndexed { index, line ->
            val baseline = blockTop + index * lineHeight + lineHeight * 0.72f
            sb.append(
                """<text x="${fmt(textX)}" y="${fmt(baseline)}" font-family="sans-serif" font-size="${fmt(v.fontSize)}" font-weight="$weight" font-style="$style" fill="$color"$deco>${svgEscape(line)}</text>""",
            ).append('\n')
        }
        // 标签
        if (n.node.tags.isNotEmpty()) {
            var tx = n.x + v.paddingX
            val tagTop = n.bottom - v.paddingY - 18f
            n.node.tags.forEach tagLoop@{ tag ->
                val tw = max(22f, tag.length * 10.5f * 0.95f + 12f)
                if (tx + tw > n.right - v.paddingX) return@tagLoop
                sb.append(
                    """<rect x="${fmt(tx)}" y="${fmt(tagTop)}" width="${fmt(tw)}" height="18" rx="6" fill="${color}" fill-opacity="0.14"/>""",
                ).append('\n')
                sb.append(
                    """<text x="${fmt(tx + 6f)}" y="${fmt(tagTop + 13f)}" font-family="sans-serif" font-size="10.5" fill="$color">${svgEscape(tag)}</text>""",
                ).append('\n')
                tx += tw + 4f
            }
        }
    }
    sb.append("</svg>")
    return sb.toString()
}

private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

// ---------- PDF ----------

internal fun mmBuildPdf(laid: MmLayoutResult, layoutType: String, theme: MmTheme): ByteArray? {
    val bitmap = mmRenderBitmap(laid, layoutType, theme, maxDimension = 3000) ?: return null
    return runCatching {
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 24
        val availW = pageW - margin * 2
        val availH = pageH - margin * 2
        val scale = availW.toFloat() / bitmap.width
        val scaledH = bitmap.height * scale
        val pageContentH = availH / scale
        var y = 0f
        var pageNumber = 1
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
        while (y < bitmap.height - 0.5f) {
            val sliceH = min(pageContentH, bitmap.height - y)
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create())
            val canvas = page.canvas
            val src = Rect(0, y.toInt().coerceAtLeast(0), bitmap.width, (y + sliceH).toInt().coerceAtMost(bitmap.height))
            val dst = RectF(
                margin.toFloat(),
                margin.toFloat(),
                margin + bitmap.width * scale,
                margin + sliceH * scale,
            )
            canvas.drawBitmap(bitmap, src, dst, paint)
            doc.finishPage(page)
            y += sliceH
            pageNumber++
        }
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        bitmap.recycle()
        out.toByteArray()
    }.getOrNull()
}

// ---------- XMind 导入/导出 ----------

private fun xmindTopic(node: MmNode, json: Json): JsonObject = buildJsonObject {
    put("id", node.uid)
    put("class", "topic")
    put("title", node.plainText)
    if (node.children.isNotEmpty()) {
        put("children", buildJsonObject {
            put("attached", buildJsonArray { node.children.forEach { add(xmindTopic(it, json)) } })
        })
    }
}

internal fun mmBuildXmind(root: MmNode, title: String): ByteArray? {
    val json = Json { encodeDefaults = true }
    val content = buildJsonArray {
        add(buildJsonObject {
            put("id", "sheet-1")
            put("class", "sheet")
            put("title", title.ifBlank { "mindmap" })
            put("rootTopic", xmindTopic(root, json))
        })
    }
    val contentBytes = content.toString().toByteArray(Charsets.UTF_8)
    val manifestBytes = """{"file-entries":{"content.json":{},"metadata.json":{}}}""".toByteArray(Charsets.UTF_8)
    val metadataBytes = """{"creator":{"name":"ihomy","version":"1.0"}}""".toByteArray(Charsets.UTF_8)
    val xmlManifest = """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<manifest xmlns="urn:xmind:xmap:xmlns:manifest:1.0" password-hint="">
 <file-entry full-path="content.json" media-type="text/plain"/>
 <file-entry full-path="metadata.json" media-type="text/plain"/>
 <file-entry full-path="META-INF/" media-type=""/>
 <file-entry full-path="META-INF/manifest.xml" media-type="text/xml"/>
</manifest>""".trimIndent().toByteArray(Charsets.UTF_8)
    return runCatching {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun putEntry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            putEntry("content.json", contentBytes)
            putEntry("manifest.json", manifestBytes)
            putEntry("metadata.json", metadataBytes)
            putEntry("META-INF/manifest.xml", xmlManifest)
        }
        out.toByteArray()
    }.getOrNull()
}

private fun xmindParseTopic(obj: JsonObject): MmNode {
    val title = obj.primitiveString("title") ?: ""
    val node = MmNode(
        mapOf(
            "text" to JsonPrimitive(title),
            "expand" to JsonPrimitive(true),
        ),
    )
    val children = obj["children"] as? JsonObject
    val attached = children?.get("attached") as? JsonArray
    attached?.forEach { item ->
        (item as? JsonObject)?.let { node.children.add(xmindParseTopic(it)) }
    }
    return node
}

private fun xmindParseJson(bytes: ByteArray): MmNode? {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val el = runCatching { json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
    val sheets: List<JsonObject> = when (el) {
        is JsonArray -> el.mapNotNull { it as? JsonObject }
        is JsonObject -> {
            val arr = el["sheets"] as? JsonArray
            if (arr != null) arr.mapNotNull { it as? JsonObject } else listOf(el)
        }
        else -> emptyList()
    }
    for (sheet in sheets) {
        val rootTopic = sheet["rootTopic"] as? JsonObject
        if (rootTopic != null) return xmindParseTopic(rootTopic)
    }
    return null
}

private fun xmindParseXml(bytes: ByteArray): MmNode? {
    return runCatching {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

        fun childElements(parent: org.w3c.dom.Node, tag: String): List<org.w3c.dom.Element> {
            val out = ArrayList<org.w3c.dom.Element>()
            val list = parent.childNodes
            for (i in 0 until list.length) {
                val n = list.item(i)
                if (n is org.w3c.dom.Element && n.tagName.equals(tag, ignoreCase = true)) out.add(n)
            }
            return out
        }

        fun parseTopicElement(el: org.w3c.dom.Element): MmNode {
            val titleEl = childElements(el, "title").firstOrNull()
            val title = titleEl?.textContent?.trim() ?: ""
            val node = MmNode(mapOf("text" to JsonPrimitive(title), "expand" to JsonPrimitive(true)))
            val childrenEl = childElements(el, "children").firstOrNull()
            if (childrenEl != null) {
                childElements(childrenEl, "topics").forEach { topicsEl ->
                    val type = topicsEl.getAttribute("type")
                    if (type.isNullOrBlank() || type == "attached") {
                        childElements(topicsEl, "topic").forEach { topicEl ->
                            node.children.add(parseTopicElement(topicEl))
                        }
                    }
                }
            }
            return node
        }

        val topicEls = doc.getElementsByTagName("topic")
        if (topicEls.length > 0) {
            parseTopicElement(topicEls.item(0) as org.w3c.dom.Element)
        } else null
    }.getOrNull()
}

internal fun mmImportXmind(bytes: ByteArray): MmNode? {
    return runCatching {
        var jsonBytes: ByteArray? = null
        var xmlBytes: ByteArray? = null
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        var total = 0L
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name.lowercase(Locale.US)
            if (name == "content.json" || name == "content.xml") {
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = zip.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > 20 * 1024 * 1024) break
                    out.write(buf, 0, n)
                }
                if (name == "content.json") jsonBytes = out.toByteArray() else xmlBytes = out.toByteArray()
            } else {
                // 跳过其他条目(避免大资源解压占内存)
                val buf = ByteArray(4096)
                while (zip.read(buf) > 0) {
                    // skip
                }
            }
            if (jsonBytes != null || xmlBytes != null) break
        }
        zip.close()
        if (jsonBytes != null) xmindParseJson(jsonBytes) else if (xmlBytes != null) xmindParseXml(xmlBytes) else null
    }.getOrNull()
}
