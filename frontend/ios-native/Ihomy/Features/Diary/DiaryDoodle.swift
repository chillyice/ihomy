import SwiftUI

// MARK: - 涂鸦数据

struct DiaryDoodleStroke: Codable, Hashable {
    var t: String
    var c: String
    var w: Double
    var a: Double
    var s: Int
    var pts: [[Double]]

    // Web 和 Android 使用 0…1，老版 Swift 草稿与已保存日记可能写入 10…100。
    var normalized: Self {
        var copy = self
        copy.a = a.isFinite ? min(1, max(0.02, a > 1 ? a / 100 : a)) : 1
        return copy
    }
}

struct DiaryDoodleData: Codable {
    var v: Int
    var strokes: [DiaryDoodleStroke]

    init(v: Int = 1, strokes: [DiaryDoodleStroke] = []) {
        self.v = v
        self.strokes = strokes
    }

    static func parse(_ raw: String?) -> DiaryDoodleData {
        guard let raw, !raw.isEmpty, let data = raw.data(using: .utf8) else {
            return DiaryDoodleData()
        }
        guard let json = try? JSONSerialization.jsonObject(with: data) else {
            return DiaryDoodleData()
        }
        var rawStrokes: [[String: Any]] = []
        if let dict = json as? [String: Any], let list = dict["strokes"] as? [[String: Any]] {
            rawStrokes = list
        } else if let list = json as? [[String: Any]] {
            rawStrokes = list
        }
        let strokes = rawStrokes.compactMap { item -> DiaryDoodleStroke? in
            let type = (item["t"] as? String) ?? ""
            guard !type.isEmpty else { return nil }
            let color = (item["c"] as? String) ?? "#3A2E22"
            let width = (item["w"] as? NSNumber)?.doubleValue ?? 4
            let alpha = (item["a"] as? NSNumber)?.doubleValue ?? 1
            let seed = (item["s"] as? NSNumber)?.intValue ?? 1
            guard let rawPts = item["pts"] as? [[Any]] else { return nil }
            var pts: [[Double]] = []
            for pair in rawPts {
                guard pair.count >= 2,
                      let x = (pair[0] as? NSNumber)?.doubleValue,
                      let y = (pair[1] as? NSNumber)?.doubleValue,
                      x.isFinite, y.isFinite else { continue }
                pts.append([x, y])
            }
            guard !pts.isEmpty else { return nil }
            return DiaryDoodleStroke(t: type, c: color, w: width, a: alpha, s: seed, pts: pts).normalized
        }
        return DiaryDoodleData(v: 1, strokes: strokes)
    }

