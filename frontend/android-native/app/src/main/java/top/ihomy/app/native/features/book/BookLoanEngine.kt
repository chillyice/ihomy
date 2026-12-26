package top.ihomy.app.nativeclient.features.book

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiError
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

// 贷款计算核心的 Kotlin 移植,逐行对齐 Web `frontend/src/utils/loan.js` 与 `loanRepay.js`。
// 金额内部统一用「分」(Long)计算,利率为年利率百分数(3.1 表示 3.1%)。

internal const val LOAN_EVENT_RATE_CHANGE = "RATE_CHANGE"
internal const val LOAN_EVENT_PREPAY = "PREPAY"
internal const val LOAN_EVENT_ACCOUNT_CHANGE = "ACCOUNT_CHANGE"
internal const val REPAY_METHOD_EQUAL_INSTALLMENT = "EQUAL_INSTALLMENT"
internal const val REPAY_METHOD_EQUAL_PRINCIPAL = "EQUAL_PRINCIPAL"
internal const val PREPAY_STRATEGY_SHORTEN = "SHORTEN"
internal const val PREPAY_STRATEGY_REDUCE = "REDUCE"

internal const val DEFAULT_FIRST_DAYS = 30
internal const val MAX_FIRST_DAYS = 366
internal const val MAX_PERIODS = 1200

internal fun jsRound(value: Double): Long = if (!value.isFinite()) 0L else Math.round(value)

private fun rateOf(ratePct: Double): Double = ratePct / 1200.0

private fun normalizeDays(days: Int): Int = if (days > 0) days else DEFAULT_FIRST_DAYS

private fun toYuanC(v: Long): Double = v / 100.0

internal fun loanParseDate(value: String?): LocalDate? {
    if (value.isNullOrBlank()) return null
    return runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
}

internal fun loanDaysBetween(from: String?, to: String?): Long {
    val a = loanParseDate(from) ?: return 0
    val b = loanParseDate(to) ?: return 0
    return ChronoUnit.DAYS.between(a, b)
}

internal fun periodYearMonth(firstPayDate: String?, period: Int): String {
    val f = loanParseDate(firstPayDate) ?: return ""
    if (period < 1) return ""
    val total = f.year * 12 + (f.monthValue - 1) + (period - 1)
    val y = total / 12
    val m = total % 12 + 1
    return "$y-${m.toString().padStart(2, '0')}"
}

internal fun periodsPaid(firstPayDate: String?, today: LocalDate = LocalDate.now()): Int {
    val f = loanParseDate(firstPayDate) ?: return 0
    var n = today.year * 12 + today.monthValue - (f.year * 12 + f.monthValue)
    if (n < 0) return 0
    if (today.dayOfMonth < min(f.dayOfMonth, today.lengthOfMonth())) n -= 1
    return max(0, n + 1)
}

internal fun periodDate(firstPayDate: String?, period: Int): String {
    val f = loanParseDate(firstPayDate) ?: return ""
    if (period < 1) return ""
    val total = f.year * 12 + (f.monthValue - 1) + (period - 1)
    val y = total / 12
    val m = total % 12 + 1
    val daysInMonth = YearMonth.of(y, m).lengthOfMonth()
    val d = min(f.dayOfMonth, daysInMonth)
    return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

private fun firstPeriodInterestC(amountC: Long, ratePct: Double, days: Int): Long {
    val d = normalizeDays(days)
    return Math.round((amountC.toDouble() * ratePct * d) / 36000.0)
}

internal fun firstPaymentPreview(
    amount: Double,
    months: Int,
    method: String?,
    rate: Double,
    firstDays: Int,
): Double {
    val amountC = toCents(amount)
    if (amountC <= 0 || months < 1) return 0.0
    val r = max(0.0, if (rate.isFinite()) rate else 0.0)
    val days = normalizeDays(firstDays)
    val interest = firstPeriodInterestC(amountC, r, days)
    val principal = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
        Math.round(amountC.toDouble() / months)
    } else {
        annuityPaymentC(amountC, r, months) - Math.round(amountC * rateOf(r))
    }
    return max(0L, principal) .plus(interest).let { it / 100.0 }
}

private fun annuityPaymentC(balanceC: Long, ratePct: Double, periods: Int): Long {
    val i = rateOf(ratePct)
    if (i <= 0) return Math.round(balanceC.toDouble() / periods)
    val f = (1.0 + i).pow(periods.toDouble())
    return Math.round((balanceC.toDouble() * i * f) / (f - 1.0))
}

// ---------- 原始计划行(分) ----------

private data class RawRow(
    var period: Int,
    var payment: Long,
    var principal: Long,
    var interest: Long,
    var balance: Long,
    var rate: Double = 0.0,
    var days: Int = 0,
    var transition: Boolean = false,
    var prepayInterest: Long = 0,
    var prepayDays: Int = 0,
    var events: List<LoanLedgerFlag> = emptyList(),
    var split: Map<String, Long> = emptyMap(),
)

