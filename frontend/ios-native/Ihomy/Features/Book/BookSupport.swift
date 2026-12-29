import SwiftUI

// MARK: - 记账本共享视觉与表单组件

extension ThemePalette {
    var bookIncome: Color { isWarm ? green : green }
    var bookExpense: Color { danger }
}

func bookMoney(_ value: Double?) -> String {
    IhomyFormat.money(value ?? 0)
}

/// 记账本 KPI 卡（对应 Web .book-kpi：16×18 内边距、12 标签、22 粗体值、11 副标）。
struct BookKpiCard: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let value: String
    var valueTint: Color? = nil
    var subline: String? = nil
    var subline2: String? = nil
    var sublineIsOver: Bool = false
    var compact: Bool = false

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 0) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: compact ? 18 : 22, weight: .bold))
                .foregroundStyle(valueTint ?? palette.text)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.55)
                .padding(.top, 6)
            if let subline, !subline.isEmpty {
                Text(subline)
                    .font(.system(size: 11))
                    .foregroundStyle(sublineIsOver ? palette.bookExpense : palette.textTertiary)
                    .monospacedDigit()
                    .lineLimit(2)
                    .padding(.top, 4)
            }
            if let subline2, !subline2.isEmpty {
                Text(subline2)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .monospacedDigit()
                    .lineLimit(2)
                    .padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 16)
        .padding(.horizontal, 18)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }
}

/// 分类构成行（对应 Web .book-cat：名称 + 金额·占比 + 4px 比例条）。
struct BookCategoryBarRow: View {
    @Environment(AppEnvironment.self) private var env
    let name: String
    let amountText: String
    let share: Double
    var tint: Color?

    var body: some View {
        let palette = env.theme.palette
        let color = tint ?? palette.bookExpense
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(name)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Text("\(amountText) · \(BookLedgerUtil.pctText(share))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .monospacedDigit()
                    .lineLimit(1)
            }
            GeometryReader { proxy in
                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(palette.cardSecondary)
                    RoundedRectangle(cornerRadius: 2)
                        .fill(color)
                        .frame(width: max(0, proxy.size.width * BookLedgerUtil.pctWidth(share) / 100))
                }
            }
            .frame(height: 4)
        }
        .padding(.vertical, 7)
    }
}

/// 4px 预算/进度条。
struct BookProgressBar: View {
    @Environment(AppEnvironment.self) private var env
    let value: Double
    var tint: Color?

    var body: some View {
        let palette = env.theme.palette
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(palette.cardSecondary)
                RoundedRectangle(cornerRadius: 2)
                    .fill(tint ?? palette.brand)
                    .frame(width: max(0, min(proxy.size.width, proxy.size.width * max(0, min(1, value)))))
            }
        }
        .frame(height: 4)
    }
}

struct BookEmptyHint: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(env.theme.palette.textSecondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
    }
}

/// 表单字段：标题 + 内容 + 提示，对应 Web el-form-item label-position="top"。
struct BookFormField<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    var required: Bool = false
    var hint: String?
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 3) {
                if required {
                    Text("*")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                }
                Text(label)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
            }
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

extension View {
    func bookEditorInput(_ palette: ThemePalette, filled: Bool = true) -> some View {
        editorInput(palette, filled: filled)
    }

    /// 页面根滚动内容：桌面 1152 居中，手机 14 边距。
    func bookPageContent(isMobile: Bool) -> some View {
        self
            .frame(maxWidth: 1152)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, isMobile ? 14 : 20)
            .padding(.top, 12)
            .padding(.bottom, 30)
    }
}

/// 原生菜单选择器：替代 Web el-select（选项与当前值都走 SwiftUI Menu）。
struct BookChoiceMenu<T: Hashable>: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: T
    let items: [(value: T, label: String)]
    var placeholder: String = "请选择"

    private var currentLabel: String? {
        items.first(where: { $0.value == selection })?.label
    }

    var body: some View {
        let palette = env.theme.palette
        IhomyMenu(placeholder) {
            ForEach(items.indices, id: \.self) { index in
                IhomyMenuButton {
                    selection = items[index].value
                } label: {
                    if items[index].value == selection {
                        Label(items[index].label, systemImage: "checkmark")
                    } else {
                        Text(items[index].label)
                    }
                }
            }
        } label: {
            HStack(spacing: 6) {
                Text(currentLabel ?? placeholder)
                    .font(.system(size: 14))
                    .foregroundStyle(currentLabel == nil ? palette.textTertiary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// 分类允许手工输入，也可以直接从菜单选择。
struct BookCategoryInput: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var text: String
    var placeholder: String = "选择或输入"

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 4) {
            TextField(placeholder, text: $text)
                .textFieldStyle(.plain)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
            if !text.isEmpty {
                Button { text = "" } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 30, height: 28)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清除分类")
            }
            IhomyMenu("账目分类") {
                ForEach(BookLedgerUtil.categories, id: \.self) { category in
                    IhomyMenuButton { text = category } label: {
                        if text == category {
                            Label(category, systemImage: "checkmark")
                        } else {
                            Text(category)
                        }
                    }
                }
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 32, height: 28)
            }
            .accessibilityLabel("选择分类")
        }
        .bookEditorInput(palette, filled: false)
    }
}

