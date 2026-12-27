import SwiftUI
import PhotosUI
import UIKit

// MARK: - 共用表单组件

private struct ItemSheetHeader: View {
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
                    .padding(.vertical, 6)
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
                .padding(.vertical, 6)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .bottom) { Rectangle().fill(palette.line).frame(height: 1) }
    }
}

private struct ItemFormField<Content: View>: View {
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

private struct ItemInputModifier: ViewModifier {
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

private extension View {
    func itemInputBox(minHeight: CGFloat = 40) -> some View {
        modifier(ItemInputModifier(minHeight: minHeight))
    }
}

private struct ItemIntMenu: View {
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
                Text("当前设置下，你不能再把这条内容分享到圈外。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
            } else {
                Text("勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .lineSpacing(2)
                if state.families.isEmpty {
                    Text("还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。")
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
    var existing: ItemRow?

    @State private var houseId: Int64?
    @State private var roomId: Int64?
    @State private var furnitureId: Int64?
    @State private var name: String
    @State private var position: String
    @State private var note: String
    @State private var type: String
    @State private var visibility: String
    @State private var imageUrl: String?
    @State private var photoItem: PhotosPickerItem?
    @State private var uploading = false
    @State private var saving = false
    @State private var audience = ItemAudienceState()

    init(store: ItemStore, existing: ItemRow? = nil) {
        self.store = store
        self.existing = existing
        _houseId = State(initialValue: existing?.houseId)
        _roomId = State(initialValue: existing?.roomId)
        _furnitureId = State(initialValue: existing?.furnitureId)
        _name = State(initialValue: existing?.name ?? "")
        _position = State(initialValue: existing?.position ?? "")
        _note = State(initialValue: existing?.note ?? "")
        _type = State(initialValue: existing?.type ?? "OTHER")
        _visibility = State(initialValue: existing?.visibility ?? "FAMILY")
        _imageUrl = State(initialValue: existing?.imageUrl)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var roomsOfHouse: [ItemRoom] {
        guard let houseId else { return store.allRooms }
        return store.allRooms.filter { $0.houseId == houseId }
    }
    private var furnOfRoom: [ItemFurniture] {
        guard let roomId else { return [] }
        return store.allFurnitures.filter { $0.roomId == roomId }
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: existing == nil ? "添加物品" : "编辑物品",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving || uploading,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    ItemFormField(label: "房子") {
                        ItemIntMenu(
                            placeholder: "请选择房子",
                            options: store.houses.map { ($0.id, store.houseLabel($0)) },
                            selection: Binding(get: { houseId }, set: { newValue in
                                houseId = newValue
                                roomId = nil
                                furnitureId = nil
                            })
                        )
                    }
                    ItemFormField(label: "房间") {
                        ItemIntMenu(
                            placeholder: "请选择房间",
                            options: roomsOfHouse.map { ($0.id, $0.displayName) },
                            selection: Binding(get: { roomId }, set: { newValue in
                                roomId = newValue
                                furnitureId = nil
                            })
                        )
                    }
                    ItemFormField(label: "家具") {
                        ItemIntMenu(
                            placeholder: "请选择家具",
                            options: furnOfRoom.map { ($0.id, $0.displayName) },
                            selection: $furnitureId
                        )
                    }
                    ItemFormField(label: "物品名") {
                        TextField("如：工具箱", text: $name)
                            .itemInputBox()
                    }
                    ItemFormField(label: "物品图片") {
                        HStack(spacing: 10) {
                            PhotosPicker(selection: $photoItem, matching: .images) {
                                if let imageUrl, !imageUrl.isEmpty {
                                    RemoteImage(path: imageUrl)
                                        .frame(width: 140, height: 98)
                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border))
                                } else {
                                    HStack(spacing: 5) {
                                        Image(systemName: "plus")
                                        Text("物品图片")
                                    }
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(palette.brand)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 9)
                                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                }
                            }
                            if uploading { ProgressView().tint(palette.brand) }
                            if imageUrl?.isEmpty == false {
                                Button("移除") { imageUrl = nil }
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                            }
                        }
                    }
                    ItemFormField(label: "类型") {
                        ItemStringMenu(
                            placeholder: "类型",
                            options: ItemDict.itemTypes.map { ItemDict.itemTypeLabel($0) + "\u{1F}" + $0 },
                            selection: Binding(
                                get: { type.isEmpty ? "OTHER\u{1F}其他" : "\(type)\u{1F}\(ItemDict.itemTypeLabel(type))" },
                                set: { raw in type = raw.components(separatedBy: "\u{1F}").last ?? "OTHER" }
                            )
                        )
                    }
                    ItemFormField(label: "位置") {
                        TextField("如：最上层抽屉/台面/挂墙", text: $position)
                            .itemInputBox()
                    }
                    ItemFormField(label: "备注") {
                        TextEditor(text: $note)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 68)
                            .padding(6)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                    }
                    ItemFormField(label: "可见范围") {
                        ItemVisibilityPicker(value: $visibility)
                    }
                    if visibility == "CIRCLE" {
                        ItemFormField(label: "分享给哪些家庭") {
                            ItemAudiencePicker(state: audience, selected: $audience.selected)
                        }
                    }
                    if existing != nil, let expiry = existing?.expiryText, !expiry.isEmpty {
                        HStack(spacing: 6) {
                            Image(systemName: "clock")
                            Text("保质期提醒：\(expiry)")
                        }
                        .font(.system(size: 12))
                        .foregroundStyle(palette.warning)
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .task {
            audience = await store.fetchAudience(itemId: existing?.id, applyDefaults: existing == nil)
        }
        .onChange(of: photoItem) { _, newItem in
            guard let newItem else { return }
            Task {
                uploading = true
                defer { uploading = false }
                if let data = try? await newItem.loadTransferable(type: Data.self) {
                    if let url = await store.uploadImage(data: data, filename: "item.jpg", mimeType: "image/jpeg") {
                        imageUrl = url
                    }
                }
                photoItem = nil
            }
        }
        .onChange(of: visibility) { _, val in
            if val == "CIRCLE" && !audience.loaded {
                Task { audience = await store.fetchAudience(itemId: existing?.id, applyDefaults: existing == nil) }
            }
        }
    }

    private func save() async {
        guard !saving, !uploading else { return }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写物品名", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        let body = ItemSaveRequest(
            furnitureId: furnitureId,
            roomId: roomId,
            name: trimmed,
            aliases: existing?.aliases,
            position: position.isEmpty ? nil : position,
            imageUrl: imageUrl,
            type: type,
            quantity: existing?.quantity,
            unit: existing?.unit,
            note: note.isEmpty ? nil : note,
            storedAt: existing?.storedAt,
            shelfLife: existing?.shelfLife,
            shelfLifeUnit: existing?.shelfLifeUnit,
            relX: existing?.furnitureId == furnitureId ? existing?.relX : (furnitureId == nil ? nil : 0.5),
            relY: existing?.furnitureId == furnitureId ? existing?.relY : (furnitureId == nil ? nil : 0.5),
            visibility: visibility
        )
        guard let itemId = await store.saveItem(id: existing?.id, body: body) else { return }
        if audience.loaded && audience.canShare {
            let picked = visibility == "CIRCLE" ? Array(audience.selected) : []
            if let targetCount = await store.saveAudience(itemId: itemId, familyIds: picked) {
                if !picked.isEmpty && targetCount == 0 {
                    store.showToast("没有可分享的目标家庭", style: .normal)
                }
            }
        }
        dismiss()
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
        await store.saveHouse(existing: existing, name: trimmed, address: address)
        dismiss()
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
    var initialName: String = ""

    @State private var houseId: Int64?
    @State private var name: String
    @State private var floor: Int
    @State private var note: String
    @State private var saving = false

    init(store: ItemStore, existing: ItemRoom? = nil, initialHouseId: Int64? = nil, initialFloor: Int = 1, initialGeometry: [CGPoint]? = nil, initialName: String = "") {
        self.store = store
        self.existing = existing
        self.initialHouseId = initialHouseId
        self.initialFloor = initialFloor
        self.initialGeometry = initialGeometry
        self.initialName = initialName
        _houseId = State(initialValue: existing?.houseId ?? initialHouseId)
        _name = State(initialValue: existing?.name ?? initialName)
        _floor = State(initialValue: existing?.floor ?? initialFloor)
        _note = State(initialValue: existing?.note ?? "")
    }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: existing == nil ? "添加房间" : "编辑房间",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(spacing: 12) {
                    if initialGeometry == nil {
                        ItemFormField(label: "房子") {
                            ItemIntMenu(
                                placeholder: "请选择房子",
                                options: store.houses.map { ($0.id, store.houseLabel($0)) },
                                selection: $houseId
                            )
                        }
                    }
                    ItemFormField(label: "房间") {
                        TextField("如：客厅/主卧/厨房", text: $name)
                            .itemInputBox()
                    }
                    ItemFormField(label: "楼层") {
                        HStack(spacing: 10) {
                            Button {
                                floor = max(-2, floor - 1)
                            } label: {
                                Image(systemName: "minus")
                                    .frame(width: 32, height: 32)
                                    .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.plain)
                            Text("\(floor) 楼")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .frame(minWidth: 56)
                            Button {
                                floor = min(99, floor + 1)
                            } label: {
                                Image(systemName: "plus")
                                    .frame(width: 32, height: 32)
                                    .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.plain)
                            Spacer()
                        }
                    }
                    ItemFormField(label: "备注") {
                        TextField("", text: $note)
                            .itemInputBox()
                    }
                    if initialGeometry != nil {
                        Text("保存后将按当前画布形状生成房间。")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textTertiary)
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
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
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
        if let saved = await store.saveRoom(existing: existing, houseId: houseId, name: trimmed, floor: floor, note: note, geometry: geometry) {
            if saved.floorValue != store.currentFloor {
                store.currentFloor = saved.floorValue
                await store.loadFloorPlan()
                store.fitToken += 1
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
        _roomId = State(initialValue: existing?.roomId ?? initialRoomId)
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
                        ItemIntMenu(
                            placeholder: "请选择房间",
                            options: store.allRooms.map { ($0.id, $0.displayName) },
                            selection: $roomId,
                            clearable: true
                        )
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
                roomId = store.roomFilter ?? store.floorPlan?.safeRooms.first?.id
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
    @State private var editItem: ItemFloorItem?
    @State private var pendingDelete: ItemFloorItem?
    @State private var showDeleteConfirm = false
    @State private var reloadToken = 0

    private var palette: ThemePalette { env.theme.palette }

    private var furniture: ItemFurniture? {
        _ = reloadToken
        return store.floorPlan?.safeFurnitures.first(where: { $0.id == furnitureId }) ?? store.allFurnitures.first(where: { $0.id == furnitureId })
    }
    private var furnItems: [ItemFloorItem] {
        _ = reloadToken
        return (store.floorPlan?.safeItems ?? []).filter { $0.furnitureId == furnitureId }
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
                    if furnItems.isEmpty {
                        Text("--")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 28)
                    } else {
                        VStack(spacing: 0) {
                            ForEach(furnItems) { it in
                                HStack(spacing: 8) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(it.displayName)
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        Text([it.typeLabel, it.position ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                            .font(.system(size: 12))
                                            .foregroundStyle(palette.textTertiary)
                                    }
                                    Spacer(minLength: 4)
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
        .sheet(isPresented: $showAddItem) {
            ItemFurnitureItemSheet(store: store, item: nil, furnitureId: furnitureId) {
                reloadToken += 1
            }
        }
        .sheet(item: $editItem) { it in
            ItemFurnitureItemSheet(store: store, item: it, furnitureId: furnitureId) {
                reloadToken += 1
            }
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

    private func delete(_ item: ItemFloorItem) async {
        pendingDelete = nil
        await store.deleteItem(id: item.id)
        reloadToken += 1
    }
}

struct ItemFurnitureItemSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let item: ItemFloorItem?
    let furnitureId: Int64
    let onSaved: () -> Void

    @State private var name: String
    @State private var type: String
    @State private var position: String
    @State private var note: String
    @State private var visibility: String
    @State private var audience = ItemAudienceState()
    @State private var saving = false

    init(store: ItemStore, item: ItemFloorItem?, furnitureId: Int64, onSaved: @escaping () -> Void) {
        self.store = store
        self.item = item
        self.furnitureId = furnitureId
        self.onSaved = onSaved
        _name = State(initialValue: item?.name ?? "")
        _type = State(initialValue: item?.type ?? "OTHER")
        _position = State(initialValue: item?.position ?? "")
        _note = State(initialValue: item?.note ?? "")
        _visibility = State(initialValue: item?.visibility ?? "FAMILY")
    }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: item == nil ? "添加物品" : "编辑物品",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(spacing: 12) {
                    ItemFormField(label: "物品名") { TextField("", text: $name).itemInputBox() }
                    ItemFormField(label: "类型") {
                        ItemStringMenu(
                            placeholder: "类型",
                            options: ItemDict.itemTypes.map { ItemDict.itemTypeLabel($0) + "\u{1F}" + $0 },
                            selection: Binding(
                                get: { type.isEmpty ? "OTHER\u{1F}其他" : "\(type)\u{1F}\(ItemDict.itemTypeLabel(type))" },
                                set: { raw in type = raw.components(separatedBy: "\u{1F}").last ?? "OTHER" }
                            )
                        )
                    }
                    ItemFormField(label: "位置") { TextField("", text: $position).itemInputBox() }
                    ItemFormField(label: "备注") {
                        TextEditor(text: $note)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 68)
                            .padding(6)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 10))
                            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                    }
                    ItemFormField(label: "可见范围") { ItemVisibilityPicker(value: $visibility) }
                    if visibility == "CIRCLE" {
                        ItemFormField(label: "分享给哪些家庭") {
                            ItemAudiencePicker(state: audience, selected: $audience.selected)
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .task {
            audience = await store.fetchAudience(itemId: item?.id, applyDefaults: item == nil)
        }
    }

    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            store.showToast("请填写物品名", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        let furn = store.floorPlan?.safeFurnitures.first(where: { $0.id == furnitureId }) ?? store.allFurnitures.first(where: { $0.id == furnitureId })
        let roomId = furn?.roomId
        let original = item.flatMap { store.itemById($0.id) }
        let body = ItemSaveRequest(
            furnitureId: furnitureId,
            roomId: roomId,
            name: trimmed,
            aliases: item?.aliases ?? original?.aliases,
            position: position.isEmpty ? nil : position,
            imageUrl: item?.imageUrl ?? original?.imageUrl,
            type: type,
            quantity: item?.quantity ?? original?.quantity,
            unit: item?.unit ?? original?.unit,
            note: note.isEmpty ? nil : note,
            storedAt: item?.storedAt ?? original?.storedAt,
            shelfLife: item?.shelfLife ?? original?.shelfLife,
            shelfLifeUnit: item?.shelfLifeUnit ?? original?.shelfLifeUnit,
            relX: item == nil ? 0.5 : (item?.relX ?? original?.relX),
            relY: item == nil ? 0.5 : (item?.relY ?? original?.relY),
            visibility: visibility
        )
        guard let itemId = await store.saveItem(id: item?.id, body: body) else { return }
        if audience.loaded && audience.canShare {
            let picked = visibility == "CIRCLE" ? Array(audience.selected) : []
            if let targetCount = await store.saveAudience(itemId: itemId, familyIds: picked) {
                if !picked.isEmpty && targetCount == 0 {
                    store.showToast("没有可分享的目标家庭", style: .normal)
                }
            }
        }
        onSaved()
        dismiss()
    }
}

// MARK: - 房子共享(HouseShareDialog)

struct ItemHouseShareSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let house: ItemHouse

    @State private var state = ItemHouseShareState()
    @State private var checked: Set<Int64> = []
    @State private var saving = false

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "共享给其他家庭",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("把「\(house.displayName)」共享给选中的家庭后，对方家庭成员可以一起维护这座房子：增删改房间、家具与物品，编辑户型图。房子本身仍归你家，删除与调整共享只归你家家长；对方录入的私密物品只有他自己能看到。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)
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
                                    .padding(.vertical, 10)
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
        .task { await load() }
    }

    private func load() async {
        state = await store.openHouseShare(houseId: house.id)
        checked = state.checked
    }

    private func save() async {
        guard !saving else { return }
        saving = true
        defer { saving = false }
        if await store.saveHouseShares(houseId: house.id, familyIds: Array(checked)) {
            dismiss()
        }
    }
}

// MARK: - AI 智能登记(AiRegisterDialog)

struct ItemAiRegisterSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore

    @State private var text: String
    @State private var reply = ""
    @State private var putting = false
    @State private var processing = false
    @State private var voice = WarmVoiceRecorder()
    @State private var autoStopTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }

    init(store: ItemStore, initialText: String = "") {
        self.store = store
        _text = State(initialValue: initialText)
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "AI 智能登记物品",
                confirmTitle: putting ? "登记中…" : "登记",
                confirmDisabled: putting || processing || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                onCancel: { stopAutoTimer(); _ = voice.stop(); dismiss() },
                onConfirm: { Task { await confirmPut() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Text("用一句话描述物品和位置(如\"把剪刀放在厨房上层的抽屉里\");之前登记过的会自动更新位置,新物品则新增一条,登记后还能随时手动修正。")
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
                        }
                    HStack {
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
                        .disabled(processing)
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

    private func stopAutoTimer() {
        autoStopTask?.cancel()
        autoStopTask = nil
    }

    private func toggleVoice() async {
        if voice.recording {
            stopAutoTimer()
            await finishVoice()
            return
        }
        do {
            try await voice.start()
            autoStopTask?.cancel()
            autoStopTask = Task {
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                guard !Task.isCancelled else { return }
                if voice.recording {
                    await MainActor.run { _ = voice.stop() }
                    await finishVoiceData()
                }
            }
        } catch {
            store.showToast("无法使用麦克风，请检查浏览器权限", style: .warning)
        }
    }

    private func finishVoice() async {
        let data = voice.stop()
        await processVoiceData(data)
    }

    private func finishVoiceData() async {
        await processVoiceData(voice.stop())
    }

    private func processVoiceData(_ data: Data?) async {
        guard let data, !data.isEmpty else {
            store.showToast("没听清，请再说一次", style: .warning)
            return
        }
        processing = true
        defer { processing = false }
        if let result = await store.transcribe(data: data) {
            if result.isEmpty {
                store.showToast("没听清，请再说一次", style: .warning)
            } else {
                text = text.isEmpty ? result : "\(text)\(result)"
            }
        }
    }

    private func confirmPut() async {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, !putting else { return }
        putting = true
        defer { putting = false }
        if let r = await store.aiPut(text: value) {
            reply = r
            if !r.isEmpty { store.showToast(r, style: .success) }
        }
    }
}

// MARK: - 批量编辑所属家具(BatchFurnDialog)

struct ItemBatchFurnitureSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let selectedIds: [Int64]
    let onApplied: () -> Void

    @State private var furnitureId: Int64?
    @State private var saving = false

    private var palette: ThemePalette { env.theme.palette }

    private func furnLabel(_ f: ItemFurniture) -> String {
        if let rid = f.roomId, let room = store.allRooms.first(where: { $0.id == rid }) {
            return "\(f.displayName)（\(room.displayName)）"
        }
        return "\(f.displayName)（仓库）"
    }

    var body: some View {
        VStack(spacing: 0) {
            ItemSheetHeader(
                title: "编辑所属家具",
                confirmTitle: saving ? "保存中…" : "确定",
                confirmDisabled: saving || selectedIds.isEmpty,
                onCancel: { dismiss() },
                onConfirm: { Task { await apply() } }
            )
            VStack(alignment: .leading, spacing: 10) {
                ItemFormField(label: "家具") {
                    ItemIntMenu(
                        placeholder: "请选择家具",
                        options: store.allFurnitures.map { ($0.id, furnLabel($0)) },
                        selection: $furnitureId,
                        clearable: true
                    )
                }
                Text("选择家具后，所选物品将归入该家具；留空则移出家具（解除归属）")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .lineSpacing(2)
            }
            .padding(16)
            Spacer()
        }
        .background(palette.background.ignoresSafeArea())
    }

    private func apply() async {
        guard !saving else { return }
        saving = true
        defer { saving = false }
        if await store.batchAssignFurniture(ids: selectedIds, furnitureId: furnitureId) {
            onApplied()
            dismiss()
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
