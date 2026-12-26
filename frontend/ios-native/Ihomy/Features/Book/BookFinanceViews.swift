import SwiftUI
import Combine

// MARK: - 理财页签（对应 Web views/book/finance/FinancePanel.vue + FinanceCard/Calendar/Editor/Redeem）

private struct FinanceEditorTarget: Identifiable {
    let id = UUID()
    let product: FinanceProduct?
}

private struct FinanceRedeemTarget: Identifiable {
    let id = UUID()
    let product: FinanceProduct
}

private struct FinanceStatusChip: Identifiable {
    let value: String
    let label: String
    let count: Int
    var id: String { value }
}

private struct FinanceFormProduct {
    let id: Int64
    let name: String
    let productType: String
    let principal: Double?
    let annualRate: Double?
    let interestMode: String
    let dayCount: Int
    let termMonths: Int?
    let startDate: String?
    let endDate: String?
}

private func financeCalcProduct(_ form: FinanceFormProduct) -> FinanceProduct {
    FinanceProduct(
        id: form.id,
        name: form.name,
        productType: form.productType,
        institution: nil,
        accountId: nil,
        accountName: nil,
        principal: form.principal,
        annualRate: form.annualRate,
        interestMode: form.interestMode,
        dayCount: form.dayCount,
        termMonths: form.termMonths,
        startDate: form.startDate,
        endDate: form.endDate,
        status: nil,
        redeemDate: nil,
        redeemAmount: nil,
        actualInterest: nil,
        interestBooked: nil,
        investBooked: nil,
        redeemBooked: nil,
        investRecordId: nil,
        redeemRecordId: nil,
        interestRecordId: nil,
        riskLevel: nil,
        note: nil,
        createdBy: nil,
        createdByName: nil,
        createdAt: nil,
        updatedAt: nil
    )
}

struct BookFinanceView: View {
    @Environment(AppEnvironment.self) private var env
    let access: BookAccess

    @State private var loading = false
    @State private var rows: [FinanceProduct] = []
    @State private var accounts: [BookAccountItem] = []
    @State private var status = "HOLDING"
    @State private var loadError: String?
    @State private var loadSequence = 0
    @State private var today = IhomyFormat.todayISO()

    @State private var editorTarget: FinanceEditorTarget?
    @State private var redeemTarget: FinanceRedeemTarget?
    @State private var pendingDelete: FinanceProduct?

    private let minuteTimer = Timer.publish(every: 60, on: .main, in: .common).autoconnect()

    private var summary: FinancePortfolioSummary {
        BookFinanceEngine.summarizePortfolio(rows, today: today)
    }

    private var statusChips: [FinanceStatusChip] {
        var holding = 0
        var matured = 0
        var redeemed = 0
        for product in rows {
            switch BookFinanceEngine.derivedStatus(product, today: today) {
            case "HOLDING": holding += 1
            case "MATURED": matured += 1
            case "REDEEMED": redeemed += 1
            default: break
            }
        }
        return [
            FinanceStatusChip(value: "HOLDING", label: "持有中", count: holding),
            FinanceStatusChip(value: "MATURED", label: "已到期", count: matured),
            FinanceStatusChip(value: "REDEEMED", label: "已赎回", count: redeemed),
            FinanceStatusChip(value: "ALL", label: "全部", count: rows.count),
        ]
    }

    private var visibleRows: [FinanceProduct] {
        let filtered: [FinanceProduct]
        if status == "ALL" {
            filtered = rows
        } else {
            filtered = rows.filter { BookFinanceEngine.derivedStatus($0, today: today) == status }
        }
        let indexed = Array(filtered.enumerated())
        return indexed.sorted { lhs, rhs in
            let rankA = rankOf(BookFinanceEngine.derivedStatus(lhs.element, today: today))
            let rankB = rankOf(BookFinanceEngine.derivedStatus(rhs.element, today: today))
            if rankA != rankB { return rankA < rankB }
            let dateA = (lhs.element.endDate?.isEmpty == false) ? lhs.element.endDate! : "9999-12-31"
            let dateB = (rhs.element.endDate?.isEmpty == false) ? rhs.element.endDate! : "9999-12-31"
            if dateA != dateB { return dateA < dateB }
            return lhs.offset < rhs.offset
        }.map { $0.element }
    }

    private func rankOf(_ status: String) -> Int {
        switch status {
        case "HOLDING": return 0
        case "MATURED": return 1
        case "REDEEMED": return 2
        case "CANCELLED": return 3
        default: return 9
        }
    }

