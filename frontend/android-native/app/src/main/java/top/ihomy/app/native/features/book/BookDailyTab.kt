package top.ihomy.app.nativeclient.features.book

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable

/** 未归属不是实体账户。跨月对照时即使该月没有匹配项，也只有用户能取消这个筛选。 */
internal fun retainedBookFilter(filterId: Long?, accounts: List<BookAccount>): Long? =
    filterId?.takeIf { id -> id == UNASSIGNED_FILTER || accounts.any { it.id == id } }

@Composable
internal fun BookDailyTab(
    month: String,
    onMonthChange: (String) -> Unit,
    canWrite: Boolean,
    canManage: Boolean,
    currentUserId: Long?,
    reloadKey: Int,
    initialIntent: String? = null,
    onIntentConsumed: () -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var records by remember { mutableStateOf<List<BookRecord>>(emptyList()) }
    var stats by remember { mutableStateOf(BookStats()) }
    var accounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var budgetData by remember { mutableStateOf<BookBudgetData?>(null) }
    var dataVersion by remember { mutableIntStateOf(0) }

    var activeAccountId by remember { mutableStateOf<Long?>(null) }
    var monthPickerVisible by remember { mutableStateOf(false) }
    var editorVisible by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<BookRecord?>(null) }
    var editorPrefill by remember { mutableStateOf<BookRecord?>(null) }
    var accountMgrVisible by remember { mutableStateOf(false) }
    var budgetMgrVisible by remember { mutableStateOf(false) }
    var recurringVisible by remember { mutableStateOf(false) }
    var importVisible by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<BookRecord?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var voiceBusy by remember { mutableStateOf(false) }

    val voiceAvailable = remember {
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    LaunchedEffect(month, reloadKey, dataVersion) {
        loading = true
        error = null
        try {
            val result = coroutineScope {
                val listDeferred = async { env.api.get<BookDailyResponse>("/book/list", mapOf("month" to month)) }
                val accountsDeferred = async { env.api.get<List<BookAccount>>("/book/accounts") }
                val budgetDeferred = async { env.api.get<BookBudgetData>("/book/budget", mapOf("month" to month)) }
                Triple(listDeferred.await(), accountsDeferred.await(), budgetDeferred.await())
            }
            records = result.first.records
            stats = result.first.stats
            accounts = result.second
            budgetData = result.third
            activeAccountId = retainedBookFilter(activeAccountId, accounts)
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    // 复制摘要 = 日期 · 分类 · 金额 · 备注 · 账户(与 Web copyRecordSummary 同口径)
    fun copyRecordSummary(r: BookRecord) {
        val parts = ArrayList<String>()
        parts.add(r.recordDate)
        parts.add(recordCatText(r))
        parts.add(recordAmountText(r))
        if (!r.remark.isNullOrBlank()) parts.add(r.remark)
        if (hasAccount(r)) parts.add(recordAccountText(r))
        val text = parts.filter { it.isNotBlank() }.joinToString(" · ")
        val ok = try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm == null) {
                false
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("记账摘要", text))
                true
            }
        } catch (_: Throwable) {
            false
        }
        showToast(context, if (ok) "已复制" else "复制失败，请手动复制")
    }

    fun openEditor(record: BookRecord?) {
        editingRecord = record
        editorPrefill = null
        editorVisible = true
    }

    fun handleVoiceText(raw: String) {
        voiceBusy = false
        val text = raw.trim()
        if (text.isEmpty()) {
            showToast(context, "没听清，请再说一次")
            return
        }
        val parsed = parseVoiceRecord(text)
        if (parsed == null) {
            showToast(context, "没听出金额（说的是「$text」），再说一次或手动填吧")
            return
        }
        val category = parsed.category.takeIf { it in BOOK_CATEGORIES } ?: "其他"
        editingRecord = null
        editorPrefill = BookRecord(
            type = parsed.type,
            amount = parsed.amount,
            category = category,
            remark = parsed.note.ifEmpty { text },
            recordDate = todayStr(),
        )
        editorVisible = true
    }

    fun handleVoiceError(code: String) {
        voiceBusy = false
        when (code) {
            "cancel" -> Unit
            "permission" -> showToast(context, "需要麦克风权限才能语音记账，请在系统设置里允许后重试")
            "no_match" -> showToast(context, "没听清，请再说一次")
            else -> showToast(context, "语音识别没有成功，请再说一次")
        }
    }

    val speech = remember {
        BookSpeechController(
            context = context,
            onResult = { text -> handleVoiceText(text) },
            onError = { code -> handleVoiceError(code) },
        )
    }
    DisposableEffect(speech) {
        onDispose { speech.destroy() }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            speech.start()
        } else {
            voiceBusy = false
            showToast(context, "需要麦克风权限才能语音记账，请在系统设置里允许后重试")
        }
    }

    fun onVoiceClick() {
        if (voiceBusy) return
        voiceBusy = true
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            speech.start()
        } else {
            try {
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: Throwable) {
                voiceBusy = false
                showToast(context, "需要麦克风权限才能语音记账，请在系统设置里允许后重试")
            }
        }
    }

    // 快捷入口只在权限和账户加载完成后消费一次。没有可用识别服务仍保留手动录入。
    LaunchedEffect(initialIntent, canWrite, loading, error) {
        if (initialIntent == null || loading || error != null) return@LaunchedEffect
        onIntentConsumed()
        if (!canWrite) return@LaunchedEffect
        openEditor(null)
        if (initialIntent == "voice" && voiceAvailable) onVoiceClick()
    }

    if (loading) {
        LoadingState()
    } else if (error != null) {
        ErrorState(message = error ?: "加载失败", onRetry = { dataVersion++ })
    } else {
        val filteredRecords = accountRecords(records, activeAccountId)
        val filteredGroups = groupRecordsByDate(filteredRecords)
        val isFilterActive = activeAccountId != null
        val activeFilterName = when (activeAccountId) {
            UNASSIGNED_FILTER -> "未归属"
            null -> ""
            else -> accounts.firstOrNull { it.id == activeAccountId }?.name ?: ""
        }
        val unassigned = unassignedCount(records)
        val totalBudget = budgetData?.total ?: BookBudgetTotal()
        val isBudgetOver = totalBudget.over || totalBudget.spent > totalBudget.budget
        val budgetSubline = if (totalBudget.budget > 0) {
            if (isBudgetOver) {
                "已超预算 ¥${money(totalBudget.spent - totalBudget.budget)}"
            } else {
                "预算还剩 ¥${money(totalBudget.budget - totalBudget.spent)}"
            }
        } else null
        val catRows = categoryShares(stats.categoryStats, stats.expense)

        Column(modifier = Modifier.fillMaxWidth()) {
            DailyContextBar(
                month = month,
                canWrite = canWrite,
                isTablet = isTablet,
                voiceAvailable = voiceAvailable,
                voiceBusy = voiceBusy,
                onMonthChange = onMonthChange,
                onOpenMonthPicker = { monthPickerVisible = true },
                onAdd = { openEditor(null) },
                onVoice = { onVoiceClick() },
                onRecurring = { recurringVisible = true },
                onImport = { importVisible = true },
            )

            Spacer(Modifier.height(10.dp))

            BalanceStrip(
                accounts = accounts,
                activeAccountId = activeAccountId,
                unassigned = unassigned,
                isTablet = isTablet,
                canWrite = canWrite,
                onToggleAccount = { id ->
                    activeAccountId = if (activeAccountId == id) null else id
                },
                onToggleUnassigned = {
                    activeAccountId = if (activeAccountId == UNASSIGNED_FILTER) null else UNASSIGNED_FILTER
                },
                onManageAccounts = { accountMgrVisible = true },
            )

            Spacer(Modifier.height(14.dp))

            // 统计卡:桌面 3 列;手机收入/支出并排,结余跨两列
            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BookKpiCard(
                        label = "本月收入",
                        value = "+${money(stats.income)}",
                        valueColor = palette.green,
                        modifier = Modifier.weight(1f),
                    )
                    BookKpiCard(
                        label = "本月支出",
                        value = "-${money(stats.expense)}",
                        valueColor = palette.danger,
                        modifier = Modifier.weight(1f),
                    )
                    BookKpiCard(
                        label = "结余",
                        value = money(stats.balance),
                        subline = budgetSubline,
                        subColor = if (isBudgetOver) palette.danger else palette.text3,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BookKpiCard(
                            label = "本月收入",
                            value = "+${money(stats.income)}",
                            valueColor = palette.green,
                            modifier = Modifier.weight(1f),
                        )
                        BookKpiCard(
                            label = "本月支出",
                            value = "-${money(stats.expense)}",
                            valueColor = palette.danger,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    BookKpiCard(
                        label = "结余",
                        value = money(stats.balance),
                        subline = budgetSubline,
                        subColor = if (isBudgetOver) palette.danger else palette.text3,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            val recordsCard: @Composable () -> Unit = {
                DailyRecordsCard(
                    groups = filteredGroups,
                    filteredCount = filteredRecords.size,
                    isFilterActive = isFilterActive,
                    activeFilterName = activeFilterName,
                    canEditRow = { r -> canWrite && (canManage || (currentUserId != null && r.createdBy == currentUserId)) },
                    onEdit = { r -> openEditor(r) },
                    onDelete = { r -> deleteTarget = r },
                    onCopy = { r -> copyRecordSummary(r) },
                    onClearFilter = { activeAccountId = null },
                )
            }
            val sideColumn: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    BudgetPanel(
                        data = budgetData,
                        canWrite = canWrite,
                        onManage = { budgetMgrVisible = true },
                    )
                    CategoryRankCard(rows = catRows)
                }
            }
            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(modifier = Modifier.weight(2f)) { recordsCard() }
                    Box(modifier = Modifier.weight(1f)) { sideColumn() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    recordsCard()
                    sideColumn()
                }
            }
        }
    }

    if (monthPickerVisible) {
        BookMonthPickerDialog(
            initialMonth = month,
            onDismiss = { monthPickerVisible = false },
            onPick = { picked ->
                monthPickerVisible = false
                onMonthChange(picked)
            },
        )
    }
    if (editorVisible) {
        BookRecordEditorDialog(
            record = editingRecord,
            accounts = accounts,
            prefill = editorPrefill,
            onDismiss = {
                editorVisible = false
                editingRecord = null
                editorPrefill = null
            },
            onSaved = {
                editorVisible = false
                editingRecord = null
                editorPrefill = null
                dataVersion++
            },
        )
    }
    if (accountMgrVisible) {
        AccountManagerDialog(
            onDismiss = { accountMgrVisible = false },
            onChanged = { dataVersion++ },
        )
    }
    if (budgetMgrVisible) {
        BudgetManagerDialog(
            month = month,
            onDismiss = { budgetMgrVisible = false },
            onChanged = { dataVersion++ },
        )
    }
    if (recurringVisible) {
        RecurringManagerDialog(
            onDismiss = { recurringVisible = false },
            onChanged = { dataVersion++ },
        )
    }
    if (importVisible) {
        BookCsvImportDialog(
            onDismiss = { importVisible = false },
            onImported = { dataVersion++ },
        )
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除这笔 ${plainNumberText(target.amount)} 元的账目吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                scope.launch {
                    deleting = true
                    try {
                        env.api.delete<Unit>("/book/${target.id}")
                        showToast(context, "已删除")
                        deleteTarget = null
                        dataVersion++
                    } catch (e: Throwable) {
                        showToast(context, apiMessage(e))
                    } finally {
                        deleting = false
                    }
                }
            },
            busy = deleting,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyContextBar(
    month: String,
    canWrite: Boolean,
    isTablet: Boolean,
    voiceAvailable: Boolean,
    voiceBusy: Boolean,
    onMonthChange: (String) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onAdd: () -> Unit,
    onVoice: () -> Unit,
    onRecurring: () -> Unit,
    onImport: () -> Unit,
) {
    val palette = LocalPalette.current
    val nav: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            EpButton("‹", onClick = { onMonthChange(shiftMonth(month, -1)) }, small = true, kind = EpButtonKind.Text,
                modifier = Modifier.semantics { contentDescription = "上个月" })
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .epClickable(onClick = onOpenMonthPicker)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = month,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            EpButton("›", onClick = { onMonthChange(shiftMonth(month, 1)) }, small = true, kind = EpButtonKind.Text,
                modifier = Modifier.semantics { contentDescription = "下个月" })
            if (month != todayMonth()) {
                EpButton("回到本月", onClick = { onMonthChange(todayMonth()) }, small = true, kind = EpButtonKind.Text)
            }
        }
    }
    val actions: @Composable () -> Unit = {
        if (canWrite) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EpButton("记一笔", onClick = onAdd, kind = EpButtonKind.Primary)
                if (voiceAvailable) {
                    EpButton("说一句", onClick = onVoice, loading = voiceBusy)
                }
                EpButton("周期账目", onClick = onRecurring)
                EpButton("导入 CSV", onClick = onImport)
            }
        }
    }
    if (isTablet) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            nav()
            actions()
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            nav()
            actions()
        }
    }
}

