package top.ihomy.app.nativeclient.features.tools

import top.ihomy.app.nativeclient.features.book.LoanEngineInput
import top.ihomy.app.nativeclient.features.book.PREPAY_STRATEGY_REDUCE
import top.ihomy.app.nativeclient.features.book.PREPAY_STRATEGY_SHORTEN
import top.ihomy.app.nativeclient.features.book.REPAY_METHOD_EQUAL_INSTALLMENT
import top.ihomy.app.nativeclient.features.book.REPAY_METHOD_EQUAL_PRINCIPAL
import top.ihomy.app.nativeclient.features.book.loanLedger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// 贷款试算 / 提前还款对比 / 反推利率的纯计算,逐行移植自 Web `frontend/src/utils/loan.js`。
// 金额内部以「分」为 Long 计算,利率为年利率百分数(3.1 表示 3.1%),期数为月。

internal const val CALC_TYPE_COMMERCIAL = "COMMERCIAL"
internal const val CALC_TYPE_FUND = "FUND"
internal const val CALC_TYPE_COMBINED = "COMBINED"

internal const val CALC_ALLOC_PROPORTION = "PROPORTION"
internal const val CALC_ALLOC_HIGH_RATE = "HIGH_RATE_FIRST"

private const val CALC_MAX_PERIODS = 1200
private const val CALC_MAX_SOLVE_MONTHLY_RATE = 1.0
private const val CALC_DEFAULT_FIRST_DAYS = 30
private const val CALC_MAX_FIRST_DAYS = 366

private fun calcRateOf(ratePct: Double): Double = (if (ratePct.isFinite()) ratePct else 0.0) / 1200.0

private fun calcNormalizeDays(days: Int): Int = if (days > 0) days else CALC_DEFAULT_FIRST_DAYS

private fun calcCents(v: Double?): Long {
    if (v == null || !v.isFinite()) return 0L
    return Math.round(v * 100.0)
}

private fun calcYuan(c: Long): Double = c / 100.0

/** 等额本息月供(分) */
private fun calcAnnuityC(balanceC: Long, ratePct: Double, periods: Int): Long {
    if (periods <= 0) return 0L
    val i = calcRateOf(ratePct)
    if (i <= 0.0) return Math.round(balanceC.toDouble() / periods)
    val f = (1.0 + i).pow(periods.toDouble())
    return Math.round((balanceC.toDouble() * i * f) / (f - 1.0))
}

private fun calcFirstInterestC(amountC: Long, ratePct: Double, days: Int): Long {
    val d = calcNormalizeDays(days)
    return Math.round((amountC.toDouble() * (if (ratePct.isFinite()) ratePct else 0.0) * d) / 36000.0)
}

/* ---------------- 试算 ---------------- */

internal data class LoanCalcInput(
    val type: String = CALC_TYPE_COMMERCIAL,
    val method: String = REPAY_METHOD_EQUAL_INSTALLMENT,
    val months: Int = 360,
    val amount: Double = 0.0,
    val rate: Double = 0.0,
    val commercialAmount: Double = 0.0,
    val commercialRate: Double = 0.0,
    val fundAmount: Double = 0.0,
    val fundRate: Double = 0.0,
    val paidPeriods: Int = 0,
    val prepayAmount: Double = 0.0,
    val alloc: String = CALC_ALLOC_PROPORTION,
)

internal data class LoanCalcRow(
    val period: Int,
    val payment: Double,
    val principal: Double,
    val interest: Double,
    val balance: Double,
    val splitCommercial: Double? = null,
    val splitFund: Double? = null,
)

internal data class LoanCalcSummary(
    val months: Int = 0,
    val firstPayment: Double = 0.0,
    val lastPayment: Double = 0.0,
    val monthlyDecrease: Double = 0.0,
    val totalPayment: Double = 0.0,
    val totalPrincipal: Double = 0.0,
    val totalInterest: Double = 0.0,
    val interestRatio: Double = 0.0,
    val closed: Boolean = false,
)

