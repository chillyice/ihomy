import SwiftUI
import PhotosUI
import UIKit

// MARK: - 共用表单组件

struct ItemSheetHeader: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var cancelTitle: String = "取消"
    var confirmTitle: String = "确定"
    var confirmDisabled: Bool = false
    var showCancel: Bool = true
    let onCancel: () -> Void
    let onConfirm: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 10) {
            if showCancel {
                Button(cancelTitle, action: onCancel)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            Spacer(minLength: 4)
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 4)
            Button(confirmTitle, action: onConfirm)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(confirmDisabled ? palette.textTertiary : palette.brand)
                .disabled(confirmDisabled)
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 4)
        .background(palette.card)
        .overlay(alignment: .bottom) { Rectangle().fill(palette.line).frame(height: 1) }
    }
}

struct ItemFormField<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .top, spacing: 10) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 74, alignment: .leading)
                .padding(.top, 10)
            content()
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

struct ItemInputModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    var minHeight: CGFloat = 40

    func body(content: Content) -> some View {
        let palette = env.theme.palette
        content
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .frame(minHeight: minHeight, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }
}

extension View {
    func itemInputBox(minHeight: CGFloat = 40) -> some View {
        modifier(ItemInputModifier(minHeight: minHeight))
    }
}

struct ItemIntMenu: View {
    @Environment(AppEnvironment.self) private var env
    let placeholder: String
    let options: [(id: Int64, label: String)]
    @Binding var selection: Int64?
    var clearable: Bool = false

