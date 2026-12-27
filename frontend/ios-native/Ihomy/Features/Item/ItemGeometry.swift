import Foundation
import CoreGraphics

// MARK: - 户型图几何工具(逐条移植 Web utils/floorPlanGeom.js)

enum ItemGeometry {
    static let eps: CGFloat = 0.5

    static func samePt(_ p: ItemPoint, _ q: ItemPoint, eps: CGFloat = 0.5) -> Bool {
        hypot(CGFloat(p.x - q.x), CGFloat(p.y - q.y)) < eps
    }

    static func sameCG(_ p: CGPoint, _ q: CGPoint, eps: CGFloat = 0.5) -> Bool {
        hypot(p.x - q.x, p.y - q.y) < eps
    }

    static func toCG(_ p: ItemPoint) -> CGPoint { CGPoint(x: p.x, y: p.y) }
    static func toItem(_ p: CGPoint) -> ItemPoint { ItemPoint(x: Double(p.x), y: Double(p.y)) }

    static func parse(_ geometry: String?) -> [ItemPoint] {
        guard let geometry, let data = geometry.data(using: .utf8),
              let pts = try? JSONDecoder().decode([ItemPoint].self, from: data) else { return [] }
        return pts
    }

    static func encode(_ points: [ItemPoint]) -> String {
        guard let data = try? JSONEncoder().encode(points),
              let text = String(data: data, encoding: .utf8) else { return "[]" }
        return text
    }

    static func encodeCG(_ points: [CGPoint]) -> String {
        encode(points.map { ItemPoint(x: Double($0.x), y: Double($0.y)) })
    }

    static func pointInPoly(_ p: CGPoint, _ poly: [CGPoint]) -> Bool {
        guard poly.count >= 3 else { return false }
        var inside = false
        var j = poly.count - 1
        for i in 0..<poly.count {
            let pi = poly[i], pj = poly[j]
            if (pi.y > p.y) != (pj.y > p.y) {
                let x = (pj.x - pi.x) * (p.y - pi.y) / (pj.y - pi.y) + pi.x
                if p.x < x { inside.toggle() }
            }
            j = i
        }
        return inside
    }

    static func pointInPoly(_ p: ItemPoint, _ poly: [ItemPoint]) -> Bool {
        pointInPoly(toCG(p), poly.map(toCG))
    }

    static func polyBBox(_ poly: [CGPoint]) -> CGRect {
        guard let first = poly.first else { return .zero }
        var minX = first.x, maxX = first.x, minY = first.y, maxY = first.y
        for p in poly {
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minY = min(minY, p.y); maxY = max(maxY, p.y)
        }
        return CGRect(x: minX, y: minY, width: maxX - minX, height: maxY - minY)
    }

    static func polyBBox(_ poly: [ItemPoint]) -> CGRect {
        polyBBox(poly.map(toCG))
    }

    static func area(_ poly: [CGPoint]) -> CGFloat {
        guard poly.count >= 3 else { return 0 }
        var sum: CGFloat = 0
        var j = poly.count - 1
        for i in 0..<poly.count {
            sum += (poly[j].x + poly[i].x) * (poly[j].y - poly[i].y)
            j = i
        }
        return abs(sum) / 2
    }

    static func centroid(_ poly: [CGPoint]) -> CGPoint {
        guard !poly.isEmpty else { return .zero }
        let b = polyBBox(poly)
        return CGPoint(x: b.midX, y: b.midY)
    }

