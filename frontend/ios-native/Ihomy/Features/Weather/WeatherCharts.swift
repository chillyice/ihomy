import SwiftUI

// MARK: - 逐小时温度折线图(对应 Web Weather.vue 内联 SVG)

struct WeatherHourlyChartView: View {
    @Environment(AppEnvironment.self) private var env
    let points: [WeatherHour]
    let is72h: Bool

    @State private var hoverIndex: Int?

    private let chartH: CGFloat = 230
    private let padTop: CGFloat = 34
    private let padBottom: CGFloat = 40
    private let padLeft: CGFloat = 14
    private let padRight: CGFloat = 14

    private var temps: [Double] { points.map { Double($0.temp ?? 0) } }
    private var tMin: Double { (temps.min() ?? 0) - 1 }
    private var tMax: Double { (temps.max() ?? 0) + 1 }

    var body: some View {
        let palette = env.theme.palette
        GeometryReader { geo in
            let boxW = max(geo.size.width, 1)
            let width: CGFloat = is72h ? max(boxW, CGFloat(points.count) * 46 + padLeft + padRight) : max(boxW, 320)
            ScrollView(.horizontal, showsIndicators: is72h) {
                ZStack(alignment: .topLeading) {
                    Canvas { context, size in
                        draw(context: &context, size: size)
                    }
                    .frame(width: width, height: chartH)
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                guard points.count > 1 else { return }
                                let step = (width - padLeft - padRight) / CGFloat(points.count - 1)
                                let idx = Int(((value.location.x - padLeft) / max(step, 1)).rounded())
                                hoverIndex = max(0, min(points.count - 1, idx))
                            }
                            .onEnded { _ in
                                hoverIndex = nil
                            }
                    )
                    if let hoverIndex, points.indices.contains(hoverIndex) {
                        tooltip(index: hoverIndex, width: width, palette: palette)
                    }
                }
            }
            .frame(width: boxW, height: chartH)
        }
        .frame(height: chartH)
    }

    private func xOf(_ i: Int, width: CGFloat) -> CGFloat {
        guard points.count > 1 else { return width / 2 }
        return padLeft + CGFloat(i) / CGFloat(points.count - 1) * (width - padLeft - padRight)
    }

    private func yOf(_ t: Double) -> CGFloat {
        padBottom + CGFloat(1 - (t - tMin) / (tMax - tMin == 0 ? 1 : tMax - tMin)) * (chartH - padBottom - padTop)
    }

    private func draw(context: inout GraphicsContext, size: CGSize) {
        guard !points.isEmpty else { return }
        let palette = env.theme.palette
        let width = size.width
        let pts: [(x: CGFloat, y: CGFloat, t: Double)] = points.enumerated().map { i, h in
            let t = Double(h.temp ?? 0)
            return (xOf(i, width: width), yOf(t), t)
        }
        if pts.count >= 2 {
            let line = smoothPath(pts)
            // 面积:顶部暖色微透、底部淡出
            var area = line
            area.addLine(to: CGPoint(x: pts[pts.count - 1].x, y: chartH - padBottom))
            area.addLine(to: CGPoint(x: pts[0].x, y: chartH - padBottom))
            area.closeSubpath()
            context.fill(area, with: .linearGradient(
                Gradient(colors: [
                    WeatherColors.tempColor(tMax - 1).opacity(0.16),
                    WeatherColors.tempColor(tMin + 1).opacity(0.03),
                ]),
                startPoint: CGPoint(x: 0, y: padTop),
                endPoint: CGPoint(x: 0, y: chartH - padBottom)
            ))
            context.stroke(line, with: .linearGradient(
                Gradient(colors: [
                    WeatherColors.tempColor(tMax - 1),
                    WeatherColors.tempColor((tMin + tMax) / 2),
                    WeatherColors.tempColor(tMin + 1),
                ]),
                startPoint: CGPoint(x: 0, y: padTop),
                endPoint: CGPoint(x: 0, y: chartH - padBottom)
            ), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
        }
        // 72h 按天分隔线
        if is72h {
            for i in 1..<max(points.count, 1) {
                let day = String((points[i].fxTime).prefix(10))
                let prev = String((points[i - 1].fxTime).prefix(10))
                if day != prev {
                    let x = xOf(i, width: width)
                    var p = Path()
                    p.move(to: CGPoint(x: x, y: padTop - 8))
                    p.addLine(to: CGPoint(x: x, y: chartH - padBottom))
                    context.stroke(p, with: .color(palette.border), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    context.draw(
                        Text(WeatherFormat.md(points[i].fxTime)).font(.system(size: 10)).foregroundStyle(palette.textSecondary),
                        at: CGPoint(x: x + 5, y: padTop - 14), anchor: .leading
                    )
                }
            }
        }
        // 最高/最低标注
        if let maxIdx = pts.indices.max(by: { pts[$0].t < pts[$1].t }) {
            let p = pts[maxIdx]
            context.draw(
                Text("\(Int(p.t.rounded()))°").font(.system(size: 11, weight: .semibold)).foregroundStyle(WeatherColors.hiColor),
                at: CGPoint(x: p.x, y: p.y - 10), anchor: .center
            )
        }
        if let minIdx = pts.indices.min(by: { pts[$0].t < pts[$1].t }),
           minIdx != pts.indices.max(by: { pts[$0].t < pts[$1].t }) {
            let p = pts[minIdx]
            context.draw(
                Text("\(Int(p.t.rounded()))°").font(.system(size: 11, weight: .semibold)).foregroundStyle(WeatherColors.loColor),
                at: CGPoint(x: p.x, y: p.y + 16), anchor: .center
            )
        }
        // 72H 每个采样点相隔两小时，逐点标时。
        for i in stride(from: 0, to: points.count, by: is72h ? 1 : 3) {
            let x = xOf(i, width: width)
            context.draw(
                Text(WeatherFormat.hour(points[i].fxTime)).font(.system(size: 10)).foregroundStyle(palette.textTertiary),
                at: CGPoint(x: x, y: chartH - 10), anchor: .center
            )
        }
        // 悬浮竖线与圆点
        if let hoverIndex, pts.indices.contains(hoverIndex) {
            let p = pts[hoverIndex]
            var line = Path()
            line.move(to: CGPoint(x: p.x, y: 32))
            line.addLine(to: CGPoint(x: p.x, y: chartH - 36))
            context.stroke(line, with: .color(palette.brand.opacity(0.5)), lineWidth: 1)
            let dot = Path(ellipseIn: CGRect(x: p.x - 5, y: p.y - 5, width: 10, height: 10))
            context.fill(dot, with: .color(palette.card))
            context.stroke(dot, with: .color(palette.brand), lineWidth: 2.5)
        }
    }

    private func tooltip(index: Int, width: CGFloat, palette: ThemePalette) -> some View {
        let h = points[index]
        let t = Double(h.temp ?? 0)
        let x = xOf(index, width: width)
        let y = yOf(t)
        let clampedX = min(max(x / width, 0.08), 0.92)
        return VStack(alignment: .leading, spacing: 2) {
            Text(WeatherFormat.hour(h.fxTime))
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            HStack(spacing: 4) {
                WeatherGlyph(code: h.icon, size: 13).foregroundStyle(palette.text)
                Text("\(h.temp ?? 0)° \(h.text ?? "")")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
            }
            if let pop = h.pop, pop > 0 {
                Text("💧 \(pop)%").font(.system(size: 11)).foregroundStyle(palette.textSecondary)
            }
            Text("\(h.windDir ?? "") \(h.windScale ?? "")级")
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        .position(x: clampedX * width, y: max(46, y - 42))
        .allowsHitTesting(false)
    }

    private func smoothPath(_ pts: [(x: CGFloat, y: CGFloat, t: Double)]) -> Path {
        var path = Path()
        guard let first = pts.first else { return path }
        path.move(to: CGPoint(x: first.x, y: first.y))
        guard pts.count > 1 else { return path }
        let tension: CGFloat = 0.35
        for i in 0..<(pts.count - 1) {
            let p0 = pts[max(i - 1, 0)]
            let p1 = pts[i]
            let p2 = pts[i + 1]
            let p3 = pts[min(i + 2, pts.count - 1)]
            let cp1 = CGPoint(x: p1.x + (p2.x - p0.x) * tension, y: p1.y + (p2.y - p0.y) * tension)
            let cp2 = CGPoint(x: p2.x - (p3.x - p1.x) * tension, y: p2.y - (p3.y - p1.y) * tension)
            path.addCurve(to: CGPoint(x: p2.x, y: p2.y), control1: cp1, control2: cp2)
        }
        return path
    }
}

// MARK: - 24 小时空气质量走势(对应 Web 内联 SVG)

struct WeatherAirChartView: View {
    @Environment(AppEnvironment.self) private var env
    let points: [WeatherAirPoint]

    @State private var hoverIndex: Int?

    private let chartW: CGFloat = 720
    private let chartH: CGFloat = 150
    private let padTop: CGFloat = 20
    private let padBottom: CGFloat = 26
    private let padLeft: CGFloat = 16
    private let padRight: CGFloat = 16

    private var values: [Double] { points.map { Double($0.aqiValue) } }
    private var lo: Double { max(0, (values.min() ?? 0) - 10) }
    private var hi: Double { (values.max() ?? 100) + 10 }
    private var peakLevel: Int { points.map(\.levelValue).max() ?? 1 }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("24 小时空气质量")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Text("AQI \(Int(values.min() ?? 0)) ~ \(Int(values.max() ?? 0))")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
            }
            GeometryReader { geo in
                let scale = geo.size.width / chartW
                ZStack(alignment: .topLeading) {
                    Canvas { context, _ in
                        draw(context: &context)
                    }
                    .frame(width: chartW, height: chartH)
                    .scaleEffect(scale, anchor: .topLeading)
                    .frame(width: geo.size.width, height: chartH * scale, alignment: .topLeading)
                    if let hoverIndex, points.indices.contains(hoverIndex) {
                        tooltip(index: hoverIndex, width: geo.size.width, height: chartH * scale, palette: palette)
                    }
                }
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            guard points.count > 1 else { return }
                            let x = value.location.x / max(scale, 0.01)
                            let idx = Int(((x - padLeft) / (chartW - padLeft - padRight) * CGFloat(points.count - 1)).rounded())
                            hoverIndex = max(0, min(points.count - 1, idx))
                        }
                        .onEnded { _ in hoverIndex = nil }
                )
            }
            .frame(height: chartH * 0.78)
        }
    }

    private func xOf(_ i: Int) -> CGFloat {
        guard points.count > 1 else { return chartW / 2 }
        return padLeft + CGFloat(i) / CGFloat(points.count - 1) * (chartW - padLeft - padRight)
    }

    private func yOf(_ v: Double) -> CGFloat {
        padBottom + CGFloat(1 - (v - lo) / (hi - lo == 0 ? 1 : hi - lo)) * (chartH - padBottom - padTop)
    }

    private func draw(context: inout GraphicsContext) {
        guard points.count >= 2 else { return }
        let palette = env.theme.palette
        let color = WeatherColors.aqiColor(peakLevel)
        var line = Path()
        var pts: [CGPoint] = []
        for (i, p) in points.enumerated() {
            let pt = CGPoint(x: xOf(i), y: yOf(Double(p.aqiValue)))
            pts.append(pt)
            if i == 0 { line.move(to: pt) } else { line.addLine(to: pt) }
        }
        var area = line
        area.addLine(to: CGPoint(x: pts[pts.count - 1].x, y: chartH - padBottom))
        area.addLine(to: CGPoint(x: pts[0].x, y: chartH - padBottom))
        area.closeSubpath()
        context.fill(area, with: .color(color.opacity(0.12)))
        context.stroke(line, with: .color(color), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        for i in stride(from: 0, to: points.count, by: 6) {
            context.draw(
                Text(WeatherFormat.hour(points[i].fxTime)).font(.system(size: 10)).foregroundStyle(palette.textTertiary),
                at: CGPoint(x: xOf(i), y: chartH - 8), anchor: .center
            )
        }
        if let hoverIndex, points.indices.contains(hoverIndex) {
            let p = pts[hoverIndex]
            var vl = Path()
            vl.move(to: CGPoint(x: p.x, y: padTop - 8))
            vl.addLine(to: CGPoint(x: p.x, y: chartH - padBottom))
            context.stroke(vl, with: .color(palette.brand.opacity(0.4)), lineWidth: 1)
            let dot = Path(ellipseIn: CGRect(x: p.x - 4, y: p.y - 4, width: 8, height: 8))
            context.fill(dot, with: .color(WeatherColors.aqiColor(points[hoverIndex].levelValue)))
        }
    }

    private func tooltip(index: Int, width: CGFloat, height: CGFloat, palette: ThemePalette) -> some View {
        let p = points[index]
        let x = min(max(xOf(index) / chartW, 0.08), 0.92) * width
        let y = min(max(yOf(Double(p.aqiValue)) / chartH - 0.06, 0.16), 0.94) * height
        return VStack(alignment: .leading, spacing: 2) {
            Text(WeatherFormat.hour(p.fxTime))
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Text("AQI \(p.aqiValue) · \(p.category ?? "")")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(WeatherColors.aqiColor(p.levelValue))
            if let primary = p.primary, !primary.isEmpty {
                Text("首要污染物: \(primary)")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        .position(x: x, y: max(30, y))
        .allowsHitTesting(false)
    }
}

// MARK: - 今日太阳高度曲线

struct WeatherSunCurveView: View {
    @Environment(AppEnvironment.self) private var env
    let slots: [WeatherSolarSlot]
    let nowSlotPosition: Double

    private let curveW: CGFloat = 720
    private let curveH: CGFloat = 180
    private let lo: Double = -32

    var body: some View {
        let palette = env.theme.palette
        Canvas { context, size in
            let sx = size.width / curveW
            let sy = size.height / curveH
            func px(_ x: CGFloat) -> CGFloat { x * sx }
            func py(_ y: CGFloat) -> CGFloat { y * sy }
            let hi = max(6, slots.compactMap(\.altitude).max() ?? 80)
            func yOf(_ alt: Double) -> CGFloat {
                curveH - CGFloat((alt - lo) / (hi - lo)) * (curveH - 26)
            }
            func xOf(_ i: Int) -> CGFloat {
                let count = max(slots.count - 1, 1)
                return 16 + CGFloat(i) / CGFloat(count) * (curveW - 32)
            }
            // 晨昏色带
            let bands: [(Double, Color)] = [
                (-6, WeatherColors.stageColor("civil", palette: palette, alpha: 0.14)),
                (-12, WeatherColors.stageColor("nautical", palette: palette, alpha: 0.18)),
                (-18, WeatherColors.stageColor("astronomical", palette: palette, alpha: 0.22)),
            ]
            for (threshold, color) in bands {
                let y = yOf(threshold)
                let rect = CGRect(x: 0, y: py(y), width: size.width, height: size.height - py(y))
                context.fill(Path(rect), with: .color(color))
                var line = Path()
                line.move(to: CGPoint(x: 0, y: py(y)))
                line.addLine(to: CGPoint(x: size.width, y: py(y)))
                context.stroke(line, with: .color(palette.border), lineWidth: 1)
            }
            let horizonY = yOf(0)
            var hz = Path()
            hz.move(to: CGPoint(x: 0, y: py(horizonY)))
            hz.addLine(to: CGPoint(x: size.width, y: py(horizonY)))
            context.stroke(hz, with: .color(palette.textTertiary), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))

            guard slots.count >= 2 else { return }
            var line = Path()
            context.clip(to: Path(CGRect(origin: .zero, size: size)))
            for (i, slot) in slots.enumerated() {
                let p = CGPoint(x: px(xOf(i)), y: py(yOf(slot.altitude ?? 0)))
                if i == 0 { line.move(to: p) } else { line.addLine(to: p) }
            }
            var area = line
            area.addLine(to: CGPoint(x: px(xOf(slots.count - 1)), y: size.height))
            area.addLine(to: CGPoint(x: px(xOf(0)), y: size.height))
            area.closeSubpath()
            context.fill(area, with: .color(palette.brand.opacity(0.12)))
            context.stroke(line, with: .color(palette.brand), style: StrokeStyle(lineWidth: 1.8, lineJoin: .round))

            // 此刻太阳
            let t = max(0, min(Double(slots.count - 1), nowSlotPosition))
            let i0 = min(slots.count - 1, Int(t))
            let i1 = min(slots.count - 1, i0 + 1)
            let f = CGFloat(t - Double(i0))
            let alt0 = slots[i0].altitude ?? 0
            let alt1 = slots[i1].altitude ?? alt0
            let alt = alt0 + (alt1 - alt0) * Double(f)
            guard alt >= lo else { return }
            let nx = px(16 + CGFloat(t) / CGFloat(max(slots.count - 1, 1)) * (curveW - 32))
            let ny = py(yOf(alt))
            let below = alt < -0.833
            let glow = Path(ellipseIn: CGRect(x: nx - 15, y: ny - 15, width: 30, height: 30))
            context.fill(glow, with: .color(palette.warning.opacity(0.14)))
            for i in 0..<8 {
                let angle = CGFloat(i) * .pi / 4
                let len: CGFloat = i % 2 == 0 ? 13 : 11
                var ray = Path()
                ray.move(to: CGPoint(x: nx + cos(angle) * 9, y: ny + sin(angle) * 9))
                ray.addLine(to: CGPoint(x: nx + cos(angle) * len, y: ny + sin(angle) * len))
                context.stroke(ray, with: .color(palette.warning), style: StrokeStyle(lineWidth: 1.7, lineCap: .round))
            }
            let disc = Path(ellipseIn: CGRect(x: nx - 6.1, y: ny - 6.1, width: 12.2, height: 12.2))
            context.fill(disc, with: .color(below ? palette.cardSecondary : Color(hex: 0xFFD169)))
            context.stroke(disc, with: .color(palette.warning), lineWidth: 1.1)
        }
        .frame(height: 180 * 0.72)
    }
}

// MARK: - 月相图(对应 MoonDisc.vue)

struct WeatherMoonDisc: View {
    var code: String
    var phase: Double?
    var illumination: Int?

    private var waxingOrWaning: Bool {
        if let phase, phase.isFinite { return phase > 0.5 }
        let idx = WeatherColors.moonCodes.firstIndex(of: code) ?? 0
        return idx > 4
    }

    private var fraction: Double {
        if let illumination, illumination >= 0 { return min(1, max(0, Double(illumination) / 100)) }
        let table = [0.0, 0.15, 0.5, 0.85, 1.0, 0.85, 0.5, 0.15]
        let idx = WeatherColors.moonCodes.firstIndex(of: code) ?? 0
        return table.indices.contains(idx) ? table[idx] : 0.5
    }

    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 64
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let radius = 29 * s
            let discRect = CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
            // 月面
            context.fill(Path(ellipseIn: discRect), with: .radialGradient(
                Gradient(colors: [Color(hex: 0xFFF5DB), Color(hex: 0xE6D6B3), Color(hex: 0xAE9E84)]),
                center: CGPoint(x: center.x - radius * 0.24, y: center.y - radius * 0.3),
                startRadius: 0,
                endRadius: radius * 1.5
            ))
            // 月海暗斑
            let spotColor = Color(hex: 0x857E72).opacity(0.34)
            context.fill(Path(ellipseIn: CGRect(x: center.x - radius * 0.62, y: center.y - radius * 0.36, width: radius * 0.62, height: radius * 0.48)), with: .color(spotColor))
            context.fill(Path(ellipseIn: CGRect(x: center.x + radius * 0.02, y: center.y - radius * 0.7, width: radius * 0.52, height: radius * 0.42)), with: .color(spotColor))
            context.fill(Path(ellipseIn: CGRect(x: center.x + radius * 0.48, y: center.y - radius * 0.52, width: radius * 0.2, height: radius * 0.2)), with: .color(spotColor))
            context.fill(Path(ellipseIn: CGRect(x: center.x + radius * 0.08, y: center.y + radius * 0.24, width: radius * 0.28, height: radius * 0.28)), with: .color(spotColor))
            // 阴影遮住背光面(新月 fully dark,满月 none)
            let f = fraction
            var offset: CGFloat = 0
            if f <= 0.5 {
                offset = radius * CGFloat(1 - 2 * f)
            } else {
                offset = radius * CGFloat(1 + (2 * f - 1))
            }
            if f < 1 {
                context.drawLayer { layer in
                    layer.clip(to: Path(ellipseIn: discRect))
                    let dir: CGFloat = waxingOrWaning ? 1 : -1
                    let shadowRect = CGRect(x: center.x - radius + dir * offset, y: center.y - radius, width: radius * 2, height: radius * 2)
                    layer.fill(Path(ellipseIn: shadowRect), with: .color(Color(hex: 0x232E41).opacity(0.92)))
                }
            }
            context.stroke(Path(ellipseIn: discRect), with: .color(Color(hex: 0xAAB1B9).opacity(0.48)), lineWidth: 1 * s)
        }
        .aspectRatio(1, contentMode: .fit)
    }
}