internal data class LoanCalcPart(
    val key: String,
    val amount: Double,
    val rate: Double,
    val months: Int,
    val firstPayment: Double,
    val lastPayment: Double,
    val monthlyDecrease: Double,
    val totalPayment: Double,
    val totalPrincipal: Double,
    val totalInterest: Double,
)

internal data class LoanCalcResult(
    val valid: Boolean = false,
    val error: String = "",
    val method: String = "",
    val months: Int = 0,
    val parts: List<LoanCalcPart> = emptyList(),
    val rows: List<LoanCalcRow> = emptyList(),
    val summary: LoanCalcSummary = LoanCalcSummary(),
)

private data class CalcRawRow(
    val period: Int,
    val payment: Long,
    val principal: Long,
    val interest: Long,
    val balance: Long,
    val split: Map<String, Long> = emptyMap(),
)

private data class CalcPlan(
    val rows: List<CalcRawRow> = emptyList(),
    val periods: Int = 0,
    val totalPayment: Long = 0L,
    val totalPrincipal: Long = 0L,
    val totalInterest: Long = 0L,
    val firstPayment: Long = 0L,
    val lastPayment: Long = 0L,
    val monthlyDecrease: Long = 0L,
    val closed: Boolean = false,
)

private fun calcFinishC(rows: List<CalcRawRow>, monthlyDecrease: Long = 0L): CalcPlan {
    var totalPayment = 0L
    var totalPrincipal = 0L
    var totalInterest = 0L
    for (r in rows) {
        totalPayment += r.payment
        totalPrincipal += r.principal
        totalInterest += r.interest
    }
    return CalcPlan(
        rows = rows,
        periods = rows.size,
        totalPayment = totalPayment,
        totalPrincipal = totalPrincipal,
        totalInterest = totalInterest,
        firstPayment = rows.firstOrNull()?.payment ?: 0L,
        lastPayment = rows.lastOrNull()?.payment ?: 0L,
        monthlyDecrease = monthlyDecrease,
        closed = rows.isNotEmpty() && rows.last().balance == 0L,
    )
}

private fun calcEmptyPlan(): CalcPlan = calcFinishC(emptyList())

private fun calcPlanByPeriodsC(balanceC: Long, ratePct: Double, periods: Int, method: String): CalcPlan {
    val rows = ArrayList<CalcRawRow>()
    var remain = balanceC
    val i = calcRateOf(ratePct)
    val n = periods
    if (n <= 0 || remain <= 0L) return calcEmptyPlan()
    var monthlyDecrease = 0L
    if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
        val perPrincipal = Math.round(remain.toDouble() / n)
        monthlyDecrease = Math.round(perPrincipal * i)
        var k = 1
        while (k <= n) {
            val interest = Math.round(remain * i)
            val principal = if (k == n) remain else min(perPrincipal, remain)
            remain -= principal
            rows.add(CalcRawRow(k, principal + interest, principal, interest, remain))
            if (remain <= 0L) break
            k++
        }
    } else {
        val pmt = calcAnnuityC(balanceC, ratePct, n)
        var k = 1
        while (k <= n) {
            val interest = Math.round(remain * i)
            var principal = pmt - interest
            if (k == n || principal >= remain) principal = remain
            else if (principal <= 0L) break
            remain -= principal
            rows.add(CalcRawRow(k, principal + interest, principal, interest, remain))
            if (remain <= 0L) break
            k++
        }
    }
    return calcFinishC(rows, monthlyDecrease)
}

