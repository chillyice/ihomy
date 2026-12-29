import SwiftUI

extension View {
    func itemFeedback(_ store: ItemStore) -> some View {
        modifier(ItemFeedback(store: store))
    }
}

/// 反馈也显示在当前表单内。核对回执期间屏蔽重复提交，刷新失败只开放重读。
private struct ItemFeedback: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let store: ItemStore
    func body(content: Content) -> some View {
        let p = env.theme.palette
        content
            .disabled(store.writing || store.refreshing || store.question != nil || store.checking || store.needsRefresh)
            .overlay {
                if let question = store.question {
                    ZStack {
                        Color.black.opacity(0.25).ignoresSafeArea()
                        VStack(alignment: .leading, spacing: 16) {
                            Text(question.title).font(.headline)
                            if let junction = question.junction {
                                ItemWallChoices(store: store, question: question, review: junction)
                                    .id(question.id)
                            } else {
                            ScrollView {
                                Text(question.message).font(.subheadline).frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .frame(maxHeight: 160)
                            HStack {
                                Button("取消") { store.answer(false, id: question.id) }
                                Spacer()
                                Button(question.button) { store.answer(true, id: question.id) }.buttonStyle(
                                    .borderedProminent)
                            }.frame(minHeight: 44)
                            }
                        }.padding(20).foregroundStyle(p.text).tint(p.brand).background(
                            p.card, in: RoundedRectangle(cornerRadius: 18)
                        )
                        .frame(maxWidth: 380).padding(18)
                    }
                } else if store.checking || store.needsRefresh {
                    ZStack {
                        p.background.ignoresSafeArea()
                        if store.checking || store.refreshing {
                            ProgressView("核对房屋信息…")
                        } else {
                            VStack(spacing: 16) {
                                Text("请重新读取最新数据，不会重复提交").font(.subheadline)
                                Button("刷新") { Task { await store.refreshAll() } }.buttonStyle(.borderedProminent)
                            }.padding()
                        }
                    }
                } else if store.writing || store.refreshing {
                    ProgressView(store.writing ? "保存中…" : "正在刷新…")
                        .padding(18).background(p.card, in: RoundedRectangle(cornerRadius: 14))
                }
            }
    }
}

private struct ItemWallChoices: View {
    let store: ItemStore
    let question: ItemQuestion
    let review: ItemWallReview
    @State private var choice = -1

    private var edit: ItemPlanEdit { choice == 1 ? review.alone : review.linked }
    private var ids: [Int64] {
        let ids = Set(review.linked.changes.keys).union(review.alone.review).union(edit.overlaps)
        return [review.source] + ids.filter { $0 != review.source }.sorted()
    }
    private var blocked: [String] {
        (store.floorPlan?.safeFurnitures ?? []).compactMap { f in
            guard let room = f.roomId, let old = review.original[room], let shape = edit.changes[room], let box = f.box,
                ItemGeometry.fits(box, old), !ItemGeometry.fits(box,shape) else { return nil }
            return f.displayName
        }
    }

    private func comparison(_ id: Int64) -> String {
        let name = store.floorPlan?.safeRooms.first { $0.id == id }?.displayName ?? ""
        let original = review.original[id] ?? []
        let next = edit.changes[id] ?? original
        let d = CGFloat(store.floorScale * store.floorScale)
        return name + String(format: "   %.2f → %.2f m²",ItemGeometry.area(original)/d,ItemGeometry.area(next)/d)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    ForEach(0..<2, id: \.self) { i in
                        Button {
                            choice = i
                        } label: {
                            Label(i == 0 ? "联动共墙" : "仅改本间", systemImage: i == choice ? "checkmark.circle.fill" : "circle")
                                .frame(minHeight: 40)
                        }.buttonStyle(.bordered)
                    }
                }
                ItemShapePreview(paths: ids.map { edit.changes[$0] ?? review.original[$0] ?? [] }, invalid: !edit.valid)
                    .frame(height: 124)
                if choice < 0 { Text("预览联动后的轮廓。请选择如何处理相邻房间。") }
                if !edit.valid { Text("联动后会产生无效轮廓，请调整墙边或仅改本间。") }
                ForEach(ids, id: \.self) { id in
                    Text(comparison(id)).monospacedDigit()
                }
                if choice == 1 { Text("相邻房间保持原位，共墙可能分开。") }
                if !edit.overlaps.isEmpty { Text("轮廓有重叠，请核对后再应用。") }
                if !blocked.isEmpty { Text("请先移动越界家具 · " + blocked.joined(separator: "、")) }
            }.font(.subheadline).frame(maxWidth: .infinity, alignment: .leading)
        }.frame(maxHeight: 380)
        HStack {
            Button("取消") { store.answer(false, id: question.id) }
            Spacer()
            Button(question.button) { store.answer(true,id: question.id,alone: choice == 1) }
                .buttonStyle(.borderedProminent).disabled(choice < 0 || !edit.valid || !blocked.isEmpty)
        }.frame(minHeight: 44)
        .onAppear { if review.detached { choice = 1 } }
    }
}

