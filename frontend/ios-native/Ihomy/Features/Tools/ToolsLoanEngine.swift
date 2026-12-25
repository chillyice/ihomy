import Foundation

// 贷款计算核心:金额以「分」为单位计算并四舍五入,口径逐条对齐 Web `utils/loan.js`。

struct ToolsLoanInput {
    var type: String = ToolsLoanEngine.LOAN_COMMERCIAL
    var method: String = ToolsLoanEngine.REPAY_INSTALLMENT
    var months: Int = 0
    var amount: Double = 0
    var rate: Double = 0
    var commercialAmount: Double = 0
    var commercialRate: Double = 0
    var fundAmount: Double = 0
    var fundRate: Double = 0
}

struct ToolsLoanRow: Identifiable, Hashable {
    let period: Int
    let payment: Double
    let principal: Double
    let interest: Double
    let balance: Double
    let splitCommercial: Double?
    let splitFund: Double?
    var id: Int { period }
}

struct ToolsLoanPartSummary: Identifiable, Hashable {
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

struct ToolsLoanSummary: Hashable {
    let months: Int
    let firstPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let totalPayment: Double
    let totalPrincipal: Double
    let totalInterest: Double
    let interestRatio: Double
    let closed: Bool

    static let zero = ToolsLoanSummary(months: 0, firstPayment: 0, lastPayment: 0, monthlyDecrease: 0, totalPayment: 0, totalPrincipal: 0, totalInterest: 0, interestRatio: 0, closed: false)
}

struct ToolsLoanResult {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let parts: [ToolsLoanPartSummary]
    let rows: [ToolsLoanRow]
    let summary: ToolsLoanSummary
}

struct ToolsLoanBaseline {
    let periods: Int
    let rows: [ToolsLoanRow]
    let nextPayment: Double
    let lastPayment: Double
    let monthlyDecrease: Double
    let remainingInterest: Double
    let totalInterest: Double
}

struct ToolsLoanOptionPart: Identifiable, Hashable {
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
    var id: String { key }
}

struct ToolsLoanPrepayOption {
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
    let rows: [ToolsLoanRow]
    let parts: [ToolsLoanOptionPart]
}

struct ToolsLoanPrepayResult {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let paidPeriods: Int
    let remainPeriods: Int
    let prepayZero: Bool
    let paidPrincipal: Double
    let paidInterest: Double
    let remainingPrincipal: Double
    let remainingInterest: Double
    let prepayAmount: Double
    let prepayCapped: Bool
    let alloc: [String: Double]
    let baseline: ToolsLoanBaseline?
    let shorten: ToolsLoanPrepayOption?
    let reduce: ToolsLoanPrepayOption?

    static func invalid(_ error: String) -> ToolsLoanPrepayResult {
        ToolsLoanPrepayResult(valid: false, error: error, method: "", months: 0, paidPeriods: 0, remainPeriods: 0, prepayZero: true, paidPrincipal: 0, paidInterest: 0, remainingPrincipal: 0, remainingInterest: 0, prepayAmount: 0, prepayCapped: false, alloc: [:], baseline: nil, shorten: nil, reduce: nil)
    }
}

struct ToolsLoanPrepayInput {
    var loan: ToolsLoanInput
    var paidPeriods: Int
    var prepayAmount: Double
    var alloc: String = ToolsLoanEngine.ALLOC_PROPORTION
}

struct ToolsLoanSolveInput {
    var amount: Double = 0
    var months: Int = 0
    var payment: Double = 0
    var firstPayment: Double = 0
    var firstDays: Double = 0
    var method: String = ToolsLoanEngine.REPAY_INSTALLMENT
}

struct ToolsLoanSolveResult {
    let valid: Bool
    let error: String
    let method: String
    let months: Int
    let monthlyRate: Double
    let annualRate: Double
    let effectiveRate: Double
    let surfaceRate: Double
    let checkPayment: Double
    let rows: [ToolsLoanRow]
    let summary: ToolsLoanSummary

