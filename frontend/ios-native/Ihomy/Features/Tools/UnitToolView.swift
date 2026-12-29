import SwiftUI

/// 桌面 Web 的两栏比例为 5:4。iPad 扣去侧栏后，按实际可用宽度判断。
enum UnitToolLayout {
    static let spacing: CGFloat = 16
    static let cardPadding: CGFloat = 20

    static func entryWidth(content: CGFloat, mobile: Bool, accessibility: Bool) -> CGFloat? {
        let usable = content - spacing
        // 对照表至少保留 320 点手机可用的 256 点行宽，长数值在行内换行。
        guard !mobile, !accessibility, usable * 4 / 9 >= 256 + 2 * cardPadding else { return nil }
        return usable * 5 / 9
    }
}

/// 单位、初始选择和结果精度与 Web 的 UnitTool 保持一致。
struct UnitToolView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var selection = ToolsUnitSelection()
    @State private var input = "1"

    var body: some View {
        let palette = env.theme.palette
        let result = ToolsUnitEngine.convertAll(input: input, category: selection.category.id, from: selection.from)
        GeometryReader { bounds in
            let width = min(bounds.size.width, 1120)
            let inset: CGFloat = bounds.size.width <= 640 ? 12 : 20
            ScrollView {
                VStack(spacing: 16) {
                    toolbar
                    if let entryWidth = UnitToolLayout.entryWidth(content: width - 2 * inset,
                                                                  mobile: env.layout.isMobileLayout,
                                                                  accessibility: dynamicTypeSize.isAccessibilitySize) {
                        HStack(alignment: .top, spacing: UnitToolLayout.spacing) {
                            entryPane(result).frame(width: entryWidth)
                            comparisonPane(result)
                        }
                    } else {
                        entryPane(result)
                        comparisonPane(result)
                    }
                }
                .padding(.horizontal, inset)
                .padding(.top, 10)
                .padding(.bottom, env.layout.isMobileLayout ? MobileChromeMetrics.pageBottomInset : 30)
                .frame(maxWidth: 1120)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("单位换算")
    }

    private var toolbar: some View {
        let palette = env.theme.palette
        return ToolsToolbarBar {
            IhomyMenu("换算类别") {
                ForEach(ToolsUnitEngine.categories) { group in
                    IhomyMenuButton {
                        selection.choose(group)
                    } label: {
                        if selection.category.id == group.id {
                            Label(group.title, systemImage: "checkmark")
                        } else {
                            Text(group.title)
                        }
                    }
                }
            } label: {
                pickerFace(selection.category.title)
            }
            .frame(maxWidth: 150)
            .accessibilityLabel("类别，\(selection.category.title)")
        } trailing: {
            HStack(spacing: 4) {
                Text("换算只在本机完成")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button {
                    input = "1"
                    selection = ToolsUnitSelection()
                } label: {
                    Image(systemName: "arrow.counterclockwise")
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("重置")
            }
        }
    }

    private func entryPane(_ result: ToolsUnitEngine.Result) -> some View {
        let palette = env.theme.palette
        return CardBox(padding: UnitToolLayout.cardPadding) {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "数值")
                TextField("输入数字", text: $input)
                    .keyboardType(.numbersAndPunctuation)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                    .accessibilityLabel("数值")
                HStack(alignment: .bottom, spacing: 10) {
                    unitPicker(title: "从", selection: $selection.from)
                    Button {
                        selection.swap()
                    } label: {
                        Image(systemName: "arrow.left.arrow.right")
                            .font(.system(size: 15))
                            .foregroundStyle(palette.text)
                            .frame(width: 44, height: 44)
                            .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("交换单位")
                    unitPicker(title: "到", selection: $selection.to)
                }

                Group {
                    if let error = result.error {
                        Text(error).font(.system(size: 12)).foregroundStyle(palette.danger)
                    } else if let value = result.values[selection.to], let number = ToolsUnitEngine.parse(input) {
                        let output = "\(value) \(selection.label(selection.to))"
                        HStack(spacing: 4) {
                            Text("\(ToolsUnitEngine.formatNumber(number)) \(selection.label(selection.from)) = \(output)")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .textSelection(.enabled)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 0)
                            Button {
                                ToolsUI.copy(output, env: env)
                            } label: {
                                Image(systemName: "doc.on.doc")
                                    .foregroundStyle(palette.textSecondary)
                                    .frame(width: 44, height: 44)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("复制结果")
                        }
                    }
                }
                .padding(.leading, 16)
                .padding(.trailing, 6)
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity, minHeight: 50, alignment: .leading)
                .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10))

                Text("数据量同时提供十进制（KB/MB）与二进制（KiB/MiB）单位。月按 30 天、年按 365 天。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func comparisonPane(_ result: ToolsUnitEngine.Result) -> some View {
        let palette = env.theme.palette
        return CardBox(padding: UnitToolLayout.cardPadding) {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "换算对照")
                if result.values.isEmpty {
                    ToolsHintText(text: "请输入数值")
                } else {
                    VStack(spacing: 0) {
                        ForEach(Array(selection.category.units.enumerated()), id: \.element.id) { index, unit in
                            if let value = result.values[unit.id] {
                                UnitComparisonRow(
                                    unit: unit, value: value, selected: unit.id == selection.to,
                                    mobile: env.layout.isMobileLayout, palette: palette,
                                    onSelect: { selection.to = unit.id },
                                    onCopy: { ToolsUI.copy($0, env: env) }
                                )
                                .background(index.isMultiple(of: 2) ? palette.backgroundSecondary : palette.card)
                            }
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
                }
            }
        }
    }

    private func unitPicker(title: String, selection value: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ToolsFieldLabel(title: title)
            IhomyMenu("选择单位") {
                ForEach(selection.category.units) { unit in
                    IhomyMenuButton {
                        value.wrappedValue = unit.id
                    } label: {
                        if value.wrappedValue == unit.id {
                            Label("\(unit.label) (\(unit.id))", systemImage: "checkmark")
                        } else {
                            Text("\(unit.label) (\(unit.id))")
                        }
                    }
                }
            } label: {
                pickerFace(selection.label(value.wrappedValue))
            }
            .accessibilityLabel("\(title)，\(selection.label(value.wrappedValue))")
        }
        .frame(maxWidth: .infinity)
    }

    private func pickerFace(_ text: String) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 4) {
            Text(text)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .lineLimit(2)
                .minimumScaleFactor(0.85)
            Spacer(minLength: 0)
            Image(systemName: "chevron.down")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 10)
        .frame(maxWidth: .infinity, minHeight: 44)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
    }
}