private data class RawPlan(
    val rows: List<RawRow>,
    val periods: Int,
    val totalPayment: Long,
    val totalPrincipal: Long,
    val totalInterest: Long,
    val firstPayment: Long,
    val lastPayment: Long,
    val monthlyDecrease: Long,
    val closed: Boolean,
)

private fun finishC(rows: List<RawRow>, monthlyDecrease: Long = 0L): RawPlan {
    var totalPayment = 0L
    var totalPrincipal = 0L
    var totalInterest = 0L
    for (r in rows) {
        totalPayment += r.payment
        totalPrincipal += r.principal
        totalInterest += r.interest
    }
    return RawPlan(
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

private fun planByPeriodsC(balanceC: Long, ratePct: Double, periods: Int, method: String): RawPlan {
    val rows = ArrayList<RawRow>()
    var remain = balanceC
    val i = rateOf(ratePct)
    val n = periods
    if (n <= 0 || remain <= 0) return finishC(emptyList())
    var monthlyDecrease = 0L
    if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
        val perPrincipal = Math.round(remain.toDouble() / n)
        monthlyDecrease = Math.round(perPrincipal * i)
        for (k in 1..n) {
            val interest = Math.round(remain * i)
            val principal = if (k == n) remain else min(perPrincipal, remain)
            remain -= principal
            rows.add(RawRow(k, principal + interest, principal, interest, remain))
            if (remain <= 0) break
        }
    } else {
        val pmt = annuityPaymentC(balanceC, ratePct, n)
        for (k in 1..n) {
            val interest = Math.round(remain * i)
            var principal = pmt - interest
            if (k == n || principal >= remain) principal = remain
            else if (principal <= 0) break
            remain -= principal
            rows.add(RawRow(k, principal + interest, principal, interest, remain))
            if (remain <= 0) break
        }
    }
    return finishC(rows, monthlyDecrease)
}

private fun planByPaymentC(balanceC: Long, ratePct: Double, paymentC: Long, maxPeriods: Int = 0): RawPlan {
    val rows = ArrayList<RawRow>()
    var remain = balanceC
    val i = rateOf(ratePct)
    val pmt = paymentC
    val cap = min(if (maxPeriods > 0) maxPeriods else MAX_PERIODS, MAX_PERIODS)
    var k = 0
    while (remain > 0 && k < cap) {
        k++
        val interest = Math.round(remain * i)
        var principal = min(pmt - interest, remain)
        if (principal <= 0) break
        if (k == cap) principal = remain
        remain -= principal
        rows.add(RawRow(k, principal + interest, principal, interest, remain))
    }
    return finishC(rows, 0)
}

private fun planByPrincipalC(balanceC: Long, ratePct: Double, perPrincipalC: Long, maxPeriods: Int = 0): RawPlan {
    val rows = ArrayList<RawRow>()
    var remain = balanceC
    val i = rateOf(ratePct)
    val step = max(1L, perPrincipalC)
    val cap = min(if (maxPeriods > 0) maxPeriods else MAX_PERIODS, MAX_PERIODS)
    var k = 0
    while (remain > 0 && k < cap) {
        k++
        val interest = Math.round(remain * i)
        val principal = if (k == cap) remain else min(step, remain)
        remain -= principal
        rows.add(RawRow(k, principal + interest, principal, interest, remain))
    }
    return finishC(rows, Math.round(step * i))
}

// ---------- 对外流水模型 ----------

@Serializable
data class LoanLedgerFlag(
    val type: String,
    val rate: Double? = null,
    val amount: Double? = null,
    val strategy: String? = null,
)

@Serializable
data class LoanLedgerRow(
    val period: Int,
    val rate: Double,
    val payment: Double,
    val principal: Double,
    val interest: Double,
    val balance: Double,
    val days: Int,
    val transition: Boolean,
    val prepayInterest: Double,
    val prepayDays: Int,
    val events: List<LoanLedgerFlag>,
    val rateChanged: Boolean,
    val prepaid: Boolean,
    val dueDate: String? = null,
    val accountId: Long? = null,
)

@Serializable
data class LoanSegment(
    val fromPeriod: Int,
    val toPeriod: Int,
    val rate: Double,
    val payment: Double,
    val firstPayment: Double,
    val transitionPayment: Double,
    val lastPayment: Double,
    val interest: Double,
    val principal: Double,
)

@Serializable
data class LoanLedgerSummary(
    val months: Int = 0,
    val periods: Int = 0,
    val settled: Boolean = false,
    val settledAt: Int = 0,
    val firstPayment: Double = 0.0,
    val lastPayment: Double = 0.0,
    val totalPayment: Double = 0.0,
    val totalPrincipal: Double = 0.0,
    val totalInterest: Double = 0.0,
    val interestRatio: Double = 0.0,
    val prepaidTotal: Double = 0.0,
    val prepayInterest: Double = 0.0,
    val currentRate: Double = 0.0,
)

@Serializable
data class LoanBaseline(
    val periods: Int = 0,
    val settledAt: Int = 0,
    val totalPayment: Double = 0.0,
    val totalInterest: Double = 0.0,
)

@Serializable
data class LoanDelta(
    val rateImpact: Double = 0.0,
    val prepaySaved: Double = 0.0,
    val totalDiff: Double = 0.0,
)

@Serializable
data class LoanLedger(
    val valid: Boolean = false,
    val error: String = "",
    val method: String = "",
    val months: Int = 0,
    val firstDays: Int = DEFAULT_FIRST_DAYS,
    val firstPayment: Double = 0.0,
    val rows: List<LoanLedgerRow> = emptyList(),
    val segments: List<LoanSegment> = emptyList(),
    val summary: LoanLedgerSummary = LoanLedgerSummary(),
    val settled: Boolean = false,
    val settledAt: Int = 0,
    val baseline: LoanBaseline? = null,
    val delta: LoanDelta? = null,
)

internal data class LoanEventInput(
    val type: String,
    val effectivePeriod: Int,
    val triggerDate: String? = null,
    val rate: Double? = null,
    val amount: Double? = null,
    val strategy: String? = null,
    val accountId: Long? = null,
)

internal data class LoanEngineInput(
    val amount: Double,
    val months: Int,
    val method: String,
    val rate: Double,
    val loanDate: String? = null,
    val firstPayDate: String? = null,
    val firstDays: Int = DEFAULT_FIRST_DAYS,
    val firstPayment: Double? = null,
    val events: List<LoanEventInput> = emptyList(),
)

private sealed class NormalizedEvent {
    abstract val period: Int
    abstract val type: String
    data class Rate(override val period: Int, val ratePct: Double, val triggerDate: String?) : NormalizedEvent() {
        override val type: String = LOAN_EVENT_RATE_CHANGE
    }
    data class Prepay(override val period: Int, val amountC: Long, val strategy: String, val triggerDate: String?) : NormalizedEvent() {
        override val type: String = LOAN_EVENT_PREPAY
    }
    data class Account(override val period: Int, val accountId: Long?) : NormalizedEvent() {
        override val type: String = LOAN_EVENT_ACCOUNT_CHANGE
    }
}

private data class NormalizedEvents(val events: List<NormalizedEvent>, val error: String)

private fun normalizeLedgerEvents(events: List<LoanEventInput>, months: Int): NormalizedEvents {
    val list = ArrayList<NormalizedEvent>()
    for (raw in events) {
        val period = raw.effectivePeriod
        if (period < 1 || period > months) return NormalizedEvents(emptyList(), "BAD_EVENT_PERIOD")
        when (raw.type) {
            LOAN_EVENT_RATE_CHANGE -> {
                val r = raw.rate
                if (r == null || !r.isFinite() || r < 0 || r > 100) return NormalizedEvents(emptyList(), "BAD_EVENT_VALUE")
                list.add(NormalizedEvent.Rate(period, r, raw.triggerDate?.takeIf { it.isNotBlank() }))
            }
            LOAN_EVENT_PREPAY -> {
                val amountC = toCents(raw.amount)
                if (amountC <= 0) return NormalizedEvents(emptyList(), "BAD_EVENT_VALUE")
                list.add(
                    NormalizedEvent.Prepay(
                        period = period,
                        amountC = amountC,
                        strategy = if (raw.strategy == PREPAY_STRATEGY_REDUCE) PREPAY_STRATEGY_REDUCE else PREPAY_STRATEGY_SHORTEN,
                        triggerDate = raw.triggerDate?.takeIf { it.isNotBlank() },
                    ),
                )
            }
            LOAN_EVENT_ACCOUNT_CHANGE -> {
                list.add(NormalizedEvent.Account(period, raw.accountId))
            }
            else -> return NormalizedEvents(emptyList(), "BAD_EVENT_VALUE")
        }
    }
    val rank: (String) -> Int = {
        when (it) {
            LOAN_EVENT_RATE_CHANGE -> 0
            LOAN_EVENT_ACCOUNT_CHANGE -> 1
            else -> 2
        }
    }
    list.sortWith(compareBy<NormalizedEvent> { it.period }.thenBy { rank(it.type) })
    return NormalizedEvents(list, "")
}

internal fun loanAccountOfPeriod(loan: LoanItem, period: Int): Long? {
    if (period < 1) return null
    var accountId: Long? = loan.accountId
    val changes = loan.events
        .filter { it.type == LOAN_EVENT_ACCOUNT_CHANGE }
        .map { it.effectivePeriod to it.accountId }
        .filter { it.first >= 1 }
        .sortedBy { it.first }
    for ((p, id) in changes) {
        if (p >= period) break
        accountId = id
    }
    return accountId
}

private fun rateChangeDaysInPeriod(firstPayDate: String?, period: Int, triggerDate: String?): Int {
    if (firstPayDate.isNullOrBlank() || triggerDate.isNullOrBlank()) return 0
    val due = periodDate(firstPayDate, period)
    if (due.isEmpty()) return 0
    return max(0, min(DEFAULT_FIRST_DAYS, loanDaysBetween(triggerDate, due).toInt()))
}

private fun prepayDayInterestC(baseC: Long, ratePct: Double, fromDate: String?, toDate: String?): Pair<Int, Long> {
    if (fromDate.isNullOrBlank() || toDate.isNullOrBlank()) return 0 to 0L
    val days = max(0, min(DEFAULT_FIRST_DAYS, loanDaysBetween(fromDate, toDate).toInt()))
    if (days <= 0) return 0 to 0L
    return days to Math.round((baseC.toDouble() * ratePct * days) / 36000.0)
}

private data class LedgerRun(
    val rows: List<RawRow>,
    val settledAt: Int,
    val prepaidTotal: Long,
    val planEnd: Int,
    val settled: Boolean,
)

private fun periodsToPayoffC(balanceC: Long, ratePct: Double, stepC: Long, method: String): Int {
    val i = rateOf(ratePct)
    var remain = balanceC
    var n = 0
    while (remain > 0 && n < MAX_PERIODS) {
        n++
        val interest = Math.round(remain * i)
        val principal = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) min(stepC, remain) else min(stepC - interest, remain)
        if (principal <= 0) return MAX_PERIODS
        remain -= principal
    }
    return n
}

