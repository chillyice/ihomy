@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.schedule

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.PaintedPaper
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.paintedPaper
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.book.apiMessage
import top.ihomy.app.nativeclient.features.book.showToast
import java.time.LocalDate
import java.time.YearMonth

private const val VIEW_CALENDAR = "calendar"
private const val VIEW_LIST = "list"
private const val FILTER_RECENT = "RECENT"
private const val PREF_NAME = "ihomy_schedule_sources"

private val TYPE_FILTERS = listOf("RECENT", "ANNIVERSARY", "REMINDER", "TASK", "ITEM", "PLAN", "RECORD")

internal fun scheduleInitialFilter(raw: String?): String = raw?.takeIf { it in TYPE_FILTERS } ?: FILTER_RECENT

// 与 Web applyQuery 相同，指定日期和新建优先于清单筛选。首次绘制前即使用目标视图。
internal fun scheduleListFilter(tab: String?, type: String?, date: String?, create: Boolean): String? {
    if (create || isDateString(date)) return null
    return when (tab) {
        "anniversary" -> "ANNIVERSARY"
        "plan" -> scheduleInitialFilter(type)
        else -> null
    }
}

private val SOURCE_OPTIONS = listOf("PLAN_TASK", "LOAN", "FINANCE", "ITEM_EXPIRY", "DEVICE_CALENDAR")
private val READ_ONLY_SOURCES = setOf("LOAN", "FINANCE", "ITEM_EXPIRY", "DEVICE_CALENDAR")
private val VIEW_OPTIONS = listOf(VIEW_CALENDAR to "日历", VIEW_LIST to "清单")
private val WEEKDAYS = listOf("一", "二", "三", "四", "五", "六", "日")
private val WEEKDAYS_LONG = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

// ---------------------------------------------------------------------------
// 数据模型(对齐 /public/calendar、/schedule/events、/schedule/category-events、/schedule/upcoming)
// 只保留本页实际读取的字段;sharedFrom 后端可能是对象也可能是字符串,用 JsonElement 兼容。
// ---------------------------------------------------------------------------

@Serializable
internal data class SchedItem(
    val kind: String = "",
    val id: Long = 0,
    val title: String = "",
    val date: String? = null,
    val time: String? = null,
    val repeat: String? = null,
    val calendar: String? = null,
    val done: Boolean = false,
    val doneToday: Boolean = false,
    val readOnly: Boolean = false,
    val sharedFrom: JsonElement? = null,
    val status: String? = null,
    val planId: Long? = null,
    val planTitle: String? = null,
    val itemKey: String? = null,
    val source: String? = null,
    val period: Int? = null,
    val link: String? = null,
    val createdAt: String? = null,
    val remindDaysBefore: Int? = null,
    val recurring: String? = null,
)

@Serializable
private data class SchedEvents(
    val days: Map<String, List<SchedItem>>? = null,
    val undated: List<SchedItem>? = null,
)

@Serializable
private data class HolidayDto(
    val type: String? = null,
    val name: String? = null,
)

@Serializable
private data class CalendarDayDto(
    val date: String = "",
    val lunarDay: Int? = null,
    val lunarText: String? = null,
    val lunarMonthText: String? = null,
    val term: String? = null,
    val festivals: List<String>? = null,
    val holiday: HolidayDto? = null,
)

@Serializable
private data class CalendarMonth(
    val days: List<CalendarDayDto>? = null,
)

private data class GridCell(
    val date: String,
    val day: Int,
    val inMonth: Boolean,
)

private data class DeleteTarget(
    val kind: String,
    val id: Long,
    val title: String,
)

// ---------------------------------------------------------------------------
// 纯函数:与 web utils/scheduleCalendar.js、scheduleType.js、scheduleList.js、scheduleSource.js 对齐
// ---------------------------------------------------------------------------

private fun typeOfKind(kind: String): String = when (kind) {
    "ANNIVERSARY" -> "ANNIVERSARY"
    "REMINDER" -> "REMINDER"
    "TASK" -> "TASK"
    "PLAN" -> "ITEM"
    "PLAN_TASK" -> "PLAN"
    "RECORD" -> "RECORD"
    else -> "ITEM"
}

private fun typeLabel(type: String): String = when (type) {
    "ANNIVERSARY" -> "纪念日"
    "REMINDER" -> "提醒"
    "TASK" -> "每日任务"
    "ITEM" -> "事项"
    "PLAN" -> "计划"
    "RECORD" -> "记一笔"
    else -> "事项"
}

private fun filterLabel(filter: String): String =
    if (filter == FILTER_RECENT) "近期" else typeLabel(filter)

private fun sourceOf(item: SchedItem): String {
    val raw = item.source
    if (!raw.isNullOrBlank()) return raw
    return if (item.kind in SOURCE_OPTIONS) item.kind else ""
}

private fun isReadOnlySource(item: SchedItem): Boolean = sourceOf(item) in READ_ONLY_SOURCES

private fun sourceLabel(source: String): String = when (source) {
    "PLAN_TASK" -> "计划子任务"
    "LOAN" -> "贷款还款"
    "FINANCE" -> "理财到期"
    "ITEM_EXPIRY" -> "食材到期"
    "DEVICE_CALENDAR" -> "手机日历"
    else -> source
}

private fun jsonString(el: JsonElement?): String? = when (el) {
    is JsonPrimitive -> if (el.isString) el.content else null
    else -> null
}

private fun sharedFromName(el: JsonElement?): String? {
    val raw = when (el) {
        is JsonObject -> jsonString(el["alias"])?.takeIf { it.isNotBlank() } ?: jsonString(el["familyName"])
        is JsonPrimitive -> if (el.isString) el.content else null
        else -> null
    }
    return raw?.takeIf { it.isNotBlank() }
}

private fun kindRank(kind: String): Int = when (kind) {
    "ANNIVERSARY" -> 0
    "REMINDER" -> 1
    "TASK" -> 2
    "PLAN" -> 3
    "PLAN_TASK" -> 4
    "LOAN" -> 5
    "FINANCE" -> 6
    "ITEM_EXPIRY" -> 7
    "RECORD" -> 8
    else -> 9
}

private fun sortEvents(rows: List<SchedItem>): List<SchedItem> = rows.sortedWith { a, b ->
    val at = a.time.orEmpty()
    val bt = b.time.orEmpty()
    if (at != bt) {
        if (at.isEmpty()) 1 else if (bt.isEmpty()) -1 else at.compareTo(bt)
    } else {
        val ra = kindRank(a.kind)
        val rb = kindRank(b.kind)
        if (ra != rb) ra - rb else a.id.compareTo(b.id)
    }
}

private fun matchFilter(kind: String, filter: String): Boolean =
    filter == FILTER_RECENT || filter == "ALL" || typeOfKind(kind) == filter

private fun buildList(
    days: Map<String, List<SchedItem>>,
    filter: String,
): List<Pair<String, List<SchedItem>>> {
    val groups = mutableListOf<Pair<String, List<SchedItem>>>()
    days.keys.sorted().forEach { date ->
        val items = sortEvents(
            days[date].orEmpty()
                .map { if (it.date.isNullOrBlank()) it.copy(date = date) else it }
                .filter { matchFilter(it.kind, filter) },
        )
        if (items.isNotEmpty()) groups.add(date to items)
    }
    return groups
}

private fun filterEventDays(
    days: Map<String, List<SchedItem>>,
    prefs: Map<String, Boolean>,
): Map<String, List<SchedItem>> = days.mapValues { (_, list) ->
    list.filter { prefs[sourceOf(it)] != false }
}

private fun loadSourcePrefs(context: Context): Map<String, Boolean> {
    val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    return SOURCE_OPTIONS.associateWith { prefs.getBoolean(it, true) }
}

private fun saveSourcePrefs(context: Context, value: Map<String, Boolean>) {
    val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    val editor = prefs.edit()
    SOURCE_OPTIONS.forEach { option -> editor.putBoolean(option, value[option] != false) }
    editor.apply()
}

private fun buildMonthGrid(year: Int, month: Int): List<GridCell> {
    val first = LocalDate.of(year, month, 1)
    val offset = first.dayOfWeek.value - 1 // 周一为 0,周日为 6
    val start = first.minusDays(offset.toLong())
    return (0 until 42).map { index ->
        val date = start.plusDays(index.toLong())
        GridCell(
            date = date.toString(),
            day = date.dayOfMonth,
            inMonth = date.year == year && date.monthValue == month,
        )
    }
}

private fun monthRange(year: Int, month: Int): Pair<String, String> {
    val grid = buildMonthGrid(year, month)
    return grid.first().date to grid.last().date
}

private fun monthSpanRange(year: Int, month: Int, span: Int): Pair<String, String> {
    val start = YearMonth.of(year, month)
    val end = start.plusMonths((span.coerceAtLeast(1) - 1).toLong())
    return start.atDay(1).toString() to end.atEndOfMonth().toString()
}

