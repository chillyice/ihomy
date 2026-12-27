import SwiftUI
import UniformTypeIdentifiers
import CoreFoundation

// MARK: - 周期账目管理（对应 recurring/RecurringManagerDialog.vue）

struct BookRecurringManagerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var loading = false
    @State private var running = false
    @State private var rows: [BookRecurringItem] = []
    @State private var accounts: [BookAccountItem] = []
    @State private var loadError: String?
    @State private var editorTarget: BookRecurringEditorTarget?
    @State private var pendingDelete: BookRecurringItem?
    @State private var showRunConfirm = false

    private func rangeText(_ row: BookRecurringItem) -> String {
        let start = row.startDate ?? ""
        if let end = row.endDate, !end.isEmpty {
            return "\(start) ~ \(end)"
        }
        return "\(start) 起"
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .center, spacing: 8) {
                        Text("共 \(rows.count) 个模板")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 6)
                        Button("立即生成账目") {
                            showRunConfirm = true
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                        .disabled(running || loading)
                        Button("新增周期账目") {
                            editorTarget = BookRecurringEditorTarget(item: nil)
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
                            EmptyStateView(icon: "repeat", title: "还没有周期模板，建一个每月房租或工资吧")
                            Button("新建第一个周期模板") {
                                editorTarget = BookRecurringEditorTarget(item: nil)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                        .frame(maxWidth: .infinity)
                    } else {
                        LazyVStack(spacing: 10) {
                            ForEach(rows) { row in
                                rowCard(row, palette: palette)
                            }
                        }
                    }
                    Text("保存后会按起始日期把已到期的期次补齐；之后到点自动生成普通流水。「立即生成账目」会按模板从起始日重新核对到今天，缺哪期补哪期（已记过的不会重复），所以历史缺的账目也能补出来。生成的流水可像手记的一样修改或删除。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(4)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 2)
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("周期账目")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task { await load() }
            .refreshable { await load() }
            .sheet(item: $editorTarget) { target in
                BookRecurringEditorSheet(item: target.item, accounts: accounts) {
                    Task { await load() }
                }
            }
            .confirmationDialog(
                "立即生成账目",
                isPresented: $showRunConfirm,
                titleVisibility: .visible
            ) {
                Button("立即生成账目") { Task { await runAll() } }
                Button("取消", role: .cancel) {}
            } message: {
                Text("将按每个模板从起始日期补齐到今天缺少的账目，已经记过的期次不会重复生成。是否继续？")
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
                    Task { await remove(item) }
                }
                Button("取消", role: .cancel) { pendingDelete = nil }
            } message: { item in
                Text("确定删除「\(item.category ?? "")」的周期模板吗？已生成的流水会保留。")
            }
        }
    }

    @ViewBuilder
    private func rowCard(_ row: BookRecurringItem, palette: ThemePalette) -> some View {
        let enabled = (row.enabled ?? 1) != 0
        let isIncome = row.type == "INCOME"
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(row.category ?? "未分类")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 6)
                Text("\(isIncome ? "+" : "-")\(bookMoney(row.amount))")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(isIncome ? palette.bookIncome : palette.bookExpense)
                    .monospacedDigit()
            }
            HStack(spacing: 8) {
                Text(BookLedgerUtil.periodLabel(row.period))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                Text(rangeText(row))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                Spacer(minLength: 4)
            }
            HStack(alignment: .center, spacing: 8) {
                if enabled, let nextDate = row.nextDate, !nextDate.isEmpty {
                    Text("下次生成 \(nextDate)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .monospacedDigit()
                } else if enabled {
                    Text("已结束")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                } else {
                    Text("已暂停")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
                if let accountName = row.accountName, !accountName.isEmpty {
                    Text(accountName)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
                if let remark = row.remark, !remark.isEmpty {
                    Text(remark)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
                Spacer(minLength: 6)
                Button {
                    editorTarget = BookRecurringEditorTarget(item: row)
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.cardSecondary, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑")
                Button {
                    Task { await toggle(row) }
                } label: {
                    Image(systemName: enabled ? "pause.fill" : "play.fill")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.cardSecondary, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(enabled ? "暂停" : "恢复")
                Button {
                    pendingDelete = row
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .frame(width: 30, height: 30)
                        .background(palette.danger.opacity(0.1), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除")
            }
        }
        .padding(12)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func load() async {
        loading = true
        loadError = nil
        defer { loading = false }
        do {
            async let listTask: [BookRecurringItem] = env.api.get("/book/recurring")
            async let accountsTask: [BookAccountItem] = env.api.get("/book/accounts")
            let (list, acc) = try await (listTask, accountsTask)
            rows = list
            accounts = acc
        } catch {
            loadError = apiMessage(error)
        }
    }

    private func toggle(_ row: BookRecurringItem) async {
        let enabled = (row.enabled ?? 1) != 0
        do {
            try await env.api.putVoid(
                "/book/recurring/\(row.id)/enabled",
                query: [URLQueryItem(name: "enabled", value: enabled ? "0" : "1")],
                body: EmptyBody()
            )
            env.showMobileToast("保存成功", style: .success)
            await load()
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func remove(_ row: BookRecurringItem) async {
        pendingDelete = nil
        do {
            try await env.api.deleteVoid("/book/recurring/\(row.id)")
            env.showMobileToast("已删除", style: .success)
            await load()
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func runAll() async {
        running = true
        defer { running = false }
        do {
            let res: BookRecurringRunResponse = try await env.api.post("/book/recurring/run", body: EmptyBody())
            env.showMobileToast("本次补齐 \(res.generated ?? 0) 条账目", style: .success)
            await load()
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

private struct BookRecurringEditorTarget: Identifiable {
    let id = UUID()
    let item: BookRecurringItem?
}

private struct BookRecurringEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let item: BookRecurringItem?
    let accounts: [BookAccountItem]
    let onDone: () -> Void

    @State private var type: String
    @State private var amountText: String
    @State private var period: String
    @State private var hasStart: Bool
    @State private var startDate: Date
    @State private var hasEnd: Bool
    @State private var endDate: Date
    @State private var accountId: Int64?
    @State private var category: String
    @State private var remark: String
    @State private var saving = false

    init(item: BookRecurringItem?, accounts: [BookAccountItem], onDone: @escaping () -> Void) {
        self.item = item
        self.accounts = accounts
        self.onDone = onDone
        _type = State(initialValue: item?.type ?? "EXPENSE")
        _amountText = State(initialValue: item?.amount.map { bookNumText($0) } ?? "")
        _period = State(initialValue: item?.period ?? "MONTHLY")
        let startString = item?.startDate ?? IhomyDate.string(Date())
        _hasStart = State(initialValue: !startString.isEmpty)
        _startDate = State(initialValue: IhomyDate.date(startString) ?? Date())
        let endString = item?.endDate ?? ""
        _hasEnd = State(initialValue: !endString.isEmpty)
        _endDate = State(initialValue: IhomyDate.date(endString) ?? Date())
        _accountId = State(initialValue: item?.accountId)
        _category = State(initialValue: item?.category ?? "其他")
        _remark = State(initialValue: item?.remark ?? "")
    }

    private var periodItems: [(value: String, label: String)] {
        BookLedgerUtil.recurringPeriods.map { (value: $0, label: BookLedgerUtil.periodLabel($0)) }
    }

    private var accountItems: [(value: Int64?, label: String)] {
        var items: [(value: Int64?, label: String)] = [(value: nil, label: "不挂账户")]
        for account in accounts {
            items.append((value: account.id, label: account.name))
        }
        return items
    }

    var body: some View {
        let palette = env.theme.palette
        let compact = env.layout.isMobileLayout
        let fields = compact ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    BookFormField(label: "类型", required: true) {
                        Picker("类型", selection: $type) {
                            Text("支出").tag("EXPENSE")
                            Text("收入").tag("INCOME")
                        }
                        .pickerStyle(.segmented)
                    }
                    fields {
                        BookNumberField(
                            label: "金额",
                            required: true,
                            placeholder: "0.00",
                            entryStep: 100,
                            text: $amountText
                        )
                        BookFormField(label: "周期", required: true) {
                            BookChoiceMenu(selection: $period, items: periodItems)
                                .bookEditorInput(palette)
                        }
                        .frame(maxWidth: compact ? .infinity : 150)
                    }
                    fields {
                        BookFormField(label: "起始日期", required: true) {
                            if hasStart {
                                HStack(spacing: 6) {
                                    DatePicker("起始日期", selection: $startDate, displayedComponents: .date)
                                        .labelsHidden()
                                        .datePickerStyle(.compact)
                                    Spacer(minLength: 4)
                                    Button {
                                        hasStart = false
                                    } label: {
                                        Image(systemName: "xmark.circle.fill")
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("清除起始日期")
                                }
                                .bookEditorInput(palette)
                            } else {
                                Button("选择起始日期") { hasStart = true }
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.textTertiary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .bookEditorInput(palette)
                            }
                        }
                        BookFormField(label: "结束日期", hint: "留空表示一直生效") {
                            if hasEnd {
                                HStack(spacing: 6) {
                                    DatePicker("结束日期", selection: $endDate, displayedComponents: .date)
                                        .labelsHidden()
                                        .datePickerStyle(.compact)
                                    Spacer(minLength: 4)
                                    Button {
                                        hasEnd = false
                                    } label: {
                                        Image(systemName: "xmark.circle.fill")
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("清除结束日期")
                                }
                                .bookEditorInput(palette)
                            } else {
                                Button("选择结束日期") { hasEnd = true }
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.textTertiary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .bookEditorInput(palette)
                            }
                        }
                    }
                    BookFormField(label: "账户") {
                        BookChoiceMenu(selection: $accountId, items: accountItems, placeholder: "不挂账户")
                            .bookEditorInput(palette)
                    }
                    BookFormField(label: "分类") {
                        BookCategoryInput(text: $category, placeholder: "选择或输入")
                    }
                    BookFormField(label: "备注") {
                        TextField("如：每月房租（可选）", text: $remark)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .bookEditorInput(palette)
                    }
                }
                .padding(16)
            }
            .disabled(saving)
            .ihomyPageBackground(palette)
            .navigationTitle(item == nil ? "新增周期账目" : "编辑周期账目")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }.disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving)
                }
            }
        }
        .interactiveDismissDisabled(saving)
        .presentationDetents([.large])
    }

    private func save() async {
        guard !saving else { return }
        let generation = env.session.sessionGeneration
        guard let amount = BookEntryMoney.parse(amountText) else {
            env.showMobileToast("请填写正确金额，整数最多 8 位，小数最多 2 位", style: .warning)
            return
        }
        guard hasStart else {
            env.showMobileToast("请选择起始日期", style: .warning)
            return
        }
        let startStr = IhomyDate.string(startDate)
        let endStr = hasEnd ? IhomyDate.string(endDate) : nil
        if let endStr, !endStr.isEmpty, endStr < startStr {
            env.showMobileToast("结束日期不能早于起始日期", style: .warning)
            return
        }
        let trimmedCategory = category.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedRemark = remark.trimmingCharacters(in: .whitespacesAndNewlines)
        if let message = BookEntryMoney.fieldError(category: trimmedCategory, remark: trimmedRemark) {
            env.showMobileToast(message, style: .warning)
            return
        }
        let payload = BookRecurringRequest(
            type: type,
            amount: amount,
            category: trimmedCategory.isEmpty ? "其他" : trimmedCategory,
            accountId: accountId,
            remark: bookFormText(trimmedRemark, editing: item != nil),
            period: period,
            startDate: startStr,
            endDate: endStr,
            enabled: item?.enabled ?? 1,
            editing: item != nil
        )
        saving = true
        defer { saving = false }
        do {
            var generated = 0
            if let id = item?.id {
                let res: Int = try await env.api.put("/book/recurring/\(id)", body: payload)
                generated = res
            } else {
                let res: BookRecurringCreateResponse = try await env.api.post("/book/recurring", body: payload)
                generated = res.generated ?? 0
            }
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            if generated > 0 {
                env.showMobileToast("已保存，并按起始日补记 \(generated) 笔历史账目", style: .success)
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            dismiss()
            onDone()
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - CSV 导入向导（对应 import/ImportDialog.vue + utils/csvLite.js）

private enum BookCsvLimits {
    static let maxRows = 2000
    static let maxBytes = 2 * 1024 * 1024
}

private struct BookCsvRow: Identifiable {
    let id = UUID()
    let line: Int
    let cells: [String]
}

private struct BookCsvParsed {
    var headers: [String] = []
    var rows: [BookCsvRow] = []
}

private struct BookCsvMapping {
    var dateCol = -1
    var typeCol = -1
    var amountCol = -1
    var categoryCol = -1
    var accountCol = -1
    var remarkCol = -1
    var headerRows = 1
}

private struct BookCsvPreviewRow: Identifiable {
    let id = UUID()
    let line: Int
    let cells: [String]
    let ok: Bool
    let message: String
}

private struct BookCsvPreview {
    let total: Int
    let valid: Int
    let invalid: Int
    let samples: [BookCsvPreviewRow]
}

private enum BookCsvUtil {
    private static let headerHints: [(String, [String])] = [
        ("dateCol", ["日期", "交易时间", "交易日期", "记账日期", "date", "time"]),
        ("typeCol", ["类型", "收支", "方向", "type"]),
        ("amountCol", ["金额", "发生额", "amount", "money"]),
        ("categoryCol", ["分类", "类别", "category"]),
        ("accountCol", ["账户", "账号", "卡号", "account"]),
        ("remarkCol", ["备注", "摘要", "说明", "商品", "remark", "memo", "note"]),
    ]

    static func decode(_ data: Data) -> String {
        if data.isEmpty { return "" }
        let bytes = [UInt8](data)
        if bytes.count >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF {
            return String(data: data.dropFirst(3), encoding: .utf8) ?? ""
        }
        if let utf8 = String(data: data, encoding: .utf8) {
            return utf8
        }
        let cfEncoding = CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue))
        if let gbk = String(data: data, encoding: String.Encoding(rawValue: cfEncoding)) {
            return gbk
        }
        return String(data: data, encoding: .utf8) ?? ""
    }

    static func parse(_ text: String) -> BookCsvParsed {
        var src = text
        if src.hasPrefix("\u{FEFF}") { src.removeFirst() }
        let chars = Array(src)
        var records: [(line: Int, cells: [String])] = []
        var cells: [String] = []
        var cell = ""
        var quoted = false
        var line = 1
        var startLine = 1
        var started = false

        func pushCell() {
            cells.append(cell)
            cell = ""
        }
        func pushRecord() {
            pushCell()
            let blank = cells.count == 1 && cells[0].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            if !blank {
                records.append((line: startLine, cells: cells))
            }
            cells = []
            started = false
        }

        var i = 0
        while i < chars.count {
            let ch = chars[i]
            if !started {
                startLine = line
                started = true
            }
            if quoted {
                if ch == "\"" {
                    if i + 1 < chars.count && chars[i + 1] == "\"" {
                        cell.append("\"")
                        i += 1
                    } else {
                        quoted = false
                    }
                } else {
                    if ch == "\n" { line += 1 }
                    cell.append(ch)
                }
                i += 1
                continue
            }
            if ch == "\"" && cell.isEmpty {
                quoted = true
            } else if ch == "," {
                pushCell()
            } else if ch == "\r" || ch == "\n" {
                if ch == "\r" && i + 1 < chars.count && chars[i + 1] == "\n" { i += 1 }
                pushRecord()
                line += 1
            } else {
                cell.append(ch)
            }
            i += 1
        }
        if !cell.isEmpty || !cells.isEmpty { pushRecord() }
        let headers = records.first?.cells ?? []
        let rows = records.map { BookCsvRow(line: $0.line, cells: $0.cells) }
        return BookCsvParsed(headers: headers, rows: rows)
    }

    static func guessMapping(_ headers: [String]) -> BookCsvMapping {
        var mapping = BookCsvMapping()
        var used = Set<Int>()
        for (key, words) in headerHints {
            let idx = headers.enumerated().first { index, header in
                if used.contains(index) { return false }
                let lower = header.lowercased()
                return words.contains { lower.contains($0) }
            }?.offset ?? -1
            if idx >= 0 {
                used.insert(idx)
                switch key {
                case "dateCol": mapping.dateCol = idx
                case "typeCol": mapping.typeCol = idx
                case "amountCol": mapping.amountCol = idx
                case "categoryCol": mapping.categoryCol = idx
                case "accountCol": mapping.accountCol = idx
                case "remarkCol": mapping.remarkCol = idx
                default: break
                }
            }
        }
        return mapping
    }

    static func parseAmount(_ raw: String) -> Double? {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        for token in ["¥", "￥", ",", "，"] {
            s = s.replacingOccurrences(of: token, with: "")
        }
        s = s.replacingOccurrences(of: " ", with: "")
        s = s.replacingOccurrences(of: "\t", with: "")
        s = s.replacingOccurrences(of: "\u{3000}", with: "")
        s = s.replacingOccurrences(of: "−", with: "-")
        s = s.replacingOccurrences(of: "－", with: "-")
        if s.isEmpty { return nil }
        var negative = false
        if s.hasPrefix("(") && s.hasSuffix(")") {
            negative = true
            s = String(s.dropFirst().dropLast())
        }
        let pattern = "^-?[0-9]+(\\.[0-9]+)?$"
        guard s.range(of: pattern, options: .regularExpression) != nil else { return nil }
        guard let value = Double(s), value.isFinite else { return nil }
        return negative ? -value : value
    }

    static func parseDate(_ raw: String) -> String? {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        s = s.replacingOccurrences(of: "年", with: "-")
        s = s.replacingOccurrences(of: "月", with: "-")
        s = s.replacingOccurrences(of: "日", with: "")
        s = s.replacingOccurrences(of: "/", with: "-")
        s = s.replacingOccurrences(of: ".", with: "-")
        if s.range(of: "^[0-9]{8}$", options: .regularExpression) != nil {
            let chars = Array(s)
            s = "\(String(chars[0...3]))-\(String(chars[4...5]))-\(String(chars[6...7]))"
        }
        let pattern = "^([0-9]{4})-([0-9]{1,2})-([0-9]{1,2})$"
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)),
              let yRange = Range(match.range(at: 1), in: s),
              let mRange = Range(match.range(at: 2), in: s),
              let dRange = Range(match.range(at: 3), in: s),
              let y = Int(s[yRange]),
              let mo = Int(s[mRange]),
              let d = Int(s[dRange]) else { return nil }
        guard mo >= 1, mo <= 12, d >= 1 else { return nil }
        let days = daysInMonth(year: y, month: mo)
        guard d <= days else { return nil }
        return String(format: "%04d-%02d-%02d", y, mo, d)
    }

    private static func daysInMonth(year: Int, month: Int) -> Int {
        switch month {
        case 1, 3, 5, 7, 8, 10, 12: return 31
        case 4, 6, 9, 11: return 30
        default:
            let leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
            return leap ? 29 : 28
        }
    }

    static func parseType(_ raw: String) -> String? {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if s.isEmpty { return nil }
        if ["支出", "出账", "付款", "消费", "EXPENSE", "DEBIT"].contains(s) { return "EXPENSE" }
        if ["收入", "入账", "收款", "INCOME", "CREDIT"].contains(s) { return "INCOME" }
        if ["转账", "TRANSFER"].contains(s) { return "TRANSFER" }
        return "UNKNOWN"
    }

    private static func cellAt(_ cells: [String], _ col: Int) -> String {
        if col >= 0 && col < cells.count { return cells[col] }
        return ""
    }

    static func validate(_ cells: [String], mapping: BookCsvMapping) -> (ok: Bool, message: String) {
        let rawDate = cellAt(cells, mapping.dateCol)
        if rawDate.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return (false, "日期为空") }
        guard parseDate(rawDate) != nil else { return (false, "日期无法识别") }

        let rawAmount = cellAt(cells, mapping.amountCol)
        if rawAmount.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return (false, "金额为空") }
        guard let signed = parseAmount(rawAmount) else { return (false, "金额无法识别") }
        if signed == 0 { return (false, "金额不能为 0") }

        let type = parseType(cellAt(cells, mapping.typeCol))
        if type == "UNKNOWN" { return (false, "类型无法识别") }
        if type == "TRANSFER" { return (false, "暂不支持导入转账") }

        let category = cellAt(cells, mapping.categoryCol).trimmingCharacters(in: .whitespacesAndNewlines)
        let finalCategory = category.isEmpty ? "其他" : category
        if finalCategory.count > 30 { return (false, "分类最多 30 字") }

        let remark = cellAt(cells, mapping.remarkCol).trimmingCharacters(in: .whitespacesAndNewlines)
        if !remark.isEmpty && remark.count > 200 { return (false, "备注最多 200 字") }
        return (true, "")
    }

    static func preview(_ parsed: BookCsvParsed, mapping: BookCsvMapping) -> BookCsvPreview {
        let rows = Array(parsed.rows.dropFirst(max(0, mapping.headerRows)))
        var valid = 0
        var invalid = 0
        var samples: [BookCsvPreviewRow] = []
        for row in rows {
            let check = validate(row.cells, mapping: mapping)
            if check.ok { valid += 1 } else { invalid += 1 }
            if samples.count < 8 {
                samples.append(BookCsvPreviewRow(
                    line: row.line,
                    cells: row.cells,
                    ok: check.ok,
                    message: check.message
                ))
            }
        }
        return BookCsvPreview(total: rows.count, valid: valid, invalid: invalid, samples: samples)
    }
}

struct BookImportSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var step = 0
    @State private var fileData: Data?
    @State private var fileName = ""
    @State private var parsedCsv = BookCsvParsed()
    @State private var mapping = BookCsvMapping()
    @State private var result: BookImportResult?
    @State private var importing = false
    @State private var showFileImporter = false
    @State private var errorText: String?

    private let stepTitles = ["选择文件", "列映射", "预览", "结果"]

    private struct ImportField: Identifiable {
        let key: String
        let label: String
        let required: Bool
        var id: String { key }
    }

    private let importFields: [ImportField] = [
        ImportField(key: "dateCol", label: "日期", required: true),
        ImportField(key: "typeCol", label: "类型", required: false),
        ImportField(key: "amountCol", label: "金额", required: true),
        ImportField(key: "categoryCol", label: "分类", required: false),
        ImportField(key: "accountCol", label: "账户", required: false),
        ImportField(key: "remarkCol", label: "备注", required: false),
    ]

    private var columnsReady: Bool {
        mapping.dateCol >= 0 && mapping.amountCol >= 0
    }

    private var hasHeader: Bool {
        get { mapping.headerRows > 0 }
        nonmutating set { mapping.headerRows = newValue ? 1 : 0 }
    }

    private var preview: BookCsvPreview {
        if columnsReady {
            return BookCsvUtil.preview(parsedCsv, mapping: mapping)
        }
        return BookCsvPreview(total: 0, valid: 0, invalid: 0, samples: [])
    }

    private func columnLabel(_ header: String, _ index: Int) -> String {
        let raw = header.trimmingCharacters(in: .whitespacesAndNewlines)
        if hasHeader && !raw.isEmpty {
            return "第 \(index + 1) 列：\(header)"
        }
        return "第 \(index + 1) 列"
    }

    private var columnItems: [(value: Int, label: String)] {
        var items: [(value: Int, label: String)] = [(value: -1, label: "不导入该列")]
        for (index, header) in parsedCsv.headers.enumerated() {
            items.append((value: index, label: columnLabel(header, index)))
        }
        return items
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 0) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        stepBar(palette: palette)
                        if let errorText, !errorText.isEmpty {
                            Text(errorText)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.danger)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        switch step {
                        case 0:
                            fileStep(palette: palette)
                        case 1:
                            mappingStep(palette: palette)
                        case 2:
                            previewStep(palette: palette)
                        default:
                            resultStep(palette: palette)
                        }
                    }
                    .padding(16)
                }
                footerBar(palette: palette)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("导入银行流水")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .fileImporter(
                isPresented: $showFileImporter,
                allowedContentTypes: [.commaSeparatedText, .plainText],
                allowsMultipleSelection: false
            ) { outcome in
                handleImportOutcome(outcome)
            }
        }
    }

    @ViewBuilder
    private func stepBar(palette: ThemePalette) -> some View {
        HStack(spacing: 4) {
            ForEach(stepTitles.indices, id: \.self) { index in
                let finished = index < step
                let active = index == step
                VStack(spacing: 4) {
                    ZStack {
                        Circle()
                            .fill(finished ? palette.green : (active ? palette.brand : palette.cardSecondary))
                            .frame(width: 22, height: 22)
                        if finished {
                            Image(systemName: "checkmark")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(.white)
                        } else {
                            Text("\(index + 1)")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(active ? .white : palette.textSecondary)
                        }
                    }
                    Text(stepTitles[index])
                        .font(.system(size: 11, weight: active ? .semibold : .regular))
                        .foregroundStyle(active ? palette.text : palette.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private func fileStep(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("支持 UTF-8 / GBK 编码的 CSV，单次最多 2MB、2000 行；第一行可以是表头。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(3)
            Button("选择 CSV 文件") {
                showFileImporter = true
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            if !fileName.isEmpty {
                Text("已选择：\(fileName)")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
            }
        }
        .padding(.top, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func mappingStep(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Button {
                    hasHeader.toggle()
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: hasHeader ? "checkmark.square.fill" : "square")
                            .foregroundStyle(hasHeader ? palette.brand : palette.textTertiary)
                        Text("首行是表头")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                    }
                }
                .buttonStyle(.plain)
                Text("把表格的列对应到记账字段，日期与金额必填。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            ForEach(importFields) { field in
                BookFormField(label: field.label, required: field.required) {
                    BookChoiceMenu(
                        selection: bindingForColumn(field.key),
                        items: columnItems,
                        placeholder: "不导入该列"
                    )
                    .bookEditorInput(palette)
                }
            }
            Text("类型可以不选：按金额正负自动判断（负数支出、正数收入）。账户按名称匹配家庭账户，匹配不到的行会报错。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(3)
        }
    }

    @ViewBuilder
    private func previewStep(palette: ThemePalette) -> some View {
        let p = preview
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 16) {
                Text("数据行 \(p.total)")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                Text("可导入 \(p.valid)")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.bookIncome)
                Text("有问题 \(p.invalid)")
                    .font(.system(size: 13, weight: p.invalid > 0 ? .semibold : .regular))
                    .foregroundStyle(p.invalid > 0 ? palette.bookExpense : palette.text)
            }
            if p.samples.isEmpty {
                BookEmptyHint(text: "没有可预览的数据行")
            } else {
                CardBox(padding: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 8) {
                            Text("行号")
                                .frame(width: 44, alignment: .leading)
                            Text("校验")
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        Divider().overlay(palette.border)
                        ForEach(p.samples) { sample in
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(alignment: .top, spacing: 8) {
                                    Text("\(sample.line)")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                        .monospacedDigit()
                                        .frame(width: 44, alignment: .leading)
                                    if sample.ok {
                                        Text("可以导入")
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundStyle(palette.bookIncome)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                    } else {
                                        Text(sample.message)
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundStyle(palette.bookExpense)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                    }
                                }
                                Text(sample.cells.joined(separator: " | "))
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(2)
                                    .padding(.leading, 52)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            Divider().overlay(palette.border)
                        }
                    }
                }
            }
            Text("这里只预览前几行；导入时全部行都会再校验一次。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
        }
    }

    @ViewBuilder
    private func resultStep(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 20) {
                Text("成功 \(result?.success ?? 0) 条")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.bookIncome)
                Text("失败 \(result?.failed ?? 0) 条")
                    .font(.system(size: 14, weight: (result?.failed ?? 0) > 0 ? .semibold : .regular))
                    .foregroundStyle((result?.failed ?? 0) > 0 ? palette.bookExpense : palette.text)
            }
            if let errors = result?.errors, !errors.isEmpty {
                CardBox(padding: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 8) {
                            Text("行号").frame(width: 48, alignment: .leading)
                            Text("原因").frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        Divider().overlay(palette.border)
                        ForEach(errors) { item in
                            HStack(alignment: .top, spacing: 8) {
                                Text("\(item.line ?? 0)")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                    .monospacedDigit()
                                    .frame(width: 48, alignment: .leading)
                                Text(item.message ?? "")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.text)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            Divider().overlay(palette.border)
                        }
                    }
                }
            }
            Text("失败的行没有写入，改正后再导入一次即可。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
        }
    }

    @ViewBuilder
    private func footerBar(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Button("关闭") { dismiss() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
            Spacer(minLength: 6)
            if step == 1 {
                Button("上一步") {
                    step = 0
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                Button("下一步") {
                    errorText = nil
                    step = 2
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(!columnsReady)
            } else if step == 2 {
                Button("上一步") {
                    step = 1
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                Button(importing ? "导入中…" : "开始导入") {
                    Task { await runImport() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(importing || preview.valid == 0)
            } else if step == 3 {
                Button("再导入一个文件") {
                    resetAll()
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    private func bindingForColumn(_ key: String) -> Binding<Int> {
        Binding(
            get: {
                switch key {
                case "dateCol": return mapping.dateCol
                case "typeCol": return mapping.typeCol
                case "amountCol": return mapping.amountCol
                case "categoryCol": return mapping.categoryCol
                case "accountCol": return mapping.accountCol
                case "remarkCol": return mapping.remarkCol
                default: return -1
                }
            },
            set: { value in
                switch key {
                case "dateCol": mapping.dateCol = value
                case "typeCol": mapping.typeCol = value
                case "amountCol": mapping.amountCol = value
                case "categoryCol": mapping.categoryCol = value
                case "accountCol": mapping.accountCol = value
                case "remarkCol": mapping.remarkCol = value
                default: break
                }
            }
        )
    }

    private func handleImportOutcome(_ outcome: Result<[URL], Error>) {
        switch outcome {
        case .success(let urls):
            guard let url = urls.first else { return }
            Task { await loadPickedFile(url) }
        case .failure(let error):
            if (error as NSError).code == NSUserCancelledError { return }
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func loadPickedFile(_ url: URL) async {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let data = try Data(contentsOf: url)
            if data.count > BookCsvLimits.maxBytes {
                env.showMobileToast("文件超过 2MB，请拆分后再导入", style: .warning)
                return
            }
            let text = BookCsvUtil.decode(data)
            let parsed = BookCsvUtil.parse(text)
            let dataRows = max(0, parsed.rows.count - (mapping.headerRows > 0 ? 1 : 0))
            if dataRows > BookCsvLimits.maxRows {
                env.showMobileToast("文件超过 2000 行，请拆分后再导入", style: .warning)
                return
            }
            if parsed.rows.isEmpty {
                env.showMobileToast("文件里没有可导入的数据", style: .warning)
                return
            }
            fileData = data
            fileName = url.lastPathComponent
            parsedCsv = parsed
            var guessed = BookCsvUtil.guessMapping(parsed.headers)
            guessed.headerRows = 1
            mapping = guessed
            errorText = nil
            step = 1
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func runImport() async {
        guard let fileData, !fileData.isEmpty else {
            env.showMobileToast("文件里没有可导入的数据", style: .warning)
            return
        }
        importing = true
        defer { importing = false }
        do {
            let file = MultipartFile(
                field: "file",
                filename: fileName.isEmpty ? "import.csv" : fileName,
                mimeType: "text/csv",
                data: fileData
            )
            let fields: [String: String] = [
                "dateCol": String(mapping.dateCol),
                "typeCol": String(mapping.typeCol),
                "amountCol": String(mapping.amountCol),
                "categoryCol": String(mapping.categoryCol),
                "accountCol": String(mapping.accountCol),
                "remarkCol": String(mapping.remarkCol),
                "headerRows": String(mapping.headerRows),
            ]
            let res: BookImportResult = try await env.api.upload("/book/import", fields: fields, files: [file])
            result = res
            step = 3
            onSaved()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func resetAll() {
        step = 0
        fileData = nil
        fileName = ""
        parsedCsv = BookCsvParsed()
        mapping = BookCsvMapping()
        result = nil
        errorText = nil
    }
}

// MARK: - 账本权限（对应 permission/BookPermissionDialog.vue）

struct BookPermissionSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var loading = false
    @State private var saving = false
    @State private var members: [BookPermissionMember] = []
    @State private var levels: [String] = ["NONE", "READ", "WRITE", "MANAGE"]
    @State private var draft: [Int64: String] = [:]
    @State private var baseline: [Int64: String] = [:]
    @State private var loadError: String?

    private func levelLabel(_ level: String) -> String {
        switch level {
        case "NONE": return "不可见"
        case "READ": return "只读"
        case "WRITE": return "可记账"
        case "MANAGE": return "可管理"
        default: return level
        }
    }

    private func levelDesc(_ level: String) -> String {
        switch level {
        case "NONE": return "看不到账本与首页收支卡"
        case "READ": return "可以查看，不能记账或修改"
        case "WRITE": return "可以记账，改删仅限自己记的"
        case "MANAGE": return "可以改删他人账目与全部设置"
        default: return ""
        }
    }

    private var changedCount: Int {
        members.filter { draft[$0.userId] != baseline[$0.userId] }.count
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("默认家庭成员都能记账；家长可以按成员单独设置，家长本人始终可管理。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                    if let loadError {
                        ErrorBanner(message: loadError) { Task { await load() } }
                    }
                    if loading && members.isEmpty {
                        LoadingBlock()
                    } else if members.isEmpty {
                        EmptyStateView(icon: "person.2", title: "还没有其他家庭成员")
                    } else {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(members.indices, id: \.self) { index in
                                    let member = members[index]
                                    memberRow(member, palette: palette)
                                    if index < members.count - 1 {
                                        Divider().overlay(palette.border)
                                            .padding(.vertical, 10)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("账本权限")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "保存中…" : "保存") { Task { await save() } }
                        .disabled(saving || changedCount == 0)
                }
            }
            .task { await load() }
        }
    }

    @ViewBuilder
    private func memberRow(_ member: BookPermissionMember, palette: ThemePalette) -> some View {
        let isOwner = member.roleCode == "OWNER"
        let current = draft[member.userId] ?? member.level ?? "NONE"
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 8) {
                Text(member.displayName)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                if isOwner {
                    TagChip(text: "家长", tint: palette.warning, wash: palette.warning.opacity(0.12))
                }
                Spacer(minLength: 6)
                if isOwner {
                    Text("可管理")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                } else {
                    let levelItems: [(value: String, label: String)] = levels.map {
                        (value: $0, label: levelLabel($0))
                    }
                    BookChoiceMenu(
                        selection: Binding(
                            get: { draft[member.userId] ?? member.level ?? "NONE" },
                            set: { draft[member.userId] = $0 }
                        ),
                        items: levelItems
                    )
                    .frame(maxWidth: 130)
                    .bookEditorInput(palette)
                }
            }
            if !isOwner {
                Text(levelDesc(current))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func load() async {
        loading = true
        loadError = nil
        defer { loading = false }
        do {
            let data: BookPermissionOverview = try await env.api.get("/book/permission")
            members = data.members ?? []
            if let list = data.levels, !list.isEmpty {
                levels = list
            }
            if let list = data.levels, list.isEmpty {
                levels = ["NONE", "READ", "WRITE", "MANAGE"]
            }
            var nextDraft: [Int64: String] = [:]
            for member in members {
                nextDraft[member.userId] = member.level ?? "NONE"
            }
            draft = nextDraft
            baseline = nextDraft
        } catch {
            loadError = apiMessage(error)
        }
    }

    private func save() async {
        let changed = members.filter { member in
            member.roleCode != "OWNER" && draft[member.userId] != baseline[member.userId]
        }
        guard !changed.isEmpty else { return }
        saving = true
        defer { saving = false }
        do {
            for member in changed {
                let level = draft[member.userId] ?? "NONE"
                try await env.api.putVoid(
                    "/book/permission/\(member.userId)",
                    body: BookPermissionSetRequest(level: level)
                )
            }
            env.showMobileToast("保存成功", style: .success)
            for member in changed {
                baseline[member.userId] = draft[member.userId] ?? "NONE"
            }
            onSaved()
            dismiss()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}