    static func serialize(_ strokes: [DiaryDoodleStroke]) -> String? {
        // 明确发送空笔迹，避免更新时被当作未传字段。
        let encoder = JSONEncoder()
        guard let data = try? encoder.encode(DiaryDoodleData(v: 1, strokes: strokes.map(\.normalized))) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

// MARK: - 涂鸦几何与擦除

enum DiaryDoodleDrawing {
    static func brushWidth(previous: Double, base: Double, distance: Double) -> Double {
        previous * 0.7 + base * 1.2 * min(1.6, max(0.3, 1.6 - distance / 24)) * 0.3
    }

    static func extent(_ strokes: [DiaryDoodleStroke]) -> CGFloat {
        guard !strokes.isEmpty else { return 0 }
        var maxY: Double = 0
        for stroke in strokes {
            for pt in stroke.pts {
                if pt.count >= 2 { maxY = max(maxY, pt[1]) }
            }
        }
        return CGFloat(maxY + 24)
    }

    static func eraserPixel(strokes: [DiaryDoodleStroke], at point: CGPoint, radius: CGFloat) -> [DiaryDoodleStroke] {
        var result: [DiaryDoodleStroke] = []
        let r2 = Double(radius * radius)
        for stroke in strokes {
            var run: [[Double]] = []
            var runs: [[[Double]]] = []
            for pt in stroke.pts {
                let dx = (pt.count > 0 ? pt[0] : 0) - Double(point.x)
                let dy = (pt.count > 1 ? pt[1] : 0) - Double(point.y)
                if dx * dx + dy * dy <= r2 {
                    if !run.isEmpty { runs.append(run); run = [] }
                } else {
                    run.append(pt)
                }
            }
            if !run.isEmpty { runs.append(run) }
            for kept in runs where kept.count >= 2 {
                var copy = stroke
                copy.pts = kept
                result.append(copy)
            }
        }
        return result
    }

    static func eraserObject(strokes: [DiaryDoodleStroke], at point: CGPoint, radius: CGFloat) -> [DiaryDoodleStroke] {
        let r2 = Double(radius * radius)
        return strokes.filter { stroke in
            for pt in stroke.pts {
                let dx = (pt.count > 0 ? pt[0] : 0) - Double(point.x)
                let dy = (pt.count > 1 ? pt[1] : 0) - Double(point.y)
                if dx * dx + dy * dy <= r2 { return false }
            }
            return true
        }
    }
}

// MARK: - 确定性抖动

private struct DiaryMulberry32 {
    var state: UInt32
    init(seed: Int) {
        self.state = UInt32(truncatingIfNeeded: seed)
    }
    mutating func next() -> Double {
        state = state &+ 0x6D2B79F5
        var t = state
        t = (t ^ (t >> 15)) &* (t | 1)
        t ^= t &+ ((t ^ (t >> 7)) &* (t | 61))
        return Double((t ^ (t >> 14)) & 0xFFFFFFFF) / 4294967296.0
    }
    mutating func signed() -> Double {
        next() - 0.5
    }
}

// MARK: - 涂鸦画布

/// 把笔画按 Web doodle.js 口径画进 Canvas：签字笔/铅笔（2 遍抖动）/蜡笔（3 遍抖动）/荧光笔/画笔。
struct DiaryDoodleCanvas: View {
    let strokes: [DiaryDoodleStroke]
    @Environment(AppEnvironment.self) private var env
    var width: CGFloat = DiaryConstants.paperWidth
    var height: CGFloat? = nil

    var body: some View {
        ZStack(alignment: .topLeading) {
            if strokes.contains(where: { $0.t == "marker" }) {
                layer(marker: true)
                    .opacity(0.55)
                    .blendMode(env.theme.mode == .dusk ? .screen : .multiply)
            }
            layer(marker: false)
        }
        .frame(width: width, height: height ?? max(1, DiaryDoodleDrawing.extent(strokes)))
        .allowsHitTesting(false)
    }

    private func layer(marker: Bool) -> some View {
        Canvas { context, size in
            let scaleX = width > 0 ? size.width / width : 1
            for stroke in strokes where (stroke.t == "marker") == marker {
                draw(stroke: stroke, in: &context, scaleX: scaleX)
            }
        }
    }

    private func path(_ pts: [[Double]], scaleX: CGFloat) -> Path {
        var path = Path()
        var started = false
        for pt in pts {
            guard pt.count >= 2 else { continue }
            let point = CGPoint(x: CGFloat(pt[0]) * scaleX, y: CGFloat(pt[1]))
            if !started {
                path.move(to: point)
                if pts.count == 1 { path.addLine(to: CGPoint(x: point.x + 0.01, y: point.y)) }
                started = true
            } else {
                path.addLine(to: point)
            }
        }
        return path
    }

    private func jitter(_ pts: [[Double]], seed: Int, pass: Int, step: Int = 7919, amp: Double, scaleX: CGFloat) -> Path {
        var rng = DiaryMulberry32(seed: (seed == 0 ? 1 : seed) &+ pass &* step)
        var path = Path()
        var started = false
        for pt in pts {
            guard pt.count >= 2 else { continue }
            let point = CGPoint(
                x: (pt[0] + rng.signed() * amp) * Double(scaleX),
                y: pt[1] + rng.signed() * amp
            )
            if !started {
                path.move(to: point)
                if pts.count == 1 { path.addLine(to: CGPoint(x: point.x + 0.01, y: point.y)) }
                started = true
            } else {
                path.addLine(to: point)
            }
        }
        return path
    }

    private func draw(stroke: DiaryDoodleStroke, in context: inout GraphicsContext, scaleX: CGFloat) {
        let color = DiaryCatalog.color(from: stroke.c)
        let sa = stroke.normalized.a
        let w = stroke.w
        switch stroke.t {
        case "marker":
            var style = StrokeStyle(lineWidth: max(8, w * 4), lineCap: .butt, lineJoin: .round)
            style.lineWidth = max(8, w * 4) * scaleX
            context.opacity = sa
            context.stroke(path(stroke.pts, scaleX: scaleX), with: .color(color), style: style)
        case "pencil":
            context.opacity = 0.3 * sa
            var style = StrokeStyle(lineWidth: max(1, w * 0.5) * scaleX, lineCap: .round, lineJoin: .round)
            style.lineWidth = max(1, w * 0.5) * scaleX
            for pass in 0..<2 {
                let p = jitter(stroke.pts, seed: stroke.s, pass: pass, amp: w * 0.9, scaleX: scaleX)
                context.stroke(p, with: .color(color), style: style)
            }
        case "crayon":
            context.opacity = 0.28 * sa
            var style = StrokeStyle(lineWidth: max(3, w * 1.7) * scaleX, lineCap: .round, lineJoin: .round)
            style.lineWidth = max(3, w * 1.7) * scaleX
            for pass in 0..<3 {
                let p = jitter(stroke.pts, seed: stroke.s, pass: pass, step: 104729, amp: w * 1.4, scaleX: scaleX)
                context.stroke(p, with: .color(color), style: style)
            }
        case "brush":
            context.opacity = 0.9 * sa
            let pts = stroke.pts.filter { $0.count >= 2 }
            guard let first = pts.first else { return }
            var variable = w * 1.2
            if pts.count == 1 {
                context.stroke(path(pts, scaleX: scaleX), with: .color(color),
                               style: StrokeStyle(lineWidth: max(1, variable) * scaleX, lineCap: .round))
                return
            }
            var last = first
            for pt in pts.dropFirst() {
                let distance = hypot(pt[0] - last[0], pt[1] - last[1])
                variable = DiaryDoodleDrawing.brushWidth(previous: variable, base: w, distance: distance)
                context.stroke(path([last, pt], scaleX: scaleX), with: .color(color),
                               style: StrokeStyle(lineWidth: max(0.8, variable) * scaleX, lineCap: .round))
                last = pt
            }
        default: // gel / ink
            context.opacity = 0.95 * sa
            var style = StrokeStyle(lineWidth: max(1, w * 0.8) * scaleX, lineCap: .round, lineJoin: .round)
            style.lineWidth = max(1, w * 0.8) * scaleX
            context.stroke(path(stroke.pts, scaleX: scaleX), with: .color(color), style: style)
        }
    }
}
