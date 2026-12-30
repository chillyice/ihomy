import SwiftUI

struct ItemSceneView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @Bindable var store: ItemStore
    let plan: ItemFloorPlanResponse
    let searching: Bool
    @State private var projection: ItemSceneProjection
    @State private var localFocus: Int64?
    @State private var selected: Int64?
    @State private var roomId: Int64?
    @State private var pins = false
    @State private var locked = false
    @State private var finding = false
    @State private var session: ItemSceneSession
    @State private var night = false
    @State private var expanded = false
    @State private var fault = false
    @State private var waitingForFrame = true
    @State private var action = ""
    @State private var sequence = 0

    init(store: ItemStore, plan: ItemFloorPlanResponse, searching: Bool) {
        self.store = store
        self.plan = plan
        self.searching = searching
        _projection = State(initialValue: ItemSceneProjection(plan, focus: store.focusedItemId, outlines: store.outlines))
        _session = State(initialValue: ItemSceneSession(store.env, plan))
    }

    private var allow: Bool {
        !searching && !finding && localFocus == nil && store.focusedItemId == nil && store.currentHouse?.isShared == false &&
        store.isLoggedIn && store.floorReady && plan.planVersion != nil && phase == .active
    }

    private func pick(_ kind: String, _ id: Int64) {
        guard allow, !session.saving, session.pending.isEmpty, let state = session.snapshot else { return }
        if kind == "device", let device = state.devices.first(where: { $0.id == id }) {
            roomId = device.roomId
            selected = id
        } else if kind == "room", state.devices.contains(where: { $0.roomId == id }) {
            roomId = roomId == id ? nil : id
            selected = nil
        } else { return }
        expanded = false
    }

    private func locate(_ item: Int64?) {
        localFocus = item
        projection = ItemSceneProjection(plan, focus: item, outlines: store.outlines)
        locked = false
        finding = false
    }

    private func done() {
        if let localFocus, store.floorReady, store.floorPlan?.planVersion == plan.planVersion,
           let item = plan.safeItems.first(where: { $0.id == localFocus }) {
            store.focusedItemId = item.id
            store.selectedRoomId = item.roomId ?? plan.safeFurnitures.first { $0.id == item.furnitureId }?.roomId
            store.selectedFurnitureId = item.furnitureId
            store.focusToken += 1
        }
        dismiss()
    }

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                control("返回平面", action: done)
                Spacer()
                Text("\(store.currentFloor)F · 实景").font(.headline)
                Spacer()
                control(night ? "日景" : "夜景") { night.toggle() }
                if allow { control(expanded ? "设备" : "全景") { expanded.toggle() } }
            }
            GeometryReader { geo in
                let split = allow && !expanded
                let wide = geo.size.width > 680 || geo.size.width > geo.size.height * 1.5
                let panelWidth = split && wide ? min(350, geo.size.width * 0.45) : 0
                let height = split && !wide ? geo.size.height * 0.57 : geo.size.height
                ZStack(alignment: .topLeading) {
                    stage.frame(width: geo.size.width - panelWidth, height: height)
                    if split {
                        console
                            .frame(width: wide ? panelWidth : geo.size.width,
                                   height: wide ? height : max(0, geo.size.height - height - 8))
                            .frame(width: geo.size.width, height: geo.size.height, alignment: .bottomTrailing)
                    }
                }
            }
            if let detail = projection.description {
                Text(detail)
                    .font(.subheadline.weight(.semibold))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.vertical, 8)
                    .accessibilityLabel(Text(detail))
                    .accessibilityIdentifier("item.scene.location")
            } else if searching {
                Text("请在平面图选择一件物品，寻物期间已收起设备。").font(.footnote)
            } else if store.currentHouse?.isShared == true {
                Text("协作房屋仅显示户型。").font(.footnote)
            }
        }
        .padding(.horizontal, 12)
        .sheet(isPresented: $finding) {
            ItemSceneFinder(plan: plan) { locate($0) }
        }
        .onChange(of: phase) { _, state in
            // 只有离开前台才重建画布。普通寻物弹层退场时不会再发一次首帧事件。
            if state != .active { waitingForFrame = true }
        }
        .onChange(of: allow) { _, flag in
            if !flag { pins = false; roomId = nil; selected = nil }
        }
        .task(id: "\(allow)-\(session.reload)") {
            if allow {
                await session.watch {
                    dismiss()
                    Task { await store.loadFloorPlan() }
                }
            } else { session.clear() }
        }
        .onDisappear { session.clear() }
    }

    private func control(_ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(Color.accentColor)
        .accessibilityLabel(Text(label))
    }

    @ViewBuilder private var scene: some View {
        let devices = allow ? session.snapshot?.devices ?? [] : []
        if fault {
            ItemSceneSketch(plan: plan, outlines: store.outlines, target: projection.target,
                            devices: devices, night: night, locked: locked, pins: pins,
                            selected: selected, roomId: roomId, action: action, sequence: sequence, pick: pick)
                .overlay(alignment: .topTrailing) {
                    Button { waitingForFrame = true; fault = false } label: {
                        Label("简化实景 · 重试", systemImage: "arrow.clockwise")
                            .font(.footnote.weight(.semibold))
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .background(.regularMaterial, in: Capsule())
                            .frame(minHeight: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("item.scene.retry")
                    .accessibilityHint("重试加载精细实景")
                    .padding(6)
                }
        } else {
            ItemSceneCanvas(
                model: projection.model,
                frameData: projection.frameData(devices, night: night,
                                                pins: pins, focus: selected, room: roomId, locked: locked),
                sequence: sequence, action: action, pick: pick,
                firstFrame: { waitingForFrame = false }, failure: { fault = true }
            )
            .overlay {
                if waitingForFrame {
                    ZStack {
                        Color(uiColor: .secondarySystemBackground)
                        ProgressView("正在生成实景…")
                            .accessibilityIdentifier("item.scene.loading")
                    }
                    .task {
                        // 补上文档尚未执行、脚本内超时尚未生效的启动阶段。
                        do { try await Task.sleep(for: .seconds(22)) } catch { return }
                        if !Task.isCancelled && waitingForFrame { fault = true }
                    }
                }
            }
        }
    }

    private var stage: some View {
        VStack(spacing: 6) {
            if phase == .active {
                // 首帧、降级和重试只换画布，操作区不跟随 WebKit 的内容尺寸移动。
                GeometryReader { geo in
                    scene.frame(width: geo.size.width, height: geo.size.height)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .contentShape(Rectangle())
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        if !searching && store.focusedItemId == nil {
                            control("本层寻物") { finding = true }
                            if localFocus != nil { control("清除定位") { locate(nil) } }
                        }
                        control(locked ? "解锁视角" : "锁定视角") { locked.toggle() }
                        if allow && session.snapshot?.devices.isEmpty == false {
                            control(pins ? "收起标记" : "设备标记") { pins.toggle() }
                        }
                        if !locked {
                            camera("俯视／斜视","flat")
                            camera("复位","reset")
                            camera("左转","left")
                            camera("右转","right")
                            camera("放大","in")
                            camera("缩小","out")
                        }
                    }
                }.frame(height: 48)
            }
        }.frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func camera(_ label: String, _ key: String) -> some View {
        Button { action = key; sequence += 1 } label: { Text(label).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle()) }
            .buttonStyle(.plain)
            .padding(.horizontal, 6)
            .background(.secondary.opacity(0.1), in: RoundedRectangle(cornerRadius: 10))
    }

    private var console: some View {
        ItemSceneConsole(plan: plan, session: session, selected: $selected, roomId: $roomId)
    }
}