    var body: some View {
        let palette = env.theme.palette
        let selectedLabel = options.first(where: { $0.id == selection })?.label
        Menu {
            if clearable {
                Button("不选择") { selection = nil }
            }
            ForEach(options, id: \.id) { opt in
                Button(opt.label) { selection = opt.id }
            }
        } label: {
            HStack(spacing: 6) {
                Text(selectedLabel ?? placeholder)
                    .font(.system(size: 14))
                    .foregroundStyle(selectedLabel == nil ? palette.textTertiary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .itemInputBox()
        }
    }
}

private struct ItemStringMenu: View {
    @Environment(AppEnvironment.self) private var env
    let placeholder: String
    let options: [String]
    @Binding var selection: String

    var body: some View {
        let palette = env.theme.palette
        Menu {
            ForEach(options, id: \.self) { opt in
                Button(opt) { selection = opt }
            }
        } label: {
            HStack(spacing: 6) {
                Text(selection.isEmpty ? placeholder : selection)
                    .font(.system(size: 14))
                    .foregroundStyle(selection.isEmpty ? palette.textTertiary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .itemInputBox()
        }
    }
}

private struct ItemVisibilityPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var value: String

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 6) {
            ForEach(ItemDict.visibilityOptions, id: \.code) { opt in
                Button {
                    value = opt.code
                } label: {
                    Text(opt.label)
                        .font(.system(size: 12, weight: value == opt.code ? .semibold : .regular))
                        .foregroundStyle(value == opt.code ? palette.brandText : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(
                            value == opt.code ? palette.brand : palette.backgroundSecondary.opacity(0.7),
                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                        )
                }
                .buttonStyle(.plain)
            }
        }
    }
}

private struct ItemAudiencePicker: View {
    @Environment(AppEnvironment.self) private var env
    let state: ItemAudienceState
    @Binding var selected: Set<Int64>

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            if !state.loaded {
                Text("加载中…")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else if !state.canShare {
                Text("暂不可分享至圈外")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else {
                Text("选中的家庭也可见")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .lineSpacing(2)
                if state.families.isEmpty {
                    Text("请先加入亲友圈")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                } else {
                    LazyVStack(spacing: 0) {
                        ForEach(state.families) { fam in
                            Button {
                                if selected.contains(fam.familyId) { selected.remove(fam.familyId) }
                                else { selected.insert(fam.familyId) }
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: selected.contains(fam.familyId) ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(selected.contains(fam.familyId) ? palette.brand : palette.textTertiary)
                                    Text(fam.displayName)
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.text)
                                    Spacer(minLength: 4)
                                }
                                .padding(.vertical, 8)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            if fam.id != state.families.last?.id {
                                Rectangle().fill(palette.line).frame(height: 1)
                            }
                        }
                    }
                    .padding(.horizontal, 10)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
        }
    }
}

// MARK: - 物品表单(ItemFormDialog)

struct ItemFormSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let existing: ItemRow?
    @State private var draft: ItemDraft
    @State private var more = false
    @State private var expected: [Int64:Int64]
    @State private var saving = false
    @State private var uploading = false
    @State private var photoItem: PhotosPickerItem?
    @State private var editingPin = false
    @State private var cleared = false
    @State private var audience = ItemAudienceState()
    @State private var originalAudience = Set<Int64>()
    @State private var message = ""

    init(store: ItemStore, existing: ItemRow?, defaultFurniture: Int64? = nil, defaultRoom: Int64? = nil, seed: ItemDraft? = nil) {
        self.store = store
        self.existing = existing
        let room = store.allFurnitures.first { $0.id == defaultFurniture }?.roomId
        _draft = State(initialValue: seed ?? ItemDraft(row: existing,defaultRoom: room ?? defaultRoom,defaultFurniture: defaultFurniture))
        _more = State(initialValue: existing?.type == "INGREDIENT" || seed?.type == "INGREDIENT" || seed?.note.isEmpty == false)
        _expected = State(initialValue: store.versions)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var room: ItemRoom? { store.allRooms.first { $0.id == draft.roomId } }
    private var cabinet: ItemFurniture? { store.allFurnitures.first { $0.id == draft.furnitureId } }
    private var scale: Double {
        guard let room,let house = store.houses.first(where: { $0.id == room.houseId }) else { return 100 }
        return max(0.01,ItemFloorPlanDoc(raw: house.floorPlans).config(floor: room.floorValue).scale ?? 100)
    }
    private var shape: [CGPoint] {
        let path = ItemGeometry.parse(room?.geometry).map(ItemGeometry.toCG)
        if draft.furnitureId != nil {
            guard let box = cabinet?.box, ItemGeometry.fits(box,path) else { return [] }
            return ItemGeometry.corners(box)
        }
        return path
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(title: existing == nil ? "添加物品" : "编辑物品",confirmTitle: saving ? "保存中…" : "保存",
                confirmDisabled: saving || uploading || draft.name.isEmpty,
                onCancel: { if !saving { dismiss() } },onConfirm: { Task { await save() } })
            ScrollView {
                VStack(alignment: .leading,spacing: 12) {
                    if !message.isEmpty { Text(message).foregroundStyle(palette.danger).font(.footnote) }
                    field("名称","如备用钥匙",$draft.name)
                    ItemDestination(store: store,room: draft.roomId,furniture: draft.furnitureId,family: existing?.familyId) { rid,fid in
                        draft.select(room: rid,furniture: fid,restoring: cleared ? nil : existing)
                    }
                    field("位置说明","如左侧第二层",$draft.position)
                    if let existing, !draft.sameAnchor(existing) {
                        Text("原位置 · " + existing.searchPath).font(.footnote)
                        if existing.markSource == "MANUAL" {
                            Text("改放后原标点会清除，可在新位置重新标点。").font(.footnote)
                        }
                    }
                    pinControls
                    ItemFormField(label: "可见性") { ItemVisibilityPicker(value: $draft.visibility) }
                    if draft.visibility == "CIRCLE" {
                        ItemAudiencePicker(state: audience,selected: $audience.selected)
                    }
                    DisclosureGroup("图片、别名、数量与更多资料",isExpanded: $more) {
                        VStack(alignment: .leading,spacing: 12) {
                            field("别名","多个名字用逗号分隔",$draft.aliases)
                    ItemFormField(label: "类别") {
                        Picker("类别",selection: $draft.type) {
                            ForEach(ItemDict.itemTypes,id: \.self) { Text(ItemDict.itemTypeLabel($0)).tag($0) }
                        }.labelsHidden()
                    }
                    field("数量","数量",$draft.quantity,.decimalPad)
                    field("单位","如件、盒",$draft.unit)
                    if draft.type == "INGREDIENT" || !draft.storedAt.isEmpty || !draft.shelfLife.isEmpty { lifetime }
                    photo
                    field("备注","补充说明",$draft.note)
                        }.padding(.top,8)
                    }
                }.padding(16)
            }.scrollDismissesKeyboard(.interactively)
        }
        .background(palette.background.ignoresSafeArea())
        .interactiveDismissDisabled(saving || uploading)
        .itemFeedback(store)
        .sheet(isPresented: $editingPin) {
            ItemPinSheet(store: store,shape: shape,scale: scale,pin: draft.pin,
                         reference: !cleared && draft.sameAnchor(existing) ? ItemGeometry.historical(existing,in: shape) : nil) {
                draft.pin = $0
                cleared = false
            }
        }
        .task {
            audience = await store.fetchAudience(itemId: existing?.id,applyDefaults: existing == nil)
            originalAudience = audience.selected
        }
        .onChange(of: photoItem) { _,picked in
            guard let picked else { return }
            Task {
                uploading = true
                defer { uploading = false; photoItem = nil }
                if let data = try? await picked.loadTransferable(type: Data.self),
                   let url = await store.uploadImage(data: data,filename: "item.jpg",mimeType: "image/jpeg") {
                    draft.imageUrl = url
                } else { message = "图片上传失败，请重新选择" }
            }
        }
    }

    private func field(_ title: String,_ hint: String,_ value: Binding<String>,_ keyboard: UIKeyboardType = .default) -> some View {
        ItemFormField(label: title) { TextField(hint,text: value).keyboardType(keyboard).itemInputBox() }
    }

    @ViewBuilder private var pinControls: some View {
        HStack {
            if shape.count >= 3 {
                Button(draft.pin == nil ? "标记位置" : "调整标点") { editingPin = true }.buttonStyle(.bordered)
            } else { Text("可先保存文字位置，画好轮廓或摆好家具后再标点。").font(.footnote) }
            Spacer()
            if draft.pin != nil || (!cleared && draft.sameAnchor(existing) && existing?.relX != nil) {
                Button("清除标点",role: .destructive) { draft.pin = nil; cleared = true }
            }
        }.frame(minHeight: 44)
    }

    @ViewBuilder private var lifetime: some View {
        field("存放时间","yyyy-MM-dd HH:mm:ss",$draft.storedAt)
        ItemFormField(label: "保质期") {
            HStack {
                TextField("天数或月数",text: $draft.shelfLife).keyboardType(.numberPad).itemInputBox()
                Picker("单位",selection: Binding(get: { draft.shelfLifeUnit.isEmpty ? "DAY" : draft.shelfLifeUnit },
                                                set: { draft.shelfLifeUnit = $0 })) {
                    Text("天").tag("DAY"); Text("月").tag("MONTH"); Text("年").tag("YEAR")
                }.labelsHidden()
            }
        }
    }

    @ViewBuilder private var photo: some View {
        ItemFormField(label: "图片") {
            HStack {
                PhotosPicker(selection: $photoItem,matching: .images) {
                    if draft.imageUrl.isEmpty { Label("选择图片",systemImage: "photo") }
                    else { RemoteImage(path: draft.imageUrl).frame(width: 108,height: 74).clipShape(RoundedRectangle(cornerRadius: 8)) }
                }.disabled(uploading)
                if uploading { ProgressView() }
                else if !draft.imageUrl.isEmpty { Button("移除",role: .destructive) { draft.imageUrl = "" } }
            }
        }
    }

    private func save() async {
        guard !saving && !uploading else { return }
        saving = true
        defer { saving = false }
        do {
            if draft.visibility == "CIRCLE" && existing?.visibility != "CIRCLE" && (!audience.loaded || !audience.canShare) {
                throw ItemIssue("请先确认分享范围")
            }
            let id = try await store.saveItem(existing: existing,draft: draft,expected: expected,clearPin: cleared)
            if audience.loaded && audience.canShare &&
                (existing?.visibility != draft.visibility || audience.selected != originalAudience) &&
                (existing?.visibility == "CIRCLE" || draft.visibility == "CIRCLE") {
                let targets = draft.visibility == "CIRCLE" ? Array(audience.selected) : []
                _ = await store.saveAudience(itemId: id,familyIds: targets)
            }
            dismiss()
        } catch { message = error.localizedDescription }
    }
}

// MARK: - 房子表单(HouseDialog)

struct ItemHouseSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    var existing: ItemHouse?

    @State private var name: String
    @State private var address: String
    @State private var saving = false

    init(store: ItemStore, existing: ItemHouse? = nil) {
        self.store = store
        self.existing = existing
        _name = State(initialValue: existing?.name ?? "")
        _address = State(initialValue: existing?.address ?? "")
    }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: existing == nil ? "添加房子" : "编辑房子",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(spacing: 12) {
                    ItemFormField(label: "房子") {
                        TextField("如：自住房/度假屋", text: $name)
                            .itemInputBox()
                    }
                    ItemFormField(label: "地址") {
                        TextField("如：幸福路 88 号", text: $address)
                            .itemInputBox()
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
    }

    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写房子名", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        if await store.saveHouse(existing: existing, name: trimmed, address: address) { dismiss() }
    }
}

// MARK: - 房间表单(RoomDialog)

struct ItemRoomSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    var existing: ItemRoom?
    var initialHouseId: Int64?
    var initialFloor: Int
    var initialGeometry: [CGPoint]?
    @State private var attachTo: Int64?
    var initialName: String = ""

