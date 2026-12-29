import Foundation

/// 物件的抽样和实际位置分开。旋转或分屏只重排当前批次，手动换一批时至少摆一件。
struct WindowSlot: Equatable {
    let left: Bool
    let u: CGFloat
    let v: CGFloat
    let angle: Int

    static func sample(minimum: Int = 0, draw: () -> Double = { Double.random(in: 0..<1) }) -> [Self] {
        let roll = draw()
        let count = roll < 0.15 ? 0 : (roll < 0.5 ? 1 : (roll < 0.87 ? 2 : 3))
        let first = draw() < 0.5
        return (0..<max(minimum, count)).map { i in
            let u = CGFloat(0.22 + draw() * 0.56)
            let v = CGFloat(0.12 + draw() * 0.76)
            return WindowSlot(left: i.isMultiple(of: 2) ? first : !first, u: u, v: v,
                              angle: Int((draw() * 60 - 30).rounded()))
        }
    }
}

struct WindowObject: Identifiable, Equatable {
    let id: String
    let art: String
    let label: String
    let path: String
    var photo: String? = nil

    var kind: String { String(id.prefix(while: { $0 != ":" })) }

    var scale: CGFloat {
        switch kind {
        case "journal": return 1
        case "record": return 0.98
        case "recipe": return 0.94
        case "photo": return 0.88
        case "cup": return 0.83
        case "envelope": return 0.8
        case "note": return 0.75
        case "phone": return 0.72
        case "fruit": return 0.7
        case "bookmark": return 0.65
        case "leaf": return 0.58
        default: return 0.85
        }
    }

    /// 透明边缘的补偿比例取自 Web WindowDesk.vue。
    var ink: (CGFloat, CGFloat) {
        switch art {
        case "bookmark": return (12, 30)
        case "coffee": return (41, 41)
        case "tea": return (37, 37)
        case "envelope": return (40, 46)
        case "fruit": return (34, 36)
        case "fruit-peach": return (36, 41)
        case "fruit-pear": return (32, 33)
        case "journal", "journal-linen": return (27, 43)
        case "journal-floral": return (28, 43)
        case "leaf-autumn": return (42, 44)
        case "leaf-spring": return (23, 31)
        case "leaf-summer": return (37, 39)
        case "leaf-winter": return (28, 35)
        case "note": return (37, 51)
        case "note-grid": return (34, 46)
        case "note-sage": return (36, 50)
        case "phone": return (21, 35)
        case "photo": return (42, 61)
        case "recipe": return (38, 46)
        case "record": return (36, 51)
        default: return (40, 50)
        }
    }
}

struct WindowSeat: Identifiable, Equatable {
    let item: WindowObject
    var center: CGPoint
    let size: CGFloat
    let hitWidth: CGFloat
    let angle: Int
    var left: Bool

    var id: String { item.id }
    var cropped: Bool { hitWidth < size }
    var shift: CGFloat {
        guard cropped else { return 0 }
        let (normal, tilted) = item.ink
        let ratio = min(1, CGFloat(abs(angle)) / 30)
        let ink = (normal + (tilted - normal) * ratio) * size / 100
        return (left ? 1 : -1) * (hitWidth / 2 - ink)
    }

    func moved(to point: CGPoint, in bounds: CGSize) -> Self {
        var next = self
        next.left = point.x < bounds.width / 2
        let half = hitWidth / 2
        let edge = next.left ? half : bounds.width - half
        next.center.x = cropped ? edge : min(bounds.width - half, max(half, point.x))
        next.center.y = min(bounds.height - size / 2, max(size / 2, point.y))
        return next
    }

    static func allowsMobileShelf(_ path: String) -> Bool {
        let page = String(path.prefix { $0 != "?" && $0 != "#" })
        return [
            "/home", "/more", "/me", "/plan", "/task", "/wish", "/points", "/achievements",
            "/weather", "/announcement", "/member", "/shared", "/notification", "/notifications", "/recycle",
            "/health", "/book", "/iot", "/kitchen", "/kitchen/ingredients", "/album", "/blog",
            "/diary", "/library", "/music", "/cinema", "/tools", "/help"
        ].contains(page)
    }

    static func mobile(_ items: [WindowObject], plan: [WindowSlot], bounds: CGSize) -> [Self] {
        guard bounds.width <= bounds.height, bounds.height >= 360 else { return [] }
        let edge = min(44, max(28, (bounds.width * 0.045).rounded()))
        return arrange(items, plan: plan, bounds: bounds, margin: 0).map { seat in
            let x = seat.left ? edge / 2 : bounds.width - edge / 2
            return Self(item: seat.item, center: CGPoint(x: x, y: seat.center.y), size: seat.size,
                        hitWidth: edge, angle: seat.angle, left: seat.left)
        }
    }

    static func arrange(_ items: [WindowObject], plan: [WindowSlot], bounds: CGSize, margin: CGFloat,
                        withinMargin: Bool = false) -> [Self] {
        let w = bounds.width
        let h = bounds.height
        guard w >= 320, h >= 220, !withinMargin || margin >= 44 else { return [] }
        let peek = withinMargin ? 0 : min(44, max(28, w * 0.045))
        let room = min(w / 2, max(44, margin + peek))
        var result: [Self] = []
        for item in items {
            guard result.count < plan.count else { break }
            let slot = plan[result.count]
            let desired = min(480, max(180, h * 381 / 914)) * item.scale
            let rad = CGFloat(slot.angle) * .pi / 180
            let spread = abs(cos(rad)) + abs(sin(rad))
            let size = min(desired, max(desired * 0.7, (room - 12) / spread)).rounded()
            let radius = ceil(size / 2 * spread) + 5
            let cropped = room < radius * 2
            let hit = cropped ? min(size, room) : size
            guard hit >= 44 else { continue }
            let inset = cropped ? hit / 2 : radius
            let near = 0.14 + slot.u * 0.1
            let bands: [CGFloat] = [near, 1 - near, 0.32, 0.68, 0.08, 0.92, 0.5]
            place: for left in [slot.left, !slot.left] {
                let x = left ? inset : w - inset
                for band in bands {
                    let y = h * (slot.v < 0.5 ? band : 1 - band)
                    guard y - radius >= 6, y + radius <= h - (left ? 12 : 86) else { continue }
                    let overlaps = result.contains { seat in
                        abs(seat.center.x - x) < (seat.hitWidth + hit) / 2 + 8 &&
                        abs(seat.center.y - y) < (seat.size + size) * 0.68 + 12
                    }
                    guard !overlaps else { continue }
                    result.append(Self(item: item, center: CGPoint(x: x, y: y), size: size,
                                       hitWidth: hit, angle: slot.angle, left: left))
                    break place
                }
            }
        }
        return result
    }
}