private fun runLedgerC(
    amountC: Long,
    months: Int,
    method: String,
    rate0: Double,
    firstDays: Int,
    firstPaymentC: Long,
    firstPayDate: String?,
    events: List<NormalizedEvent>,
): LedgerRun {
    val byPeriod = HashMap<Int, MutableList<NormalizedEvent>>()
    for (e in events) byPeriod.getOrPut(e.period) { ArrayList() }.add(e)

    val rows = ArrayList<RawRow>()
    var remain = amountC
    var rate = rate0
    var planEnd = months
    var payment = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) 0L else annuityPaymentC(amountC, rate0, months)
    var perPrincipal = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) max(1L, Math.round(amountC.toDouble() / months)) else 0L
    var prepaidTotal = 0L
    var settledAt = 0
    var pendingRecalc = false

    var k = 1
    while (k <= planEnd && k <= MAX_PERIODS && remain > 0) {
        val flags = ArrayList<LoanLedgerFlag>()
        var recalc = pendingRecalc
        pendingRecalc = false
        var transition: Pair<Double, Int>? = null
        var shorten = false
        var prepayExtraC = 0L
        var prepayExtraDays = 0
        var accruedTo = periodDate(firstPayDate, k - 1)
        for (e in byPeriod[k - 1].orEmpty()) {
            when (e) {
                is NormalizedEvent.Rate -> {
                    val days = rateChangeDaysInPeriod(firstPayDate, k, e.triggerDate)
                    if (days > 0 && days < DEFAULT_FIRST_DAYS) {
                        transition = rate to days
                        rate = e.ratePct
                        pendingRecalc = true
                    } else {
                        rate = e.ratePct
                        recalc = true
                    }
                    flags.add(LoanLedgerFlag(LOAN_EVENT_RATE_CHANGE, rate = e.ratePct))
                }
                is NormalizedEvent.Prepay -> {
                    val cut = min(e.amountC, remain)
                    val extra = prepayDayInterestC(cut, rate, accruedTo, e.triggerDate)
                    prepayExtraC += extra.second
                    prepayExtraDays += extra.first
                    if (extra.first > 0 && !e.triggerDate.isNullOrBlank()) accruedTo = e.triggerDate
                    remain -= cut
                    prepaidTotal += cut
                    flags.add(LoanLedgerFlag(LOAN_EVENT_PREPAY, amount = toYuanC(cut), strategy = e.strategy))
                    if (e.strategy == PREPAY_STRATEGY_SHORTEN) shorten = true else recalc = true
                }
                is NormalizedEvent.Account -> Unit
            }
        }
        if (flags.isNotEmpty() && rows.isNotEmpty()) {
            val prev = rows.last()
            if (prepayExtraC > 0) {
                prev.interest += prepayExtraC
                prev.payment += prepayExtraC
                prev.prepayInterest += prepayExtraC
                prev.prepayDays += prepayExtraDays
            }
            prev.events = flags.toList()
            prev.balance = remain
        }
        if (remain <= 0) {
            settledAt = k - 1
            break
        }
        if (shorten) {
            val step = if (method == REPAY_METHOD_EQUAL_PRINCIPAL) perPrincipal else payment
            planEnd = min(planEnd, k - 1 + periodsToPayoffC(remain, rate, step, method))
        }
        if (recalc) {
            val left = max(1, planEnd - (k - 1))
            if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
                perPrincipal = max(1L, Math.round(remain.toDouble() / left))
            } else {
                payment = annuityPaymentC(remain, rate, left)
            }
        }
        var interest: Long
        if (k == 1) {
            interest = firstPeriodInterestC(remain, rate, firstDays)
        } else if (transition != null) {
            val (fromRate, days) = transition
            val pctDays = fromRate * (DEFAULT_FIRST_DAYS - days) + rate * days
            interest = Math.round((remain.toDouble() * pctDays) / 36000.0)
        } else {
            interest = Math.round(remain * rateOf(rate))
        }
        var pay: Long
        var principal: Long
        if (method == REPAY_METHOD_EQUAL_PRINCIPAL) {
            principal = min(perPrincipal, remain)
            if (k == 1 && firstPaymentC > 0) principal = firstPaymentC - interest
            pay = principal + interest
        } else if (k == 1) {
            pay = if (firstPaymentC > 0) firstPaymentC else payment - Math.round(remain * rateOf(rate)) + interest
            principal = pay - interest
        } else if (transition != null) {
            principal = payment - Math.round(remain * rateOf(transition.first))
            pay = principal + interest
        } else {
            pay = payment
            principal = pay - interest
        }
        if (principal <= 0) break
        if (k == planEnd || principal >= remain) {
            principal = remain
            pay = principal + interest
        }
        remain -= principal
        rows.add(
            RawRow(
                period = k,
                payment = pay,
                principal = principal,
                interest = interest,
                balance = remain,
                rate = rate,
                days = if (k == 1) normalizeDays(firstDays) else 0,
                transition = transition != null,
                prepayInterest = 0L,
                prepayDays = 0,
                events = emptyList(),
            ),
        )
        k++
    }
    if (remain <= 0 && settledAt == 0) settledAt = rows.lastOrNull()?.period ?: 0
    return LedgerRun(rows, settledAt, prepaidTotal, planEnd, remain <= 0)
}

