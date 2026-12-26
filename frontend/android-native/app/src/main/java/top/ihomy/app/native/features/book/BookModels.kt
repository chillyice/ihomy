package top.ihomy.app.nativeclient.features.book

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

// ---------- 响应模型(与 /book、/finance、/loan 接口 JSON 对齐,未知字段忽略) ----------

@Serializable
data class BookRecord(
    val id: Long = 0,
    val type: String = "EXPENSE",
    val amount: Double = 0.0,
    val category: String = "",
    val remark: String? = null,
    val recordDate: String = "",
    val createdBy: Long? = null,
    val creatorName: String? = null,
    val accountId: Long? = null,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val accountName: String? = null,
    val fromAccountName: String? = null,
    val toAccountName: String? = null,
)

@Serializable
data class BookCategoryStat(
    val category: String = "其他",
    val total: Double = 0.0,
)

@Serializable
data class BookStats(
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val balance: Double = 0.0,
    val categoryStats: List<BookCategoryStat> = emptyList(),
)

@Serializable
data class BookDailyResponse(
    val records: List<BookRecord> = emptyList(),
    val stats: BookStats = BookStats(),
)

@Serializable
data class BookAccount(
    val id: Long = 0,
    val name: String = "",
    val accountType: String = "BANK",
    val institution: String? = null,
    val cardTail: String? = null,
    val initialBalance: Double = 0.0,
    val balance: Double = 0.0,
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val transferIn: Double = 0.0,
    val transferOut: Double = 0.0,
    val count: Int = 0,
    val sortOrder: Int = 0,
    val note: String? = null,
    val createdBy: Long? = null,
    val createdByName: String? = null,
)

@Serializable
data class BookBudgetItem(
    val id: Long = 0,
    val category: String = "",
    val amount: Double = 0.0,
    val note: String? = null,
    val spent: Double = 0.0,
    val remaining: Double = 0.0,
    val excess: Double = 0.0,
    val ratio: Double = 0.0,
    val over: Boolean = false,
)

@Serializable
data class BookBudgetTotal(
    val budget: Double = 0.0,
    val spent: Double = 0.0,
    val ratio: Double = 0.0,
    val over: Boolean = false,
)

@Serializable
data class BookBudgetData(
    val items: List<BookBudgetItem> = emptyList(),
    val total: BookBudgetTotal = BookBudgetTotal(),
    val overCount: Int = 0,
    val unbudgeted: Double = 0.0,
)

@Serializable
data class BookRecurringItem(
    val id: Long = 0,
    val type: String = "EXPENSE",
    val amount: Double = 0.0,
    val category: String = "其他",
    val accountId: Long? = null,
    val accountName: String? = null,
    val remark: String? = null,
    val period: String = "MONTHLY",
    val startDate: String = "",
    val endDate: String? = null,
    val enabled: Int = 1,
    val lastGeneratedDate: String? = null,
    val nextDate: String? = null,
    val createdBy: Long? = null,
    val createdByName: String? = null,
)

@Serializable
data class BookRecurringCreateResult(
    val id: Long = 0,
    val generated: Int = 0,
)

@Serializable
data class BookRecurringRunResult(
    val generated: Int = 0,
)

