import Foundation

// MARK: - 记账本接口模型（与 Web api/index.js、后端 Book* / Finance* 契约对齐）

struct BookRecordView: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let amount: Double?
    let category: String?
    let remark: String?
    let recordDate: String?
    let creatorName: String?
    let createdBy: Int64?
    let accountId: Int64?
    let fromAccountId: Int64?
    let toAccountId: Int64?
    let accountName: String?
    let fromAccountName: String?
    let toAccountName: String?

    var typeLabel: String {
        switch type {
        case "INCOME": return "收入"
        case "TRANSFER": return "转账"
        default: return "支出"
        }
    }
}

struct BookCategoryStat: Decodable, Identifiable {
    let category: String?
    let total: Double?
    var id: String { category ?? "-" }
}

struct BookStats: Decodable {
    let income: Double?
    let expense: Double?
    let balance: Double?
    let categoryStats: [BookCategoryStat]?
}

struct BookListResponse: Decodable {
    let records: [BookRecordView]
    let stats: BookStats?
}

struct BookAccountItem: Decodable, Identifiable {
    let id: Int64
    let name: String
    let accountType: String?
    let institution: String?
    let cardTail: String?
    let initialBalance: Double?
    let balance: Double?
    let income: Double?
    let expense: Double?
    let transferIn: Double?
    let transferOut: Double?
    let count: Int?
    let sortOrder: Int?
    let note: String?
    let createdBy: Int64?
    let createdByName: String?
}

struct BookBudgetItem: Decodable, Identifiable {
    let id: Int64
    let category: String?
    let amount: Double?
    let note: String?
    let spent: Double?
    let remaining: Double?
    let excess: Double?
    let ratio: Double?
    let over: Bool?
}

struct BookBudgetTotal: Decodable {
    let budget: Double?
    let spent: Double?
    let remaining: Double?
    let ratio: Double?
    let over: Bool?
}

struct BookBudgetResponse: Decodable {
    let items: [BookBudgetItem]
    let total: BookBudgetTotal?
    let overCount: Int?
    let unbudgeted: Double?
}

struct BookRequest: Encodable {
    var type: String?
    var amount: Double?
    var category: String?
    var remark: String?
    var recordDate: String?
    var accountId: Int64?
    var fromAccountId: Int64?
    var toAccountId: Int64?
    var editing = false

    private enum CodingKeys: String, CodingKey {
        case type, amount, category, remark, recordDate, accountId, fromAccountId, toAccountId
    }

    func encode(to encoder: Encoder) throws {
        var fields = encoder.container(keyedBy: CodingKeys.self)
        try fields.encodeIfPresent(type, forKey: .type)
        try fields.encodeIfPresent(amount, forKey: .amount)
        try fields.encodeIfPresent(category, forKey: .category)
        try fields.encodeIfPresent(remark, forKey: .remark)
        try fields.encodeIfPresent(recordDate, forKey: .recordDate)
        // PUT 省略账户字段会保留旧关联。改为不挂账户或转到账户外时必须传 null。
        if editing {
            try fields.encode(accountId, forKey: .accountId)
            try fields.encode(fromAccountId, forKey: .fromAccountId)
            try fields.encode(toAccountId, forKey: .toAccountId)
        } else {
            try fields.encodeIfPresent(accountId, forKey: .accountId)
            try fields.encodeIfPresent(fromAccountId, forKey: .fromAccountId)
            try fields.encodeIfPresent(toAccountId, forKey: .toAccountId)
        }
    }
}

/// 空值省略时服务端保留旧文本，编辑清空必须显式传空串。
func bookFormText(_ value: String, editing: Bool) -> String? {
    let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
    return editing || !text.isEmpty ? text : nil
}

struct BookAccountRequest: Encodable {
    var name: String?
    var accountType: String?
    var institution: String?
    var cardTail: String?
    var initialBalance: Double?
    var note: String?
}

struct BookBudgetRequest: Encodable {
    var category: String?
    var amount: Double?
    var note: String?
}

// MARK: - 总账

struct BookLedgerTotals: Decodable {
    let income: Double?
    let expense: Double?
    let balance: Double?
    let count: Int?
    let transferCount: Int?
    let transferAmount: Double?
    let firstDate: String?
    let lastDate: String?
}

struct BookLedgerYearRow: Decodable, Identifiable {
    let year: Int
    let income: Double?
    let expense: Double?
    let balance: Double?
    let count: Int?
    let opening: Double?
    let closing: Double?
    var id: Int { year }
}