/// 值列和单位名都按理想宽度量取，窄屏、长数值或大字时分行显示。
struct UnitComparisonRow: View {
    let unit: ToolsUnitDef
    let value: String
    let selected: Bool
    let mobile: Bool
    let palette: ThemePalette
    let onSelect: () -> Void
    let onCopy: (String) -> Void

    var body: some View {
        let text = "\(value) \(unit.label)"
        let name = Text(unit.label).font(.footnote).foregroundStyle(palette.textSecondary)
        let result = Text(text).font(.system(.footnote, design: .monospaced)).foregroundStyle(palette.text)
        HStack(spacing: 4) {
            Button(action: onSelect) {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        name.fixedSize()
                        Spacer(minLength: 0)
                        result.fixedSize()
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        name.fixedSize(horizontal: false, vertical: true)
                        result.fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.vertical, 6)
                }
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .accessibilityLabel(text)
            .accessibilityHint("设为目标单位")
            .accessibilityAddTraits(selected ? .isSelected : [])
            .accessibilityIdentifier("unit-result-\(unit.id)")
            Button {
                onCopy(text)
            } label: {
                Text("复制")
                    .font(.footnote)
                    .foregroundStyle(palette.brand)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .fixedSize()
            .accessibilityLabel("复制\(text)")
            .accessibilityIdentifier("unit-copy-\(unit.id)")
        }
        .buttonStyle(.plain)
        .padding(.leading, 12)
        // 手机外边距 12 + 卡片内边距 20 + 28，避开默认贴右的 48pt 聊天浮钮。
        .padding(.trailing, mobile ? 28 : 6)
        .overlay(alignment: .leading) {
            if selected { Rectangle().fill(palette.accent).frame(width: 3) }
        }
    }
}

struct ToolsUnitSelection {
    private(set) var category = ToolsUnitEngine.length
    var from = "m"
    var to = "km"

    mutating func choose(_ next: ToolsUnitCategory) {
        guard category.id != next.id, let first = next.units.first else { return }
        category = next
        from = first.id
        to = next.units.dropFirst().first?.id ?? first.id
    }

