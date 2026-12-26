package top.ihomy.app.nativeclient.features.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

/** 日记涂鸦笔盘:1:1 移植 DoodleTray.vue(宽屏在纸旁,窄屏在纸上可收起)。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoodleTray(
    compact: Boolean,
    brush: String?,
    size: Int,
    alpha: Int,
    brushColor: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onBrushChange: (String?) -> Unit,
    onSizeChange: (Int) -> Unit,
    onAlphaChange: (Int) -> Unit,
    onColorChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    var collapsed by remember { mutableStateOf(true) }
    val activeBrushLabel = DIARY_BRUSHES.firstOrNull { it.id == brush }?.label ?: "画 笔"
    val shape = RoundedCornerShape(14.dp)
    val base = if (compact) {
        modifier.fillMaxWidth().widthIn(max = 496.dp)
    } else {
        modifier.width(272.dp)
    }
    Column(
        modifier = base
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
            .padding(
                horizontal = if (compact) 12.dp else 16.dp,
                vertical = if (compact) 0.dp else 14.dp,
            ),
    ) {
        // 标题行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier else Modifier.padding(bottom = 8.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (brush != null) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(diaryHexColor(brushColor))
                        .border(1.dp, palette.text2, CircleShape),
                )
            }
            Text(
                text = if (compact && collapsed && brush != null) activeBrushLabel else "画 笔",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (compact) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .epClickable { collapsed = !collapsed },
                    contentAlignment = Alignment.Center,
                ) {
                    BrushChevron(up = collapsed, color = palette.text2)
                }
            }
        }
        if (compact && !collapsed) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border),
            )
        }
        if (!collapsed || !compact) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                // 笔刷网格 4 列
                val rows = DIARY_BRUSHES.chunked(4)
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    rows.forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            row.forEach { b ->
                                PenItem(
                                    brush = b,
                                    active = brush == b.id,
                                    brushColor = brushColor,
                                    compact = compact,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onBrushChange(if (brush == b.id) null else b.id)
                                        if (compact) collapsed = true
                                    },
                                )
                            }
                            repeat(4 - row.size) {
                                Box(Modifier.weight(1f))
                            }
                        }
                    }
                }

                TraySliderRow(
                    label = "粗细",
                    valueText = "$size",
                    value = size.toFloat(),
                    range = 1f..12f,
                    steps = 10,
                    onValueChange = { onSizeChange(it.toInt().coerceIn(1, 12)) },
                    compact = compact,
                )
                TraySliderRow(
                    label = "透明度",
                    valueText = "$alpha%",
                    value = alpha.toFloat(),
                    range = 10f..100f,
                    steps = 17,
                    onValueChange = { v ->
                        val rounded = (Math.round(v / 5f) * 5).coerceIn(10, 100)
                        onAlphaChange(rounded)
                    },
                    compact = compact,
                )

                // 调色板
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "颜色",
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DIARY_INK_COLORS.forEach { c ->
                            val active = brushColor.equals(c, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(diaryHexColor(c), CircleShape)
                                    .border(
                                        if (active) 2.dp else if (palette.isDark) 2.dp else 2.dp,
                                        if (active) palette.brand else if (palette.isDark) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.8f),
                                        CircleShape,
                                    )
                                    .epClickable { onColorChange(c) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = "↶ 撤销",
                        onClick = onUndo,
                        enabled = canUndo,
                        small = true,
                        modifier = Modifier.weight(1f),
                    )
                    EpButton(
                        text = "↷ 重做",
                        onClick = onRedo,
                        enabled = canRedo,
                        small = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = "选中画笔后在信纸上涂鸦；再次点击画笔或按 Esc 回到写字模式。",
                    color = palette.text2,
                    fontSize = 11.sp,
                    lineHeight = 17.6.sp,
                )
            }
        }
    }
}

@Composable
private fun BrushChevron(up: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (up) {
                moveTo(w * 0.25f, h * 0.62f)
                lineTo(w * 0.5f, h * 0.38f)
                lineTo(w * 0.75f, h * 0.62f)
            } else {
                moveTo(w * 0.25f, h * 0.38f)
                lineTo(w * 0.5f, h * 0.62f)
                lineTo(w * 0.75f, h * 0.38f)
            }
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun TraySliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    compact: Boolean,
) {
    val palette = LocalPalette.current
    if (compact) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Text(
                text = "$label  $valueText",
                color = palette.text2,
                fontSize = 12.sp,
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                steps = steps,
                modifier = Modifier.fillMaxWidth().height(28.dp),
                colors = SliderDefaults.colors(
                    thumbColor = palette.brand,
                    activeTrackColor = palette.brand,
                    inactiveTrackColor = palette.border,
                ),
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.width(38.dp),
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                steps = steps,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = palette.brand,
                    activeTrackColor = palette.brand,
                    inactiveTrackColor = palette.border,
                ),
            )
            Text(
                text = valueText,
                color = palette.text,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun PenItem(
    brush: DiaryBrush,
    active: Boolean,
    brushColor: String,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val contentColor = if (active) palette.text else palette.text2
    val itemModifier = if (compact) {
        modifier.height(44.dp)
    } else {
        modifier
    }
    Row(
        modifier = itemModifier
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.10f) else Color.Transparent, shape)
            .then(if (active) Modifier.border(1.dp, palette.brand, shape) else Modifier)
            .epClickable(onClick = onClick)
            .padding(vertical = if (compact) 2.dp else 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (compact) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BrushGlyph(brush.id, brushColor, contentColor, Modifier.size(14.dp, 28.dp))
                Text(
                    text = brush.label,
                    color = if (active) palette.brand else palette.text2,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BrushGlyph(brush.id, brushColor, contentColor, Modifier.size(26.dp, 52.dp))
                Text(
                    text = brush.label,
                    color = if (active) palette.brand else palette.text2,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

/** 画笔图标:按 DoodleTray.vue 内联 SVG 的路径比例近似绘制(26×52 坐标系)。 */
@Composable
private fun BrushGlyph(id: String, brushColor: String, stroke: Color, modifier: Modifier = Modifier) {
    val fill = diaryHexColor(brushColor)
    Canvas(modifier = modifier) {
        val sx = size.width / 26f
        val sy = size.height / 52f
        fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
        val sw = 1.5f * minOf(sx, sy)
        val thin = 1.1f * minOf(sx, sy)
        when (id) {
            "gel" -> {
                drawRoundRect(
                    color = stroke,
                    topLeft = p(9f, 3f),
                    size = Size(8f * sx, 25f * sy),
                    cornerRadius = CornerRadius(2.5f * sx),
                    style = Stroke(sw),
                )
                drawLine(stroke, p(10.5f, 8f), p(15.5f, 8f), thin)
                val body = Path().apply {
                    moveTo(9f * sx, 28f * sy); lineTo(17f * sx, 28f * sy); lineTo(14.2f * sx, 39f * sy); lineTo(11.8f * sx, 39f * sy); close()
                }
                drawPath(body, stroke, style = Stroke(sw, join = StrokeJoin.Round))
                val tip = Path().apply {
                    moveTo(11.8f * sx, 39f * sy); lineTo(14.2f * sx, 39f * sy); lineTo(13f * sx, 48f * sy); close()
                }
                drawPath(tip, fill)
            }
            "pencil" -> {
                drawRect(stroke, p(9.5f, 3f), Size(7f * sx, 24f * sy), style = Stroke(sw))
                drawLine(stroke, p(11.5f, 9f), p(14.5f, 9f), thin, alpha = 0.5f)
                drawLine(stroke, p(11.5f, 13f), p(14.5f, 13f), thin, alpha = 0.5f)
                val tip = Path().apply {
                    moveTo(9.5f * sx, 27f * sy); lineTo(16.5f * sx, 27f * sy); lineTo(13f * sx, 41f * sy); close()
                }
                drawPath(tip, Color(0xFFE8CE9E))
                drawPath(tip, stroke, style = Stroke(sw, join = StrokeJoin.Round))
                val lead = Path().apply {
                    moveTo(11.9f * sx, 36.5f * sy); lineTo(14.1f * sx, 36.5f * sy); lineTo(13f * sx, 41f * sy); close()
                }
                drawPath(lead, fill)
            }
            "crayon" -> {
                val body = Path().apply {
                    moveTo(8f * sx, 6f * sy); lineTo(18f * sx, 6f * sy); lineTo(18f * sx, 28f * sy)
                    quadraticTo(18f * sx, 31f * sy, 16f * sx, 32f * sy)
                    lineTo(14f * sx, 41f * sy); lineTo(12f * sx, 41f * sy); lineTo(10f * sx, 32f * sy)
                    quadraticTo(8f * sx, 31f * sy, 8f * sx, 28f * sy); close()
                }
                drawPath(body, fill, alpha = 0.75f)
                drawPath(body, stroke, style = Stroke(sw, join = StrokeJoin.Round))
                drawLine(stroke, p(8f, 14f), p(18f, 14f), 1f, alpha = 0.45f)
                drawLine(stroke, p(8f, 18f), p(18f, 18f), 1f, alpha = 0.45f)
            }
            "marker" -> {
                drawRoundRect(stroke, p(9f, 3f), Size(8f * sx, 20f * sy), CornerRadius(2f * sx), style = Stroke(sw))
                drawLine(stroke, p(9f, 9f), p(17f, 9f), thin)
                val body = Path().apply {
                    moveTo(8.5f * sx, 23f * sy); lineTo(17.5f * sx, 23f * sy); lineTo(15.5f * sx, 41f * sy); lineTo(10.5f * sx, 39f * sy); close()
                }
                drawPath(body, fill, alpha = 0.7f)
                drawPath(body, stroke, style = Stroke(sw, join = StrokeJoin.Round))
            }
            "brush" -> {
                drawRoundRect(stroke, p(11.5f, 3f), Size(3f * sx, 19f * sy), CornerRadius(1.5f * sx), style = Stroke(sw))
                drawRect(stroke, p(10.5f, 22f), Size(5f * sx, 5f * sy), style = Stroke(1.3f))
                val body = Path().apply {
                    moveTo(10.5f * sx, 27f * sy)
                    quadraticTo(13.5f * sx, 34f * sy, 11f * sx, 44f * sy)
                    quadraticTo(13f * sx, 50f * sy, 15.5f * sx, 44f * sy)
                    quadraticTo(14.5f * sx, 34f * sy, 15.5f * sx, 27f * sy); close()
                }
                drawPath(body, fill, alpha = 0.85f)
                drawPath(body, stroke, style = Stroke(1.3f, join = StrokeJoin.Round))
            }
            "eraserP" -> {
                drawRoundRect(stroke, p(7f, 12f), Size(12f * sx, 22f * sy), CornerRadius(3f * sx), style = Stroke(sw))
                drawLine(stroke, p(7f, 19f), p(19f, 19f), 1f, alpha = 0.45f)
                drawRect(fill, p(9f, 41f), Size(3f * sx, 3f * sy))
                drawRect(fill, p(14f, 41f), Size(3f * sx, 3f * sy))
                drawRect(fill, p(11.5f, 45f), Size(3f * sx, 3f * sy))
            }
            else -> {
                drawRoundRect(stroke, p(7f, 12f), Size(12f * sx, 22f * sy), CornerRadius(3f * sx), style = Stroke(sw))
                drawLine(stroke, p(7f, 19f), p(19f, 19f), 1f, alpha = 0.45f)
                val wave = Path().apply {
                    moveTo(7f * sx, 45f * sy)
                    quadraticTo(10.5f * sx, 40f * sy, 13.5f * sx, 45f * sy)
                    quadraticTo(16.5f * sx, 50f * sy, 20f * sx, 45f * sy)
                }
                drawPath(wave, stroke, alpha = 0.55f, style = Stroke(1.6f, cap = StrokeCap.Round))
                drawLine(stroke, p(18.5f, 40.5f), p(23.5f, 45.5f), 1.6f, cap = StrokeCap.Round)
                drawLine(stroke, p(23.5f, 40.5f), p(18.5f, 45.5f), 1.6f, cap = StrokeCap.Round)
            }
        }
    }
}
