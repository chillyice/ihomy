import SwiftUI

// MARK: - 趋势图(柱状 / 折线 / 最小-最大带 / 入睡散点,对应 Web HealthTrendChart.vue)

struct HealthTrendChartView: View {
    @Environment(AppEnvironment.self) private var env
    var values: [Double?] = []
    var labels: [String] = []
    var points: [HealthChartBandPoint] = []
    var nights: [HealthSleepItem] = []
    var mode: String = "line"
    var pickedIndex: Int = -1
    var formatValue: ((Double?, Int) -> String)?
    var formatNight: ((HealthSleepItem) -> String)?
    var average: Double?
    var label: String = ""
    var onPick: ((Int) -> Void)?

    @State private var probeIndex: Int?

    private var count: Int {
        mode == "scatter" ? nights.count : values.count
    }

    private var axisTop: Double {
        if mode == "scatter" { return HealthChartGeometry.bedMax }
        var pool = values.compactMap { $0 }
        for p in points {
            if let maxValue = p.max { pool.append(maxValue) }
        }
        return HealthChartGeometry.axisMax(pool, floor: 1)
    }

    private var readout: String {
        guard let i = probeIndex, i >= 0, i < count else { return "" }
        let title = i < labels.count ? labels[i] : ""
        var text = ""
        if mode == "scatter" {
            if i < nights.count, let formatNight {
                text = formatNight(nights[i])
            } else if i < nights.count {
                text = HealthCatalog.sleepText(nights[i].totalMin)
            }
        } else if i < values.count {
            if let formatValue {
                text = formatValue(values[i], i)
            } else if let band = points.indices.contains(i) ? points[i] : nil,
                      let low = band.min, let high = band.max, low != high {
                text = "\(low) – \(high)"
            } else if let value = values[i] {
                text = String(format: "%.1f", value)
            } else {
                text = "—"
            }
        }
        return title.isEmpty ? text : "\(title) · \(text)"
    }