@Composable
private fun BalanceStrip(
    accounts: List<BookAccount>,
    activeAccountId: Long?,
    unassigned: Int,
    isTablet: Boolean,
    canWrite: Boolean,
    onToggleAccount: (Long) -> Unit,
    onToggleUnassigned: () -> Unit,
    onManageAccounts: () -> Unit,
) {
    val palette = LocalPalette.current
    val chips: @Composable () -> Unit = {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accounts.forEach { a ->
                AccountChip(
                    name = a.name,
                    amount = a.balance,
                    active = activeAccountId == a.id,
                    onClick = { onToggleAccount(a.id) },
                )
            }
            if (accounts.isEmpty()) {
                Text(text = "还没有账户", color = palette.text2, fontSize = 12.sp)
                if (canWrite) {
                    EpButton("新增账户", onClick = onManageAccounts, small = true, kind = EpButtonKind.Text)
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (unassigned > 0) {
                AccountChip(
                    name = "未归属 $unassigned 笔",
                    amount = null,
                    active = activeAccountId == UNASSIGNED_FILTER,
                    onClick = onToggleUnassigned,
                )
            }
            if (canWrite) {
                EpButton("管理账户", onClick = onManageAccounts, small = true)
            }
        }
    }
    EpCard(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), radius = 12.dp) {
        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) { chips() }
                actions()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                actions()
            }
        }
    }
}

