package top.ihomy.app.nativeclient.features.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.ScheduleEventsResponse
import top.ihomy.app.nativeclient.core.models.ScheduleItem
import top.ihomy.app.nativeclient.core.net.ApiError
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MODE_UPCOMING = 0
private const val MODE_MONTH = 1
private const val MODE_ANNIVERSARY = 2

/**
 * 日程原生 Tab:
 * - 近期: /schedule/upcoming 未来 7 天(提醒/每日任务/纪念日/计划),提醒与每日任务可直接勾完成;
 * - 月历: /schedule/events 当月逐日汇总,点日期看当天事项;
 * - 纪念日: /schedule/category-events?type=ANNIVERSARY 最近一次发生日与倒计时。
 * 新增/编辑等复杂操作走 WebView 容器(/plan、/reminder、/anniversary)。
 */
@Composable
fun ScheduleScreen(
    onOpenWeb: (String, String) -> Unit,
    onOpenTasks: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val today = remember { LocalDate.now() }
    val todayText = remember { today.toString() }
    val monthFirst = remember { today.withDayOfMonth(1) }
    val monthLast = remember { today.withDayOfMonth(today.lengthOfMonth()) }

    var mode by remember { mutableIntStateOf(MODE_UPCOMING) }
    var upcoming by remember { mutableStateOf<List<ScheduleItem>>(emptyList()) }
    var monthEvents by remember { mutableStateOf(ScheduleEventsResponse()) }
    var anniversaries by remember { mutableStateOf(ScheduleEventsResponse()) }
    var selectedDate by remember { mutableStateOf(todayText) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var togglingId by remember { mutableStateOf<Long?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mode, refreshKey) {
        loading = true
        error = null
        try {
            when (mode) {
                MODE_UPCOMING -> {
                    upcoming = env.api.get<List<ScheduleItem>>(
                        "/schedule/upcoming",
                        mapOf("days" to "7"),
                    )
                }
                MODE_MONTH -> {
                    monthEvents = env.api.get<ScheduleEventsResponse>(
                        "/schedule/events",
                        mapOf("from" to monthFirst.toString(), "to" to monthLast.toString()),
                    )
                }
                else -> {
                    anniversaries = env.api.get<ScheduleEventsResponse>(
                        "/schedule/category-events",
                        mapOf("type" to "ANNIVERSARY"),
                    )
                }
            }
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "日程加载失败"
        } finally {
            loading = false
        }
    }

    fun canToggle(item: ScheduleItem): Boolean {
        if (item.readOnly || item.shared) return false
        return item.kind == "REMINDER" || item.kind == "TASK"
    }

    fun toggleDone(item: ScheduleItem) {
        if (togglingId != null) return
        togglingId = item.id
        actionError = null
        scope.launch {
            try {
                env.api.post<Unit>(
                    "/reminder/${item.id}/toggle-done",
                    mapOf("date" to item.date),
                )
                refreshKey++
            } catch (e: Exception) {
                actionError = (e as? ApiError)?.userMessage ?: "操作失败，请稍后重试"
            } finally {
                togglingId = null
            }
        }
    }

    fun openItem(item: ScheduleItem) {
        when (item.kind) {
            "ANNIVERSARY" -> onOpenWeb("/anniversary", "纪念日")
            "PLAN", "PLAN_TASK" -> onOpenWeb("/plan", "计划")
            "REMINDER", "TASK" -> onOpenWeb("/reminder", "提醒")
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .paperGround(palette),
    ) {
        PageHeader(
            title = "日程",
            subtitle = "农历与公历 · 提醒与计划",
            actions = {
                TextButton(onClick = onOpenTasks) {
                    Text("任务", color = palette.text2, fontSize = 13.sp)
                }
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = device.pagePadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChoiceChip("近期", mode == MODE_UPCOMING) { mode = MODE_UPCOMING }
            ChoiceChip("月历", mode == MODE_MONTH) { mode = MODE_MONTH }
            ChoiceChip("纪念日", mode == MODE_ANNIVERSARY) { mode = MODE_ANNIVERSARY }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onOpenWeb("/plan", "计划与提醒") }) {
                Text("管理", color = palette.brand, fontSize = 13.sp)
            }
        }

        if (actionError != null) {
            Text(
                text = actionError.orEmpty(),
                color = palette.danger,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = device.pagePadding, vertical = 2.dp),
            )
        }

        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            mode == MODE_UPCOMING -> UpcomingList(
                items = upcoming,
                todayText = todayText,
                togglingId = togglingId,
                canToggle = ::canToggle,
                onToggle = ::toggleDone,
                onOpenItem = ::openItem,
            )
            mode == MODE_MONTH -> MonthView(
                today = today,
                events = monthEvents,
                selectedDate = selectedDate,
                togglingId = togglingId,
                onSelectDate = { selectedDate = it },
                canToggle = ::canToggle,
                onToggle = ::toggleDone,
                onOpenItem = ::openItem,
            )
            else -> AnniversaryList(
                events = anniversaries,
                onOpenItem = ::openItem,
            )
        }
    }
}