// MARK: - 晨昏地图与日月面板(对应 TerminatorMap.vue + MoonPanel.vue)

struct WeatherMapFocus: Equatable {
    var lat: Double
    var lng: Double
}

struct WeatherTerminatorMapView: View {
    @Environment(AppEnvironment.self) private var env
    let astro: WeatherSunInfo
    @Binding var focus: WeatherMapFocus?

    @State private var now = Date()
    @State private var showAllTimes = false

    private let mapW: CGFloat = 720
    private let mapH: CGFloat = 288
    private let stages = ["day", "civil", "nautical", "astronomical", "night"]
    private let eventKeys = [
        "astronomicalDawn", "nauticalDawn", "civilDawn", "sunrise", "solarNoon",
        "sunset", "civilDusk", "nauticalDusk", "astronomicalDusk",
    ]

    private var baseDate: Date {
        if let raw = astro.generatedAt {
            let f = ISO8601DateFormatter()
            f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let d = f.date(from: raw) { return d }
            let f2 = ISO8601DateFormatter()
            f2.formatOptions = [.withInternetDateTime]
            if let d = f2.date(from: raw) { return d }
        }
        return now
    }

    private var elapsedMinutes: Double {
        max(0, now.timeIntervalSince(baseDate) / 60)
    }

    private var subsolar: WeatherSubsolar? {
        guard let s = astro.subsolar else { return nil }
        var lng = s.lng - 0.25 * elapsedMinutes
        lng = (lng.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360)
        if lng > 180 { lng -= 360 }
        return WeatherSubsolar(lat: s.lat, lng: lng)
    }

