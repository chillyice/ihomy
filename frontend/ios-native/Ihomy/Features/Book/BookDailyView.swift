import SwiftUI
import UIKit

// MARK: - 记账本页签（对应 Web views/book/BookDaily.vue）

struct BookDailyView: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var month: String
    let access: BookAccess
    @Binding var pendingIntent: String?

    @State private var loading = false
    @State private var loadedMonth: String?
    @State private var records: [BookRecordView] = []
    @State private var stats: BookStats?
    @State private var accounts: [BookAccountItem] = []
    @State private var budgetData: BookBudgetResponse?
    @State private var loadError: String?
    @State private var loadSequence = 0

    @State private var activeAccountId: String?
    @State private var editorRequest: BookEditorRequest?
    @State private var pendingDelete: BookRecordView?
    @State private var showAccountManager = false
    @State private var showBudgetManager = false
    @State private var showRecurringManager = false
    @State private var showImport = false
    @State private var showMonthPicker = false

    private var currentMonth: String { IhomyFormat.monthKey() }
    private var isCurrentMonth: Bool { month == currentMonth }

    private var filteredRecords: [BookRecordView] {
        BookLedgerUtil.accountRecords(records, accountId: activeAccountId)
    }
    private var isFilterActive: Bool { activeAccountId != nil }
    private var isUnassignedFilter: Bool { activeAccountId == BookLedgerUtil.unassignedId }
    private var activeFilterName: String {
        if isUnassignedFilter { return "只看未归属" }
        return accounts.first(where: { String($0.id) == activeAccountId })?.name ?? ""
    }
    private var groupedRecords: [BookRecordDayGroup] {
        BookLedgerUtil.groupRecordsByDate(filteredRecords)
    }
    private var unassigned: Int { BookLedgerUtil.unassignedCount(records) }

    private var catRows: [(category: String, total: Double, share: Double)] {
        let total = stats?.expense ?? 0
        return (stats?.categoryStats ?? []).map { item in
            let value = item.total ?? 0
            return (item.category ?? "", value, BookLedgerUtil.ratio(part: value, total: total))
        }
    }

    private var budgetIsOver: Bool {
        guard let total = budgetData?.total else { return false }
        if total.over == true { return true }
        return (total.spent ?? 0) > (total.budget ?? 0)
    }

    private var budgetSubline: String {
        guard let total = budgetData?.total, (total.budget ?? 0) > 0 else { return "" }
        let budget = total.budget ?? 0
        let spent = total.spent ?? 0
        if budgetIsOver {
            return "已超预算 ¥\(bookMoney(spent - budget))"
        }
        return "预算还剩 ¥\(bookMoney(budget - spent))"
    }

    private var desktopSideWidth: CGFloat {
        let width = min(max(env.layout.size.width, 769), 1152)
        return max(260, min(380, (width - 54) / 3))
    }

    private func shiftMonth(_ delta: Int) {
        guard let (year, monthNumber) = monthParts(month) else { return }
        let total = year * 12 + (monthNumber - 1) + delta
        let nextYear = total / 12
        let nextMonth = total % 12 + 1
        month = String(format: "%04d-%02d", nextYear, nextMonth)
    }

    private func monthParts(_ value: String) -> (Int, Int)? {
        let parts = value.split(separator: "-")
        guard parts.count == 2, let y = Int(parts[0]), let m = Int(parts[1]) else { return nil }
        return (y, m)
    }

    private func monthTitle(_ value: String) -> String {
        guard let (year, monthNumber) = monthParts(value) else { return value }
        return "\(year)年\(monthNumber)月"
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if !env.session.isLoggedIn {
                    EmptyStateView(icon: "lock", title: "登录后即可记录家庭收支")
                } else {
                    contextBar(palette: palette)
                    balanceStrip(palette: palette)
                    if loadedMonth != month {
                        if loading {
                            LoadingBlock()
                        } else {
                            ErrorBanner(message: loadError ?? "加载失败") {
                                Task { await load() }
                            }
                        }
                    } else {
                        kpiGrid(palette: palette)
                        contentGrid(palette: palette)
                    }
                }
            }
            .bookPageContent(isMobile: env.layout.isMobileLayout)
        }
        .task(id: "\(month)-\(env.session.isLoggedIn)") {
            await load()
        }
        .refreshable {
            await load()
        }
        .onChange(of: accounts.map { $0.id }) { _, ids in
            if let active = activeAccountId, active != BookLedgerUtil.unassignedId {
                guard let activeId = Int64(active) else {
                    activeAccountId = nil
                    return
                }
                if !ids.contains(activeId) {
                    activeAccountId = nil
                }
            }
        }
        .sheet(item: $editorRequest) { request in
            BookRecordEditorSheet(record: request.record, accounts: accounts, voice: request.voice) {
                Task { await load() }
            }
        }
        .sheet(isPresented: $showAccountManager) {
            BookAccountManagerSheet {
                Task { await loadAccounts() }
            }
        }
        .sheet(isPresented: $showBudgetManager) {
            BookBudgetManagerSheet {
                Task {
                    await loadBudget()
                    await load()
                }
            }
        }
        .sheet(isPresented: $showRecurringManager) {
            BookRecurringManagerSheet {
                Task { await load() }
            }
        }
        .sheet(isPresented: $showImport) {
            BookImportSheet {
                Task { await load() }
            }
        }
        .sheet(isPresented: $showMonthPicker) {
            BookMonthPickerSheet(month: $month)
        }
        .confirmationDialog(
            "删除确认",
            isPresented: Binding(
                get: { pendingDelete != nil },
                set: { if !$0 { pendingDelete = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingDelete
        ) { record in
            Button("删除", role: .destructive) {
                Task { await performDelete(record) }
            }
            Button("取消", role: .cancel) {}
        } message: { record in
            Text("确定删除这笔 \(bookNumText(record.amount)) 元的账目吗？")
        }
    }

    // MARK: 数据

    private func load() async {
        guard env.session.isLoggedIn, access.canRead else { return }
        let sequence = loadSequence + 1
        loadSequence = sequence
        let requestedMonth = month
        loading = true
        do {
            async let listRequest: BookListResponse = env.api.get(
                "/book/list",
                query: [URLQueryItem(name: "month", value: requestedMonth)]
            )
            async let accountRequest: [BookAccountItem] = env.api.get("/book/accounts")
            async let budgetRequest: BookBudgetResponse = env.api.get(
                "/book/budget",
                query: [URLQueryItem(name: "month", value: requestedMonth)]
            )
            let (list, accountList, budget) = try await (listRequest, accountRequest, budgetRequest)
            guard sequence == loadSequence, requestedMonth == month else { return }
            records = list.records
            stats = list.stats
            accounts = accountList
            budgetData = budget
            loadedMonth = requestedMonth
            loadError = nil
            if let intent = pendingIntent, !Task.isCancelled {
                pendingIntent = nil
                if access.canWrite, editorRequest == nil {
                    editorRequest = BookEditorRequest(record: nil, voice: intent == "voice")
                }
            }
        } catch {
            guard sequence == loadSequence, requestedMonth == month else { return }
            loadedMonth = nil
            loadError = apiMessage(error)
        }
        if sequence == loadSequence {
            loading = false
        }
    }

    private func loadAccounts() async {
        guard env.session.isLoggedIn, access.canRead else { return }
        do {
            let accountList: [BookAccountItem] = try await env.api.get("/book/accounts")
            accounts = accountList
        } catch {
            // 余额条刷新失败保持旧数据，不打断当前页
        }
    }

    private func loadBudget() async {
        guard env.session.isLoggedIn, access.canRead else { return }
        let requestedMonth = month
        do {
            let budget: BookBudgetResponse = try await env.api.get(
                "/book/budget",
                query: [URLQueryItem(name: "month", value: requestedMonth)]
            )
            if requestedMonth == month {
                budgetData = budget
            }
        } catch {
            // 预算刷新失败保持旧数据
        }
    }

    private func performDelete(_ record: BookRecordView) async {
        do {
            try await env.api.deleteVoid("/book/\(record.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    // MARK: 上下文条

    private func contextBar(palette: ThemePalette) -> some View {
        let isMobile = env.layout.isMobileLayout
        return Group {
            if isMobile {
                VStack(alignment: .leading, spacing: 10) {
                    monthControls(palette: palette)
                    if access.canWrite { entryActions(palette: palette) }
                }
                .padding(.bottom, 12)
            } else {
                HStack(alignment: .center, spacing: 10) {
                    monthControls(palette: palette)
                    Spacer(minLength: 8)
                    if access.canWrite { entryActions(palette: palette) }
                }
                .padding(.bottom, 12)
            }
        }
    }

    private func entryActions(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button("记一笔") { editorRequest = BookEditorRequest(record: nil) }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                Button("说一句") { editorRequest = BookEditorRequest(record: nil, voice: true) }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("周期账目") { showRecurringManager = true }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("导入 CSV") { showImport = true }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            .fixedSize(horizontal: true, vertical: false)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func monthControls(palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            Button {
                shiftMonth(-1)
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("上一月")

            Button {
                showMonthPicker = true
            } label: {
                HStack(spacing: 6) {
                    Text(monthTitle(month))
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)

            Button {
                shiftMonth(1)
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("下一月")

            if !isCurrentMonth {
                Button("回到本月") {
                    month = currentMonth
                }
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
                .padding(.leading, 4)
            }
        }
    }

    // MARK: 余额条

    private func balanceStrip(palette: ThemePalette) -> some View {
        let isMobile = env.layout.isMobileLayout
        let chips = ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(accounts) { account in
                    let active = activeAccountId == String(account.id)
                    Button {
                        activeAccountId = active ? nil : String(account.id)
                    } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Text(account.name)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                            Text("¥\(bookMoney(account.balance))")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle((account.balance ?? 0) < 0 ? palette.bookExpense : palette.text)
                                .monospacedDigit()
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            active ? palette.brand.opacity(0.12) : Color.clear,
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("只看「\(account.name)」的账目")
                }
                if accounts.isEmpty {
                    Text("还没有账户")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                    if access.canWrite {
                        Button("新增账户") { showAccountManager = true }
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .buttonStyle(.plain)
                    }
                }
            }
            .padding(.vertical, 1)
        }

        let actions = HStack(spacing: 10) {
            if loadedMonth == month, unassigned > 0 {
                let active = isUnassignedFilter
                Button {
                    activeAccountId = active ? nil : BookLedgerUtil.unassignedId
                } label: {
                    Text("未归属 \(unassigned) 笔")
                        .font(.system(size: 12, weight: active ? .semibold : .regular))
                        .foregroundStyle(active ? palette.brand : palette.textSecondary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            active ? palette.brand.opacity(0.12) : Color.clear,
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("只看未归属")
            }
            if access.canWrite {
                Button("管理账户") { showAccountManager = true }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        }

        return Group {
            if isMobile {
                VStack(alignment: .leading, spacing: 8) {
                    chips.frame(maxWidth: .infinity, alignment: .leading)
                    HStack {
                        Spacer()
                        actions
                    }
                }
            } else {
                HStack(alignment: .center, spacing: 12) {
                    chips.frame(maxWidth: .infinity, alignment: .leading)
                    actions
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .padding(.bottom, 14)
    }

    // MARK: KPI 与内容

    private func kpiGrid(palette: ThemePalette) -> some View {
        let income = stats?.income ?? 0
        let expense = stats?.expense ?? 0
        let balance = stats?.balance ?? 0
        let compact = env.layout.isMobileLayout
        let incomeCard = BookKpiCard(
            label: "本月收入",
            value: "+\(bookMoney(income))",
            valueTint: palette.bookIncome,
            compact: compact
        )
        let expenseCard = BookKpiCard(
            label: "本月支出",
            value: "-\(bookMoney(expense))",
            valueTint: palette.bookExpense,
            compact: compact
        )
        let balanceCard = BookKpiCard(
            label: "结余",
            value: bookMoney(balance),
            subline: budgetSubline,
            sublineIsOver: budgetIsOver,
            compact: compact
        )
        return Group {
            if compact {
                VStack(spacing: 14) {
                    HStack(spacing: 14) {
                        incomeCard
                        expenseCard
                    }
                    HStack(spacing: 14) {
                        balanceCard
                    }
                }
            } else {
                HStack(spacing: 14) {
                    incomeCard
                    expenseCard
                    balanceCard
                }
            }
        }
        .padding(.bottom, 16)
    }

    private func contentGrid(palette: ThemePalette) -> some View {
        let recordsCard = recordsCardView(palette: palette)
        let sideColumn = VStack(spacing: 14) {
            BookBudgetPanelView(data: budgetData, readonly: !access.canWrite) {
                showBudgetManager = true
            }
            catsCard(palette: palette)
        }
        return Group {
            if env.layout.isMobileLayout {
                VStack(alignment: .leading, spacing: 14) {
                    recordsCard
                    sideColumn
                }
            } else {
                HStack(alignment: .top, spacing: 14) {
                    recordsCard
                        .frame(maxWidth: .infinity, alignment: .topLeading)
                    sideColumn
                        .frame(width: desktopSideWidth)
                }
            }
        }
    }

    private func recordsCardView(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("明细")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 6)
                    if !isFilterActive {
                        Text("共 \(filteredRecords.count) 笔")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                if isFilterActive {
                    HStack(alignment: .center, spacing: 8) {
                        Text("只看「\(activeFilterName)」· \(filteredRecords.count) 笔")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.brand)
                        Button("清除筛选") {
                            activeAccountId = nil
                        }
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .buttonStyle(.plain)
                    }
                    .padding(.top, 4)
                    Text("统计卡与预算仍是本月全部")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 2)
                }
                if loading {
                    ProgressView()
                        .tint(palette.brand)
                        .padding(.top, 8)
                }
                if filteredRecords.isEmpty {
                    EmptyStateView(
                        icon: "tray",
                        title: isFilterActive ? "这个账户本月还没有账目" : "本月还没有账目"
                    )
                    .padding(.vertical, -12)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(groupedRecords) { group in
                            dayGroupView(group, palette: palette)
                        }
                    }
                    .padding(.top, 4)
                }
            }
        }
    }

    private func dayGroupView(_ group: BookRecordDayGroup, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(IhomyFormat.dayTitle(group.date, relative: false))
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 4)
                HStack(spacing: 8) {
                    if group.expense != 0 {
                        Text("-\(bookMoney(group.expense))")
                            .foregroundStyle(palette.bookExpense)
                    }
                    if group.income != 0 {
                        Text("+\(bookMoney(group.income))")
                            .foregroundStyle(palette.bookIncome)
                    }
                    if group.transferCount > 0 {
                        Text("转账 \(group.transferCount) 笔")
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                .font(.system(size: 12))
                .monospacedDigit()
            }
            .padding(.top, 12)
            .padding(.bottom, 4)

            ForEach(group.items.indices, id: \.self) { index in
                let record = group.items[index]
                recordRow(record, palette: palette)
                if index < group.items.count - 1 {
                    Divider().overlay(palette.border)
                }
            }
        }
    }

    private func recordRow(_ record: BookRecordView, palette: ThemePalette) -> some View {
        let editable = canEditRow(record)
        let tint = typeTint(record, palette: palette)
        return HStack(alignment: .center, spacing: 10) {
            Text(catText(record))
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(tint)
                .padding(.horizontal, 7)
                .padding(.vertical, 2)
                .background(tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                .lineLimit(1)

            VStack(alignment: .leading, spacing: 3) {
                Text((record.remark?.isEmpty == false ? record.remark : record.category) ?? "")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                HStack(spacing: 6) {
                    if let creator = record.creatorName, !creator.isEmpty {
                        Text(creator)
                    }
                    Text(accountText(record))
                        .foregroundStyle(hasAccount(record) ? palette.textTertiary : palette.warning)
                        .lineLimit(1)
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
            }

            Spacer(minLength: 4)

            Text(amountText(record))
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(tint)
                .monospacedDigit()
                .lineLimit(1)

            HStack(spacing: 2) {
                if editable {
                    Button {
                        editorRequest = BookEditorRequest(record: record)
                    } label: {
                        Image(systemName: "pencil")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 26, height: 26)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("编辑")
                    Button {
                        pendingDelete = record
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.bookExpense)
                            .frame(width: 26, height: 26)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除")
                }
                Menu {
                    Button("复制摘要") { copySummary(record) }
                    if editable {
                        Button("编辑") { editorRequest = BookEditorRequest(record: record) }
                        Button("删除", role: .destructive) { pendingDelete = record }
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 26, height: 26)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("更多")
            }
        }
        .padding(.vertical, 9)
        .contextMenu {
            Button("复制摘要") { copySummary(record) }
            if editable {
                Button("编辑") { editorRequest = BookEditorRequest(record: record) }
                Button("删除", role: .destructive) { pendingDelete = record }
            }
        }
    }

    private func catsCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text("支出分类")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .padding(.bottom, 2)
                if catRows.isEmpty {
                    BookEmptyHint(text: "暂无数据")
                } else {
                    ForEach(catRows, id: \.category) { row in
                        BookCategoryBarRow(
                            name: row.category,
                            amountText: bookMoney(row.total),
                            share: row.share,
                            tint: palette.bookExpense
                        )
                    }
                }
            }
        }
    }

    // MARK: 行内口径

    private func canEditRow(_ record: BookRecordView) -> Bool {
        access.canWrite && (access.canManage || record.createdBy == access.userId)
    }

    private func catText(_ record: BookRecordView) -> String {
        if record.type == "INCOME" { return "收入" }
        if record.type == "TRANSFER" { return "转账" }
        return record.category ?? ""
    }

    private func typeTint(_ record: BookRecordView, palette: ThemePalette) -> Color {
        switch record.type {
        case "INCOME": return palette.bookIncome
        case "TRANSFER": return palette.warning
        default: return palette.bookExpense
        }
    }

    private func amountText(_ record: BookRecordView) -> String {
        let prefix: String
        switch record.type {
        case "EXPENSE": prefix = "-"
        case "INCOME": prefix = "+"
        default: prefix = ""
        }
        return "\(prefix)\(bookMoney(record.amount))"
    }

    private func hasAccount(_ record: BookRecordView) -> Bool {
        if record.type == "TRANSFER" {
            return record.fromAccountId != nil || record.toAccountId != nil
        }
        return record.accountId != nil
    }

    private func accountText(_ record: BookRecordView) -> String {
        if record.type == "TRANSFER" {
            let from = (record.fromAccountName?.isEmpty == false) ? record.fromAccountName! : "账户外"
            let to = (record.toAccountName?.isEmpty == false) ? record.toAccountName! : "账户外"
            return "\(from) → \(to)"
        }
        if let name = record.accountName, !name.isEmpty { return name }
        return "未归属"
    }

    private func copySummary(_ record: BookRecordView) {
        var parts: [String] = [record.recordDate ?? "", catText(record), amountText(record)]
        if let remark = record.remark, !remark.isEmpty { parts.append(remark) }
        if hasAccount(record) { parts.append(accountText(record)) }
        let text = parts.filter { !$0.isEmpty }.joined(separator: " · ")
        if text.isEmpty {
            env.showMobileToast("复制失败，请手动复制", style: .error)
            return
        }
        UIPasteboard.general.string = text
        env.showMobileToast("已复制", style: .success)
    }
}

// MARK: - 预算卡（对应 Web budget/BudgetPanel.vue）

private struct BookBudgetPanelView: View {
    @Environment(AppEnvironment.self) private var env
    let data: BookBudgetResponse?
    let readonly: Bool
    let onManage: () -> Void

    private var items: [BookBudgetItem] { data?.items ?? [] }
    private var total: BookBudgetTotal { data?.total ?? BookBudgetTotal(budget: 0, spent: 0, remaining: 0, ratio: 0, over: false) }
    private var overCount: Int { data?.overCount ?? 0 }
    private var unbudgeted: Double { data?.unbudgeted ?? 0 }

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .center, spacing: 8) {
                    Text("本月预算")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 6)
                    if !readonly {
                        Button("管理预算", action: onManage)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .buttonStyle(.plain)
                    }
                }
                if overCount > 0 {
                    HStack(spacing: 4) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .font(.system(size: 11))
                        Text("\(overCount) 个分类超过预算")
                            .font(.system(size: 12))
                    }
                    .foregroundStyle(palette.bookExpense)
                    .padding(.top, 6)
                }
                if items.isEmpty {
                    BookEmptyHint(text: "还没有预算，设置后可按分类看花费进度")
                } else {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text("本月合计")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                        Spacer(minLength: 4)
                        Text("¥\(bookMoney(total.spent)) / ¥\(bookMoney(total.budget))")
                            .font(.system(size: 13, weight: total.over == true ? .semibold : .regular))
                            .foregroundStyle(total.over == true ? palette.bookExpense : palette.textSecondary)
                            .monospacedDigit()
                    }
                    .padding(.top, 6)
                    BookProgressBar(value: total.ratio ?? 0, tint: total.over == true ? palette.bookExpense : palette.brand)
                        .padding(.top, 6)
                    ForEach(items) { item in
                        budgetItemView(item, palette: palette)
                    }
                }
                if unbudgeted > 0 {
                    Text("另有 ¥\(bookMoney(unbudgeted)) 支出未设预算")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 8)
                }
            }
        }
    }

    private func budgetItemView(_ item: BookBudgetItem, palette: ThemePalette) -> some View {
        let over = item.over == true
        return VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(item.category ?? "")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                Text("¥\(bookMoney(item.spent)) / ¥\(bookMoney(item.amount))")
                    .font(.system(size: 12))
                    .foregroundStyle(over ? palette.bookExpense : palette.textSecondary)
                    .monospacedDigit()
            }
            BookProgressBar(value: item.ratio ?? 0, tint: over ? palette.bookExpense : palette.brand)
                .padding(.top, 6)
                .padding(.bottom, 3)
            Text(over ? "超支 ¥\(bookMoney(item.excess))" : "剩余 ¥\(bookMoney(item.remaining))")
                .font(.system(size: 11))
                .foregroundStyle(over ? palette.bookExpense : palette.textTertiary)
                .monospacedDigit()
        }
        .padding(.top, 10)
    }
}

