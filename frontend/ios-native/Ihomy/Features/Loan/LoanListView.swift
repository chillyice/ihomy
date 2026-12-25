import SwiftUI

struct LoanEventItem: Decodable, Identifiable {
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

    var typeLabel: String {
        switch type {
        case "RATE_CHANGE": return "利率调整"
        case "PREPAY": return "提前还款"
        case "ACCOUNT_CHANGE": return "换还款账户"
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
            return "第 \(effectivePeriod ?? 0) 期后提前还 \(amountText),\(strategyText)"
        case "ACCOUNT_CHANGE":
            return "第 \(effectivePeriod ?? 0) 期后改从「\(accountName ?? "新账户")」扣款"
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
    let createdByName: String?
    let bookedPeriods: [Int]?
    let events: [LoanEventItem]?

    var methodLabel: String {
        method == "EQUAL_PRINCIPAL" ? "等额本金" : "等额本息"
    }

    var channelLabel: String {
        switch channel {
        case "FUND": return "公积金"
        case "COMMERCIAL": return "商贷"
        default: return "其它"
        }
    }
}

struct LoanEventRequest: Encodable {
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

/// 还款计划一行(客户端测算,按当前利率与利率调整事件)。
struct LoanScheduleRow: Identifiable {
    let period: Int
    let payment: Double
    let principal: Double
    let interest: Double
    let remaining: Double
    var id: Int { period }
}

enum LoanCalculator {
    static func schedule(amount: Double, annualRate: Double, months: Int, method: String, events: [LoanEventItem]) -> [LoanScheduleRow] {
        guard amount > 0, months > 0 else { return [] }
        var rateChanges: [Int: Double] = [:]
        for event in events where event.type == "RATE_CHANGE" {
            if let period = event.effectivePeriod, let rate = event.rate {
                rateChanges[period] = rate
            }
        }
        var rows: [LoanScheduleRow] = []
        var remaining = amount
        var rate = annualRate
        let monthlyFactor = { (r: Double) -> Double in r / 100.0 / 12.0 }
        // 等额本息:初始月供;遇利率调整时按剩余本金与剩余期数重算
        var payment: Double = {
            let r = monthlyFactor(rate)
            if r == 0 { return amount / Double(months) }
            let factor = pow(1 + r, Double(months))
            return amount * r * factor / (factor - 1)
        }()
        let principalFixed = amount / Double(months)
        for period in 1...months {
            if let newRate = rateChanges[period - 1] {
                rate = newRate
                let leftMonths = months - period + 1
                if method != "EQUAL_PRINCIPAL" {
                    let r = monthlyFactor(rate)
                    if r == 0 {
                        payment = remaining / Double(leftMonths)
                    } else {
                        let factor = pow(1 + r, Double(leftMonths))
                        payment = remaining * r * factor / (factor - 1)
                    }
                }
            }
            let r = monthlyFactor(rate)
            let interest = remaining * r
            let principal: Double
            let pay: Double
            if method == "EQUAL_PRINCIPAL" {
                principal = min(principalFixed, remaining)
                pay = principal + interest
            } else {
                if period == months {
                    principal = remaining
                    pay = principal + interest
                } else {
                    pay = payment
                    principal = max(pay - interest, 0)
                }
            }
            remaining = max(remaining - principal, 0)
            rows.append(LoanScheduleRow(period: period, payment: pay, principal: principal, interest: interest, remaining: remaining))
        }
        return rows
    }
}

struct LoanListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var loans: [LoanView] = []
    @State private var accounts: [BookAccountItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var editing: LoanView?
    @State private var pendingDelete: LoanView?
    @State private var expandedId: Int64?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && loans.isEmpty {
                    LoadingBlock()
                } else if loans.isEmpty && errorText == nil {
                    EmptyStateView(icon: "banknote", title: "还没有贷款记录", message: "点右上角「+」录入房贷、车贷等,自动测算月供。")
                } else {
                    ForEach(loans) { loan in
                        card(loan, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("贷款")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCreate = true } label: { Image(systemName: "plus") }
                    .accessibilityLabel("新增贷款")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            LoanEditorView(accounts: accounts) { Task { await load() } }
        }
        .sheet(item: $editing) { loan in
            LoanEditorView(existing: loan, accounts: accounts) { Task { await load() } }
        }
        .confirmationDialog("确认删除这笔贷款？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { loan in
            Button("删除", role: .destructive) { Task { await delete(loan) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func card(_ loan: LoanView, palette: ThemePalette) -> some View {
        let expanded = expandedId == loan.id
        let rows = expanded ? LoanCalculator.schedule(
            amount: loan.amount ?? 0,
            annualRate: loan.rate ?? 0,
            months: loan.months ?? 0,
            method: loan.method ?? "EQUAL_INSTALLMENT",
            events: loan.events ?? []
        ) : []
        let booked = Set(loan.bookedPeriods ?? [])
        return CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(loan.name)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        Text("\(loan.channelLabel) · \(loan.methodLabel) · \(loan.months ?? 0) 期")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 4)
                    Text(IhomyFormat.money(loan.amount ?? 0))
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(palette.text)
                }
                HStack(spacing: 12) {
                    Text("年利率 \(String(format: "%.4f", loan.rate ?? 0))%")
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    if let first = loan.firstPayment, first > 0 {
                        Text("首期 \(IhomyFormat.money(first))")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    if !booked.isEmpty {
                        TagChip(text: "已还 \(booked.count) 期", tint: palette.green)
                    }
                    Spacer(minLength: 0)
                }
                if let date = loan.firstPayDate, !date.isEmpty {
                    Text("首次还款:\(date)")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                if let events = loan.events, !events.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(Array(events.enumerated()), id: \.offset) { _, event in
                            HStack(spacing: 6) {
                                TagChip(text: event.typeLabel, tint: palette.leaf)
                                Text(event.detail)
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                            }
                        }
                    }
                }
                HStack(spacing: 14) {
                    Button(expanded ? "收起还款计划" : "查看还款计划") {
                        expandedId = expanded ? nil : loan.id
                    }
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.brand)
                    Spacer()
                    Button {
                        editing = loan
                    } label: {
                        Image(systemName: "square.and.pencil")
                            .foregroundStyle(palette.brand)
                    }
                    .accessibilityLabel("编辑贷款")
                    Button {
                        pendingDelete = loan
                    } label: {
                        Image(systemName: "trash")
                            .foregroundStyle(palette.danger)
                    }
                    .accessibilityLabel("删除贷款")
                }
                if expanded {
                    let totalInterest = rows.reduce(0) { $0 + $1.interest }
                    Text("预计总利息 \(IhomyFormat.money(totalInterest))")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.textSecondary)
                    VStack(spacing: 4) {
                        HStack {
                            Text("期数").frame(width: 36, alignment: .leading)
                            Text("月供").frame(maxWidth: .infinity, alignment: .trailing)
                            Text("本金").frame(maxWidth: .infinity, alignment: .trailing)
                            Text("利息").frame(maxWidth: .infinity, alignment: .trailing)
                            Text("剩余").frame(maxWidth: .infinity, alignment: .trailing)
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(palette.textTertiary)
                        ForEach(rows) { row in
                            HStack {
                                Text("\(row.period)\(booked.contains(row.period) ? "✓" : "")")
                                    .frame(width: 36, alignment: .leading)
                                Text(IhomyFormat.money(row.payment))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                Text(IhomyFormat.money(row.principal))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                Text(IhomyFormat.money(row.interest))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                Text(IhomyFormat.money(row.remaining))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                            }
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(booked.contains(row.period) ? palette.green : palette.textSecondary)
                        }
                    }
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            loans = try await env.api.get("/loan/list")
            accounts = (try? await env.api.get("/book/accounts")) ?? []
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ loan: LoanView) async {
        do {
            try await env.api.deleteVoid("/loan/\(loan.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct LoanEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var existing: LoanView?
    let accounts: [BookAccountItem]
    var onSaved: () -> Void

    @State private var name = ""
    @State private var channel = "COMMERCIAL"
    @State private var method = "EQUAL_INSTALLMENT"
    @State private var amountText = ""
    @State private var monthsText = "360"
    @State private var loanDate = Date()
    @State private var firstPayDate = Date()
    @State private var firstPaymentText = ""
    @State private var rateText = ""
    @State private var accountId: Int64?
    @State private var contractNo = ""
    @State private var groupName = ""
    @State private var note = ""
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("贷款信息") {
                    TextField("名称", text: $name)
                    Picker("渠道", selection: $channel) {
                        Text("商贷").tag("COMMERCIAL")
                        Text("公积金").tag("FUND")
                        Text("其它").tag("OTHER")
                    }
                    Picker("还款方式", selection: $method) {
                        Text("等额本息").tag("EQUAL_INSTALLMENT")
                        Text("等额本金").tag("EQUAL_PRINCIPAL")
                    }
                    TextField("贷款总额", text: $amountText)
                        .keyboardType(.decimalPad)
                    TextField("期数(月)", text: $monthsText)
                        .keyboardType(.numberPad)
                    TextField("年利率(%)", text: $rateText)
                        .keyboardType(.decimalPad)
                    TextField("首期月供(可选,留空自动测算)", text: $firstPaymentText)
                        .keyboardType(.decimalPad)
                }
                .listRowBackground(palette.card)

                Section("日期与账户") {
                    DatePicker("放款日期", selection: $loanDate, displayedComponents: .date)
                    DatePicker("首次还款日", selection: $firstPayDate, displayedComponents: .date)
                    Picker("还款账户", selection: $accountId) {
                        Text("不自动记账").tag(Int64?.none)
                        ForEach(accounts) { account in
                            Text(account.name).tag(Optional(account.id))
                        }
                    }
                }
                .listRowBackground(palette.card)

                Section("其它") {
                    TextField("合同编号", text: $contractNo)
                    TextField("组合贷组名(可选)", text: $groupName)
                    TextField("备注", text: $note)
                }
                .listRowBackground(palette.card)

                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新增贷款" : "编辑贷款")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || (Double(amountText) ?? 0) <= 0 || (Int(monthsText) ?? 0) <= 0)
                }
            }
            .onAppear {
                guard let existing else { return }
                name = existing.name
                channel = existing.channel ?? "COMMERCIAL"
                method = existing.method ?? "EQUAL_INSTALLMENT"
                amountText = existing.amount.map { String(format: "%.2f", $0) } ?? ""
                monthsText = "\(existing.months ?? 0)"
                rateText = existing.rate.map { String(format: "%.4f", $0) } ?? ""
                firstPaymentText = existing.firstPayment.map { String(format: "%.2f", $0) } ?? ""
                accountId = existing.accountId
                contractNo = existing.contractNo ?? ""
                groupName = existing.groupName ?? ""
                note = existing.note ?? ""
                if let date = existing.loanDate, let parsed = IhomyDate.date(date) { loanDate = parsed }
                if let date = existing.firstPayDate, let parsed = IhomyDate.date(date) { firstPayDate = parsed }
            }
        }
    }

    private func save() async {
        guard let amount = Double(amountText), let months = Int(monthsText), let rate = Double(rateText) else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let events = (existing?.events ?? []).map { event in
            LoanEventRequest(
                type: event.type,
                effectivePeriod: event.effectivePeriod,
                triggerDate: event.triggerDate,
                rate: event.rate,
                amount: event.amount,
                strategy: event.strategy,
                accountId: event.accountId,
                note: event.note
            )
        }
        let request = LoanRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            contractNo: contractNo.trimmingCharacters(in: .whitespacesAndNewlines),
            channel: channel,
            method: method,
            amount: amount,
            months: months,
            loanDate: IhomyDate.string(loanDate),
            firstPayDate: IhomyDate.string(firstPayDate),
            firstPayment: Double(firstPaymentText),
            rate: rate,
            accountId: accountId,
            groupName: groupName.trimmingCharacters(in: .whitespacesAndNewlines),
            note: note.trimmingCharacters(in: .whitespacesAndNewlines),
            events: events
        )
        do {
            if let existing {
                try await env.api.putVoid("/loan/\(existing.id)", body: request)
            } else {
                let _: Int64 = try await env.api.post("/loan", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
