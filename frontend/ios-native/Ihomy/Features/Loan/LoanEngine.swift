import Foundation

// MARK: - 贷款计算模型
// 本文件逐函数翻译 Web `frontend/src/utils/loan.js`：金额统一换算成「分」(Int64) 计算，
// 利率为年利率百分数（3.1 表示 3.1%），日期只按年月日处理，避免浮点累加误差。

enum LoanEngineLimit {
    static let defaultFirstDays = 30
    static let maxFirstDays = 366
    static let maxPeriods = 1200
    static let maxSolveMonthlyRate = 1.0
}

struct LoanPartSummary: Identifiable {
    let key: String
    let amount: Double
    let rate: Double
    let months: Int
    let firstPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let totalPayment: Double
    let totalPrincipal: Double
    let totalInterest: Double
    var id: String { key }
}

struct LoanScheduleRow: Identifiable {
    let period: Int
    let payment: Double
    let principal: Double
    let interest: Double
    let balance: Double
    let splitCommercial: Double?
    let splitFund: Double?
    var id: Int { period }
}

struct LoanSummary {
    var months: Int = 0
    var firstPayment: Double = 0
    var lastPayment: Double = 0
    var monthlyDecrease: Double = 0
    var totalPayment: Double = 0
    var totalPrincipal: Double = 0
    var totalInterest: Double = 0
    var interestRatio: Double = 0
    var closed: Bool = false
}

struct LoanCalculation {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let parts: [LoanPartSummary]
    let rows: [LoanScheduleRow]
    let summary: LoanSummary

    static func invalid(_ error: String) -> LoanCalculation {
        LoanCalculation(valid: false, error: error, method: "", months: 0, parts: [], rows: [], summary: LoanSummary())
    }
}

struct LoanEngineRowEvent: Codable, Hashable {
    var type: String
    var rate: Double?
    var amount: Double?
    var strategy: String?
    var accountId: Int64?
}

struct LoanLedgerRow: Identifiable, Decodable {
    let period: Int
    let rate: Double
    let payment: Double
    let principal: Double
    let interest: Double
    let balance: Double
    let days: Int
    let transition: Bool
    let prepayInterest: Double
    let prepayDays: Int
    let events: [LoanEngineRowEvent]
    let rateChanged: Bool
    let prepaid: Bool
    var dueDate: String? = nil
    var accountId: Int64? = nil
    var id: Int { period }
}

struct LoanLedgerSegment: Identifiable, Decodable {
    let fromPeriod: Int
    let toPeriod: Int
    let rate: Double
    let payment: Double
    let firstPayment: Double
    let transitionPayment: Double
    let lastPayment: Double
    let interest: Double
    let principal: Double
    var id: Int { fromPeriod }
}

struct LoanLedgerSummary: Decodable {
    var months: Int = 0
    var periods: Int = 0
    var settled: Bool = false
    var settledAt: Int = 0
    var firstPayment: Double = 0
    var lastPayment: Double = 0
    var totalPayment: Double = 0
    var totalPrincipal: Double = 0
    var totalInterest: Double = 0
    var interestRatio: Double = 0
    var prepaidTotal: Double = 0
    var prepayInterest: Double = 0
    var currentRate: Double = 0
}

struct LoanLedgerBaseline: Decodable {
    let periods: Int
    let settledAt: Int
    let totalPayment: Double
    let totalInterest: Double
}

struct LoanLedgerDelta: Decodable {
    let rateImpact: Double
    let prepaySaved: Double
    let totalDiff: Double
}

struct LoanLedgerResult: Decodable {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let firstDays: Int
    let firstPayment: Double
    let rows: [LoanLedgerRow]
    let segments: [LoanLedgerSegment]
    let summary: LoanLedgerSummary
    let settled: Bool
    let settledAt: Int
    let baseline: LoanLedgerBaseline?
    let delta: LoanLedgerDelta?
    let mergedFrom: [LoanLedgerResult]?

    static func invalid(_ error: String, method: String = "EQUAL_INSTALLMENT", firstDays: Int = LoanEngineLimit.defaultFirstDays) -> LoanLedgerResult {
        LoanLedgerResult(
            valid: false,
            error: error,
            method: method,
            months: 0,
            firstDays: firstDays,
            firstPayment: 0,
            rows: [],
            segments: [],
            summary: LoanLedgerSummary(),
            settled: false,
            settledAt: 0,
            baseline: nil,
            delta: nil,
            mergedFrom: nil
        )
    }

    /// 当前状态快照：按「已还到第几期」截取，供进度条与净资产口径使用。
    func snapshot(paidPeriods: Int) -> LoanSnapshot {
        guard valid, !rows.isEmpty else {
            return LoanSnapshot()
        }
        let paid = min(max(0, paidPeriods), rows.count)
        let paidRows = Array(rows.prefix(paid))
        let isSettled = settled && paid >= settledAt
        let balance: Double = {
            if paid == 0 { return summary.totalPrincipal + summary.prepaidTotal }
            return paidRows.last?.balance ?? 0
        }()
        let next = paid < rows.count ? rows[paid] : nil
        let paidPrincipal = paidRows.reduce(0.0) { $0 + $1.principal }
        let paidInterest = paidRows.reduce(0.0) { $0 + $1.interest }
        return LoanSnapshot(
            paidPeriods: paid,
            settled: isSettled,
            balance: balance,
            remainingPeriods: isSettled ? 0 : max(0, rows.count - paid),
            currentPayment: isSettled ? 0 : (next?.payment ?? 0),
            currentRate: isSettled ? summary.currentRate : (next?.rate ?? summary.currentRate),
            paidPrincipal: paidPrincipal,
            paidInterest: paidInterest
        )
    }
}

struct LoanSnapshot {
    var paidPeriods: Int = 0
    var settled: Bool = false
    var balance: Double = 0
    var remainingPeriods: Int = 0
    var currentPayment: Double = 0
    var currentRate: Double = 0
    var paidPrincipal: Double = 0
    var paidInterest: Double = 0
}

struct LoanSolveRateResult {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let monthlyRate: Double
    let annualRate: Double
    let effectiveRate: Double
    let surfaceRate: Double
    let checkPayment: Double
    let rows: [LoanScheduleRow]
    let summary: LoanSummary

    static func invalid(_ error: String, method: String) -> LoanSolveRateResult {
        LoanSolveRateResult(
            valid: false,
            error: error,
            method: method,
            months: 0,
            monthlyRate: 0,
            annualRate: 0,
            effectiveRate: 0,
            surfaceRate: 0,
            checkPayment: 0,
            rows: [],
            summary: LoanSummary()
        )
    }
}

struct LoanPrepayPaid {
    let periods: Int
    let principal: Double
    let interest: Double
    let total: Double
}

struct LoanPrepayRemaining {
    let principal: Double
    let periods: Int
    let interest: Double
}

struct LoanPrepayBaseline {
    let periods: Int
    let rows: [LoanScheduleRow]
    let nextPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let remainingInterest: Double
    let totalInterest: Double
}

struct LoanPrepayPart {
    let key: String
    let rate: Double
    let amount: Double
    let remaining: Double
    let prepayAmount: Double
    let newBalance: Double
    let periods: Int
    let firstPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let remainingInterest: Double
    let savedInterest: Double
}

struct LoanPrepayOption {
    let strategy: String
    let periods: Int
    let savedPeriods: Int
    let firstPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let monthlySaved: Double
    let remainingInterest: Double
    let totalInterest: Double
    let savedInterest: Double
    let savedRatio: Double
    let rows: [LoanScheduleRow]
    let parts: [LoanPrepayPart]
}

struct LoanPrepayComparison {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let paidPeriods: Int
    let remainPeriods: Int
    let prepayZero: Bool
    let paid: LoanPrepayPaid
    let remaining: LoanPrepayRemaining
    let prepayAmount: Double
    let prepayCapped: Bool
    let alloc: [String: Double]
    let baseline: LoanPrepayBaseline
    let shorten: LoanPrepayOption
    let reduce: LoanPrepayOption

