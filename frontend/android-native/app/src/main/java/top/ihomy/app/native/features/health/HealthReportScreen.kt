package top.ihomy.app.nativeclient.features.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable

private val SERIES_REPORT_CARDS = setOf(
    "sleep_7d", "steps_7d", "energy_7d", "exercise_7d",
    "distance_7d", "resting_hr_7d", "hrv_7d", "menstrual_7d",
)
private val LINE_SERIES_REPORT_CARDS = setOf("resting_hr_7d", "hrv_7d")
private val POINT_REPORT_CARDS = setOf("hr_day", "spo2_day")
private val WIDE_REPORT_CARDS = setOf("sleep_last", "alerts")

internal data class ReportSection(
    val key: String,
    val cards: List<HealthReportCardData>,
)

internal fun groupReportCards(cards: List<HealthReportCardData>): List<ReportSection> {
    val byGroup = linkedMapOf<String, MutableList<HealthReportCardData>>()
    for (card in cards) {
        val meta = cardMeta(card.id) ?: continue
        byGroup.getOrPut(meta.group) { mutableListOf() }.add(card)
    }
    return CARD_GROUPS.mapNotNull { key ->
        byGroup[key]?.let { ReportSection(key, it) }
    }
}

/** 健康报表(本人看 + 分享快照共用),对应 Web HealthReport.vue */
@Composable
internal fun HealthReportView(
    report: HealthReport,
    readOnly: Boolean = false,
    onDetail: (String, String?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val sections = remember(report.cards) { groupReportCards(report.cards) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "数据截至 ${isoDateText(report.anchorDate)}",
                color = palette.text2,
                fontSize = 12.sp,
            )
            if (readOnly) {
                val shape = RoundedCornerShape(999.dp)
                Text(
                    text = "只读快照",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .border(1.dp, palette.border, shape)
                        .padding(horizontal = 8.dp, vertical = 1.dp),
                )
            }
        }
        sections.forEachIndexed { index, section ->
            if (index > 0) Spacer(Modifier.height(14.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                SectionLabel(text = groupLabel(section.key))
                Spacer(Modifier.height(8.dp))
                ReportSectionGrid(section = section, readOnly = readOnly, onDetail = onDetail)
            }
        }
    }
}