internal fun loanEngineInput(loan: LoanItem): LoanEngineInput = LoanEngineInput(
    amount = loan.amount,
    months = loan.months,
    method = loan.method,
    rate = loan.rate ?: 0.0,
    loanDate = loan.loanDate?.takeIf { it.isNotBlank() },
    firstPayDate = loan.firstPayDate?.takeIf { it.isNotBlank() },
    firstDays = loanDaysBetween(loan.loanDate, loan.firstPayDate).toInt(),
    firstPayment = loan.firstPayment,
    events = loan.events.map {
        LoanEventInput(
            type = it.type,
            effectivePeriod = it.effectivePeriod,
            triggerDate = it.triggerDate?.takeIf { v -> v.isNotBlank() },
            rate = it.rate,
            amount = it.amount,
            strategy = it.strategy,
            accountId = it.accountId,
        )
    },
)

internal fun loanLedger(input: LoanEngineInput): LoanLedger {
    val months = input.months
    val method = if (input.method == REPAY_METHOD_EQUAL_PRINCIPAL) REPAY_METHOD_EQUAL_PRINCIPAL else REPAY_METHOD_EQUAL_INSTALLMENT
    val amountC = toCents(input.amount)
    val rate0 = max(0.0, if (input.rate.isFinite()) input.rate else 0.0)
    val firstDaysRaw = input.firstDays
    val firstDays = normalizeDays(firstDaysRaw)
    val firstPaymentC = toCents(input.firstPayment)
    val parsed = normalizeLedgerEvents(input.events, months)

    fun invalid(error: String) = LoanLedger(
        valid = false,
        error = error,
        method = method,
        months = 0,
        firstDays = firstDays,
        firstPayment = 0.0,
        rows = emptyList(),
        segments = emptyList(),
        summary = LoanLedgerSummary(),
        settled = false,
        settledAt = 0,
        baseline = null,
        delta = null,
    )

    if (months < 1 || months > MAX_PERIODS) return invalid("BAD_PERIODS")
    if (amountC <= 0) return invalid("NO_AMOUNT")
    if (firstDaysRaw != 0 && (firstDaysRaw < 1 || firstDaysRaw > MAX_FIRST_DAYS)) return invalid("BAD_FIRST_DAYS")
    if (parsed.error.isNotEmpty()) return invalid(parsed.error)
    if (firstPaymentC > 0 && firstPaymentC <= firstPeriodInterestC(amountC, rate0, firstDays)) return invalid("FIRST_PAYMENT_TOO_LOW")

    fun run(events: List<NormalizedEvent>): LedgerRun = runLedgerC(
        amountC = amountC,
        months = months,
        method = method,
        rate0 = rate0,
        firstDays = firstDays,
        firstPaymentC = firstPaymentC,
        firstPayDate = input.firstPayDate,
        events = events,
    )

    val financial = parsed.events.filter { it.type != LOAN_EVENT_ACCOUNT_CHANGE }
    val main = run(financial)
    if (main.rows.isEmpty()) return invalid("PAYMENT_TOO_LOW")
    val rateOnly = run(financial.filter { it.type == LOAN_EVENT_RATE_CHANGE })
    val base = run(emptyList())

    fun sum(rows: List<RawRow>, pick: (RawRow) -> Long): Long = rows.sumOf { pick(it) }
    val totalPaymentC = sum(main.rows) { it.payment }
    val totalPrincipalC = sum(main.rows) { it.principal }
    val totalInterestC = sum(main.rows) { it.interest }
    val baseInterestC = sum(base.rows) { it.interest }
    val rateOnlyInterestC = sum(rateOnly.rows) { it.interest }

    val rows = main.rows.map { r ->
        LoanLedgerRow(
            period = r.period,
            rate = r.rate,
            payment = toYuanC(r.payment),
            principal = toYuanC(r.principal),
            interest = toYuanC(r.interest),
            balance = toYuanC(r.balance),
            days = r.days,
            transition = r.transition,
            prepayInterest = toYuanC(r.prepayInterest),
            prepayDays = r.prepayDays,
            events = r.events,
            rateChanged = r.events.any { it.type == LOAN_EVENT_RATE_CHANGE },
            prepaid = r.events.any { it.type == LOAN_EVENT_PREPAY },
        )
    }

    val segments = ArrayList<LoanSegment>()
    for (r in rows) {
        val irregular = (r.period == 1 && r.days != 0) || r.transition || r.prepayInterest > 0
        val cur = segments.lastOrNull()
        if (cur != null && cur.rate == r.rate) {
            segments[segments.lastIndex] = cur.copy(
                toPeriod = r.period,
                interest = Math.round((cur.interest + r.interest) * 100.0) / 100.0,
                principal = Math.round((cur.principal + r.principal) * 100.0) / 100.0,
                lastPayment = r.payment,
            )
        } else {
            segments.add(
                LoanSegment(
                    fromPeriod = r.period,
                    toPeriod = r.period,
                    rate = r.rate,
                    payment = if (irregular) 0.0 else r.payment,
                    firstPayment = r.payment,
                    transitionPayment = if (r.transition) r.payment else 0.0,
                    lastPayment = r.payment,
                    interest = r.interest,
                    principal = r.principal,
                ),
            )
        }
    }
    // 补齐每段的常规月供(段内首个常规期);在生成时记录 regularPayment,这里按 JS 循环等价处理
    val finalSegments = ArrayList<LoanSegment>(segments.size)
    for (s in segments) {
        var regular = s.payment
        if (regular == 0.0) {
            val candidate = rows.firstOrNull {
                it.period > s.fromPeriod && it.period <= s.toPeriod &&
                    !((it.period == 1 && it.days != 0) || it.transition || it.prepayInterest > 0) &&
                    it.rate == s.rate
            }
            if (candidate != null) regular = candidate.payment
        }
        finalSegments.add(s.copy(payment = if (s.payment != 0.0) s.payment else if (regular != 0.0) regular else s.firstPayment))
    }

    return LoanLedger(
        valid = true,
        error = "",
        method = method,
        months = months,
        firstDays = firstDays,
        firstPayment = toYuanC(firstPaymentC),
        rows = rows,
        segments = finalSegments,
        settled = main.settled,
        settledAt = main.settledAt,
        summary = LoanLedgerSummary(
            months = main.rows.size,
            periods = main.rows.size,
            settled = main.settled,
            settledAt = main.settledAt,
            firstPayment = rows.first().payment,
            lastPayment = rows.last().payment,
            totalPayment = toYuanC(totalPaymentC),
            totalPrincipal = toYuanC(totalPrincipalC),
            totalInterest = toYuanC(totalInterestC),
            interestRatio = if (totalPrincipalC > 0) totalInterestC.toDouble() / totalPrincipalC.toDouble() else 0.0,
            prepaidTotal = toYuanC(main.prepaidTotal),
            prepayInterest = toYuanC(sum(main.rows) { it.prepayInterest }),
            currentRate = rows.last().rate,
        ),
        baseline = LoanBaseline(
            periods = base.rows.size,
            settledAt = base.settledAt,
            totalPayment = toYuanC(sum(base.rows) { it.payment }),
            totalInterest = toYuanC(baseInterestC),
        ),
        delta = LoanDelta(
            rateImpact = toYuanC(rateOnlyInterestC - baseInterestC),
            prepaySaved = toYuanC(rateOnlyInterestC - totalInterestC),
            totalDiff = toYuanC(totalInterestC - baseInterestC),
        ),
    )
}

