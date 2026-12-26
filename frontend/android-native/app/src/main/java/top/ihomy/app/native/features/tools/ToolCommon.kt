package top.ihomy.app.nativeclient.features.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal fun showToolToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

internal fun copyToolText(
    context: Context,
    text: String,
    copied: String = "已复制",
    failed: String = "复制失败，请手动选择",
): Boolean {
    return try {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("ihomy", text))
        showToolToast(context, copied)
        true
    } catch (_: Exception) {
        showToolToast(context, failed)
        false
    }
}

private val TOOL_MINUTE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** 对齐 Web `formatTime = value.slice(0, 16).replace('T', ' ')` */
internal fun formatIsoMinute(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return "-"
    return runCatching {
        LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).format(TOOL_MINUTE_FORMAT)
    }.recoverCatching {
        OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toLocalDateTime().format(TOOL_MINUTE_FORMAT)
    }.getOrElse {
        value.take(16).replace('T', ' ')
    }
}

internal fun formatLocalClock(now: LocalDateTime): String {
    val hh = now.hour.toString().padStart(2, '0')
    val mm = now.minute.toString().padStart(2, '0')
    return "$hh:$mm"
}

/** 仅用于本工具组的补充图标,其余通用图标继续复用 EpGlyph。 */
internal enum class ToolGlyph {
    Download,
    Upload,
    Close,
    Switch,
    RefreshLeft,
    RefreshRight,
    CirclePlus,
    Aim,
    Brush,
    CaretRight,
    Clock,
    Document,
    Sunny,
    Moon,
    EditPen,
    ArrowUp,
    Calendar,
    Tag,
    Link,
    Note,
    IconStar,
    OuterFrame,
    AssocLine,
}

@Composable
internal fun ToolGlyphIcon(
    glyph: ToolGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    strokeWidth: Float = 1.8f,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            drawToolGlyph(glyph, tint, strokeWidth)
        }
    }
}