@Composable
private fun AccountChip(
    name: String,
    amount: Double?,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.12f) else Color.Transparent, shape)
            .border(1.dp, if (active) palette.brand else palette.border, shape)
            .semantics { selected = active }
            .epClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = name, color = if (active) palette.text else palette.text2, fontSize = 12.sp, maxLines = 1)
        if (amount != null) {
            Text(
                text = "¥${formatYuan(amount)}",
                color = if (amount < 0) palette.danger else palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyRecordsCard(
    groups: List<DayGroup>,
    filteredCount: Int,
    isFilterActive: Boolean,
    activeFilterName: String,
    canEditRow: (BookRecord) -> Boolean,
    onEdit: (BookRecord) -> Unit,
    onDelete: (BookRecord) -> Unit,
    onCopy: (BookRecord) -> Unit,
    onClearFilter: () -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) { SectionLabel(text = "明细") }
            if (!isFilterActive) {
                Text(text = "共 $filteredCount 笔", color = palette.text2, fontSize = 12.sp)
            }
        }
        if (isFilterActive) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "只看「$activeFilterName」· $filteredCount 笔",
                    color = palette.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(text = "统计卡与预算仍是本月全部", color = palette.text3, fontSize = 11.sp)
                EpButton("清除筛选", onClick = onClearFilter, small = true, kind = EpButtonKind.Text)
            }
        }
        if (groups.isEmpty()) {
            Text(
                text = if (isFilterActive) "本月没有符合筛选条件的账目" else "本月还没有账目",
                color = palette.text3,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
            )
        } else {
            groups.forEach { group ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = dayTitle(group.date),
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (group.expense > 0) {
                                Text(
                                    text = "-${formatYuan(group.expense)}",
                                    color = palette.danger,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (group.income > 0) {
                                Text(
                                    text = "+${formatYuan(group.income)}",
                                    color = palette.green,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (group.transferCount > 0) {
                                Text(
                                    text = "转账 ${group.transferCount} 笔",
                                    color = palette.text3,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(1.dp)
                            .background(palette.border.copy(alpha = 0.5f)),
                    )
                    group.items.forEachIndexed { index, r ->
                        RecordRow(
                            record = r,
                            canEdit = canEditRow(r),
                            isLast = index == group.items.lastIndex,
                            onEdit = { onEdit(r) },
                            onDelete = { onDelete(r) },
                            onCopy = { onCopy(r) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordRow(
    record: BookRecord,
    canEdit: Boolean,
    isLast: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
) {
    val palette = LocalPalette.current
    val actionWidth = 84.dp
    val actionWidthPx = with(LocalDensity.current) { actionWidth.toPx() }
    var offsetX by remember(record.id) { mutableFloatStateOf(0f) }
    var menuOpen by remember(record.id) { mutableStateOf(false) }
    val typeColor = when (record.type) {
        "INCOME" -> palette.green
        "TRANSFER" -> palette.warning
        else -> palette.text2
    }
    val amountColor = when (record.type) {
        "INCOME" -> palette.green
        "TRANSFER" -> palette.warning
        else -> palette.danger
    }
    val tagBg = when (record.type) {
        "INCOME" -> palette.green.copy(alpha = 0.12f)
        "TRANSFER" -> palette.warning.copy(alpha = 0.14f)
        else -> palette.card2
    }
    val accountText = recordAccountText(record)
    val accountAssigned = hasAccount(record)

    Box(modifier = Modifier.fillMaxWidth()) {
        // 手势底层:右滑露「复制摘要」,左滑露「删除」(仅可改行)
        Box(modifier = Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(actionWidth)
                    .background(palette.green)
                    .epClickable {
                        offsetX = 0f
                        onCopy()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "复制摘要",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            if (canEdit) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(actionWidth)
                        .background(palette.danger)
                        .epClickable {
                            offsetX = 0f
                            onDelete()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "删除",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .background(palette.card)
                .pointerInput(record.id) {
                    detectTapGestures(
                        onTap = { if (offsetX != 0f) offsetX = 0f },
                        onLongPress = { menuOpen = true },
                    )
                }
                .pointerInput(record.id, canEdit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val minX = if (canEdit) -actionWidthPx else 0f
                            offsetX = (offsetX + dragAmount).coerceIn(minX, actionWidthPx)
                        },
                        onDragEnd = {
                            offsetX = when {
                                offsetX >= actionWidthPx * 0.5f -> actionWidthPx
                                canEdit && offsetX <= -actionWidthPx * 0.5f -> -actionWidthPx
                                else -> 0f
                            }
                        },
                        onDragCancel = { offsetX = 0f },
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(tagBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = recordCatText(record),
                        color = typeColor,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.remark?.takeIf { it.isNotBlank() } ?: record.category.ifBlank { "其他" },
                        color = palette.text,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = record.creatorName?.takeIf { it.isNotBlank() } ?: "未知成员",
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                        Text(
                            text = accountText,
                            color = if (accountAssigned) palette.text2 else palette.text3,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (accountAssigned) {
                                Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.card2.copy(alpha = 0.7f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = recordAmountText(record),
                        color = amountColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (canEdit) {
                            RecordActionButton(contentDescription = "编辑", onClick = onEdit) {
                                EpGlyphIcon(EpGlyph.Edit, tint = palette.text2, size = 15.dp)
                            }
                            RecordActionButton(contentDescription = "删除", onClick = onDelete) {
                                EpGlyphIcon(
                                    EpGlyph.Delete,
                                    tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                                    size = 15.dp,
                                )
                            }
                        }
                        Box {
                            RecordActionButton(
                                contentDescription = "更多",
                                onClick = { menuOpen = true },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = null,
                                    tint = palette.text2,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("复制摘要", color = palette.text, fontSize = 13.sp) },
                                    onClick = {
                                        menuOpen = false
                                        offsetX = 0f
                                        onCopy()
                                    },
                                )
                                if (canEdit) {
                                    DropdownMenuItem(
                                        text = { Text("编辑", color = palette.text, fontSize = 13.sp) },
                                        onClick = {
                                            menuOpen = false
                                            offsetX = 0f
                                            onEdit()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("删除", color = palette.danger, fontSize = 13.sp) },
                                        onClick = {
                                            menuOpen = false
                                            offsetX = 0f
                                            onDelete()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(1.dp)
                        .background(palette.border.copy(alpha = 0.55f)),
                )
            }
        }
    }
}

@Composable
private fun RecordActionButton(
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .epClickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun BudgetPanel(
    data: BookBudgetData?,
    canWrite: Boolean,
    onManage: () -> Unit,
) {
    val palette = LocalPalette.current
    val items = data?.items ?: emptyList()
    val total = data?.total ?: BookBudgetTotal()
    val overCount = data?.overCount ?: 0
    val unbudgeted = data?.unbudgeted ?: 0.0
    EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionLabel(text = "本月预算")
            if (canWrite) {
                EpButton("管理预算", onClick = onManage, small = true, kind = EpButtonKind.Text)
            }
        }
        if (overCount > 0) {
            Text(
                text = "$overCount 个分类超过预算",
                color = palette.danger,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (items.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "本月合计", color = palette.text, fontSize = 13.sp)
                Text(
                    text = "¥${money(total.spent)} / ¥${money(total.budget)}",
                    color = if (total.over) palette.danger else palette.text2,
                    fontSize = 13.sp,
                    fontWeight = if (total.over) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.height(6.dp))
            EpProgressBar(
                fraction = pctFraction(total.ratio),
                height = 4.dp,
                color = if (total.over) palette.danger else palette.brand,
            )
            items.forEach { item ->
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = item.category,
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "¥${money(item.spent)} / ¥${money(item.amount)}",
                            color = if (item.over) palette.danger else palette.text2,
                            fontSize = 12.sp,
                            fontWeight = if (item.over) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                    EpProgressBar(
                        fraction = pctFraction(item.ratio),
                        height = 4.dp,
                        color = if (item.over) palette.danger else palette.brand,
                    )
                    Text(
                        text = if (item.over) "超支 ¥${money(item.excess)}" else "剩余 ¥${money(item.remaining)}",
                        color = if (item.over) palette.danger else palette.text3,
                        fontSize = 11.sp,
                    )
                }
            }
        } else {
            BookEmptyText("还没有预算，设置后可按分类看花费进度")
        }
        if (unbudgeted > 0) {
            Text(
                text = "另有 ¥${money(unbudgeted)} 支出未设预算",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun CategoryRankCard(rows: List<CategoryShare>) {
    val palette = LocalPalette.current
    EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        SectionLabel(text = "支出分类")
        rows.forEach { row ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = row.category,
                        color = palette.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${formatYuan(row.total)} · ${pctText(row.share)}",
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(5.dp))
                EpProgressBar(
                    fraction = pctFraction(row.share),
                    height = 4.dp,
                    color = palette.danger,
                )
            }
        }
        if (rows.isEmpty()) {
            BookEmptyText("暂无数据")
        }
    }
}