internal data class LedgerSnapshot(
    val paidPeriods: Int = 0,
    val settled: Boolean = false,
    val balance: Double = 0.0,
    val remainingPeriods: Int = 0,
    val currentPayment: Double = 0.0,
    val currentRate: Double = 0.0,
    val paidPrincipal: Double = 0.0,
    val paidInterest: Double = 0.0,
    val settledAt: Int = 0,
)

internal fun ledgerSnapshot(ledger: LoanLedger, paidPeriods: Int): LedgerSnapshot {
    if (!ledger.valid || ledger.rows.isEmpty()) return LedgerSnapshot()
    val paid = min(max(0, paidPeriods), ledger.rows.size)
    val paidRows = ledger.rows.take(paid)
    val settled = ledger.settled && paid >= ledger.settledAt
    val balance = if (paid == 0) ledger.summary.totalPrincipal + ledger.summary.prepaidTotal else paidRows.last().balance
    val next = ledger.rows.getOrNull(paid)
    return LedgerSnapshot(
        paidPeriods = paid,
        settled = settled,
        balance = balance,
        remainingPeriods = if (settled) 0 else max(0, ledger.rows.size - paid),
        currentPayment = if (settled) 0.0 else next?.payment ?: 0.0,
        currentRate = if (settled) ledger.summary.currentRate else next?.rate ?: ledger.summary.currentRate,
        paidPrincipal = paidRows.sumOf { toCents(it.principal) } / 100.0,
        paidInterest = paidRows.sumOf { toCents(it.interest) } / 100.0,
        settledAt = ledger.settledAt,
    )
}