private struct ItemSceneFinder: View {
    @Environment(\.dismiss) private var dismiss
    let plan: ItemFloorPlanResponse
    let choose: (Int64) -> Void
    @State private var query = ""

    var body: some View {
        NavigationStack {
            let rows = plan.sceneItems(query)
            List(rows) { row in
                Button { choose(row.id) } label: {
                    VStack(alignment: .leading, spacing: 5) {
                        Text(row.item.displayName).font(.headline)
                        Text(row.path).font(.subheadline).foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("item.scene.result.\(row.id)")
            }
            .overlay {
                if rows.isEmpty {
                    ContentUnavailableView("本层没有匹配物品", systemImage: "magnifyingglass",
                                           description: Text("可返回平面搜索全部房屋。"))
                }
            }
            .navigationTitle("\(plan.floor ?? 1)F · 本层寻物")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                        prompt: "名称、别名、位置、柜子或房间")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } } }
        }
    }
}

private struct ItemSceneConsole: View {
    let plan: ItemFloorPlanResponse
    let session: ItemSceneSession
    @Binding var selected: Int64?
    @Binding var roomId: Int64?
    @State private var binding: ItemPlanDevice?
    @State private var group: ItemPlanAction?

    private var status: String {
        if session.offline { return "连接中断" }
        switch session.snapshot?.link {
        case "live": return "实时"
        case "poll": return "定时更新"
        case "disabled": return "未设置"
        case "offline": return "连接中断"
        default: return "连接中"
        }
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("家庭设备 · \(status)").font(.headline)
                    Spacer()
                    Button("刷新") { session.reload += 1 }.frame(minHeight: 44)
                }
                if let snapshot = session.snapshot {
                    if !session.notice.isEmpty { Text(session.notice).font(.footnote) }
                    if snapshot.link == "disabled" { Text("请先在智能家居中设置 Home Assistant。") }
                    else if snapshot.online && snapshot.devices.isEmpty { Text("本层还没有关联设备。") }
                    else if !snapshot.control && snapshot.online { Text("当前账号仅可查看状态。") }
                    roomChoices(snapshot)
                    let shown = snapshot.devices.filter { roomId == nil || roomId == $0.roomId }
                    quickActions(snapshot, rows: shown)
                    ForEach(shown) { device in
                        deviceRow(device, snapshot)
                    }
                    if snapshot.manage, let choices = snapshot.choices, !choices.isEmpty {
                        Text("关联设备").font(.headline)
                        ForEach(choices) { option in
                            Button {
                                binding = option
                            } label: {
                                HStack {
                                    Text(option.name)
                                    Spacer()
                                    if option.review == true { Text("需核对") }
                                    else if option.roomId != nil { Text("已绑定") }
                                    Image(systemName: "mappin.and.ellipse")
                                }.frame(minHeight: 44).contentShape(Rectangle())
                            }
                        }
                    }
                } else if session.offline {
                    Text("连接中断，已暂停控制。")
                } else { ProgressView() }
            }
            .padding(.horizontal, 4)
        }
        .sheet(item: $binding) { choice in
            if session.snapshot?.manage == true,
               session.snapshot?.choices?.contains(where: { $0.id == choice.id && $0.anchorVersion == choice.anchorVersion }) == true {
                ItemSceneBinding(plan: plan, option: choice, session: session)
            } else {
                Button("位置已更新，返回设备列表") { binding = nil }
            }
        }
        .confirmationDialog(group?.title ?? "执行场景",
                            isPresented: Binding(get: { group != nil },set: { if !$0 { group = nil } }),
                            titleVisibility: .visible, presenting: group) { g in
            Button("确认执行") { Task { await session.run(g) } }
        } message: { g in
            Text(g.rows.map { [$0.room, $0.name, $0.caption].compactMap { $0 }.joined(separator: " · ") }
                .joined(separator: "\n") + (g.scene == nil ? "" : "\n场景执行后将逐台回读。请核对设备是否达到预期。"))
        }
        .onChange(of: session.snapshot?.manage) { _, flag in if flag != true { binding = nil } }
        .onChange(of: session.snapshot?.stamp) { _, _ in
            guard let state = session.snapshot else { selected = nil; roomId = nil; group = nil; return }
            if group?.valid(state) != true { group = nil }
            if !state.devices.contains(where: { $0.roomId == roomId }) { roomId = nil }
            if !state.devices.contains(where: { $0.id == selected }) { selected = nil }
        }
    }

    @ViewBuilder private func roomChoices(_ state: PlanDeviceList) -> some View {
        let rooms = (plan.rooms ?? []).filter { room in state.devices.contains { $0.roomId == room.id } }
        if rooms.count > 1 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    Button("全层") { selected = nil; roomId = nil }.disabled(roomId == nil)
                    ForEach(Array(rooms.enumerated()), id: \.offset) { i, room in
                        Button("\(i + 1) · \(room.name ?? "")") { selected = nil; roomId = room.id }
                            .disabled(roomId == room.id)
                    }
                }
                .buttonStyle(.bordered).frame(minHeight: 44)
            }
        }
    }

    @ViewBuilder private func quickActions(_ state: PlanDeviceList, rows: [ItemPlanDevice]) -> some View {
        let lights = rows.filter { $0.domain == "light" && $0.available == true && $0.controllable == true }
        let scenes = state.scenes.filter { scene in scene.ids.allSatisfy { id in rows.contains { $0.id == id } } }
        if state.control && (lights.count > 1 || !scenes.isEmpty) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    if lights.count > 1 {
                        Button("全部开灯") { group = ItemPlanAction(rows: lights, turnOn: true) }
                        Button("全部关灯") { group = ItemPlanAction(rows: lights) }
                    }
                    ForEach(scenes) { scene in
                        Button(scene.name) {
                            group = ItemPlanAction(rows: rows.filter { scene.ids.contains($0.id) }, scene: scene)
                        }
                    }
                }
                .buttonStyle(.bordered).frame(minHeight: 44)
                .disabled(!state.online || session.saving || !session.pending.isEmpty)
            }
        }
    }

    private func deviceRow(_ d: ItemPlanDevice, _ snapshot: PlanDeviceList) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button {
                    selected = selected == d.id ? nil : d.id
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            let number = (snapshot.devices.firstIndex { $0.id == d.id } ?? 0) + 1
                            Text("\(number) · \(d.name)").font(.headline)
                            Text([d.room,d.caption].compactMap { $0 }.joined(separator: " · ")).font(.subheadline)
                        }
                        Spacer()
                        Image(systemName: selected == d.id ? "chevron.up" : "chevron.down")
                    }.contentShape(Rectangle()).frame(minHeight: 44)
                }.buttonStyle(.plain)
                if snapshot.control && d.controllable == true {
                    Button(d.lit ? "关闭" : "开启") { Task { await session.command(d,d.power) } }
                        .buttonStyle(.bordered).frame(minHeight: 44).disabled(!session.accepts(d))
                }
            }
            if let text = session.receipts[d.id] { Text(text).font(.footnote) }
            if selected == d.id {
                if snapshot.control && d.controllable == true {
                    attributes(d).disabled(!session.accepts(d))
                }
                if snapshot.manage {
                    Button("调整位置") { binding = snapshot.choices?.first { $0.id == d.id } }.frame(minHeight: 44)
                }
            }
        }
        .padding(12)
        .background(.secondary.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))
    }

    @ViewBuilder private func attributes(_ d: ItemPlanDevice) -> some View {
        if let a = d.attributes {
            if d.domain == "light" && (a.brightness != nil || a.supported_color_modes?.contains(where: { $0 != "onoff" }) == true) {
                ItemSceneSlider(label: "亮度 %", value: (a.brightness ?? 255) * 100 / 255, low: 1, high: 100, step: 1) { v in
                    send(d,"turn_on","brightness",Int((v * 255 / 100).rounded()))
                }
            }
            if d.domain == "cover", let value = a.current_position, ((a.supported_features ?? 0) & 4) != 0 {
                ItemSceneSlider(label: "开合 %",value: value,low: 0,high: 100,step: 1) { send(d,"set_cover_position","position",Int($0)) }
            }
            if d.domain == "climate" {
                if let modes = a.hvac_modes {
                    IhomyChoiceField("模式", selection: Binding(
                        get: { d.state ?? "" }, set: { send(d, "set_hvac_mode", "hvac_mode", $0) }
                    ), options: modes.map { ($0, $0) }, showsTitle: true).frame(minHeight: 44)
                }
                if let value = a.temperature {
                    ItemSceneSlider(label: "设定温度",value: value,low: a.min_temp ?? 5,high: a.max_temp ?? 40,
                                    step: a.target_temp_step ?? 0.5) { send(d,"set_temperature","temperature",$0) }
                }
            }
            if d.domain == "media_player" && (d.state == "paused" || d.state == "playing") {
                Button(d.state == "playing" ? "暂停" : "播放") {
                    Task { await session.command(d, d.state == "playing" ? "media_pause" : "media_play") }
                }.frame(minHeight: 44)
            }
        }
    }

    private func send(_ d: ItemPlanDevice, _ service: String, _ key: String, _ value: any Encodable) {
        let data = ItemFields([key: value])
        Task { await session.command(d,service,data: data) }
    }
}

