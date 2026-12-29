import SwiftUI

struct ItemPlacementPanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    @State var draft: ItemPlacement
    @State private var width = ""
    @State private var depth = ""
    @State private var showingCabinet = false
    @State private var keepCoordinates = true

    private var rooms: [ItemRoom] {
        store.allRooms.filter { $0.houseId == store.currentHouseId && ItemGeometry.parse($0.geometry).count >= 3 }
    }
    private var room: ItemRoom? { rooms.first { $0.id == draft.room } }
    private var outline: [CGPoint] { ItemGeometry.parse(room?.geometry).map(ItemGeometry.toCG) }
    private var scale: Double {
        guard let floor = room?.floorValue else { return store.floorScale }
        let value = store.floorDoc().config(floor: floor).scale ?? (floor == store.currentFloor ? store.floorScale : 100)
        return value > 0 ? value : 100
    }
    private var box: CGRect {
        let w = (ItemGeometry.metres(width) ?? 0) * scale
        let h = (ItemGeometry.metres(depth) ?? 0) * scale
        return CGRect(x: draft.box.midX - w / 2, y: draft.box.midY - h / 2, width: w, height: h)
    }

    private var locked: Bool {
        draft.furniture.map { store.lockedFurniture.contains($0.id) } ?? false
    }

    private var dimensions: CGSize? {
        guard let w = ItemGeometry.metres(width), let d = ItemGeometry.metres(depth) else { return nil }
        return CGSize(width: w, height: d)
    }

    private var candidates: [ItemRoom] {
        rooms.filter { draft.candidates.contains($0.id) }
    }

    var body: some View {
        let overlaps = ItemGeometry.furnitureOverlaps(box, room: draft.room, type: draft.type,
            id: draft.furniture?.id, in: store.allFurnitures)
        let valid =
            !locked && ItemGeometry.fits(box, outline) && !draft.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        ItemPlanPanel(
            store: store, title: draft.furniture?.displayName ?? "摆放家具", confirm: overlaps.isEmpty ? "放在这里" : "确认叠放", disabled: !valid,
            apply: {
                var next = draft
                next.box = box
                Task { if await store.savePlacement(next) { dismiss() } }
            }
        ) {
            if let f = draft.furniture {
                HStack {
                    Button("柜内物品") { showingCabinet = true }
                    Spacer()
                    Button(locked ? "解锁" : "临时锁定") { store.toggleFurnitureLock(f.id) }
                }.frame(minHeight: 44)
            }
            if locked {
                Text("已锁定。解锁后可移动和调整尺寸，切层或结束编辑时自动解锁。").font(.subheadline)
            } else {
                if draft.furniture == nil {
                    TextField("家具名称", text: $draft.name).itemInputBox()
                    IhomyChoiceField("家具类型", selection: $draft.type,
                                     options: ItemDict.furnitureTypes.map { ($0, $0) }, showsTitle: true)
                }
                if draft.room == 0 {
                    Text("这里有多间房重叠，请选择家具归属。").font(.headline)
                    ForEach(candidates) { candidate in
                        Button("\(candidate.floorValue)F · \(candidate.displayName)") { draft.room = candidate.id }
                            .frame(minHeight: 44)
                    }
                } else {
                    roomControl
                }
            }
            let paths =
                draft.room == 0 ? candidates.map { ItemGeometry.parse($0.geometry).map(ItemGeometry.toCG) } : [outline]
            let occupied = overlaps.prefix(4).compactMap(\.box).map { ItemGeometry.corners($0) }
            ItemShapePreview(paths: paths + occupied, box: box, invalid: !locked && draft.room != 0 && !valid)
            if !locked {
                if !overlaps.isEmpty {
                    let names = overlaps.prefix(3).map(\.displayName).joined(separator: "、")
                    Text("与\(names)\(overlaps.count > 3 ? "等家具" : "")重叠。可以微调或确认叠放。")
                        .font(.subheadline)
                }
                if draft.room != 0 && !valid { Text("请输入名称和有效尺寸，并让家具完全位于房间内。").font(.subheadline) }
                positionControls
                if draft.furniture != nil { Text("只调整家具归属和位置，柜内物品会保留。").font(.footnote) }
            }
        }
        .onAppear {
            if width.isEmpty && depth.isEmpty {
                width = ItemGeometry.measure(draft.box.width / scale)
                depth = ItemGeometry.measure(draft.box.height / scale)
            }
        }
        .sheet(isPresented: $showingCabinet) {
            if let f = draft.furniture {
                ItemFurnitureItemsSheet(store: store, furnitureId: f.id).itemFeedback(store)
            }
        }
    }

    private var roomControl: some View {
        IhomyChoiceField("房间", selection: $draft.room, options:
            rooms.map { ($0.id, "\($0.floorValue)F · \($0.displayName)") }, showsTitle: true).onChange(of: draft.room) { _, next in
            if !keepCoordinates || !draft.candidates.contains(next) {
                keepCoordinates = false
                center()
            }
        }
    }

    @ViewBuilder private var positionControls: some View {
        HStack {
            Button("旋转 90° · 当前 \(draft.orientation)°") {
                let old = width; width = depth; depth = old
                draft.rotation = (draft.orientation + 90) % 360
            }
            Spacer()
            Button("放到房间中部") { center() }.disabled(room == nil)
        }.frame(minHeight: 44)
        ForEach(ItemGeometry.nearbyFurnitureWalls(box, outline), id: \.side) { wall in
            HStack {
                Text("距\(wall.side)墙 \(ItemGeometry.measure(wall.distance/scale)) m").font(.subheadline)
                Spacer()
                Button(wall.distance < 0.001 ? "已贴墙" : "贴\(wall.side)墙") { draft.box = wall.box }
                    .disabled(wall.distance < 0.001)
            }.frame(minHeight: 44)
        }
        Button("在图上重选位置") {
            guard let dimensions else { return }
            let floor = room?.floorValue ?? store.currentFloor
            let change = draft
            dismiss()
            Task { await store.repick(change, floor: floor, metres: dimensions) }
        }.disabled(dimensions == nil)
        ItemMeasureInput(title: "宽度", value: $width)
        ItemMeasureInput(title: "进深", value: $depth)
        ItemNudge { x, y in
            draft.box = draft.box.offsetBy(dx: x * scale, dy: y * scale)
        }
    }

    private func center() {
        let p = ItemGeometry.labelPoint(outline, avoiding: [])
        draft.box.origin = CGPoint(x: p.x - draft.box.width / 2, y: p.y - draft.box.height / 2)
    }
}