internal fun mergeLedgers(ledgers: List<LoanLedger>): LoanLedger? {
    val list = ledgers.filter { it.valid && it.rows.isNotEmpty() }
    if (list.isEmpty()) return null
    val len = list.maxOf { it.rows.size }
    val rows = ArrayList<LoanLedgerRow>(len)
    var totalPayment = 0.0
    var totalPrincipal = 0.0
    var totalInterest = 0.0
    for (i in 0 until len) {
        var payment = 0.0
        var principal = 0.0
        var interest = 0.0
        var balance = 0.0
        for (l in list) {
            val r = l.rows.getOrNull(i) ?: continue
            payment += r.payment
            principal += r.principal
            interest += r.interest
            balance += r.balance
        }
        payment = round2(payment)
        principal = round2(principal)
        interest = round2(interest)
        balance = round2(balance)
        totalPayment = round2(totalPayment + payment)
        totalPrincipal = round2(totalPrincipal + principal)
        totalInterest = round2(totalInterest + interest)
        rows.add(
            LoanLedgerRow(
                period = i + 1,
                rate = 0.0,
                payment = payment,
                principal = principal,
                interest = interest,
                balance = balance,
                days = 0,
                transition = false,
                prepayInterest = 0.0,
                prepayDays = 0,
                events = emptyList(),
                rateChanged = false,
                prepaid = false,
            ),
        )
    }
    val settled = list.all { it.settled }
    val settledAt = if (settled) list.maxOf { if (it.settledAt > 0) it.settledAt else it.summary.months } else 0
    val summary = LoanLedgerSummary(
        months = len,
        periods = len,
        settled = settled,
        settledAt = settledAt,
        firstPayment = rows.first().payment,
        lastPayment = rows.last().payment,
        totalPayment = totalPayment,
        totalPrincipal = totalPrincipal,
        totalInterest = totalInterest,
        interestRatio = if (totalPrincipal > 0) totalInterest / totalPrincipal else 0.0,
        prepaidTotal = round2(list.sumOf { it.summary.prepaidTotal }),
        prepayInterest = round2(list.sumOf { it.summary.prepayInterest }),
        currentRate = 0.0,
    )
    return LoanLedger(
        valid = true,
        error = "",
        method = list.first().method,
        months = len,
        firstDays = DEFAULT_FIRST_DAYS,
        firstPayment = list.sumOf { it.firstPayment },
        rows = rows,
        segments = emptyList(),
        summary = summary,
        settled = settled,
        settledAt = settledAt,
        baseline = null,
        delta = null,
    )
}