    private func canEditRow(_ product: FinanceProduct) -> Bool {
        guard access.canWrite else { return false }
        if access.canManage { return true }
        return product.createdBy == env.session.user?.id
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
                    if loading && rows.isEmpty {
                        LoadingBlock()
                    } else if rows.isEmpty && loadError == nil {
                        VStack(spacing: 10) {
                            EmptyStateView(icon: "chart.bar", title: "还没有理财，先记一笔吧")
                            if access.canWrite {
                                Button("记一笔理财") {
                                    editorTarget = FinanceEditorTarget(product: nil)
                                }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.top, 20)
                    } else if rows.isEmpty && loadError != nil {
                        EmptyView()
                    } else {
                        kpiGrid(palette: palette)
                        BookFinanceCalendarView(rows: rows, today: today)
                        if visibleRows.isEmpty {
                            EmptyStateView(icon: "line.3.horizontal.decrease.circle", title: "该状态下暂无理财")
                                .frame(maxWidth: .infinity)
                                .padding(.top, 20)
                        } else {
                            productGrid(palette: palette)
                        }
                    }
                }
            }
            .bookPageContent(isMobile: env.layout.isMobileLayout)
        }
        .ihomyPageBackground(palette)
        .task(id: "\(env.session.isLoggedIn)|\(env.session.familyScopeKey)") {
            if env.session.isLoggedIn {
                today = IhomyFormat.todayISO()
                await load()
            }
        }
        .onReceive(minuteTimer) { _ in
            let next = IhomyFormat.todayISO()
            if next != today { today = next }
        }
        .refreshable {
            today = IhomyFormat.todayISO()
            await load()
        }
        .sheet(item: $editorTarget) { target in
            FinanceEditorSheet(product: target.product, accounts: accounts) {
                Task { await load() }
            }
        }
        .sheet(item: $redeemTarget) { target in
            FinanceRedeemSheet(product: target.product) {
                Task { await load() }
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
        ) { product in
            Button("删除", role: .destructive) {
                Task { await remove(product) }
            }
            Button("取消", role: .cancel) { pendingDelete = nil }
        } message: { product in
            Text("确定删除理财「\(product.name)」吗？")
        }
    }

    @ViewBuilder
    private func toolbar(palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(statusChips) { chip in
                        let active = status == chip.value
                        Button {
                            status = chip.value
                        } label: {
                            HStack(spacing: 6) {
                                Text(chip.label)
                                if chip.count != 0 {
                                    Text("\(chip.count)")
                                        .font(.system(size: 11))
                                        .monospacedDigit()
                                        .opacity(0.75)
                                }
                            }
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
                ProgressView().controlSize(.small)
            }
            if access.canWrite {
                Button("记一笔理财") {
                    editorTarget = FinanceEditorTarget(product: nil)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
    }

    @ViewBuilder
    private func kpiGrid(palette: ThemePalette) -> some View {
        let s = summary
        let columns = Array(
            repeating: GridItem(.flexible(), spacing: 12),
            count: env.layout.isMobileLayout ? 2 : 4
        )
        LazyVGrid(columns: columns, alignment: .leading, spacing: 12) {
            BookKpiCard(
                label: "持仓本金",
                value: "¥\(bookMoney(s.holdingPrincipal))",
                subline: s.dueSoonCount > 0
                    ? "持仓 \(s.holdingCount) 笔 · \(s.dueSoonCount) 笔 30 天内到期"
                    : "持仓 \(s.holdingCount) 笔"
            )
            BookKpiCard(
                label: "已计提收益",
                value: "+\(bookMoney(s.accrued))",
                valueTint: palette.bookIncome,
                subline: "预期利息 ¥\(bookMoney(s.expected))"
            )
            BookKpiCard(
                label: "已实现收益",
                value: "\(s.realized < 0 ? "" : "+")\(bookMoney(s.realized))",
                valueTint: s.realized < 0 ? palette.bookExpense : palette.bookIncome
            )
            BookKpiCard(
                label: "加权年化",
                value: s.weightedRate == nil ? "—" : "\(bookNumText(s.weightedRate, maxFraction: 4))%",
                subline: "持仓 \(s.holdingCount) 笔"
            )
        }
    }

    @ViewBuilder
    private func productGrid(palette: ThemePalette) -> some View {
        let columns: [GridItem] = env.layout.isMobileLayout
            ? [GridItem(.flexible(), spacing: 14)]
            : [GridItem(.adaptive(minimum: 320), spacing: 14, alignment: .top)]
        LazyVGrid(columns: columns, alignment: .leading, spacing: 14) {
            ForEach(visibleRows) { product in
                BookFinanceCardView(
                    product: product,
                    canEdit: canEditRow(product),
                    today: today,
                    onEdit: { editorTarget = FinanceEditorTarget(product: product) },
                    onRedeem: { redeemTarget = FinanceRedeemTarget(product: product) },
                    onRemove: { pendingDelete = product }
                )
            }
        }
    }

    private func load() async {
        guard env.session.isLoggedIn else { return }
        let sequence = loadSequence + 1
        loadSequence = sequence
        loading = true
        loadError = nil
        do {
            async let listRequest: [FinanceProduct] = env.api.get("/finance/list")
            async let accountRequest: [BookAccountItem] = env.api.get("/book/accounts")
            let (list, accountList) = try await (listRequest, accountRequest)
            guard sequence == loadSequence else { return }
            rows = list
            accounts = accountList
            loadError = nil
        } catch {
            guard sequence == loadSequence else { return }
            if rows.isEmpty {
                loadError = apiMessage(error)
            }
        }
        if sequence == loadSequence {
            loading = false
        }
    }

    private func remove(_ product: FinanceProduct) async {
        pendingDelete = nil
        do {
            try await env.api.deleteVoid("/finance/\(product.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 产品卡

private struct BookFinanceCardView: View {
    @Environment(AppEnvironment.self) private var env
    let product: FinanceProduct
    let canEdit: Bool
    let today: String
    let onEdit: () -> Void
    let onRedeem: () -> Void
    let onRemove: () -> Void

    private var status: String { BookFinanceEngine.derivedStatus(product, today: today) }
    private var isRedeemed: Bool { status == "REDEEMED" }
    private var canRedeem: Bool { status == "HOLDING" || status == "MATURED" }

    private var endDate: String? { BookFinanceEngine.endDateOf(product) }
    private var openEnded: Bool { endDate == nil }
    private var total: Int { BookFinanceEngine.totalDays(product) ?? 0 }
    private var held: Int { BookFinanceEngine.heldDays(product, today: today) }
    private var progress: Double {
        (BookFinanceEngine.progressPct(product, today: today) * 10).rounded() / 10
    }
    private var hasRate: Bool { product.annualRate != nil }

    private var rateText: String {
        guard let rate = product.annualRate else { return "浮动收益" }
        return "\(bookNumText(rate, maxFraction: 4))%"
    }

    private var statusTint: Color {
        let palette = env.theme.palette
        switch status {
        case "HOLDING": return palette.brand
        case "MATURED": return palette.warning
        case "REDEEMED": return palette.green
        default: return palette.textSecondary
        }
    }

    private var daysText: String {
        if total > 0 {
            return "\(held) / \(total) 天"
        }
        return "已持有 \(held) 天"
    }

    private func optionMoney(_ value: Double?) -> String {
        guard let value else { return "浮动收益" }
        return "¥\(bookMoney(value))"
    }

    private var expectedText: String { optionMoney(BookFinanceEngine.expectedInterest(product)) }
    private var accruedText: String { optionMoney(BookFinanceEngine.accruedInterest(product, today: today)) }

    private var maturityText: String {
        optionMoney(BookFinanceEngine.maturityAmount(product))
    }

    private var currentText: String {
        guard let accrued = BookFinanceEngine.accruedInterest(product, today: today),
              let principal = product.principal, principal.isFinite else { return "—" }
        return "¥\(bookMoney(BookLedgerUtil.round2(principal + accrued)))"
    }

    private var interestValue: Double {
        BookFinanceEngine.actualInterest(product) ?? 0
    }

    private var remain: Int? {
        BookFinanceEngine.remainingDays(product, today: today)
    }

    private var overdue: Bool {
        if let remain { return remain < 0 }
        return false
    }

    private var remainText: String {
        guard let left = remain else { return "" }
        if left > 0 { return "剩 \(left) 天" }
        if left == 0 { return "今天到期" }
        return "已过期 \(-left) 天"
    }

    private var investBooked: Bool { product.investBooked == true }
    private var redeemBooked: Bool { product.redeemBooked == true }

    private var accountText: String {
        if product.accountId != nil {
            return "资金来源：\(product.accountName ?? "未关联账户")"
        }
        return "未关联账户"
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 10) {
            // 头部：名称 + 状态 + 类型/机构
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .center, spacing: 8) {
                    Text(product.name)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    TagChip(
                        text: BookFinanceEngine.statusLabel(status),
                        tint: statusTint,
                        wash: statusTint.opacity(0.12)
                    )
                    Spacer(minLength: 0)
                }
                HStack(spacing: 0) {
                    Text(BookFinanceEngine.typeLabel(product.productType))
                    if let institution = product.institution, !institution.isEmpty {
                        Text(" · \(institution)")
                    }
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
            }

            // 本金 + 年化
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text("¥\(bookMoney(product.principal ?? 0))")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(palette.text)
                    .monospacedDigit()
                Text(rateText)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.warning)
                    .monospacedDigit()
                Spacer(minLength: 0)
            }

            if isRedeemed {
                VStack(alignment: .leading, spacing: 4) {
                    infoRow("到账金额", value: product.redeemAmount == nil ? "—" : "¥\(bookMoney(product.redeemAmount))", tint: nil, palette: palette)
                    infoRow(
                        "实际收益",
                        value: "¥\(bookMoney(interestValue))",
                        tint: interestValue < 0 ? palette.bookExpense : palette.bookIncome,
                        palette: palette
                    )
                    infoRow("赎回日", value: product.redeemDate?.isEmpty == false ? product.redeemDate! : "—", tint: nil, palette: palette)
                }
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    if !openEnded {
                        HStack(spacing: 10) {
                            GeometryReader { proxy in
                                ZStack(alignment: .leading) {
                                    Capsule()
                                        .fill(Color(hex: 0x969696, opacity: 0.18))
                                    Capsule()
                                        .fill(
                                            LinearGradient(
                                                colors: [Color(hex: 0x7BB8FF), Color(hex: 0x4A8DF0)],
                                                startPoint: .leading,
                                                endPoint: .trailing
                                            )
                                        )
                                        .frame(width: max(0, min(proxy.size.width, proxy.size.width * max(0, min(100, progress)) / 100)))
                                }
                            }
                            .frame(height: 6)
                            Text(daysText)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .monospacedDigit()
                                .fixedSize()
                        }
                    } else {
                        Text(daysText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .monospacedDigit()
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        if !openEnded {
                            infoRow("预期利息", value: expectedText, tint: nil, palette: palette)
                        }
                        infoRow("已计提", value: accruedText, tint: nil, palette: palette)
                        infoRow(
                            openEnded ? "当前本息" : "到期本息",
                            value: openEnded ? currentText : maturityText,
                            tint: nil,
                            palette: palette
                        )
                    }
                }
                Text(dueLine)
                    .font(.system(size: 12))
                    .foregroundStyle(overdue ? palette.warning : palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            // 底部：来源、入账标签、操作
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 6) {
                    Text(accountText)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                    if product.accountId != nil {
                        TagChip(
                            text: investBooked ? "已转出" : "未记账",
                            tint: investBooked ? palette.green : palette.textSecondary,
                            wash: (investBooked ? palette.green : palette.textSecondary).opacity(0.12)
                        )
                    }
                    if redeemBooked {
                        TagChip(text: "已转回", tint: palette.green, wash: palette.green.opacity(0.12))
                    }
                    Spacer(minLength: 0)
                }
                if canEdit {
                    HStack(spacing: 6) {
                        Spacer(minLength: 0)
                        if canRedeem {
                            Button("赎回", action: onRedeem)
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                        Button("编辑", action: onEdit)
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                        Button {
                            onRemove()
                        } label: {
                            Text("删除").foregroundStyle(palette.danger)
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                    }
                }
            }
            .padding(.top, 8)
            .overlay(alignment: .top) {
                Rectangle()
                    .fill(palette.border)
                    .frame(height: 1)
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .opacity(isRedeemed ? 0.92 : 1)
    }

    private var dueLine: String {
        guard let endDate else {
            return hasRate ? "活期 · 无固定到期日" : "无固定到期日"
        }
        return "到期 \(endDate) · \(remainText)"
    }

    @ViewBuilder
    private func infoRow(_ key: String, value: String, tint: Color?, palette: ThemePalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text(key)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 0)
            Text(value)
                .font(.system(size: 13))
                .foregroundStyle(tint ?? palette.text)
                .monospacedDigit()
                .multilineTextAlignment(.trailing)
        }
    }
}

// MARK: - 到期日历

private struct BookFinanceCalendarView: View {
    @Environment(AppEnvironment.self) private var env
    let rows: [FinanceProduct]
    let today: String

    private var items: [FinanceMaturityItem] {
        BookFinanceEngine.upcomingMaturities(rows, today: today, windowDays: 90)
    }

    private func isSoon(_ item: FinanceMaturityItem) -> Bool {
        !item.overdue && item.daysLeft <= 7
    }

    private func daysText(_ item: FinanceMaturityItem) -> String {
        if item.daysLeft == 0 { return "今天到期" }
        if item.daysLeft < 0 { return "已过期 \(-item.daysLeft) 天" }
        return "还有 \(item.daysLeft) 天"
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(title: "到期日历")
            if items.isEmpty {
                BookEmptyHint(text: "未来 90 天没有到期的产品")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(items) { item in
                            let soon = isSoon(item)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.endDate)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                    .monospacedDigit()
                                Text(item.name)
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                HStack(alignment: .firstTextBaseline, spacing: 8) {
                                    Text("¥\(bookMoney(item.principal))")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.text)
                                        .monospacedDigit()
                                    Spacer(minLength: 0)
                                    Text(daysText(item))
                                        .font(.system(size: 12))
                                        .foregroundStyle(
                                            item.overdue ? palette.bookExpense : (soon ? palette.warning : palette.textSecondary)
                                        )
                                        .monospacedDigit()
                                        .fixedSize()
                                }
                            }
                            .frame(width: 168, alignment: .leading)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(
                                        item.overdue ? palette.bookExpense : (soon ? palette.warning : palette.border),
                                        lineWidth: 1
                                    )
                            )
                        }
                    }
                    .padding(.vertical, 1)
                }
            }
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
}

