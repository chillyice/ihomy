import Foundation
import CoreGraphics

typealias RoomOutlines = [Int64: [CGPoint]]

/// 屏幕坐标只对当时的视口和图纸有效。旋转或更换底图后先展示完整范围。
struct ItemViewport {
    let scale: CGFloat
    let offset: CGPoint
    let size: CGSize
    let bounds: CGRect?

    func matches(_ canvas: CGSize, bounds current: CGRect?) -> Bool {
        size == canvas && size.width > 0 && size.height > 0 && bounds == current && scale.isFinite && scale > 0
            && offset.x.isFinite && offset.y.isFinite
    }
}

/// 一次手势内缓存原共墙和端点。沿墙平移时只缩短重合段，间隔始终取法向距离。
final class ItemRoomMove {
    struct Gap {
        let room: Int64
        let width: CGFloat
        let band: [CGPoint]
    }
    private struct Contact {
        let room: Int64
        let a, u, n: CGPoint
        let length, start, end: CGFloat
    }
    let original: [CGPoint]
    private var contacts: [Contact] = []
    private var vertices: [CGPoint] = []
    private(set) var snap: CGPoint?

    init(id: Int64, rooms: RoomOutlines) {
        original = rooms[id] ?? []
        let winding: CGFloat = ItemGeometry.signedArea(original) < 0 ? -1 : 1
        for other in rooms.keys.sorted() where other != id {
            guard let poly = rooms[other], poly.count >= 3 else { continue }
            vertices.append(contentsOf: poly)
            let side: CGFloat = ItemGeometry.signedArea(poly) < 0 ? -winding : winding
            for i in original.indices {
                let a = original[i], b = original[(i+1) % original.count]
                let length = hypot(b.x-a.x,b.y-a.y)
                guard length > 0.001 else { continue }
                let u = CGPoint(x: (b.x-a.x)/length, y: (b.y-a.y)/length)
                let n = CGPoint(x: -winding*u.y, y: winding*u.x)
                for j in poly.indices {
                    let c = poly[j], d = poly[(j+1) % poly.count]
                    guard ((d.x-c.x)*u.x+(d.y-c.y)*u.y)*side < 0,
                          ItemGeometry.segOverlap(a,b,c,d) != nil else { continue }
                    let s = (c.x-a.x)*u.x + (c.y-a.y)*u.y
                    let t = (d.x-a.x)*u.x + (d.y-a.y)*u.y
                    contacts.append(Contact(room: other,a: a,u: u,n: n,length: length,start: min(s,t),end: max(s,t)))
                }
            }
        }
    }

    func offset(_ raw: CGPoint, radius: CGFloat) -> CGPoint {
        if radius > 0, let snap, hypot(raw.x-snap.x,raw.y-snap.y) <= radius*1.5 { return snap }
        snap = nil
        guard radius > 0 else { return raw }
        var best = radius
        for p in original {
            for q in vertices {
                let dx = q.x-p.x, dy = q.y-p.y
                let distance = hypot(raw.x-dx,raw.y-dy)
                if distance < best {
                    snap = CGPoint(x: dx,y: dy)
                    best = distance
                }
            }
        }
        return snap ?? raw
    }

    func gaps(_ delta: CGPoint) -> [Gap] {
        contacts.compactMap { edge in
            let a = edge.a, u = edge.u, n = edge.n
            let width = delta.x*n.x + delta.y*n.y
            let tangent = delta.x*u.x + delta.y*u.y
            let lo = max(tangent,edge.start), hi = min(tangent+edge.length,edge.end)
            guard width > 0.001, hi-lo > 0.001 else { return nil }
            func point(_ t: CGFloat,_ d: CGFloat) -> CGPoint {
                CGPoint(x: a.x+t*u.x+d*n.x, y: a.y+t*u.y+d*n.y)
            }
            return Gap(room: edge.room,width: width,band: [point(lo,0),point(hi,0),point(hi,width),point(lo,width)])
        }
    }
}

struct ItemPlanEdit {
    var changes: RoomOutlines
    var review = Set<Int64>()
    var overlaps = Set<Int64>()
    var valid = true
}

struct ItemSketch {
    var points = [CGPoint]()
    var redo = [CGPoint]()
    var first: CGPoint?
    var snap = true
    var invalid: Int?
    var hasDraft: Bool { first != nil || !points.isEmpty || !redo.isEmpty }
    var canUndo: Bool { first != nil || !points.isEmpty }