    private var cityFocus: WeatherMapFocus? {
        guard let lat = astro.lat, let lng = astro.lng else { return nil }
        return WeatherMapFocus(lat: lat, lng: lng)
    }

    private var activeFocus: WeatherMapFocus? { focus ?? cityFocus }

    private var focusPosition: (altitude: Double, azimuth: Double) {
        guard let f = activeFocus, let ss = subsolar else { return (0, 0) }
        return WeatherTerminator.stagePosition(lat: f.lat, lng: f.lng, subsolar: ss)
    }

    private var activeStage: String {
        WeatherTerminator.stage(focusPosition.altitude)
    }

    private var focusLabel: String {
        guard let f = activeFocus else { return "—" }
        let latText = String(format: "%.1f°%@", abs(f.lat), f.lat >= 0 ? "N" : "S")
        let lngText = String(format: "%.1f°%@", abs(f.lng), f.lng >= 0 ? "E" : "W")
        if let city = astro.city, let cf = cityFocus, abs(cf.lat - f.lat) < 0.5, abs(cf.lng - f.lng) < 0.5 {
            return "\(city) · \(latText) \(lngText)"
        }
        return "\(latText) \(lngText)"
    }

    private var localMinutes: Double {
        WeatherTerminator.localMinutes(now, timezone: astro.timezone)
    }

