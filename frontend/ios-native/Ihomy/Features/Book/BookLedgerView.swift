import SwiftUI
import UIKit

// MARK: - 总账页签（对应 Web views/book/BookLedger.vue + BookTrendChart.vue）

private struct BookLedgerExportFile: Identifiable {
    let id = UUID()
    let url: URL
}

private struct BookLedgerScopeChip: Identifiable {
    let value: String
    let label: String
    var id: String { value }
}

private struct BookLedgerActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

struct BookLedgerView: View {
    @Environment(AppEnvironment.self) private var env
    let onPickMonth: (String) -> Void

    @State private var loading = false
    @State private var scope = "ALL"
    @State private var ledger: BookLedgerResponse?
    @State private var accounts: [BookAccountItem] = []
    @State private var expandedYear: Int?
    @State private var loadError: String?
    @State private var loadSequence = 0

    private struct LoanNetWorth: Decodable {
        let available: Bool
        let reason: String?
        let fund: Double?
        let invest: Double?
        let debt: Double?
        let net: Double?
    }

    private struct NetSnapshot {
        let fund: Double
        let invest: Double
        let debt: Double
        let net: Double
    }

    @State private var netSnapshot: NetSnapshot?
    @State private var netError: String?
    @State private var netSequence = 0

    @State private var exportItem: BookLedgerExportFile?
    @State private var exportError: String?

    private var totals: BookLedgerTotals? { ledger?.totals }
    private var hasRecords: Bool {
        (totals?.count ?? 0) > 0 || (totals?.transferCount ?? 0) > 0
    }
    private var unassigned: Int { ledger?.unassigned?.count ?? 0 }
    private var fundTotal: Double { BookLedgerUtil.sumBalances(accounts) }

    private var scopeChips: [BookLedgerScopeChip] {
        [BookLedgerScopeChip(value: "ALL", label: "全部")]
            + (ledger?.yearList ?? []).map { BookLedgerScopeChip(value: "\($0)", label: "\($0) 年") }
    }

    private var spanText: String {
        guard let first = totals?.firstDate, let last = totals?.lastDate, !first.isEmpty, !last.isEmpty else {
            return ""
        }
        return "跨度 \(first) ~ \(last)"
    }

    private var tableYears: [BookLedgerYearRow] {
        let rows = ledger?.yearRows ?? []
        if scope == "ALL" { return rows }
        guard let year = Int(scope) else { return rows }
        if let found = rows.first(where: { $0.year == year }) { return [found] }
        let opening = ledger?.opening ?? 0
        return [BookLedgerYearRow(
            year: year,
            income: 0,
            expense: 0,
            balance: 0,
            count: 0,
            opening: opening,
            closing: opening
        )]
    }

    private var monthsByYear: [Int: [BookLedgerFilledMonth]] {
        var map: [Int: [BookLedgerFilledMonth]] = [:]
        let base = ledger?.opening ?? 0
        for yearRow in tableYears {
            let filled = BookLedgerUtil.fillMonths(byMonth: ledger?.monthRows ?? [], year: yearRow.year)
            let empty = filled.allSatisfy { $0.income == 0 && $0.expense == 0 }
            if empty {
                map[yearRow.year] = filled.map { month in
                    var copy = month
                    copy.opening = base
                    copy.closing = base
                    return copy
                }
            } else {
                map[yearRow.year] = filled
            }
        }
        return map
    }

    private func monthRows(_ year: Int) -> [BookLedgerFilledMonth] {
        monthsByYear[year] ?? []
    }

    private var trendRows: [BookTrendRow] {
        if scope == "ALL" {
            return (ledger?.yearRows ?? []).map { row in
                BookTrendRow(
                    key: "y\(row.year)",
                    label: "\(row.year)",
                    income: row.income ?? 0,
                    expense: row.expense ?? 0
                )
            }
        }
        guard let year = Int(scope) else { return [] }
        return BookLedgerUtil.fillMonths(byMonth: ledger?.monthRows ?? [], year: year).map { month in
            let number = Int(month.month.suffix(2)) ?? 0
            return BookTrendRow(
                key: month.month,
                label: "\(number)",
                income: month.income,
                expense: month.expense
            )
        }
    }

