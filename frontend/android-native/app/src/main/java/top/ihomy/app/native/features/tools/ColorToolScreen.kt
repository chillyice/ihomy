package top.ihomy.app.nativeclient.features.tools

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import top.ihomy.app.nativeclient.core.design.parseComposeHexColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------- 颜色工具纯逻辑(1:1 移植 frontend/src/utils/tools/colorTool.js) ----------

internal object ColorToolLogic {
    data class Rgba(val r: Int, val g: Int, val b: Int, val a: Double = 1.0)
    data class Hsl(val h: Double, val s: Double, val l: Double)
    data class Hsv(val h: Double, val s: Double, val v: Double)
    data class Lab(val l: Double, val a: Double, val b: Double)
    data class Harmony(val kind: String, val label: String, val colors: List<String>)
    data class Wcag(val aa: Boolean, val aaa: Boolean, val aaLarge: Boolean, val aaaLarge: Boolean)

    val WHITE = Rgba(255, 255, 255)
    val BLACK = Rgba(0, 0, 0)

    private fun clamp(value: Double, min: Double, max: Double): Double = minOf(max, maxOf(min, value))
    private fun jsRound(value: Double): Double = floor(value + 0.5)
    fun round(value: Double, digits: Int = 0): Double {
        val factor = 10.0.pow(digits)
        return jsRound(value * factor) / factor
    }

    fun jsNum(value: Double): String {
        if (value == 0.0) return "0"
        val longValue = value.toLong()
        return if (value == longValue.toDouble()) {
            longValue.toString()
        } else {
            val text = value.toString()
            if (text.endsWith(".0")) text.dropLast(2) else text
        }
    }

    private val FLOAT_PREFIX = Regex("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?")
    private fun parseFloat(raw: String): Double {
        val text = raw.trim()
        if (text.startsWith("Infinity") || text.startsWith("+Infinity")) return Double.POSITIVE_INFINITY
        if (text.startsWith("-Infinity")) return Double.NEGATIVE_INFINITY
        val match = FLOAT_PREFIX.find(text) ?: return Double.NaN
        return match.value.toDoubleOrNull() ?: Double.NaN
    }

    private fun toHexPair(value: Double): String {
        val clamped = clamp(jsRound(value), 0.0, 255.0).toInt()
        return clamped.toString(16).padStart(2, '0')
    }

    fun parseColor(input: String): Rgba? {
        val text = input.trim().lowercase()
        if (text.isEmpty()) return null

        val hex = Regex("^#?([0-9a-f]{3,8})$").matchEntire(text)
        if (hex != null) {
            val raw = hex.groupValues[1]
            if (raw.length !in listOf(3, 4, 6, 8)) return null
            val parts = if (raw.length <= 4) raw.map { it.toString() } else raw.chunked(2)
            val expanded = parts.map { if (raw.length <= 4) it + it else it }
            val channels = expanded.map { it.toIntOrNull(16) ?: return null }
            val alphaPart = channels.getOrNull(3)
            return Rgba(
                r = channels[0],
                g = channels[1],
                b = channels[2],
                a = if (alphaPart == null) 1.0 else round(alphaPart / 255.0, 2),
            )
        }

        val rgb = Regex("^rgba?\\(([^)]+)\\)$").matchEntire(text)
        if (rgb != null) {
            val parts = rgb.groupValues[1].split(Regex("[\\s,/]+")).filter { it.isNotBlank() }
            if (parts.size < 3) return null
            fun channel(value: String): Double =
                if (value.endsWith("%")) (parseFloat(value) / 100.0) * 255.0 else parseFloat(value)
            val r = channel(parts[0])
            val g = channel(parts[1])
            val b = channel(parts[2])
            if (r.isNaN() || g.isNaN() || b.isNaN() || r.isInfinite() || g.isInfinite() || b.isInfinite()) return null
            val alpha = if (parts.size < 4) 1.0 else parseFloat(parts[3])
            return Rgba(
                r = clamp(jsRound(r), 0.0, 255.0).toInt(),
                g = clamp(jsRound(g), 0.0, 255.0).toInt(),
                b = clamp(jsRound(b), 0.0, 255.0).toInt(),
                a = if (alpha.isFinite()) clamp(alpha, 0.0, 1.0) else 1.0,
            )
        }

        val hsl = Regex("^hsla?\\(([^)]+)\\)$").matchEntire(text)
        if (hsl != null) {
            val parts = hsl.groupValues[1].split(Regex("[\\s,/]+")).filter { it.isNotBlank() }
            if (parts.size < 3) return null
            val hue = parseFloat(parts[0])
            val saturation = parseFloat(parts[1])
            val lightness = parseFloat(parts[2])
            if (hue.isNaN() || saturation.isNaN() || lightness.isNaN()) return null
            val rgb = hslToRgb(Hsl(hue, clamp(saturation, 0.0, 100.0), clamp(lightness, 0.0, 100.0)))
            val alpha = if (parts.size < 4) 1.0 else parseFloat(parts[3])
            return Rgba(rgb.r, rgb.g, rgb.b, if (alpha.isFinite()) clamp(alpha, 0.0, 1.0) else 1.0)
        }
        return null
    }

