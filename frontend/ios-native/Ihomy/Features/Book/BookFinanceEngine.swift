import Foundation

// MARK: - 理财接口模型

struct FinanceProduct: Decodable, Identifiable {
    let id: Int64
    let name: String
    let productType: String?
    let institution: String?
    let accountId: Int64?
    let accountName: String?
    let principal: Double?
    let annualRate: Double?
    let interestMode: String?
    let dayCount: Int?
    let termMonths: Int?
    let startDate: String?
    let endDate: String?
    let status: String?
    let redeemDate: String?
    let redeemAmount: Double?
    let actualInterest: Double?
    let interestBooked: Bool?
    let investBooked: Bool?
    let redeemBooked: Bool?
    let investRecordId: Int64?
    let redeemRecordId: Int64?
    let interestRecordId: Int64?
    let riskLevel: String?
    let note: String?
    let createdBy: Int64?
    let createdByName: String?
    let createdAt: String?
    let updatedAt: String?
}

struct FinanceRequest: Encodable {
    var name: String?
    var productType: String?
    var institution: String?
    var accountId: Int64?
    var principal: Double?
    var annualRate: Double?
    var interestMode: String?
    var dayCount: Int?
    var termMonths: Int?
    var startDate: String?
    var endDate: String?
    var status: String?
    var redeemDate: String?
    var redeemAmount: Double?
    var actualInterest: Double?
    var riskLevel: String?
    var note: String?
    var bookInvestTransfer: Bool?
    var bookRedeemTransfer: Bool?
    var bookInterest: Bool?
}

struct FinancePortfolioType: Identifiable {
    let type: String
    let principal: Double
    let ratio: Double
    var id: String { type }
}

struct FinancePortfolioSummary {
    let holdingPrincipal: Double
    let holdingCount: Int
    let accrued: Double
    let expected: Double
    let realized: Double
    let weightedRate: Double?
    let dueSoonCount: Int
    let byType: [FinancePortfolioType]
}

struct FinanceMaturityItem: Identifiable {
    let id: Int64
    let name: String
    let productType: String?
    let endDate: String
    let daysLeft: Int
    let principal: Double
    let overdue: Bool
}

/// 与 Web utils/finance.js 逐式对应的纯计算内核。
enum BookFinanceEngine {
    static let financeTypes = ["DEPOSIT", "LARGE_DEPOSIT", "BOND", "BANK_WMP", "FUND", "INSURANCE", "OTHER"]
    static let interestModes = ["BY_MONTH", "BY_DAY", "COMPOUND"]
    static let dayCounts = [365, 360]
    static let riskLevels = ["R1", "R2", "R3", "R4", "R5"]

    static func typeLabel(_ type: String?) -> String {
        switch type {
        case "DEPOSIT": return "定期存款"
        case "LARGE_DEPOSIT": return "大额存单"
        case "BOND": return "国债"
        case "BANK_WMP": return "银行理财"
        case "FUND": return "基金"
        case "INSURANCE": return "保险理财"
        case "OTHER": return "其他"
        default: return type ?? ""
        }
    }

    static func statusLabel(_ status: String?) -> String {
        switch status {
        case "HOLDING": return "持有中"
        case "MATURED": return "已到期·待赎回"
        case "REDEEMED": return "已赎回"
        case "CANCELLED": return "已作废"
        default: return status ?? ""
        }
    }

    static func modeLabel(_ mode: String?) -> String {
        switch mode {
        case "BY_MONTH": return "按月折算"
        case "BY_DAY": return "按日折算"
        case "COMPOUND": return "复利"
        default: return mode ?? ""
        }
    }

    static func today() -> String { IhomyFormat.todayISO() }

    // MARK: 日期计算（与 Web utils/date.js 一致）

