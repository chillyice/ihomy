import SwiftUI
import UIKit
import UniformTypeIdentifiers
import PDFKit

// MARK: - 物品定位入口(对应 Web views/item/Item.vue 与 FloorPlanPanel/Tabs/Dialogs)

struct ItemListView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var store: ItemStore?
    @State private var sessionKey = ""
    private let initialSearch: Bool
    private let initialMap: Bool

    init(initialSearch: Bool = false, initialMap: Bool = false) {
        self.initialSearch = initialSearch
        self.initialMap = initialMap
    }

    private var palette: ThemePalette { env.theme.palette }

    private var key: String {
        let user = env.session.user
        return "\(user?.id ?? 0)|\(user?.familyId ?? 0)|\(user?.role ?? "")|\(env.session.isLoggedIn ? 1 : 0)"
    }

    var body: some View {
        ZStack {
            if palette.isWarm {
                WarmPaperBackground(palette: palette)
            } else {
                palette.background.ignoresSafeArea()
            }
            if let store, sessionKey == key {
                ItemPageBody(store: store, initialSearch: initialSearch)
                    .id(sessionKey)
            } else {
                LoadingBlock()
            }
        }
        .navigationTitle("物品定位")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: key) {
            let fresh = ItemStore(env: env)
            if initialMap { fresh.listMode = false }
            store = fresh
            sessionKey = key
            await fresh.loadInitial()
        }
    }
}

#if DEBUG && targetEnvironment(simulator)
struct ItemMapProbe: View {
    @Environment(AppEnvironment.self) private var env
    @State private var store: ItemStore?

    var body: some View {
        GeometryReader { geo in
            Group {
                if let store {
                    ItemPageBody(store: store, initialSearch: false)
                        .overlay(alignment: .bottom) {
                            if env.layout.isMobileLayout {
                                Color.gray.frame(height: MobileChromeMetrics.tabBarHeight)
                            }
                        }
                } else {
                    Text("准备测试户型")
                }
            }
            .onChange(of: geo.size, initial: true) { _, size in
                env.layout.update(size: size, idiom: UIDevice.current.userInterfaceIdiom)
                guard store == nil else { return }
                let fixture = ItemStore(env: env)
                do {
                    try fixture.loadMapFixture()
                    store = fixture
                } catch {
                    assertionFailure(error.localizedDescription)
                }
            }
        }
    }
}
#endif

// MARK: - 弹层目标

private struct ItemHouseSheetTarget: Identifiable {
    let id = UUID()
    var existing: ItemHouse?
}

private struct ItemRoomSheetTarget: Identifiable {
    let id = UUID()
    var existing: ItemRoom?
    var initialHouseId: Int64?
    var initialFloor: Int = 1
    var initialGeometry: [CGPoint]?
    var initialName: String = ""
}

private struct ItemFurnitureSheetTarget: Identifiable {
    let id = UUID()
    var existing: ItemFurniture?
    var initialRoomId: Int64?
}

private struct ItemFormTarget: Identifiable {
    let id = UUID()
    var existing: ItemRow?
}

private struct ItemFurnitureItemsTarget: Identifiable {
    let id = UUID()
    let furnitureId: Int64
}

private struct ItemHouseShareTarget: Identifiable {
    let id = UUID()
    let house: ItemHouse
}

private struct ItemAiTarget: Identifiable {
    let id = UUID()
    var initialText: String = ""
}

private struct ItemBatchTarget: Identifiable {
    let id = UUID()
    let ids: [Int64]
}

private enum ItemConfirm: Identifiable {
    case deleteHouse(ItemHouse)
    case deleteRoom(ItemRoom)
    case deleteFurniture(ItemFurniture)
    case unplaceFurniture(ItemFurniture)
    case deleteItem(ItemRow)
    case deleteFloor(floor: Int, roomCount: Int)
    case batchDeleteRooms

    var id: String {
        switch self {
        case .deleteHouse(let h): return "house-\(h.id)"
        case .deleteRoom(let r): return "room-\(r.id)"
        case .deleteFurniture(let f): return "furn-\(f.id)"
        case .unplaceFurniture(let f): return "unplace-\(f.id)"
        case .deleteItem(let i): return "item-\(i.id)"
        case .deleteFloor(let f, _): return "floor-\(f)"
        case .batchDeleteRooms: return "batch-rooms"
        }
    }

    var title: String {
        switch self {
        case .deleteHouse:
            return "确定删除该房子吗？房子下的房间会阻止删除"
        case .deleteRoom:
            return "删除该房间？房间里的家具会移入家具库"
        case .deleteFurniture:
            return "确定删除该家具吗？家具上的物品会解除归属（物品不会被删除）"
        case .unplaceFurniture:
            return "将该家具移回库？画板中移除，物品仍归属该家具"
        case .deleteItem:
            return "确定删除该物品吗？"
        case .deleteFloor(let floor, let roomCount):
            if roomCount > 0 {
                return "确定删除 \(floor) 楼？该层的 \(roomCount) 个房间将一并删除，房间内家具移入家具库（物品保留）"
            }
            return "确定删除 \(floor) 楼？"
        case .batchDeleteRooms:
            return "确定删除所选房间吗？房间里的家具会移入家具库"
        }
    }
}

// MARK: - 页面主体

