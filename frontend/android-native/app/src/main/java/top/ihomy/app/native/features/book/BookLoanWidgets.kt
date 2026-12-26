package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

private val LOAN_PINK = Color(0xFFC9807A)
private val LOAN_PINK_DARK = Color(0xFFE19A8C)
private val LOAN_SAGE = Color(0xFF7C8B6C)
private val LOAN_SAGE_DARK = Color(0xFF8FA080)
private val LOAN_ORANGE = Color(0xFFB06A3B)

private fun loanPink(isDark: Boolean): Color = if (isDark) LOAN_PINK_DARK else LOAN_PINK
private fun loanSage(isDark: Boolean): Color = if (isDark) LOAN_SAGE_DARK else LOAN_SAGE

@Composable
private fun LoanCardBlock(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    EpCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        radius = 12.dp,
        content = content,
    )
}

@Composable
private fun LoanHead(title: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            SectionLabel(text = title)
        }
        if (trailing != null) trailing()
    }
}

@Composable
private fun LoanHint(text: String, inline: Boolean = false, color: Color? = null, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = color ?: palette.text2,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = if (inline) modifier else modifier.fillMaxWidth().padding(top = 6.dp),
    )
}

@Composable
private fun LoanSub(text: String, color: Color? = null) {
    val palette = LocalPalette.current
    Text(text = text, color = color ?: palette.text2, fontSize = 11.sp, lineHeight = 15.sp)
}

@Composable
private fun LoanBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, color, shape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            lineHeight = 20.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Modifier.dashedBorder(color: Color, radius: Dp = 12.dp): Modifier = this.then(
    Modifier.drawBehind {
        drawRoundRect(
            color = color,
            size = size,
            cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
        )
    },
)

// ==================== 贷款列表 ====================

