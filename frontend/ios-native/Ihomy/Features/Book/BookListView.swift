import SwiftUI

struct BookRecordView: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let amount: Double?
    let category: String?
    let remark: String?
    let recordDate: String?
    let creatorName: String?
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
}

struct BookBudgetItem: Decodable, Identifiable {
    let id: Int64
    let category: String?
    let amount: Double?
    let spent: Double?
    let remaining: Double?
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

/// 记账:本月明细 / 账户 / 预算三个页签。
struct BookListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab = "records"
    @State private var monthOffset = 0
    @State private var records: [BookRecordView] = []
    @State private var stats: BookStats?
    @State private var accounts: [BookAccountItem] = []
    @State private var budget: BookBudgetResponse?
    @State private var loading = false
    @State private var errorText: String?

    @State private var showCreate = false
    @State private var editing: BookRecordView?
    @State private var pendingDelete: BookRecordView?
    @State private var showAccountEditor = false
    @State private var showBudgetEditor = false
    @State private var budgetEditing: BookBudgetItem?

    private let tabs = ["records", "accounts", "budget"]

    private var monthKey: String {
        let calendar = Calendar.current
        let base = calendar.date(byAdding: .month, value: monthOffset, to: Date()) ?? Date()
        return IhomyFormat.monthKey(base)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                tabPicker(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && records.isEmpty && accounts.isEmpty && budget == nil {
                    LoadingBlock()
                } else {
                    switch tab {
                    case "accounts":
                        accountsSection(palette: palette)
                    case "budget":
                        budgetSection(palette: palette)
                    default:
                        recordsSection(palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("记账")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                if tab == "records" {
                    Button { showCreate = true } label: { Image(systemName: "plus") }
                        .accessibilityLabel("记一笔")
                } else if tab == "accounts" {
                    Button { showAccountEditor = true } label: { Image(systemName: "plus") }
                        .accessibilityLabel("新增账户")
                } else {
                    Button { budgetEditing = nil; showBudgetEditor = true } label: { Image(systemName: "plus") }
                        .accessibilityLabel("新增预算")
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            BookEditorView(accounts: accounts, defaultDate: defaultRecordDate) { Task { await load() } }
        }
        .sheet(item: $editing) { record in
            BookEditorView(existing: record, accounts: accounts) { Task { await load() } }
        }
        .sheet(isPresented: $showAccountEditor) {
            BookAccountEditorView { Task { await load() } }
        }
        .sheet(isPresented: $showBudgetEditor) {
            BookBudgetEditorView { Task { await load() } }
        }
        .sheet(item: $budgetEditing) { item in
            BookBudgetEditorView(existing: item) { Task { await load() } }
        }
        .confirmationDialog("确认删除这笔记录？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { record in
            Button("删除", role: .destructive) { Task { await deleteRecord(record) } }
            Button("取消", role: .cancel) {}
        }
    }

    private var defaultRecordDate: String {
        let today = IhomyFormat.todayISO()
        return today.hasPrefix(monthKey) ? today : "\(monthKey)-01"
    }

    private func tabPicker(palette: ThemePalette) -> some View {
        Picker("页签", selection: $tab) {
            Text("明细").tag("records")
            Text("账户").tag("accounts")
            Text("预算").tag("budget")
        }
        .pickerStyle(.segmented)
    }

    // MARK: - 明细

    private func recordsSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 10) {
                Button {
                    monthOffset -= 1
                    Task { await load() }
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
                .accessibilityLabel("上个月")
                Spacer()
                Text(monthKey)
                    .font(.subheadline.weight(.semibold).monospacedDigit())
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    monthOffset += 1
                    Task { await load() }
                } label: {
                    Image(systemName: "chevron.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
                .accessibilityLabel("下个月")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

            if let stats {
                HStack(spacing: 10) {
                    StatTile(label: "收入", value: IhomyFormat.money(stats.income ?? 0), tint: palette.green)
                    StatTile(label: "支出", value: IhomyFormat.money(stats.expense ?? 0), tint: palette.danger)
                    StatTile(label: "结余", value: IhomyFormat.money(stats.balance ?? 0))
                }
                if let categories = stats.categoryStats, !categories.isEmpty {
                    CardBox(padding: 14) {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionTitle(title: "分类统计")
                            ForEach(categories.prefix(8)) { stat in
                                HStack {
                                    Text(stat.category ?? "未分类")
                                        .font(.footnote)
                                        .foregroundStyle(palette.text)
                                    Spacer()
                                    Text(IhomyFormat.money(stat.total ?? 0))
                                        .font(.footnote.monospacedDigit())
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                        }
                    }
                }
            }

            if records.isEmpty && errorText == nil {
                EmptyStateView(icon: "yensign.circle", title: "本月暂无记录", message: "点右上角「+」记一笔。")
            } else {
                ForEach(records) { record in
                    recordCard(record, palette: palette)
                }
            }
        }
    }

    private func recordCard(_ record: BookRecordView, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        TagChip(text: record.typeLabel, tint: tint(for: record.type))
                        Text(record.category?.isEmpty == false ? (record.category ?? "") : "未分类")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                    }
                    if let remark = record.remark, !remark.isEmpty {
                        Text(remark)
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                    }
                    Text(metaLine(record))
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 6) {
                    Text("\(record.type == "INCOME" ? "+" : (record.type == "TRANSFER" ? "" : "-"))\(IhomyFormat.money(record.amount ?? 0))")
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(record.type == "INCOME" ? palette.green : (record.type == "TRANSFER" ? palette.brand : palette.danger))
                    HStack(spacing: 12) {
                        Button {
                            editing = record
                        } label: {
                            Image(systemName: "square.and.pencil")
                                .font(.footnote)
                                .foregroundStyle(palette.brand)
                        }
                        .accessibilityLabel("编辑记录")
                        Button {
                            pendingDelete = record
                        } label: {
                            Image(systemName: "trash")
                                .font(.footnote)
                                .foregroundStyle(palette.danger)
                        }
                        .accessibilityLabel("删除记录")
                    }
                }
            }
        }
    }

    private func tint(for type: String?) -> Color {
        switch type {
        case "INCOME": return env.theme.palette.green
        case "TRANSFER": return env.theme.palette.brand
        default: return env.theme.palette.danger
        }
    }

    private func metaLine(_ record: BookRecordView) -> String {
        var parts: [String] = []
        if let date = record.recordDate, !date.isEmpty { parts.append(date) }
        if record.type == "TRANSFER" {
            let from = record.fromAccountName ?? "?"
            let to = record.toAccountName ?? "?"
            parts.append("\(from) → \(to)")
        } else if let account = record.accountName, !account.isEmpty {
            parts.append(account)
        }
        if let creator = record.creatorName, !creator.isEmpty { parts.append(creator) }
        return parts.joined(separator: " · ")
    }

    // MARK: - 账户

    private func accountsSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if accounts.isEmpty && errorText == nil {
                EmptyStateView(icon: "creditcard", title: "还没有账户", message: "点右上角「+」添加现金、银行卡或支付账户。")
            } else {
                ForEach(accounts) { account in
                    CardBox(padding: 14) {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(account.name)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                if let tail = account.cardTail, !tail.isEmpty {
                                    Text("尾号 \(tail)")
                                        .font(.caption)
                                        .foregroundStyle(palette.textTertiary)
                                }
                                Spacer()
                                Text(IhomyFormat.money(account.balance ?? 0))
                                    .font(.subheadline.weight(.semibold).monospacedDigit())
                                    .foregroundStyle(palette.text)
                            }
                            HStack(spacing: 12) {
                                Text("收入 \(IhomyFormat.money(account.income ?? 0))")
                                    .foregroundStyle(palette.green)
                                Text("支出 \(IhomyFormat.money(account.expense ?? 0))")
                                    .foregroundStyle(palette.danger)
                                Spacer()
                                Text(accountTypeLabel(account.accountType))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .font(.caption)
                        }
                    }
                }
            }
        }
    }

    private func accountTypeLabel(_ type: String?) -> String {
        switch type {
        case "CASH": return "现金"
        case "ALIPAY": return "支付宝"
        case "WECHAT": return "微信"
        case "CREDIT": return "信用卡"
        case "BANK": return "银行卡"
        case "OTHER": return "其它"
        default: return type ?? "银行卡"
        }
    }

    // MARK: - 预算

    private func budgetSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if let total = budget?.total {
                CardBox(padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        SectionTitle(title: "\(monthKey) 预算概览", trailing: budget?.overCount.map { "超支 \($0) 项" })
                        HStack(spacing: 10) {
                            StatTile(label: "预算", value: IhomyFormat.money(total.budget ?? 0))
                            StatTile(label: "已花", value: IhomyFormat.money(total.spent ?? 0), tint: total.over == true ? palette.danger : nil)
                            StatTile(label: "剩余", value: IhomyFormat.money(total.remaining ?? 0))
                        }
                    }
                }
            }
            if let items = budget?.items, items.isEmpty, errorText == nil {
                EmptyStateView(icon: "chart.pie", title: "还没有预算", message: "点右上角「+」为分类设置月度预算。")
            }
            ForEach(budget?.items ?? []) { item in
                CardBox(padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(item.category ?? "未分类")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Spacer()
                            Text("\(IhomyFormat.money(item.spent ?? 0)) / \(IhomyFormat.money(item.amount ?? 0))")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(item.over == true ? palette.danger : palette.textSecondary)
                            Button {
                                budgetEditing = item
                            } label: {
                                Image(systemName: "square.and.pencil")
                                    .font(.footnote)
                                    .foregroundStyle(palette.brand)
                            }
                            .accessibilityLabel("编辑预算")
                        }
                        ProgressView(value: min(max(item.ratio ?? 0, 0), 1))
                            .tint(item.over == true ? palette.danger : palette.brand)
                        Text(item.over == true ? "超支 \(IhomyFormat.money(item.excess ?? 0))" : "剩余 \(IhomyFormat.money(item.remaining ?? 0))")
                            .font(.caption2)
                            .foregroundStyle(item.over == true ? palette.danger : palette.textTertiary)
                    }
                }
            }
            if let unbudgeted = budget?.unbudgeted, unbudgeted > 0 {
                Text("未纳入预算的支出:\(IhomyFormat.money(unbudgeted))")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
            }
        }
    }

    // MARK: - 数据

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            switch tab {
            case "accounts":
                accounts = try await env.api.get("/book/accounts")
            case "budget":
                budget = try await env.api.get("/book/budget", query: [URLQueryItem(name: "month", value: monthKey)])
                if accounts.isEmpty {
                    accounts = (try? await env.api.get("/book/accounts")) ?? []
                }
            default:
                let response: BookListResponse = try await env.api.get("/book/list", query: [URLQueryItem(name: "month", value: monthKey)])
                records = response.records
                stats = response.stats
                accounts = (try? await env.api.get("/book/accounts")) ?? []
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteRecord(_ record: BookRecordView) async {
        do {
            try await env.api.deleteVoid("/book/\(record.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 记一笔编辑器

struct BookEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var existing: BookRecordView?
    let accounts: [BookAccountItem]
    var defaultDate: String = IhomyFormat.todayISO()
    var onSaved: () -> Void

    @State private var type = "EXPENSE"
    @State private var amountText = ""
    @State private var category = ""
    @State private var remark = ""
    @State private var recordDate = Date()
    @State private var accountId: Int64?
    @State private var fromAccountId: Int64?
    @State private var toAccountId: Int64?
    @State private var saving = false
    @State private var errorText: String?

    private let types = ["EXPENSE", "INCOME", "TRANSFER"]
    private let expenseCategories = ["餐饮", "买菜", "交通", "居住", "购物", "娱乐", "医疗", "教育", "人情", "其它"]
    private let incomeCategories = ["工资", "奖金", "理财", "兼职", "红包", "其它"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("类型与金额") {
                    Picker("类型", selection: $type) {
                        Text("支出").tag("EXPENSE")
                        Text("收入").tag("INCOME")
                        Text("转账").tag("TRANSFER")
                    }
                    .pickerStyle(.segmented)
                    TextField("金额", text: $amountText)
                        .keyboardType(.decimalPad)
                }
                .listRowBackground(palette.card)

                if type != "TRANSFER" {
                    Section("分类") {
                        TextField("分类", text: $category)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(type == "INCOME" ? incomeCategories : expenseCategories, id: \.self) { name in
                                    Button {
                                        category = name
                                    } label: {
                                        Text(name)
                                            .font(.caption)
                                            .foregroundStyle(category == name ? palette.brandText : palette.textSecondary)
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 5)
                                            .background(category == name ? palette.brand : palette.backgroundSecondary, in: Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    .listRowBackground(palette.card)
                }

                Section("账户") {
                    if type == "TRANSFER" {
                        Picker("转出账户", selection: $fromAccountId) {
                            Text("请选择").tag(Int64?.none)
                            ForEach(accounts) { account in
                                Text(account.name).tag(Optional(account.id))
                            }
                        }
                        Picker("转入账户", selection: $toAccountId) {
                            Text("请选择").tag(Int64?.none)
                            ForEach(accounts) { account in
                                Text(account.name).tag(Optional(account.id))
                            }
                        }
                    } else {
                        Picker("账户", selection: $accountId) {
                            Text("不指定").tag(Int64?.none)
                            ForEach(accounts) { account in
                                Text(account.name).tag(Optional(account.id))
                            }
                        }
                    }
                }
                .listRowBackground(palette.card)

                Section("其它") {
                    DatePicker("日期", selection: $recordDate, displayedComponents: .date)
                    TextField("备注", text: $remark)
                }
                .listRowBackground(palette.card)

                if let errorText {
                    Section {
                        Text(errorText)
                            .font(.footnote)
                            .foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "记一笔" : "编辑记录")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || (Double(amountText) ?? 0) <= 0)
                }
            }
            .onAppear {
                if let existing {
                    type = existing.type ?? "EXPENSE"
                    amountText = existing.amount.map { String(format: "%.2f", $0) } ?? ""
                    category = existing.category ?? ""
                    remark = existing.remark ?? ""
                    accountId = existing.accountId
                    fromAccountId = existing.fromAccountId
                    toAccountId = existing.toAccountId
                    if let date = existing.recordDate, let parsed = IhomyDate.date(date) {
                        recordDate = parsed
                    }
                } else if let parsed = IhomyDate.date(defaultDate) {
                    recordDate = parsed
                }
            }
        }
    }

    private func save() async {
        guard let amount = Double(amountText), amount > 0 else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let date = IhomyDate.string(recordDate)
        let request = BookRequest(
            type: type,
            amount: amount,
            category: type == "TRANSFER" ? nil : category.trimmingCharacters(in: .whitespacesAndNewlines),
            remark: remark.trimmingCharacters(in: .whitespacesAndNewlines),
            recordDate: date,
            accountId: type == "TRANSFER" ? nil : accountId,
            fromAccountId: type == "TRANSFER" ? fromAccountId : nil,
            toAccountId: type == "TRANSFER" ? toAccountId : nil
        )
        do {
            if let existing {
                try await env.api.putVoid("/book/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/book", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct BookAccountEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var onSaved: () -> Void

    @State private var name = ""
    @State private var accountType = "BANK"
    @State private var institution = ""
    @State private var cardTail = ""
    @State private var initialBalanceText = "0"
    @State private var note = ""
    @State private var saving = false
    @State private var errorText: String?

    private let types = ["BANK", "CASH", "ALIPAY", "WECHAT", "CREDIT", "OTHER"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("账户") {
                    TextField("名称", text: $name)
                    Picker("类型", selection: $accountType) {
                        ForEach(types, id: \.self) { type in
                            Text(typeLabel(type)).tag(type)
                        }
                    }
                    TextField("机构(如 招商银行)", text: $institution)
                    TextField("卡号尾号", text: $cardTail)
                    TextField("初始余额", text: $initialBalanceText)
                        .keyboardType(.numbersAndPunctuation)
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
            .navigationTitle("新增账户")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }

    private func typeLabel(_ type: String) -> String {
        switch type {
        case "CASH": return "现金"
        case "ALIPAY": return "支付宝"
        case "WECHAT": return "微信"
        case "CREDIT": return "信用卡"
        case "OTHER": return "其它"
        default: return "银行卡"
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = BookAccountRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            accountType: accountType,
            institution: institution.trimmingCharacters(in: .whitespacesAndNewlines),
            cardTail: cardTail.trimmingCharacters(in: .whitespacesAndNewlines),
            initialBalance: Double(initialBalanceText) ?? 0,
            note: note.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        do {
            try await env.api.postVoid("/book/accounts", body: request)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct BookBudgetEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var existing: BookBudgetItem?
    var onSaved: () -> Void

    @State private var category = ""
    @State private var amountText = ""
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("月度预算") {
                    TextField("分类", text: $category)
                        .disabled(existing != nil)
                    TextField("预算金额", text: $amountText)
                        .keyboardType(.decimalPad)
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
            .navigationTitle(existing == nil ? "新增预算" : "编辑预算")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || (Double(amountText) ?? 0) <= 0 || category.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                if let existing {
                    category = existing.category ?? ""
                    amountText = existing.amount.map { String(format: "%.2f", $0) } ?? ""
                }
            }
        }
    }

    private func save() async {
        guard let amount = Double(amountText), amount > 0 else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let request = BookBudgetRequest(category: category.trimmingCharacters(in: .whitespacesAndNewlines), amount: amount, note: nil)
        do {
            if let existing {
                try await env.api.putVoid("/book/budget/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/book/budget", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