private fun calcPlanByPaymentC(balanceC: Long, ratePct: Double, paymentC: Long, maxPeriods: Int = 0): CalcPlan {
    val rows = ArrayList<CalcRawRow>()
    var remain = balanceC
    val i = calcRateOf(ratePct)
    val pmt = max(0L, paymentC)
    val cap = min(if (maxPeriods > 0) maxPeriods else CALC_MAX_PERIODS, CALC_MAX_PERIODS)
    var k = 0
    while (remain > 0L && k < cap) {
        k++
        val interest = Math.round(remain * i)
        var principal = min(pmt - interest, remain)
        if (principal <= 0L) break
        if (k == cap) principal = remain
        remain -= principal
        rows.add(CalcRawRow(k, principal + interest, principal, interest, remain))
    }
    return calcFinishC(rows, 0L)
}

private fun calcPlanByPrincipalC(balanceC: Long, ratePct: Double, perPrincipalC: Long, maxPeriods: Int = 0): CalcPlan {
    val rows = ArrayList<CalcRawRow>()
    var remain = balanceC
    val i = calcRateOf(ratePct)
    val step = max(1L, perPrincipalC)
    val cap = min(if (maxPeriods > 0) maxPeriods else CALC_MAX_PERIODS, CALC_MAX_PERIODS)
    var k = 0
    while (remain > 0L && k < cap) {
        k++
        val interest = Math.round(remain * i)
        val principal = if (k == cap) remain else min(step, remain)
        remain -= principal
        rows.add(CalcRawRow(k, principal + interest, principal, interest, remain))
    }
    return calcFinishC(rows, Math.round(step * i))
}

private data class CalcRawPart(val key: String, val amount: Long, val rate: Double)

private fun calcBuildPartsC(input: LoanCalcInput): List<CalcRawPart> {
    val parts = ArrayList<CalcRawPart>()
    fun push(key: String, amountYuan: Double, rate: Double) {
        val amount = calcCents(amountYuan)
        if (amount > 0L) {
            val r = if (rate.isFinite()) max(0.0, rate) else 0.0
            parts.add(CalcRawPart(key, amount, r))
        }
    }
    when (input.type) {
        CALC_TYPE_COMBINED -> {
            push("commercial", input.commercialAmount, input.commercialRate)
            push("fund", input.fundAmount, input.fundRate)
        }
        CALC_TYPE_FUND -> push("fund", input.amount, input.rate)
        else -> push("commercial", input.amount, input.rate)
    }
    return parts
}

private fun calcValidateInput(input: LoanCalcInput): String {
    if (input.months < 1 || input.months > CALC_MAX_PERIODS) return "BAD_PERIODS"
    if (calcBuildPartsC(input).isEmpty()) return "NO_AMOUNT"
    return ""
}

private data class CorePart(
    val key: String,
    val amount: Long,
    val rate: Double,
    val schedule: CalcPlan,
    val perPrincipalC: Long,
    val paymentC: Long,
    val paidInterestC: Long = 0L,
    val paidPrincipalC: Long = 0L,
    val remainingC: Long = 0L,
    val remainingInterestC: Long = 0L,
)

private data class CorePlan(
    val months: Int,
    val method: String,
    val parts: List<CorePart>,
    val merged: CalcPlan,
)

private fun calcMergeKeyedPartsC(parts: List<Pair<String, CalcPlan>>): CalcPlan {
    val len = parts.maxOfOrNull { it.second.rows.size } ?: 0
    var totalPayment = 0L
    var totalPrincipal = 0L
    var totalInterest = 0L
    var monthlyDecrease = 0L
    for ((_, p) in parts) monthlyDecrease += p.monthlyDecrease
    val rows = ArrayList<CalcRawRow>(len)
    for (idx in 0 until len) {
        var payment = 0L
        var principal = 0L
        var interest = 0L
        var balance = 0L
        val split = LinkedHashMap<String, Long>()
        for ((key, p) in parts) {
            val r = p.rows.getOrNull(idx) ?: continue
            payment += r.payment
            principal += r.principal
            interest += r.interest
            balance += r.balance
            split[key] = r.payment
        }
        totalPayment += payment
        totalPrincipal += principal
        totalInterest += interest
        rows.add(CalcRawRow(idx + 1, payment, principal, interest, balance, split))
    }
    return CalcPlan(
        rows = rows,
        periods = rows.size,
        totalPayment = totalPayment,
        totalPrincipal = totalPrincipal,
        totalInterest = totalInterest,
        firstPayment = rows.firstOrNull()?.payment ?: 0L,
        lastPayment = rows.lastOrNull()?.payment ?: 0L,
        monthlyDecrease = monthlyDecrease,
        closed = rows.isNotEmpty() && rows.last().balance == 0L,
    )
}