    private var yoyRows: [(year: Int, income: Double?, expense: Double?)] {
        let rows = ledger?.yearRows ?? []
        guard rows.count >= 2 else { return [] }
        var result: [(year: Int, income: Double?, expense: Double?)] = []
        for (index, row) in rows.enumerated() {
            let incomeYoY = index > 0 ? BookLedgerUtil.yoy(current: row.income, previous: rows[index - 1].income) : nil
            let expenseYoY = index > 0 ? BookLedgerUtil.yoy(current: row.expense, previous: rows[index - 1].expense) : nil
            result.append((row.year, incomeYoY, expenseYoY))
        }
        return result.reversed()
    }

    private func withShare(_ list: [BookLedgerCategoryRow]) -> [(row: BookLedgerCategoryRow, share: Double)] {
        let sum = list.reduce(0.0) { $0 + ($1.total ?? 0) }
        return list.map { row in
            (row, BookLedgerUtil.ratio(part: row.total, total: sum))
        }
    }

    private var expenseCats: [(row: BookLedgerCategoryRow, share: Double)] {
        withShare(ledger?.expenseCategories ?? [])
    }
    private var incomeCats: [(row: BookLedgerCategoryRow, share: Double)] {
        withShare(ledger?.incomeCategories ?? [])
    }
    private var memberRows: [BookLedgerMemberRow] {
        ledger?.memberRows ?? []
    }

