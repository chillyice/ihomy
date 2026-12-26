package top.ihomy.app.nativeclient.features.health

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import java.time.LocalDate
import java.time.YearMonth

private val WEEKDAYS_MONDAY_FIRST = listOf("一", "二", "三", "四", "五", "六", "日")

/** Web `el-date-picker size="small"` 单日输入框(前缀 Calendar 图标)。 */
@Composable
internal fun HealthDatePickerField(
    value: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "选择日期",
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val shown = value.ifBlank { placeholder }
    val isPlaceholder = value.isBlank()
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(palette.card2)
            .border(1.dp, palette.border, shape)
            .epClickable(enabled = enabled, onClick = onOpen)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HealthElementIconView(
            icon = HealthElementIcon.Calendar,
            tint = if (enabled) palette.text3 else palette.text3.copy(alpha = 0.55f),
            size = 13.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = shown,
            color = if (!enabled || isPlaceholder) palette.text3 else palette.text,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

/** Web `el-date-picker type="daterange" size="small"` 输入框(显示完整起止 ISO 日期)。 */
@Composable
internal fun HealthDateRangePickerField(
    from: String,
    to: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(palette.card2)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onOpen)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HealthElementIconView(
            icon = HealthElementIcon.Calendar,
            tint = palette.text3,
            size = 13.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$from - $to",
            color = palette.text,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Web `el-date-picker type="date"` 的单日选择弹层:点击日期即选中关闭。 */
@Composable
internal fun HealthDatePickerDialog(
    initial: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val initialDate = remember(initial) { parseIsoDate(initial) ?: today }
    var viewMonth by remember(initial) { mutableStateOf(YearMonth.from(initialDate)) }

    CalendarDialogFrame(width = 328.dp, onDismiss = onDismiss) {
        CalendarHeader(
            month = viewMonth,
            showSecond = false,
            onPrev = { viewMonth = viewMonth.minusMonths(1) },
            onNext = { viewMonth = viewMonth.plusMonths(1) },
        )
        SingleMonthTable(
            month = viewMonth,
            selected = initialDate,
            today = today,
            onPick = { date -> onPick(date.toString()) },
        )
    }
}

/**
 * Web `el-date-picker type="daterange"` 的范围选择弹层。
 * 平板并排显示两个月(Element Plus 桌面形态);手机单月分页。第一次点开始,第二次点结束即应用。
 */
@Composable
internal fun HealthDateRangePickerDialog(
    initialFrom: String,
    initialTo: String,
    onDismiss: () -> Unit,
    onApply: (String, String) -> Unit,
) {
    val palette = LocalPalette.current
    val layout = LocalDeviceLayout.current
    val today = remember { LocalDate.now() }
    val initialStart = remember(initialFrom) { parseIsoDate(initialFrom) }
    val initialEnd = remember(initialTo) { parseIsoDate(initialTo) }
    var start by remember(initialFrom, initialTo) { mutableStateOf(initialStart) }
    var end by remember(initialFrom, initialTo) { mutableStateOf(initialEnd) }
    var viewMonth by remember(initialFrom) {
        mutableStateOf(YearMonth.from(initialStart ?: today))
    }
    val dual = layout.isTablet
    val secondMonth = viewMonth.plusMonths(1)

    fun pick(date: LocalDate) {
        val s = start
        if (s == null || end != null) {
            start = date
            end = null
            return
        }
        val from = if (date.isBefore(s)) date else s
        val to = if (date.isBefore(s)) s else date
        onApply(from.toString(), to.toString())
    }

    CalendarDialogFrame(width = if (dual) 596.dp else 328.dp, onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RangeField(
                text = start?.toString() ?: "开始日期",
                active = start != null && end == null,
                modifier = Modifier.weight(1f),
            )
            Text(text = "-", color = palette.text3, fontSize = 13.sp)
            RangeField(
                text = end?.toString() ?: "结束日期",
                active = false,
                modifier = Modifier.weight(1f),
            )
        }
        CalendarHeader(
            month = viewMonth,
            showSecond = dual,
            secondMonth = if (dual) secondMonth else null,
            onPrev = { viewMonth = viewMonth.minusMonths(1) },
            onNext = { viewMonth = viewMonth.plusMonths(1) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (dual) 20.dp else 0.dp),
        ) {
            RangeMonthTable(
                month = viewMonth,
                start = start,
                end = end,
                today = today,
                onPick = { pick(it) },
                modifier = if (dual) Modifier.weight(1f) else Modifier.fillMaxWidth(),
            )
            if (dual) {
                RangeMonthTable(
                    month = secondMonth,
                    start = start,
                    end = end,
                    today = today,
                    onPick = { pick(it) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RangeField(text: String, active: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .background(palette.card2)
            .border(1.dp, if (active) palette.brand else palette.border, shape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            color = if (text == "开始日期" || text == "结束日期") palette.text3 else palette.text,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun CalendarDialogFrame(
    width: Dp,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = width)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .shadow(
                        elevation = 20.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color(0x553A2E22),
                        spotColor = Color(0x553A2E22),
                    )
                    .clip(shape)
                    .background(bg, shape)
                    .border(1.dp, palette.border, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                content = { content() },
            )
        }
    }
}

@Composable
private fun CalendarHeader(
    month: YearMonth,
    showSecond: Boolean = false,
    secondMonth: YearMonth? = null,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonthNavButton(glyph = EpGlyph.ArrowLeft, onClick = onPrev)
        Text(
            text = "${month.year} 年 ${month.monthValue} 月",
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        if (showSecond && secondMonth != null) {
            Text(
                text = "${secondMonth.year} 年 ${secondMonth.monthValue} 月",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
        MonthNavButton(glyph = EpGlyph.ArrowRight, onClick = onNext)
    }
}

@Composable
private fun MonthNavButton(glyph: EpGlyph, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph = glyph, tint = palette.text2, size = 14.dp)
    }
}

@Composable
private fun WeekdayHeader() {
    val palette = LocalPalette.current
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        for (label in WEEKDAYS_MONDAY_FIRST) {
            Text(
                text = label,
                color = palette.text3,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun monthCells(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val start = first.minusDays(lead.toLong())
    return List(42) { offset -> start.plusDays(offset.toLong()) }
}

@Composable
private fun SingleMonthTable(
    month: YearMonth,
    selected: LocalDate?,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        WeekdayHeader()
        val cells = remember(month) { monthCells(month) }
        for (row in 0 until 6) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val date = cells[row * 7 + col]
                    CalendarDayCell(
                        date = date,
                        inCurrentMonth = date.month == month.month,
                        selected = date == selected,
                        rangeStart = false,
                        rangeEnd = false,
                        inRange = false,
                        today = date == today,
                        onClick = { onPick(date) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RangeMonthTable(
    month: YearMonth,
    start: LocalDate?,
    end: LocalDate?,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        WeekdayHeader()
        val cells = remember(month) { monthCells(month) }
        for (row in 0 until 6) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val date = cells[row * 7 + col]
                    val isStart = start != null && date == start
                    val isEnd = end != null && date == end
                    val inRange = start != null && end != null && !date.isBefore(start) && !date.isAfter(end)
                    CalendarDayCell(
                        date = date,
                        inCurrentMonth = date.month == month.month,
                        selected = false,
                        rangeStart = isStart,
                        rangeEnd = isEnd,
                        inRange = inRange,
                        today = date == today,
                        onClick = { onPick(date) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    inCurrentMonth: Boolean,
    selected: Boolean,
    rangeStart: Boolean,
    rangeEnd: Boolean,
    inRange: Boolean,
    today: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val endpoint = selected || rangeStart || rangeEnd
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(34.dp)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bg = when {
            endpoint -> palette.brand
            inRange -> palette.brand.copy(alpha = 0.12f)
            else -> Color.Transparent
        }
        val borderColor = when {
            endpoint -> Color.Transparent
            today -> palette.brand.copy(alpha = 0.65f)
            else -> Color.Transparent
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(shape)
                .background(bg, shape)
                .border(1.dp, borderColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                color = when {
                    endpoint -> palette.brandText
                    !inCurrentMonth -> palette.text3
                    inRange -> palette.text
                    today -> palette.brand
                    else -> palette.text
                },
                fontSize = 12.sp,
                fontWeight = if (endpoint || today) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}
