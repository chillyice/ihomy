import SwiftUI

struct ItemRectangle {
    let path: [CGPoint]
    let width: Double
    let depth: Double
    let fixedRight: Bool
    let fixedBottom: Bool

    init?(_ rooms: RoomOutlines, id: Int64, scale: Double) {
        guard let points = rooms[id], points.count == 4, scale > 0, Set(points.map(\.x)).count == 2,
              Set(points.map(\.y)).count == 2, ItemGeometry.badWall(points) == nil else { return nil }
        let box = ItemGeometry.polyBBox(points)
        let all = ItemGeometry.polyBBox(rooms.values.flatMap { $0 })
        func fixed(_ x: Bool) -> Bool {
            var low = 0, high = 0
            let min = x ? box.minX : box.minY
            for i in points.indices {
                let a = points[i], b = points[(i+1)%4]
                if (x ? a.x != b.x : a.y != b.y) { continue }
                for (other,p) in rooms where other != id {
                    for j in p.indices {
                        let u = p[j], v = p[(j+1)%p.count]
                        guard ItemGeometry.segOverlap(a,b,u,v) != nil else { continue }
                        func same(_ l: CGPoint,_ r: CGPoint) -> Bool { ItemGeometry.sameCG(l,r,eps: 0.001) }
                        let score = (same(a,u) && same(b,v)) || (same(a,v) && same(b,u)) ? 2 : 1
                        if (x ? a.x : a.y) == min { low += score } else { high += score }
                    }
                }
            }
            return low == high ? (x ? box.midX > all.midX : box.midY > all.midY) : low > high
        }
        path = points
        width = box.width/scale
        depth = box.height/scale
        fixedRight = fixed(true)
        fixedBottom = fixed(false)
    }

    func size(_ w: Double, _ h: Double, scale: Double, right: Bool, bottom: Bool) -> [CGPoint] {
        let box = ItemGeometry.polyBBox(path)
        let dx = w == width ? 0 : w*scale-box.width
        let dy = h == depth ? 0 : h*scale-box.height
        return path.map { p in
            var point = p
            if right && p.x == box.minX { point.x -= dx }
            if !right && p.x == box.maxX { point.x += dx }
            if bottom && p.y == box.minY { point.y -= dy }
            if !bottom && p.y == box.maxY { point.y += dy }
            return point
        }
    }
}

struct ItemRectanglePanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let room: ItemRoom
    let frame: ItemRectangle
    let saved: () -> Void
    @State private var width = ""
    @State private var depth = ""
    @State private var right = false
    @State private var bottom = false
    @State private var cm = false
    @State private var single = false

    private var shape: [CGPoint] {
        guard let w = ItemGeometry.metres(width,cm: cm), let h = ItemGeometry.metres(depth,cm: cm) else { return [] }
        let x = width == ItemGeometry.measure(frame.width*(cm ? 100 : 1)) ? frame.width : w
        let y = depth == ItemGeometry.measure(frame.depth*(cm ? 100 : 1)) ? frame.depth : h
        return frame.size(x,y,scale: store.floorScale,right: right,bottom: bottom)
    }

    var body: some View {
        let after = shape
        let edit = ItemGeometry.edit(store.outlines,id: room.id,after: after,isolated: single,normalOnly: true)
        let furniture = store.floorPlan?.safeFurnitures ?? []
        let outside = furniture.filter { f in
            guard let box = f.box, let roomId = f.roomId, let new = edit.changes[roomId],let old = store.outlines[roomId] else { return false }
            return ItemGeometry.fits(box,old) && !ItemGeometry.fits(box,new)
        }
        ItemPlanPanel(store: store,title: room.displayName,confirm: "应用尺寸",
                      disabled: !edit.valid || after == frame.path || !outside.isEmpty || after.isEmpty,apply: {
            Task {
                if await store.adjustRoom(room.id,shape: after,isolated: single,normalOnly: true) {
                    dismiss()
                    saved()
                }
            }
        }) {
            ItemShapePreview(paths: [after.isEmpty ? frame.path : after] + edit.changes.filter { $0.key != room.id }.map(\.value),
                             invalid: !edit.valid)
            controls
            if edit.valid && !after.isEmpty {
                ForEach(store.floorPlan?.safeRooms ?? []) { r in
                    if let new = edit.changes[r.id], let old = store.outlines[r.id] {
                        let d = store.floorScale * store.floorScale
                        Text(r.displayName + String(format: "   %.2f → %.2f m²",ItemGeometry.area(old)/d,ItemGeometry.area(new)/d))
                            .font(.subheadline.monospacedDigit())
                    }
                }
                if !outside.isEmpty { Text("请先移动越界家具 · " + outside.map(\.displayName).joined(separator: "、")) }
                if !edit.review.isEmpty || !edit.overlaps.isEmpty { Text("有部分共边、分离或重叠，应用前将再次确认。").font(.footnote) }
            } else { Text("请检查尺寸，避免轮廓自交或反向。") }
        }
        .onAppear {
            width = ItemGeometry.measure(frame.width)
            depth = ItemGeometry.measure(frame.depth)
            right = frame.fixedRight
            bottom = frame.fixedBottom
        }
    }

    @ViewBuilder private var controls: some View {
        Picker("单位",selection: $cm) {
            Text("米").tag(false)
            Text("厘米").tag(true)
        }.pickerStyle(.segmented).onChange(of: cm) { old,new in
            let factor = new ? 100.0 : 1.0
            width = ItemGeometry.measure((ItemGeometry.metres(width,cm: old) ?? frame.width)*factor)
            depth = ItemGeometry.measure((ItemGeometry.metres(depth,cm: old) ?? frame.depth)*factor)
        }
        ItemMeasureInput(title: "宽度",value: $width,unit: cm ? "cm" : "m")
        ItemMeasureInput(title: "进深",value: $depth,unit: cm ? "cm" : "m")
        HStack {
            Button(right ? "固定右边" : "固定左边") { right.toggle() }
            Spacer()
            Button(bottom ? "固定下边" : "固定上边") { bottom.toggle() }
        }.frame(minHeight: 44)
        Picker("共墙",selection: $single) {
            Text("联动完整共墙").tag(false)
            Text("仅改本间").tag(true)
        }.pickerStyle(.segmented)
    }
}