/// 金额/数字输入：数字键盘 + 可选原生步进器（对应 Web el-input-number）。
struct BookNumberField: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    var required: Bool = false
    var placeholder: String = ""
    var hint: String?
    var step: Double?
    var minimum: Double?
    var entryStep: Int?
    var signed = false
    @Binding var text: String

    private func stepButton(_ delta: Int) -> some View {
        let palette = env.theme.palette
        let next = BookEntryMoney.step(text, delta: delta)
        return Button {
            if let next { text = next }
        } label: {
            Image(systemName: delta < 0 ? "minus" : "plus")
                .font(.system(size: 15))
                .foregroundStyle(next != nil ? palette.text : palette.textTertiary)
                .frame(width: 44, height: 44)
                .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(next == nil)
        .accessibilityLabel((delta < 0 ? "减少" : "增加") + String(abs(delta)) + " 元")
    }

    private var stepperValue: Binding<Double> {
        Binding(
            get: { bookParseNumber(text) ?? (minimum ?? 0) },
            set: { newValue in
                let floor = minimum ?? 0
                text = String(format: "%.2f", max(floor, newValue))
            }
        )
    }

    var body: some View {
        let palette = env.theme.palette
        BookFormField(label: label, required: required, hint: hint) {
            HStack(spacing: entryStep == nil ? 8 : 4) {
                if let entryStep { stepButton(-entryStep) }
                TextField(placeholder, text: $text)
                    .keyboardType(signed ? .numbersAndPunctuation : .decimalPad)
                    .multilineTextAlignment(entryStep == nil ? .leading : .center)
                    .accessibilityIdentifier(entryStep == nil ? "book.number" : "book.amount")
                    .textFieldStyle(.plain)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .bookEditorInput(palette)
                if let entryStep { stepButton(entryStep) }
                if let step, let minimum {
                    Stepper("", value: stepperValue, in: minimum...1_000_000_000, step: step)
                        .labelsHidden()
                }
            }
        }
    }
}

/// 记账本弹窗顶部条（标题 + 关闭），与页面暖居视觉一致。
struct BookSheetHeader: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let onClose: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .center, spacing: 10) {
            Text(title)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            Button(action: onClose) {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.cardSecondary, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭")
        }
        .padding(.horizontal, 16)
        .padding(.top, 14)
        .padding(.bottom, 8)
    }
}

/// 数字文本解析：兼容千分位逗号与全角负号。
func bookParseNumber(_ text: String) -> Double? {
    var raw = text.trimmingCharacters(in: .whitespacesAndNewlines)
        .replacingOccurrences(of: ",", with: "")
        .replacingOccurrences(of: "，", with: "")
        .replacingOccurrences(of: "−", with: "-")
        .replacingOccurrences(of: "－", with: "-")
    if raw.hasPrefix("¥") || raw.hasPrefix("￥") { raw.removeFirst() }
    guard !raw.isEmpty, let value = Double(raw), value.isFinite else { return nil }
    return value
}

/// 单笔和周期账目的金额对应 DECIMAL(10,2)，按分步进，禁止静默舍入用户输入。
enum BookEntryMoney {
    private static let maximum = 9_999_999_999

    private static func cents(_ text: String) -> Int? {
        let raw = text.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "。", with: ".")
            .replacingOccurrences(of: "．", with: ".")
        guard raw.count <= 11, raw.range(of: #"^(?:[0-9]{1,8}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})$"#, options: .regularExpression) != nil else { return nil }
        let parts = raw.split(separator: ".", omittingEmptySubsequences: false)
        let whole = Int(parts[0]) ?? 0
        let fraction = parts.count == 2 ? Int((String(parts[1]) + "00").prefix(2)) ?? 0 : 0
        return whole * 100 + fraction
    }

    /// 账户期初余额允许负数，按 DECIMAL(14,2) 校验。非法内容不能静默改写为零。
    static func openingBalance(_ text: String) -> Double? {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "−", with: "-")
            .replacingOccurrences(of: "－", with: "-")
            .replacingOccurrences(of: "。", with: ".")
            .replacingOccurrences(of: "．", with: ".")
        if value.isEmpty { return 0 }
        let pattern = #"^[¥￥]?[+-]?(?:(?:[0-9]{1,12}|[0-9]{1,3}(?:[,，][0-9]{3}){1,3})(?:\.[0-9]{0,2})?|\.[0-9]{1,2})$"#
        guard value.utf16.count <= 20, value.range(of: pattern, options: .regularExpression) != nil else { return nil }
        return bookParseNumber(value)
    }

    static func parse(_ text: String) -> Double? {
        guard let value = cents(text), value > 0 else { return nil }
        return Double(value) / 100
    }

    static func step(_ text: String, delta: Int) -> String? {
        let empty = text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        guard let current = cents(empty ? "0" : text), (-99_999_999...99_999_999).contains(delta) else { return nil }
        let next = current + delta * 100
        guard next <= maximum, next > 0 || current > 1 else { return nil }
        let value = max(1, next)
        return "\(value / 100)." + String(format: "%02d", value % 100)
    }

    static func fieldError(category: String, remark: String) -> String? {
        if category.utf16.count > 30 { return "分类不能超过 30 个字符" }
        if remark.utf16.count > 200 { return "备注不能超过 200 个字符" }
        return nil
    }
}

func bookNumText(_ value: Double?, maxFraction: Int = 2) -> String {
    guard let value, value.isFinite else { return "" }
    var text = String(format: "%.\(maxFraction)f", value)
    if maxFraction > 0 {
        while text.hasSuffix("0") { text.removeLast() }
        if text.hasSuffix(".") { text.removeLast() }
    }
    return text
}
