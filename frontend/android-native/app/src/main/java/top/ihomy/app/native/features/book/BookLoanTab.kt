package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import java.time.LocalDate

private data class LoanEventOpen(
    val type: String,
    val editing: LoanViewEvent?,
    val target: LoanView,
    val presetPeriod: Int?,
)

private data class LoanDeleteConfirm(
    val loan: LoanView? = null,
    val event: LoanViewEvent? = null,
    val eventLoan: LoanView? = null,
)

/**
 * 贷款记录页签:与 Web `LoanRecords.vue` 对齐的完整管理页。
 * 左列贷款列表(含同组合计),右列还款进度、事件时间轴、利率分段、对比,下方还款流水线与逐月/逐年明细。
 * 所有新增/编辑/事件/删除/自动记账同步都在原生内完成,不再跳转网页。
 */
@Composable
internal fun BookLoanTab(
    reloadKey: Int,
    canReadBook: Boolean,
    canWriteBook: Boolean,
    canManage: Boolean,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var loans by remember { mutableStateOf<List<LoanItem>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var selectedKey by remember { mutableStateOf("") }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var retryTick by remember { mutableStateOf(0) }

    var editorOpen by remember { mutableStateOf(false) }
    var editingLoan by remember { mutableStateOf<LoanView?>(null) }
    var eventOpen by remember { mutableStateOf<LoanEventOpen?>(null) }
    var deleteConfirm by remember { mutableStateOf<LoanDeleteConfirm?>(null) }
    var pipelinePendingType by remember { mutableStateOf<String?>(null) }

    val cards = remember(loans, today) { loanCardViews(loans, today) }
    val groups = remember(cards) { loanGroupViews(cards) }
    val rows = remember(cards, groups) { loanListRows(cards, groups) }
    val groupNames = remember(cards) {
        cards.map { (it.groupName ?: "").trim() }.filter { it.isNotEmpty() }.distinct()
    }
    val current: LoanView? = remember(selectedKey, cards, groups) {
        if (selectedKey.isEmpty()) {
            null
        } else if (selectedKey.startsWith("g:")) {
            groups.firstOrNull { it.key == selectedKey }
        } else {
            cards.firstOrNull { it.key == selectedKey }
        }
    }
    val ledgerError = remember(cards) {
        val bad = cards.firstOrNull { !it.valid && it.ledger.error.isNotBlank() }
        if (bad != null) loanLedgerErrorText(bad.ledger.error) else ""
    }

    LaunchedEffect(reloadKey, retryTick, canReadBook, canWriteBook) {
        loading = true
        loadError = false
        var loaded: List<LoanItem> = emptyList()
        var loadedAccounts: List<BookAccount> = emptyList()
        try {
            coroutineScope {
                val loansDeferred = async { loadLoanPlans(env.api) }
                val accountsDeferred = async {
                    if (canReadBook) {
                        runCatching { env.api.get<List<BookAccount>>("/book/accounts") }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }
                loaded = loansDeferred.await()
                loadedAccounts = accountsDeferred.await()
            }
            loans = loaded
            accounts = loadedAccounts
            today = LocalDate.now()
            val newCards = loanCardViews(loaded, today)
            val newGroups = loanGroupViews(newCards)
            val newRows = loanListRows(newCards, newGroups)
            val keys = newRows.map { it.view.key }.toSet()
            if (selectedKey !in keys) {
                selectedKey = newRows.firstOrNull()?.view?.key ?: ""
            }
        } catch (_: Throwable) {
            loadError = true
        } finally {
            loading = false
        }
        if (!loadError && loaded.isNotEmpty() && canReadBook && canWriteBook) {
            val sync = runCatching { syncLoanRepays(env.api, loaded, today) }.getOrNull()
            if (sync != null) {
                if (sync.moved > 0) showToast(context, "已按新的还款账户调整 ${sync.moved} 期账目")
                if (sync.adjusted > 0) showToast(context, "已按最新贷款信息调整 ${sync.adjusted} 期账目")
                if (sync.created > 0 || sync.adjusted > 0) {
                    runCatching { loadLoanPlans(env.api) }.getOrNull()?.let { fresh ->
                        loans = fresh
                        today = LocalDate.now()
                        val c2 = loanCardViews(fresh, today)
                        val g2 = loanGroupViews(c2)
                        val r2 = loanListRows(c2, g2)
                        val keys = r2.map { it.view.key }.toSet()
                        if (selectedKey !in keys) selectedKey = r2.firstOrNull()?.view?.key ?: ""
                    }
                }
            }
        }
    }

    val reload: () -> Unit = { retryTick++ }
    val openEditor: (LoanView?) -> Unit = { loan ->
        editingLoan = loan
        editorOpen = true
    }
    val openEvent: (String, LoanViewEvent?, LoanView, Int?) -> Unit = { type, ev, target, preset ->
        if (!target.isGroup) {
            eventOpen = LoanEventOpen(type, ev, target, preset)
        }
    }

    val deleteEvent: (LoanView, LoanViewEvent) -> Unit = { target, ve ->
        val loan = target.originalLoan
        if (loan != null) {
            scope.launch {
                try {
                    val nextEvents = target.events.filter { it.id != ve.event.id }
                    env.api.put<Unit, JsonObject>("/loan/${loan.id}", loanPayload(loan, nextEvents))
                    showToast(context, "已删除")
                    deleteConfirm = null
                    reload()
                } catch (e: Throwable) {
                    showToast(context, apiMessage(e))
                }
            }
        }
    }

    val deleteLoan: (LoanView) -> Unit = { target ->
        scope.launch {
            try {
                env.api.delete<Unit>("/loan/${target.id}")
                showToast(context, "已删除")
                deleteConfirm = null
                if (selectedKey == target.key) selectedKey = ""
                reload()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    val moveEvent: (LoanView, LoanViewEvent, Int) -> Unit = { target, ve, period ->
        val loan = target.originalLoan
        val moved = minOf(period.coerceAtLeast(1), target.months.coerceAtLeast(1))
        if (loan != null && moved >= 1 && moved != ve.event.effectivePeriod) {
            scope.launch {
                try {
                    val nextEvents = target.events.map {
                        if (it.id == ve.event.id) it.copy(effectivePeriod = moved) else it
                    }
                    env.api.put<Unit, JsonObject>("/loan/${loan.id}", loanPayload(loan, nextEvents))
                    showToast(context, "已移到第 ${moved} 期后")
                    reload()
                } catch (e: Throwable) {
                    showToast(context, apiMessage(e))
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (ledgerError.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.warning.copy(alpha = 0.14f))
                    .border(1.dp, palette.warning.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "⚠", color = palette.warning, fontSize = 14.sp)
                Text(text = ledgerError, color = palette.warning, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }

        val listCard: @Composable () -> Unit = {
            LoanListCard(
                rows = rows,
                selectedKey = selectedKey,
                canManage = canManage,
                loading = loading,
                loadError = loadError,
                loansCount = loans.size,
                onSelect = { selectedKey = it },
                onAdd = { openEditor(null) },
                onRetry = reload,
            )
        }
        val rightColumn: @Composable () -> Unit = {
            val cur = current
            if (cur != null) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LoanProgressCard(
                        view = cur,
                        canManage = canManage,
                        isTablet = isTablet,
                        onEdit = { openEditor(cur) },
                        onDelete = { deleteConfirm = LoanDeleteConfirm(loan = cur) },
                    )
                    LoanTimelineCard(
                        view = cur,
                        canManage = canManage,
                        hasAccounts = accounts.isNotEmpty(),
                        canBind = canWriteBook,
                        onAddRate = { openEvent(LOAN_EVENT_RATE_CHANGE, null, cur, null) },
                        onAddPrepay = { openEvent(LOAN_EVENT_PREPAY, null, cur, null) },
                        onAddAccount = { openEvent(LOAN_EVENT_ACCOUNT_CHANGE, null, cur, null) },
                        onEventClick = { ve ->
                            if (canManage) {
                                val target = if (cur.isGroup) {
                                    cur.groupLoans.firstOrNull { it.id == ve.loanId }
                                } else {
                                    cur
                                }
                                if (target != null) openEvent(ve.event.type, ve, target, null)
                            }
                        },
                        onEventDelete = { ve ->
                            val target = if (cur.isGroup) {
                                cur.groupLoans.firstOrNull { it.id == ve.loanId }
                            } else {
                                cur
                            }
                            if (target != null) deleteConfirm = LoanDeleteConfirm(event = ve, eventLoan = target)
                        },
                    )
                    if (!cur.isGroup && cur.ledger.segments.size > 1) {
                        LoanSegmentsCard(cur, isTablet)
                    }
                    if (cur.ledger.delta != null && cur.ledger.baseline != null) {
                        LoanCompareCard(cur)
                    }
                }
            } else {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (loans.isNotEmpty()) "选择左侧贷款查看还款流水" else "还没有贷款记录",
                            color = palette.text2,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) { listCard() }
                Column(modifier = Modifier.weight(1.3f)) { rightColumn() }
            }
        } else {
            listCard()
            rightColumn()
        }

        val cur = current
        if (cur != null && cur.ledger.rows.isNotEmpty()) {
            LoanPipelineCard(
                view = cur,
                canManage = canManage,
                pendingType = pipelinePendingType,
                onPendingType = { pipelinePendingType = it },
                onOpenEvent = { type, ev, period ->
                    val target = if (ev != null && cur.isGroup) {
                        cur.groupLoans.firstOrNull { it.id == ev.loanId }
                    } else {
                        cur
                    }
                    if (target != null && !target.isGroup) {
                        openEvent(type, ev, target, period)
                    }
                },
                onMoveEvent = { ve, period ->
                    if (!cur.isGroup) moveEvent(cur, ve, period)
                },
            )
            LoanDetailCard(view = cur, isTablet = isTablet)
        }
    }

    if (editorOpen) {
        LoanEditorDialog(
            canBind = canWriteBook,
            initial = editingLoan,
            groupNames = groupNames,
            accounts = accounts,
            onDismiss = { editorOpen = false },
            onSaved = { newId ->
                editorOpen = false
                if (newId > 0) selectedKey = newId.toString()
                reload()
            },
        )
    }

    eventOpen?.let { req ->
        LoanEventDialog(
            type = req.type,
            editing = req.editing,
            target = req.target,
            presetPeriod = req.presetPeriod,
            accounts = accounts,
            onDismiss = { eventOpen = null },
            onSaved = {
                eventOpen = null
                reload()
            },
        )
    }

    deleteConfirm?.let { confirm ->
        val loanTarget = confirm.loan
        val evTarget = confirm.event
        val evLoan = confirm.eventLoan
        if (loanTarget != null) {
            EpConfirmDialog(
                title = "删除确认",
                message = "确认删除「${loanTarget.name}」？其还款流水与事件将一并删除",
                onDismiss = { deleteConfirm = null },
                onConfirm = { deleteLoan(loanTarget) },
            )
        } else if (evTarget != null && evLoan != null) {
            EpConfirmDialog(
                title = "删除确认",
                message = "确认删除该事件？还款流水将按剩余事件重算",
                onDismiss = { deleteConfirm = null },
                onConfirm = { deleteEvent(evLoan, evTarget) },
            )
        }
    }
}