    var body: some View {
        let palette = env.theme.palette
        let chartColor: Color = palette.isWarm
            ? (palette.isWarmDusk ? Color(hex: 0x8FC7B4) : Color(hex: 0x4A7A6A))
            : palette.brand
        let bandColor: Color = palette.isWarm
            ? (palette.isWarmDusk ? Color(hex: 0x8FC7B4) : Color(hex: 0x4A7A6A))
            : palette.brand

        VStack(alignment: .leading, spacing: 2) {
            Text(readout.isEmpty ? " " : readout)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            GeometryReader { geo in
                let scale = geo.size.width / HealthChartGeometry.w
                Canvas { context, _ in
                    draw(context: &context, palette: palette, chartColor: chartColor, bandColor: bandColor)
                }
                .frame(width: HealthChartGeometry.w, height: HealthChartGeometry.h)
                .scaleEffect(scale, anchor: .topLeading)
                .frame(width: geo.size.width, height: HealthChartGeometry.h * scale, alignment: .topLeading)
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            guard count > 0, geo.size.width > 0 else { return }
                            let viewX = Double(value.location.x / geo.size.width) * HealthChartGeometry.w
                            let idx = HealthChartGeometry.indexAtX(viewX, count, mode: mode == "bar" ? "bar" : "line")
                            if idx >= 0 { probeIndex = idx }
                        }
                        .onEnded { value in
                            if mode == "bar" {
                                guard count > 0, geo.size.width > 0 else { return }
                                let viewX = Double(value.location.x / geo.size.width) * HealthChartGeometry.w
                                let idx = HealthChartGeometry.indexAtX(viewX, count, mode: "bar")
                                if idx >= 0 { onPick?(idx) }
                            }
                            probeIndex = nil
                        }
                )
                .accessibilityLabel(Text(label))
            }
            .aspectRatio(HealthChartGeometry.w / HealthChartGeometry.h, contentMode: .fit)
        }
    }

    private func draw(context: inout GraphicsContext, palette: ThemePalette, chartColor: Color, bandColor: Color) {
        let geo = HealthChartGeometry.self
        let top = axisTop
        let n = count

        // 网格与纵轴刻度
        let grid: [HealthChartGridLine]
        if mode == "scatter" {
            grid = geo.bedtimeTicks().map { HealthChartGridLine(y: geo.yAt($0.v, geo.bedMax), label: $0.label) }
        } else {
            grid = geo.gridLines(top)
        }
        for g in grid {
            var p = Path()
            p.move(to: CGPoint(x: geo.padL, y: g.y))
            p.addLine(to: CGPoint(x: geo.w - geo.padR, y: g.y))
            context.stroke(p, with: .color(palette.border), style: StrokeStyle(lineWidth: 0.6, dash: [3, 3]))
            context.draw(
                Text(g.label).font(.system(size: 8)).foregroundStyle(palette.textSecondary),
                at: CGPoint(x: geo.padL - 5, y: g.y + 3),
                anchor: .trailing
            )
        }

        // 最小-最大带
        if mode != "scatter", !points.isEmpty {
            for run in geo.bandRuns(points, maxValue: top) {
                guard run.count > 2 else { continue }
                var p = Path()
                p.move(to: run[0])
                for point in run.dropFirst() { p.addLine(to: point) }
                p.closeSubpath()
                context.fill(p, with: .color(bandColor.opacity(0.16)))
            }
        }

        // 日均线
        if mode != "scatter", let average, average.isFinite {
            let y = geo.yAt(average, top)
            var p = Path()
            p.move(to: CGPoint(x: geo.padL, y: y))
            p.addLine(to: CGPoint(x: geo.w - geo.padR, y: y))
            context.stroke(p, with: .color(palette.textSecondary.opacity(0.7)), style: StrokeStyle(lineWidth: 0.7, dash: [4, 3]))
            context.draw(
                Text("平均").font(.system(size: 8)).foregroundStyle(palette.textSecondary),
                at: CGPoint(x: geo.w - geo.padR, y: y - 3),
                anchor: .bottomTrailing
            )
        }

        // 柱状
        if mode == "bar" {
            for bar in geo.bars(values, maxValue: top) {
                let rect = CGRect(x: bar.x, y: bar.y, width: bar.w, height: bar.h)
                let path = Path(roundedRect: rect, cornerRadius: min(6, bar.w / 2))
                let active = bar.i == pickedIndex || bar.i == probeIndex
                context.fill(path, with: .color(chartColor.opacity(active ? 0.95 : 0.55)))
            }
        } else if mode == "line" {
            for run in geo.lineRuns(values, maxValue: top) {
                var p = Path()
                p.move(to: run[0])
                for point in run.dropFirst() { p.addLine(to: point) }
                context.stroke(p, with: .color(chartColor), style: StrokeStyle(lineWidth: 1.6, lineCap: .round, lineJoin: .round))
            }
            for dot in geo.dots(values, maxValue: top) {
                let r = 2.2
                context.fill(Path(ellipseIn: CGRect(x: dot.x - r, y: dot.y - r, width: r * 2, height: r * 2)), with: .color(chartColor))
            }
        } else if mode == "scatter" {
            for dot in geo.bedtimeDots(nights) {
                let r: Double = dot.i == probeIndex ? 4 : 3
                context.fill(
                    Path(ellipseIn: CGRect(x: dot.x - r, y: dot.y - r, width: r * 2, height: r * 2)),
                    with: .color(chartColor.opacity(dot.i == probeIndex ? 1 : 0.8))
                )
            }
        }

        // 读数指示线
        if let probeIndex, probeIndex >= 0, probeIndex < n {
            let x = mode == "bar" ? geo.slotCenterX(probeIndex, n) : geo.xAt(probeIndex, n)
            var p = Path()
            p.move(to: CGPoint(x: x, y: geo.padT))
            p.addLine(to: CGPoint(x: x, y: geo.h - geo.padB))
            context.stroke(p, with: .color(palette.textSecondary.opacity(0.6)), style: StrokeStyle(lineWidth: 0.7))
            if mode == "line", probeIndex < values.count, let value = values[probeIndex], value.isFinite {
                let y = geo.yAt(value, top)
                let r = 3.4
                let rect = CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)
                context.fill(Path(ellipseIn: rect), with: .color(palette.card))
                context.stroke(Path(ellipseIn: rect), with: .color(chartColor), lineWidth: 1.6)
            }
        }

        // 横轴标签
        for tick in geo.xTicks(labels, count: 7) {
            context.draw(
                Text(tick.label).font(.system(size: 8)).foregroundStyle(palette.textSecondary),
                at: CGPoint(x: tick.x, y: geo.h - 8),
                anchor: .center
            )
        }
    }
}