    static func invalid(_ error: String, method: String) -> ToolsLoanSolveResult {
        ToolsLoanSolveResult(valid: false, error: error, method: method, months: 0, monthlyRate: 0, annualRate: 0, effectiveRate: 0, surfaceRate: 0, checkPayment: 0, rows: [], summary: .zero)
    }
}

enum ToolsLoanEngine {
    static let LOAN_COMMERCIAL = "COMMERCIAL"
    static let LOAN_FUND = "FUND"
    static let LOAN_COMBINED = "COMBINED"
    static let REPAY_INSTALLMENT = "EQUAL_INSTALLMENT"
    static let REPAY_PRINCIPAL = "EQUAL_PRINCIPAL"
    static let STRATEGY_SHORTEN = "SHORTEN"
    static let STRATEGY_REDUCE = "REDUCE"
    static let ALLOC_PROPORTION = "PROPORTION"
    static let ALLOC_HIGH_RATE = "HIGH_RATE_FIRST"

    static let defaultFirstDays = 30.0
    static let maxFirstDays = 366.0
    static let maxPeriods = 1200
    static let maxSolveMonthlyRate = 1.0

    // MARK: 基础工具

    static func mod(_ n: Int, _ base: Int) -> Int { ((n % base) + base) % base }

    static func jsRound(_ value: Double) -> Double { floor(value + 0.5) }

    static func toCents(_ yuan: Double) -> Double {
        yuan.isFinite ? jsRound(yuan * 100) : 0
    }

    static func toYuan(_ cents: Double) -> Double {
        jsRound(cents) / 100
    }

    static func rateOf(_ ratePct: Double) -> Double {
        (ratePct.isFinite ? ratePct : 0) / 1200
    }

    static func normalizeDays(_ days: Double) -> Double {
        let raw = days.isFinite ? days : 0
        let rounded = jsRound(raw)
        return rounded > 0 ? rounded : defaultFirstDays
    }

    static func firstPeriodInterestC(_ amountC: Double, _ ratePct: Double, _ days: Double) -> Double {
        jsRound((amountC * (ratePct.isFinite ? ratePct : 0) * normalizeDays(days)) / 36000)
    }

    static func annuityPaymentC(_ balanceC: Double, _ ratePct: Double, _ periods: Int) -> Double {
        let i = rateOf(ratePct)
        if i <= 0 { return jsRound(balanceC / Double(periods)) }
        let f = pow(1 + i, Double(periods))
        return jsRound((balanceC * i * f) / (f - 1))
    }

    static func formatYuan(_ value: Double, digits: Int = 2) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.minimumFractionDigits = digits
        formatter.maximumFractionDigits = digits
        return formatter.string(from: NSNumber(value: value.isFinite ? value : 0)) ?? String(format: "%.\(digits)f", value)
    }

    // MARK: 内部模型

    struct RowC {
        let period: Int
        let payment: Double
        let principal: Double
        let interest: Double
        let balance: Double
        let split: [String: Double]?
    }

    struct ScheduleC {
        let rows: [RowC]
        let monthlyDecrease: Double

        var periods: Int { rows.count }
        var totalPayment: Double { rows.reduce(0) { $0 + $1.payment } }
        var totalPrincipal: Double { rows.reduce(0) { $0 + $1.principal } }
        var totalInterest: Double { rows.reduce(0) { $0 + $1.interest } }
        var firstPayment: Double { rows.first?.payment ?? 0 }
        var lastPayment: Double { rows.last?.payment ?? 0 }
        var closed: Bool { !rows.isEmpty && rows.last!.balance == 0 }
    }

    static func finishC(_ rows: [RowC], monthlyDecrease: Double = 0) -> ScheduleC {
        ScheduleC(rows: rows, monthlyDecrease: monthlyDecrease)
    }

    static let emptyPlanC = ScheduleC(rows: [], monthlyDecrease: 0)

