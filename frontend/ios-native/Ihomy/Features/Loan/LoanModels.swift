import Foundation

// MARK: - 贷款记录模型（与 Web /loan/list、/loan/{id} 返回契约对齐）

struct LoanEventItem: Decodable, Identifiable, Hashable {
    let id: Int64?
    let type: String?
    let effectivePeriod: Int?
    let rate: Double?
    let amount: Double?
    let strategy: String?
    let accountId: Int64?
    let accountName: String?
    let triggerDate: String?
    let note: String?
    let createdAt: String?

    var typeLabel: String {
        switch type {
        case "RATE_CHANGE": return "利率调整"
        case "PREPAY": return "提前还款"
        case "ACCOUNT_CHANGE": return "还款账户变更"
        default: return type ?? "事件"
        }
    }

    var detail: String {
        switch type {
        case "RATE_CHANGE":
            return "第 \(effectivePeriod ?? 0) 期后利率 \(String(format: "%.4f", rate ?? 0))%"
        case "PREPAY":
            let amountText = IhomyFormat.money(amount ?? 0)
            let strategyText = strategy == "REDUCE" ? "减少月供" : "缩短年限"
            return "第 \(effectivePeriod ?? 0) 期后提前还 \(amountText)，\(strategyText)"
        case "ACCOUNT_CHANGE":
            if let accountId {
                return "第 \(effectivePeriod ?? 0) 期后改从「\(accountName ?? "账户#\(accountId)")」扣款"
            }
            return "第 \(effectivePeriod ?? 0) 期后不再自动记账"
        default:
            return note ?? ""
        }
    }
}

struct LoanView: Decodable, Identifiable {
    let id: Int64
    let name: String
    let contractNo: String?
    let channel: String?
    let method: String?
    let amount: Double?
    let months: Int?
    let loanDate: String?
    let firstPayDate: String?
    let firstPayment: Double?
    let rate: Double?
    let accountId: Int64?
    let accountName: String?
    let groupName: String?
    let note: String?
    let createdBy: Int64?
    let createdByName: String?
    let createdAt: String?
    let updatedAt: String?
    let bookedPeriods: [Int]?
    let events: [LoanEventItem]?
    let ledger: LoanLedgerResult?
    let paidPeriods: Int?
    let asOf: String?

    var methodLabel: String {
        method == "EQUAL_PRINCIPAL" ? "等额本金" : "等额本息"
    }

    var channelLabel: String {
        switch channel {
        case "FUND": return "公积金贷款"
        case "OTHER": return "其他贷款"
        default: return "商业贷款"
        }
    }

    var eventsList: [LoanEventItem] { events ?? [] }
    var bookedSet: Set<Int> { Set(bookedPeriods ?? []) }
}

struct LoanEventRequest: Encodable {
    var id: Int64?
    var type: String?
    var effectivePeriod: Int?
    var triggerDate: String?
    var rate: Double?
    var amount: Double?
    var strategy: String?
    var accountId: Int64?
    var note: String?
}

struct LoanRequest: Encodable {
    var name: String?
    var contractNo: String?
    var channel: String?
    var method: String?
    var amount: Double?
    var months: Int?
    var loanDate: String?
    var firstPayDate: String?
    var firstPayment: Double?
    var rate: Double?
    var accountId: Int64?
    var groupName: String?
    var note: String?
    var events: [LoanEventRequest]?
}

struct LoanRepaySyncItem: Encodable {
    let loanId: Int64
    let period: Int
    let dueDate: String
    let amount: Double
    let principal: Double
    let interest: Double
    let accountId: Int64
}

struct LoanRepaySyncRequest: Encodable {
    let items: [LoanRepaySyncItem]
}

struct LoanRepaySyncResponse: Decodable {
    let created: Int?
    let moved: Int?
    let adjusted: Int?
}

extension APIError {
    var missingLoanEndpoint: Bool {
        switch self {
        case .http(404, _), .business(404, _): return true
        default: return false
        }
    }
}