struct BookLedgerMonthRow: Decodable, Identifiable {
    let month: String
    let income: Double?
    let expense: Double?
    let balance: Double?
    let count: Int?
    let opening: Double?
    let closing: Double?
    var id: String { month }
}

struct BookLedgerCategoryRow: Decodable, Identifiable {
    let category: String?
    let total: Double?
    let count: Int?
    let ratio: Double?
    var id: String { category ?? "-" }
}

struct BookLedgerMemberRow: Decodable, Identifiable {
    let userId: Int64?
    let income: Double?
    let expense: Double?
    let count: Int?
    let name: String?
    var id: String { "\(userId ?? 0)-\(name ?? "")" }
}

struct BookLedgerUnassigned: Decodable {
    let count: Int?
    let income: Double?
    let expense: Double?
}

struct BookLedgerResponse: Decodable {
    let scope: String?
    let years: [Int]?
    let totals: BookLedgerTotals?
    let opening: Double?
    let byYear: [BookLedgerYearRow]?
    let byMonth: [BookLedgerMonthRow]?
    let expenseByCategory: [BookLedgerCategoryRow]?
    let incomeByCategory: [BookLedgerCategoryRow]?
    let byMember: [BookLedgerMemberRow]?
    let unassigned: BookLedgerUnassigned?

    var yearRows: [BookLedgerYearRow] { byYear ?? [] }
    var monthRows: [BookLedgerMonthRow] { byMonth ?? [] }
    var yearList: [Int] { years ?? [] }
    var memberRows: [BookLedgerMemberRow] { byMember ?? [] }
    var expenseCategories: [BookLedgerCategoryRow] { expenseByCategory ?? [] }
    var incomeCategories: [BookLedgerCategoryRow] { incomeByCategory ?? [] }
}

struct BookLedgerFilledMonth: Identifiable {
    let month: String
    var income: Double
    var expense: Double
    var balance: Double
    var count: Int
    var opening: Double
    var closing: Double
    var id: String { month }
}

struct BookTrendRow: Identifiable {
    let key: String
    let label: String
    let income: Double
    let expense: Double
    var id: String { key }
}

// MARK: - 周期账目

struct BookRecurringItem: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let amount: Double?
    let category: String?
    let accountId: Int64?
    let accountName: String?
    let remark: String?
    let period: String?
    let startDate: String?
    let endDate: String?
    let enabled: Int?
    let nextDate: String?
    let lastGeneratedDate: String?
}

struct BookRecurringRequest: Encodable {
    var type: String?
    var amount: Double?
    var category: String?
    var accountId: Int64?
    var remark: String?
    var period: String?
    var startDate: String?
    var endDate: String?
    var enabled: Int?
    var editing = false

    private enum CodingKeys: String, CodingKey {
        case type, amount, category, accountId, remark, period, startDate, endDate, enabled
    }

    func encode(to encoder: Encoder) throws {
        var fields = encoder.container(keyedBy: CodingKeys.self)
        try fields.encodeIfPresent(type, forKey: .type)
        try fields.encodeIfPresent(amount, forKey: .amount)
        try fields.encodeIfPresent(category, forKey: .category)
        try fields.encodeIfPresent(remark, forKey: .remark)
        try fields.encodeIfPresent(period, forKey: .period)
        try fields.encodeIfPresent(startDate, forKey: .startDate)
        try fields.encodeIfPresent(enabled, forKey: .enabled)
        // 新建未选择时省略，编辑时明确告知后端取消账户或截止日期。
        if editing {
            try fields.encode(accountId, forKey: .accountId)
            try fields.encode(endDate, forKey: .endDate)
        } else {
            try fields.encodeIfPresent(accountId, forKey: .accountId)
            try fields.encodeIfPresent(endDate, forKey: .endDate)
        }
    }
}

struct BookRecurringCreateResponse: Decodable {
    let id: Int64?
    let generated: Int?
}

struct BookRecurringRunResponse: Decodable {
    let generated: Int?
}

struct BookRecurringUpdateResponse: Decodable {
    let generated: Int?
}

// MARK: - 账本权限

struct BookPermissionMember: Decodable, Identifiable {
    let userId: Int64
    let nickname: String?
    let username: String?
    let avatar: String?
    let roleCode: String?
    let level: String?
    let explicit: Bool?
    var id: Int64 { userId }
    var displayName: String {
        if let nickname, !nickname.isEmpty { return nickname }
        if let username, !username.isEmpty { return username }
        return "成员#\(userId)"
    }
}