    mutating func add(_ point: CGPoint) {
        points.append(point)
        invalid = ItemGeometry.badWall(points, closed: false)
        redo = []
    }
    mutating func step(_ forward: Bool) {
        if forward, let p = redo.popLast() { points.append(p) }
        if !forward {
            if let p = points.popLast() { redo.append(p) } else { first = nil }
        }
        invalid = ItemGeometry.badWall(points, closed: false)
    }
    mutating func clear() {
        self = ItemSketch(snap: snap)
    }
}

extension ItemGeometry {
    static func metres(_ input: String, cm: Bool = false) -> Double? {
        let v = input.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: ",", with: ".").replacingOccurrences(of: "。", with: ".")
        guard v.range(of: #"^\d+(?:\.\d{1,3})?$"#, options: .regularExpression) != nil,
            let n = Double(v), n.isFinite, n > 0
        else { return nil }
        let m = cm ? n / 100 : n
        return m <= 1000 ? m : nil
    }

    static func measure(_ value: Double) -> String {
        String(format: "%.3f", value).replacingOccurrences(of: #"\.?0+$"#, with: "", options: .regularExpression)
    }

    static func template(
        _ width: CGFloat, _ height: CGFloat, cutW: CGFloat = 0, cutH: CGFloat = 0,
        corner: String = "NE"
    ) -> [CGPoint] {
        guard [width, height, cutW, cutH].allSatisfy({ $0.isFinite && $0 >= 0 }),
            cutW < width, cutH < height, (cutW == 0) == (cutH == 0)
        else { return [] }
        if cutW == 0 { return corners(CGRect(x: 0, y: 0, width: width, height: height)) }
        let path: [CGPoint] = [
            .zero, .init(x: width - cutW, y: 0), .init(x: width - cutW, y: cutH),
            .init(x: width, y: cutH), .init(x: width, y: height), .init(x: 0, y: height),
        ]
        return path.map {
            CGPoint(
                x: corner.hasSuffix("W") ? width - $0.x : $0.x,
                y: corner.hasPrefix("S") ? height - $0.y : $0.y)
        }
    }

    static func corners(_ b: CGRect) -> [CGPoint] {
        [b.origin, CGPoint(x: b.maxX, y: b.minY), CGPoint(x: b.maxX, y: b.maxY), CGPoint(x: b.minX, y: b.maxY)]
    }

    static func signedArea(_ p: [CGPoint]) -> CGFloat {
        var sum: CGFloat = 0
        for i in p.indices {
            let b = p[(i + 1) % p.count]
            sum += p[i].x * b.y - p[i].y * b.x
        }
        return sum / 2
    }

    static func badWall(_ p: [CGPoint], closed: Bool = true) -> Int? {
        let count = closed ? p.count : max(0, p.count - 1)
        for i in 0..<count {
            let a = p[i], b = p[(i + 1) % p.count]
            if !a.x.isFinite || !a.y.isFinite || !b.x.isFinite || !b.y.isFinite || sameCG(a, b, eps: 0.01) { return i }
            if closed || i > 0 {
                let v = p[(i + p.count - 1) % p.count]
                if onSegment(b, v, a) || onSegment(v, a, b) { return i }
            }
            for j in 0..<max(0, i - 1) where !closed || i != count - 1 || j != 0 {
                let c = p[j], d = p[j + 1]
                if segsIntersect(a, b, c, d) || onSegment(a, c, d) || onSegment(b, c, d) || onSegment(c, a, b)
                    || onSegment(d, a, b)
                {
                    return i
                }
            }
        }
        return closed && (p.count < 3 || area(p) <= 0.01) ? max(0, p.count - 1) : nil
    }

    static func onBoundary(_ p: CGPoint, _ poly: [CGPoint]) -> Bool {
        poly.indices.contains { onSegment(p, poly[$0], poly[($0 + 1) % poly.count]) }
    }

    static func contains(_ p: CGPoint, _ poly: [CGPoint]) -> Bool {
        poly.count >= 3 && (pointInPoly(p, poly) || onBoundary(p, poly))
    }

    static func fits(_ rect: CGRect, _ room: [CGPoint]) -> Bool {
        guard room.count >= 3, rect.width > 0, rect.height > 0 else { return false }
        let p = corners(rect)
        for i in p.indices {
            let a = p[i], b = p[(i + 1) % 4]
            guard contains(a, room) else { return false }
            var stops = [a, b]
            for j in room.indices {
                if segsIntersect(a, b, room[j], room[(j + 1) % room.count]) { return false }
                if onSegment(room[j], a, b) { stops.append(room[j]) }
            }
            func dist(_ v: CGPoint) -> CGFloat { abs(v.x - a.x) + abs(v.y - a.y) }
            stops.sort { dist($0) < dist($1) }
            for (u, v) in zip(stops, stops.dropFirst()) {
                if !contains(CGPoint(x: (u.x + v.x) / 2, y: (u.y + v.y) / 2), room) { return false }
            }
        }
        return true
    }

    static func overlaps(_ p: [CGPoint], _ q: [CGPoint]) -> Bool {
        guard p.count >= 3 && q.count >= 3, polyBBox(p).intersects(polyBBox(q)) else { return false }
        func intersects(_ a: [CGPoint], _ b: [CGPoint]) -> Bool {
            let side: CGFloat = signedArea(a) > 0 ? 1 : -1
            func strict(_ point: CGPoint) -> Bool { pointInPoly(point, b) && !onBoundary(point, b) }
            for i in a.indices {
                let u = a[i], v = a[(i + 1) % a.count]
                let d = max(0.01, hypot(u.x - v.x, u.y - v.y))
                let x = (u.x + v.x) / 2 + (u.y - v.y) * side * 0.002 / d
                let y = (u.y + v.y) / 2 + (v.x - u.x) * side * 0.002 / d
                if strict(u) || strict(CGPoint(x: x, y: y)) { return true }
                if b.indices.contains(where: { segsIntersect(u, v, b[$0], b[($0 + 1) % b.count]) }) { return true }
            }
            return false
        }
        return intersects(p, q) || intersects(q, p)
    }

    static func insertCorner(_ path: [CGPoint], edge: Int, pixels: CGFloat) -> [CGPoint] {
        guard path.count >= 3, path.indices.contains(edge), pixels.isFinite, pixels > 0 else { return [] }
        let a = path[edge], b = path[(edge + 1) % path.count]
        let length = hypot(b.x - a.x, b.y - a.y)
        guard pixels < length else { return [] }
        let t = pixels / length
        var next = path
        next.insert(CGPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t), at: edge + 1)
        return next
    }

