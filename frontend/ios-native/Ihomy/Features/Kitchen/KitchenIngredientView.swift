import SwiftUI
import PhotosUI

/// 食材/物品库:搜索、横条列表、到期预警、取出/编辑/删除与位置级联。
/// 对应 Web `Ingredient.vue`。
struct KitchenIngredientView: View {
    @Environment(AppEnvironment.self) private var env
    var body: some View {
        KitchenIngredientContent().id(env.session.familyScopeKey)
    }
}

/// 保质期提示只在能完整放下时和食材名同排，窄卡改成上下两行。
struct KitchenIngredientHeading: View {
    let name: String
    let warning: KitchenWarnInfo?
    let mobile: Bool
    let palette: ThemePalette

    private var title: some View {
        Text(name)
            .font(.system(size: mobile ? 16 : 14, weight: .semibold))
            .foregroundStyle(palette.text)
            .lineLimit(2)
    }

    var body: some View {
        if let warning {
            let color: Color = switch warning.level {
            case "red": palette.danger
            case "yellow": palette.warning
            default: palette.green
            }
            let badge = Text(warning.text)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(color)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 7)
                .padding(.vertical, 3)
                .background(color.opacity(warning.level == "yellow" ? 0.16 : 0.14), in: Capsule())
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 6) {
                    title
                    badge
                }
                .fixedSize()
                VStack(alignment: .leading, spacing: 4) {
                    title
                    badge
                }
            }
        } else {
            title
        }
    }
}