private fun DrawScope.line(tint: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float) {
    drawLine(
        color = tint,
        start = Offset(x1, y1),
        end = Offset(x2, y2),
        strokeWidth = width,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawToolGlyph(glyph: ToolGlyph, tint: Color, width: Float) {
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (glyph) {
        ToolGlyph.Download -> {
            line(tint, 12f, 3.5f, 12f, 14.5f, width)
            line(tint, 7.5f, 10.5f, 12f, 15f, width)
            line(tint, 16.5f, 10.5f, 12f, 15f, width)
            line(tint, 4.5f, 19.5f, 19.5f, 19.5f, width)
        }
        ToolGlyph.Upload -> {
            line(tint, 12f, 15f, 12f, 4f, width)
            line(tint, 7.5f, 8.5f, 12f, 4f, width)
            line(tint, 16.5f, 8.5f, 12f, 4f, width)
            line(tint, 4.5f, 19.5f, 19.5f, 19.5f, width)
        }
        ToolGlyph.Close -> {
            line(tint, 6f, 6f, 18f, 18f, width)
            line(tint, 18f, 6f, 6f, 18f, width)
        }
        ToolGlyph.Switch -> {
            line(tint, 4f, 8f, 20f, 8f, width)
            line(tint, 16.5f, 4.5f, 20f, 8f, width)
            line(tint, 16.5f, 11.5f, 20f, 8f, width)
            line(tint, 20f, 16f, 4f, 16f, width)
            line(tint, 7.5f, 12.5f, 4f, 16f, width)
            line(tint, 7.5f, 19.5f, 4f, 16f, width)
        }
        ToolGlyph.RefreshLeft, ToolGlyph.RefreshRight -> {
            val flip = glyph == ToolGlyph.RefreshRight
            val path = Path().apply {
                moveTo(6f, 9f)
                cubicTo(7.5f, 5f, 12f, 3.2f, 16f, 4.8f)
                cubicTo(18.6f, 5.8f, 20f, 8f, 20f, 10.5f)
            }
            if (!flip) {
                drawPath(path, tint, style = stroke)
                line(tint, 5.5f, 4.5f, 6f, 9.5f, width)
                line(tint, 10.5f, 8f, 6f, 9.5f, width)
                line(tint, 4f, 15f, 10f, 15f, width)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(10f, 12.5f),
                    size = Size(10f, 7.5f),
                    cornerRadius = CornerRadius(2f, 2f),
                    style = stroke,
                )
            } else {
                val mirrored = Path().apply {
                    moveTo(24f - 6f, 9f)
                    cubicTo(24f - 7.5f, 5f, 24f - 12f, 3.2f, 24f - 16f, 4.8f)
                    cubicTo(24f - 18.6f, 5.8f, 24f - 20f, 8f, 24f - 20f, 10.5f)
                }
                drawPath(mirrored, tint, style = stroke)
                line(tint, 18.5f, 4.5f, 18f, 9.5f, width)
                line(tint, 13.5f, 8f, 18f, 9.5f, width)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(4f, 12.5f),
                    size = Size(10f, 7.5f),
                    cornerRadius = CornerRadius(2f, 2f),
                    style = stroke,
                )
            }
        }
        ToolGlyph.CirclePlus -> {
            drawCircle(color = tint, radius = 9f, center = Offset(12f, 12f), style = stroke)
            line(tint, 12f, 7.5f, 12f, 16.5f, width)
            line(tint, 7.5f, 12f, 16.5f, 12f, width)
        }
        ToolGlyph.Aim -> {
            drawCircle(color = tint, radius = 6.5f, center = Offset(12f, 12f), style = stroke)
            line(tint, 12f, 1.5f, 12f, 5f, width)
            line(tint, 12f, 19f, 12f, 22.5f, width)
            line(tint, 1.5f, 12f, 5f, 12f, width)
            line(tint, 19f, 12f, 22.5f, 12f, width)
            drawCircle(color = tint, radius = 1.6f, center = Offset(12f, 12f))
        }
        ToolGlyph.Brush -> {
            line(tint, 19.5f, 4.5f, 11f, 13f, width + 0.5f)
            val tip = Path().apply {
                moveTo(10.5f, 12.5f)
                cubicTo(7.5f, 12f, 6f, 15.5f, 4.5f, 19.5f)
                cubicTo(8.5f, 18.2f, 12f, 16.5f, 11.5f, 13.5f)
                close()
            }
            drawPath(tip, tint, style = stroke)
        }
        ToolGlyph.CaretRight -> {
            val path = Path().apply {
                moveTo(8.5f, 5f)
                lineTo(18.5f, 12f)
                lineTo(8.5f, 19f)
                close()
            }
            drawPath(path, tint, style = stroke)
        }
        ToolGlyph.Clock -> {
            drawCircle(color = tint, radius = 8.5f, center = Offset(12f, 12f), style = stroke)
            line(tint, 12f, 7f, 12f, 12.5f, width)
            line(tint, 12f, 12.5f, 15.5f, 14.5f, width)
        }
        ToolGlyph.Document -> {
            val path = Path().apply {
                moveTo(6f, 3.5f)
                lineTo(14f, 3.5f)
                lineTo(19f, 8.5f)
                lineTo(19f, 20.5f)
                lineTo(6f, 20.5f)
                close()
            }
            drawPath(path, tint, style = stroke)
            line(tint, 14f, 3.5f, 14f, 8.5f, width)
            line(tint, 14f, 8.5f, 19f, 8.5f, width)
            line(tint, 9f, 12.5f, 16f, 12.5f, width)
            line(tint, 9f, 16f, 15f, 16f, width)
        }
        ToolGlyph.Sunny -> {
            drawCircle(color = tint, radius = 4f, center = Offset(12f, 12f), style = stroke)
            val rays = listOf(
                12f to 2f, 12f to 5f, 12f to 19f, 12f to 22f,
                2f to 12f, 5f to 12f, 19f to 12f, 22f to 12f,
                4.9f to 4.9f, 7f to 7f, 17f to 17f, 19.1f to 19.1f,
                19.1f to 4.9f, 17f to 7f, 7f to 17f, 4.9f to 19.1f,
            )
            var i = 0
            while (i + 1 < rays.size) {
                line(tint, rays[i].first, rays[i].second, rays[i + 1].first, rays[i + 1].second, width)
                i += 2
            }
        }
        ToolGlyph.Moon -> {
            val path = Path().apply {
                moveTo(16.5f, 4.2f)
                cubicTo(11f, 5.5f, 7.5f, 9.5f, 7.5f, 14.5f)
                cubicTo(7.5f, 18f, 10f, 20.5f, 14f, 20.5f)
                cubicTo(16.5f, 20.5f, 18.8f, 19.3f, 20f, 17.2f)
                cubicTo(15.8f, 17.5f, 12.5f, 14.5f, 12.5f, 10.5f)
                cubicTo(12.5f, 8f, 14f, 5.8f, 16.5f, 4.2f)
                close()
            }
            drawPath(path, tint, style = stroke)
        }
        ToolGlyph.EditPen -> {
            line(tint, 5f, 19f, 8f, 18.2f, width)
            line(tint, 8f, 18.2f, 18.5f, 7.7f, width + 0.4f)
            line(tint, 16f, 5.2f, 19.8f, 9f, width + 0.4f)
            line(tint, 18.5f, 7.7f, 19.8f, 9f, width)
            line(tint, 5f, 19f, 4.2f, 21f, width)
        }
        ToolGlyph.ArrowUp -> {
            line(tint, 5f, 15f, 12f, 8f, width)
            line(tint, 19f, 15f, 12f, 8f, width)
        }
        ToolGlyph.Calendar -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(3.5f, 5.5f),
                size = Size(17f, 15f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
                style = stroke,
            )
            line(tint, 3.5f, 10f, 20.5f, 10f, width)
            line(tint, 8f, 3f, 8f, 7f, width)
            line(tint, 16f, 3f, 16f, 7f, width)
        }
        ToolGlyph.Tag -> {
            val path = Path().apply {
                moveTo(3.5f, 11.5f)
                lineTo(11.5f, 3.5f)
                lineTo(20.5f, 3.5f)
                lineTo(20.5f, 12.5f)
                lineTo(12.5f, 20.5f)
                close()
            }
            drawPath(path, tint, style = stroke)
            drawCircle(color = tint, radius = 1.4f, center = Offset(16.2f, 7.8f))
        }
        ToolGlyph.Link -> {
            val p1 = Path().apply {
                moveTo(10f, 14f)
                lineTo(14f, 10f)
            }
            drawPath(p1, tint, style = stroke)
            drawRoundRect(
                color = tint,
                topLeft = Offset(3f, 10.5f),
                size = Size(8f, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
                style = stroke,
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(13f, 8.5f),
                size = Size(8f, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
                style = stroke,
            )
        }
        ToolGlyph.Note -> {
            val path = Path().apply {
                moveTo(5f, 4f)
                lineTo(19f, 4f)
                lineTo(19f, 14.5f)
                lineTo(14.5f, 20f)
                lineTo(5f, 20f)
                close()
            }
            drawPath(path, tint, style = stroke)
            line(tint, 14.5f, 20f, 14.5f, 14.5f, width)
            line(tint, 14.5f, 14.5f, 19f, 14.5f, width)
            line(tint, 8.5f, 9f, 15.5f, 9f, width)
            line(tint, 8.5f, 12.5f, 12.5f, 12.5f, width)
        }
        ToolGlyph.IconStar -> {
            val path = Path().apply {
                moveTo(12f, 3.5f)
                lineTo(14.6f, 9f)
                lineTo(20.6f, 9.8f)
                lineTo(16.2f, 14f)
                lineTo(17.3f, 20f)
                lineTo(12f, 17f)
                lineTo(6.7f, 20f)
                lineTo(7.8f, 14f)
                lineTo(3.4f, 9.8f)
                lineTo(9.4f, 9f)
                close()
            }
            drawPath(path, tint, style = stroke)
        }
        ToolGlyph.OuterFrame -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(3.5f, 5f),
                size = Size(17f, 14f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
                style = stroke,
            )
            line(tint, 7f, 8.5f, 17f, 8.5f, width)
        }
        ToolGlyph.AssocLine -> {
            drawPath(
                Path().apply {
                    moveTo(4f, 17f)
                    cubicTo(8f, 5f, 16f, 19f, 20f, 7f)
                },
                tint,
                style = stroke,
            )
            drawCircle(color = tint, radius = 1.8f, center = Offset(4f, 17f))
            drawCircle(color = tint, radius = 1.8f, center = Offset(20f, 7f))
        }
    }
}

