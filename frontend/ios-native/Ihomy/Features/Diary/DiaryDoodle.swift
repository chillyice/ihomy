import SwiftUI

// MARK: - 涂鸦数据

struct DiaryDoodleStroke: Codable, Hashable {
    var t: String
    var c: String
    var w: Double
    var a: Double
    var s: Int
    var pts: [[Double]]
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
            let alpha = (item["a"] as? NSNumber)?.doubleValue ?? 100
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
            return DiaryDoodleStroke(t: type, c: color, w: width, a: alpha, s: seed, pts: pts)
        }
        return DiaryDoodleData(v: 1, strokes: strokes)
    }

    static func serialize(_ strokes: [DiaryDoodleStroke]) -> String? {
        guard !strokes.isEmpty else { return nil }
        let encoder = JSONEncoder()
        guard let data = try? encoder.encode(DiaryDoodleData(v: 1, strokes: strokes)) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

// MARK: - 涂鸦几何与擦除

enum DiaryDoodleDrawing {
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
        next() * 2 - 1
    }
}

// MARK: - 涂鸦画布

/// 把笔画按 Web doodle.js 口径画进 Canvas：签字笔/铅笔（2 遍抖动）/蜡笔（3 遍抖动）/荧光笔/画笔。
struct DiaryDoodleCanvas: View {
    let strokes: [DiaryDoodleStroke]
    var width: CGFloat = DiaryConstants.contentWidth
    var height: CGFloat? = nil

    var body: some View {
        Canvas { context, size in
            let scaleX = width > 0 ? size.width / width : 1
            for stroke in strokes {
                draw(stroke: stroke, in: &context, scaleX: scaleX)
            }
        }
        .frame(width: width, height: height ?? max(1, DiaryDoodleDrawing.extent(strokes)))
        .allowsHitTesting(false)
    }

    private func path(_ pts: [[Double]], scaleX: CGFloat) -> Path {
        var path = Path()
        var started = false
        for pt in pts {
            guard pt.count >= 2 else { continue }
            let point = CGPoint(x: CGFloat(pt[0]) * scaleX, y: CGFloat(pt[1]))
            if !started {
                path.move(to: point)
                started = true
            } else {
                path.addLine(to: point)
            }
        }
        return path
    }

    private func jitter(_ pts: [[Double]], seed: Int, pass: Int, amp: Double, scaleX: CGFloat) -> Path {
        var rng = DiaryMulberry32(seed: seed &+ pass &* 7919)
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
                started = true
            } else {
                path.addLine(to: point)
            }
        }
        return path
    }

    private func draw(stroke: DiaryDoodleStroke, in context: inout GraphicsContext, scaleX: CGFloat) {
        let color = DiaryCatalog.color(from: stroke.c)
        let sa = max(0.05, min(1, stroke.a / 100))
        let w = stroke.w
        switch stroke.t {
        case "marker":
            var style = StrokeStyle(lineWidth: max(8, w * 4), lineCap: .butt, lineJoin: .round)
            style.lineWidth = max(8, w * 4) * scaleX
            context.opacity = 0.32 * sa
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
                let p = jitter(stroke.pts, seed: stroke.s, pass: pass, amp: w * 1.4, scaleX: scaleX)
                context.stroke(p, with: .color(color), style: style)
            }
        case "brush":
            context.opacity = 0.9 * sa
            let pts = stroke.pts.filter { $0.count >= 2 }
            guard let first = pts.first else { return }
            var dist: Double = 0
            var last = first
            for pt in pts {
                let dx = pt[0] - last[0]
                let dy = pt[1] - last[1]
                dist += sqrt(dx * dx + dy * dy)
                last = pt
                let factor = min(1.6, max(0.3, 1.6 - dist / 24))
                let variable = w * 0.7 + w * 1.2 * factor * 0.3
                let radius = max(0.5, variable / 2) * Double(scaleX)
                let rect = CGRect(
                    x: CGFloat(pt[0]) * scaleX - CGFloat(radius),
                    y: CGFloat(pt[1]) - CGFloat(radius),
                    width: CGFloat(radius * 2),
                    height: CGFloat(radius * 2)
                )
                context.fill(Path(ellipseIn: rect), with: .color(color))
            }
        default: // gel / ink
            context.opacity = 0.95 * sa
            var style = StrokeStyle(lineWidth: max(1, w * 0.8) * scaleX, lineCap: .round, lineJoin: .round)
            style.lineWidth = max(1, w * 0.8) * scaleX
            context.stroke(path(stroke.pts, scaleX: scaleX), with: .color(color), style: style)
        }
    }
}