    static func planByPeriodsC(_ balanceC: Double, _ ratePct: Double, _ periods: Int, _ method: String) -> ScheduleC {
        var rows: [RowC] = []
        var remain = balanceC
        let i = rateOf(ratePct)
        let n = max(0, periods)
        if n <= 0 || remain <= 0 { return emptyPlanC }
        var monthlyDecrease: Double = 0

        if method == REPAY_PRINCIPAL {
            let perPrincipal = jsRound(remain / Double(n))
            monthlyDecrease = jsRound(perPrincipal * i)
            for k in 1...n {
                let interest = jsRound(remain * i)
                let principal = k == n ? remain : Swift.min(perPrincipal, remain)
                remain -= principal
                rows.append(RowC(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain, split: nil))
                if remain <= 0 { break }
            }
        } else {
            let pmt = annuityPaymentC(balanceC, ratePct, n)
            for k in 1...n {
                let interest = jsRound(remain * i)
                var principal = pmt - interest
                if k == n || principal >= remain { principal = remain }
                else if principal <= 0 { break }
                remain -= principal
                rows.append(RowC(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain, split: nil))
                if remain <= 0 { break }
            }
        }
        return finishC(rows, monthlyDecrease: monthlyDecrease)
    }

    static func planByPaymentC(_ balanceC: Double, _ ratePct: Double, _ paymentC: Double, maxPeriods: Int = 0) -> ScheduleC {
        var rows: [RowC] = []
        var remain = balanceC
        let i = rateOf(ratePct)
        let pmt = jsRound(paymentC.isFinite ? paymentC : 0)
        let limit = Swift.min(maxPeriods > 0 ? maxPeriods : ToolsLoanEngine.maxPeriods, ToolsLoanEngine.maxPeriods)
        var k = 0
        while remain > 0 && k < limit {
            k += 1
            let interest = jsRound(remain * i)
            var principal = Swift.min(pmt - interest, remain)
            if principal <= 0 { break }
            if k == limit { principal = remain }
            remain -= principal
            rows.append(RowC(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain, split: nil))
        }
        return finishC(rows, monthlyDecrease: 0)
    }

    static func planByPrincipalC(_ balanceC: Double, _ ratePct: Double, _ perPrincipalC: Double, maxPeriods: Int = 0) -> ScheduleC {
        var rows: [RowC] = []
        var remain = balanceC
        let i = rateOf(ratePct)
        let step = Swift.max(1, jsRound(perPrincipalC.isFinite ? perPrincipalC : 0))
        let limit = Swift.min(maxPeriods > 0 ? maxPeriods : ToolsLoanEngine.maxPeriods, ToolsLoanEngine.maxPeriods)
        var k = 0
        while remain > 0 && k < limit {
            k += 1
            let interest = jsRound(remain * i)
            let principal = k == limit ? remain : Swift.min(step, remain)
            remain -= principal
            rows.append(RowC(period: k, payment: principal + interest, principal: principal, interest: interest, balance: remain, split: nil))
        }
        return finishC(rows, monthlyDecrease: jsRound(step * i))
    }

    struct PartC {
        let key: String
        let amountC: Double
        let rate: Double
    }

    static func buildPartsC(_ input: ToolsLoanInput) -> [PartC] {
        var parts: [PartC] = []
        func push(_ key: String, _ amountYuan: Double, _ rate: Double) {
            let amount = toCents(amountYuan)
            if amount > 0 { parts.append(PartC(key: key, amountC: amount, rate: Swift.max(0, rate.isFinite ? rate : 0))) }
        }
        if input.type == LOAN_COMBINED {
            push("commercial", input.commercialAmount, input.commercialRate)
            push("fund", input.fundAmount, input.fundRate)
        } else if input.type == LOAN_FUND {
            push("fund", input.amount, input.rate)
        } else {
            push("commercial", input.amount, input.rate)
        }
        return parts
    }