// MARK: - 某一晚睡眠节奏轴(对应 Web HealthSleepNight.vue)

struct HealthSleepNightView: View {
    @Environment(AppEnvironment.self) private var env
    let stages: [HealthSleepStage]
    let startTime: String?
    let endTime: String?
    var label: String = ""

    @State private var probeMs: Double?

    private var axis: HealthSleepAxis? {
        HealthChartGeometry.sleepAxis(startTime: startTime, endTime: endTime, stages: stages)
    }

    private var bars: [HealthSleepLaneBar] {
        HealthChartGeometry.sleepLaneBars(stages: stages, axis: axis)
    }

    private var probeBar: HealthSleepLaneBar? {
        guard let probeMs else { return nil }
        return bars.first(where: { probeMs >= $0.from && probeMs <= $0.to })
    }

    private func clockOf(_ seconds: Double) -> String {
        let date = Date(timeIntervalSince1970: seconds)
        let c = Calendar.current.dateComponents([.hour, .minute], from: date)
        return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0)
    }

    private var readout: String {
        guard let probeMs, axis != nil else { return "" }
        let time = clockOf(probeMs)
        guard let bar = probeBar else { return "\(time) · 这一时刻没有数据" }
        return "\(time) · \(HealthCatalog.stageName(bar.code))（\(clockOf(bar.from))–\(clockOf(bar.to))，\(HealthCatalog.sleepText(bar.minutes))）"
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 2) {
            Text(readout.isEmpty ? " " : readout)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.75)
            GeometryReader { geo in
                let scale = geo.size.width / HealthChartGeometry.laneW
                Canvas { context, _ in
                    draw(context: &context, palette: palette)
                }
                .frame(width: HealthChartGeometry.laneW, height: HealthChartGeometry.laneH)
                .scaleEffect(scale, anchor: .topLeading)
                .frame(width: geo.size.width, height: HealthChartGeometry.laneH * scale, alignment: .topLeading)
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            guard geo.size.width > 0, let axis else { return }
                            let viewX = Double(value.location.x / geo.size.width) * HealthChartGeometry.laneW
                            if let seconds = HealthChartGeometry.timeAtX(viewX, axis: axis) {
                                probeMs = seconds
                            }
                        }
                        .onEnded { _ in probeMs = nil }
                )
                .accessibilityLabel(Text(label))
            }
            .aspectRatio(HealthChartGeometry.laneW / HealthChartGeometry.laneH, contentMode: .fit)
        }
    }

    private func draw(context: inout GraphicsContext, palette: ThemePalette) {
        let geo = HealthChartGeometry.self
        let axis = self.axis
        let ticks = geo.sleepAxisTicks(axis)
        let bottomY = geo.lanePadT + 4 * geo.laneRowH + 3 * geo.laneRowGap

        for tick in ticks {
            var p = Path()
            p.move(to: CGPoint(x: tick.x, y: geo.lanePadT))
            p.addLine(to: CGPoint(x: tick.x, y: bottomY))
            context.stroke(p, with: .color(palette.border), style: StrokeStyle(lineWidth: 0.6, dash: [3, 3]))
            context.draw(
                Text(tick.label).font(.system(size: 8)).foregroundStyle(palette.textSecondary),
                at: CGPoint(x: tick.x, y: geo.laneH - 8),
                anchor: .center
            )
        }

        for (row, code) in geo.laneRows.enumerated() {
            let y = geo.lanePadT + Double(row) * (geo.laneRowH + geo.laneRowGap)
            let color = HealthCatalog.stageColor(code, palette: palette)
            context.draw(
                Text(HealthCatalog.stageName(code))
                    .font(.system(size: 8))
                    .foregroundStyle(color),
                at: CGPoint(x: geo.lanePadL - 6, y: y + geo.laneRowH / 2 + 3),
                anchor: .trailing
            )
        }

        for bar in bars {
            let rect = CGRect(x: bar.x, y: bar.y, width: bar.w, height: bar.h)
            context.fill(
                Path(roundedRect: rect, cornerRadius: 2),
                with: .color(HealthCatalog.stageColor(bar.code, palette: palette).opacity(bar.id == probeBar?.id ? 1 : 0.85))
            )
        }

        if let probeMs, let axis, axis.span > 0 {
            let ratio = max(0, min(1, (probeMs - axis.from) / axis.span))
            let x = geo.lanePadL + geo.laneInnerW * ratio
            var p = Path()
            p.move(to: CGPoint(x: x, y: geo.lanePadT))
            p.addLine(to: CGPoint(x: x, y: bottomY))
            context.stroke(p, with: .color(palette.textSecondary.opacity(0.65)), style: StrokeStyle(lineWidth: 0.7))
            let y = probeBar.map { $0.y + $0.h / 2 } ?? (geo.lanePadT + 2 * (geo.laneRowH + geo.laneRowGap) + geo.laneRowH / 2)
            let r = 2.6
            let rect = CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)
            context.fill(Path(ellipseIn: rect), with: .color(palette.card))
            context.stroke(Path(ellipseIn: rect), with: .color(palette.textSecondary), lineWidth: 1.2)
        }
    }
}

