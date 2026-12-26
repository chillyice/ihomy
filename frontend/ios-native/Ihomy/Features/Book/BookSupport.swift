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
    /// 记账本弹窗内输入框的统一外观（10×8 内边距、圆角 9、细描边）。
    func bookEditorInput(_ palette: ThemePalette) -> some View {
        self
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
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
        Menu {
            ForEach(items.indices, id: \.self) { index in
                Button {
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
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// 分类输入：可直接自由输入，也可点下方候选 chip（对应 Web el-select filterable allow-create）。
struct BookCategoryInput: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var text: String
    var placeholder: String = "选择或输入"

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            TextField(placeholder, text: $text)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .bookEditorInput(palette)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(BookLedgerUtil.categories, id: \.self) { category in
                        let active = text == category
                        Button {
                            text = category
                        } label: {
                            Text(category)
                                .font(.system(size: 12, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 4)
                                .background(
                                    active ? palette.brand.opacity(0.12) : palette.cardSecondary,
                                    in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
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
    @Binding var text: String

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
            HStack(spacing: 8) {
                TextField(placeholder, text: $text)
                    .keyboardType(.decimalPad)
                    .textFieldStyle(.plain)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .bookEditorInput(palette)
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
    guard !raw.isEmpty else { return nil }
    return Double(raw)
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