    /// 家具库统一使用 100 个画布单位每米。已摆放的家具按来源楼层的比例还原米数。
    static func furnitureMetres(_ furniture: ItemFurniture?, type: String, sourceScale: Double) -> CGSize {
        let sample = ItemDict.presetSize(type)
        let scale = furniture?.hasGeometry == true && sourceScale.isFinite && sourceScale > 0 ? sourceScale : 100
        func metres(_ v: Double?, _ fallback: CGFloat) -> CGFloat {
            guard let v, v.isFinite, v > 0 else { return fallback / 100 }
            return CGFloat(v / scale)
        }
        return CGSize(width: metres(furniture?.w, sample.width), height: metres(furniture?.h, sample.height))
    }

    struct TouchTarget {
        let room: Int64
        let index: Int
        let point: CGPoint
        let vertex: Bool
        let distance: CGFloat
    }

    /// 绘制时合并共墙上相同坐标。选择时保留两个房间的名称和边号。
    static func nearTargets(_ origin: CGPoint, rooms: RoomOutlines, radius: CGFloat, selecting: Bool) -> [TouchTarget] {
        var corners: [TouchTarget] = [], walls: [TouchTarget] = []
        for id in rooms.keys.sorted() {
            guard let p = rooms[id], p.count >= 3 else { continue }
            for i in p.indices {
                let d = hypot(origin.x - p[i].x, origin.y - p[i].y)
                if d < radius {
                    corners.append(TouchTarget(room: id, index: i, point: p[i], vertex: true, distance: d))
                }
                if !corners.isEmpty { continue }
                let hit = nearestOnSegment(origin, p[i], p[(i + 1) % p.count])
                if hit.dist < radius {
                    walls.append(TouchTarget(room: id, index: i, point: hit.point, vertex: false, distance: hit.dist))
                }
            }
        }
        let sorted = (corners.isEmpty ? walls : corners).sorted { $0.distance < $1.distance }
        if selecting { return sorted }
        var unique: [TouchTarget] = []
        for option in sorted {
            if !unique.contains(where: { hypot($0.point.x - option.point.x, $0.point.y - option.point.y) < 0.001 }) {
                unique.append(option)
            }
        }
        return unique
    }