// MARK: - 月度选择（原生月历）

private struct BookMonthPickerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Binding var month: String

    @State private var year: Int
    private let currentMonth = IhomyFormat.monthKey()

    init(month: Binding<String>) {
        _month = month
        let parts = month.wrappedValue.split(separator: "-")
        let y = parts.count > 0 ? (Int(parts[0]) ?? Calendar.current.component(.year, from: Date())) : Calendar.current.component(.year, from: Date())
        _year = State(initialValue: y)
    }

    private var selectedMonthNumber: Int {
        let parts = month.split(separator: "-")
        if parts.count == 2, let y = Int(parts[0]), let m = Int(parts[1]), y == year { return m }
        return 0
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    HStack(spacing: 16) {
                        Button {
                            year -= 1
                        } label: {
                            Image(systemName: "chevron.left")
                                .frame(width: 34, height: 34)
                                .foregroundStyle(palette.textSecondary)
                        }
                        .buttonStyle(.plain)
                        Text("\(year) 年")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .monospacedDigit()
                        Button {
                            year += 1
                        } label: {
                            Image(systemName: "chevron.right")
                                .frame(width: 34, height: 34)
                                .foregroundStyle(palette.textSecondary)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.top, 8)

                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
                        ForEach(1...12, id: \.self) { monthNumber in
                            let value = String(format: "%04d-%02d", year, monthNumber)
                            let active = selectedMonthNumber == monthNumber
                            Button {
                                month = value
                                dismiss()
                            } label: {
                                Text("\(monthNumber) 月")
                                    .font(.system(size: 14, weight: active ? .semibold : .regular))
                                    .foregroundStyle(active ? palette.brand : palette.text)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(
                                        active ? palette.brand.opacity(0.12) : palette.card,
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

                    Button("回到本月") {
                        month = currentMonth
                        dismiss()
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("选择月份")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

// MARK: - 记一笔弹窗（对应 BookDaily 内部 el-dialog）

private struct BookRecordEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let record: BookRecordView?
    let accounts: [BookAccountItem]
    let voice: Bool
    let onSaved: () -> Void

    @State private var type: String
    @State private var amountText: String
    @State private var recordDate: String
    @State private var accountId: Int64?
    @State private var fromAccountId: Int64?
    @State private var toAccountId: Int64?
    @State private var category: String
    @State private var remark: String
    @State private var saving = false
    @State private var formError: String?

    init(record: BookRecordView?, accounts: [BookAccountItem], voice: Bool = false, onSaved: @escaping () -> Void) {
        self.record = record
        self.accounts = accounts
        self.voice = voice
        self.onSaved = onSaved
        _type = State(initialValue: record?.type ?? "EXPENSE")
        _amountText = State(initialValue: record.map { bookNumText($0.amount) } ?? "")
        _recordDate = State(initialValue: (record?.recordDate?.isEmpty == false) ? String(record!.recordDate!.prefix(10)) : IhomyFormat.todayISO())
        _accountId = State(initialValue: record?.accountId)
        _fromAccountId = State(initialValue: record?.fromAccountId)
        _toAccountId = State(initialValue: record?.toAccountId)
        _category = State(initialValue: record?.category ?? "其他")
        _remark = State(initialValue: record?.remark ?? "")
    }

    private var accountItems: [(value: Int64?, label: String)] {
        var items: [(value: Int64?, label: String)] = [(value: nil, label: "不挂账户")]
        for account in accounts {
            items.append((value: account.id, label: account.name))
        }
        return items
    }

    private var fromItems: [(value: Int64?, label: String)] {
        var items: [(value: Int64?, label: String)] = [(value: nil, label: "账户外")]
        for account in accounts {
            items.append((value: account.id, label: account.name))
        }
        return items
    }

    private var dateBinding: Binding<Date> {
        Binding(
            get: { IhomyDate.date(recordDate) ?? Date() },
            set: { recordDate = IhomyDate.string($0) }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        let compact = env.layout.isMobileLayout
        let fields = compact ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let formError {
                        ErrorBanner(message: formError)
                    }
                    if voice && record == nil {
                        BookVoiceEntry { draft in
                            type = draft.type
                            amountText = bookNumText(draft.amount)
                            remark = draft.note
                            category = draft.category
                            formError = nil
                        }
                    }
                    BookFormField(label: "类型") {
                        Picker("类型", selection: $type) {
                            Text("支出").tag("EXPENSE")
                            Text("收入").tag("INCOME")
                            Text("转账").tag("TRANSFER")
                        }
                        .pickerStyle(.segmented)
                    }
                    fields {
                        BookNumberField(
                            label: "金额",
                            placeholder: "0.00",
                            entryStep: 10,
                            text: $amountText
                        )
                        BookFormField(label: "日期") {
                            HStack {
                                DatePicker("", selection: dateBinding, displayedComponents: .date)
                                    .labelsHidden()
                                    .datePickerStyle(.compact)
                                Spacer(minLength: 0)
                            }
                            .bookEditorInput(palette)
                        }
                    }
                    if type == "TRANSFER" {
                        fields {
                            BookFormField(label: "转出账户") {
                                BookChoiceMenu(selection: $fromAccountId, items: fromItems, placeholder: "账户外")
                                    .bookEditorInput(palette)
                            }
                            BookFormField(label: "转入账户") {
                                BookChoiceMenu(selection: $toAccountId, items: fromItems, placeholder: "账户外")
                                    .bookEditorInput(palette)
                            }
                        }
                    } else {
                        BookFormField(label: "账户") {
                            BookChoiceMenu(selection: $accountId, items: accountItems, placeholder: "不挂账户")
                                .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "分类") {
                        BookCategoryInput(text: $category, placeholder: "选择或输入")
                    }
                    BookFormField(label: "备注") {
                        TextField("如：周末买菜（可选）", text: $remark)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                }
                .padding(16)
            }
            .disabled(saving)
            .ihomyPageBackground(palette)
            .navigationTitle(record == nil ? "记一笔" : "编辑账目")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }.disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await save() }
                    } label: {
                        if saving {
                            ProgressView()
                        } else {
                            Text("保存").fontWeight(.semibold)
                        }
                    }
                    .disabled(saving)
                }
            }
        }
        .interactiveDismissDisabled(saving)
    }

    private func save() async {
        guard !saving else { return }
        let generation = env.session.sessionGeneration
        guard let amount = BookEntryMoney.parse(amountText) else {
            formError = "请填写正确金额，整数最多 8 位，小数最多 2 位"
            env.showMobileToast("请填写正确金额，整数最多 8 位，小数最多 2 位", style: .warning)
            return
        }
        let isTransfer = type == "TRANSFER"
        if isTransfer && fromAccountId == nil && toAccountId == nil {
            formError = "转账请至少选择转出或转入账户"
            env.showMobileToast("转账请至少选择转出或转入账户", style: .warning)
            return
        }
        if isTransfer && fromAccountId != nil && fromAccountId == toAccountId {
            formError = "转出与转入账户不能是同一个"
            env.showMobileToast("转出与转入账户不能是同一个", style: .warning)
            return
        }
        let trimmedCategory = category.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedRemark = remark.trimmingCharacters(in: .whitespacesAndNewlines)
        if let message = BookEntryMoney.fieldError(category: trimmedCategory, remark: trimmedRemark) {
            formError = message
            env.showMobileToast(message, style: .warning)
            return
        }
        let payload = BookRequest(
            type: type,
            amount: amount,
            category: trimmedCategory.isEmpty ? "其他" : trimmedCategory,
            remark: trimmedRemark,
            recordDate: recordDate,
            accountId: isTransfer ? nil : accountId,
            fromAccountId: isTransfer ? fromAccountId : nil,
            toAccountId: isTransfer ? toAccountId : nil
        )
        saving = true
        defer { saving = false }
        formError = nil
        do {
            if let record {
                try await env.api.putVoid("/book/\(record.id)", body: payload)
            } else {
                try await env.api.postVoid("/book", body: payload)
            }
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            env.showMobileToast("保存成功", style: .success)
            dismiss()
            onSaved()
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            let message = apiMessage(error)
            formError = message
            env.showMobileToast(message, style: .error)
        }
    }
}