struct ItemReshapePanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let change: ItemReshape
    @State private var retained = 0
    @State private var name = ""
    @State private var second = ""
    @State private var note = ""
    @State private var secondNote = ""
    @State private var assignment: [String: Int] = [:]
    private var split: Bool { change.input.count == 1 }
    private var furniture: [ItemFurniture] {
        store.floorPlan?.safeFurnitures.filter { f in change.input.contains { $0.id == f.roomId } } ?? []
    }
    private var paths: [[CGPoint]] { split && retained == 1 ? Array(change.targets.reversed()) : change.targets }
    private var names: [String] {
        [name, second].map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
    }
    private var invalid: Bool {
        names[0].isEmpty || (split && (names[1].isEmpty || names[0] == names[1]))
    }

    private func prepare() {
        let source = change.input[split ? 0 : retained]
        if !split || name.isEmpty {
            name = source.displayName
            note = source.note ?? ""
        }
        if split && second.isEmpty { second = String(source.displayName.prefix(46)) + " 2" }
        assignment = [:]
        for f in furniture {
            var index = 0
            if split, let box = f.box {
                let c = CGPoint(x: box.midX, y: box.midY)
                if ItemGeometry.contains(c, paths[1]) && !ItemGeometry.contains(c, paths[0]) { index = 1 }
            }
            assignment[String(f.id)] = index
        }
    }

    var body: some View {
        ItemPlanPanel(
            store: store, title: split ? "拆分预览" : "合并预览", confirm: "确认保存", disabled: invalid,
            apply: {
                Task {
                    if await store.submitReshape(
                        change, retained: retained, names: names, notes: [note, secondNote], assignments: assignment)
                    {
                        dismiss()
                    }
                }
            }
        ) {
            ItemShapePreview(paths: paths)
            Text(change.preview.summary).font(.subheadline)
            Text("保留原编号").font(.headline)
            Picker("保留原编号", selection: $retained) {
                Text(split ? "区域 1" : change.input[0].displayName).tag(0)
                Text(split ? "区域 2" : change.input[1].displayName).tag(1)
            }.pickerStyle(.segmented).onChange(of: retained) { _, _ in prepare() }
            TextField("保留的名称", text: $name).itemInputBox()
            TextField("保留的备注", text: $note).itemInputBox()
            if split {
                TextField("新房间名称", text: $second).itemInputBox()
                TextField("新房间备注", text: $secondNote).itemInputBox()
                ForEach(furniture) { f in
                    VStack(alignment: .leading) {
                        Text(f.displayName)
                        Picker(
                            "分配至",
                            selection: Binding(
                                get: { assignment[String(f.id)] ?? 0 },
                                set: { assignment[String(f.id)] = $0 })
                        ) {
                            Text(name).tag(0); Text(second).tag(1)
                        }.pickerStyle(.segmented)
                    }
                }
            }
            Text("精确标点按原位置分配，未标记的散放物品留在原编号房间。布局未再变动时，10 分钟内可撤销一次。").font(.footnote)
        }.onAppear { prepare() }
    }
}