    static func validateInput(_ input: ToolsLoanInput) -> String {
        if input.months < 1 || input.months > maxPeriods { return "BAD_PERIODS" }
        if buildPartsC(input).isEmpty { return "NO_AMOUNT" }
        return ""
    }

    struct CorePart {
        let key: String
        let amountC: Double
        let rate: Double
        let schedule: ScheduleC
        let perPrincipalC: Double
        let paymentC: Double
    }

    struct Core {
        let months: Int
        let method: String
        var paidPeriods: Int
        let parts: [CorePart]
        let merged: ScheduleC
    }

    static func mergePlansC(_ plans: [CorePart]) -> ScheduleC {
        let len = plans.map { $0.schedule.rows.count }.max() ?? 0
        var rows: [RowC] = []
        var monthlyDecrease: Double = 0
        for p in plans { monthlyDecrease += p.schedule.monthlyDecrease }
        for idx in 0..<len {
            var payment = 0.0, principal = 0.0, interest = 0.0, balance = 0.0
            var split: [String: Double] = [:]
            for p in plans {
                guard idx < p.schedule.rows.count else { continue }
                let r = p.schedule.rows[idx]
                payment += r.payment
                principal += r.principal
                interest += r.interest
                balance += r.balance
                split[p.key] = r.payment
            }
            rows.append(RowC(period: idx + 1, payment: payment, principal: principal, interest: interest, balance: balance, split: split))
        }
        return ScheduleC(rows: rows, monthlyDecrease: monthlyDecrease)
    }

    static func computeCoreC(_ input: ToolsLoanInput) -> Core {
        let months = input.months
        let method = input.method == REPAY_PRINCIPAL ? REPAY_PRINCIPAL : REPAY_INSTALLMENT
        let parts: [CorePart] = buildPartsC(input).map { p in
            let schedule = planByPeriodsC(p.amountC, p.rate, months, method)
            let perPrincipalC = method == REPAY_PRINCIPAL ? jsRound(p.amountC / Double(max(1, months))) : 0
            let paymentC = method == REPAY_PRINCIPAL ? 0 : annuityPaymentC(p.amountC, p.rate, months)
            return CorePart(key: p.key, amountC: p.amountC, rate: p.rate, schedule: schedule, perPrincipalC: perPrincipalC, paymentC: paymentC)
        }
        return Core(months: months, method: method, paidPeriods: 0, parts: parts, merged: mergePlansC(parts))
    }

    static func planRowsToYuan(_ rows: [RowC]) -> [ToolsLoanRow] {
        rows.map { r in
            ToolsLoanRow(
                period: r.period,
                payment: toYuan(r.payment),
                principal: toYuan(r.principal),
                interest: toYuan(r.interest),
                balance: toYuan(r.balance),
                splitCommercial: r.split?["commercial"].map { toYuan($0) },
                splitFund: r.split?["fund"].map { toYuan($0) }
            )
        }
    }

    static func summaryOfYuan(_ schedule: ScheduleC) -> ToolsLoanSummary {
        ToolsLoanSummary(
            months: schedule.periods,
            firstPayment: toYuan(schedule.firstPayment),
            lastPayment: toYuan(schedule.lastPayment),
            monthlyDecrease: toYuan(schedule.monthlyDecrease),
            totalPayment: toYuan(schedule.totalPayment),
            totalPrincipal: toYuan(schedule.totalPrincipal),
            totalInterest: toYuan(schedule.totalInterest),
            interestRatio: schedule.totalPrincipal > 0 ? schedule.totalInterest / schedule.totalPrincipal : 0,
            closed: schedule.closed
        )
    }

    // MARK: 试算

