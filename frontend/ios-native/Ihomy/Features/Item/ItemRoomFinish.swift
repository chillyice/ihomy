import SwiftUI

struct ItemPlanOpening: Codable {
    var edge: Int
    var type: String
    var offset, width, sill, height: Double
    var swing: Int
}

struct ItemRoomFinish: Codable {
    var floor: String
    var height: Double?
    var openings: [ItemPlanOpening]
    var review: Bool?
    var tone: Color {
        switch floor {
        case "tile": return Color(hex: 0xE6D9C6)
        case "stone": return Color(hex: 0xCECFCA)
        case "linen": return Color(hex: 0xD7D1B3)
        case "walnut": return Color(hex: 0xBD906E)
        default: return Color(hex: 0xE2BC94)
        }
    }

    // 使用绘图时的有向墙边，给门扇完整的开启空间留白。
    func doorFrames(_ points: [CGPoint], _ ppm: CGFloat) -> [CGRect] {
        guard review != true, points.count >= 3, ppm > 0 else { return [] }
        var frames: [CGRect] = []
        for door in openings where door.type == "door" && points.indices.contains(door.edge) {
            let start = points[door.edge]
            let end = points[(door.edge + 1) % points.count]
            let length = hypot(end.x - start.x, end.y - start.y)
            let offset = CGFloat(door.offset) * ppm
            let width = CGFloat(door.width) * ppm
            guard length > 0, width > 0, offset >= 0, offset + width <= length + 0.02 else { continue }
            let ux = (end.x - start.x) / length
            let uy = (end.y - start.y) / length
            let swing = width * CGFloat(door.swing)
            let x = start.x + ux * offset + min(0, ux * width) + min(0, -uy * swing)
            let y = start.y + uy * offset + min(0, uy * width) + min(0, ux * swing)
            let size = (abs(ux) + abs(uy)) * width
            frames.append(CGRect(x: x, y: y, width: size, height: size))
        }
        return frames
    }

    func valid(_ poly: [CGPoint], _ scale: Double) -> Bool {
        let top = height ?? 2.7
        guard (1...12).contains(top), openings.count <= 64, scale > 0 else { return false }
        for (i,o) in openings.enumerated() {
            guard poly.indices.contains(o.edge), ["door","window","open"].contains(o.type),
                  (0.1...50).contains(o.width), (0...1000).contains(o.offset),
                  (0...10).contains(o.sill), (0.1...12).contains(o.height),
                  o.sill+o.height <= top+1e-6, o.type == "window" || o.sill == 0,
                  o.swing == 1 || o.swing == -1 else { return false }
            let a = poly[o.edge], b = poly[(o.edge+1)%poly.count]
            if o.offset+o.width > hypot(a.x-b.x,a.y-b.y)/scale+1e-6 { return false }
            if openings.prefix(i).contains(where: {
                $0.edge == o.edge && o.offset < $0.offset+$0.width-1e-6 && $0.offset < o.offset+o.width-1e-6
            }) { return false }
        }
        return true
    }
}

extension ItemRoom {
    var finish: ItemRoomFinish {
        if let design, let d = try? JSONDecoder().decode(ItemRoomFinish.self,from: Data(design.utf8)) { return d }
        return ItemRoomFinish(floor: "wood",height: nil,openings: [],review: nil)
    }
}