    static func parseParts(_ raw: String?) -> (y: Int, m: Int, d: Int)? {
        guard let raw, !raw.isEmpty else { return nil }
        let prefix = String(raw.prefix(10))
        let parts = prefix.split(separator: "-")
        guard parts.count == 3, let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]),
              (1...12).contains(m), (1...31).contains(d) else { return nil }
        return (y, m, d)
    }

    static func daysBetween(_ from: String?, _ to: String?) -> Int {
        guard let a = parseParts(from), let b = parseParts(to) else { return 0 }
        let calendar = Calendar(identifier: .gregorian)
        var compsA = DateComponents()
        compsA.year = a.y; compsA.month = a.m; compsA.day = a.d
        var compsB = DateComponents()
        compsB.year = b.y; compsB.month = b.m; compsB.day = b.d
        let tz = TimeZone(secondsFromGMT: 0) ?? TimeZone.current
        var cal = calendar
        cal.timeZone = tz
        guard let da = cal.date(from: compsA), let db = cal.date(from: compsB) else { return 0 }
        return Int((db.timeIntervalSince(da) / 86400).rounded())
    }

    static func daysInMonth(_ year: Int, _ month: Int) -> Int {
        let calendar = Calendar(identifier: .gregorian)
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = 1
        var cal = calendar
        cal.timeZone = TimeZone(secondsFromGMT: 0) ?? TimeZone.current
        guard let first = cal.date(from: comps),
              let range = cal.range(of: .day, in: .month, for: first) else { return 30 }
        return range.count
    }

    static func addMonths(_ value: String?, _ months: Int) -> String? {
        guard let d = parseParts(value) else { return nil }
        let total = d.y * 12 + (d.m - 1) + months
        let y = Int(floor(Double(total) / 12.0))
        let m = (((total % 12) + 12) % 12) + 1
        let day = min(d.d, daysInMonth(y, m))
        return String(format: "%04d-%02d-%02d", y, m, day)
    }

    static func monthDiff(_ from: String?, _ to: String?) -> Int {
        guard let a = parseParts(from), let b = parseParts(to) else { return 0 }
        var months = (b.y - a.y) * 12 + (b.m - a.m)
        if b.d < a.d { months -= 1 }
        return max(0, months)
    }

    static func endDateOf(_ product: FinanceProduct) -> String? {
        if let end = product.endDate, !end.isEmpty { return String(end.prefix(10)) }
        guard let start = product.startDate, let months = product.termMonths, months > 0 else { return nil }
        return addMonths(start, months)
    }

    static func dayCountOf(_ product: FinanceProduct) -> Int {
        return product.dayCount == 360 ? 360 : 365
    }

    static func totalDays(_ product: FinanceProduct) -> Int? {
        guard let end = endDateOf(product) else { return nil }
        return max(0, daysBetween(product.startDate, end))
    }

    static func heldDays(_ product: FinanceProduct, today: String = today()) -> Int {
        guard let start = product.startDate, !start.isEmpty else { return 0 }
        guard let end = endDateOf(product) else {
            return max(0, daysBetween(start, today))
        }
        let total = max(0, daysBetween(start, end))
        let capped = today < end ? today : end
        let until = daysBetween(start, capped)
        return min(total, max(0, until))
    }

    static func progressPct(_ product: FinanceProduct, today: String = today()) -> Double {
        guard let end = endDateOf(product) else { return 0 }
        let total = max(0, daysBetween(product.startDate, end))
        if total <= 0 { return 100 }
        let pct = (Double(heldDays(product, today: today)) / Double(total)) * 100
        return min(100, max(0, pct))
    }

    static func remainingDays(_ product: FinanceProduct, today: String = today()) -> Int? {
        guard let end = endDateOf(product) else { return nil }
        return daysBetween(today, end)
    }

    static func expectedInterest(_ product: FinanceProduct) -> Double? {
        guard let principal = product.principal, principal > 0 else { return nil }
        guard let annualRate = product.annualRate else { return nil }
        let rate = annualRate / 100
        let mode = product.interestMode ?? "BY_MONTH"
        if mode == "BY_MONTH" {
            var months: Int
            if let term = product.termMonths {
                months = term
            } else {
                months = endDateOf(product).map { monthDiff(product.startDate, $0) } ?? 0
            }
            if months <= 0 { return BookLedgerUtil.round2(0) }
            return BookLedgerUtil.round2(principal * rate * (Double(months) / 12))
        }
        guard let total = totalDays(product) else { return nil }
        let base = Double(dayCountOf(product))
        if mode == "COMPOUND" {
            return BookLedgerUtil.round2(principal * (pow(1 + rate, Double(total) / base) - 1))
        }
        return BookLedgerUtil.round2(principal * rate * (Double(total) / base))
    }

    static func accruedInterest(_ product: FinanceProduct, today: String = today()) -> Double? {
        guard let principal = product.principal, principal > 0 else { return nil }
        guard let annualRate = product.annualRate else { return nil }
        let rate = annualRate / 100
        let mode = product.interestMode ?? "BY_MONTH"
        let held = heldDays(product, today: today)
        if mode == "BY_MONTH" {
            guard let total = totalDays(product), total != 0 else { return nil }
            guard let expected = expectedInterest(product) else { return nil }
            return BookLedgerUtil.round2(expected * Double(held) / Double(total))
        }
        let base = Double(dayCountOf(product))
        if mode == "COMPOUND" {
            return BookLedgerUtil.round2(principal * (pow(1 + rate, Double(held) / base) - 1))
        }
        return BookLedgerUtil.round2(principal * rate * Double(held) / base)
    }

    static func maturityAmount(_ product: FinanceProduct) -> Double? {
        guard let principal = product.principal, let expected = expectedInterest(product) else { return nil }
        return BookLedgerUtil.round2(principal + expected)
    }

    static func derivedStatus(_ product: FinanceProduct, today: String = today()) -> String {
        let raw = (product.status ?? "").uppercased()
        if raw == "REDEEMED" || raw == "CANCELLED" { return raw }
        if let end = endDateOf(product), end < today { return "MATURED" }
        return "HOLDING"
    }

    static func actualInterest(_ product: FinanceProduct) -> Double? {
        if let stored = product.actualInterest {
            return BookLedgerUtil.round2(stored)
        }
        guard let redeemed = product.redeemAmount, let principal = product.principal else { return nil }
        return BookLedgerUtil.round2(redeemed - principal)
    }

    static func actualRate(_ product: FinanceProduct) -> Double? {
        guard let interest = actualInterest(product), let principal = product.principal, principal > 0 else { return nil }
        return interest / principal
    }

    static func actualAnnualized(_ product: FinanceProduct) -> Double? {
        guard let rate = actualRate(product) else { return nil }
        let end = (product.redeemDate?.isEmpty == false) ? product.redeemDate : endDateOf(product)
        guard let start = product.startDate, let end else { return nil }
        let days = daysBetween(start, end)
        if days <= 0 { return nil }
        return BookLedgerUtil.round2(rate * Double(dayCountOf(product)) * 100 / Double(days))
    }

    static func weightedRate(_ products: [FinanceProduct], today: String = today()) -> Double? {
        var principal = 0.0
        var weighted = 0.0
        for product in products {
            let status = derivedStatus(product, today: today)
            if status != "HOLDING" && status != "MATURED" { continue }
            guard let amount = product.principal, amount > 0, let rate = product.annualRate else { continue }
            principal += amount
            weighted += amount * rate
        }
        if principal <= 0 { return nil }
        return BookLedgerUtil.round4(weighted / principal)
    }

    static func summarizePortfolio(_ products: [FinanceProduct], today: String = today()) -> FinancePortfolioSummary {
        var holdingPrincipal: Int64 = 0
        var accrued: Int64 = 0
        var expected: Int64 = 0
        var realized: Int64 = 0
        var holdingCount = 0
        var dueSoonCount = 0
        var byType: [String: Int64] = [:]
        var typeOrder: [String] = []

        for product in products {
            let status = derivedStatus(product, today: today)
            let principal = product.principal ?? 0
            if status == "REDEEMED" {
                realized += BookLedgerUtil.toCents(actualInterest(product))
                continue
            }
            if status != "HOLDING" && status != "MATURED" { continue }
            holdingCount += 1
            holdingPrincipal += BookLedgerUtil.toCents(principal)
            if let acc = accruedInterest(product, today: today) {
                accrued += BookLedgerUtil.toCents(acc)
            }
            if let exp = expectedInterest(product) {
                expected += BookLedgerUtil.toCents(exp)
            }
            if let left = remainingDays(product, today: today), left >= 0, left <= 30 {
                dueSoonCount += 1
            }
            let type = product.productType ?? "OTHER"
            if byType[type] == nil {
                byType[type] = 0
                typeOrder.append(type)
            }
            byType[type, default: 0] += BookLedgerUtil.toCents(principal)
        }

        let totalCents = holdingPrincipal
        let typeRows: [FinancePortfolioType] = typeOrder.compactMap { type in
            guard let cents = byType[type] else { return nil }
            let ratio = totalCents > 0 ? BookLedgerUtil.round4(Double(cents) / Double(totalCents)) : 0
            return FinancePortfolioType(type: type, principal: BookLedgerUtil.toYuan(cents), ratio: ratio)
        }.sorted { $0.principal > $1.principal }

        return FinancePortfolioSummary(
            holdingPrincipal: BookLedgerUtil.toYuan(holdingPrincipal),
            holdingCount: holdingCount,
            accrued: BookLedgerUtil.toYuan(accrued),
            expected: BookLedgerUtil.toYuan(expected),
            realized: BookLedgerUtil.toYuan(realized),
            weightedRate: weightedRate(products, today: today),
            dueSoonCount: dueSoonCount,
            byType: typeRows
        )
    }

    static func upcomingMaturities(_ products: [FinanceProduct], today: String = today(), windowDays: Int = 90) -> [FinanceMaturityItem] {
        let now = today
        var items: [FinanceMaturityItem] = []
        for product in products {
            guard let end = endDateOf(product), let left = remainingDays(product, today: now) else { continue }
            let status = derivedStatus(product, today: now)
            guard status == "HOLDING" || status == "MATURED", left >= 0, left <= windowDays else { continue }
            items.append(FinanceMaturityItem(
                id: product.id,
                name: product.name,
                productType: product.productType,
                endDate: end,
                daysLeft: left,
                principal: product.principal ?? 0,
                overdue: end < now
            ))
        }
        return items.sorted { $0.endDate < $1.endDate }
    }
}