    private var canSeeNetWorth: Bool {
        env.session.isOwner || (env.session.user?.permissions?.contains("loan:view") ?? false)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if !env.session.isLoggedIn {
                    EmptyStateView(icon: "lock", title: "登录后即可记录家庭收支")
                        .frame(maxWidth: .infinity)
                        .padding(.top, 30)
                } else {
                    toolbar(palette: palette)
                    if let loadError {
                        ErrorBanner(message: loadError) { Task { await load() } }
                    }
                    if loading && ledger == nil {
                        LoadingBlock()
                    } else if let ledger {
                        if !hasRecords {
                            EmptyStateView(icon: "book", title: "还没有任何账目，先去记账本记一笔")
                                .frame(maxWidth: .infinity)
                                .padding(.top, 20)
                        } else {
                            content(ledger, palette: palette)
                        }
                    } else if loadError == nil {
                        LoadingBlock()
                    }
                }
            }
            .bookPageContent(isMobile: env.layout.isMobileLayout)
        }
        .ihomyPageBackground(palette)
        .task(id: "\(scope)|\(env.session.isLoggedIn)|\(env.session.familyScopeKey)") {
            if env.session.isLoggedIn {
                await load()
            }
        }
        .task(id: "\(env.session.isLoggedIn)|\(env.session.familyScopeKey)") {
            await loadNetWorth()
        }
        .refreshable {
            await load()
            await loadNetWorth()
        }
        .sheet(item: $exportItem) { item in
            BookLedgerActivityShareSheet(items: [item.url])
        }
        .confirmationDialog(
            "导出失败",
            isPresented: Binding(
                get: { exportError != nil },
                set: { if !$0 { exportError = nil } }
            ),
            titleVisibility: .visible
        ) {
            Button("知道了", role: .cancel) { exportError = nil }
        } message: {
            Text(exportError ?? "")
        }
    }

    // MARK: 顶部范围条

    @ViewBuilder
    private func toolbar(palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(scopeChips) { chip in
                        let active = scope == chip.value
                        Button {
                            pickScope(chip.value)
                        } label: {
                            Text(chip.label)
                                .font(.system(size: 13, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 5)
                                .background(
                                    palette.cardSecondary,
                                    in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            if loading {
                ProgressView()
                    .controlSize(.small)
            }
            Button("导出 CSV") {
                exportCsv()
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            .disabled(!hasRecords)
        }
    }

    // MARK: 主体

    @ViewBuilder
    private func content(_ data: BookLedgerResponse, palette: ThemePalette) -> some View {
        kpiGrid(palette: palette)
        if env.layout.isMobileLayout {
            VStack(alignment: .leading, spacing: 14) {
                leftColumn(palette: palette)
                rightColumn(palette: palette)
            }
        } else {
            HStack(alignment: .top, spacing: 14) {
                leftColumn(palette: palette)
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                    .layoutPriority(2)
                rightColumn(palette: palette)
                    .frame(width: rightColumnWidth, alignment: .topLeading)
            }
        }
        if let netSnapshot, canSeeNetWorth {
            netWorthCard(palette: palette, snapshot: netSnapshot)
        } else if let netError, canSeeNetWorth {
            Text(netError)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
        }
        fundCard(palette: palette)
    }

    private var rightColumnWidth: CGFloat {
        let width = min(max(env.layout.size.width, 769), 1152)
        return max(280, min(380, (width - 54) / 3))
    }

    @ViewBuilder
    private func kpiGrid(palette: ThemePalette) -> some View {
        let columns = Array(
            repeating: GridItem(.flexible(), spacing: 12),
            count: env.layout.isMobileLayout ? 2 : 4
        )
        LazyVGrid(columns: columns, alignment: .leading, spacing: 12) {
            BookKpiCard(
                label: "累计收入",
                value: "+\(bookMoney(totals?.income))",
                valueTint: palette.bookIncome
            )
            BookKpiCard(
                label: "累计支出",
                value: "-\(bookMoney(totals?.expense))",
                valueTint: palette.bookExpense
            )
            BookKpiCard(
                label: "累计结余",
                value: bookMoney(totals?.balance)
            )
            BookKpiCard(
                label: "收支笔数",
                value: "\(totals?.count ?? 0)",
                subline: spanText.isEmpty ? nil : spanText,
                subline2: (totals?.transferCount ?? 0) > 0 ? "另有 \(totals?.transferCount ?? 0) 笔转账，不计入结余" : nil
            )
        }
    }

    @ViewBuilder
    private func leftColumn(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            ledgerPanel(title: "收支趋势", palette: palette) {
                BookTrendChartView(rows: trendRows)
            }
            ledgerPanel(title: "月度总账", palette: palette) {
                ledgerTable(palette: palette)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func rightColumn(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            ledgerPanel(title: "年度同比", palette: palette) {
                if yoyRows.isEmpty {
                    BookEmptyHint(text: "跨年后才有同比")
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(yoyRows.indices, id: \.self) { index in
                            let row = yoyRows[index]
                            yoyRow(row, palette: palette)
                            if index < yoyRows.count - 1 {
                                dashedLine(palette.border)
                            }
                        }
                    }
                }
            }
            ledgerPanel(title: "支出构成", palette: palette) {
                if expenseCats.isEmpty {
                    BookEmptyHint(text: "本范围还没有分类数据")
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(expenseCats.indices, id: \.self) { index in
                            let item = expenseCats[index]
                            BookCategoryBarRow(
                                name: item.row.category ?? "未分类",
                                amountText: bookMoney(item.row.total),
                                share: item.share,
                                tint: palette.bookExpense
                            )
                        }
                    }
                }
            }
            ledgerPanel(title: "收入构成", palette: palette) {
                if incomeCats.isEmpty {
                    BookEmptyHint(text: "本范围还没有分类数据")
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(incomeCats.indices, id: \.self) { index in
                            let item = incomeCats[index]
                            BookCategoryBarRow(
                                name: item.row.category ?? "未分类",
                                amountText: bookMoney(item.row.total),
                                share: item.share,
                                tint: palette.bookIncome
                            )
                        }
                    }
                }
            }
            ledgerPanel(title: "成员收支", palette: palette) {
                if memberRows.isEmpty {
                    BookEmptyHint(text: "本范围还没有成员数据")
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(memberRows.indices, id: \.self) { index in
                            let member = memberRows[index]
                            HStack(alignment: .center, spacing: 8) {
                                Text(member.name ?? "成员")
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Spacer(minLength: 6)
                                HStack(spacing: 10) {
                                    Text("+\(bookMoney(member.income))")
                                        .foregroundStyle(palette.bookIncome)
                                    Text("-\(bookMoney(member.expense))")
                                        .foregroundStyle(palette.bookExpense)
                                }
                                .font(.system(size: 13))
                                .monospacedDigit()
                                .fixedSize()
                            }
                            .padding(.vertical, 7)
                            if index < memberRows.count - 1 {
                                dashedLine(palette.border)
                            }
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: 月度总账表

    @ViewBuilder
    private func ledgerTable(palette: ThemePalette) -> some View {
        let periodWidth: CGFloat = 76
        let numericWidth: CGFloat = 72
        ScrollView(.horizontal, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    Text("期间")
                        .frame(width: periodWidth, alignment: .leading)
                    Text("期初").frame(width: numericWidth, alignment: .trailing)
                    Text("收入").frame(width: numericWidth, alignment: .trailing)
                    Text("支出").frame(width: numericWidth, alignment: .trailing)
                    Text("期末").frame(width: numericWidth, alignment: .trailing)
                    Text("笔数").frame(width: numericWidth, alignment: .trailing)
                }
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .padding(.vertical, 6)
                .overlay(alignment: .bottom) {
                    Rectangle().fill(palette.border).frame(height: 1)
                }
                ForEach(tableYears) { yearRow in
                    let expanded = expandedYear == yearRow.year
                    Button {
                        toggleYear(yearRow.year)
                    } label: {
                        HStack(spacing: 0) {
                            HStack(spacing: 4) {
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(palette.textSecondary)
                                    .rotationEffect(.degrees(expanded ? 90 : 0))
                                Text("\(yearRow.year) 年")
                            }
                            .frame(width: periodWidth, alignment: .leading)
                            Text(bookMoney(yearRow.opening))
                                .frame(width: numericWidth, alignment: .trailing)
                            Text("+\(bookMoney(yearRow.income))")
                                .foregroundStyle(palette.bookIncome)
                                .frame(width: numericWidth, alignment: .trailing)
                            Text("-\(bookMoney(yearRow.expense))")
                                .foregroundStyle(palette.bookExpense)
                                .frame(width: numericWidth, alignment: .trailing)
                            Text(bookMoney(yearRow.closing))
                                .frame(width: numericWidth, alignment: .trailing)
                            Text("\(yearRow.count ?? 0)")
                                .frame(width: numericWidth, alignment: .trailing)
                        }
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .monospacedDigit()
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .background(expanded ? palette.cardSecondary.opacity(0.6) : Color.clear)
                    .overlay(alignment: .bottom) {
                        dashedLine(palette.border)
                    }
                    if expanded {
                        ForEach(monthRows(yearRow.year)) { month in
                            Button {
                                onPickMonth(month.month)
                            } label: {
                                HStack(spacing: 0) {
                                    Text(month.month)
                                        .frame(width: periodWidth, alignment: .leading)
                                    Text(bookMoney(month.opening))
                                        .frame(width: numericWidth, alignment: .trailing)
                                    Text(month.income != 0 ? "+\(bookMoney(month.income))" : "—")
                                        .foregroundStyle(month.income != 0 ? palette.bookIncome : palette.textSecondary)
                                        .frame(width: numericWidth, alignment: .trailing)
                                    Text(month.expense != 0 ? "-\(bookMoney(month.expense))" : "—")
                                        .foregroundStyle(month.expense != 0 ? palette.bookExpense : palette.textSecondary)
                                        .frame(width: numericWidth, alignment: .trailing)
                                    Text(bookMoney(month.closing))
                                        .frame(width: numericWidth, alignment: .trailing)
                                    Text(month.count > 0 ? "\(month.count)" : "—")
                                        .frame(width: numericWidth, alignment: .trailing)
                                }
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .monospacedDigit()
                                .padding(.vertical, 8)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .overlay(alignment: .bottom) {
                                dashedLine(palette.border)
                            }
                        }
                    }
                }
            }
            .frame(minWidth: periodWidth + numericWidth * 5, alignment: .leading)
        }
    }

    // MARK: 同比行 / 净资产 / 资金分布

    @ViewBuilder
    private func yoyRow(_ row: (year: Int, income: Double?, expense: Double?), palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 8) {
            Text("\(row.year) 年")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 4)
            HStack(spacing: 4) {
                Text("收入")
                    .foregroundStyle(palette.textSecondary)
                Text(BookLedgerUtil.yoyText(row.income))
                    .foregroundStyle(yoyColor(row.income, kind: "income", palette: palette))
                    .fontWeight(.semibold)
            }
            .font(.system(size: 12))
            .monospacedDigit()
            .fixedSize()
            HStack(spacing: 4) {
                Text("支出")
                    .foregroundStyle(palette.textSecondary)
                Text(BookLedgerUtil.yoyText(row.expense))
                    .foregroundStyle(yoyColor(row.expense, kind: "expense", palette: palette))
                    .fontWeight(.semibold)
            }
            .font(.system(size: 12))
            .monospacedDigit()
            .fixedSize()
        }
        .padding(.vertical, 7)
    }

    private func yoyColor(_ value: Double?, kind: String, palette: ThemePalette) -> Color {
        guard let value, abs(value) >= 0.00005 else { return palette.textSecondary }
        if kind == "income" {
            return value > 0 ? palette.bookIncome : palette.bookExpense
        }
        return value < 0 ? palette.bookIncome : palette.bookExpense
    }

    @ViewBuilder
    private func netWorthCard(palette: ThemePalette, snapshot: NetSnapshot) -> some View {
        ledgerPanel(title: "净资产", palette: palette) {
            VStack(alignment: .leading, spacing: 10) {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 140), spacing: 10)],
                    alignment: .leading,
                    spacing: 10
                ) {
                    fundItem(
                        name: "账户资金",
                        amount: "¥\(bookMoney(snapshot.fund))",
                        negative: false,
                        total: false,
                        palette: palette
                    )
                    fundItem(
                        name: "理财持仓",
                        amount: "¥\(bookMoney(snapshot.invest))",
                        negative: false,
                        total: false,
                        palette: palette
                    )
                    fundItem(
                        name: "贷款剩余本金",
                        amount: "−¥\(bookMoney(snapshot.debt))",
                        negative: snapshot.debt > 0,
                        total: false,
                        palette: palette
                    )
                    fundItem(
                        name: "净资产",
                        amount: "¥\(bookMoney(snapshot.net))",
                        negative: snapshot.net < 0,
                        total: true,
                        palette: palette
                    )
                }
                Text("净资产 = 账户资金 + 理财持仓本金 − 贷款剩余本金；房产、车辆等未记账资产不计入。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    @ViewBuilder
    private func fundCard(palette: ThemePalette) -> some View {
        ledgerPanel(title: "资金分布", palette: palette) {
            VStack(alignment: .leading, spacing: 10) {
                if accounts.isEmpty {
                    BookEmptyHint(text: "还没有账户，去记账本新建一个吧")
                } else {
                    LazyVGrid(
                        columns: [GridItem(.adaptive(minimum: 140), spacing: 10)],
                        alignment: .leading,
                        spacing: 10
                    ) {
                        ForEach(accounts) { account in
                            fundItem(
                                name: account.name,
                                typeLabel: BookLedgerUtil.accountTypeLabel(account.accountType),
                                amount: "¥\(bookMoney(account.balance))",
                                negative: (account.balance ?? 0) < 0,
                                total: false,
                                palette: palette
                            )
                        }
                        fundItem(
                            name: "家庭资金合计",
                            amount: "¥\(bookMoney(fundTotal))",
                            negative: false,
                            total: true,
                            palette: palette
                        )
                    }
                }
                Text("累计结余是记账以来的净流入；资金合计含期初余额，差额来自期初与未归属记录。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                if unassigned > 0 {
                    Text("未归属 \(unassigned) 笔")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
        }
    }

    @ViewBuilder
    private func fundItem(
        name: String,
        typeLabel: String? = nil,
        amount: String,
        negative: Bool,
        total: Bool,
        palette: ThemePalette
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 4) {
                Text(name)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                if let typeLabel, !typeLabel.isEmpty {
                    Text(typeLabel)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary.opacity(0.8))
                        .lineLimit(1)
                }
            }
            Text(amount)
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(negative ? palette.bookExpense : palette.text)
                .monospacedDigit()
                .lineLimit(2)
                .minimumScaleFactor(0.65)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(total ? palette.brand : palette.border, lineWidth: 1)
        )
    }

    // MARK: 通用面板

    @ViewBuilder
    private func ledgerPanel<Content: View>(
        title: String,
        palette: ThemePalette,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(title: title)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func dashedLine(_ color: Color) -> some View {
        Rectangle()
            .fill(color)
            .frame(height: 1)
            .opacity(0.75)
    }

    // MARK: 数据

    private func pickScope(_ value: String) {
        if scope == value { return }
        scope = value
        ledger = nil
        expandedYear = nil
    }

    private func toggleYear(_ year: Int) {
        expandedYear = expandedYear == year ? nil : year
    }

    private func load() async {
        guard env.session.isLoggedIn else { return }
        let sequence = loadSequence + 1
        loadSequence = sequence
        loading = true
        loadError = nil
        let requestedScope = scope
        do {
            async let ledgerRequest: BookLedgerResponse = env.api.get(
                "/book/ledger",
                query: requestedScope == "ALL" ? [] : [URLQueryItem(name: "year", value: requestedScope)]
            )
            async let accountsRequest: [BookAccountItem] = env.api.get("/book/accounts")
            let (data, accountList) = try await (ledgerRequest, accountsRequest)
            guard sequence == loadSequence, requestedScope == scope else { return }
            ledger = data
            accounts = accountList
            let years = data.yearRows.map { $0.year }
            if requestedScope == "ALL" {
                expandedYear = years.last
            } else {
                expandedYear = Int(requestedScope)
            }
            loadError = nil
        } catch {
            guard sequence == loadSequence, requestedScope == scope else { return }
            if ledger == nil {
                loadError = apiMessage(error)
            }
        }
        if sequence == loadSequence {
            loading = false
        }
    }

    private func loadNetWorth() async {
        netSequence += 1
        let sequence = netSequence
        let family = env.session.familyScopeKey
        netSnapshot = nil
        netError = nil
        guard env.session.isLoggedIn, canSeeNetWorth else { return }
        do {
            let value = try await requestNetWorth()
            guard !Task.isCancelled, sequence == netSequence, family == env.session.familyScopeKey else { return }
            if value.available, let fund = value.fund, let invest = value.invest, let debt = value.debt, let net = value.net {
                netSnapshot = NetSnapshot(fund: fund, invest: invest, debt: debt, net: net)
            } else {
                netError = value.reason == "INVALID_LOAN" ? "贷款资料不完整，暂时无法计算净资产" : "暂时无法获取净资产"
            }
        } catch {
            guard !Task.isCancelled, sequence == netSequence, family == env.session.familyScopeKey else { return }
            netError = "暂时无法获取净资产"
        }
    }

    private func requestNetWorth() async throws -> LoanNetWorth {
        do {
            return try await env.api.get("/loan/net-worth")
        } catch let error as APIError where error.missingLoanEndpoint {
            // 仅旧版服务器需要本地合并，任意一项失败均不能按零算。
            async let accountsRequest: [BookAccountItem] = env.api.get("/book/accounts")
            async let productsRequest: [FinanceProduct] = env.api.get("/finance/list")
            async let loansRequest: [LoanView] = env.api.get("/loan/list")
            let (balances, products, loans) = try await (accountsRequest, productsRequest, loansRequest)
            let cards = LoanRecordBuilder.cardViews(loans)
            guard cards.allSatisfy({ $0.ledger.valid }) else {
                return LoanNetWorth(available: false, reason: "INVALID_LOAN", fund: nil, invest: nil, debt: nil, net: nil)
            }
            let fund = BookLedgerUtil.sumBalances(balances)
            let invest = BookFinanceEngine.summarizePortfolio(products).holdingPrincipal
            let debt = cards.reduce(0.0) { $0 + $1.snapshot.balance }
            let net = BookLedgerUtil.netWorth(fundTotal: fund, investPrincipal: invest, loanRemaining: debt)
            return LoanNetWorth(available: true, reason: nil, fund: fund, invest: invest, debt: debt, net: net)
        }
    }

    // MARK: CSV 导出

    private func exportCsv() {
        guard let ledger else { return }
        let header = ["期间", "收入", "支出", "结余", "笔数", "期初", "期末"]
        let rows = BookLedgerUtil.ledgerCsvRows(
            years: ledger.yearRows,
            byMonth: ledger.monthRows,
            header: header
        )
        let text = "\u{FEFF}" + rows.map { $0.joined(separator: ",") }.joined(separator: "\r\n")
        let scopeLabel = scope == "ALL" ? "全部" : "\(scope) 年"
        let filename = "ihomy-记账本-\(scopeLabel).csv"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(filename)
        do {
            try text.write(to: url, atomically: true, encoding: .utf8)
            exportItem = BookLedgerExportFile(url: url)
        } catch {
            exportError = apiMessage(error)
        }
    }
}

// MARK: - 趋势双柱图（对应 BookTrendChart.vue）

private struct BookTrendChartView: View {
    @Environment(AppEnvironment.self) private var env
    let rows: [BookTrendRow]

    @State private var selectedIndex: Int?

    private var maxValue: Double {
        rows.reduce(0) { partial, row in
            max(partial, max(row.income, row.expense))
        }
    }

    private var isEmpty: Bool {
        rows.isEmpty || maxValue <= 0
    }

    private func scaledBarHeight(_ value: Double, maxHeight: CGFloat) -> CGFloat {
        guard value > 0, maxValue > 0 else { return 0 }
        return max(2, CGFloat(value / maxValue) * maxHeight)
    }

    private var selectedRow: BookTrendRow? {
        guard let selectedIndex, rows.indices.contains(selectedIndex) else { return nil }
        return rows[selectedIndex]
    }

    var body: some View {
        let palette = env.theme.palette
        let barHeight: CGFloat = env.layout.isMobileLayout ? 104 : 132
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 12) {
                HStack(spacing: 6) {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(palette.bookIncome)
                        .frame(width: 8, height: 8)
                    Text("收入")
                    RoundedRectangle(cornerRadius: 2)
                        .fill(palette.bookExpense)
                        .frame(width: 8, height: 8)
                        .padding(.leading, 6)
                    Text("支出")
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize()
                Spacer(minLength: 6)
                if let row = selectedRow {
                    HStack(spacing: 10) {
                        Text(row.label)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text("+\(bookMoney(row.income))")
                            .foregroundStyle(palette.bookIncome)
                            .monospacedDigit()
                        Text("-\(bookMoney(row.expense))")
                            .foregroundStyle(palette.bookExpense)
                            .monospacedDigit()
                    }
                    .font(.system(size: 12))
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                }
            }
            .frame(minHeight: 22)

            GeometryReader { proxy in
                let count = max(1, rows.count)
                let spacing: CGFloat = 6
                let minColumnWidth: CGFloat = env.layout.isMobileLayout ? 30 : 22
                let contentWidth = max(proxy.size.width, CGFloat(count) * minColumnWidth + CGFloat(count - 1) * spacing)
                let columnWidth = (contentWidth - CGFloat(count - 1) * spacing) / CGFloat(count)
                ScrollView(.horizontal, showsIndicators: false) {
                    let barSlot = min(12, max(4, (columnWidth - 12) / 2))
                    HStack(alignment: .bottom, spacing: spacing) {
                        ForEach(rows.indices, id: \.self) { index in
                            let row = rows[index]
                            Button {
                                selectedIndex = selectedIndex == index ? nil : index
                            } label: {
                                VStack(spacing: 4) {
                                    HStack(alignment: .bottom, spacing: 3) {
                                        RoundedRectangle(cornerRadius: 3)
                                            .fill(palette.bookIncome)
                                            .frame(width: barSlot, height: scaledBarHeight(row.income, maxHeight: barHeight))
                                        RoundedRectangle(cornerRadius: 3)
                                            .fill(palette.bookExpense)
                                            .frame(width: barSlot, height: scaledBarHeight(row.expense, maxHeight: barHeight))
                                    }
                                    .frame(maxWidth: .infinity)
                                    .frame(height: barHeight, alignment: .bottom)
                                    .opacity(selectedIndex == nil || selectedIndex == index ? 1 : 0.55)
                                    Text(row.label)
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.textSecondary)
                                        .monospacedDigit()
                                        .lineLimit(1)
                                }
                                .frame(width: columnWidth)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .frame(width: contentWidth, alignment: .leading)
                    .overlay(alignment: .bottom) {
                        Rectangle()
                            .fill(palette.border)
                            .frame(height: 1)
                            .offset(y: 10)
                    }
                }
            }
            .frame(height: barHeight + 24)

            if isEmpty {
                BookEmptyHint(text: "还没有数据，记一笔后这里就有趋势了")
            }
        }
        .padding(.top, 4)
    }
}
