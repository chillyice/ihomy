import SwiftUI

// MARK: - 事件编辑请求

struct LoanEventEditorRequest: Identifiable {
    let id = UUID()
    let type: String
    let event: LoanEventItem?
    let loan: LoanView
    let presetPeriod: Int?
}

private struct LoanCreateResponse: Decodable {
    let id: Int64?
}

private func loanInputNumber(_ value: Double) -> String {
    guard value.isFinite else { return "" }
    var text = String(format: "%.4f", value)
    while text.hasSuffix("0") { text.removeLast() }
    if text.hasSuffix(".") { text.removeLast() }
    return text
}

private func loanNonEmpty(_ text: String?) -> String? {
    guard let text else { return nil }
    let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
    return trimmed.isEmpty ? nil : trimmed
}

// MARK: - 表单风格

private struct LoanFormField<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var hint: String?
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            content()
            if let hint, !hint.isEmpty {
                Text(hint)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

private extension View {
    func loanEditorInput(_ palette: ThemePalette) -> some View {
        self
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}

// MARK: - 贷款新增/编辑

struct LoanEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: LoanView?
    let canBind: Bool
    let accounts: [LoanAccountOption]
    let groupNames: [String]
    let onSaved: (Int64?) -> Void

    @State private var name: String
    @State private var contractNo: String
    @State private var channel: String
    @State private var method: String
    @State private var amountWanText: String
    @State private var yearsText: String
    @State private var rateText: String
    @State private var accountId: Int64?
    @State private var groupName: String
    @State private var hasLoanDate: Bool
    @State private var loanDate: Date
    @State private var hasFirstPayDate: Bool
    @State private var firstPayDate: Date
    @State private var firstPaymentText: String
    @State private var note: String
    @State private var saving = false
    @State private var formError: String?

    init(
        existing: LoanView?,
        canBind: Bool,
        accounts: [LoanAccountOption],
        groupNames: [String],
        onSaved: @escaping (Int64?) -> Void
    ) {
        self.existing = existing
        self.canBind = canBind
        self.accounts = accounts
        self.groupNames = groupNames
        self.onSaved = onSaved
        let months = existing?.months ?? 360
        let loanDateText = existing?.loanDate ?? ""
        let firstPayText = existing?.firstPayDate ?? ""
        let firstPayment = existing?.firstPayment ?? 0
        _name = State(initialValue: existing?.name ?? "")
        _contractNo = State(initialValue: existing?.contractNo ?? "")
        _channel = State(initialValue: existing?.channel ?? "COMMERCIAL")
        _method = State(initialValue: existing?.method ?? LoanEngine.methodInstallment)
        _amountWanText = State(initialValue: loanInputNumber((existing?.amount ?? 1_000_000) / 10000))
        _yearsText = State(initialValue: String(max(1, Int((Double(months) / 12).rounded()))))
        _rateText = State(initialValue: loanInputNumber(existing?.rate ?? 3.1))
        _accountId = State(initialValue: existing?.accountId)
        _groupName = State(initialValue: existing?.groupName ?? "")
        _hasLoanDate = State(initialValue: !loanDateText.isEmpty)
        _loanDate = State(initialValue: IhomyDate.date(loanDateText) ?? Date())
        _hasFirstPayDate = State(initialValue: !firstPayText.isEmpty)
        _firstPayDate = State(initialValue: IhomyDate.date(firstPayText) ?? Date())
        _firstPaymentText = State(initialValue: firstPayment > 0 ? loanInputNumber(firstPayment) : "")
        _note = State(initialValue: existing?.note ?? "")
    }

    private var showAccount: Bool {
        canBind && (accountId != nil || !accounts.isEmpty)
    }

    private var previewDays: Int {
        guard hasLoanDate, hasFirstPayDate else { return 0 }
        let days = IhomyDate.daysBetween(from: loanDate, to: firstPayDate)
        return days > 0 ? days : 0
    }

    private var previewPayment: Double {
        guard previewDays > 0,
              let amountWan = Double(amountWanText), amountWan > 0,
              let years = Double(yearsText), years > 0,
              let rate = Double(rateText) else { return 0 }
        let months = Int((years * 12).rounded())
        return LoanEngine.firstPaymentPreview(input: LoanEngineInput(
            type: LoanEngine.loanTypeCommercial,
            method: method,
            months: months,
            amount: amountWan * 10000,
            rate: rate,
            firstDays: previewDays
        ))
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let formError {
                        ErrorBanner(message: formError)
                    }
                    CardBox(padding: 18) {
                        VStack(alignment: .leading, spacing: 14) {
                            LoanFormField(title: "贷款名称") {
                                TextField("如：建行房贷", text: $name)
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                                    .loanEditorInput(palette)
                            }
                            LoanFormField(title: "贷款合同编号（选填）") {
                                TextField("照合同填写，如：HT20260101001", text: $contractNo)
                                    .textInputAutocapitalization(.characters)
                                    .autocorrectionDisabled()
                                    .loanEditorInput(palette)
                            }
                            responsivePair(palette: palette) {
                                LoanFormField(title: "资金渠道") {
                                    Picker("资金渠道", selection: $channel) {
                                        Text("商业贷款").tag("COMMERCIAL")
                                        Text("公积金贷款").tag("FUND")
                                        Text("其他贷款").tag("OTHER")
                                    }
                                    .labelsHidden()
                                    .pickerStyle(.menu)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .loanEditorInput(palette)
                                }
                            } second: {
                                LoanFormField(title: "还款方式") {
                                    Picker("还款方式", selection: $method) {
                                        Text("等额本息").tag(LoanEngine.methodInstallment)
                                        Text("等额本金").tag(LoanEngine.methodPrincipal)
                                    }
                                    .labelsHidden()
                                    .pickerStyle(.menu)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .loanEditorInput(palette)
                                }
                            }
                            responsivePair(palette: palette) {
                                LoanFormField(title: "贷款本金（万元）") {
                                    TextField("100", text: $amountWanText)
                                        .keyboardType(.decimalPad)
                                        .loanEditorInput(palette)
                                }
                            } second: {
                                LoanFormField(title: "贷款期限（年）") {
                                    TextField("30", text: $yearsText)
                                        .keyboardType(.decimalPad)
                                        .loanEditorInput(palette)
                                }
                            }
                            LoanFormField(title: "初始年利率（%）") {
                                TextField("3.1", text: $rateText)
                                    .keyboardType(.decimalPad)
                                    .loanEditorInput(palette)
                            }
                            if showAccount {
                                LoanFormField(title: "还款账户", hint: "绑定后，已到期期次会自动补记成该账户的支出；中途换账户请在事件时间轴点「换账户」") {
                                    Picker("还款账户", selection: $accountId) {
                                        Text("不绑定账户（不自动记账）").tag(Int64?.none)
                                        ForEach(accounts) { account in
                                            Text(account.name).tag(Optional(account.id))
                                        }
                                    }
                                    .labelsHidden()
                                    .pickerStyle(.menu)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .loanEditorInput(palette)
                                }
                            }
                            LoanFormField(
                                title: "贷款组（选填）",
                                hint: "两笔贷款填同一个组名即可看合计：列表里点组名看两笔合计，点单笔看单独流水" + (groupNames.isEmpty ? "" : "\n已有组：\(groupNames.joined(separator: "、"))")
                            ) {
                                TextField("如：组合贷", text: $groupName)
                                    .autocorrectionDisabled()
                                    .loanEditorInput(palette)
                            }
                            responsivePair(palette: palette) {
                                LoanFormField(title: "放款日（选填）") {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Toggle("填写放款日", isOn: $hasLoanDate)
                                            .font(.system(size: 12))
                                            .tint(palette.brand)
                                        if hasLoanDate {
                                            DatePicker("放款日", selection: $loanDate, displayedComponents: .date)
                                                .datePickerStyle(.compact)
                                                .labelsHidden()
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                            } second: {
                                LoanFormField(title: "首期还款日（选填）") {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Toggle("填写首期还款日", isOn: $hasFirstPayDate)
                                            .font(.system(size: 12))
                                            .tint(palette.brand)
                                        if hasFirstPayDate {
                                            DatePicker("首期还款日", selection: $firstPayDate, displayedComponents: .date)
                                                .datePickerStyle(.compact)
                                                .labelsHidden()
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                            }
                            LoanFormField(title: "首期还款额（元）", hint: firstPaymentHint) {
                                TextField("选填", text: $firstPaymentText)
                                    .keyboardType(.decimalPad)
                                    .loanEditorInput(palette)
                            }
                            LoanFormField(title: "备注") {
                                TextField("备注", text: $note, axis: .vertical)
                                    .lineLimit(1...3)
                                    .loanEditorInput(palette)
                            }
                        }
                    }
                }
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(existing == nil ? "新增贷款" : "编辑贷款")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "保存中…" : "保存") {
                        Task { await save() }
                    }
                    .disabled(saving)
                    .fontWeight(.semibold)
                }
            }
        }
    }

    private var firstPaymentHint: String {
        if previewDays > 0 {
            if previewPayment > 0 {
                return "首期按 \(previewDays) 天计息，参考首期还款额 \(IhomyFormat.money(previewPayment)) 元，以账单为准"
            }
            return "首期按 \(previewDays) 天计息（先填本金、期限与利率可看参考还款额）"
        }
        return "选填；照账单填写，留空按整月口径推算"
    }

    @ViewBuilder
    private func responsivePair<A: View, B: View>(
        palette: ThemePalette,
        @ViewBuilder first: () -> A,
        @ViewBuilder second: () -> B
    ) -> some View {
        if env.layout.isMobileLayout || env.layout.size.width <= 440 {
            VStack(alignment: .leading, spacing: 14) {
                first()
                second()
            }
        } else {
            HStack(alignment: .top, spacing: 12) {
                first()
                second()
            }
        }
    }

    private func save() async {
        formError = nil
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            formError = "请填写贷款名称"
            return
        }
        guard let amountWan = Double(amountWanText), amountWan > 0 else {
            formError = "请输入有效的贷款本金（万元）"
            return
        }
        guard let years = Double(yearsText), years >= 1, years <= 40 else {
            formError = "贷款期限需在 1~40 年"
            return
        }
        let months = Int((years * 12).rounded())
        guard months >= 1, months <= 1200 else {
            formError = "还款期数需在 1~1200 期内，请核对贷款信息"
            return
        }
        guard let rate = Double(rateText), rate >= 0, rate <= 36 else {
            formError = "初始年利率需在 0~36%"
            return
        }
        let firstPayment = Double(firstPaymentText)
        let existingEvents = existing?.eventsList ?? []
        let events = existingEvents.map { event in
            LoanEventRequest(
                id: event.id,
                type: event.type,
                effectivePeriod: event.effectivePeriod,
                triggerDate: loanNonEmpty(event.triggerDate),
                rate: event.rate,
                amount: event.amount,
                strategy: event.strategy,
                accountId: event.accountId,
                note: loanNonEmpty(event.note)
            )
        }
        let payload = LoanRequest(
            name: trimmedName,
            contractNo: loanNonEmpty(contractNo),
            channel: channel,
            method: method,
            amount: (amountWan * 10000 * 100).rounded() / 100,
            months: months,
            loanDate: hasLoanDate ? loanDate.isoDay : nil,
            firstPayDate: hasFirstPayDate ? firstPayDate.isoDay : nil,
            firstPayment: (firstPayment ?? 0) > 0 ? firstPayment : nil,
            rate: rate,
            accountId: accountId,
            groupName: loanNonEmpty(groupName),
            note: loanNonEmpty(note),
            events: events
        )
        saving = true
        defer { saving = false }
        do {
            if let existing {
                try await env.api.putVoid("/loan/\(existing.id)", body: payload)
                env.showMobileToast("已保存", style: .success)
                dismiss()
                onSaved(existing.id)
            } else {
                let created: LoanCreateResponse = try await env.api.post("/loan", body: payload)
                env.showMobileToast("已保存", style: .success)
                dismiss()
                onSaved(created.id)
            }
        } catch {
            formError = apiMessage(error)
        }
    }
}

