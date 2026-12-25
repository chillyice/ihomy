package top.ihomy.app.nativeclient.features.book

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookLedgerTab(
    reloadKey: Int,
    canSeeNetWorth: Boolean,
    onPickMonth: (String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val context = LocalContext.current

    var scope by remember { mutableStateOf("ALL") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var ledger by remember { mutableStateOf<BookLedgerData?>(null) }
    var accounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var expandedYear by remember { mutableStateOf<Int?>(null) }
    var retryTick by remember { mutableStateOf(0) }

    // 净资产三项:账户资金(随总账加载)+ 理财持仓本金 + 贷款剩余本金;null = 未取到 → 整张卡不渲染
    var investPrincipal by remember { mutableStateOf(0.0) }
    var loanRemaining by remember { mutableStateOf<Double?>(null) }
    var pendingCsvText by remember { mutableStateOf<String?>(null) }

    val csvSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val text = pendingCsvText
        pendingCsvText = null
        if (uri != null && text != null) {
            try {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("无法写入文件")
                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    LaunchedEffect(scope, reloadKey, retryTick) {
        loading = true
        error = null
        try {
            val query = if (scope == "ALL") emptyMap() else mapOf("year" to scope)
            val result = coroutineScope {
                val ledgerDeferred = async { env.api.get<BookLedgerData>("/book/ledger", query) }
                val accountsDeferred = async { env.api.get<List<BookAccount>>("/book/accounts") }
                ledgerDeferred.await() to accountsDeferred.await()
            }
            val data = result.first
            ledger = data
            accounts = result.second
            val years = data.byYear.map { it.year }
            expandedYear = if (scope == "ALL") years.lastOrNull() else scope.toIntOrNull()
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    // 净资产与总账范围无关,只在进入页签/整页刷新时取一次(与 Web loadNetWorth 同口径)
    LaunchedEffect(reloadKey, canSeeNetWorth) {
        if (!canSeeNetWorth) {
            loanRemaining = null
            return@LaunchedEffect
        }
        try {
            val result = coroutineScope {
                val financeDeferred = async { env.api.get<List<FinanceProduct>>("/finance/list") }
                val loanDeferred = async { env.api.get<List<LoanItem>>("/loan/list") }
                financeDeferred.await() to loanDeferred.await()
            }
            investPrincipal = summarizePortfolio(result.first).holdingPrincipal
            loanRemaining = totalRemainingPrincipal(result.second)
        } catch (_: Throwable) {
            loanRemaining = null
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

    val data = ledger ?: BookLedgerData()
    val totals = data.totals
    val hasRecords = totals.count > 0 || totals.transferCount > 0
    val unassigned = data.unassigned.count
    val fundTotal = sumBalances(accounts)
    val scopeChips = buildList {
        add("ALL" to "全部")
        data.years.forEach { y -> add(y.toString() to "$y 年") }
    }
    val spanText = if (!totals.firstDate.isNullOrBlank() && !totals.lastDate.isNullOrBlank()) {
        "跨度 ${totals.firstDate} ~ ${totals.lastDate}"
    } else ""
    val transferNote = if (totals.transferCount > 0) "另有 ${totals.transferCount} 笔转账，不计入结余" else null

    val tableYears = if (scope == "ALL") {
        data.byYear
    } else {
        val year = scope.toIntOrNull() ?: 0
        val found = data.byYear.firstOrNull { it.year == year }
        listOf(
            found ?: LedgerYearRow(
                year = year,
                opening = data.opening,
                closing = data.opening,
            ),
        )
    }
    val baseOpening = data.opening
    val monthsByYear: Map<Int, List<MonthFill>> = tableYears.associate { y ->
        val filled = fillMonths(data.byMonth, y.year)
        val empty = filled.all { it.income == 0.0 && it.expense == 0.0 }
        y.year to if (empty) {
            filled.map { it.copy(opening = baseOpening, closing = baseOpening) }
        } else {
            filled
        }
    }

    val trendRows: List<TrendRow> = if (scope == "ALL") {
        data.byYear.map { r ->
            TrendRow(key = "y${r.year}", label = r.year.toString(), income = r.income, expense = r.expense)
        }
    } else {
        val year = scope.toIntOrNull() ?: 0
        fillMonths(data.byMonth, year).map { m ->
            TrendRow(
                key = m.month,
                label = (m.month.substringAfter("-").toIntOrNull() ?: 0).toString(),
                income = m.income,
                expense = m.expense,
            )
        }
    }

    val yoyRows: List<YoyRow> = if (data.byYear.size < 2) {
        emptyList()
    } else {
        data.byYear.mapIndexed { index, r ->
            YoyRow(
                year = r.year,
                income = if (index > 0) yoy(r.income, data.byYear[index - 1].income) else null,
                expense = if (index > 0) yoy(r.expense, data.byYear[index - 1].expense) else null,
            )
        }.reversed()
    }

    val expenseCats = withShare(data.expenseByCategory)
    val incomeCats = withShare(data.incomeByCategory)

    // 导出:与 Web csvRows/exportCsv 同口径,每个年行 + 该年 12 个月(不受展开状态影响)
    val exportCsv: () -> Unit = {
        val rows = buildList {
            data.byYear.forEach { y ->
                add(CsvExportRow("${y.year} 年", y.income, y.expense, y.balance, y.count, y.opening, y.closing))
                fillMonths(data.byMonth, y.year).forEach { m ->
                    add(CsvExportRow(m.month, m.income, m.expense, m.balance, m.count, m.opening, m.closing))
                }
            }
        }
        val header = listOf("期间", "收入", "支出", "结余", "笔数", "期初", "期末")
        val scopeLabel = if (scope == "ALL") "全部" else "$scope 年"
        pendingCsvText = buildLedgerCsv(rows, header)
        csvSaver.launch(ledgerCsvFilename(scopeLabel))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 范围 chips + 导出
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
                    scopeChips.forEach { (value, label) ->
                        BookScopeChip(
                            text = label,
                            active = scope == value,
                            onClick = { if (scope != value) scope = value },
                        )
                    }
                }
                EpButton(
                    "导出 CSV",
                    onClick = exportCsv,
                    small = true,
                    enabled = hasRecords,
                )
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
                    scopeChips.forEach { (value, label) ->
                        BookScopeChip(
                            text = label,
                            active = scope == value,
                            onClick = { if (scope != value) scope = value },
                        )
                    }
                }
                EpButton(
                    "导出 CSV",
                    onClick = exportCsv,
                    small = true,
                    enabled = hasRecords,
                )
            }
        }

        if (!hasRecords) {
            EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                BookEmptyText("还没有任何账目，先去记账本记一笔")
            }
            return@Column
        }

        // KPI 4 列(桌面) / 2×2(手机)
        val kpis: @Composable () -> Unit = {
            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BookKpiCard(
                        label = "累计收入",
                        value = "+${money(totals.income)}",
                        valueColor = palette.green,
                        modifier = Modifier.weight(1f),
                    )
                    BookKpiCard(
                        label = "累计支出",
                        value = "-${money(totals.expense)}",
                        valueColor = palette.danger,
                        modifier = Modifier.weight(1f),
                    )
                    BookKpiCard(
                        label = "累计结余",
                        value = money(totals.balance),
                        modifier = Modifier.weight(1f),
                    )
                    BookKpiCard(
                        label = "收支笔数",
                        value = totals.count.toString(),
                        subline = listOfNotNull(spanText.takeIf { it.isNotEmpty() }, transferNote).joinToString("\n").ifEmpty { null },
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
                            label = "累计收入",
                            value = "+${money(totals.income)}",
                            valueColor = palette.green,
                            modifier = Modifier.weight(1f),
                        )
                        BookKpiCard(
                            label = "累计支出",
                            value = "-${money(totals.expense)}",
                            valueColor = palette.danger,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BookKpiCard(
                            label = "累计结余",
                            value = money(totals.balance),
                            modifier = Modifier.weight(1f),
                        )
                        BookKpiCard(
                            label = "收支笔数",
                            value = totals.count.toString(),
                            subline = listOfNotNull(spanText.takeIf { it.isNotEmpty() }, transferNote).joinToString("\n").ifEmpty { null },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        kpis()

        Spacer(Modifier.height(14.dp))

        val leftColumn: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 趋势
                EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                    SectionLabel(text = "收支趋势")
                    Spacer(Modifier.height(4.dp))
                    BookTrendChart(rows = trendRows)
                }
                // 月度总账
                EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                    SectionLabel(text = "月度总账")
                    Spacer(Modifier.height(6.dp))
                    MonthlyLedgerTable(
                        years = tableYears,
                        monthsByYear = monthsByYear,
                        expandedYear = expandedYear,
                        onToggleYear = { year ->
                            expandedYear = if (expandedYear == year) null else year
                        },
                        onPickMonth = onPickMonth,
                    )
                }
            }
        }
        val rightColumn: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 年度同比
                EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                    SectionLabel(text = "年度同比")
                    if (yoyRows.isEmpty()) {
                        BookEmptyText("跨年后才有同比")
                    } else {
                        yoyRows.forEach { r ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "${r.year} 年",
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                )
                                YoyCell(kind = "income", value = r.income)
                                YoyCell(kind = "expense", value = r.expense)
                            }
                        }
                    }
                }
                // 支出构成
                CompositionCard(title = "支出构成", rows = expenseCats, color = palette.danger)
                // 收入构成
                CompositionCard(title = "收入构成", rows = incomeCats, color = palette.green)
                // 成员收支
                EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                    SectionLabel(text = "成员收支")
                    if (data.byMember.isEmpty()) {
                        BookEmptyText("本范围还没有成员数据")
                    } else {
                        data.byMember.forEach { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = m.name.ifBlank { "成员 ${m.userId}" },
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "+${money(m.income)}",
                                    color = palette.green,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = "-${money(m.expense)}",
                                    color = palette.danger,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(2f)) { leftColumn() }
                Box(modifier = Modifier.weight(1f)) { rightColumn() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                leftColumn()
                rightColumn()
            }
        }

        // 净资产:账户资金 + 理财持仓 − 贷款剩余本金(只有取到贷款剩余本金才渲染)
        val netDebt = loanRemaining
        if (netDebt != null) {
            Spacer(Modifier.height(14.dp))
            val netWorthValue = netWorth(fundTotal, investPrincipal, netDebt)
            EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
                SectionLabel(text = "净资产")
                val cols = if (isTablet) 4 else 2
                val items = listOf(
                    NetWorthData("账户资金", "¥${money(fundTotal)}", false, false),
                    NetWorthData("理财持仓", "¥${money(investPrincipal)}", false, false),
                    NetWorthData("贷款剩余本金", "−¥${money(netDebt)}", netDebt > 0, false),
                    NetWorthData("净资产", "¥${money(netWorthValue)}", false, true),
                )
                items.chunked(cols).forEachIndexed { chunkIndex, chunk ->
                    if (chunkIndex > 0) Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        chunk.forEach { item ->
                            NetWorthTile(item = item, modifier = Modifier.weight(1f))
                        }
                        repeat(cols - chunk.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "净资产 = 账户资金 + 理财持仓本金 − 贷款剩余本金；房产、车辆等未记账资产不计入。",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // 资金分布
        EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
            SectionLabel(text = "资金分布")
            if (accounts.isEmpty()) {
                BookEmptyText("还没有账户，去记账本新建一个吧")
            } else {
                Spacer(Modifier.height(8.dp))
                val cols = if (isTablet) 3 else 2
                val items = accounts.map { FundItemData(it.name, accountTypeLabel(it.accountType), it.balance, false) } +
                    FundItemData("家庭资金合计", null, fundTotal, true)
                items.chunked(cols).forEachIndexed { chunkIndex, chunk ->
                    if (chunkIndex > 0) Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        chunk.forEach { item ->
                            FundItemTile(item = item, modifier = Modifier.weight(1f))
                        }
                        repeat(cols - chunk.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "累计结余是记账以来的净流入；资金合计含期初余额，差额来自期初与未归属记录。",
                color = palette.text3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            if (unassigned > 0) {
                Text(
                    text = "未归属 $unassigned 笔",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private data class TrendRow(val key: String, val label: String, val income: Double, val expense: Double)

private data class YoyRow(val year: Int, val income: Double?, val expense: Double?)

private data class FundItemData(val name: String, val typeLabel: String?, val amount: Double, val isTotal: Boolean)

private data class NetWorthData(val name: String, val amountText: String, val isNegative: Boolean, val isTotal: Boolean)

@Composable
private fun NetWorthTile(item: NetWorthData, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (item.isTotal) palette.brand.copy(alpha = 0.08f) else palette.card2.copy(alpha = 0.6f))
            .border(1.dp, if (item.isTotal) palette.brand.copy(alpha = 0.35f) else palette.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = item.name,
            color = palette.text2,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = item.amountText,
            color = if (item.isNegative) palette.danger else palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookTrendChart(rows: List<TrendRow>) {
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    var selected by remember(rows) { mutableStateOf(-1) }
    val maxValue = rows.maxOfOrNull { maxOf(it.income, it.expense) } ?: 0.0
    val empty = rows.isEmpty() || maxValue <= 0.0
    val barsHeight: Dp = if (isTablet) 132.dp else 104.dp
    val selectedRow = rows.getOrNull(selected)

    // 图例 + 选中读数
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(2.dp)).background(palette.green))
            Text("收入", color = palette.text2, fontSize = 12.sp)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(2.dp)).background(palette.danger))
            Text("支出", color = palette.text2, fontSize = 12.sp)
        }
        if (selectedRow != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(selectedRow.label, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("+${formatYuan(selectedRow.income)}", color = palette.green, fontSize = 12.sp)
                Text("-${formatYuan(selectedRow.expense)}", color = palette.danger, fontSize = 12.sp)
            }
        }
    }
    Spacer(Modifier.height(8.dp))

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val n = rows.size.coerceAtLeast(1)
        val colWidth = maxOf(30.dp, (maxWidth - 6.dp * (n - 1)) / n)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            rows.forEachIndexed { index, row ->
                val incomeHeight = if (row.income > 0 && maxValue > 0) {
                    maxOf(2.dp, barsHeight * (row.income / maxValue).toFloat())
                } else {
                    0.dp
                }
                val expenseHeight = if (row.expense > 0 && maxValue > 0) {
                    maxOf(2.dp, barsHeight * (row.expense / maxValue).toFloat())
                } else {
                    0.dp
                }
                Column(
                    modifier = Modifier
                        .width(colWidth)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (selected == index) palette.card2.copy(alpha = 0.55f) else Color.Transparent,
                        )
                        .epClickable { selected = if (selected == index) -1 else index }
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.height(barsHeight),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(incomeHeight)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(palette.green),
                        )
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(expenseHeight)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(palette.danger),
                        )
                    }
                    Text(
                        text = row.label,
                        color = if (selected == index) palette.text else palette.text2,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    if (empty) {
        BookEmptyText("还没有数据，记一笔后这里就有趋势了")
    }
}

@Composable
private fun MonthlyLedgerTable(
    years: List<LedgerYearRow>,
    monthsByYear: Map<Int, List<MonthFill>>,
    expandedYear: Int?,
    onToggleYear: (Int) -> Unit,
    onPickMonth: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val periodWidth = 96.dp
    val cellWidth = 88.dp
    val totalWidth = periodWidth + cellWidth * 5

    // 表头与数据行放在同一个横向滚动容器内,保持列对齐
    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
        Column(modifier = Modifier.width(totalWidth)) {
            Row(
                modifier = Modifier.width(totalWidth),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeadCell("期间", periodWidth, TextAlign.Start)
                HeadCell("期初", cellWidth, TextAlign.End)
                HeadCell("收入", cellWidth, TextAlign.End)
                HeadCell("支出", cellWidth, TextAlign.End)
                HeadCell("期末", cellWidth, TextAlign.End)
                HeadCell("笔数", cellWidth, TextAlign.End)
            }
            Box(modifier = Modifier.width(totalWidth).height(1.dp).background(palette.border.copy(alpha = 0.6f)))
            years.forEach { y ->
                val open = expandedYear == y.year
                Row(
                    modifier = Modifier
                        .width(totalWidth)
                        .background(if (open) palette.card2.copy(alpha = 0.45f) else Color.Transparent)
                        .epClickable { onToggleYear(y.year) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.width(periodWidth).padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (open) "▾" else "▸",
                            color = palette.brand,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = "${y.year} 年",
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    TableCell(money(y.opening), cellWidth, color = palette.text)
                    TableCell("+${money(y.income)}", cellWidth, color = palette.green, bold = true)
                    TableCell("-${money(y.expense)}", cellWidth, color = palette.danger, bold = true)
                    TableCell(money(y.closing), cellWidth, color = palette.text)
                    TableCell(y.count.toString(), cellWidth, color = palette.text)
                }
                Box(modifier = Modifier.width(totalWidth).height(1.dp).background(palette.border.copy(alpha = 0.35f)))
                if (open) {
                    (monthsByYear[y.year] ?: emptyList()).forEach { m ->
                        Row(
                            modifier = Modifier
                                .width(totalWidth)
                                .background(palette.card2.copy(alpha = 0.18f))
                                .epClickable { onPickMonth(m.month) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TableCell(m.month, periodWidth, color = palette.text2, align = TextAlign.Start)
                            TableCell(money(m.opening), cellWidth, color = palette.text2)
                            TableCell(
                                if (m.income != 0.0) "+${money(m.income)}" else "—",
                                cellWidth,
                                color = if (m.income != 0.0) palette.green else palette.text3,
                            )
                            TableCell(
                                if (m.expense != 0.0) "-${money(m.expense)}" else "—",
                                cellWidth,
                                color = if (m.expense != 0.0) palette.danger else palette.text3,
                            )
                            TableCell(money(m.closing), cellWidth, color = palette.text2)
                            TableCell(if (m.count > 0) m.count.toString() else "—", cellWidth, color = palette.text2)
                        }
                        Box(
                            modifier = Modifier.width(totalWidth).height(1.dp)
                                .background(palette.border.copy(alpha = 0.25f)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeadCell(text: String, width: Dp, align: TextAlign) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier.width(width).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun TableCell(
    text: String,
    width: Dp,
    color: Color,
    bold: Boolean = false,
    align: TextAlign = TextAlign.End,
) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier.width(width).padding(horizontal = 8.dp, vertical = 8.dp),
    )
}

@Composable
private fun YoyCell(kind: String, value: Double?) {
    val palette = LocalPalette.current
    val (fg, text) = when {
        value == null -> palette.text3 to "无基数"
        kotlin.math.abs(value) < 0.00005 -> palette.text3 to "0.0%"
        else -> {
            val good = if (kind == "income") value > 0 else value < 0
            val color = if (good) palette.green else palette.danger
            val formatted = (if (value > 0) "+" else "") + String.format(Locale.US, "%.1f%%", value * 100.0)
            color to formatted
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = if (kind == "income") "收入" else "支出",
            color = palette.text3,
            fontSize = 11.sp,
        )
        Text(
            text = text,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompositionCard(title: String, rows: List<CategoryShare>, color: Color) {
    val palette = LocalPalette.current
    EpCard(padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp), radius = 12.dp) {
        SectionLabel(text = title)
        if (rows.isEmpty()) {
            BookEmptyText("本范围还没有分类数据")
        } else {
            rows.forEach { c ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = c.category,
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${money(c.total)} · ${pctText(c.share)}",
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    EpProgressBar(
                        fraction = pctFraction(c.share),
                        height = 4.dp,
                        color = color,
                    )
                }
            }
        }
    }
}

@Composable
private fun FundItemTile(item: FundItemData, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (item.isTotal) palette.brand.copy(alpha = 0.08f) else palette.card2.copy(alpha = 0.6f))
            .border(1.dp, if (item.isTotal) palette.brand.copy(alpha = 0.35f) else palette.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = item.name,
                color = if (item.isTotal) palette.text else palette.text2,
                fontSize = 12.sp,
                fontWeight = if (item.isTotal) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!item.typeLabel.isNullOrBlank()) {
                Text(
                    text = item.typeLabel,
                    color = palette.text3,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "¥${money(item.amount)}",
            color = if (!item.isTotal && item.amount < 0) palette.danger else palette.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
