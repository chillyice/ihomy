@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.schedule

import android.os.SystemClock
import java.time.LocalDateTime
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.features.home.HomePrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.HttpClient
import top.ihomy.app.nativeclient.features.book.apiMessage
import top.ihomy.app.nativeclient.features.book.showToast
import java.time.LocalDate
import java.util.UUID

private const val QUICK_MIN_LOCK_MS = 600L
private const val QUICK_UNDO_MS = 6000L

@Composable
internal fun QuickRecordDialog(
    initialDate: String,
    initialTab: String,
    initialItemKey: String,
    initialItemName: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val scope = rememberCoroutineScope()
    val device = LocalDeviceLayout.current

    var today by remember { mutableStateOf(LocalDate.now()) }
    var day by remember { mutableStateOf(quickRecordDate(initialDate, today)) }
    val dayKey = day.toString()
    val isToday = day == today
    var chooseDate by remember { mutableStateOf(false) }
    var pickTime by remember(day) { mutableStateOf(!isToday) }
    var backfill by remember { mutableStateOf<QuickItem?>(null) }
    var failedDay by remember { mutableStateOf(false) }
    var failedReport by remember { mutableStateOf(false) }

    val userId = env.session.currentUserSnapshot()?.id
    var items by remember(userId) {
        mutableStateOf(parseQuickItems(HomePrefs.read(context, QUICK_ITEMS_LOCAL_KEY, userId)))
    }
    var presetsTouched by remember(userId) { mutableStateOf(false) }
    var tab by remember { mutableStateOf(if (initialTab == "report") "report" else "record") }
    var range by remember { mutableStateOf("7") }
    var selectedItemKey by remember { mutableStateOf(initialItemKey) }

    var dayRecords by remember { mutableStateOf<List<RecordItem>>(emptyList()) }
    var report by remember { mutableStateOf<RecordReport?>(null) }
    var reportLoading by remember { mutableStateOf(false) }
    var filterItems by remember { mutableStateOf<List<RecordItemStat>>(emptyList()) }
    var hoverIndex by remember { mutableStateOf(-1) }

    var pendingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var undoRecord by remember { mutableStateOf<RecordItem?>(null) }

    var managing by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var editingKey by remember { mutableStateOf("") }
    var editingName by remember { mutableStateOf("") }
    var pendingRemovePreset by remember { mutableStateOf<QuickItem?>(null) }

    var editingId by remember { mutableStateOf<Long?>(null) }
    var editingTime by remember { mutableStateOf("") }
    var showTimePicker by remember { mutableStateOf(false) }
    var savingTime by remember { mutableStateOf(false) }
    var pendingDeleteRecord by remember { mutableStateOf<RecordItem?>(null) }

    var daySeq by remember { mutableStateOf(0) }
    var reportSeq by remember { mutableStateOf(0) }

    val dayCounts = countRecordsByItem(dayRecords)
    val latest = dayRecords.groupBy { it.itemKey }.mapValues { (_, rows) -> rows.maxOf { it.recordedAt } }
    val filterChips = buildList {
        filterItems.forEach { add(it.itemKey to it.itemName) }
        if (selectedItemKey.isNotEmpty() && none { it.first == selectedItemKey }) {
            val name = report?.items
                ?.firstOrNull { it.itemKey == selectedItemKey }
                ?.itemName
                ?.takeIf { it.isNotEmpty() }
                ?: initialItemName.takeIf { it.isNotEmpty() }
                ?: selectedItemKey
            add(selectedItemKey to name)
        }
    }
    val lastTime = report?.lastRecordedAt
        ?.takeIf { it.isNotBlank() }
        ?.let { raw ->
            val (date, time) = splitRecordedAt(raw)
            if (date.length >= 10) "${date.substring(5)} $time" else raw
        }
        .orEmpty()

    fun loadDay() {
        failedDay = false
        val requestedDay = day.toString()
        daySeq += 1
        val seq = daySeq
        scope.launch {
            try {
                val list = env.api.get<List<RecordItem>>(
                    "/schedule/record/list",
                    mapOf("from" to requestedDay, "to" to requestedDay),
                )
                if (seq == daySeq) dayRecords = list
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (seq == daySeq) failedDay = true
            }
        }
    }

    fun loadReport() {
        reportSeq += 1
        val seq = reportSeq
        reportLoading = true
        failedReport = false
        report = null
        val endDate = day
        hoverIndex = -1
        val currentRange = range
        val key = selectedItemKey
        scope.launch {
            try {
                val (from, to) = quickRangeOf(currentRange, endDate)
                val baseQuery = mapOf("from" to from, "to" to to)
                val base = env.api.get<RecordReport>("/schedule/record/report", baseQuery)
                if (seq != reportSeq) return@launch
                filterItems = base.items
                val data = if (key.isNotEmpty()) {
                    env.api.get<RecordReport>(
                        "/schedule/record/report",
                        baseQuery + ("itemKey" to key),
                    )
                } else {
                    base
                }
                if (seq != reportSeq) return@launch
                report = data
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (seq == reportSeq) failedReport = true
            } finally {
                if (seq == reportSeq) reportLoading = false
            }
        }
    }

    fun persist(next: List<QuickItem>) {
        val clean = sanitizeQuickItems(next)
        items = clean
        presetsTouched = true
        HomePrefs.saveLocalAndRemote(
            context.applicationContext, env.scope, env, QUICK_ITEMS_LOCAL_KEY, QUICK_ITEMS_SERVER_KEY,
            ApiEnvelopeParser.json.encodeToString(clean), userId, debounceMillis = 400,
        )
    }

    fun showErr(code: String) {
        showToast(context, quickItemsErrorText(code))
    }

    fun startManage() {
        managing = true
        newName = ""
        editingKey = ""
        editingName = ""
    }

    fun onAdd() {
        val result = addQuickItem(items, newName)
        if (!result.ok) {
            showErr(result.code)
            return
        }
        newName = ""
        persist(result.items)
    }

    fun startRename(item: QuickItem) {
        editingKey = item.key
        editingName = item.name
    }

    fun cancelRename() {
        editingKey = ""
        editingName = ""
    }

    fun confirmRename(item: QuickItem) {
        val result = renameQuickItem(items, item.key, editingName)
        if (!result.ok) {
            showErr(result.code)
            return
        }
        cancelRename()
        persist(result.items)
    }

    fun switchTab(next: String) {
        if (next == tab) return
        tab = next
        if (next == "report") loadReport() else loadDay()
    }

    fun pickItem(key: String) {
        if (selectedItemKey == key) return
        selectedItemKey = key
        loadReport()
    }

    fun saveRecord(item: QuickItem, recordedAt: String? = null) {
        if (item.key in pendingKeys) return
        pendingKeys = pendingKeys + item.key
        val started = SystemClock.elapsedRealtime()
        scope.launch {
            try {
                val created = createScheduleRecord(env, item.key, item.name, recordedAt)
                if (created.id != 0L) {
                    if (splitRecordedAt(created.recordedAt).first == dayKey && dayRecords.none { it.id == created.id }) {
                        dayRecords = (dayRecords + created).sortedByDescending { it.recordedAt }
                    }
                    // 正在加载的日明细可能早于本次写入，重取后用序号挡掉旧响应。
                    loadDay()
                    if (tab == "report") loadReport()
                    onChanged()
                    undoRecord = if (created.created) created else null
                    if (!created.created) showToast(context, "已记过这笔，没有重复添加")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                val remain = (QUICK_MIN_LOCK_MS - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(0L)
                if (remain > 0L) delay(remain)
                pendingKeys = pendingKeys - item.key
            }
        }
    }

    fun undoRecordAction(record: RecordItem) {
        undoRecord = null
        scope.launch {
            try {
                env.api.delete<Unit>("/schedule/record/${record.id}")
                dayRecords = dayRecords.filter { it.id != record.id }
                loadDay()
                if (tab == "report") loadReport()
                onChanged()
                showToast(context, "已撤回")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    fun startEditTime(record: RecordItem) {
        editingId = record.id
        editingTime = record.recordedAt
    }

    fun cancelEditTime() {
        editingId = null
        editingTime = ""
    }

    fun saveTime(record: RecordItem) {
        if (editingTime.isBlank() || savingTime) return
        savingTime = true
        scope.launch {
            try {
                env.api.put<Unit, RecordTimePayload>(
                    "/schedule/record/${record.id}",
                    RecordTimePayload(editingTime),
                )
                cancelEditTime()
                showToast(context, "时间已更新")
                onChanged()
                loadDay()
                if (report != null) loadReport()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                savingTime = false
            }
        }
    }

    fun deleteRecord(record: RecordItem) {
        pendingDeleteRecord = null
        scope.launch {
            try {
                env.api.delete<Unit>("/schedule/record/${record.id}")
                if (undoRecord?.id == record.id) undoRecord = null
                showToast(context, "已删除")
                onChanged()
                loadDay()
                if (report != null) loadReport()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    LaunchedEffect(userId) {
        val remote = HomePrefs.syncRemote(context, env, QUICK_ITEMS_LOCAL_KEY, QUICK_ITEMS_SERVER_KEY, userId) {
            runCatching { ApiEnvelopeParser.json.decodeFromString<List<QuickItem>>(it) }.isSuccess
        }
        if (!presetsTouched && remote != null) items = parseQuickItems(remote)
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            val actual = LocalDate.now()
            if (actual != today) {
                if (day == today && backfill == null && pendingKeys.isEmpty()) day = actual
                today = actual
            }
        }
    }

    LaunchedEffect(day) {
        dayRecords = emptyList()
        reportSeq++
        reportLoading = false
        report = null
        filterItems = emptyList()
        cancelEditTime()
        loadDay()
        if (tab == "report") loadReport()
    }

    LaunchedEffect(undoRecord?.id) {
        val id = undoRecord?.id ?: return@LaunchedEffect
        delay(QUICK_UNDO_MS)
        if (undoRecord?.id == id) undoRecord = null
    }

    EpDialog(
        title = "记一笔",
        onDismiss = {
            undoRecord = null
            onDismiss()
        },
        width = 520.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuickTabPill(text = "记一笔", selected = tab == "record") { switchTab("record") }
                QuickTabPill(text = "报表", selected = tab == "report") { switchTab("report") }
                Spacer(Modifier.weight(1f))
                Text("仅自己可见", color = palette.text2, fontSize = 12.sp)
            }
            QuickDashedDivider()
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScheduleFormFieldButton(
                    value = if (isToday) "今天 · $dayKey" else dayKey,
                    placeholder = "选择日期", modifier = Modifier.weight(1f),
                    enabled = pendingKeys.isEmpty() && !savingTime, onClick = { chooseDate = true },
                )
                if (!isToday) EpButton(
                    text = "今天", kind = EpButtonKind.Text,
                    enabled = pendingKeys.isEmpty() && !savingTime, onClick = { day = today },
                ) else if (tab == "record" && !managing) {
                    EpButton(
                        text = if (pickTime) "记现在" else "补记", kind = EpButtonKind.Text,
                        onClick = { pickTime = !pickTime },
                    )
                }
            }
            if ((tab == "record" && failedDay) || (tab == "report" && failedReport)) {
                EpButton(
                    text = "加载失败，点此重试", kind = EpButtonKind.Text,
                    onClick = { if (tab == "report") loadReport() else loadDay() },
                )
            }

            val activeUndo = undoRecord
            if (activeUndo != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.brand.copy(alpha = 0.12f))
                        .border(1.dp, palette.brand.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "已记录「${activeUndo.itemName}」${quickEditTimeDisplay(activeUndo.recordedAt)}",
                        color = palette.text,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "撤回",
                        color = palette.brand,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable { undoRecordAction(activeUndo) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            if (tab == "record") {
                if (managing) {
                    QuickManagePanel(
                        items = items,
                        newName = newName,
                        onNewNameChange = { newName = it },
                        editingKey = editingKey,
                        editingName = editingName,
                        onEditingNameChange = { editingName = it },
                        onAdd = { onAdd() },
                        onStartRename = { startRename(it) },
                        onCancelRename = { cancelRename() },
                        onConfirmRename = { confirmRename(it) },
                        onRemove = { pendingRemovePreset = it },
                        onDone = { managing = false },
                    )
                } else {
                    if (items.isEmpty()) {
                        Text(
                            text = "还没有预设事件，点「管理事件」添加",
                            color = palette.text2,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        )
                    } else {
                        Text(
                            if (pickTime || !isToday) "补记 · 选择事件后确认时间" else "点一下，记在现在",
                            color = palette.text2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
                        )
                        items.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { item ->
                                    val pending = item.key in pendingKeys
                                    val count = dayCounts[item.key] ?: 0
                                    val last = latest[item.key]?.let(::quickTimeOf)
                                    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 12.dp)
                                    Column(
                                        modifier = Modifier.weight(1f).clip(shape)
                                            .background(if (count > 0) palette.leafWash else palette.card)
                                            .border(1.dp, palette.border, shape)
                                            .epClickable(enabled = !pending) {
                                                if (pickTime || day != LocalDate.now()) backfill = item else saveRecord(item)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .alpha(if (pending) 0.6f else 1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            item.name, fontSize = 15.sp, color = palette.text, fontWeight = FontWeight.SemiBold,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            when {
                                                pending -> "记录中…"
                                                failedDay -> "次数暂不可用"
                                                last != null -> "${count} 次 · 上次 $last"
                                                else -> "还没记录"
                                            },
                                            fontSize = 12.sp, color = if (count > 0) palette.leafInk else palette.text2,
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SectionLabel(text = if (isToday) "今日记录" else "当日记录")
                        EpButton(
                            text = "管理事件",
                            onClick = { startManage() },
                            kind = EpButtonKind.Text,
                            small = true,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (dayRecords.isEmpty()) {
                            Text(
                                text = if (failedDay) "暂时无法查看记录" else "这一天还没有记录",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            )
                        } else {
                            dayRecords.forEachIndexed { index, record ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 32.dp)
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = quickTimeOf(record.recordedAt),
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.width(44.dp),
                                    )
                                    Text(
                                        text = record.itemName,
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .semantics { contentDescription = "删除${record.itemName}" }
                                            .clip(RoundedCornerShape(7.dp))
                                            .epClickable { pendingDeleteRecord = record },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EpGlyphIcon(
                                            glyph = EpGlyph.Delete,
                                            tint = palette.danger,
                                            size = 15.dp,
                                        )
                                    }
                                }
                                if (index < dayRecords.lastIndex) QuickDashedDivider()
                            }
                        }
                    }
                }
            } else {
                // ------------------------------ 报表 ------------------------------
                val (from, to) = quickRangeOf(range, day)
                Text(
                    "$from 至 $to", fontSize = 12.sp, color = palette.text2,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("7" to "近 7 天", "30" to "近 30 天", "month" to "月初至当日").forEach { (key, label) ->
                        ChoiceChip(
                            text = label,
                            selected = range == key,
                            onClick = {
                                if (range != key) {
                                    range = key
                                    loadReport()
                                }
                            },
                        )
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
                    if (reportLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = palette.brand,
                            trackColor = palette.border.copy(alpha = 0.4f),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        text = "全部",
                        selected = selectedItemKey.isEmpty(),
                        onClick = { pickItem("") },
                    )
                    filterChips.forEach { (key, name) ->
                        ChoiceChip(
                            text = name,
                            selected = selectedItemKey == key,
                            onClick = { pickItem(key) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickKpiCard(
                        label = "总次数",
                        value = (report?.total ?: 0).toString(),
                        timeValue = false,
                        modifier = Modifier.weight(1f),
                    )
                    QuickKpiCard(
                        label = "活跃天数",
                        value = (report?.activeDays ?: 0).toString(),
                        timeValue = false,
                        modifier = Modifier.weight(1f),
                    )
                    QuickKpiCard(
                        label = "最近一次",
                        value = lastTime.ifEmpty { "—" },
                        timeValue = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                val bars = trendBars(report?.days.orEmpty())
                val peak = bars.maxOfOrNull { it.count } ?: 0
                val hoverBar = bars.getOrNull(hoverIndex)
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp).padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SectionLabel(text = "每日次数")
                    if (hoverBar != null) {
                        Text(
                            text = "${hoverBar.date} · ${hoverBar.count} 次",
                            color = palette.text2,
                            fontSize = 11.sp,
                        )
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val minColWidth = if (device.isPhone) 30.dp else 24.dp
                    val gap = 6.dp
                    val count = bars.size
                    val available = maxWidth - gap * (count - 1).coerceAtLeast(0)
                    val colWidth = if (count <= 0) minColWidth else maxOf(minColWidth, available / count.toFloat())
                    val chartScroll = rememberScrollState()
                    LaunchedEffect(bars, chartScroll.maxValue) {
                        if (bars.isNotEmpty()) chartScroll.scrollTo(chartScroll.maxValue)
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(chartScroll),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            bars.forEachIndexed { index, bar ->
                                val heightFraction = if (peak <= 0 || bar.count <= 0) {
                                    0f
                                } else {
                                    (bar.count.toFloat() / peak.toFloat()).coerceIn(0f, 1f)
                                }
                                val hoverInteraction = remember(bar.date) { MutableInteractionSource() }
                                val hovered by hoverInteraction.collectIsHoveredAsState()
                                LaunchedEffect(hovered) {
                                    if (hovered) hoverIndex = index
                                }
                                Column(
                                    modifier = Modifier
                                        .width(colWidth)
                                        .hoverable(hoverInteraction)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { hoverIndex = index },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(100.dp),
                                        contentAlignment = Alignment.BottomCenter,
                                    ) {
                                        if (heightFraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .widthIn(max = 14.dp)
                                                    .fillMaxWidth()
                                                    .height(maxOf(2.dp, 100.dp * heightFraction))
                                                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                                    .background(palette.brand),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = bar.label,
                                        color = palette.text2,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                        if (!failedReport && !reportLoading && report?.total == 0) {
                            Text(
                                text = "这段时间还没有记录",
                                color = palette.text2,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            )
                        }
                    }
                }

                SectionLabel(
                    text = "记录明细",
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                )
                val groups = groupRecordsByDay(report?.records.orEmpty())
                if (groups.isEmpty()) {
                    Text(
                        text = "还没有明细",
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    )
                } else {
                    groups.forEach { (date, records) ->
                        Text(
                            text = date,
                            color = palette.text2,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                        records.forEachIndexed { index, record ->
                            if (editingId == record.id) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 32.dp)
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ScheduleFormFieldButton(
                                        value = quickEditTimeDisplay(editingTime),
                                        time = true,
                                        placeholder = "选择时间",
                                        onClick = { if (!savingTime) showTimePicker = true },
                                        modifier = Modifier.width(148.dp),
                                        enabled = !savingTime,
                                    )
                                    Text(
                                        text = record.itemName,
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    EpButton(
                                        text = "保存",
                                        onClick = { saveTime(record) },
                                        kind = EpButtonKind.Primary,
                                        small = true,
                                        loading = savingTime,
                                        enabled = editingTime.isNotBlank() && !savingTime,
                                    )
                                    EpButton(
                                        text = "取消",
                                        onClick = { cancelEditTime() },
                                        small = true,
                                        enabled = !savingTime,
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 32.dp)
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = quickTimeOf(record.recordedAt),
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.width(44.dp),
                                    )
                                    Text(
                                        text = record.itemName,
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .epClickable { startEditTime(record) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EpGlyphIcon(
                                            glyph = EpGlyph.Edit,
                                            tint = palette.text2,
                                            size = 15.dp,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .epClickable { pendingDeleteRecord = record },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EpGlyphIcon(
                                            glyph = EpGlyph.Delete,
                                            tint = palette.danger,
                                            size = 15.dp,
                                        )
                                    }
                                }
                            }
                            if (index < records.lastIndex) QuickDashedDivider()
                        }
                    }
                }
            }
        }
    }

    if (chooseDate) {
        ScheduleDatePickerDialog(
            title = "记录日期", value = dayKey, allowClear = false, maxDate = today.toString(),
            onDismiss = { chooseDate = false },
            onConfirm = { next ->
                if (next != null && canLogDay(next, schedToday())) {
                    day = LocalDate.parse(next)
                    chooseDate = false
                } else {
                    showToast(context, "请选择今天或更早的日期")
                }
            },
        )
    }

    backfill?.let { item ->
        ScheduleTimePickerDialog(
            title = "补记${item.name} · $dayKey",
            value = java.time.LocalTime.now().toString().take(5),
            onDismiss = { backfill = null },
            onConfirm = { time ->
                val recordedAt = quickBackfillTime(day, time, LocalDateTime.now())
                if (recordedAt == null) {
                    showToast(context, "不能记录未来的时间")
                } else {
                    backfill = null
                    saveRecord(item, recordedAt)
                }
            },
        )
    }

    if (showTimePicker) {
        ScheduleDateTimePickerDialog(
            value = editingTime,
            onDismiss = { showTimePicker = false },
            onConfirm = { next ->
                val (date, time) = splitRecordedAt(next)
                val normalized = quickBackfillTime(LocalDate.parse(date), time, LocalDateTime.now())
                if (normalized == null) {
                    showToast(context, "记录时间不能晚于当前时间")
                } else {
                    editingTime = normalized
                    showTimePicker = false
                }
            },
        )
    }

    pendingRemovePreset?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "删除预设「${target.name}」？已有记录不受影响",
            onDismiss = { pendingRemovePreset = null },
            onConfirm = {
                pendingRemovePreset = null
                persist(removeQuickItem(items, target.key))
                showToast(context, "已删除")
            },
        )
    }

    pendingDeleteRecord?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除「${target.itemName}」这条记录吗？",
            onDismiss = { pendingDeleteRecord = null },
            onConfirm = { deleteRecord(target) },
        )
    }
}

@Composable
private fun QuickTabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) palette.brand.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent, shape)
            .epClickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) palette.brand else palette.text2,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun QuickKpiCard(
    label: String,
    value: String,
    timeValue: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.brand.copy(alpha = 0.05f))
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = palette.text,
            fontSize = if (timeValue) 13.sp else 18.sp,
            lineHeight = if (timeValue) 22.sp else 24.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = label,
            color = palette.text2,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun QuickManagePanel(
    items: List<QuickItem>,
    newName: String,
    onNewNameChange: (String) -> Unit,
    editingKey: String,
    editingName: String,
    onEditingNameChange: (String) -> Unit,
    onAdd: () -> Unit,
    onStartRename: (QuickItem) -> Unit,
    onCancelRename: () -> Unit,
    onConfirmRename: (QuickItem) -> Unit,
    onRemove: (QuickItem) -> Unit,
    onDone: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EpInput(
                value = newName,
                onValueChange = onNewNameChange,
                modifier = Modifier.weight(1f),
                placeholder = "输入事件名称，如：喝水",
                maxLength = MAX_QUICK_NAME_LENGTH,
                onSubmit = { onAdd() },
            )
            EpButton(
                text = "添加",
                onClick = { onAdd() },
                kind = EpButtonKind.Primary,
                small = true,
                enabled = items.size < MAX_QUICK_ITEMS,
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 250.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (items.isEmpty()) {
                Text(
                    text = "还没有预设事件，点「管理事件」添加",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            } else {
                items.forEachIndexed { index, item ->
                    val editing = editingKey == item.key
                    if (editing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 34.dp)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpInput(
                                value = editingName,
                                onValueChange = onEditingNameChange,
                                modifier = Modifier.weight(1f),
                                maxLength = MAX_QUICK_NAME_LENGTH,
                                onSubmit = { onConfirmRename(item) },
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .epClickable { onConfirmRename(item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(
                                    glyph = EpGlyph.Check,
                                    tint = palette.primary,
                                    size = 16.dp,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .epClickable { onCancelRename() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "✕", color = palette.text2, fontSize = 14.sp)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 34.dp)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = item.name,
                                color = palette.text,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .epClickable { onStartRename(item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(
                                    glyph = EpGlyph.Edit,
                                    tint = palette.text2,
                                    size = 15.dp,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .epClickable { onRemove(item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(
                                    glyph = EpGlyph.Delete,
                                    tint = palette.danger,
                                    size = 15.dp,
                                )
                            }
                        }
                    }
                    if (index < items.lastIndex) QuickDashedDivider()
                }
            }
        }
        Text(
            text = "最多 $MAX_QUICK_ITEMS 个事件；改名或删除只影响以后，不改已有记录",
            color = palette.text2,
            fontSize = 11.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            EpButton(
                text = "完成",
                onClick = onDone,
                kind = EpButtonKind.Primary,
                small = true,
            )
        }
    }
}

@Composable
private fun QuickDashedDivider() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .drawBehind {
                drawLine(
                    color = palette.border,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            },
    )
}

private fun quickEditTimeDisplay(value: String): String {
    if (value.length >= 16) {
        return "${value.substring(5, 10)} ${value.substring(11, 16)}"
    }
    return value
}

private suspend fun createScheduleRecord(
    env: AppEnvironment,
    itemKey: String,
    itemName: String,
    recordedAt: String?,
): RecordItem {
    val idempotencyKey = UUID.randomUUID().toString().replace("-", "").lowercase()
    val body = buildJsonObject {
        put("itemKey", itemKey)
        put("itemName", itemName)
        if (recordedAt != null) put("recordedAt", recordedAt)
    }.toString()
    return env.api.authorized<RecordItem> { token ->
        val request = Request.Builder()
            .url(AppConfig.apiBase.trimEnd('/') + "/schedule/record")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", idempotencyKey)
            .post(body.toRequestBody(HttpClient.JSON_MEDIA))
            .build()
        env.http.execute(request)
    }
}