internal fun totalRemainingPrincipal(loans: List<LoanItem>, today: LocalDate = LocalDate.now()): Double {
    var totalCents = 0L
    for (loan in loans) {
        val paid = if (!loan.firstPayDate.isNullOrBlank()) periodsPaid(loan.firstPayDate, today) else 0
        val snap = ledgerSnapshot(loanLedger(loanEngineInput(loan)), paid)
        totalCents += toCents(snap.balance)
    }
    return totalCents / 100.0
}

internal fun netWorth(fundTotal: Double, investPrincipal: Double, loanRemaining: Double): Double =
    (toCents(fundTotal) + toCents(investPrincipal) - toCents(loanRemaining)) / 100.0

// ---------- 还款自动记账同步(loanRepay.js) ----------

internal data class LoanRepayItem(
    val loanId: Long,
    val period: Int,
    val dueDate: String,
    val amount: Double,
    val principal: Double,
    val interest: Double,
    val accountId: Long,
)

internal fun loanRepayItems(loans: List<LoanItem>, today: LocalDate = LocalDate.now()): List<LoanRepayItem> {
    val out = ArrayList<LoanRepayItem>()
    for (loan in loans) {
        if (loan.id <= 0 || loan.firstPayDate.isNullOrBlank()) continue
        val paid = periodsPaid(loan.firstPayDate, today)
        if (paid < 1) continue
        val ledger = loanLedger(loanEngineInput(loan))
        if (!ledger.valid || ledger.rows.isEmpty()) continue
        val upto = min(paid, ledger.rows.size)
        for (period in 1..upto) {
            val accountId = loanAccountOfPeriod(loan, period) ?: continue
            val row = ledger.rows[period - 1]
            out.add(
                LoanRepayItem(
                    loanId = loan.id,
                    period = period,
                    dueDate = periodDate(loan.firstPayDate, period),
                    amount = row.payment,
                    principal = row.principal,
                    interest = row.interest,
                    accountId = accountId,
                ),
            )
        }
    }
    return out
}

