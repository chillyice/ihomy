package top.ihomy.app.nativeclient.features.tools

import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class MmDemoStep(val uid: String, val children: Boolean)

internal data class MmColorPick(
    val target: String,
    val title: String,
    val initialHex: String,
)

internal data class MmEditorConnGeom(
    val sx: Float,
    val sy: Float,
    val ex: Float,
    val ey: Float,
    val horizontal: Boolean,
)

internal fun mmEditorConnGeom(parent: MmLaidNode, child: MmLaidNode, layoutType: String, rootUid: String): MmEditorConnGeom {
    if (layoutType == MmLayouts.ORGANIZATION || layoutType == MmLayouts.CATALOG) {
        val childIsCatalogNonRoot = layoutType == MmLayouts.CATALOG && parent.uid != rootUid
        return if (childIsCatalogNonRoot) {
            MmEditorConnGeom(parent.x + parent.width * 0.5f, parent.bottom, child.x, child.centerY, horizontal = false)
        } else {
            MmEditorConnGeom(parent.centerX, parent.bottom, child.centerX, child.y, horizontal = false)
        }
    }
    if (layoutType == MmLayouts.FISHBONE) {
        return if (parent.uid == rootUid) {
            val anchorX = min(parent.x, child.centerX + 60f)
            MmEditorConnGeom(anchorX, parent.centerY, child.centerX, child.centerY, horizontal = true)
        } else {
            MmEditorConnGeom(parent.centerX, parent.centerY, child.centerX, child.centerY, horizontal = true)
        }
    }
    val right = child.centerX >= parent.centerX
    return if (right) {
        MmEditorConnGeom(parent.right, parent.centerY, child.x, child.centerY, horizontal = true)
    } else {
        MmEditorConnGeom(parent.x, parent.centerY, child.right, child.centerY, horizontal = true)
    }
}

internal fun mmJsonNumber(value: Float): JsonPrimitive =
    if (abs(value - value.roundToInt()) < 0.0001f) JsonPrimitive(value.roundToInt()) else JsonPrimitive(value.toDouble())

internal fun mmFormatNumber(value: Float): String =
    if (abs(value - value.roundToInt()) < 0.0001f) value.roundToInt().toString() else {
        String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }

internal data class MmEditFormat(
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strike: Boolean,
    val color: String?,
    val background: String?,
)

internal fun mmInferEditFormat(raw: String): MmEditFormat {
    if (!mmLooksLikeHtml(raw)) return MmEditFormat(false, false, false, false, null, null)
    val lower = raw.lowercase(Locale.US)
    val bold = Regex("<(b|strong)[\\s>]").containsMatchIn(lower) ||
        Regex("font-weight\\s*:\\s*(bold|[6-9]00)").containsMatchIn(lower)
    val italic = Regex("<(i|em)[\\s>]").containsMatchIn(lower) ||
        Regex("font-style\\s*:\\s*(italic|oblique)").containsMatchIn(lower)
    val underline = Regex("<(u|ins)[\\s>]").containsMatchIn(lower) ||
        Regex("text-decoration(?:-line)?\\s*:[^;\\\"]*underline").containsMatchIn(lower)
    val strike = Regex("<(s|del|strike)[\\s>]").containsMatchIn(lower) ||
        Regex("text-decoration(?:-line)?\\s*:[^;\\\"]*line-through").containsMatchIn(lower)
    val bg = Regex("background(?:-color)?\\s*:\\s*([^;\\\"]+)").find(lower)?.groupValues?.getOrNull(1)?.trim()
    val withoutBg = lower.replace(Regex("background(?:-color)?\\s*:\\s*[^;\\\"]+;?"), "")
    val color = Regex("(?<![a-z-])color\\s*:\\s*([^;\\\"]+)").find(withoutBg)?.groupValues?.getOrNull(1)?.trim()
    return MmEditFormat(bold, italic, underline, strike, color, bg)
}

/** 仅替换 HTML 标签之外的文本(用于富文本搜索替换)。 */
internal fun mmReplaceHtmlText(html: String, search: String, replacement: String): String {
    if (search.isEmpty() || !mmLooksLikeHtml(html)) return html.replace(search, replacement)
    val sb = StringBuilder()
    val tokens = Regex("<[^>]*>|[^<]+").findAll(html)
    for (token in tokens) {
        val part = token.value
        if (part.startsWith("<")) sb.append(part) else sb.append(part.replace(search, replacement))
    }
    return sb.toString()
}

