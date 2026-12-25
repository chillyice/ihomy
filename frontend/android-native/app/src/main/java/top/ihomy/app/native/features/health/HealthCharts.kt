package top.ihomy.app.nativeclient.features.health

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.LocalPalette
import kotlin.math.abs
import kotlin.math.min

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(
    text: String,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Color,
    align: Paint.Align,
) {
    if (text.isEmpty()) return
    val paint = Paint().apply {
        isAntiAlias = true
        textSize = sizePx
        this.color = color.toArgb()
        textAlign = align
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

/**
 * 健康页通用趋势图(对应 Web HealthTrendChart.vue):
 * 柱状 / 折线(+min-max 带) / 入睡时刻散点,Canvas 内按 360×150 viewBox 等比绘制。
 */
@Composable
internal fun HealthTrendChart(
    mode: String,
    values: List<Double?>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    points: List<ChartBand?> = emptyList(),
    scatterValues: List<Double?> = emptyList(),
    average: Double? = null,
    averageLabel: String = "平均",
    pickedIndex: Int? = null,
    formatValue: (Double?, Int) -> String = { v, _ -> v?.toString() ?: "" },
    onPick: ((Int) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val colors = remember(palette.isDark) { healthColors(palette.isDark) }
    val chartValues = remember(mode, values, scatterValues) {
        if (mode == "scatter") scatterValues else values
    }
    val count = chartValues.size
    val probeState = remember(mode, chartValues, labels) { mutableStateOf<Int?>(null) }
    val probeIndex = probeState.value
    val axisTop = remember(mode, values, points, scatterValues) {
        if (mode == "scatter") {
            BED_MAX
        } else {
            chartAxisMax(chartPointValues(mode, values, points, scatterValues), 1f)
        }
    }
    val avgValue = average?.takeIf { it.isFinite() }?.toFloat()

    val readout = if (probeIndex != null && probeIndex in 0 until count) {
        val label = labels.getOrNull(probeIndex).orEmpty()
        val raw = chartValues.getOrNull(probeIndex)
        var text = formatValue(raw, probeIndex)
        if (text.isBlank()) {
            val band = points.getOrNull(probeIndex)
            val bandMin = band?.min
            val bandMax = band?.max
            val hasBand = bandMin != null && bandMax != null && bandMin != bandMax
            text = when {
                hasBand -> "${numberText(bandMin)} – ${numberText(bandMax)}"
                raw != null && raw.isFinite() -> numberText(raw)
                else -> "—"
            }
        }
        if (label.isNotEmpty()) "$label · $text" else text
    } else {
        ""
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = readout,
            color = palette.text2,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().heightIn(min = 17.dp),
        )
        Canvas(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .aspectRatio(CHART_W / CHART_H)
                .pointerInput(mode, chartValues, labels) {
                    awaitEachGesture {
                        if (count <= 0) return@awaitEachGesture
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat()
                        if (width <= 0f) return@awaitEachGesture
                        fun indexAt(px: Float): Int =
                            chartIndexAtX(px / width * CHART_W, count, if (mode == "bar") "bar" else "line")

                        probeState.value = indexAt(down.position.x)
                        var dragged = false
                        var latest = probeState.value
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragged && mode == "bar" && latest != null && latest >= 0) onPick?.invoke(latest)
                                break
                            }
                            if (!dragged && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                latest = indexAt(change.position.x)
                                probeState.value = latest
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val s = size.width / CHART_W
            val grid = if (mode == "scatter") {
                bedtimeTicks().map { (v, label) -> GridLine(chartYAt(v, BED_MAX), label) }
            } else {
                chartGridLines(axisTop)
            }
            val dash33 = PathEffect.dashPathEffect(floatArrayOf(3f * s, 3f * s), 0f)
            val dash43 = PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s), 0f)
            val left = CHART_PAD_L * s
            val right = (CHART_W - CHART_PAD_R) * s

            // 横向网格 + 纵轴刻度
            for (g in grid) {
                val y = g.y * s
                drawLine(
                    color = palette.border,
                    start = Offset(left, y),
                    end = Offset(right, y),
                    strokeWidth = 0.6f * s,
                    pathEffect = dash33,
                )
                drawLabel(
                    text = g.label,
                    x = (CHART_PAD_L - 5f) * s,
                    y = (g.y + 3f) * s,
                    sizePx = 8f * s,
                    color = palette.text2,
                    align = Paint.Align.RIGHT,
                )
            }

            // min-max 区间带
            if (mode != "scatter" && points.isNotEmpty()) {
                for (run in chartBandRuns(points)) {
                    val path = Path()
                    var first = true
                    for (i in run.indices) {
                        val band = points.getOrNull(i) ?: continue
                        val maxV = band.max?.toFloat() ?: continue
                        val x = chartXAt(i, count) * s
                        val y = chartYAt(maxV, axisTop) * s
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    for (i in run.indices.asReversed()) {
                        val band = points.getOrNull(i) ?: continue
                        val minV = band.min?.toFloat() ?: continue
                        path.lineTo(chartXAt(i, count) * s, chartYAt(minV, axisTop) * s)
                    }
                    path.close()
                    drawPath(path, color = colors.band.copy(alpha = 0.16f))
                }
            }

            // 平均线
            if (mode != "scatter" && avgValue != null) {
                val y = chartYAt(avgValue, axisTop) * s
                drawLine(
                    color = palette.text2.copy(alpha = 0.7f),
                    start = Offset(left, y),
                    end = Offset(right, y),
                    strokeWidth = 0.7f * s,
                    pathEffect = dash43,
                )
                drawLabel(
                    text = averageLabel.ifEmpty { "—" },
                    x = (CHART_W - CHART_PAD_R) * s,
                    y = (chartYAt(avgValue, axisTop) - 3f) * s,
                    sizePx = 8f * s,
                    color = palette.text2,
                    align = Paint.Align.RIGHT,
                )
            }

            if (mode == "bar") {
                for (bar in chartBars(values, axisTop)) {
                    val active = bar.i == pickedIndex || bar.i == probeIndex
                    val alpha = if (active) 0.95f else 0.55f
                    drawRoundRect(
                        color = colors.bar.copy(alpha = alpha),
                        topLeft = Offset(bar.x * s, bar.y * s),
                        size = Size(bar.w * s, bar.h * s),
                        cornerRadius = CornerRadius(min(6f, bar.w / 2f) * s, min(6f, bar.w / 2f) * s),
                    )
                }
            } else if (mode != "scatter") {
                for (run in chartLineRuns(values)) {
                    if (run.indices.size > 1) {
                        val path = Path()
                        run.indices.forEachIndexed { idx, i ->
                            val v = values.getOrNull(i)?.toFloat() ?: return@forEachIndexed
                            val x = chartXAt(i, count) * s
                            val y = chartYAt(v, axisTop) * s
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = colors.bar,
                            style = Stroke(
                                width = 1.6f * s,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
                for ((i, raw) in values.withIndex()) {
                    if (raw == null || !raw.isFinite()) continue
                    val center = Offset(
                        chartXAt(i, count) * s,
                        chartYAt(raw.toFloat(), axisTop) * s,
                    )
                    drawCircle(color = colors.bar, radius = 2.2f * s, center = center)
                }
            }

            if (mode == "scatter") {
                for ((i, raw) in scatterValues.withIndex()) {
                    if (raw == null || !raw.isFinite()) continue
                    val probed = i == probeIndex
                    val center = Offset(
                        chartXAt(i, count) * s,
                        chartYAt(raw.toFloat(), BED_MAX) * s,
                    )
                    drawCircle(
                        color = colors.bar.copy(alpha = if (probed) 1f else 0.8f),
                        radius = (if (probed) 4f else 3f) * s,
                        center = center,
                    )
                }
            }

            // 读数指示:竖线 + 高亮点
            if (probeIndex != null && probeIndex in 0 until count) {
                val guideX = (
                    if (mode == "bar") chartSlotCenterX(probeIndex, count)
                    else chartXAt(probeIndex, count)
                    ) * s
                drawLine(
                    color = palette.text2.copy(alpha = 0.6f),
                    start = Offset(guideX, CHART_PAD_T * s),
                    end = Offset(guideX, (CHART_H - CHART_PAD_B) * s),
                    strokeWidth = 0.7f * s,
                )
                if (mode == "line") {
                    val raw = values.getOrNull(probeIndex)
                    if (raw != null && raw.isFinite()) {
                        val center = Offset(
                            chartXAt(probeIndex, count) * s,
                            chartYAt(raw.toFloat(), axisTop) * s,
                        )
                        drawCircle(color = palette.card, radius = 3.4f * s, center = center)
                        drawCircle(
                            color = colors.bar,
                            radius = 3.4f * s,
                            center = center,
                            style = Stroke(width = 1.6f * s),
                        )
                    }
                }
            }

            // 横轴标签
            for (tick in chartXTicks(labels)) {
                drawLabel(
                    text = tick.label,
                    x = tick.x * s,
                    y = (CHART_H - 8f) * s,
                    sizePx = 8f * s,
                    color = palette.text2,
                    align = Paint.Align.CENTER,
                )
            }
        }
    }
}

private fun numberText(value: Double?): String {
    if (value == null || !value.isFinite()) return "—"
    return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}

/**
 * 某一晚的睡眠进度轴(对应 Web HealthSleepNight.vue):
 * 横轴钟点,纵轴四行自下而上「深睡 → 核心睡眠 → 快速眼动 → 清醒」。
 */
@Composable
internal fun HealthSleepLane(
    stages: List<HealthSleepStage>,
    startTime: String?,
    endTime: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val colors = remember(palette.isDark) { healthColors(palette.isDark) }
    val axis = remember(startTime, endTime, stages) { sleepAxis(startTime, endTime, stages) }
    val bars = remember(stages, axis) { sleepLaneBars(stages, axis) }
    val ticks = remember(axis) { sleepAxisTicks(axis) }
    val probeState = remember(startTime, endTime, stages) { mutableStateOf<Long?>(null) }
    val probeMs = probeState.value
    val probeBar = remember(bars, probeMs) { laneStageAt(bars, probeMs) }
    val readout = sleepLaneReadout(probeMs, axis, bars)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = readout,
            color = palette.text2,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().heightIn(min = 17.dp),
        )
        Canvas(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .aspectRatio(LANE_W / LANE_H)
                .pointerInput(axis, bars) {
                    if (axis == null || axis.span <= 0L || bars.isEmpty()) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat()
                        if (width <= 0f) return@awaitEachGesture
                        fun msAt(px: Float): Long? = timeAtX(px / width * LANE_W, axis)

                        probeState.value = msAt(down.position.x)
                        var dragged = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (!dragged && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                probeState.value = msAt(change.position.x)
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val s = size.width / LANE_W
            val bottom = (LANE_PAD_T + 4 * LANE_ROW_H + 3 * LANE_ROW_GAP)
            val dash33 = PathEffect.dashPathEffect(floatArrayOf(3f * s, 3f * s), 0f)

            for (tick in ticks) {
                val x = tick.x * s
                drawLine(
                    color = palette.border,
                    start = Offset(x, LANE_PAD_T * s),
                    end = Offset(x, bottom * s),
                    strokeWidth = 0.6f * s,
                    pathEffect = dash33,
                )
            }

            for ((row, code) in LANE_ROWS.withIndex()) {
                val rowY = LANE_PAD_T + row * (LANE_ROW_H + LANE_ROW_GAP)
                drawLabel(
                    text = stageName(code),
                    x = (LANE_PAD_L - 6f) * s,
                    y = (rowY + LANE_ROW_H / 2f + 3f) * s,
                    sizePx = 8f * s,
                    color = colors.stageColor(code),
                    align = Paint.Align.RIGHT,
                )
            }

            for (bar in bars) {
                val probed = probeBar != null &&
                    probeBar.code == bar.code &&
                    probeBar.from == bar.from &&
                    probeBar.to == bar.to
                drawRoundRect(
                    color = colors.stageColor(bar.code).copy(alpha = if (probed) 1f else 0.85f),
                    topLeft = Offset(bar.x * s, bar.y * s),
                    size = Size(bar.w * s, bar.h * s),
                    cornerRadius = CornerRadius(2f * s, 2f * s),
                )
            }

            if (probeMs != null && axis != null && axis.span > 0L) {
                val ratio = ((probeMs - axis.from).toFloat() / axis.span.toFloat()).coerceIn(0f, 1f)
                val probeX = (LANE_PAD_L + LANE_INNER_W * ratio) * s
                val probeY = (
                    probeBar?.let { it.y + it.h / 2f }
                        ?: (LANE_PAD_T + 2 * (LANE_ROW_H + LANE_ROW_GAP) + LANE_ROW_H / 2f)
                    ) * s
                drawLine(
                    color = palette.text2.copy(alpha = 0.65f),
                    start = Offset(probeX, LANE_PAD_T * s),
                    end = Offset(probeX, bottom * s),
                    strokeWidth = 0.7f * s,
                )
                drawCircle(color = palette.card, radius = 2.6f * s, center = Offset(probeX, probeY))
                drawCircle(
                    color = palette.text2,
                    radius = 2.6f * s,
                    center = Offset(probeX, probeY),
                    style = Stroke(width = 1.2f * s),
                )
            }

            for (tick in ticks) {
                drawLabel(
                    text = tick.label,
                    x = tick.x * s,
                    y = (LANE_H - 8f) * s,
                    sizePx = 8f * s,
                    color = palette.text2,
                    align = Paint.Align.CENTER,
                )
            }
        }
    }
}

/** 睡眠分期横向堆叠条:深睡 → 核心睡眠 → 快速眼动 → 清醒 */
@Composable
internal fun HealthStageStack(
    night: HealthSleepNight,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val colors = remember(palette.isDark) { healthColors(palette.isDark) }
    val parts = remember(night) {
        listOf(
            "DEEP" to (night.deepMin ?: 0),
            "LIGHT" to (night.lightMin ?: 0),
            "REM" to (night.remMin ?: 0),
            "AWAKE" to (night.awakeMin ?: 0),
        ).filter { it.second > 0 }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(colors.track),
    ) {
        for ((code, minutes) in parts) {
            Box(
                modifier = Modifier
                    .weight(minutes.toFloat())
                    .fillMaxHeight()
                    .background(colors.stageColor(code)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepStageLegend(
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val colors = remember(palette.isDark) { healthColors(palette.isDark) }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (stage in SLEEP_STAGES.take(4)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.stageColor(stage.code)),
                )
                Text(text = stage.label, color = palette.text2, fontSize = 12.sp)
            }
        }
    }
}
