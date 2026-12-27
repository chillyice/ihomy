import SwiftUI

/// 颜色与前端设计:HEX / RGB / HSL / HSV / LAB 互转、WCAG 对比度、配色与 CSS 变量。
/// 算法逐条对齐 Web `utils/tools/colorTool.js`,控件对齐 `views/tools/ColorTool.vue`。
struct ColorToolView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var input = "#4f8cff"
    @State private var pickerColor = Color(hex: 0x4F8CFF)
    @State private var shadow = ToolsShadowParams()
    @State private var gradient = ToolsGradientParams()
    @State private var bezier: [Double] = [0.4, 0, 0.2, 1]

    private var palette: ThemePalette { env.theme.palette }
    private var color: ToolsRGBAColor? { ToolsColorEngine.parse(input) }
    private var hex: String { color.flatMap { ToolsColorEngine.hex(from: $0) } ?? "" }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                toolbar
                if let color {
                    content(color)
                } else {
                    VStack(spacing: 8) {
                        Image(systemName: "eyedropper")
                            .font(.system(size: 26))
                            .foregroundStyle(palette.textTertiary)
                        Text(input.isEmpty ? "输入一个颜色后开始转换" : "无法识别这个颜色")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 40)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.top, 10)
            .padding(.bottom, 30)
            .frame(maxWidth: 1120)
            .frame(maxWidth: .infinity)
        }
        .background { background }
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle("颜色与前端设计")
        .onChange(of: input) { _, newValue in
            if let c = ToolsColorEngine.parse(newValue), let target = ToolsColorEngine.rgbaColor(c) {
                pickerColor = target
            }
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
            HStack(spacing: 8) {
                TextField("#4f8cff 或 rgb(79, 140, 255)", text: $input)
                    .accessibilityLabel("颜色值")
                    .accessibilityIdentifier("color.input")
                    .keyboardType(.asciiCapable)
                    .font(ToolsUI.mono(12.5))
                    .foregroundStyle(palette.text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(.horizontal, 10)
                    .frame(height: 32)
                    .frame(maxWidth: env.layout.isMobileLayout ? 175 : 230)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))

                // 文本同步只更新预览。显式操作取色器才用六位 HEX 替换输入，保留用户的 HSL 和透明度。
                ColorPicker("", selection: Binding(
                    get: { pickerColor },
                    set: { chosen in
                        if let value = ToolsColorEngine.hex(from: chosen) { input = value }
                    }
                ), supportsOpacity: false)
                    .labelsHidden()
                    .frame(width: 44, height: 44)
                    .accessibilityLabel("选取颜色")

                if color != nil {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(pickerColor)
                        .frame(width: 30, height: 30)
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                } else if !input.isEmpty && !env.layout.isMobileLayout {
                    Text("无法识别这个颜色")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.danger)
                        .lineLimit(1)
                }
            }
        } trailing: {
            Button {
                ToolsUI.copy(hex, env: env)
            } label: {
                Label("复制 HEX", systemImage: "doc.on.doc")
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            .disabled(color == nil)
            .opacity(color == nil ? 0.45 : 1)
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
        .padding(.top, 10)
    }

    @ViewBuilder
    private func content(_ color: ToolsRGBAColor) -> some View {
        let twoColumns = !env.layout.isMobileLayout && env.layout.size.width > 900
        let columns = twoColumns
            ? [GridItem(.flexible(), spacing: 16, alignment: .top), GridItem(.flexible(), spacing: 16, alignment: .top)]
            : [GridItem(.flexible(), spacing: 16, alignment: .top)]
        LazyVGrid(columns: columns, alignment: .leading, spacing: 16) {
            leftPane(color)
            rightPane(color)
        }
    }

    private func paneCard<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            content()
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func sectionLabel(_ title: String) -> some View {
        Text(title)
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(palette.text)
            .padding(.top, 4)
    }

    private func rowValue(label: String, value: String, labelWidth: CGFloat = 88) -> some View {
        HStack(spacing: 8) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                .frame(width: labelWidth, alignment: .leading)
            Text(value)
                .font(ToolsUI.mono(12))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .truncationMode(.middle)
                .textSelection(.enabled)
                .accessibilityIdentifier(label.isEmpty ? "" : "color.value." + label)
                .padding(.horizontal, 8)
                .padding(.vertical, 5)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
            Button {
                ToolsUI.copy(value, env: env)
            } label: {
                Text("复制")
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(palette.brand)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 4)
            }
            .buttonStyle(.plain)
        }
    }

    @ViewBuilder
    private func leftPane(_ color: ToolsRGBAColor) -> some View {
        let hsl = ToolsColorEngine.rgbToHsl(color)
        let hsv = ToolsColorEngine.rgbToHsv(color)
        let lab = ToolsColorEngine.rgbToLab(color)
        let readable = ToolsColorEngine.readableText(color)
        let conversions: [(String, String)] = [
            ("HEX", ToolsColorEngine.rgbToHex(color)),
            ("RGB", "rgb(\(color.r), \(color.g), \(color.b))"),
            ("HSL", "hsl(\(ToolsColorEngine.trim(hsl.h)), \(ToolsColorEngine.trim(hsl.s))%, \(ToolsColorEngine.trim(hsl.l))%)"),
            ("HSV", "hsv(\(ToolsColorEngine.trim(hsv.h)), \(ToolsColorEngine.trim(hsv.s))%, \(ToolsColorEngine.trim(hsv.v))%)"),
            ("LAB", "lab(\(ToolsColorEngine.trim(lab.l, 2)), \(ToolsColorEngine.trim(lab.a, 2)), \(ToolsColorEngine.trim(lab.b, 2)))"),
        ]
        let white = ToolsRGBAColor(r: 255, g: 255, b: 255, a: 1)
        let black = ToolsRGBAColor(r: 0, g: 0, b: 0, a: 1)
        let onWhite = ToolsColorEngine.contrastRatio(color, white)
        let onBlack = ToolsColorEngine.contrastRatio(color, black)
        let harmonies = ToolsColorEngine.harmonize(color)
        let css = ToolsColorEngine.cssVariables(color)

        paneCard {
            sectionLabel("格式转换")
            ForEach(Array(conversions.enumerated()), id: \.offset) { _, row in
                rowValue(label: row.0, value: row.1)
            }

            sectionLabel("与黑白的对比度")
            contrastRow(swatch: Color.white, label: "白底", ratio: onWhite)
            contrastRow(swatch: Color.black, label: "黑底", ratio: onBlack)
            Text("该底色上建议用 \(readable) 文字")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)

            sectionLabel("配色方案")
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 10, alignment: .leading)], alignment: .leading, spacing: 10) {
                ForEach(harmonies) { group in
                    VStack(alignment: .leading, spacing: 5) {
                        Text(group.title)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        HStack(spacing: 6) {
                            ForEach(Array(group.colors.enumerated()), id: \.offset) { _, value in
                                Button {
                                    ToolsUI.copy(value, env: env)
                                } label: {
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .fill(Color(hexString: value) ?? .clear)
                                        .frame(width: 30, height: 30)
                                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(value)
                            }
                        }
                    }
                }
            }

            sectionLabel("CSS 变量")
            ToolsCodeBlock(text: css)
            Button {
                ToolsUI.copy(css, env: env)
            } label: {
                Text("复制")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .buttonStyle(.plain)
        }
    }

    private func contrastRow(swatch: Color, label: String, ratio: Double) -> some View {
        let level = ToolsColorEngine.wcagReport(ratio)
        return HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 4, style: .continuous)
                .fill(swatch)
                .frame(width: 18, height: 18)
                .overlay(RoundedRectangle(cornerRadius: 4, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 72, alignment: .leading)
            Text("\(ToolsColorEngine.trim(ratio, 2)) : 1")
                .font(ToolsUI.mono(12))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .padding(.horizontal, 8)
                .padding(.vertical, 5)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
            HStack(spacing: 4) {
                badge("AA", on: level.aa)
                badge("AAA", on: level.aaa)
                badge("AA+", on: level.aaLarge)
            }
        }
    }

    private func badge(_ text: String, on: Bool) -> some View {
        Text(text)
            .font(.system(size: 10.5, weight: .semibold))
            .foregroundStyle(on ? Color(hex: 0x2E9A5A) : palette.textSecondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 1.5)
            .background(on ? Color(hex: 0x2EA05A).opacity(0.16) : Color.clear, in: Capsule())
            .overlay(Capsule().strokeBorder(on ? Color.clear : palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private func rightPane(_ color: ToolsRGBAColor) -> some View {
        paneCard {
            sectionLabel("阴影")
            HStack(alignment: .top, spacing: 8) {
                numberField("水平偏移", value: Binding(
                    get: { shadow.x },
                    set: { shadow.x = min(64, max(-64, $0)) }
                ), range: -64...64, step: 1, digits: 0)
                numberField("垂直偏移", value: Binding(
                    get: { shadow.y },
                    set: { shadow.y = min(64, max(-64, $0)) }
                ), range: -64...64, step: 1, digits: 0)
                numberField("模糊", value: Binding(
                    get: { shadow.blur },
                    set: { shadow.blur = min(128, max(0, $0)) }
                ), range: 0...128, step: 1, digits: 0)
                numberField("透明度", value: Binding(
                    get: { shadow.alpha },
                    set: { shadow.alpha = min(1, max(0, $0)) }
                ), range: 0...1, step: 0.05, digits: 2)
            }
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(Color.white)
                .frame(height: 64)
                .frame(maxWidth: .infinity)
                .shadow(
                    color: Color(red: Double(color.r) / 255, green: Double(color.g) / 255, blue: Double(color.b) / 255).opacity(shadow.alpha),
                    radius: max(0, shadow.blur / 2),
                    x: shadow.x,
                    y: shadow.y
                )
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .padding(.vertical, 8)
            rowValue(label: "", value: shadowCss(color), labelWidth: 0)

            sectionLabel("渐变")
            HStack(alignment: .top, spacing: 8) {
                colorField("起点色", hex: $gradient.from)
                colorField("终点色", hex: $gradient.to)
                numberField("角度", value: Binding(
                    get: { gradient.angle },
                    set: { gradient.angle = min(360, max(0, $0)) }
                ), range: 0...360, step: 1, digits: 0)
            }
            GeometryReader { proxy in
                let line = gradient.line(in: proxy.size)
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(LinearGradient(
                        colors: [Color(hexString: gradient.from) ?? .clear, Color(hexString: gradient.to) ?? .clear],
                        startPoint: line.start, endPoint: line.end
                    ))
            }
            .frame(height: 64)
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            rowValue(label: "", value: gradientCss, labelWidth: 0)

            sectionLabel("缓动曲线")
            HStack(alignment: .top, spacing: 8) {
                ForEach(Array(bezier.indices), id: \.self) { index in
                    numberField(
                        ["P1 x", "P1 y", "P2 x", "P2 y"][index],
                        value: Binding(
                            get: { bezier[index] },
                            set: { newValue in
                                let maxValue: Double = index % 2 == 0 ? 1 : 2
                                bezier[index] = min(maxValue, max(0, newValue))
                            }
                        ),
                        range: 0...(index % 2 == 0 ? 1 : 2),
                        step: 0.05,
                        digits: 2
                    )
                }
            }
            // 曲线与 Web 预览共用 120 × 120 的坐标，不需要离屏画布。
            ZStack {
                Path { box in
                    box.move(to: CGPoint(x: 10, y: 110))
                    box.addLine(to: CGPoint(x: 10, y: 10))
                    box.addLine(to: CGPoint(x: 110, y: 10))
                    box.addLine(to: CGPoint(x: 110, y: 110))
                }
                .stroke(palette.border, lineWidth: 1.5)
                Path { curve in
                    curve.move(to: CGPoint(x: 10, y: 110))
                    curve.addCurve(to: CGPoint(x: 110, y: 10),
                                   control1: CGPoint(x: 10 + bezier[0] * 100, y: 110 - bezier[1] * 50),
                                   control2: CGPoint(x: 10 + bezier[2] * 100, y: 110 - bezier[3] * 50))
                }
                .stroke(palette.accent, lineWidth: 2.5)
            }
            .frame(width: 120, height: 120)
            .frame(maxWidth: .infinity)
            rowValue(label: "", value: bezierCss, labelWidth: 0)

            Text("计算结果只在本机生成，不会上传。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
        }
    }

    private var gradientCss: String {
        "linear-gradient(\(ToolsColorEngine.trim(gradient.angle, 0))deg, \(gradient.from), \(gradient.to))"
    }

    private var bezierCss: String {
        let values = bezier.map { String(format: "%.2f", $0) }.joined(separator: ", ")
        return "cubic-bezier(\(values))"
    }

    private func shadowCss(_ color: ToolsRGBAColor) -> String {
        let alpha = ToolsColorEngine.trim(shadow.alpha, 2)
        return "box-shadow: \(ToolsColorEngine.trim(shadow.x, 0))px \(ToolsColorEngine.trim(shadow.y, 0))px \(ToolsColorEngine.trim(shadow.blur, 0))px rgba(\(color.r), \(color.g), \(color.b), \(alpha));"
    }

    private func colorField(_ title: String, hex: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            ColorPicker("", selection: Binding(
                get: { Color(hexString: hex.wrappedValue) ?? .clear },
                set: { newValue in
                    if let str = ToolsColorEngine.hex(from: newValue) { hex.wrappedValue = str }
                }
            ), supportsOpacity: false)
            .labelsHidden()
            .frame(height: 32)
        }
    }

    private func numberField(_ title: String, value: Binding<Double>, range: ClosedRange<Double>, step: Double, digits: Int) -> some View {
        ColorToolNumberField(title: title, value: value, range: range, step: step, digits: digits, palette: palette)
    }
}

/// 输入负号或小数点时保留正在编辑的文本，预览只采用最后一个有效数值。
private struct ColorToolNumberField: View {
    let title: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    let step: Double
    let digits: Int
    let palette: ThemePalette
    @State private var draft: String?
    @FocusState private var editing: Bool

    private var formatted: String { ToolsColorEngine.trim(value, digits) }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            TextField("", text: Binding(
                get: { draft ?? formatted },
                set: { text in
                    draft = text
                    if let next = ToolsColorEngine.numericInput(text, range: range, digits: digits) {
                        value = next
                    }
                }
            ))
            .focused($editing)
            .onChange(of: editing) { _, active in
                if !active { draft = nil }
            }
            .onSubmit { draft = nil }
            .accessibilityLabel(title)
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: value = min(range.upperBound, value + step)
                case .decrement: value = max(range.lowerBound, value - step)
                @unknown default: return
                }
                draft = nil
            }
            .keyboardType(.numbersAndPunctuation)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .font(ToolsUI.mono(12))
            .foregroundStyle(palette.text)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 4)
            .frame(height: 32)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .frame(maxWidth: .infinity)
    }
}