internal fun mmCountUnderlines(raw: String): Int {
    if (!mmLooksLikeHtml(raw)) return 0
    return Regex("<u(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE).findAll(raw).count()
}

/** 演示模式填空:隐藏尚未揭示的 <u> 文本,以等长空格占位。 */
internal fun mmMaskUnderlines(raw: String, hideCount: Int): String {
    if (hideCount <= 0 || !mmLooksLikeHtml(raw)) return raw
    var seen = 0
    return Regex("<u(?:\\s[^>]*)?>(.*?)</u>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).replace(raw) { m ->
        seen += 1
        if (seen <= hideCount) {
            val plain = mmHtmlToPlain(m.groupValues[1])
            "<u>${" ".repeat(plain.length.coerceAtLeast(1))}</u>"
        } else {
            m.value
        }
    }
}

/** 复制/剪切时去掉全部 uid,粘贴时重新生成。 */
internal fun mmNodeToCopyJson(node: MmNode): JsonObject = buildJsonObject {
    val data = node.data.filterKeys { it != "uid" }
    put("data", JsonObject(data))
    put("children", buildJsonArray {
        node.children.forEach { add(mmNodeToCopyJson(it)) }
    })
}

internal fun mmExportFileName(title: String, ext: String): String {
    val base = title.trim().ifEmpty { "mindmap" }.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifEmpty { "mindmap" }
    return "$base.$ext"
}

/** 读取 SAF Uri,超过 maxBytes 返回 null。 */
internal suspend fun mmReadUriBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()
}

internal fun mmBuildDemoSteps(root: MmNode): List<MmDemoStep> {
    val out = ArrayList<MmDemoStep>()
    fun walk(node: MmNode) {
        out.add(MmDemoStep(node.uid, children = false))
        if (node.children.size > 1) {
            out.add(MmDemoStep(node.uid, children = true))
        }
        node.children.forEach { walk(it) }
    }
    walk(root)
    return out
}

/** 节点右侧备注/超链接标记的命中区域。"note" / "link" / null。 */
internal fun mmNodeMarkerRegion(laid: MmLaidNode, worldX: Float, worldY: Float, theme: MmTheme): String? {
    if (abs(worldY - laid.centerY) > 11f) return null
    val icons = laid.node.icons
    val iconSize = theme.iconSize.coerceIn(12f, 30f) * 0.9f
    val iconBlock = if (icons.isEmpty()) 0f else icons.size * (iconSize + 3f) + 4f
    val noteBlock = if (!laid.node.note.isNullOrBlank()) 18f else 0f
    val linkBlock = if (!laid.node.hyperlink.isNullOrBlank()) 18f else 0f
    val markX = laid.x + laid.visual.paddingX + iconBlock + laid.textWidth + 4f
    if (noteBlock > 0f && worldX >= markX - 2f && worldX <= markX + noteBlock + 2f) return "note"
    if (linkBlock > 0f && worldX >= markX + noteBlock - 2f && worldX <= markX + noteBlock + linkBlock + 2f) return "link"
    return null
}

// ---------- 画布绘制 ----------

