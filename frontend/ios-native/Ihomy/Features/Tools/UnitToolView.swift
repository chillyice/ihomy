import SwiftUI

/// 单位换算:算法与数据口径逐条对齐 Web `utils/tools/unitTool.js`。
struct UnitToolView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var category = ToolsUnitEngine.length
    @State private var input: String = "1"
    @State private var fromUnit: String = "m"
    @State private var toUnit: String = "km"

    var body: some View {
        let palette = env.theme.palette
        let result = ToolsUnitEngine.convertAll(input: input, category: category.id, from: fromUnit)
        ScrollView {
            VStack(spacing: 14) {
                ToolsToolbarBar {
                    ToolsPageTitle(title: "单位换算")
                } trailing: {
                    Button {
                        input = "1"
                        fromUnit = category.units.first?.id ?? fromUnit
                        toUnit = category.units.dropFirst().first?.id ?? toUnit
                    } label: {
                        Label("重置", systemImage: "arrow.counterclockwise")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }

                VStack(alignment: .leading, spacing: 14) {
                    ToolsSegmented(
                        options: ToolsUnitEngine.categories.map { ($0.id, $0.title) },
                        selection: Binding(
                            get: { category.id },
                            set: { newValue in
                                guard let next = ToolsUnitEngine.categories.first(where: { $0.id == newValue }) else { return }
                                category = next
                                fromUnit = next.units.first?.id ?? ""
                                toUnit = next.units.dropFirst().first?.id ?? fromUnit
                            }
                        )
                    )

                    VStack(alignment: .leading, spacing: 12) {
                        ToolsFieldLabel(title: "数值")
                        ToolsNumberField(placeholder: "输入数值", text: $input)

                        HStack(alignment: .bottom, spacing: 10) {
                            unitPicker(title: "从", selection: $fromUnit)
                            Button {
                                swap(&fromUnit, &toUnit)
                            } label: {
                                Image(systemName: "arrow.left.arrow.right")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 38, height: 38)
                                    .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("交换单位")
                            unitPicker(title: "到", selection: $toUnit)
                        }
                    }

                    if let error = result.error {
                        ToolsNotice(message: error)
                    } else if let value = result.values[toUnit] {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("换算结果")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text(value)
                                    .font(.system(size: 28, weight: .bold, design: .rounded))
                                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
                                    .textSelection(.enabled)
                                    .minimumScaleFactor(0.5)
                                    .lineLimit(2)
                                Text(ToolsUnitEngine.label(toUnit, category: category.id))
                                    .font(.system(size: 14, weight: .medium))
                                    .foregroundStyle(palette.textSecondary)
                                Spacer(minLength: 6)
                                Button {
                                    ToolsUI.copy("\(value) \(ToolsUnitEngine.label(toUnit, category: category.id))", env: env)
                                } label: {
                                    Image(systemName: "doc.on.doc")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.brand)
                                        .frame(width: 34, height: 34)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("复制结果")
                            }
                            Text("\(input) \(ToolsUnitEngine.label(fromUnit, category: category.id)) = \(value) \(ToolsUnitEngine.label(toUnit, category: category.id))")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(2)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.brand.opacity(palette.isWarm ? 0.09 : 0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .strokeBorder(palette.brand.opacity(0.24), lineWidth: 1)
                        )
                    }
                }
                .padding(18)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .warmStandardShadowIfNeeded(palette)

                VStack(alignment: .leading, spacing: 10) {
                    Text("全部单位")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if result.error != nil {
                        Text("输入有效数字后展示全部单位换算结果")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.vertical, 12)
                    } else {
                        ForEach(Array(category.units.enumerated()), id: \.element.id) { index, unit in
                            HStack(spacing: 8) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(unit.label)
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(palette.text)
                                    Text(unit.id)
                                        .font(ToolsUI.mono(10))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                Spacer(minLength: 8)
                                Text(result.values[unit.id] ?? "—")
                                    .font(.system(size: 13, weight: .semibold, design: .monospaced))
                                    .foregroundStyle(unit.id == toUnit ? (palette.isWarm ? palette.accent : palette.brand) : palette.text)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.65)
                                    .textSelection(.enabled)
                                Button {
                                    ToolsUI.copy(result.values[unit.id] ?? "", env: env)
                                } label: {
                                    Image(systemName: "doc.on.doc")
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.textTertiary)
                                        .frame(width: 28, height: 28)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("复制\(unit.label)")
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 9)
                            .background(
                                unit.id == toUnit ? palette.brand.opacity(0.08) : (index.isMultiple(of: 2) ? palette.backgroundSecondary.opacity(0.35) : Color.clear),
                                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                            )
                            .onTapGesture { toUnit = unit.id }
                        }
                    }
                }
                .padding(16)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .warmStandardShadowIfNeeded(palette)

                ToolsHintText(text: "换算关系与 Web 端一致:长度、面积、体积、重量、速度、压力、数据量、时间使用标准换算因子，温度按摄氏度 / 华氏度 / 开尔文公式计算。")
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.top, 10)
            .padding(.bottom, 30)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
        }
        .background { background(palette) }
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle("单位换算")
        .onAppear {
            fromUnit = category.units.first?.id ?? "m"
            toUnit = category.units.dropFirst().first?.id ?? "cm"
        }
    }

    private func unitPicker(title: String, selection: Binding<String>) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 5) {
            Text(title)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            Menu {
                ForEach(category.units) { unit in
                    Button {
                        selection.wrappedValue = unit.id
                    } label: {
                        if selection.wrappedValue == unit.id {
                            Label("\(unit.label) (\(unit.id))", systemImage: "checkmark")
                        } else {
                            Text("\(unit.label) (\(unit.id))")
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Text(ToolsUnitEngine.label(selection.wrappedValue, category: category.id))
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 12)
                .frame(height: 40)
                .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
            .frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder
    private func background(_ palette: ThemePalette) -> some View {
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
}

private extension View {
    @ViewBuilder
    func warmStandardShadowIfNeeded(_ palette: ThemePalette) -> some View {
        if palette.isWarm { warmStandardShadow(palette) } else { self }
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
        "volume": ["ml": 0.001, "l": 1, "m3": 1000, "tsp": 0.00492892, "tbsp": 0.0147868, "floz": 0.0294735, "cup": 0.236588, "pt": 0.473176, "qt": 0.946353, "gal": 3.785412],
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

    static func convertAll(input: String, category: String, from: String) -> Result {
        let trimmed = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let value = Double(trimmed), value.isFinite else {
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
        var text = String(format: "%.\(digits)f", value)
        if text.contains(".") {
            while text.hasSuffix("0") { text.removeLast() }
            if text.hasSuffix(".") { text.removeLast() }
        }
        if text == "-0" { return "0" }
        return text
    }
}