    @State private var houseId: Int64?
    @State private var name: String
    @State private var floorText: String
    private var floor: Int { Int(floorText) ?? initialFloor }
    @State private var note: String
    @State private var saving = false

    init(store: ItemStore, existing: ItemRoom? = nil, initialHouseId: Int64? = nil, initialFloor: Int = 1, initialGeometry: [CGPoint]? = nil, initialName: String = "") {
        self.store = store
        self.existing = existing
        self.initialHouseId = initialHouseId
        self.initialFloor = initialFloor
        self.initialGeometry = initialGeometry
        _attachTo = State(initialValue: initialGeometry == nil ? nil : existing?.id)
        self.initialName = initialName
        _houseId = State(initialValue: existing?.houseId ?? initialHouseId)
        _name = State(initialValue: existing?.name ?? initialName)
        _floorText = State(initialValue: String(existing?.floor ?? initialFloor))
        _note = State(initialValue: existing?.note ?? "")
    }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: initialGeometry != nil ? "保存轮廓" : existing == nil ? "添加房间" : "编辑房间",
                cancelTitle: initialGeometry == nil ? "取消" : "返回修改",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(spacing: 12) {
                    if let shape = initialGeometry {
                        ItemShapePreview(paths: [shape])
                        Text(store.currentHouseLabel + " · \(floor)F   " +
                             String(format: "%.2f m²",ItemGeometry.area(shape)/store.floorScale/store.floorScale))
                        let choices = store.roomsInHouse.filter { $0.floorValue == floor && ItemGeometry.parse($0.geometry).isEmpty }
                        if !choices.isEmpty {
                            ItemFormField(label: "补画给") {
                                ItemIntMenu(placeholder: "新建房间",options: choices.map { ($0.id,$0.displayName) },
                                            selection: $attachTo,clearable: true)
                            }
                        }
                    } else if existing == nil {
                        ItemFormField(label: "房子") {
                            ItemIntMenu(placeholder: "请选择房子",options: store.houses.map { ($0.id,store.houseLabel($0)) },
                                        selection: $houseId)
                        }
                    }
                    if initialGeometry == nil {
                        ItemFormField(label: "楼层") {
                            HStack {
                                TextField("整数层号，可用负数或 0", text: $floorText)
                                    .keyboardType(.numbersAndPunctuation).itemInputBox()
                                Stepper("楼层 \(floor)F", value: Binding(get: { floor }, set: { floorText = String($0) }),
                                        in: Int(Int32.min)...Int(Int32.max)).labelsHidden()
                            }
                        }
                    }
                    if attachTo != nil {
                        Text("只更新本房间的轮廓，保留原编号、备注、家具和物品。").font(.subheadline)
                    } else {
                        ItemFormField(label: "房间") { TextField("如客厅、主卧、厨房",text: $name).itemInputBox() }
                        if existing == nil {
                            ScrollView(.horizontal,showsIndicators: false) {
                                HStack {
                                    ForEach(["客厅","书房","玄关","卧室","厨房","卫生间","阳台"],id: \.self) { title in
                                        Button(title) { name = title }.buttonStyle(.bordered)
                                    }
                                }
                            }
                        }
                        ItemFormField(label: "备注") { TextField("补充说明",text: $note).itemInputBox() }
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .onAppear {
            if houseId == nil { houseId = store.currentHouseId }
        }
    }

    private func save() async {
        guard !saving else { return }
        guard Int32(floorText) != nil else { store.showToast("请输入有效的整数层号，可用负数和 0",style: .warning); return }
        let target = initialGeometry == nil ? existing : store.allRooms.first { $0.id == attachTo }
        let trimmed = (target != nil && initialGeometry != nil ? target?.displayName ?? "" : name).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写房间名", style: .warning)
            return
        }
        if initialGeometry == nil && existing == nil && houseId == nil {
            store.showToast("请选择房子", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        let geometry = initialGeometry.map { ItemGeometry.encodeCG($0) }
        if let saved = await store.saveRoom(existing: target, houseId: houseId, name: trimmed, floor: floor, note: note, geometry: geometry) {
            if saved.houseId == store.currentHouseId, saved.floorValue != store.currentFloor {
                await store.switchFloor(saved.floorValue)
            }
            dismiss()
        }
    }
}

// MARK: - 家具表单(FurDialog)

struct ItemFurnitureSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    var existing: ItemFurniture?
    var initialRoomId: Int64?

    @State private var roomId: Int64?
    @State private var name: String
    @State private var type: String
    @State private var note: String
    @State private var saving = false

    init(store: ItemStore, existing: ItemFurniture? = nil, initialRoomId: Int64? = nil) {
        self.store = store
        self.existing = existing
        self.initialRoomId = initialRoomId
        _roomId = State(initialValue: existing == nil ? initialRoomId : existing?.roomId)
        _name = State(initialValue: existing?.name ?? "")
        _type = State(initialValue: existing?.type ?? "衣柜")
        _note = State(initialValue: existing?.note ?? "")
    }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: existing == nil ? "添加家具" : "编辑家具",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(spacing: 12) {
                    ItemFormField(label: "房间") {
                        if existing?.hasGeometry == true {
                            let room = store.allRooms.first { $0.id == existing?.roomId }
                            Text(room.map { store.destinationLabel($0) } ?? "待核对房间")
                            Text("已摆放的家具请在图上移动，或先放回家具库。").font(.footnote)
                        } else {
                            let house = store.allRooms.first { $0.id == existing?.roomId }?.houseId
                            let rooms = store.allRooms.filter { house == nil || $0.houseId == house }
                            ItemIntMenu(placeholder: "放入家具库", options: rooms.map { ($0.id, store.destinationLabel($0)) },
                                        selection: $roomId, clearable: existing?.roomId == nil)
                        }
                    }
                    ItemFormField(label: "家具") {
                        TextField("如：柜子/茶几/冰箱", text: $name)
                            .itemInputBox()
                    }
                    ItemFormField(label: "类型") {
                        VStack(alignment: .leading, spacing: 8) {
                            TextField("", text: $type)
                                .itemInputBox()
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 6) {
                                    ForEach(ItemDict.furnitureTypes, id: \.self) { tp in
                                        Button {
                                            type = tp
                                        } label: {
                                            Text(tp)
                                                .font(.system(size: 12, weight: type == tp ? .semibold : .regular))
                                                .foregroundStyle(type == tp ? palette.brandText : palette.textSecondary)
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 6)
                                                .background(type == tp ? palette.brand : palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                    ItemFormField(label: "备注") {
                        TextField("", text: $note)
                            .itemInputBox()
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .onAppear {
            if roomId == nil && existing == nil {
                roomId = store.roomFilter
            }
        }
    }

    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写家具名", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        if await store.saveFurniture(existing: existing, roomId: roomId, name: trimmed, type: type, note: note) != nil {
            dismiss()
        }
    }
}

// MARK: - 家具物品明细(FurnItemsDialog + FurnItemEditDialog)

struct ItemFurnitureItemsSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let furnitureId: Int64

    @State private var showEditFurniture = false
    @State private var editName = ""
    @State private var editType = ""
    @State private var editNote = ""
    @State private var showAddItem = false
    @State private var editItem: ItemRow?
    var nearby: Set<Int64> = []
    @State private var showAll = false
    @State private var batch = false
    @State private var picking = false
    @State private var chosen = Set<Int64>()
    @State private var cabinetSearch = ""
    @State private var pendingDelete: ItemRow?
    @State private var showDeleteConfirm = false
    @State private var reloadToken = 0

    private var palette: ThemePalette { env.theme.palette }

    private var furniture: ItemFurniture? {
        _ = reloadToken
        return store.floorPlan?.safeFurnitures.first(where: { $0.id == furnitureId }) ?? store.allFurnitures.first(where: { $0.id == furnitureId })
    }
    private var furnItems: [ItemRow] {
        _ = reloadToken
        return store.items.filter { row in
            row.furnitureId == furnitureId && (showAll || nearby.isEmpty || nearby.contains(row.id)) && (cabinetSearch.isEmpty ||
                [row.name,row.aliases,row.position].compactMap { $0 }.joined(separator: " ").localizedCaseInsensitiveContains(cabinetSearch))
        }
    }
    private var title: String {
        if let f = furniture { return "\(f.displayName) - 物品" }
        return "物品"
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: title,
                cancelTitle: "关闭",
                confirmTitle: "完成",
                showCancel: false,
                onCancel: { dismiss() },
                onConfirm: { dismiss() }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 8) {
                        Button {
                            showAddItem = true
                        } label: {
                            Label("添加物品", systemImage: "plus")
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        Button {
                            if let f = furniture {
                                editName = f.displayName
                                editType = f.type ?? ""
                                editNote = f.note ?? ""
                                showEditFurniture = true
                            }
                        } label: {
                            Label("编辑家具", systemImage: "pencil")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        Spacer()
                    }
                    if !nearby.isEmpty {
                        Button(showAll ? "仅看附近的标点" : "显示柜内全部物品") { showAll.toggle() }
                    }
                    HStack {
                        TextField("查找柜内物品",text: $cabinetSearch).itemInputBox()
                        Button(picking ? "取消" : "多选") { picking.toggle(); chosen = [] }
                    }
                    if picking {
                        let hidden = chosen.subtracting(Set(furnItems.map(\.id))).count
                        Button("改放 \(chosen.count) 件 · 当前隐藏 \(hidden) 件") { batch = true }
                            .disabled(chosen.isEmpty || chosen.count > 200)
                        if chosen.count > 200 { Text("一次最多改放 200 件").font(.footnote) }
                    }
                    Text("共 \(furnItems.count) 件").font(.footnote)
                    if furnItems.isEmpty {
                        Text(cabinetSearch.isEmpty ? "还没有物品" : "没有匹配的物品")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 28)
                    } else {
                        VStack(spacing: 0) {
                            ForEach(furnItems) { it in
                                HStack(spacing: 8) {
                                    if picking && store.canModify(it) {
                                        Button {
                                            if chosen.contains(it.id) { chosen.remove(it.id) } else { chosen.insert(it.id) }
                                        } label: {
                                            Image(systemName: chosen.contains(it.id) ? "checkmark.circle.fill" : "circle")
                                                .frame(width: 36,height: 40)
                                        }.accessibilityLabel(chosen.contains(it.id) ? "取消选择" : "选择")
                                    }
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(it.displayName)
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        Text([it.typeLabel, it.position ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                            .font(.system(size: 12))
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    Spacer(minLength: 4)
                                    if !picking && it.canLocate {
                                        Button {
                                            dismiss()
                                            Task { await store.locateItem(it) }
                                        } label: {
                                            Image(systemName: "mappin.and.ellipse").frame(width: 36,height: 40)
                                        }.accessibilityLabel("查看" + it.precision)
                                    }
                                    if !picking && store.canModify(it) {
                                        Button {
                                            editItem = it
                                        } label: {
                                            Image(systemName: "pencil").frame(width: 28, height: 28)
                                        }
                                        .buttonStyle(.plain)
                                        .foregroundStyle(palette.brand)
                                        Button {
                                            pendingDelete = it
                                            showDeleteConfirm = true
                                        } label: {
                                            Image(systemName: "trash").frame(width: 28, height: 28)
                                        }
                                        .buttonStyle(.plain)
                                        .foregroundStyle(palette.danger)
                                    } else if !store.canModify(it) { Text("只读").font(.caption) }
                                }
                                .padding(.vertical, 8)
                                if it.id != furnItems.last?.id {
                                    Rectangle().fill(palette.line).frame(height: 1)
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.border, lineWidth: 1))
                    }

                    if showEditFurniture {
                        VStack(alignment: .leading, spacing: 10) {
                            ItemFormField(label: "家具") { TextField("", text: $editName).itemInputBox() }
                            ItemFormField(label: "类型") { TextField("", text: $editType).itemInputBox() }
                            ItemFormField(label: "备注") {
                                TextEditor(text: $editNote)
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.text)
                                    .scrollContentBackground(.hidden)
                                    .frame(minHeight: 60)
                                    .padding(6)
                                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10))
                            }
                            HStack(spacing: 8) {
                                Button("确定") { Task { await saveFurnEdit() } }
                                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                                Button("取消") { showEditFurniture = false }
                                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            }
                        }
                        .padding(.top, 12)
                        .overlay(alignment: .top) { Rectangle().fill(palette.border).frame(height: 1) }
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .sheet(isPresented: $batch) {
            ItemBatchFurnitureSheet(store: store, selectedIds: chosen.sorted()) {
                chosen = []
                picking = false
                reloadToken += 1
            }
        }
        .sheet(isPresented: $showAddItem) {
            ItemFormSheet(store: store,existing: nil,defaultFurniture: furnitureId)
        }
        .sheet(item: $editItem) { it in
            ItemFormSheet(store: store,existing: it)
        }
        .alert("确定删除该物品吗？", isPresented: $showDeleteConfirm, presenting: pendingDelete) { item in
            Button("删除", role: .destructive) { Task { await delete(item) } }
            Button("取消", role: .cancel) { pendingDelete = nil }
        }
    }

    private func saveFurnEdit() async {
        let trimmed = editName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写家具名", style: .warning)
            return
        }
        guard let f = furniture else { return }
        if await store.saveFurniture(existing: f, roomId: f.roomId, name: trimmed, type: editType, note: editNote) != nil {
            showEditFurniture = false
            reloadToken += 1
        }
    }

    private func delete(_ item: ItemRow) async {
        pendingDelete = nil
        await store.deleteItem(id: item.id)
        reloadToken += 1
    }
}

// MARK: - 房屋协作

struct ItemHouseShareSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let house: ItemHouse

    @State private var state = ItemHouseShareState()
    @State private var checked: Set<Int64> = []
    @State private var saving = false

    private var palette: ThemePalette { env.theme.palette }

    private var removed: [ItemHouseShare] {
        state.original.filter { !checked.contains($0.familyId) }
    }
    private var revokeNames: String {
        removed.map { $0.familyName ?? "家庭 \($0.familyId)" }.joined(separator: "、")
    }
    private var canSave: Bool {
        state.loaded && state.errorText == nil && state.version != nil && !saving &&
            checked != Set(state.original.map(\.familyId))
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "共享给其他家庭",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: !canSave,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("把「\(house.displayName)」共享给选中的家庭后，对方家庭成员可以一起维护这座房子：增删改房间、家具与物品，编辑户型图。房子本身仍归你家，删除与调整共享只归你家家长；对方录入的私密物品只有他自己能看到。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)
                    if state.loaded, state.errorText == nil {
                        if state.version == nil {
                            Text("请升级服务后调整协作").foregroundStyle(palette.textSecondary)
                        } else if !removed.isEmpty {
                            Text("将撤销协作：\(revokeNames)").foregroundStyle(palette.danger)
                        }
                    }
                    if !state.loaded {
                        LoadingBlock()
                    } else if let error = state.errorText {
                        ErrorBanner(message: error) {
                            Task { await load() }
                        }
                    } else if state.candidates.isEmpty {
                        EmptyStateView(icon: "person.2", title: "你还没有加入其他家庭，暂时没有可共享的对象")
                    } else {
                        VStack(spacing: 0) {
                            ForEach(state.candidates) { fam in
                                Button {
                                    if checked.contains(fam.familyId) { checked.remove(fam.familyId) }
                                    else { checked.insert(fam.familyId) }
                                } label: {
                                    HStack(spacing: 8) {
                                        Image(systemName: checked.contains(fam.familyId) ? "checkmark.square.fill" : "square")
                                            .foregroundStyle(checked.contains(fam.familyId) ? palette.brand : palette.textTertiary)
                                        Text(fam.name?.isEmpty == false ? fam.name! : "家庭")
                                            .font(.system(size: 14))
                                            .foregroundStyle(palette.text)
                                        if fam.isCurrent == true {
                                            TagChip(text: "当前家庭")
                                        }
                                        Spacer(minLength: 4)
                                    }
                                    .frame(minHeight: 44)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                if fam.id != state.candidates.last?.id {
                                    Rectangle().fill(palette.line).frame(height: 1)
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.border, lineWidth: 1))
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .interactiveDismissDisabled(saving || store.question != nil)
        .itemFeedback(store)
        .task { await load() }
    }

    private func load() async {
        state = ItemHouseShareState()
        state = await store.openHouseShare(houseId: house.id)
        checked = state.checked
    }

    private func save() async {
        guard canSave, let version = state.version else { return }
        saving = true
        defer { saving = false }
        if !removed.isEmpty {
            guard await store.ask("撤销房屋协作？", "以下家庭将不能再共同维护「\(house.displayName)」：\(revokeNames)", button: "撤销协作") else { return }
        }
        if await store.saveHouseShares(houseId: house.id, familyIds: Array(checked), version: version) {
            dismiss()
        }
    }
}

// MARK: - AI 智能登记(AiRegisterDialog)

struct ItemAiRegisterSheet: View {
    @Environment(\.scenePhase) private var scene
    @State private var voiceSession = 0
    @State private var picked = false
    @State private var manual: ItemDraft?
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore

    @State private var text: String
    @State private var reply = ""
    @State private var registration: ItemRegistration?
    @State private var chosen: Int64?
    @State private var toRoom: Int64?
    @State private var toFurniture: Int64?
    @State private var location = ""
    @State private var expected = [Int64:Int64]()
    @State private var putting = false
    @State private var processing = false
    @State private var voice = WarmVoiceRecorder()
    @State private var autoStopTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }

    init(store: ItemStore, initialText: String = "") {
        self.store = store
        _text = State(initialValue: initialText)
    }

    private var selected: ItemRow? {
        registration?.matches?.first(where: { $0.id == chosen })
    }

    private var validTarget: Bool {
        guard picked else { return false }
        let room = store.allRooms.first { $0.id == toRoom }
        let cabinet = store.allFurnitures.first { $0.id == toFurniture }
        guard toRoom == room?.id, toFurniture == cabinet?.id else { return false }
        return ItemRegistration.accepts(owner: selected?.familyId,home: env.session.user?.familyId,
                                         room: room,furniture: cabinet)
    }

    private var ready: Bool {
        guard !processing, !putting, !voice.recording, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              text.utf16.count <= 200 else { return false }
        return registration == nil || (chosen != nil && validTarget && location.utf16.count <= 50)
    }

    private func select(_ id: Int64) {
        let proposed = registration?.plan.position ?? ""
        if location.isEmpty || location == (proposed.isEmpty ? selected?.position ?? "" : proposed) {
            location = proposed.isEmpty ? registration?.matches?.first(where: { $0.id == id })?.position ?? "" : proposed
        }
        chosen = id
        if !validTarget { toRoom = nil; toFurniture = nil; picked = false }
    }

    private func editManually() {
        var seed = ItemDraft(row: nil,defaultRoom: validTarget ? toRoom : nil,
                             defaultFurniture: validTarget ? toFurniture : nil)
        if let plan = registration?.plan {
            seed.name = plan.name ?? ""
            seed.type = plan.type ?? "OTHER"
            seed.aliases = plan.aliases ?? ""
            seed.quantity = plan.quantity.map { String($0) } ?? "1"
            seed.unit = plan.unit ?? ""
            seed.position = location
        } else { seed.note = text }
        manual = seed
    }

    var body: some View {
        if let manual { ItemFormSheet(store: store,existing: nil,seed: manual) }
        else {
            previewForm.itemFeedback(store)
                .interactiveDismissDisabled(putting || store.question != nil)
                .onDisappear { cancelVoice() }
                .onChange(of: scene) { _,phase in if phase == .background { cancelVoice() } }
        }
    }

    private var previewForm: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "AI 智能登记物品",
                confirmTitle: putting ? "处理中…" : registration == nil ? "预览" : chosen == 0 ? "核对新物品" : "确认移动",
                confirmDisabled: !ready,
                onCancel: { if !putting { dismiss() } },
                onConfirm: { Task { await confirmPut() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Text("用文字或语音说明放置位置。先核对物品与目的地，确认时才会保存。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)
                    TextEditor(text: $text)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .scrollContentBackground(.hidden)
                        .frame(minHeight: 86)
                        .padding(8)
                        .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                        .overlay(alignment: .topLeading) {
                            if text.isEmpty {
                                Text("如:把剪刀放在厨房上层的抽屉里")
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.textTertiary)
                                    .padding(.horizontal, 13)
                                    .padding(.vertical, 16)
                                    .allowsHitTesting(false)
                            }
                        }
                        .onChange(of: text) { _, newValue in
                            if newValue.count > 200 { text = String(newValue.prefix(200)) }
                        registration = nil
                        chosen = nil
                        picked = false
                        toRoom = nil; toFurniture = nil
                        location = ""
                        reply = ""
                        }
                    HStack {
                        if registration == nil {
                            Button("手动新增") { editManually() }
                                .disabled(processing || voice.recording || putting).frame(minHeight: 44)
                        }
                        Spacer()
                        Button {
                            Task { await toggleVoice() }
                        } label: {
                            HStack(spacing: 5) {
                                if processing {
                                    ProgressView().controlSize(.small).tint(palette.brand)
                                } else {
                                    Image(systemName: voice.recording ? "stop.circle.fill" : "mic")
                                }
                                Text(voice.recording ? "录音中，点击结束" : "语音输入")
                            }
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(voice.recording ? palette.danger : palette.brand)
                        }
                        .buttonStyle(.plain)
                        .disabled(processing || putting).frame(minHeight: 44)
                    }
                    if let registration {
                        Text("确认要登记的物品").font(.headline)
                        ForEach(registration.matches ?? []) { row in
                            Button {
                                select(row.id)
                            } label: {
                                Label(row.displayName + " · " + row.searchPath,systemImage: chosen == row.id ? "checkmark.circle.fill" : "circle")
                                    .multilineTextAlignment(.leading).frame(minHeight: 44)
                            }.disabled(!store.canModify(row))
                        }
                        Button {
                            select(0)
                        } label: {
                            Label("新建「\(registration.plan.name ?? "")」",systemImage: chosen == 0 ? "checkmark.circle.fill" : "circle")
                                .frame(minHeight: 44)
                        }
                        ItemDestination(store: store,room: toRoom,furniture: toFurniture,
                                        family: selected?.familyId,awaitingChoice: !validTarget) { rid,fid in
                            toRoom = rid; toFurniture = fid; picked = true
                        }
                        if !validTarget {
                            Text("请核对目标房间或家具。也可以选“仅文字位置”。").font(.footnote)
                        }
                        if let selected {
                            Text("原位置 · " + selected.searchPath).font(.footnote)
                            if selected.markSource == "MANUAL", validTarget,
                               selected.furnitureId != toFurniture || (toFurniture == nil && selected.roomId != toRoom) {
                                Text("改放后原标点会清除。").font(.footnote)
                            }
                        }
                        if location.utf16.count > 50 { Text("位置说明最多 50 个字符。").font(.footnote) }
                        TextField("位置说明",text: $location).itemInputBox()
                    }
                    if !reply.isEmpty {
                        Text(reply)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .padding(10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
    }

    private func cancelVoice() {
        voiceSession += 1
        stopAutoTimer()
        if processing { store.answer(false) }
        processing = false
        _ = voice.stop()
    }

    private func stopAutoTimer() {
        autoStopTask?.cancel()
        autoStopTask = nil
    }

    private func toggleVoice() async {
        guard !processing, !putting else { return }
        if voice.recording {
            stopAutoTimer()
            await finishVoice()
            return
        }
        let session = voiceSession
        processing = true
        defer { if session == voiceSession { processing = false } }
        do {
            try await voice.start()
            guard session == voiceSession, scene != .background else { _ = voice.stop(); return }
            autoStopTask?.cancel()
            autoStopTask = Task {
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                guard !Task.isCancelled else { return }
                if voice.recording && session == voiceSession { await finishVoice() }
            }
        } catch {
            if session == voiceSession { reply = "无法使用麦克风，请在系统设置中检查权限。也可以直接输入文字。" }
        }
    }

    private func finishVoice() async {
        let data = voice.stop()
        await processVoiceData(data)
    }

    private func processVoiceData(_ data: Data?) async {
        guard let data, !data.isEmpty else {
            store.showToast("没听清，请再说一次", style: .warning)
            return
        }
        processing = true
        let session = voiceSession
        defer { if session == voiceSession { processing = false } }
        if let result = await store.transcribe(data: data), session == voiceSession {
            if result.isEmpty {
                store.showToast("没听清，请再说一次", style: .warning)
            } else {
                text = text.isEmpty ? result : "\(text)\(result)"
            }
        }
    }

    private func confirmPut() async {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard ready else { return }
        putting = true
        defer { putting = false }
        do {
            if let result = registration {
                guard validTarget else { throw ItemIssue("请先选择目的地") }
                guard let chosen else { throw ItemIssue("请选择要移动的物品，或明确新建") }
                if chosen == 0 {
                    editManually()
                    return
                } else {
                    guard let row = result.matches?.first(where: { $0.id == chosen }),store.canModify(row) else {
                        throw ItemIssue("请重新选择可编辑的物品")
                    }
                    let move = try ItemFields.relocate(row,room: toRoom,furniture: toFurniture,position: location,clearIfBlank: true)
                    try await store.write("/item/locations",ItemFields(["items":[move]]),expected: expected)
                    await store.reloadAfterWrite()
                }
                dismiss()
            } else {
                let snapshot = store.versions
                let parsed = try await store.parseRegistration(text: value)
                guard value == text.trimmingCharacters(in: .whitespacesAndNewlines) else { return }
                guard parsed.requiresConfirmation == true, parsed.plan.name?.isEmpty == false else {
                    throw ItemIssue("无法解析，请手动填写")
                }
                registration = parsed
                expected = snapshot
                let options = parsed.matches ?? []
                let target = parsed.uniqueTarget(rooms: store.allRooms,furniture: store.allFurnitures)
                toRoom = target?.room
                toFurniture = target?.furniture
                picked = target != nil
                location = parsed.plan.position ?? ""
                if options.count == 1, let row = options.first, store.canModify(row) { select(row.id) }
                else if options.isEmpty { select(0) }
                reply = options.count > 1 ? "有多件同名物品，请核对原位置。" : "尚未写入，取消不会改变已有位置。"
            }
        } catch { reply = error.localizedDescription }
    }
}

// MARK: - 批量编辑所属家具(BatchFurnDialog)

struct ItemBatchFurnitureSheet: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let selectedIds: [Int64]
    let onApplied: () -> Void
    @State private var furnitureId: Int64?
    @State private var roomId: Int64?
    @State private var position = ""
    @State private var selected = false

    private var rows: [ItemRow] { selectedIds.compactMap { store.selectedRows[$0] ?? store.itemById($0) } }

    var body: some View {
        let families = Set(rows.compactMap(\.familyId))
        let lost = rows.filter { row in
            row.markSource == "MANUAL" && (row.furnitureId != furnitureId || (furnitureId == nil && row.roomId != roomId))
        }.count
        ItemPlanPanel(store: store,title: "批量改放 · \(rows.count) 件",confirm: "确认",
                      disabled: !selected || families.count > 1 || rows.count > 200 || rows.count != selectedIds.count || position.utf16.count > 50,apply: apply) {
            if families.count > 1 { Text("无法跨归属家庭改放，请分开选择。") }
            ItemDestination(store: store,room: roomId,furniture: furnitureId,family: families.first) { rid,fid in
                roomId = rid; furnitureId = fid; selected = true
            }
            TextField("新位置说明，留空保留原说明",text: $position).itemInputBox()
            if selected { Text("将清除 \(lost) 个旧标点，未改放的物品保留原标点。").font(.footnote) }
            if rows.count > 200 { Text("一次最多改放 200 件。") }
            if position.utf16.count > 50 { Text("位置说明最多 50 个字符。") }
            ForEach(rows) { row in
                Text(row.displayName + " · " + row.searchPath).font(.subheadline)
            }
        }
    }

    private func apply() {
        Task {
            if await store.batchAssignFurniture(ids: selectedIds,furnitureId: furnitureId,roomId: roomId,position: position) {
                onApplied()
                dismiss()
            }
        }
    }
}

// MARK: - 已保存的尺子

struct ItemSavedRulersSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore

    @State private var pendingDelete: ItemSavedRuler?
    @State private var showDeleteConfirm = false

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "已保存的尺子",
                cancelTitle: "关闭",
                confirmTitle: "完成",
                showCancel: false,
                onCancel: { dismiss() },
                onConfirm: { dismiss() }
            )
            ScrollView {
                let rulers = store.savedRulers
                if rulers.isEmpty {
                    EmptyStateView(icon: "ruler", title: "还没有保存的尺子")
                } else {
                    VStack(spacing: 0) {
                        ForEach(rulers) { r in
                            HStack(spacing: 10) {
                                Button {
                                    Task {
                                        await store.jumpToRuler(r)
                                        dismiss()
                                    }
                                } label: {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("\(r.houseName) \(r.floor)F · \(r.meters) m")
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        Text("点击跳转到该楼层并定位")
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                Button {
                                    pendingDelete = r
                                    showDeleteConfirm = true
                                } label: {
                                    Image(systemName: "trash")
                                        .foregroundStyle(palette.danger)
                                        .frame(width: 32, height: 32)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            if r.id != rulers.last?.id {
                                Rectangle().fill(palette.line).frame(height: 1)
                            }
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
        .background(palette.background.ignoresSafeArea())
        .alert("确定删除这条尺子吗？", isPresented: $showDeleteConfirm, presenting: pendingDelete) { r in
            Button("删除", role: .destructive) {
                Task { await store.deleteSavedRuler(r) }
                pendingDelete = nil
            }
            Button("取消", role: .cancel) { pendingDelete = nil }
        }
    }
}
