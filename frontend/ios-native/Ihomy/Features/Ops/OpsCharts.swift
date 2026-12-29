import SwiftUI

enum OpsColors {
    static let total = Color(hex: 0xB88C6E)
    static let failed = Color(hex: 0xB04A3A)
    static let grid = Color(hex: 0x8A7A64).opacity(0.22)
    static let pie: [Color] = [
        Color(hex: 0xB88C6E), Color(hex: 0xA87C5E), Color(hex: 0xC4A884),
        Color(hex: 0x8A6D3B), Color(hex: 0xB04A3A), Color(hex: 0xD4B298),
        Color(hex: 0x6B8A6B), Color(hex: 0xE0862F), Color(hex: 0x4A90D9),
        Color(hex: 0x9B8EC4), Color(hex: 0xC97474), Color(hex: 0x9A9A9A)
    ]
}

private func niceYMax(_ values: [Double]) -> Double {
    let maxValue = max(1, values.max() ?? 1)
    if maxValue <= 5 { return 5 }
    return ceil(maxValue / 5) * 5
}

private func compactAxisLabel(_ raw: String) -> String {
    let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if text.isEmpty { return "" }
    if text.contains(" ") {
        let tail = text.split(separator: " ").last.map(String.init) ?? text
        if tail.contains(":") { return tail }
        return tail.count > 5 ? String(tail.suffix(5)) : tail
    }
    if text.contains("T") {
        let parts = text.split(separator: "T")
        if parts.count > 1 { return String(parts[1].prefix(5)) }
    }
    if text.contains(":") { return String(text.prefix(5)) }
    if text.count > 10 { return String(text.prefix(10)) }
    return text
}

private func axisLabelIndices(count: Int, maxLabels: Int) -> [Int] {
    guard count > 0 else { return [] }
    if count <= maxLabels { return Array(0..<count) }
    let step = Double(count - 1) / Double(maxLabels - 1)
    let indices = (0..<maxLabels).map { index in
        min(count - 1, Int((Double(index) * step).rounded()))
    }
    return indices.reduce(into: [Int]()) { result, value in
        if result.last != value { result.append(value) }
    }
}

struct OpsLinePoint: Identifiable {
    let id = UUID()
    let label: String
    let total: Double
    let failed: Double
    var shortLabel: String { compactAxisLabel(label) }
}

/// 折线图:对应 Web OpsLineChart(总量 / 失败量),带可拖动选点与 tooltip。
struct OpsLineChartView: View {
    @Environment(AppEnvironment.self) private var env
    let points: [OpsLinePoint]
    var height: CGFloat = 230
    var totalName: String = "总调用"
    var failedName: String = "失败"

    @State private var selectedIndex: Int?