    static func placementRooms(_ p: CGPoint, in rooms: RoomOutlines) -> [Int64] {
        rooms.compactMap { contains(p, $0.value) ? $0.key : nil }.sorted()
    }

    struct WallPlacement {
        let box: CGRect
        let distance: CGFloat
        let side: String
    }

    /// 每个方向只保留一个能容纳整个家具的贴墙位置。
    static func nearbyFurnitureWalls(_ rect: CGRect, _ room: [CGPoint]) -> [WallPlacement] {
        guard room.count >= 3, rect.width > 0, rect.height > 0 else { return [] }
        var horizontal: WallPlacement?
        var vertical: WallPlacement?
        func consider(_ best: inout WallPlacement?, _ side: String, dx: CGFloat = 0, dy: CGFloat = 0) {
            let distance = hypot(dx, dy)
            let next = rect.offsetBy(dx: dx, dy: dy)
            if distance < (best?.distance ?? .infinity), fits(next, room) {
                best = WallPlacement(box: next, distance: distance, side: side)
            }
        }
        for i in room.indices {
            let a = room[i], b = room[(i + 1) % room.count]
            if abs(a.x - b.x) < 0.001, max(a.y, b.y) > rect.minY, min(a.y, b.y) < rect.maxY {
                consider(&horizontal, "左", dx: a.x - rect.minX)
                consider(&horizontal, "右", dx: a.x - rect.maxX)
            }
            if abs(a.y - b.y) < 0.001, max(a.x, b.x) > rect.minX, min(a.x, b.x) < rect.maxX {
                consider(&vertical, "上", dy: a.y - rect.minY)
                consider(&vertical, "下", dy: a.y - rect.maxY)
            }
        }
        return [horizontal, vertical].compactMap { $0 }.sorted { $0.distance < $1.distance }
    }

    static func nearestFurnitureWall(_ rect: CGRect, _ room: [CGPoint]) -> WallPlacement? {
        nearbyFurnitureWalls(rect, room).first
    }

    static func furnitureOverlaps(_ box: CGRect, room: Int64, type: String, id: Int64?, in rows: [ItemFurniture]) -> [ItemFurniture] {
        guard room != 0, type != "地毯", !box.isEmpty else { return [] }
        return rows.filter { item in
            guard item.roomId == room, item.type != "地毯", item.id != id, let other = item.box else { return false }
            let overlap = other.intersection(box)
            return !overlap.isNull && overlap.width > 0.001 && overlap.height > 0.001
        }
    }

    static func resizeWall(_ p: [CGPoint], _ index: Int, pixels: CGFloat, fixedEnd: Bool) -> [CGPoint] {
        guard p.indices.contains(index), p.count >= 3, pixels.isFinite, pixels > 0 else { return [] }
        let n = p.count
        let a = p[fixedEnd ? (index + 1) % n : index]
        let to = fixedEnd ? index : (index + 1) % n
        let b = p[to]
        let length = hypot(b.x - a.x, b.y - a.y)
        guard length > 0.01 else { return [] }
        let rectangular =
            n == 4
            && p.indices.allSatisfy { i in
                let u = p[(i + 3) % 4], v = p[(i + 1) % 4], c = p[i]
                let dot = (u.x - c.x) * (v.x - c.x) + (u.y - c.y) * (v.y - c.y)
                return abs(dot) < 0.000001 * hypot(u.x - c.x, u.y - c.y) * hypot(v.x - c.x, v.y - c.y)
            }
        let follow = fixedEnd ? (index + n - 1) % n : (index + 2) % n
        var new = p
        let ratio = pixels / length - 1
        for i in p.indices where i == to || (rectangular && i == follow) {
            new[i] = CGPoint(x: p[i].x + (b.x - a.x) * ratio, y: p[i].y + (b.y - a.y) * ratio)
        }
        return new
    }