    static func invalid(_ error: String) -> LoanPrepayComparison {
        let emptyOption = LoanPrepayOption(
            strategy: "",
            periods: 0,
            savedPeriods: 0,
            firstPayment: 0,
            lastPayment: 0,
            monthlyDecrease: 0,
            monthlySaved: 0,
            remainingInterest: 0,
            totalInterest: 0,
            savedInterest: 0,
            savedRatio: 0,
            rows: [],
            parts: []
        )
        return LoanPrepayComparison(
            valid: false,
            error: error,
            method: "",
            months: 0,
            paidPeriods: 0,
            remainPeriods: 0,
            prepayZero: true,
            paid: LoanPrepayPaid(periods: 0, principal: 0, interest: 0, total: 0),
            remaining: LoanPrepayRemaining(principal: 0, periods: 0, interest: 0),
            prepayAmount: 0,
            prepayCapped: false,
            alloc: [:],
            baseline: LoanPrepayBaseline(periods: 0, rows: [], nextPayment: 0, lastPayment: 0, monthlyDecrease: 0, remainingInterest: 0, totalInterest: 0),
            shorten: emptyOption,
            reduce: emptyOption
        )
    }
}

struct LoanEngineInput {
    var type: String = "COMMERCIAL"
    var method: String = "EQUAL_INSTALLMENT"
    var months: Int = 0
    var amount: Double?
    var rate: Double?
    var commercialAmount: Double?
    var commercialRate: Double?
    var fundAmount: Double?
    var fundRate: Double?
    var firstDays: Int?
    var firstPayment: Double?
    var payment: Double?
    var paidPeriods: Int?
    var prepayAmount: Double?
    var alloc: String?
    var firstPayDate: String?
    var events: [LoanEventItem] = []
}

// MARK: - 内部（分单位）模型

private struct LoanCentsPart {
    var key: String
    var amount: Int64
    var rate: Double
}

private struct LoanCentsPlan {
    var rows: [LoanCentsRow]
    var monthlyDecrease: Int64

    var totalPayment: Int64 { rows.reduce(0) { $0 + $1.payment } }
    var totalPrincipal: Int64 { rows.reduce(0) { $0 + $1.principal } }
    var totalInterest: Int64 { rows.reduce(0) { $0 + $1.interest } }
    var firstPayment: Int64 { rows.first?.payment ?? 0 }
    var lastPayment: Int64 { rows.last?.payment ?? 0 }
    var closed: Bool { !rows.isEmpty && rows.last?.balance == 0 }

    static let empty = LoanCentsPlan(rows: [], monthlyDecrease: 0)
}

private struct LoanCentsRow {
    var period: Int
    var rate: Double = 0
    var payment: Int64
    var principal: Int64
    var interest: Int64
    var balance: Int64
    var days: Int = 0
    var transition: Bool = false
    var prepayInterest: Int64 = 0
    var prepayDays: Int = 0
    var events: [LoanEngineRowEvent] = []
}

private struct LoanCentsCorePart {
    var key: String
    var amount: Int64
    var rate: Double
    var schedule: LoanCentsPlan
    var perPrincipalC: Int64
    var paymentC: Int64
}

private struct LoanCentsMergedRow {
    var period: Int
    var payment: Int64
    var principal: Int64
    var interest: Int64
    var balance: Int64
    var splitCommercial: Int64?
    var splitFund: Int64?
}

private struct LoanCentsMerged {
    var rows: [LoanCentsMergedRow]
    var monthlyDecrease: Int64

    var totalPayment: Int64 { rows.reduce(0) { $0 + $1.payment } }
    var totalPrincipal: Int64 { rows.reduce(0) { $0 + $1.principal } }
    var totalInterest: Int64 { rows.reduce(0) { $0 + $1.interest } }
    var firstPayment: Int64 { rows.first?.payment ?? 0 }
    var lastPayment: Int64 { rows.last?.payment ?? 0 }
    var closed: Bool { !rows.isEmpty && rows.last?.balance == 0 }
}

private struct LoanCentsCore {
    var months: Int
    var method: String
    var parts: [LoanCentsCorePart]
    var merged: LoanCentsMerged
    var paidPeriods: Int = 0
}

private struct LoanNormalizedEvent {
    var type: String
    var period: Int
    var ratePct: Double?
    var amountC: Int64?
    var strategy: String?
    var triggerDate: String?
    var accountId: Int64?
    var order: Int
}

private struct LoanLedgerRun {
    var rows: [LoanCentsRow]
    var settledAt: Int
    var prepaidTotal: Int64
    var planEnd: Int
    var settled: Bool
}

private struct LoanPrepayWorkingPart {
    var key: String
    var amount: Int64
    var rate: Double
    var schedule: LoanCentsPlan
    var perPrincipalC: Int64
    var paymentC: Int64
    var paidInterestC: Int64
    var paidPrincipalC: Int64
    var remainingC: Int64
    var remainingInterestC: Int64
}

private struct LoanPrepaySimPart {
    var key: String
    var rate: Double
    var amount: Int64
    var cut: Int64
    var balance: Int64
    var schedule: LoanCentsPlan
}

// MARK: - 引擎

enum LoanEngine {
    static let loanTypeCommercial = "COMMERCIAL"
    static let loanTypeFund = "FUND"
    static let loanTypeCombined = "COMBINED"
    static let methodInstallment = "EQUAL_INSTALLMENT"
    static let methodPrincipal = "EQUAL_PRINCIPAL"
    static let strategyShorten = "SHORTEN"
    static let strategyReduce = "REDUCE"
    static let allocProportion = "PROPORTION"
    static let allocHighRateFirst = "HIGH_RATE_FIRST"
    static let eventRate = "RATE_CHANGE"
    static let eventPrepay = "PREPAY"
    static let eventAccount = "ACCOUNT_CHANGE"

    // MARK: 基础工具

    private static func toCents(_ value: Double?) -> Int64 {
        guard let value, value.isFinite else { return 0 }
        return Int64((value * 100).rounded())
    }

    private static func toYuan(_ cents: Int64) -> Double {
        Double(cents) / 100
    }

    private static func yuan(_ value: Double) -> Int64 {
        guard value.isFinite else { return 0 }
        return Int64(value.rounded())
    }

    private static func rateOf(_ ratePct: Double) -> Double {
        (ratePct.isFinite ? ratePct : 0) / 1200
    }

    private static func normalizeDays(_ days: Int?) -> Int {
        let d = Int((Double(days ?? 0)).rounded())
        return d > 0 ? d : LoanEngineLimit.defaultFirstDays
    }