// MARK: - 参数

struct ToolsShadowParams {
    var x: Double = 0
    var y: Double = 8
    var blur: Double = 24
    var alpha: Double = 0.18
}

struct ToolsGradientParams {
    var from: String = "#4f8cff"
    var to: String = "#a855f7"
    var angle: Double = 135

    /// CSS 0° 指向上方，90° 指向右方。先按实际像素投影四角，再归一化到 SwiftUI 的单位坐标。
    func line(in size: CGSize) -> (start: UnitPoint, end: UnitPoint) {
        guard size.width > 0, size.height > 0, size.width.isFinite, size.height.isFinite,
              angle.isFinite else { return (.leading, .trailing) }
        let theta = CGFloat(angle * .pi / 180)
        let dx = sin(theta), dy = -cos(theta)
        let half = (abs(dx) * size.width + abs(dy) * size.height) / 2
        let x = half * dx / size.width, y = half * dy / size.height
        return (UnitPoint(x: 0.5 - x, y: 0.5 - y), UnitPoint(x: 0.5 + x, y: 0.5 + y))
    }
}

// MARK: - 颜色算法

struct ToolsRGBAColor: Hashable {
    let r: Int
    let g: Int
    let b: Int
    let a: Double
}

struct ToolsHSL: Hashable {
    let h: Double
    let s: Double
    let l: Double
}

