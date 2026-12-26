package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookFinanceTab(
    canWrite: Boolean,
    canManage: Boolean,
    currentUserId: Long?,
    reloadKey: Int,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<FinanceProduct>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var status by remember { mutableStateOf("HOLDING") }
    var retryTick by remember { mutableStateOf(0) }

    var editorVisible by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FinanceProduct?>(null) }
    var redeemVisible by remember { mutableStateOf(false) }
    var redeeming by remember { mutableStateOf<FinanceProduct?>(null) }
    var deleteTarget by remember { mutableStateOf<FinanceProduct?>(null) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(reloadKey, retryTick) {
        loading = true
        error = null
        try {
            val result = coroutineScope {
                val listDeferred = async { env.api.get<List<FinanceProduct>>("/finance/list") }
                val accDeferred = async { env.api.get<List<BookAccount>>("/book/accounts") }
                listDeferred.await() to accDeferred.await()
            }
            rows = result.first
            accounts = result.second
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    if (loading) {
        LoadingState()
        return
    }
    if (error != null) {
        ErrorState(message = error ?: "加载失败", onRetry = { retryTick++ })
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val summary = summarizePortfolio(rows)
    val countMap = mapOf(
        "HOLDING" to rows.count { financeDerivedStatus(it) == "HOLDING" },
        "MATURED" to rows.count { financeDerivedStatus(it) == "MATURED" },
        "REDEEMED" to rows.count { financeDerivedStatus(it) == "REDEEMED" },
        "ALL" to rows.size,
    )
    val statusChips = listOf(
        "HOLDING" to "持有中",
        "MATURED" to "已到期",
        "REDEEMED" to "已赎回",
        "ALL" to "全部",
    )
    val rank = mapOf("HOLDING" to 0, "MATURED" to 1, "REDEEMED" to 2, "CANCELLED" to 3)
    val visibleRows = rows
        .filter { status == "ALL" || financeDerivedStatus(it) == status }
        .sortedWith(
            compareBy<FinanceProduct> { rank[financeDerivedStatus(it)] ?: 9 }
                .thenBy { it.endDate?.takeIf { d -> d.isNotBlank() } ?: "9999-12-31" },
        )
    val canEditRow = { p: FinanceProduct ->
        canWrite && (canManage || (currentUserId != null && p.createdBy == currentUserId))
    }

    // 状态筛选 chips + 新增按钮
    if (isTablet) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                statusChips.forEach { (value, label) ->
                    val count = countMap[value] ?: 0
                    BookScopeChip(
                        text = if (count > 0) "$label $count" else label,
                        active = status == value,
                        onClick = { status = value },
                    )
                }
            }
            if (canWrite) {
                EpButton(
                    "记一笔理财",
                    onClick = {
                        editing = null
                        editorVisible = true
                    },
                    small = true,
                    kind = EpButtonKind.Primary,
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                statusChips.forEach { (value, label) ->
                    val count = countMap[value] ?: 0
                    BookScopeChip(
                        text = if (count > 0) "$label $count" else label,
                        active = status == value,
                        onClick = { status = value },
                    )
                }
            }
            if (canWrite) {
                EpButton(
                    "记一笔理财",
                    onClick = {
                        editing = null
                        editorVisible = true
                    },
                    small = true,
                    kind = EpButtonKind.Primary,
                )
            }
        }
    }

    // 概览 KPI 4 列 / 2×2
    val principalSub = buildString {
        append("持仓 ${summary.holdingCount} 笔")
        if (summary.dueSoonCount > 0) append(" · ${summary.dueSoonCount} 笔 30 天内到期")
    }
    val realized = summary.realized
    if (isTablet) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BookKpiCard(
                label = "持仓本金",
                value = "¥${money(summary.holdingPrincipal)}",
                subline = principalSub,
                modifier = Modifier.weight(1f),
            )
            BookKpiCard(
                label = "已计提收益",
                value = "+${money(summary.accrued)}",
                valueColor = palette.green,
                subline = "预期利息 ¥${money(summary.expected)}",
                modifier = Modifier.weight(1f),
            )
            BookKpiCard(
                label = "已实现收益",
                value = (if (realized < 0) "" else "+") + money(realized),
                valueColor = if (realized < 0) palette.danger else palette.green,
                modifier = Modifier.weight(1f),
            )
            BookKpiCard(
                label = "加权年化",
                value = summary.weightedRate?.let { "${financeNumText(it)}%" } ?: "—",
                subline = "持仓 ${summary.holdingCount} 笔",
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BookKpiCard(
                    label = "持仓本金",
                    value = "¥${money(summary.holdingPrincipal)}",
                    subline = principalSub,
                    modifier = Modifier.weight(1f),
                )
                BookKpiCard(
                    label = "已计提收益",
                    value = "+${money(summary.accrued)}",
                    valueColor = palette.green,
                    subline = "预期利息 ¥${money(summary.expected)}",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BookKpiCard(
                    label = "已实现收益",
                    value = (if (realized < 0) "" else "+") + money(realized),
                    valueColor = if (realized < 0) palette.danger else palette.green,
                    modifier = Modifier.weight(1f),
                )
                BookKpiCard(
                    label = "加权年化",
                    value = summary.weightedRate?.let { "${financeNumText(it)}%" } ?: "—",
                    subline = "持仓 ${summary.holdingCount} 笔",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    Spacer(Modifier.height(14.dp))

    if (rows.isEmpty()) {
        EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(text = "还没有理财，先记一笔吧", color = palette.text3, fontSize = 13.sp)
                if (canWrite) {
                    EpButton(
                        "记一笔理财",
                        onClick = {
                            editing = null
                            editorVisible = true
                        },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                    )
                }
            }
        }
    } else {
        FinanceCalendar(rows = rows)
        Spacer(Modifier.height(14.dp))
        if (visibleRows.isEmpty()) {
            EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                BookEmptyText("该状态下暂无理财")
            }
        } else if (isTablet) {
            visibleRows.chunked(2).forEachIndexed { index, chunk ->
                if (index > 0) Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    chunk.forEach { p ->
                        FinanceProductCard(
                            product = p,
                            canEdit = canEditRow(p),
                            modifier = Modifier.weight(1f),
                            onEdit = {
                                editing = p
                                editorVisible = true
                            },
                            onRedeem = {
                                redeeming = p
                                redeemVisible = true
                            },
                            onRemove = { deleteTarget = p },
                        )
                    }
                    if (chunk.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                visibleRows.forEach { p ->
                    FinanceProductCard(
                        product = p,
                        canEdit = canEditRow(p),
                        modifier = Modifier.fillMaxWidth(),
                        onEdit = {
                            editing = p
                            editorVisible = true
                        },
                        onRedeem = {
                            redeeming = p
                            redeemVisible = true
                        },
                        onRemove = { deleteTarget = p },
                    )
                }
            }
        }
    }

    if (editorVisible) {
        FinanceEditorDialog(
            product = editing,
            accounts = accounts,
            onDismiss = { editorVisible = false },
            onSaved = {
                editorVisible = false
                onChanged()
            },
        )
    }
    if (redeemVisible) {
        redeeming?.let { p ->
            FinanceRedeemDialog(
                product = p,
                onDismiss = { redeemVisible = false },
                onSaved = {
                    redeemVisible = false
                    onChanged()
                },
            )
        }
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除理财「${target.name}」吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                scope.launch {
                    deleting = true
                    try {
                        env.api.delete<Unit>("/finance/${target.id}")
                        showToast(context, "已删除")
                        deleteTarget = null
                        onChanged()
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

@Composable
private fun FinanceCalendar(rows: List<FinanceProduct>) {
    val palette = LocalPalette.current
    val items = upcomingMaturities(rows)
    EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        SectionLabel(text = "到期日历")
        if (items.isEmpty()) {
            BookEmptyText("未来 90 天没有到期的产品")
        } else {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items.forEach { it ->
                    val shape = RoundedCornerShape(12.dp)
                    val borderColor = when {
                        it.overdue -> palette.danger
                        it.daysLeft <= 7 -> palette.warning
                        else -> palette.border
                    }
                    val daysText = when {
                        it.daysLeft == 0L -> "今天到期"
                        it.daysLeft < 0L -> "已过期 ${-it.daysLeft} 天"
                        else -> "还有 ${it.daysLeft} 天"
                    }
                    Column(
                        modifier = Modifier
                            .width(168.dp)
                            .clip(shape)
                            .background(palette.card2)
                            .border(1.dp, borderColor, shape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(text = it.endDate, color = palette.text2, fontSize = 12.sp)
                        Text(
                            text = it.name,
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "¥${formatYuan(it.principal)}",
                                color = palette.text,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                            Text(
                                text = daysText,
                                color = when {
                                    it.overdue -> palette.danger
                                    it.daysLeft <= 7 -> palette.warning
                                    else -> palette.text2
                                },
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceProductCard(
    product: FinanceProduct,
    canEdit: Boolean,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onRedeem: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalPalette.current
    val status = financeDerivedStatus(product)
    val isRedeemed = status == "REDEEMED"
    val canRedeem = status == "HOLDING" || status == "MATURED"
    val statusKind = when (status) {
        "MATURED" -> EpTagKind.Warning
        "REDEEMED" -> EpTagKind.Success
        "CANCELLED" -> EpTagKind.Info
        else -> EpTagKind.Default
    }
    val endDate = financeEndDateOf(product)
    val openEnded = endDate == null
    val total = financeTotalDays(product) ?: 0L
    val held = financeHeldDays(product)
    val progress = Math.round(financeProgressPct(product) * 10) / 10.0
    val daysText = if (total > 0) "$held / $total 天" else "已持有 $held 天"
    val hasRate = product.annualRate != null && product.annualRate!!.isFinite()
    val rateText = if (!hasRate) "浮动收益" else "${financeNumText(product.annualRate)}%"
    val expected = financeExpectedInterest(product)
    val accrued = financeAccruedInterest(product)
    val maturity = financeMaturityAmount(product)
    val expectedText = if (expected == null) "浮动收益" else "¥${formatYuan(expected)}"
    val accruedText = if (accrued == null) "浮动收益" else "¥${formatYuan(accrued)}"
    val maturityText = if (maturity == null) "浮动收益" else "¥${formatYuan(maturity)}"
    val currentText = if (accrued == null || !product.principal.isFinite()) {
        "—"
    } else {
        "¥${formatYuan(round2(product.principal + accrued))}"
    }
    val interestValue = financeActualInterest(product) ?: 0.0
    val interestColor = if (interestValue < 0) palette.danger else palette.green
    val remain = financeRemainingDays(product)
    val overdue = remain != null && remain < 0
    val remainText = when {
        remain == null -> ""
        remain > 0 -> "剩 $remain 天"
        remain == 0L -> "今天到期"
        else -> "已过期 ${-remain} 天"
    }
    val investBooked = product.investBooked
    val redeemBooked = product.redeemBooked
    val accountText = if (product.accountId != null) {
        "资金来源：${product.accountName?.takeIf { it.isNotBlank() } ?: "未关联账户"}"
    } else {
        "未关联账户"
    }

    EpCard(modifier = modifier, padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = product.name,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    EpTag(text = financeStatusLabel(status), kind = statusKind, plain = true)
                }
                Text(
                    text = financeTypeLabel(product.productType) +
                        (product.institution?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "¥${formatYuan(product.principal)}",
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = rateText,
                    color = palette.warning,
                    fontSize = 13.sp,
                )
            }

            if (isRedeemed) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoRow("到账金额", "¥${product.redeemAmount?.let { formatYuan(it) } ?: "—"}")
                    InfoRow(
                        key = "实际收益",
                        value = "¥${formatYuan(interestValue)}",
                        valueColor = interestColor,
                    )
                    InfoRow("赎回日", product.redeemDate?.takeIf { it.isNotBlank() } ?: "—")
                }
            } else {
                if (!openEnded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            EpProgressBar(
                                fraction = (progress / 100.0).toFloat(),
                                height = 6.dp,
                                color = palette.brand,
                            )
                        }
                        Text(
                            text = daysText,
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                } else {
                    Text(text = daysText, color = palette.text2, fontSize = 12.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!openEnded) {
                        InfoRow("预期利息", expectedText)
                    }
                    InfoRow("已计提", accruedText)
                    InfoRow(
                        key = if (openEnded) "当前本息" else "到期本息",
                        value = if (openEnded) currentText else maturityText,
                    )
                }
                Text(
                    text = if (endDate == null) {
                        if (hasRate) "活期 · 无固定到期日" else "无固定到期日"
                    } else {
                        "到期 $endDate · $remainText"
                    },
                    color = if (overdue) palette.warning else palette.text2,
                    fontSize = 12.sp,
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth().height(1.dp)
                    .background(palette.border.copy(alpha = 0.6f)),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = accountText,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (product.accountId != null) {
                        EpTag(
                            text = if (investBooked) "已转出" else "未记账",
                            kind = if (investBooked) EpTagKind.Success else EpTagKind.Info,
                            plain = true,
                        )
                    }
                    if (redeemBooked) {
                        EpTag(text = "已转回", kind = EpTagKind.Success, plain = true)
                    }
                }
            }
            if (canEdit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canRedeem) {
                        EpButton("赎回", onClick = onRedeem, small = true, kind = EpButtonKind.Primary, plain = true)
                    }
                    EpButton("编辑", onClick = onEdit, small = true, kind = EpButtonKind.Text)
                    EpButton("删除", onClick = onRemove, small = true, kind = EpButtonKind.DangerText)
                }
            }
        }
    }
}

@Composable
private fun InfoRow(key: String, value: String, valueColor: Color? = null) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = key, color = palette.text2, fontSize = 13.sp)
        Text(
            text = value,
            color = valueColor ?: palette.text,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun FinanceToggleRow(
    checked: Boolean,
    text: String,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .epClickable(enabled = enabled, onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(18.dp)
                .clip(shape)
                .background(if (checked && enabled) palette.brand else Color.Transparent)
                .border(1.dp, if (!enabled) palette.border else if (checked) palette.brand else palette.text3, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    color = if (enabled) palette.brandText else palette.text3,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            text = text,
            color = if (enabled) palette.text else palette.text3,
            fontSize = 13.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinanceEditorDialog(
    product: FinanceProduct?,
    accounts: List<BookAccount>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val scope = rememberCoroutineScope()
    val isEdit = product != null

    var name by remember(product) { mutableStateOf(product?.name ?: "") }
    var productType by remember(product) { mutableStateOf(product?.productType?.takeIf { it.isNotBlank() } ?: "DEPOSIT") }
    var institution by remember(product) { mutableStateOf(product?.institution ?: "") }
    var accountId by remember(product) { mutableStateOf(product?.accountId) }
    var principal by remember(product) {
        mutableStateOf(product?.principal?.let { financeNumText(it) } ?: "")
    }
    var annualRate by remember(product) {
        mutableStateOf(product?.annualRate?.let { financeNumText(it) } ?: "")
    }
    var interestMode by remember(product) {
        mutableStateOf(product?.interestMode?.takeIf { it.isNotBlank() } ?: "BY_MONTH")
    }
    var dayCount by remember(product) { mutableStateOf(if (product?.dayCount == 360) 360 else 365) }
    var termMonths by remember(product) { mutableStateOf(product?.termMonths?.toString() ?: "") }
    var startDate by remember(product) { mutableStateOf(product?.startDate?.takeIf { it.isNotBlank() } ?: todayStr()) }
    var endDate by remember(product) { mutableStateOf(product?.endDate ?: "") }
    var riskLevel by remember(product) { mutableStateOf(product?.riskLevel ?: "") }
    var note by remember(product) { mutableStateOf(product?.note ?: "") }
    var bookInvestTransfer by remember(product) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val principalValue = principal.trim().toDoubleOrNull()
    val rateValue = annualRate.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val termValue = termMonths.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val temp = FinanceProduct(
        name = name,
        productType = productType,
        principal = principalValue ?: 0.0,
        annualRate = rateValue,
        interestMode = interestMode,
        dayCount = dayCount,
        termMonths = termValue,
        startDate = startDate.trim(),
        endDate = endDate.trim().takeIf { it.isNotEmpty() },
    )
    val trialInterest = if (principalValue != null && principalValue > 0) financeExpectedInterest(temp) else null
    val trialMaturity = if (trialInterest != null) financeMaturityAmount(temp) ?: (principalValue ?: 0.0) else null
    val trialDays = financeTotalDays(temp)
    val trialAnnualized = if (
        trialInterest != null && trialDays != null && trialDays > 0 && principalValue != null && principalValue > 0
    ) {
        round2((trialInterest / principalValue / (trialDays.toDouble() / financeDayCount(temp))) * 100)
    } else null
    val derivedEnd = if (endDate.isBlank()) financeEndDateOf(temp) else null

    val save: () -> Unit = save@{
        if (saving) return@save
        if (name.trim().isEmpty()) {
            showToast(context, "请填写产品名称")
            return@save
        }
        if (principalValue == null || principalValue <= 0) {
            showToast(context, "请填写本金")
            return@save
        }
        val start = startDate.trim().take(10)
        if (parseDate(start) == null) {
            showToast(context, "请选择起息日")
            return@save
        }
        val end = endDate.trim().take(10)
        if (end.isNotEmpty() && (parseDate(end) == null || end < start)) {
            showToast(context, "到期日不能早于起息日")
            return@save
        }
        if (annualRate.trim().isNotEmpty() && (rateValue == null || rateValue < 0)) {
            showToast(context, "请填写正确的年化利率")
            return@save
        }
        if (termMonths.trim().isNotEmpty() && (termValue == null || termValue < 0)) {
            showToast(context, "请填写正确的期限（月）")
            return@save
        }
        val payload = jsonObjectOf {
            put("name", jsonString(name.trim()))
            put("productType", jsonString(productType))
            put("institution", jsonString(institution.trim()))
            put("accountId", JsonPrimitive(accountId ?: 0L))
            put("principal", JsonPrimitive(principalValue))
            putNullable(this, "annualRate", rateValue?.let { JsonPrimitive(it) })
            put("interestMode", jsonString(interestMode))
            put("dayCount", JsonPrimitive(dayCount))
            put("termMonths", JsonPrimitive(termValue ?: 0))
            put("startDate", jsonString(start))
            putNullable(this, "endDate", end.takeIf { it.isNotEmpty() }?.let { jsonString(it) })
            put("riskLevel", jsonString(riskLevel.trim()))
            put("note", jsonString(note.trim()))
            if (!isEdit) {
                put("bookInvestTransfer", jsonBool(bookInvestTransfer && accountId != null))
            }
        }
        scope.launch {
            saving = true
            try {
                if (product != null) {
                    env.api.put<Unit, JsonObject>("/finance/${product.id}", payload)
                } else {
                    env.api.post<Unit, JsonObject>("/finance", payload)
                }
                showToast(context, "保存成功")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (isEdit) "编辑" else "记一笔理财",
        onDismiss = { if (!saving) onDismiss() },
        width = 640.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("产品名称") {
            EpInput(
                value = name,
                onValueChange = { name = it },
                placeholder = "如：招行3年期大额存单",
                maxLength = 100,
            )
        }
        EpField("产品类型") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FINANCE_TYPES.forEach { tp ->
                    ChoiceChip(
                        text = financeTypeLabel(tp),
                        selected = productType == tp,
                        onClick = { productType = tp },
                    )
                }
            }
        }
        EpField("银行/平台") {
            EpInput(
                value = institution,
                onValueChange = { institution = it },
                placeholder = "如：招商银行（可选）",
                maxLength = 60,
            )
        }
        EpField("资金账户") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(
                    text = "不关联账户",
                    selected = accountId == null,
                    onClick = {
                        accountId = null
                        bookInvestTransfer = false
                    },
                )
                accounts.forEach { a ->
                    ChoiceChip(
                        text = a.name,
                        selected = accountId == a.id,
                        onClick = {
                            if (!isEdit && accountId == null) bookInvestTransfer = true
                            accountId = a.id
                        },
                    )
                }
            }
        }
        EpField("本金") {
            EpInput(
                value = principal,
                onValueChange = { principal = it.filter { ch -> ch.isDigit() || ch == '.' } },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("年化利率（%）") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EpInput(
                    value = annualRate,
                    onValueChange = { annualRate = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    placeholder = "浮动收益",
                    keyboardType = KeyboardType.Decimal,
                )
                Text(
                    text = "不填年化即为浮动收益（基金等）",
                    color = palette.text3,
                    fontSize = 11.sp,
                )
            }
        }
        EpField("计息方式") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                INTEREST_MODES.forEach { m ->
                    ChoiceChip(
                        text = interestModeLabel(m),
                        selected = interestMode == m,
                        onClick = { interestMode = m },
                    )
                }
            }
        }
        EpField("期限（月）") {
            EpInput(
                value = termMonths,
                onValueChange = { termMonths = it.filter { ch -> ch.isDigit() } },
                placeholder = "空 = 活期",
                keyboardType = KeyboardType.Number,
            )
        }
        if (interestMode != "BY_MONTH") {
            EpField("计息基准") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(365, 360).forEach { d ->
                        ChoiceChip(
                            text = "$d 天",
                            selected = dayCount == d,
                            onClick = { dayCount = d },
                        )
                    }
                }
            }
        }
        EpField("起息日") {
            BookDateField(value = startDate, onChange = { startDate = it })
        }
        EpField("到期日") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BookDateField(
                    value = endDate,
                    onChange = { endDate = it },
                    placeholder = "留空按期限推算",
                    optional = true,
                )
                if (derivedEnd != null) {
                    Text(
                        text = "留空按期限推算：$derivedEnd",
                        color = palette.text3,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        EpField("风险等级") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(
                    text = "可选",
                    selected = riskLevel.isBlank(),
                    onClick = { riskLevel = "" },
                )
                RISK_LEVELS.forEach { r ->
                    ChoiceChip(
                        text = r,
                        selected = riskLevel == r,
                        onClick = { riskLevel = r },
                    )
                }
            }
        }
        EpField("备注") {
            EpInput(
                value = note,
                onValueChange = { note = it },
                placeholder = "如：到期自动续存（可选）",
                maxLength = 500,
            )
        }
        if (!isEdit) {
            FinanceToggleRow(
                checked = bookInvestTransfer && accountId != null,
                text = "同时从账户记一笔买入转出",
                enabled = accountId != null,
                onToggle = { bookInvestTransfer = !bookInvestTransfer },
            )
            Text(
                text = "勾选后账户余额减少本金，账本里记为转出（不算支出）",
                color = palette.text3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        // 实时试算
        val trialShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(trialShape)
                .background(palette.card2)
                .border(1.dp, palette.border, trialShape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (trialInterest != null && trialMaturity != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrialCell("预期利息", "¥${formatYuan(trialInterest)}", Modifier.weight(1f))
                    TrialCell("到期本息", "¥${formatYuan(trialMaturity)}", Modifier.weight(1f))
                    TrialCell(
                        "折合年化",
                        trialAnnualized?.let { "${financeNumText(it)}%" } ?: "浮动收益",
                        Modifier.weight(1f),
                    )
                }
            } else {
                Text(
                    text = "填好本金、年化与日期后这里实时试算",
                    color = palette.text3,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun TrialCell(key: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = key, color = palette.text2, fontSize = 11.sp)
        Text(text = value, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinanceRedeemDialog(
    product: FinanceProduct,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val principal = if (product.principal.isFinite()) product.principal else 0.0
    val accrued = financeAccruedInterest(product)
    val initialAmount = round2(principal + (accrued ?: 0.0))

    var redeemDate by remember(product) { mutableStateOf(todayStr()) }
    var redeemAmount by remember(product) { mutableStateOf(financeNumText(initialAmount)) }
    var actualInterest by remember(product) { mutableStateOf(financeNumText(round2(initialAmount - principal))) }
    var bookRedeemTransfer by remember(product) {
        mutableStateOf(product.accountId != null && !product.redeemBooked)
    }
    var bookInterest by remember(product) {
        mutableStateOf(product.accountId != null && !product.interestBooked)
    }
    var saving by remember { mutableStateOf(false) }

    val parsedAmount = redeemAmount.trim().toDoubleOrNull()
    val parsedActual = actualInterest.trim().toDoubleOrNull() ?: 0.0

    val save: () -> Unit = save@{
        if (saving) return@save
        if (parseDate(redeemDate.trim()) == null) {
            showToast(context, "请选择赎回日")
            return@save
        }
        if (parsedAmount == null || parsedAmount < 0) {
            showToast(context, "请填写到账金额")
            return@save
        }
        val payload = jsonObjectOf {
            put("name", jsonString(product.name))
            put("status", jsonString("REDEEMED"))
            put("redeemDate", jsonString(redeemDate.trim().take(10)))
            put("redeemAmount", JsonPrimitive(parsedAmount))
            put("actualInterest", JsonPrimitive(parsedActual))
            put("bookRedeemTransfer", jsonBool(bookRedeemTransfer))
            put("bookInterest", jsonBool(bookInterest))
        }
        scope.launch {
            saving = true
            try {
                env.api.put<Unit, JsonObject>("/finance/${product.id}", payload)
                showToast(context, "保存成功")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = "赎回「${product.name}」",
        onDismiss = { if (!saving) onDismiss() },
        width = 520.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("确认赎回", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        val sumShape = RoundedCornerShape(12.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .clip(sumShape)
                .background(palette.card2)
                .border(1.dp, palette.border, sumShape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("本金", color = palette.text2, fontSize = 12.sp)
                Text("¥${formatYuan(principal)}", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("已计提", color = palette.text2, fontSize = 12.sp)
                Text(
                    text = if (accrued == null) "浮动收益" else "+¥${formatYuan(accrued)}",
                    color = palette.green,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        EpField("赎回日") {
            BookDateField(value = redeemDate, onChange = { redeemDate = it })
        }
        EpField("到账金额") {
            EpInput(
                value = redeemAmount,
                onValueChange = { next ->
                    redeemAmount = next.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' }
                    val v = redeemAmount.trim().toDoubleOrNull()
                    if (v != null) {
                        actualInterest = financeNumText(round2(v - principal))
                    }
                },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("实际收益") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EpInput(
                    value = actualInterest,
                    onValueChange = { actualInterest = it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' } },
                    placeholder = "0.00",
                    keyboardType = KeyboardType.Decimal,
                )
                Text(text = "可为负（亏损）", color = palette.text3, fontSize = 11.sp)
            }
        }

        if (product.accountId == null) {
            Text(
                text = "未关联资金账户，无法自动记账",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        } else {
            if (!product.redeemBooked) {
                FinanceToggleRow(
                    checked = bookRedeemTransfer,
                    text = "把本金转回资金账户",
                    onToggle = { bookRedeemTransfer = !bookRedeemTransfer },
                )
            } else {
                EpTag(text = "该笔赎回已记过账", kind = EpTagKind.Success, plain = true)
                Spacer(Modifier.height(6.dp))
            }
            if (!product.interestBooked) {
                FinanceToggleRow(
                    checked = bookInterest,
                    text = "把收益记一笔收入",
                    onToggle = { bookInterest = !bookInterest },
                )
                if (parsedActual < 0) {
                    Text(
                        text = "收益为负时记为支出",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            } else {
                EpTag(text = "收益已入账", kind = EpTagKind.Success, plain = true)
            }
        }
    }
}

private fun financeNumText(value: Double?): String {
    val n = value ?: return ""
    if (!n.isFinite()) return ""
    return if (n == n.toLong().toDouble()) n.toLong().toString() else n.toString()
}
