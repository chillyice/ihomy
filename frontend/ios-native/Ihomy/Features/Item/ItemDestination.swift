import SwiftUI

extension ItemStore {
    func destinationLabel(_ room: ItemRoom?, _ f: ItemFurniture? = nil) -> String {
        if let room {
            let home = houses.first { $0.id == room.houseId }?.displayName
            return [home, "\(room.floorValue)F", room.displayName, f?.displayName].compactMap { $0 }.joined(separator: " › ")
        }
        if let f { return "家具库 › \(f.displayName)" }
        return "仅文字位置"
    }
}

struct ItemDestination: View {
    let store: ItemStore
    let room: Int64?
    let furniture: Int64?
    var family: Int64? = nil
    var awaitingChoice = false
    let select: (Int64?, Int64?) -> Void
    @State private var keyword = ""
    @State private var opened = false
    private var selected: String {
        let f = store.allFurnitures.first { $0.id == furniture }
        let r = store.allRooms.first { $0.id == (f == nil ? room : f?.roomId) }
        return store.destinationLabel(r, f)
    }

    private func match(_ label: String) -> Bool { keyword.isEmpty || label.localizedCaseInsensitiveContains(keyword) }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                opened.toggle()
            } label: {
                HStack {
                    Text(awaitingChoice ? "选择房间或家具" : selected).multilineTextAlignment(.leading)
                    Spacer()
                    Image(systemName: opened ? "chevron.up" : "chevron.down")
                }.itemInputBox(minHeight: 44)
            }.buttonStyle(.plain)
            if opened {
                TextField("筛选房屋、房间或家具", text: $keyword).itemInputBox()
                ScrollView {
                    LazyVStack(alignment: .leading) {
                        if family == nil || family == store.env.session.user?.familyId { choice(nil, nil) }
                        ForEach(store.allRooms) { r in
                            if family == nil || family == r.familyId { choice(r, nil) }
                        }
                        ForEach(store.allFurnitures) { f in
                            if family == nil || family == f.familyId {
                                choice(store.allRooms.first { $0.id == f.roomId }, f)
                            }
                        }
                    }
                }.frame(maxHeight: 206)
            }
        }
    }

    @ViewBuilder private func choice(_ r: ItemRoom?, _ f: ItemFurniture?) -> some View {
        let label = store.destinationLabel(r, f)
        if match(label) {
            Button {
                select(r?.id, f?.id)
                opened = false
                keyword = ""
            } label: {
                Label(label, systemImage: f == nil ? "house" : "cabinet")
                    .font(.subheadline).multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            }
        }
    }
}

struct ItemPinSheet: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let shape: [CGPoint]
    let scale: Double
    @State var pin: ItemPoint?
    let reference: ItemPoint?
    let usePin: (ItemPoint) -> Void
    private var box: CGRect { ItemGeometry.polyBBox(shape) }
    private var quantized: ItemPoint? {
        guard let pin else { return nil }
        return ItemPoint(x: (pin.x * 10000).rounded() / 10000, y: (pin.y * 10000).rounded() / 10000)
    }
    private var point: CGPoint? { quantized.flatMap { ItemGeometry.pin($0, in: shape) } }
    var body: some View {
        ItemPlanPanel(
            store: store, title: "标记实际位置", confirm: "使用标点", disabled: point == nil,
            apply: {
                if let p = quantized, point != nil { usePin(p); dismiss() }
            }
        ) {
            Text("点按轮廓内的位置，再微调。边界上的标点也可以保存。").font(.subheadline)
            ItemShapePreview(
                paths: [shape], pin: point,
                reference: pin == nil ? reference.flatMap { ItemGeometry.pin($0, in: shape) } : nil
            )
            .overlay {
                GeometryReader { geo in
                    Color.clear.contentShape(Rectangle()).onTapGesture { location in
                        let k = min((geo.size.width - 28) / box.width, (geo.size.height - 28) / box.height)
                        let x = 0.5 + (location.x - geo.size.width / 2) / k / box.width
                        let y = 0.5 + (location.y - geo.size.height / 2) / k / box.height
                        pin = ItemPoint(x: x, y: y)
                    }
                }
            }
            if point == nil && pin != nil { Text("标点不在有效范围内，请重新选择。").font(.footnote) }
            if let reference, pin == nil {
                Text("虚线圆是历史位置，仅供核对。确认后才能用它定位。").font(.footnote)
                Button("确认历史位置") { pin = reference }.buttonStyle(.bordered)
            }
            HStack {
                Button("左上角") { pin = ItemPoint(x: 0, y: 0) }
                Button("中心") { pin = ItemPoint(x: 0.5, y: 0.5) }
            }.buttonStyle(.bordered).controlSize(.large)
            ItemNudge { dx, dy in
                let base = pin ?? reference ?? ItemPoint(x: 0.5, y: 0.5)
                pin = ItemPoint(x: base.x + dx * scale / box.width, y: base.y + dy * scale / box.height)
            }
            if let p = quantized {
                Text(String(format: "距左 %.3f m   距上 %.3f m", p.x * box.width / scale, p.y * box.height / scale))
                    .font(.subheadline.monospacedDigit())
            }
        }
    }
}