struct BookPermissionOverview: Decodable {
    let level: String?
    let isOwner: Bool?
    let levels: [String]?
    let members: [BookPermissionMember]?
}

struct BookPermissionSetRequest: Encodable {
    let level: String
}

// MARK: - CSV 导入结果

struct BookImportErrorItem: Decodable, Identifiable {
    let line: Int?
    let message: String?
    var id: String { "\(line ?? 0)-\(message ?? "")" }
}

struct BookImportResult: Decodable {
    let success: Int?
    let failed: Int?
    let errors: [BookImportErrorItem]?
}

// MARK: - 账本档位

/// 账本读写档位（与 Web userStore.canReadBook / canWriteBook / canManageBook 同口径）。
struct BookAccess: Equatable {
    let level: String
    let isOwner: Bool
    let userId: Int64?

    var canRead: Bool { isOwner || ["READ", "WRITE", "MANAGE"].contains(level) }
    var canWrite: Bool { isOwner || ["WRITE", "MANAGE"].contains(level) }
    var canManage: Bool { isOwner || level == "MANAGE" }
}

// MARK: - 表单与分组辅助

struct BookEditorRequest: Identifiable {
    let id = UUID()
    let record: BookRecordView?
    var voice = false
    var draft: BookVoiceDraft?
}

struct BookAccountEditorRequest: Identifiable {
    let id = UUID()
    let account: BookAccountItem?
}

struct BookBudgetEditorRequest: Identifiable {
    let id = UUID()
    let item: BookBudgetItem?
}

struct BookRecordDayGroup: Identifiable {
    let date: String
    var income: Double
    var expense: Double
    var transferCount: Int
    var items: [BookRecordView]
    var id: String { date }
}

enum BookLedgerUtil {
    static let accountTypes = ["CASH", "BANK", "ALIPAY", "WECHAT", "CREDIT", "OTHER"]
    static let categories = ["餐饮", "交通", "购物", "家居", "水电燃气", "医疗", "教育", "娱乐", "工资", "红包", "其他"]
    static let unassignedId = "__UNASSIGNED__"
    static let recurringPeriods = ["DAILY", "WEEKLY", "MONTHLY", "YEARLY"]

    static func accountTypeLabel(_ type: String?) -> String {
        switch type {
        case "CASH": return "现金"
        case "BANK": return "银行卡"
        case "ALIPAY": return "支付宝"
        case "WECHAT": return "微信"
        case "CREDIT": return "信用卡"
        case "OTHER": return "其他"
        default: return type ?? ""
        }
    }

    static func periodLabel(_ period: String?) -> String {
        switch period {
        case "DAILY": return "每日"
        case "WEEKLY": return "每周"
        case "MONTHLY": return "每月"
        case "YEARLY": return "每年"
        default: return period ?? ""
        }
    }

    static func toCents(_ yuan: Double?) -> Int64 {
        guard let yuan, yuan.isFinite else { return 0 }
        let scaled = yuan * 100
        return Int64(scaled >= 0 ? (scaled + 0.5).rounded(.down) : (scaled - 0.5).rounded(.up))
    }

    static func toYuan(_ cents: Int64) -> Double {
        Double(cents) / 100
    }

    static func round2(_ value: Double) -> Double {
        guard value.isFinite else { return 0 }
        let abs = (Swift.abs(value) * 100).rounded() / 100
        return value < 0 ? -abs : abs
    }

    static func round4(_ value: Double) -> Double {
        guard value.isFinite else { return 0 }
        let abs = (Swift.abs(value) * 10000).rounded() / 10000
        return value < 0 ? -abs : abs
    }

    static func sumBalances(_ accounts: [BookAccountItem]) -> Double {
        let cents = accounts.reduce(Int64(0)) { $0 + toCents($1.balance) }
        return toYuan(cents)
    }

    static func netWorth(fundTotal: Double, investPrincipal: Double, loanRemaining: Double) -> Double {
        toYuan(toCents(fundTotal) + toCents(investPrincipal) - toCents(loanRemaining))
    }

    static func unassignedCount(_ records: [BookRecordView]) -> Int {
        records.filter { $0.accountId == nil && $0.fromAccountId == nil && $0.toAccountId == nil }.count
    }