private struct KitchenIngredientContent: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [KitchenIngredientItem] = []
    @State private var keyword = ""
    @State private var loading = false
    @State private var loadFailed = false
    @State private var didLoad = false
    @State private var revision = 0

    @State private var houses: [KitchenHouse] = []
    @State private var rooms: [KitchenRoom] = []
    @State private var furnitures: [KitchenFurniture] = []

    @State private var showEdit = false
    @State private var editingItem: KitchenIngredientItem?
    @State private var takeTarget: KitchenIngredientItem?
    @State private var deleteTarget: KitchenIngredientItem?
    @State private var takingOneId: Int64?
    @State private var searchTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isLoggedIn: Bool { env.session.isLoggedIn }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette)
                content(palette)
            }
            .padding(.horizontal, isMobile ? 14 : 24)
            .padding(.top, isMobile ? 10 : 16)
            .padding(.bottom, 32)
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("食材")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didLoad else { return }
            didLoad = true
            await loadList()
            await loadLocations()
        }
        .refreshable {
            await loadList()
            await loadLocations()
        }
        .onChange(of: keyword) { _, newValue in
            searchTask?.cancel()
            searchTask = Task { @MainActor in
                try? await Task.sleep(nanoseconds: 250_000_000)
                guard !Task.isCancelled else { return }
                if keyword == newValue {
                    await loadList()
                }
            }
        }
        .onDisappear {
            searchTask?.cancel()
        }
        .sheet(isPresented: $showEdit, onDismiss: { editingItem = nil }) {
            let editing = editingItem
            KitchenIngredientEditSheet(
                item: editing,
                houses: houses,
                rooms: rooms,
                furnitures: furnitures,
                defaultPath: editing.map { editLocationPath($0) } ?? defaultLocationPath(),
                onSaved: { Task { await loadList() } }
            )
            .environment(env)
        }
        .sheet(item: $takeTarget) { item in
            KitchenTakeSheet(item: item, onDone: { Task { await loadList() } })
                .environment(env)
        }
        .confirmationDialog(
            "确定删除这项食材吗？",
            isPresented: Binding(
                get: { deleteTarget != nil },
                set: { if !$0 { deleteTarget = nil } }
            ),
            titleVisibility: .visible,
            presenting: deleteTarget
        ) { item in
            Button("删除", role: .destructive) {
                Task { await delete(item) }
            }
            Button("取消", role: .cancel) {
                deleteTarget = nil
            }
        }
    }

    // MARK: - 工具栏

    private func toolbar(_ palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textTertiary)
                TextField("食材名", text: $keyword)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
                    .onSubmit {
                        searchTask?.cancel()
                        Task { await loadList() }
                    }
                if !keyword.isEmpty {
                    Button {
                        keyword = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清空搜索")
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .frame(maxWidth: 300)

            Spacer(minLength: 0)

            if isLoggedIn {
                Button {
                    openAdd()
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("添加食材")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.04), radius: 10, x: 0, y: 6)
    }

    // MARK: - 内容区

    @ViewBuilder
    private func content(_ palette: ThemePalette) -> some View {
        if loadFailed && items.isEmpty {
            ErrorBanner(message: "加载失败") {
                Task { await loadList() }
            }
        } else if loading && items.isEmpty {
            LoadingBlock()
                .padding(.top, 24)
        } else if items.isEmpty {
            let searching = !keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            EmptyStateView(icon: "takeoutbag.and.cup.and.straw", title: searching ? "没有符合条件的食材" : "还没有食材")
                .padding(.top, 24)
        } else {
            VStack(spacing: 12) {
                ForEach(items) { item in
                    ingredientBar(item, palette: palette)
                }
            }
            .overlay(alignment: .top) {
                if loading {
                    ProgressView()
                        .padding(.top, 14)
                }
            }
        }
    }

    private func canModify(_ item: KitchenIngredientItem) -> Bool {
        let family = env.session.user?.familyId
        let grants = Set(houses.filter { $0.familyId != nil && $0.familyId != family }.map { $0.id })
        return isLoggedIn && canModifyHouseItem(
            viewerId: env.session.user?.id, viewerFamily: family, owner: env.session.isOwner,
            itemFamily: item.familyId, creator: item.createdBy, visibility: item.visibility,
            houseId: item.houseId, sharedHouses: grants
        )
    }

    private func ingredientBar(_ item: KitchenIngredientItem, palette: ThemePalette) -> some View {
        let warn = kitchenWarnInfo(item)
        let writable = canModify(item)
        let mobile = isMobile
        return HStack(spacing: 0) {
            HStack(spacing: 0) {
                // 高度由右侧实际内容撑开。左图只在横向取滚动区的原有比例。
                Color.clear
                    .containerRelativeFrame(.horizontal) { width, _ in
                        min(160, max(0, width - (mobile ? 28 : 48)) * (mobile ? 0.24 : 1.0 / 3.0))
                    }
                    .overlay {
                        ZStack {
                            if !item.imageUrl.isEmpty {
                                RemoteImage(path: item.imageUrl, contentMode: .fill, thumbnail: true)
                            } else {
                                palette.backgroundSecondary.opacity(0.5)
                                Image(systemName: "takeoutbag.and.cup.and.straw")
                                    .font(.system(size: 24))
                                    .foregroundStyle(palette.brand.opacity(0.55))
                            }
                            LinearGradient(
                                stops: [
                                    .init(color: .clear, location: 0),
                                    .init(color: .clear, location: 0.5),
                                    .init(color: palette.card, location: 1)
                                ],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                            .allowsHitTesting(false)
                        }
                    }
                    .clipped()

                infoView(item, warn: warn, palette: palette)
            }
            .contentShape(Rectangle())
            .onTapGesture {
                if writable { takeTarget = item }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(writable ? .isButton : [])

            if writable {
                actionsView(item, palette: palette)
            } else {
                Text("只读").font(.footnote).foregroundStyle(palette.textSecondary).padding(.trailing, 10)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.softShadow(palette) : Color.black.opacity(0.06), radius: 8, x: 0, y: 4)
    }

    private func infoView(_ item: KitchenIngredientItem, warn: KitchenWarnInfo?, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            KitchenIngredientHeading(name: item.name, warning: warn, mobile: isMobile, palette: palette)
                .frame(maxWidth: .infinity, alignment: .leading)

            HStack(alignment: .firstTextBaseline, spacing: 4) {
                if let quantity = item.quantity {
                    Text(KitchenNumberFormat.text(quantity))
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(palette.brand)
                }
                if !item.unit.isEmpty {
                    Text(item.unit)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                if item.quantity == nil && item.unit.isEmpty {
                    Text("—")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
            }

            if let house = item.houseName, !house.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                HStack(spacing: 4) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 10))
                    Text(item.locationText)
                        .font(.system(size: 11))
                        .lineLimit(1)
                }
                .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(.horizontal, isMobile ? 10 : 16)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, minHeight: 84, alignment: .leading)
    }

    private func actionsView(_ item: KitchenIngredientItem, palette: ThemePalette) -> some View {
        HStack(spacing: isMobile ? 4 : 6) {
            barActionButton(
                icon: "minus",
                label: "取出 1",
                tint: palette.textSecondary,
                background: palette.backgroundSecondary.opacity(0.55),
                disabled: !item.canTakeOne,
                loading: takingOneId == item.id,
                palette: palette
            ) {
                Task { await takeOne(item) }
            }
            barActionButton(
                icon: "pencil",
                label: "编辑",
                tint: palette.textSecondary,
                background: palette.backgroundSecondary.opacity(0.55),
                disabled: false,
                loading: false,
                palette: palette
            ) {
                editingItem = item
                showEdit = true
            }
            barActionButton(
                icon: "trash",
                label: "删除",
                tint: palette.danger,
                background: palette.danger.opacity(0.12),
                disabled: false,
                loading: false,
                palette: palette
            ) {
                deleteTarget = item
            }
        }
        .padding(.horizontal, isMobile ? 6 : 16)
    }

    private func barActionButton(
        icon: String,
        label: String,
        tint: Color,
        background: Color,
        disabled: Bool,
        loading: Bool,
        palette: ThemePalette,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            ZStack {
                if loading {
                    ProgressView()
                        .scaleEffect(0.62)
                } else {
                    Image(systemName: icon)
                        .font(.system(size: isMobile ? 11 : 12, weight: .semibold))
                }
            }
            .foregroundStyle(tint)
            .frame(width: isMobile ? 27 : 30, height: isMobile ? 27 : 30)
            .background(background, in: Circle())
            .overlay(
                Circle()
                    .strokeBorder(palette.border, lineWidth: 0.8)
            )
        }
        .buttonStyle(.plain)
        .disabled(disabled || loading)
        .opacity(disabled ? 0.4 : 1)
        .accessibilityLabel(label)
    }

    // MARK: - 位置辅助

    private func editLocationPath(_ item: KitchenIngredientItem) -> [Int64] {
        if let houseId = item.houseId, let roomId = item.roomId, let furnitureId = item.furnitureId,
           houseId != 0, roomId != 0, furnitureId != 0 {
            return [houseId, roomId, furnitureId]
        }
        return []
    }

    /// 与 Web `defaultLocation()` 一致:优先已入房间的冰箱,其次名称含「厨房」的房间。
    private func defaultLocationPath() -> [Int64] {
        if let fridge = furnitures.first(where: { $0.type == "冰箱" || $0.name.contains("冰箱") }),
           let roomId = fridge.roomId, roomId != 0,
           let room = rooms.first(where: { $0.id == roomId }),
           let house = houses.first(where: { $0.id == room.houseId }) {
            return [house.id, room.id, fridge.id]
        }
        if let kitchenRoom = rooms.first(where: { $0.name.contains("厨房") }),
           let house = houses.first(where: { $0.id == kitchenRoom.houseId }) {
            if let furniture = furnitures.first(where: { $0.roomId == kitchenRoom.id }) {
                return [house.id, kitchenRoom.id, furniture.id]
            }
            return [house.id, kitchenRoom.id]
        }
        return []
    }

    // MARK: - 操作

    private func openAdd() {
        editingItem = nil
        showEdit = true
    }

    // MARK: - 数据

    @MainActor
    private func loadList() async {
        revision += 1
        let token = revision
        if items.isEmpty { loading = true }
        loadFailed = false
        let trimmed = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        var query: [URLQueryItem] = [URLQueryItem(name: "type", value: "INGREDIENT")]
        if !trimmed.isEmpty {
            query.append(URLQueryItem(name: "keyword", value: trimmed))
        }
        do {
            let result: [KitchenIngredientItem] = try await env.api.get("/item/list", query: query)
            guard token == revision else { return }
            items = result
            loading = false
        } catch {
            guard token == revision else { return }
            loading = false
            if items.isEmpty {
                loadFailed = true
            } else {
                env.showMobileToast(apiMessage(error), style: .error)
            }
        }
    }

    @MainActor
    private func loadLocations() async {
        do {
            let _: EmptyData = try await env.api.get("/item/furniture/default-fridge")
        } catch {
            // 确保默认冰箱存在,失败不阻断位置树
        }
        do {
            async let houseRequest: [KitchenHouse] = env.api.get("/item/house/list")
            async let roomRequest: [KitchenRoom] = env.api.get("/item/room/list")
            async let furnitureRequest: [KitchenFurniture] = env.api.get("/item/furniture/list")
            let (houseList, allRooms, allFurnitures) = try await (houseRequest, roomRequest, furnitureRequest)
            guard !Task.isCancelled else { return }
            houses = houseList
            rooms = allRooms
            furnitures = allFurnitures
        } catch {
            guard !Task.isCancelled else { return }
            houses = []
            rooms = []
            furnitures = []
            env.showMobileToast("位置加载失败，下拉刷新可重试", style: .warning)
        }
    }

    @MainActor
    private func takeOne(_ item: KitchenIngredientItem) async {
        guard canModify(item), takingOneId == nil, item.canTakeOne else { return }
        takingOneId = item.id
        defer { takingOneId = nil }
        do {
            try await env.api.postVoid("/item/\(item.id)/take", body: KitchenTakeRequest(amount: 1))
            env.showMobileToast("取出成功", style: .success)
            await loadList()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func delete(_ item: KitchenIngredientItem) async {
        guard canModify(item) else { return }
        do {
            try await env.api.deleteVoid("/item/\(item.id)")
            env.showMobileToast("已删除", style: .success)
            await loadList()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 新增/编辑食材

private struct KitchenShelfUnitOption: Identifiable, Equatable {
    let id: String
    let label: String
}

private struct KitchenIngredientEditSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: KitchenIngredientItem?
    let houses: [KitchenHouse]
    let rooms: [KitchenRoom]
    let furnitures: [KitchenFurniture]
    let onSaved: () -> Void

    @State private var name: String
    @State private var imageUrl: String
    @State private var quantityText: String
    @State private var unit: String
    @State private var storedAt: Date
    @State private var hasStoredAt: Bool
    @State private var shelfLifeText: String
    @State private var shelfLifeUnit: String
    @State private var locationPath: [Int64]
    @State private var note: String

    @State private var saving = false
    @State private var uploading = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var showLocationPicker = false

    private let units = ["个", "斤", "瓶", "袋", "克", "千克", "升", "毫升", "把", "根", "盒", "包"]
    private let shelfUnitOptions: [KitchenShelfUnitOption] = [
        KitchenShelfUnitOption(id: "HOUR", label: "小时"),
        KitchenShelfUnitOption(id: "DAY", label: "天"),
        KitchenShelfUnitOption(id: "MONTH", label: "月")
    ]

    private var palette: ThemePalette { env.theme.palette }
    private var isCompact: Bool { env.layout.size.width <= 600 }
    private var isEdit: Bool { item != nil }

    init(
        item: KitchenIngredientItem?,
        houses: [KitchenHouse],
        rooms: [KitchenRoom],
        furnitures: [KitchenFurniture],
        defaultPath: [Int64],
        onSaved: @escaping () -> Void
    ) {
        self.item = item
        self.houses = houses
        self.rooms = rooms
        self.furnitures = furnitures
        self.onSaved = onSaved

        let initialQuantity: String
        if let quantity = item?.quantity {
            initialQuantity = KitchenNumberFormat.text(quantity)
        } else {
            initialQuantity = ""
        }
        let initialShelfLife: String
        if let shelfLife = item?.shelfLife {
            initialShelfLife = String(shelfLife)
        } else {
            initialShelfLife = ""
        }
        let initialUnit: String
        if let rawUnit = item?.shelfLifeUnit, !rawUnit.isEmpty {
            initialUnit = rawUnit
        } else {
            initialUnit = "DAY"
        }
        let parsedStoredAt = KitchenDate.parseStoredAt(item?.storedAt)
        let initialStoredDate = item == nil ? Date() : (parsedStoredAt ?? Date())
        let initialHasStoredAt = item == nil ? true : (parsedStoredAt != nil)

        _name = State(initialValue: item?.name ?? "")
        _imageUrl = State(initialValue: item?.imageUrl ?? "")
        _quantityText = State(initialValue: initialQuantity)
        _unit = State(initialValue: item?.unit ?? "")
        _storedAt = State(initialValue: initialStoredDate)
        _hasStoredAt = State(initialValue: initialHasStoredAt)
        _shelfLifeText = State(initialValue: initialShelfLife)
        _shelfLifeUnit = State(initialValue: initialUnit)
        _locationPath = State(initialValue: defaultPath)
        _note = State(initialValue: item?.note ?? "")
    }

    var body: some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 0) {
            header(palette)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    imageField(palette)

                    fieldLabel("食材名", required: true, palette: palette)
                    TextField("食材名", text: $name)
                        .kitchenIngredientInput(palette)

                    if isCompact {
                        quantityField(palette)
                        unitField(palette)
                    } else {
                        HStack(alignment: .top, spacing: 12) {
                            quantityField(palette)
                            unitField(palette)
                        }
                    }

                    storedAtField(palette)

                    if isCompact {
                        shelfLifeField(palette)
                        shelfLifeUnitField(palette)
                    } else {
                        HStack(alignment: .top, spacing: 12) {
                            shelfLifeField(palette)
                            shelfLifeUnitField(palette)
                        }
                    }

                    locationField(palette)

                    fieldLabel("步骤说明", palette: palette)
                    ZStack(alignment: .topLeading) {
                        if note.isEmpty {
                            Text("步骤说明")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.textTertiary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 10)
                                .allowsHitTesting(false)
                        }
                        TextEditor(text: $note)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 62, maxHeight: 110)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 4)
                    }
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
                .padding(.horizontal, 18)
                .padding(.top, 6)
                .padding(.bottom, 18)
            }
            .scrollDismissesKeyboard(.interactively)

            Rectangle()
                .fill(palette.border)
                .frame(height: 1)

            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") {
                    dismiss()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                .disabled(saving)
                Button(saving ? "保存中…" : "保存") {
                    Task { await onSave() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(saving || uploading)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.card)
        .onChange(of: pickerItem) { _, newItem in
            guard let newItem else { return }
            Task {
                await uploadImage(newItem)
                pickerItem = nil
            }
        }
        .sheet(isPresented: $showLocationPicker) {
            KitchenLocationPickerSheet(
                houses: houses,
                rooms: rooms,
                furnitures: furnitures,
                selection: $locationPath
            )
            .environment(env)
        }
    }

    private func header(_ palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Text(isEdit ? "编辑食材" : "添加食材")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.5), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭")
        }
        .padding(.horizontal, 18)
        .padding(.top, 18)
        .padding(.bottom, 10)
    }

    private func fieldLabel(_ text: String, required: Bool = false, palette: ThemePalette) -> some View {
        HStack(spacing: 3) {
            if required {
                Text("*")
                    .foregroundStyle(palette.danger)
            }
            Text(text)
                .foregroundStyle(palette.text)
        }
        .font(.system(size: 14, weight: .medium))
    }

    private func imageField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("食材图片", palette: palette)
            PhotosPicker(selection: $pickerItem, matching: .images) {
                if !imageUrl.isEmpty {
                    ZStack {
                        RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: true)
                            .frame(width: 200, height: 140)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        if uploading {
                            Color.black.opacity(0.32)
                                .frame(width: 200, height: 140)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            ProgressView()
                                .tint(.white)
                        }
                    }
                } else {
                    HStack(spacing: 4) {
                        if uploading {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "plus")
                        }
                        Text(uploading ? "上传中…" : "食材图片")
                    }
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
            }
            .buttonStyle(.plain)
            .disabled(uploading)
        }
    }

    private func quantityField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("用量", palette: palette)
            TextField("用量", text: $quantityText)
                .keyboardType(.decimalPad)
                .kitchenIngredientInput(palette)
                .onChange(of: quantityText) { _, value in
                    let cleaned = kitchenSanitizeDecimal(value)
                    if cleaned != value { quantityText = cleaned }
                }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func unitField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("单位", palette: palette)
            HStack(spacing: 6) {
                TextField("单位", text: $unit)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                Menu {
                    ForEach(units, id: \.self) { value in
                        Button(value) { unit = value }
                    }
                    if !unit.isEmpty {
                        Button("清空单位") { unit = "" }
                    }
                } label: {
                    Image(systemName: "chevron.down")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 28, height: 28)
                }
                if !unit.isEmpty {
                    Button {
                        unit = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清空单位")
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func storedAtField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("存入时间", palette: palette)
            if hasStoredAt {
                HStack(spacing: 8) {
                    DatePicker("", selection: $storedAt, displayedComponents: [.date, .hourAndMinute])
                        .labelsHidden()
                        .datePickerStyle(.compact)
                    Spacer(minLength: 0)
                    Button {
                        hasStoredAt = false
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 15))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清空存入时间")
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            } else {
                Button {
                    storedAt = Date()
                    hasStoredAt = true
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "calendar")
                        Text("选择存入时间")
                        Spacer(minLength: 0)
                    }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity)
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func shelfLifeField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("保质期", palette: palette)
            TextField("保质期", text: $shelfLifeText)
                .keyboardType(.numberPad)
                .kitchenIngredientInput(palette)
                .onChange(of: shelfLifeText) { _, value in
                    let digits = String(value.filter { "0123456789".contains($0) })
                    if digits != value { shelfLifeText = digits }
                }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func shelfLifeUnitField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("保质期单位", palette: palette)
            HStack(spacing: 6) {
                ForEach(shelfUnitOptions) { option in
                    let selected = shelfLifeUnit == option.id
                    Button {
                        shelfLifeUnit = option.id
                    } label: {
                        Text(option.label)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(selected ? palette.brandText : palette.textSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .background(
                                selected ? palette.brand : palette.backgroundSecondary.opacity(0.35),
                                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(selected ? Color.clear : palette.border, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func locationField(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            fieldLabel("存放位置", palette: palette)
            HStack(spacing: 6) {
                Button {
                    showLocationPicker = true
                } label: {
                    HStack(spacing: 6) {
                        if locationPath.isEmpty {
                            Text("选择存放位置(可选)")
                                .foregroundStyle(palette.textTertiary)
                        } else {
                            Text(locationText())
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 4)
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .font(.system(size: 14))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity)
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)

                if !locationPath.isEmpty {
                    Button {
                        locationPath = []
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 18))
                            .foregroundStyle(palette.textTertiary)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清空存放位置")
                }
            }
        }
    }

    private func locationText() -> String {
        locationPath.enumerated().compactMap { index, id -> String? in
            switch index {
            case 0: return houses.first(where: { $0.id == id })?.name
            case 1: return rooms.first(where: { $0.id == id })?.name
            default: return furnitures.first(where: { $0.id == id })?.name
            }
        }
        .joined(separator: " / ")
    }

    // MARK: - 保存与上传

    @MainActor
    private func onSave() async {
        guard !saving, !uploading else { return }
        guard !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            env.showMobileToast("请填写食材名称", style: .warning)
            return
        }
        saving = true
        defer { saving = false }

        let quantity: Double?
        let normalizedQuantity = quantityText.hasSuffix(".") ? String(quantityText.dropLast()) : quantityText
        if normalizedQuantity.isEmpty {
            quantity = nil
        } else if let parsed = Double(normalizedQuantity) {
            quantity = (parsed * 100).rounded() / 100
        } else {
            quantity = nil
        }
        let shelfLife: Int? = shelfLifeText.isEmpty ? nil : Int(shelfLifeText)
        let furnitureId: Int64? = locationPath.count == 3 ? locationPath[2] : nil
        let stored: String? = hasStoredAt ? KitchenDate.format(storedAt) : nil

        let payload = KitchenItemSaveRequest(
            name: name,
            aliases: item?.aliases,
            position: item?.position,
            imageUrl: imageUrl,
            type: "INGREDIENT",
            quantity: quantity,
            unit: unit,
            furnitureId: furnitureId,
            note: note,
            storedAt: stored,
            shelfLife: shelfLife,
            shelfLifeUnit: shelfLifeUnit
        )
        do {
            if let item {
                try await env.api.putVoid("/item/\(item.id)", body: payload)
            } else {
                try await env.api.postVoid("/item", body: payload)
            }
            env.showMobileToast("已保存", style: .success)
            onSaved()
            dismiss()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func uploadImage(_ picker: PhotosPickerItem) async {
        guard !uploading else { return }
        uploading = true
        defer { uploading = false }
        do {
            guard let data = try await picker.loadTransferable(type: Data.self), !data.isEmpty else {
                env.showMobileToast("图片读取失败", style: .error)
                return
            }
            let file = MultipartFile(field: "file", filename: "ingredient.jpg", mimeType: "image/jpeg", data: data)
            let response: KitchenUploadResponse = try await env.api.upload("/file/upload", files: [file])
            guard let url = response.url, !url.isEmpty else {
                env.showMobileToast("上传失败", style: .error)
                return
            }
            imageUrl = url
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 存放位置选择(三级 checkStrictly)

private struct KitchenLocationPickerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let houses: [KitchenHouse]
    let rooms: [KitchenRoom]
    let furnitures: [KitchenFurniture]
    @Binding var selection: [Int64]

    @State private var draft: [Int64]

    init(
        houses: [KitchenHouse],
        rooms: [KitchenRoom],
        furnitures: [KitchenFurniture],
        selection: Binding<[Int64]>
    ) {
        self.houses = houses
        self.rooms = rooms
        self.furnitures = furnitures
        self._selection = selection
        self._draft = State(initialValue: selection.wrappedValue)
    }

    private var palette: ThemePalette { env.theme.palette }

    private var selectedHouse: KitchenHouse? {
        guard let first = draft.first else { return nil }
        return houses.first(where: { $0.id == first })
    }

    private var selectedRoom: KitchenRoom? {
        guard draft.count >= 2, let house = selectedHouse else { return nil }
        return rooms.first(where: { $0.id == draft[1] && $0.houseId == house.id })
    }

    private var roomsForSelectedHouse: [KitchenRoom] {
        guard let house = selectedHouse else { return [] }
        return rooms.filter { $0.houseId == house.id }
    }

    private var furnituresForSelectedRoom: [KitchenFurniture] {
        guard let room = selectedRoom else { return [] }
        return furnitures.filter { $0.roomId == room.id }
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button("取消") {
                    dismiss()
                }
                .font(.system(size: 15))
                .foregroundStyle(palette.textSecondary)
                .buttonStyle(.plain)
                Spacer(minLength: 8)
                Text("选择存放位置")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button("完成") {
                    selection = draft
                    dismiss()
                }
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            Rectangle()
                .fill(palette.border)
                .frame(height: 1)

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Button {
                        draft = []
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: "mappin.slash")
                                .font(.system(size: 13))
                                .frame(width: 20)
                            Text("不指定位置")
                                .font(.system(size: 14, weight: .medium))
                            Spacer(minLength: 8)
                            if draft.isEmpty {
                                Image(systemName: "checkmark")
                                    .font(.system(size: 12, weight: .bold))
                            }
                        }
                        .foregroundStyle(draft.isEmpty ? palette.brand : palette.text)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(
                            draft.isEmpty ? palette.brand.opacity(0.12) : palette.backgroundSecondary.opacity(0.35),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(draft.isEmpty ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)

                    if houses.isEmpty {
                        Text("暂无可选位置")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.vertical, 24)
                    } else {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("房屋")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(palette.textSecondary)
                            ForEach(houses) { house in
                                locationRow(
                                    name: house.name,
                                    icon: "house",
                                    selected: draft.first == house.id,
                                    palette: palette
                                ) {
                                    draft = [house.id]
                                }
                            }
                        }

                        if let house = selectedHouse {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("房间")
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(palette.textSecondary)
                                if roomsForSelectedHouse.isEmpty {
                                    Text("该房屋下暂无房间")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.textTertiary)
                                        .padding(.vertical, 6)
                                } else {
                                    ForEach(roomsForSelectedHouse) { room in
                                        locationRow(
                                            name: room.name,
                                            icon: "rectangle",
                                            selected: draft.count >= 2 && draft[1] == room.id,
                                            palette: palette
                                        ) {
                                            draft = [house.id, room.id]
                                        }
                                    }
                                }
                            }
                        }

                        if let room = selectedRoom, !furnituresForSelectedRoom.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("家具")
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(palette.textSecondary)
                                ForEach(furnituresForSelectedRoom) { furniture in
                                    locationRow(
                                        name: furniture.name,
                                        icon: "shippingbox",
                                        selected: draft.count == 3 && draft[2] == furniture.id,
                                        palette: palette
                                    ) {
                                        draft = [room.houseId, room.id, furniture.id]
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.card)
    }

    private func locationRow(
        name: String,
        icon: String,
        selected: Bool,
        palette: ThemePalette,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 13))
                    .foregroundStyle(selected ? palette.brand : palette.textSecondary)
                    .frame(width: 20)
                Text(name)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 8)
                if selected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(palette.brand)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(
                selected ? palette.brand.opacity(0.12) : palette.backgroundSecondary.opacity(0.35),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(selected ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 取出弹窗

private struct KitchenTakeStop: Identifiable, Equatable {
    let value: Double
    let label: String
    var id: Double { value }
}

private struct KitchenTakeSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: KitchenIngredientItem
    let onDone: () -> Void

    @State private var amountText = "1"
    @State private var saving = false

    private var palette: ThemePalette { env.theme.palette }
    private var total: Double? { item.quantity }

    private var parsedAmount: Double? {
        let trimmed = amountText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed != "." else { return nil }
        let normalized = trimmed.hasSuffix(".") ? String(trimmed.dropLast()) : trimmed
        return Double(normalized)
    }

    private var sliderMax: Double {
        guard let value = total, value >= 1 else { return 1 }
        return value
    }

    private var quickAmounts: [Double] {
        var values: [Double] = []
        func add(_ value: Double) {
            guard value > 0, !values.contains(where: { abs($0 - value) < 0.0001 }) else { return }
            values.append(value)
        }
        add(1)
        add(5)
        add(10)
        if let value = total, value > 0 {
            for percent in [0.25, 0.33, 0.5, 0.66, 0.75, 1.0] {
                add((value * percent * 100).rounded() / 100)
            }
        }
        return values.sorted()
    }

    private var sliderStops: [KitchenTakeStop] {
        var list: [KitchenTakeStop] = []
        func add(_ value: Double?, _ label: String) {
            guard let value, value >= 1 else { return }
            guard !list.contains(where: { abs($0.value - value) < 0.0001 }) else { return }
            list.append(KitchenTakeStop(value: value, label: label))
        }
        add(1, "1")
        if let value = total, value > 1 {
            for percent in [0.25, 0.33, 0.5, 0.66, 0.75, 1.0] {
                add((value * percent * 100).rounded() / 100, "\(Int((percent * 100).rounded()))%")
            }
        }
        return list.sorted { $0.value < $1.value }
    }

    private var sliderBinding: Binding<Double> {
        Binding(
            get: {
                let amount = parsedAmount ?? 1
                return amount < 1 ? 1 : min(amount, sliderMax)
            },
            set: { newValue in
                amountText = KitchenNumberFormat.text(newValue)
            }
        )
    }

    var body: some View {
        let palette = self.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("取出")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .padding(.top, 4)

                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    Text("当前数量：")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    Text(total.map { KitchenNumberFormat.text($0) } ?? "—")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(palette.brand)
                    if !item.unit.isEmpty {
                        Text(item.unit)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    }
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text("取出数量")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    HStack(spacing: 8) {
                        Button {
                            adjustAmount(-1)
                        } label: {
                            Image(systemName: "minus")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 38, height: 38)
                                .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                                        .strokeBorder(palette.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                        .disabled((parsedAmount ?? 0) <= 0)

                        TextField("0", text: $amountText)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.center)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .frame(maxWidth: .infinity, minHeight: 38)
                            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 9, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                            .onChange(of: amountText) { _, value in
                                let cleaned = kitchenSanitizeDecimal(value)
                                if cleaned != value { amountText = cleaned }
                            }

                        Button {
                            adjustAmount(1)
                        } label: {
                            Image(systemName: "plus")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 38, height: 38)
                                .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                                        .strokeBorder(palette.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }

                CinemaAudienceFlowLayout(spacing: 8) {
                    ForEach(quickAmounts, id: \.self) { q in
                        let active = abs((parsedAmount ?? 0) - q) < 0.005
                        Button {
                            amountText = KitchenNumberFormat.text(q)
                        } label: {
                            Text(KitchenNumberFormat.text(q))
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(active ? palette.brandText : palette.text)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 5)
                                .background(active ? palette.brand : palette.card, in: Capsule())
                                .overlay(
                                    Capsule()
                                        .strokeBorder(active ? Color.clear : palette.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }

                if sliderMax > 1 {
                    VStack(alignment: .leading, spacing: 2) {
                        Slider(
                            value: sliderBinding,
                            in: 1...sliderMax,
                            step: 0.01,
                            onEditingChanged: { editing in
                                if !editing { snapSlider() }
                            }
                        ) {
                            EmptyView()
                        }
                        .tint(palette.brand)

                        GeometryReader { geo in
                            let trackWidth = max(geo.size.width - 28, 1)
                            let span = max(sliderMax - 1, 0.0001)
                            ZStack(alignment: .topLeading) {
                                ForEach(sliderStops) { stop in
                                    let fraction = CGFloat((stop.value - 1) / span)
                                    let rawX = 14 + fraction * trackWidth
                                    let x = min(max(rawX, 10), max(geo.size.width - 10, 10))
                                    Text(stop.label)
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textTertiary)
                                        .lineLimit(1)
                                        .fixedSize()
                                        .position(x: x, y: 8)
                                }
                            }
                        }
                        .frame(height: 18)
                    }
                    .padding(.top, 2)
                }

                HStack(spacing: 10) {
                    Spacer(minLength: 0)
                    Button("取消") {
                        dismiss()
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                    .disabled(saving)
                    Button(saving ? "取出中…" : "取出") {
                        Task { await confirmTake() }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .disabled(saving)
                }
                .padding(.top, 4)
            }
            .padding(.horizontal, 18)
            .padding(.top, 12)
            .padding(.bottom, 18)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.height(470)])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.card)
    }

    private func adjustAmount(_ delta: Double) {
        let current = parsedAmount ?? 0
        let next = max(0, current + delta)
        let rounded = (next * 100).rounded() / 100
        amountText = KitchenNumberFormat.text(rounded)
    }

    private func snapSlider() {
        let value = min(max(parsedAmount ?? 1, 1), sliderMax)
        let stops = sliderStops
        guard !stops.isEmpty else { return }
        var nearest = stops[0]
        var minDistance = Double.infinity
        for stop in stops {
            let distance = abs(stop.value - value)
            if distance < minDistance {
                minDistance = distance
                nearest = stop
            }
        }
        amountText = KitchenNumberFormat.text(nearest.value)
    }

    @MainActor
    private func confirmTake() async {
        guard !saving else { return }
        let amount = parsedAmount ?? 0
        guard amount > 0 else {
            env.showMobileToast("请输入取出数量", style: .warning)
            return
        }
        if let total, amount > total {
            env.showMobileToast("取出数量不能超过现有数量", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        do {
            try await env.api.postVoid("/item/\(item.id)/take", body: KitchenTakeRequest(amount: amount))
            env.showMobileToast("取出成功", style: .success)
            onDone()
            dismiss()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 数字输入清洗与输入框样式

private func kitchenSanitizeDecimal(_ raw: String) -> String {
    var result = ""
    var seenDot = false
    var fractionCount = 0
    for ch in raw {
        if ch == "." {
            if seenDot { continue }
            seenDot = true
            result.append(ch)
        } else if "0123456789".contains(ch) {
            if seenDot {
                if fractionCount >= 2 { continue }
                fractionCount += 1
            }
            result.append(ch)
        }
    }
    if result.hasPrefix(".") {
        result = "0" + result
    }
    return result
}

private extension View {
    func kitchenIngredientInput(_ palette: ThemePalette) -> some View {
        self
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}