// MARK: - 异常提醒卡(对应 Web HealthAlertCard.vue)

struct HealthAlertCardView: View {
    @Environment(AppEnvironment.self) private var env
    let card: HealthReportCard

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            if card.hasData != true {
                Text("近 14 天体征数据不足，暂时无法判断")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.vertical, 8)
            } else if card.ok == true {
                HStack(spacing: 8) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(palette.green)
                    Text("近 14 天各项指标都在参考区间内")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.vertical, 8)
            } else {
                let items = (card.items ?? []).filter { $0.metric != nil || $0.level != nil }
                if items.isEmpty {
                    Text("近 14 天各项指标都在参考区间内")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                } else {
                    ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                        alertRow(item, palette: palette)
                        if index < items.count - 1 {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func alertRow(_ item: HealthReportItem, palette: ThemePalette) -> some View {
        let isWarn = (item.level ?? "").uppercased() == "WARN" || (item.level ?? "").uppercased() == "WARNING"
        let tint = isWarn ? palette.warning : palette.danger
        let metric = item.metric ?? ""
        let unit = item.unit ?? HealthCatalog.metricUnit(metric)
        let valueText = HealthCatalog.withUnit(metric, HealthCatalog.formatMetric(metric, item.value))
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Text(HealthCatalog.metricName(metric))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                TagChip(text: isWarn ? "注意" : "偏离", tint: tint, wash: tint.opacity(0.12))
                Spacer(minLength: 6)
                Text(valueText)
                    .font(.system(size: 13, weight: .semibold).monospacedDigit())
                    .foregroundStyle(palette.text)
            }
            Text(reasonText(item, unit: unit))
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 4)
    }

    private func reasonText(_ item: HealthReportItem, unit: String) -> String {
        if (item.reason ?? "").uppercased() == "BASELINE" {
            let base = HealthCatalog.formatMetric(item.metric, item.baseline)
            return "个人基线 \(base)\(unit.isEmpty ? "" : " \(unit)")，偏离超过 2σ"
        }
        let low = HealthCatalog.formatMetric(item.metric, item.refLow)
        let high = HealthCatalog.formatMetric(item.metric, item.refHigh)
        return "参考区间 \(low)–\(high)\(unit.isEmpty ? "" : " \(unit)")"
    }
}