struct ItemFinishPanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let room: ItemRoom
    let saved: () -> Void
    @State private var wallHeight = "2.7"
    @State private var material = "wood"
    @State private var rows = [ItemPlanOpening]()
    @State private var edit: Int?
    @State private var edge = 0
    @State private var type = "door"
    @State private var offset = "0.3"
    @State private var width = "0.9"
    @State private var sill = "0.9"
    @State private var height = "2.1"
    @State private var reverse = false
    @State private var busy = false
    @State private var versions = [Int64:Int64]()

    private var poly: [CGPoint] { ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG) }
    private func number(_ s: String) -> Double { Double(s.replacingOccurrences(of: ",",with: ".")) ?? .nan }
    private var row: ItemPlanOpening {
        ItemPlanOpening(edge: edge,type: type,offset: number(offset),width: number(width),
                        sill: type == "window" ? number(sill) : 0,height: number(height),swing: reverse ? -1 : 1)
    }
    private var design: ItemRoomFinish {
        var next = rows
        if let edit {
            if next.indices.contains(edit) { next[edit] = row }
            else { next.append(row) }
        }
        return ItemRoomFinish(floor: material,height: number(wallHeight),openings: next,review: false)
    }
    private var valid: Bool { design.valid(poly,store.floorScale) }
    private func select(_ idx: Int) {
        let o = rows.indices.contains(idx) ? rows[idx] : nil
        edge = o.map { poly.indices.contains($0.edge) ? $0.edge : 0 } ?? 0
        type = o?.type ?? "door"
        offset = String(o?.offset ?? 0.3)
        width = String(o?.width ?? 0.9)
        sill = String(o?.type == "window" ? o?.sill ?? 0.9 : 0.9)
        height = String(o?.height ?? 2.1)
        reverse = o?.swing == -1
        edit = idx
    }
    var body: some View {
        NavigationStack {
            Form {
                ItemShapePreview(paths: [poly],edge: edit == nil ? nil : edge)
                if room.finish.review == true { Text("轮廓或比例已变化，请逐项核对原来的墙边。") }
                if edit == nil { materialControls } else { openingControls }
                if !valid { Text("请检查墙高和门窗尺寸，开口应在墙内且互不重叠。").foregroundStyle(.secondary) }
            }
            .navigationTitle("门窗与材质")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() }.disabled(busy) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(room.finish.review == true ? "核对并保存" : "保存") { save() }.disabled(busy || !valid)
                }
            }
        }
        .onAppear {
            let finish = room.finish
            material = finish.floor
            rows = finish.openings
            wallHeight = String(finish.height ?? 2.7)
            versions = store.versions
        }
    }
    @ViewBuilder private var materialControls: some View {
        IhomyChoiceField("地面材质", selection: $material, options: [
            ("wood", "原木"), ("tile", "瓷砖"), ("walnut", "胡桃木"), ("stone", "石材"), ("linen", "亚麻")
        ], showsTitle: true)
        ItemMeasureInput(title: "墙高",value: $wallHeight)
        ForEach(Array(rows.enumerated()),id: \.offset) { i,o in
            let name = o.type == "window" ? "窗" : o.type == "door" ? "门" : "通道"
            Button("墙边 \(o.edge+1) · \(name) · \(ItemGeometry.measure(o.width)) m") { select(i) }
        }.onDelete { rows.remove(atOffsets: $0) }
        Button("添加门窗或通道") { select(rows.count) }.disabled(rows.count >= 64)
    }
    @ViewBuilder private var openingControls: some View {
        IhomyChoiceField("墙边", selection: $edge, options: poly.indices.map { ($0, "墙边 \($0 + 1)") })
        Picker("开口",selection: Binding(get: { type },set: { value in
            type = value
            height = type == "window" ? "1.45" : "2.1"
        })) {
            Text("门").tag("door")
            Text("窗").tag("window")
            Text("通道").tag("open")
        }.pickerStyle(.segmented)
        ItemMeasureInput(title: "距墙边起点",value: $offset)
        ItemMeasureInput(title: "宽度",value: $width)
        ItemMeasureInput(title: "高度",value: $height)
        if type == "window" { ItemMeasureInput(title: "窗台高",value: $sill) }
        if type == "door" { Toggle("反向开门",isOn: $reverse) }
        Button("保留并继续") { rows = design.openings; edit = nil }
            .disabled(!ItemRoomFinish(floor: material,height: number(wallHeight),openings: [row],review: false)
                .valid(poly,store.floorScale))
        Button("放弃本项") { edit = nil }
        if let edit, rows.indices.contains(edit) {
            Button("移除此项", role: .destructive) { rows.remove(at: edit); self.edit = nil }
        }
    }
    private func save() {
        guard valid, !busy, let house = room.houseId, let encoded = try? JSONEncoder().encode(design) else { return }
        busy = true
        let fields = ItemFields(["design": String(decoding: encoded,as: UTF8.self)])
        Task {
            defer { busy = false }
            do {
                try await store.write("/item/room/\(room.id)",fields,house: house,expected: versions)
                _ = await store.reloadAfterWrite()
                dismiss()
                saved()
            } catch { store.handleItemError(error) }
        }
    }
}