struct ItemPlanPanel<Content: View>: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppEnvironment.self) private var env
    let store: ItemStore
    let title: String
    let confirm: String
    var disabled = false
    var cancel = "取消"
    let apply: () -> Void
    @ViewBuilder var content: () -> Content

    var body: some View {
        let p = env.theme.palette
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: title, cancelTitle: cancel, confirmTitle: confirm, confirmDisabled: disabled,
                onCancel: { dismiss() }, onConfirm: apply)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) { content() }
                    .padding(16).frame(maxWidth: 580, alignment: .leading)
            }.scrollDismissesKeyboard(.interactively)
        }.background(p.background).foregroundStyle(p.text).tint(p.brand)
            .overlay(alignment: .bottom) {
                if let msg = store.toastText, !store.writing {
                    Text(msg).font(.footnote).padding(10).background(p.card, in: Capsule()).padding(8)
                        .allowsHitTesting(false)
                }
            }
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
            .interactiveDismissDisabled(store.writing || store.question != nil)
            .itemFeedback(store)
    }
}

struct ItemShapePreview: View {
    @Environment(AppEnvironment.self) private var env
    let paths: [[CGPoint]]
    var active = 0
    var edge: Int?
    var pin: CGPoint?
    var reference: CGPoint?
    var box: CGRect?
    var invalid = false

    var body: some View {
        let palette = env.theme.palette
        Canvas { context, size in
            var bounds = ItemGeometry.polyBBox(paths.flatMap { $0 })
            if let box { bounds = bounds.union(box) }
            guard bounds.width > 0, bounds.height > 0 else { return }
            let k = min((size.width - 28) / bounds.width, (size.height - 28) / bounds.height)
            func pt(_ v: CGPoint) -> CGPoint {
                CGPoint(x: size.width / 2 + (v.x - bounds.midX) * k, y: size.height / 2 + (v.y - bounds.midY) * k)
            }
            for (index, poly) in paths.enumerated() where poly.count >= 3 {
                let color = index == active ? palette.brand : palette.textSecondary
                var path = Path()
                path.move(to: pt(poly[0]))
                for v in poly.dropFirst() { path.addLine(to: pt(v)) }
                path.closeSubpath()
                context.fill(path, with: .color(color.opacity(0.12)))
                context.stroke(path, with: .color(color), lineWidth: index == active ? 2 : 1)
                if let edge, index == active, poly.indices.contains(edge) {
                    var line = Path()
                    line.move(to: pt(poly[edge]))
                    line.addLine(to: pt(poly[(edge + 1) % poly.count]))
                    context.stroke(line, with: .color(palette.brand), lineWidth: 5)
                }
            }
            if let box {
                let rect = CGRect(origin: pt(box.origin), size: CGSize(width: box.width * k, height: box.height * k))
                context.fill(Path(rect), with: .color((invalid ? Color.red : palette.brand).opacity(0.6)))
                context.stroke(Path(rect), with: .color(invalid ? Color.red : palette.brand), lineWidth: 2)
            }
            if pin == nil, let reference {
                let v = pt(reference)
                let circle = Path(ellipseIn: CGRect(x: v.x - 8, y: v.y - 8, width: 16, height: 16))
                context.stroke(circle, with: .color(palette.brand), style: StrokeStyle(lineWidth: 2, dash: [4, 3]))
            }
            if let pin {
                let point = pt(pin)
                let circle = Path(ellipseIn: CGRect(x: point.x - 6, y: point.y - 6, width: 12, height: 12))
                context.fill(circle, with: .color(palette.brand))
                context.stroke(circle, with: .color(.white), lineWidth: 1.5)
            }
        }.frame(height: 146).background(palette.card, in: RoundedRectangle(cornerRadius: 14))
    }
}

struct ItemMeasureInput: View {
    let title: String
    @Binding var value: String
    var unit = "m"
    var body: some View {
        HStack {
            Text(title).font(.subheadline)
            Spacer()
            TextField(title, text: $value).keyboardType(.decimalPad).multilineTextAlignment(.trailing)
                .accessibilityLabel(title).frame(minHeight: 44)
                .itemInputBox(minHeight: 44).frame(maxWidth: 144)
            Text(unit).font(.footnote).frame(width: 26)
        }
    }
}