    fun rgbToHex(color: Rgba): String {
        val base = "#${toHexPair(color.r.toDouble())}${toHexPair(color.g.toDouble())}${toHexPair(color.b.toDouble())}"
        return if (color.a >= 1.0) base else base + toHexPair(color.a * 255.0)
    }

    fun rgbToHsl(color: Rgba): Hsl {
        val rn = color.r / 255.0
        val gn = color.g / 255.0
        val bn = color.b / 255.0
        val max = maxOf(rn, gn, bn)
        val min = minOf(rn, gn, bn)
        val delta = max - min
        val l = (max + min) / 2.0
        var h = 0.0
        var s = 0.0
        if (delta != 0.0) {
            s = if (l > 0.5) delta / (2.0 - max - min) else delta / (max + min)
            h = when {
                max == rn -> ((gn - bn) / delta) % 6.0
                max == gn -> (bn - rn) / delta + 2.0
                else -> (rn - gn) / delta + 4.0
            } * 60.0
            if (h < 0) h += 360.0
        }
        return Hsl(round(h, 1), round(s * 100.0, 1), round(l * 100.0, 1))
    }

    fun hslToRgb(hsl: Hsl): Rgba {
        val hue = ((hsl.h % 360.0) + 360.0) % 360.0
        val sat = clamp(hsl.s, 0.0, 100.0) / 100.0
        val light = clamp(hsl.l, 0.0, 100.0) / 100.0
        val c = (1.0 - abs(2.0 * light - 1.0)) * sat
        val x = c * (1.0 - abs(((hue / 60.0) % 2.0) - 1.0))
        val m = light - c / 2.0
        val sector = (floor(hue / 60.0).toInt()) % 6
        val table = when (sector) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return Rgba(
            r = jsRound((table.first + m) * 255.0).toInt().coerceIn(0, 255),
            g = jsRound((table.second + m) * 255.0).toInt().coerceIn(0, 255),
            b = jsRound((table.third + m) * 255.0).toInt().coerceIn(0, 255),
        )
    }

    fun rgbToHsv(color: Rgba): Hsv {
        val rn = color.r / 255.0
        val gn = color.g / 255.0
        val bn = color.b / 255.0
        val max = maxOf(rn, gn, bn)
        val min = minOf(rn, gn, bn)
        val delta = max - min
        var h = 0.0
        if (delta != 0.0) {
            h = when {
                max == rn -> ((gn - bn) / delta) % 6.0
                max == gn -> (bn - rn) / delta + 2.0
                else -> (rn - gn) / delta + 4.0
            } * 60.0
            if (h < 0) h += 360.0
        }
        return Hsv(
            h = round(h, 1),
            s = round((if (max == 0.0) 0.0 else delta / max) * 100.0, 1),
            v = round(max * 100.0, 1),
        )
    }

