import SwiftUI

/// WebKit 不可用时用同一楼层的轮廓和家具生成可旋转的剖切视图。
/// 角度、反向拖动、按键步长与 scene/renderer.js 共用同一约定。
struct ItemSceneOrbit: Equatable {
    var spin: CGFloat = 0
    var elevation: CGFloat = 68.5
    var zoom: CGFloat = 1
    var focus: CGPoint?

    func moved(_ offset: CGSize = .zero, magnification: CGFloat = 1) -> Self {
        Self(spin: spin - offset.width * 0.44,
             elevation: min(90, max(24, elevation + offset.height * 0.29)),
             zoom: min(5, max(0.48, zoom * magnification)), focus: focus)
    }

    mutating func locate(_ point: CGPoint) {
        focus = point
        zoom = 1.46
        elevation = max(elevation, 58)
    }

    mutating func apply(_ action: String) {
        switch action {
        case "reset": self = Self()
        case "left": spin -= 30
        case "right": spin += 30
        case "flat":
            if elevation > 88 { elevation = 48; spin = 33 }
            else { elevation = 90; spin = 0 }
        case "in": self = moved(magnification: 1.185)
        case "out": self = moved(magnification: 0.845)
        default: break
        }
    }
}

struct ItemSceneFrame {
    private let ca, sa, ce, se, scale, unit, distance: CGFloat
    private let origin, center: CGPoint

    init(_ view: ItemSceneOrbit, size: CGSize, bounds: CGRect, scale: Double) {
        let a = view.spin * .pi / 180, b = view.elevation * .pi / 180
        ca = cos(a); sa = sin(a); ce = cos(b); se = sin(b)
        let space = bounds.isNull ? CGRect(x: 0, y: 0, width: 1, height: 1) : bounds
        unit = max(0.01, CGFloat(scale))
        let w = abs(ca) * space.width + abs(sa) * space.height
        let h = (abs(sa) * space.width + abs(ca) * space.height) * se + 1.16 * unit * ce
        let margin = min(3.8 * unit, max(0.45 * unit, max(space.width, space.height) * (size.width <= 680 ? 0.147 : 0.094)))
        let fit = min(max(1, size.width) / (w + margin), max(1, size.height) / (h + margin),
                      max(96, size.height - 56) / (h + 0.33 * unit))
        self.scale = fit * view.zoom
        distance = 3.5 * max(17 * unit, space.width + space.height)
        origin = CGPoint(x: size.width / 2, y: size.height / 2)
        let middle = CGPoint(x: space.midX, y: space.midY)
        let focus = view.focus ?? middle
        center = CGPoint(x: middle.x + 0.68 * (focus.x - middle.x), y: middle.y + 0.68 * (focus.y - middle.y))
    }

    func depth(_ point: CGPoint) -> CGFloat {
        (point.x - center.x) * sa + (point.y - center.y) * ca
    }

    func screen(_ point: CGPoint, _ height: CGFloat = 0) -> CGPoint {
        let horizontal = (point.x - center.x) * ca - (point.y - center.y) * sa
        let heightFromCenter = (height - 0.32) * unit
        let y = depth(point)
        let k = scale / max(0.1, 1 - (y * ce + heightFromCenter * se) / distance)
        return CGPoint(x: origin.x + horizontal * k, y: origin.y + (y * se - heightFromCenter * ce) * k)
    }

    func device(_ device: ItemPlanDevice, in rooms: RoomOutlines) -> CGPoint? {
        guard let id = device.roomId, let path = rooms[id], path.count >= 3,
              let x = device.x, let y = device.y, (0...1).contains(x), (0...1).contains(y) else { return nil }
        let box = ItemGeometry.polyBBox(path)
        let point = CGPoint(x: box.minX + x * box.width, y: box.minY + y * box.height)
        guard ItemGeometry.contains(point, path) else { return nil }
        return screen(point, CGFloat(min(1.05, max(0.15, device.height ?? 1.05))))
    }
}