private fun weekdayLong(date: String): String = runCatching {
    val day = LocalDate.parse(date).dayOfWeek.value
    WEEKDAYS_LONG[(day - 1).coerceIn(0, 6)]
}.getOrDefault("")

private fun dayTitle(date: String): String = runCatching {
    val parsed = LocalDate.parse(date)
    val weekday = weekdayLong(date)
    if (weekday.isBlank()) "${parsed.monthValue} 月 ${parsed.dayOfMonth} 日"
    else "${parsed.monthValue} 月 ${parsed.dayOfMonth} 日 $weekday"
}.getOrDefault(date)

private fun monthTitle(year: Int, month: Int): String = "$year 年 $month 月"

private fun upcomingDateLabel(date: String, today: String, tomorrow: String): String = when (date) {
    today -> "今天"
    tomorrow -> "明天"
    else -> if (date.length >= 10) date.substring(5) else date
}

// ---------------------------------------------------------------------------
// Web CSS 颜色/按钮/卡片帮助函数
// ---------------------------------------------------------------------------

private fun brandHover(palette: Palette): Color = when {
    palette.isWarm && palette.isDark -> Color(0xFFD8B47E)
    palette.isWarm -> Color(0xFF7D5238)
    palette.id == ThemePalettes.GUANGCHEN && palette.isDark -> Color(0xFFE0C2AA)
    palette.id == ThemePalettes.GUANGCHEN -> Color(0xFF7A5B40)
    palette.id == ThemePalettes.LIQUID && palette.isDark -> Color(0xFF85B2FF)
    palette.id == ThemePalettes.LIQUID -> Color(0xFF245FD4)
    else -> palette.brand
}

private fun neutralButtonBg(palette: Palette): Color = when {
    palette.isWarm -> palette.line
    palette.isDark -> Color.White.copy(alpha = 0.12f)
    else -> Color(0xFFF3EEE6)
}

private fun neutralButtonFg(palette: Palette): Color = when {
    palette.isWarm -> palette.text
    palette.isDark -> Color(0xFFE8DCC8)
    else -> Color(0xFF5C4C3D)
}

@Composable
private fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        enabled = enabled,
        interactionSource = interaction,
        indication = null,
        onClick = onClick,
    )
}

private fun Modifier.cardBorder(
    readOnly: Boolean,
    color: Color,
    radius: Dp = 10.dp,
    width: Dp = 1.dp,
): Modifier = if (!readOnly) {
    border(width, color, RoundedCornerShape(radius))
} else {
    drawBehind {
        val stroke = width.toPx()
        val inset = stroke / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
            style = Stroke(
                width = stroke,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            ),
        )
    }
}