// MARK: - 账户管理弹窗（对应 accounts/AccountManagerDialog.vue）

private struct BookAccountManagerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var loading = false
    @State private var rows: [BookAccountItem] = []
    @State private var editorRequest: BookAccountEditorRequest?
    @State private var pendingDelete: BookAccountItem?
    @State private var loadError: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .center, spacing: 10) {
                        Text("共 \(rows.count) 个账户")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 6)
                        Button("新增账户") {
                            editorRequest = BookAccountEditorRequest(account: nil)
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    }
                    if let loadError {
                        ErrorBanner(message: loadError) { Task { await load() } }
                    }
                    if loading && rows.isEmpty {
                        LoadingBlock()
                    } else if rows.isEmpty {
                        VStack(spacing: 10) {
                            EmptyStateView(icon: "creditcard", title: "还没有账户，先建一个吧")
                            Button("新建第一个账户") {
                                editorRequest = BookAccountEditorRequest(account: nil)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                        .frame(maxWidth: .infinity)
                    } else {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(rows.indices, id: \.self) { index in
                                    let account = rows[index]
                                    accountRow(account, palette: palette)
                                    if index < rows.count - 1 {
                                        Divider().overlay(palette.border)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("账户管理")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task { await load() }
            .refreshable { await load() }
            .sheet(item: $editorRequest) { request in
                BookAccountEditorSheet(account: request.account) {
                    Task {
                        await load()
                        onSaved()
                    }
                }
            }
            .confirmationDialog(
                "删除确认",
                isPresented: Binding(
                    get: { pendingDelete != nil },
                    set: { if !$0 { pendingDelete = nil } }
                ),
                titleVisibility: .visible,
                presenting: pendingDelete
            ) { account in
                Button("删除", role: .destructive) {
                    Task { await performDelete(account) }
                }
                Button("取消", role: .cancel) {}
            } message: { account in
                Text("确定删除账户「\(account.name)」吗？")
            }
        }
    }

    private func accountRow(_ account: BookAccountItem, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(account.name)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Text(BookLedgerUtil.accountTypeLabel(account.accountType))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
                HStack(spacing: 8) {
                    if let institution = account.institution, !institution.isEmpty {
                        Text(institution)
                    }
                    if let tail = account.cardTail, !tail.isEmpty {
                        Text("尾号 \(tail)")
                    }
                    if let note = account.note, !note.isEmpty {
                        Text(note).lineLimit(1)
                    }
                }
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
                .lineLimit(1)
                HStack(spacing: 12) {
                    Text("期初 \(bookMoney(account.initialBalance))")
                    Text("余额 \(bookMoney(account.balance))")
                        .foregroundStyle((account.balance ?? 0) < 0 ? palette.bookExpense : palette.textSecondary)
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .monospacedDigit()
            }
            Spacer(minLength: 6)
            Button {
                editorRequest = BookAccountEditorRequest(account: account)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑账户")
            Button {
                pendingDelete = account
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.bookExpense)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除账户")
        }
        .padding(.vertical, 10)
    }

    private func load() async {
        loading = true
        do {
            let list: [BookAccountItem] = try await env.api.get("/book/accounts")
            rows = list
            loadError = nil
        } catch {
            loadError = apiMessage(error)
        }
        loading = false
    }

    private func performDelete(_ account: BookAccountItem) async {
        do {
            try await env.api.deleteVoid("/book/accounts/\(account.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

private struct BookAccountEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let account: BookAccountItem?
    let onSaved: () -> Void

    @State private var name: String
    @State private var accountType: String
    @State private var institution: String
    @State private var cardTail: String
    @State private var initialBalanceText: String
    @State private var note: String
    @State private var saving = false
    @State private var formError: String?

    init(account: BookAccountItem?, onSaved: @escaping () -> Void) {
        self.account = account
        self.onSaved = onSaved
        _name = State(initialValue: account?.name ?? "")
        _accountType = State(initialValue: account?.accountType ?? "BANK")
        _institution = State(initialValue: account?.institution ?? "")
        _cardTail = State(initialValue: account?.cardTail ?? "")
        _initialBalanceText = State(initialValue: bookNumText(account?.initialBalance ?? 0))
        _note = State(initialValue: account?.note ?? "")
    }

    private var typeItems: [(value: String, label: String)] {
        BookLedgerUtil.accountTypes.map { (value: $0, label: BookLedgerUtil.accountTypeLabel($0)) }
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let formError {
                        ErrorBanner(message: formError)
                    }
                    BookFormField(label: "账户名称", required: true) {
                        TextField("如：招行工资卡", text: $name)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    HStack(alignment: .top, spacing: 12) {
                        BookFormField(label: "类型") {
                            BookChoiceMenu(selection: $accountType, items: typeItems)
                                .bookEditorInput(palette)
                        }
                        BookFormField(label: "卡号尾号") {
                            TextField("后四位（可选）", text: $cardTail)
                                .textFieldStyle(.plain)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "开户行/平台") {
                        TextField("如：招商银行（可选）", text: $institution)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookNumberField(label: "期初余额", placeholder: "0.00", text: $initialBalanceText)
                    BookFormField(label: "备注") {
                        TextField("如：家庭日常开销（可选）", text: $note)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(account == nil ? "新增账户" : "编辑账户")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await save() }
                    } label: {
                        if saving { ProgressView() } else { Text("保存").fontWeight(.semibold) }
                    }
                    .disabled(saving)
                }
            }
        }
    }

    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            formError = "请填写账户名称"
            env.showMobileToast("请填写账户名称", style: .warning)
            return
        }
        let payload = BookAccountRequest(
            name: trimmed,
            accountType: accountType,
            institution: institution.isEmpty ? nil : institution,
            cardTail: cardTail.isEmpty ? nil : cardTail,
            initialBalance: bookParseNumber(initialBalanceText) ?? 0,
            note: note.isEmpty ? nil : note
        )
        saving = true
        formError = nil
        do {
            if let account {
                try await env.api.putVoid("/book/accounts/\(account.id)", body: payload)
            } else {
                try await env.api.postVoid("/book/accounts", body: payload)
            }
            env.showMobileToast("保存成功", style: .success)
            dismiss()
            onSaved()
        } catch {
            let message = apiMessage(error)
            formError = message
            env.showMobileToast(message, style: .error)
        }
        saving = false
    }
}

// MARK: - 预算管理弹窗（对应 budget/BudgetManagerDialog.vue）

private struct BookBudgetManagerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var loading = false
    @State private var rows: [BookBudgetItem] = []
    @State private var editorRequest: BookBudgetEditorRequest?
    @State private var pendingDelete: BookBudgetItem?
    @State private var loadError: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .center, spacing: 10) {
                        Text("共 \(rows.count) 个分类")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 6)
                        Button("新增预算") {
                            editorRequest = BookBudgetEditorRequest(item: nil)
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    }
                    if let loadError {
                        ErrorBanner(message: loadError) { Task { await load() } }
                    }
                    if loading && rows.isEmpty {
                        LoadingBlock()
                    } else if rows.isEmpty {
                        VStack(spacing: 10) {
                            EmptyStateView(icon: "chart.bar", title: "还没有预算，设置后可按分类看花费进度")
                            Button("设置第一个预算") {
                                editorRequest = BookBudgetEditorRequest(item: nil)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                        .frame(maxWidth: .infinity)
                    } else {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(rows.indices, id: \.self) { index in
                                    let item = rows[index]
                                    budgetRow(item, palette: palette)
                                    if index < rows.count - 1 {
                                        Divider().overlay(palette.border)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("预算管理")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task { await load() }
            .refreshable { await load() }
            .sheet(item: $editorRequest) { request in
                BookBudgetEditorSheet(item: request.item) {
                    Task {
                        await load()
                        onSaved()
                    }
                }
            }
            .confirmationDialog(
                "删除确认",
                isPresented: Binding(
                    get: { pendingDelete != nil },
                    set: { if !$0 { pendingDelete = nil } }
                ),
                titleVisibility: .visible,
                presenting: pendingDelete
            ) { item in
                Button("删除", role: .destructive) {
                    Task { await performDelete(item) }
                }
                Button("取消", role: .cancel) {}
            } message: { item in
                Text("确定删除「\(item.category ?? "")」的预算吗？")
            }
        }
    }

    private func budgetRow(_ item: BookBudgetItem, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(item.category ?? "")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                HStack(spacing: 8) {
                    Text("每月 ¥\(bookMoney(item.amount))")
                        .monospacedDigit()
                    if let note = item.note, !note.isEmpty {
                        Text(note).lineLimit(1)
                    }
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            }
            Spacer(minLength: 6)
            Button {
                editorRequest = BookBudgetEditorRequest(item: item)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑预算")
            Button {
                pendingDelete = item
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.bookExpense)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除预算")
        }
        .padding(.vertical, 10)
    }

    private func load() async {
        loading = true
        do {
            let response: BookBudgetResponse = try await env.api.get("/book/budget")
            rows = response.items
            loadError = nil
        } catch {
            loadError = apiMessage(error)
        }
        loading = false
    }

    private func performDelete(_ item: BookBudgetItem) async {
        do {
            try await env.api.deleteVoid("/book/budget/\(item.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

private struct BookBudgetEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: BookBudgetItem?
    let onSaved: () -> Void

    @State private var category: String
    @State private var amountText: String
    @State private var note: String
    @State private var saving = false
    @State private var formError: String?

    init(item: BookBudgetItem?, onSaved: @escaping () -> Void) {
        self.item = item
        self.onSaved = onSaved
        _category = State(initialValue: item?.category ?? "其他")
        _amountText = State(initialValue: item.map { bookNumText($0.amount) } ?? "")
        _note = State(initialValue: item?.note ?? "")
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let formError {
                        ErrorBanner(message: formError)
                    }
                    BookFormField(label: "支出分类", required: true) {
                        BookCategoryInput(text: $category, placeholder: "选择或输入分类")
                    }
                    BookNumberField(
                        label: "每月预算",
                        required: true,
                        placeholder: "0.00",
                        step: 100,
                        minimum: 0.01,
                        text: $amountText
                    )
                    BookFormField(label: "备注") {
                        TextField("如：含外卖（可选）", text: $note)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(item == nil ? "新增预算" : "编辑预算")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await save() }
                    } label: {
                        if saving { ProgressView() } else { Text("保存").fontWeight(.semibold) }
                    }
                    .disabled(saving)
                }
            }
        }
    }

    private func save() async {
        let trimmedCategory = category.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCategory.isEmpty else {
            formError = "请选择支出分类"
            env.showMobileToast("请选择支出分类", style: .warning)
            return
        }
        guard let amount = bookParseNumber(amountText), amount > 0 else {
            formError = "请填写预算金额"
            env.showMobileToast("请填写预算金额", style: .warning)
            return
        }
        let payload = BookBudgetRequest(
            category: trimmedCategory,
            amount: BookLedgerUtil.round2(amount),
            note: note.isEmpty ? nil : note
        )
        saving = true
        formError = nil
        do {
            if let item {
                try await env.api.putVoid("/book/budget/\(item.id)", body: payload)
            } else {
                try await env.api.postVoid("/book/budget", body: payload)
            }
            env.showMobileToast("保存成功", style: .success)
            dismiss()
            onSaved()
        } catch {
            let message = apiMessage(error)
            formError = message
            env.showMobileToast(message, style: .error)
        }
        saving = false
    }
}