extension APIClient {
    /// 新服务器仅接收对账请求。只有旧版列表或明确缺少接口时才提交旧版明细。
    func syncLoanRepays(loans: [LoanView]? = nil, today: String = IhomyFormat.todayISO()) async throws -> LoanRepaySyncResponse {
        if loans == nil || loans?.contains(where: { $0.ledger != nil }) == true {
            do {
                return try await post("/loan/repay/reconcile", body: [String: String]())
            } catch let error as APIError where error.missingLoanEndpoint {
                // 旧服务端没有此接口，沿用同一批已保存的贷款。
            }
        }
        let legacyLoans: [LoanView]
        if let loans {
            legacyLoans = loans
        } else {
            legacyLoans = try await get("/loan/list")
        }
        let items = LoanEngine.loanRepayItems(legacyLoans, today: today)
        var created = 0
        var moved = 0
        var adjusted = 0
        for start in stride(from: 0, to: items.count, by: 200) {
            let chunk = Array(items[start..<min(start + 200, items.count)])
            let result: LoanRepaySyncResponse = try await post(
                "/loan/repay/sync", body: LoanRepaySyncRequest(items: chunk)
            )
            created += result.created ?? 0
            moved += result.moved ?? 0
            adjusted += result.adjusted ?? 0
        }
        return LoanRepaySyncResponse(created: created, moved: moved, adjusted: adjusted)
    }
}

struct LoanAccountOption: Decodable, Identifiable {
    let id: Int64
    let name: String
    let balance: Double?
}

// MARK: - 记录页视图模型

/// 单笔贷款的流水 + 进度视图。
struct LoanCardView: Identifiable {
    let loan: LoanView
    let ledger: LoanLedgerResult
    let snapshot: LoanSnapshot
    let paidPeriods: Int
    var id: Int64 { loan.id }
    var valid: Bool { ledger.valid }
}

/// 同名 groupName 且 ≥2 笔时的合计视图。
struct LoanGroupView: Identifiable {
    let name: String
    let members: [LoanCardView]
    let ledger: LoanLedgerResult
    let snapshot: LoanSnapshot
    let paidPeriods: Int
    let delta: LoanLedgerDelta
    let baselineInterest: Double
    let events: [LoanGroupEvent]
    var id: String { "g:\(name)" }
    var amount: Double { members.reduce(0) { $0 + ($1.loan.amount ?? 0) } }
    var months: Int { members.map { $0.loan.months ?? 0 }.max() ?? 0 }
    var firstPayDate: String? {
        members.compactMap { $0.loan.firstPayDate }.filter { !$0.isEmpty }.sorted().first
    }
}

struct LoanGroupEvent: Identifiable {
    let id: String
    let loanId: Int64
    let loanName: String
    let event: LoanEventItem
    var effectivePeriod: Int { event.effectivePeriod ?? 0 }
}

/// 列表行：组表头在上（成员缩进随其后），独立贷款保持原有顺序。
enum LoanListRow: Identifiable {
    case group(LoanGroupView)
    case loan(LoanCardView, child: Bool)

    var id: String {
        switch self {
        case .group(let view): return "g:\(view.name)"
        case .loan(let view, _): return "l:\(view.loan.id)"
        }
    }
}

/// 当前选中的详情视图（组或单笔）。
enum LoanDetailSelection {
    case group(LoanGroupView)
    case loan(LoanCardView)

    var selectionKey: String {
        switch self {
        case .group(let view): return view.id
        case .loan(let view): return String(view.loan.id)
        }
    }
}

enum LoanRecordBuilder {
    static func cardViews(_ loans: [LoanView], today: String = IhomyFormat.todayISO()) -> [LoanCardView] {
        loans.map { loan in
            let ledger = loan.ledger ?? LoanEngine.loanLedger(LoanEngine.loanEngineInput(loan))
            let paid = loan.paidPeriods ?? LoanEngine.periodsPaid(firstPayDate: loan.firstPayDate, today: today)
            let snapshot = ledger.snapshot(paidPeriods: paid)
            return LoanCardView(loan: loan, ledger: ledger, snapshot: snapshot, paidPeriods: paid)
        }
    }