    static func moveCorner(_ p: [CGPoint], index i: Int, to point: CGPoint, rightAngle: Bool) -> [CGPoint] {
        guard p.indices.contains(i), p.count >= 3 else { return p }
        let prev = (i + p.count - 1) % p.count, next = (i + 1) % p.count
        let a = p[prev], b = p[next], c = p[i]
        var after = p
        after[i] = point
        if rightAngle {
            if abs(a.x - c.x) < 0.001 && abs(b.y - c.y) < 0.001 { after[prev].x = point.x; after[next].y = point.y }
            if abs(a.y - c.y) < 0.001 && abs(b.x - c.x) < 0.001 { after[prev].y = point.y; after[next].x = point.x }
        }
        return after
    }

    /// 相邻墙更长时保留两端原坐标，仅把共同区段投影到调整后的墙上。
    private static func sharedSections(_ old: [CGPoint], _ after: [CGPoint], _ other: [CGPoint]) -> [CGPoint]? {
        guard old.count == after.count else { return nil }
        var pins = [Int: CGPoint](), slots = [Int: [CGPoint]]()
        func pin(_ i: Int, _ point: CGPoint) -> Bool {
            if let existing = pins[i], !sameCG(existing, point, eps: 0.001) { return false }
            pins[i] = point
            return true
        }
        func distance(_ a: CGPoint, _ b: CGPoint) -> CGFloat { hypot(a.x-b.x, a.y-b.y) }
        for i in old.indices {
            let j = (i+1) % old.count
            let a = old[i], b = old[j], u = after[i], v = after[j]
            func normal(_ p: CGPoint) -> CGFloat { (b.x-a.x)*(p.y-a.y)-(b.y-a.y)*(p.x-a.x) }
            if abs(normal(u))+abs(normal(v)) < 1e-6 { continue }
            func project(_ p: CGPoint) -> CGPoint {
                let t = distance(p,a)/distance(a,b)
                return CGPoint(x: u.x+(v.x-u.x)*t, y: u.y+(v.y-u.y)*t)
            }
            for k in other.indices {
                let l = (k+1)%other.count
                let c = other[k], d = other[l]
                guard let hit = segOverlap(a,b,c,d) else { continue }
                if slots[k] != nil { return nil }
                let (left,right) = distance(hit.s,c) < distance(hit.t,c) ? (hit.s,hit.t) : (hit.t,hit.s)
                let start = project(left), end = project(right)
                var added = [CGPoint]()
                if sameCG(left,c,eps: 0.001) {
                    if !pin(k,start) { return nil }
                } else if !sameCG(left,start,eps: 0.001) { added += [left,start] }
                if sameCG(right,d,eps: 0.001) {
                    if !pin(l,end) { return nil }
                } else if !sameCG(right,end,eps: 0.001) { added += [end,right] }
                slots[k] = added
            }
        }
        return other.indices.flatMap { [pins[$0] ?? other[$0]] + (slots[$0] ?? []) }
    }

