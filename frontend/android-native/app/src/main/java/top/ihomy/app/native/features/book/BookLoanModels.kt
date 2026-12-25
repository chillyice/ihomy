package top.ihomy.app.nativeclient.features.book

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// 贷款页视图模型:对齐 Web LoanRecords.vue 的 cardViews / groupViews / listRows。

internal data class LoanViewEvent(
    val event: LoanEvent,
    val loanId: Long = 0,
    val loanName: String = "",
)

internal data class LoanView(
    val key: String,
    val id: Long,
    val isGroup: Boolean,
    val name: String,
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
    val events: List<LoanEvent> = emptyList(),
    val bookedPeriods: List<Int> = emptyList(),
    val ledger: LoanLedger = LoanLedger(),
    val snapshot: LedgerSnapshot = LedgerSnapshot(),
    val paidPeriods: Int = 0,
    val groupLoans: List<LoanView> = emptyList(),
    val originalLoan: LoanItem? = null,
) {
    val valid: Boolean get() = ledger.valid
    val viewEvents: List<LoanViewEvent>
        get() = if (isGroup) {
            groupLoans.flatMap { m ->
                m.events.map { e -> LoanViewEvent(e, m.id, m.name) }
            }.sortedBy { it.event.effectivePeriod }
        } else {
            events.map { LoanViewEvent(it, id, name) }
        }
}

internal data class LoanListRow(
    val type: String, // "group" / "loan"
    val view: LoanView,
    val child: Boolean = false,
)

internal fun loanRate4(value: Double?): String = String.format(Locale.US, "%.4f", value ?: 0.0)
internal fun loanPercent2(value: Double): String = String.format(Locale.US, "%.2f", value * 100.0) + "%"

internal fun loanCardViews(loans: List<LoanItem>, today: LocalDate = LocalDate.now()): List<LoanView> =
    loans.map { loan ->
        val ledger = loanLedger(loanEngineInput(loan))
        val paid = if (!loan.firstPayDate.isNullOrBlank()) periodsPaid(loan.firstPayDate, today) else 0
        val snapshot = ledgerSnapshot(ledger, paid)
        LoanView(
            key = loan.id.toString(),
            id = loan.id,
            isGroup = false,
            name = loan.name,
            contractNo = loan.contractNo,
            channel = loan.channel,
            method = loan.method,
            amount = loan.amount,
            months = loan.months,
            loanDate = loan.loanDate,
            firstPayDate = loan.firstPayDate,
            firstPayment = loan.firstPayment,
            rate = loan.rate,
            accountId = loan.accountId,
            accountName = loan.accountName,
            groupName = loan.groupName,
            note = loan.note,
            events = loan.events,
            bookedPeriods = loan.bookedPeriods,
            ledger = ledger,
            snapshot = snapshot,
            paidPeriods = paid,
            originalLoan = loan,
        )
    }

internal fun loanGroupViews(cards: List<LoanView>): List<LoanView> {
    val byName = LinkedHashMap<String, MutableList<LoanView>>()
    for (v in cards) {
        val g = (v.groupName ?: "").trim()
        if (g.isEmpty()) continue
        byName.getOrPut(g) { ArrayList() }.add(v)
    }
    val out = ArrayList<LoanView>()
    for ((name, members) in byName) {
        if (members.size < 2) continue
        val merged = mergeLedgers(members.map { it.ledger }) ?: continue
        val paid = members.maxOfOrNull { it.paidPeriods } ?: 0
        val snapshot = ledgerSnapshot(merged, paid)
        val delta = LoanDelta(
            rateImpact = members.sumOf { it.ledger.delta?.rateImpact ?: 0.0 },
            prepaySaved = members.sumOf { it.ledger.delta?.prepaySaved ?: 0.0 },
            totalDiff = members.sumOf { it.ledger.delta?.totalDiff ?: 0.0 },
        )
        val baselineInterest = members.sumOf { it.ledger.baseline?.totalInterest ?: 0.0 }
        val ledger = merged.copy(
            delta = delta,
            baseline = LoanBaseline(totalInterest = baselineInterest),
        )
        out.add(
            LoanView(
                key = "g:$name",
                id = 0,
                isGroup = true,
                name = name,
                groupName = name,
                channel = "GROUP",
                method = members.firstOrNull()?.method ?: "EQUAL_INSTALLMENT",
                amount = members.sumOf { it.amount },
                months = members.maxOfOrNull { it.months } ?: 0,
                firstPayDate = members.mapNotNull { it.firstPayDate?.takeIf { d -> d.isNotBlank() } }.sorted().firstOrNull(),
                firstPayment = null,
                rate = null,
                accountId = null,
                accountName = null,
                note = "",
                events = members.flatMap { it.events },
                ledger = ledger,
                snapshot = snapshot,
                paidPeriods = paid,
                groupLoans = members,
            ),
        )
    }
    return out
}

internal fun loanListRows(cards: List<LoanView>, groups: List<LoanView>): List<LoanListRow> {
    val rows = ArrayList<LoanListRow>()
    val grouped = HashSet<Long>()
    for (g in groups) {
        rows.add(LoanListRow("group", g))
        for (m in g.groupLoans) {
            rows.add(LoanListRow("loan", m, child = true))
            grouped.add(m.id)
        }
    }
    for (v in cards) {
        if (v.id !in grouped) rows.add(LoanListRow("loan", v))
    }
    return rows
}