    static func groupViews(_ cards: [LoanCardView]) -> [LoanGroupView] {
        var byName: [String: [LoanCardView]] = [:]
        var order: [String] = []
        for card in cards {
            let key = (card.loan.groupName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !key.isEmpty else { continue }
            if byName[key] == nil {
                byName[key] = []
                order.append(key)
            }
            byName[key]?.append(card)
        }
        var groups: [LoanGroupView] = []
        for name in order {
            guard let members = byName[name], members.count >= 2 else { continue }
            guard let merged = LoanEngine.mergeLedgers(members.map { $0.ledger }) else { continue }
            let paid = members.map { $0.paidPeriods }.max() ?? 0
            let snapshot = merged.snapshot(paidPeriods: paid)
            let delta = LoanEngine.sumDelta(members.map { $0.ledger })
            let baseline = members.reduce(0.0) { $0 + ($1.ledger.baseline?.totalInterest ?? 0) }
            var events: [LoanGroupEvent] = []
            for member in members {
                for (index, event) in member.loan.eventsList.enumerated() {
                    events.append(LoanGroupEvent(
                        id: "\(member.loan.id)-\(event.id ?? Int64(index))-\(event.type ?? "")",
                        loanId: member.loan.id,
                        loanName: member.loan.name,
                        event: event
                    ))
                }
            }
            events.sort { $0.effectivePeriod < $1.effectivePeriod }
            groups.append(LoanGroupView(
                name: name,
                members: members,
                ledger: merged,
                snapshot: snapshot,
                paidPeriods: paid,
                delta: delta,
                baselineInterest: baseline,
                events: events
            ))
        }
        return groups
    }

    static func listRows(cards: [LoanCardView], groups: [LoanGroupView]) -> [LoanListRow] {
        var rows: [LoanListRow] = []
        var grouped = Set<Int64>()
        for group in groups {
            rows.append(.group(group))
            for member in group.members {
                rows.append(.loan(member, child: true))
                grouped.insert(member.loan.id)
            }
        }
        for card in cards where !grouped.contains(card.loan.id) {
            rows.append(.loan(card, child: false))
        }
        return rows
    }

    static func selection(selectedKey: String, cards: [LoanCardView], groups: [LoanGroupView]) -> LoanDetailSelection? {
        if selectedKey.hasPrefix("g:") {
            guard let group = groups.first(where: { $0.id == selectedKey }) else { return nil }
            return .group(group)
        }
        guard let id = Int64(selectedKey), let card = cards.first(where: { $0.loan.id == id }) else { return nil }
        return .loan(card)
    }

    static func loanPayload(_ loan: LoanView, events: [LoanEventItem]) -> LoanRequest {
        LoanRequest(
            name: loan.name,
            contractNo: loan.contractNo?.isEmpty == false ? loan.contractNo : nil,
            channel: loan.channel,
            method: loan.method,
            amount: loan.amount,
            months: loan.months,
            loanDate: loan.loanDate?.isEmpty == false ? loan.loanDate : nil,
            firstPayDate: loan.firstPayDate?.isEmpty == false ? loan.firstPayDate : nil,
            firstPayment: loan.firstPayment,
            rate: loan.rate,
            accountId: loan.accountId,
            groupName: loan.groupName?.isEmpty == false ? loan.groupName : nil,
            note: loan.note?.isEmpty == false ? loan.note : nil,
            events: events.map { event in
                LoanEventRequest(
                    id: event.id,
                    type: event.type,
                    effectivePeriod: event.effectivePeriod,
                    triggerDate: event.triggerDate?.isEmpty == false ? event.triggerDate : nil,
                    rate: event.rate,
                    amount: event.amount,
                    strategy: event.strategy,
                    accountId: event.accountId,
                    note: event.note?.isEmpty == false ? event.note : nil
                )
            }
        )
    }

    static func firstListKey(rows: [LoanListRow]) -> String {
        guard let row = rows.first else { return "" }
        switch row {
        case .group(let view): return view.id
        case .loan(let view, _): return String(view.loan.id)
        }
    }
}
