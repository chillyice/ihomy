import SwiftUI
import UIKit
import UniformTypeIdentifiers
import PDFKit

// MARK: - 物品定位入口(对应 Web views/item/Item.vue 与 FloorPlanPanel/Tabs/Dialogs)

struct ItemListView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var store: ItemStore?
    @State private var sessionKey = ""
    @Environment(\.scenePhase) private var scenePhase
    private let initialSearch: Bool
    private let initialMap: Bool
    private let initialItemId: Int64?

    init(initialSearch: Bool = false, initialMap: Bool = false, initialItemId: Int64? = nil) {
        self.initialSearch = initialSearch
        self.initialMap = initialMap
        self.initialItemId = initialItemId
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
                ItemPageBody(store: store, initialSearch: initialSearch && initialItemId == nil, entryId: initialItemId)
                    .id("\(sessionKey)|\(store.contentEpoch)")
            } else {
                LoadingBlock()
            }
        }
        .navigationTitle("物品定位")
        .toolbar {
            if !env.session.isReview, env.session.isLoggedIn, env.session.accountGate.phase == .ready {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { env.quickTool = .scan } label: { Label("扫一扫", systemImage: "viewfinder") }
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: scenePhase) { _,phase in
            if phase == .active { Task { await store?.recheck() } }
        }
        .task(id: key) {
            let fresh = ItemStore(env: env)
            if initialMap { fresh.listMode = false }
            store = fresh
            sessionKey = key
            await fresh.loadInitial(selected: initialItemId)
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
    var nearby: Set<Int64> = []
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
    case deleteItem(ItemRow)
    case deleteFloor(floor: Int, roomCount: Int)
    case batchDeleteRooms

    var id: String {
        switch self {
        case .deleteHouse(let h): return "house-\(h.id)"
        case .deleteRoom(let r): return "room-\(r.id)"
        case .deleteItem(let i): return "item-\(i.id)"
        case .deleteFloor(let f, _): return "floor-\(f)"
        case .batchDeleteRooms: return "batch-rooms"
        }
    }

    var title: String {
        switch self {
        case .deleteHouse(let house):
            return "确定删除「\(house.displayName)」吗？房子有房间时无法删除。"
        case .deleteRoom(let room):
            return "删除 \(room.floorValue)F「\(room.displayName)」？房间里的家具会移入家具库。"
        case .deleteItem(let item):
            return "确定删除「\(item.displayName)」吗？"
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
    @Environment(\.scenePhase) private var voiceScene
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @State private var voiceSession = 0
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    let initialSearch: Bool
    var entryId: Int64? = nil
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
    @State private var showingScene = false
    @State private var confirm: ItemConfirm?

    @State private var roomSelectMode = false
    @State private var selectedRoomIds: Set<Int64> = []

    @State private var resultsDismissed = false
    @State private var houseQuery = ""
    @State private var roomQuery = ""
    @State private var furnitureQuery = ""
    @State private var reading: ItemRow?
    @State private var openedEntry = false
    @State private var showFloorImporter = false
    @State private var imageReview: ItemFloorImage?
    @State private var addNumber = false
    @State private var newFloorNumber = ""
    @State private var showMobileTools = false
    @State private var afterTools: (() -> Void)?

    private func closeTools(then action: @escaping () -> Void) {
        afterTools = action
        showMobileTools = false
    }
    @State private var mobileToolsTab: ItemSidebarTab = .rooms

    @State private var renameFloorTarget: Int?
    @State private var renameFloorText = ""

    @State private var voice = WarmVoiceRecorder()
    @State private var voiceBusy = false
    @State private var voiceAutoTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var showResultsOverlay: Bool {
        !store.listMode && !resultsDismissed && (store.searchBusy || store.searched || store.searchError || store.aiSearching)
    }

    private var pageContent: some View {
        VStack(spacing: 0) {
            topBar
            if store.editMode && !store.listMode {
                ItemFloorActions(store: store) { furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: $0) }
            }
            if resultsDismissed && !store.listMode && !store.editMode,
               let active = store.focusedItemId, let row = store.mapMatches.first(where: { $0.id == active }) {
                ItemResultCard(store: store,row: row) {
                    if store.returnToList { store.backToList() }
                    resultsDismissed = false
                }
            }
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
        .onChange(of: store.focusedItemId, initial: true) { _, selected in
            if !openedEntry, let entryId, selected == entryId {
                resultsDismissed = true
                openedEntry = true
            }
        }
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
        .itemFeedback(store)
        .navigationBarBackButtonHidden(store.editMode || store.returnToList)
        .toolbar {
            if store.editMode || store.returnToList {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        if store.returnToList { store.backToList(); resultsDismissed = false }
                        else {
                            Task {
                                let inTool = store.tool != .select || store.hasDraft
                                if await store.discardIfNeeded() {
                                    if inTool { store.tool = .select } else { store.editMode = false }
                                }
                            }
                        }
                    } label: { Label("返回",systemImage: "chevron.left") }
                }
            }
        }
    }

    private var planDialogs: some View {
        AnyView(pageContent)
        .sheet(item: $reading) { row in
            ItemReadRecord(store: store, row: row)
        }
        .fullScreenCover(isPresented: $showingScene) {
            if let plan = store.floorPlan, store.floorReady {
                ItemSceneView(store: store, plan: plan, searching: initialSearch || store.searched || store.searchBusy || store.searchError)
                    .id("\(plan.houseId ?? 0)-\(plan.floor ?? 0)-\(plan.planVersion ?? 0)")
            } else {
                Button("返回平面图") { showingScene = false }
            }
        }
        .sheet(item: $store.inspect) { ItemPlanInspector(store: store,target: $0) }
        .sheet(item: $store.placement) { ItemPlacementPanel(store: store,draft: $0) }
        .sheet(item: $store.reshape) { ItemReshapePanel(store: store,change: $0) }
        .sheet(item: $imageReview) { ItemFloorImageReview(store: store,source: $0) }
        .sheet(isPresented: $store.sizeSheet) { ItemTemplatePanel(store: store) }
        .sheet(isPresented: $store.segmentSheet) { ItemSegmentPanel(store: store) }
        .alert("新建楼层",isPresented: $addNumber) {
            TextField("楼层号，可输入负数或 0",text: $newFloorNumber)
            Button("取消",role: .cancel) {}
            Button("新建") {
                if let n = Int(newFloorNumber) { Task { await store.addFloor(n) } }
                else { store.showToast("请输入整数楼层号",style: .warning) }
            }
        }
    }

    private var recordDialogs: some View {
        AnyView(planDialogs)
        .sheet(item: $houseTarget) { t in
            ItemHouseSheet(store: store, existing: t.existing).itemFeedback(store)
        }
        .sheet(item: $roomTarget) { t in
            ItemRoomSheet(
                store: store,
                existing: t.existing,
                initialHouseId: t.initialHouseId,
                initialFloor: t.initialFloor,
                initialGeometry: t.initialGeometry,
                initialName: t.initialName
            ).itemFeedback(store)
        }
        .sheet(item: $furnitureTarget) { t in
            ItemFurnitureSheet(store: store, existing: t.existing, initialRoomId: t.initialRoomId).itemFeedback(store)
        }
        .sheet(item: $itemTarget) { t in
            ItemFormSheet(store: store, existing: t.existing)
        }
        .sheet(item: $furnItemsTarget) { t in
            ItemFurnitureItemsSheet(store: store, furnitureId: t.furnitureId, nearby: t.nearby).itemFeedback(store)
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
                store.selectedRows = [:]
            }
        }
    }

    private var toolDialogs: some View {
        AnyView(recordDialogs)
        .sheet(isPresented: $showSavedRulers) {
            ItemSavedRulersSheet(store: store).itemFeedback(store)
        }
        .sheet(isPresented: $showMobileTools, onDismiss: {
            let action = afterTools
            afterTools = nil
            if store.editMode && store.floorReady { action?() }
        }) {
            mobileToolsSheet.itemFeedback(store)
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
    }

    var body: some View {
        AnyView(toolDialogs)
        .onChange(of: store.keyword) { _, _ in resultsDismissed = false }
        .onChange(of: store.tool) { _,_ in if mobile { showMobileTools = false } }
        .onChange(of: store.pendingPresetType) { _,v in if v != nil { showMobileTools = false } }
        .onChange(of: store.pendingLibraryFurnitureId) { _,v in if v != nil { showMobileTools = false } }
        .onChange(of: store.template) { _,v in if v != nil { showMobileTools = false } }
        .onChange(of: store.locationGroup) { _,_ in
            store.resultAnchor = nil
            if !store.filteredHits.contains(where: { $0.id == store.focusedItemId }) { store.focusedItemId = nil }
        }
        .onChange(of: store.activeFilter) { _,_ in
            if !store.filteredHits.contains(where: { $0.id == store.focusedItemId }) { store.focusedItemId = nil }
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
        .onChange(of: env.layout.isMobileLayout) { _,isMobile in
            if !isMobile { showMobileTools = false }
        }
        .onChange(of: voiceScene) { _,phase in if phase == .background { stopListening() } }
        .onDisappear {
            store.answer(false)
            stopListening()
        }
    }

    // MARK: - 顶栏

    private var topBar: some View {
        let showSearch = !store.listMode && !store.editMode
        let separateSearch = mobile && verticalSizeClass != .compact
        return VStack(spacing: 6) {
            HStack(spacing: mobile ? 6 : 10) {
                if store.listMode {
                    Text("管理房屋与物品").font(.headline).foregroundStyle(palette.text)
                    Spacer(minLength: 4)
                } else {
                    houseMenu
                    if showSearch && !separateSearch {
                        searchField
                        voiceButton
                    } else {
                        Spacer(minLength: 4)
                    }
                }
                Button {
                    Task { if await store.discardIfNeeded() { await store.refreshAll() } }
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("刷新")

                Button {
                    Task {
                        if await store.discardIfNeeded() {
                            if store.returnToList { store.backToList() } else { store.listMode.toggle() }
                            resultsDismissed = false
                            if store.listMode { store.editMode = false; store.tab = .items }
                        }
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
                    .frame(minWidth: 44, minHeight: 44)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(store.listMode ? "完成" : "列表")

                if !mobile && !store.listMode && !store.houses.isEmpty {
                    floorEditingButton.fixedSize()
                }
            }
            if showSearch && separateSearch {
                HStack(spacing: 6) {
                    searchField
                    voiceButton
                }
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
        IhomyMenu("选择房子") {
            if store.houses.isEmpty {
                Text("请选择房子")
            } else {
                ForEach(store.houses) { h in
                    IhomyMenuButton {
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
            .frame(width: mobile ? 118 : 180, height: 44, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
        }
        .disabled(store.houses.isEmpty || store.writing || store.refreshing || store.checking)
    }

    private var searchField: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
            TextField("搜物品名、别名或位置", text: Binding(get: { store.keyword }, set: store.updateKeyword))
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
                    Task { await store.search(activate: !initialSearch) }
                }
            if !store.keyword.isEmpty {
                Button {
                    store.clearSearch()
                    resultsDismissed = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 14))
                        .frame(width: 44, height: 44)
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
        .frame(height: 44)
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
            .frame(width: 34, height: 44)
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

    private func stopListening() {
        voiceSession += 1
        if voiceBusy { store.answer(false) }
        voiceAutoTask?.cancel()
        voiceAutoTask = nil
        _ = voice.stop()
        voiceBusy = false
    }

    private func toggleVoiceSearch() {
        guard store.isLoggedIn, !voiceBusy else { return }
        if voice.recording {
            voiceAutoTask?.cancel()
            voiceAutoTask = nil
            finishVoiceSearch()
            return
        }
        let session = voiceSession
        voiceBusy = true
        Task {
            defer { if session == voiceSession { voiceBusy = false } }
            do {
                try await voice.start()
                guard session == voiceSession, voiceScene != .background else { _ = voice.stop(); return }
                voiceAutoTask?.cancel()
                voiceAutoTask = Task {
                    try? await Task.sleep(nanoseconds: 10_000_000_000)
                    guard !Task.isCancelled else { return }
                    if voice.recording { finishVoiceSearch() }
                }
            } catch {
                if session == voiceSession { store.showToast("无法使用麦克风，请在系统设置中检查权限。也可以直接输入文字。", style: .warning) }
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
        let session = voiceSession, previous = store.keyword
        Task {
            defer { if session == voiceSession { voiceBusy = false } }
            guard let text = await store.transcribe(data: data), session == voiceSession,
                  store.keyword == previous else { return }
            let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else {
                store.showToast("没听清，请再说一次", style: .warning)
                return
            }
            if ItemRegistration.shouldRegister(trimmed) {
                aiTarget = ItemAiTarget(initialText: trimmed)
            } else {
                store.keyword = trimmed
                resultsDismissed = false
                await store.search(activate: !initialSearch)
            }
        }
    }

    // MARK: - 搜索结果浮层

    private var searchResultsOverlay: some View {
        ItemFinderResults(
            store: store, initialSearch: initialSearch,
            close: {
                if store.searchBusy { store.stopSearch() }
                resultsDismissed = true
            },
            open: { row in
                searchFocused = false
                if row.canLocate {
                    Task {
                        await store.locateItem(row)
                        resultsDismissed = store.focusedItemId == row.id
                    }
                } else {
                    reading = row
                }
            },
            register: { aiTarget = ItemAiTarget(initialText: "") }
        )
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
                        onAdjustFurniture: { f in store.editFurnitureOnMap(f) },
                        onDeleteFurniture: { f in
                            Task { await store.unplaceFurniture(f) }
                        },
                        onDeleteLibrary: { f in
                            Task { await store.deleteFurniture(f) }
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
                        onOpenScene: { showingScene = true },
                        onCreateRoomGeometry: { pts in
                            roomTarget = ItemRoomSheetTarget(
                                existing: store.allRooms.first { $0.id == store.drawTarget },
                                initialHouseId: store.currentHouseId,
                                initialFloor: store.currentFloor,
                                initialGeometry: pts,
                                initialName: ""
                            )
                        },
                        onEditFurnitureItems: { id, nearby in
                            furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: id, nearby: nearby)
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
                          let f = store.allFurnitures.first(where: { $0.id == libId }) {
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
                store.clearDraft()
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
        return Button(action: beginFloorEditing) {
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

    private func beginFloorEditing() {
        guard store.floorReady else { return }
        guard store.canWritePlan else { store.showToast("请先升级服务，当前户型只能查看",style: .warning); return }
        resultsDismissed = true
        store.listMode = false
        store.editMode = true
        if mobile { showMobileTools = true }
    }

    // Web 将编辑和完成都作为主操作。手机和平板共用样式、加载保护和切换行为。
    private var floorEditingButton: some View {
        let enabled = store.editMode || store.floorReady
        return Button {
            if store.editMode {
                Task { if await store.discardIfNeeded() { store.editMode = false; store.tool = .select } }
            } else {
                beginFloorEditing()
            }
        } label: {
            HStack(spacing: 4) {
                Image(systemName: store.editMode ? "checkmark" : "pencil")
                Text(store.editMode ? "完成" : "编辑")
            }
            .frame(minHeight: 32)
        }
        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.5)
        .accessibilityIdentifier(store.editMode ? "item.floor.done" : "item.floor.edit")
    }

    private var mobileEditButton: some View {
        HStack(spacing: 8) {
            if store.editMode {
                Button {
                    showMobileTools = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "slider.horizontal.3")
                        Text("工具")
                    }
                    .foregroundStyle(palette.text)
                    .frame(minHeight: 32)
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            }
            floorEditingButton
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
                        newFloorNumber = String((store.floors.max() ?? 1)+1)
                        addNumber = true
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
                        closeTools { furnitureTarget = ItemFurnitureSheetTarget(existing: nil, initialRoomId: roomId) }
                    },
                    onEditFurniture: { f in
                        closeTools { furnitureTarget = ItemFurnitureSheetTarget(existing: f, initialRoomId: f.roomId) }
                    },
                    onAdjustFurniture: { f in closeTools { store.editFurnitureOnMap(f) } },
                    onDeleteFurniture: { f in
                        Task { await store.unplaceFurniture(f) }
                    },
                    onDeleteLibrary: { f in
                        Task { await store.deleteFurniture(f) }
                    },
                    onOpenFurnItems: { id in
                        closeTools { furnItemsTarget = ItemFurnitureItemsTarget(furnitureId: id) }
                    },
                    onDuplicateRoom: { room in
                        closeTools { duplicateRoom(room) }
                    },
                    onDeleteRoom: { room in
                        closeTools { confirm = .deleteRoom(room) }
                    },
                    onUploadFloor: {
                        closeTools { showFloorImporter = true }
                    },
                    onOpenSavedRulers: {
                        closeTools { showSavedRulers = true }
                    },
                    onRoomSelectModeChanged: { on in
                        roomSelectMode = on
                        if !on { selectedRoomIds = [] }
                    },
                    roomSelectMode: roomSelectMode,
                    selectedRoomIds: $selectedRoomIds,
                    onBatchDeleteRooms: {
                        closeTools { confirm = .batchDeleteRooms }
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
        let path = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
        guard !path.isEmpty else { store.showToast("请先补画房间",style: .warning); return }
        Task { if await store.discardIfNeeded() { store.copyOutline(path) } }
    }

    private func handleFloorImport(_ url: URL) {
        let key = store.viewKey
        Task {
            do {
                let source = try await Task.detached(priority: .userInitiated) { try ItemFloorImage.read(url,key: key) }.value
                if key == store.viewKey { imageReview = source }
            } catch { store.handleItemError(error) }
        }
    }

    // MARK: - 列表模式

    private var listContent: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let error = store.housesError {
                ErrorBanner(message: error) { Task { await store.loadInitial() } }
            } else {
                tabBar
                if store.tab == .items && store.selectMode { selectionActions }
                ScrollView {
                    switch store.tab {
                    case .houses: housesTab
                    case .rooms: roomsTab
                    case .furnitures: furnituresTab
                    case .items: itemsTab
                    }
                }
                .scrollDismissesKeyboard(.interactively)
                .scrollPosition(id: $store.listAnchor, anchor: .top)
                .refreshable { await store.refreshAll() }
            }
        }
        .padding(.horizontal, mobile ? 10 : 24)
        .padding(.top, 4)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func directorySearch(_ prompt: String, _ query: Binding<String>) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(palette.textTertiary)
            TextField(prompt, text: query).font(.subheadline)
            if !query.wrappedValue.isEmpty {
                Button { query.wrappedValue = "" } label: {
                    Image(systemName: "xmark.circle.fill").frame(width: 44, height: 44)
                }.buttonStyle(.plain).accessibilityLabel("清空筛选")
            }
        }
        .padding(.leading, 12).frame(minHeight: 44)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
    }

    private var tabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: mobile ? 14 : 22) {
                ForEach(ItemListTab.allCases) { t in
                    Button {
                        guard store.tab != t else { return }
                        store.tab = t
                        store.selectMode = false
                        store.selectedIds = []
                store.selectedRows = [:]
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
                        .frame(minWidth: 44, minHeight: 44)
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
            Text("操作").frame(width: 146, alignment: .trailing)
        }
        .font(.system(size: 11, weight: .medium))
        .foregroundStyle(palette.textTertiary)
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(palette.backgroundSecondary.opacity(0.55))
    }

    private var housesTab: some View {
        let query = houseQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let homes = store.houses.filter {
            query.isEmpty || store.houseLabel($0).localizedCaseInsensitiveContains(query)
                || ($0.address ?? "").localizedCaseInsensitiveContains(query)
        }
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                directorySearch("搜房屋、地址、共享家庭", $houseQuery)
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
            } else if homes.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(icon: "house", title: query.isEmpty ? "还没有房子，点右上角添加吧" : "没有匹配的房子")
                }
            } else if mobile {
                LazyVStack(spacing: 8) {
                    ForEach(homes) { h in
                        houseMobileCard(h)
                    }
                }
            } else {
                VStack(spacing: 0) {
                    tableHeader
                    ForEach(homes) { h in
                        houseRow(h)
                        if h.id != homes.last?.id {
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
        HStack(spacing: compact ? 4 : 6) {
            if store.isOwner && !h.isShared {
                Button {
                    houseShareTarget = ItemHouseShareTarget(house: h)
                } label: {
                    Image(systemName: "person.2")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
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
                    .frame(width: 44, height: 44)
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
                        .frame(width: 44, height: 44)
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
                .frame(width: 146, alignment: .trailing)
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
        let query = roomQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let rooms = store.allRooms.filter { r in
            (store.roomHouseFilter == nil || r.houseId == store.roomHouseFilter)
                && (query.isEmpty || store.destinationLabel(r).localizedCaseInsensitiveContains(query)
                    || (r.note ?? "").localizedCaseInsensitiveContains(query))
        }
        return VStack(alignment: .leading, spacing: 10) {
            directorySearch("搜房间、楼层或备注", $roomQuery)
            HStack(spacing: 8) {
                IhomyMenu("房子筛选") {
                    IhomyMenuButton {
                        store.roomHouseFilter = nil
                    } label: {
                        if store.roomHouseFilter == nil { Label("全部房子", systemImage: "checkmark") } else { Text("全部房子") }
                    }
                    ForEach(store.houses) { h in
                        IhomyMenuButton {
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
                    .frame(width: mobile ? 150 : 200, height: 44, alignment: .leading)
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
                    EmptyStateView(icon: "rectangle.split.2x1", title: query.isEmpty && store.roomHouseFilter == nil ? "还没有房间，点右上角添加吧" : "没有符合筛选的房间")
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

                                    Spacer()
                                    roomActions(r)
                                }
                                Text("\(houseName(r.houseId)) › \(r.floorValue)F" + (r.note?.isEmpty == false ? " · \(r.note ?? "")" : ""))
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
                        Text("操作").frame(width: 96, alignment: .trailing)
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
                                .frame(width: 96, alignment: .trailing)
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
                    .frame(width: 44, height: 44)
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
                    .frame(width: 44, height: 44)
                    .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除房间")
        }
    }

    private var furnituresTab: some View {
        let query = furnitureQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let names = Dictionary(store.allRooms.map { ($0.id, store.destinationLabel($0)) }, uniquingKeysWith: { first, _ in first })
        let list = store.allFurnitures.filter { f in
            (store.roomFilter == nil || f.roomId == store.roomFilter)
                && (query.isEmpty || [f.displayName, roomName(f.roomId, names), f.type ?? "", f.note ?? ""]
                    .contains { $0.localizedCaseInsensitiveContains(query) })
        }
        return VStack(alignment: .leading, spacing: 10) {
            directorySearch("搜家具、房间、类型或备注", $furnitureQuery)
            HStack(spacing: 8) {
                IhomyMenu("房间筛选") {
                    IhomyMenuButton {
                        store.roomFilter = nil
                    } label: {
                        if store.roomFilter == nil { Label("全部房间", systemImage: "checkmark") } else { Text("全部房间") }
                    }
                    ForEach(store.allRooms) { r in
                        IhomyMenuButton {
                            store.roomFilter = r.id
                        } label: {
                            if store.roomFilter == r.id { Label(store.destinationLabel(r), systemImage: "checkmark") } else { Text(store.destinationLabel(r)) }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Text(store.roomFilter.flatMap { names[$0] } ?? "全部房间")
                            .font(.system(size: 13))
                            .lineLimit(1)
                        Image(systemName: "chevron.down").font(.system(size: 10))
                    }
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .frame(width: mobile ? 150 : 200, height: 44, alignment: .leading)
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
                    EmptyStateView(icon: "cabinet", title: query.isEmpty && store.roomFilter == nil ? "还没有家具，点右上角添加吧" : "没有符合筛选的家具")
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
                                    Text("\(roomName(f.roomId, names)) · \(f.type ?? "-")")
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
                        Text("操作").frame(width: 96, alignment: .trailing)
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
                            Text(roomName(f.roomId, names))
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: 180, alignment: .leading)
                                .fixedSize(horizontal: false, vertical: true)
                            Text(f.type?.isEmpty == false ? f.type! : "-")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 90, alignment: .leading)
                            furnitureActions(f)
                                .frame(width: 96, alignment: .trailing)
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

    private func roomName(_ id: Int64?, _ names: [Int64: String]) -> String {
        guard let id else { return "家具库" }
        return names[id] ?? "房间待核对"
    }

    private func furnitureActions(_ f: ItemFurniture) -> some View {
        HStack(spacing: 6) {
            Button {
                furnitureTarget = ItemFurnitureSheetTarget(existing: f, initialRoomId: f.roomId)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 44, height: 44)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑家具")
            Button {
                Task { await store.deleteFurniture(f) }
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .frame(width: 44, height: 44)
                    .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除家具")
        }
    }

    private var itemsTab: some View {
        let directory = store.itemDirectory
        return VStack(alignment: .leading, spacing: 10) {
            itemsToolbar(allowPicking: directory.rows.contains { store.canModify($0) })
            if store.searched && !store.searchResults.isEmpty { ItemResultFilter(store: store) }
            if store.searchBusy || (store.itemsLoading && store.items.isEmpty) {
                HStack {
                    ProgressView().tint(palette.brand)
                    Text(store.aiSearching ? "正在尝试语义查找…" : "正在查找…")
                    if store.aiSearching {
                        Button("停止") { store.stopSearch() }.frame(minHeight: 44)
                    }
                }
            } else if store.searchError {
                ErrorBanner(message: "暂时无法查找，请重试。") { Task { await store.search(activate: false) } }
            } else if directory.rows.isEmpty {
                CardBox(padding: 0) {
                    EmptyStateView(
                        icon: "shippingbox",
                        title: store.searched || store.tidyFilter != .all ? "没有符合筛选的物品" : "还没有物品，点「添加物品」开始记录"
                    )
                }
            } else {
                LazyVStack(spacing: 8) {
                    ForEach(directory.rows) { row in
                        itemCard(row, reasons: directory.reasons[row.id] ?? [])
                    }
                }
                .scrollTargetLayout()
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var selectionActions: some View {
        let hidden = store.itemDirectory.hidden
        return HStack(spacing: 8) {
            Text("已选 \(store.selectedIds.count) 件" + (hidden > 0 ? " · 隐藏 \(hidden)" : ""))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.brand)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button { store.toggleSelectMode() } label: { Text("退出多选").frame(minHeight: 44) }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            Button {
                batchTarget = ItemBatchTarget(ids: Array(store.selectedIds))
            } label: {
                Text("批量改放").frame(minHeight: 44)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(store.selectedIds.isEmpty)
            .opacity(store.selectedIds.isEmpty ? 0.5 : 1)
        }
    }

    private func searchItemsInList() {
        resultsDismissed = false
        store.listAnchor = nil
        Task { await store.search(activate: false) }
    }

    private func itemsToolbar(allowPicking: Bool) -> some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                HStack(spacing: 5) {
                    Image(systemName: "magnifyingglass").foregroundStyle(palette.textTertiary)
                    TextField("搜名称、别名或位置", text: Binding(get: { store.keyword }, set: store.updateKeyword))
                        .font(.subheadline).foregroundStyle(palette.text)
                        .submitLabel(.search)
                        .onSubmit { searchItemsInList() }
                    if !store.keyword.isEmpty {
                        Button { store.clearSearch() } label: {
                            Image(systemName: "xmark.circle.fill").frame(width: 44, height: 44)
                        }.buttonStyle(.plain).accessibilityLabel("清空搜索")
                    }
                }
                .padding(.leading, 10)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                Button(action: searchItemsInList) { Text("搜索").frame(minHeight: 44) }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            HStack {
                IhomyMenu("按位置筛选") {
                    ForEach(ItemTidyFilter.allCases, id: \.self) { option in
                        IhomyMenuButton { store.tidyFilter = option } label: {
                            if store.tidyFilter == option { Label(option.rawValue, systemImage: "checkmark") }
                            else { Text(option.rawValue) }
                        }
                    }
                } label: {
                    Label(store.tidyFilter.rawValue, systemImage: "line.3.horizontal.decrease.circle")
                        .frame(minHeight: 44)
                }
                Spacer()
                if !store.selectMode {
                    Button { store.toggleSelectMode() } label: { Text("多选").frame(minHeight: 44) }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(!allowPicking)
                }
            }
            if !store.selectMode {
                HStack(spacing: 8) {
                    Spacer()
                    Button { aiTarget = ItemAiTarget(initialText: "") } label: {
                        Text("AI 登记").frame(minHeight: 44)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    Button { itemTarget = ItemFormTarget(existing: nil) } label: {
                        Label("添加物品", systemImage: "plus").frame(minHeight: 44)
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                }
            }
        }
        .onChange(of: store.tidyFilter) { _, _ in store.listAnchor = nil }
    }

    private func viewRecord(_ row: ItemRow) {
        guard row.canLocate else { reading = row; return }
        Task {
            await store.locateItem(row)
            resultsDismissed = store.focusedItemId == row.id
        }
    }

    private func itemCard(_ row: ItemRow, reasons: [ItemTidyFilter]) -> some View {
        let writable = store.canModify(row)
        let picked = store.selectedIds.contains(row.id)
        let selecting = store.selectMode && writable
        let radius: CGFloat = palette.isWarm ? 14 : 18
        return VStack(alignment: .leading, spacing: 8) {
            Button {
                if selecting { store.togglePick(row.id) } else { viewRecord(row) }
            } label: {
                HStack(alignment: .top, spacing: 10) {
                    if selecting {
                        Image(systemName: picked ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 20))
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
                            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10))
                    }
                    VStack(alignment: .leading, spacing: 5) {
                        Text(row.displayName).font(.headline).foregroundStyle(palette.text)
                        if let pos = row.position, !pos.isEmpty {
                            Text(pos).font(.subheadline.weight(.medium)).foregroundStyle(palette.text)
                        }
                        Text(row.precision + " · " + row.locationText).font(.footnote).foregroundStyle(palette.textSecondary)
                        let quantity = (row.quantity ?? 0) > 0 ? " · " + row.quantityText : ""
                        Text(row.typeLabel + quantity).font(.footnote).foregroundStyle(palette.textSecondary)
                        if let expiry = row.expiryText, !expiry.isEmpty {
                            Text(expiry).font(.footnote).foregroundStyle(palette.warning)
                        }
                        if !reasons.isEmpty {
                            Label(reasons.map(\.rawValue).joined(separator: " · "), systemImage: "exclamationmark.triangle")
                                .font(.footnote).foregroundStyle(palette.warning)
                        }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .multilineTextAlignment(.leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(selecting ? (picked ? "已选中" : "未选中") : row.precision)
            HStack(spacing: 6) {
                Button(row.canLocate ? "在图中查看" : "查看记录") { viewRecord(row) }
                    .font(.subheadline).tint(palette.brand).frame(minHeight: 44)
                Spacer(minLength: 4)
                if !writable {
                    TagChip(text: "只读")
                } else if !store.selectMode {
                    Button { itemTarget = ItemFormTarget(existing: row) } label: {
                        Image(systemName: "pencil").frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain).foregroundStyle(palette.textSecondary)
                    .accessibilityLabel("编辑物品")
                    Button { confirm = .deleteItem(row) } label: {
                        Image(systemName: "trash").frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain).foregroundStyle(palette.danger)
                    .accessibilityLabel("删除物品")
                }
            }
        }
        .padding(.horizontal, 12).padding(.top, 14).padding(.bottom, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .strokeBorder(picked && selecting ? palette.brand : palette.border, lineWidth: picked && selecting ? 2 : 1)
        )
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
        case .deleteItem(let row):
            Task { await store.deleteItem(id: row.id) }
        case .deleteFloor(let floor, _):
            Task { await store.deleteFloor(floor) }
        case .batchDeleteRooms:
            let ids = Array(selectedRoomIds)
            Task {
                if await store.level("DELETE_ROOMS",ids: ids) {
                    selectedRoomIds = []
                    roomSelectMode = false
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
    var onAdjustFurniture: (ItemFurniture) -> Void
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
                    onAdjustFurniture: onAdjustFurniture,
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
    var onAdjustFurniture: (ItemFurniture) -> Void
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

    @State private var furnitureQuery = ""

    private var palette: ThemePalette { env.theme.palette }
    private var rooms: [ItemRoom] { store.floorPlan?.safeRooms ?? [] }
    private var floorFurniture: [ItemFurniture] { store.floorPlan?.safeFurnitures ?? [] }
    private func furnitureRoom(_ f: ItemFurniture) -> ItemRoom? {
        rooms.first { $0.id == f.roomId }
    }

    private func matchesFurniture(_ f: ItemFurniture) -> Bool {
        let q = furnitureQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return true }
        return [f.displayName, f.type ?? "", furnitureRoom(f)?.displayName ?? "", f.note ?? "", "#\(f.id)"]
            .contains { $0.localizedCaseInsensitiveContains(q) }
    }

    private func isOutside(_ f: ItemFurniture) -> Bool {
        guard let box = f.box, let room = furnitureRoom(f) else { return false }
        let path = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
        return path.count < 3 || !ItemGeometry.fits(box, path)
    }

    private var toolHint: String {
        switch store.tool {
        case .drawRect, .drawPoly:
            return "拖动或点两个对角画矩形。逐点描绘时，点首点或按闭合完成。"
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
            return "点房间选中轮廓，再点墙边或拐角调整。拖动房间，家具一起移动。"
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
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(minimum: 44), spacing: 6), count: 4), spacing: 6) {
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
                        .frame(width: 44, height: 44)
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
                            .frame(width: 44, height: 44)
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
                    HStack {
                        Button(store.imageVisible ? "隐藏" : "显示") {
                            Task { await store.level("PATCH",patch: ItemFields(["imageVisible":!store.imageVisible])) }
                        }
                        Spacer()
                        Button("重置") { Task { await store.saveImageTransform(ItemImgTransform()) } }
                        Spacer()
                        Button("移除",role: .destructive) { Task { await store.removeImage() } }
                    }.frame(minHeight: 44)
                }
            }
            Rectangle().fill(palette.line).frame(height: 1)
            HStack(spacing: 6) {
                Text("房间")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                if roomSelectMode {
                    if store.floors.count > 1 {
                        IhomyMenu("移层") {
                            ForEach(store.floors.filter { $0 != store.currentFloor },id: \.self) { floor in
                                IhomyMenuButton("\(floor)F") {
                                    Task {
                                        if await store.level("MOVE_ROOMS",ids: Array(selectedRoomIds),target: floor,next: floor) {
                                            selectedRoomIds = []
                                            onRoomSelectModeChanged(false)
                                        }
                                    }
                                }
                            }
                        }.disabled(selectedRoomIds.isEmpty)
                    }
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
                                if ItemGeometry.parse(room.geometry).isEmpty {
                                    Task {
                                        if await store.discardIfNeeded() {
                                            store.drawTarget = room.id
                                            store.tool = .drawRect
                                        }
                                    }
                                }
                            } label: {
                                Text(ItemGeometry.parse(room.geometry).isEmpty ? "补画 · " + room.displayName : room.displayName)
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
            Task {
                guard await store.discardIfNeeded() else { return }
                store.tool = active && tool != .select ? .select : tool
            }
        } label: {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                .frame(width: 44, height: 44)
                .background(active ? palette.brand : palette.backgroundSecondary.opacity(0.8), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(active ? palette.brand : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }

    // MARK: 家具面板

    private var furnituresPanel: some View {
        let local = floorFurniture.filter(matchesFurniture)
        let placed = local.filter(\.hasGeometry)
        let outside = Set(placed.filter(isOutside).map(\.id))
        let library = store.libraryFurnitures.filter(matchesFurniture)
        return VStack(alignment: .leading, spacing: 12) {
            Button { onAddFurniture(nil) } label: {
                Label("添加家具",systemImage: "plus").frame(maxWidth: .infinity)
            }.buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            TextField("按名称、房间或类型查找",text: $furnitureQuery)
                .textFieldStyle(.roundedBorder)
            if furnitureQuery.isEmpty {
                Text("选择样式，再点按房间放置。示例尺寸可修改。")
                    .font(.footnote).foregroundStyle(palette.textSecondary)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 94),spacing: 8)],spacing: 8) {
                    ForEach(ItemDict.furnitureTypes.filter { $0 != "书架" },id: \.self) { preset($0) }
                }
            }
            if local.isEmpty && library.isEmpty && !furnitureQuery.isEmpty {
                Text("没有匹配的家具").font(.subheadline)
                Button("清除筛选") { furnitureQuery = "" }
            } else {
                furnitureSection("需要调整", placed.filter { outside.contains($0.id) }, warning: true)
                furnitureSection("已摆放", placed.filter { !outside.contains($0.id) })
                furnitureSection("本层未摆放", local.filter { !$0.hasGeometry })
                furnitureSection("家具库", library)
                if local.isEmpty && library.isEmpty {
                    Text("本层和家具库还没有家具，可以先选一个样式。").font(.footnote)
                }
            }
        }
    }

    private func preset(_ type: String) -> some View {
        let active = store.pendingPresetType == type
        let size = ItemDict.presetSize(type)
        let example = ItemGeometry.measure(size.width/100) + " × " + ItemGeometry.measure(size.height/100) + " m"
        return Button {
            Task {
                if active { store.clearDraft(); return }
                guard await store.discardIfNeeded() else { return }
                store.tool = .select
                store.pendingPresetType = type
            }
        } label: {
            VStack(spacing: 4) {
                Label(type == "其他" ? "自定义" : type, systemImage: ItemDict.furnitureIcon(type))
                    .font(.footnote.weight(.semibold))
                Text(example).font(.caption.monospacedDigit()).minimumScaleFactor(0.82)
            }
            .foregroundStyle(active ? palette.brandText : palette.text)
            .frame(maxWidth: .infinity, minHeight: 54)
            .padding(.vertical, 4)
            .background(active ? palette.brand : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 9))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(active ? palette.brand : palette.border))
        }.buttonStyle(.plain)
    }

    @ViewBuilder private func furnitureSection(_ title: String, _ rows: [ItemFurniture], warning: Bool = false) -> some View {
        if !rows.isEmpty {
            Text("\(title) · \(rows.count)").font(.subheadline.weight(.semibold))
                .foregroundStyle(warning ? palette.danger : palette.text)
            LazyVStack(spacing: 0) {
                ForEach(rows) { f in
                    furnitureRow(f, warning: warning)
                    Divider()
                }
            }
        }
    }

    private func furnitureRow(_ f: ItemFurniture, warning: Bool) -> some View {
        let locked = store.lockedFurniture.contains(f.id)
        let active = store.selectedFurnitureId == f.id || store.pendingLibraryFurnitureId == f.id
        let parent = furnitureRoom(f)?.displayName ?? "家具库"
        let status = locked ? " · 已锁定" : (warning ? " · 超出房间" : "")
        return HStack(spacing: 4) {
            Button { onOpenFurnItems(f.id) } label: {
                VStack(alignment: .leading,spacing: 3) {
                    Label(f.displayName,systemImage: locked ? "lock" : ItemDict.furnitureIcon(f.type))
                        .font(.subheadline.weight(.medium)).lineLimit(2)
                    Text(parent + status + (f.hasGeometry ? "" : " · #\(f.id)")).font(.caption)
                        .foregroundStyle(warning ? palette.danger : palette.textSecondary)
                    if let note = f.note, !note.isEmpty {
                        Text(note).font(.caption).lineLimit(2).foregroundStyle(palette.textSecondary)
                    }
                }.frame(maxWidth: .infinity,minHeight: 44,alignment: .leading)
            }
            .buttonStyle(.plain).foregroundStyle(active ? palette.brand : palette.text)
            .accessibilityHint("查看柜内物品")
            Button(locked ? "解锁" : (f.hasGeometry ? "调整" : "摆放")) {
                if locked { store.toggleFurnitureLock(f.id) }
                else { selectFurniture(f) }
            }.font(.subheadline).frame(minWidth: 44,minHeight: 44)
            IhomyMenu("家具操作") {
                IhomyMenuButton("柜内物品") { onOpenFurnItems(f.id) }
                if f.hasGeometry {
                    IhomyMenuButton(locked ? "解锁" : "临时锁定") { store.toggleFurnitureLock(f.id) }
                    IhomyMenuButton("调整位置和尺寸") { selectFurniture(f) }.disabled(locked)
                }
                IhomyMenuButton("编辑资料") { onEditFurniture(f) }.disabled(locked)
                if f.roomId != nil {
                    IhomyMenuButton("移回家具库") { onDeleteFurniture(f) }.disabled(locked)
                }
                IhomyMenuButton("删除家具", role: .destructive) { onDeleteLibrary(f) }.disabled(locked)
            } label: {
                Image(systemName: "ellipsis.circle").frame(width: 44,height: 44)
            }.accessibilityLabel("管理\(f.displayName)")
        }.padding(.vertical, 5)
    }

    private func selectFurniture(_ f: ItemFurniture) {
        Task {
            if store.pendingLibraryFurnitureId == f.id { store.clearDraft(); return }
            guard await store.discardIfNeeded() else { return }
            store.selectedFurnitureId = f.id
            store.selectedRoomId = nil
            store.tool = .select
            if f.hasGeometry { onAdjustFurniture(f) }
            else { store.pendingLibraryFurnitureId = f.id }
        }
    }
}