internal fun DrawScope.mmDrawMindMap(
    laid: MmLayoutResult,
    layoutType: String,
    theme: MmTheme,
    measurer: TextMeasurer,
    activeUid: String?,
    searchMatches: Set<String>,
    demoFocusUid: String?,
    demoChildren: Boolean,
    demoReveal: Int,
) {
    val s = density
    val root = laid.byUid[laid.rootUid]
    val lineColor = mmParseColor(theme.lineColor) ?: Color(0xFF549688)

    // 鱼骨主脊
    if (layoutType == MmLayouts.FISHBONE && root != null) {
        val branches = laid.nodes.filter { it.parentUid == root.uid && it.uid != root.uid }
        val spineX = branches.minOfOrNull { it.centerX + 60f }?.let { min(root.x, it) } ?: root.x
        drawLine(
            color = lineColor,
            start = Offset(spineX * s, root.centerY * s),
            end = Offset(root.x * s, root.centerY * s),
            strokeWidth = max(0.5f, theme.lineWidth + 1f) * s,
            cap = StrokeCap.Round,
        )
    }

    // 外框
    for (frame in mmOuterFrameBounds(laid)) {
        val fObj = frame.anchor.node.data["outerFrame"] as? JsonObject
        val strokeRaw = fObj?.primitiveString("strokeColor") ?: "#0984e3"
        val fillRaw = fObj?.primitiveString("fill") ?: "rgba(9,132,227,0.05)"
        val strokeW = fObj?.primitiveString("strokeWidth")?.toFloatOrNull() ?: 2f
        val radius = fObj?.primitiveString("borderRadius")?.toFloatOrNull()
            ?: fObj?.primitiveString("radius")?.toFloatOrNull() ?: 5f
        val dashRaw = fObj?.primitiveString("strokeDasharray") ?: fObj?.primitiveString("borderDasharray") ?: "5,5"
        val topLeft = Offset(frame.left * s, frame.top * s)
        val size = Size((frame.right - frame.left) * s, (frame.bottom - frame.top) * s)
        val corner = CornerRadius(radius * s, radius * s)
        mmParseColor(fillRaw)?.let { drawRoundRect(color = it, topLeft = topLeft, size = size, cornerRadius = corner) }
        val dash = mmDashArray(dashRaw)?.map { it * s }?.toFloatArray()
        drawRoundRect(
            color = mmParseColor(strokeRaw) ?: Color(0xFF0984E3),
            topLeft = topLeft,
            size = size,
            cornerRadius = corner,
            style = Stroke(
                width = (strokeW * s).coerceAtLeast(1f),
                pathEffect = dash?.takeIf { it.isNotEmpty() }?.let { PathEffect.dashPathEffect(it, 0f) },
                join = StrokeJoin.Round,
            ),
        )
    }

    // 连线
    val lineW = max(0.5f, theme.lineWidth) * s
    for (child in laid.nodes) {
        val parentUid = child.parentUid ?: continue
        if (child.uid == laid.rootUid) continue
        val parent = laid.byUid[parentUid] ?: continue
        val g = mmEditorConnGeom(parent, child, layoutType, laid.rootUid)
        val c = child.visual.lineColor ?: lineColor
        val sx = g.sx * s
        val sy = g.sy * s
        val ex = g.ex * s
        val ey = g.ey * s
        val style = theme.lineStyle
        when (style) {
            "curve" -> {
                val path = Path()
                path.moveTo(sx, sy)
                if (g.horizontal) {
                    val mx = (sx + ex) / 2f
                    path.cubicTo(mx, sy, mx, ey, ex, ey)
                } else {
                    val my = (sy + ey) / 2f
                    path.cubicTo(sx, my, ex, my, ex, ey)
                }
                drawPath(path, c, style = Stroke(width = lineW, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            "direct" -> drawLine(c, Offset(sx, sy), Offset(ex, ey), strokeWidth = lineW, cap = StrokeCap.Round)
            else -> {
                val path = Path()
                path.moveTo(sx, sy)
                if (g.horizontal) {
                    val mx = (sx + ex) / 2f
                    path.lineTo(mx, sy)
                    path.lineTo(mx, ey)
                    path.lineTo(ex, ey)
                } else {
                    val my = (sy + ey) / 2f
                    path.lineTo(sx, my)
                    path.lineTo(ex, my)
                    path.lineTo(ex, ey)
                }
                drawPath(path, c, style = Stroke(width = lineW, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    // 关联线
    val assocColor = mmParseColor(theme.associativeLineColor) ?: Color(0xFF333333)
    for (n in laid.nodes) {
        val targets = n.node.associativeTargets
        if (targets.isEmpty()) continue
        for (tu in targets) {
            if (tu == n.uid) continue
            val target = laid.byUid[tu] ?: continue
            val a = Offset(n.centerX * s, n.centerY * s)
            val b = Offset(target.centerX * s, target.centerY * s)
            val dashArr = mmDashArray(theme.associativeLineDasharray)?.map { it * s }?.toFloatArray()
            drawLine(
                color = assocColor,
                start = a,
                end = b,
                strokeWidth = theme.associativeLineWidth.coerceAtLeast(0.5f) * s,
                pathEffect = dashArr?.takeIf { it.isNotEmpty() }?.let { PathEffect.dashPathEffect(it, 0f) },
                cap = StrokeCap.Round,
            )
            // 目标端箭头
            val angle = atan2(b.y - a.y, b.x - a.x)
            val arrow = 10f * s
            val spread = 0.5f
            val p1 = Offset(b.x - arrow * cos(angle - spread), b.y - arrow * sin(angle - spread))
            val p2 = Offset(b.x - arrow * cos(angle + spread), b.y - arrow * sin(angle + spread))
            drawLine(assocColor, b, p1, strokeWidth = theme.associativeLineWidth.coerceAtLeast(0.5f) * s, cap = StrokeCap.Round)
            drawLine(assocColor, b, p2, strokeWidth = theme.associativeLineWidth.coerceAtLeast(0.5f) * s, cap = StrokeCap.Round)
        }
    }

    // 节点
    for (ln in laid.nodes) {
        val node = ln.node
        val v = ln.visual
        val x = ln.x * s
        val y = ln.y * s
        val w = ln.width * s
        val h = ln.height * s
        val radius = CornerRadius(v.radius * s, v.radius * s)
        v.fill?.let { drawRoundRect(color = it, topLeft = Offset(x, y), size = Size(w, h), cornerRadius = radius) }
        if (v.borderWidth > 0f && v.border != null) {
            val dash = v.dash?.takeIf { it.isNotEmpty() }?.map { it * s }?.toFloatArray()
            drawRoundRect(
                color = v.border,
                topLeft = Offset(x, y),
                size = Size(w, h),
                cornerRadius = radius,
                style = Stroke(
                    width = v.borderWidth * s,
                    pathEffect = dash?.let { PathEffect.dashPathEffect(it, 0f) },
                ),
            )
        }

        val padX = v.paddingX * s
        val padY = v.paddingY * s
        val fontPx = v.fontSize * s
        val icons = node.icons
        val iconSize = theme.iconSize.coerceIn(12f, 30f) * 0.9f * s
        val iconBlockDp = if (icons.isEmpty()) 0f else icons.size * (theme.iconSize.coerceIn(12f, 30f) * 0.9f + 3f) + 4f
        var cursor = x + padX
        if (icons.isNotEmpty()) {
            icons.forEachIndexed { index, iconId ->
                val cx = cursor + iconSize / 2f + index * (iconSize + 3f * s)
                drawContext.canvas.nativeCanvas.let { nc -> mmDrawAndroidIcon(nc, iconId, cx, y + h / 2f, iconSize) }
            }
            cursor += iconBlockDp * s
        }
        val noteBlockDp = if (!node.note.isNullOrBlank()) 18f else 0f
        val linkBlockDp = if (!node.hyperlink.isNullOrBlank()) 18f else 0f
        val tagsPresent = node.tags.isNotEmpty()
        val tagsBlock = if (tagsPresent) 21f * s else 0f
        val contentH = h - padY * 2f - tagsBlock
        val plainTextW = ln.textWidth * s
        val maxW = max(24f * s, w - padX * 2f - iconBlockDp * s - noteBlockDp * s - linkBlockDp * s)
        val hideUnderlines = demoFocusUid == node.uid && !demoChildren
        val rawText = if (hideUnderlines) mmMaskUnderlines(node.text, demoReveal) else node.text
        val rich: AnnotatedString = if (mmLooksLikeHtml(rawText)) {
            mmAnnotatedRichText(rawText, v.textColor, v.fontSize, v.bold, v.italic, v.underline, v.strike)
        } else {
            AnnotatedString(rawText)
        }
        val decoration = when {
            v.underline && v.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
            v.underline -> TextDecoration.Underline
            v.strike -> TextDecoration.LineThrough
            else -> null
        }
        val textStyle = TextStyle(
            color = v.textColor,
            fontSize = v.fontSize.sp,
            fontWeight = if (v.bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (v.italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = decoration,
            lineHeight = (v.fontSize * 1.5f).sp,
        )
        val measured = runCatching {
            measurer.measure(
                text = rich,
                style = textStyle,
                softWrap = true,
                maxLines = 200,
                constraints = Constraints(maxWidth = maxW.roundToInt().coerceAtLeast(1)),
            )
        }.getOrNull()
        if (measured != null) {
            val th = measured.size.height.toFloat()
            val ty = y + padY + max(0f, (contentH - th) / 2f)
            val tx = x + padX + iconBlockDp * s
            drawText(measured, topLeft = Offset(tx, ty))
        }

        // 备注 / 超链接标记
        val markX = x + padX + (iconBlockDp + ln.textWidth) * s + 4f * s
        var mx = markX
        if (noteBlockDp > 0f) {
            val cy = y + h / 2f
            val boxSize = 12f * s
            drawRoundRect(
                color = v.textColor.copy(alpha = 0.75f),
                topLeft = Offset(mx + 2f * s, cy - boxSize / 2f),
                size = Size(boxSize, boxSize),
                cornerRadius = CornerRadius(2f * s, 2f * s),
                style = Stroke(width = 1.2f * s),
            )
            drawLine(v.textColor.copy(alpha = 0.75f), Offset(mx + 5f * s, cy - 2f * s), Offset(mx + 11f * s, cy - 2f * s), 1.1f * s)
            drawLine(v.textColor.copy(alpha = 0.75f), Offset(mx + 5f * s, cy + 1f * s), Offset(mx + 10f * s, cy + 1f * s), 1.1f * s)
            mx += 18f * s
        }
        if (linkBlockDp > 0f) {
            val cy = y + h / 2f
            val c = v.textColor.copy(alpha = 0.75f)
            drawLine(c, Offset(mx + 5f * s, cy - 2f * s), Offset(mx + 12f * s, cy - 2f * s), 1.4f * s, cap = StrokeCap.Round)
            drawLine(c, Offset(mx + 9f * s, cy - 5f * s), Offset(mx + 12f * s, cy - 2f * s), 1.4f * s, cap = StrokeCap.Round)
            drawLine(c, Offset(mx + 9f * s, cy + 1f * s), Offset(mx + 12f * s, cy - 2f * s), 1.4f * s, cap = StrokeCap.Round)
            drawArc(
                color = c,
                startAngle = -35f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(mx + 1f * s, cy - 6f * s),
                size = Size(8f * s, 8f * s),
                style = Stroke(width = 1.4f * s, cap = StrokeCap.Round),
            )
            mx += 18f * s
        }

        // 标签
        if (tagsPresent) {
            var tagX = x + padX
            val tagY = y + h - padY - 18f * s - 1f * s
            val maxTagRight = x + w - padX
            for (tag in node.tags) {
                val tagW = max(22f * s, tag.length * 10.5f * s * 0.95f + 12f * s)
                if (tagX + tagW > maxTagRight + 0.5f) break
                drawRoundRect(
                    color = v.textColor.copy(alpha = 0.14f),
                    topLeft = Offset(tagX, tagY),
                    size = Size(tagW, 18f * s),
                    cornerRadius = CornerRadius(4f * s, 4f * s),
                )
                val ts = TextStyle(color = v.textColor, fontSize = 10.5.sp)
                val tm = runCatching {
                    measurer.measure(
                        text = AnnotatedString(tag),
                        style = ts,
                        softWrap = false,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = max(1, (tagW - 8f * s).roundToInt())),
                    )
                }.getOrNull()
                if (tm != null) {
                    drawText(tm, topLeft = Offset(tagX + 5f * s, tagY + max(0f, (18f * s - tm.size.height) / 2f)))
                }
                tagX += tagW + 4f * s
            }
        }

        // 搜索命中 / 选中高亮
        if (searchMatches.contains(ln.uid)) {
            drawRoundRect(
                color = Color(0xFFF59E0B),
                topLeft = Offset(x - 4f * s, y - 4f * s),
                size = Size(w + 8f * s, h + 8f * s),
                cornerRadius = CornerRadius((v.radius + 4f) * s, (v.radius + 4f) * s),
                style = Stroke(width = 2f * s),
            )
        }
        if (activeUid == ln.uid) {
            drawRoundRect(
                color = Color(0xFF3B82F6),
                topLeft = Offset(x - 3f * s, y - 3f * s),
                size = Size(w + 6f * s, h + 6f * s),
                cornerRadius = CornerRadius((v.radius + 3f) * s, (v.radius + 3f) * s),
                style = Stroke(width = 2f * s),
            )
        }
    }

    // 折叠/展开按钮
    for (ln in laid.nodes) {
        if (!ln.hasChildren) continue
        val cx = ln.toggleX * s
        val cy = ln.toggleY * s
        val r = 8f * s
        val toggleColor = lineColor
        drawCircle(Color.White, radius = r, center = Offset(cx, cy))
        drawCircle(toggleColor, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.4f * s))
        drawLine(toggleColor, Offset(cx - 3.5f * s, cy), Offset(cx + 3.5f * s, cy), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
        if (ln.collapsed) {
            drawLine(toggleColor, Offset(cx, cy - 3.5f * s), Offset(cx, cy + 3.5f * s), strokeWidth = 1.4f * s, cap = StrokeCap.Round)
        }
    }
}
