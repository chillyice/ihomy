import SwiftUI

/// `/item/list` 返回 snake_case 行,与其它接口的 camelCase 不同。
struct ItemRow: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let aliases: String?
    let position: String?
    let imageUrl: String?
    let type: String?
    let visibility: String?
    let quantity: Double?
    let unit: String?
    let note: String?
    let storedAt: String?
    let shelfLife: Double?
    let shelfLifeUnit: String?
    let roomId: Int64?
    let furnitureId: Int64?
    let roomName: String?
    let furnitureName: String?
    let houseName: String?
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, name, aliases, position, type, visibility, quantity, unit, note
        case imageUrl = "image_url"
        case storedAt = "stored_at"
        case shelfLife = "shelf_life"
        case shelfLifeUnit = "shelf_life_unit"
        case roomId = "room_id"
        case furnitureId = "furniture_id"
        case roomName = "room_name"
        case furnitureName = "furniture_name"
        case houseName = "house_name"
        case createdAt = "created_at"
    }

    var locationText: String {
        let parts = [houseName, roomName, furnitureName].compactMap { $0 }.filter { !$0.isEmpty }
        return parts.isEmpty ? "未定位" : parts.joined(separator: " · ")
    }

    var quantityText: String {
        let value = quantity ?? 0
        let number = value == value.rounded() ? String(format: "%.0f", value) : String(format: "%.2f", value)
        return "\(number)\(unit ?? "")"
    }

    var typeLabel: String {
        switch type {
        case "FOOD": return "食材"
        case "DAILY": return "日用"
        case "MEDICINE": return "药品"
        case "CLOTHES": return "衣物"
        case "DOCUMENT": return "证件"
        case "TOOL": return "工具"
        case "OTHER": return "其它"
        default: return type ?? "物品"
        }
    }
}

struct ItemRequest: Encodable {
    var furnitureId: Int64?
    var roomId: Int64?
    var name: String?
    var aliases: String?
    var position: String?
    var imageUrl: String?
    var type: String?
    var visibility: String?
    var quantity: Double?
    var unit: String?
    var note: String?
    var storedAt: String?
    var shelfLife: Double?
    var shelfLifeUnit: String?
}

struct ItemTakeRequest: Encodable {
    let amount: Double
}