private struct ItemSceneSlider: View {
    let label: String
    let value, low, high, step: Double
    let send: (Double) -> Void
    @State private var local: Double?

    var body: some View {
        if low < high && step > 0 {
            Text(label + " · " + (local ?? value).formatted(.number.precision(.fractionLength(0...2))))
            Slider(value: Binding(get: { min(high,max(low,local ?? value)) }, set: { local = $0 }),
                   in: low...high, step: step) { editing in
                if !editing, let current = local { send(current); local = nil }
            }.accessibilityLabel(label)
        }
    }
}

private struct ItemSceneBinding: View {
    @Environment(\.dismiss) private var dismiss
    let plan: ItemFloorPlanResponse
    let option: ItemPlanDevice
    let session: ItemSceneSession
    @State private var roomId: Int64?
    @State private var point: CGPoint?
    @State private var height = "2.3"

    private var rooms: [ItemRoom] { plan.safeRooms.filter { ItemGeometry.parse($0.geometry).count >= 3 } }
    private var room: ItemRoom? { rooms.first { $0.id == roomId } ?? rooms.first }
    private var path: [CGPoint] { ItemGeometry.parse(room?.geometry).map(ItemGeometry.toCG) }
    private var validHeight: Double? {
        guard let value = Double(height.replacingOccurrences(of: ",", with: ".")), (0...12).contains(value) else { return nil }
        return value
    }