    static func nearestOnSegment(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> (point: CGPoint, dist: CGFloat, t: CGFloat) {
        let abx = b.x - a.x, aby = b.y - a.y
        let len2 = abx * abx + aby * aby
        var t: CGFloat = 0
        if len2 > 0 { t = ((p.x - a.x) * abx + (p.y - a.y) * aby) / len2 }
        t = max(0, min(1, t))
        let pt = CGPoint(x: a.x + t * abx, y: a.y + t * aby)
        return (pt, hypot(p.x - pt.x, p.y - pt.y), t)
    }

    static func distToSegment(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> CGFloat {
        nearestOnSegment(p, a, b).dist
    }

    static func onSegment(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> Bool {
        let cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
        if abs(cross) > 1e-9 { return false }
        return p.x >= min(a.x, b.x) - 1e-9 && p.x <= max(a.x, b.x) + 1e-9
            && p.y >= min(a.y, b.y) - 1e-9 && p.y <= max(a.y, b.y) + 1e-9
    }

    static func segsIntersect(_ p1: CGPoint, _ p2: CGPoint, _ p3: CGPoint, _ p4: CGPoint) -> Bool {
        func d(_ a: CGPoint, _ b: CGPoint, _ c: CGPoint) -> CGFloat {
            (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        }
        let d1 = d(p3, p4, p1), d2 = d(p3, p4, p2), d3 = d(p1, p2, p3), d4 = d(p1, p2, p4)
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    }

    static func dedupSeq(_ pts: [CGPoint]) -> [CGPoint] {
        var out: [CGPoint] = []
        for p in pts where out.isEmpty || !sameCG(out[out.count - 1], p) {
            out.append(p)
        }
        if out.count > 1, let first = out.first, let last = out.last, sameCG(first, last) {
            out.removeLast()
        }
        return out
    }

    static func splitPoly(_ poly: [CGPoint], iA: Int, pA: CGPoint, iB: Int, pB: CGPoint) -> [[CGPoint]] {
        var ia = iA, ib = iB, pa = pA, pb = pB
        if ia > ib { swap(&ia, &ib); swap(&pa, &pb) }
        var first: [CGPoint] = [pa]
        if ia + 1 <= ib {
            for i in (ia + 1)...ib where i < poly.count { first.append(poly[i]) }
        }
        first.append(pb)
        var second: [CGPoint] = [pb]
        if ib + 1 < poly.count {
            for i in (ib + 1)..<poly.count { second.append(poly[i]) }
        }
        if ia >= 0 { for i in 0...min(ia, poly.count - 1) { second.append(poly[i]) } }
        second.append(pa)
        return [dedupSeq(first), dedupSeq(second)]
    }

    static func cutSegmentValid(_ poly: [CGPoint], _ p1: CGPoint, _ p2: CGPoint) -> Bool {
        guard !sameCG(p1, p2) else { return false }
        for v in poly where !sameCG(v, p1) && !sameCG(v, p2) && onSegment(v, p1, p2) { return false }
        for i in 0..<poly.count {
            if segsIntersect(p1, p2, poly[i], poly[(i + 1) % poly.count]) { return false }
        }
        return pointInPoly(CGPoint(x: (p1.x + p2.x) / 2, y: (p1.y + p2.y) / 2), poly)
    }

    static func cutPlanValid(_ poly: [CGPoint], _ iA: Int, _ pA: CGPoint, _ iB: Int, _ pB: CGPoint) -> Bool {
        guard cutSegmentValid(poly, pA, pB) else { return false }
        let result = splitPoly(poly, iA: iA, pA: pA, iB: iB, pB: pB)
        return result.count == 2 && result[0].count >= 3 && result[1].count >= 3
    }

    static func segOverlap(_ a1: CGPoint, _ a2: CGPoint, _ b1: CGPoint, _ b2: CGPoint) -> (s: CGPoint, t: CGPoint)? {
        let ux = a2.x - a1.x, uy = a2.y - a1.y
        let len2 = ux * ux + uy * uy
        if len2 < 1e-9 { return nil }
        let c1 = abs(ux * (b1.y - a1.y) - uy * (b1.x - a1.x))
        let c2 = abs(ux * (b2.y - a1.y) - uy * (b2.x - a1.x))
        if c1 > 2 || c2 > 2 { return nil }
        let d1 = ((b1.x - a1.x) * ux + (b1.y - a1.y) * uy) / len2
        let d2 = ((b2.x - a1.x) * ux + (b2.y - a1.y) * uy) / len2
        let lo = max(0, min(d1, d2)), hi = min(1, max(d1, d2))
        if hi - lo <= 1e-6 { return nil }
        let s = CGPoint(x: a1.x + ux * lo, y: a1.y + uy * lo)
        let t = CGPoint(x: a1.x + ux * hi, y: a1.y + uy * hi)
        if hypot(t.x - s.x, t.y - s.y) < 2 { return nil }
        return (s, t)
    }

    private static func collinearBetween(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> Bool {
        let ux = b.x - a.x, uy = b.y - a.y
        let len2 = ux * ux + uy * uy
        if len2 < 1e-9 { return false }
        let cross = abs(ux * (p.y - a.y) - uy * (p.x - a.x))
        if cross / sqrt(len2) > 0.5 { return false }
        let dot = (p.x - a.x) * ux + (p.y - a.y) * uy
        return dot > -1e-9 && dot < len2 + 1e-9
    }

    private static func dropCollinear(_ pts: [CGPoint]) -> [CGPoint] {
        var out = pts
        var changed = true
        while changed && out.count > 3 {
            changed = false
            for i in 0..<out.count {
                let prev = out[(i - 1 + out.count) % out.count]
                let next = out[(i + 1) % out.count]
                if collinearBetween(out[i], prev, next) {
                    out.remove(at: i)
                    changed = true
                    break
                }
            }
        }
        return out
    }

    static func mergePolys(_ A: [CGPoint], _ B: [CGPoint]) -> [CGPoint]? {
        let n = A.count, m = B.count
        guard n >= 3, m >= 3 else { return nil }
        for i in 0..<n {
            let a1 = A[i], a2 = A[(i + 1) % n]
            for j in 0..<m {
                let b1 = B[j], b2 = B[(j + 1) % m]
                guard let ov = segOverlap(a1, a2, b1, b2) else { continue }
                var pts: [CGPoint] = [ov.t]
                for k in 0..<n { pts.append(A[(i + 1 + k) % n]) }
                pts.append(ov.s)
                for k in 0..<m { pts.append(B[(j + 1 + k) % m]) }
                pts.append(ov.t)
                var out: [CGPoint] = []
                for p in pts where out.isEmpty || !sameCG(out[out.count - 1], p) { out.append(p) }
                if out.count > 1, let f = out.first, let l = out.last, sameCG(f, l) { out.removeLast() }
                return dropCollinear(out)
            }
        }
        return nil
    }

    /// 拖拽顶点时把共点(共享墙角)一起移动。
    static func replacePoint(in poly: [CGPoint], old: CGPoint, new: CGPoint) -> [CGPoint] {
        poly.map { sameCG($0, old, eps: 1.0) ? new : $0 }
    }

    /// 画布视口适配:返回缩放与偏移,让世界内容落在画布中央 85%。
    static func fitTransform(content: CGRect, viewSize: CGSize, padding: CGFloat = 0) -> (scale: CGFloat, offset: CGPoint) {
        guard content.width > 0, content.height > 0, viewSize.width > 0, viewSize.height > 0 else {
            return (1, .zero)
        }
        let availW = max(viewSize.width - padding * 2, 1)
        let availH = max(viewSize.height - padding * 2, 1)
        let k = min(availW / content.width, availH / content.height) * 0.85
        let scale = max(0.0001, k)
        let offset = CGPoint(
            x: viewSize.width / 2 - content.midX * scale,
            y: viewSize.height / 2 - content.midY * scale
        )
        return (scale, offset)
    }

    /// 屏幕到世界的转换。
    static func world(_ screen: CGPoint, scale: CGFloat, offset: CGPoint) -> CGPoint {
        CGPoint(x: (screen.x - offset.x) / max(scale, 0.0001), y: (screen.y - offset.y) / max(scale, 0.0001))
    }

    static func screen(_ point: CGPoint, scale: CGFloat, offset: CGPoint) -> CGPoint {
        CGPoint(x: point.x * scale + offset.x, y: point.y * scale + offset.y)
    }

    static func scaleBarText(_ px: CGFloat, scale: Double) -> String {
        let meters = Double(px) / max(scale, 1)
        return String(format: "%.2f m", meters)
    }
}

/// 缩略图的绘制和手指定位使用同一变换，避免长条户型留白造成偏移。
struct ItemMinimapLayout {
    static let buttonSize: CGFloat = 44
    let viewport: CGSize
    let mapSize: CGSize
    let scale: CGFloat
    let offset: CGPoint
    let bounds: CGRect
    private let zoomRight: CGFloat

    init?(bounds: CGRect, viewport: CGSize, editing: Bool) {
        guard bounds.width > 1, bounds.height > 1 else { return nil }
        // 左上留给缩放和撤销，底部留给楼层、编辑和聊天入口。
        let right = (editing ? 4 : 3) * Self.buttonSize + 24
        let width = min(168, viewport.width - right - 10, (viewport.height - 132) * 1.5)
        guard width >= 60 else { return nil }
        self.viewport = viewport
        self.bounds = bounds
        zoomRight = right
        let size = CGSize(width: width, height: width * 2 / 3)
        mapSize = size
        let fit = ItemGeometry.fitTransform(content: bounds, viewSize: size)
        scale = fit.scale
        offset = fit.offset
    }

    func point(_ world: CGPoint) -> CGPoint {
        ItemGeometry.screen(world, scale: scale, offset: offset)
    }

    func rect(_ world: CGRect) -> CGRect {
        CGRect(origin: point(world.origin), size: CGSize(width: world.width * scale, height: world.height * scale))
    }

    func centeredOffset(at touch: CGPoint, viewScale: CGFloat) -> CGPoint {
        let world = ItemGeometry.world(touch, scale: scale, offset: offset)
        let x = min(max(world.x, bounds.minX), bounds.maxX)
        let y = min(max(world.y, bounds.minY), bounds.maxY)
        return CGPoint(x: viewport.width / 2 - x * viewScale, y: viewport.height / 2 - y * viewScale)
    }

    func panelSize(folded: Bool) -> CGSize {
        CGSize(width: folded ? min(80, mapSize.width) : mapSize.width,
               height: Self.buttonSize + (folded ? 0 : mapSize.height))
    }

    func origin(_ saved: CGPoint?, folded: Bool) -> CGPoint {
        let size = panelSize(folded: folded)
        let end = viewport.width - size.width - 10
        let bottom = viewport.height - size.height - 78
        let y = min(max(10, saved?.y ?? 10), bottom)
        let x = min(max(y < 64 ? zoomRight : 10, saved?.x ?? end), end)
        return CGPoint(x: x, y: y)
    }
}