/// 物品:支持关键词/类型筛选、入库编辑、取用与删除。
struct ItemListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [ItemRow] = []
    @State private var keyword = ""
    @State private var typeFilter = ""
    @State private var loading = false
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var editing: ItemRow?
    @State private var pendingDelete: ItemRow?
    @State private var taking: ItemRow?
    @State private var takeAmountText = "1"

    private let types = ["", "FOOD", "DAILY", "MEDICINE", "CLOTHES", "DOCUMENT", "TOOL", "OTHER"]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                searchBar(palette: palette)
                typeChips(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty && errorText == nil {
                    EmptyStateView(icon: "shippingbox", title: "还没有物品", message: "点右上角「+」记录家里的食材、日用品放在哪里。")
                } else {
                    ForEach(items) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("物品")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCreate = true } label: { Image(systemName: "plus") }
                    .accessibilityLabel("新增物品")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            ItemEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            ItemEditorView(existing: item) { Task { await load() } }
        }
        .alert("取用", isPresented: Binding(get: { taking != nil }, set: { if !$0 { taking = nil } }), presenting: taking) { item in
            TextField("取用数量", text: $takeAmountText)
                .keyboardType(.decimalPad)
            Button("确认取用") { Task { await take(item) } }
            Button("取消", role: .cancel) {}
        } message: { item in
            Text("\(item.name ?? "物品") 当前剩余 \(item.quantityText)")
        }
        .confirmationDialog("确认删除这个物品？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { item in
            Button("删除", role: .destructive) { Task { await delete(item) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func searchBar(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(palette.textTertiary)
            TextField("搜索名称、别名、位置", text: $keyword)
                .font(.subheadline)
                .foregroundStyle(palette.text)
                .submitLabel(.search)
                .onSubmit { Task { await load() } }
            if !keyword.isEmpty {
                Button {
                    keyword = ""
                    Task { await load() }
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(palette.textTertiary)
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func typeChips(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(types, id: \.self) { value in
                    let active = value == typeFilter
                    Button {
                        typeFilter = value
                        Task { await load() }
                    } label: {
                        Text(value.isEmpty ? "全部" : typeLabel(value))
                            .font(.footnote.weight(active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 8)
                            .background(active ? palette.brand : palette.card, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.vertical, 2)
        }
    }

    private func typeLabel(_ type: String) -> String {
        switch type {
        case "FOOD": return "食材"
        case "DAILY": return "日用"
        case "MEDICINE": return "药品"
        case "CLOTHES": return "衣物"
        case "DOCUMENT": return "证件"
        case "TOOL": return "工具"
        case "OTHER": return "其它"
        default: return type
        }
    }

    private func card(_ item: ItemRow, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            HStack(alignment: .top, spacing: 12) {
                if let image = item.imageUrl, !image.isEmpty {
                    RemoteImage(path: image, thumbnail: true)
                        .frame(width: 56, height: 56)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                } else {
                    ZStack {
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .fill(palette.brand.opacity(0.12))
                        Image(systemName: "shippingbox")
                            .foregroundStyle(palette.brand)
                    }
                    .frame(width: 56, height: 56)
                }
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(item.name ?? "物品")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        TagChip(text: item.typeLabel, tint: palette.textSecondary)
                    }
                    Text(item.locationText)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    if let note = item.note, !note.isEmpty {
                        Text(note)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(2)
                    }
                    if let stored = item.storedAt, !stored.isEmpty {
                        Text("存放于 \(stored)")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 8) {
                    Text(item.quantityText)
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(palette.text)
                    HStack(spacing: 12) {
                        Button {
                            takeAmountText = "1"
                            taking = item
                        } label: {
                            Image(systemName: "minus.circle")
                                .font(.footnote)
                                .foregroundStyle(palette.brand)
                        }
                        .accessibilityLabel("取用")
                        Button {
                            editing = item
                        } label: {
                            Image(systemName: "square.and.pencil")
                                .font(.footnote)
                                .foregroundStyle(palette.brand)
                        }
                        .accessibilityLabel("编辑物品")
                        Button {
                            pendingDelete = item
                        } label: {
                            Image(systemName: "trash")
                                .font(.footnote)
                                .foregroundStyle(palette.danger)
                        }
                        .accessibilityLabel("删除物品")
                    }
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        var query: [URLQueryItem] = [URLQueryItem(name: "limit", value: "100")]
        let trimmed = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { query.append(URLQueryItem(name: "keyword", value: trimmed)) }
        if !typeFilter.isEmpty { query.append(URLQueryItem(name: "type", value: typeFilter)) }
        do {
            items = try await env.api.get("/item/list", query: query)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func take(_ item: ItemRow) async {
        guard let amount = Double(takeAmountText), amount > 0 else { return }
        do {
            try await env.api.postVoid("/item/\(item.id)/take", body: ItemTakeRequest(amount: amount))
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ item: ItemRow) async {
        do {
            try await env.api.deleteVoid("/item/\(item.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct ItemEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var existing: ItemRow?
    var onSaved: () -> Void

    @State private var name = ""
    @State private var type = "DAILY"
    @State private var quantityText = "1"
    @State private var unit = "个"
    @State private var position = ""
    @State private var note = ""
    @State private var hasStoredAt = false
    @State private var storedAt = Date()
    @State private var hasShelfLife = false
    @State private var shelfLifeText = ""
    @State private var savings = false
    @State private var errorText: String?

    @State private var rooms: [ItemRoomBrief] = []
    @State private var roomId: Int64?
    @State private var furnitures: [ItemFurnitureBrief] = []
    @State private var furnitureId: Int64?

    private let types = ["FOOD", "DAILY", "MEDICINE", "CLOTHES", "DOCUMENT", "TOOL", "OTHER"]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("物品") {
                    TextField("名称", text: $name)
                    Picker("类型", selection: $type) {
                        ForEach(types, id: \.self) { value in
                            Text(typeLabel(value)).tag(value)
                        }
                    }
                    HStack {
                        TextField("数量", text: $quantityText)
                            .keyboardType(.decimalPad)
                        TextField("单位", text: $unit)
                            .frame(width: 70)
                    }
                    TextField("位置描述", text: $position)
                }
                .listRowBackground(palette.card)

                Section("收纳位置") {
                    Picker("房间", selection: $roomId) {
                        Text("未指定").tag(Int64?.none)
                        ForEach(rooms) { room in
                            Text(room.name ?? "房间").tag(Optional(room.id))
                        }
                    }
                    .onChange(of: roomId) { _, _ in
                        furnitureId = nil
                        Task { await loadFurnitures() }
                    }
                    if roomId != nil {
                        Picker("家具", selection: $furnitureId) {
                            Text("未指定").tag(Int64?.none)
                            ForEach(furnitures) { item in
                                Text(item.name ?? "家具").tag(Optional(item.id))
                            }
                        }
                    }
                }
                .listRowBackground(palette.card)

                Section("存放与保质") {
                    Toggle("记录放入时间", isOn: $hasStoredAt)
                    if hasStoredAt {
                        DatePicker("放入时间", selection: $storedAt, displayedComponents: [.date, .hourAndMinute])
                    }
                    Toggle("设置保质期", isOn: $hasShelfLife)
                    if hasShelfLife {
                        TextField("保质天数", text: $shelfLifeText)
                            .keyboardType(.numberPad)
                    }
                    TextField("备注", text: $note)
                }
                .listRowBackground(palette.card)

                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新增物品" : "编辑物品")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(savings || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                if let existing {
                    name = existing.name ?? ""
                    type = existing.type ?? "DAILY"
                    quantityText = existing.quantity.map { String(format: "%g", $0) } ?? "1"
                    unit = existing.unit ?? "个"
                    position = existing.position ?? ""
                    note = existing.note ?? ""
                    roomId = existing.roomId
                    furnitureId = existing.furnitureId
                    if let stored = existing.storedAt, !stored.isEmpty {
                        hasStoredAt = true
                        let formatter = DateFormatter()
                        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
                        formatter.locale = Locale(identifier: "en_US_POSIX")
                        storedAt = formatter.date(from: stored) ?? Date()
                    }
                    if let life = existing.shelfLife {
                        hasShelfLife = true
                        shelfLifeText = String(format: "%g", life)
                    }
                }
            }
            .task { await loadRooms() }
        }
    }

    private func typeLabel(_ value: String) -> String {
        switch value {
        case "FOOD": return "食材"
        case "DAILY": return "日用"
        case "MEDICINE": return "药品"
        case "CLOTHES": return "衣物"
        case "DOCUMENT": return "证件"
        case "TOOL": return "工具"
        default: return "其它"
        }
    }

    private func loadRooms() async {
        if let rooms: [ItemRoomBrief] = try? await env.api.get("/item/room/list") {
            self.rooms = rooms
        }
        if roomId != nil { await loadFurnitures() }
    }

    private func loadFurnitures() async {
        guard let roomId else {
            furnitures = []
            return
        }
        let query = [URLQueryItem(name: "roomId", value: "\(roomId)")]
        if let list: [ItemFurnitureBrief] = try? await env.api.get("/item/furniture/list", query: query) {
            furnitures = list
        }
    }

    private func save() async {
        savings = true
        errorText = nil
        defer { savings = false }
        var storedText: String?
        if hasStoredAt {
            let formatter = DateFormatter()
            formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
            formatter.locale = Locale(identifier: "en_US_POSIX")
            storedText = formatter.string(from: storedAt)
        }
        let request = ItemRequest(
            furnitureId: furnitureId,
            roomId: roomId,
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            aliases: existing?.aliases,
            position: position.trimmingCharacters(in: .whitespacesAndNewlines),
            imageUrl: existing?.imageUrl,
            type: type,
            visibility: existing?.visibility,
            quantity: Double(quantityText) ?? 1,
            unit: unit.trimmingCharacters(in: .whitespacesAndNewlines),
            note: note.trimmingCharacters(in: .whitespacesAndNewlines),
            storedAt: storedText,
            shelfLife: hasShelfLife ? Double(shelfLifeText) : nil,
            shelfLifeUnit: hasShelfLife ? (existing?.shelfLifeUnit ?? "DAY") : nil
        )
        do {
            if let existing {
                try await env.api.putVoid("/item/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/item", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct ItemRoomBrief: Decodable, Identifiable {
    let id: Int64
    let name: String?
}

struct ItemFurnitureBrief: Decodable, Identifiable {
    let id: Int64
    let name: String?
}