    mutating func swap() {
        (from, to) = (to, from)
    }

    func label(_ id: String) -> String {
        ToolsUnitEngine.label(id, category: category.id)
    }
}

// MARK: - 数据与换算

struct ToolsUnitDef: Identifiable, Hashable {
    let id: String
    let label: String
}

struct ToolsUnitCategory: Identifiable, Hashable {
    let id: String
    let title: String
    let units: [ToolsUnitDef]
}

enum ToolsUnitEngine {
    static let length = ToolsUnitCategory(id: "length", title: "长度", units: units([
        ("mm", "毫米"), ("cm", "厘米"), ("m", "米"), ("km", "千米"), ("in", "英寸"),
        ("ft", "英尺"), ("yd", "码"), ("mi", "英里"), ("nmi", "海里"),
    ]))

    static let categories: [ToolsUnitCategory] = [
        length,
        ToolsUnitCategory(id: "area", title: "面积", units: units([
            ("cm2", "平方厘米"), ("m2", "平方米"), ("km2", "平方千米"), ("ha", "公顷"),
            ("mu", "亩"), ("acre", "英亩"), ("ft2", "平方英尺"), ("in2", "平方英寸"),
        ])),
        ToolsUnitCategory(id: "volume", title: "体积", units: units([
            ("ml", "毫升"), ("l", "升"), ("m3", "立方米"), ("tsp", "茶匙"), ("tbsp", "汤匙"),
            ("floz", "液量盎司"), ("cup", "杯"), ("pt", "品脱"), ("qt", "夸脱"), ("gal", "加仑"),
        ])),
        ToolsUnitCategory(id: "weight", title: "重量", units: units([
            ("mg", "毫克"), ("g", "克"), ("kg", "千克"), ("t", "吨"), ("jin", "斤"), ("oz", "盎司"), ("lb", "磅"),
        ])),
        ToolsUnitCategory(id: "speed", title: "速度", units: units([
            ("mps", "米/秒"), ("kmh", "千米/时"), ("mph", "英里/时"), ("knot", "节"), ("fts", "英尺/秒"),
        ])),
        ToolsUnitCategory(id: "pressure", title: "压力", units: units([
            ("pa", "帕"), ("hpa", "百帕"), ("kpa", "千帕"), ("mpa", "兆帕"), ("bar", "巴"),
            ("atm", "标准大气压"), ("psi", "磅力/平方英寸"), ("mmhg", "毫米汞柱"),
        ])),
        ToolsUnitCategory(id: "data", title: "数据量", units: units([
            ("bit", "比特"), ("b", "字节"), ("kb", "KB"), ("mb", "MB"), ("gb", "GB"), ("tb", "TB"),
            ("kib", "KiB"), ("mib", "MiB"), ("gib", "GiB"), ("tib", "TiB"),
        ])),
        ToolsUnitCategory(id: "time", title: "时间", units: units([
            ("ms", "毫秒"), ("s", "秒"), ("min", "分钟"), ("h", "小时"), ("day", "天"),
            ("week", "周"), ("month", "月"), ("year", "年"),
        ])),
        ToolsUnitCategory(id: "temperature", title: "温度", units: units([
            ("c", "摄氏度"), ("f", "华氏度"), ("k", "开尔文"),
        ])),
    ]

    private static func units(_ pairs: [(String, String)]) -> [ToolsUnitDef] {
        pairs.map { ToolsUnitDef(id: $0.0, label: $0.1) }
    }