private fun calcComputeCoreC(input: LoanCalcInput): CorePlan {
    val months = input.months
    val method = if (input.method == REPAY_METHOD_EQUAL_PRINCIPAL) {
        REPAY_METHOD_EQUAL_PRINCIPAL
    } else {
        REPAY_METHOD_EQUAL_INSTALLMENT
    }
    val parts = calcBuildPartsC(input).map { p ->
        val schedule = calcPlanByPeriodsC(p.amount, p.rate, months, method)
        CorePart(
            key = p.key,
            amount = p.amount,
            rate = p.rate,
            schedule = schedule,
            perPrincipalC = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) Math.round(p.amount.toDouble() / months) else 0L,
            paymentC = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) 0L else calcAnnuityC(p.amount, p.rate, months),
        )
    }
    val merged = calcMergeKeyedPartsC(parts.map { it.key to it.schedule })
    return CorePlan(months, method, parts, merged)
}

private fun calcRowsToYuan(rows: List<CalcRawRow>): List<LoanCalcRow> = rows.map { r ->
    LoanCalcRow(
        period = r.period,
        payment = calcYuan(r.payment),
        principal = calcYuan(r.principal),
        interest = calcYuan(r.interest),
        balance = calcYuan(r.balance),
        splitCommercial = if (r.split.containsKey("commercial")) calcYuan(r.split["commercial"] ?: 0L) else null,
        splitFund = if (r.split.containsKey("fund")) calcYuan(r.split["fund"] ?: 0L) else null,
    )
}

private fun calcSummaryOfYuan(plan: CalcPlan): LoanCalcSummary = LoanCalcSummary(
    months = plan.periods,
    firstPayment = calcYuan(plan.firstPayment),
    lastPayment = calcYuan(plan.lastPayment),
    monthlyDecrease = calcYuan(plan.monthlyDecrease),
    totalPayment = calcYuan(plan.totalPayment),
    totalPrincipal = calcYuan(plan.totalPrincipal),
    totalInterest = calcYuan(plan.totalInterest),
    interestRatio = if (plan.totalPrincipal > 0L) plan.totalInterest.toDouble() / plan.totalPrincipal.toDouble() else 0.0,
    closed = plan.closed,
)

internal fun calculateLoan(input: LoanCalcInput): LoanCalcResult {
    val error = calcValidateInput(input)
    if (error.isNotEmpty()) {
        return LoanCalcResult(valid = false, error = error, summary = LoanCalcSummary())
    }
    val core = calcComputeCoreC(input)
    val merged = core.merged
    return LoanCalcResult(
        valid = true,
        error = "",
        method = core.method,
        months = core.months,
        parts = core.parts.map { p ->
            LoanCalcPart(
                key = p.key,
                amount = calcYuan(p.amount),
                rate = p.rate,
                months = p.schedule.periods,
                firstPayment = calcYuan(p.schedule.firstPayment),
                lastPayment = calcYuan(p.schedule.lastPayment),
                monthlyDecrease = calcYuan(p.schedule.monthlyDecrease),
                totalPayment = calcYuan(p.schedule.totalPayment),
                totalPrincipal = calcYuan(p.schedule.totalPrincipal),
                totalInterest = calcYuan(p.schedule.totalInterest),
            )
        },
        rows = calcRowsToYuan(merged.rows),
        summary = calcSummaryOfYuan(merged),
    )
}

/* ---------------- 提前还款 ---------------- */