internal fun loanFirstListKey(rows: List<LoanListRow>): String =
    rows.firstOrNull()?.view?.key ?: ""

internal val LOAN_ERROR_KEYS = mapOf(
    "BAD_PERIODS" to "errBadPeriods",
    "NO_AMOUNT" to "errNoAmount",
    "BAD_FIRST_DAYS" to "errBadFirstDays",
    "BAD_EVENT_PERIOD" to "errBadEventPeriod",
    "BAD_EVENT_VALUE" to "errBadEventValue",
    "FIRST_PAYMENT_TOO_LOW" to "errFirstPaymentTooLow",
    "PAYMENT_TOO_LOW" to "errPaymentTooLow",
)

internal fun loanLedgerErrorText(error: String): String = when (error) {
    "BAD_PERIODS" -> "还款期数需在 1~1200 期内，请核对贷款信息"
    "NO_AMOUNT" -> "贷款本金无效，请编辑贷款核对本金"
    "BAD_FIRST_DAYS" -> "放款日到首期还款日的天数超出合理范围"
    "BAD_EVENT_PERIOD" -> "事件的生效期次超出还款期数，请编辑贷款或调整事件"
    "BAD_EVENT_VALUE" -> "事件内容无效（利率范围或还款金额），请核对后重填"
    "FIRST_PAYMENT_TOO_LOW" -> "首期还款额连首期利息都不够，请编辑贷款核对首期还款额"
    "PAYMENT_TOO_LOW" -> "按当前条件每期还款额不够付息，请编辑贷款核对利率与期数"
    else -> "事件内容无效（利率范围或还款金额），请核对后重填"
}

/** 贷款事件的结构化编辑载荷(事件整体替换;不丢 accountId 与 note) */
internal fun loanPayload(loan: LoanItem, events: List<LoanEvent>): JsonObject = jsonObjectOf {
    put("name", loan.name)
    put("contractNo", loan.contractNo?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("channel", loan.channel)
    put("method", loan.method)
    put("amount", loan.amount)
    put("months", loan.months)
    put("loanDate", loan.loanDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("firstPayDate", loan.firstPayDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("firstPayment", loan.firstPayment?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
    put("rate", loan.rate?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
    put("accountId", jsonLong(loan.accountId))
    put("groupName", loan.groupName?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("note", loan.note?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put(
        "events",
        kotlinx.serialization.json.JsonArray(
            events.map { e ->
                jsonObjectOf {
                    put("type", e.type)
                    put("effectivePeriod", e.effectivePeriod)
                    put("triggerDate", e.triggerDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("rate", e.rate?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("amount", e.amount?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("strategy", e.strategy?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("accountId", jsonLong(e.accountId))
                    put("note", e.note?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                }
            },
        ),
    )
}

/** 仅用于编辑器保存:字段来自表单,事件沿用输入列表 */
internal fun loanEditorPayload(
    name: String,
    contractNo: String,
    channel: String,
    method: String,
    amountWan: Double,
    years: Int,
    rate: Double,
    accountId: Long?,
    groupName: String,
    loanDate: String?,
    firstPayDate: String?,
    firstPayment: Double?,
    note: String,
    events: List<LoanEvent>,
): JsonObject = jsonObjectOf {
    put("name", name.trim())
    put("contractNo", contractNo.trim().takeIf { it.isNotEmpty() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("channel", channel)
    put("method", method)
    put("amount", Math.round(amountWan * 10000 * 100.0) / 100.0)
    put("months", years * 12)
    put("loanDate", loanDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("firstPayDate", firstPayDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("firstPayment", if (firstPayment != null && firstPayment > 0) jsonNumber(firstPayment) else kotlinx.serialization.json.JsonNull)
    put("rate", rate)
    put("accountId", jsonLong(accountId))
    put("groupName", groupName.trim().takeIf { it.isNotEmpty() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put("note", note.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
    put(
        "events",
        kotlinx.serialization.json.JsonArray(
            events.map { e ->
                jsonObjectOf {
                    put("type", e.type)
                    put("effectivePeriod", e.effectivePeriod)
                    put("triggerDate", e.triggerDate?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("rate", e.rate?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("amount", e.amount?.let { jsonNumber(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("strategy", e.strategy?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                    put("accountId", jsonLong(e.accountId))
                    put("note", e.note?.takeIf { it.isNotBlank() }?.let { jsonString(it) } ?: kotlinx.serialization.json.JsonNull)
                }
            },
        ),
    )
}

internal fun parseNum(text: String): Double? = text.trim().toDoubleOrNull()

internal fun loanAmountWanText(amount: Double): String {
    val wan = amount / 10000.0
    return if (wan == wan.toLong().toDouble()) wan.toLong().toString() else wan.toString()
}

internal fun loanNumText(v: Double?): String {
    if (v == null) return ""
    return if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
}

internal fun loanYearsText(months: Int): String = max(1, (months / 12.0).roundToInt()).toString()