struct ItemSceneSketch: View {
    let plan: ItemFloorPlanResponse
    let outlines: RoomOutlines
    let target: ItemSceneProjection.Target?
    let devices: [ItemPlanDevice]
    let night, locked, pins: Bool
    let selected, roomId: Int64?
    let action: String
    let sequence: Int
    let pick: (String, Int64) -> Void

    @State private var orbit = ItemSceneOrbit()
    @State private var saved: ItemSceneOrbit?
    @GestureState private var drag = CGSize.zero
    @GestureState private var pinch: CGFloat = 1

    private var bounds: CGRect {
        outlines.values.reduce(CGRect.null) { area, path in
            path.count < 3 ? area : area.union(ItemGeometry.polyBBox(path))
        }
    }

    var body: some View {
        let view = locked ? orbit : orbit.moved(drag, magnification: pinch)
        GeometryReader { geo in
            let frame = ItemSceneFrame(view, size: geo.size, bounds: bounds,
                                       scale: plan.scaleValue)
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    draw(&context, frame: frame, size: size)
                }
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 4)
                    .updating($drag) { value, live, _ in if !locked { live = value.translation } }
                    .onEnded { value in if !locked && pinch == 1 { orbit = orbit.moved(value.translation) } })
                .simultaneousGesture(MagnifyGesture()
                    .updating($pinch) { value, live, _ in if !locked { live = value.magnification } }
                    .onEnded { value in if !locked { orbit = orbit.moved(magnification: value.magnification) } })
                .simultaneousGesture(SpatialTapGesture().onEnded { tap in
                    guard !locked, target == nil, !devices.isEmpty else { return }
                    for room in plan.safeRooms {
                        guard let points = outlines[room.id], points.count >= 3 else { continue }
                        if ItemGeometry.contains(tap.location, points.map { frame.screen($0) }) {
                            pick("room", room.id)
                            return
                        }
                    }
                })
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("简化立体户型图")
                .accessibilityValue("水平 \(Int(view.spin.rounded())) 度，俯角 \(Int(view.elevation.rounded())) 度")
                .accessibilityIdentifier("item.scene.sketch")

                if target == nil {
                    ForEach(devices) { device in
                        if (pins || device.id == selected), (roomId == nil || device.roomId == roomId),
                           let point = frame.device(device, in: outlines),
                           CGRect(origin: .zero, size: geo.size).contains(point) {
                            Button { pick("device", device.id) } label: {
                                Image(systemName: device.lit ? "lightbulb.fill" : "circle.fill")
                                    .foregroundStyle(device.lit ? Color.yellow : Color.white)
                                    .padding(7).background(device.id == selected ? Color.accentColor : Color.black.opacity(0.75), in: Circle())
                                    .frame(width: 44, height: 44).contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(device.name)，\(device.caption)")
                            .position(point)
                        }
                    }
                }
            }
        }
        .onChange(of: target?.point, initial: true) { _, point in
            if let point {
                if saved == nil { saved = orbit }
                orbit.locate(point)
            } else if let saved {
                orbit = saved
                self.saved = nil
            }
        }
        .onChange(of: sequence) { _, _ in if !locked { orbit.apply(action) } }
    }

    private func draw(_ context: inout GraphicsContext, frame: ItemSceneFrame, size: CGSize) {
        let background = night ? Color(red: 0.095, green: 0.13, blue: 0.2) : Color(red: 0.94, green: 0.93, blue: 0.89)
        let wall = night ? Color(red: 0.41, green: 0.45, blue: 0.53) : Color(red: 0.97, green: 0.95, blue: 0.9)
        let edge = night ? Color.white.opacity(0.48) : Color.black.opacity(0.28)
        let lightRooms = Set((target == nil ? devices : []).filter { $0.domain == "light" && $0.lit }.compactMap(\.roomId))
        let accent = Color(red: 0.98, green: 0.49, blue: 0.15)
        context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(background))

        func face(_ vertices: [CGPoint]) -> Path {
            var path = Path()
            path.addLines(vertices)
            path.closeSubpath()
            return path
        }

        // 远侧墙保留高度，近侧墙剖切至踢脚线，避免挡住家具和定位点。
        var walls: [(CGFloat, Path)] = []
        for room in plan.safeRooms {
            guard let points = outlines[room.id], points.count >= 3 else { continue }
            let floor = face(points.map { frame.screen($0) })
            let lit = lightRooms.contains(room.id)
            let wood = night ? Color(red: 0.25, green: 0.27, blue: 0.34) : Color(red: 0.82, green: 0.73, blue: 0.62)
            context.fill(floor, with: .color(wood))
            if lit {
                let glow = Gradient(colors: [.orange.opacity(night ? 0.7 : 0.4), .yellow.opacity(0.1)])
                let box = floor.boundingRect
                let center = CGPoint(x: box.midX, y: box.midY)
                context.fill(floor, with: .radialGradient(glow, center: center, startRadius: 0,
                                                          endRadius: max(1, max(box.width, box.height) * 0.62)))
            }
            if room.id == roomId || (target?.level == "room" && target?.room == room.id) {
                context.fill(floor, with: .color(accent.opacity(0.25)))
                context.stroke(floor, with: .color(accent), lineWidth: 4)
            }
            let clockwise = ItemGeometry.signedArea(points) > 0
            for index in points.indices {
                let p = points[index], q = points[(index + 1) % points.count]
                let a = frame.screen(p), b = frame.screen(q)
                let height: CGFloat = (b.x > a.x) == clockwise ? 0.96 : 0.075
                let side = face([a, b, frame.screen(q, height), frame.screen(p, height)])
                walls.append(((frame.depth(p) + frame.depth(q)) / 2, side))
            }
        }
        for (_, side) in walls.sorted(by: { $0.0 < $1.0 }) {
            context.fill(side, with: .color(wall))
            context.stroke(side, with: .color(edge), lineWidth: 0.9)
        }

        let blocks: [(id: Int64, box: CGRect, depth: CGFloat)] = plan.safeFurnitures.compactMap { item in
            guard let box = item.box, let room = item.roomId, outlines[room] != nil else { return nil }
            return (item.id, box, frame.depth(CGPoint(x: box.midX, y: box.midY)))
        }
        for block in blocks.sorted(by: { $0.depth < $1.depth }) {
            let corners = ItemGeometry.corners(block.box)
            let bottom = corners.map { frame.screen($0) }
            let top = corners.map { frame.screen($0, 0.62) }
            let lid = face(top)
            let color = night ? Color(red: 0.48, green: 0.42, blue: 0.38) : Color(red: 0.72, green: 0.52, blue: 0.35)
            for i in corners.indices {
                let j = (i + 1) % corners.count
                guard bottom[i].x > bottom[j].x else { continue }
                let side = face([bottom[i], bottom[j], top[j], top[i]])
                context.fill(side, with: .color(color))
                context.fill(side, with: .color(.black.opacity(i.isMultiple(of: 2) ? 0.14 : 0.29)))
                context.stroke(side, with: .color(edge), lineWidth: 0.7)
            }
            context.fill(lid, with: .color(color))
            if target?.level == "furniture", target?.cabinet == block.id {
                context.stroke(lid, with: .color(accent), lineWidth: 3)
            } else {
                context.stroke(lid, with: .color(edge), lineWidth: 0.7)
            }
        }
        if let target, target.level == "point" {
            let point = frame.screen(target.point, target.cabinet == nil ? 0.02 : 0.65)
            let ring = Path(ellipseIn: CGRect(x: point.x - 9, y: point.y - 9, width: 18, height: 18))
            context.fill(ring, with: .color(accent))
            context.stroke(ring, with: .color(.white), lineWidth: 3)
        }
    }
}