@Composable
internal fun LoanListCard(
    rows: List<LoanListRow>,
    selectedKey: String,
    canManage: Boolean,
    loading: Boolean,
    loadError: Boolean,
    loansCount: Int,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    onRetry: () -> Unit,
) {
    val palette = LocalPalette.current
    LoanCardBlock {
        LoanHead("贷款列表") {
            if (canManage) {
                EpButton(text = "新增贷款", onClick = onAdd, small = true, kind = EpButtonKind.Primary)
            }
        }
        if (rows.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { row ->
                    val v = row.view
                    val selected = selectedKey == v.key
                    val bg = if (selected) palette.brand.copy(alpha = 0.16f) else palette.card2
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (row.child) 16.dp else 0.dp)
                            .clip(shape)
                            .background(bg, shape)
                            .then(
                                if (row.type == "group") {
                                    Modifier.dashedBorder(palette.brand.copy(alpha = 0.55f), 12.dp)
                                } else {
                                    Modifier
                                },
                            )
                            .epClickable { onSelect(v.key) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (row.type == "group") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = v.name,
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                LoanBadge("${v.groupLoans.size} 笔合计", palette.accent)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "剩余本金 ${money(v.snapshot.balance)}",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (v.snapshot.settled) "已结清" else "下一期月供 ${money(v.snapshot.currentPayment)}",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = v.name,
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!v.accountName.isNullOrBlank()) {
                                    LoanBadge(v.accountName!!, palette.text2, Modifier.widthIn(max = 130.dp))
                                }
                                if (v.snapshot.settled) {
                                    LoanBadge("已结清", palette.brand)
                                } else {
                                    EpTag(text = loanChannelLabel(v.channel), kind = EpTagKind.Info, plain = true)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "本金 ${money(v.amount / 10000)}万元",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(text = "当前利率 ${loanRate4(v.snapshot.currentRate)}%", color = palette.text2, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (v.snapshot.settled) {
                                    Text(
                                        text = "第 ${v.snapshot.settledAt} 期结清",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Text(
                                        text = "剩余本金 ${money(v.snapshot.balance)}",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(text = "剩余 ${v.snapshot.remainingPeriods} 期", color = palette.text2, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        } else if (loadError) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "加载失败", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.width(4.dp))
                EpButton(text = "重试", onClick = onRetry, small = true, kind = EpButtonKind.Text)
            }
        } else if (loading) {
            LoadingState()
        } else {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                LoanHint("登记家庭的真实贷款，按放款、利率调整、提前还款自动算出每期还款流水")
            }
        }
        if (!canManage && loansCount > 0) {
            LoanHint("仅家长和管理成员可以修改贷款记录")
        }
    }
}

// ==================== 还款进度 ====================

@Composable
private fun LoanTile(label: String, value: String, em: String, emph: Boolean = false, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (emph) palette.brand.copy(alpha = 0.16f) else palette.card2, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = if (emph) palette.accent else palette.text,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 24.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = em, color = palette.text2, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanProgressCard(
    view: LoanView,
    canManage: Boolean,
    isTablet: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val s = view.snapshot
    val l = view.ledger
    LoanCardBlock {
        LoanHead("还款进度") {
            if (canManage && !view.isGroup) {
                EpButton(text = "编辑", onClick = onEdit, small = true)
                Spacer(Modifier.width(8.dp))
                EpButton(text = "删除", onClick = onDelete, small = true, kind = EpButtonKind.Danger, plain = true)
            } else if (view.isGroup) {
                Text(text = "合计视图；调整请在列表里点开单笔贷款操作", color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(0.7f, fill = false))
            }
        }
        Spacer(Modifier.height(14.dp))
        val tiles = listOf(
            Triple(
                if (s.settled) "已结清" else "下一期月供",
                if (s.settled) "—" else money(s.currentPayment),
                if (view.isGroup) "${view.groupLoans.size} 笔贷款合计" else "当前年利率 ${loanRate4(s.currentRate)}%",
            ) to true,
            Triple(
                "剩余本金",
                money(s.balance),
                if (s.settled) "第 ${s.settledAt} 期结清" else "剩余 ${s.remainingPeriods} 期",
            ) to false,
            Triple("已还本金", money(s.paidPrincipal), "已还利息 ${money(s.paidInterest)}") to false,
            Triple("流水利息合计", money(l.summary.totalInterest), "占本金 ${loanPercent2(l.summary.interestRatio)}") to false,
        )
        if (isTablet) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (t, emph) ->
                            LoanTile(t.first, t.second, t.third, emph, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.forEach { (t, emph) -> LoanTile(t.first, t.second, t.third, emph, Modifier.fillMaxWidth()) }
            }
        }

        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.border.copy(alpha = 0.57f)),
        )
        Spacer(Modifier.height(10.dp))

        val miniItems = ArrayList<Pair<String, String>>()
        miniItems.add("已还 / 总期数" to "${s.paidPeriods} / ${l.rows.size}")
        miniItems.add(
            "累计提前还款" to if (l.summary.prepaidTotal > 0) money(l.summary.prepaidTotal) else "—",
        )
        if (l.summary.prepayInterest > 0) miniItems.add("提前还款利息" to money(l.summary.prepayInterest))
        if (view.isGroup) {
            view.groupLoans.forEach { m -> miniItems.add(m.name to money(m.snapshot.balance)) }
        }
        if (!view.isGroup && l.firstDays != 30) miniItems.add("首期计息" to "${l.firstDays} 天")
        if (!view.isGroup && (view.firstPayment ?: 0.0) > 0) miniItems.add("首期还款额" to money(view.firstPayment))
        if (!view.isGroup) miniItems.add("还款账户" to (view.accountName?.takeIf { it.isNotBlank() } ?: "未绑定账户"))
        if (!view.isGroup && !view.contractNo.isNullOrBlank()) miniItems.add("合同编号" to view.contractNo!!)
        if (!view.isGroup && view.bookedPeriods.isNotEmpty()) miniItems.add("已自动记账 ${view.bookedPeriods.size} 期" to "")

        if (isTablet) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                miniItems.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        pair.forEach { (label, value) ->
                            LoanMiniItem(label, value, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                miniItems.forEach { (label, value) -> LoanMiniItem(label, value, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun LoanMiniItem(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f, fill = false))
        if (value.isNotEmpty()) {
            Text(text = value, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
        }
    }
}

// ==================== 事件时间轴 ====================

internal fun loanEventTitle(ev: LoanEvent): String = when (ev.type) {
    LOAN_EVENT_ACCOUNT_CHANGE -> if (ev.accountId != null) "还款账户改为 ${ev.accountName ?: "—"}" else "从此不再自动记账"
    LOAN_EVENT_RATE_CHANGE -> "利率调整为 ${loanRate4(ev.rate)}%"
    else -> "提前还款 ${money(ev.amount)} 元"
}

internal fun loanEventTag(ev: LoanEvent): String = when (ev.type) {
    LOAN_EVENT_PREPAY -> loanPrepayStrategyLabel(ev.strategy)
    else -> loanEventTypeLabel(ev.type)
}

internal fun loanEventAtLine(ev: LoanEvent): String = if (ev.type == LOAN_EVENT_ACCOUNT_CHANGE) {
    "第 ${ev.effectivePeriod} 期后（第 ${ev.effectivePeriod + 1} 期起）"
} else {
    "第 ${ev.effectivePeriod} 期还款后"
}

internal fun loanEventColor(type: String, isDark: Boolean): Color = when (type) {
    LOAN_EVENT_RATE_CHANGE -> loanPink(isDark)
    LOAN_EVENT_PREPAY -> LOAN_ORANGE
    LOAN_EVENT_ACCOUNT_CHANGE -> loanSage(isDark)
    else -> LOAN_PINK
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanTimelineCard(
    view: LoanView,
    canManage: Boolean,
    hasAccounts: Boolean,
    canBind: Boolean,
    onAddRate: () -> Unit,
    onAddPrepay: () -> Unit,
    onAddAccount: () -> Unit,
    onEventClick: (LoanViewEvent) -> Unit,
    onEventDelete: (LoanViewEvent) -> Unit,
) {
    val palette = LocalPalette.current
    LoanCardBlock {
        LoanHead("事件时间轴") {
            if (canManage && !view.isGroup) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EpButton(text = "调整利率", onClick = onAddRate, small = true)
                    EpButton(text = "提前还款", onClick = onAddPrepay, small = true)
                    if (canBind && hasAccounts) {
                        EpButton(
                            text = if (view.accountId != null) "换账户" else "绑定还款账户",
                            onClick = onAddAccount,
                            small = true,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val events = view.viewEvents
        if (events.isEmpty()) {
            LoanHint(
                "暂无利率调整、提前还款与换账户记录，流水按初始条件一直算到底；点右上角按钮或拖拽补记事件",
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column {
                events.forEachIndexed { index, ve ->
                    val ev = ve.event
                    val last = index == events.lastIndex
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(60.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(2.dp)
                                    .fillMaxWidth()
                                    .background(if (last) Color.Transparent else palette.border, RoundedCornerShape(1.dp)),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 3.dp, top = 16.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(loanEventColor(ev.type, palette.isDark)),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .epClickable {
                                    if (canBind || ev.type != LOAN_EVENT_ACCOUNT_CHANGE) onEventClick(ve)
                                }
                                .padding(vertical = 10.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = loanEventTitle(ev),
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (view.isGroup) {
                                    EpTag(text = ve.loanName, kind = EpTagKind.Default, plain = true)
                                }
                                EpTag(text = loanEventTag(ev), kind = EpTagKind.Default, plain = true)
                            }
                            Spacer(Modifier.height(2.dp))
                            val ym = periodYearMonth(view.firstPayDate, ev.effectivePeriod)
                            Text(
                                text = buildString {
                                    append(loanEventAtLine(ev))
                                    if (ym.isNotEmpty()) append("（$ym）")
                                    if (!ev.note.isNullOrBlank()) append(" · ${ev.note}")
                                },
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        if (canManage && (canBind || ev.type != LOAN_EVENT_ACCOUNT_CHANGE)) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .epClickable { onEventDelete(ve) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "✕", color = palette.text2, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== 利率分段 / 对比 ====================

@Composable
private fun LoanTableFrame(
    headers: List<Pair<String, Float>>,
    rowCount: Int,
    minWidth: Dp,
    row: @Composable RowScope.(Int) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val table: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, palette.border, shape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (palette.isDark) palette.card2 else palette.bg2.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                headers.forEach { (label, weight) ->
                    Text(
                        text = label,
                        color = palette.text2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(weight).padding(horizontal = 3.dp),
                    )
                }
            }
            for (i in 0 until rowCount) {
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border.copy(alpha = 0.6f)))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (i % 2 == 1) palette.card2.copy(alpha = 0.28f) else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = { row(i) },
                )
            }
        }
    }
    // 分屏或侧栏占宽时只让表格横滚，内部加权列始终在有限宽度里测量。
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < minWidth) {
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Box(Modifier.width(minWidth)) { table() }
            }
        } else {
            table()
        }
    }
}

@Composable
private fun RightCell(text: String, modifier: Modifier = Modifier, bold: Boolean = false, color: Color? = null) {
    val palette = LocalPalette.current
    Box(modifier = modifier.padding(horizontal = 3.dp), contentAlignment = Alignment.CenterEnd) {
        Text(
            text = text,
            color = color ?: palette.text,
            fontSize = 11.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            lineHeight = 15.sp,
        )
    }
}

@Composable
internal fun LoanSegmentsCard(view: LoanView) {
    val palette = LocalPalette.current
    LoanCardBlock {
        SectionLabel(text = "利率分段")
        Spacer(Modifier.height(14.dp))
        val segs = view.ledger.segments
        LoanTableFrame(
            headers = listOf(
                "期次范围" to 1.15f,
                "年利率" to 0.85f,
                "月供" to 1.15f,
                "利息小计" to 1.1f,
            ),
            rowCount = segs.size,
            minWidth = 520.dp,
        ) { index ->
            val row = segs[index]
            RightCell("第 ${row.fromPeriod}~${row.toPeriod} 期", Modifier.weight(1.15f))
            RightCell("${loanRate4(row.rate)}%", Modifier.weight(0.85f))
            Column(modifier = Modifier.weight(1.15f).padding(horizontal = 3.dp), horizontalAlignment = Alignment.End) {
                Text(text = money(row.payment), color = palette.text, fontSize = 11.sp)
                when {
                    row.transitionPayment != 0.0 -> LoanSub("调息当期 ${money(row.transitionPayment)}")
                    row.firstPayment != row.payment -> LoanSub("首期 ${money(row.firstPayment)}")
                }
            }
            RightCell(money(row.interest), Modifier.weight(1.1f))
        }
    }
}

@Composable
internal fun LoanCompareCard(view: LoanView) {
    val palette = LocalPalette.current
    val delta = view.ledger.delta ?: LoanDelta()
    val baseline = view.ledger.baseline ?: LoanBaseline()
    val rateImpact = delta.rateImpact
    val rateImpactText = when {
        rateImpact == 0.0 -> "—"
        else -> (if (rateImpact > 0) "+" else "") + money(rateImpact)
    }
    val rateColor = when {
        rateImpact < 0 -> palette.brand
        rateImpact > 0 -> palette.accent
        else -> palette.text
    }
    val totalDiffText = (if (delta.totalDiff > 0) "+" else "") + money(delta.totalDiff)
    LoanCardBlock {
        LoanHead("与「从未调整」对比") {
            LoanHint("同一笔贷款若利率一直不变、不提前还款的利息", inline = true, modifier = Modifier.weight(0.8f, fill = false))
        }
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card2, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(text = "利率浮动多付利息", color = palette.text2, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(text = rateImpactText, color = rateColor, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(text = "基准利息 ${money(baseline.totalInterest)}", color = palette.text2, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card2, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(text = "提前还款省下利息", color = palette.text2, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (delta.prepaySaved > 0) money(delta.prepaySaved) else "—",
                    color = palette.brand,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(text = "利息总差额 $totalDiffText", color = palette.text2, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
    }
}

// ==================== 还款流水明细 ====================

private data class LoanYearRow(
    val year: Int,
    val payment: Double,
    val principal: Double,
    val interest: Double,
    val balance: Double,
)

private fun round2Loan(v: Double): Double = Math.round(v * 100.0) / 100.0

@Composable
internal fun LoanDetailCard(view: LoanView) {
    val palette = LocalPalette.current
    val rows = view.ledger.rows
    var mode by remember { mutableStateOf("month") }
    var page by remember(view.key) { mutableIntStateOf(1) }
    var pageSize by remember { mutableIntStateOf(12) }
    val pages = max(1, ceil(rows.size.toDouble() / pageSize).toInt())
    LaunchedEffect(view.key, rows.size, pageSize) {
        page = page.coerceIn(1, pages)
    }
    val paged = rows.drop((page - 1) * pageSize).take(pageSize)
    val yearly = remember(rows) {
        val out = ArrayList<LoanYearRow>()
        var cur: LoanYearRow? = null
        for (r in rows) {
            val year = ceil(r.period / 12.0).toInt()
            if (cur == null || cur.year != year) {
                cur = LoanYearRow(year, 0.0, 0.0, 0.0, r.balance)
                out.add(cur)
            }
            cur = LoanYearRow(
                year = cur.year,
                payment = cur.payment + r.payment,
                principal = cur.principal + r.principal,
                interest = cur.interest + r.interest,
                balance = r.balance,
            )
            out[out.lastIndex] = cur
        }
        out
    }

    LoanCardBlock(modifier = Modifier.padding(top = 0.dp)) {
        LoanHead("还款流水") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(text = "按月", selected = mode == "month", onClick = { mode = "month" })
                ChoiceChip(text = "按年", selected = mode == "year", onClick = { mode = "year" })
            }
        }
        Spacer(Modifier.height(14.dp))
        if (mode == "month") {
            val headers = ArrayList<Pair<String, Float>>()
            headers.add("期次" to 0.72f)
            headers.add("年月" to 0.95f)
            if (!view.isGroup) headers.add("年利率" to 0.85f)
            headers.add("月供" to 1.15f)
            headers.add("本金" to 1.05f)
            headers.add("利息" to 1.15f)
            headers.add("剩余本金" to 1.2f)
            LoanTableFrame(
                headers = headers,
                rowCount = paged.size,
                minWidth = if (view.isGroup) 680.dp else 800.dp,
            ) { index ->
                val row = paged[index]
                Column(modifier = Modifier.weight(0.72f).padding(horizontal = 3.dp), horizontalAlignment = Alignment.End) {
                    Text(text = row.period.toString(), color = palette.text, fontSize = 11.sp)
                    if (row.days > 0) LoanSub("首期${row.days}天")
                }
                RightCell(periodYearMonth(view.firstPayDate, row.period), Modifier.weight(0.95f))
                if (!view.isGroup) RightCell("${loanRate4(row.rate)}%", Modifier.weight(0.85f))
                Column(modifier = Modifier.weight(1.15f).padding(horizontal = 3.dp), horizontalAlignment = Alignment.End) {
                    Text(
                        text = money(row.payment),
                        color = palette.text,
                        fontSize = 11.sp,
                        fontWeight = if (row.rateChanged || row.prepaid) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (row.rateChanged) LoanSub("利率调整", palette.accent)
                    if (row.prepaid) LoanSub("提前还款", palette.accent)
                }
                RightCell(money(row.principal), Modifier.weight(1.05f))
                Column(modifier = Modifier.weight(1.15f).padding(horizontal = 3.dp), horizontalAlignment = Alignment.End) {
                    Text(text = money(row.interest), color = palette.text, fontSize = 11.sp)
                    if (row.prepayInterest > 0) {
                        LoanSub("含提前还款 ${row.prepayDays} 天利息 ${money(row.prepayInterest)}", palette.accent)
                    }
                }
                RightCell(money(row.balance), Modifier.weight(1.2f))
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            ) {
                Text(text = "共 ${rows.size} 条", color = palette.text2, fontSize = 12.sp)
                listOf(12, 24, 60).forEach { size ->
                    ChoiceChip(
                        text = "$size 条/页",
                        selected = pageSize == size,
                        onClick = {
                            pageSize = size
                            page = 1
                        },
                    )
                }
                EpButton(text = "上一页", onClick = { if (page > 1) page-- }, small = true, enabled = page > 1)
                Text(text = "$page / $pages", color = palette.text, fontSize = 12.sp)
                EpButton(text = "下一页", onClick = { if (page < pages) page++ }, small = true, enabled = page < pages)
            }
        } else {
            LoanTableFrame(
                headers = listOf(
                    "年份" to 0.7f,
                    "月供" to 1.15f,
                    "本金" to 1.1f,
                    "利息" to 1.1f,
                    "剩余本金" to 1.25f,
                ),
                rowCount = yearly.size,
                minWidth = 560.dp,
            ) { index ->
                val r = yearly[index]
                RightCell(r.year.toString(), Modifier.weight(0.7f))
                RightCell(money(r.payment), Modifier.weight(1.15f))
                RightCell(money(r.principal), Modifier.weight(1.1f))
                RightCell(money(r.interest), Modifier.weight(1.1f))
                RightCell(money(r.balance), Modifier.weight(1.25f))
            }
        }
    }
}

// ==================== 还款流水线(自下而上) ====================

private data class PipeNode(
    val kind: String, // "next" / "paid" / "event" / "future"
    val period: Int,
    val row: LoanLedgerRow? = null,
    val event: LoanViewEvent? = null,
    val key: String,
    val ym: String,
    val newYear: Boolean,
)

private fun loanPipeNodes(view: LoanView): List<PipeNode> {
    val c = view
    val rows = c.ledger.rows
    if (rows.isEmpty()) return emptyList()
    val paid = c.snapshot.paidPeriods
    val evByPeriod = c.viewEvents
        .filter { it.event.type != LOAN_EVENT_ACCOUNT_CHANGE }
        .groupBy { it.event.effectivePeriod }
    data class Raw(val kind: String, val period: Int, val row: LoanLedgerRow?, val event: LoanViewEvent?)
    val raw = ArrayList<Raw>()
    if (!c.snapshot.settled && paid + 1 <= rows.size) raw.add(Raw("next", paid + 1, rows[paid], null))
    for (k in min(paid, rows.size) downTo 1) {
        evByPeriod[k]?.forEach { e -> raw.add(Raw("event", k, null, e)) }
        raw.add(Raw("paid", k, rows[k - 1], null))
    }
    val future = c.viewEvents
        .filter { it.event.effectivePeriod > paid && it.event.type != LOAN_EVENT_ACCOUNT_CHANGE }
        .sortedByDescending { it.event.effectivePeriod }
    for (e in future) raw.add(0, Raw("future", e.event.effectivePeriod, null, e))

    val out = ArrayList<PipeNode>(raw.size)
    var prevYm = ""
    for (n in raw) {
        val ev = n.event
        val key = if (ev != null) {
            "e${ev.event.id}@${ev.loanId}-${n.period}-${ev.event.type}-${ev.event.effectivePeriod}"
        } else {
            "${n.kind}-${n.period}"
        }
        val ym = periodYearMonth(c.firstPayDate, n.period)
        val newYear = prevYm.isNotEmpty() && ym.isNotEmpty() && ym.take(4) != prevYm.take(4)
        out.add(PipeNode(n.kind, n.period, n.row, ev, key, ym, newYear))
        if (ym.isNotEmpty()) prevYm = ym
    }
    return out
}

private fun pipeNodeTipPayment(view: LoanView, period: Int): LoanLedgerRow? =
    view.ledger.rows.getOrNull(period - 1)

@Composable
private fun PipeTipDialog(view: LoanView, node: PipeNode, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val rows = view.ledger.rows
    val row = node.row ?: pipeNodeTipPayment(view, node.period)
    val cum = remember(view.key, node.period) {
        round2Loan(rows.take(node.period.coerceAtMost(rows.size)).sumOf { it.interest })
    }
    EpDialog(title = "第 ${node.period} 期", onDismiss = onDismiss, width = 320.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = node.ym, color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (node.kind == "next") EpTag(text = "下一期", kind = EpTagKind.Success, plain = true)
            else if (node.kind == "future") EpTag(text = "未生效", kind = EpTagKind.Default, plain = true)
        }
        Spacer(Modifier.height(10.dp))
        if (row != null) {
            val afterPayment = rows.getOrNull(node.period)?.payment
            PipeTipRow("本期还款", money(row.payment))
            PipeTipRow("其中本金", money(row.principal))
            PipeTipRow("其中利息", money(row.interest))
            if (row.prepayInterest > 0) {
                PipeTipRow("提前还款过渡期利息", "${row.prepayDays} 天 · ${money(row.prepayInterest)}")
            }
            PipeTipRow("期末待还本金", money(row.balance), emph = true)
            PipeTipRow("剩余期数", "${max(0, rows.size - node.period)} 期")
            if (!view.isGroup) PipeTipRow("年利率", "${loanRate4(row.rate)}%")
            PipeTipRow("累计已还利息", money(cum))
            if (node.event != null && afterPayment != null) {
                Spacer(Modifier.height(6.dp))
                PipeTipRow("生效后月供", money(afterPayment))
            }
        }
        val ev = node.event?.event
        if (ev != null) {
            Spacer(Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border.copy(alpha = 0.55f)))
            Spacer(Modifier.height(8.dp))
            PipeTipRow("事件", if (ev.type == LOAN_EVENT_RATE_CHANGE) "利率调整为 ${loanRate4(ev.rate)}%" else "提前还款 ${money(ev.amount)} 元")
            if (ev.type == LOAN_EVENT_PREPAY) PipeTipRow("处理方式", loanPrepayStrategyLabel(ev.strategy))
            if (!ev.triggerDate.isNullOrBlank()) PipeTipRow("事件时间", ev.triggerDate!!)
            if (!ev.note.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(text = ev.note!!, color = palette.text2, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        if (node.kind == "future") {
            Spacer(Modifier.height(8.dp))
            Text(text = "该期还没到，金额为按当前计划的推算值", color = palette.text2, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PipeTipRow(label: String, value: String, emph: Boolean = false) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = label, color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            text = value,
            color = if (emph) palette.primary else palette.text,
            fontSize = 12.sp,
            fontWeight = if (emph) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanPipelineCard(
    view: LoanView,
    canManage: Boolean,
    pendingType: String?,
    onPendingType: (String?) -> Unit,
    onOpenEvent: (type: String, ev: LoanViewEvent?, period: Int?) -> Unit,
    onMoveEvent: (LoanViewEvent, Int) -> Unit,
) {
    val palette = LocalPalette.current
    val nodes = remember(view) { loanPipeNodes(view) }
    var moving by remember(view.key) { mutableStateOf<LoanViewEvent?>(null) }
    var tipNode by remember(view.key) { mutableStateOf<PipeNode?>(null) }
    val pink = loanPink(palette.isDark)
    val sage = loanSage(palette.isDark)

    LaunchedEffect(view.key) {
        moving = null
        onPendingType(null)
    }

    LoanCardBlock(modifier = Modifier.padding(top = 16.dp)) {
        Column {
            SectionLabel(text = "还款流水线")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "自下而上——最下方是第 1 期，最上方是下一期；圆点为期次，菱形为事件，点节点看该期待还本金，长按事件可移到别期",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
        if (canManage && !view.isGroup) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "拖到流水线上补记事件：", color = palette.text2, fontSize = 12.sp)
                PipelineChip("调整利率", pink, pendingType == LOAN_EVENT_RATE_CHANGE) {
                    moving = null
                    onPendingType(if (pendingType == LOAN_EVENT_RATE_CHANGE) null else LOAN_EVENT_RATE_CHANGE)
                }
                PipelineChip("提前还款", LOAN_ORANGE, pendingType == LOAN_EVENT_PREPAY) {
                    moving = null
                    onPendingType(if (pendingType == LOAN_EVENT_PREPAY) null else LOAN_EVENT_PREPAY)
                }
            }
        }
        if (pendingType != null || moving != null) {
            Spacer(Modifier.height(8.dp))
            val text = if (moving != null) {
                "把事件放到第 N 期后：点目标期次节点完成移动"
            } else {
                "放在第 N 期后：点下方任意期次节点选择落点"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.brand.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = text, color = palette.primary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                EpButton(
                    text = "取消",
                    onClick = {
                        moving = null
                        onPendingType(null)
                    },
                    small = true,
                    kind = EpButtonKind.Text,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            nodes.forEach { node ->
                if (node.newYear) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(palette.border.copy(alpha = 0.6f)))
                        Text(text = node.ym.take(4), color = palette.text2, fontSize = 11.sp)
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(palette.border.copy(alpha = 0.6f)))
                    }
                }
                val ev = node.event
                val isEvent = ev != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isEvent && node.kind == "future") palette.card2.copy(alpha = 0.35f)
                            else Color.Transparent,
                        )
                        .pointerInput(node.key, moving, pendingType) {
                            detectTapGestures(
                                onTap = {
                                    if (isEvent && ev != null) {
                                        if (moving != null) return@detectTapGestures
                                        if (pendingType != null && ev.event.type == pendingType) {
                                            onPendingType(null)
                                            return@detectTapGestures
                                        }
                                        if (canManage && !view.isGroup) {
                                            onOpenEvent(ev.event.type, ev, null)
                                        } else {
                                            tipNode = node
                                        }
                                    } else {
                                        if (pendingType != null) {
                                            val type = pendingType
                                            onPendingType(null)
                                            onOpenEvent(type, null, node.period)
                                        } else if (moving != null) {
                                            val m = moving
                                            moving = null
                                            if (m != null) {
                                                if (!m.event.triggerDate.isNullOrBlank()) {
                                                    onOpenEvent(m.event.type, m, node.period)
                                                } else {
                                                    onMoveEvent(m, node.period)
                                                }
                                            }
                                        } else {
                                            tipNode = node
                                        }
                                    }
                                },
                                onLongPress = {
                                    if (isEvent && ev != null && canManage && !view.isGroup && moving == null && pendingType == null) {
                                        moving = ev
                                    }
                                },
                            )
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.width(36.dp).height(28.dp)) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .width(2.dp)
                                .height(28.dp)
                                .background(palette.border.copy(alpha = 0.8f)),
                        )
                        if (isEvent) {
                            val c = if (ev!!.event.type == LOAN_EVENT_RATE_CHANGE) pink else LOAN_ORANGE
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(10.dp)
                                    .rotate(45f)
                                    .background(
                                        if (node.kind == "future") c.copy(alpha = 0.55f) else c,
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        } else {
                            val dotColor = if (node.kind == "next") sage else palette.brand
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(if (node.kind == "next") 13.dp else 10.dp)
                                    .clip(CircleShape)
                                    .background(if (node.kind == "next") dotColor else dotColor),
                            )
                        }
                    }
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isEvent && ev != null) {
                            Text(
                                text = "第 ${node.period} 期后",
                                color = palette.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val evText = if (ev.event.type == LOAN_EVENT_RATE_CHANGE) {
                                "利率调整为 ${loanRate4(ev.event.rate)}%"
                            } else {
                                "提前还款 ${money(ev.event.amount)} 元"
                            }
                            Text(text = evText, color = palette.text2, fontSize = 12.sp)
                            if (view.isGroup) EpTag(text = ev.loanName, kind = EpTagKind.Default, plain = true)
                            if (node.kind == "future") EpTag(text = "未生效", kind = EpTagKind.Default, plain = true)
                            if (!ev.event.note.isNullOrBlank()) {
                                Text(text = "· ${ev.event.note}", color = palette.text2, fontSize = 11.sp)
                            }
                        } else {
                            Text(
                                text = "第 ${node.period} 期",
                                color = palette.text,
                                fontSize = if (node.kind == "next") 13.sp else 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (node.ym.isNotEmpty()) Text(text = node.ym, color = palette.text2, fontSize = 11.sp)
                            val r = node.row
                            Text(
                                text = money(r?.payment ?: view.snapshot.currentPayment),
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                            if (r != null && r.days > 0) {
                                Text(text = "首期${r.days}天", color = palette.text2, fontSize = 11.sp)
                            }
                            if (node.kind == "next") EpTag(text = "下一期", kind = EpTagKind.Success, plain = true)
                        }
                    }
                }
            }
        }
    }

    if (tipNode != null) {
        PipeTipDialog(view, tipNode!!, onDismiss = { tipNode = null })
    }
}

@Composable
private fun PipelineChip(text: String, color: Color, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = if (active) 0.22f else 0.08f), shape)
            .border(1.dp, color.copy(alpha = if (active) 1f else 0.6f), shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(text = text, color = color, fontSize = 12.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}
