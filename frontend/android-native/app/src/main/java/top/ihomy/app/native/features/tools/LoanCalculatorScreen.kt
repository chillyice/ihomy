package top.ihomy.app.nativeclient.features.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.EpSegmented
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.features.book.PREPAY_STRATEGY_REDUCE
import top.ihomy.app.nativeclient.features.book.PREPAY_STRATEGY_SHORTEN
import top.ihomy.app.nativeclient.features.book.REPAY_METHOD_EQUAL_INSTALLMENT
import top.ihomy.app.nativeclient.features.book.REPAY_METHOD_EQUAL_PRINCIPAL
import kotlin.math.max
import kotlin.math.min

private val CALC_YEARS_QUICK = listOf(5, 10, 15, 20, 25, 30)

private data class CalcCell(
    val text: String,
    val sub: String? = null,
    val color: Color? = null,
    val subColor: Color? = null,
    val start: Boolean = false,
) {
    @Suppress("unused")
    val reserved = Unit
}

@Composable
private fun CalcCellView(cell: CalcCell, width: Int, header: Boolean = false) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier
            .width(width.dp)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = if (cell.start && !header) Alignment.Start else Alignment.End,
    ) {
        Text(
            text = cell.text,
            color = if (header) palette.text2 else (cell.color ?: palette.text),
            fontSize = if (header) 12.sp else 12.5.sp,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!cell.sub.isNullOrEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = cell.sub,
                color = cell.subColor ?: palette.text2,
                fontSize = 11.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

/** 可横向滚动的计算明细表(对齐 Element Plus 小号带边框表格)。 */
@Composable
private fun CalcTable(
    headers: List<String>,
    widths: List<Int>,
    rows: List<List<CalcCell>>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val totalWidth = widths.sum()
    Box(modifier = modifier.fillMaxWidth().clip(shape).border(1.dp, palette.border, shape)) {
        Column(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .width(totalWidth.dp),
        ) {
            Row(modifier = Modifier.background(palette.bg2)) {
                headers.forEachIndexed { index, title ->
                    CalcCellView(
                        cell = CalcCell(title, start = index == 0),
                        width = widths.getOrElse(index) { 100 },
                        header = true,
                    )
                }
            }
            rows.forEachIndexed { rowIndex, cells ->
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.border))
                Row(
                    modifier = Modifier.background(
                        if (!palette.isDark && rowIndex % 2 == 1) palette.bg2.copy(alpha = 0.55f) else Color.Transparent,
                    ),
                ) {
                    cells.forEachIndexed { index, cell ->
                        CalcCellView(cell = cell, width = widths.getOrElse(index) { 100 })
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcField(
    label: String,
    hint: String? = null,
    unit: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(label, color = LocalPalette.current.text2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (!unit.isNullOrEmpty()) {
                Text(unit, color = LocalPalette.current.text2, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        content()
        if (!hint.isNullOrEmpty()) {
            Spacer(Modifier.height(5.dp))
            ToolHintText(hint)
        }
    }
}

@Composable
private fun CalcMiniBox(rows: List<Pair<String, String>>) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.bg2, shape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, color = palette.text2, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                Text(value, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CalcTileGrid(tiles: List<CalcTileData>, wide: Boolean) {
    val palette = LocalPalette.current
    val columns = if (wide) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEachIndexed { row, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                cells.forEachIndexed { column, tile ->
                    val primary = row == 0 && column == 0
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (primary) palette.brand.copy(alpha = 0.16f) else palette.card2,
                                RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(tile.label, color = palette.text2, fontSize = 12.sp)
                        Text(
                            tile.value,
                            color = if (primary) palette.accent else palette.text,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        tile.em?.let { Text(it, color = palette.text2, fontSize = 11.sp) }
                    }
                }
                repeat(columns - cells.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private data class CalcTileData(
    val label: String,
    val value: String,
    val em: String? = null,
)

private fun inputErrorText(code: String): String = when (code) {
    "NO_AMOUNT" -> "请填写大于 0 的贷款金额"
    "BAD_PERIODS" -> "请填写 1~40 年的贷款期限"
    "NO_PAYMENT" -> "请填写大于 0 的每期还款额"
    "PAYMENT_TOO_LOW" -> "每期还款额不足以还清本金，请核对贷款总额、期限与每期还款额"
    "RATE_TOO_HIGH" -> "按当前还款额反推的利率超出常规范围，请核对每期还款额"
    "BAD_FIRST_DAYS" -> "首期计息天数需在 1~366 天之间"
    "FIRST_PAYMENT_TOO_LOW" -> "首期还款额连首期利息都不够，请核对首期还款额与计息天数"
    else -> "请填写大于 0 的贷款金额"
}

private fun partLabelOf(key: String): String = if (key == "fund") "公积金部分" else "商贷部分"

private data class YearCalcRow(
    val year: Int,
    var payment: Double,
    var principal: Double,
    var interest: Double,
    var balance: Double,
)

private fun buildYearRows(rows: List<LoanCalcRow>): List<YearCalcRow> {
    val out = ArrayList<YearCalcRow>()
    var cur: YearCalcRow? = null
    for (r in rows) {
        val year = (r.period + 11) / 12
        val existing = cur
        if (existing == null || existing.year != year) {
            val next = YearCalcRow(year, 0.0, 0.0, 0.0, r.balance)
            out.add(next)
            cur = next
        } else {
            existing.payment += r.payment
            existing.principal += r.principal
            existing.interest += r.interest
            existing.balance = r.balance
        }
    }
    return out
}

private data class CompareRow(
    val key: String,
    val name: String,
    val payment: Double,
    val decrease: Double,
    val monthlySaved: Double,
    val periods: Int,
    val savedPeriods: Int,
    val remainingInterest: Double,
    val savedInterest: Double,
    val savedRatio: Double,
    val closePeriod: Int,
    val best: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanCalculatorScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
    initialTab: String? = null,
    onGoLogin: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val wide = LocalDeviceLayout.current.isTablet && LocalConfiguration.current.screenWidthDp > 920

    var tab by remember { mutableStateOf(initialTab ?: "calc") }
    var type by remember { mutableStateOf(CALC_TYPE_COMMERCIAL) }
    var method by remember { mutableStateOf(REPAY_METHOD_EQUAL_INSTALLMENT) }
    var amount by remember { mutableStateOf("100") }
    var commercialAmount by remember { mutableStateOf("70") }
    var fundAmount by remember { mutableStateOf("30") }
    var commercialRate by remember { mutableStateOf("3.1") }
    var fundRate by remember { mutableStateOf("2.6") }
    var years by remember { mutableStateOf("30") }

    var paidMonths by remember { mutableStateOf("12") }
    var prepayAmountText by remember { mutableStateOf("200000") }
    var alloc by remember { mutableStateOf(CALC_ALLOC_PROPORTION) }

    var prepayView by remember { mutableStateOf(PREPAY_STRATEGY_SHORTEN) }
    var detailMode by remember { mutableStateOf("month") }
    var page by remember { mutableStateOf(1) }
    var pageSize by remember { mutableStateOf(12) }

    var solveAmount by remember { mutableStateOf("100") }
    var solveYears by remember { mutableStateOf("30") }
    var solvePayment by remember { mutableStateOf("4270.16") }
    var solveFirstPayment by remember { mutableStateOf("") }
    var solveFirstDays by remember { mutableStateOf("") }
    var solveMethod by remember { mutableStateOf(REPAY_METHOD_EQUAL_INSTALLMENT) }

    val isCombined = tab != "solve" && type == CALC_TYPE_COMBINED
    val isFund = type == CALC_TYPE_FUND
    val isEqualPrincipal = method == REPAY_METHOD_EQUAL_PRINCIPAL
    val calcMonths = max(0, Math.round(years.toDoubleOrNull() ?: 0.0).toInt()) * 12
    val combinedTotalWan = (commercialAmount.toDoubleOrNull() ?: 0.0) + (fundAmount.toDoubleOrNull() ?: 0.0)

    fun wanToYuan(text: String): Double = max(0.0, text.toDoubleOrNull() ?: 0.0) * 10000.0

    val singleRateText = if (isFund) fundRate else commercialRate
    val loanInput = LoanCalcInput(
        type = type,
        method = method,
        months = calcMonths,
        amount = wanToYuan(amount),
        rate = singleRateText.toDoubleOrNull() ?: 0.0,
        commercialAmount = wanToYuan(commercialAmount),
        commercialRate = commercialRate.toDoubleOrNull() ?: 0.0,
        fundAmount = wanToYuan(fundAmount),
        fundRate = fundRate.toDoubleOrNull() ?: 0.0,
    )
    val calcResult = remember(loanInput) { calculateLoan(loanInput) }
    val summary = calcResult.summary

    val prepayInput = loanInput.copy(
        paidPeriods = min(
            max(0, Math.round(paidMonths.toDoubleOrNull() ?: 0.0).toInt()),
            max(0, calcMonths - 1),
        ),
        prepayAmount = max(0.0, prepayAmountText.toDoubleOrNull() ?: 0.0),
        alloc = alloc,
    )
    val prepayResult = remember(prepayInput, loanInput) { prepaymentComparison(prepayInput) }
    val remainingPrincipal = if (prepayResult.valid) prepayResult.remainingPrincipal else 0.0

    val solveMonths = max(0, Math.round(solveYears.toDoubleOrNull() ?: 0.0).toInt()) * 12
    val solvePaymentVal = max(0.0, solvePayment.toDoubleOrNull() ?: 0.0)
    val solveFirstPaymentVal = (solveFirstPayment.toDoubleOrNull() ?: 0.0).let { if (it > 0) it else 0.0 }
    val solveFirstDaysVal = (solveFirstDays.toDoubleOrNull() ?: 0.0).let { if (it > 0) Math.round(it).toInt() else 0 }
    val solveResult = remember(solveAmount, solveMonths, solvePaymentVal, solveFirstPaymentVal, solveFirstDaysVal, solveMethod) {
        solveRate(
            amount = wanToYuan(solveAmount),
            monthsInput = solveMonths,
            payment = solvePaymentVal,
            firstPayment = solveFirstPaymentVal,
            firstDaysInput = solveFirstDaysVal,
            methodInput = solveMethod,
        )
    }
    val isSolvePrincipal = solveMethod == REPAY_METHOD_EQUAL_PRINCIPAL

    val inputError = when (tab) {
        "rec" -> ""
        "solve" -> if (solveResult.error.isEmpty()) "" else inputErrorText(solveResult.error)
        else -> if (calcResult.error.isEmpty()) "" else inputErrorText(calcResult.error)
    }

    val compareRows = remember(prepayResult, calcMonths, combinedTotalWan) {
        if (!prepayResult.valid) return@remember emptyList<CompareRow>()
        val base = prepayResult.baseline ?: return@remember emptyList<CompareRow>()
        val baseRow = CompareRow(
            key = "BASE",
            name = "不提前还款",
            payment = base.nextPayment,
            decrease = base.monthlyDecrease,
            monthlySaved = 0.0,
            periods = base.periods,
            savedPeriods = 0,
            remainingInterest = base.remainingInterest,
            savedInterest = 0.0,
            savedRatio = 0.0,
            closePeriod = prepayResult.months,
        )
        val optionRows = listOf(
            PREPAY_STRATEGY_SHORTEN to "缩短年限（月供不变）",
            PREPAY_STRATEGY_REDUCE to "减少月供（期限不变）",
        ).mapNotNull { (key, label) ->
            val o = prepayResult.options[key] ?: return@mapNotNull null
            CompareRow(
                key = key,
                name = label,
                payment = o.firstPayment,
                decrease = o.monthlyDecrease,
                monthlySaved = o.monthlySaved,
                periods = o.periods,
                savedPeriods = o.savedPeriods,
                remainingInterest = o.remainingInterest,
                savedInterest = o.savedInterest,
                savedRatio = o.savedRatio,
                closePeriod = prepayResult.paidPeriods + o.periods,
            )
        }
        val bestInterest = optionRows.maxOfOrNull { it.savedInterest } ?: 0.0
        listOf(baseRow) + optionRows.map { if (it.savedInterest > 0.0 && it.savedInterest == bestInterest) it.copy(best = true) else it }
    }

    val viewRows: List<LoanCalcRow> = when (tab) {
        "calc" -> calcResult.rows
        "solve" -> solveResult.rows
        else -> {
            val opt = prepayResult.options[prepayView]
            if (prepayResult.valid && opt != null) opt.rows else emptyList()
        }
    }
    LaunchedEffect(viewRows, pageSize) {
        page = 1
    }
    val totalPages = max(1, (viewRows.size + pageSize - 1) / pageSize)
    val safePage = page.coerceIn(1, totalPages)
    val pagedRows = viewRows.drop((safePage - 1) * pageSize).take(pageSize)
    val yearlyRows = remember(viewRows) { buildYearRows(viewRows) }
    val prepayPartRows = if (tab == "prepay" && prepayResult.valid) {
        prepayResult.options[prepayView]?.parts ?: emptyList()
    } else {
        emptyList()
    }

    val detailTitle = when (tab) {
        "prepay" -> "提前还款后还款明细"
        "solve" -> "按反推利率的还款明细"
        else -> "还款明细"
    }
    val detailEmptyText = when {
        tab == "solve" -> "请填写贷款总额、期限与每期还款额"
        !calcResult.valid -> "请先填写有效的贷款金额与贷款期限"
        tab == "prepay" && prepayResult.valid && (prepayResult.options[prepayView]?.periods ?: 0) == 0 -> "该方案下贷款已结清，没有后续还款明细"
        else -> "请先填写有效的贷款金额与贷款期限"
    }

    fun resetForm() {
        type = CALC_TYPE_COMMERCIAL
        method = REPAY_METHOD_EQUAL_INSTALLMENT
        amount = "100"
        commercialAmount = "70"
        fundAmount = "30"
        commercialRate = "3.1"
        fundRate = "2.6"
        years = "30"
        paidMonths = "12"
        prepayAmountText = "200000"
        alloc = CALC_ALLOC_PROPORTION
        solveAmount = "100"
        solveYears = "30"
        solvePayment = "4270.16"
        solveFirstPayment = ""
        solveFirstDays = ""
        solveMethod = REPAY_METHOD_EQUAL_INSTALLMENT
        prepayView = PREPAY_STRATEGY_SHORTEN
        detailMode = "month"
        page = 1
    }

    EpScaffold(
        title = "贷款计算器",
        subtitle = "房贷试算 / 组合贷 / 提前还款对比 / 利率反推",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/loan",
    ) {
        WebToolbar {
            ToolbarLeft {
                EpSegmented(
                    toolbar = true,
                    options = listOf(
                        "calc" to "贷款试算",
                        "prepay" to "提前还款",
                        "solve" to "反推利率",
                        "rec" to "贷款记录",
                    ),
                    selected = tab,
                    onSelect = { tab = it },
                )
            }
            Box(
                modifier = if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                EpButton("重置", { resetForm() }, small = true)
            }
        }

        if (inputError.isNotEmpty()) {
            val shape = RoundedCornerShape(8.dp)
            Text(
                text = inputError,
                color = palette.warning,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(shape)
                    .background(palette.warning.copy(alpha = 0.14f), shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }

        if (tab == "rec") {
            LoanRecordsPanel(onGoLogin = onGoLogin ?: onBack)
        } else {
            val leftColumn: @Composable () -> Unit = {
                when (tab) {
                    "solve" -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("已知信息")
                            Spacer(Modifier.height(10.dp))
                            CalcField("贷款总额", unit = "（万元）") {
                                ToolDecimalInput(
                                    controls = false,
                                    value = solveAmount,
                                    onValueChange = { solveAmount = it },
                                    min = 0.0,
                                    max = 99999.0,
                                    step = 10.0,
                                    digits = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            CalcField("贷款期限", unit = "（年）") {
                                ToolDecimalInput(
                                    controls = false,
                                    value = solveYears,
                                    onValueChange = { solveYears = it },
                                    min = 1.0,
                                    max = 40.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                QuickYearChips(
                                    selected = solveYears.toDoubleOrNull()?.toInt() ?: -1,
                                    onSelect = { solveYears = it.toString() },
                                )
                            }
                            CalcField(
                                label = if (isSolvePrincipal) "首期还款额" else "每期还款额",
                                unit = "（元）",
                                hint = if (isSolvePrincipal) {
                                    "等额本金每期还款额逐月递减，请填第 1 期的金额"
                                } else {
                                    "照抄账单上每期应还的金额，位数填得越全，反推越准"
                                },
                            ) {
                                ToolDecimalInput(
                                    controls = false,
                                    value = solvePayment,
                                    onValueChange = { solvePayment = it },
                                    min = 0.0,
                                    step = 100.0,
                                    digits = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            CalcField(
                                label = "首期还款额（选填）",
                                unit = "（元）",
                                hint = "放款日到首个还款日不足或超过整月时，账单首期金额与后续不同——照账单补这两项，反推更准；不填按整月口径",
                            ) {
                                ToolDecimalInput(
                                    controls = false,
                                    value = solveFirstPayment,
                                    onValueChange = { solveFirstPayment = it },
                                    min = 0.0,
                                    step = 100.0,
                                    digits = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("首期计息天数（选填）", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(6.dp))
                                ToolDecimalInput(
                                    controls = false,
                                    value = solveFirstDays,
                                    onValueChange = { solveFirstDays = it },
                                    min = 1.0,
                                    max = 366.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            CalcField(
                                label = "还款方式",
                                hint = "账单上每期金额一样就选等额本息，逐月减少才是等额本金",
                            ) {
                                EpSegmented(
                                    options = listOf(
                                        REPAY_METHOD_EQUAL_INSTALLMENT to "等额本息",
                                        REPAY_METHOD_EQUAL_PRINCIPAL to "等额本金",
                                    ),
                                    selected = solveMethod,
                                    onSelect = { solveMethod = it },
                                )
                            }
                        }
                    }
                    "prepay" -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("提前还款参数")
                            Spacer(Modifier.height(10.dp))
                            CalcField(
                                label = "已还期数",
                                unit = "（月）",
                                hint = "提前还款发生在该期还款之后，例如填 12 表示第 12 期还完后还款",
                            ) {
                                ToolDecimalInput(
                                    controls = false,
                                    value = paidMonths,
                                    onValueChange = { paidMonths = it },
                                    min = 0.0,
                                    max = max(0, calcMonths - 1).toDouble(),
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            CalcField(label = "提前还款金额", unit = "（元）") {
                                ToolDecimalInput(
                                    controls = false,
                                    value = prepayAmountText,
                                    onValueChange = { prepayAmountText = it },
                                    min = 0.0,
                                    step = 10000.0,
                                    digits = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("10 万" to "100000", "20 万" to "200000", "30 万" to "300000").forEach { (label, value) ->
                                        ToolCheckPill(
                                            label = label,
                                            checked = (prepayAmountText.toDoubleOrNull() ?: 0.0) == value.toDouble(),
                                            onClick = { prepayAmountText = value },
                                        )
                                    }
                                    ToolCheckPill(
                                        label = "一次结清",
                                        checked = prepayResult.valid && prepayResult.prepayCapped,
                                        onClick = { prepayAmountText = formatEditableMoney(remainingPrincipal) },
                                    )
                                }
                                if (prepayResult.valid && prepayResult.prepayCapped) {
                                    Spacer(Modifier.height(5.dp))
                                    ToolHintText("超出剩余本金，按剩余本金 ${toolFormatYuan(prepayResult.remainingPrincipal)} 元计算（等价一次结清）")
                                }
                            }
                            if (isCombined) {
                                CalcField(
                                    label = "提前还款分摊",
                                    hint = "组合贷款下，提前还款金额在商贷与公积金之间如何分摊",
                                ) {
                                    EpSegmented(
                                        options = listOf(
                                            CALC_ALLOC_PROPORTION to "按剩余本金比例",
                                            CALC_ALLOC_HIGH_RATE to "优先偿还利率高的一方",
                                        ),
                                        selected = alloc,
                                        onSelect = { alloc = it },
                                    )
                                }
                            }
                            if (prepayResult.valid) {
                                val mini = ArrayList<Pair<String, String>>()
                                mini.add("已还本金" to toolFormatYuan(prepayResult.paidPrincipal))
                                mini.add("已还利息" to toolFormatYuan(prepayResult.paidInterest))
                                if (isCombined) {
                                    mini.add("商贷部分" to toolFormatYuan(prepayResult.alloc["commercial"] ?: 0.0))
                                    mini.add("公积金部分" to toolFormatYuan(prepayResult.alloc["fund"] ?: 0.0))
                                }
                                CalcMiniBox(mini)
                            }
                        }
                    }
                    else -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("贷款参数")
                            Spacer(Modifier.height(10.dp))
                            CalcField(label = "贷款类型") {
                                EpSegmented(
                                    options = listOf(
                                        CALC_TYPE_COMMERCIAL to "商业贷款",
                                        CALC_TYPE_FUND to "公积金贷款",
                                        CALC_TYPE_COMBINED to "组合贷款",
                                    ),
                                    selected = type,
                                    onSelect = {
                                        type = it
                                        if (it != CALC_TYPE_COMBINED) alloc = CALC_ALLOC_PROPORTION
                                    },
                                )
                            }
                            if (!isCombined) {
                                CalcField(label = "贷款总额", unit = "（万元）") {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = amount,
                                        onValueChange = { amount = it },
                                        min = 0.0,
                                        max = 99999.0,
                                        step = 10.0,
                                        digits = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CalcField(
                                    label = if (isFund) "公积金贷款年利率" else "商业贷款年利率",
                                    unit = "（%）",
                                    hint = "利率以贷款合同或银行最新公告为准，可直接修改",
                                ) {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = singleRateText,
                                        onValueChange = { next -> if (isFund) fundRate = next else commercialRate = next },
                                        min = 0.0,
                                        max = 36.0,
                                        step = 0.05,
                                        digits = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            } else {
                                CalcField(label = "商业贷款额度", unit = "（万元）") {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = commercialAmount,
                                        onValueChange = { commercialAmount = it },
                                        min = 0.0,
                                        max = 99999.0,
                                        step = 10.0,
                                        digits = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CalcField(label = "商业贷款年利率", unit = "（%）") {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = commercialRate,
                                        onValueChange = { commercialRate = it },
                                        min = 0.0,
                                        max = 36.0,
                                        step = 0.05,
                                        digits = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CalcField(label = "公积金额度", unit = "（万元）") {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = fundAmount,
                                        onValueChange = { fundAmount = it },
                                        min = 0.0,
                                        max = 99999.0,
                                        step = 10.0,
                                        digits = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CalcField(
                                    label = "公积金贷款年利率",
                                    unit = "（%）",
                                    hint = "利率以贷款合同或银行最新公告为准，可直接修改",
                                ) {
                                    ToolDecimalInput(
                                        controls = false,
                                        value = fundRate,
                                        onValueChange = { fundRate = it },
                                        min = 0.0,
                                        max = 36.0,
                                        step = 0.05,
                                        digits = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CalcMiniBox(
                                    listOf(
                                        "贷款合计" to "${toolFormatYuan(combinedTotalWan, 2)} 万元",
                                        "还款期数" to "$calcMonths 期",
                                    ),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            CalcField(label = "贷款期限", unit = "（年）") {
                                ToolDecimalInput(
                                    controls = false,
                                    value = years,
                                    onValueChange = { years = it },
                                    min = 1.0,
                                    max = 40.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                QuickYearChips(
                                    selected = years.toDoubleOrNull()?.toInt() ?: -1,
                                    onSelect = { years = it.toString() },
                                )
                            }
                            CalcField(
                                label = "还款方式",
                                hint = if (isEqualPrincipal) "每月归还本金固定，月供逐月递减" else "每月还款额固定，前期利息占比高于后期",
                            ) {
                                EpSegmented(
                                    options = listOf(
                                        REPAY_METHOD_EQUAL_INSTALLMENT to "等额本息",
                                        REPAY_METHOD_EQUAL_PRINCIPAL to "等额本金",
                                    ),
                                    selected = method,
                                    onSelect = { method = it },
                                )
                            }
                        }
                    }
                }
            }

            val rightColumn: @Composable () -> Unit = {
                when (tab) {
                    "prepay" -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("提前还款概览")
                            Spacer(Modifier.height(10.dp))
                            if (prepayResult.valid) {
                                val base = prepayResult.baseline
                                val tiles = listOf(
                                    CalcTileData(
                                        label = "剩余本金",
                                        value = toolFormatYuan(prepayResult.remainingPrincipal),
                                        em = "第 ${prepayResult.paidPeriods} 期还款后",
                                    ),
                                    CalcTileData(
                                        label = "剩余利息",
                                        value = toolFormatYuan(prepayResult.remainingInterest),
                                        em = "剩余期数 ${prepayResult.remainingPeriods}",
                                    ),
                                    CalcTileData(
                                        label = "提前还款金额",
                                        value = toolFormatYuan(prepayResult.prepayAmount),
                                        em = if (isCombined) "分摊见左栏" else "单一贷款",
                                    ),
                                    CalcTileData(
                                        label = "原计划利息总额",
                                        value = toolFormatYuan(base?.totalInterest ?: 0.0),
                                        em = "已还 ${toolFormatYuan(prepayResult.paidInterest)} + 剩余 ${toolFormatYuan(prepayResult.remainingInterest)}",
                                    ),
                                )
                                CalcTileGrid(tiles, wide = wide)
                                if (prepayResult.prepayZero) {
                                    Spacer(Modifier.height(10.dp))
                                    ToolHintText("填入提前还款金额后，可以看到两种处理方式各能省下多少利息、缩短多少期数")
                                }
                            } else {
                                ToolHintText("请先填写有效的贷款金额与贷款期限")
                            }
                        }
                    }
                    "solve" -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("反推结果")
                            Spacer(Modifier.height(10.dp))
                            if (solveResult.valid) {
                                val tiles = listOf(
                                    CalcTileData(
                                        label = "年利率",
                                        value = "${toolFmtRate(solveResult.annualRate)}%",
                                        em = "月利率 ${toolFmtRate(solveResult.monthlyRate)}%",
                                    ),
                                    CalcTileData(
                                        label = "实际年化利率",
                                        value = "${toolFmtRate(solveResult.effectiveRate)}%",
                                        em = "本金逐月减少后的真实资金成本",
                                    ),
                                    CalcTileData(
                                        label = "还款总额",
                                        value = toolFormatYuan(solveResult.summary.totalPayment),
                                        em = "本金 ${toolFormatYuan(solveResult.summary.totalPrincipal)}",
                                    ),
                                    CalcTileData(
                                        label = "利息总额",
                                        value = toolFormatYuan(solveResult.summary.totalInterest),
                                        em = "占本金 ${toolFmtPercent(solveResult.summary.interestRatio)}",
                                    ),
                                )
                                CalcTileGrid(tiles, wide = wide)
                                Spacer(Modifier.height(10.dp))
                                CalcMiniBox(
                                    listOf(
                                        "表面费率" to "${toolFmtRate(solveResult.surfaceRate)}%",
                                        "按该利率正算月供" to toolFormatYuan(solveResult.checkPayment),
                                    ),
                                )
                                Spacer(Modifier.height(10.dp))
                                ToolHintText("表面费率 = 利息合计 ÷ 本金 ÷ 年数，分期产品常用这个口径宣传；按月还款时本金逐月减少，实际年化利率通常明显更高，两者的差距就是利息的真实成本。")
                            } else {
                                ToolHintText("请填写贷款总额、期限与每期还款额")
                            }
                        }
                    }
                    else -> {
                        EpCard(modifier = Modifier.fillMaxWidth()) {
                            SectionLabel("试算结果")
                            Spacer(Modifier.height(10.dp))
                            val tiles = listOf(
                                CalcTileData(
                                    label = if (isEqualPrincipal) "首月月供" else "每月月供",
                                    value = toolFormatYuan(summary.firstPayment),
                                    em = if (isEqualPrincipal) "每月递减 ${toolFormatYuan(summary.monthlyDecrease)}" else "每期固定不变",
                                ),
                                CalcTileData(
                                    label = "利息总额",
                                    value = toolFormatYuan(summary.totalInterest),
                                    em = "占本金 ${toolFmtPercent(summary.interestRatio)}",
                                ),
                                CalcTileData(
                                    label = "还款总额",
                                    value = toolFormatYuan(summary.totalPayment),
                                    em = "本金 ${toolFormatYuan(summary.totalPrincipal)}",
                                ),
                                if (isEqualPrincipal) {
                                    CalcTileData(
                                        label = "末月月供",
                                        value = toolFormatYuan(summary.lastPayment),
                                        em = "${summary.months} 期",
                                    )
                                } else {
                                    CalcTileData(
                                        label = "还款期数",
                                        value = summary.months.toString(),
                                        em = "${years.toDoubleOrNull()?.toInt() ?: 0} 年",
                                    )
                                },
                            )
                            CalcTileGrid(tiles, wide = wide)
                            if (isCombined && calcResult.parts.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                CalcTable(
                                    headers = listOf("贷款部分", "年利率", "月供", "利息合计"),
                                    widths = listOf(110, 86, 112, 118),
                                    rows = calcResult.parts.map { part ->
                                        listOf(
                                            CalcCell(partLabelOf(part.key), start = true),
                                            CalcCell("${part.rate}%"),
                                            CalcCell(toolFormatYuan(part.firstPayment)),
                                            CalcCell(toolFormatYuan(part.totalInterest)),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        leftColumn()
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        rightColumn()
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    leftColumn()
                    rightColumn()
                }
            }

            if (tab == "prepay") {
                EpCard(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    SectionLabel("提前还款方案对比")
                    Spacer(Modifier.height(4.dp))
                    ToolHintText("同一时点、同一笔金额下两种处理方式的差别")
                    Spacer(Modifier.height(10.dp))
                    if (compareRows.isNotEmpty()) {
                        CalcTable(
                            headers = listOf("方案", "月供", "剩余期数", "剩余利息", "节省利息", "结清"),
                            widths = listOf(150, 142, 118, 128, 134, 112),
                            rows = compareRows.map { row ->
                                listOf(
                                    CalcCell(
                                        text = row.name,
                                        color = if (row.best) palette.brand else null,
                                        start = true,
                                    ),
                                    CalcCell(
                                        text = if (row.periods > 0) toolFormatYuan(row.payment) else "—",
                                        sub = when {
                                            row.decrease > 0.0 -> "每月递减 ${toolFormatYuan(row.decrease)}"
                                            row.monthlySaved > 0.0 && row.periods > 0 -> "每月少还 ${toolFormatYuan(row.monthlySaved)}"
                                            else -> null
                                        },
                                    ),
                                    CalcCell(
                                        text = row.periods.toString(),
                                        sub = if (row.savedPeriods > 0) "少 ${row.savedPeriods} 期" else null,
                                        subColor = if (row.savedPeriods > 0) palette.brand else null,
                                    ),
                                    CalcCell(toolFormatYuan(row.remainingInterest)),
                                    CalcCell(
                                        text = if (row.savedInterest > 0.0) toolFormatYuan(row.savedInterest) else "—",
                                        color = if (row.savedInterest > 0.0) palette.brand else null,
                                        sub = if (row.savedRatio > 0.0) "节省占比 ${toolFmtPercent(row.savedRatio)}" else null,
                                    ),
                                    CalcCell(
                                        text = if (row.periods > 0) "第 ${prepayResult.paidPeriods + row.periods} 期" else "已结清",
                                        color = if (row.periods <= 0) palette.brand else null,
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            EpCard(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel(detailTitle)
                    Spacer(Modifier.height(6.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        // ToolSegmented 自带横滚，外层保持有界，让第二组在窄屏换行。
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (tab == "prepay") {
                                EpSegmented(
                                    options = listOf(
                                        PREPAY_STRATEGY_SHORTEN to "缩短年限（月供不变）",
                                        PREPAY_STRATEGY_REDUCE to "减少月供（期限不变）",
                                    ),
                                    selected = prepayView,
                                    onSelect = { prepayView = it },
                                )
                            }
                            EpSegmented(
                                options = listOf("month" to "按月", "year" to "按年"),
                                selected = detailMode,
                                onSelect = { detailMode = it },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (isCombined && tab == "prepay" && prepayPartRows.isNotEmpty()) {
                    CalcTable(
                        headers = listOf("贷款部分", "年利率", "剩余本金", "本次提前还款", "月供", "剩余期数", "节省利息"),
                        widths = listOf(110, 86, 126, 126, 124, 104, 126),
                        rows = prepayPartRows.map { part ->
                            listOf(
                                CalcCell(partLabelOf(part.key), start = true),
                                CalcCell("${part.rate}%"),
                                CalcCell(toolFormatYuan(part.remaining)),
                                CalcCell(toolFormatYuan(part.prepayAmount)),
                                CalcCell(
                                    text = if (part.periods > 0) toolFormatYuan(part.firstPayment) else "—",
                                    sub = if (part.monthlyDecrease > 0.0) "每月递减 ${toolFormatYuan(part.monthlyDecrease)}" else null,
                                ),
                                CalcCell(part.periods.toString()),
                                CalcCell(toolFormatYuan(part.savedInterest)),
                            )
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (viewRows.isNotEmpty()) {
                    if (detailMode == "month") {
                        val monthHeaders = ArrayList<String>()
                        val monthWidths = ArrayList<Int>()
                        monthHeaders.add("期数")
                        monthWidths.add(86)
                        monthHeaders.add("月供")
                        monthWidths.add(112)
                        if (isCombined) {
                            monthHeaders.add("商贷部分")
                            monthWidths.add(112)
                            monthHeaders.add("公积金部分")
                            monthWidths.add(112)
                        }
                        monthHeaders.addAll(listOf("本金", "利息", "剩余本金"))
                        monthWidths.addAll(listOf(112, 112, 126))
                        CalcTable(
                            headers = monthHeaders,
                            widths = monthWidths,
                            rows = pagedRows.map { row ->
                                val cells = ArrayList<CalcCell>()
                                cells.add(CalcCell(row.period.toString()))
                                cells.add(CalcCell(toolFormatYuan(row.payment)))
                                if (isCombined) {
                                    cells.add(CalcCell(if (row.splitCommercial == null) "—" else toolFormatYuan(row.splitCommercial)))
                                    cells.add(CalcCell(if (row.splitFund == null) "—" else toolFormatYuan(row.splitFund)))
                                }
                                cells.add(CalcCell(toolFormatYuan(row.principal)))
                                cells.add(CalcCell(toolFormatYuan(row.interest)))
                                cells.add(CalcCell(toolFormatYuan(row.balance)))
                                cells
                            },
                        )
                        Spacer(Modifier.height(10.dp))
                        CalcPager(
                            total = viewRows.size,
                            page = safePage,
                            pageSize = pageSize,
                            totalPages = totalPages,
                            onPage = { page = it },
                            onPageSize = { pageSize = it; page = 1 },
                        )
                    } else {
                        CalcTable(
                            headers = listOf("年份", "月供", "本金", "利息", "剩余本金"),
                            widths = listOf(86, 120, 120, 120, 132),
                            rows = yearlyRows.map { row ->
                                listOf(
                                    CalcCell(row.year.toString()),
                                    CalcCell(toolFormatYuan(row.payment)),
                                    CalcCell(toolFormatYuan(row.principal)),
                                    CalcCell(toolFormatYuan(row.interest)),
                                    CalcCell(toolFormatYuan(row.balance)),
                                )
                            },
                        )
                    }
                    if (tab == "prepay") {
                        Spacer(Modifier.height(8.dp))
                        ToolHintText("自第 ${prepayResult.paidPeriods} 期之后按新计划还款，未计入提前还款违约金等费用")
                    }
                } else {
                    ToolEmptyHint(detailEmptyText)
                }
            }
        }

        ToolHintText(
            text = "金额单位为元；试算结果仅供参考，实际以贷款合同与银行出账为准；提前还款未计入违约金、评估费、保险费等费用。",
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickYearChips(selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CALC_YEARS_QUICK.forEach { y ->
            val active = selected == y
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (active) palette.brand.copy(alpha = 0.10f) else Color.Transparent)
                    .border(1.dp, if (active) palette.brand else palette.border, shape)
                    .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(y) })
                    .heightIn(min = 26.dp)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${y}年", fontSize = 12.sp, color = if (active) palette.brand else palette.text2)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalcPager(
    total: Int,
    page: Int,
    pageSize: Int,
    totalPages: Int,
    onPage: (Int) -> Unit,
    onPageSize: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("共 $total 条", color = palette.text2, fontSize = 12.sp)
        ToolSelect(
            value = pageSize.toString(),
            options = listOf("12" to "12 条/页", "24" to "24 条/页", "60" to "60 条/页"),
            onSelect = { next -> next.toIntOrNull()?.let(onPageSize) },
            modifier = Modifier.width(104.dp),
            height = 30.dp,
            fontSize = 12,
        )
        PagerButton("上一页", enabled = page > 1) { onPage(page - 1) }
        val startPage = max(1, min(page - 2, totalPages - 4))
        val endPage = min(totalPages, startPage + 4)
        for (p in startPage..endPage) {
            val active = p == page
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) palette.brand else Color.Transparent)
                    .epClickable { onPage(p) }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = p.toString(),
                    color = if (active) palette.brandText else palette.text,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        PagerButton("下一页", enabled = page < totalPages) { onPage(page + 1) }
    }
}

@Composable
private fun PagerButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, palette.border, RoundedCornerShape(6.dp))
            .epClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) palette.text else palette.text3, fontSize = 12.sp)
    }
}

/** 去掉多余的尾随 0,方便回填到数字输入框。 */
internal fun formatEditableMoney(value: Double): String {
    if (!value.isFinite()) return "0"
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) {
        rounded.toLong().toString()
    } else {
        rounded.toString().trimEnd('0').trimEnd('.')
    }
}