    static let linear: [String: [String: Double]] = [
        "length": ["mm": 0.001, "cm": 0.01, "m": 1, "km": 1000, "in": 0.0254, "ft": 0.3048, "yd": 0.9144, "mi": 1609.344, "nmi": 1852],
        "area": ["cm2": 0.0001, "m2": 1, "km2": 1_000_000, "ha": 10000, "mu": 666.6667, "acre": 4046.8564, "ft2": 0.092903, "in2": 0.00064516],
        "volume": ["ml": 0.001, "l": 1, "m3": 1000, "tsp": 0.00492892, "tbsp": 0.0147868, "floz": 0.0295735, "cup": 0.236588, "pt": 0.473176, "qt": 0.946353, "gal": 3.785412],
        "weight": ["mg": 0.000001, "g": 0.001, "kg": 1, "t": 1000, "jin": 0.5, "oz": 0.0283495, "lb": 0.453592],
        "speed": ["mps": 1, "kmh": 1.0 / 3.6, "mph": 0.44704, "knot": 0.514444, "fts": 0.3048],
        "pressure": ["pa": 0.001, "hpa": 0.1, "kpa": 1, "mpa": 1000, "bar": 100, "atm": 101.325, "psi": 6.894757, "mmhg": 0.133322],
        "data": ["bit": 0.125, "b": 1, "kb": 1000, "mb": 1_000_000, "gb": 1_000_000_000, "tb": 1_000_000_000_000, "kib": 1024, "mib": 1_048_576, "gib": 1_073_741_824, "tib": 1_099_511_627_776],
        "time": ["ms": 0.001, "s": 1, "min": 60, "h": 3600, "day": 86400, "week": 604800, "month": 2_592_000, "year": 31_536_000],
    ]

    struct Result {
        let values: [String: String]
        let error: String?
    }

    static func label(_ id: String, category: String) -> String {
        guard let cat = categories.first(where: { $0.id == category }) else { return id }
        return cat.units.first(where: { $0.id == id })?.label ?? id
    }

    static func convert(value: Double, category: String, from: String, to: String) -> Double? {
        if category == "temperature" {
            let valid: Set<String> = ["c", "f", "k"]
            guard valid.contains(from), valid.contains(to) else { return nil }
            let c: Double
            switch from {
            case "f": c = (value - 32) * 5 / 9
            case "k": c = value - 273.15
            default: c = value
            }
            switch to {
            case "f": return c * 9 / 5 + 32
            case "k": return c + 273.15
            default: return c
            }
        }
        guard let table = linear[category], let f = table[from], let t = table[to] else { return nil }
        return (value * f) / t
    }

    static func parse(_ raw: String) -> Double? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return 0 }
        guard let value = Double(trimmed), value.isFinite else { return nil }
        return value
    }

    static func convertAll(input: String, category: String, from: String) -> Result {
        guard let value = parse(input) else {
            return Result(values: [:], error: "请输入数字")
        }
        guard let cat = categories.first(where: { $0.id == category }), cat.units.contains(where: { $0.id == from }) else {
            return Result(values: [:], error: "不支持这个单位")
        }
        let validCatalog = category == "temperature" ? Set(["c", "f", "k"]) : Set(linear[category]?.keys.map { $0 } ?? [])
        guard validCatalog.contains(from) else {
            return Result(values: [:], error: "不支持这个单位")
        }
        var values: [String: String] = [:]
        for unit in cat.units {
            if let converted = convert(value: value, category: category, from: from, to: unit.id) {
                values[unit.id] = formatNumber(converted)
            }
        }
        return Result(values: values, error: nil)
    }

    /// 对齐 `formatNumber`:0 特判，极大/极小走 6 位有效指数并去尾零，其余按 Web 的 10 位上限 toFixed 后去尾零。
    static func formatNumber(_ value: Double) -> String {
        if !value.isFinite { return "" }
        if value == 0 { return "0" }
        let abs = Swift.abs(value)
        if abs >= 1e15 || abs < 1e-9 {
            var raw = String(format: "%.6e", value)
            if let eIndex = raw.firstIndex(of: "e") {
                var mantissa = String(raw[..<eIndex])
                let exponent = String(raw[eIndex...])
                if mantissa.contains(".") {
                    while mantissa.hasSuffix("0") { mantissa.removeLast() }
                    if mantissa.hasSuffix(".") { mantissa.removeLast() }
                }
                raw = mantissa + exponent
            }
            return raw
        }
        let exp = floor(log10(abs))
        let digits = Int(min(max(0, 6 - exp - 1), 10))
        let rounded = digits == 0 ? value.rounded(.toNearestOrAwayFromZero) : value
        var text = String(format: "%.\(digits)f", rounded)
        if text.contains(".") {
            while text.hasSuffix("0") { text.removeLast() }
            if text.hasSuffix(".") { text.removeLast() }
        }
        // JS String(Number(...)) 在绝对值小于 1e-6 时转为不带前导零的指数形式。
        if let n = Double(text), n != 0, Swift.abs(n) < 1e-6 {
            return String(n).replacingOccurrences(of: "e-0", with: "e-")
        }
        if text == "-0" { return "0" }
        return text
    }
}