    private fun srgbToLinear(channel: Int): Double {
        val value = channel / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    fun rgbToLab(color: Rgba): Lab {
        val rl = srgbToLinear(color.r)
        val gl = srgbToLinear(color.g)
        val bl = srgbToLinear(color.b)
        val x = (rl * 0.4124 + gl * 0.3576 + bl * 0.1805) / 0.95047
        val y = rl * 0.2126 + gl * 0.7152 + bl * 0.0722
        val z = (rl * 0.0193 + gl * 0.1192 + bl * 0.9505) / 1.08883
        fun f(value: Double): Double = if (value > 0.008856) Math.cbrt(value) else 7.787 * value + 16.0 / 116.0
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)
        return Lab(round(116.0 * fy - 16.0, 2), round(500.0 * (fx - fy), 2), round(200.0 * (fy - fz), 2))
    }

    private fun relativeLuminance(color: Rgba): Double =
        0.2126 * srgbToLinear(color.r) + 0.7152 * srgbToLinear(color.g) + 0.0722 * srgbToLinear(color.b)

    fun contrastRatio(a: Rgba, b: Rgba): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val light = maxOf(la, lb)
        val dark = minOf(la, lb)
        return round((light + 0.05) / (dark + 0.05), 2)
    }

    fun wcagReport(ratio: Double): Wcag = Wcag(
        aa = ratio >= 4.5,
        aaa = ratio >= 7.0,
        aaLarge = ratio >= 3.0,
        aaaLarge = ratio >= 4.5,
    )

    fun readableText(color: Rgba): String =
        if (contrastRatio(color, BLACK) >= contrastRatio(color, WHITE)) "#000000" else "#ffffff"

    fun mix(colorA: Rgba, colorB: Rgba, weight: Double = 0.5): Rgba {
        val ratio = clamp(weight, 0.0, 1.0)
        return Rgba(
            r = jsRound(colorA.r * (1 - ratio) + colorB.r * ratio).toInt(),
            g = jsRound(colorA.g * (1 - ratio) + colorB.g * ratio).toInt(),
            b = jsRound(colorA.b * (1 - ratio) + colorB.b * ratio).toInt(),
            a = round(colorA.a * (1 - ratio) + colorB.a * ratio, 2),
        )
    }

    fun harmonize(color: Rgba): List<Harmony> {
        val hsl = rgbToHsl(color)
        val defs = listOf(
            Triple("complementary", "互补色", listOf(180)),
            Triple("analogous", "邻近色", listOf(-30, 30)),
            Triple("triadic", "三角配色", listOf(120, 240)),
            Triple("split", "分裂互补", listOf(150, 210)),
            Triple("tetradic", "四角配色", listOf(90, 180, 270)),
        )
        return defs.map { (kind, label, offsets) ->
            Harmony(
                kind = kind,
                label = label,
                colors = offsets.map { offset -> rgbToHex(hslToRgb(Hsl(hsl.h + offset, hsl.s, hsl.l))) },
            )
        }
    }

    fun cssVariables(color: Rgba): String {
        val hsl = rgbToHsl(color)
        return listOf(
            "--color: ${rgbToHex(color)};",
            "--color-rgb: ${color.r}, ${color.g}, ${color.b};",
            "--color-hsl: ${jsNum(hsl.h)} ${jsNum(hsl.s)}% ${jsNum(hsl.l)}%;",
        ).joinToString("\n")
    }
}

// Web 的 900px 断点取窗口宽度。平板侧栏不算进断点，但两张卡仍需各容下对比度行和数字输入框。
internal fun colorToolTwoPanes(tablet: Boolean, windowWidth: Int, available: Float, fontScale: Float): Boolean =
    tablet && windowWidth > 900 && available >= 16f + 2f * (36f + 324f * fontScale.coerceAtLeast(1f))