internal data class LoanSyncResult(val created: Int = 0, val moved: Int = 0, val adjusted: Int = 0)

internal suspend fun loadLoanPlans(api: ApiClient): List<LoanItem> =
    api.get("/loan/list", mapOf("ledger" to "true"))

@Serializable
internal data class LoanNetWorth(
    val available: Boolean,
    val fund: Double? = null,
    val invest: Double? = null,
    val debt: Double? = null,
    val net: Double? = null,
    val reason: String? = null,
    val asOf: String? = null,
)

private fun ApiError.missingEndpoint(): Boolean =
    (this is ApiError.Http && status == 404) || (this is ApiError.Business && code == 404)

internal suspend fun loadLoanNetWorth(api: ApiClient): LoanNetWorth {
    try {
        return api.get("/loan/net-worth")
    } catch (error: ApiError) {
        if (!error.missingEndpoint()) throw error
    }
    // 仅确认旧服务缺少接口时退回三项汇总，禁止以 0 补全读取失败的项目。
    val fund = sumBalances(api.get<List<BookAccount>>("/book/accounts"))
    val invest = summarizePortfolio(api.get<List<FinanceProduct>>("/finance/list")).holdingPrincipal
    val loans = api.get<List<LoanItem>>("/loan/list")
    if (loans.any { !loanLedger(loanEngineInput(it)).valid }) return LoanNetWorth(false, reason = "INVALID_LOAN")
    val debt = totalRemainingPrincipal(loans)
    return LoanNetWorth(true, fund, invest, debt, netWorth(fund, invest, debt))
}

internal suspend fun syncLoanRepays(api: ApiClient, loans: List<LoanItem>? = null, today: LocalDate = LocalDate.now()): LoanSyncResult {
    if (loans != null && loans.isEmpty()) return LoanSyncResult()
    if (loans == null || loans.any { it.ledger != null }) {
        try {
            val result = api.post<LoanSyncResponse>("/loan/repay/reconcile")
            return LoanSyncResult(result.created, result.moved, result.adjusted)
        } catch (error: ApiError) {
            if (!error.missingEndpoint()) throw error
        }
    }
    val items = loanRepayItems(loans ?: api.get<List<LoanItem>>("/loan/list"), today)
    if (items.isEmpty()) return LoanSyncResult()
    var created = 0
    var moved = 0
    var adjusted = 0
    val chunks = items.chunked(200)
    for (chunk in chunks) {
        val body = jsonObjectOf {
            put(
                "items",
                kotlinx.serialization.json.JsonArray(
                    chunk.map { item ->
                        jsonObjectOf {
                            put("loanId", item.loanId)
                            put("period", item.period)
                            put("dueDate", item.dueDate)
                            put("amount", item.amount)
                            put("principal", item.principal)
                            put("interest", item.interest)
                            put("accountId", item.accountId)
                        }
                    },
                ),
            )
        }
        val res = api.post<LoanSyncResponse, kotlinx.serialization.json.JsonObject>("/loan/repay/sync", body)
        created += res.created
        moved += res.moved
        adjusted += res.adjusted
    }
    return LoanSyncResult(created, moved, adjusted)
}

@kotlinx.serialization.Serializable
internal data class LoanSyncResponse(
    val created: Int = 0,
    val moved: Int = 0,
    val adjusted: Int = 0,
)