    var body: some View {
        NavigationStack {
            Form {
                IhomyChoiceField("所属房间", selection: Binding(
                    get: { room?.id ?? 0 }, set: { roomId = $0; point = nil }
                ), options: rooms.enumerated().map { index, room in
                    (room.id, "\(index + 1) · \(room.displayName)")
                }, showsTitle: true)
                Text(option.roomId == nil ? "点选房间内的安装位置。" : "保存后会替换原位置，请核对房间。")
                if path.count >= 3 {
                    sketch.frame(height: 190)
                    Button("放到室内中心") { point = ItemGeometry.interiorPoint(path) }
                }
                TextField("安装高度（米）", text: $height).keyboardType(.decimalPad)
                if !session.notice.isEmpty { Text(session.notice) }
                Button("保存位置") { save(point) }.disabled(session.saving || point == nil || validHeight == nil)
                if let bound = option.houseId, bound == plan.houseId {
                    Button("解除关联") { save(nil) }.disabled(session.saving)
                }
            }
            .navigationTitle(option.name)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("返回") { dismiss() } } }
        }
        .onAppear {
            let device = session.snapshot?.devices.first { $0.id == option.id }
            roomId = option.roomId
            if let device, let x = device.x, let y = device.y, path.count >= 3 {
                let box = ItemGeometry.polyBBox(path)
                point = CGPoint(x: box.minX + x * box.width, y: box.minY + y * box.height)
                height = String(device.height ?? 2.3)
            }
        }
    }

    private var sketch: some View {
        GeometryReader { geo in
            let box = ItemGeometry.polyBBox(path)
            let k = min((geo.size.width-14)/max(1,box.width),(geo.size.height-14)/max(1,box.height))
            let dx = geo.size.width/2-box.midX*k
            let dy = geo.size.height/2-box.midY*k
            Canvas { context, _ in
                func project(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x*k+dx, y: p.y*k+dy) }
                var border = Path()
                border.addLines(path.map(project))
                border.closeSubpath()
                context.fill(border,with: .color(.accentColor.opacity(0.08)))
                context.stroke(border,with: .color(.accentColor),lineWidth: 2)
                if let point {
                    let p = project(point)
                    context.fill(Path(ellipseIn: CGRect(x: p.x-7,y: p.y-7,width: 14,height: 14)),with: .color(.accentColor))
                }
            }
            .contentShape(Rectangle()).onTapGesture { tap in
                let candidate = CGPoint(x: (tap.x-dx)/k, y: (tap.y-dy)/k)
                point = ItemGeometry.contains(candidate,path) ? candidate : nil
            }
        }
    }

    private func save(_ point: CGPoint?) {
        guard let room else { return }
        Task { if await session.bind(option,to: room,point: point,height: validHeight ?? 0) { dismiss() } }
    }
}