@Composable
private fun UpcomingList(
    items: List<ScheduleItem>,
    todayText: String,
    togglingId: Long?,
    canToggle: (ScheduleItem) -> Boolean,
    onToggle: (ScheduleItem) -> Unit,
    onOpenItem: (ScheduleItem) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState("未来 7 天没有日程安排")
        return
    }
    val device = LocalDeviceLayout.current
    val grouped = remember(items) {
        val map = LinkedHashMap<String, MutableList<ScheduleItem>>()
        items.sortedWith(compareBy({ it.date.orEmpty() }, { it.time.orEmpty() })).forEach { item ->
            map.getOrPut(item.date.orEmpty()) { mutableListOf() }.add(item)
        }
        map.toList()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = device.pagePadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        grouped.forEach { (date, dayItems) ->
            SectionLabel(dateLabel(date, todayText))
            IhomyCard(padding = PaddingValues(vertical = 4.dp)) {
                dayItems.forEachIndexed { index, item ->
                    ScheduleRow(
                        item = item,
                        toggling = togglingId == item.id,
                        canToggle = canToggle(item),
                        onToggle = { onToggle(item) },
                        onClick = { onOpenItem(item) },
                    )
                    if (index < dayItems.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(LocalPalette.current.border),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MonthView(
    today: LocalDate,
    events: ScheduleEventsResponse,
    selectedDate: String,
    togglingId: Long?,
    onSelectDate: (String) -> Unit,
    canToggle: (ScheduleItem) -> Boolean,
    onToggle: (ScheduleItem) -> Unit,
    onOpenItem: (ScheduleItem) -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val offset = today.withDayOfMonth(1).dayOfWeek.value - 1
    val dayCount = today.lengthOfMonth()
    val cells: List<LocalDate?> = remember(today) {
        List(offset) { null } + (1..dayCount).map { today.withDayOfMonth(it) }
    }
    val rows = remember(cells) { cells.chunked(7) }
    val selectedItems = events.days[selectedDate].orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = device.pagePadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${today.year} 年 ${today.monthValue} 月",
            color = palette.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Text(
                        text = label,
                        color = palette.text3,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    row.forEach { date ->
                        if (date == null) {
                            Spacer(Modifier.weight(1f).height(46.dp))
                        } else {
                            val key = date.toString()
                            val selected = key == selectedDate
                            val isToday = date == today
                            val hasEvent = events.days[key].orEmpty().isNotEmpty()
                            val shape = RoundedCornerShape(12.dp)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .padding(2.dp)
                                    .clip(shape)
                                    .background(if (selected) palette.brand else palette.card)
                                    .border(1.dp, if (isToday) palette.brand else palette.border, shape)
                                    .clickable { onSelectDate(key) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "${date.dayOfMonth}",
                                    color = when {
                                        selected -> palette.brandText
                                        isToday -> palette.brand
                                        else -> palette.text
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = if (selected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                !hasEvent -> androidx.compose.ui.graphics.Color.Transparent
                                                selected -> palette.brandText
                                                else -> palette.brand
                                            },
                                        ),
                                )
                            }
                        }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        SectionLabel(dateLabel(selectedDate, today.toString()))
        if (selectedItems.isEmpty()) {
            EmptyState("当天没有日程")
        } else {
            IhomyCard(padding = PaddingValues(vertical = 4.dp)) {
                selectedItems.forEachIndexed { index, item ->
                    ScheduleRow(
                        item = item,
                        toggling = togglingId == item.id,
                        canToggle = canToggle(item),
                        onToggle = { onToggle(item) },
                        onClick = { onOpenItem(item) },
                    )
                    if (index < selectedItems.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(palette.border),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AnniversaryList(
    events: ScheduleEventsResponse,
    onOpenItem: (ScheduleItem) -> Unit,
) {
    val device = LocalDeviceLayout.current
    val items = remember(events) { events.days.values.flatten().sortedBy { it.days ?: Int.MAX_VALUE } }
    if (items.isEmpty()) {
        EmptyState("还没有纪念日")
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = device.pagePadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        items.forEach { item ->
            IhomyCard(
                onClick = { onOpenItem(item) },
                padding = PaddingValues(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title.ifBlank { "未命名纪念日" },
                            color = LocalPalette.current.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val days = item.days
                        val sub = buildString {
                            if (!item.date.isNullOrBlank()) append(item.date)
                            if (days != null) {
                                if (isNotEmpty()) append(" · ")
                                append(if (days == 0) "就是今天" else "还有 $days 天")
                            }
                        }
                        if (sub.isNotEmpty()) {
                            Spacer(Modifier.height(3.dp))
                            Text(sub, color = LocalPalette.current.text2, fontSize = 12.sp)
                        }
                    }
                    if (item.readOnly || item.shared) {
                        TagChip("只读", color = LocalPalette.current.warning)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ScheduleRow(
    item: ScheduleItem,
    toggling: Boolean,
    canToggle: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val done = item.done || item.doneToday
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val time = item.time
        if (!time.isNullOrBlank()) {
            Text(
                text = time.take(5),
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.width(44.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title.ifBlank { "未命名事项" },
                color = if (done) palette.text3 else palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(kindLabel(item.kind), color = kindColor(item.kind))
                if (item.readOnly || item.shared) {
                    TagChip("只读", color = palette.warning)
                }
            }
        }
        if (canToggle) {
            TextButton(onClick = onToggle, enabled = !toggling) {
                Text(
                    text = when {
                        toggling -> "…"
                        done -> "撤销"
                        else -> "完成"
                    },
                    color = if (done) palette.text2 else palette.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (done) {
            TagChip("已完成", color = palette.green)
        }
    }
}

@Composable
private fun kindColor(kind: String): androidx.compose.ui.graphics.Color {
    val palette = LocalPalette.current
    return when (kind) {
        "ANNIVERSARY" -> palette.warning
        "TASK", "RECORD" -> palette.green
        else -> palette.brand
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "REMINDER" -> "提醒"
    "TASK" -> "每日任务"
    "ANNIVERSARY" -> "纪念日"
    "PLAN" -> "计划"
    "PLAN_TASK" -> "子任务"
    "RECORD" -> "记一笔"
    else -> "日程"
}

private fun dateLabel(date: String, todayText: String): String {
    if (date.isBlank()) return "待安排"
    return try {
        val parsed = LocalDate.parse(date)
        val formatter = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINESE)
        val base = parsed.format(formatter)
        if (date == todayText) "今天 · $base" else base
    } catch (_: Exception) {
        date
    }
}