@Composable
private fun ScheduleCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    paper: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val radius = when {
        palette.isWarm -> 16.dp
        palette.isLiquid -> 18.dp
        else -> 10.dp
    }
    val shape = RoundedCornerShape(radius)
    val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x1A3A2E22)
    val base = modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (palette.isWarm) 4.dp else 2.dp,
            shape = shape,
            ambientColor = shadowColor,
            spotColor = shadowColor,
            clip = false,
        )
        .clip(shape)
    val surface = if (paper && palette.isWarm) {
        base.paintedPaper(PaintedPaper.Card, palette)
    } else {
        base.background(palette.card, shape)
    }
    Column(
        modifier = surface
            .border(1.dp, palette.border, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    plain: Boolean = false,
    small: Boolean = true,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (small) 10.dp else 12.dp)
    val bg = when {
        !enabled -> when {
            palette.isWarm -> palette.line
            palette.isDark -> Color.White.copy(alpha = 0.06f)
            else -> Color(0xFFE4DDD0)
        }
        primary && plain -> palette.brand.copy(alpha = 0.12f)
        primary -> palette.brand
        else -> neutralButtonBg(palette)
    }
    val fg = when {
        !enabled -> when {
            palette.isWarm -> palette.text3
            palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.3f)
            else -> Color(0xFFB0A898)
        }
        primary && plain -> palette.brand
        primary -> palette.brandText
        else -> neutralButtonFg(palette)
    }
    val base = modifier
        .height(if (small) 28.dp else 34.dp)
        .clip(shape)
        .background(bg, shape)
    val bordered = if (primary && plain && enabled) {
        base.border(1.dp, palette.brand.copy(alpha = 0.35f), shape)
    } else {
        base
    }
    Row(
        modifier = bordered
            .tap(enabled = enabled) { onClick() }
            .padding(horizontal = if (small) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = if (small) 12.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SmallIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(shape)
            .background(neutralButtonBg(palette), shape)
            .tap(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun RowActionIcon(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(width = 26.dp, height = 28.dp)
            .clip(RoundedCornerShape(8.dp))
            .tap(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// 页面工具栏
// ---------------------------------------------------------------------------

@Composable
private fun ViewRadioGroup(
    view: String,
    onViewChange: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape),
    ) {
        VIEW_OPTIONS.forEachIndexed { index, (value, label) ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(palette.border),
                )
            }
            val selected = view == value
            Box(
                modifier = Modifier
                    .height(26.dp)
                    .background(if (selected) palette.leafWash else Color.Transparent)
                    .tap { onViewChange(value) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) palette.leafInk else palette.text2,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FilterDropdown(
    value: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box {
        Row(
            modifier = Modifier
                .width(132.dp)
                .height(28.dp)
                .clip(shape)
                .background(palette.card, shape)
                .border(1.dp, palette.border, shape)
                .tap { open = true }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = filterLabel(value),
                color = palette.text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            EpGlyphIcon(EpGlyph.ArrowDown, palette.text2, size = 12.dp)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(132.dp),
        ) {
            TYPE_FILTERS.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = filterLabel(option),
                            color = if (option == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (option == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSelect(option)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.16f)
            lineTo(w * 0.88f, h * 0.16f)
            lineTo(w * 0.58f, h * 0.52f)
            lineTo(w * 0.58f, h * 0.86f)
            lineTo(w * 0.42f, h * 0.76f)
            lineTo(w * 0.42f, h * 0.52f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun WebCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .size(14.dp)
            .clip(shape)
            .background(if (checked) palette.brand else Color.Transparent, shape)
            .border(1.dp, if (checked) palette.brand else palette.border, shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            EpGlyphIcon(EpGlyph.Check, palette.brandText, size = 10.dp)
        }
    }
}

@Composable
private fun SourceFilterButton(
    prefs: Map<String, Boolean>,
    onToggle: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        SmallIconButton(onClick = { open = true }) {
            FilterGlyph(palette.text2)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(200.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                SectionLabel("显示来源")
                Spacer(Modifier.height(4.dp))
                SOURCE_OPTIONS.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .tap { onToggle(option) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WebCheckbox(
                            checked = prefs[option] != false,
                            onCheckedChange = { onToggle(option) },
                        )
                        Text(
                            text = sourceLabel(option),
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarLeftControls(
    view: String,
    filter: String,
    onViewChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
) {
    ToolbarLeft {
        ViewRadioGroup(view = view, onViewChange = onViewChange)
        if (view == VIEW_LIST) {
            FilterDropdown(value = filter, onSelect = onFilterChange)
        }
    }
}

@Composable
private fun ToolbarRightControls(
    loggedIn: Boolean,
    loading: Boolean,
    selectedDate: String,
    sourcePrefs: Map<String, Boolean>,
    tabletExtras: Boolean,
    onToggleSource: (String) -> Unit,
    onRefresh: () -> Unit,
    onQuickRecord: () -> Unit,
    onCreate: () -> Unit,
    onOpenTasks: () -> Unit,
) {
    val palette = LocalPalette.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = palette.brand,
                    strokeWidth = 1.8.dp,
                )
            }
        }
        if (loggedIn) {
            SourceFilterButton(prefs = sourcePrefs, onToggle = onToggleSource)
        }
        if (loggedIn) {
            WebButton(
                text = "记一笔",
                onClick = onQuickRecord,
                small = false,
            )
        }
        if (loggedIn) {
            WebButton(
                text = "新增日程",
                onClick = onCreate,
                primary = true,
                small = false,
            )
        }
        if (tabletExtras) {
            WebButton(text = "任务", onClick = onOpenTasks, small = true)
            SmallIconButton(onClick = onRefresh) {
                EpGlyphIcon(EpGlyph.Refresh, palette.text2, size = 14.dp)
            }
        }
    }
}

@Composable
private fun ScheduleToolbar(
    view: String,
    filter: String,
    loggedIn: Boolean,
    loading: Boolean,
    phone: Boolean,
    selectedDate: String,
    sourcePrefs: Map<String, Boolean>,
    onViewChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleSource: (String) -> Unit,
    onRefresh: () -> Unit,
    onQuickRecord: () -> Unit,
    onCreate: () -> Unit,
    onOpenTasks: () -> Unit,
) {
    WebToolbar {
        if (phone) {
            // 与移动端 Web 一致，视图和类别在首行，操作组另起一行靠右。
            ToolbarLeftControls(view, filter, onViewChange, onFilterChange)
            if (loggedIn || loading) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    ToolbarRightControls(
                        loggedIn = loggedIn,
                        loading = loading,
                        selectedDate = selectedDate,
                        sourcePrefs = sourcePrefs,
                        tabletExtras = false,
                        onToggleSource = onToggleSource,
                        onRefresh = onRefresh,
                        onQuickRecord = onQuickRecord,
                        onCreate = onCreate,
                        onOpenTasks = onOpenTasks,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ToolbarLeftControls(
                        view = view,
                        filter = filter,
                        onViewChange = onViewChange,
                        onFilterChange = onFilterChange,
                    )
                }
                ToolbarRightControls(
                    loggedIn = loggedIn,
                    loading = loading,
                    selectedDate = selectedDate,
                    sourcePrefs = sourcePrefs,
                    tabletExtras = true,
                    onToggleSource = onToggleSource,
                    onRefresh = onRefresh,
                    onQuickRecord = onQuickRecord,
                    onCreate = onCreate,
                    onOpenTasks = onOpenTasks,
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(onHome: (() -> Unit)?) {
    val palette = LocalPalette.current
    val home = onHome
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(palette.border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .then(if (home != null) Modifier.tap { home() } else Modifier)
                .padding(vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EpGlyphIcon(EpGlyph.HomeFilled, palette.text2, size = 14.dp)
            Text("首页", color = palette.text2, fontSize = 13.sp)
        }
        Text("/", color = palette.text3, fontSize = 13.sp)
        Text(
            text = "日程提醒",
            color = palette.leafInk,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun InlineMessage(
    text: String,
    onRetry: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            color = palette.danger,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onRetry != null) {
            Text(
                text = "重试",
                color = palette.brand,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .tap { onRetry() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 近期日程条
// ---------------------------------------------------------------------------

@Composable
private fun UpcomingBar(
    items: List<SchedItem>,
    today: String,
    tomorrow: String,
    onPick: (SchedItem) -> Unit,
) {
    if (items.isEmpty()) return
    val palette = LocalPalette.current
    val chipShape = RoundedCornerShape(999.dp)
    ScheduleCard(
        modifier = Modifier.padding(bottom = 12.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        paper = true,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = null,
                    tint = palette.brand,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "近期日程提醒",
                    color = palette.text2,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
            items.forEach { item ->
                val date = item.date.orEmpty()
                Row(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(Color.Transparent, chipShape)
                        .border(1.dp, palette.border, chipShape)
                        .tap { onPick(item) }
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = upcomingDateLabel(date, today, tomorrow),
                        color = brandHover(palette),
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = item.time?.takeIf { it.isNotBlank() } ?: "全天",
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = item.title,
                        color = palette.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 月历
// ---------------------------------------------------------------------------

@Composable
private fun CalendarCard(
    grid: List<GridCell>,
    calendarDays: Map<String, CalendarDayDto>,
    events: Map<String, List<SchedItem>>,
    year: Int,
    month: Int,
    selectedDate: String,
    today: String,
    compact: Boolean,
    onSelectDate: (String) -> Unit,
    onChangeMonth: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    ScheduleCard(
        padding = PaddingValues(
            horizontal = if (compact) 10.dp else 18.dp,
            vertical = if (compact) 12.dp else 16.dp,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CalArrow(onClick = { onChangeMonth(-1) }) {
                    EpGlyphIcon(EpGlyph.ArrowLeft, palette.text2, size = 14.dp)
                }
                Text(
                    text = monthTitle(year, month),
                    color = palette.text,
                    fontSize = if (compact) 15.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = if (compact) 0.dp else 110.dp),
                )
                CalArrow(onClick = { onChangeMonth(1) }) {
                    EpGlyphIcon(EpGlyph.ArrowRight, palette.text2, size = 14.dp)
                }
            }
            WebButton(text = "今天", onClick = { onSelectDate(today) }, small = true)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WEEKDAYS.forEach { label ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = palette.text2,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        grid.chunked(7).forEachIndexed { rowIndex, rowCells ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rowCells.forEach { cell ->
                    CalendarCell(
                        cell = cell,
                        info = calendarDays[cell.date],
                        hasSchedule = events[cell.date].orEmpty().isNotEmpty(),
                        selected = cell.date == selectedDate,
                        isToday = cell.date == today,
                        compact = compact,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectDate(cell.date) },
                    )
                }
            }
            if (rowIndex < 5) Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CalArrow(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .background(Color.Transparent, shape)
            .border(1.dp, palette.border, shape)
            .tap { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun CalendarCell(
    cell: GridCell,
    info: CalendarDayDto?,
    hasSchedule: Boolean,
    selected: Boolean,
    isToday: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val lunar = when {
        info == null -> ""
        info.lunarDay == 1 -> info.lunarMonthText.orEmpty()
        else -> info.lunarText.orEmpty()
    }
    val hasFestival = info != null && (!info.festivals.isNullOrEmpty() || !info.term.isNullOrBlank())
    val dots = buildList {
        if (hasSchedule) add(palette.brand)
        if (hasFestival) add(palette.accent)
    }
    val holiday = info?.holiday
    Box(
        modifier = modifier
            .heightIn(min = if (compact) 48.dp else 62.dp)
            .clip(shape)
            .background(if (selected) palette.leafWash else Color.Transparent, shape)
            .then(if (selected) Modifier.border(1.dp, palette.leaf, shape) else Modifier)
            .alpha(if (cell.inMonth) 1f else 0.4f)
            .tap { onClick() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (compact) 1.dp else 2.dp,
                    end = if (compact) 1.dp else 2.dp,
                    top = if (compact) 4.dp else 6.dp,
                    bottom = if (compact) 2.dp else 4.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Box(
                modifier = if (isToday) {
                    Modifier
                        .drawBehind {
                            val y = size.height - 0.5.dp.toPx()
                            drawLine(
                                color = palette.leaf,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                        .padding(bottom = 2.dp)
                } else {
                    Modifier
                },
            ) {
                Text(
                    text = cell.day.toString(),
                    color = if (isToday) palette.leafInk else palette.text,
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    maxLines = 1,
                )
            }
            if (!compact && lunar.isNotBlank()) {
                Text(
                    text = lunar,
                    color = palette.text2,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (dots.isNotEmpty()) {
                Row(
                    modifier = Modifier.height(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dots.forEachIndexed { index, color ->
                        if (index == 0 || !compact) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(color),
                            )
                        }
                    }
                }
            }
        }
        if (holiday != null) {
            val isRest = holiday.type == "HOLIDAY"
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (isRest) Color(0xFFA8483A).copy(alpha = 0.14f)
                        else Color(0xFF1F3A5F).copy(alpha = 0.12f),
                    )
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isRest) "休" else "班",
                    color = if (isRest) palette.accent else palette.text2,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 单行 / 徽标
// ---------------------------------------------------------------------------

@Composable
private fun SchedBadge(text: String, kind: String) {
    val palette = LocalPalette.current
    val colors: Pair<Color, Color> = when (kind) {
        "anniversary" -> Color(0xFFE6A23C).copy(alpha = 0.16f) to
            if (palette.isDark) Color(0xFFE8C06A) else palette.warning
        "task" -> palette.accent.copy(alpha = 0.12f) to palette.accent
        "plan" -> Color(0xFF1F3A5F).copy(alpha = 0.08f) to palette.text2
        "loan" -> Color(0xFF1F6B4A).copy(alpha = 0.14f) to
            if (palette.isDark) Color(0xFF6FC79C) else Color(0xFF2C7A58)
        "finance" -> Color(0xFF6C4C9E).copy(alpha = 0.14f) to
            if (palette.isDark) Color(0xFFB79AE0) else Color(0xFF6B4C9E)
        "item_expiry" -> Color(0xFF7A8A28).copy(alpha = 0.16f) to
            if (palette.isDark) Color(0xFFB3C45C) else Color(0xFF6D7C1F)
        "record" -> Color(0xFF4078A0).copy(alpha = 0.14f) to
            if (palette.isDark) Color(0xFF8CC0E0) else Color(0xFF3D7EA6)
        "festival" -> Color(0xFFE6A23C).copy(alpha = 0.16f) to palette.warning
        "workday" -> Color(0xFF1F3A5F).copy(alpha = 0.08f) to palette.text2
        else -> palette.brand.copy(alpha = 0.16f) to brandHover(palette)
    }
    Box(
        modifier = Modifier
            .height(18.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(colors.first)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.second,
            fontSize = 11.sp,
            lineHeight = 18.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

internal fun isSourceReadOnly(item: SchedItem): Boolean =
    isReadOnlySource(item) || item.readOnly || (item.sharedFrom != null && item.sharedFrom !is JsonNull)

private fun scheduleHint(item: SchedItem, sharedName: String?): String {
    if (!sharedName.isNullOrBlank()) return "来自 $sharedName"
    if (item.kind == "ANNIVERSARY" && (item.remindDaysBefore ?: 0) > 0) {
        return "提前 ${item.remindDaysBefore} 天提醒"
    }
    if (isSourceReadOnly(item) && item.kind == "LOAN" && (item.period ?: 0) > 0) {
        return "第 ${item.period} 期"
    }
    val calendar = item.calendar
    val repeat = item.repeat
    if (!repeat.isNullOrBlank()) {
        if (calendar == "lunar" && repeat == "MONTHLY") return "农历每月"
        if (calendar == "lunar" && repeat == "YEARLY") return "农历每年"
        return when (repeat) {
            "DAILY" -> "每天"
            "WEEKLY" -> "每周"
            "MONTHLY" -> "每月"
            "YEARLY" -> "每年"
            else -> ""
        }
    }
    if (item.recurring == "MONTHLY") {
        return if (calendar == "lunar") "农历每月" else "每月"
    }
    return ""
}

@Composable
private fun ScheduleRowView(
    item: SchedItem,
    canEdit: Boolean,
    busy: Boolean,
    narrow: Boolean,
    highlighted: Boolean = false,
    requester: BringIntoViewRequester? = null,
    onOpen: (SchedItem) -> Unit,
    onEdit: (SchedItem) -> Unit,
    onDelete: (SchedItem) -> Unit,
    onToggle: (SchedItem) -> Unit,
) {
    val palette = LocalPalette.current
    val readOnlySource = isReadOnlySource(item)
    val readOnly = isSourceReadOnly(item)
    val type = typeOfKind(item.kind)
    val badgeText = if (readOnlySource) sourceLabel(sourceOf(item)) else typeLabel(type)
    val badgeKind = if (readOnlySource) sourceOf(item).lowercase() else type.lowercase()
    val sharedName = sharedFromName(item.sharedFrom)
    val hint = scheduleHint(item, sharedName)
    val done = item.done && item.kind in setOf("TASK", "REMINDER", "PLAN_TASK")
    val doneTag = if (!done) "" else if (item.kind == "TASK" && item.doneToday) "今日已完成" else "已完成"
    val checkable = canEdit && !readOnly && item.kind in setOf("REMINDER", "TASK", "PLAN_TASK")
    val editable = canEdit && !readOnly && item.kind in setOf("REMINDER", "TASK", "ANNIVERSARY", "PLAN")
    val deletable = canEdit && !readOnly && item.kind != "PLAN_TASK" &&
        item.kind in setOf("ANNIVERSARY", "REMINDER", "TASK", "PLAN", "RECORD")
    val shape = RoundedCornerShape(10.dp)

    val hasActions = checkable || editable || deletable
    var menuOpen by remember(item, hasActions) { mutableStateOf(false) }
    val actionWidth = 82.dp
    val widthPx = with(LocalDensity.current) { actionWidth.toPx() }
    var offset by remember(item, widthPx, hasActions) { mutableFloatStateOf(0f) }
    val toggleLabel = if (done) "取消完成" else "标记完成"
    val gestures = if (!hasActions || busy) Modifier else Modifier.pointerInput(item, widthPx) {
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, distance ->
                change.consume()
                offset = (offset + distance).coerceIn(
                    if (deletable) -widthPx else 0f,
                    if (checkable) widthPx else 0f,
                )
            },
            onDragEnd = {
                offset = when {
                    offset >= widthPx / 2 -> widthPx
                    offset <= -widthPx / 2 -> -widthPx
                    else -> 0f
                }
            },
            onDragCancel = { offset = 0f },
        )
    }

    val rowModifier = Modifier
        .fillMaxWidth()
        .offset { IntOffset(offset.roundToInt(), 0) }
        .then(gestures)
        .clip(shape)
        .background(
            if (highlighted) palette.brand.copy(alpha = if (palette.isDark) 0.16f else 0.08f) else palette.card,
            shape,
        )
        .then(
            if (highlighted) {
                Modifier.border(1.5.dp, palette.brand, shape)
            } else {
                Modifier.cardBorder(readOnly, palette.border, 10.dp)
            },
        )
        .then(if (done) Modifier.alpha(0.6f) else Modifier)
        .combinedClickable(
            onLongClickLabel = "更多操作",
            onLongClick = if (hasActions && !busy) {
                { offset = 0f; menuOpen = true }
            } else null,
            onClick = {
                if (offset != 0f) offset = 0f else onOpen(item)
            },
        )
        .padding(horizontal = 12.dp, vertical = 9.dp)

    val actions: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (checkable) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .semantics(mergeDescendants = true) { contentDescription = toggleLabel }
                        .tap(enabled = !busy) { onToggle(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    WebCheckbox(
                        checked = done,
                        onCheckedChange = { onToggle(item) },
                        enabled = !busy,
                    )
                }
            }
            if (editable) {
                RowActionIcon(
                    onClick = { onEdit(item) },
                    enabled = !busy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "编辑",
                        tint = palette.text2,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (deletable) {
                RowActionIcon(
                    onClick = { onDelete(item) },
                    enabled = !busy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "删除",
                        tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (hasActions) {
                Box {
                    RowActionIcon(
                        onClick = { menuOpen = true },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "更多操作" },
                    ) { Text("⋯", color = palette.text, fontSize = 17.sp) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (checkable) DropdownMenuItem(
                            text = { Text(toggleLabel, color = palette.text) },
                            enabled = !busy,
                            onClick = { menuOpen = false; onToggle(item) },
                        )
                        if (editable) DropdownMenuItem(
                            text = { Text("编辑", color = palette.text) },
                            enabled = !busy,
                            onClick = { menuOpen = false; onEdit(item) },
                        )
                        if (deletable) DropdownMenuItem(
                            text = { Text("删除", color = palette.danger) },
                            enabled = !busy,
                            onClick = { menuOpen = false; onDelete(item) },
                        )
                    }
                }
            }
        }
    }

    Box(
        Modifier.fillMaxWidth()
            .then(if (requester != null) Modifier.bringIntoViewRequester(requester) else Modifier)
            .clip(shape),
    ) {
        // 滑动仅展开操作。删除仍经过页面的二次确认，收起后不保留隐藏的可点击控件。
        if (hasActions && offset != 0f) {
            val showToggle = offset > 0
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.align(if (showToggle) Alignment.CenterStart else Alignment.CenterEnd)
                        .fillMaxHeight().width(actionWidth)
                        .background(if (showToggle) palette.green else palette.danger)
                        .tap(enabled = !busy) {
                            offset = 0f
                            if (showToggle && checkable) onToggle(item) else if (!showToggle && deletable) onDelete(item)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (showToggle) toggleLabel else "删除", color = Color.White, fontSize = 13.sp)
                }
            }
        }

        if (narrow) {
            Column(
                modifier = rowModifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SchedBadge(badgeText, badgeKind)
                    Text(
                        text = item.time?.takeIf { it.isNotBlank() } ?: "全天",
                        color = brandHover(palette),
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                    Text(
                        text = item.title,
                        color = palette.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f),
                    )
                    if (hint.isNotBlank()) {
                        Text(
                            text = hint,
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 84.dp),
                        )
                    }
                }
                if (hasActions || doneTag.isNotBlank()) Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (doneTag.isNotBlank()) {
                        Text(
                            text = doneTag,
                            color = brandHover(palette),
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    actions()
                }
            }
        } else {
            Row(
                modifier = rowModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SchedBadge(badgeText, badgeKind)
                Text(
                    text = item.time?.takeIf { it.isNotBlank() } ?: "全天",
                    color = brandHover(palette),
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 40.dp),
                )
                Text(
                    text = item.title,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                )
                if (hint.isNotBlank()) {
                    Text(
                        text = hint,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (doneTag.isNotBlank()) {
                    Text(
                        text = doneTag,
                        color = brandHover(palette),
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                actions()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 当日详情
// ---------------------------------------------------------------------------

private data class DayNote(
    val label: String,
    val title: String,
    val kind: String,
)

private fun buildDayNotes(info: CalendarDayDto?): List<DayNote> {
    if (info == null) return emptyList()
    val rows = mutableListOf<DayNote>()
    val seen = mutableSetOf<String>()
    fun push(label: String, rawTitle: String?, workday: Boolean) {
        val name = rawTitle.orEmpty()
        if (name.isBlank() || !seen.add(name)) return
        rows.add(DayNote(label = label, title = name, kind = if (workday) "workday" else "festival"))
    }
    info.festivals.orEmpty().forEach { name -> push("节日", name, false) }
    push("节气", info.term, false)
    val holiday = info.holiday
    if (holiday != null) {
        val rest = holiday.type == "HOLIDAY"
        push(if (rest) "节日" else "上班", holiday.name, !rest)
    }
    return rows
}

@Composable
private fun DayPanel(
    modifier: Modifier = Modifier,
    date: String,
    info: CalendarDayDto?,
    items: List<SchedItem>,
    loggedIn: Boolean,
    busy: Boolean,
    narrow: Boolean,
    onOpen: (SchedItem) -> Unit,
    onEdit: (SchedItem) -> Unit,
    onDelete: (SchedItem) -> Unit,
    onToggle: (SchedItem) -> Unit,
    onLogin: () -> Unit,
) {
    val palette = LocalPalette.current
    val notes = buildDayNotes(info)
    val lunarText = if (info != null) {
        "农历" + info.lunarMonthText.orEmpty() + info.lunarText.orEmpty()
    } else {
        ""
    }
    ScheduleCard(
        modifier = modifier,
        padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = dayTitle(date),
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (lunarText.isNotBlank()) {
                Text(
                    text = lunarText,
                    color = palette.text2,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (!loggedIn) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "登录后即可查看和安排家庭日程",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                WebButton(
                    text = "去登录",
                    onClick = onLogin,
                    primary = true,
                    plain = true,
                    small = true,
                )
            }
        }
        if (items.isNotEmpty() || notes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    ScheduleRowView(
                        item = item,
                        canEdit = loggedIn,
                        busy = busy,
                        narrow = narrow,
                        onOpen = onOpen,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onToggle = onToggle,
                    )
                }
                notes.forEach { note ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.card)
                            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SchedBadge(note.label, note.kind)
                        Text(
                            text = note.title,
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else if (loggedIn) {
            Text(
                text = "这一天还没有安排",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 8.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 清单
// ---------------------------------------------------------------------------

@Composable
private fun ListSection(
    groups: List<Pair<String, List<SchedItem>>>,
    canEdit: Boolean,
    busy: Boolean,
    narrow: Boolean,
    focusId: Long? = null,
    onOpen: (SchedItem) -> Unit,
    onEdit: (SchedItem) -> Unit,
    onDelete: (SchedItem) -> Unit,
    onToggle: (SchedItem) -> Unit,
) {
    val palette = LocalPalette.current
    val focusRequester = remember(focusId) {
        if (focusId != null && focusId > 0L) BringIntoViewRequester() else null
    }
    LaunchedEffect(focusId, groups) {
        val requester = focusRequester ?: return@LaunchedEffect
        if (focusId == null || groups.isEmpty()) return@LaunchedEffect
        delay(200)
        try {
            requester.bringIntoView()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        delay(300)
        try {
            requester.bringIntoView()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (groups.isEmpty()) {
            ScheduleCard(padding = PaddingValues(28.dp)) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "这段时间还没有日程",
                        color = palette.text2,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            groups.forEach { (date, items) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                val h = size.height
                                drawRect(
                                    color = palette.accent,
                                    topLeft = Offset.Zero,
                                    size = Size(3.dp.toPx(), h),
                                )
                            }
                            .padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = dayTitle(date),
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            text = items.size.toString(),
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { item ->
                            val isFocus = focusId != null && item.kind == "PLAN" && item.id == focusId
                            ScheduleRowView(
                                item = item,
                                canEdit = canEdit,
                                busy = busy,
                                narrow = narrow,
                                highlighted = isFocus,
                                requester = if (isFocus) focusRequester else null,
                                onOpen = onOpen,
                                onEdit = onEdit,
                                onDelete = onDelete,
                                onToggle = onToggle,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 待安排
// ---------------------------------------------------------------------------

@Composable
private fun UndatedCard(
    items: List<SchedItem>,
    modifier: Modifier = Modifier,
    busy: Boolean,
    narrow: Boolean,
    onToggle: (SchedItem) -> Unit,
    onArrange: (SchedItem) -> Unit,
    onOpenPlan: (SchedItem) -> Unit,
    onDelete: (SchedItem) -> Unit,
) {
    if (items.isEmpty()) return
    val palette = LocalPalette.current
    ScheduleCard(
        modifier = modifier,
        padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SectionLabel("待安排（${items.size}）")
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { item ->
                val shape = RoundedCornerShape(10.dp)
                val done = item.done
                val meta = if (item.kind == "PLAN_TASK") {
                    "属于「${item.planTitle.orEmpty()}」"
                } else {
                    "创建于 ${item.createdAt?.takeIf { it.isNotBlank() } ?: "—"}"
                }
                val actions: @Composable () -> Unit = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (item.kind != "PLAN_TASK") {
                            WebButton(
                                text = "安排日期",
                                onClick = { onArrange(item) },
                                primary = true,
                                plain = true,
                                small = true,
                            )
                            RowActionIcon(
                                onClick = { onArrange(item) },
                                enabled = !busy,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "编辑",
                                    tint = palette.text2,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        } else {
                            RowActionIcon(
                                onClick = { onOpenPlan(item) },
                                enabled = !busy,
                            ) {
                                EpGlyphIcon(EpGlyph.List, palette.text2, size = 15.dp)
                            }
                        }
                        RowActionIcon(
                            onClick = { onDelete(item) },
                            enabled = !busy,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "删除",
                                tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(palette.card, shape)
                        .border(1.dp, palette.border, shape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    RowActionsAndText(
                        item = item,
                        done = done,
                        meta = meta,
                        busy = busy,
                        narrow = narrow,
                        onToggle = onToggle,
                        actions = actions,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowActionsAndText(
    item: SchedItem,
    done: Boolean,
    meta: String,
    busy: Boolean,
    narrow: Boolean,
    onToggle: (SchedItem) -> Unit,
    actions: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val titleDim = Modifier.alpha(if (done) 0.6f else 1f)
    val titleDecoration = if (done) TextDecoration.LineThrough else null
    if (narrow) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .tap(enabled = !busy) { onToggle(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    WebCheckbox(
                        checked = done,
                        onCheckedChange = { onToggle(item) },
                        enabled = !busy,
                    )
                }
                Text(
                    text = item.title,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = titleDecoration,
                    modifier = Modifier
                        .weight(1f)
                        .then(titleDim),
                )
                Text(
                    text = meta,
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions()
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .tap(enabled = !busy) { onToggle(item) },
                contentAlignment = Alignment.Center,
            ) {
                WebCheckbox(
                    checked = done,
                    onCheckedChange = { onToggle(item) },
                    enabled = !busy,
                )
            }
            Text(
                text = item.title,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = titleDecoration,
                modifier = Modifier
                    .weight(1f)
                    .then(titleDim),
            )
            Text(
                text = meta,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}

// ---------------------------------------------------------------------------
// 页面主入口
// ---------------------------------------------------------------------------

private suspend fun <T> safeListLoad(block: suspend () -> List<T>): List<T> = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    emptyList()
}

private suspend fun loadDeviceForRange(
    context: Context,
    from: String,
    to: String,
    enabled: Boolean,
    permitted: Boolean,
): List<DeviceCalendarEvent>? {
    if (!enabled || !permitted) return null
    val fromDate = runCatching { LocalDate.parse(from) }.getOrNull() ?: return null
    val toDate = runCatching { LocalDate.parse(to) }.getOrNull() ?: return null
    return withContext(Dispatchers.IO) { readDeviceCalendarEvents(context, fromDate, toDate) }
}

/**
 * 日程提醒原生 Tab,按 web `views/schedule/Schedule.vue` 及其子组件 1:1 移植:
 * - 日历:近期条 → 42 格月历 + 当日详情(含节日/节气/休班) + 待安排;宽屏(平板 ≥900dp)双栏各自滚动;
 * - 清单:日期分组 + 类型筛选 + 待安排,全部类型分组来自同一份聚合响应;
 * - 来源偏好仅存本机,关闭后月历圆点/当日/清单/近期条同步隐藏;
 * - 新增/编辑/详情/子任务/送祝福/许愿/记一笔(含报表)均在原生内完成,不再跳 WebView;
 * - 支持旧地址栏语义:`tab=today|plan|anniversary`、`date`、`focus`、`new=1`、`kind+id`。
 */
@Composable
fun ScheduleScreen(
    onOpenWeb: (String, String) -> Unit,
    onOpenTasks: () -> Unit,
    initialTab: String? = null,
    initialDate: String? = null,
    initialFocus: Long? = null,
    initialNew: Boolean = false,
    initialKind: String? = null,
    initialKindId: Long? = null,
    initialType: String? = null,
    onBack: (() -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val wide = device.isTablet && config.screenWidthDp >= 900
    val narrowRow = config.screenWidthDp <= 768
    val compactCal = config.screenWidthDp <= 480

    val sessionState by env.session.state.collectAsState()
    val loggedIn = sessionState is SessionState.Authenticated
    val sessionReady = sessionState !is SessionState.Booting

    var today by remember { mutableStateOf(schedToday()) }
    val tomorrow = remember(today) {
        runCatching { LocalDate.parse(today).plusDays(1).toString() }.getOrDefault("")
    }
    val routeDate = remember(initialDate) { initialDate?.takeIf(::isDateString) }
    val routeFilter = scheduleListFilter(initialTab, initialType, routeDate, initialNew)
    var view by remember(routeFilter, routeDate) {
        mutableStateOf(if (routeFilter == null) VIEW_CALENDAR else VIEW_LIST)
    }
    var filter by remember(routeFilter) { mutableStateOf(routeFilter ?: FILTER_RECENT) }
    var selectedDate by remember(routeDate) { mutableStateOf(routeDate ?: today) }
    var cursor by remember(routeDate) { mutableStateOf(YearMonth.from(LocalDate.parse(selectedDate))) }
    var focusId by remember(initialFocus, routeFilter) {
        mutableStateOf(initialFocus?.takeIf { routeFilter != null && initialTab == "plan" })
    }

    // 跨午夜时跟随“今天”，保留用户手动翻到的日期和月份。
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            val date = schedToday()
            if (date != today) {
                if (selectedDate == today && cursor == YearMonth.from(LocalDate.parse(today))) {
                    selectedDate = date
                    cursor = YearMonth.from(LocalDate.parse(date))
                }
                today = date
            }
        }
    }

    var calendarDays by remember { mutableStateOf<Map<String, CalendarDayDto>>(emptyMap()) }
    var eventsDays by remember { mutableStateOf<Map<String, List<SchedItem>>>(emptyMap()) }
    var listDays by remember { mutableStateOf<Map<String, List<SchedItem>>>(emptyMap()) }
    var undated by remember { mutableStateOf<List<SchedItem>>(emptyList()) }
    var upcoming by remember { mutableStateOf<List<SchedItem>>(emptyList()) }

    var anniversaries by remember { mutableStateOf<List<AnniversaryRecord>>(emptyList()) }
    var plans by remember { mutableStateOf<List<PlanRecord>>(emptyList()) }
    var reminders by remember { mutableStateOf<List<ReminderRecord>>(emptyList()) }
    var members by remember { mutableStateOf<List<MemberItem>>(emptyList()) }
    var listsReady by remember { mutableStateOf(false) }

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<DeleteTarget?>(null) }

    // 编辑/详情/记一笔弹窗状态
    var editorVisible by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ScheduleEditTarget?>(null) }
    var defaultDate by remember { mutableStateOf(today) }
    var detailVisible by remember { mutableStateOf(false) }
    var detailKind by remember { mutableStateOf("PLAN") }
    var detailId by remember { mutableStateOf<Long?>(null) }
    var quickVisible by remember { mutableStateOf(false) }
    var quickTab by remember { mutableStateOf("record") }
    var quickItemKey by remember { mutableStateOf("") }
    var quickItemName by remember { mutableStateOf("") }
    var quickReloadJob by remember { mutableStateOf<Job?>(null) }
    var consumedDetailKey by remember { mutableStateOf<String?>(null) }

    // 系统日历(仅展示):用户主动开启且已授权后才读取
    var deviceCalEnabled by remember { mutableStateOf(deviceCalendarEnabled(context)) }
    var calPermissionGranted by remember { mutableStateOf(hasCalendarPermission(context)) }
    var pendingEnableDeviceCal by remember { mutableStateOf(false) }
    val initialDeviceOn = deviceCalEnabled && calPermissionGranted
    var sourcePrefs by remember {
        val base = loadSourcePrefs(context).toMutableMap()
        // 未在原生端开启/未授权时手机日历来源视为关闭,用户点选时再申请权限并开启
        base[SOURCE_DEVICE_CALENDAR] = base[SOURCE_DEVICE_CALENDAR] != false && initialDeviceOn
        mutableStateOf<Map<String, Boolean>>(base)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calPermissionGranted = granted
        val pending = pendingEnableDeviceCal
        pendingEnableDeviceCal = false
        if (granted && pending) {
            setDeviceCalendarEnabled(context, true)
            deviceCalEnabled = true
            val next = sourcePrefs + (SOURCE_DEVICE_CALENDAR to true)
            sourcePrefs = next
            saveSourcePrefs(context, next)
        } else if (!granted && pending) {
            showToast(context, "没有拿到日历权限，暂时不能显示手机日历")
        }
    }

    // ---- 展示数据派生 ----
    val grid = remember(cursor.year, cursor.monthValue) {
        buildMonthGrid(cursor.year, cursor.monthValue)
    }
    val visibleEventsDays = remember(eventsDays, sourcePrefs) {
        filterEventDays(eventsDays, sourcePrefs)
    }
    val visibleListDays = remember(listDays, sourcePrefs) {
        filterEventDays(listDays, sourcePrefs)
    }
    val visibleUpcoming = remember(upcoming, sourcePrefs) {
        upcoming.filter { sourcePrefs[sourceOf(it)] != false }
    }
    val dayItems = remember(visibleEventsDays, selectedDate) {
        sortEvents(visibleEventsDays[selectedDate].orEmpty())
    }
    val dayInfo = calendarDays[selectedDate]
    val listGroups = remember(visibleListDays, filter) {
        buildList(visibleListDays, filter)
    }
    val showUndated = loggedIn && undated.isNotEmpty()
    val hasData = if (view == VIEW_CALENDAR) {
        calendarDays.isNotEmpty() || eventsDays.isNotEmpty()
    } else {
        listDays.isNotEmpty()
    }
    val detailRecord: ScheduleDetailRecord? = if (!detailVisible || detailId == null) {
        null
    } else {
        when (detailKind) {
            "ANNIVERSARY" -> anniversaries.find { it.id == detailId }?.let {
                ScheduleDetailRecord("ANNIVERSARY", anniversary = it)
            }
            "REMINDER" -> reminders.find { it.id == detailId }?.let {
                ScheduleDetailRecord("REMINDER", reminder = it)
            }
            "PLAN" -> plans.find { it.id == detailId }?.let {
                ScheduleDetailRecord("PLAN", plan = it)
            }
            else -> null
        }
    }

    // ---- 交互 ----
    fun selectDate(date: String) {
        selectedDate = date
        val target = runCatching { YearMonth.from(LocalDate.parse(date)) }.getOrNull()
        if (target != null && target != cursor) cursor = target
    }

    fun changeMonth(delta: Int) {
        val next = cursor.plusMonths(delta.toLong())
        cursor = next
        val selectedMonth = runCatching { YearMonth.from(LocalDate.parse(selectedDate)) }.getOrNull()
        if (selectedMonth != next) {
            selectedDate = next.atDay(1).toString()
        }
    }

    fun openCreate(date: String) {
        editing = null
        defaultDate = if (isDateString(date)) date else selectedDate
        editorVisible = true
    }

    fun openQuickRecord(tab: String = "record", itemKey: String = "", itemName: String = "") {
        if (!loggedIn) return
        quickTab = tab
        quickItemKey = itemKey
        quickItemName = itemName
        quickVisible = true
    }

    fun onQuickChanged() {
        quickReloadJob?.cancel()
        quickReloadJob = scope.launch {
            delay(250)
            refreshKey++
        }
    }

    fun findEditTarget(item: SchedItem): ScheduleEditTarget? = when (item.kind) {
        "ANNIVERSARY" -> anniversaries.find { it.id == item.id }?.let {
            ScheduleEditTarget("ANNIVERSARY", anniversary = it)
        }
        "REMINDER" -> reminders.find { it.id == item.id }?.let {
            ScheduleEditTarget("REMINDER", reminder = it)
        }
        "TASK" -> reminders.find { it.id == item.id }?.let {
            ScheduleEditTarget("TASK", reminder = it)
        }
        "PLAN" -> plans.find { it.id == item.id }?.let {
            ScheduleEditTarget("PLAN", plan = it)
        }
        "PLAN_TASK" -> item.planId?.let { pid -> plans.find { it.id == pid } }?.let {
            ScheduleEditTarget("PLAN", plan = it)
        }
        else -> null
    }

    fun openReadOnlyDetail(item: SchedItem) {
        detailKind = if (item.kind == "TASK") "REMINDER" else item.kind
        detailId = item.id
        detailVisible = true
    }

    fun openEdit(item: SchedItem) {
        val target = findEditTarget(item)
        if (target == null) {
            showToast(context, "这条日程已不存在")
            return
        }
        val readOnly = target.anniversary?.readOnly == true || target.reminder?.readOnly == true
        if (readOnly) {
            openReadOnlyDetail(item)
            return
        }
        editing = target
        editorVisible = true
    }

    fun openPlanEditor(item: SchedItem) {
        val plan = plans.find { it.id == item.id }
        if (plan == null) {
            showToast(context, "这条日程已不存在")
            return
        }
        editing = ScheduleEditTarget("PLAN", plan = plan)
        editorVisible = true
    }

    fun openDetail(item: SchedItem) {
        when {
            item.kind == "RECORD" -> {
                openQuickRecord("report", item.itemKey.orEmpty(), item.title)
            }
            isReadOnlySource(item) -> {
                val link = item.link
                if (!link.isNullOrBlank()) onOpenWeb(link, sourceLabel(sourceOf(item)))
            }
            isSourceReadOnly(item) -> openReadOnlyDetail(item)
            item.kind == "REMINDER" || item.kind == "TASK" -> openEdit(item)
            item.kind == "PLAN_TASK" -> {
                detailKind = "PLAN"
                detailId = item.planId
                detailVisible = true
            }
            else -> {
                detailKind = item.kind
                detailId = item.id
                detailVisible = true
            }
        }
    }

    fun requestDelete(item: SchedItem) {
        if (isSourceReadOnly(item)) return
        pendingDelete = DeleteTarget(item.kind, item.id, item.title)
    }

    fun requestDeleteRecord(record: ScheduleDetailRecord) {
        val id = record.anniversary?.id ?: record.plan?.id ?: record.reminder?.id ?: return
        val readOnly = record.anniversary?.readOnly == true || record.reminder?.readOnly == true
        if (readOnly) return
        val title = record.anniversary?.name ?: record.plan?.title ?: record.reminder?.title ?: ""
        pendingDelete = DeleteTarget(record.kind, id, title)
    }

    fun toggleItem(item: SchedItem) {
        if (!loggedIn || busyKey != null) return
        if (isSourceReadOnly(item)) return
        val targetKind = item.kind
        if (targetKind != "PLAN_TASK" && targetKind != "TASK" && targetKind != "REMINDER") return
        busyKey = "toggle:$targetKind:${item.id}"
        actionError = null
        scope.launch {
            try {
                when (targetKind) {
                    "PLAN_TASK" -> env.api.put<Unit, Map<String, Int>>(
                        "/plan/task/${item.id}",
                        mapOf("done" to if (item.done) 0 else 1),
                    )
                    "TASK" -> {
                        val date = item.date?.takeIf { it.isNotBlank() }
                        if (date != null) {
                            val query: Map<String, String?> = mapOf("date" to date)
                            env.api.post<Unit>("/reminder/${item.id}/toggle-done", query)
                        } else {
                            env.api.post<Unit>("/reminder/${item.id}/toggle-done")
                        }
                    }
                    else -> env.api.post<Unit>("/reminder/${item.id}/toggle-done")
                }
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = (e as? ApiError)?.userMessage ?: "操作失败，请稍后重试"
            } finally {
                busyKey = null
            }
        }
    }

    fun toggleUndated(item: SchedItem) {
        if (!loggedIn || busyKey != null || isSourceReadOnly(item)) return
        busyKey = "utoggle:${item.kind}:${item.id}"
        actionError = null
        scope.launch {
            try {
                if (item.kind == "PLAN_TASK") {
                    env.api.put<Unit, Map<String, Int>>(
                        "/plan/task/${item.id}",
                        mapOf("done" to if (item.done) 0 else 1),
                    )
                } else {
                    env.api.put<Unit, Map<String, String>>(
                        "/plan/${item.id}",
                        mapOf("status" to if (item.done) "ACTIVE" else "DONE"),
                    )
                }
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = (e as? ApiError)?.userMessage ?: "操作失败，请稍后重试"
            } finally {
                busyKey = null
            }
        }
    }

    fun performDelete(target: DeleteTarget) {
        if (busyKey != null) return
        busyKey = "delete:${target.kind}:${target.id}"
        actionError = null
        scope.launch {
            try {
                when (target.kind) {
                    "RECORD" -> env.api.delete<Unit>("/schedule/record/${target.id}")
                    "ANNIVERSARY" -> env.api.delete<Unit>("/anniversary/${target.id}")
                    "REMINDER", "TASK" -> env.api.delete<Unit>("/reminder/${target.id}")
                    "PLAN" -> env.api.delete<Unit>("/plan/${target.id}")
                    "PLAN_TASK" -> env.api.delete<Unit>("/plan/task/${target.id}")
                    else -> Unit
                }
                pendingDelete = null
                detailVisible = false
                showToast(context, "已删除")
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingDelete = null
                showToast(context, apiMessage(e))
            } finally {
                busyKey = null
            }
        }
    }

    fun toggleSource(option: String) {
        val nextOn = sourcePrefs[option] == false
        if (option == SOURCE_DEVICE_CALENDAR && nextOn) {
            val hasPerm = hasCalendarPermission(context)
            calPermissionGranted = hasPerm
            if (!hasPerm) {
                pendingEnableDeviceCal = true
                permissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                return
            }
            if (!deviceCalEnabled) {
                setDeviceCalendarEnabled(context, true)
                deviceCalEnabled = true
            }
        }
        val next = sourcePrefs + (option to nextOn)
        sourcePrefs = next
        saveSourcePrefs(context, next)
    }

    // ---- 数据加载 ----
    LaunchedEffect(refreshKey, sessionReady, loggedIn, today) {
        if (!sessionReady) return@LaunchedEffect
        coroutineScope {
            val anniDeferred = async {
                safeListLoad { env.api.get<List<AnniversaryRecord>>("/anniversary/list") }
            }
            val memDeferred = async {
                if (loggedIn) safeListLoad { env.api.get<List<MemberItem>>("/member/list") } else emptyList()
            }
            val plansDeferred = async {
                if (loggedIn) safeListLoad { env.api.get<List<PlanRecord>>("/plan/list") } else emptyList()
            }
            val remDeferred = async {
                if (loggedIn) safeListLoad { env.api.get<List<ReminderRecord>>("/reminder/list") } else emptyList()
            }
            val upDeferred = async {
                if (loggedIn) {
                    safeListLoad { env.api.get<List<SchedItem>>("/schedule/upcoming", mapOf("days" to "7")) }
                } else {
                    emptyList()
                }
            }
            anniversaries = anniDeferred.await()
            members = memDeferred.await()
            plans = plansDeferred.await()
            reminders = remDeferred.await()
            upcoming = upDeferred.await()
        }
        listsReady = true
    }

    // 日历和清单只允许当前页面的请求结束加载态。切换时取消旧请求，避免提前显示空清单。
    LaunchedEffect(
        view, if (view == VIEW_CALENDAR) cursor else null, if (view == VIEW_LIST) filter else null,
        refreshKey, sessionReady, loggedIn, deviceCalEnabled, calPermissionGranted, today,
    ) {
        if (!sessionReady) return@LaunchedEffect
        loading = true
        loadError = null
        try {
            if (view == VIEW_CALENDAR) {
                val fromTo = monthRange(cursor.year, cursor.monthValue)
                val key = "%04d-%02d".format(cursor.year, cursor.monthValue)
                val (cal, ev, dev) = coroutineScope {
                    val calDeferred = async {
                        env.api.get<CalendarMonth>("/public/calendar", mapOf("month" to key))
                    }
                    val evDeferred = async {
                        env.api.get<SchedEvents>(
                            "/schedule/events",
                            mapOf("from" to fromTo.first, "to" to fromTo.second),
                        )
                    }
                    val devDeferred = async {
                        loadDeviceForRange(
                            context,
                            fromTo.first,
                            fromTo.second,
                            deviceCalEnabled,
                            calPermissionGranted,
                        )
                    }
                    Triple(calDeferred.await(), evDeferred.await(), devDeferred.await())
                }
                calendarDays = cal.days.orEmpty().associateBy { it.date }
                eventsDays = mergeDeviceCalendarEvents(ev.days.orEmpty(), dev)
                undated = if (loggedIn) ev.undated.orEmpty() else emptyList()
            } else {
                val ev = if (filter == FILTER_RECENT) {
                    val ym = YearMonth.from(LocalDate.parse(today))
                    val fromTo = monthSpanRange(ym.year, ym.monthValue, 2)
                    val (res, dev) = coroutineScope {
                        val resDeferred = async {
                            env.api.get<SchedEvents>(
                                "/schedule/events",
                                mapOf("from" to fromTo.first, "to" to fromTo.second),
                            )
                        }
                        val devDeferred = async {
                            loadDeviceForRange(
                                context,
                                fromTo.first,
                                fromTo.second,
                                deviceCalEnabled,
                                calPermissionGranted,
                            )
                        }
                        resDeferred.await() to devDeferred.await()
                    }
                    SchedEvents(
                        days = mergeDeviceCalendarEvents(res.days.orEmpty(), dev),
                        undated = res.undated,
                    )
                } else {
                    env.api.get<SchedEvents>(
                        "/schedule/category-events",
                        mapOf("type" to filter),
                    )
                }
                listDays = ev.days.orEmpty()
                undated = if (loggedIn) ev.undated.orEmpty() else emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = (e as? ApiError)?.userMessage ?: "日程加载失败"
        } finally {
            if (isActive) loading = false
        }
    }

    LaunchedEffect(sessionReady, initialNew, routeDate) {
        if (sessionReady && initialNew && loggedIn) openCreate(routeDate ?: today)
    }

    // 家庭首页深链 kind+id:列表池就绪后只消费一次
    LaunchedEffect(listsReady, initialKind, initialKindId) {
        val kind = initialKind
        val id = initialKindId
        if (!listsReady || kind == null || id == null || id <= 0L) return@LaunchedEffect
        if (kind !in listOf("PLAN", "REMINDER", "ANNIVERSARY")) return@LaunchedEffect
        val key = "$kind:$id"
        if (consumedDetailKey == key) return@LaunchedEffect
        consumedDetailKey = key
        val exists = when (kind) {
            "ANNIVERSARY" -> anniversaries.any { it.id == id }
            "REMINDER" -> reminders.any { it.id == id }
            "PLAN" -> plans.any { it.id == id }
            else -> false
        }
        if (exists) {
            detailKind = kind
            detailId = id
            detailVisible = true
        } else {
            showToast(context, "这条日程已不存在")
        }
    }

    val toolbar: @Composable () -> Unit = {
        ScheduleToolbar(
            view = view,
            filter = filter,
            loggedIn = loggedIn,
            loading = loading,
            phone = device.isPhone,
            selectedDate = selectedDate,
            sourcePrefs = sourcePrefs,
            onViewChange = { view = it },
            onFilterChange = {
                filter = it
                focusId = null
            },
            onToggleSource = ::toggleSource,
            onRefresh = {
                actionError = null
                refreshKey++
            },
            onQuickRecord = { openQuickRecord() },
            onCreate = { openCreate(selectedDate) },
            onOpenTasks = onOpenTasks,
        )
    }

    val calendarSlot: @Composable () -> Unit = {
        CalendarCard(
            grid = grid,
            calendarDays = calendarDays,
            events = visibleEventsDays,
            year = cursor.year,
            month = cursor.monthValue,
            selectedDate = selectedDate,
            today = today,
            compact = compactCal,
            onSelectDate = ::selectDate,
            onChangeMonth = ::changeMonth,
        )
    }

    val daySlot: @Composable (Modifier) -> Unit = { mod ->
        DayPanel(
            modifier = mod,
            date = selectedDate,
            info = dayInfo,
            items = dayItems,
            loggedIn = loggedIn,
            busy = busyKey != null,
            narrow = narrowRow,
            onOpen = ::openDetail,
            onEdit = ::openEdit,
            onDelete = ::requestDelete,
            onToggle = ::toggleItem,
            onLogin = { onOpenWeb("/login", "登录") },
        )
    }

    val listSlot: @Composable () -> Unit = {
        ListSection(
            groups = listGroups,
            canEdit = loggedIn,
            busy = busyKey != null,
            narrow = narrowRow,
            focusId = focusId,
            onOpen = ::openDetail,
            onEdit = ::openEdit,
            onDelete = ::requestDelete,
            onToggle = ::toggleItem,
        )
    }

    val undatedSlot: @Composable (Modifier) -> Unit = { mod ->
        UndatedCard(
            items = undated,
            modifier = mod,
            busy = busyKey != null,
            narrow = narrowRow,
            onToggle = ::toggleUndated,
            onArrange = { item -> openPlanEditor(item) },
            onOpenPlan = { item ->
                val planId = item.planId
                if (planId != null) {
                    detailKind = "PLAN"
                    detailId = planId
                    detailVisible = true
                }
            },
            onDelete = ::requestDelete,
        )
    }

    val narrowBody: @Composable () -> Unit = {
        val err = loadError
        val actErr = actionError
        if (err != null && hasData) {
            InlineMessage(text = err, onRetry = { refreshKey++ })
        }
        if (actErr != null) {
            InlineMessage(text = actErr)
        }
        when {
            loading && !hasData -> LoadingState()
            err != null && !hasData -> ErrorState(message = err, onRetry = { refreshKey++ })
            else -> {
                if (view == VIEW_CALENDAR && loggedIn) {
                    UpcomingBar(
                        items = visibleUpcoming,
                        today = today,
                        tomorrow = tomorrow,
                        onPick = { item ->
                            view = VIEW_CALENDAR
                            selectDate(item.date.orEmpty())
                        },
                    )
                }
                if (view == VIEW_CALENDAR) {
                    calendarSlot()
                    daySlot(Modifier.padding(top = 12.dp))
                } else {
                    listSlot()
                }
                if (showUndated) {
                    undatedSlot(Modifier.padding(top = 12.dp))
                }
            }
        }
    }

    val pageScroll = rememberScrollState()
    val leftScroll = rememberScrollState()
    val rightScroll = rememberScrollState()

    if (device.isPhone) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .paperGround(palette),
        ) {
            PageHeader(
                title = "日程提醒",
                subtitle = "农历与公历 · 提醒与计划",
                onBack = onBack ?: LocalGoHome.current,
                actions = {
                    TextButton(onClick = onOpenTasks) {
                        Text("任务", color = palette.text2, fontSize = 13.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics { contentDescription = "刷新" }
                            .tap {
                                actionError = null
                                refreshKey++
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        EpGlyphIcon(EpGlyph.Refresh, palette.text2, size = 18.dp)
                    }
                },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(pageScroll)
                        .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 16.dp),
                ) {
                    toolbar()
                    narrowBody()
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .paperGround(palette),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 1100.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(24.dp),
            ) {
                if (!palette.isWarm) {
                    val goHome = LocalGoHome.current
                    BreadcrumbBar(onHome = goHome)
                    Spacer(Modifier.height(12.dp))
                }
                toolbar()
                val err = loadError
                val actErr = actionError
                if (err != null && hasData) {
                    InlineMessage(text = err, onRetry = { refreshKey++ })
                }
                if (actErr != null) {
                    InlineMessage(text = actErr)
                }
                when {
                    loading && !hasData -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingState()
                        }
                    }
                    err != null && !hasData -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            ErrorState(message = err, onRetry = { refreshKey++ })
                        }
                    }
                    else -> {
                        if (view == VIEW_CALENDAR && loggedIn) {
                            UpcomingBar(
                                items = visibleUpcoming,
                                today = today,
                                tomorrow = tomorrow,
                                onPick = { item ->
                                    selectDate(item.date.orEmpty())
                                },
                            )
                        }
                        if (view == VIEW_CALENDAR) {
                            if (wide) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.62f)
                                            .fillMaxHeight()
                                            .verticalScroll(leftScroll),
                                    ) {
                                        calendarSlot()
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(0.38f)
                                            .fillMaxHeight()
                                            .verticalScroll(rightScroll),
                                    ) {
                                        daySlot(Modifier)
                                        if (showUndated) {
                                            undatedSlot(Modifier.padding(top = 12.dp))
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .verticalScroll(pageScroll),
                                ) {
                                    calendarSlot()
                                    daySlot(Modifier.padding(top = 12.dp))
                                    if (showUndated) {
                                        undatedSlot(Modifier.padding(top = 12.dp))
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(pageScroll),
                            ) {
                                listSlot()
                                if (showUndated) {
                                    undatedSlot(Modifier.padding(top = 12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editorVisible) {
        ScheduleDialog(
            item = editing,
            defaultDate = defaultDate,
            members = members,
            onDismiss = { editorVisible = false },
            onSaved = { result ->
                detailVisible = false
                if (result.kind == "ITEM" || result.kind == "PLAN") focusId = null
                refreshKey++
            },
        )
    }

    if (detailVisible) {
        ScheduleDetailDialog(
            kind = detailKind,
            record = detailRecord,
            isLoggedIn = loggedIn,
            onDismiss = { detailVisible = false },
            onEdit = { record ->
                val isReadOnly = record.anniversary?.readOnly == true || record.reminder?.readOnly == true
                if (!isReadOnly) {
                    detailVisible = false
                    editing = ScheduleEditTarget(
                        kind = record.kind,
                        anniversary = record.anniversary,
                        plan = record.plan,
                        reminder = record.reminder,
                    )
                    editorVisible = true
                }
            },
            onDelete = { record -> requestDeleteRecord(record) },
            onChanged = { refreshKey++ },
        )
    }

    if (quickVisible) {
        QuickRecordDialog(
            initialTab = quickTab,
            initialItemKey = quickItemKey,
            initialItemName = quickItemName,
            onDismiss = { quickVisible = false },
            onChanged = { onQuickChanged() },
        )
    }

    val target = pendingDelete
    if (target != null) {
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除「${target.title}」吗？",
            onDismiss = { pendingDelete = null },
            onConfirm = { performDelete(target) },
            busy = busyKey != null,
        )
    }
}