struct ToolsColorHarmony: Identifiable, Hashable {
    let kind: String
    let title: String
    let colors: [String]
    var id: String { kind }
}

enum ToolsColorEngine {
    static func clamp(_ value: Double, _ minValue: Double, _ maxValue: Double) -> Double {
        Swift.min(maxValue, Swift.max(minValue, value))
    }

    static func numericInput(_ raw: String, range: ClosedRange<Double>, digits: Int) -> Double? {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "−", with: "-")
            .replacingOccurrences(of: ",", with: ".")
        guard let input = Double(text), input.isFinite else { return nil }
        return round(clamp(input, range.lowerBound, range.upperBound), digits)
    }

    /// JS Math.round:半数向 +∞ 取整。
    static func jsRound(_ value: Double) -> Double {
        floor(value + 0.5)
    }

    static func round(_ value: Double, _ digits: Int) -> Double {
        let factor = pow(10.0, Double(digits))
        return jsRound(value * factor) / factor
    }

    static func trim(_ value: Double, _ digits: Int = 1) -> String {
        let rounded = round(value, digits)
        if digits == 0 { return String(Int(rounded)) }
        var text = String(format: "%.\(digits)f", rounded)
        if text.contains(".") {
            while text.hasSuffix("0") { text.removeLast() }
            if text.hasSuffix(".") { text.removeLast() }
        }
        return text
    }

    static func hexPair(_ value: Double) -> String {
        let clamped = Int(clamp(jsRound(value), 0, 255))
        return String(format: "%02x", clamped)
    }

    static func parse(_ input: String) -> ToolsRGBAColor? {
        let text = input.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if text.isEmpty { return nil }

        // HEX: #rgb / #rgba / #rrggbb / #rrggbbaa,允许省略 #
        var hexBody: String?
        if text.hasPrefix("#") {
            hexBody = String(text.dropFirst())
        } else if text.allSatisfy({ $0.isHexDigit }) {
            hexBody = text
        }
        if let raw = hexBody, [3, 4, 6, 8].contains(raw.count), raw.allSatisfy({ $0.isHexDigit }) {
            let chars = Array(raw)
            func value(_ chunk: [Character]) -> Int {
                Int(String(chunk), radix: 16) ?? 0
            }
            var parts: [Int] = []
            if raw.count <= 4 {
                for ch in chars { parts.append(value([ch, ch])) }
            } else {
                var i = 0
                while i < chars.count {
                    parts.append(value([chars[i], chars[i + 1]]))
                    i += 2
                }
            }
            guard parts.count >= 3 else { return nil }
            let a = parts.count >= 4 ? round(Double(parts[3]) / 255, 2) : 1
            return ToolsRGBAColor(r: parts[0], g: parts[1], b: parts[2], a: a)
        }

        if let range = functionBody(text, name: "rgb") ?? functionBody(text, name: "rgba") {
            let parts = splitComponents(range)
            guard parts.count >= 3 else { return nil }
            func channel(_ value: String) -> Double? {
                if value.hasSuffix("%") {
                    let raw = String(value.dropLast()).trimmingCharacters(in: .whitespaces)
                    guard let v = Double(raw) else { return nil }
                    return v / 100 * 255
                }
                return Double(value)
            }
            guard let r = channel(parts[0]), let g = channel(parts[1]), let b = channel(parts[2]),
                  r.isFinite, g.isFinite, b.isFinite else { return nil }
            let alpha: Double? = parts.count >= 4 ? Double(parts[3]) : 1
            return ToolsRGBAColor(
                r: Int(clamp(jsRound(r), 0, 255)),
                g: Int(clamp(jsRound(g), 0, 255)),
                b: Int(clamp(jsRound(b), 0, 255)),
                a: alpha.flatMap { $0.isFinite ? clamp($0, 0, 1) : 1 } ?? 1
            )
        }

        if let range = functionBody(text, name: "hsl") ?? functionBody(text, name: "hsla") {
            let parts = splitComponents(range)
            guard parts.count >= 3 else { return nil }
            func component(_ token: String, suffix: String) -> Double? {
                let digits = token.hasSuffix(suffix) ? String(token.dropLast(suffix.count)) : token
                guard let value = Double(digits), value.isFinite else { return nil }
                return value
            }
            guard let hue = component(parts[0], suffix: "deg"),
                  let sat = component(parts[1], suffix: "%"),
                  let light = component(parts[2], suffix: "%") else { return nil }
            let rgb = hslToRgb(h: hue, s: clamp(sat, 0, 100), l: clamp(light, 0, 100))
            let alpha: Double? = parts.count >= 4 ? Double(parts[3]) : 1
            return ToolsRGBAColor(
                r: rgb.r, g: rgb.g, b: rgb.b,
                a: alpha.flatMap { $0.isFinite ? clamp($0, 0, 1) : 1 } ?? 1
            )
        }
        return nil
    }

    private static func functionBody(_ text: String, name: String) -> String? {
        guard text.hasPrefix("\(name)("), text.hasSuffix(")") else { return nil }
        return String(text.dropFirst(name.count + 1).dropLast())
    }

    private static func splitComponents(_ body: String) -> [String] {
        body.split { $0 == " " || $0 == "," || $0 == "/" || $0 == "\t" || $0 == "\n" }
            .map(String.init)
            .filter { !$0.isEmpty }
    }

    static func rgbToHex(_ color: ToolsRGBAColor) -> String {
        let base = "#\(hexPair(Double(color.r)))\(hexPair(Double(color.g)))\(hexPair(Double(color.b)))"
        if color.a >= 1 { return base }
        return base + hexPair(color.a * 255)
    }

    static func rgbToHsl(_ color: ToolsRGBAColor) -> ToolsHSL {
        let rn = Double(color.r) / 255
        let gn = Double(color.g) / 255
        let bn = Double(color.b) / 255
        let maxValue = Swift.max(rn, gn, bn)
        let minValue = Swift.min(rn, gn, bn)
        let delta = maxValue - minValue
        let l = (maxValue + minValue) / 2
        var h: Double = 0
        var s: Double = 0
        if delta != 0 {
            s = l > 0.5 ? delta / (2 - maxValue - minValue) : delta / (maxValue + minValue)
            if maxValue == rn { h = ((gn - bn) / delta).truncatingRemainder(dividingBy: 6) }
            else if maxValue == gn { h = (bn - rn) / delta + 2 }
            else { h = (rn - gn) / delta + 4 }
            h *= 60
            if h < 0 { h += 360 }
        }
        return ToolsHSL(h: round(h, 1), s: round(s * 100, 1), l: round(l * 100, 1))
    }

    static func hslToRgb(h: Double, s: Double, l: Double) -> (r: Int, g: Int, b: Int) {
        let hue = ((h.truncatingRemainder(dividingBy: 360)) + 360).truncatingRemainder(dividingBy: 360)
        let sat = clamp(s, 0, 100) / 100
        let light = clamp(l, 0, 100) / 100
        let c = (1 - abs(2 * light - 1)) * sat
        let x = c * (1 - abs(((hue / 60).truncatingRemainder(dividingBy: 2)) - 1))
        let m = light - c / 2
        let sector = Int(floor(hue / 60)) % 6
        let table: (Double, Double, Double)
        switch sector {
        case 0: table = (c, x, 0)
        case 1: table = (x, c, 0)
        case 2: table = (0, c, x)
        case 3: table = (0, x, c)
        case 4: table = (x, 0, c)
        default: table = (c, 0, x)
        }
        return (
            Int(jsRound((table.0 + m) * 255)),
            Int(jsRound((table.1 + m) * 255)),
            Int(jsRound((table.2 + m) * 255))
        )
    }

    static func rgbToHsv(_ color: ToolsRGBAColor) -> (h: Double, s: Double, v: Double) {
        let rn = Double(color.r) / 255
        let gn = Double(color.g) / 255
        let bn = Double(color.b) / 255
        let maxValue = Swift.max(rn, gn, bn)
        let minValue = Swift.min(rn, gn, bn)
        let delta = maxValue - minValue
        var h: Double = 0
        if delta != 0 {
            if maxValue == rn { h = ((gn - bn) / delta).truncatingRemainder(dividingBy: 6) }
            else if maxValue == gn { h = (bn - rn) / delta + 2 }
            else { h = (rn - gn) / delta + 4 }
            h *= 60
            if h < 0 { h += 360 }
        }
        return (
            round(h, 1),
            round((maxValue == 0 ? 0 : delta / maxValue) * 100, 1),
            round(maxValue * 100, 1)
        )
    }

    private static func srgbToLinear(_ channel: Double) -> Double {
        let value = channel / 255
        return value <= 0.04045 ? value / 12.92 : pow((value + 0.055) / 1.055, 2.4)
    }

    static func rgbToLab(_ color: ToolsRGBAColor) -> (l: Double, a: Double, b: Double) {
        let rl = srgbToLinear(Double(color.r))
        let gl = srgbToLinear(Double(color.g))
        let bl = srgbToLinear(Double(color.b))
        let x = (rl * 0.4124 + gl * 0.3576 + bl * 0.1805) / 0.95047
        let y = rl * 0.2126 + gl * 0.7152 + bl * 0.0722
        let z = (rl * 0.0193 + gl * 0.1192 + bl * 0.9505) / 1.08883
        func f(_ value: Double) -> Double {
            value > 0.008856 ? cbrt(value) : 7.787 * value + 16.0 / 116.0
        }
        let fx = f(x), fy = f(y), fz = f(z)
        return (round(116 * fy - 16, 2), round(500 * (fx - fy), 2), round(200 * (fy - fz), 2))
    }

    static func relativeLuminance(_ color: ToolsRGBAColor) -> Double {
        0.2126 * srgbToLinear(Double(color.r)) + 0.7152 * srgbToLinear(Double(color.g)) + 0.0722 * srgbToLinear(Double(color.b))
    }

    static func contrastRatio(_ a: ToolsRGBAColor, _ b: ToolsRGBAColor) -> Double {
        let la = relativeLuminance(a)
        let lb = relativeLuminance(b)
        let light = Swift.max(la, lb)
        let dark = Swift.min(la, lb)
        return round((light + 0.05) / (dark + 0.05), 2)
    }

    static func wcagReport(_ ratio: Double) -> (aa: Bool, aaa: Bool, aaLarge: Bool, aaaLarge: Bool) {
        (ratio >= 4.5, ratio >= 7, ratio >= 3, ratio >= 4.5)
    }

    static func readableText(_ color: ToolsRGBAColor) -> String {
        let black = ToolsRGBAColor(r: 0, g: 0, b: 0, a: 1)
        let white = ToolsRGBAColor(r: 255, g: 255, b: 255, a: 1)
        return contrastRatio(color, black) >= contrastRatio(color, white) ? "#000000" : "#ffffff"
    }

    static func harmonize(_ color: ToolsRGBAColor) -> [ToolsColorHarmony] {
        let hsl = rgbToHsl(color)
        let groups: [(String, String, [Double])] = [
            ("complementary", "互补色", [180]),
            ("analogous", "邻近色", [-30, 30]),
            ("triadic", "三角配色", [120, 240]),
            ("split", "分裂互补", [150, 210]),
            ("tetradic", "四角配色", [90, 180, 270]),
        ]
        return groups.map { kind, title, offsets in
            let colors = offsets.map { offset -> String in
                let rgb = hslToRgb(h: hsl.h + offset, s: hsl.s, l: hsl.l)
                return rgbToHex(ToolsRGBAColor(r: rgb.r, g: rgb.g, b: rgb.b, a: 1))
            }
            return ToolsColorHarmony(kind: kind, title: title, colors: colors)
        }
    }

    static func cssVariables(_ color: ToolsRGBAColor) -> String {
        let hsl = rgbToHsl(color)
        return [
            "--color: \(rgbToHex(color));",
            "--color-rgb: \(color.r), \(color.g), \(color.b);",
            "--color-hsl: \(trim(hsl.h)) \(trim(hsl.s))% \(trim(hsl.l))%;",
        ].joined(separator: "\n")
    }

    /// SwiftUI Color → "#rrggbb"(仅用于拾色器同步)。
    static func hex(from color: Color) -> String? {
        let ui = UIColor(color)
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        guard ui.getRed(&r, green: &g, blue: &b, alpha: &a) else { return nil }
        func channel(_ component: CGFloat) -> Int {
            Int(jsRound(clamp(Double(component), 0, 1) * 255))
        }
        return String(format: "#%02x%02x%02x", channel(r), channel(g), channel(b))
    }

    /// 解析结果转 SwiftUI Color。
    static func rgbaColor(_ color: ToolsRGBAColor) -> Color? {
        guard let hex = ToolsColorEngine.hex(from: color) else { return nil }
        return Color(hexString: hex)
    }

    static func hex(from color: ToolsRGBAColor) -> String? {
        let base = rgbToHex(ToolsRGBAColor(r: color.r, g: color.g, b: color.b, a: 1))
        return base
    }
}

private extension Color {
    init?(hexString: String) {
        let text = hexString.trimmingCharacters(in: .whitespacesAndNewlines)
        let raw = text.hasPrefix("#") ? String(text.dropFirst()) : text
        guard raw.count == 6 || raw.count == 8, let value = UInt64(raw, radix: 16) else { return nil }
        if raw.count == 6 {
            self.init(
                red: Double((value >> 16) & 0xFF) / 255,
                green: Double((value >> 8) & 0xFF) / 255,
                blue: Double(value & 0xFF) / 255
            )
        } else {
            self.init(
                red: Double((value >> 24) & 0xFF) / 255,
                green: Double((value >> 16) & 0xFF) / 255,
                blue: Double((value >> 8) & 0xFF) / 255,
                opacity: Double(value & 0xFF) / 255
            )
        }
    }
}