    static func calculateLoan(_ input: ToolsLoanInput) -> ToolsLoanResult {
        let error = validateInput(input)
        if !error.isEmpty {
            return ToolsLoanResult(valid: false, error: error, method: "", months: 0, parts: [], rows: [], summary: .zero)
        }
        let core = computeCoreC(input)
        let parts = core.parts.map { p in
            ToolsLoanPartSummary(
                key: p.key,
                amount: toYuan(p.amountC),
                rate: p.rate,
                months: p.schedule.periods,
                firstPayment: toYuan(p.schedule.firstPayment),
                lastPayment: toYuan(p.schedule.lastPayment),
                monthlyDecrease: toYuan(p.schedule.monthlyDecrease),
                totalPayment: toYuan(p.schedule.totalPayment),
                totalPrincipal: toYuan(p.schedule.totalPrincipal),
                totalInterest: toYuan(p.schedule.totalInterest)
            )
        }
        return ToolsLoanResult(
            valid: true,
            error: "",
            method: core.method,
            months: core.months,
            parts: parts,
            rows: planRowsToYuan(core.merged.rows),
            summary: summaryOfYuan(core.merged)
        )
    }

    // MARK: 提前还款

    struct PrepayPartC {
        let key: String
        let amountC: Double
        let rate: Double
        let schedule: ScheduleC
        let perPrincipalC: Double
        let paymentC: Double
        let paidInterestC: Double
        let paidPrincipalC: Double
        let remainingC: Double
        let remainingInterestC: Double
    }

    static func allocatePrepay(_ parts: [PrepayPartC], _ prepayC: Double, _ mode: String) -> [String: Double] {
        var alloc: [String: Double] = [:]
        for p in parts { alloc[p.key] = 0 }
        var left = prepayC
        if left <= 0 { return alloc }

        if mode == ALLOC_HIGH_RATE {
            let ordered = parts.enumerated().sorted { a, b in
                if a.element.rate != b.element.rate { return a.element.rate > b.element.rate }
                return a.offset < b.offset
            }
            for (_, p) in ordered {
                if left <= 0 { break }
                let take = Swift.min(left, p.remainingC)
                alloc[p.key] = take
                left -= take
            }
            return alloc
        }

        let total = parts.reduce(0) { $0 + $1.remainingC }
        if total <= 0 { return alloc }
        var assigned: Double = 0
        for (idx, p) in parts.enumerated() {
            var take = idx == parts.count - 1 ? prepayC - assigned : jsRound((prepayC * p.remainingC) / total)
            take = Swift.max(0, Swift.min(take, p.remainingC))
            alloc[p.key] = take
            assigned += take
        }
        var leftover = prepayC - assigned
        for p in parts {
            if leftover <= 0 { break }
            let room = p.remainingC - (alloc[p.key] ?? 0)
            let add = Swift.min(room, leftover)
            alloc[p.key] = (alloc[p.key] ?? 0) + add
            leftover -= add
        }
        return alloc
    }

    struct SimPart {
        let key: String
        let rate: Double
        let amountC: Double
        let cut: Double
        let balance: Double
        let schedule: ScheduleC
    }

    static func simulateStrategyC(_ core: Core, _ parts: [PrepayPartC], _ alloc: [String: Double], _ strategy: String) -> [SimPart] {
        let remainPeriods = core.months - core.paidPeriods
        return parts.map { p in
            let cut = alloc[p.key] ?? 0
            let balance = Swift.max(0, p.remainingC - cut)
            if balance <= 0 || remainPeriods <= 0 {
                return SimPart(key: p.key, rate: p.rate, amountC: p.amountC, cut: cut, balance: balance, schedule: emptyPlanC)
            }
            let schedule: ScheduleC
            if strategy == STRATEGY_SHORTEN {
                schedule = core.method == REPAY_PRINCIPAL
                    ? planByPrincipalC(balance, p.rate, p.perPrincipalC, maxPeriods: remainPeriods)
                    : planByPaymentC(balance, p.rate, p.paymentC, maxPeriods: remainPeriods)
            } else {
                schedule = planByPeriodsC(balance, p.rate, remainPeriods, core.method)
            }
            return SimPart(key: p.key, rate: p.rate, amountC: p.amountC, cut: cut, balance: balance, schedule: schedule)
        }
    }