struct ItemTemplatePanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    @State private var notch = false
    @State private var cm = false
    @State private var corner = "NE"
    @State private var width = "4"
    @State private var depth = "3"
    @State private var cutW = "1"
    @State private var cutH = "1.5"
    private func metres(_ value: String) -> Double { ItemGeometry.metres(value, cm: cm) ?? -1 }
    private var shape: [CGPoint] {
        ItemGeometry.template(
            metres(width), metres(depth), cutW: notch ? metres(cutW) : 0,
            cutH: notch ? metres(cutH) : 0, corner: corner)
    }
    private var unit: String { cm ? "cm" : "m" }

    var body: some View {
        ItemPlanPanel(
            store: store, title: "按尺寸绘制", confirm: "去定位", disabled: shape.isEmpty,
            apply: {
                store.tool = .select
                store.template = shape.map { CGPoint(x: $0.x * store.floorScale, y: $0.y * store.floorScale) }
                dismiss()
            }
        ) {
            Picker("房间形状", selection: $notch) {
                Text("矩形").tag(false); Text("L 形").tag(true)
            }.pickerStyle(.segmented)
                .accessibilityIdentifier("item.template.shape")
            if shape.isEmpty {
                Text("外框和缺口都要大于零，缺口应小于外框。").font(.subheadline)
            } else {
                ItemShapePreview(paths: [shape])
                Text(String(format: "估算面积 %.2f m²", ItemGeometry.area(shape))).font(.headline)
                    .accessibilityIdentifier("item.template.area")
            }
            Picker("单位", selection: $cm) {
                Text("米").tag(false); Text("厘米").tag(true)
            }
            .pickerStyle(.segmented)
            .accessibilityIdentifier("item.template.unit")
            .onChange(of: cm) { old, next in
                func convert(_ s: String) -> String {
                    guard let m = ItemGeometry.metres(s, cm: old) else { return s }
                    return ItemGeometry.measure(m * (next ? 100 : 1))
                }
                width = convert(width); depth = convert(depth); cutW = convert(cutW); cutH = convert(cutH)
            }
            ItemMeasureInput(title: "外宽", value: $width, unit: unit)
            ItemMeasureInput(title: "进深", value: $depth, unit: unit)
            if notch {
                Picker("缺口方向", selection: $corner) {
                    Text("左上").tag("NW"); Text("右上").tag("NE"); Text("左下").tag("SW"); Text("右下").tag("SE")
                }.pickerStyle(.segmented).accessibilityIdentifier("item.template.corner")
                ItemMeasureInput(title: "缺口宽", value: $cutW, unit: unit)
                ItemMeasureInput(title: "缺口深", value: $cutH, unit: unit)
            }
        }
    }
}

struct ItemSegmentPanel: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    @State private var length = ""
    @State private var angle = "0"
    private var degrees: Double? {
        guard let n = Double(angle), n.isFinite, abs(n) <= 360 else { return nil }
        return n
    }
    var body: some View {
        ItemPlanPanel(
            store: store, title: "沿墙画下一段", confirm: "添加",
            disabled: ItemGeometry.metres(length) == nil || degrees == nil,
            apply: {
                guard let p = store.sketch.points.last, let m = ItemGeometry.metres(length), let degrees else { return }
                let d = m * store.floorScale
                let r = degrees * Double.pi / 180
                store.sketch.add(CGPoint(x: p.x + cos(r) * d, y: p.y + sin(r) * d))
                dismiss()
            }
        ) {
            ItemMeasureInput(title: "长度", value: $length)
            Picker("方向", selection: $angle) {
                Text("向右").tag("0"); Text("向下").tag("90"); Text("向左").tag("180"); Text("向上").tag("270")
            }.pickerStyle(.segmented)
            ItemMeasureInput(title: "顺时针角度", value: $angle, unit: "°")
            Text("向右是 0°，也可以输入斜边角度。").font(.footnote)
        }
    }
}

struct ItemNudge: View {
    @State private var step = 1
    let apply: (Double, Double) -> Void
    var body: some View {
        Picker("移动距离", selection: $step) {
            Text("1 cm").tag(1); Text("10 cm").tag(10); Text("1 m").tag(100)
        }.pickerStyle(.segmented)
        HStack(spacing: 12) {
            let d = Double(step) / 100
            nudge("left", "左移", -d, 0); nudge("up", "上移", 0, -d)
            nudge("down", "下移", 0, d); nudge("right", "右移", d, 0)
        }.frame(maxWidth: .infinity)
    }
    private func nudge(_ symbol: String, _ label: String, _ x: Double, _ y: Double) -> some View {
        Button {
            apply(x, y)
        } label: {
            Image(systemName: "arrow." + symbol).frame(minWidth: 34, minHeight: 34)
        }
        .buttonStyle(.bordered).accessibilityLabel(label)
    }
}