internal data class PrepayBaseline(
    val periods: Int,
    val rows: List<LoanCalcRow>,
    val nextPayment: Double,
    val lastPayment: Double,
    val monthlyDecrease: Double,
    val remainingInterest: Double,
    val totalInterest: Double,
)

internal data class PrepayOptionPart(
    val key: String,
    val rate: Double,
    val amount: Double,
    val remaining: Double,
    val prepayAmount: Double,
    val newBalance: Double,
    val periods: Int,
    val firstPayment: Double,
    val lastPayment: Double,
    val monthlyDecrease: Double,
    val remainingInterest: Double,
    val savedInterest: Double,
)

internal data class PrepayOption(
    val strategy: String,
    val periods: Int,
    val savedPeriods: Int,
    val firstPayment: Double,
    val lastPayment: Double,
    val monthlyDecrease: Double,
    val monthlySaved: Double,
    val remainingInterest: Double,
    val totalInterest: Double,
    val savedInterest: Double,
    val savedRatio: Double,
    val rows: List<LoanCalcRow>,
    val parts: List<PrepayOptionPart>,
)

internal data class PrepayResult(
    val valid: Boolean = false,
    val error: String = "",
    val method: String = "",
    val months: Int = 0,
    val paidPeriods: Int = 0,
    val remainPeriods: Int = 0,
    val prepayZero: Boolean = true,
    val paidPrincipal: Double = 0.0,
    val paidInterest: Double = 0.0,
    val paidTotal: Double = 0.0,
    val remainingPrincipal: Double = 0.0,
    val remainingPeriods: Int = 0,
    val remainingInterest: Double = 0.0,
    val prepayAmount: Double = 0.0,
    val prepayCapped: Boolean = false,
    val alloc: Map<String, Double> = emptyMap(),
    val baseline: PrepayBaseline? = null,
    val options: Map<String, PrepayOption> = emptyMap(),
)

private fun calcAllocatePrepay(parts: List<CorePart>, prepayC: Long, mode: String): Map<String, Long> {
    val alloc = LinkedHashMap<String, Long>()
    for (p in parts) alloc[p.key] = 0L
    var left = prepayC
    if (left <= 0L) return alloc
    if (mode == CALC_ALLOC_HIGH_RATE) {
        for (p in parts.sortedByDescending { it.rate }) {
            if (left <= 0L) break
            val take = min(left, p.remainingC)
            alloc[p.key] = take
            left -= take
        }
        return alloc
    }
    val total = parts.sumOf { it.remainingC }
    if (total <= 0L) return alloc
    var assigned = 0L
    parts.forEachIndexed { idx, p ->
        var take = if (idx == parts.lastIndex) {
            prepayC - assigned
        } else {
            Math.round((prepayC.toDouble() * p.remainingC.toDouble()) / total.toDouble())
        }
        take = max(0L, min(take, p.remainingC))
        alloc[p.key] = take
        assigned += take
    }
    var leftover = prepayC - assigned
    for (p in parts) {
        if (leftover <= 0L) break
        val room = p.remainingC - (alloc[p.key] ?: 0L)
        val add = min(room, leftover)
        alloc[p.key] = (alloc[p.key] ?: 0L) + add
        leftover -= add
    }
    return alloc
}

private data class SimPlan(
    val key: String,
    val rate: Double,
    val amount: Long,
    val cut: Long,
    val balance: Long,
    val schedule: CalcPlan,
)

private data class SimResult(val plans: List<SimPlan>, val merged: CalcPlan)

