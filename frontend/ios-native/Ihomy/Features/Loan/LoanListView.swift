import SwiftUI

// MARK: - 贷款记录页（对应 Web views/tools/LoanRecords.vue）

private struct LoanEditorRequest: Identifiable {
    let id = UUID()
    let loan: LoanView?
}

private struct LoanDeleteTarget: Identifiable {
    let loan: LoanView
    var id: Int64 { loan.id }
}

private struct LoanEventDeleteTarget: Identifiable {
    let loan: LoanView
    let event: LoanEventItem
    let label: String
    var id: String { "\(loan.id)-\(event.id ?? -1)-\(label)" }
}

private enum LoanDetailMode: String, CaseIterable {
    case month = "按月"
    case year = "按年"
}

private struct LoanDetailLine: Identifiable {
    let id: String
    let periodText: String
    let dateText: String
    let payment: String
    let principal: String
    let interest: String
    let balance: String
    let status: String
    let statusTint: Color
}

struct LoanListView: View {
    @Environment(AppEnvironment.self) private var env
    private let embeddedLevel: String?
    @State private var standaloneLevel: String?
    @State private var loadRequest = UUID()

    init(embeddedLevel: String? = nil) {
        self.embeddedLevel = embeddedLevel
    }

    @State private var loans: [LoanView] = []
    @State private var accounts: [LoanAccountOption] = []
    @State private var loading = false
    @State private var loadError: String?
    @State private var selectedKey = ""
    @State private var today = IhomyFormat.todayISO()

    @State private var editorRequest: LoanEditorRequest?
    @State private var eventRequest: LoanEventEditorRequest?
    @State private var deleteLoanTarget: LoanDeleteTarget?
    @State private var deleteEventTarget: LoanEventDeleteTarget?

    @State private var detailMode: LoanDetailMode = .month
    @State private var detailPage = 0

    private var canManage: Bool {
        env.session.isOwner || (env.session.user?.permissions?.contains("loan:manage") ?? false)
    }

    private var bookLevel: String {
        env.session.isOwner ? "MANAGE" : (embeddedLevel ?? standaloneLevel ?? "NONE")
    }
    private var canReadBook: Bool { ["READ", "WRITE", "MANAGE"].contains(bookLevel) }
    private var canWriteBook: Bool { ["WRITE", "MANAGE"].contains(bookLevel) }