// ---------- 页面(移植 frontend/src/views/tools/ColorTool.vue) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorToolScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val tablet = LocalDeviceLayout.current.isTablet
    val windowWidth = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    var input by remember { mutableStateOf("#4f8cff") }
    var picker by remember { mutableStateOf("#4f8cff") }
    var showPicker by remember { mutableStateOf(false) }
    val color = remember(input) { ColorToolLogic.parseColor(input) }
    val hex = remember(color) { color?.let { ColorToolLogic.rgbToHex(it.copy(a = 1.0)) }.orEmpty() }

    var showGradientPicker by remember { mutableStateOf(false) }
    val gradientTarget = remember { mutableStateOf("from") }

    val shadowX = remember { mutableStateOf("0") }
    val shadowY = remember { mutableStateOf("8") }
    val shadowBlur = remember { mutableStateOf("24") }
    val shadowAlpha = remember { mutableStateOf("0.18") }
    val gradientFrom = remember { mutableStateOf("#4f8cff") }
    val gradientTo = remember { mutableStateOf("#a855f7") }
    val gradientAngle = remember { mutableStateOf("135") }
    val bezier = remember { mutableStateListOf("0.4", "0", "0.2", "1") }

    fun copy(value: String) {
        if (value.isNotEmpty()) {
            copyToolText(context, value, "已复制", "复制失败，请手动选择")
        }
    }

    EpScaffold(
        title = "颜色与前端设计",
        subtitle = "格式互转 / 对比度 / 配色 / CSS",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/color",
    ) {
        WebToolbar {
            ToolbarLeft {
                EpInput(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.width(220.dp),
                    placeholder = "#4f8cff 或 rgb(79, 140, 255)",
                    minHeight = 32.dp,
                    monospace = true,
                )
                // 颜色选择器按钮(替代原生 input[type=color])
                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.bg2)
                        .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        .padding(3.dp)
                        .epClickable {
                            if (hex.isNotEmpty()) picker = hex
                            showPicker = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 30.dp, height = 20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(parseComposeHexColor(if (hex.isNotEmpty()) hex else picker) ?: Color.Transparent),
                    )
                }
                if (color != null) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(parseComposeHexColor(hex) ?: Color.Transparent)
                            .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                    )
                } else if (input.isNotEmpty()) {
                    Text("无法识别这个颜色", color = palette.danger, fontSize = 12.sp)
                }
            }
            if (tablet) Spacer(Modifier.weight(1f))
            Row(
                modifier = if (tablet) Modifier else Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpButton(
                    text = "复制 HEX",
                    onClick = { copy(hex) },
                    enabled = color != null,
                    small = true,
                )
                EpTabletToolbarActions(
                    title = "颜色与前端设计",
                    webPath = "/tools/color",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        if (color == null) {
            EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(vertical = 40.dp),
            ) {
                Text(
                    text = "输入一个颜色后开始转换",
                    color = palette.text2,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val hsl = remember(color) { ColorToolLogic.rgbToHsl(color) }
            val hsv = remember(color) { ColorToolLogic.rgbToHsv(color) }
            val lab = remember(color) { ColorToolLogic.rgbToLab(color) }
            val readable = remember(color) { ColorToolLogic.readableText(color) }
            val harmonies = remember(color) { ColorToolLogic.harmonize(color) }
            val css = remember(color) { ColorToolLogic.cssVariables(color) }
            val conversions = listOf(
                "HEX" to ColorToolLogic.rgbToHex(color),
                "RGB" to "rgb(${color.r}, ${color.g}, ${color.b})",
                "HSL" to "hsl(${ColorToolLogic.jsNum(hsl.h)}, ${ColorToolLogic.jsNum(hsl.s)}%, ${ColorToolLogic.jsNum(hsl.l)}%)",
                "HSV" to "hsv(${ColorToolLogic.jsNum(hsv.h)}, ${ColorToolLogic.jsNum(hsv.s)}%, ${ColorToolLogic.jsNum(hsv.v)}%)",
                "LAB" to "lab(${ColorToolLogic.jsNum(lab.l)}, ${ColorToolLogic.jsNum(lab.a)}, ${ColorToolLogic.jsNum(lab.b)})",
            )
            val contrastRows = listOf(
                Triple("#ffffff", "白底", ColorToolLogic.contrastRatio(color, ColorToolLogic.WHITE)),
                Triple("#000000", "黑底", ColorToolLogic.contrastRatio(color, ColorToolLogic.BLACK)),
            )

            val sX = (shadowX.value.toDoubleOrNull() ?: 0.0).coerceIn(-64.0, 64.0)
            val sY = (shadowY.value.toDoubleOrNull() ?: 0.0).coerceIn(-64.0, 64.0)
            val sBlur = (shadowBlur.value.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 128.0)
            val sAlpha = (shadowAlpha.value.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 1.0)
            val shadowCss = "box-shadow: ${ColorToolLogic.jsNum(sX)}px ${ColorToolLogic.jsNum(sY)}px " +
                "${ColorToolLogic.jsNum(sBlur)}px rgba(${color.r}, ${color.g}, ${color.b}, ${ColorToolLogic.jsNum(sAlpha)});"

            val gAngle = (gradientAngle.value.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 360.0)
            val gFrom = gradientFrom.value
            val gTo = gradientTo.value
            val gradientCss = "linear-gradient(${ColorToolLogic.jsNum(gAngle)}deg, $gFrom, $gTo)"

            val bValues = bezier.mapIndexed { index, raw ->
                (raw.toDoubleOrNull() ?: 0.0).coerceIn(0.0, if (index % 2 == 0) 1.0 else 2.0)
            }
            val bezierCss = "cubic-bezier(${bValues.joinToString(", ") { String.format(java.util.Locale.US, "%.2f", it) }})"
            val bezierPath = "M10 110 C${ColorToolLogic.jsNum(10 + bValues[0] * 100)} ${ColorToolLogic.jsNum(110 - bValues[1] * 50)} " +
                "${ColorToolLogic.jsNum(10 + bValues[2] * 100)} ${ColorToolLogic.jsNum(110 - bValues[3] * 50)} 110 10"

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = colorToolTwoPanes(tablet, windowWidth, maxWidth.value, fontScale)
                val leftPane: @Composable () -> Unit = {
                    EpCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionLabel("格式转换")
                            conversions.forEach { (label, value) ->
                                ColorRow(label = label, value = value, onCopy = { copy(value) }, labelWidth = 88.dp)
                            }

                            SectionLabel("与黑白的对比度")
                            contrastRows.forEach { (bg, label, ratio) ->
                                val level = ColorToolLogic.wcagReport(ratio)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(parseComposeHexColor(bg) ?: Color.Transparent)
                                            .border(1.dp, palette.border, RoundedCornerShape(4.dp)),
                                    )
                                    Text(
                                        text = label,
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(88.dp),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.bg2)
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = "${ColorToolLogic.jsNum(ratio)} : 1",
                                            color = palette.text,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        WcagBadge("AA", level.aa)
                                        WcagBadge("AAA", level.aaa)
                                        WcagBadge("AA+", level.aaLarge)
                                    }
                                }
                            }
                            Text(
                                text = "该底色上建议用 $readable 文字",
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                            )

                            SectionLabel("配色方案")
                            EpAdaptiveGrid(items = harmonies, minCellWidth = 150.dp, spacing = 10.dp) { harmony ->
                                Column {
                                    Text(
                                        text = harmony.label,
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        harmony.colors.forEach { value ->
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(parseComposeHexColor(value) ?: Color.Transparent)
                                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                                    .epClickable { copy(value) },
                                            )
                                        }
                                    }
                                }
                            }

                            SectionLabel("CSS 变量")
                            Text(
                                text = css,
                                color = palette.text,
                                fontSize = 12.sp,
                                lineHeight = 19.2.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.bg2)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                            EpButton(
                                text = "复制",
                                onClick = { copy(css) },
                                kind = EpButtonKind.Text,
                                small = true,
                            )
                        }
                    }
                }
                val rightPane: @Composable () -> Unit = {
                    EpCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionLabel("阴影")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ToolFieldLabel("水平偏移") {
                                    ToolDecimalInput(
                                        value = shadowX.value,
                                        onValueChange = { shadowX.value = it },
                                        modifier = Modifier.width(94.dp),
                                        min = -64.0,
                                        max = 64.0,
                                        step = 1.0,
                                        digits = 2,
                                    )
                                }
                                ToolFieldLabel("垂直偏移") {
                                    ToolDecimalInput(
                                        value = shadowY.value,
                                        onValueChange = { shadowY.value = it },
                                        modifier = Modifier.width(94.dp),
                                        min = -64.0,
                                        max = 64.0,
                                        step = 1.0,
                                        digits = 2,
                                    )
                                }
                                ToolFieldLabel("模糊") {
                                    ToolDecimalInput(
                                        value = shadowBlur.value,
                                        onValueChange = { shadowBlur.value = it },
                                        modifier = Modifier.width(94.dp),
                                        min = 0.0,
                                        max = 128.0,
                                        step = 1.0,
                                        digits = 2,
                                    )
                                }
                                ToolFieldLabel("透明度") {
                                    ToolDecimalInput(
                                        value = shadowAlpha.value,
                                        onValueChange = { shadowAlpha.value = it },
                                        modifier = Modifier.width(94.dp),
                                        min = 0.0,
                                        max = 1.0,
                                        step = 0.05,
                                        digits = 2,
                                    )
                                }
                            }
                            // 阴影预览(用 Canvas Paint 近似 box-shadow 的 x/y/blur 与颜色透明度)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .drawBehind {
                                        if (sAlpha > 0.0) {
                                            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                                            paint.color = android.graphics.Color.argb(
                                                (sAlpha * 255.0).roundToInt().coerceIn(0, 255),
                                                color.r,
                                                color.g,
                                                color.b,
                                            )
                                            if (sBlur > 0.0) {
                                                paint.maskFilter = BlurMaskFilter(sBlur.dp.toPx() / 2f, BlurMaskFilter.Blur.NORMAL)
                                            }
                                            val radius = 10.dp.toPx()
                                            val left = sX.dp.toPx()
                                            val top = sY.dp.toPx()
                                            drawContext.canvas.nativeCanvas.drawRoundRect(
                                                left,
                                                top,
                                                left + size.width,
                                                top + size.height,
                                                radius,
                                                radius,
                                                paint,
                                            )
                                        }
                                    }
                                    .background(Color.White)
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                            )
                            ColorRow(label = "", value = shadowCss, onCopy = { copy(shadowCss) }, labelWidth = 0.dp)

                            SectionLabel("渐变")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ToolFieldLabel("起点色") {
                                    ColorValueButton(gFrom) {
                                        gradientTarget.value = "from"
                                        showGradientPicker = true
                                    }
                                }
                                ToolFieldLabel("终点色") {
                                    ColorValueButton(gTo) {
                                        gradientTarget.value = "to"
                                        showGradientPicker = true
                                    }
                                }
                                ToolFieldLabel("角度") {
                                    ToolDecimalInput(
                                        value = gradientAngle.value,
                                        onValueChange = { gradientAngle.value = it },
                                        modifier = Modifier.width(94.dp),
                                        min = 0.0,
                                        max = 360.0,
                                        step = 1.0,
                                        digits = 2,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .drawBehind {
                                        val fromColor = parseComposeHexColor(gFrom) ?: Color.Black
                                        val toColor = parseComposeHexColor(gTo) ?: Color.Black
                                        val radians = Math.toRadians(gAngle)
                                        val dir = Offset(sin(radians).toFloat(), -cos(radians).toFloat())
                                        val length = abs(size.width * dir.x) + abs(size.height * dir.y)
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        val start = center - dir * (length / 2f)
                                        val end = center + dir * (length / 2f)
                                        drawRect(
                                            brush = Brush.linearGradient(listOf(fromColor, toColor), start, end),
                                        )
                                    }
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                            )
                            ColorRow(label = "", value = gradientCss, onCopy = { copy(gradientCss) }, labelWidth = 0.dp)

                            SectionLabel("缓动曲线")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("P1 x", "P1 y", "P2 x", "P2 y").forEachIndexed { index, label ->
                                    ToolFieldLabel(label) {
                                        ToolDecimalInput(
                                            value = bezier[index],
                                            onValueChange = { bezier[index] = it },
                                            modifier = Modifier.width(94.dp),
                                            min = 0.0,
                                            max = if (index % 2 == 0) 1.0 else 2.0,
                                            step = 0.05,
                                            digits = 2,
                                        )
                                    }
                                }
                            }
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Canvas(modifier = Modifier.size(120.dp)) {
                                    val s = size.minDimension / 120f
                                    scale(s, s, pivot = Offset.Zero) {
                                        val frame = Path().apply {
                                            moveTo(10f, 110f)
                                            lineTo(10f, 10f)
                                            lineTo(110f, 10f)
                                            lineTo(110f, 110f)
                                        }
                                        drawPath(frame, palette.border, style = Stroke(1.5f))
                                        val curve = Path().apply {
                                            moveTo(10f, 110f)
                                            cubicTo(
                                                10f + bValues[0].toFloat() * 100f,
                                                110f - bValues[1].toFloat() * 50f,
                                                10f + bValues[2].toFloat() * 100f,
                                                110f - bValues[3].toFloat() * 50f,
                                                110f,
                                                10f,
                                            )
                                        }
                                        drawPath(curve, palette.accent, style = Stroke(2.5f))
                                    }
                                }
                            }
                            ColorRow(label = "", value = bezierCss, onCopy = { copy(bezierCss) }, labelWidth = 0.dp)

                            Text(
                                text = "计算结果只在本机生成，不会上传。",
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                }

                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(modifier = Modifier.weight(1f)) { leftPane() }
                        Box(modifier = Modifier.weight(1f)) { rightPane() }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        leftPane()
                        rightPane()
                    }
                }
            }
        }
    }

    if (showPicker) {
        ToolColorPickerDialog(
            title = "选取颜色",
            initialHex = if (hex.isNotEmpty()) hex else picker,
            onDismiss = { showPicker = false },
            onConfirm = { selected ->
                showPicker = false
                picker = selected
                input = selected
            },
        )
    }
    if (showGradientPicker) {
        val initial = if (gradientTarget.value == "from") gradientFrom.value else gradientTo.value
        ToolColorPickerDialog(
            title = if (gradientTarget.value == "from") "起点色" else "终点色",
            initialHex = initial,
            onDismiss = { showGradientPicker = false },
            onConfirm = { selected ->
                showGradientPicker = false
                if (gradientTarget.value == "from") gradientFrom.value = selected else gradientTo.value = selected
            },
        )
    }
}

@Composable
private fun ColorRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    labelWidth: androidx.compose.ui.unit.Dp,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (labelWidth > 0.dp) {
            Text(
                text = label,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(labelWidth),
            )
        }
        Text(
            text = value,
            color = palette.text,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.bg2)
                .padding(horizontal = 8.dp, vertical = 5.dp),
        )
        EpButton(text = "复制", onClick = onCopy, kind = EpButtonKind.Text, small = true)
    }
}

@Composable
private fun WcagBadge(text: String, on: Boolean) {
    val palette = LocalPalette.current
    if (on) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF2EA05A).copy(alpha = 0.16f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(text, color = Color(0xFF2E9A5A), fontSize = 10.5.sp)
        }
    } else {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(text, color = palette.text2, fontSize = 10.5.sp)
        }
    }
}

@Composable
private fun ToolFieldLabel(label: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = palette.text2, fontSize = 12.sp)
        content()
    }
}

@Composable
private fun ColorValueButton(hex: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.bg2)
            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
            .padding(4.dp)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(parseComposeHexColor(hex) ?: Color.Transparent),
        )
    }
}