// MARK: - 事件新增/编辑

struct LoanEventEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let loan: LoanView
    let type: String
    let existing: LoanEventItem?
    let presetPeriod: Int?
    let accounts: [LoanAccountOption]
    let onSaved: () -> Void

    @State private var effectivePeriod: Int
    @State private var hasTriggerDate: Bool
    @State private var triggerDate: Date
    @State private var rateText: String
    @State private var amountText: String
    @State private var strategy: String
    @State private var accountId: Int64?
    @State private var note: String
    @State private var saving = false
    @State private var formError: String?

    init(
        loan: LoanView,
        type: String,
        existing: LoanEventItem?,
        presetPeriod: Int?,
        accounts: [LoanAccountOption],
        onSaved: @escaping () -> Void
    ) {
        self.loan = loan
        self.type = type
        self.existing = existing
        self.presetPeriod = presetPeriod
        self.accounts = accounts
        self.onSaved = onSaved

        let maxPeriod = max(1, loan.months ?? 1)
        let paid = loan.firstPayDate != nil ? LoanEngine.periodsPaid(firstPayDate: loan.firstPayDate) : 0
        let period: Int
        if let presetPeriod {
            period = min(max(presetPeriod, 1), maxPeriod)
        } else if let existingPeriod = existing?.effectivePeriod {
            period = min(max(existingPeriod, 1), maxPeriod)
        } else {
            period = min(max(paid > 0 ? paid : 1, 1), maxPeriod)
        }
        let triggerText: String
        if presetPeriod != nil {
            triggerText = LoanEngine.periodDate(firstPayDate: loan.firstPayDate, period: period)
        } else {
            triggerText = existing?.triggerDate ?? ""
        }
        _effectivePeriod = State(initialValue: period)
        _hasTriggerDate = State(initialValue: !triggerText.isEmpty)
        _triggerDate = State(initialValue: IhomyDate.date(triggerText) ?? Date())
        _rateText = State(initialValue: loanInputNumber(existing?.rate ?? loan.rate ?? 3.1))
        _amountText = State(initialValue: loanInputNumber(existing?.amount ?? 100000))
        _strategy = State(initialValue: existing?.strategy ?? LoanEngine.strategyShorten)
        let initialAccount: Int64?
        if type == LoanEngine.eventAccount {
            initialAccount = existing != nil ? existing?.accountId : LoanEngine.loanAccountOfPeriod(loan: loan, period: period)
        } else {
            initialAccount = nil
        }
        _accountId = State(initialValue: initialAccount)
        _note = State(initialValue: existing?.note ?? "")
    }

    private var maxPeriod: Int { max(1, loan.months ?? 1) }

    private var bindingInitial: Bool {
        type == LoanEngine.eventAccount && loan.accountId == nil && existing == nil
    }

    private var dialogTitle: String {
        if bindingInitial { return "绑定还款账户" }
        if type == LoanEngine.eventAccount { return "换账户" }
        return type == LoanEngine.eventRate ? "调整利率" : "提前还款"
    }

    private var periodHint: String {
        type == LoanEngine.eventAccount
            ? "第 N 期还款之后生效：从第 N+1 期起月供记到新账户；账户留空表示不再自动记账"
            : "在第 N 期还款之后生效：利率自下一期起按新利率计息，提前还款在该期还完后扣减本金"
    }

    private var accountHint: String {
        bindingInitial
            ? "这笔贷款还没有还款账户：生效期次填 1 表示从第 1 期起生效（保存后即成为初始还款账户）；填更高期次表示第 N 期还款后再改扣新账户。"
            : "换账户后第 N+1 期起改扣新账户，这段时间已记进记账本的月供也会一起迁到新账户（手动改过账户的流水保留你的选择）"
    }

    private var periodBinding: Binding<String> {
        Binding(
            get: { String(effectivePeriod) },
            set: { raw in
                let digits = raw.filter { $0.isNumber }
                if let value = Int(digits), !digits.isEmpty {
                    let clamped = min(max(value, 1), maxPeriod)
                    effectivePeriod = clamped
                    hasTriggerDate = false
                } else if digits.isEmpty {
                    effectivePeriod = 1
                    hasTriggerDate = false
                }
            }
        )
    }

    private var prepayExtra: (days: Int, amount: Double)? {
        guard type == LoanEngine.eventPrepay,
              let firstPay = loan.firstPayDate, !firstPay.isEmpty,
              hasTriggerDate else { return nil }
        guard let amount = Double(amountText), amount > 0 else { return nil }
        let period = min(max(effectivePeriod, 1), maxPeriod)
        let editingId = existing?.id
        var events = loan.eventsList.filter { event in
            if let editingId, event.id == editingId { return false }
            return true
        }
        events.append(LoanEventItem(
            id: nil,
            type: LoanEngine.eventPrepay,
            effectivePeriod: period,
            rate: nil,
            amount: amount,
            strategy: strategy,
            accountId: nil,
            accountName: nil,
            triggerDate: triggerDate.isoDay,
            note: nil,
            createdAt: nil
        ))
        var input = LoanEngine.loanEngineInput(loan)
        input.events = events
        let ledger = LoanEngine.loanLedger(input)
        guard ledger.valid, period - 1 < ledger.rows.count else { return nil }
        let row = ledger.rows[period - 1]
        guard row.prepayInterest > 0 else { return nil }
        return (row.prepayDays, row.prepayInterest)
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let formError {
                        ErrorBanner(message: formError)
                    }
                    CardBox(padding: 18) {
                        VStack(alignment: .leading, spacing: 14) {
                            LoanFormField(
                                title: "触发时间（选填）",
                                hint: (type == LoanEngine.eventPrepay && prepayExtra != nil)
                                    ? "提前还款另按 \(prepayExtra!.days) 天计息 \(IhomyFormat.money(prepayExtra!.amount)) 元（上次还款日到还款日，基数=本次还款金额）\n填写后自动推算生效期次；也可以不填，直接在下方自己填生效期次"
                                    : "填写后自动推算生效期次；也可以不填，直接在下方自己填生效期次"
                            ) {
                                VStack(alignment: .leading, spacing: 8) {
                                    if hasTriggerDate {
                                        HStack(spacing: 10) {
                                            DatePicker("触发时间", selection: $triggerDate, displayedComponents: .date)
                                                .datePickerStyle(.compact)
                                            Button("清除") {
                                                hasTriggerDate = false
                                            }
                                            .font(.system(size: 12, weight: .medium))
                                            .foregroundStyle(palette.textSecondary)
                                        }
                                    } else {
                                        Button {
                                            let date = defaultTriggerDate()
                                            triggerDate = date
                                            hasTriggerDate = true
                                            onTriggerChanged(date)
                                        } label: {
                                            HStack(spacing: 5) {
                                                Image(systemName: "calendar")
                                                Text("选择触发时间")
                                            }
                                        }
                                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                    }
                                }
                            }
                            LoanFormField(title: "生效期次", hint: periodHint) {
                                HStack(spacing: 8) {
                                    TextField("期次", text: periodBinding)
                                        .keyboardType(.numberPad)
                                        .multilineTextAlignment(.center)
                                        .frame(width: 72)
                                        .loanEditorInput(palette)
                                    Text("期（最多 \(maxPeriod) 期）")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textTertiary)
                                    Spacer(minLength: 0)
                                    Button {
                                        effectivePeriod = min(maxPeriod, effectivePeriod + 1)
                                        hasTriggerDate = false
                                    } label: {
                                        Image(systemName: "plus")
                                            .frame(width: 26, height: 26)
                                    }
                                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                    .disabled(effectivePeriod >= maxPeriod)
                                    Button {
                                        effectivePeriod = max(1, effectivePeriod - 1)
                                        hasTriggerDate = false
                                    } label: {
                                        Image(systemName: "minus")
                                            .frame(width: 26, height: 26)
                                    }
                                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                    .disabled(effectivePeriod <= 1)
                                }
                            }
                            if type == LoanEngine.eventRate {
                                LoanFormField(title: "调整后年利率（%）") {
                                    TextField("3.1", text: $rateText)
                                        .keyboardType(.decimalPad)
                                        .loanEditorInput(palette)
                                }
                            } else if type == LoanEngine.eventAccount {
                                LoanFormField(title: "还款账户", hint: accountHint) {
                                    Picker("还款账户", selection: $accountId) {
                                        Text("未绑定账户").tag(Int64?.none)
                                        ForEach(accounts) { account in
                                            Text(account.name).tag(Optional(account.id))
                                        }
                                    }
                                    .labelsHidden()
                                    .pickerStyle(.menu)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .loanEditorInput(palette)
                                }
                            } else {
                                LoanFormField(title: "提前还款金额（元）") {
                                    TextField("100000", text: $amountText)
                                        .keyboardType(.decimalPad)
                                        .loanEditorInput(palette)
                                }
                                LoanFormField(title: "处理方式", hint: "缩短年限 = 月供不变提前结清；减少月供 = 期限不变降低月供") {
                                    HStack(spacing: 8) {
                                        strategyButton("缩短年限", value: LoanEngine.strategyShorten, palette: palette)
                                        strategyButton("减少月供", value: LoanEngine.strategyReduce, palette: palette)
                                    }
                                }
                            }
                            LoanFormField(title: "备注") {
                                TextField("备注", text: $note, axis: .vertical)
                                    .lineLimit(1...3)
                                    .loanEditorInput(palette)
                            }
                        }
                    }
                    Text("生效期次说明：第 N 期还款之后生效，第 N+1 期起按事件结果计算。")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.horizontal, 4)
                }
                .frame(maxWidth: 480)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(dialogTitle)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "保存中…" : "保存") {
                        Task { await save() }
                    }
                    .disabled(saving)
                    .fontWeight(.semibold)
                }
            }
            .onChange(of: triggerDate) { _, newValue in
                if hasTriggerDate {
                    onTriggerChanged(newValue)
                }
            }
        }
    }

    private func strategyButton(_ title: String, value: String, palette: ThemePalette) -> some View {
        let active = strategy == value
        return Button {
            strategy = value
        } label: {
            Text(title)
                .font(.system(size: 12, weight: active ? .semibold : .regular))
                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(active ? palette.brand : palette.cardSecondary.opacity(0.75), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }

    private func defaultTriggerDate() -> Date {
        let firstPay = loan.firstPayDate ?? ""
        let derived = LoanEngine.periodDate(firstPayDate: firstPay, period: effectivePeriod)
        return IhomyDate.date(derived) ?? Date()
    }

    private func onTriggerChanged(_ date: Date) {
        guard let firstPay = loan.firstPayDate, !firstPay.isEmpty else {
            env.showMobileToast("这笔贷款还没填首期还款日，无法从触发时间推算生效期次", style: .warning)
            triggerDate = Date()
            hasTriggerDate = false
            return
        }
        let derived = LoanEngine.periodsPaid(firstPayDate: firstPay, today: date.isoDay)
        effectivePeriod = min(max(derived, 1), maxPeriod)
    }

    private func save() async {
        formError = nil
        let period = min(max(effectivePeriod, 1), maxPeriod)
        var rateValue: Double?
        if type == LoanEngine.eventRate {
            guard let rate = Double(rateText), rate >= 0, rate <= 36 else {
                formError = "事件内容无效（利率范围或还款金额），请核对后重填"
                return
            }
            rateValue = rate
        }
        var amountValue: Double?
        if type == LoanEngine.eventPrepay {
            guard let amount = Double(amountText), amount > 0 else {
                formError = "事件内容无效（利率范围或还款金额），请核对后重填"
                return
            }
            amountValue = amount
        }
        let fresh = LoanEventRequest(
            id: existing?.id,
            type: type,
            effectivePeriod: period,
            triggerDate: hasTriggerDate ? triggerDate.isoDay : nil,
            rate: rateValue,
            amount: amountValue,
            strategy: type == LoanEngine.eventPrepay ? strategy : nil,
            accountId: type == LoanEngine.eventAccount ? accountId : nil,
            note: loanNonEmpty(note)
        )
        let editingId = existing?.id
        var requests = loan.eventsList.filter { event in
            if let editingId, event.id == editingId { return false }
            return true
        }.map { event in
            LoanEventRequest(
                id: event.id,
                type: event.type,
                effectivePeriod: event.effectivePeriod,
                triggerDate: loanNonEmpty(event.triggerDate),
                rate: event.rate,
                amount: event.amount,
                strategy: event.strategy,
                accountId: event.accountId,
                note: loanNonEmpty(event.note)
            )
        }
        requests.append(fresh)
        requests.sort { ($0.effectivePeriod ?? 0) < ($1.effectivePeriod ?? 0) }
        let payload = LoanRequest(
            name: loan.name,
            contractNo: loanNonEmpty(loan.contractNo),
            channel: loan.channel,
            method: loan.method,
            amount: loan.amount,
            months: loan.months,
            loanDate: loanNonEmpty(loan.loanDate),
            firstPayDate: loanNonEmpty(loan.firstPayDate),
            firstPayment: loan.firstPayment,
            rate: loan.rate,
            accountId: loan.accountId,
            groupName: loanNonEmpty(loan.groupName),
            note: loanNonEmpty(loan.note),
            events: requests
        )
        saving = true
        defer { saving = false }
        do {
            try await env.api.putVoid("/loan/\(loan.id)", body: payload)
            env.showMobileToast("已保存", style: .success)
            dismiss()
            onSaved()
        } catch {
            formError = apiMessage(error)
        }
    }
}