    static func mergeSimParts(_ plans: [SimPart]) -> ScheduleC {
        let len = plans.map { $0.schedule.rows.count }.max() ?? 0
        var rows: [RowC] = []
        var monthlyDecrease: Double = 0
        for p in plans { monthlyDecrease += p.schedule.monthlyDecrease }
        for idx in 0..<len {
            var payment = 0.0, principal = 0.0, interest = 0.0, balance = 0.0
            var split: [String: Double] = [:]
            for p in plans {
                guard idx < p.schedule.rows.count else { continue }
                let r = p.schedule.rows[idx]
                payment += r.payment
                principal += r.principal
                interest += r.interest
                balance += r.balance
                split[p.key] = r.payment
            }
            rows.append(RowC(period: idx + 1, payment: payment, principal: principal, interest: interest, balance: balance, split: split))
        }
        return ScheduleC(rows: rows, monthlyDecrease: monthlyDecrease)
    }

    static func prepaymentComparison(_ input: ToolsLoanPrepayInput) -> ToolsLoanPrepayResult {
        let error = validateInput(input.loan)
        if !error.isEmpty { return .invalid(error) }
        var core = computeCoreC(input.loan)
        let paidPeriods = Swift.min(Swift.max(0, input.paidPeriods), core.months)
        core.paidPeriods = paidPeriods

        let parts: [PrepayPartC] = core.parts.map { p in
            let paidRows = Array(p.schedule.rows.prefix(paidPeriods))
            let paidInterestC = paidRows.reduce(0) { $0 + $1.interest }
            let paidPrincipalC = paidRows.reduce(0) { $0 + $1.principal }
            let remainingC = Swift.max(0, p.amountC - paidPrincipalC)
            let remainingInterestC = p.schedule.rows.dropFirst(paidPeriods).reduce(0) { $0 + $1.interest }
            return PrepayPartC(
                key: p.key, amountC: p.amountC, rate: p.rate, schedule: p.schedule,
                perPrincipalC: p.perPrincipalC, paymentC: p.paymentC,
                paidInterestC: paidInterestC, paidPrincipalC: paidPrincipalC,
                remainingC: remainingC, remainingInterestC: remainingInterestC
            )
        }

        let remainingC = parts.reduce(0) { $0 + $1.remainingC }
        let paidInterestC = parts.reduce(0) { $0 + $1.paidInterestC }
        let paidPrincipalC = parts.reduce(0) { $0 + $1.paidPrincipalC }
        let prepayRaw = Swift.max(0, toCents(input.prepayAmount))
        let prepayC = Swift.min(prepayRaw, remainingC)
        let alloc = allocatePrepay(parts, prepayC, input.alloc)

        let remainPeriods = core.months - paidPeriods
        let baseRows = Array(core.merged.rows.dropFirst(paidPeriods))
        let baseRemainingInterestC = baseRows.reduce(0) { $0 + $1.interest }
        let baseline = ToolsLoanBaseline(
            periods: remainPeriods,
            rows: planRowsToYuan(baseRows),
            nextPayment: baseRows.first.map { toYuan($0.payment) } ?? 0,
            lastPayment: baseRows.last.map { toYuan($0.payment) } ?? 0,
            monthlyDecrease: toYuan(core.merged.monthlyDecrease),
            remainingInterest: toYuan(baseRemainingInterestC),
            totalInterest: toYuan(core.merged.totalInterest)
        )

        func buildOption(_ strategy: String) -> ToolsLoanPrepayOption {
            let sim = simulateStrategyC(core, parts, alloc, strategy)
            let merged = mergeSimParts(sim)
            let remainingInterestC = merged.totalInterest
            let savedInterestC = Swift.max(0, baseRemainingInterestC - remainingInterestC)
            let optionParts = sim.map { pl -> ToolsLoanOptionPart in
                let before = parts.first(where: { $0.key == pl.key })
                let savedC = Swift.max(0, (before?.remainingInterestC ?? 0) - pl.schedule.totalInterest)
                return ToolsLoanOptionPart(
                    key: pl.key,
                    rate: pl.rate,
                    amount: toYuan(pl.amountC),
                    remaining: toYuan(before?.remainingC ?? 0),
                    prepayAmount: toYuan(pl.cut),
                    newBalance: toYuan(pl.balance),
                    periods: pl.schedule.periods,
                    firstPayment: toYuan(pl.schedule.firstPayment),
                    lastPayment: toYuan(pl.schedule.lastPayment),
                    monthlyDecrease: toYuan(pl.schedule.monthlyDecrease),
                    remainingInterest: toYuan(pl.schedule.totalInterest),
                    savedInterest: toYuan(savedC)
                )
            }
            return ToolsLoanPrepayOption(
                strategy: strategy,
                periods: merged.periods,
                savedPeriods: Swift.max(0, remainPeriods - merged.periods),
                firstPayment: toYuan(merged.firstPayment),
                lastPayment: toYuan(merged.lastPayment),
                monthlyDecrease: toYuan(merged.monthlyDecrease),
                monthlySaved: Swift.max(0, toYuan((baseRows.first?.payment ?? 0) - merged.firstPayment)),
                remainingInterest: toYuan(remainingInterestC),
                totalInterest: toYuan(paidInterestC + remainingInterestC),
                savedInterest: toYuan(savedInterestC),
                savedRatio: baseRemainingInterestC > 0 ? savedInterestC / baseRemainingInterestC : 0,
                rows: planRowsToYuan(merged.rows),
                parts: optionParts
            )
        }

        return ToolsLoanPrepayResult(
            valid: true,
            error: "",
            method: core.method,
            months: core.months,
            paidPeriods: paidPeriods,
            remainPeriods: remainPeriods,
            prepayZero: prepayC <= 0,
            paidPrincipal: toYuan(paidPrincipalC),
            paidInterest: toYuan(paidInterestC),
            remainingPrincipal: toYuan(remainingC),
            remainingInterest: toYuan(baseRemainingInterestC),
            prepayAmount: toYuan(prepayC),
            prepayCapped: prepayRaw > remainingC,
            alloc: Dictionary(uniqueKeysWithValues: parts.map { ($0.key, toYuan(alloc[$0.key] ?? 0)) }),
            baseline: baseline,
            shorten: buildOption(STRATEGY_SHORTEN),
            reduce: buildOption(STRATEGY_REDUCE)
        )
    }