/** Element Plus 风格下拉框(el-select):点击展开菜单,选项可带说明。 */
@Composable
internal fun ToolSelect(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    height: Dp = 34.dp,
    fontSize: Int = 13,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == value }?.second ?: placeholder
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(height)
                .clip(shape)
                .background(
                    palette.card,
                    shape,
                )
                .border(1.dp, if (expanded) palette.leaf else palette.border, shape)
                .epClickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = if (enabled) palette.text else palette.text3,
                fontSize = fontSize.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = true),
            )
            WebGlyphIcon(glyph = WebGlyph.ChevronDown, tint = palette.text3, size = 12.dp, strokeWidth = 1.8f)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(palette.card),
        ) {
            options.forEach { (key, text) ->
                val active = key == value
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (active) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}

/** 只格式化失焦后的显示值。保留用户正输入的小数点和选填项的空字符串。 */
internal fun toolDecimalLabel(raw: String, digits: Int?): String {
    if (digits == null || digits !in 0..8 || raw.length > 32 || raw.contains('e', ignoreCase = true)) return raw
    val value = raw.toBigDecimalOrNull() ?: return raw
    return value.setScale(digits, java.math.RoundingMode.HALF_UP).toPlainString()
}

/** 支持小数的工具数字输入(Element Plus el-input-number 的本地实现)。 */
@Composable
internal fun ToolDecimalInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    min: Double? = null,
    max: Double? = null,
    step: Double = 1.0,
    digits: Int? = null,
    decimals: Boolean = true,
    controls: Boolean = true,
) {
    val palette = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val border = if (focused) palette.brand else palette.border
    val buttonBg = palette.card2
    fun sanitize(raw: String): String {
        var out = buildString {
            raw.forEachIndexed { index, ch ->
                when {
                    ch.isDigit() -> append(ch)
                    ch == '.' && decimals && !contains('.') -> append(ch)
                    (ch == '-' || ch == '+') && index == 0 && min != null && min < 0 -> append('-')
                }
            }
        }
        if (digits != null && out.contains('.')) {
            val dot = out.indexOf('.')
            out = out.take(dot + 1 + digits)
        }
        return out
    }
    fun adjust(delta: Double) {
        val current = value.toDoubleOrNull() ?: 0.0
        var next = current + delta
        min?.let { next = maxOf(next, it) }
        max?.let { next = minOf(next, it) }
        if (next.isFinite()) onValueChange(toolDecimalLabel(next.toString().removeSuffix(".0"), digits))
    }
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(if (palette.isWarm) palette.card else palette.bg, shape)
            .border(1.dp, border, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (controls) Box(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable { adjust(-step) },
            contentAlignment = Alignment.Center,
        ) {
            Text("−", color = palette.text2, fontSize = 14.sp)
        }
        BasicTextField(
            value = if (focused || controls) value else toolDecimalLabel(value, digits),
            onValueChange = { onValueChange(sanitize(it)) },
            singleLine = true,
            textStyle = TextStyle(
                color = palette.text,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                fontFamily = if (controls) androidx.compose.ui.text.font.FontFamily.Monospace else null,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimals) KeyboardType.Decimal else KeyboardType.Number,
            ),
            modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { focused = it.isFocused }.padding(horizontal = 2.dp),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    inner()
                }
            },
        )
        if (controls) Box(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable { adjust(step) },
            contentAlignment = Alignment.Center,
        ) {
            Text("+", color = palette.text2, fontSize = 14.sp)
        }
    }
}