private fun calcSimulateStrategy(
    core: CorePlan,
    parts: List<CorePart>,
    alloc: Map<String, Long>,
    strategy: String,
    paidPeriods: Int,
): SimResult {
    val remainPeriods = core.months - paidPeriods
    val plans = parts.map { p ->
        val cut = alloc[p.key] ?: 0L
        val balance = max(0L, p.remainingC - cut)
        val schedule = if (balance <= 0L || remainPeriods <= 0) {
            calcEmptyPlan()
        } else if (strategy == PREPAY_STRATEGY_SHORTEN) {
            if (core.method == REPAY_METHOD_EQUAL_PRINCIPAL) {
                calcPlanByPrincipalC(balance, p.rate, p.perPrincipalC, remainPeriods)
            } else {
                calcPlanByPaymentC(balance, p.rate, p.paymentC, remainPeriods)
            }
        } else {
            calcPlanByPeriodsC(balance, p.rate, remainPeriods, core.method)
        }
        SimPlan(p.key, p.rate, p.amount, cut, balance, schedule)
    }
    return SimResult(plans, calcMergeKeyedPartsC(plans.map { it.key to it.schedule }))
}

internal fun prepaymentComparison(input: LoanCalcInput): PrepayResult {
    val error = calcValidateInput(input)
    if (error.isNotEmpty()) return PrepayResult(valid = false, error = error)
    val core = calcComputeCoreC(input)
    val paidPeriods = min(max(0, input.paidPeriods), core.months)
    val parts = core.parts.map { p ->
        val paidRows = p.schedule.rows.take(paidPeriods)
        val paidInterestC = paidRows.sumOf { it.interest }
        val paidPrincipalC = paidRows.sumOf { it.principal }
        val remainingC = max(0L, p.amount - paidPrincipalC)
        val remainingInterestC = p.schedule.rows.drop(paidPeriods).sumOf { it.interest }
        p.copy(
            paidInterestC = paidInterestC,
            paidPrincipalC = paidPrincipalC,
            remainingC = remainingC,
            remainingInterestC = remainingInterestC,
        )
    }
    val remainingC = parts.sumOf { it.remainingC }
    val paidInterestC = parts.sumOf { it.paidInterestC }
    val paidPrincipalC = parts.sumOf { it.paidPrincipalC }
    val prepayRequestedC = calcCents(input.prepayAmount)
    val prepayC = min(max(0L, prepayRequestedC), remainingC)
    val alloc = calcAllocatePrepay(parts, prepayC, input.alloc)
    val remainPeriods = core.months - paidPeriods
    val baseRows = core.merged.rows.drop(paidPeriods)
    val baseRemainingInterestC = baseRows.sumOf { it.interest }
    val baseline = PrepayBaseline(
        periods = remainPeriods,
        rows = calcRowsToYuan(baseRows),
        nextPayment = baseRows.firstOrNull()?.let { calcYuan(it.payment) } ?: 0.0,
        lastPayment = baseRows.lastOrNull()?.let { calcYuan(it.payment) } ?: 0.0,
        monthlyDecrease = calcYuan(core.merged.monthlyDecrease),
        remainingInterest = calcYuan(baseRemainingInterestC),
        totalInterest = calcYuan(core.merged.totalInterest),
    )

    fun buildOption(strategy: String): PrepayOption {
        val sim = calcSimulateStrategy(core, parts, alloc, strategy, paidPeriods)
        val merged = sim.merged
        val remainingInterestC = merged.totalInterest
        val savedInterestC = max(0L, baseRemainingInterestC - remainingInterestC)
        return PrepayOption(
            strategy = strategy,
            periods = merged.periods,
            savedPeriods = max(0, remainPeriods - merged.periods),
            firstPayment = calcYuan(merged.firstPayment),
            lastPayment = calcYuan(merged.lastPayment),
            monthlyDecrease = calcYuan(merged.monthlyDecrease),
            monthlySaved = max(
                0.0,
                calcYuan((baseRows.firstOrNull()?.payment ?: 0L) - merged.firstPayment),
            ),
            remainingInterest = calcYuan(remainingInterestC),
            totalInterest = calcYuan(paidInterestC + remainingInterestC),
            savedInterest = calcYuan(savedInterestC),
            savedRatio = if (baseRemainingInterestC > 0L) {
                savedInterestC.toDouble() / baseRemainingInterestC.toDouble()
            } else {
                0.0
            },
            rows = calcRowsToYuan(merged.rows),
            parts = sim.plans.map { pl ->
                val before = parts.firstOrNull { it.key == pl.key }
                val savedC = max(0L, (before?.remainingInterestC ?: 0L) - pl.schedule.totalInterest)
                PrepayOptionPart(
                    key = pl.key,
                    rate = pl.rate,
                    amount = calcYuan(pl.amount),
                    remaining = calcYuan(before?.remainingC ?: 0L),
                    prepayAmount = calcYuan(pl.cut),
                    newBalance = calcYuan(pl.balance),
                    periods = pl.schedule.periods,
                    firstPayment = calcYuan(pl.schedule.firstPayment),
                    lastPayment = calcYuan(pl.schedule.lastPayment),
                    monthlyDecrease = calcYuan(pl.schedule.monthlyDecrease),
                    remainingInterest = calcYuan(pl.schedule.totalInterest),
                    savedInterest = calcYuan(savedC),
                )
            },
        )
    }

    val shorten = buildOption(PREPAY_STRATEGY_SHORTEN)
    val reduce = buildOption(PREPAY_STRATEGY_REDUCE)
    return PrepayResult(
        valid = true,
        error = "",
        method = core.method,
        months = core.months,
        paidPeriods = paidPeriods,
        remainPeriods = remainPeriods,
        prepayZero = prepayC <= 0L,
        paidPrincipal = calcYuan(paidPrincipalC),
        paidInterest = calcYuan(paidInterestC),
        paidTotal = calcYuan(paidPrincipalC + paidInterestC),
        remainingPrincipal = calcYuan(remainingC),
        remainingPeriods = remainPeriods,
        remainingInterest = calcYuan(baseRemainingInterestC),
        prepayAmount = calcYuan(prepayC),
        prepayCapped = prepayRequestedC > remainingC,
        alloc = parts.associate { it.key to calcYuan(alloc[it.key] ?: 0L) },
        baseline = baseline,
        options = mapOf(PREPAY_STRATEGY_SHORTEN to shorten, PREPAY_STRATEGY_REDUCE to reduce),
    )
}