    // MARK: 反推利率

    static func solveCashFlowRate(_ balanceC: Double, _ periods: Int, _ paymentC: Double, _ firstPaymentC: Double, _ firstDays: Double) -> Double {
        let n = Swift.max(1, periods)
        let c1 = firstPaymentC > 0 ? firstPaymentC : paymentC
        let t1 = normalizeDays(firstDays) / 30
        func npv(_ i: Double) -> Double {
            var v = -balanceC + c1 * pow(1 + i, -t1)
            if n >= 2 {
                for k in 2...n {
                    v += paymentC * pow(1 + i, -(t1 + Double(k) - 1))
                }
            }
            return v
        }
        if npv(0) <= 0 { return .nan }
        var lo = 0.0
        var hi = 0.01
        while npv(hi) > 0 && hi < maxSolveMonthlyRate {
            hi = Swift.min(maxSolveMonthlyRate, hi * 2)
        }
        if npv(hi) > 0 { return .nan }
        var k = 0
        while k < 200 && hi - lo > 1e-15 {
            let mid = (lo + hi) / 2
            if npv(mid) > 0 { lo = mid } else { hi = mid }
            k += 1
        }
        return (lo + hi) / 2
    }

    /// 反推利率后的明细:等价于 `runLedgerC` 无事件分支。
    static func solveScheduleRows(amountC: Double, months: Int, method: String, rate0: Double, firstDays: Double, firstPaymentC: Double) -> ScheduleC {
        var rows: [RowC] = []
        var remain = amountC
        let rate = rate0
        let planEnd = months
        var payment = method == REPAY_PRINCIPAL ? 0 : annuityPaymentC(amountC, rate0, months)
        var perPrincipal = method == REPAY_PRINCIPAL ? Swift.max(1, jsRound(amountC / Double(max(1, months)))) : 0
        _ = payment
        _ = perPrincipal
        for k in 1...max(1, planEnd) {
            if k > planEnd || remain <= 0 { break }
            let interest: Double
            if k == 1 {
                interest = firstPeriodInterestC(remain, rate, firstDays)
            } else {
                interest = jsRound(remain * rateOf(rate))
            }
            var pay: Double
            var principal: Double
            if method == REPAY_PRINCIPAL {
                principal = Swift.min(perPrincipal, remain)
                if k == 1 && firstPaymentC > 0 { principal = firstPaymentC - interest }
                pay = principal + interest
            } else if k == 1 {
                pay = firstPaymentC > 0 ? firstPaymentC : payment - jsRound(remain * rateOf(rate)) + interest
                principal = pay - interest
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
            rows.append(RowC(period: k, payment: pay, principal: principal, interest: interest, balance: remain, split: nil))
        }
        return ScheduleC(rows: rows, monthlyDecrease: 0)
    }

    static func solveRate(_ input: ToolsLoanSolveInput) -> ToolsLoanSolveResult {
        let months = input.months
        let method = input.method == REPAY_PRINCIPAL ? REPAY_PRINCIPAL : REPAY_INSTALLMENT
        let amountC = toCents(input.amount)
        let paymentC = toCents(input.payment)
        let firstDaysRaw = input.firstDays.isFinite ? input.firstDays : 0
        let firstDays = normalizeDays(firstDaysRaw)
        let firstPaymentC = toCents(input.firstPayment)

        if months < 1 || months > maxPeriods { return .invalid("BAD_PERIODS", method: method) }
        if amountC <= 0 { return .invalid("NO_AMOUNT", method: method) }
        if paymentC <= 0 { return .invalid("NO_PAYMENT", method: method) }
        if paymentC <= amountC / Double(months) { return .invalid("PAYMENT_TOO_LOW", method: method) }
        if firstDaysRaw != 0 && !(firstDays >= 1 && firstDays <= maxFirstDays) {
            return .invalid("BAD_FIRST_DAYS", method: method)
        }

        let monthly: Double
        if method == REPAY_PRINCIPAL {
            monthly = (paymentC - amountC / Double(months)) / (amountC * (firstDays / 30))
        } else {
            monthly = solveCashFlowRate(amountC, months, paymentC, firstPaymentC, firstDays)
        }
        if !monthly.isFinite || monthly > maxSolveMonthlyRate {
            return .invalid("RATE_TOO_HIGH", method: method)
        }
        if firstPaymentC > 0 && firstPaymentC <= firstPeriodInterestC(amountC, monthly * 1200, firstDays) {
            return .invalid("FIRST_PAYMENT_TOO_LOW", method: method)
        }

        let annualPct = monthly * 1200
        let schedule = solveScheduleRows(amountC: amountC, months: months, method: method, rate0: annualPct, firstDays: firstDays, firstPaymentC: firstPaymentC)
        return ToolsLoanSolveResult(
            valid: true,
            error: "",
            method: method,
            months: schedule.periods,
            monthlyRate: monthly * 100,
            annualRate: annualPct,
            effectiveRate: (pow(1 + monthly, 12) - 1) * 100,
            surfaceRate: (schedule.totalInterest / amountC / (Double(months) / 12)) * 100,
            checkPayment: toYuan(schedule.firstPayment),
            rows: planRowsToYuan(schedule.rows),
            summary: summaryOfYuan(schedule)
        )
    }
}