    private static func parseDate(_ value: String?) -> (y: Int, m: Int, d: Int)? {
        guard let value else { return nil }
        let head = String(value.prefix(10))
        let parts = head.split(separator: "-")
        guard parts.count == 3,
              let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]),
              m >= 1, m <= 12, d >= 1, d <= 31 else { return nil }
        return (y, m, d)
    }

    private static func daysFromCivil(_ y0: Int, _ m: Int, _ d: Int) -> Int {
        var y = y0
        y -= m <= 2 ? 1 : 0
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    private static func daysBetween(_ from: String?, _ to: String?) -> Int {
        guard let a = parseDate(from), let b = parseDate(to) else { return 0 }
        return daysFromCivil(b.y, b.m, b.d) - daysFromCivil(a.y, a.m, a.d)
    }

    private static func daysInMonth(_ year: Int, _ month: Int) -> Int {
        switch month {
        case 1, 3, 5, 7, 8, 10, 12: return 31
        case 4, 6, 9, 11: return 30
        default:
            let leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
            return leap ? 29 : 28
        }
    }

    static func periodYearMonth(firstPayDate: String?, period: Int) -> String {
        guard let f = parseDate(firstPayDate), period >= 1 else { return "" }
        let total = f.y * 12 + (f.m - 1) + (period - 1)
        return String(format: "%04d-%02d", total / 12, (total % 12) + 1)
    }

    /// 截至某天已还期数（首期还款日当天即算第 1 期已还）。
    static func periodsPaid(firstPayDate: String?, today: String = IhomyFormat.todayISO()) -> Int {
        guard let f = parseDate(firstPayDate), let t = parseDate(today) else { return 0 }
        var n = t.y * 12 + t.m - (f.y * 12 + f.m)
        if n < 0 { return 0 }
        if t.d < min(f.d, daysInMonth(t.y, t.m)) { n -= 1 }
        return max(0, n + 1)
    }

    static func periodDate(firstPayDate: String?, period: Int) -> String {
        guard let f = parseDate(firstPayDate), period >= 1 else { return "" }
        let total = f.y * 12 + (f.m - 1) + (period - 1)
        let y = total / 12
        let m = (total % 12) + 1
        let d = min(f.d, daysInMonth(y, m))
        return String(format: "%04d-%02d-%02d", y, m, d)
    }

    private static func firstPeriodInterestC(_ amountC: Int64, _ ratePct: Double, _ days: Int?) -> Int64 {
        let r = ratePct.isFinite ? ratePct : 0
        return yuan(Double(amountC) * r * Double(normalizeDays(days)) / 36000)
    }

    static func firstPeriodInterest(amountYuan: Double, ratePct: Double, days: Int?) -> Double {
        toYuan(firstPeriodInterestC(toCents(amountYuan), ratePct, days))
    }

    static func firstPaymentPreview(input: LoanEngineInput) -> Double {
        let amountC = toCents(input.amount)
        let months = max(0, input.months)
        guard amountC > 0, months >= 1 else { return 0 }
        let rate = max(0, input.rate ?? 0)
        let days = input.firstDays
        let interest = firstPeriodInterestC(amountC, rate, days)
        let principal: Int64
        if input.method == methodPrincipal {
            principal = yuan(Double(amountC) / Double(months))
        } else {
            principal = annuityPaymentC(amountC, rate, months) - yuan(Double(amountC) * rateOf(rate))
        }
        return toYuan(max(0, principal) + interest)
    }

    private static func annuityPaymentC(_ balanceC: Int64, _ ratePct: Double, _ periods: Int) -> Int64 {
        let i = rateOf(ratePct)
        if i <= 0 { return periods > 0 ? yuan(Double(balanceC) / Double(periods)) : 0 }
        let f = pow(1 + i, Double(periods))
        return yuan(Double(balanceC) * i * f / (f - 1))
    }

    // MARK: 计划生成

    private static func planByPeriodsC(_ balanceC: Int64, _ ratePct: Double, _ periods: Int, _ method: String) -> LoanCentsPlan {
        let n = periods
        guard n > 0, balanceC > 0 else { return .empty }
        let i = rateOf(ratePct)
        var rows: [LoanCentsRow] = []
        var remain = balanceC
        var monthlyDecrease: Int64 = 0
        if method == methodPrincipal {
            let perPrincipal = yuan(Double(remain) / Double(n))
            monthlyDecrease = yuan(Double(perPrincipal) * i)
            var k = 1
            while k <= n {
                let interest = yuan(Double(remain) * i)
                let principal = k == n ? remain : min(perPrincipal, remain)
                remain -= principal
                rows.append(LoanCentsRow(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain))
                if remain <= 0 { break }
                k += 1
            }
        } else {
            let pmt = annuityPaymentC(balanceC, ratePct, n)
            var k = 1
            while k <= n {
                let interest = yuan(Double(remain) * i)
                var principal = pmt - interest
                if k == n || principal >= remain {
                    principal = remain
                } else if principal <= 0 {
                    break
                }
                remain -= principal
                rows.append(LoanCentsRow(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain))
                if remain <= 0 { break }
                k += 1
            }
        }
        return LoanCentsPlan(rows: rows, monthlyDecrease: monthlyDecrease)
    }

    private static func planByPaymentC(_ balanceC: Int64, _ ratePct: Double, _ paymentC: Int64, _ maxPeriods: Int) -> LoanCentsPlan {
        var rows: [LoanCentsRow] = []
        var remain = balanceC
        let i = rateOf(ratePct)
        let pmt = paymentC
        let cap = min(maxPeriods > 0 ? maxPeriods : LoanEngineLimit.maxPeriods, LoanEngineLimit.maxPeriods)
        var k = 0
        while remain > 0 && k < cap {
            k += 1
            let interest = yuan(Double(remain) * i)
            var principal = min(pmt - interest, remain)
            if principal <= 0 { break }
            if k == cap { principal = remain }
            remain -= principal
            rows.append(LoanCentsRow(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain))
        }
        return LoanCentsPlan(rows: rows, monthlyDecrease: 0)
    }

    private static func planByPrincipalC(_ balanceC: Int64, _ ratePct: Double, _ perPrincipalC: Int64, _ maxPeriods: Int) -> LoanCentsPlan {
        var rows: [LoanCentsRow] = []
        var remain = balanceC
        let i = rateOf(ratePct)
        let step = max(1, perPrincipalC)
        let cap = min(maxPeriods > 0 ? maxPeriods : LoanEngineLimit.maxPeriods, LoanEngineLimit.maxPeriods)
        var k = 0
        while remain > 0 && k < cap {
            k += 1
            let interest = yuan(Double(remain) * i)
            let principal = k == cap ? remain : min(step, remain)
            remain -= principal
            rows.append(LoanCentsRow(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain))
        }
        return LoanCentsPlan(rows: rows, monthlyDecrease: yuan(Double(step) * i))
    }

    private static func buildPartsC(_ input: LoanEngineInput) -> [LoanCentsPart] {
        var parts: [LoanCentsPart] = []
        func push(_ key: String, _ amountYuan: Double?, _ rate: Double?) {
            let amount = toCents(amountYuan)
            if amount > 0 {
                parts.append(LoanCentsPart(key: key, amount: amount, rate: max(0, rate ?? 0)))
            }
        }
        if input.type == loanTypeCombined {
            push("commercial", input.commercialAmount, input.commercialRate)
            push("fund", input.fundAmount, input.fundRate)
        } else if input.type == loanTypeFund {
            push("fund", input.amount, input.rate)
        } else {
            push("commercial", input.amount, input.rate)
        }
        return parts
    }

    private static func validateInput(_ input: LoanEngineInput) -> String {
        if input.months < 1 || input.months > LoanEngineLimit.maxPeriods { return "BAD_PERIODS" }
        if buildPartsC(input).isEmpty { return "NO_AMOUNT" }
        return ""
    }

    private static func mergePlansC(_ plans: [(key: String, schedule: LoanCentsPlan)]) -> LoanCentsMerged {
        let len = plans.map { $0.schedule.rows.count }.max() ?? 0
        var rows: [LoanCentsMergedRow] = []
        let monthlyDecrease = plans.reduce(0) { $0 + $1.schedule.monthlyDecrease }
        for idx in 0..<len {
            var payment: Int64 = 0
            var principal: Int64 = 0
            var interest: Int64 = 0
            var balance: Int64 = 0
            var commercial: Int64?
            var fund: Int64?
            for part in plans {
                guard idx < part.schedule.rows.count else { continue }
                let row = part.schedule.rows[idx]
                payment += row.payment
                principal += row.principal
                interest += row.interest
                balance += row.balance
                if part.key == "commercial" { commercial = row.payment }
                if part.key == "fund" { fund = row.payment }
            }
            rows.append(LoanCentsMergedRow(period: idx + 1, payment: payment, principal: principal, interest: interest, balance: balance, splitCommercial: commercial, splitFund: fund))
        }
        return LoanCentsMerged(rows: rows, monthlyDecrease: monthlyDecrease)
    }

    private static func computeCoreC(_ input: LoanEngineInput) -> LoanCentsCore {
        let months = input.months
        let method = input.method == methodPrincipal ? methodPrincipal : methodInstallment
        let parts: [LoanCentsCorePart] = buildPartsC(input).map { part in
            let schedule = planByPeriodsC(part.amount, part.rate, months, method)
            return LoanCentsCorePart(
                key: part.key,
                amount: part.amount,
                rate: part.rate,
                schedule: schedule,
                perPrincipalC: method == methodPrincipal ? yuan(Double(part.amount) / Double(months)) : 0,
                paymentC: method == methodPrincipal ? 0 : annuityPaymentC(part.amount, part.rate, months)
            )
        }
        let merged = mergePlansC(parts.map { ($0.key, $0.schedule) })
        return LoanCentsCore(months: months, method: method, parts: parts, merged: merged)
    }

    private static func planRowsToYuan(_ rows: [LoanCentsRow]) -> [LoanScheduleRow] {
        rows.map {
            LoanScheduleRow(
                period: $0.period,
                payment: toYuan($0.payment),
                principal: toYuan($0.principal),
                interest: toYuan($0.interest),
                balance: toYuan($0.balance),
                splitCommercial: nil,
                splitFund: nil
            )
        }
    }

    private static func mergeRowsToYuan(_ merged: LoanCentsMerged) -> [LoanScheduleRow] {
        merged.rows.map {
            LoanScheduleRow(
                period: $0.period,
                payment: toYuan($0.payment),
                principal: toYuan($0.principal),
                interest: toYuan($0.interest),
                balance: toYuan($0.balance),
                splitCommercial: $0.splitCommercial.map(toYuan),
                splitFund: $0.splitFund.map(toYuan)
            )
        }
    }

    private static func summaryOfYuan(_ merged: LoanCentsMerged) -> LoanSummary {
        let totalPrincipal = merged.totalPrincipal
        return LoanSummary(
            months: merged.rows.count,
            firstPayment: toYuan(merged.firstPayment),
            lastPayment: toYuan(merged.lastPayment),
            monthlyDecrease: toYuan(merged.monthlyDecrease),
            totalPayment: toYuan(merged.totalPayment),
            totalPrincipal: toYuan(totalPrincipal),
            totalInterest: toYuan(merged.totalInterest),
            interestRatio: totalPrincipal > 0 ? Double(merged.totalInterest) / Double(totalPrincipal) : 0,
            closed: merged.closed
        )
    }

    // MARK: 贷款试算

    static func calculateLoan(_ input: LoanEngineInput) -> LoanCalculation {
        let error = validateInput(input)
        if !error.isEmpty { return .invalid(error) }
        let core = computeCoreC(input)
        let merged = core.merged
        return LoanCalculation(
            valid: true,
            error: "",
            method: core.method,
            months: core.months,
            parts: core.parts.map { part in
                LoanPartSummary(
                    key: part.key,
                    amount: toYuan(part.amount),
                    rate: part.rate,
                    months: part.schedule.rows.count,
                    firstPayment: toYuan(part.schedule.firstPayment),
                    lastPayment: toYuan(part.schedule.lastPayment),
                    monthlyDecrease: toYuan(part.schedule.monthlyDecrease),
                    totalPayment: toYuan(part.schedule.totalPayment),
                    totalPrincipal: toYuan(part.schedule.totalPrincipal),
                    totalInterest: toYuan(part.schedule.totalInterest)
                )
            },
            rows: mergeRowsToYuan(merged),
            summary: summaryOfYuan(merged)
        )
    }

    // MARK: 提前还款对比

    private static func allocatePrepay(_ parts: [LoanPrepayWorkingPart], _ prepayC: Int64, _ mode: String?) -> [String: Int64] {
        var alloc: [String: Int64] = [:]
        for part in parts { alloc[part.key] = 0 }
        var left = prepayC
        if left <= 0 { return alloc }
        if mode == allocHighRateFirst {
            let sorted = parts.sorted { $0.rate > $1.rate }
            for part in sorted where left > 0 {
                let take = min(left, part.remainingC)
                alloc[part.key] = take
                left -= take
            }
            return alloc
        }
        let total = parts.reduce(0) { $0 + $1.remainingC }
        if total <= 0 { return alloc }
        var assigned: Int64 = 0
        for (idx, part) in parts.enumerated() {
            var take: Int64
            if idx == parts.count - 1 {
                take = prepayC - assigned
            } else {
                take = yuan(Double(prepayC) * Double(part.remainingC) / Double(total))
            }
            take = max(0, min(take, part.remainingC))
            alloc[part.key] = take
            assigned += take
        }
        var leftover = prepayC - assigned
        for part in parts where leftover > 0 {
            let room = part.remainingC - (alloc[part.key] ?? 0)
            let add = min(room, leftover)
            alloc[part.key] = (alloc[part.key] ?? 0) + add
            leftover -= add
        }
        return alloc
    }

    private static func simulateStrategyC(
        _ core: LoanCentsCore,
        _ parts: [LoanPrepayWorkingPart],
        _ alloc: [String: Int64],
        _ strategy: String
    ) -> (plans: [LoanPrepaySimPart], merged: LoanCentsMerged) {
        let remainPeriods = core.months - core.paidPeriods
        let plans: [LoanPrepaySimPart] = parts.map { part in
            let cut = alloc[part.key] ?? 0
            let balance = max(0, part.remainingC - cut)
            if balance <= 0 || remainPeriods <= 0 {
                return LoanPrepaySimPart(key: part.key, rate: part.rate, amount: part.amount, cut: cut, balance: balance, schedule: .empty)
            }
            let schedule: LoanCentsPlan
            if strategy == strategyShorten {
                schedule = core.method == methodPrincipal
                    ? planByPrincipalC(balance, part.rate, part.perPrincipalC, remainPeriods)
                    : planByPaymentC(balance, part.rate, part.paymentC, remainPeriods)
            } else {
                schedule = planByPeriodsC(balance, part.rate, remainPeriods, core.method)
            }
            return LoanPrepaySimPart(key: part.key, rate: part.rate, amount: part.amount, cut: cut, balance: balance, schedule: schedule)
        }
        let merged = mergePlansC(plans.map { ($0.key, $0.schedule) })
        return (plans, merged)
    }

    static func prepaymentComparison(_ input: LoanEngineInput) -> LoanPrepayComparison {
        let error = validateInput(input)
        if !error.isEmpty { return .invalid(error) }
        var core = computeCoreC(input)
        let paidPeriods = min(max(0, input.paidPeriods ?? 0), core.months)
        core.paidPeriods = paidPeriods
        let parts: [LoanPrepayWorkingPart] = core.parts.map { part in
            let paidRows = Array(part.schedule.rows.prefix(paidPeriods))
            let paidInterestC = paidRows.reduce(0) { $0 + $1.interest }
            let paidPrincipalC = paidRows.reduce(0) { $0 + $1.principal }
            let remainingInterestC = part.schedule.rows.dropFirst(paidPeriods).reduce(0) { $0 + $1.interest }
            return LoanPrepayWorkingPart(
                key: part.key,
                amount: part.amount,
                rate: part.rate,
                schedule: part.schedule,
                perPrincipalC: part.perPrincipalC,
                paymentC: part.paymentC,
                paidInterestC: paidInterestC,
                paidPrincipalC: paidPrincipalC,
                remainingC: max(0, part.amount - paidPrincipalC),
                remainingInterestC: remainingInterestC
            )
        }
        let remainingC = parts.reduce(0) { $0 + $1.remainingC }
        let paidInterestC = parts.reduce(0) { $0 + $1.paidInterestC }
        let paidPrincipalC = parts.reduce(0) { $0 + $1.paidPrincipalC }
        let prepayC = min(max(0, toCents(input.prepayAmount)), remainingC)
        let alloc = allocatePrepay(parts, prepayC, input.alloc)
        let remainPeriods = core.months - paidPeriods
        let baseRows = Array(core.merged.rows.dropFirst(paidPeriods))
        let baseRemainingInterestC = baseRows.reduce(0) { $0 + $1.interest }
        let baseline = LoanPrepayBaseline(
            periods: remainPeriods,
            rows: mergeRowsToYuan(LoanCentsMerged(rows: baseRows, monthlyDecrease: 0)),
            nextPayment: toYuan(baseRows.first?.payment ?? 0),
            lastPayment: toYuan(baseRows.last?.payment ?? 0),
            monthlyDecrease: toYuan(core.merged.monthlyDecrease),
            remainingInterest: toYuan(baseRemainingInterestC),
            totalInterest: toYuan(core.merged.totalInterest)
        )

        func buildOption(_ strategy: String) -> LoanPrepayOption {
            let sim = simulateStrategyC(core, parts, alloc, strategy)
            let merged = sim.merged
            let remainingInterestC = merged.totalInterest
            let savedInterestC = max(0, baseRemainingInterestC - remainingInterestC)
            let firstBase = baseRows.first?.payment ?? 0
            return LoanPrepayOption(
                strategy: strategy,
                periods: merged.rows.count,
                savedPeriods: max(0, remainPeriods - merged.rows.count),
                firstPayment: toYuan(merged.firstPayment),
                lastPayment: toYuan(merged.lastPayment),
                monthlyDecrease: toYuan(merged.monthlyDecrease),
                monthlySaved: max(0, toYuan(firstBase - merged.firstPayment)),
                remainingInterest: toYuan(remainingInterestC),
                totalInterest: toYuan(paidInterestC + remainingInterestC),
                savedInterest: toYuan(savedInterestC),
                savedRatio: baseRemainingInterestC > 0 ? Double(savedInterestC) / Double(baseRemainingInterestC) : 0,
                rows: mergeRowsToYuan(merged),
                parts: sim.plans.map { pl in
                    let before = parts.first { $0.key == pl.key }
                    let savedC = max(0, (before?.remainingInterestC ?? 0) - pl.schedule.totalInterest)
                    return LoanPrepayPart(
                        key: pl.key,
                        rate: pl.rate,
                        amount: toYuan(pl.amount),
                        remaining: toYuan(before?.remainingC ?? 0),
                        prepayAmount: toYuan(pl.cut),
                        newBalance: toYuan(pl.balance),
                        periods: pl.schedule.rows.count,
                        firstPayment: toYuan(pl.schedule.firstPayment),
                        lastPayment: toYuan(pl.schedule.lastPayment),
                        monthlyDecrease: toYuan(pl.schedule.monthlyDecrease),
                        remainingInterest: toYuan(pl.schedule.totalInterest),
                        savedInterest: toYuan(savedC)
                    )
                }
            )
        }

        return LoanPrepayComparison(
            valid: true,
            error: "",
            method: core.method,
            months: core.months,
            paidPeriods: paidPeriods,
            remainPeriods: remainPeriods,
            prepayZero: prepayC <= 0,
            paid: LoanPrepayPaid(
                periods: paidPeriods,
                principal: toYuan(paidPrincipalC),
                interest: toYuan(paidInterestC),
                total: toYuan(paidPrincipalC + paidInterestC)
            ),
            remaining: LoanPrepayRemaining(
                principal: toYuan(remainingC),
                periods: remainPeriods,
                interest: toYuan(baseRemainingInterestC)
            ),
            prepayAmount: toYuan(prepayC),
            prepayCapped: toCents(input.prepayAmount) > remainingC,
            alloc: Dictionary(uniqueKeysWithValues: parts.map { ($0.key, toYuan(alloc[$0.key] ?? 0)) }),
            baseline: baseline,
            shorten: buildOption(strategyShorten),
            reduce: buildOption(strategyReduce)
        )
    }

    // MARK: 反推利率

    private static func solveCashFlowRate(_ balanceC: Int64, _ periods: Int, _ paymentC: Int64, _ firstPaymentC: Int64, _ firstDays: Int?) -> Double {
        let n = max(1, periods)
        let c1 = firstPaymentC > 0 ? firstPaymentC : paymentC
        let t1 = Double(normalizeDays(firstDays)) / 30
        func npv(_ i: Double) -> Double {
            var value = -Double(balanceC) + Double(c1) * pow(1 + i, -t1)
            if n >= 2 {
                for k in 2...n {
                    value += Double(paymentC) * pow(1 + i, -(t1 + Double(k - 1)))
                }
            }
            return value
        }
        if npv(0) <= 0 { return .nan }
        var lo = 0.0
        var hi = 0.01
        while npv(hi) > 0 && hi < LoanEngineLimit.maxSolveMonthlyRate {
            hi = min(LoanEngineLimit.maxSolveMonthlyRate, hi * 2)
        }
        if npv(hi) > 0 { return .nan }
        var count = 0
        while count < 200 && hi - lo > 1e-15 {
            let mid = (lo + hi) / 2
            if npv(mid) > 0 { lo = mid } else { hi = mid }
            count += 1
        }
        return (lo + hi) / 2
    }

    static func solveRate(_ input: LoanEngineInput) -> LoanSolveRateResult {
        solveRate(
            amount: input.amount ?? 0,
            months: input.months,
            payment: input.payment ?? 0,
            method: input.method,
            firstPayment: input.firstPayment,
            firstDays: input.firstDays
        )
    }

    /// 反推利率（由贷款总额、期数、每期还款额求年利率）。
    static func solveRate(amount: Double, months: Int, payment: Double, method: String, firstPayment: Double?, firstDays: Int?) -> LoanSolveRateResult {
        let methodNorm = method == methodPrincipal ? methodPrincipal : methodInstallment
        let amountC = toCents(amount)
        let paymentC = toCents(payment)
        let firstPaymentC = toCents(firstPayment)
        let firstDaysRaw = firstDays ?? 0
        let days = normalizeDays(firstDays)
        if months < 1 || months > LoanEngineLimit.maxPeriods { return .invalid("BAD_PERIODS", method: methodNorm) }
        if amountC <= 0 { return .invalid("NO_AMOUNT", method: methodNorm) }
        if paymentC <= 0 { return .invalid("NO_PAYMENT", method: methodNorm) }
        if Double(paymentC) <= Double(amountC) / Double(months) { return .invalid("PAYMENT_TOO_LOW", method: methodNorm) }
        if firstDaysRaw != 0 && (firstDaysRaw < 1 || firstDaysRaw > LoanEngineLimit.maxFirstDays) {
            return .invalid("BAD_FIRST_DAYS", method: methodNorm)
        }
        let monthly: Double
        if methodNorm == methodPrincipal {
            monthly = (Double(paymentC) - Double(amountC) / Double(months)) / (Double(amountC) * (Double(days) / 30))
        } else {
            monthly = solveCashFlowRate(amountC, months, paymentC, firstPaymentC, days)
        }
        if !monthly.isFinite || monthly > LoanEngineLimit.maxSolveMonthlyRate {
            return .invalid("RATE_TOO_HIGH", method: methodNorm)
        }
        if firstPaymentC > 0 && firstPaymentC <= firstPeriodInterestC(amountC, monthly * 1200, days) {
            return .invalid("FIRST_PAYMENT_TOO_LOW", method: methodNorm)
        }
        let annualPct = monthly * 1200
        let run = runLedgerC(
            amountC: amountC,
            months: months,
            method: methodNorm,
            rate0: annualPct,
            firstDays: days,
            firstPaymentC: firstPaymentC,
            firstPayDate: nil,
            events: []
        )
        let schedule = ledgerToScheduleC(run)
        let merged = LoanCentsMerged(rows: schedule.rows.map {
            LoanCentsMergedRow(period: $0.period, payment: $0.payment, principal: $0.principal, interest: $0.interest, balance: $0.balance, splitCommercial: nil, splitFund: nil)
        }, monthlyDecrease: 0)
        return LoanSolveRateResult(
            valid: true,
            error: "",
            method: methodNorm,
            months: schedule.rows.count,
            monthlyRate: monthly * 100,
            annualRate: annualPct,
            effectiveRate: (pow(1 + monthly, 12) - 1) * 100,
            surfaceRate: amountC > 0 && months > 0 ? (Double(schedule.totalInterest) / Double(amountC) / (Double(months) / 12)) * 100 : 0,
            checkPayment: toYuan(schedule.firstPayment),
            rows: planRowsToYuan(schedule.rows),
            summary: summaryOfYuan(merged)
        )
    }

    // MARK: 流水

    private static func periodsToPayoffC(_ balanceC: Int64, _ ratePct: Double, _ stepC: Int64, _ method: String) -> Int {
        let i = rateOf(ratePct)
        var remain = balanceC
        var n = 0
        while remain > 0 && n < LoanEngineLimit.maxPeriods {
            n += 1
            let interest = yuan(Double(remain) * i)
            let principal = method == methodPrincipal ? min(stepC, remain) : min(stepC - interest, remain)
            if principal <= 0 { return LoanEngineLimit.maxPeriods }
            remain -= principal
        }
        return n
    }

    private static func normalizeLedgerEvents(_ events: [LoanEventItem], months: Int) -> (events: [LoanNormalizedEvent], error: String) {
        var list: [LoanNormalizedEvent] = []
        for (index, raw) in events.enumerated() {
            guard let type = raw.type, let rawPeriod = raw.effectivePeriod else { continue }
            let period = rawPeriod
            if period < 1 || period > months { return ([], "BAD_EVENT_PERIOD") }
            let triggerDate = (raw.triggerDate?.isEmpty == false) ? raw.triggerDate : nil
            if type == eventRate {
                guard let ratePct = raw.rate, ratePct.isFinite, ratePct >= 0, ratePct <= 100 else {
                    return ([], "BAD_EVENT_VALUE")
                }
                list.append(LoanNormalizedEvent(type: type, period: period, ratePct: ratePct, amountC: nil, strategy: nil, triggerDate: triggerDate, accountId: nil, order: index))
            } else if type == eventPrepay {
                let amountC = toCents(raw.amount)
                if amountC <= 0 { return ([], "BAD_EVENT_VALUE") }
                list.append(LoanNormalizedEvent(
                    type: type,
                    period: period,
                    ratePct: nil,
                    amountC: amountC,
                    strategy: raw.strategy == strategyReduce ? strategyReduce : strategyShorten,
                    triggerDate: triggerDate,
                    accountId: nil,
                    order: index
                ))
            } else if type == eventAccount {
                list.append(LoanNormalizedEvent(type: type, period: period, ratePct: nil, amountC: nil, strategy: nil, triggerDate: nil, accountId: raw.accountId, order: index))
            } else {
                return ([], "BAD_EVENT_VALUE")
            }
        }
        func rank(_ type: String) -> Int {
            if type == eventRate { return 0 }
            if type == eventAccount { return 1 }
            return 2
        }
        list.sort { a, b in
            if a.period != b.period { return a.period < b.period }
            let ra = rank(a.type)
            let rb = rank(b.type)
            if ra != rb { return ra < rb }
            return a.order < b.order
        }
        return (list, "")
    }

    /// 第 N 期由哪个账户扣款：初始账户从第 1 期起生效，ACCOUNT_CHANGE 在第 P 期还款后生效（第 P+1 期起）。
    static func loanAccountOfPeriod(accountId: Int64?, events: [LoanEventItem], period: Int) -> Int64? {
        guard period >= 1 else { return nil }
        var current = accountId
        let changes = events
            .filter { $0.type == eventAccount }
            .compactMap { event -> (period: Int, accountId: Int64?, order: Int)? in
                guard let p = event.effectivePeriod, p >= 1 else { return nil }
                return (p, event.accountId, 0)
            }
            .sorted { $0.period < $1.period }
        for change in changes {
            if change.period >= period { break }
            current = change.accountId
        }
        return current
    }

    static func loanAccountOfPeriod(loan: LoanView, period: Int) -> Int64? {
        loanAccountOfPeriod(accountId: loan.accountId, events: loan.events ?? [], period: period)
    }

    private static func rateChangeDaysInPeriod(_ firstPayDate: String?, _ period: Int, _ triggerDate: String?) -> Int {
        guard let firstPayDate, let triggerDate, !firstPayDate.isEmpty, !triggerDate.isEmpty else { return 0 }
        let due = periodDate(firstPayDate: firstPayDate, period: period)
        if due.isEmpty { return 0 }
        return max(0, min(LoanEngineLimit.defaultFirstDays, daysBetween(triggerDate, due)))
    }

    private static func prepayDayInterestC(_ baseC: Int64, _ ratePct: Double, _ fromDate: String?, _ toDate: String?) -> (days: Int, interestC: Int64) {
        guard let fromDate, let toDate, !fromDate.isEmpty, !toDate.isEmpty else { return (0, 0) }
        let days = max(0, min(LoanEngineLimit.defaultFirstDays, daysBetween(fromDate, toDate)))
        if days <= 0 { return (0, 0) }
        let r = ratePct.isFinite ? ratePct : 0
        return (days, yuan(Double(baseC) * r * Double(days) / 36000))
    }

    private static func runLedgerC(
        amountC: Int64,
        months: Int,
        method: String,
        rate0: Double,
        firstDays: Int?,
        firstPaymentC: Int64,
        firstPayDate: String?,
        events: [LoanNormalizedEvent]
    ) -> LoanLedgerRun {
        var byPeriod: [Int: [LoanNormalizedEvent]] = [:]
        for event in events {
            byPeriod[event.period, default: []].append(event)
        }
        var rows: [LoanCentsRow] = []
        var remain = amountC
        var rate = rate0
        var planEnd = months
        var payment = method == methodPrincipal ? Int64(0) : annuityPaymentC(amountC, rate0, months)
        var perPrincipal = method == methodPrincipal ? max(Int64(1), yuan(Double(amountC) / Double(max(1, months)))) : 0
        var prepaidTotal: Int64 = 0
        var settledAt = 0
        var pendingRecalc = false
        var k = 1
        while k <= planEnd && k <= LoanEngineLimit.maxPeriods && remain > 0 {
            var flags: [LoanEngineRowEvent] = []
            var recalc = pendingRecalc
            pendingRecalc = false
            var transition: (fromRate: Double, days: Int)?
            var shorten = false
            var prepayExtraC: Int64 = 0
            var prepayExtraDays = 0
            var accruedTo = periodDate(firstPayDate: firstPayDate, period: k - 1)
            for event in byPeriod[k - 1] ?? [] {
                if event.type == eventRate, let newRate = event.ratePct {
                    let days = rateChangeDaysInPeriod(firstPayDate, k, event.triggerDate)
                    if days > 0 && days < LoanEngineLimit.defaultFirstDays {
                        transition = (fromRate: rate, days: days)
                        rate = newRate
                        pendingRecalc = true
                    } else {
                        rate = newRate
                        recalc = true
                    }
                    flags.append(LoanEngineRowEvent(type: event.type, rate: newRate, amount: nil, strategy: nil, accountId: nil))
                } else {
                    let cut = min(event.amountC ?? 0, remain)
                    if event.type == eventPrepay {
                        let extra = prepayDayInterestC(cut, rate, accruedTo, event.triggerDate)
                        prepayExtraC += extra.interestC
                        prepayExtraDays += extra.days
                        if extra.days > 0, let trigger = event.triggerDate { accruedTo = trigger }
                    }
                    remain -= cut
                    prepaidTotal += cut
                    flags.append(LoanEngineRowEvent(
                        type: event.type,
                        rate: nil,
                        amount: toYuan(cut),
                        strategy: event.strategy,
                        accountId: event.accountId
                    ))
                    if event.type == eventPrepay {
                        if event.strategy == strategyShorten {
                            shorten = true
                        } else {
                            recalc = true
                        }
                    }
                }
            }
            if !flags.isEmpty, !rows.isEmpty {
                let lastIndex = rows.count - 1
                if prepayExtraC > 0 {
                    rows[lastIndex].interest += prepayExtraC
                    rows[lastIndex].payment += prepayExtraC
                    rows[lastIndex].prepayInterest += prepayExtraC
                    rows[lastIndex].prepayDays += prepayExtraDays
                }
                rows[lastIndex].events = flags
                rows[lastIndex].balance = remain
            }
            if remain <= 0 {
                settledAt = k - 1
                break
            }
            if shorten {
                let step = method == methodPrincipal ? perPrincipal : payment
                planEnd = min(planEnd, k - 1 + periodsToPayoffC(remain, rate, step, method))
            }
            if recalc {
                let left = max(1, planEnd - (k - 1))
                if method == methodPrincipal {
                    perPrincipal = max(1, yuan(Double(remain) / Double(left)))
                } else {
                    payment = annuityPaymentC(remain, rate, left)
                }
            }
            let interest: Int64
            if k == 1 {
                interest = firstPeriodInterestC(remain, rate, firstDays)
            } else if let transition {
                let pctDays = transition.fromRate * Double(LoanEngineLimit.defaultFirstDays - transition.days) + rate * Double(transition.days)
                interest = yuan(Double(remain) * pctDays / 36000)
            } else {
                interest = yuan(Double(remain) * rateOf(rate))
            }
            var pay: Int64
            var principal: Int64
            if method == methodPrincipal {
                principal = min(perPrincipal, remain)
                if k == 1 && firstPaymentC > 0 { principal = firstPaymentC - interest }
                pay = principal + interest
            } else if k == 1 {
                pay = firstPaymentC > 0 ? firstPaymentC : payment - yuan(Double(remain) * rateOf(rate)) + interest
                principal = pay - interest
            } else if let transition {
                principal = payment - yuan(Double(remain) * rateOf(transition.fromRate))
                pay = principal + interest
            } else {
                pay = payment
                principal = pay - interest
            }
            if principal <= 0 { break }
            if k == planEnd || principal >= remain {
                principal = remain
                pay = principal + interest
            }
            remain -= principal
            rows.append(LoanCentsRow(
                period: k,
                rate: rate,
                payment: pay,
                principal: principal,
                interest: interest,
                balance: remain,
                days: k == 1 ? normalizeDays(firstDays) : 0,
                transition: transition != nil,
                prepayInterest: 0,
                prepayDays: 0,
                events: []
            ))
            k += 1
        }
        if remain <= 0 && settledAt == 0 {
            settledAt = rows.last?.period ?? 0
        }
        return LoanLedgerRun(rows: rows, settledAt: settledAt, prepaidTotal: prepaidTotal, planEnd: planEnd, settled: remain <= 0)
    }

    private static func ledgerToScheduleC(_ run: LoanLedgerRun) -> LoanCentsPlan {
        LoanCentsPlan(rows: run.rows, monthlyDecrease: 0)
    }

    static func loanLedger(_ input: LoanEngineInput) -> LoanLedgerResult {
        let months = input.months
        let method = input.method == methodPrincipal ? methodPrincipal : methodInstallment
        let amountC = toCents(input.amount)
        let rate0 = max(0, input.rate ?? 0)
        let firstDaysRaw = max(0, input.firstDays ?? 0)
        let firstDays = normalizeDays(input.firstDays)
        let firstPaymentC = toCents(input.firstPayment)
        let parsed = normalizeLedgerEvents(input.events, months: months)
        if months < 1 || months > LoanEngineLimit.maxPeriods { return .invalid("BAD_PERIODS", method: method, firstDays: firstDays) }
        if amountC <= 0 { return .invalid("NO_AMOUNT", method: method, firstDays: firstDays) }
        if firstDaysRaw != 0 && (firstDaysRaw < 1 || firstDaysRaw > LoanEngineLimit.maxFirstDays) {
            return .invalid("BAD_FIRST_DAYS", method: method, firstDays: firstDays)
        }
        if !parsed.error.isEmpty { return .invalid(parsed.error, method: method, firstDays: firstDays) }
        if firstPaymentC > 0 && firstPaymentC <= firstPeriodInterestC(amountC, rate0, firstDays) {
            return .invalid("FIRST_PAYMENT_TOO_LOW", method: method, firstDays: firstDays)
        }
        func run(_ events: [LoanNormalizedEvent]) -> LoanLedgerRun {
            runLedgerC(
                amountC: amountC,
                months: months,
                method: method,
                rate0: rate0,
                firstDays: firstDays,
                firstPaymentC: firstPaymentC,
                firstPayDate: input.firstPayDate,
                events: events
            )
        }
        let financial = parsed.events.filter { $0.type != eventAccount }
        let main = run(financial)
        if main.rows.isEmpty { return .invalid("PAYMENT_TOO_LOW", method: method, firstDays: firstDays) }
        let rateOnly = run(financial.filter { $0.type == eventRate })
        let base = run([])
        let rows: [LoanLedgerRow] = main.rows.map { row in
            let events = row.events
            return LoanLedgerRow(
                period: row.period,
                rate: row.rate,
                payment: toYuan(row.payment),
                principal: toYuan(row.principal),
                interest: toYuan(row.interest),
                balance: toYuan(row.balance),
                days: row.days,
                transition: row.transition,
                prepayInterest: toYuan(row.prepayInterest),
                prepayDays: row.prepayDays,
                events: events,
                rateChanged: events.contains { $0.type == eventRate },
                prepaid: events.contains { $0.type == eventPrepay }
            )
        }
        // 分段：同一利率汇总；不规则期（首期按天、调息过渡、提前还款过渡期）不充当常规月供。
        struct SegmentBuilder {
            var fromPeriod: Int
            var toPeriod: Int
            var rate: Double
            var payment: Double
            var firstPayment: Double
            var transitionPayment: Double
            var lastPayment: Double
            var interest: Double
            var principal: Double
            var regularPayment: Double = 0
        }
        var builders: [SegmentBuilder] = []
        for r in rows {
            let irregular = (r.period == 1 && r.days > 0) || r.transition || r.prepayInterest > 0
            if !builders.isEmpty, builders[builders.count - 1].rate == r.rate {
                var cur = builders[builders.count - 1]
                cur.toPeriod = r.period
                cur.interest = ((cur.interest + r.interest) * 100).rounded() / 100
                cur.principal = ((cur.principal + r.principal) * 100).rounded() / 100
                cur.lastPayment = r.payment
                if cur.regularPayment == 0 && r.period > cur.fromPeriod && !irregular {
                    cur.regularPayment = r.payment
                }
                builders[builders.count - 1] = cur
            } else {
                builders.append(SegmentBuilder(
                    fromPeriod: r.period,
                    toPeriod: r.period,
                    rate: r.rate,
                    payment: irregular ? 0 : r.payment,
                    firstPayment: r.payment,
                    transitionPayment: r.transition ? r.payment : 0,
                    lastPayment: r.payment,
                    interest: r.interest,
                    principal: r.principal
                ))
            }
        }
        let segments: [LoanLedgerSegment] = builders.map { s in
            LoanLedgerSegment(
                fromPeriod: s.fromPeriod,
                toPeriod: s.toPeriod,
                rate: s.rate,
                payment: s.payment != 0 ? s.payment : (s.regularPayment != 0 ? s.regularPayment : s.firstPayment),
                firstPayment: s.firstPayment,
                transitionPayment: s.transitionPayment,
                lastPayment: s.lastPayment,
                interest: s.interest,
                principal: s.principal
            )
        }
        let totalPaymentC = main.rows.reduce(0) { $0 + $1.payment }
        let totalPrincipalC = main.rows.reduce(0) { $0 + $1.principal }
        let totalInterestC = main.rows.reduce(0) { $0 + $1.interest }
        let baseInterestC = base.rows.reduce(0) { $0 + $1.interest }
        let rateOnlyInterestC = rateOnly.rows.reduce(0) { $0 + $1.interest }
        let prepayInterest = rows.reduce(0.0) { $0 + $1.prepayInterest }
        return LoanLedgerResult(
            valid: true,
            error: "",
            method: method,
            months: months,
            firstDays: firstDays,
            firstPayment: toYuan(firstPaymentC),
            rows: rows,
            segments: segments,
            summary: LoanLedgerSummary(
                months: main.rows.count,
                periods: main.rows.count,
                settled: main.settled,
                settledAt: main.settledAt,
                firstPayment: rows.first?.payment ?? 0,
                lastPayment: rows.last?.payment ?? 0,
                totalPayment: toYuan(totalPaymentC),
                totalPrincipal: toYuan(totalPrincipalC),
                totalInterest: toYuan(totalInterestC),
                interestRatio: totalPrincipalC > 0 ? Double(totalInterestC) / Double(totalPrincipalC) : 0,
                prepaidTotal: toYuan(main.prepaidTotal),
                prepayInterest: prepayInterest,
                currentRate: rows.last?.rate ?? 0
            ),
            settled: main.settled,
            settledAt: main.settledAt,
            baseline: LoanLedgerBaseline(
                periods: base.rows.count,
                settledAt: base.settledAt,
                totalPayment: toYuan(base.rows.reduce(0) { $0 + $1.payment }),
                totalInterest: toYuan(baseInterestC)
            ),
            delta: LoanLedgerDelta(
                rateImpact: toYuan(rateOnlyInterestC - baseInterestC),
                prepaySaved: toYuan(rateOnlyInterestC - totalInterestC),
                totalDiff: toYuan(totalInterestC - baseInterestC)
            ),
            mergedFrom: nil
        )
    }

    // MARK: 记录映射与合计

    static func loanEngineInput(_ loan: LoanView) -> LoanEngineInput {
        let firstDays: Int? = {
            guard let loanDate = loan.loanDate, let firstPay = loan.firstPayDate else { return nil }
            return daysBetween(loanDate, firstPay)
        }()
        return LoanEngineInput(
            type: loanTypeCommercial,
            method: loan.method ?? methodInstallment,
            months: loan.months ?? 0,
            amount: loan.amount ?? 0,
            rate: loan.rate ?? 0,
            firstDays: firstDays,
            firstPayment: loan.firstPayment,
            firstPayDate: loan.firstPayDate,
            events: loan.events ?? []
        )
    }

    static func totalRemainingPrincipal(_ loans: [LoanView], today: String = IhomyFormat.todayISO()) -> Double {
        var totalCents: Int64 = 0
        for loan in loans {
            let paid = loan.firstPayDate != nil ? periodsPaid(firstPayDate: loan.firstPayDate, today: today) : 0
            let result = loanLedger(loanEngineInput(loan))
            totalCents += toCents(result.snapshot(paidPeriods: paid).balance)
        }
        return toYuan(totalCents)
    }

    static func mergeLedgers(_ ledgers: [LoanLedgerResult]) -> LoanLedgerResult? {
        let list = ledgers.filter { $0.valid && !$0.rows.isEmpty }
        guard !list.isEmpty else { return nil }
        let len = list.map { $0.rows.count }.max() ?? 0
        var rows: [LoanLedgerRow] = []
        var totalPaymentC: Int64 = 0
        var totalPrincipalC: Int64 = 0
        var totalInterestC: Int64 = 0
        for index in 0..<len {
            var payment: Double = 0
            var principal: Double = 0
            var interest: Double = 0
            var balance: Double = 0
            for ledger in list where index < ledger.rows.count {
                let row = ledger.rows[index]
                payment += row.payment
                principal += row.principal
                interest += row.interest
                balance += row.balance
            }
            func round2(_ value: Double) -> Double { (value * 100).rounded() / 100 }
            payment = round2(payment)
            principal = round2(principal)
            interest = round2(interest)
            balance = round2(balance)
            totalPaymentC += toCents(payment)
            totalPrincipalC += toCents(principal)
            totalInterestC += toCents(interest)
            rows.append(LoanLedgerRow(
                period: index + 1,
                rate: 0,
                payment: payment,
                principal: principal,
                interest: interest,
                balance: balance,
                days: 0,
                transition: false,
                prepayInterest: 0,
                prepayDays: 0,
                events: [],
                rateChanged: false,
                prepaid: false
            ))
        }
        let settled = list.allSatisfy { $0.settled || $0.summary.settled }
        let settledAt = settled ? (list.map { $0.settled ? $0.settledAt : $0.summary.months }.max() ?? 0) : 0
        let totalPayment = toYuan(totalPaymentC)
        let totalPrincipal = toYuan(totalPrincipalC)
        let totalInterest = toYuan(totalInterestC)
        let prepaidTotal = list.reduce(0.0) { $0 + $1.summary.prepaidTotal }
        let prepayInterest = list.reduce(0.0) { $0 + $1.summary.prepayInterest }
        let summary = LoanLedgerSummary(
            months: len,
            periods: len,
            settled: settled,
            settledAt: settledAt,
            firstPayment: rows.first?.payment ?? 0,
            lastPayment: rows.last?.payment ?? 0,
            totalPayment: totalPayment,
            totalPrincipal: totalPrincipal,
            totalInterest: totalInterest,
            interestRatio: totalPrincipal > 0 ? totalInterest / totalPrincipal : 0,
            prepaidTotal: ((prepaidTotal * 100).rounded() / 100),
            prepayInterest: ((prepayInterest * 100).rounded() / 100),
            currentRate: 0
        )
        return LoanLedgerResult(
            valid: true,
            error: "",
            method: list.first?.method ?? methodInstallment,
            months: len,
            firstDays: list.first?.firstDays ?? LoanEngineLimit.defaultFirstDays,
            firstPayment: list.first?.firstPayment ?? 0,
            rows: rows,
            segments: [],
            summary: summary,
            settled: settled,
            settledAt: settledAt,
            baseline: list.first?.baseline,
            delta: list.first?.delta,
            mergedFrom: list
        )
    }

    /// 合并组视图的 delta（按笔可加）。
    static func sumDelta(_ ledgers: [LoanLedgerResult]) -> LoanLedgerDelta {
        var rateImpact = 0.0
        var prepaySaved = 0.0
        var totalDiff = 0.0
        for ledger in ledgers {
            rateImpact += ledger.delta?.rateImpact ?? 0
            prepaySaved += ledger.delta?.prepaySaved ?? 0
            totalDiff += ledger.delta?.totalDiff ?? 0
        }
        return LoanLedgerDelta(rateImpact: rateImpact, prepaySaved: prepaySaved, totalDiff: totalDiff)
    }

    // MARK: 自动记账期次

    static func loanRepayItems(_ loans: [LoanView], today: String = IhomyFormat.todayISO()) -> [LoanRepaySyncItem] {
        var out: [LoanRepaySyncItem] = []
        for loan in loans {
            guard loan.id != 0, let firstPayDate = loan.firstPayDate, !firstPayDate.isEmpty else { continue }
            let paid = periodsPaid(firstPayDate: firstPayDate, today: today)
            if paid < 1 { continue }
            let ledger = loanLedger(loanEngineInput(loan))
            if !ledger.valid || ledger.rows.isEmpty { continue }
            let upto = min(paid, ledger.rows.count)
            for period in 1...upto {
                guard let accountId = loanAccountOfPeriod(loan: loan, period: period) else { continue }
                let row = ledger.rows[period - 1]
                out.append(LoanRepaySyncItem(
                    loanId: loan.id,
                    period: period,
                    dueDate: periodDate(firstPayDate: firstPayDate, period: period),
                    amount: row.payment,
                    principal: row.principal,
                    interest: row.interest,
                    accountId: accountId
                ))
            }
        }
        return out
    }

    static func errorMessage(_ code: String) -> String {
        switch code {
        case "BAD_PERIODS": return "还款期数超出范围（1–1200 期）"
        case "NO_AMOUNT": return "请填写贷款金额"
        case "BAD_FIRST_DAYS": return "首期计息天数应在 1–366 天"
        case "BAD_EVENT_PERIOD": return "事件生效期次超出还款期数"
        case "BAD_EVENT_VALUE": return "事件参数不合法"
        case "FIRST_PAYMENT_TOO_LOW": return "首期还款额不足以支付首期利息"
        case "PAYMENT_TOO_LOW": return "月供不足以覆盖利息"
        case "NO_PAYMENT": return "请填写每期还款额"
        case "RATE_TOO_HIGH": return "按当前金额反推的利率过高，请检查输入"
        default: return "贷款计算参数有误"
        }
    }
}