/** HEX 颜色输入/展示组件(替代 HTML `<input type=color>`) */
internal fun parseComposeHexColor(hex: String): Color? {
    var raw = hex.trim().removePrefix("#")
    if (raw.length == 3 || raw.length == 4) {
        raw = raw.map { "$it$it" }.joinToString("")
    }
    if (raw.length == 6) raw += "FF"
    if (raw.length != 8) return null
    val value = raw.toLongOrNull(16) ?: return null
    return Color(value.toInt())
}

internal fun composeColorToHex(color: Color, withAlpha: Boolean = false): String {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
    return if (withAlpha) {
        "#%02x%02x%02x%02x".format(r, g, b, a)
    } else {
        "#%02x%02x%02x".format(r, g, b)
    }
}

/** 简易 HSV 取色弹窗,供工具中的颜色字段复用。 */
@Composable
internal fun ToolColorPickerDialog(
    title: String,
    initialHex: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val initial = parseComposeHexColor(initialHex) ?: Color(0xFF4F8CFF)
    var hex by remember(initialHex) { mutableStateOf(composeColorToHex(initial)) }
    var hue by remember(initialHex) { mutableStateOf(hsvOf(initial).first) }
    var sat by remember(initialHex) { mutableStateOf(hsvOf(initial).second) }
    var value by remember(initialHex) { mutableStateOf(hsvOf(initial).third) }
    fun syncFromHsv(h: Float, s: Float, v: Float) {
        hex = composeColorToHex(hsvToColor(h, s, v))
    }
    EpDialog(title = title, onDismiss = onDismiss, width = 420.dp, footer = {
        EpButton("取消", onDismiss, kind = EpButtonKind.Default, dialog = true)
        EpButton("确定", { onConfirm(hex) }, kind = EpButtonKind.Primary, dialog = true)
    }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(parseComposeHexColor(hex) ?: Color.Transparent)
                    .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
            )
            Box(modifier = Modifier.weight(1f)) {
                ToolSelect(
                    value = "hex",
                    options = listOf("hex" to hex.uppercase()),
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Text("H", color = palette.text2, fontSize = 12.sp)
        Slider(
            value = hue,
            onValueChange = { hue = it; syncFromHsv(hue, sat, value) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(thumbColor = palette.brand, activeTrackColor = palette.brand),
        )
        Text("S", color = palette.text2, fontSize = 12.sp)
        Slider(
            value = sat,
            onValueChange = { sat = it; syncFromHsv(hue, sat, value) },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = palette.brand, activeTrackColor = palette.brand),
        )
        Text("V", color = palette.text2, fontSize = 12.sp)
        Slider(
            value = value,
            onValueChange = { value = it; syncFromHsv(hue, sat, value) },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = palette.brand, activeTrackColor = palette.brand),
        )
    }
}

internal fun colorHsvOf(color: Color): Triple<Float, Float, Float> = hsvOf(color)

internal fun hsvOf(color: Color): Triple<Float, Float, Float> {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val h = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (max == 0f) 0f else delta / max
    return Triple(h, s, max)
}

internal fun hsvToColor(h: Float, s: Float, v: Float, alpha: Float = 1f): Color {
    val c = v * s
    val x = c * (1f - kotlin.math.abs((((h / 60f) % 2f) + 2f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m, alpha)
}

internal fun stripHtmlTags(input: String): String {
    val noTags = input
        .replace(Regex("(?s)<[^>]*>"), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
    return noTags.trim()
}
