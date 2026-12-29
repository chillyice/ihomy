import SwiftUI

struct ItemPlanInspector: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let target: ItemInspection
    @State private var edge: Int?
    @State private var vertex: Int?
    @State private var value = ""
    @State private var fixedEnd = false
    @State private var isolated = false
    @State private var insert = false
    @State private var cornerAt = ""
    @State private var cm = false
    @State private var adjust = 0
    @State private var dx = 0.0
    @State private var dy = 0.0
    @State private var roomName = ""
    @State private var addItem = false
    @State private var roomFinish = false
    @State private var dimensions = false

    private var room: ItemRoom? { store.floorPlan?.safeRooms.first { $0.id == target.room } }
    private var path: [CGPoint] { store.outlines[target.room] ?? [] }
    private var single: Bool { isolated || insert || adjust == 2 || (edge == nil && vertex == nil) }
    private var label: String {
        if let edge { return "墙边 \(edge+1)" }
        if let vertex { return "拐角 \(vertex+1)" }
        return room?.displayName ?? "房间"
    }

    private func length(_ i: Int) -> Double {
        guard path.indices.contains(i) else { return 0 }
        let a = path[i], b = path[(i + 1) % path.count]
        return Double(hypot(a.x - b.x, a.y - b.y)) / store.floorScale
    }

    private var after: [CGPoint] {
        let p = path
        if let i = edge, p.indices.contains(i) {
            if insert {
                guard let m = ItemGeometry.metres(cornerAt) else { return [] }
                return ItemGeometry.insertCorner(p, edge: i, pixels: m * store.floorScale)
            }
            guard let m = ItemGeometry.metres(value, cm: cm) else { return [] }
            return ItemGeometry.resizeWall(p, i, pixels: m * store.floorScale, fixedEnd: fixedEnd)
        }
        let x = dx * store.floorScale, y = dy * store.floorScale
        if let i = vertex, p.indices.contains(i) {
            if adjust == 2 { var shape = p; shape.remove(at: i); return shape }
            let point = CGPoint(x: p[i].x + x, y: p[i].y + y)
            return ItemGeometry.moveCorner(p, index: i, to: point, rightAngle: adjust == 0)
        }
        return p.map { CGPoint(x: $0.x + x, y: $0.y + y) }
    }

    private var fixed: CGPoint? {
        guard !path.isEmpty else { return nil }
        if insert, let edge { return after.indices.contains(edge + 1) ? after[edge + 1] : nil }
        if let edge { return path[(edge + (fixedEnd ? 1 : 0)) % path.count] }
        if let vertex, adjust != 2, after.indices.contains(vertex) { return after[vertex] }
        return nil
    }

    private func select(_ idx: Int?, corner: Int? = nil) {
        edge = idx
        vertex = corner
        dx = 0
        dy = 0
        insert = false
        adjust = 0
        if let idx {
            value = ItemGeometry.measure(length(idx) * (cm ? 100 : 1))
            cornerAt = ItemGeometry.measure(length(idx) / 2)
        }
    }

    private func apply() {
        Task {
            if edge == nil, vertex == nil, after == path {
                if let room, room.displayName != roomName {
                    guard
                        await store.saveRoom(
                            existing: room, houseId: room.houseId, name: roomName,
                            floor: room.floorValue, note: room.note ?? "") != nil
                    else { return }
                }
                dismiss()
            } else if await store.adjustRoom(
                target.room, shape: after, isolated: single, moving: vertex == nil && edge == nil)
            {
                dismiss()
            }
        }
    }

    var body: some View {
        let update = ItemGeometry.edit(store.outlines, id: target.room, after: after, isolated: single)
        let changingName = roomName != room?.displayName
        let disabled =
            !update.valid || (changingName && after != path)
            || roomName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        ItemPlanPanel(
            store: store, title: label, confirm: insert ? "添加拐点" : adjust == 2 ? "移除拐角" : "应用",
            disabled: disabled, apply: apply
        ) {
            if edge != nil || vertex != nil { Button("返回房间属性") { select(nil) } }
            ItemShapePreview(
                paths: [after.isEmpty ? path : after] + update.changes.filter { $0.key != target.room }.map(\.value),
                edge: edge, pin: fixed, invalid: !update.valid)
            if let edge { edgeControls(edge) } else if vertex != nil { cornerControls } else { roomControls }
            if (edge != nil || vertex != nil) && !insert && adjust != 2 {
                Picker("共墙", selection: $isolated) {
                    Text("联动完整共墙").tag(false); Text("仅改本间").tag(true)
                }.pickerStyle(.segmented)
            }
            if changingName && after != path { Text("请先单独保存名称，再调整轮廓。").font(.footnote) }
            if !update.valid { Text("轮廓无效，请检查墙边和拐角。至少保留三个点。").font(.subheadline) } else { impact(update) }
        }.sheet(isPresented: $dimensions) {
            if let room, let frame = ItemRectangle(store.outlines,id: target.room,scale: store.floorScale) {
                ItemRectanglePanel(store: store,room: room,frame: frame) { dismiss() }
            }
        }.sheet(isPresented: $roomFinish) {
            if let room { ItemFinishPanel(store: store,room: room) { dismiss() } }
        }.sheet(isPresented: $addItem) {
            ItemFormSheet(store: store, existing: nil, defaultRoom: target.room)
        }.onAppear {
            roomName = room?.displayName ?? ""
            select(target.edge, corner: target.vertex)
        }
    }

    @ViewBuilder private func impact(_ edit: ItemPlanEdit) -> some View {
        ForEach(store.floorPlan?.safeRooms ?? []) { room in
            if let new = edit.changes[room.id], let old = store.outlines[room.id] {
                let d = store.floorScale * store.floorScale
                Text(
                    room.displayName
                        + String(format: "   %.2f → %.2f m²", ItemGeometry.area(old) / d, ItemGeometry.area(new) / d)
                )
                .font(.subheadline.monospacedDigit())
            }
        }
        if !edit.review.isEmpty || !edit.overlaps.isEmpty { Text("有部分共边、分离或重叠，应用前将再次确认。").font(.footnote) }
    }

    @ViewBuilder private func edgeControls(_ i: Int) -> some View {
        Picker("操作", selection: $insert) {
            Text("改长度").tag(false); Text("添加拐点").tag(true)
        }.pickerStyle(.segmented)
        if insert {
            ItemMeasureInput(title: "距起点", value: $cornerAt)
            if let distance = ItemGeometry.metres(cornerAt), distance < length(i) {
                Text("分成 \(ItemGeometry.measure(distance)) m 和 \(ItemGeometry.measure(length(i)-distance)) m，保留原面积。")
                    .font(.subheadline.monospacedDigit())
            } else {
                Text("请输入大于 0、小于 \(ItemGeometry.measure(length(i))) m 的距离。")
            }
            Button("取中点") { cornerAt = ItemGeometry.measure(length(i) / 2) }
        } else {
            Picker("固定端", selection: $fixedEnd) {
                Text("固定起点").tag(false); Text("固定终点").tag(true)
            }.pickerStyle(.segmented)
            Picker("单位", selection: $cm) {
                Text("米").tag(false); Text("厘米").tag(true)
            }.pickerStyle(.segmented).onChange(of: cm) { old, new in
                let m = ItemGeometry.metres(value, cm: old) ?? length(i)
                value = ItemGeometry.measure(m * (new ? 100 : 1))
            }
            ItemMeasureInput(title: "边长", value: $value, unit: cm ? "cm" : "m")
            HStack {
                ForEach([-1, 1], id: \.self) { delta in
                    Button(delta == 1 ? "+1 cm" : "−1 cm") {
                        let m = ItemGeometry.metres(value, cm: cm) ?? length(i)
                        value = ItemGeometry.measure(max(0.01, m + Double(delta) / 100) * (cm ? 100 : 1))
                    }.buttonStyle(.bordered)
                }
                Spacer()
                Button("还原") { select(i) }
            }
        }
    }

    @ViewBuilder private var cornerControls: some View {
        Picker("操作", selection: $adjust) {
            Text("保持直角").tag(0); Text("自由调整").tag(1); Text("移除拐角").tag(2)
        }.pickerStyle(.segmented)
        if adjust == 2 { Text("移除后相邻两条墙将连接。").font(.footnote) } else { nudge }
    }

    @ViewBuilder private var nudge: some View {
        ItemNudge { x, y in
            dx += x; dy += y
        }
        Text(String(format: "横向 %.0f cm，纵向 %.0f cm", dx * 100, dy * 100)).font(.footnote.monospacedDigit())
    }

    @ViewBuilder private var roomControls: some View {
        TextField("房间名", text: $roomName).itemInputBox()
        if let frame = ItemRectangle(store.outlines,id: target.room,scale: store.floorScale) {
            Button("宽 \(ItemGeometry.measure(frame.width)) × 深 \(ItemGeometry.measure(frame.depth)) m · 调整") { dimensions = true }
                .disabled(roomName != room?.displayName || after != path).frame(minHeight: 44)
        }
        Button(room?.finish.review == true ? "门窗需核对 · 调整材质" : "门窗与材质") { roomFinish = true }
            .disabled(roomName != room?.displayName || after != path).frame(minHeight: 44)
        Button("放在房间里") { addItem = true }
            .disabled(roomName != room?.displayName || after != path).frame(minHeight: 44)
        Button("再画一间") {
            store.tool = .drawRect
            store.selectedRoomId = nil
            dismiss()
        }.disabled(roomName != room?.displayName || after != path)
        Text("移动整间，家具一起移动").font(.subheadline)
        nudge
        HStack {
            Button("复制轮廓") {
                store.copyOutline(path)
                dismiss()
            }
            Spacer()
            Button("清除轮廓", role: .destructive) {
                Task { if await store.level("CLEAR", ids: [target.room]) { dismiss() } }
            }
        }.frame(minHeight: 44)
        ForEach(path.indices, id: \.self) { i in
            HStack {
                Button("墙边 \(i+1)   \(ItemGeometry.measure(length(i))) m") { select(i) }
                Spacer()
                Button("拐角 \(i+1)") { select(nil, corner: i) }
            }.frame(minHeight: 44)
        }
    }
}

extension ItemStore {
    func copyOutline(_ shape: [CGPoint]) {
        let b = ItemGeometry.polyBBox(shape)
        template = shape.map { CGPoint(x: $0.x - b.minX, y: $0.y - b.minY) }
        drawTarget = nil
        tool = .select
        selectedRoomId = nil
    }
}