    static func accountRecords(_ records: [BookRecordView], accountId: String?) -> [BookRecordView] {
        guard let accountId, !accountId.isEmpty else { return records }
        if accountId == unassignedId {
            return records.filter { $0.accountId == nil && $0.fromAccountId == nil && $0.toAccountId == nil }
        }
        guard let id = Int64(accountId) else { return records }
        return records.filter { record in
            if record.type == "TRANSFER" {
                return record.fromAccountId == id || record.toAccountId == id
            }
            return record.accountId == id
        }
    }

    static func groupRecordsByDate(_ records: [BookRecordView]) -> [BookRecordDayGroup] {
        var map: [String: BookRecordDayGroup] = [:]
        var order: [String] = []
        for record in records {
            let date = String((record.recordDate ?? "").prefix(10))
            if map[date] == nil {
                map[date] = BookRecordDayGroup(date: date, income: 0, expense: 0, transferCount: 0, items: [])
                order.append(date)
            }
            let type = (record.type ?? "").uppercased()
            let cents = toCents(record.amount)
            if type == "TRANSFER" {
                map[date]?.transferCount += 1
            } else if type == "INCOME" {
                map[date]?.income += toYuan(cents)
            } else {
                map[date]?.expense += toYuan(cents)
            }
            map[date]?.items.append(record)
        }
        return order.sorted(by: >).compactMap { map[$0] }
    }

    static func pctText(_ value: Double?) -> String {
        String(format: "%.1f%%", (value ?? 0) * 100)
    }

    static func pctWidth(_ value: Double?) -> Double {
        min(100, max(0, (value ?? 0) * 100))
    }

    static func fillMonths(byMonth: [BookLedgerMonthRow], year: Int) -> [BookLedgerFilledMonth] {
        let prefix = "\(year)-"
        let rows = byMonth.filter { $0.month.hasPrefix(prefix) }.sorted { $0.month < $1.month }
        var byKey: [String: BookLedgerMonthRow] = [:]
        for row in rows { byKey[row.month] = row }
        var rolling = rows.first.map { toCents($0.opening) } ?? 0
        var out: [BookLedgerFilledMonth] = []
        for monthIndex in 1...12 {
            let month = String(format: "%04d-%02d", year, monthIndex)
            let row = byKey[month]
            let income = toCents(row?.income)
            let expense = toCents(row?.expense)
            let opening = rolling
            let closing = opening + income - expense
            out.append(BookLedgerFilledMonth(
                month: month,
                income: toYuan(income),
                expense: toYuan(expense),
                balance: toYuan(income - expense),
                count: row?.count ?? 0,
                opening: toYuan(opening),
                closing: toYuan(closing)
            ))
            rolling = closing
        }
        return out
    }

    static func yoy(current: Double?, previous: Double?) -> Double? {
        guard let current, let previous, current.isFinite, previous.isFinite, previous != 0 else { return nil }
        return round4((current - previous) / previous)
    }

    static func ratio(part: Double?, total: Double?) -> Double {
        guard let part, let total, part.isFinite, total.isFinite, total != 0 else { return 0 }
        return round4(part / total)
    }

    static func yoyText(_ value: Double?) -> String {
        guard let value else { return "无基数" }
        return "\(value > 0 ? "+" : "")\(String(format: "%.1f", value * 100))%"
    }

    static func csvCell(_ value: String) -> String {
        if value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r") {
            return "\"\(value.replacingOccurrences(of: "\"", with: "\"\""))\""
        }
        return value
    }

    static func ledgerCsvRows(years: [BookLedgerYearRow], byMonth: [BookLedgerMonthRow], header: [String]) -> [[String]] {
        var out: [[String]] = [header.map(csvCell)]
        let money = { (value: Double?) in String(format: "%.2f", value ?? 0) }
        for year in years {
            out.append([
                csvCell("\(year.year) 年"),
                csvCell(money(year.income)),
                csvCell(money(year.expense)),
                csvCell(money(year.balance)),
                csvCell("\(year.count ?? 0)"),
                csvCell(money(year.opening)),
                csvCell(money(year.closing))
            ])
            for month in fillMonths(byMonth: byMonth, year: year.year) {
                out.append([
                    csvCell(month.month),
                    csvCell(money(month.income)),
                    csvCell(money(month.expense)),
                    csvCell(money(month.balance)),
                    csvCell("\(month.count)"),
                    csvCell(money(month.opening)),
                    csvCell(money(month.closing))
                ])
            }
        }
        return out
    }
}