// MARK: - 新增 / 编辑理财

private struct FinanceEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let product: FinanceProduct?
    let accounts: [BookAccountItem]
    let onDone: () -> Void

    @State private var name: String
    @State private var productType: String
    @State private var institution: String
    @State private var accountId: Int64?
    @State private var principalText: String
    @State private var annualRateText: String
    @State private var interestMode: String
    @State private var dayCount: Int
    @State private var termMonthsText: String
    @State private var startDate: Date?
    @State private var endDate: Date?
    @State private var riskLevel: String
    @State private var note: String
    @State private var bookInvestTransfer: Bool
    @State private var saving = false

    init(product: FinanceProduct?, accounts: [BookAccountItem], onDone: @escaping () -> Void) {
        self.product = product
        self.accounts = accounts
        self.onDone = onDone
        _name = State(initialValue: product?.name ?? "")
        _productType = State(initialValue: product?.productType ?? "DEPOSIT")
        _institution = State(initialValue: product?.institution ?? "")
        _accountId = State(initialValue: product?.accountId)
        _principalText = State(initialValue: product?.principal.map { bookNumText($0) } ?? "")
        _annualRateText = State(initialValue: product?.annualRate.map { bookNumText($0, maxFraction: 4) } ?? "")
        _interestMode = State(initialValue: product?.interestMode ?? "BY_MONTH")
        _dayCount = State(initialValue: product?.dayCount == 360 ? 360 : 365)
        _termMonthsText = State(initialValue: product?.termMonths.map { String($0) } ?? "")
        if let startRaw = product?.startDate, !startRaw.isEmpty {
            _startDate = State(initialValue: IhomyDate.date(startRaw))
        } else if product == nil {
            _startDate = State(initialValue: Date())
        } else {
            _startDate = State(initialValue: nil)
        }
        if let endRaw = product?.endDate, !endRaw.isEmpty {
            _endDate = State(initialValue: IhomyDate.date(endRaw))
        } else {
            _endDate = State(initialValue: nil)
        }
        _riskLevel = State(initialValue: product?.riskLevel ?? "")
        _note = State(initialValue: product?.note ?? "")
        _bookInvestTransfer = State(initialValue: false)
    }

    private var isEdit: Bool { product != nil }

    private var productTypeItems: [(value: String, label: String)] {
        BookFinanceEngine.financeTypes.map { (value: $0, label: BookFinanceEngine.typeLabel($0)) }
    }
    private var modeItems: [(value: String, label: String)] {
        BookFinanceEngine.interestModes.map { (value: $0, label: BookFinanceEngine.modeLabel($0)) }
    }
    private var dayCountItems: [(value: Int, label: String)] {
        BookFinanceEngine.dayCounts.map { (value: $0, label: "\($0) 天") }
    }
    private var riskItems: [(value: String, label: String)] {
        var items: [(value: String, label: String)] = [(value: "", label: "可选")]
        for level in BookFinanceEngine.riskLevels {
            items.append((value: level, label: level))
        }
        return items
    }
    private var accountItems: [(value: Int64?, label: String)] {
        var items: [(value: Int64?, label: String)] = [(value: nil, label: "选择账户（可选）")]
        for account in accounts {
            items.append((value: account.id, label: account.name))
        }
        return items
    }

    private var formSeed: FinanceFormProduct {
        let termTrimmed = termMonthsText.trimmingCharacters(in: .whitespacesAndNewlines)
        return FinanceFormProduct(
            id: product?.id ?? 0,
            name: name,
            productType: productType,
            principal: bookParseNumber(principalText),
            annualRate: bookParseNumber(annualRateText),
            interestMode: interestMode,
            dayCount: dayCount,
            termMonths: termTrimmed.isEmpty ? nil : Int(termTrimmed),
            startDate: startDate.map { IhomyDate.string($0) },
            endDate: endDate.map { IhomyDate.string($0) }
        )
    }

    private var calcProduct: FinanceProduct {
        financeCalcProduct(formSeed)
    }

    private var trial: (interest: Double, maturity: Double, annualized: Double?)? {
        let principal = bookParseNumber(principalText) ?? 0
        guard principal > 0 else { return nil }
        let calc = calcProduct
        guard let interest = BookFinanceEngine.expectedInterest(calc) else { return nil }
        let maturity = BookFinanceEngine.maturityAmount(calc) ?? principal
        let days = BookFinanceEngine.totalDays(calc) ?? 0
        let annualized: Double?
        if days > 0 {
            let base = Double(BookFinanceEngine.dayCountOf(calc))
            annualized = ((interest / principal / (Double(days) / base)) * 10000).rounded() / 100
        } else {
            annualized = nil
        }
        return (interest, maturity, annualized)
    }

    private var derivedEnd: String? {
        if endDate != nil { return nil }
        return BookFinanceEngine.endDateOf(calcProduct)
    }

    private var minEndDate: Date {
        startDate ?? Date.distantPast
    }

    private var startBinding: Binding<Date> {
        Binding(
            get: { startDate ?? Date() },
            set: { startDate = $0 }
        )
    }

    private var endBinding: Binding<Date> {
        Binding(
            get: { endDate ?? startDate ?? Date() },
            set: { endDate = $0 }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    BookFormField(label: "产品名称", required: true) {
                        TextField("如：招行3年期大额存单", text: $name)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "产品类型") {
                        BookChoiceMenu(selection: $productType, items: productTypeItems)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "银行/平台") {
                        TextField("如：招商银行（可选）", text: $institution)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "资金账户") {
                        BookChoiceMenu(selection: $accountId, items: accountItems, placeholder: "选择账户（可选）")
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "本金", required: true) {
                        TextField("0.00", text: $principalText)
                            .keyboardType(.decimalPad)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "年化利率（%）", hint: "不填年化即为浮动收益（基金等）") {
                        TextField("浮动收益", text: $annualRateText)
                            .keyboardType(.decimalPad)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "计息方式") {
                        BookChoiceMenu(selection: $interestMode, items: modeItems)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "期限（月）") {
                        TextField("空 = 活期", text: $termMonthsText)
                            .keyboardType(.numberPad)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    if interestMode != "BY_MONTH" {
                        BookFormField(label: "计息基准") {
                            BookChoiceMenu(selection: $dayCount, items: dayCountItems)
                                .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "起息日", required: true) {
                        if startDate != nil {
                            HStack(spacing: 6) {
                                DatePicker("起息日", selection: startBinding, displayedComponents: .date)
                                    .labelsHidden()
                                    .datePickerStyle(.compact)
                                Spacer(minLength: 4)
                                Button {
                                    startDate = nil
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("清除起息日")
                            }
                            .bookEditorInput(palette)
                        } else {
                            Button("选择起息日") {
                                startDate = Date()
                            }
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "到期日", hint: derivedEnd.map { "留空按期限推算：\($0)" }) {
                        if endDate != nil {
                            HStack(spacing: 6) {
                                DatePicker("到期日", selection: endBinding, in: minEndDate..., displayedComponents: .date)
                                    .labelsHidden()
                                    .datePickerStyle(.compact)
                                Spacer(minLength: 4)
                                Button {
                                    endDate = nil
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("清除到期日")
                            }
                            .bookEditorInput(palette)
                        } else {
                            Button("选择到期日") {
                                endDate = startDate ?? Date()
                            }
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "风险等级") {
                        BookChoiceMenu(selection: $riskLevel, items: riskItems, placeholder: "可选")
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "备注") {
                        TextField("如：到期自动续存（可选）", text: $note)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    if !isEdit {
                        VStack(alignment: .leading, spacing: 4) {
                            Button {
                                if accountId != nil {
                                    bookInvestTransfer.toggle()
                                }
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: bookInvestTransfer ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(bookInvestTransfer ? palette.brand : palette.textTertiary)
                                    Text("同时从账户记一笔买入转出")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.text)
                                }
                            }
                            .buttonStyle(.plain)
                            .disabled(accountId == nil)
                            .opacity(accountId == nil ? 0.55 : 1)
                            Text("勾选后账户余额减少本金，账本里记为转出（不算支出）")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .lineSpacing(3)
                        }
                    }
                    trialStrip(palette: palette)
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(isEdit ? "编辑" : "记一笔理财")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "保存中…" : "保存") { Task { await save() } }
                        .disabled(saving)
                }
            }
            .onChange(of: accountId) { old, new in
                if isEdit { return }
                if new == nil {
                    bookInvestTransfer = false
                } else if old == nil {
                    bookInvestTransfer = true
                }
            }
            .onChange(of: startDate) { _, newValue in
                if let newValue, let end = endDate, end < newValue {
                    endDate = newValue
                }
            }
        }
        .presentationDetents([.large])
    }

    @ViewBuilder
    private func trialStrip(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            if let trial {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 100), spacing: 12)],
                    alignment: .leading,
                    spacing: 8
                ) {
                    trialCell("预期利息", value: "¥\(bookMoney(trial.interest))")
                    trialCell("到期本息", value: "¥\(bookMoney(trial.maturity))")
                    trialCell(
                        "折合年化",
                        value: trial.annualized == nil ? "浮动收益" : "\(bookNumText(trial.annualized, maxFraction: 2))%"
                    )
                }
            } else {
                Text("填好本金、年化与日期后这里实时试算")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
        )
    }

    private func trialCell(_ key: String, value: String) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(key)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .monospacedDigit()
        }
    }

    private func save() async {
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            env.showMobileToast("请填写产品名称", style: .warning)
            return
        }
        guard let principal = bookParseNumber(principalText), principal > 0 else {
            env.showMobileToast("请填写本金", style: .warning)
            return
        }
        guard let startDate else {
            env.showMobileToast("请选择起息日", style: .warning)
            return
        }
        let termTrimmed = termMonthsText.trimmingCharacters(in: .whitespacesAndNewlines)
        let termMonths = Int(termTrimmed) ?? 0
        let rate = bookParseNumber(annualRateText)
        let payload = FinanceRequest(
            name: trimmedName,
            productType: productType,
            institution: institution,
            accountId: accountId ?? 0,
            principal: principal,
            annualRate: rate,
            interestMode: interestMode,
            dayCount: dayCount,
            termMonths: termMonths,
            startDate: IhomyDate.string(startDate),
            endDate: endDate.map { IhomyDate.string($0) },
            riskLevel: riskLevel,
            note: note,
            bookInvestTransfer: isEdit ? nil : (bookInvestTransfer && accountId != nil)
        )
        saving = true
        defer { saving = false }
        do {
            if let product {
                try await env.api.putVoid("/finance/\(product.id)", body: payload)
            } else {
                try await env.api.postVoid("/finance", body: payload)
            }
            env.showMobileToast("保存成功", style: .success)
            dismiss()
            onDone()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 赎回理财

private struct FinanceRedeemSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let product: FinanceProduct
    let onDone: () -> Void

    @State private var redeemDate: Date?
    @State private var redeemAmountText: String
    @State private var actualInterestText: String
    @State private var bookRedeemTransfer: Bool
    @State private var bookInterest: Bool
    @State private var saving = false

    init(product: FinanceProduct, onDone: @escaping () -> Void) {
        self.product = product
        self.onDone = onDone
        let principalValue = product.principal ?? 0
        let accrued = BookFinanceEngine.accruedInterest(product)
        let defaultAmount = BookLedgerUtil.round2(principalValue + (accrued ?? 0))
        _redeemDate = State(initialValue: Date())
        _redeemAmountText = State(initialValue: bookNumText(defaultAmount))
        _actualInterestText = State(initialValue: bookNumText(BookLedgerUtil.round2(defaultAmount - principalValue)))
        let hasAccount = product.accountId != nil
        _bookRedeemTransfer = State(initialValue: hasAccount && !(product.redeemBooked ?? false))
        _bookInterest = State(initialValue: hasAccount && !(product.interestBooked ?? false))
    }

    private var principal: Double {
        let value = product.principal ?? 0
        return value.isFinite ? value : 0
    }

    private var accrued: Double? {
        BookFinanceEngine.accruedInterest(product)
    }

    private var parsedActualInterest: Double {
        bookParseNumber(actualInterestText) ?? 0
    }

    private var redeemDateBinding: Binding<Date> {
        Binding(
            get: { redeemDate ?? Date() },
            set: { redeemDate = $0 }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 18) {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Text("本金")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                            Text("¥\(bookMoney(principal))")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .monospacedDigit()
                        }
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Text("已计提")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                            Text(accrued == nil ? "浮动收益" : "+¥\(bookMoney(accrued))")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(palette.bookIncome)
                                .monospacedDigit()
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )

                    BookFormField(label: "赎回日", required: true) {
                        if redeemDate != nil {
                            HStack(spacing: 6) {
                                DatePicker("赎回日", selection: redeemDateBinding, displayedComponents: .date)
                                    .labelsHidden()
                                    .datePickerStyle(.compact)
                                Spacer(minLength: 4)
                                Button {
                                    redeemDate = nil
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("清除赎回日")
                            }
                            .bookEditorInput(palette)
                        } else {
                            Button("选择赎回日") {
                                redeemDate = Date()
                            }
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .bookEditorInput(palette)
                        }
                    }
                    BookFormField(label: "到账金额", required: true) {
                        TextField("0.00", text: $redeemAmountText)
                            .keyboardType(.decimalPad)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "实际收益", hint: "可为负（亏损）") {
                        TextField("0.00", text: $actualInterestText)
                            .keyboardType(.decimalPad)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }

                    if product.accountId == nil {
                        Text("未关联资金账户，无法自动记账")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    } else {
                        if product.redeemBooked == true {
                            TagChip(text: "该笔赎回已记过账", tint: palette.green, wash: palette.green.opacity(0.12))
                        } else {
                            Button {
                                bookRedeemTransfer.toggle()
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: bookRedeemTransfer ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(bookRedeemTransfer ? palette.brand : palette.textTertiary)
                                    Text("把本金转回资金账户")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.text)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                        if product.interestBooked == true {
                            TagChip(text: "收益已入账", tint: palette.green, wash: palette.green.opacity(0.12))
                        } else {
                            VStack(alignment: .leading, spacing: 4) {
                                Button {
                                    bookInterest.toggle()
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: bookInterest ? "checkmark.square.fill" : "square")
                                            .foregroundStyle(bookInterest ? palette.brand : palette.textTertiary)
                                        Text("把收益记一笔收入")
                                            .font(.system(size: 13))
                                            .foregroundStyle(palette.text)
                                    }
                                }
                                .buttonStyle(.plain)
                                if parsedActualInterest < 0 {
                                    Text("收益为负时记为支出")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("赎回「\(product.name)」")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "提交中…" : "确认赎回") { Task { await save() } }
                        .disabled(saving)
                }
            }
            .onChange(of: redeemAmountText) { _, newValue in
                guard let amount = bookParseNumber(newValue) else { return }
                actualInterestText = bookNumText(BookLedgerUtil.round2(amount - principal))
            }
        }
        .presentationDetents([.large])
    }

    private func save() async {
        guard let redeemDate else {
            env.showMobileToast("请选择赎回日", style: .warning)
            return
        }
        guard let amount = bookParseNumber(redeemAmountText), amount >= 0 else {
            env.showMobileToast("请填写到账金额", style: .warning)
            return
        }
        let payload = FinanceRequest(
            name: product.name,
            status: "REDEEMED",
            redeemDate: IhomyDate.string(redeemDate),
            redeemAmount: amount,
            actualInterest: parsedActualInterest,
            bookRedeemTransfer: bookRedeemTransfer,
            bookInterest: bookInterest
        )
        saving = true
        defer { saving = false }
        do {
            try await env.api.putVoid("/finance/\(product.id)", body: payload)
            env.showMobileToast("保存成功", style: .success)
            dismiss()
            onDone()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}