/* ---------------- 反推利率 ---------------- */

internal data class SolveRateResult(
    val valid: Boolean = false,
    val error: String = "",
    val method: String = "",
    val months: Int = 0,
    val monthlyRate: Double = 0.0,
    val annualRate: Double = 0.0,
    val effectiveRate: Double = 0.0,
    val surfaceRate: Double = 0.0,
    val checkPayment: Double = 0.0,
    val rows: List<LoanCalcRow> = emptyList(),
    val summary: LoanCalcSummary = LoanCalcSummary(),
)

private fun solveCashFlowRate(
    balanceC: Long,
    periods: Int,
    paymentC: Long,
    firstPaymentC: Long,
    firstDays: Int,
): Double {
    val n = max(1, periods)
    val c1 = if (firstPaymentC > 0L) firstPaymentC else paymentC
    val t1 = calcNormalizeDays(firstDays) / 30.0
    fun npv(i: Double): Double {
        var v = -balanceC.toDouble() + c1.toDouble() * (1.0 + i).pow(-t1)
        for (k in 2..n) {
            v += paymentC.toDouble() * (1.0 + i).pow(-(t1 + k - 1))
        }
        return v
    }
    if (npv(0.0) <= 0.0) return Double.NaN
    var lo = 0.0
    var hi = 0.01
    while (npv(hi) > 0.0 && hi < CALC_MAX_SOLVE_MONTHLY_RATE) {
        hi = min(CALC_MAX_SOLVE_MONTHLY_RATE, hi * 2.0)
    }
    if (npv(hi) > 0.0) return Double.NaN
    var k = 0
    while (k < 200 && hi - lo > 1e-15) {
        val mid = (lo + hi) / 2.0
        if (npv(mid) > 0.0) lo = mid else hi = mid
        k++
    }
    return (lo + hi) / 2.0
}