private struct ItemPageBody: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    let initialSearch: Bool
    @FocusState private var searchFocused: Bool
    @State private var didFocusSearch = false

    @State private var houseTarget: ItemHouseSheetTarget?
    @State private var roomTarget: ItemRoomSheetTarget?
    @State private var furnitureTarget: ItemFurnitureSheetTarget?
    @State private var itemTarget: ItemFormTarget?
    @State private var furnItemsTarget: ItemFurnitureItemsTarget?
    @State private var houseShareTarget: ItemHouseShareTarget?
    @State private var aiTarget: ItemAiTarget?
    @State private var batchTarget: ItemBatchTarget?
    @State private var showSavedRulers = false
    @State private var confirm: ItemConfirm?

    @State private var roomSelectMode = false
    @State private var selectedRoomIds: Set<Int64> = []

    @State private var resultsDismissed = false
    @State private var showFloorImporter = false
    @State private var showMobileTools = false
    @State private var mobileToolsTab: ItemSidebarTab = .rooms

    @State private var renameFloorTarget: Int?
    @State private var renameFloorText = ""

    @State private var voice = WarmVoiceRecorder()
    @State private var voiceBusy = false
    @State private var voiceAutoTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var showResultsOverlay: Bool {
        !resultsDismissed && (store.searchBusy || store.searched || store.searchError || store.aiSearching)
    }

    var body: some View {
        VStack(spacing: 0) {
            topBar
            ZStack(alignment: .topTrailing) {
                Group {
                    if store.listMode {
                        listContent
                    } else {
                        floorContent
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                if showResultsOverlay {
                    searchResultsOverlay
                        .padding(12)
                        .transition(.opacity)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .overlay(alignment: .top) {
            if let text = store.toastText, !mobile {
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.brandText : palette.background)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(palette.isWarm ? palette.brand : palette.text, in: Capsule())
                    .shadow(color: Color.black.opacity(0.16), radius: 12, y: 5)
                    .padding(.top, 66)
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
        .sheet(item: $houseTarget) { t in
            ItemHouseSheet(store: store, existing: t.existing)
        }
        .sheet(item: $roomTarget) { t in
            ItemRoomSheet(
                store: store,
                existing: t.existing,
                initialHouseId: t.initialHouseId,
                initialFloor: t.initialFloor,
                initialGeometry: t.initialGeometry,
                initialName: t.initialName
            )
        }
        .sheet(item: $furnitureTarget) { t in
            ItemFurnitureSheet(store: store, existing: t.existing, initialRoomId: t.initialRoomId)
        }
        .sheet(item: $itemTarget) { t in
            ItemFormSheet(store: store, existing: t.existing)
        }
        .sheet(item: $furnItemsTarget) { t in
            ItemFurnitureItemsSheet(store: store, furnitureId: t.furnitureId)
        }
        .sheet(item: $houseShareTarget) { t in
            ItemHouseShareSheet(store: store, house: t.house)
        }
        .sheet(item: $aiTarget) { t in
            ItemAiRegisterSheet(store: store, initialText: t.initialText)
        }
        .sheet(item: $batchTarget) { t in
            ItemBatchFurnitureSheet(store: store, selectedIds: t.ids) {
                store.selectMode = false
                store.selectedIds = []
            }
        }
        .sheet(isPresented: $showSavedRulers) {
            ItemSavedRulersSheet(store: store)
        }
        .sheet(isPresented: $showMobileTools) {
            mobileToolsSheet
        }
        .fileImporter(
            isPresented: $showFloorImporter,
            allowedContentTypes: [.image, .pdf],
            allowsMultipleSelection: false
        ) { result in
            if case .success(let urls) = result, let url = urls.first {
                handleFloorImport(url)
            }
        }
        .alert(item: $confirm) { item in
            confirmAlert(item)
        }
        .alert(
            "改楼层号",
            isPresented: Binding(
                get: { renameFloorTarget != nil },
                set: { if !$0 { renameFloorTarget = nil } }
            )
        ) {
            TextField("输入新的楼层号（整数，可为负数，如 -1 表示地下层）", text: $renameFloorText)
            Button("取消", role: .cancel) { renameFloorTarget = nil }
            Button("确定") { submitFloorRename() }
        } message: {
            Text("输入新的楼层号（整数，可为负数，如 -1 表示地下层）")
        }
        .onChange(of: store.keyword) { _, _ in
            resultsDismissed = false
        }
        .onChange(of: store.floorReady) { _, ready in
            if !ready {
                roomSelectMode = false
                selectedRoomIds = []
                showMobileTools = false
            }
        }
        .onChange(of: store.editMode) { _, on in
            if !on {
                roomSelectMode = false
                selectedRoomIds = []
                showMobileTools = false
            }
        }
        .onChange(of: env.layout.isMobileLayout) { _, isMobile in
            if isMobile && store.editMode {
                store.editMode = false
                showMobileTools = false
            }
        }
        .onDisappear {
            voiceAutoTask?.cancel()
            voiceAutoTask = nil
            _ = voice.stop()
        }
    }

    // MARK: - 顶栏

    private var topBar: some View {
        HStack(spacing: mobile ? 6 : 10) {
            houseMenu
            searchField
            voiceButton
            Button {
                Task { await store.refreshAll() }
            } label: {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 34, height: 34)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("刷新")

            Button {
                store.listMode.toggle()
                store.clearSearch()
                resultsDismissed = false
                if store.listMode {
                    store.editMode = false
                }
            } label: {
                Group {
                    if mobile {
                        Image(systemName: store.listMode ? "checkmark" : "list.bullet")
                            .font(.system(size: 14, weight: .medium))
                    } else {
                        HStack(spacing: 5) {
                            Image(systemName: store.listMode ? "checkmark" : "list.bullet")
                                .font(.system(size: 13, weight: .medium))
                            Text(store.listMode ? "完成" : "列表")
                                .font(.system(size: 13, weight: .medium))
                        }
                    }
                }
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 10)
                .frame(height: 34)
                .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(store.listMode ? "完成" : "列表")

            if !mobile && !store.listMode && !store.houses.isEmpty {
                Button {
                    if store.editMode {
                        store.editMode = false
                    } else {
                        store.listMode = false
                        store.editMode = true
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: store.editMode ? "checkmark" : "pencil")
                            .font(.system(size: 12, weight: .semibold))
                        Text(store.editMode ? "完成" : "编辑")
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundStyle(store.editMode ? palette.brandText : palette.textSecondary)
                    .padding(.horizontal, 12)
                    .frame(height: 34)
                    .background(
                        store.editMode ? palette.brand : palette.backgroundSecondary.opacity(0.7),
                        in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                    )
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(store.editMode ? palette.brand : palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(!store.floorReady && !store.editMode)
                .accessibilityIdentifier(store.editMode ? "item.floor.done" : "item.floor.edit")
            }
        }
        .padding(.horizontal, mobile ? 10 : 16)
        .padding(.vertical, 8)
        .background(palette.card.opacity(palette.isWarm ? 0.82 : 1))
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    private var houseMenu: some View {
        Menu {
            if store.houses.isEmpty {
                Text("请选择房子")
            } else {
                ForEach(store.houses) { h in
                    Button {
                        Task {
                            await store.selectHouse(h.id)
                        }
                    } label: {
                        if h.id == store.currentHouseId {
                            Label(store.houseLabel(h), systemImage: "checkmark")
                        } else {
                            Text(store.houseLabel(h))
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: 5) {
                Image(systemName: "house")
                    .font(.system(size: 13, weight: .medium))
                Text(store.currentHouseLabel)
                    .font(.system(size: 13, weight: .medium))
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.system(size: 10, weight: .semibold))
            }
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .frame(width: mobile ? 118 : 180, height: 34, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
        }
        .disabled(store.houses.isEmpty)
    }

    private var searchField: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
            TextField("搜物品名/别名/位置/家具/房间", text: $store.keyword)
                .focused($searchFocused)
                .task {
                    guard initialSearch, store.isLoggedIn, !didFocusSearch else { return }
                    await Task.yield()
                    guard !Task.isCancelled else { return }
                    didFocusSearch = true
                    searchFocused = true
                }
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .submitLabel(.search)
                .disabled(!store.isLoggedIn)
                .onSubmit {
                    resultsDismissed = false
                    Task { await store.search() }
                }
            if !store.keyword.isEmpty {
                Button {
                    store.clearSearch()
                    resultsDismissed = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空")
            }
            if store.searchBusy {
                ProgressView().controlSize(.small).tint(palette.brand)
            }
        }
        .padding(.horizontal, 10)
        .frame(height: 34)
        .frame(maxWidth: mobile ? .infinity : 320)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
    }

    private var voiceButton: some View {
        Button {
            toggleVoiceSearch()
        } label: {
            Group {
                if voiceBusy {
                    ProgressView().controlSize(.small).tint(palette.brand)
                } else {
                    Image(systemName: voice.recording ? "stop.fill" : "mic")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(voice.recording ? palette.danger : palette.textSecondary)
                }
            }
            .frame(width: 34, height: 34)
            .background(
                voice.recording ? palette.danger.opacity(0.12) : palette.backgroundSecondary.opacity(0.7),
                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 9)
                    .strokeBorder(voice.recording ? palette.danger.opacity(0.5) : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(!store.isLoggedIn || voiceBusy)
        .accessibilityLabel(voice.recording ? "录音中，点击结束" : "语音找物")
    }

    // MARK: - 语音找物

    private func toggleVoiceSearch() {
        guard store.isLoggedIn, !voiceBusy else { return }
        if voice.recording {
            voiceAutoTask?.cancel()
            voiceAutoTask = nil
            finishVoiceSearch()
            return
        }
        Task {
            do {
                try await voice.start()
                voiceAutoTask?.cancel()
                voiceAutoTask = Task {
                    try? await Task.sleep(nanoseconds: 10_000_000_000)
                    guard !Task.isCancelled else { return }
                    if voice.recording { finishVoiceSearch() }
                }
            } catch {
                store.showToast("无法使用麦克风，请检查浏览器权限", style: .warning)
            }
        }
    }

    private func finishVoiceSearch() {
        let data = voice.stop()
        guard let data, !data.isEmpty else {
            store.showToast("没听清，请再说一次", style: .warning)
            return
        }
        voiceBusy = true
        Task {
            defer { voiceBusy = false }
            guard let text = await store.transcribe(data: data) else { return }
            let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else {
                store.showToast("没听清，请再说一次", style: .warning)
                return
            }
            if trimmed.contains("放") || trimmed.contains("摆") || trimmed.contains("搁") || trimmed.contains("塞") || trimmed.contains("挂") {
                aiTarget = ItemAiTarget(initialText: trimmed)
            } else {
                store.keyword = trimmed
                resultsDismissed = false
                await store.search()
            }
        }
    }

    // MARK: - 搜索结果浮层

    private var searchResultsOverlay: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                Text("搜索命中 · \(store.searchResults.count)")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                if store.searched && !store.searchResults.isEmpty {
                    TagChip(text: store.searchSource == "ai" ? "AI 找物" : "关键词搜索")
                }
                Spacer(minLength: 6)
                Button {
                    resultsDismissed = true
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 26, height: 26)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            Rectangle().fill(palette.line).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if store.searchBusy || store.aiSearching {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small).tint(palette.brand)
                            Text(store.aiSearching ? "AI 语义找物中…" : "搜索中…")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .padding(12)
                    } else if store.searchError {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("搜索失败，请重试")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.danger)
                            Button("重试") {
                                Task { await store.search() }
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                        .padding(12)
                    } else if store.searchResults.isEmpty {
                        Text("未找到相关物品,换个说法试试")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .padding(12)
                    } else {
                        ForEach(store.searchResults) { row in
                            Button {
                                Task {
                                    store.listMode = false
                                    resultsDismissed = true
                                    await store.locateItem(row)
                                }
                            } label: {
                                HStack(spacing: 9) {
                                    if let url = row.imageUrl, !url.isEmpty {
                                        RemoteImage(path: url)
                                            .frame(width: 34, height: 34)
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    } else {
                                        Image(systemName: "shippingbox")
                                            .font(.system(size: 13))
                                            .foregroundStyle(palette.textTertiary)
                                            .frame(width: 34, height: 34)
                                            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    }
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(row.displayName)
                                            .font(.system(size: 13, weight: .medium))
                                            .foregroundStyle(palette.text)
                                            .lineLimit(1)
                                        Text(row.searchPath)
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textTertiary)
                                            .lineLimit(1)
                                    }
                                    Spacer(minLength: 4)
                                    TagChip(text: row.typeLabel)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            if row.id != store.searchResults.last?.id {
                                Rectangle().fill(palette.line).frame(height: 1)
                            }
                        }
                    }
                }
            }
            .frame(maxHeight: 300)
        }
        .frame(width: mobile ? min(env.layout.size.width - 24, 300) : 300)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: Color.black.opacity(palette.isWarm ? 0.1 : 0.2), radius: 18, y: 8)
    }

    // MARK: - 户型图区域

    @ViewBuilder
    private var floorContent: some View {
        if !store.isLoggedIn && store.houses.isEmpty {
            EmptyStateView(icon: "shippingbox", title: "登录后即可登记与查找物品")
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if store.loading && store.houses.isEmpty {
            LoadingBlock()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let err = store.housesError, store.houses.isEmpty {
            VStack {
                ErrorBanner(message: err) {
                    Task { await store.loadInitial() }
                }
                .padding(16)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        } else if store.houses.isEmpty {
            VStack(spacing: 14) {
                Button {
                    houseTarget = ItemHouseSheetTarget(existing: nil)
                } label: {
                    ZStack {
                        Circle()
                            .strokeBorder(palette.brand.opacity(0.65), style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                            .frame(width: 96, height: 96)
                        Image(systemName: "plus")
                            .font(.system(size: 30, weight: .medium))
                            .foregroundStyle(palette.brand)
                    }
                }
                .buttonStyle(.plain)
                Text("还没有房子，点击中间加号添加一个吧")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if !store.floorReady {
            if let err = store.floorError {
                ErrorBanner(message: err) {
                    Task { await store.loadFloorPlan() }
                }
                .padding(16)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            } else {
                LoadingBlock().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        } else {
            HStack(spacing: 0) {
                if store.editMode && !mobile {
                    ItemFloorSidebar(
                        store: store,
                        onAddFurniture: { roomId in
                            furnitureTarget = ItemFurnitureSheetTarget(existing: nil, initialRoomId: roomId)
                        },
                        onEditFurniture: { f in
                            furnitureTarget = ItemFurnitureSheetTarget(existing: f, initialRoomId: f.roomId)
                        },
                        onDeleteFurniture: { f in
                            confirm = .unplaceFurniture(f)
                        },
                        onDeleteLibrary: { f in
                            confirm = .deleteFurniture(f)
                        },
                        onOpenFurnItems: { id in
                            furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: id)
                        },
                        onDuplicateRoom: { room in
                            duplicateRoom(room)
                        },
                        onDeleteRoom: { room in
                            confirm = .deleteRoom(room)
                        },
                        onUploadFloor: { showFloorImporter = true },
                        onOpenSavedRulers: { showSavedRulers = true },
                        onRoomSelectModeChanged: { on in
                            roomSelectMode = on
                            if !on { selectedRoomIds = [] }
                        },
                        roomSelectMode: roomSelectMode,
                        selectedRoomIds: $selectedRoomIds,
                        onBatchDeleteRooms: {
                            confirm = .batchDeleteRooms
                        }
                    )
                    .frame(width: 220)
                    .transition(.move(edge: .leading))
                }
                ZStack(alignment: .topTrailing) {
                    ItemFloorPlanCanvas(
                        store: store,
                        onCreateRoomGeometry: { pts in
                            store.tool = .select
                            roomTarget = ItemRoomSheetTarget(
                                existing: nil,
                                initialHouseId: store.currentHouseId,
                                initialFloor: store.currentFloor,
                                initialGeometry: pts,
                                initialName: ""
                            )
                        },
                        onEditFurnitureItems: { id in
                            furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: id)
                        }
                    )
                    floorOverlays
                }
                .clipShape(RoundedRectangle(cornerRadius: mobile ? 12 : 0, style: .continuous))
                .padding(.horizontal, mobile ? 12 : 0)
                .padding(.top, mobile ? 8 : 0)
                .padding(.bottom, mobile ? MobileChromeMetrics.pageBottomInset : 0)
            }
        }
    }

    private var floorOverlays: some View {
        ZStack {
            VStack(spacing: 8) {
                Spacer()
                if store.floorLoading {
                    HStack(spacing: 6) {
                        ProgressView().controlSize(.small).tint(palette.brand)
                        Text("加载中…")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(palette.card, in: Capsule())
                    .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
                }
                if let err = store.floorError {
                    ErrorBanner(message: err) {
                        Task { await store.loadFloorPlan() }
                    }
                    .frame(maxWidth: 360)
                }
                if let preset = store.pendingPresetType {
                    pendingBanner(text: "点击房间放置「\(preset)」")
                } else if let libId = store.pendingLibraryFurnitureId,
                          let f = store.libraryFurnitures.first(where: { $0.id == libId }) {
                    pendingBanner(text: "点击房间放置「\(f.displayName)」")
                }
            }
            .padding(.bottom, 72)
            .frame(maxWidth: .infinity)

            if !store.floorDesigned && !store.editMode {
                guideOverlay
            }

            if mobile || store.editMode || store.floors.count > 1 {
                VStack {
                    Spacer()
                    HStack(spacing: 6) {
                        if store.editMode || store.floors.count > 1 { floorsBar }
                        if mobile { mobileEditButton.fixedSize() }
                        Spacer(minLength: 0)
                    }
                    .padding(.leading, 8)
                    .padding(.trailing, mobile ? 58 : 12)
                    .padding(.bottom, 10)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func pendingBanner(text: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "hand.tap")
                .font(.system(size: 12))
            Text(text)
                .font(.system(size: 12, weight: .medium))
            Button {
                store.pendingPresetType = nil
                store.pendingLibraryFurnitureId = nil
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 10, weight: .semibold))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("取消")
        }
        .foregroundStyle(palette.brand)
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
        .background(palette.card, in: Capsule())
        .overlay(Capsule().strokeBorder(palette.brand.opacity(0.4), lineWidth: 1))
    }

    private var guideOverlay: some View {
        let planRooms = store.floorPlan?.safeRooms ?? []
        let hasPlanRooms = !planRooms.isEmpty
        return Button {
            store.editMode = true
            if mobile {
                showMobileTools = true
            }
        } label: {
            VStack(spacing: 10) {
                Image(systemName: "square.dashed")
                    .font(.system(size: 30))
                    .foregroundStyle(palette.brand)
                Text(hasPlanRooms ? "还没有设计户型图" : "这一层还没有房间")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(hasPlanRooms ? "已录入的房间还没画进户型图,点击下方按钮开始绘制" : "画下第一个房间,开始你的户型图")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                Text("编辑")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.brandText)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 7)
                    .background(palette.brand, in: Capsule())
                    .padding(.top, 2)
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 20)
            .frame(maxWidth: 320)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(palette.border, lineWidth: 1))
            .shadow(color: Color.black.opacity(palette.isWarm ? 0.08 : 0.18), radius: 18, y: 8)
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 20)
    }

    @ViewBuilder
    private var mobileEditButton: some View {
        if store.editMode {
            HStack(spacing: 8) {
                Button {
                    showMobileTools = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "slider.horizontal.3")
                        Text("工具")
                    }
                    .frame(minHeight: 32)
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                Button {
                    store.editMode = false
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "checkmark")
                        Text("完成")
                    }
                    .frame(minHeight: 32)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .accessibilityIdentifier("item.floor.done")
            }
        } else {
            Button {
                store.editMode = true
                showMobileTools = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "pencil")
                    Text("编辑")
                }
                .frame(minHeight: 32)
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
            .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .accessibilityIdentifier("item.floor.edit")
        }
    }

    private func floorButton(_ floor: Int) -> some View {
        let selected = floor == store.currentFloor
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        return Button {
            Task { await store.switchFloor(floor) }
        } label: {
            Text("\(floor)F")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(selected ? palette.brandText : palette.textSecondary)
                .frame(minWidth: 36, minHeight: 44)
                .padding(.horizontal, 4)
                .background(selected ? palette.brand : palette.card, in: shape)
                .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var floorsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                ForEach(store.floors, id: \.self) { floor in
                    floorButton(floor)
                }
                if store.editMode {
                    floorIconButton("chevron.up", label: "上移", disabled: nextFloor(up: true) == nil) {
                        if let target = nextFloor(up: true) {
                            let current = store.currentFloor
                            Task { await store.swapFloor(current, target) }
                        }
                    }
                    floorIconButton("chevron.down", label: "下移", disabled: nextFloor(up: false) == nil) {
                        if let target = nextFloor(up: false) {
                            let current = store.currentFloor
                            Task { await store.swapFloor(current, target) }
                        }
                    }
                    floorIconButton("pencil", label: "改楼层号", disabled: false) {
                        renameFloorText = "\(store.currentFloor)"
                        renameFloorTarget = store.currentFloor
                    }
                    if store.floors.count > 1 {
                        floorIconButton("trash", label: "删除楼层", disabled: false) {
                            let count = store.roomsInHouse.filter { $0.floorValue == store.currentFloor }.count
                            confirm = .deleteFloor(floor: store.currentFloor, roomCount: count)
                        }
                    }
                    floorIconButton("plus", label: "添加楼层", disabled: false) {
                        Task { await store.addFloor() }
                    }
                }
            }
        }
        .frame(maxWidth: store.editMode ? 440 : 240)
        .frame(height: 44)
        .padding(4)
        .background(palette.card.opacity(palette.isWarm ? 0.94 : 1), in: RoundedRectangle(cornerRadius: 13, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 13).strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: Color.black.opacity(palette.isWarm ? 0.06 : 0.15), radius: 10, y: 4)
    }

    private func nextFloor(up: Bool) -> Int? {
        let sorted = store.floors.sorted()
        guard let idx = sorted.firstIndex(of: store.currentFloor) else { return nil }
        let target = up ? idx + 1 : idx - 1
        guard target >= 0, target < sorted.count else { return nil }
        return sorted[target]
    }

    private func floorIconButton(_ icon: String, label: String, disabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 44, height: 44)
                .background(palette.backgroundSecondary.opacity(0.8), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.4 : 1)
        .accessibilityLabel(label)
    }

    private var mobileToolsSheet: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text("户型编辑")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Button("完成") {
                    showMobileTools = false
                }
                .accessibilityIdentifier("item.floor.closeTools")
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(palette.card)
            Rectangle().fill(palette.line).frame(height: 1)
            HStack(spacing: 0) {
                mobileToolTabButton(.rooms)
                mobileToolTabButton(.furnitures)
            }
            .padding(.horizontal, 14)
            .padding(.top, 6)
            ScrollView {
                ItemFloorSidebarContent(
                    store: store,
                    tab: mobileToolsTab,
                    onAddFurniture: { roomId in
                        furnitureTarget = ItemFurnitureSheetTarget(existing: nil, initialRoomId: roomId)
                    },
                    onEditFurniture: { f in
                        furnitureTarget = ItemFurnitureSheetTarget(existing: f, initialRoomId: f.roomId)
                    },
                    onDeleteFurniture: { f in
                        confirm = .unplaceFurniture(f)
                    },
                    onDeleteLibrary: { f in
                        confirm = .deleteFurniture(f)
                    },
                    onOpenFurnItems: { id in
                        furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: id)
                    },
                    onDuplicateRoom: { room in
                        duplicateRoom(room)
                    },
                    onDeleteRoom: { room in
                        confirm = .deleteRoom(room)
                    },
                    onUploadFloor: {
                        showMobileTools = false
                        showFloorImporter = true
                    },
                    onOpenSavedRulers: {
                        showMobileTools = false
                        showSavedRulers = true
                    },
                    onRoomSelectModeChanged: { on in
                        roomSelectMode = on
                        if !on { selectedRoomIds = [] }
                    },
                    roomSelectMode: roomSelectMode,
                    selectedRoomIds: $selectedRoomIds,
                    onBatchDeleteRooms: {
                        confirm = .batchDeleteRooms
                    }
                )
                .padding(12)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }

    private func mobileToolTabButton(_ tab: ItemSidebarTab) -> some View {
        Button {
            mobileToolsTab = tab
        } label: {
            Text(tab.title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(tab == mobileToolsTab ? palette.brand : palette.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) {
                    Rectangle()
                        .fill(tab == mobileToolsTab ? palette.brand : Color.clear)
                        .frame(height: 2)
                }
        }
        .buttonStyle(.plain)
    }

    private func submitFloorRename() {
        guard let old = renameFloorTarget else { return }
        let text = renameFloorText.trimmingCharacters(in: .whitespacesAndNewlines)
        renameFloorTarget = nil
        guard let newFloor = Int(text) else {
            store.showToast("请输入整数楼层号", style: .warning)
            return
        }
        if newFloor == old { return }
        if store.floors.contains(newFloor) {
            store.showToast("该楼层号已存在", style: .warning)
            return
        }
        Task { await store.renameFloor(from: old, to: newFloor) }
    }

    private func duplicateRoom(_ room: ItemRoom) {
        let pts = ItemGeometry.parse(room.geometry)
        let shifted = pts.isEmpty ? nil : pts.map { CGPoint(x: $0.x + 40, y: $0.y + 40) }
        roomTarget = ItemRoomSheetTarget(
            existing: nil,
            initialHouseId: store.currentHouseId,
            initialFloor: room.floorValue,
            initialGeometry: shifted,
            initialName: "\(room.displayName) 副本"
        )
    }

    private func handleFloorImport(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let ext = url.pathExtension.lowercased()
        if ext == "pdf" {
            guard let doc = PDFDocument(url: url), let page = doc.page(at: 0) else {
                store.showToast("PDF 读取失败", style: .error)
                return
            }
            let box = page.bounds(for: .mediaBox)
            let ratio = box.width > 0 ? box.height / box.width : 1.414
            let width: CGFloat = min(max(box.width * 2, 600), 4000)
            let size = CGSize(width: width, height: width * ratio)
            let image = page.thumbnail(of: size, for: .mediaBox)
            guard let data = image.pngData() else {
                store.showToast("PDF 转图片失败", style: .error)
                return
            }
            Task { await store.uploadFloorImage(data: data, filename: "floor.png", mimeType: "image/png") }
        } else {
            guard let data = try? Data(contentsOf: url), !data.isEmpty else {
                store.showToast("图片读取失败", style: .error)
                return
            }
            let isJpg = ext == "jpg" || ext == "jpeg"
            let name = url.lastPathComponent.isEmpty ? "floor.jpg" : url.lastPathComponent
            Task {
                await store.uploadFloorImage(
                    data: data,
                    filename: name,
                    mimeType: isJpg ? "image/jpeg" : "image/png"
                )
            }
        }
    }

    // MARK: - 列表模式

    private var listContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if store.housesError != nil && store.houses.isEmpty {
                    ErrorBanner(message: store.housesError ?? "加载失败") {
                        Task { await store.loadInitial() }
                    }
                }
                tabBar
                switch store.tab {
                case .houses:
                    housesTab
                case .rooms:
                    roomsTab
                case .furnitures:
                    furnituresTab
                case .items:
                    itemsTab
                }
            }
            .padding(.horizontal, mobile ? 10 : 24)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .refreshable {
            await store.refreshAll()
        }
    }

    private var tabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: mobile ? 14 : 22) {
                ForEach(ItemListTab.allCases) { t in
                    Button {
                        store.tab = t
                        store.selectMode = false
                        store.selectedIds = []
                    } label: {
                        VStack(spacing: 6) {
                            Text(t.title)
                                .font(.system(size: 14, weight: t == store.tab ? .semibold : .medium))
                                .foregroundStyle(t == store.tab ? palette.brand : palette.textSecondary)
                            Rectangle()
                                .fill(t == store.tab ? palette.brand : Color.clear)
                                .frame(height: 2)
                        }
                        .fixedSize(horizontal: true, vertical: false)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 2)
        }
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    private var tableHeader: some View {
        HStack(spacing: 10) {
            Text("房子").frame(maxWidth: .infinity, alignment: .leading)
            Text("地址").frame(maxWidth: .infinity, alignment: .leading)
            Text("操作").frame(width: 120, alignment: .trailing)
        }
        .font(.system(size: 11, weight: .medium))
        .foregroundStyle(palette.textTertiary)
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(palette.backgroundSecondary.opacity(0.55))
    }

    private var housesTab: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Spacer()
                Button {
                    houseTarget = ItemHouseSheetTarget(existing: nil)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("添加房子")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            if store.loading && store.houses.isEmpty {
                CardBox(padding: 0) { LoadingBlock() }
            } else if store.houses.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(icon: "house", title: "还没有房子，点右上角添加吧")
                }
            } else if mobile {
                LazyVStack(spacing: 8) {
                    ForEach(store.houses) { h in
                        houseMobileCard(h)
                    }
                }
            } else {
                VStack(spacing: 0) {
                    tableHeader
                    ForEach(store.houses) { h in
                        houseRow(h)
                        if h.id != store.houses.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
                .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }

    private func houseNameLine(_ h: ItemHouse) -> some View {
        HStack(spacing: 6) {
            Text(h.displayName)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
            if h.isShared {
                TagChip(text: "共享自 \(h.ownerFamilyName ?? "-")", tint: palette.textSecondary, wash: palette.backgroundSecondary)
            }
        }
    }

    private func houseActions(_ h: ItemHouse, compact: Bool = false) -> some View {
        HStack(spacing: compact ? 12 : 6) {
            if store.isOwner && !h.isShared {
                Button {
                    houseShareTarget = ItemHouseShareTarget(house: h)
                } label: {
                    Image(systemName: "person.2")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("共享给其他家庭")
            }
            Button {
                houseTarget = ItemHouseSheetTarget(existing: h)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑房子")
            if !h.isShared {
                Button {
                    confirm = .deleteHouse(h)
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .frame(width: 30, height: 30)
                        .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除房子")
            }
        }
    }

    private func houseRow(_ h: ItemHouse) -> some View {
        HStack(spacing: 10) {
            houseNameLine(h)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(h.address?.isEmpty == false ? h.address! : "-")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .lineLimit(1)
            houseActions(h)
                .frame(width: 120, alignment: .trailing)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private func houseMobileCard(_ h: ItemHouse) -> some View {
        CardBox(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    houseNameLine(h)
                    Spacer(minLength: 6)
                    houseActions(h, compact: true)
                }
                Text(h.address?.isEmpty == false ? h.address! : "暂无地址")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }

    private var roomsTab: some View {
        let rooms = store.allRooms.filter { r in
            store.roomHouseFilter == nil || r.houseId == store.roomHouseFilter
        }
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Menu {
                    Button {
                        store.roomHouseFilter = nil
                    } label: {
                        if store.roomHouseFilter == nil { Label("全部房子", systemImage: "checkmark") } else { Text("全部房子") }
                    }
                    ForEach(store.houses) { h in
                        Button {
                            store.roomHouseFilter = h.id
                        } label: {
                            if store.roomHouseFilter == h.id { Label(store.houseLabel(h), systemImage: "checkmark") } else { Text(store.houseLabel(h)) }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Text(store.roomHouseFilter == nil ? "全部房子" : (store.houses.first(where: { $0.id == store.roomHouseFilter }).map { store.houseLabel($0) } ?? "全部房子"))
                            .font(.system(size: 13))
                            .lineLimit(1)
                        Image(systemName: "chevron.down").font(.system(size: 10))
                    }
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .frame(width: mobile ? 150 : 200, height: 34, alignment: .leading)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                Spacer()
                Button {
                    let hid = store.roomHouseFilter ?? store.currentHouseId ?? store.houses.first?.id
                    let floor = hid == store.currentHouseId ? store.currentFloor : 1
                    roomTarget = ItemRoomSheetTarget(existing: nil, initialHouseId: hid, initialFloor: floor)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("添加房间")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            if rooms.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(icon: "rectangle.split.2x1", title: "还没有房间，点右上角添加吧")
                }
            } else if mobile {
                LazyVStack(spacing: 8) {
                    ForEach(rooms) { r in
                        CardBox(padding: 12) {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(r.displayName)
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                    TagChip(text: "\(r.floorValue)F")
                                    Spacer()
                                    roomActions(r)
                                }
                                Text("\(houseName(r.houseId)) · \(r.note?.isEmpty == false ? r.note! : "无备注")")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                            }
                        }
                    }
                }
            } else {
                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        Text("房子").frame(maxWidth: 180, alignment: .leading)
                        Text("房间").frame(maxWidth: .infinity, alignment: .leading)
                        Text("楼层").frame(width: 60, alignment: .leading)
                        Text("备注").frame(maxWidth: .infinity, alignment: .leading)
                        Text("操作").frame(width: 84, alignment: .trailing)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(palette.backgroundSecondary.opacity(0.55))
                    ForEach(rooms) { r in
                        HStack(spacing: 10) {
                            Text(houseName(r.houseId))
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: 180, alignment: .leading)
                                .lineLimit(1)
                            Text(r.displayName)
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.text)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Text("\(r.floorValue)F")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 60, alignment: .leading)
                            Text(r.note?.isEmpty == false ? r.note! : "-")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .lineLimit(1)
                            roomActions(r)
                                .frame(width: 84, alignment: .trailing)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        if r.id != rooms.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
                .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }

    private func houseName(_ id: Int64?) -> String {
        guard let id, let h = store.houses.first(where: { $0.id == id }) else { return "-" }
        return h.displayName
    }

    private func roomActions(_ r: ItemRoom) -> some View {
        HStack(spacing: 6) {
            Button {
                roomTarget = ItemRoomSheetTarget(existing: r, initialHouseId: r.houseId, initialFloor: r.floorValue)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑房间")
            Button {
                confirm = .deleteRoom(r)
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .frame(width: 30, height: 30)
                    .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除房间")
        }
    }

    private var furnituresTab: some View {
        let list = store.allFurnitures.filter { f in
            store.roomFilter == nil || f.roomId == store.roomFilter
        }
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Menu {
                    Button {
                        store.roomFilter = nil
                    } label: {
                        if store.roomFilter == nil { Label("全部房间", systemImage: "checkmark") } else { Text("全部房间") }
                    }
                    ForEach(store.allRooms) { r in
                        Button {
                            store.roomFilter = r.id
                        } label: {
                            if store.roomFilter == r.id { Label(r.displayName, systemImage: "checkmark") } else { Text(r.displayName) }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Text(store.roomFilter == nil ? "全部房间" : (store.allRooms.first(where: { $0.id == store.roomFilter })?.displayName ?? "全部房间"))
                            .font(.system(size: 13))
                            .lineLimit(1)
                        Image(systemName: "chevron.down").font(.system(size: 10))
                    }
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .frame(width: mobile ? 150 : 200, height: 34, alignment: .leading)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                Spacer()
                Button {
                    furnitureTarget = ItemFurnitureSheetTarget(existing: nil, initialRoomId: store.roomFilter)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("添加家具")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            if list.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(icon: "cabinet", title: "还没有家具，点右上角添加吧")
                }
            } else if mobile {
                LazyVStack(spacing: 8) {
                    ForEach(list) { f in
                        CardBox(padding: 12) {
                            HStack(spacing: 10) {
                                Image(systemName: ItemDict.furnitureIcon(f.type))
                                    .font(.system(size: 15))
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 34, height: 34)
                                    .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 9))
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(f.displayName)
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                    Text("\(roomName(f.roomId)) · \(f.type ?? "-")")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                Spacer(minLength: 6)
                                furnitureActions(f)
                            }
                        }
                    }
                }
            } else {
                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        Text("家具").frame(maxWidth: .infinity, alignment: .leading)
                        Text("所在房间").frame(maxWidth: 180, alignment: .leading)
                        Text("类型").frame(width: 90, alignment: .leading)
                        Text("操作").frame(width: 84, alignment: .trailing)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(palette.backgroundSecondary.opacity(0.55))
                    ForEach(list) { f in
                        HStack(spacing: 10) {
                            HStack(spacing: 8) {
                                Image(systemName: ItemDict.furnitureIcon(f.type))
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 26, height: 26)
                                    .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 7))
                                Text(f.displayName)
                                    .font(.system(size: 14, weight: .medium))
                                    .foregroundStyle(palette.text)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Text(roomName(f.roomId))
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: 180, alignment: .leading)
                                .lineLimit(1)
                            Text(f.type?.isEmpty == false ? f.type! : "-")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 90, alignment: .leading)
                            furnitureActions(f)
                                .frame(width: 84, alignment: .trailing)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        if f.id != list.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
                .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }

    private func roomName(_ id: Int64?) -> String {
        guard let id, let r = store.allRooms.first(where: { $0.id == id }) else { return "仓库" }
        return r.displayName
    }

    private func furnitureActions(_ f: ItemFurniture) -> some View {
        HStack(spacing: 6) {
            Button {
                furnitureTarget = ItemFurnitureSheetTarget(existing: f, initialRoomId: f.roomId)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑家具")
            Button {
                confirm = .deleteFurniture(f)
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .frame(width: 30, height: 30)
                    .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除家具")
        }
    }

    private var itemsTab: some View {
        VStack(alignment: .leading, spacing: 10) {
            itemsToolbar
            if store.itemsLoading && store.items.isEmpty {
                CardBox(padding: 0) { LoadingBlock() }
            } else if store.items.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(icon: "shippingbox", title: "还没有物品，点右上角添加吧")
                }
            } else {
                LazyVStack(spacing: 8) {
                    ForEach(store.items) { row in
                        itemCard(row)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var itemsToolbar: some View {
        if store.selectMode {
            HStack(spacing: 8) {
                Text("已选 \(store.selectedIds.count) 件")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                Spacer(minLength: 6)
                Button {
                    store.toggleSelectMode()
                } label: {
                    Text("退出多选")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button {
                    guard !store.selectedIds.isEmpty else {
                        store.showToast("请先选择物品", style: .warning)
                        return
                    }
                    batchTarget = ItemBatchTarget(ids: Array(store.selectedIds))
                } label: {
                    Text("编辑所属家具")
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(store.selectedIds.isEmpty)
                .opacity(store.selectedIds.isEmpty ? 0.5 : 1)
            }
        } else {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                    TextField("搜物品名/别名/位置/家具/房间", text: $store.keyword)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .submitLabel(.search)
                        .onSubmit {
                            resultsDismissed = false
                            Task { await store.search() }
                        }
                }
                .padding(.horizontal, 9)
                .frame(height: 34)
                .frame(maxWidth: mobile ? .infinity : 260)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                if !mobile {
                    Button {
                        resultsDismissed = false
                        Task { await store.search() }
                    } label: {
                        Text("搜索")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
                Spacer(minLength: 4)
                Button {
                    store.toggleSelectMode()
                } label: {
                    Text("多选")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(store.items.isEmpty)
                .opacity(store.items.isEmpty ? 0.45 : 1)
                Button {
                    aiTarget = ItemAiTarget(initialText: "")
                } label: {
                    Text("✨ AI 登记")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button {
                    itemTarget = ItemFormTarget(existing: nil)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        if !mobile { Text("添加物品") }
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
        }
    }

    private func itemCard(_ row: ItemRow) -> some View {
        let writable = store.canModify(row)
        let picked = store.selectedIds.contains(row.id)
        let radius: CGFloat = palette.isWarm ? 14 : 20
        return HStack(alignment: .top, spacing: 10) {
            if store.selectMode && writable {
                Image(systemName: picked ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 18))
                    .foregroundStyle(picked ? palette.brand : palette.textTertiary)
                    .padding(.top, 10)
            }
            if let url = row.imageUrl, !url.isEmpty {
                RemoteImage(path: url)
                    .frame(width: 42, height: 42)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            } else {
                Image(systemName: "shippingbox")
                    .font(.system(size: 16))
                    .foregroundStyle(palette.textTertiary)
                    .frame(width: 42, height: 42)
                    .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    Text(row.displayName)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    TagChip(text: row.typeLabel)
                    if let expiry = row.expiryText, !expiry.isEmpty {
                        TagChip(text: expiry, tint: palette.warning, wash: palette.warning.opacity(0.12))
                    }
                }
                HStack(spacing: 6) {
                    if let pos = row.position, !pos.isEmpty {
                        TagChip(text: pos, tint: palette.textSecondary, wash: palette.backgroundSecondary)
                    }
                    if let qty = row.quantity, qty > 0 {
                        TagChip(text: row.quantityText, tint: palette.textSecondary, wash: palette.backgroundSecondary)
                    }
                }
                Text(row.locationText)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            if !writable {
                TagChip(text: "只读")
            } else if !store.selectMode {
                HStack(spacing: 6) {
                    Button {
                        itemTarget = ItemFormTarget(existing: row)
                    } label: {
                        Image(systemName: "pencil")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 30, height: 30)
                            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("编辑物品")
                    Button {
                        confirm = .deleteItem(row)
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.danger)
                            .frame(width: 30, height: 30)
                            .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除物品")
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .strokeBorder(picked && store.selectMode ? palette.brand : palette.border, lineWidth: picked && store.selectMode ? 2 : 1)
        )
        .contentShape(Rectangle())
        .onTapGesture {
            if store.selectMode && writable {
                store.togglePick(row.id)
            }
        }
    }

    // MARK: - 确认弹窗

    private func confirmAlert(_ item: ItemConfirm) -> Alert {
        let title: String
        switch item {
        case .batchDeleteRooms:
            title = "确定删除所选 \(selectedRoomIds.count) 个房间吗？房间里的家具会移入家具库"
        default:
            title = item.title
        }
        return Alert(
            title: Text(title),
            primaryButton: .destructive(Text("删除")) {
                performConfirm(item)
            },
            secondaryButton: .cancel(Text("取消"))
        )
    }

    private func performConfirm(_ item: ItemConfirm) {
        switch item {
        case .deleteHouse(let h):
            Task { await store.deleteHouse(h) }
        case .deleteRoom(let r):
            Task { await store.deleteRoom(r) }
        case .deleteFurniture(let f):
            Task { await store.deleteFurniture(f) }
        case .unplaceFurniture(let f):
            Task { await store.unplaceFurniture(f) }
        case .deleteItem(let row):
            Task { await store.deleteItem(id: row.id) }
        case .deleteFloor(let floor, _):
            Task { await store.deleteFloor(floor) }
        case .batchDeleteRooms:
            let ids = Array(selectedRoomIds)
            selectedRoomIds = []
            roomSelectMode = false
            Task {
                for id in ids {
                    if let room = store.allRooms.first(where: { $0.id == id }) ?? store.roomsInHouse.first(where: { $0.id == id }) {
                        await store.deleteRoom(room)
                    }
                }
            }
        }
    }
}

// MARK: - 户型编辑侧栏

private struct ItemFloorSidebar: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    var onAddFurniture: (Int64?) -> Void
    var onEditFurniture: (ItemFurniture) -> Void
    var onDeleteFurniture: (ItemFurniture) -> Void
    var onDeleteLibrary: (ItemFurniture) -> Void
    var onOpenFurnItems: (Int64) -> Void
    var onDuplicateRoom: (ItemRoom) -> Void
    var onDeleteRoom: (ItemRoom) -> Void
    var onUploadFloor: () -> Void
    var onOpenSavedRulers: () -> Void
    var onRoomSelectModeChanged: (Bool) -> Void
    var roomSelectMode: Bool
    @Binding var selectedRoomIds: Set<Int64>
    var onBatchDeleteRooms: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                tabButton(.rooms)
                tabButton(.furnitures)
            }
            .padding(.horizontal, 10)
            .overlay(alignment: .bottom) {
                Rectangle().fill(palette.line).frame(height: 1)
            }
            ScrollView {
                ItemFloorSidebarContent(
                    store: store,
                    tab: store.sidebarTab,
                    onAddFurniture: onAddFurniture,
                    onEditFurniture: onEditFurniture,
                    onDeleteFurniture: onDeleteFurniture,
                    onDeleteLibrary: onDeleteLibrary,
                    onOpenFurnItems: onOpenFurnItems,
                    onDuplicateRoom: onDuplicateRoom,
                    onDeleteRoom: onDeleteRoom,
                    onUploadFloor: onUploadFloor,
                    onOpenSavedRulers: onOpenSavedRulers,
                    onRoomSelectModeChanged: onRoomSelectModeChanged,
                    roomSelectMode: roomSelectMode,
                    selectedRoomIds: $selectedRoomIds,
                    onBatchDeleteRooms: onBatchDeleteRooms
                )
                .padding(12)
            }
        }
        .background(palette.card.opacity(palette.isWarm ? 0.92 : 1))
        .overlay(alignment: .trailing) {
            Rectangle().fill(palette.line).frame(width: 1)
        }
    }

    private func tabButton(_ tab: ItemSidebarTab) -> some View {
        Button {
            store.sidebarTab = tab
        } label: {
            Text(tab.title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(tab == store.sidebarTab ? palette.brand : palette.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .overlay(alignment: .bottom) {
                    Rectangle().fill(tab == store.sidebarTab ? palette.brand : Color.clear).frame(height: 2)
                }
        }
        .buttonStyle(.plain)
    }
}

private struct ItemFloorSidebarContent: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    let tab: ItemSidebarTab
    var onAddFurniture: (Int64?) -> Void
    var onEditFurniture: (ItemFurniture) -> Void
    var onDeleteFurniture: (ItemFurniture) -> Void
    var onDeleteLibrary: (ItemFurniture) -> Void
    var onOpenFurnItems: (Int64) -> Void
    var onDuplicateRoom: (ItemRoom) -> Void
    var onDeleteRoom: (ItemRoom) -> Void
    var onUploadFloor: () -> Void
    var onOpenSavedRulers: () -> Void
    var onRoomSelectModeChanged: (Bool) -> Void
    var roomSelectMode: Bool
    @Binding var selectedRoomIds: Set<Int64>
    var onBatchDeleteRooms: () -> Void

    @State private var renamingFurnitureId: Int64?
    @State private var renameText = ""

    private var palette: ThemePalette { env.theme.palette }
    private var rooms: [ItemRoom] { store.floorPlan?.safeRooms ?? [] }
    private var placedFurnitures: [ItemFurniture] { store.floorPlan?.safeFurnitures ?? [] }
    private var library: [ItemFurniture] { store.libraryFurnitures }

    private var toolHint: String {
        switch store.tool {
        case .drawRect, .drawPoly:
            return "拖拽拉矩形，或逐点描绘（双击闭合）"
        case .cut:
            return "在房间边或顶点上下刀,再点击另一条边或顶点(自动吸附),沿连线把房间拆成两个(连线不能穿过顶点或跨出房间)"
        case .glue:
            return "两个房间的边贴合后,点贴合边或其端点,再点共享段上任意处,把两个房间合并成一个"
        case .calibrate:
            return "在底图上点两个点(如已知长度的墙),输入两点间真实距离(米),自动换算画布比例尺,面积与边长更准确"
        case .ruler:
            return "点两点测量距离（自动吸附房间边角与家具），可连续测多次，结果以米显示"
        case .image:
            return "拖动底图移动位置，拖四角等比缩放，把底图尺寸与画好的房间对齐（底图分辨率和画布比例尺往往不一致）"
        case .select:
            return "拖拽拉矩形，或逐点描绘（双击闭合）"
        }
    }

    private var imageUrl: String? {
        store.floorDoc().config(floor: store.currentFloor).imageUrl
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if tab == .rooms {
                roomsPanel
            } else {
                furnituresPanel
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: 房间/工具面板

    private var roomsPanel: some View {
        VStack(alignment: .leading, spacing: 10) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 4), spacing: 6) {
                toolButton(.drawRect, icon: "rectangle.dashed", title: "绘制矩形")
                toolButton(.drawPoly, icon: "pentagon", title: "逐点描绘")
                toolButton(.cut, icon: "scissors", title: "裁剪")
                toolButton(.glue, icon: "link", title: "粘合")
                toolButton(.calibrate, icon: "scope", title: "标定")
                toolButton(.ruler, icon: "ruler", title: "尺子")
                Button {
                    onUploadFloor()
                } label: {
                    Image(systemName: "photo")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 36, height: 36)
                        .background(palette.backgroundSecondary.opacity(0.8), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("上传底图")
                if !store.savedRulers.isEmpty {
                    Button {
                        onOpenSavedRulers()
                    } label: {
                        Image(systemName: "bookmark")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .frame(width: 36, height: 36)
                            .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.brand.opacity(0.35), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("已保存的尺子")
                }
                if imageUrl?.isEmpty == false {
                    toolButton(.image, icon: "photo.on.rectangle", title: "调整底图")
                }
            }
            Text(toolHint)
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
                .lineSpacing(2)
            if imageUrl?.isEmpty == false {
                VStack(alignment: .leading, spacing: 4) {
                    Text("底图不透明度")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                    Slider(
                        value: Binding(
                            get: { store.floorOpacity },
                            set: { store.floorOpacity = min(1, max(0.1, $0)) }
                        ),
                        in: 0.1...1,
                        step: 0.05,
                        onEditingChanged: { editing in
                            if !editing {
                                let value = store.floorOpacity
                                Task { await store.saveOpacity(value) }
                            }
                        }
                    )
                    .tint(palette.brand)
                    .disabled(store.tool != .image)
                }
            }
            Rectangle().fill(palette.line).frame(height: 1)
            HStack(spacing: 6) {
                Text("房间")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                if roomSelectMode {
                    Button("删除(\(selectedRoomIds.count))") {
                        guard !selectedRoomIds.isEmpty else { return }
                        onBatchDeleteRooms()
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(selectedRoomIds.isEmpty ? palette.textTertiary : palette.danger)
                    .disabled(selectedRoomIds.isEmpty)
                    Button("取消") {
                        selectedRoomIds = []
                        onRoomSelectModeChanged(false)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                } else {
                    Button("多选") {
                        selectedRoomIds = []
                        onRoomSelectModeChanged(true)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                }
            }
            if rooms.isEmpty {
                Text("还没有房间，点上方工具在画布绘制")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.vertical, 8)
            } else {
                VStack(spacing: 0) {
                    ForEach(rooms) { room in
                        HStack(spacing: 6) {
                            if roomSelectMode {
                                Button {
                                    if selectedRoomIds.contains(room.id) {
                                        selectedRoomIds.remove(room.id)
                                    } else {
                                        selectedRoomIds.insert(room.id)
                                    }
                                } label: {
                                    Image(systemName: selectedRoomIds.contains(room.id) ? "checkmark.square.fill" : "square")
                                        .font(.system(size: 14))
                                        .foregroundStyle(selectedRoomIds.contains(room.id) ? palette.brand : palette.textTertiary)
                                }
                                .buttonStyle(.plain)
                            }
                            Button {
                                store.selectedRoomId = room.id
                                store.selectedFurnitureId = nil
                            } label: {
                                Text(room.displayName)
                                    .font(.system(size: 13, weight: room.id == store.selectedRoomId ? .semibold : .regular))
                                    .foregroundStyle(room.id == store.selectedRoomId ? palette.brand : palette.text)
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            Button {
                                onDuplicateRoom(room)
                            } label: {
                                Image(systemName: "doc.on.doc")
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textSecondary)
                                    .frame(width: 26, height: 26)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("复制房间")
                            Button {
                                onDeleteRoom(room)
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.danger)
                                    .frame(width: 26, height: 26)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("删除房间")
                        }
                        .padding(.vertical, 5)
                        if room.id != rooms.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func toolButton(_ tool: ItemFloorTool, icon: String, title: String) -> some View {
        let active = store.tool == tool
        return Button {
            store.pendingPresetType = nil
            store.pendingLibraryFurnitureId = nil
            store.tool = active && tool != .select ? .select : tool
        } label: {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                .frame(width: 36, height: 36)
                .background(active ? palette.brand : palette.backgroundSecondary.opacity(0.8), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(active ? palette.brand : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }

    // MARK: 家具面板

    private var furnituresPanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button {
                onAddFurniture(nil)
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                    Text("添加家具")
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))

            Text("家具预设(拖入画布)")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.text)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 4), spacing: 6) {
                ForEach(ItemDict.furnitureTypes, id: \.self) { type in
                    let active = store.pendingPresetType == type
                    Button {
                        store.pendingLibraryFurnitureId = nil
                        store.tool = .select
                        store.pendingPresetType = active ? nil : type
                    } label: {
                        VStack(spacing: 3) {
                            Image(systemName: ItemDict.furnitureIcon(type))
                                .font(.system(size: 14))
                            Text(type)
                                .font(.system(size: 10, weight: .medium))
                                .lineLimit(1)
                        }
                        .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(active ? palette.brand : palette.backgroundSecondary.opacity(0.8), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(active ? palette.brand : palette.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            Text("拖拽家具到画板摆放")
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)

            Rectangle().fill(palette.line).frame(height: 1)
            Text("已摆放家具")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.text)
            if placedFurnitures.isEmpty {
                Text("还没有物品，点右上角添加吧")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.vertical, 5)
            } else {
                VStack(spacing: 0) {
                    ForEach(placedFurnitures) { f in
                        placedFurnitureRow(f)
                        if f.id != placedFurnitures.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }

            Rectangle().fill(palette.line).frame(height: 1)
            Text("仓库")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.text)
            if library.isEmpty {
                Text("仓库里还没有家具")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.vertical, 5)
            } else {
                VStack(spacing: 0) {
                    ForEach(library) { f in
                        libraryFurnitureRow(f)
                        if f.id != library.last?.id {
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    private func placedFurnitureRow(_ f: ItemFurniture) -> some View {
        let itemCount = (store.floorPlan?.safeItems ?? []).filter { $0.furnitureId == f.id }.count
        let roomLabel = rooms.first(where: { $0.id == f.roomId })?.displayName ?? store.allRooms.first(where: { $0.id == f.roomId })?.displayName ?? "当前房间"
        let active = store.selectedFurnitureId == f.id
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 5) {
                Button {
                    store.selectedFurnitureId = f.id
                    store.selectedRoomId = f.roomId
                } label: {
                    Image(systemName: ItemDict.furnitureIcon(f.type))
                        .font(.system(size: 12))
                        .foregroundStyle(active ? palette.brand : palette.textSecondary)
                        .frame(width: 24, height: 24)
                        .background(active ? palette.brand.opacity(0.12) : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 6))
                }
                .buttonStyle(.plain)
                if renamingFurnitureId == f.id {
                    TextField("输入新名称", text: $renameText)
                        .font(.system(size: 12))
                        .textFieldStyle(.plain)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 4)
                        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 6))
                        .onSubmit { commitFurnitureRename(f) }
                } else {
                    Text(f.displayName)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                }
                Spacer(minLength: 2)
                Button {
                    renamingFurnitureId = f.id
                    renameText = f.displayName
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 10))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 22, height: 22)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("重命名家具")
                Button {
                    onEditFurniture(f)
                } label: {
                    Image(systemName: "slider.horizontal.3")
                        .font(.system(size: 10))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 22, height: 22)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑家具")
                Button {
                    onDeleteFurniture(f)
                } label: {
                    Image(systemName: "arrow.uturn.backward")
                        .font(.system(size: 10))
                        .foregroundStyle(palette.danger)
                        .frame(width: 22, height: 22)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("移回仓库")
            }
            HStack(spacing: 5) {
                Button {
                    onOpenFurnItems(f.id)
                } label: {
                    HStack(spacing: 4) {
                        if let rid = f.roomId, let r = store.allRooms.first(where: { $0.id == rid }) {
                            TagChip(text: r.displayName, tint: palette.textSecondary, wash: palette.backgroundSecondary)
                        } else {
                            TagChip(text: roomLabel, tint: palette.textSecondary, wash: palette.backgroundSecondary)
                        }
                        if let note = f.note, !note.isEmpty {
                            Text(note)
                                .font(.system(size: 10))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(1)
                        }
                    }
                }
                .buttonStyle(.plain)
                Spacer(minLength: 2)
                Button {
                    onOpenFurnItems(f.id)
                } label: {
                    Text("\(itemCount) 件物品")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 5))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.vertical, 6)
    }

    private func commitFurnitureRename(_ f: ItemFurniture) {
        let next = renameText.trimmingCharacters(in: .whitespacesAndNewlines)
        renamingFurnitureId = nil
        guard !next.isEmpty, next != f.displayName else { return }
        Task { await store.renameFurniture(f.id, to: next) }
    }

    private func libraryFurnitureRow(_ f: ItemFurniture) -> some View {
        let active = store.pendingLibraryFurnitureId == f.id
        return HStack(spacing: 5) {
            Button {
                store.pendingPresetType = nil
                store.tool = .select
                store.pendingLibraryFurnitureId = active ? nil : f.id
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: ItemDict.furnitureIcon(f.type))
                        .font(.system(size: 12))
                        .foregroundStyle(active ? palette.brand : palette.textSecondary)
                        .frame(width: 24, height: 24)
                        .background(active ? palette.brand.opacity(0.12) : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 6))
                    VStack(alignment: .leading, spacing: 1) {
                        Text(f.displayName)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(active ? palette.brand : palette.text)
                            .lineLimit(1)
                        if let note = f.note, !note.isEmpty {
                            Text(note)
                                .font(.system(size: 10))
                                .foregroundStyle(palette.textTertiary)
                                .lineLimit(1)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Button {
                onEditFurniture(f)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 10))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 22, height: 22)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑家具")
            Button {
                onDeleteLibrary(f)
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 10))
                    .foregroundStyle(palette.danger)
                    .frame(width: 22, height: 22)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除家具")
        }
        .padding(.vertical, 5)
    }
}