    static func edit(
        _ outlines: RoomOutlines, id: Int64, after: [CGPoint],
        isolated: Bool = false, dragging: Bool = false, normalOnly: Bool = false, connectSections: Bool = false
    ) -> ItemPlanEdit {
        guard let old = outlines[id] else { return ItemPlanEdit(changes: [:], valid: false) }
        var result = ItemPlanEdit(changes: [id: after])
        var partial = Set<Int64>()
        var pending: [Int64: [Int: CGPoint]] = [:]
        func equal(_ a: CGPoint, _ b: CGPoint) -> Bool { sameCG(a, b, eps: 0.001) }
        func moved(_ i: Int) -> Bool { old.count != after.count || old[i] != after[i] }
        for i in old.indices {
            let j = (i + 1) % old.count
            if !moved(i) && !moved(j) { continue }
            if normalOnly && after.count == old.count {
                let edge = CGPoint(x: old[j].x-old[i].x, y: old[j].y-old[i].y)
                let delta = CGPoint(x: after[i].x-old[i].x, y: after[i].y-old[i].y)
                if abs(edge.x*delta.y-edge.y*delta.x) <= 1e-6 { continue }
            }
            var matches = [(Int64, Int, Int)]()
            for (other, p) in outlines where other != id {
                for k in p.indices {
                    let l = (k + 1) % p.count
                    if equal(old[i], p[k]) && equal(old[j], p[l]) {
                        matches.append((other, k, l))
                    } else if equal(old[i], p[l]) && equal(old[j], p[k]) {
                        matches.append((other, l, k))
                    } else if segOverlap(old[i], old[j], p[k], p[l]) != nil {
                        partial.insert(other)
                        result.review.insert(other)
                    }
                }
            }
            if isolated || after.count != old.count || matches.count > 1 {
                result.review.formUnion(matches.map { $0.0 })
            } else if let (other, x, y) = matches.first {
                func link(_ k: Int, _ index: Int) {
                    guard moved(index) else { return }
                    var point = after[index]
                    if normalOnly, let prior = pending[other]?[k] ?? outlines[other]?[k] {
                        if old[i].x == old[j].x { point.y = prior.y } else { point.x = prior.x }
                    }
                    pending[other,default: [:]][k] = point
                }
                link(x,i)
                link(y,j)
            }
        }
        for (other, links) in pending where !result.review.contains(other) {
            guard var points = outlines[other] else { continue }
            for (k, point) in links { points[k] = point }
            result.changes[other] = points
        }
        if connectSections && !isolated && !dragging && old.count == after.count {
            for other in partial {
                guard let outline = outlines[other], let next = sharedSections(old,after,outline) else {
                    result.valid = false
                    return result
                }
                if outline != next { result.changes[other] = next }
            }
        }
        if result.changes.count > 2 { result.review.formUnion(result.changes.keys.filter { $0 != id }) }
        if dragging { return result }
        for (key, p) in result.changes {
            if badWall(p) != nil || signedArea(p) * signedArea(outlines[key] ?? []) <= 0 {
                result.valid = false
                break
            }
            for (other, q) in outlines where key != other && overlaps(p, result.changes[other] ?? q) {
                result.overlaps.insert(other)
            }
        }
        return result
    }

    static func pin(_ relative: ItemPoint, in shape: [CGPoint]) -> CGPoint? {
        guard (0...1).contains(relative.x), (0...1).contains(relative.y) else { return nil }
        let box = polyBBox(shape)
        let p = CGPoint(x: box.minX + box.width * relative.x, y: box.minY + box.height * relative.y)
        return contains(p, shape) ? p : nil
    }

    /// 旧中心值曾由客户端自动填入，无法判断是否为真实位置。
    static func historical(_ row: ItemRow?, in shape: [CGPoint]) -> ItemPoint? {
        guard let row, row.markSource == nil, shape.count >= 3, let x = row.relX, let y = row.relY,
            x != 0.5 || y != 0.5
        else { return nil }
        let relative = ItemPoint(x: x, y: y)
        return pin(relative, in: shape) == nil ? nil : relative
    }

    /// 未标点只能定位到整个区域，不能把区域中心画成物品图钉。
    static func anchor(
        _ item: ItemFloorItem, rooms: RoomOutlines, furniture: [ItemFurniture],
        boxes: [Int64: CGRect]
    ) -> (point: CGPoint, level: String)? {
        let cabinet = furniture.first { $0.id == item.furnitureId }
        if item.furnitureId != nil && cabinet == nil { return nil }
        let roomId = cabinet == nil ? item.roomId : cabinet?.roomId
        guard let roomId, let poly = rooms[roomId], poly.count >= 3 else { return nil }
        let box = cabinet.flatMap { boxes[$0.id] }.flatMap { fits($0, poly) ? $0 : nil }
        if (cabinet == nil || box != nil), item.markSource == "MANUAL", let x = item.relX, let y = item.relY,
            let point = pin(ItemPoint(x: x, y: y), in: box.map(corners) ?? poly)
        {
            return (point, "point")
        }
        if let box { return (CGPoint(x: box.midX, y: box.midY), "furniture") }
        return (interiorPoint(poly), "room")
    }
}

extension ItemGeometry {
    static func labelPoint(_ p: [CGPoint], avoiding boxes: [CGRect]) -> CGPoint {
        let bounds = polyBBox(p)
        let center = CGPoint(x: bounds.midX, y: bounds.midY)
        let nearby = boxes.filter { $0.intersects(bounds) }
        var best = p.first ?? center
        var distance = CGFloat.greatestFiniteMagnitude
        for y in 1...7 {
            for x in 1...7 {
                let v = CGPoint(
                    x: bounds.minX + CGFloat(x) * bounds.width / 8,
                    y: bounds.minY + CGFloat(y) * bounds.height / 8)
                guard contains(v, p) else { continue }
                let penalty = nearby.contains(where: { $0.contains(v) }) ? bounds.width + bounds.height : 0
                let score = hypot(v.x - center.x, v.y - center.y) + penalty
                if score < distance { best = v; distance = score }
            }
        }
        return best
    }
}