internal fun solveRate(
    amount: Double,
    monthsInput: Int,
    payment: Double,
    firstPayment: Double = 0.0,
    firstDaysInput: Int = 0,
    methodInput: String = REPAY_METHOD_EQUAL_INSTALLMENT,
): SolveRateResult {
    val months = monthsInput
    val method = if (methodInput == REPAY_METHOD_EQUAL_PRINCIPAL) {
        REPAY_METHOD_EQUAL_PRINCIPAL
    } else {
        REPAY_METHOD_EQUAL_INSTALLMENT
    }
    val amountC = calcCents(amount)
    val paymentC = calcCents(payment)
    val firstDaysRaw = firstDaysInput
    val firstDays = calcNormalizeDays(firstDaysRaw)
    val firstPaymentC = calcCents(firstPayment)

    fun invalid(error: String) = SolveRateResult(valid = false, error = error, method = method)

    if (months < 1 || months > CALC_MAX_PERIODS) return invalid("BAD_PERIODS")
    if (amountC <= 0L) return invalid("NO_AMOUNT")
    if (paymentC <= 0L) return invalid("NO_PAYMENT")
    if (paymentC.toDouble() <= amountC.toDouble() / months) return invalid("PAYMENT_TOO_LOW")
    if (firstDaysRaw != 0 && !(firstDays in 1..CALC_MAX_FIRST_DAYS)) return invalid("BAD_FIRST_DAYS")

    val monthly = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
        (paymentC.toDouble() - amountC.toDouble() / months) / (amountC.toDouble() * (firstDays / 30.0))
    } else {
        solveCashFlowRate(amountC, months, paymentC, firstPaymentC, firstDays)
    }
    if (!monthly.isFinite() || monthly > CALC_MAX_SOLVE_MONTHLY_RATE) return invalid("RATE_TOO_HIGH")
    if (firstPaymentC > 0L && firstPaymentC.toDouble() <= calcFirstInterestC(amountC, monthly * 1200.0, firstDays)) {
        return invalid("FIRST_PAYMENT_TOO_LOW")
    }

    val annualPct = monthly * 1200.0
    val ledger = loanLedger(
        LoanEngineInput(
            amount = calcYuan(amountC),
            months = months,
            method = method,
            rate = annualPct,
            firstDays = firstDays,
            firstPayment = if (firstPaymentC > 0L) calcYuan(firstPaymentC) else null,
            events = emptyList(),
        ),
    )
    val rows = ledger.rows.map { r ->
        LoanCalcRow(
            period = r.period,
            payment = r.payment,
            principal = r.principal,
            interest = r.interest,
            balance = r.balance,
        )
    }
    val totalPayment = rows.sumOf { it.payment }
    val totalPrincipal = rows.sumOf { it.principal }
    val totalInterest = rows.sumOf { it.interest }
    val plan = CalcPlan(
        rows = emptyList(),
        periods = rows.size,
        totalPayment = calcCents(totalPayment),
        totalPrincipal = calcCents(totalPrincipal),
        totalInterest = calcCents(totalInterest),
        firstPayment = rows.firstOrNull()?.let { calcCents(it.payment) } ?: 0L,
        lastPayment = rows.lastOrNull()?.let { calcCents(it.payment) } ?: 0L,
        monthlyDecrease = 0L,
        closed = rows.isNotEmpty() && rows.last().balance <= 0.0,
    )
    val summary = calcSummaryOfYuan(plan)
    return SolveRateResult(
        valid = true,
        error = "",
        method = method,
        months = rows.size,
        monthlyRate = monthly * 100.0,
        annualRate = annualPct,
        effectiveRate = ((1.0 + monthly).pow(12.0) - 1.0) * 100.0,
        surfaceRate = (plan.totalInterest.toDouble() / amountC.toDouble() / (months / 12.0)) * 100.0,
        checkPayment = calcYuan(plan.firstPayment),
        rows = rows,
        summary = summary,
    )
}