    private var cards: [LoanCardView] {
        LoanRecordBuilder.cardViews(loans, today: today)
    }
    private var groups: [LoanGroupView] {
        LoanRecordBuilder.groupViews(cards)
    }
    private var rows: [LoanListRow] {
        LoanRecordBuilder.listRows(cards: cards, groups: groups)
    }
    private var selection: LoanDetailSelection? {
        LoanRecordBuilder.selection(selectedKey: selectedKey, cards: cards, groups: groups)
    }
    private var groupNames: [String] {
        Array(Set(loans.compactMap { loan -> String? in
            let name = (loan.groupName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return name.isEmpty ? nil : name
        })).sorted()
    }
    private var ledgerError: String? {
        if let bad = cards.first(where: { !$0.ledger.valid }) {
            return LoanEngine.errorMessage(bad.ledger.error)
        }
        return nil
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if !env.session.isLoggedIn {
                    loginGate(palette: palette)
                } else if loading && loans.isEmpty {
                    LoadingBlock()
                } else if let loadError, loans.isEmpty {
                    ErrorBanner(message: loadError) { Task { await load() } }
                } else if loans.isEmpty {
                    emptyState(palette: palette)
                } else {
                    if let loadError {
                        ErrorBanner(message: loadError) { Task { await load() } }
                    }
                    if let ledgerError {
                        HStack(alignment: .top, spacing: 8) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(palette.warning)
                            Text(ledgerError)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.warning.opacity(0.10), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    mainContent(palette: palette)
                }
            }
            .frame(maxWidth: 1152)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 20)
            .padding(.top, 12)
            .padding(.bottom, 30)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("贷款记录")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: env.session.isLoggedIn) {
            if env.session.isLoggedIn {
                today = IhomyFormat.todayISO()
                // 账本外壳首次进入时已对账，独立贷款入口自行触发。
                await load(sync: embeddedLevel == nil)
            }
        }
        .refreshable {
            today = IhomyFormat.todayISO()
            await load()
        }
        .sheet(item: $editorRequest) { request in
            LoanEditorView(
                existing: request.loan,
                canBind: canWriteBook,
                accounts: accounts,
                groupNames: groupNames
            ) { newId in
                if let newId {
                    selectedKey = String(newId)
                }
                Task {
                    today = IhomyFormat.todayISO()
                    await load()
                }
            }
        }
        .sheet(item: $eventRequest) { request in
            LoanEventEditorView(
                loan: request.loan,
                type: request.type,
                existing: request.event,
                presetPeriod: request.presetPeriod,
                accounts: accounts
            ) {
                Task {
                    today = IhomyFormat.todayISO()
                    await load()
                }
            }
        }
        .confirmationDialog(
            "确认删除贷款？",
            isPresented: Binding(
                get: { deleteLoanTarget != nil },
                set: { if !$0 { deleteLoanTarget = nil } }
            ),
            titleVisibility: .visible,
            presenting: deleteLoanTarget
        ) { target in
            Button("删除", role: .destructive) {
                Task { await performDeleteLoan(target.loan) }
            }
            Button("取消", role: .cancel) {}
        } message: { target in
            Text("确认删除「\(target.loan.name)」？其还款流水与事件将一并删除")
        }
        .confirmationDialog(
            "确认删除该事件？",
            isPresented: Binding(
                get: { deleteEventTarget != nil },
                set: { if !$0 { deleteEventTarget = nil } }
            ),
            titleVisibility: .visible,
            presenting: deleteEventTarget
        ) { target in
            Button("删除", role: .destructive) {
                Task { await performDeleteEvent(target) }
            }
            Button("取消", role: .cancel) {}
        } message: { _ in
            Text("还款流水将按剩余事件重算")
        }
        .onChange(of: selectedKey) { _, _ in
            detailPage = 0
        }
    }

    // MARK: 登录/空态

    private func loginGate(palette: ThemePalette) -> some View {
        CardBox(padding: 20) {
            VStack(spacing: 12) {
                Image(systemName: "lock")
                    .font(.system(size: 38, weight: .regular))
                    .foregroundStyle(palette.textSecondary)
                Text("贷款记录是家庭共享数据，登录后即可登记与全家人一起跟踪")
                    .font(.subheadline)
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 24)
        }
    }

    private func emptyState(palette: ThemePalette) -> some View {
        CardBox(padding: 18) {
            VStack(spacing: 10) {
                EmptyStateView(
                    icon: "house",
                    title: "还没有贷款记录",
                    message: "登记家庭的真实贷款，按放款、利率调整、提前还款自动算出每期还款流水"
                )
                if canManage {
                    Button {
                        editorRequest = LoanEditorRequest(loan: nil)
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "plus")
                            Text("新增贷款")
                        }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                } else {
                    Text("仅家长和管理成员可以修改贷款记录")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    // MARK: 主布局

    @ViewBuilder
    private func mainContent(palette: ThemePalette) -> some View {
        let wide = !env.layout.isMobileLayout && env.layout.size.width > 920
        let horizontalPadding: CGFloat = env.layout.isMobileLayout ? 14 : 20
        let available = min(max(env.layout.size.width, 360), 1152) - horizontalPadding * 2
        let leftWidth = wide ? max(320, (available - 16) / 2.3) : available

        VStack(alignment: .leading, spacing: 16) {
            if wide {
                HStack(alignment: .top, spacing: 16) {
                    listCard(palette: palette)
                        .frame(width: leftWidth, alignment: .topLeading)
                    VStack(alignment: .leading, spacing: 16) {
                        detailArea(palette: palette)
                    }
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                }
            } else {
                VStack(alignment: .leading, spacing: 16) {
                    listCard(palette: palette)
                    detailArea(palette: palette)
                }
            }
            pipelineAndDetail(palette: palette)
        }
    }

    // MARK: 左列 · 贷款列表

    private func listCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 8) {
                    Text("贷款列表")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 4)
                    if canManage {
                        Button {
                            editorRequest = LoanEditorRequest(loan: nil)
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "plus")
                                    .font(.system(size: 11, weight: .semibold))
                                Text("新增贷款")
                            }
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    }
                }
                if !canManage {
                    Text("仅家长和管理成员可以修改贷款记录")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
                if loading && loans.isEmpty {
                    LoadingBlock()
                } else if let loadError, loans.isEmpty {
                    ErrorBanner(message: loadError) { Task { await load() } }
                } else if rows.isEmpty {
                    EmptyStateView(
                        icon: "house",
                        title: "还没有贷款记录",
                        message: "登记家庭的真实贷款，按放款、利率调整、提前还款自动算出每期还款流水"
                    )
                } else {
                    VStack(spacing: 0) {
                        ForEach(rows.indices, id: \.self) { index in
                            let row = rows[index]
                            listRow(row, palette: palette)
                            if index < rows.count - 1 {
                                Rectangle()
                                    .fill(palette.line)
                                    .frame(height: 1)
                                    .padding(.leading, 8)
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func listRow(_ row: LoanListRow, palette: ThemePalette) -> some View {
        switch row {
        case .group(let group):
            let active = selectedKey == group.id
            Button {
                selectedKey = group.id
            } label: {
                HStack(alignment: .top, spacing: 10) {
                    Image(systemName: "rectangle.stack")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .frame(width: 26, height: 26)
                        .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(group.name)
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            TagChip(text: "\(group.members.count) 笔合计", tint: palette.brand, wash: palette.brand.opacity(0.10))
                        }
                        Text("本金 \(IhomyFormat.money(group.amount)) · \(group.ledger.rows.count) 期")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        LoanMiniProgress(progress: progressRatio(group.snapshot, total: group.ledger.rows.count), tint: palette.brand)
                    }
                    Spacer(minLength: 0)
                    VStack(alignment: .trailing, spacing: 3) {
                        Text(IhomyFormat.money(group.snapshot.balance))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text(group.snapshot.settled ? "已结清" : "剩余 \(group.snapshot.remainingPeriods) 期")
                            .font(.system(size: 11))
                            .foregroundStyle(group.snapshot.settled ? palette.green : palette.textTertiary)
                    }
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 10)
                .background(active ? palette.brand.opacity(0.09) : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

        case .loan(let card, let child):
            let active = selectedKey == String(card.loan.id)
            Button {
                selectedKey = String(card.loan.id)
            } label: {
                HStack(alignment: .top, spacing: 10) {
                    if child {
                        Rectangle()
                            .fill(palette.brand.opacity(0.25))
                            .frame(width: 2, height: 36)
                            .padding(.leading, 6)
                            .padding(.top, 6)
                    }
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 6) {
                            Text(card.loan.name)
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            if card.snapshot.settled {
                                TagChip(text: "已结清", tint: palette.green)
                            }
                        }
                        Text("\(card.loan.channelLabel) · \(card.loan.methodLabel)")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        if card.valid {
                            LoanMiniProgress(progress: progressRatio(card.snapshot, total: card.ledger.rows.count), tint: card.snapshot.settled ? palette.green : palette.brand)
                            Text("已还 \(card.snapshot.paidPeriods) / \(card.ledger.rows.count) 期 · 剩余本金 \(IhomyFormat.money(card.snapshot.balance))")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(1)
                        } else {
                            Text("贷款参数有误，无法生成还款流水")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.warning)
                        }
                    }
                    Spacer(minLength: 0)
                    VStack(alignment: .trailing, spacing: 3) {
                        Text(IhomyFormat.money(card.loan.amount ?? 0))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.text)
                        if !card.snapshot.settled, card.valid {
                            Text("月供 \(IhomyFormat.money(card.snapshot.currentPayment))")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        if card.snapshot.settled, card.ledger.settledAt > 0 {
                            Text("第 \(card.ledger.settledAt) 期结清")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 10)
                .background(active ? palette.brand.opacity(0.09) : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private func progressRatio(_ snapshot: LoanSnapshot, total: Int) -> Double {
        guard total > 0 else { return 0 }
        return Double(min(max(snapshot.paidPeriods, 0), total)) / Double(total)
    }

    // MARK: 右列 · 进度 / 时间轴 / 分段 / 对比

    @ViewBuilder
    private func detailArea(palette: ThemePalette) -> some View {
        if let selection {
            switch selection {
            case .loan(let card):
                progressCard(card, palette: palette)
                timelineCard(card, palette: palette)
                if card.ledger.valid, card.ledger.segments.count > 1 {
                    segmentsCard(card, palette: palette)
                }
                compareCard(delta: card.ledger.delta, baselineInterest: card.ledger.baseline?.totalInterest, palette: palette)
            case .group(let group):
                groupProgressCard(group, palette: palette)
                groupTimelineCard(group, palette: palette)
                compareCard(delta: group.delta, baselineInterest: group.baselineInterest, palette: palette)
            }
        } else {
            CardBox(padding: 18) {
                EmptyStateView(
                    icon: "hand.tap",
                    title: loans.isEmpty ? "还没有贷款记录" : "选择左侧贷款查看还款流水",
                    message: nil
                )
                .frame(minHeight: 150)
            }
        }
    }

    private func progressCard(_ card: LoanCardView, palette: ThemePalette) -> some View {
        let loan = card.loan
        let snapshot = card.snapshot
        let ledger = card.ledger
        return CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 6) {
                            Text(loan.name)
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(palette.text)
                            TagChip(text: loan.channelLabel, tint: palette.brand, wash: palette.brand.opacity(0.10))
                            if loan.method == LoanEngine.methodPrincipal {
                                TagChip(text: loan.methodLabel, tint: palette.textSecondary, wash: palette.cardSecondary)
                            }
                        }
                        Text(headerMeta(loan))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 4)
                    if snapshot.settled {
                        TagChip(text: "已结清", tint: palette.green, wash: palette.green.opacity(0.14))
                    }
                    if canManage {
                        HStack(spacing: 4) {
                            Button {
                                editorRequest = LoanEditorRequest(loan: loan)
                            } label: {
                                Image(systemName: "square.and.pencil")
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 30, height: 28)
                                    .background(palette.cardSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("编辑贷款")
                            Button {
                                deleteLoanTarget = LoanDeleteTarget(loan: loan)
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(palette.danger)
                                    .frame(width: 30, height: 28)
                                    .background(palette.cardSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("删除贷款")
                        }
                    }
                }
                if snapshot.settled, ledger.settledAt > 0 {
                    Text("第 \(ledger.settledAt) 期结清")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.green)
                }
                if !ledger.valid {
                    Text(LoanEngine.errorMessage(ledger.error))
                        .font(.footnote)
                        .foregroundStyle(palette.warning)
                } else {
                    progressTiles(snapshot: snapshot, ledger: ledger, palette: palette)
                    progressBar(snapshot: snapshot, total: ledger.rows.count, palette: palette)
                    let firstDays = ledger.firstDays
                    Text("首期计息 \(firstDays) 天 · 已还利息 \(IhomyFormat.money(snapshot.paidInterest)) · 占本金 \(percent(ledger.summary.interestRatio * 100))")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .fixedSize(horizontal: false, vertical: true)
                    if ledger.summary.prepaidTotal > 0 {
                        Text("累计提前还款 \(IhomyFormat.money(ledger.summary.prepaidTotal))" + (ledger.summary.prepayInterest > 0 ? " · 提前还款利息 \(IhomyFormat.money(ledger.summary.prepayInterest))" : ""))
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textSecondary)
                    }
                    if let booked = loan.bookedPeriods, !booked.isEmpty {
                        Text("已自动记账 \(booked.count) 期")
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
            }
        }
    }

    private func headerMeta(_ loan: LoanView) -> String {
        var parts: [String] = []
        if let contractNo = loan.contractNo, !contractNo.isEmpty { parts.append("合同 \(contractNo)") }
        if let groupName = loan.groupName, !groupName.isEmpty { parts.append("组 \(groupName)") }
        if let accountName = loan.accountName, !accountName.isEmpty { parts.append("还款账户 \(accountName)") }
        if let loanDate = loan.loanDate, !loanDate.isEmpty { parts.append("放款 \(loanDate)") }
        if let firstPay = loan.firstPayDate, !firstPay.isEmpty { parts.append("首期 \(firstPay)") }
        return parts.isEmpty ? "本金 \(IhomyFormat.money(loan.amount ?? 0)) · \(loan.months ?? 0) 期" : parts.joined(separator: " · ")
    }

    private func progressTiles(snapshot: LoanSnapshot, ledger: LoanLedgerResult, palette: ThemePalette) -> some View {
        let columns = [GridItem(.adaptive(minimum: 112), spacing: 10, alignment: .top)]
        return LazyVGrid(columns: columns, alignment: .leading, spacing: 10) {
            StatTile(
                label: "剩余本金",
                value: IhomyFormat.money(snapshot.balance),
                tint: snapshot.settled ? palette.green : palette.text
            )
            StatTile(
                label: "已还 / 总期数",
                value: "\(snapshot.paidPeriods) / \(ledger.rows.count)",
                tint: palette.text
            )
            StatTile(
                label: snapshot.settled ? "贷款状态" : "下一期月供",
                value: snapshot.settled ? "已结清" : IhomyFormat.money(snapshot.currentPayment),
                tint: snapshot.settled ? palette.green : palette.text
            )
            StatTile(
                label: "当前年利率",
                value: String(format: "%.4f%%", snapshot.currentRate),
                tint: palette.text
            )
            StatTile(
                label: "已还本金",
                value: IhomyFormat.money(snapshot.paidPrincipal),
                tint: palette.text
            )
            StatTile(
                label: "流水利息合计",
                value: IhomyFormat.money(ledger.summary.totalInterest),
                tint: palette.text
            )
        }
    }

    private func progressBar(snapshot: LoanSnapshot, total: Int, palette: ThemePalette) -> some View {
        let ratio = progressRatio(snapshot, total: total)
        return VStack(alignment: .leading, spacing: 5) {
            HStack {
                Text(snapshot.settled ? "已结清" : "还款进度")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                Text(snapshot.settled ? "全部 \(total) 期" : "剩余 \(snapshot.remainingPeriods) 期")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            LoanMiniProgress(progress: ratio, tint: snapshot.settled ? palette.green : palette.brand, height: 6)
        }
    }

    private func groupProgressCard(_ group: LoanGroupView, palette: ThemePalette) -> some View {
        CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(group.name)
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(palette.text)
                            TagChip(text: "\(group.members.count) 笔合计", tint: palette.brand, wash: palette.brand.opacity(0.10))
                            if group.snapshot.settled {
                                TagChip(text: "已结清", tint: palette.green)
                            }
                        }
                        Text("\(group.members.count) 笔贷款合计")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    Spacer(minLength: 0)
                }
                Text("合计视图；调整请在列表里点开单笔贷款操作")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                progressTiles(snapshot: group.snapshot, ledger: group.ledger, palette: palette)
                progressBar(snapshot: group.snapshot, total: group.ledger.rows.count, palette: palette)
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(group.members) { member in
                        HStack(spacing: 6) {
                            Circle()
                                .fill(palette.brand)
                                .frame(width: 5, height: 5)
                            Text(member.loan.name)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(palette.text)
                            Text("\(member.loan.channelLabel) · 本金 \(IhomyFormat.money(member.loan.amount ?? 0))")
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textSecondary)
                            Spacer(minLength: 0)
                            Text("剩余 \(IhomyFormat.money(member.snapshot.balance))")
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                }
            }
        }
    }

    private func timelineCard(_ card: LoanCardView, palette: ThemePalette) -> some View {
        let loan = card.loan
        let events = loan.eventsList
        return CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                timelineHeader(
                    title: "事件时间轴",
                    canAdd: canManage,
                    showAccount: canWriteBook && (!accounts.isEmpty || loan.accountId != nil),
                    palette: palette
                ) { type in
                    openEvent(type: type, event: nil, loan: loan, presetPeriod: nil)
                }
                if events.isEmpty {
                    Text("暂无利率调整、提前还款与换账户记录，流水按初始条件一直算到底；点右上角按钮补记事件")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .fixedSize(horizontal: false, vertical: true)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(events.indices, id: \.self) { index in
                            let event = events[index]
                            eventRow(event: event, loan: loan, isLast: index == events.count - 1, palette: palette)
                        }
                    }
                }
            }
        }
    }

    private func groupTimelineCard(_ group: LoanGroupView, palette: ThemePalette) -> some View {
        CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                Text("事件时间轴")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                if group.events.isEmpty {
                    Text("暂无利率调整、提前还款与换账户记录；请点开列表里的单笔贷款补记事件")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(group.events.indices, id: \.self) { index in
                            let item = group.events[index]
                            if let member = group.members.first(where: { $0.loan.id == item.loanId }) {
                                eventRow(
                                    event: item.event,
                                    loan: member.loan,
                                    isLast: index == group.events.count - 1,
                                    palette: palette,
                                    prefix: item.loanName
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private func timelineHeader(
        title: String,
        canAdd: Bool,
        showAccount: Bool,
        palette: ThemePalette,
        onAdd: @escaping (String) -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text(title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
                if canAdd {
                    HStack(spacing: 5) {
                        timelineAddButton("调整利率", palette: palette) { onAdd(LoanEngine.eventRate) }
                        timelineAddButton("提前还款", palette: palette) { onAdd(LoanEngine.eventPrepay) }
                        if showAccount {
                            timelineAddButton("换账户", palette: palette) { onAdd(LoanEngine.eventAccount) }
                        }
                    }
                }
            }
        }
    }

    private func timelineAddButton(_ title: String, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11.5, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 8)
                .padding(.vertical, 6)
                .background(palette.cardSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }

    private func eventRow(
        event: LoanEventItem,
        loan: LoanView,
        isLast: Bool,
        palette: ThemePalette,
        prefix: String? = nil
    ) -> some View {
        let tint = eventTint(event.type, palette: palette)
        return HStack(alignment: .top, spacing: 10) {
            VStack(spacing: 0) {
                Circle()
                    .fill(tint)
                    .frame(width: 9, height: 9)
                    .padding(.top, 4)
                if !isLast {
                    Rectangle()
                        .fill(palette.line)
                        .frame(width: 1)
                        .frame(minHeight: 28)
                }
            }
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(event.typeLabel)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(tint)
                    if let prefix, !prefix.isEmpty {
                        Text(prefix)
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                    Text("第 \(event.effectivePeriod ?? 0) 期还款后")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textSecondary)
                    if let month = eventMonth(event, loan: loan) {
                        Text("（\(month)）")
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Text(event.detail)
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                if let triggerDate = event.triggerDate, !triggerDate.isEmpty {
                    Text("事件时间 \(triggerDate)")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
                if let note = event.note, !note.isEmpty {
                    Text(note)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 0)
            if canManage && (canWriteBook || event.type != LoanEngine.eventAccount) {
                HStack(spacing: 4) {
                    Button {
                        openEvent(type: event.type ?? LoanEngine.eventRate, event: event, loan: loan, presetPeriod: nil)
                    } label: {
                        Image(systemName: "square.and.pencil")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                            .frame(width: 26, height: 26)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("编辑事件")
                    Button {
                        deleteEventTarget = LoanEventDeleteTarget(loan: loan, event: event, label: event.typeLabel)
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                            .frame(width: 26, height: 26)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除事件")
                }
            }
        }
        .padding(.vertical, 7)
    }

    private func eventTint(_ type: String?, palette: ThemePalette) -> Color {
        switch type {
        case LoanEngine.eventRate: return palette.isWarm ? Color(hex: 0xC9807A) : palette.accent
        case LoanEngine.eventAccount: return palette.leaf
        default: return palette.isWarm ? Color(hex: 0xB06A3B) : palette.warning
        }
    }

    private func eventMonth(_ event: LoanEventItem, loan: LoanView) -> String? {
        guard let period = event.effectivePeriod else { return nil }
        let month = LoanEngine.periodYearMonth(firstPayDate: loan.firstPayDate, period: period + 1)
        return month.isEmpty ? nil : month
    }

    private func segmentsCard(_ card: LoanCardView, palette: ThemePalette) -> some View {
        CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                Text("利率分段")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                ForEach(card.ledger.segments) { segment in
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 8) {
                            Text("第 \(segment.fromPeriod)~\(segment.toPeriod) 期")
                                .font(.system(size: 12.5, weight: .semibold))
                                .foregroundStyle(palette.text)
                            TagChip(text: String(format: "%.4f%%", segment.rate), tint: palette.brand, wash: palette.brand.opacity(0.10))
                            Spacer(minLength: 0)
                            Text("月供 \(IhomyFormat.money(segment.payment))")
                                .font(.system(size: 12.5, weight: .medium))
                                .foregroundStyle(palette.text)
                        }
                        HStack(spacing: 10) {
                            if abs(segment.firstPayment - segment.payment) > 0.005 {
                                Text("首期 \(IhomyFormat.money(segment.firstPayment))")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            if segment.transitionPayment > 0 {
                                Text("调息当期 \(IhomyFormat.money(segment.transitionPayment))")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            Spacer(minLength: 0)
                            Text("利息小计 \(IhomyFormat.money(segment.interest)) · 本金 \(IhomyFormat.money(segment.principal))")
                                .font(.system(size: 11.5))
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    .padding(.vertical, 7)
                    if segment.id != card.ledger.segments.last?.id {
                        Rectangle().fill(palette.line).frame(height: 1)
                    }
                }
            }
        }
    }

    private func compareCard(delta: LoanLedgerDelta?, baselineInterest: Double?, palette: ThemePalette) -> some View {
        CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                Text("与「从未调整」对比")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("同一笔贷款若利率一直不变、不提前还款的利息")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                if let delta {
                    let columns = [GridItem(.adaptive(minimum: 130), spacing: 10, alignment: .top)]
                    LazyVGrid(columns: columns, alignment: .leading, spacing: 10) {
                        StatTile(
                            label: "利率浮动多付利息",
                            value: signedMoney(delta.rateImpact),
                            tint: delta.rateImpact > 0 ? palette.danger : (delta.rateImpact < 0 ? palette.green : palette.text)
                        )
                        StatTile(
                            label: "提前还款省下利息",
                            value: IhomyFormat.money(delta.prepaySaved),
                            tint: delta.prepaySaved > 0 ? palette.green : palette.text
                        )
                        StatTile(
                            label: "利息总差额",
                            value: signedMoney(delta.totalDiff),
                            tint: delta.totalDiff > 0 ? palette.danger : (delta.totalDiff < 0 ? palette.green : palette.text)
                        )
                    }
                    if let baselineInterest {
                        Text("基准利息 \(IhomyFormat.money(baselineInterest))")
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textTertiary)
                    }
                } else {
                    Text("当前贷款参数暂无可对比的基准流水")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
            }
        }
    }

    // MARK: 流水线 + 明细表

    @ViewBuilder
    private func pipelineAndDetail(palette: ThemePalette) -> some View {
        if let selection {
            switch selection {
            case .loan(let card):
                if card.valid, !card.ledger.rows.isEmpty {
                    pipelineCard(selection: selection, palette: palette)
                    detailTableCard(selection: selection, palette: palette)
                }
            case .group(let group):
                if group.ledger.valid, !group.ledger.rows.isEmpty {
                    pipelineCard(selection: selection, palette: palette)
                    detailTableCard(selection: selection, palette: palette)
                }
            }
        }
    }

    private func pipelineCard(selection: LoanDetailSelection, palette: ThemePalette) -> some View {
        let ledger: LoanLedgerResult
        let firstPayDate: String?
        let paidPeriods: Int
        let groupEvents: [LoanGroupEvent]
        let singleLoan: LoanView?
        switch selection {
        case .loan(let card):
            ledger = card.ledger
            firstPayDate = card.loan.firstPayDate
            paidPeriods = card.paidPeriods
            groupEvents = []
            singleLoan = card.loan
        case .group(let group):
            ledger = group.ledger
            firstPayDate = group.firstPayDate
            paidPeriods = group.paidPeriods
            groupEvents = group.events
            singleLoan = nil
        }
        return CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                Text("还款流水线")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("自下而上——最下方是第 1 期，最上方是下一期；圆点为期次，点右侧「+」可在该期后补记事件")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
                if canManage, let loan = singleLoan {
                    HStack(spacing: 6) {
                        Text("补记事件：")
                            .font(.system(size: 11.5))
                            .foregroundStyle(palette.textSecondary)
                        timelineAddButton("调整利率", palette: palette) {
                            openEvent(type: LoanEngine.eventRate, event: nil, loan: loan, presetPeriod: max(1, paidPeriods))
                        }
                        timelineAddButton("提前还款", palette: palette) {
                            openEvent(type: LoanEngine.eventPrepay, event: nil, loan: loan, presetPeriod: max(1, paidPeriods))
                        }
                        if canWriteBook && (!accounts.isEmpty || loan.accountId != nil) {
                            timelineAddButton("换账户", palette: palette) {
                                openEvent(type: LoanEngine.eventAccount, event: nil, loan: loan, presetPeriod: max(1, paidPeriods))
                            }
                        }
                    }
                }
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(ledger.rows.reversed())) { row in
                        let due = LoanEngine.periodDate(firstPayDate: firstPayDate, period: row.period)
                        let isNext = !ledger.settled && row.period == paidPeriods + 1
                        let isFuture = !ledger.settled && row.period > paidPeriods + 1
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text("第 \(row.period) 期")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                    .frame(width: 54, alignment: .leading)
                                Text(due.isEmpty ? LoanEngine.periodYearMonth(firstPayDate: firstPayDate, period: row.period) : due)
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                                if isNext {
                                    TagChip(text: "下一期", tint: palette.brand, wash: palette.brand.opacity(0.10))
                                } else if isFuture {
                                    TagChip(text: "未生效", tint: palette.leaf, wash: palette.leafWash)
                                }
                                Spacer(minLength: 4)
                                Text("待还本金 \(IhomyFormat.money(row.balance))")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                                if canManage, let loan = singleLoan {
                                    Menu {
                                        Button("在第 \(row.period) 期后调整利率") {
                                            openEvent(type: LoanEngine.eventRate, event: nil, loan: loan, presetPeriod: row.period)
                                        }
                                        Button("在第 \(row.period) 期后提前还款") {
                                            openEvent(type: LoanEngine.eventPrepay, event: nil, loan: loan, presetPeriod: row.period)
                                        }
                                        if canWriteBook && (!accounts.isEmpty || loan.accountId != nil) {
                                            Button("在第 \(row.period) 期后换账户") {
                                                openEvent(type: LoanEngine.eventAccount, event: nil, loan: loan, presetPeriod: row.period)
                                            }
                                        }
                                    } label: {
                                        Image(systemName: "plus.circle")
                                            .font(.system(size: 14))
                                            .foregroundStyle(palette.brand)
                                            .frame(width: 24, height: 24)
                                    }
                                }
                            }
                            HStack(spacing: 8) {
                                Text("月供 \(IhomyFormat.money(row.payment))")
                                    .font(.system(size: 11.5, weight: .medium))
                                    .foregroundStyle(palette.text)
                                Text("本金 \(IhomyFormat.money(row.principal))")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                                Text("利息 \(IhomyFormat.money(row.interest))")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(palette.textSecondary)
                                if row.prepayInterest > 0 {
                                    TagChip(text: "含提前还款 \(row.prepayDays) 天利息 \(IhomyFormat.money(row.prepayInterest))", tint: palette.warning, wash: palette.warning.opacity(0.10))
                                }
                                Spacer(minLength: 0)
                            }
                            if singleLoan != nil {
                                let events = row.events
                                if !events.isEmpty {
                                    HStack(spacing: 5) {
                                        ForEach(events.indices, id: \.self) { index in
                                            let event = events[index]
                                            TagChip(text: eventLabel(event.type), tint: eventTint(event.type, palette: palette), wash: eventTint(event.type, palette: palette).opacity(0.10))
                                        }
                                    }
                                }
                            } else {
                                let matched = groupEvents.filter { $0.effectivePeriod == row.period }
                                if !matched.isEmpty {
                                    HStack(spacing: 5) {
                                        ForEach(matched) { item in
                                            TagChip(text: "\(item.loanName) · \(eventLabel(item.event.type))", tint: eventTint(item.event.type, palette: palette), wash: eventTint(item.event.type, palette: palette).opacity(0.10))
                                        }
                                    }
                                }
                            }
                        }
                        .padding(.vertical, 7)
                        .padding(.horizontal, 6)
                        .background(isNext ? palette.brand.opacity(0.05) : Color.clear, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                        Rectangle()
                            .fill(palette.line)
                            .frame(height: 1)
                    }
                }
            }
        }
    }

    private func eventLabel(_ type: String?) -> String {
        switch type {
        case LoanEngine.eventRate: return "利率调整"
        case LoanEngine.eventPrepay: return "提前还款"
        case LoanEngine.eventAccount: return "换账户"
        default: return "事件"
        }
    }

    private func detailTableCard(selection: LoanDetailSelection, palette: ThemePalette) -> some View {
        let ledger: LoanLedgerResult
        let firstPayDate: String?
        let paidPeriods: Int
        switch selection {
        case .loan(let card):
            ledger = card.ledger
            firstPayDate = card.loan.firstPayDate
            paidPeriods = card.paidPeriods
        case .group(let group):
            ledger = group.ledger
            firstPayDate = group.firstPayDate
            paidPeriods = group.paidPeriods
        }
        let lines = detailLines(ledger: ledger, firstPayDate: firstPayDate, paidPeriods: paidPeriods, palette: palette)
        let pageSize = detailMode == .month ? 12 : 10
        let pageCount = max(1, Int(ceil(Double(lines.count) / Double(pageSize))))
        let safePage = min(max(detailPage, 0), pageCount - 1)
        let start = safePage * pageSize
        let end = min(lines.count, start + pageSize)
        let pageLines = start < end ? Array(lines[start..<end]) : []
        return CardBox(padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 8) {
                    Text("还款流水")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 0)
                    HStack(spacing: 0) {
                        ForEach(LoanDetailMode.allCases, id: \.rawValue) { mode in
                            let active = detailMode == mode
                            Button {
                                detailMode = mode
                                detailPage = 0
                            } label: {
                                Text(mode.rawValue)
                                    .font(.system(size: 12, weight: active ? .semibold : .regular))
                                    .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .background(active ? palette.brand : Color.clear, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(2)
                    .background(palette.cardSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 0) {
                        detailHeaderRow(palette: palette)
                        ForEach(pageLines) { line in
                            detailRow(line, palette: palette)
                        }
                    }
                    .frame(minWidth: 600, alignment: .leading)
                }
                HStack(spacing: 10) {
                    Button {
                        detailPage = max(0, safePage - 1)
                    } label: {
                        Image(systemName: "chevron.left")
                            .frame(width: 28, height: 26)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(safePage <= 0)
                    Text("第 \(safePage + 1) / \(pageCount) 页 · 共 \(lines.count) 条")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    Button {
                        detailPage = min(pageCount - 1, safePage + 1)
                    } label: {
                        Image(systemName: "chevron.right")
                            .frame(width: 28, height: 26)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(safePage >= pageCount - 1)
                    Spacer(minLength: 0)
                }
            }
        }
    }

    private func detailHeaderRow(palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            detailCell(detailMode == .month ? "期次" : "年份", width: 70, palette: palette, bold: true)
            detailCell("年月", width: 96, palette: palette, bold: true)
            detailCell("月供", width: 100, palette: palette, bold: true, align: .trailing)
            detailCell("本金", width: 100, palette: palette, bold: true, align: .trailing)
            detailCell("利息", width: 96, palette: palette, bold: true, align: .trailing)
            detailCell("剩余本金", width: 110, palette: palette, bold: true, align: .trailing)
            detailCell("状态", width: 62, palette: palette, bold: true, align: .trailing)
        }
        .padding(.vertical, 7)
        .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
    }

    private func detailRow(_ line: LoanDetailLine, palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                detailCell(line.periodText, width: 70, palette: palette)
                detailCell(line.dateText, width: 96, palette: palette)
                detailCell(line.payment, width: 100, palette: palette, align: .trailing)
                detailCell(line.principal, width: 100, palette: palette, align: .trailing)
                detailCell(line.interest, width: 96, palette: palette, align: .trailing)
                detailCell(line.balance, width: 110, palette: palette, align: .trailing)
                HStack {
                    Spacer(minLength: 0)
                    Text(line.status)
                        .font(.system(size: 11.5, weight: line.status == "下一期" ? .semibold : .regular))
                        .foregroundStyle(line.statusTint)
                        .lineLimit(1)
                }
                .frame(width: 62, alignment: .trailing)
            }
            .padding(.vertical, 7)
            Rectangle()
                .fill(palette.line)
                .frame(height: 1)
        }
    }

    private func detailCell(_ text: String, width: CGFloat, palette: ThemePalette, bold: Bool = false, align: Alignment = .leading) -> some View {
        Text(text)
            .font(.system(size: 12, weight: bold ? .semibold : .regular))
            .foregroundStyle(bold ? palette.textSecondary : palette.text)
            .lineLimit(1)
            .minimumScaleFactor(0.82)
            .frame(width: width, alignment: align)
    }

    private func detailLines(ledger: LoanLedgerResult, firstPayDate: String?, paidPeriods: Int, palette: ThemePalette) -> [LoanDetailLine] {
        if detailMode == .month {
            return ledger.rows.map { row in
                let due = LoanEngine.periodDate(firstPayDate: firstPayDate, period: row.period)
                let dateText = due.isEmpty ? LoanEngine.periodYearMonth(firstPayDate: firstPayDate, period: row.period) : due
                let status: String
                let statusTint: Color
                if ledger.settled && row.period <= max(paidPeriods, ledger.settledAt) {
                    status = "已还"
                    statusTint = palette.green
                } else if row.period <= paidPeriods {
                    status = "已还"
                    statusTint = palette.green
                } else if row.period == paidPeriods + 1 {
                    status = "下一期"
                    statusTint = palette.brand
                } else {
                    status = "未生效"
                    statusTint = palette.textTertiary
                }
                return LoanDetailLine(
                    id: "m-\(row.period)",
                    periodText: "第 \(row.period) 期",
                    dateText: dateText,
                    payment: IhomyFormat.money(row.payment),
                    principal: IhomyFormat.money(row.principal),
                    interest: IhomyFormat.money(row.interest),
                    balance: IhomyFormat.money(row.balance),
                    status: status,
                    statusTint: statusTint
                )
            }
        }
        // 按年汇总：有首期还款日按年月归属，否则每 12 期视作一年。
        struct YearBucket {
            var year: String
            var fromPeriod: Int
            var toPeriod: Int
            var payment: Double = 0
            var principal: Double = 0
            var interest: Double = 0
            var balance: Double = 0
        }
        var buckets: [YearBucket] = []
        for row in ledger.rows {
            let due = LoanEngine.periodDate(firstPayDate: firstPayDate, period: row.period)
            let year: String
            if !due.isEmpty, due.count >= 4 {
                year = String(due.prefix(4))
            } else {
                year = "\(Int((row.period - 1) / 12) + 1) 年"
            }
            if !buckets.isEmpty, buckets[buckets.count - 1].year == year {
                buckets[buckets.count - 1].toPeriod = row.period
                buckets[buckets.count - 1].payment += row.payment
                buckets[buckets.count - 1].principal += row.principal
                buckets[buckets.count - 1].interest += row.interest
                buckets[buckets.count - 1].balance = row.balance
            } else {
                buckets.append(YearBucket(
                    year: year,
                    fromPeriod: row.period,
                    toPeriod: row.period,
                    payment: row.payment,
                    principal: row.principal,
                    interest: row.interest,
                    balance: row.balance
                ))
            }
        }
        return buckets.map { bucket in
            let done = bucket.toPeriod <= paidPeriods
            return LoanDetailLine(
                id: "y-\(bucket.year)-\(bucket.fromPeriod)",
                periodText: "第 \(bucket.fromPeriod)~\(bucket.toPeriod) 期",
                dateText: bucket.year,
                payment: IhomyFormat.money(bucket.payment),
                principal: IhomyFormat.money(bucket.principal),
                interest: IhomyFormat.money(bucket.interest),
                balance: IhomyFormat.money(bucket.balance),
                status: done ? "已还" : (bucket.fromPeriod <= paidPeriods + 1 ? "进行中" : "未生效"),
                statusTint: done ? palette.green : (bucket.fromPeriod <= paidPeriods + 1 ? palette.brand : palette.textTertiary)
            )
        }
    }

    // MARK: 计算与格式

    private func signedMoney(_ value: Double) -> String {
        if value > 0 { return "+\(IhomyFormat.money(value))" }
        if value < 0 { return "-\(IhomyFormat.money(abs(value)))" }
        return IhomyFormat.money(0)
    }

    private func percent(_ value: Double) -> String {
        String(format: "%.2f%%", value)
    }

    // MARK: 数据加载 / 自动记账

    private func fetchAccounts() async -> [LoanAccountOption] {
        guard canReadBook else { return [] }
        return (try? await env.api.get("/book/accounts")) ?? []
    }

    private func load(sync: Bool = true) async {
        guard env.session.isLoggedIn else { return }
        let request = UUID()
        loadRequest = request
        loading = true
        loadError = nil
        defer { if request == loadRequest { loading = false } }
        if embeddedLevel == nil && !env.session.isOwner {
            let permission: BookPermissionOverview? = try? await env.api.get("/book/permission")
            guard !Task.isCancelled, request == loadRequest else { return }
            standaloneLevel = permission?.level
            if !canReadBook { accounts = [] }
        }
        do {
            async let loansTask: [LoanView] = env.api.get("/loan/list", query: [URLQueryItem(name: "ledger", value: "true")])
            async let accountsTask: [LoanAccountOption] = fetchAccounts()
            let list = try await loansTask
            let acc = await accountsTask
            guard !Task.isCancelled, request == loadRequest else { return }
            loans = list
            accounts = acc
            let keys = Set(rows.map { row -> String in
                switch row {
                case .group(let view): return view.id
                case .loan(let view, _): return String(view.loan.id)
                }
            })
            if !keys.contains(selectedKey) {
                selectedKey = LoanRecordBuilder.firstListKey(rows: rows)
            }
        } catch is CancellationError {
            return
        } catch {
            guard !Task.isCancelled, request == loadRequest else { return }
            loadError = apiMessage(error)
            return
        }
        if sync && canReadBook && canWriteBook {
            await syncDueRepays()
        }
    }

    private func syncDueRepays() async {
        guard let response = try? await env.api.syncLoanRepays(loans: loans, today: today) else { return }
        let created = response.created ?? 0
        let moved = response.moved ?? 0
        let adjusted = response.adjusted ?? 0
        if moved > 0 {
            env.showMobileToast("已按新的还款账户调整 \(moved) 期账目", style: .success)
        }
        if adjusted > 0 {
            env.showMobileToast("已按最新贷款信息调整 \(adjusted) 期账目", style: .success)
        }
        if created > 0 || moved > 0 || adjusted > 0 {
            await load(sync: false)
        }
    }

    // MARK: 操作

    private func openEvent(type: String, event: LoanEventItem?, loan: LoanView, presetPeriod: Int?) {
        guard canManage, !loan.name.isEmpty else { return }
        eventRequest = LoanEventEditorRequest(
            type: type,
            event: event,
            loan: loan,
            presetPeriod: presetPeriod
        )
    }

    private func performDeleteLoan(_ loan: LoanView) async {
        do {
            try await env.api.deleteVoid("/loan/\(loan.id)")
            env.showMobileToast("已删除", style: .success)
            if selectedKey == String(loan.id) { selectedKey = "" }
            await load()
        } catch {
            loadError = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func performDeleteEvent(_ target: LoanEventDeleteTarget) async {
        let loan = target.loan
        let event = target.event
        let remaining = loan.eventsList.filter { item in
            if let id = event.id { return item.id != id }
            return !(item.type == event.type && item.effectivePeriod == event.effectivePeriod && item.amount == event.amount && item.rate == event.rate)
        }
        do {
            let payload = LoanRecordBuilder.loanPayload(loan, events: remaining)
            try await env.api.putVoid("/loan/\(loan.id)", body: payload)
            env.showMobileToast("已删除", style: .success)
            await load()
        } catch {
            loadError = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 简单进度条

private struct LoanMiniProgress: View {
    let progress: Double
    let tint: Color
    var height: CGFloat = 4

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(tint.opacity(0.14))
                Capsule()
                    .fill(tint)
                    .frame(width: max(0, min(proxy.size.width, proxy.size.width * min(max(progress, 0), 1))))
            }
        }
        .frame(height: height)
    }
}
