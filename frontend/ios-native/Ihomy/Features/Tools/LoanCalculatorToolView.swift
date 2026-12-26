import SwiftUI

/// 贷款计算器:贷款试算 / 提前还款对比 / 反推利率三套纯前端算法 + 还款明细。
/// 计算公式、金额分单位取整与校验错误码逐条对齐 Web `utils/loan.js` 与 `views/tools/LoanCalculator.vue`。
/// 「贷款记录」直接挂原生 `LoanListView`(与 Web 同页签内嵌 LoanRecords.vue 一致)。
struct LoanCalculatorToolView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab = "calc"
    @State private var form = ToolsLoanFormState()
    @State private var prepay = ToolsLoanPrepayState()
    @State private var solve = ToolsLoanSolveState()
    @State private var prepayView = ToolsLoanEngine.STRATEGY_SHORTEN
    @State private var detailMode = "month"
    @State private var page = 1
    @State private var pageSize = 12

    private let yearsQuick = [5, 10, 15, 20, 25, 30]

    private var palette: ThemePalette { env.theme.palette }
    private var twoColumn: Bool {
        !env.layout.isMobileLayout && UIScreen.main.bounds.width > 920
    }
    private var months: Int {
        max(0, Int(ToolsLoanEngine.jsRound(form.years * 12)))
    }
    private var combinedTotalWan: Double {
        (form.commercialAmount.isFinite ? form.commercialAmount : 0) + (form.fundAmount.isFinite ? form.fundAmount : 0)
    }
    private var isCombined: Bool {
        tab != "solve" && form.type == ToolsLoanEngine.LOAN_COMBINED
    }
    private var isFund: Bool { form.type == ToolsLoanEngine.LOAN_FUND }
    private var isEqualPrincipal: Bool { form.method == ToolsLoanEngine.REPAY_PRINCIPAL }

    private func wanToYuan(_ wan: Double) -> Double {
        max(0, wan.isFinite ? wan : 0) * 10000
    }

    private var singleRateBinding: Binding<Double> {
        Binding(
            get: { isFund ? form.fundRate : form.commercialRate },
            set: { newValue in
                if isFund { form.fundRate = newValue } else { form.commercialRate = newValue }
            }
        )
    }

    private var loanInput: ToolsLoanInput {
        ToolsLoanInput(
            type: form.type,
            method: form.method,
            months: months,
            amount: wanToYuan(form.amount),
            rate: isFund ? form.fundRate : form.commercialRate,
            commercialAmount: wanToYuan(form.commercialAmount),
            commercialRate: form.commercialRate,
            fundAmount: wanToYuan(form.fundAmount),
            fundRate: form.fundRate
        )
    }

    private var calcResult: ToolsLoanResult {
        ToolsLoanEngine.calculateLoan(loanInput)
    }

    private var prepayResult: ToolsLoanPrepayResult {
        let maxPaid = max(0, months - 1)
        let paid = min(max(0, Int(ToolsLoanEngine.jsRound(prepay.paidMonths))), maxPaid)
        return ToolsLoanEngine.prepaymentComparison(
            ToolsLoanPrepayInput(
                loan: loanInput,
                paidPeriods: paid,
                prepayAmount: max(0, prepay.amount.isFinite ? prepay.amount : 0),
                alloc: prepay.alloc
            )
        )
    }

    private var remainingPrincipal: Double {
        prepayResult.valid ? prepayResult.remainingPrincipal : 0
    }

    private var solveResult: ToolsLoanSolveResult {
        ToolsLoanEngine.solveRate(
            ToolsLoanSolveInput(
                amount: wanToYuan(solve.amount),
                months: max(0, Int(ToolsLoanEngine.jsRound(solve.years * 12))),
                payment: max(0, solve.payment.isFinite ? solve.payment : 0),
                firstPayment: solve.firstPayment > 0 ? solve.firstPayment : 0,
                firstDays: solve.firstDays > 0 ? solve.firstDays : 0,
                method: solve.method
            )
        )
    }

    private var inputErrorCode: String {
        tab == "solve" ? solveResult.error : calcResult.error
    }

    private var inputError: String {
        switch inputErrorCode {
        case "NO_AMOUNT": return "请填写大于 0 的贷款金额"
        case "BAD_PERIODS": return "请填写 1~40 年的贷款期限"
        case "NO_PAYMENT": return "请填写大于 0 的每期还款额"
        case "PAYMENT_TOO_LOW": return "每期还款额不足以还清本金，请核对贷款总额、期限与每期还款额"
        case "RATE_TOO_HIGH": return "按当前还款额反推的利率超出常规范围，请核对每期还款额"
        case "BAD_FIRST_DAYS": return "首期计息天数需在 1~366 天之间"
        case "FIRST_PAYMENT_TOO_LOW": return "首期还款额连首期利息都不够，请核对首期还款额与计息天数"
        default: return ""
        }
    }

    private var viewRows: [ToolsLoanRow] {
        if tab == "calc" { return calcResult.rows }
        if tab == "solve" { return solveResult.rows }
        guard prepayResult.valid else { return [] }
        return (prepayView == ToolsLoanEngine.STRATEGY_REDUCE ? prepayResult.reduce : prepayResult.shorten)?.rows ?? []
    }

    private var pagedRows: [ToolsLoanRow] {
        let start = max(0, (page - 1) * pageSize)
        guard start < viewRows.count else { return [] }
        return Array(viewRows[start..<min(viewRows.count, start + pageSize)])
    }

    private var rowsKey: String {
        [
            tab, form.type, form.method,
            String(format: "%.4f|%.4f|%.4f|%.4f|%.4f|%.4f|%.4f", form.amount, form.commercialAmount, form.fundAmount, form.commercialRate, form.fundRate, form.years, form.rateFallback),
            String(format: "%.2f|%.2f|%@", prepay.paidMonths, prepay.amount, prepay.alloc),
            String(format: "%.2f|%.4f|%.4f|%.4f|%.2f|%@", solve.amount, solve.years, solve.payment, solve.firstPayment, solve.firstDays, solve.method),
            prepayView,
        ].joined(separator: "#")
    }

    var body: some View {
        Group {
            if tab == "rec" {
                recBody
            } else {
                calculatorBody
            }
        }
        .navigationTitle("贷款计算器")
    }

    private var recBody: some View {
        VStack(spacing: 0) {
            toolbar
                .padding(.bottom, 4)
            LoanListView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background { background }
    }

    private var calculatorBody: some View {
        ScrollView {
            VStack(spacing: 16) {
                toolbar
                if !inputError.isEmpty {
                    ToolsNotice(message: inputError)
                }
                if twoColumn {
                    HStack(alignment: .top, spacing: 16) {
                        VStack(spacing: 16) { leftColumn }
                            .frame(maxWidth: .infinity, alignment: .top)
                        VStack(spacing: 16) { rightColumn }
                            .frame(maxWidth: .infinity, alignment: .top)
                    }
                } else {
                    VStack(spacing: 16) {
                        leftColumn
                        rightColumn
                    }
                }
                if tab == "prepay" {
                    compareCard
                }
                detailCard
                Text("金额单位为元；试算结果仅供参考，实际以贷款合同与银行出账为准；提前还款未计入违约金、评估费、保险费等费用。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(4)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.top, 10)
            .padding(.bottom, 30)
            .frame(maxWidth: 1160)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background { background }
        .onChange(of: rowsKey) { _, _ in page = 1 }
        .onChange(of: pageSize) { _, _ in page = 1 }
        .onChange(of: form.type) { _, newValue in
            if newValue != ToolsLoanEngine.LOAN_COMBINED { prepay.alloc = ToolsLoanEngine.ALLOC_PROPORTION }
        }
    }

    @ViewBuilder
    private var background: some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private var toolbar: some View {
        ToolsToolbarBar {
            ToolsSegmented(
                options: [
                    ("calc", "贷款试算"),
                    ("prepay", "提前还款"),
                    ("solve", "反推利率"),
                    ("rec", "贷款记录"),
                ],
                selection: $tab
            )
        } trailing: {
            Button {
                resetForm()
            } label: {
                Label("重置", systemImage: "arrow.counterclockwise")
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
        .padding(.top, 10)
    }

    private func resetForm() {
        form = ToolsLoanFormState()
        prepay = ToolsLoanPrepayState()
        solve = ToolsLoanSolveState()
        prepayView = ToolsLoanEngine.STRATEGY_SHORTEN
        detailMode = "month"
        page = 1
    }

    // MARK: 布局列

    @ViewBuilder
    private var leftColumn: some View {
        if tab == "solve" {
            solveParamsCard
        } else {
            paramsCard
            if tab == "prepay" { prepayParamsCard }
        }
    }

    @ViewBuilder
    private var rightColumn: some View {
        if tab == "calc" {
            calcSummaryCard
        } else if tab == "prepay" {
            prepaySummaryCard
        } else {
            solveSummaryCard
        }
    }

    // MARK: 通用 UI

    private func card<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            content()
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func sectionLabel(_ title: String) -> some View {
        Text(title)
            .font(.system(size: 16, weight: .semibold))
            .foregroundStyle(palette.text)
            .padding(.bottom, 14)
    }

    @ViewBuilder
    private func fieldBlock<Content: View>(_ title: String, unit: String? = nil, last: Bool = false, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 2) {
                Text(title)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                if let unit {
                    Text(unit)
                        .font(.system(size: 13, weight: .regular))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            content()
        }
        .padding(.bottom, last ? 0 : 16)
    }

    private func hint(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func numberField(_ value: Binding<Double>, range: ClosedRange<Double>, precision: Int) -> some View {
        ToolsLoanDecimalField(value: value, range: range, precision: precision)
    }

    private func quickYears(_ binding: Binding<Double>) -> some View {
        ToolsFlowLayout(spacing: 6, lineSpacing: 6) {
            ForEach(yearsQuick, id: \.self) { year in
                let on = Int(ToolsLoanEngine.jsRound(binding.wrappedValue)) == year
                Button {
                    binding.wrappedValue = Double(year)
                } label: {
                    Text("\(year)年")
                        .font(.system(size: 12, weight: on ? .semibold : .regular))
                        .foregroundStyle(on ? palette.brand : palette.textSecondary)
                        .frame(height: 26)
                        .padding(.horizontal, 10)
                        .background(on ? palette.brand.opacity(0.10) : Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(on ? palette.brand : palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func tile(_ label: String, _ value: String, note: String? = nil, emphasis: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 19, weight: .bold))
                .foregroundStyle(emphasis ? (palette.isWarm ? palette.accent : palette.brand) : palette.text)
                .lineLimit(2)
                .minimumScaleFactor(0.6)
            if let note, !note.isEmpty {
                Text(note)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(
            emphasis ? palette.brand.opacity(palette.isWarm ? 0.12 : 0.16) : palette.cardSecondary.opacity(0.75),
            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
        )
    }

    private func miniRow(_ label: String, _ value: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 6)
            Text(value)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.text)
                .multilineTextAlignment(.trailing)
        }
    }

    private func miniBox<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            content()
        }
        .padding(.top, 12)
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    private func tileGrid<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        let cols = twoColumn
            ? [GridItem(.flexible(), spacing: 10, alignment: .top), GridItem(.flexible(), spacing: 10, alignment: .top)]
            : [GridItem(.flexible(), spacing: 10, alignment: .top)]
        return LazyVGrid(columns: cols, alignment: .leading, spacing: 10) { content() }
    }

    private func money(_ value: Double) -> String {
        ToolsLoanEngine.formatYuan(value, digits: 2)
    }

    private func percent(_ value: Double) -> String {
        String(format: "%.2f%%", (value.isFinite ? value : 0) * 100)
    }

    private func rateText(_ value: Double) -> String {
        String(format: "%.4f", value.isFinite ? value : 0)
    }

    private func partLabel(_ key: String) -> String {
        key == "fund" ? "公积金部分" : "商贷部分"
    }

    private func levelRate(_ value: Double) -> String {
        if value == floor(value) { return String(Int(value)) }
        return String(value)
    }

    // MARK: 贷款参数

    private var paramsCard: some View {
        card {
            sectionLabel("贷款参数")
            fieldBlock("贷款类型") {
                ToolsSegmented(
                    options: [
                        (ToolsLoanEngine.LOAN_COMMERCIAL, "商业贷款"),
                        (ToolsLoanEngine.LOAN_FUND, "公积金贷款"),
                        (ToolsLoanEngine.LOAN_COMBINED, "组合贷款"),
                    ],
                    selection: $form.type
                )
            }

            if form.type == ToolsLoanEngine.LOAN_COMBINED {
                fieldBlock("商业贷款额度", unit: "（万元）") {
                    numberField($form.commercialAmount, range: 0...99999, precision: 2)
                }
                fieldBlock("商业贷款年利率", unit: "（%）") {
                    numberField($form.commercialRate, range: 0...36, precision: 4)
                }
                fieldBlock("公积金额度", unit: "（万元）") {
                    numberField($form.fundAmount, range: 0...99999, precision: 2)
                }
                fieldBlock("公积金贷款年利率", unit: "（%）") {
                    VStack(alignment: .leading, spacing: 6) {
                        numberField($form.fundRate, range: 0...36, precision: 4)
                        hint("利率以贷款合同或银行最新公告为准，可直接修改")
                    }
                }
                miniBox {
                    miniRow("贷款合计", "\(money(combinedTotalWan)) 万元")
                    miniRow("还款期数", "\(months) 期")
                }
                .padding(.bottom, 16)
            } else {
                fieldBlock("贷款总额", unit: "（万元）") {
                    numberField($form.amount, range: 0...99999, precision: 2)
                }
                fieldBlock(isFund ? "公积金贷款年利率" : "商业贷款年利率", unit: "（%）") {
                    VStack(alignment: .leading, spacing: 6) {
                        numberField(singleRateBinding, range: 0...36, precision: 4)
                        hint("利率以贷款合同或银行最新公告为准，可直接修改")
                    }
                }
            }

            fieldBlock("贷款期限", unit: "（年）") {
                VStack(alignment: .leading, spacing: 8) {
                    numberField($form.years, range: 1...40, precision: 0)
                    quickYears($form.years)
                }
            }

            fieldBlock("还款方式", last: true) {
                VStack(alignment: .leading, spacing: 6) {
                    ToolsSegmented(
                        options: [
                            (ToolsLoanEngine.REPAY_INSTALLMENT, "等额本息"),
                            (ToolsLoanEngine.REPAY_PRINCIPAL, "等额本金"),
                        ],
                        selection: $form.method
                    )
                    hint(isEqualPrincipal ? "每月归还本金固定，月供逐月递减" : "每月还款额固定，前期利息占比高于后期")
                }
            }
        }
    }

    @ViewBuilder
    private var prepayParamsCard: some View {
        let result = prepayResult
        card {
            sectionLabel("提前还款参数")
            fieldBlock("已还期数", unit: "（月）") {
                VStack(alignment: .leading, spacing: 6) {
                    numberField($prepay.paidMonths, range: 0...Double(max(0, months - 1)), precision: 0)
                    hint("提前还款发生在该期还款之后，例如填 12 表示第 12 期还完后还款")
                }
            }
            fieldBlock("提前还款金额", unit: "（元）") {
                VStack(alignment: .leading, spacing: 8) {
                    numberField($prepay.amount, range: 0...999_999_999, precision: 2)
                    ToolsFlowLayout(spacing: 6, lineSpacing: 6) {
                        quickPrepayButton("10 万", 100000)
                        quickPrepayButton("20 万", 200000)
                        quickPrepayButton("30 万", 300000)
                        quickPrepayButton("一次结清", remainingPrincipal)
                    }
                    if result.valid && result.prepayCapped {
                        hint("超出剩余本金，按剩余本金 \(money(result.remainingPrincipal)) 元计算（等价一次结清）")
                    }
                }
            }
            if form.type == ToolsLoanEngine.LOAN_COMBINED {
                fieldBlock("提前还款分摊") {
                    VStack(alignment: .leading, spacing: 6) {
                        ToolsSegmented(
                            options: [
                                (ToolsLoanEngine.ALLOC_PROPORTION, "按剩余本金比例"),
                                (ToolsLoanEngine.ALLOC_HIGH_RATE, "优先偿还利率高的一方"),
                            ],
                            selection: $prepay.alloc
                        )
                        hint("组合贷款下，提前还款金额在商贷与公积金之间如何分摊")
                    }
                }
            }
            if result.valid {
                miniBox {
                    miniRow("已还本金", money(result.paidPrincipal))
                    miniRow("已还利息", money(result.paidInterest))
                    if form.type == ToolsLoanEngine.LOAN_COMBINED {
                        miniRow("商贷部分", money(result.alloc["commercial"] ?? 0))
                        miniRow("公积金部分", money(result.alloc["fund"] ?? 0))
                    }
                }
            }
        }
    }

    private func quickPrepayButton(_ title: String, _ target: Double) -> some View {
        Button {
            prepay.amount = target
        } label: {
            Text(title)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .frame(height: 26)
                .padding(.horizontal, 10)
                .background(Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    // MARK: 反推参数

    private var isSolvePrincipal: Bool {
        solve.method == ToolsLoanEngine.REPAY_PRINCIPAL
    }

    private var solveParamsCard: some View {
        card {
            sectionLabel("已知信息")
            fieldBlock("贷款总额", unit: "（万元）") {
                numberField($solve.amount, range: 0...99999, precision: 2)
            }
            fieldBlock("贷款期限", unit: "（年）") {
                VStack(alignment: .leading, spacing: 8) {
                    numberField($solve.years, range: 1...40, precision: 0)
                    quickYears($solve.years)
                }
            }
            fieldBlock(isSolvePrincipal ? "首期还款额" : "每期还款额", unit: "（元）") {
                VStack(alignment: .leading, spacing: 6) {
                    numberField($solve.payment, range: 0...999_999_999, precision: 2)
                    hint(isSolvePrincipal ? "等额本金每期还款额逐月递减，请填第 1 期的金额" : "照抄账单上每期应还的金额，位数填得越全，反推越准")
                }
            }
            fieldBlock("首期还款额（选填）", unit: "（元）") {
                VStack(alignment: .leading, spacing: 6) {
                    numberField($solve.firstPayment, range: 0...999_999_999, precision: 2)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("首期计息天数（选填）")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        numberField($solve.firstDays, range: 0...366, precision: 0)
                    }
                    .padding(.top, 6)
                    hint("放款日到首个还款日不足或超过整月时，账单首期金额与后续不同——照账单补这两项，反推更准；不填按整月口径")
                }
            }
            fieldBlock("还款方式", last: true) {
                VStack(alignment: .leading, spacing: 6) {
                    ToolsSegmented(
                        options: [
                            (ToolsLoanEngine.REPAY_INSTALLMENT, "等额本息"),
                            (ToolsLoanEngine.REPAY_PRINCIPAL, "等额本金"),
                        ],
                        selection: $solve.method
                    )
                    hint("账单上每期金额一样就选等额本息，逐月减少才是等额本金")
                }
            }
        }
    }

    // MARK: 试算结果

    private var calcSummaryCard: some View {
        let summary = calcResult.summary
        let parts = calcResult.parts
        return card {
            sectionLabel("试算结果")
            tileGrid {
                tile(
                    isEqualPrincipal ? "首月月供" : "每月月供",
                    money(summary.firstPayment),
                    note: isEqualPrincipal ? "每月递减 \(money(summary.monthlyDecrease))" : "每期固定不变",
                    emphasis: true
                )
                tile("利息总额", money(summary.totalInterest), note: "占本金 \(percent(summary.interestRatio))")
                tile("还款总额", money(summary.totalPayment), note: "本金 \(money(summary.totalPrincipal))")
                if isEqualPrincipal {
                    tile("末月月供", money(summary.lastPayment), note: "\(summary.months) 期")
                } else {
                    tile("还款期数", "\(summary.months)", note: "\(levelRate(form.years)) 年")
                }
            }
            if form.type == ToolsLoanEngine.LOAN_COMBINED && !parts.isEmpty {
                partTable(parts: parts)
                    .padding(.top, 16)
            }
        }
    }

    private func partTable(parts: [ToolsLoanPartSummary]) -> some View {
        ToolsLoanSimpleTable(
            columns: [("贷款部分", 110, .leading), ("年利率", 86, .trailing), ("月供", 112, .trailing), ("利息合计", 120, .trailing)],
            rows: parts.map { p in
                [partLabel(p.key), "\(levelRate(p.rate))%", money(p.firstPayment), money(p.totalInterest)]
            }
        )
    }

    // MARK: 提前还款概览

    @ViewBuilder
    private var prepaySummaryCard: some View {
        let result = prepayResult
        card {
            sectionLabel("提前还款概览")
            if result.valid {
                tileGrid {
                    tile("剩余本金", money(result.remainingPrincipal), note: "第 \(result.paidPeriods) 期还款后", emphasis: true)
                    tile("剩余利息", money(result.remainingInterest), note: "剩余期数 \(result.remainPeriods)")
                    tile("提前还款金额", money(result.prepayAmount), note: form.type == ToolsLoanEngine.LOAN_COMBINED ? "分摊见左栏" : "单一贷款")
                    tile("原计划利息总额", money(result.baseline?.totalInterest ?? 0), note: "已还 \(money(result.paidInterest)) + 剩余 \(money(result.remainingInterest))")
                }
                if result.prepayZero {
                    hint("填入提前还款金额后，可以看到两种处理方式各能省下多少利息、缩短多少期数")
                        .padding(.top, 12)
                }
            } else {
                hint("请先填写有效的贷款金额与贷款期限")
            }
        }
    }

    // MARK: 反推结果

    @ViewBuilder
    private var solveSummaryCard: some View {
        let result = solveResult
        card {
            sectionLabel("反推结果")
            if result.valid {
                tileGrid {
                    tile("年利率", "\(rateText(result.annualRate))%", note: "月利率 \(rateText(result.monthlyRate))%", emphasis: true)
                    tile("实际年化利率", "\(rateText(result.effectiveRate))%", note: "本金逐月减少后的真实资金成本")
                    tile("还款总额", money(result.summary.totalPayment), note: "本金 \(money(result.summary.totalPrincipal))")
                    tile("利息总额", money(result.summary.totalInterest), note: "占本金 \(percent(result.summary.interestRatio))")
                }
                miniBox {
                    miniRow("表面费率", "\(rateText(result.surfaceRate))%")
                    miniRow("按该利率正算月供", money(result.checkPayment))
                }
                .padding(.top, 12)
                hint("表面费率 = 利息合计 ÷ 本金 ÷ 年数，分期产品常用这个口径宣传；按月还款时本金逐月减少，实际年化利率通常明显更高，两者的差距就是利息的真实成本。")
                    .padding(.top, 12)
            } else {
                hint("请填写贷款总额、期限与每期还款额")
            }
        }
    }

    // MARK: 提前还款方案对比

    private struct CompareRow {
        let key: String
        let name: String
        let payment: Double
        let decrease: Double
        let monthlySaved: Double
        let periods: Int
        let savedPeriods: Int
        let remainingInterest: Double
        let savedInterest: Double
        let savedRatio: Double
        let closePeriod: Int
        var best: Bool
    }

    private var compareRows: [CompareRow] {
        let r = prepayResult
        guard r.valid, let baseline = r.baseline, let shorten = r.shorten, let reduce = r.reduce else { return [] }
        let base = CompareRow(
            key: "BASE", name: "不提前还款", payment: baseline.nextPayment, decrease: baseline.monthlyDecrease,
            monthlySaved: 0, periods: baseline.periods, savedPeriods: 0, remainingInterest: baseline.remainingInterest,
            savedInterest: 0, savedRatio: 0, closePeriod: r.months, best: false
        )
        var options = [
            CompareRow(
                key: ToolsLoanEngine.STRATEGY_SHORTEN, name: "缩短年限（月供不变）", payment: shorten.firstPayment,
                decrease: shorten.monthlyDecrease, monthlySaved: shorten.monthlySaved, periods: shorten.periods,
                savedPeriods: shorten.savedPeriods, remainingInterest: shorten.remainingInterest,
                savedInterest: shorten.savedInterest, savedRatio: shorten.savedRatio,
                closePeriod: r.paidPeriods + shorten.periods, best: false
            ),
            CompareRow(
                key: ToolsLoanEngine.STRATEGY_REDUCE, name: "减少月供（期限不变）", payment: reduce.firstPayment,
                decrease: reduce.monthlyDecrease, monthlySaved: reduce.monthlySaved, periods: reduce.periods,
                savedPeriods: reduce.savedPeriods, remainingInterest: reduce.remainingInterest,
                savedInterest: reduce.savedInterest, savedRatio: reduce.savedRatio,
                closePeriod: r.paidPeriods + reduce.periods, best: false
            ),
        ]
        let bestInterest = options.map(\.savedInterest).max() ?? 0
        for i in options.indices {
            options[i].best = options[i].savedInterest > 0 && options[i].savedInterest == bestInterest
        }
        return [base] + options
    }

    private var compareCard: some View {
        card {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text("提前还款方案对比")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("同一时点、同一笔金额下两种处理方式的差别")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.bottom, 14)

            let rows = compareRows
            if rows.isEmpty {
                hint("请先填写有效的贷款金额与贷款期限")
            } else {
                ToolsLoanSimpleTable(
                    columns: [
                        ("方案", 150, .leading),
                        ("月供", 150, .trailing),
                        ("剩余期数", 118, .trailing),
                        ("剩余利息", 128, .trailing),
                        ("节省利息", 138, .trailing),
                        ("结清", 112, .trailing),
                    ],
                    rows: rows.map { row in
                        var payment = row.periods > 0 ? money(row.payment) : "—"
                        if row.decrease > 0 {
                            payment += "\n每月递减 \(money(row.decrease))"
                        } else if row.monthlySaved > 0 && row.periods > 0 {
                            payment += "\n每月少还 \(money(row.monthlySaved))"
                        }
                        var periods = "\(row.periods)"
                        if row.savedPeriods > 0 { periods += "\n少 \(row.savedPeriods) 期" }
                        var saved = row.savedInterest > 0 ? money(row.savedInterest) : "—"
                        if row.savedRatio > 0 { saved += "\n节省占比 \(percent(row.savedRatio))" }
                        let close = row.periods > 0 ? "第 \(row.closePeriod) 期" : "已结清"
                        return [row.best ? "\(row.name) · 最优" : row.name, payment, periods, money(row.remainingInterest), saved, close]
                    }
                )
            }
        }
    }

    // MARK: 明细

    private var detailTitle: String {
        if tab == "prepay" { return "提前还款后还款明细" }
        if tab == "solve" { return "按反推利率的还款明细" }
        return "还款明细"
    }

    private var detailEmptyText: String {
        if tab == "solve" { return "请填写贷款总额、期限与每期还款额" }
        if !calcResult.valid { return "请先填写有效的贷款金额与贷款期限" }
        if tab == "prepay" && prepayResult.valid {
            let option = prepayView == ToolsLoanEngine.STRATEGY_REDUCE ? prepayResult.reduce : prepayResult.shorten
            if option?.periods == 0 { return "该方案下贷款已结清，没有后续还款明细" }
        }
        return "请先填写有效的贷款金额与贷款期限"
    }

    private var yearlyRows: [(year: Int, payment: Double, principal: Double, interest: Double, balance: Double)] {
        var out: [(year: Int, payment: Double, principal: Double, interest: Double, balance: Double)] = []
        for r in viewRows {
            let year = Int(ceil(Double(r.period) / 12.0))
            if out.isEmpty || out[out.count - 1].year != year {
                out.append((year, r.payment, r.principal, r.interest, r.balance))
            } else {
                var cur = out[out.count - 1]
                cur.payment += r.payment
                cur.principal += r.principal
                cur.interest += r.interest
                cur.balance = r.balance
                out[out.count - 1] = cur
            }
        }
        return out
    }

    private var detailCard: some View {
        let rows = viewRows
        return card {
            HStack(alignment: .center, spacing: 10) {
                Text(detailTitle)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                ToolsFlowLayout(spacing: 8, lineSpacing: 8) {
                    if tab == "prepay" {
                        ToolsSegmented(
                            options: [
                                (ToolsLoanEngine.STRATEGY_SHORTEN, "缩短年限（月供不变）"),
                                (ToolsLoanEngine.STRATEGY_REDUCE, "减少月供（期限不变）"),
                            ],
                            selection: $prepayView
                        )
                    }
                    ToolsSegmented(
                        options: [("month", "按月"), ("year", "按年")],
                        selection: $detailMode
                    )
                }
            }
            .padding(.bottom, 14)

            if tab == "prepay" && isCombined && prepayResult.valid {
                let parts = (prepayView == ToolsLoanEngine.STRATEGY_REDUCE ? prepayResult.reduce : prepayResult.shorten)?.parts ?? []
                if !parts.isEmpty {
                    ToolsLoanSimpleTable(
                        columns: [
                            ("贷款部分", 110, .leading),
                            ("年利率", 86, .trailing),
                            ("剩余本金", 126, .trailing),
                            ("本次提前还款", 126, .trailing),
                            ("月供", 128, .trailing),
                            ("剩余期数", 104, .trailing),
                            ("节省利息", 126, .trailing),
                        ],
                        rows: parts.map { part in
                            var first = part.periods > 0 ? money(part.firstPayment) : "—"
                            if part.monthlyDecrease > 0 { first += "\n每月递减 \(money(part.monthlyDecrease))" }
                            return [partLabel(part.key), "\(levelRate(part.rate))%", money(part.remaining), money(part.prepayAmount), first, "\(part.periods)", money(part.savedInterest)]
                        }
                    )
                    .padding(.bottom, 14)
                }
            }

            if rows.isEmpty {
                hint(detailEmptyText)
            } else {
                if detailMode == "month" {
                    monthDetailTable(rows: pagedRows)
                    pager(total: rows.count)
                } else {
                    yearDetailTable
                }
                if tab == "prepay" {
                    hint("自第 \(prepayResult.paidPeriods) 期之后按新计划还款，未计入提前还款违约金等费用")
                        .padding(.top, 12)
                }
            }
        }
    }

    private func monthDetailTable(rows: [ToolsLoanRow]) -> some View {
        var columns: [(String, CGFloat, HorizontalAlignment)] = [
            ("期数", 76, .trailing),
            ("月供", 112, .trailing),
        ]
        if isCombined {
            columns.append(("商贷部分", 112, .trailing))
            columns.append(("公积金部分", 112, .trailing))
        }
        columns.append(("本金", 112, .trailing))
        columns.append(("利息", 112, .trailing))
        columns.append(("剩余本金", 126, .trailing))
        let tableRows: [[String]] = rows.map { row in
            var cells = ["\(row.period)", money(row.payment)]
            if isCombined {
                cells.append(row.splitCommercial == nil ? "—" : money(row.splitCommercial ?? 0))
                cells.append(row.splitFund == nil ? "—" : money(row.splitFund ?? 0))
            }
            cells.append(contentsOf: [money(row.principal), money(row.interest), money(row.balance)])
            return cells
        }
        return ToolsLoanSimpleTable(columns: columns, rows: tableRows)
    }

    private var yearDetailTable: some View {
        let rows = yearlyRows
        return ToolsLoanSimpleTable(
            columns: [
                ("年份", 76, .trailing),
                ("月供", 124, .trailing),
                ("本金", 124, .trailing),
                ("利息", 124, .trailing),
                ("剩余本金", 136, .trailing),
            ],
            rows: rows.map { row in
                ["\(row.year)", money(row.payment), money(row.principal), money(row.interest), money(row.balance)]
            }
        )
    }

    private func pager(total: Int) -> some View {
        let totalPages = max(1, Int(ceil(Double(total) / Double(pageSize))))
        let safePage = min(max(1, page), totalPages)
        return HStack(spacing: 8) {
            Text("共 \(total) 条")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 6)
            HStack(spacing: 4) {
                ForEach([12, 24, 60], id: \.self) { size in
                    Button {
                        pageSize = size
                    } label: {
                        Text("\(size)")
                            .font(.system(size: 11.5, weight: pageSize == size ? .semibold : .regular))
                            .foregroundStyle(pageSize == size ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 4)
                            .background(pageSize == size ? palette.brand : Color.clear, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            Button {
                page = max(1, safePage - 1)
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 11, weight: .semibold))
                    .frame(width: 28, height: 28)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(safePage <= 1)
            .opacity(safePage <= 1 ? 0.4 : 1)
            Text("\(safePage) / \(totalPages)")
                .font(.system(size: 12))
                .monospacedDigit()
                .foregroundStyle(palette.text)
            Button {
                page = min(totalPages, safePage + 1)
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 11, weight: .semibold))
                    .frame(width: 28, height: 28)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(safePage >= totalPages)
            .opacity(safePage >= totalPages ? 0.4 : 1)
        }
        .foregroundStyle(palette.textSecondary)
        .padding(.top, 12)
    }
}

// MARK: - 表单状态

private struct ToolsLoanFormState {
    var type = ToolsLoanEngine.LOAN_COMMERCIAL
    var method = ToolsLoanEngine.REPAY_INSTALLMENT
    var amount = 100.0
    var commercialAmount = 70.0
    var fundAmount = 30.0
    var commercialRate = 3.1
    var fundRate = 2.6
    var years = 30.0
    var rateFallback = 0.0
}

private struct ToolsLoanPrepayState {
    var paidMonths = 12.0
    var amount = 200000.0
    var alloc = ToolsLoanEngine.ALLOC_PROPORTION
}

private struct ToolsLoanSolveState {
    var amount = 100.0
    var years = 30.0
    var payment = 4270.16
    var firstPayment = 0.0
    var firstDays = 0.0
    var method = ToolsLoanEngine.REPAY_INSTALLMENT
}

// MARK: - 数值输入框

private struct ToolsLoanDecimalField: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var value: Double
    let range: ClosedRange<Double>
    let precision: Int

    var body: some View {
        let palette = env.theme.palette
        TextField(
            "",
            value: Binding(
                get: {
                    let v = value.isFinite ? value : 0
                    return min(range.upperBound, max(range.lowerBound, v))
                },
                set: { newValue in
                    let v = newValue.isFinite ? newValue : 0
                    value = min(range.upperBound, max(range.lowerBound, v))
                }
            ),
            format: .number.precision(.fractionLength(0...precision))
        )
        .keyboardType(.decimalPad)
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .font(.system(size: 14, weight: .medium))
        .foregroundStyle(palette.text)
        .ihomyField(palette: palette)
    }
}

// MARK: - 明细表格

private struct ToolsLoanSimpleTable: View {
    @Environment(AppEnvironment.self) private var env
    let columns: [(title: String, width: CGFloat, alignment: HorizontalAlignment)]
    let rows: [[String]]

    var body: some View {
        let palette = env.theme.palette
        let totalWidth = columns.reduce(0) { $0 + $1.width }
        ScrollView(.horizontal, showsIndicators: true) {
            VStack(spacing: 0) {
                HStack(spacing: 0) {
                    ForEach(Array(columns.enumerated()), id: \.offset) { _, col in
                        Text(col.title)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .multilineTextAlignment(col.alignment == .leading ? .leading : .trailing)
                            .frame(width: col.width, alignment: col.alignment == .leading ? .leading : .trailing)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 9)
                    }
                }
                .background(palette.backgroundSecondary.opacity(0.55))

                ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                    HStack(spacing: 0) {
                        ForEach(Array(columns.enumerated()), id: \.offset) { colIndex, col in
                            Text(colIndex < row.count ? row[colIndex] : "")
                                .font(ToolsUI.mono(11.5, colIndex == 0 ? .medium : .regular))
                                .foregroundStyle(palette.text)
                                .multilineTextAlignment(col.alignment == .leading ? .leading : .trailing)
                                .lineSpacing(2)
                                .frame(width: col.width, alignment: col.alignment == .leading ? .leading : .trailing)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 8)
                        }
                    }
                    .background(index.isMultiple(of: 2) ? Color.clear : palette.backgroundSecondary.opacity(0.22))
                    Rectangle().fill(palette.line).frame(height: 1)
                }
            }
            .frame(minWidth: totalWidth, alignment: .leading)
            .background(palette.card)
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
    }
}