struct ItemMapPin {
    let item: Int64
    let furniture: Int64?
    let point: CGPoint
    let title: String
}

extension ItemGeometry {
    /// 优先使用重心。凹多边形的重心可能在室外，改取内部最长水平截线的中点。
    static func interiorPoint(_ p: [CGPoint]) -> CGPoint {
        guard p.count >= 3 else { return p.first ?? .zero }
        let center = centroid(p)
        if pointInPoly(center, p), !onBoundary(center, p) { return center }
        let rows = Set(p.map(\.y)).sorted()
        var best = p[0]
        var length: CGFloat = 0
        for (u, v) in zip(rows, rows.dropFirst()) {
            let y = (u + v) / 2
            var crossings: [CGFloat] = []
            for i in p.indices {
                let a = p[i], b = p[(i + 1) % p.count]
                guard (a.y > y) != (b.y > y) else { continue }
                crossings.append(a.x + (b.x - a.x) * (y - a.y) / (b.y - a.y))
            }
            crossings.sort()
            for i in stride(from: 1, to: crossings.count, by: 2) {
                let w = crossings[i] - crossings[i - 1]
                if w > length {
                    length = w
                    best = CGPoint(x: crossings[i - 1] + w / 2, y: y)
                }
            }
        }
        return best
    }

    /// 显示和命中共用同一个聚合结果。只允许同一个柜子内的点合并。
    static func pinGroups(_ pins: [ItemMapPin], radius: CGFloat) -> [[ItemMapPin]] {
        var groups: [[ItemMapPin]] = []
        for pin in pins.sorted(by: { $0.item < $1.item }) {
            if let cabinet = pin.furniture,
                let i = groups.firstIndex(where: { group in
                    guard let first = group.first, first.furniture == cabinet else { return false }
                    return hypot(first.point.x - pin.point.x, first.point.y - pin.point.y) < radius
                })
            {
                groups[i].append(pin)
            } else {
                groups.append([pin])
            }
        }
        return groups
    }

    static func caption(_ name: String, width: CGFloat, font: CGFloat) -> String {
        guard width.isFinite, width >= font, font > 0 else { return "" }
        let count = Int(min(width / font, CGFloat(name.count + 1)))
        if name.count <= count { return name }
        return count < 2 ? "" : String(name.prefix(count - 1)) + "…"
    }

    static func cabinetTitle(_ box: CGRect, avoiding points: [CGPoint]) -> CGPoint? {
        guard box.height >= 16 else { return nil }
        for y in [box.midY, box.minY + 8, box.maxY - 8] {
            if points.allSatisfy({ abs($0.y - y) >= 20 }) { return CGPoint(x: box.midX, y: y) }
        }
        return nil
    }

    static func roomTitle(_ polygon: [CGPoint], avoiding boxes: [CGRect], size: CGSize) -> CGPoint? {
        let bounds = polyBBox(polygon)
        guard size.width > 0, size.height > 0, size.width <= bounds.width, size.height <= bounds.height else { return nil }
        let nearby = boxes.filter { $0.intersects(bounds) }
        let dx = bounds.width - size.width
        let dy = bounds.height - size.height
        for offset in captionOffsets {
            let x = bounds.midX + offset.x * dx
            let y = bounds.midY + offset.y * dy
            let box = CGRect(x: x - size.width / 2, y: y - size.height / 2, width: size.width, height: size.height)
            if !nearby.contains(where: { $0.intersects(box) }) && fits(box, polygon) { return CGPoint(x: x, y: y) }
        }
        return nil
    }

    private static let captionOffsets: [CGPoint] = {
        var points: [CGPoint] = []
        for y in -4...4 {
            for x in -4...4 { points.append(CGPoint(x: CGFloat(x) / 8, y: CGFloat(y) / 8)) }
        }
        return points.sorted { hypot($0.x, $0.y) < hypot($1.x, $1.y) }
    }()
}