@Serializable
data class BookMember(
    val userId: Long = 0,
    val nickname: String? = null,
    val username: String = "",
    val avatar: String? = null,
    val roleCode: String = "",
    val level: String = "WRITE",
    val explicit: Boolean = false,
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class BookPermissionData(
    val level: String = "WRITE",
    val levels: List<String> = listOf("NONE", "READ", "WRITE", "MANAGE"),
    val members: List<BookMember> = emptyList(),
)

@Serializable
data class LedgerTotals(
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val balance: Double = 0.0,
    val count: Long = 0,
    val transferCount: Long = 0,
    val transferAmount: Double = 0.0,
    val firstDate: String? = null,
    val lastDate: String? = null,
)

@Serializable
data class LedgerYearRow(
    val year: Int = 0,
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val balance: Double = 0.0,
    val count: Long = 0,
    val opening: Double = 0.0,
    val closing: Double = 0.0,
)

@Serializable
data class LedgerMonthRow(
    val month: String = "",
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val balance: Double = 0.0,
    val count: Long = 0,
    val opening: Double = 0.0,
    val closing: Double = 0.0,
)

@Serializable
data class LedgerCategoryRow(
    val category: String = "其他",
    val total: Double = 0.0,
    val count: Long = 0,
    val ratio: Double = 0.0,
)

@Serializable
data class LedgerMemberRow(
    val userId: Long = 0,
    val name: String = "",
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val count: Long = 0,
)

@Serializable
data class LedgerUnassigned(
    val count: Long = 0,
    val income: Double = 0.0,
    val expense: Double = 0.0,
)

@Serializable
data class BookLedgerData(
    val scope: String = "ALL",
    val years: List<Int> = emptyList(),
    val totals: LedgerTotals = LedgerTotals(),
    val opening: Double = 0.0,
    val byYear: List<LedgerYearRow> = emptyList(),
    val byMonth: List<LedgerMonthRow> = emptyList(),
    val expenseByCategory: List<LedgerCategoryRow> = emptyList(),
    val incomeByCategory: List<LedgerCategoryRow> = emptyList(),
    val byMember: List<LedgerMemberRow> = emptyList(),
    val unassigned: LedgerUnassigned = LedgerUnassigned(),
)

@Serializable
data class FinanceProduct(
    val id: Long = 0,
    val name: String = "",
    val productType: String = "DEPOSIT",
    val institution: String? = null,
    val accountId: Long? = null,
    val accountName: String? = null,
    val principal: Double = 0.0,
    val annualRate: Double? = null,
    val interestMode: String = "BY_MONTH",
    val dayCount: Int? = null,
    val termMonths: Int? = null,
    val startDate: String = "",
    val endDate: String? = null,
    val status: String = "HOLDING",
    val redeemDate: String? = null,
    val redeemAmount: Double? = null,
    val actualInterest: Double? = null,
    val interestBooked: Boolean = false,
    val investBooked: Boolean = false,
    val redeemBooked: Boolean = false,
    val investRecordId: Long? = null,
    val redeemRecordId: Long? = null,
    val interestRecordId: Long? = null,
    val riskLevel: String? = null,
    val note: String? = null,
    val createdBy: Long? = null,
    val createdByName: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class LoanEvent(
    val id: Long = 0,
    val type: String = "RATE_CHANGE",
    val effectivePeriod: Int = 1,
    val triggerDate: String? = null,
    val rate: Double? = null,
    val amount: Double? = null,
    val strategy: String? = null,
    val accountId: Long? = null,
    val accountName: String? = null,
    val note: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class LoanItem(
    val id: Long = 0,
    val name: String = "",
    val contractNo: String? = null,
    val channel: String = "COMMERCIAL",
    val method: String = "EQUAL_INSTALLMENT",
    val amount: Double = 0.0,
    val months: Int = 0,
    val loanDate: String? = null,
    val firstPayDate: String? = null,
    val firstPayment: Double? = null,
    val rate: Double? = null,
    val accountId: Long? = null,
    val accountName: String? = null,
    val groupName: String? = null,
    val note: String? = null,
    val createdBy: Long? = null,
    val createdByName: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val events: List<LoanEvent> = emptyList(),
    val bookedPeriods: List<Int> = emptyList(),
    val ledger: LoanLedger? = null,
    val paidPeriods: Int? = null,
    val asOf: String? = null,
)

@Serializable
data class BookImportError(
    val line: Int = 0,
    val message: String = "",
)

@Serializable
data class BookImportResult(
    val success: Int = 0,
    val failed: Int = 0,
    val errors: List<BookImportError> = emptyList(),
)

// ---------- 请求体(显式 null 用 JsonObject 构造,避免 explicitNulls=false 丢字段) ----------

internal fun jsonString(value: String?): JsonPrimitive = JsonPrimitive(value ?: "")

internal fun jsonNumber(value: Double?): kotlinx.serialization.json.JsonElement =
    if (value == null) JsonNull else JsonPrimitive(value)

internal fun jsonLong(value: Long?): kotlinx.serialization.json.JsonElement =
    if (value == null) JsonNull else JsonPrimitive(value)

internal fun jsonInt(value: Int?): kotlinx.serialization.json.JsonElement =
    if (value == null) JsonNull else JsonPrimitive(value)

internal fun jsonBool(value: Boolean): JsonPrimitive = JsonPrimitive(value)

// ---------- 文案与常量 ----------

internal val BOOK_CATEGORIES = listOf("餐饮", "交通", "购物", "家居", "水电燃气", "医疗", "教育", "娱乐", "工资", "红包", "其他")

internal val ACCOUNT_TYPES = listOf("CASH", "BANK", "ALIPAY", "WECHAT", "CREDIT", "OTHER")

internal val RECURRING_PERIODS = listOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")

internal val FINANCE_TYPES = listOf("DEPOSIT", "LARGE_DEPOSIT", "BOND", "BANK_WMP", "FUND", "INSURANCE", "OTHER")

internal val INTEREST_MODES = listOf("BY_MONTH", "BY_DAY", "COMPOUND")

internal val RISK_LEVELS = listOf("R1", "R2", "R3", "R4", "R5")

internal fun accountTypeLabel(type: String?): String = when (type) {
    "CASH" -> "现金"
    "BANK" -> "银行卡"
    "ALIPAY" -> "支付宝"
    "WECHAT" -> "微信"
    "CREDIT" -> "信用卡"
    "OTHER" -> "其他"
    null, "" -> ""
    else -> type
}

internal fun bookTypeLabel(type: String?): String = when (type) {
    "EXPENSE" -> "支出"
    "INCOME" -> "收入"
    "TRANSFER" -> "转账"
    else -> type.orEmpty()
}

internal fun recurringPeriodLabel(period: String?): String = when (period) {
    "DAILY" -> "每日"
    "WEEKLY" -> "每周"
    "MONTHLY" -> "每月"
    "YEARLY" -> "每年"
    else -> period.orEmpty()
}

internal fun financeTypeLabel(type: String?): String = when (type) {
    "DEPOSIT" -> "定期存款"
    "LARGE_DEPOSIT" -> "大额存单"
    "BOND" -> "国债"
    "BANK_WMP" -> "银行理财"
    "FUND" -> "基金"
    "INSURANCE" -> "保险理财"
    "OTHER" -> "其他"
    else -> type.orEmpty()
}

internal fun financeStatusLabel(status: String?): String = when (status) {
    "HOLDING" -> "持有中"
    "MATURED" -> "已到期·待赎回"
    "REDEEMED" -> "已赎回"
    "CANCELLED" -> "已作废"
    else -> status.orEmpty()
}

internal fun interestModeLabel(mode: String?): String = when (mode) {
    "BY_MONTH" -> "按月折算"
    "BY_DAY" -> "按日折算"
    "COMPOUND" -> "复利"
    else -> mode.orEmpty()
}

internal fun loanChannelLabel(channel: String?): String = when (channel) {
    "COMMERCIAL" -> "商业贷款"
    "FUND" -> "公积金贷款"
    "OTHER" -> "其他贷款"
    "GROUP" -> "组合贷"
    else -> channel.orEmpty()
}

internal fun loanMethodLabel(method: String?): String = when (method) {
    "EQUAL_INSTALLMENT" -> "等额本息"
    "EQUAL_PRINCIPAL" -> "等额本金"
    else -> method.orEmpty()
}

internal fun loanEventTypeLabel(type: String?): String = when (type) {
    "RATE_CHANGE" -> "利率调整"
    "PREPAY" -> "提前还款"
    "ACCOUNT_CHANGE" -> "还款账户变更"
    else -> type.orEmpty()
}

internal fun loanPrepayStrategyLabel(strategy: String?): String = when (strategy) {
    "REDUCE" -> "减少月供"
    "SHORTEN" -> "缩短年限"
    else -> "缩短年限"
}

internal const val LOAN_WAN_UNIT = "（万元）"
internal const val LOAN_YEAR_UNIT = "（年）"
internal const val LOAN_PERCENT_UNIT = "（%）"
internal const val LOAN_YUAN_UNIT = "（元）"

internal fun permLevelLabel(level: String?): String = when (level) {
    "NONE" -> "不可见"
    "READ" -> "只读"
    "WRITE" -> "可记账"
    "MANAGE" -> "可管理"
    else -> level.orEmpty()
}

internal fun permLevelDesc(level: String?): String = when (level) {
    "NONE" -> "看不到账本与首页收支卡"
    "READ" -> "可以查看，不能记账或修改"
    "WRITE" -> "可以记账，改删仅限自己记的"
    "MANAGE" -> "可以改删他人账目与全部设置"
    else -> ""
}

// ---------- 金额 / 日期 / 百分比 ----------

private val yuanFormat = ThreadLocal.withInitial {
    DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.CHINA))
}

/** 千分位 + 两位小数,与 Web formatYuan 同口径 */
internal fun formatYuan(value: Double?): String {
    val n = value ?: 0.0
    val safe = if (n.isFinite()) n else 0.0
    return yuanFormat.get().format(safe)
}

internal fun money(value: Double?): String = formatYuan(value)

internal fun toCents(value: Double?): Long {
    val n = value ?: 0.0
    return if (n.isFinite()) Math.round(n * 100) else 0L
}

internal fun toYuan(cents: Long): Double = cents / 100.0

internal fun round2(value: Double): Double {
    if (!value.isFinite()) return 0.0
    val absV = Math.round(abs(value) * 100) / 100.0
    return if (value < 0) -absV else absV
}

internal fun round4(value: Double): Double {
    val absV = Math.round(abs(value) * 10000) / 10000.0
    return if (value < 0) -absV else absV
}

internal fun ratio(part: Double, total: Double): Double {
    if (total == 0.0) return 0.0
    return round4(part / total)
}

internal fun pctText(value: Double): String = String.format(Locale.US, "%.1f%%", (value * 100.0))

internal fun pctFraction(value: Double): Float = min(1.0, max(0.0, value)).toFloat()

internal fun todayStr(): String = LocalDate.now().toString()

internal fun todayMonth(): String = YearMonth.now().toString()

internal fun parseDate(value: String?): LocalDate? {
    if (value.isNullOrBlank()) return null
    return runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
}

internal fun daysBetween(from: String?, to: String?): Long {
    val a = parseDate(from) ?: return 0
    val b = parseDate(to) ?: return 0
    return ChronoUnit.DAYS.between(a, b)
}

internal fun addMonths(date: String?, months: Int): String? {
    val d = parseDate(date) ?: return null
    return d.plusMonths(months.toLong()).toString()
}

internal fun monthDiff(from: String?, to: String?): Int {
    val a = parseDate(from) ?: return 0
    val b = parseDate(to) ?: return 0
    var months = (b.year - a.year) * 12 + (b.monthValue - a.monthValue)
    if (b.dayOfMonth < a.dayOfMonth) months -= 1
    return max(0, months)
}

internal fun shiftMonth(month: String, delta: Long): String {
    val ym = runCatching { YearMonth.parse(month) }.getOrNull() ?: YearMonth.now()
    return ym.plusMonths(delta).toString()
}

internal fun dayTitle(date: String): String {
    val d = parseDate(date) ?: return date
    val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    val wk = weekdays.getOrElse(d.dayOfWeek.value - 1) { "" }
    return "${d.monthValue} 月 ${d.dayOfMonth} 日 $wk"
}

// ---------- 记账明细 / 总账口径 ----------

internal const val UNASSIGNED_FILTER: Long = -1L

internal fun hasAccount(r: BookRecord): Boolean =
    if (r.type == "TRANSFER") r.fromAccountId != null || r.toAccountId != null else r.accountId != null

internal fun unassignedCount(records: List<BookRecord>): Int =
    records.count { it.accountId == null && it.fromAccountId == null && it.toAccountId == null }

internal fun accountRecords(records: List<BookRecord>, filterId: Long?): List<BookRecord> {
    if (filterId == null) return records
    if (filterId == UNASSIGNED_FILTER) {
        return records.filter { it.accountId == null && it.fromAccountId == null && it.toAccountId == null }
    }
    return records.filter { r ->
        if (r.type == "TRANSFER") r.fromAccountId == filterId || r.toAccountId == filterId else r.accountId == filterId
    }
}

internal fun recordCatText(r: BookRecord): String = when (r.type) {
    "INCOME" -> "收入"
    "TRANSFER" -> "转账"
    else -> r.category.ifBlank { "其他" }
}

internal fun recordAmountText(r: BookRecord): String {
    val sign = when (r.type) {
        "EXPENSE" -> "-"
        "INCOME" -> "+"
        else -> ""
    }
    return sign + formatYuan(r.amount)
}

internal fun recordAccountText(r: BookRecord): String {
    if (r.type == "TRANSFER") {
        return "${r.fromAccountName?.takeIf { it.isNotBlank() } ?: "账户外"} → ${r.toAccountName?.takeIf { it.isNotBlank() } ?: "账户外"}"
    }
    return r.accountName?.takeIf { it.isNotBlank() } ?: "未归属"
}

internal data class DayGroup(
    val date: String,
    val income: Double,
    val expense: Double,
    val transferCount: Int,
    val items: List<BookRecord>,
)

internal fun groupRecordsByDate(records: List<BookRecord>): List<DayGroup> {
    val groups = LinkedHashMap<String, MutableDayGroup>()
    for (r in records) {
        val date = r.recordDate.take(10)
        val g = groups.getOrPut(date) { MutableDayGroup(date) }
        when (r.type) {
            "TRANSFER" -> g.transferCount++
            "INCOME" -> g.incomeCents += toCents(r.amount)
            else -> g.expenseCents += toCents(r.amount)
        }
        g.items.add(r)
    }
    return groups.values
        .map { DayGroup(it.date, toYuan(it.incomeCents), toYuan(it.expenseCents), it.transferCount, it.items) }
        .sortedByDescending { it.date }
}

private class MutableDayGroup(val date: String) {
    var incomeCents = 0L
    var expenseCents = 0L
    var transferCount = 0
    val items = mutableListOf<BookRecord>()
}

internal fun sumBalances(accounts: List<BookAccount>): Double {
    var cents = 0L
    for (a in accounts) cents += toCents(a.balance)
    return toYuan(cents)
}

internal fun fillMonths(byMonth: List<LedgerMonthRow>, year: Int): List<MonthFill> {
    val rows = byMonth
        .filter { it.month.startsWith("$year-") }
        .sortedBy { it.month }
    val byKey = rows.associateBy { it.month }
    var rolling = if (rows.isNotEmpty()) toCents(rows.first().opening) else 0L
    val out = ArrayList<MonthFill>(12)
    for (m in 1..12) {
        val month = "$year-${m.toString().padStart(2, '0')}"
        val row = byKey[month]
        val incomeCents = if (row != null) toCents(row.income) else 0L
        val expenseCents = if (row != null) toCents(row.expense) else 0L
        val opening = rolling
        val closing = opening + incomeCents - expenseCents
        out.add(
            MonthFill(
                month = month,
                income = toYuan(incomeCents),
                expense = toYuan(expenseCents),
                balance = toYuan(incomeCents - expenseCents),
                count = row?.count ?: 0L,
                opening = toYuan(opening),
                closing = toYuan(closing),
            ),
        )
        rolling = closing
    }
    return out
}

internal data class MonthFill(
    val month: String,
    val income: Double,
    val expense: Double,
    val balance: Double,
    val count: Long,
    val opening: Double,
    val closing: Double,
)

internal fun yoy(cur: Double, prev: Double): Double? {
    if (prev == 0.0) return null
    return round4((cur - prev) / prev)
}

internal data class CategoryShare(val category: String, val total: Double, val count: Long, val share: Double)

internal fun withShare(rows: List<LedgerCategoryRow>): List<CategoryShare> {
    var sum = 0L
    for (r in rows) sum += toCents(r.total)
    val total = toYuan(sum)
    return rows.map { CategoryShare(it.category, it.total, it.count, ratio(it.total, total)) }
}

internal fun categoryShares(stats: List<BookCategoryStat>, expense: Double): List<CategoryShare> =
    stats.map { CategoryShare(it.category, it.total, 0, ratio(it.total, expense)) }

// ---------- 理财口径(与 Web utils/finance.js、后端 FinanceService 同口径) ----------

internal fun financeDayCount(p: FinanceProduct): Int = if (p.dayCount == 360) 360 else 365

internal fun financeEndDateOf(p: FinanceProduct): String? {
    if (!p.endDate.isNullOrBlank()) return p.endDate
    val months = p.termMonths
    if (p.startDate.isBlank() || months == null || months <= 0) return null
    return addMonths(p.startDate, months)
}

internal fun financeTotalDays(p: FinanceProduct): Long? {
    val end = financeEndDateOf(p) ?: return null
    return max(0L, daysBetween(p.startDate, end))
}

internal fun financeHeldDays(p: FinanceProduct, today: String = todayStr()): Long {
    if (p.startDate.isBlank()) return 0
    val end = financeEndDateOf(p)
    if (end == null) return max(0L, daysBetween(p.startDate, today))
    val total = max(0L, daysBetween(p.startDate, end))
    val until = daysBetween(p.startDate, if (today < end) today else end)
    return min(total, max(0L, until))
}

internal fun financeProgressPct(p: FinanceProduct, today: String = todayStr()): Double {
    val end = financeEndDateOf(p) ?: return 0.0
    val total = max(0L, daysBetween(p.startDate, end))
    if (total <= 0L) return 100.0
    return min(100.0, max(0.0, financeHeldDays(p, today).toDouble() / total.toDouble() * 100.0))
}

internal fun financeRemainingDays(p: FinanceProduct, today: String = todayStr()): Long? {
    val end = financeEndDateOf(p) ?: return null
    return daysBetween(today, end)
}

private fun financeRateOf(p: FinanceProduct): Double? = p.annualRate?.takeIf { it.isFinite() }?.div(100.0)

internal fun financeExpectedInterest(p: FinanceProduct): Double? {
    val principal = p.principal
    val r = financeRateOf(p) ?: return null
    if (principal <= 0) return null
    val mode = p.interestMode.ifBlank { "BY_MONTH" }
    if (mode == "BY_MONTH") {
        val end = financeEndDateOf(p)
        val months = p.termMonths ?: if (end != null) monthDiff(p.startDate, end) else 0
        if (months <= 0) return 0.0
        return round2(principal * r * (months / 12.0))
    }
    val total = financeTotalDays(p) ?: return null
    val base = financeDayCount(p).toDouble()
    if (mode == "COMPOUND") return round2(principal * ((1.0 + r).pow(total.toDouble() / base) - 1.0))
    return round2(principal * r * (total.toDouble() / base))
}

internal fun financeAccruedInterest(p: FinanceProduct, today: String = todayStr()): Double? {
    val principal = p.principal
    val r = financeRateOf(p) ?: return null
    if (principal <= 0) return null
    val mode = p.interestMode.ifBlank { "BY_MONTH" }
    val held = financeHeldDays(p, today)
    if (mode == "BY_MONTH") {
        val total = financeTotalDays(p)
        val expected = financeExpectedInterest(p)
        if (expected == null || total == null || total == 0L) return null
        return round2(expected * held.toDouble() / total.toDouble())
    }
    val base = financeDayCount(p).toDouble()
    if (mode == "COMPOUND") return round2(principal * ((1.0 + r).pow(held.toDouble() / base) - 1.0))
    return round2(principal * r * (held.toDouble() / base))
}

internal fun financeMaturityAmount(p: FinanceProduct): Double? {
    val expected = financeExpectedInterest(p) ?: return null
    return round2(p.principal + expected)
}

internal fun financeDerivedStatus(p: FinanceProduct, today: String = todayStr()): String {
    val s = p.status.uppercase()
    if (s == "REDEEMED" || s == "CANCELLED") return s
    val end = financeEndDateOf(p)
    if (end != null && end < today) return "MATURED"
    return "HOLDING"
}

internal fun financeActualInterest(p: FinanceProduct): Double? {
    p.actualInterest?.takeIf { it.isFinite() }?.let { return round2(it) }
    val redeemed = p.redeemAmount?.takeIf { it.isFinite() } ?: return null
    val principal = p.principal.takeIf { it.isFinite() } ?: return null
    return round2(redeemed - principal)
}

internal fun financeWeightedRate(list: List<FinanceProduct>, today: String = todayStr()): Double? {
    var principal = 0.0
    var weighted = 0.0
    for (p in list) {
        val status = financeDerivedStatus(p, today)
        if (status != "HOLDING" && status != "MATURED") continue
        val amount = p.principal.takeIf { it.isFinite() } ?: continue
        val rate = p.annualRate?.takeIf { it.isFinite() } ?: continue
        if (amount <= 0) continue
        principal += amount
        weighted += amount * rate
    }
    if (principal <= 0) return null
    return Math.round((weighted / principal) * 10000) / 10000.0
}

internal data class FinanceTypeShare(val type: String, val principal: Double, val ratio: Double)

internal data class FinanceSummary(
    val holdingPrincipal: Double,
    val holdingCount: Int,
    val accrued: Double,
    val expected: Double,
    val realized: Double,
    val weightedRate: Double?,
    val dueSoonCount: Int,
    val byType: List<FinanceTypeShare>,
)

internal fun summarizePortfolio(list: List<FinanceProduct>, today: String = todayStr()): FinanceSummary {
    var holdingCents = 0L
    var accruedCents = 0L
    var expectedCents = 0L
    var realizedCents = 0L
    var holdingCount = 0
    var dueSoonCount = 0
    val byType = LinkedHashMap<String, Long>()
    for (p in list) {
        val status = financeDerivedStatus(p, today)
        if (status == "REDEEMED") {
            realizedCents += toCents(financeActualInterest(p) ?: 0.0)
            continue
        }
        if (status != "HOLDING" && status != "MATURED") continue
        holdingCount++
        holdingCents += toCents(p.principal)
        financeAccruedInterest(p, today)?.let { accruedCents += toCents(it) }
        financeExpectedInterest(p)?.let { expectedCents += toCents(it) }
        financeRemainingDays(p, today)?.let { left -> if (left >= 0 && left <= 30) dueSoonCount++ }
        val type = p.productType.ifBlank { "OTHER" }
        byType[type] = (byType[type] ?: 0L) + toCents(p.principal)
    }
    val total = holdingCents
    val typeShares = byType.entries
        .map { (type, cents) ->
            FinanceTypeShare(type, toYuan(cents), if (total > 0) Math.round(cents.toDouble() / total.toDouble() * 10000) / 10000.0 else 0.0)
        }
        .sortedByDescending { it.principal }
    return FinanceSummary(
        holdingPrincipal = toYuan(holdingCents),
        holdingCount = holdingCount,
        accrued = toYuan(accruedCents),
        expected = toYuan(expectedCents),
        realized = toYuan(realizedCents),
        weightedRate = financeWeightedRate(list, today),
        dueSoonCount = dueSoonCount,
        byType = typeShares,
    )
}

internal data class UpcomingMaturity(
    val id: Long,
    val name: String,
    val endDate: String,
    val daysLeft: Long,
    val principal: Double,
    val overdue: Boolean,
)

internal fun upcomingMaturities(list: List<FinanceProduct>, today: String = todayStr(), windowDays: Long = 90): List<UpcomingMaturity> {
    val out = mutableListOf<UpcomingMaturity>()
    for (p in list) {
        val end = financeEndDateOf(p) ?: continue
        val left = financeRemainingDays(p, today) ?: continue
        val status = financeDerivedStatus(p, today)
        if (status != "HOLDING" && status != "MATURED") continue
        if (left < 0 || left > windowDays) continue
        out.add(UpcomingMaturity(p.id, p.name, end, left, p.principal, end < today))
    }
    return out.sortedBy { it.endDate }
}

/** 非空 JSON 对象构造:显式传入 JsonNull 时会保留 null 字段 */
internal fun jsonObjectOf(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject { block() }

internal fun putNullable(builder: kotlinx.serialization.json.JsonObjectBuilder, key: String, value: kotlinx.serialization.json.JsonElement?) {
    builder.put(key, value ?: JsonNull)
}

@Suppress("unused")
private fun unusedBigDecimalReference(): BigDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)

@Suppress("unused")
private fun unusedRoundLongReference(v: Double): Long = v.roundToLong()