@Composable
private fun ReportSectionGrid(
    section: ReportSection,
    readOnly: Boolean,
    onDetail: (String, String?) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var i = 0
        while (i < section.cards.size) {
            val card = section.cards[i]
            if (card.id in WIDE_REPORT_CARDS) {
                ReportCard(card = card, readOnly = readOnly, onDetail = onDetail)
                i++
            } else {
                val chunk = mutableListOf<HealthReportCardData>()
                while (i < section.cards.size && section.cards[i].id !in WIDE_REPORT_CARDS) {
                    chunk.add(section.cards[i])
                    i++
                }
                EpAdaptiveGrid(
                    items = chunk,
                    minCellWidth = 280.dp,
                    spacing = 12.dp,
                ) { item ->
                    ReportCard(card = item, readOnly = readOnly, onDetail = onDetail)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportCard(
    card: HealthReportCardData,
    readOnly: Boolean,
    onDetail: (String, String?) -> Unit,
) {
    val palette = LocalPalette.current
    val meta = cardMeta(card.id)
    EpCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(text = cardTitle(card.id))
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val sub = reportSubText(card)
                if (sub.isNotEmpty()) {
                    Text(text = sub, color = palette.text2, fontSize = 12.sp)
                }
                val detailTab = meta?.detailTab
                if (!readOnly && detailTab != null) {
                    Text(
                        text = "查看详情",
                        color = palette.primary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable { onDetail(detailTab, meta?.detailMetric) }
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }
        }

        if (!card.hasData) {
            EmptyHint(text = "暂无数据", modifier = Modifier.padding(top = 10.dp, bottom = 10.dp))
        } else {
            when {
                card.id == "sleep_last" -> SleepLastCard(card)
                card.id == "alerts" -> HealthAlertCard(card)
                card.id in SERIES_REPORT_CARDS -> SeriesReportCard(card)
                card.id in POINT_REPORT_CARDS -> PointReportCard(card)
                card.id == "weight_trend" -> WeightTrendCard(card)
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 13.sp,
        modifier = modifier.padding(top = 10.dp, bottom = 10.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroRow(value: String, sub: String) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = value,
            color = palette.text,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (sub.isNotEmpty()) {
            Text(text = sub, color = palette.text2, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SleepLastCard(card: HealthReportCardData) {
    val sleep = card.sleep
    HeroRow(
        value = sleepText(sleep?.totalMin),
        sub = "${clockText(sleep?.startTime)} – ${clockText(sleep?.endTime)}",
    )
    if (card.stages.isNotEmpty()) {
        HealthSleepLane(
            stages = card.stages,
            startTime = sleep?.startTime,
            endTime = sleep?.endTime,
            modifier = Modifier.padding(top = 4.dp),
        )
    } else {
        EmptyHint(text = "这一晚只有总时长，没有分期")
    }
}

@Composable
private fun SeriesReportCard(card: HealthReportCardData) {
    val items = remember(card) { card.seriesItems() }
    val hero = when (card.id) {
        "sleep_7d" -> sleepText(card.total)
        "resting_hr_7d", "hrv_7d" -> withUnit(card.metric, formatMetric(card.metric, card.avg))
        else -> withUnit(card.metric, formatMetric(card.metric, card.total))
    }
    val sub = if (card.id == "sleep_7d") {
        "平均每晚 ${sleepText(card.avg)}"
    } else {
        "日均 ${withUnit(card.metric, formatMetric(card.metric, card.avg))}"
    }
    HeroRow(value = hero, sub = sub)
    HealthTrendChart(
        mode = if (card.id in LINE_SERIES_REPORT_CARDS) "line" else "bar",
        values = items.map { it.value },
        labels = items.map { dayLabel(it.date) },
        average = card.avg,
        averageLabel = "平均",
        formatValue = { v, _ ->
            when {
                v == null -> ""
                card.id == "sleep_7d" -> sleepText(v)
                else -> withUnit(card.metric, formatMetric(card.metric, v))
            }
        },
    )
}

@Composable
private fun PointReportCard(card: HealthReportCardData) {
    val points = card.points
    HeroRow(
        value = withUnit(card.metric, formatMetric(card.metric, card.avg)),
        sub = "${withUnit(card.metric, formatMetric(card.metric, card.min))} – " +
            withUnit(card.metric, formatMetric(card.metric, card.max)),
    )
    HealthTrendChart(
        mode = "line",
        values = points.map { it.value },
        labels = points.map { clockText(it.startTime) },
        points = points.map { ChartBand(it.min, it.max) },
        average = card.avg,
        averageLabel = "平均",
        formatValue = { v, i ->
            val band = card.points.getOrNull(i)
            val minV = band?.min
            val maxV = band?.max
            if (minV != null && maxV != null && minV.isFinite() && maxV.isFinite() && minV != maxV) {
                "${withUnit(card.metric, formatMetric(card.metric, minV))} – " +
                    withUnit(card.metric, formatMetric(card.metric, maxV))
            } else if (v == null) {
                ""
            } else {
                withUnit(card.metric, formatMetric(card.metric, v))
            }
        },
    )
}

@Composable
private fun WeightTrendCard(card: HealthReportCardData) {
    HeroRow(
        value = withUnit(card.metric, formatMetric(card.metric, card.latest)),
        sub = changeText(card),
    )
    HealthTrendChart(
        mode = "line",
        values = card.points.map { it.value },
        labels = card.points.map { dayLabel(it.startTime) },
        formatValue = { v, _ ->
            if (v == null) "" else withUnit(card.metric, formatMetric(card.metric, v))
        },
    )
}

private fun reportSubText(card: HealthReportCardData): String {
    if (!card.date.isNullOrBlank()) return isoDateText(card.date)
    if (!card.from.isNullOrBlank() && !card.to.isNullOrBlank()) {
        return "${dayLabel(card.from)} – ${dayLabel(card.to)}"
    }
    return ""
}

private fun changeText(card: HealthReportCardData): String {
    val change = card.change
    if (change == null || !change.isFinite()) return ""
    val sign = if (change > 0) "+" else ""
    val unit = card.unit.orEmpty()
    return "变化 $sign${formatMetric(card.metric, change)} $unit".trim()
}

@Composable
private fun HealthAlertCard(card: HealthReportCardData) {
    val palette = LocalPalette.current
    val items = remember(card) { card.alertItems() }
    when {
        !card.hasData -> EmptyHint(text = "近 14 天体征数据不足，暂时无法判断")
        card.ok == true -> Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HealthElementIconView(
                icon = HealthElementIcon.CircleCheck,
                tint = palette.green,
                size = 16.dp,
            )
            Text(text = "近 14 天各项指标都在参考区间内", color = palette.text2, fontSize = 13.sp)
        }
        else -> Column(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                AlertRow(item = item, last = index == items.lastIndex)
            }
        }
    }
}

@Composable
private fun AlertRow(item: HealthAlertItem, last: Boolean) {
    val palette = LocalPalette.current
    val unit = metricDef(item.metric)?.unit.orEmpty()
    val reason = if (item.reason == "BASELINE") {
        val baseline = "${formatMetric(item.metric, item.baseline)} $unit".trim()
        "个人基线 $baseline，偏离超过 2σ"
    } else {
        val low = formatMetric(item.metric, item.refLow)
        val high = formatMetric(item.metric, item.refHigh)
        "参考区间 $low–$high $unit"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val warn = item.level == "WARN"
            EpTag(
                text = if (warn) "注意" else "偏离",
                kind = if (warn) EpTagKind.Warning else EpTagKind.Info,
                plain = true,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(text = metricName(item.metric), color = palette.text, fontSize = 13.sp)
                    Text(
                        text = withUnit(item.metric, formatMetric(item.metric, item.value)),
                        color = palette.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = reason,
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (!last) DashedDivider(color = palette.border)
    }
}

@Composable
private fun DashedDivider(color: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
        val dash = 4.dp.toPx()
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), 0f),
        )
    }
}

@Composable
internal fun HealthCheckBox(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .size(16.dp)
            .clip(shape)
            .background(
                if (checked) palette.leaf else Color.Transparent,
            )
            .border(
                width = 1.dp,
                color = when {
                    !enabled -> palette.border.copy(alpha = 0.5f)
                    checked -> palette.leaf
                    else -> palette.border
                },
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            EpGlyphIcon(
                glyph = EpGlyph.Check,
                tint = palette.brandText,
                size = 11.dp,
            )
        }
    }
}

/** 报表卡片自定义弹窗:卡片顺序按目录顺序,本机 + 账号偏好同步保存 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardCustomizeDialog(
    visible: Boolean,
    currentCards: List<String>,
    consentOn: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    if (!visible) return
    val palette = LocalPalette.current
    var draft by remember { mutableStateOf(currentCards) }
    LaunchedEffect(visible) {
        if (visible) draft = currentCards
    }
    val pickable = remember(consentOn) {
        HEALTH_REPORT_CARDS.filter { !it.sensitive || consentOn }
    }
    EpDialog(
        title = "报表卡片",
        onDismiss = onDismiss,
        width = 420.dp,
        footer = {
            EpButton(
                text = "恢复默认",
                onClick = { draft = DEFAULT_CARDS },
                kind = EpButtonKind.Text,
                dialog = true,
            )
            EpButton(text = "取消", onClick = onDismiss, dialog = true)
            EpButton(
                text = "确定",
                onClick = { onSave(sanitizeCards(draft)) },
                kind = EpButtonKind.Primary,
                dialog = true,
                enabled = draft.isNotEmpty(),
            )
        },
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (meta in pickable) {
                val checked = meta.id in draft
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .epClickable {
                            draft = if (checked) {
                                draft - meta.id
                            } else if (draft.size < MAX_CARDS) {
                                draft + meta.id
                            } else {
                                draft
                            }
                        }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HealthCheckBox(checked = checked)
                    Text(text = meta.title, color = palette.text, fontSize = 13.sp)
                }
            }
        }
        if (!consentOn) {
            Text(
                text = "要分享敏感指标，先在「同步设置」里开启「采集生殖健康类指标」",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
            )
        }
    }
}