    var body: some View {
        let palette = env.theme.palette
        let labels = [totalName, failedName]
        VStack(alignment: .leading, spacing: 8) {
            if points.isEmpty {
                EmptyStateView(icon: "chart.xyaxis.line", title: "暂无数据")
            } else {
                GeometryReader { geo in
                    let size = geo.size
                    let left: CGFloat = 34
                    let right: CGFloat = 10
                    let top: CGFloat = 10
                    let bottom: CGFloat = 22
                    let plotW = max(1, size.width - left - right)
                    let plotH = max(1, size.height - top - bottom)
                    let yMax = niceYMax(points.flatMap { [$0.total, $0.failed] })
                    let xPositions: [CGFloat] = points.indices.map { index in
                        if points.count == 1 { return left + plotW / 2 }
                        return left + plotW * CGFloat(index) / CGFloat(points.count - 1)
                    }
                    let yFor: (Double) -> CGFloat = { value in
                        top + plotH * CGFloat(1 - min(1, max(0, value / yMax)))
                    }
                    let labelIndices = axisLabelIndices(count: points.count, maxLabels: 6)

                    ZStack(alignment: .topLeading) {
                        Canvas { context, _ in
                            // 网格与 y 轴刻度
                            for tick in 0...4 {
                                let value = yMax * Double(tick) / 4
                                let y = top + plotH * CGFloat(1 - Double(tick) / 4)
                                var line = Path()
                                line.move(to: CGPoint(x: left, y: y))
                                line.addLine(to: CGPoint(x: size.width - right, y: y))
                                context.stroke(line, with: .color(OpsColors.grid), style: StrokeStyle(lineWidth: 1, dash: [3, 3]))
                                let text = context.resolve(
                                    Text(axisTickText(value))
                                        .font(.system(size: 9))
                                        .foregroundStyle(palette.textTertiary)
                                )
                                context.draw(text, at: CGPoint(x: left - 5, y: y), anchor: .trailing)
                            }

                            // 选中竖线
                            if let selectedIndex, points.indices.contains(selectedIndex) {
                                let x = xPositions[selectedIndex]
                                var guide = Path()
                                guide.move(to: CGPoint(x: x, y: top))
                                guide.addLine(to: CGPoint(x: x, y: top + plotH))
                                context.stroke(guide, with: .color(palette.textTertiary.opacity(0.45)), style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
                                let totalY = yFor(points[selectedIndex].total)
                                let failedY = yFor(points[selectedIndex].failed)
                                for (y, color) in [(totalY, OpsColors.total), (failedY, OpsColors.failed)] {
                                    let rect = CGRect(x: x - 3.5, y: y - 3.5, width: 7, height: 7)
                                    context.fill(Path(ellipseIn: rect), with: .color(color))
                                    context.stroke(Path(ellipseIn: rect), with: .color(palette.card), lineWidth: 1.5)
                                }
                            }

                            // 两条折线
                            drawLine(context: &context, points: points.map(\.total), xPositions: xPositions, yFor: yFor, color: OpsColors.total)
                            drawLine(context: &context, points: points.map(\.failed), xPositions: xPositions, yFor: yFor, color: OpsColors.failed)

                            // x 轴标签
                            for index in labelIndices where points.indices.contains(index) {
                                let text = context.resolve(
                                    Text(points[index].shortLabel)
                                        .font(.system(size: 9))
                                        .foregroundStyle(palette.textTertiary)
                                )
                                context.draw(text, at: CGPoint(x: xPositions[index], y: size.height - 8), anchor: .bottom)
                            }
                        }
                        .contentShape(Rectangle())
                        .gesture(
                            DragGesture(minimumDistance: 0)
                                .onChanged { value in
                                    let ratio = max(0, min(1, (value.location.x - left) / plotW))
                                    if points.count == 1 {
                                        selectedIndex = 0
                                    } else {
                                        selectedIndex = min(points.count - 1, max(0, Int((ratio * CGFloat(points.count - 1)).rounded())))
                                    }
                                }
                                .onEnded { _ in }
                        )

                        if let selectedIndex, points.indices.contains(selectedIndex) {
                            let point = points[selectedIndex]
                            VStack(alignment: .leading, spacing: 2) {
                                Text(point.label)
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                Text("\(totalName): \(OpsFormat.number(point.total))")
                                    .font(.caption2)
                                    .foregroundStyle(OpsColors.total)
                                Text("\(failedName): \(OpsFormat.number(point.failed))")
                                    .font(.caption2)
                                    .foregroundStyle(OpsColors.failed)
                            }
                            .padding(7)
                            .background(palette.card.opacity(0.96), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .offset(x: min(max(left, xPositions[selectedIndex] - 40), max(left, size.width - 150)), y: 2)
                        }
                    }
                }
                .frame(height: height)

                HStack(spacing: 14) {
                    ForEach(labels.indices, id: \.self) { index in
                        HStack(spacing: 5) {
                            Circle()
                                .fill(index == 0 ? OpsColors.total : OpsColors.failed)
                                .frame(width: 7, height: 7)
                            Text(labels[index])
                                .font(.caption2)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                }
            }
        }
    }

    private func drawLine(context: inout GraphicsContext, points: [Double], xPositions: [CGFloat], yFor: (Double) -> CGFloat, color: Color) {
        guard points.count > 1 else {
            if let value = points.first, let x = xPositions.first {
                context.fill(Path(ellipseIn: CGRect(x: x - 3, y: yFor(value) - 3, width: 6, height: 6)), with: .color(color))
            }
            return
        }
        var path = Path()
        for index in points.indices {
            let point = CGPoint(x: xPositions[index], y: yFor(points[index]))
            if index == 0 { path.move(to: point) } else { path.addLine(to: point) }
        }
        context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
    }

    private func axisTickText(_ value: Double) -> String {
        if value >= 10_000 { return String(format: "%.0fk", value / 1000) }
        if value.rounded() == value { return String(Int(value)) }
        return String(format: "%.1f", value)
    }
}

struct OpsPieSlice: Identifiable {
    let id = UUID()
    let label: String
    let value: Double
}

/// 饼图:对应 Web 分布饼图,百分比与图例排列在图表下方。
struct OpsPieChartView: View {
    @Environment(AppEnvironment.self) private var env
    let slices: [OpsPieSlice]
    var height: CGFloat = 170

    var body: some View {
        let palette = env.theme.palette
        let total = slices.reduce(0) { $0 + max(0, $1.value) }
        if slices.isEmpty || total <= 0 {
            EmptyStateView(icon: "chart.pie", title: "暂无调用记录")
        } else {
            VStack(spacing: 10) {
                Canvas { context, size in
                    let side = min(size.width, size.height)
                    let center = CGPoint(x: size.width / 2, y: size.height / 2)
                    let radius = side / 2 - 4
                    var start = -Double.pi / 2
                    for (index, slice) in slices.enumerated() {
                        let fraction = max(0, slice.value) / total
                        guard fraction > 0 else { continue }
                        let end = start + fraction * Double.pi * 2
                        var path = Path()
                        path.move(to: center)
                        path.addArc(center: center, radius: radius, startAngle: .radians(start), endAngle: .radians(end), clockwise: false)
                        path.closeSubpath()
                        let color = OpsColors.pie[index % OpsColors.pie.count]
                        context.fill(path, with: .color(color))
                        context.stroke(path, with: .color(palette.card), lineWidth: 1.5)
                        if fraction >= 0.09 {
                            let mid = (start + end) / 2
                            let point = CGPoint(x: center.x + cos(mid) * radius * 0.62, y: center.y + sin(mid) * radius * 0.62)
                            let text = context.resolve(
                                Text("\(Int((fraction * 100).rounded()))%")
                                    .font(.system(size: 9, weight: .semibold))
                                    .foregroundStyle(Color.white)
                            )
                            context.draw(text, at: point, anchor: .center)
                        }
                        start = end
                    }
                }
                .frame(height: height)

                VStack(alignment: .leading, spacing: 5) {
                    ForEach(Array(slices.enumerated()), id: \.element.id) { index, slice in
                        HStack(spacing: 6) {
                            Circle()
                                .fill(OpsColors.pie[index % OpsColors.pie.count])
                                .frame(width: 7, height: 7)
                            Text(slice.label)
                                .font(.caption2)
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                            Spacer(minLength: 6)
                            Text("\(OpsFormat.number(slice.value)) · \(String(format: "%.1f%%", slice.value / total * 100))")
                                .font(.caption2.monospacedDigit())
                                .foregroundStyle(palette.textTertiary)
                        }
                    }
                }
            }
        }
    }
}

struct OpsHourBar: Identifiable {
    let id = UUID()
    let hour: Int
    let total: Double
    let failed: Double
}

/// 访问统计 24 小时柱状图:总量 + 失败叠加;点击/拖动柱子回调小时数。
struct OpsTrafficBarChart: View {
    @Environment(AppEnvironment.self) private var env
    let bars: [OpsHourBar]
    let onSelectHour: (Int) -> Void

    @State private var selectedHour: Int?

    private let colorFailed = OpsColors.failed

    var body: some View {
        let palette = env.theme.palette
        if bars.isEmpty {
            EmptyStateView(icon: "chart.bar", title: "暂无访问数据")
        } else {
            let maxValue = max(1, bars.map(\.total).max() ?? 1)
            let yMax = maxValue <= 5 ? 5 : ceil(maxValue / 5) * 5
            GeometryReader { geo in
                let size = geo.size
                let left: CGFloat = 34
                let right: CGFloat = 8
                let top: CGFloat = 10
                let bottom: CGFloat = 20
                let plotW = max(1, size.width - left - right)
                let plotH = max(1, size.height - top - bottom)
                let step = plotW / 24
                let barWidth = max(3, step * 0.55)
                let selected = selectedHour ?? self.selectedHour

                ZStack(alignment: .topLeading) {
                    Canvas { context, _ in
                        for tick in 0...4 {
                            let y = top + plotH * CGFloat(1 - Double(tick) / 4)
                            var line = Path()
                            line.move(to: CGPoint(x: left, y: y))
                            line.addLine(to: CGPoint(x: size.width - right, y: y))
                            context.stroke(line, with: .color(OpsColors.grid), style: StrokeStyle(lineWidth: 1, dash: [3, 3]))
                            let value = yMax * Double(tick) / 4
                            let text = context.resolve(
                                Text(Int(value).description)
                                    .font(.system(size: 9))
                                    .foregroundStyle(palette.textTertiary)
                            )
                            context.draw(text, at: CGPoint(x: left - 5, y: y), anchor: .trailing)
                        }

                        for bar in bars where (0..<24).contains(bar.hour) {
                            let x = left + CGFloat(bar.hour) * step + (step - barWidth) / 2
                            let totalHeight = plotH * CGFloat(min(1, max(0, bar.total / yMax)))
                            let failedHeight = plotH * CGFloat(min(1, max(0, bar.failed / yMax)))
                            if selected == bar.hour {
                                let highlight = CGRect(x: left + CGFloat(bar.hour) * step, y: top, width: step, height: plotH)
                                context.fill(Path(highlight), with: .color(palette.brand.opacity(0.08)))
                            }
                            let totalRect = CGRect(x: x, y: top + plotH - totalHeight, width: barWidth, height: totalHeight)
                            context.fill(Path(roundedRect: totalRect, cornerRadius: 2), with: .color(OpsColors.total))
                            if bar.failed > 0 {
                                let failedRect = CGRect(x: x, y: top + plotH - failedHeight, width: barWidth, height: failedHeight)
                                context.fill(Path(roundedRect: failedRect, cornerRadius: 2), with: .color(colorFailed))
                            }
                        }

                        for hour in stride(from: 0, through: 21, by: 3) {
                            let x = left + (CGFloat(hour) + 0.5) * step
                            let text = context.resolve(
                                Text("\(hour)h")
                                    .font(.system(size: 9))
                                    .foregroundStyle(palette.textTertiary)
                            )
                            context.draw(text, at: CGPoint(x: x, y: size.height - 6), anchor: .bottom)
                        }
                    }
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                let raw = Int((value.location.x - left) / step)
                                selectedHour = min(23, max(0, raw))
                            }
                            .onEnded { value in
                                let raw = Int((value.location.x - left) / step)
                                let hour = min(23, max(0, raw))
                                selectedHour = hour
                                onSelectHour(hour)
                            }
                    )

                    if let selected, let bar = bars.first(where: { $0.hour == selected }) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(String(format: "%02d:00", bar.hour))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Text("总计: \(OpsFormat.number(bar.total))")
                                .font(.caption2)
                                .foregroundStyle(OpsColors.total)
                            Text("失败: \(OpsFormat.number(bar.failed))")
                                .font(.caption2)
                                .foregroundStyle(OpsColors.failed)
                        }
                        .padding(7)
                        .background(palette.card.opacity(0.96), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        .offset(x: min(max(left, left + (CGFloat(bar.hour) + 1) * step - 40), max(left, size.width - 140)), y: 2)
                    }
                }
            }
            .frame(height: 210)

            HStack(spacing: 14) {
                legend(color: OpsColors.total, text: "访问总量")
                legend(color: OpsColors.failed, text: "失败")
            }
        }
    }

    private func legend(color: Color, text: String) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(text).font(.caption2).foregroundStyle(env.theme.palette.textSecondary)
        }
    }
}

extension OpsAPI {
    /// 趋势与分布使用同一份筛选快照。单个统计源暂不可用时，其余卡片仍可显示。
    func trend(_ module: String, query: [String: String]) async throws -> (timeline: [OpsJSON], distribution: [OpsJSON]) {
        async let points = statistic("/ops/\(module)/timeline", query: query)
        async let counts = statistic("/ops/\(module)/type-distribution", query: ["range": query["range"] ?? ""])
        let (timeline, distribution) = try await (points, counts)
        return (timeline?.array ?? [], distribution?.array ?? [])
    }

    func statistic(_ path: String, query: [String: String] = [:]) async throws -> OpsJSON? {
        do {
            return try await get(path, query: query)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            return nil
        }
    }
}
