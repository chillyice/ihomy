import SwiftUI

struct ItemFloorActions: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    var openFurniture: (Int64) -> Void
    private var p: ThemePalette { env.theme.palette }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                if store.tool == .drawPoly {
                    info
                    Button("退一点") { store.sketch.step(false) }.disabled(!store.sketch.canUndo)
                    Button("下一段") { store.segmentSheet = true }.disabled(store.sketch.points.isEmpty)
                    Button("闭合") { store.polyFinishToken += 1 }.disabled(store.sketch.points.count < 3)
                } else if store.tool == .drawRect {
                    Text(store.sketch.first == nil ? "拖动或点两个对角" : "点另一个对角").font(.footnote)
                } else if store.template != nil {
                    Text("点按图纸定位轮廓").font(.footnote)
                } else if let id = store.selectedRoomId, store.outlines[id] != nil {
                    Button("房间属性") { store.inspect = ItemInspection(room: id) }
                } else if let id = store.selectedFurnitureId {
                    Button("柜内物品") { openFurniture(id) }
                }
                if store.tool == .drawPoly || store.tool == .drawRect || store.template != nil {
                    Button(store.sketch.snap ? "吸附开" : "吸附关") { store.sketch.snap.toggle() }
                }
                if store.tool != .select || store.hasDraft {
                    Button("取消") { Task { if await store.discardIfNeeded() { store.tool = .select } } }
                }
                if store.tool == .select && !store.hasDraft {
                    Button("拖矩形") { store.tool = .drawRect }
                    Button("按尺寸") { store.sizeSheet = true }
                    Button("逐点画") { store.tool = .drawPoly }
                }
                Button("重做") { Task { await store.undo(redo: true) } }.disabled(!store.canRedo)
                if store.undoUntil != nil && store.undoStack.isEmpty {
                    Button("撤销拆并") { Task { await store.undo() } }.disabled(!store.canUndo)
                }
            }.font(.subheadline.weight(.medium)).buttonStyle(.bordered).tint(p.brand)
                .frame(minHeight: 48).padding(.horizontal, 12)
        }.background(p.card)
    }

    private var info: some View {
        let v = store.sketch.points
        let n = v.count
        let d = n > 1 ? hypot(v[n - 1].x - v[n - 2].x, v[n - 1].y - v[n - 2].y) / store.floorScale : 0
        let area = ItemGeometry.area(v) / store.floorScale / store.floorScale
        return VStack(alignment: .leading) {
            Text(n < 3 ? "\(n) 点 · 至少 3 点闭合" : "\(n) 点 · \(ItemGeometry.measure(d)) m")
            Text(store.sketch.invalid == nil ? String(format: "%.2f m²", area) : "请检查高亮墙边")
        }.font(.caption.monospacedDigit())
    }
}

struct ItemResultFilter: View {
    @Bindable var store: ItemStore
    var body: some View {
        HStack(spacing: 0) {
            Picker("定位范围", selection: $store.activeFilter) {
                Text("全部结果").tag("all")
                if store.submittedHouse != nil { Text("当前房屋").tag("home") }
                Text("未标点").tag("unmarked")
                Text("准确标点").tag("point")
                Text("定位到家具").tag("furniture")
                Text("定位到房间").tag("room")
                Text("只有文字").tag("unplaced")
                Text("待调整").tag("adjust")
            }.pickerStyle(.menu)
                .onChange(of: store.activeFilter) { _, _ in store.locationGroup = nil }
            let options = store.scopedHits.itemScopes
            if !options.isEmpty || store.locationGroup != nil {
                Menu {
                    Button("所有位置") { store.locationGroup = nil }
                    ForEach(options, id: \.self) { scope in
                        Button {
                            store.locationGroup = scope
                        } label: {
                            if store.locationGroup == scope {
                                Label(scope.title, systemImage: "checkmark")
                            } else {
                                Text(scope.title)
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Text(store.locationGroup?.title ?? "所有位置").lineLimit(1).truncationMode(.middle)
                        Image(systemName: "chevron.down")
                    }.frame(minHeight: 44)
                }.accessibilityLabel("按房屋、楼层或房间筛选")
            }
        }.font(.subheadline)
    }
}

struct ItemResultCard: View {
    @Environment(AppEnvironment.self) private var env
    let store: ItemStore
    let row: ItemRow
    let back: () -> Void
    var body: some View {
        let p = env.theme.palette
        VStack(alignment: .leading, spacing: 5) {
            HStack {
                Button(store.returnToList ? "返回列表" : "返回结果", action: back).frame(minHeight: 44)
                Spacer()
                let hits = store.mapMatches
                if let index = hits.firstIndex(where: { $0.id == row.id }), hits.count > 1 {
                    Text("\(index+1) / \(hits.count)").font(.caption.monospacedDigit())
                    Button {
                        Task { await store.stepHit(-1) }
                    } label: {
                        Image(systemName: "chevron.left").frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("上一条可定位结果")
                    Button {
                        Task { await store.stepHit(1) }
                    } label: {
                        Image(systemName: "chevron.right").frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("下一条可定位结果")
                }
            }
            Text(row.displayName + " · " + row.precision).font(.subheadline.weight(.semibold))
            Text(row.searchPath).font(.footnote).fixedSize(horizontal: false, vertical: true)
        }.padding(.horizontal, 14).padding(.bottom, 10).background(p.card, in: RoundedRectangle(cornerRadius: 12))
            .tint(p.brand)
    }
}