    private var marks: [(key: String, time: String)] {
        eventKeys.compactMap { key in
            let value = WeatherTerminator.eventTime(key, astro: astro)
            return value.isEmpty ? nil : (key, value)
        }
    }

    private var nextEvent: (key: String, time: String, remaining: Int, tomorrow: Bool)? {
        if let events = astro.twilightEvents {
            return WeatherTerminator.upcoming(events, midnight: astro.nextMidnight?.epochMillis, now: now)
        }
        let minutes = Int(localMinutes)
        for key in eventKeys {
            let time = WeatherTerminator.eventTime(key, astro: astro)
            guard let m = WeatherTerminator.parseMinutes(time), m > minutes else { continue }
            return (key, time, m - minutes, false)
        }
        return nil
    }

    private var curve: WeatherSunCurveData? {
        let list = astro.allSlots
        guard list.count >= 2 else { return nil }
        let slots = list
        let start = slots.first?.epochMillis
        let pos: Double
        if let start {
            pos = max(0, min(Double(slots.count), (now.timeIntervalSince1970 * 1000 - start) / 300_000))
        } else {
            pos = localMinutes / 5
        }
        return WeatherSunCurveData(slots: slots, nowPosition: pos)
    }

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                Text("日月与晨昏")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                if let ss = subsolar {
                    VStack(alignment: .leading, spacing: 8) {
                        GeometryReader { geo in
                            let w = geo.size.width
                            let h = w * mapH / mapW
                            ZStack(alignment: .topLeading) {
                                Canvas { context, size in
                                    drawMap(context: &context, size: size, subsolar: ss)
                                }
                                .frame(width: w, height: h)
                                .contentShape(Rectangle())
                                .gesture(
                                    SpatialTapGesture()
                                        .onEnded { value in
                                            let p = WeatherTerminator.unproject(value.location, size: CGSize(width: w, height: h))
                                            focus = WeatherMapFocus(lat: p.lat, lng: p.lng)
                                        }
                                )
                                if let city = cityFocus {
                                    let p = WeatherTerminator.project(lat: city.lat, lng: city.lng, size: CGSize(width: w, height: h))
                                    Button {
                                        focus = city
                                    } label: {
                                        Circle()
                                            .fill(palette.brand)
                                            .frame(width: 13, height: 13)
                                            .overlay(Circle().strokeBorder(palette.card, lineWidth: 2))
                                            .overlay(Circle().strokeBorder(palette.brand.opacity(0.5), lineWidth: 1).padding(-4))
                                    }
                                    .buttonStyle(.plain)
                                    .position(p)
                                    .accessibilityLabel("点击地图上的地点，查看那里此刻的晨昏")
                                }
                            }
                            .frame(width: w, height: h)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .aspectRatio(mapW / mapH, contentMode: .fit)

                        HStack(spacing: 10) {
                            ForEach(stages, id: \.self) { s in
                                HStack(spacing: 4) {
                                    RoundedRectangle(cornerRadius: 2)
                                        .fill(WeatherColors.stageColor(s, palette: palette, alpha: 0.7))
                                        .frame(width: 16, height: 11)
                                        .overlay(RoundedRectangle(cornerRadius: 2).strokeBorder(palette.border, lineWidth: 1))
                                    Text(WeatherTerminator.stageName(s))
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Text("点击地图上的地点，查看那里此刻的晨昏")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                    }
                }

                // 信息面板
                VStack(alignment: .leading, spacing: 10) {
                    if subsolar != nil {
                        HStack(spacing: 8) {
                            Text(WeatherTerminator.stageName(activeStage))
                                .font(.system(size: 13, weight: .bold))
                                .foregroundStyle(WeatherColors.stageColor(activeStage, palette: palette, alpha: 1))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 3)
                                .background(WeatherColors.stageColor(activeStage, palette: palette, alpha: 0.14), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            Text("此刻 · \(focusLabel)")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                        HStack(spacing: 10) {
                            figureBox(label: "太阳高度", value: String(format: "%.1f°", focusPosition.altitude), palette: palette)
                            figureBox(label: "方位", value: String(format: "%.1f°", focusPosition.azimuth), palette: palette)
                        }
                    }

                    if !marks.isEmpty || nextEvent != nil {
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Text("下一阶段")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                            if let e = nextEvent {
                                let diff = e.remaining
                                let inText = diff >= 60 ? "\(diff / 60) 小时 \(diff % 60) 分后" : "\(max(diff, 0)) 分后"
                                Text("\(e.tomorrow ? "明天 " : "")\(WeatherTerminator.eventName(e.key)) \(e.time)")
                                    .font(.system(size: 15, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                + Text("  " + inText)
                                    .font(.system(size: 11))
                                    .foregroundColor(palette.textSecondary)
                            } else {
                                Text("今日时段已结束").font(.system(size: 12)).foregroundStyle(palette.textSecondary)
                            }
                        }
                        let shown = showAllTimes ? marks : Array(marks.prefix(9))
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                            ForEach(shown, id: \.key) { m in
                                let isSun = ["sunrise", "solarNoon", "sunset"].contains(m.key)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(m.time)
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(palette.text)
                                    Text(WeatherTerminator.eventName(m.key))
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 6)
                                .background(isSun ? palette.brand.opacity(0.1) : palette.cardSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                        }
                    }

                    if let curve {
                        Text("今日太阳高度")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                        WeatherSunCurveView(slots: curve.slots, nowSlotPosition: curve.nowPosition)
                    }

                    if let code = astro.moonPhaseCode, !code.isEmpty {
                        moonPanel(code: code, palette: palette)
                    }
                }
            }
        }
        .task {
            while !Task.isCancelled {
                let delay = 60 - Date().timeIntervalSince1970.truncatingRemainder(dividingBy: 60)
                try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
                if Task.isCancelled { break }
                now = Date()
            }
        }
    }

    private func figureBox(label: String, value: String, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.text)
                .monospacedDigit()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    @ViewBuilder
    private func moonPanel(code: String, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    WeatherMoonDisc(code: code, phase: astro.moonPhase, illumination: astro.moonIllumination)
                        .frame(width: 56, height: 56)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(WeatherColors.moonName(code))
                                .font(.system(size: 18, weight: .bold))
                                .foregroundStyle(Color(hex: 0xFAF2DF))
                            if let light = astro.moonIllumination {
                                Text("照明度 \(light)%")
                            }
                        }
                        HStack(spacing: 12) {
                            Text("月出 \(WeatherFormat.hm(astro.moonrise).isEmpty ? "—" : WeatherFormat.hm(astro.moonrise))")
                            Text("月落 \(WeatherFormat.hm(astro.moonset).isEmpty ? "—" : WeatherFormat.hm(astro.moonset))")
                        }
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(Color(hex: 0xD3DAE2))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                }
                let days = Array((astro.moonDays ?? []).prefix(5))
                if !days.isEmpty {
                    HStack(spacing: 4) {
                        ForEach(days) { day in
                            VStack(spacing: 2) {
                                WeatherMoonDisc(code: day.moonPhaseCode ?? "", phase: day.moonPhase, illumination: day.moonIllumination)
                                    .frame(width: 26, height: 26)
                                Text(WeatherFormat.md(day.fxDate))
                                    .lineLimit(1)
                                    .fixedSize()
                                    .font(.system(size: 10))
                                    .foregroundStyle(Color(hex: 0xD3DAE2))
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(colors: [Color(hex: 0x3C4659), Color(hex: 0x222E41)], startPoint: .topLeading, endPoint: .bottomTrailing)
            )

            VStack(alignment: .leading, spacing: 8) {
                Text("月相图谱")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 4), spacing: 8) {
                    ForEach(WeatherColors.moonCodes, id: \.self) { c in
                        VStack(spacing: 3) {
                            WeatherMoonDisc(code: c)
                                .frame(width: 30, height: 30)
                            Text(WeatherColors.moonName(c))
                                .font(.system(size: 10, weight: c == code ? .bold : .regular))
                                .foregroundStyle(c == code ? palette.text : palette.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .padding(14)
        }
        .background(palette.cardSecondary)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func drawMap(context: inout GraphicsContext, size: CGSize, subsolar ss: WeatherSubsolar) {
        let palette = env.theme.palette
        let w = size.width
        let h = size.height
        // 海洋底色
        context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(palette.cardSecondary))
        let land = WeatherTerminator.land.applying(CGAffineTransform(scaleX: w / mapW, y: h / mapH))
        context.fill(land, with: .color(palette.green.opacity(0.38)))
        context.stroke(land, with: .color(palette.textSecondary.opacity(0.55)), lineWidth: 0.5)

        // 由太阳高度反解每条纬线的夜侧经度范围，跨日期变更线时平移补齐。
        let rad = Double.pi / 180
        let center = ss.lng > 0 ? ss.lng - 180 : ss.lng + 180
        let bands: [(String, Double, Double)] = [
            ("civil", -0.833, 0.23), ("nautical", -6, 0.32),
            ("astronomical", -12, 0.38), ("night", -18, 0.55),
        ]
        context.clip(to: Path(CGRect(origin: .zero, size: size)))
        for (stage, threshold, alpha) in bands {
            var edge: [CGPoint] = []
            for row in 0...288 {
                let lat = (84 - Double(row) / 2) * rad
                let ratio = (sin(lat) * sin(ss.lat * rad) - sin(threshold * rad)) / (cos(lat) * cos(ss.lat * rad))
                let halfWidth = acos(min(1, max(-1, ratio))) / rad
                edge.append(CGPoint(x: CGFloat(halfWidth) * w / 360, y: CGFloat(row) * h / 288))
            }
            var shade = Path()
            for shift in [-1, 0, 1] {
                let x = CGFloat(center + 180) * w / 360 + CGFloat(shift) * w
                guard x >= -w / 2 && x <= w * 1.5 else { continue }
                shade.addLines(edge.map { CGPoint(x: x + $0.x, y: $0.y) })
                for point in edge.reversed() {
                    shade.addLine(to: CGPoint(x: x - point.x, y: point.y))
                }
                shade.closeSubpath()
            }
            context.fill(shade, with: .color(WeatherColors.stageColor(stage, palette: palette, alpha: alpha)))
        }
        // 经纬网
        let gridColor = palette.textTertiary.opacity(0.35)
        for lng in stride(from: -150, through: 150, by: 30) {
            let x = CGFloat((Double(lng) + 180) / 360) * w
            var p = Path()
            p.move(to: CGPoint(x: x, y: 0))
            p.addLine(to: CGPoint(x: x, y: h))
            context.stroke(p, with: .color(gridColor), lineWidth: 0.5)
        }
        for lat in stride(from: -30, through: 60, by: 30) {
            let y = CGFloat((84 - Double(lat)) / 144) * h
            var p = Path()
            p.move(to: CGPoint(x: 0, y: y))
            p.addLine(to: CGPoint(x: w, y: y))
            context.stroke(p, with: .color(gridColor), lineWidth: 0.5)
        }
        // 赤道与本初子午线略重
        var eq = Path()
        let eqY = CGFloat(84.0 / 144.0) * h
        eq.move(to: CGPoint(x: 0, y: eqY))
        eq.addLine(to: CGPoint(x: w, y: eqY))
        eq.move(to: CGPoint(x: w / 2, y: 0))
        eq.addLine(to: CGPoint(x: w / 2, y: h))
        context.stroke(eq, with: .color(palette.textTertiary.opacity(0.6)), lineWidth: 0.6)
    }
}

// MARK: - 晨昏几何与数据辅助

struct WeatherSunCurveData {
    var slots: [WeatherSolarSlot]
    var nowPosition: Double
}

enum WeatherTerminator {
    static func upcoming(_ events: [WeatherSolarEvent], midnight: Double?, now: Date)
        -> (key: String, time: String, remaining: Int, tomorrow: Bool)? {
        let ms = now.timeIntervalSince1970 * 1000
        guard let event = events.first(where: { $0.epochMillis > ms }) else { return nil }
        let tomorrow = midnight.map { ms < $0 && event.epochMillis >= $0 } ?? false
        let remaining = Int(event.epochMillis / 60000) - Int(ms / 60000)
        return (event.key, event.time, remaining, tomorrow)
    }

    static func localMinutes(_ date: Date, timezone: String?) -> Double {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timezone.flatMap { TimeZone(identifier: $0) } ?? .current
        let parts = calendar.dateComponents([.hour, .minute, .second], from: date)
        return Double((parts.hour ?? 0) * 60 + (parts.minute ?? 0)) + Double(parts.second ?? 0) / 60
    }

    // Natural Earth 公共领域轮廓，取自 Web world-land-path.js，720 × 288。
    static let land: Path = {
        var path = Path()
        guard let url = Bundle.main.url(forResource: "world-land", withExtension: "txt"),
              let raw = try? String(contentsOf: url, encoding: .utf8) else { return path }
        for ring in raw.split(separator: "Z") {
            for (index, pair) in ring.dropFirst().split(separator: "L").enumerated() {
                let values = pair.split(separator: " ").compactMap { Double($0) }
                guard values.count == 2 else { continue }
                let point = CGPoint(x: values[0], y: values[1])
                if index == 0 { path.move(to: point) } else { path.addLine(to: point) }
            }
            path.closeSubpath()
        }
        return path
    }()

    static let lngMin = -180.0
    static let lngMax = 180.0
    static let latMin = -60.0
    static let latMax = 84.0

    static let stageOrder = ["day", "civil", "nautical", "astronomical", "night"]

    static func altitude(lat: Double, lng: Double, subsolar: WeatherSubsolar) -> Double {
        let rad = Double.pi / 180
        let sinAlt = sin(lat * rad) * sin(subsolar.lat * rad) + cos(lat * rad) * cos(subsolar.lat * rad) * cos((lng - subsolar.lng) * rad)
        return asin(max(-1, min(1, sinAlt))) / rad
    }

    static func stagePosition(lat: Double, lng: Double, subsolar: WeatherSubsolar) -> (altitude: Double, azimuth: Double) {
        let rad = Double.pi / 180
        let latR = lat * rad
        let decR = subsolar.lat * rad
        let hR = (lng - subsolar.lng) * rad
        let sinAlt = max(-1, min(1, sin(latR) * sin(decR) + cos(latR) * cos(decR) * cos(hR)))
        let alt = asin(sinAlt)
        let cosAlt = cos(alt)
        if abs(cosAlt) < 1e-10 { return (alt / rad, 0) }
        let east = -cos(decR) * sin(hR)
        let north = cos(latR) * sin(decR) - sin(latR) * cos(decR) * cos(hR)
        var az = atan2(east, north) / rad
        if az < 0 { az += 360 }
        return (alt / rad, az)
    }

    static func stage(_ altitude: Double) -> String {
        if altitude > -0.833 { return "day" }
        if altitude > -6 { return "civil" }
        if altitude > -12 { return "nautical" }
        if altitude > -18 { return "astronomical" }
        return "night"
    }

    static func stageName(_ stage: String) -> String {
        switch stage {
        case "day": return "白天"
        case "civil": return "民用晨昏"
        case "nautical": return "航海晨昏"
        case "astronomical": return "天文晨昏"
        default: return "夜间"
        }
    }

    static func eventName(_ key: String) -> String {
        switch key {
        case "sunrise": return "日出"
        case "solarNoon": return "太阳正午"
        case "sunset": return "日落"
        case "civilDawn": return "民用晨光始"
        case "nauticalDawn": return "航海晨光始"
        case "astronomicalDawn": return "天文晨光始"
        case "civilDusk": return "民用昏影终"
        case "nauticalDusk": return "航海昏影终"
        case "astronomicalDusk": return "天文昏影终"
        case "moonrise": return "月出"
        case "moonset": return "月落"
        default: return key
        }
    }

    static func eventTime(_ key: String, astro: WeatherSunInfo) -> String {
        switch key {
        case "sunrise": return astro.sunrise ?? ""
        case "solarNoon": return astro.solarNoon ?? ""
        case "sunset": return astro.sunset ?? ""
        case "civilDawn": return astro.civilDawn ?? ""
        case "nauticalDawn": return astro.nauticalDawn ?? ""
        case "astronomicalDawn": return astro.astronomicalDawn ?? ""
        case "civilDusk": return astro.civilDusk ?? ""
        case "nauticalDusk": return astro.nauticalDusk ?? ""
        case "astronomicalDusk": return astro.astronomicalDusk ?? ""
        case "moonrise": return astro.moonrise ?? ""
        case "moonset": return astro.moonset ?? ""
        default: return ""
        }
    }

    static func parseMinutes(_ hm: String) -> Int? {
        let parts = hm.split(separator: ":")
        guard parts.count >= 2, let h = Int(parts[0]), let m = Int(parts[1]) else { return nil }
        return h * 60 + m
    }

    static func project(lat: Double, lng: Double, size: CGSize) -> CGPoint {
        let x = (lng - lngMin) / (lngMax - lngMin) * Double(size.width)
        let y = (latMax - lat) / (latMax - latMin) * Double(size.height)
        return CGPoint(x: x, y: y)
    }

    static func unproject(_ point: CGPoint, size: CGSize) -> (lat: Double, lng: Double) {
        let lng = lngMin + Double(point.x / max(size.width, 1)) * (lngMax - lngMin)
        let lat = latMax - Double(point.y / max(size.height, 1)) * (latMax - latMin)
        return (max(latMin, min(latMax, lat)), max(lngMin, min(lngMax, lng)))
    }
}

extension WeatherColors {
    /// 晨昏阶段色(Web BANDS 暖居/非暖居与透明度)
    static func stageColor(_ stage: String, palette: ThemePalette, alpha: Double) -> Color {
        let color: Color
        switch stage {
        case "day": color = Color(hex: 0xC9A227)
        case "civil": color = Color(hex: 0xE0862F)
        case "nautical": color = Color(hex: 0x4A90D9)
        case "astronomical": color = Color(hex: 0x3A5F9E)
        default: color = Color(hex: 0x7A6B5A)
        }
        let darkBoost = palette.isWarmDusk ? 1.15 : 1.0
        return color.opacity(min(1, alpha * darkBoost))
    }
}
