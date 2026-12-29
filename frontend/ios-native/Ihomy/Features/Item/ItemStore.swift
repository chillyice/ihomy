import Foundation
import SwiftUI
import Observation
import UIKit

enum ItemListTab: String, CaseIterable, Identifiable {
    case houses, rooms, furnitures, items
    var id: String { rawValue }
    var title: String {
        switch self {
        case .houses: return "房子"
        case .rooms: return "房间"
        case .furnitures: return "家具"
        case .items: return "物品"
        }
    }
}

enum ItemFloorTool: String, CaseIterable, Identifiable {
    case select, drawRect, drawPoly, cut, glue, calibrate, ruler, image
    var id: String { rawValue }
}

enum ItemSidebarTab: String, CaseIterable, Identifiable {
    case rooms, furnitures
    var id: String { rawValue }
    var title: String { self == .rooms ? "房间" : "家具" }
}

struct ItemAudienceState {
    var canShare: Bool = true
    var families: [ItemShareFamily] = []
    var selected: Set<Int64> = []
    var loaded: Bool = false
}

struct ItemHouseShareState {
    var candidates: [ItemFamilyBrief] = []
    var original: [ItemHouseShare] = []
    var version: Int64?
    var checked: Set<Int64> = []
    var loaded: Bool = false
    var errorText: String?
}

struct ItemSavedRuler: Identifiable {
    let id: String
    let houseId: Int64
    let houseName: String
    let floor: Int
    let meters: String
    let ruler: ItemRuler
}

/// 物品定位与户型图状态中心:对齐 Web `FloorPlanPanel.vue` + 列表 Tab 的全部数据与动作。
@MainActor
@Observable
final class ItemStore {
    let env: AppEnvironment

    // 数据
    var houses: [ItemHouse] = []
    var allRooms: [ItemRoom] = []
    var allFurnitures: [ItemFurniture] = []
    var items: [ItemRow] = []
    var floorPlan: ItemFloorPlanResponse?
    var currentHouseId: Int64?
    var currentFloor: Int = 1

    private struct FloorKey: Equatable {
        let session: Int
        let house: Int64
        let floor: Int
    }

    private var floorKey: FloorKey? {
        currentHouseId.map { FloorKey(session: env.session.sessionGeneration, house: $0, floor: currentFloor) }
    }
    private var displayedFloor: FloorKey?
    @ObservationIgnored private var floorRevision = 0
    var floorReady: Bool { floorPlan != nil && displayedFloor != nil && displayedFloor == floorKey }

    // 加载/错误
    var loading = false
    var housesError: String?
    var floorLoading = false
    var floorError: String?
    var itemsLoading = false

    // 列表模式
    var listMode = false
    var tab: ItemListTab = .houses
    var keyword = ""
    var roomFilter: Int64?
    var roomHouseFilter: Int64?
    var tidyFilter: ItemTidyFilter = .all
    var listAnchor: Int64?
    var selectMode = false
    var selectedIds: Set<Int64> = []

    // 户型图画布编辑
    var lockedFurniture: Set<Int64> = []
    var pendingFurniture: ItemPlacementSeed?
    var editMode = false {
        didSet { if !editMode { lockedFurniture.removeAll() } }
    }
    var tool: ItemFloorTool = .select
    var sidebarTab: ItemSidebarTab = .rooms
    var selectedRoomId: Int64?
    var selectedFurnitureId: Int64?
    var selectedFloorItemId: Int64?
    var focusedItemId: Int64?
    var focusToken = 0
    var fitToken = 0
    var layers: ItemPlanLayers {
        didSet { layers.save(key: layerKey) }
    }
    private let layerKey: String
    var floorImage: UIImage?
    var pendingPresetType: String?
    var pendingLibraryFurnitureId: Int64?
    var polyFinishToken = 0

    // 楼层配置快照
    var floorOpacity: Double = 1
    var floorImg = ItemImgTransform()
    var floorScale: Double = 100
    var currentRulers: [ItemRuler] = []

    // 搜索
    var searched = false
    var searchBusy = false
    var searchError = false
    var aiSearching = false
    var searchSource = ""
    var searchResults: [ItemRow] = []
    private var searchSeq = 0
    var floorTouched = false

    // 轻提示
    var toastText: String?
    var toastStyle: MobileToastStyle = .normal
    @ObservationIgnored private var toastTask: Task<Void, Never>?

    var undoStack = [ItemAdjustment]()
    var redoStack = [ItemAdjustment]()
    var sketch = ItemSketch()
    var template: [CGPoint]?
    var drawTarget: Int64?
    var placement: ItemPlacement?
    var reshape: ItemReshape?
    var inspect: ItemInspection?
    var sizeSheet = false
    var segmentSheet = false
    var imageVisible = true
    var undoUntil: Date?
    var viewportByFloor = [String: ItemViewport]()
    var activeFilter = "all"
    var locationGroup: ItemSearchScope?
    var submittedHouse: Int64?
    private var submittedKeyword = ""
    var returnToList = false
    var resultAnchor: Int64?
    var selectedRows: [Int64:ItemRow] = [:]
    var contentEpoch = 0
    var question: ItemQuestion?
    var needsRefresh = false
    var writing = false
    var checking = false
    var refreshing = false
    @ObservationIgnored var undoTimer: Task<Void,Never>?
    @ObservationIgnored private var imageTask: Task<Void,Never>?
    @ObservationIgnored private var inventoryRevision = 0
    @ObservationIgnored private var initialRevision = 0
    @ObservationIgnored private var focusRevision = 0

    init(env: AppEnvironment) {
        self.env = env
        let user = env.session.user
        let key = "item.layers.\(user?.familyId ?? 0).\(user?.id ?? 0)"
        layerKey = key
        layers = ItemPlanLayers.load(key: key)
    }

    #if DEBUG && targetEnvironment(simulator)
    // 仅供 XCUITest 的内存户型，不登录、不调用房屋接口。
    func loadMapFixture() throws {
        let decoder = JSONDecoder()
        houses = try decoder.decode([ItemHouse].self, from: Data(#"[{"id":1,"name":"测试住宅","planVersion":1}]"#.utf8))
        currentHouseId = 1
        let scene = ProcessInfo.processInfo.arguments.contains("--sample-item-scene")
        let contents = scene ? #"""
            "furnitures":[{"id":8,"name":"测试餐柜","roomId":11,"type":"柜子",
                           "rotation":90,"x":145,"y":110,"w":120,"h":60}],
            "items":[{"id":19,"name":"备用钥匙","aliases":"KEY","position":"第二格","roomId":11,
                      "furnitureId":8,"markSource":"MANUAL","relX":0.22,"relY":0.23}],
            """# : ""
        let plan = #"{"houseId":1,"floor":1,"planVersion":1,\#(contents)"capabilities":["ITEM_REQUEST_V1"],"rooms":[{"id":11,"name":"厨房","houseId":1,"floor":1,"geometry":"[{\"x\":0,\"y\":0},{\"x\":420,\"y\":0},{\"x\":420,\"y\":310},{\"x\":0,\"y\":310}]"}]}"#
        floorPlan = try decoder.decode(ItemFloorPlanResponse.self, from: Data(plan.utf8))
        allRooms = floorPlan?.safeRooms ?? []
        let cabinets = #"[{"id":8,"name":"测试餐柜","roomId":11,"type":"柜子"}]"#
        if scene {
            allFurnitures = floorPlan?.safeFurnitures ?? []
        } else {
            allFurnitures = try decoder.decode([ItemFurniture].self, from: Data(cabinets.utf8))
        }
        displayedFloor = floorKey
    }
    #endif

    // MARK: - 提示

    func showToast(_ text: String, style: MobileToastStyle = .success) {
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        if env.layout.isMobileLayout {
            env.showMobileToast(text, style: style)
        }
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            guard let self, self.toastText == text else { return }
            withAnimation(.easeIn(duration: 0.2)) { self.toastText = nil }
        }
    }

    var isOwner: Bool { env.session.isOwner }

    func canModify(_ row: ItemRow) -> Bool {
        if let canEdit = row.canEdit { return isLoggedIn && canEdit == 1 }
        let family = env.session.user?.familyId
        let grants = Set(houses.filter { $0.familyId != nil && $0.familyId != family }.map { $0.id })
        return isLoggedIn && canModifyHouseItem(
            viewerId: env.session.user?.id, viewerFamily: family, owner: isOwner,
            itemFamily: row.familyId, creator: row.createdBy, visibility: row.visibility,
            houseId: row.houseId, sharedHouses: grants
        )
    }
    var isLoggedIn: Bool { env.session.isLoggedIn }

    var currentHouse: ItemHouse? {
        houses.first(where: { $0.id == currentHouseId })
    }

    func houseLabel(_ house: ItemHouse) -> String {
        if house.isShared {
            return "\(house.displayName) · 共享自 \(house.ownerFamilyName ?? "-")"
        }
        return house.displayName
    }

    var currentHouseLabel: String {
        guard let house = currentHouse else { return "选择房子" }
        return houseLabel(house)
    }

    var roomsInHouse: [ItemRoom] {
        guard let currentHouseId else { return [] }
        return allRooms.filter { $0.houseId == currentHouseId }
    }

    var libraryFurnitures: [ItemFurniture] {
        guard let family = currentHouse?.ownerFamilyId ?? currentHouse?.familyId else { return [] }
        return allFurnitures.filter { $0.roomId == nil && $0.familyId == family }
    }

    func floors(for house: ItemHouse?) -> [Int] {
        guard let house else { return [currentFloor] }
        var set = Set<Int>()
        if house.id == currentHouseId {
            (floorPlan?.safeRooms ?? []).forEach { set.insert($0.floorValue) }
        }
        allRooms.filter { $0.houseId == house.id }.forEach { set.insert($0.floorValue) }
        let doc = ItemFloorPlanDoc(raw: house.floorPlans)
        doc.floorKeys().forEach { set.insert($0) }
        set.insert(currentFloor)
        if let order = doc.floorOrder(), !order.isEmpty {
            return set.sorted { a, b in
                let ai = order.firstIndex(of: a), bi = order.firstIndex(of: b)
                if let ai, let bi { return ai < bi }
                if ai != nil { return true }
                if bi != nil { return false }
                return a > b
            }
        }
        return set.sorted(by: >)
    }

    var floors: [Int] { floors(for: currentHouse) }

    // 与 Web 一样，浏览时只标出搜索命中或选中家具内的物品，命中测试使用同一份列表。
    var visibleFloorItems: [ItemFloorItem] {
        guard floorReady, floorDesigned else { return [] }
        if editMode { return [] }
        return (floorPlan?.safeItems ?? []).filter { item in
            if let focusedItemId { return item.id == focusedItemId }
            return selectedFurnitureId != nil && selectedFurnitureId == item.furnitureId
        }
    }

    var floorDesigned: Bool {
        guard let fp = floorPlan else { return false }
        if let url = fp.imageUrl, !url.isEmpty { return true }
        return fp.safeRooms.contains { ItemGeometry.parse($0.geometry).count >= 3 }
    }

    var savedRulers: [ItemSavedRuler] {
        var out: [ItemSavedRuler] = []
        for house in houses {
            let doc = ItemFloorPlanDoc(raw: house.floorPlans)
            for floor in doc.floorKeys() {
                let cfg = doc.config(floor: floor)
                guard let rulers = cfg.rulers else { continue }
                let scale = (cfg.scale ?? 0) > 0 ? (cfg.scale ?? 100) : 100
                for r in rulers {
                    let meters = hypot(r.b.x - r.a.x, r.b.y - r.a.y) / scale
                    out.append(ItemSavedRuler(
                        id: r.id, houseId: house.id, houseName: house.displayName,
                        floor: floor, meters: String(format: "%.2f", meters), ruler: r
                    ))
                }
            }
        }
        return out
    }

    func floorDoc() -> ItemFloorPlanDoc {
        ItemFloorPlanDoc(raw: currentHouse?.floorPlans)
    }

    private func applyFloorConfig() {
        let cfg = floorDoc().config(floor: currentFloor)
        floorOpacity = cfg.opacity ?? 1
        imageVisible = cfg.imageVisible ?? true
        floorImg = cfg.img ?? ItemImgTransform()
        floorScale = (cfg.scale ?? 0) > 0 ? (cfg.scale ?? 100) : (floorPlan?.scaleValue ?? 100)
        currentRulers = cfg.rulers ?? []
    }

    // 初次加载和写后刷新分别处理，后者失败时只能重读。
    func invalidateItemContent() async {
        answer(false)
        contentEpoch += 1
        initialRevision += 1
        inventoryRevision += 1
        focusRevision += 1
        clearSearch()
        houses = []
        allRooms = []
        allFurnitures = []
        items = []
        selectedIds.removeAll()
        selectedRows.removeAll()
        tidyFilter = .all
        listAnchor = nil
        returnToList = false
        selectMode = false
        roomHouseFilter = nil
        roomFilter = nil
        viewportByFloor.removeAll()
        editMode = false
        needsRefresh = false
        resetFloor()
        await loadInitial()
    }

    private func updateSelection(_ list: [ItemRow], all: Bool) {
        if all { selectedRows.removeAll() }
        for row in list where selectedIds.contains(row.id) {
            if canModify(row) { selectedRows[row.id] = row } else { selectedRows[row.id] = nil }
        }
        selectedIds.formIntersection(selectedRows.keys)
    }

    private func catalog() async throws {
        let session = env.session.sessionGeneration
        initialRevision += 1
        let seq = initialRevision
        async let list: [ItemHouse] = env.api.get("/item/house/list")
        async let rooms: [ItemRoom] = env.api.get("/item/room/list")
        async let furniture: [ItemFurniture] = env.api.get("/item/furniture/list")
        async let inventory: [ItemRow] = env.api.get("/item/list")
        let data = try await (list,rooms,furniture,inventory)
        guard session == env.session.sessionGeneration, seq == initialRevision, !Task.isCancelled else {
            throw CancellationError()
        }
        (houses,allRooms,allFurnitures,items) = data
        updateSelection(items,all: true)
        if currentHouseId == nil || !houses.contains(where: { $0.id == currentHouseId }) {
            currentHouseId = houses.first?.id
            floorTouched = false
        }
        if currentHouseId == nil { resetFloor(); return }
        if !floorTouched || !floors.contains(currentFloor) {
            currentFloor = ItemFloorPlanDoc.pickDefaultFloor(floorPlans: currentHouse?.floorPlans,
                                                            extraFloors: roomsInHouse.map(\.floorValue))
        }
    }

    func loadInitial(selected: Int64? = nil) async {
        guard isLoggedIn else { resetFloor(); return }
        loading = true
        housesError = nil
        defer { loading = false }
        do {
            try await catalog()
            // 首页仅传 ID。目录已经按当前账号重新过滤，撤权时不复用卡片内容。
            if let selected, keyword.isEmpty, !searched {
                searched = true
                if let row = items.first(where: { $0.id == selected }) {
                    keyword = row.name ?? ""
                    searchResults = [row]
                    submittedHouse = row.houseId ?? currentHouseId
                    submittedKeyword = keyword
                    if row.canLocate {
                        await locateItem(row)
                        return
                    }
                } else {
                    showToast("物品已变化，请重新查找", style: .warning)
                }
            }
            if currentHouseId != nil { await loadFloorPlan() }
        } catch is CancellationError {
            return
        } catch {
            housesError = apiMessage(error)
        }
    }

    func refreshAll() async {
        if needsRefresh { await reloadAfterWrite() } else { await loadInitial() }
    }

    @discardableResult
    func reloadAfterWrite(history: Bool = false) async -> Bool {
        guard !refreshing else { return false }
        refreshing = true
        defer { refreshing = false }
        let epoch = contentEpoch
        let previous = floorPlan
        if !history { clearHistory() }
        do {
            try await catalog()
            if currentHouseId != nil {
                guard await loadFloorPlan() else { throw ItemIssue("图纸刷新失败") }
            }
            if searched && !keyword.isEmpty {
                let active = focusedItemId
                await search(activate: false)
                if let active, searchResults.contains(where: { $0.id == active && $0.canLocate }),
                    floorPlan?.safeItems.contains(where: { $0.id == active }) == true {
                    focusedItemId = active
                }
            }
            guard epoch == contentEpoch else { return false }
            needsRefresh = false
            if history && floorPlan?.follows(previous) != true {
                clearHistory()
                showToast("户型已有其他调整，已按最新状态刷新", style: .warning)
                return false
            }
            return true
        } catch {
            guard epoch == contentEpoch else { return false }
            clearHistory()
            needsRefresh = true
            showToast("已保存，请重新读取最新数据",style: .warning)
            return false
        }
    }

    func loadHousesOnly() async {
        do { try await catalog() } catch { handleItemError(error) }
    }

    func loadItems() async {
        guard isLoggedIn else { return }
        inventoryRevision += 1
        let revision = inventoryRevision
        itemsLoading = true
        defer { if revision == inventoryRevision { itemsLoading = false } }
        do {
            let rows: [ItemRow] = try await env.api.get("/item/list")
            guard revision == inventoryRevision else { return }
            items = rows
            updateSelection(rows,all: true)
        } catch {
            guard revision == inventoryRevision else { return }
            handleItemError(error)
        }
    }

    private func resetFloor() {
        floorRevision += 1
        imageTask?.cancel()
        imageTask = nil
        displayedFloor = nil
        floorPlan = nil
        floorImage = nil
        floorError = nil
        floorLoading = false
        currentRulers = []
        selectedRoomId = nil
        selectedFurnitureId = nil
        selectedFloorItemId = nil
        focusedItemId = nil
        pendingPresetType = nil
        pendingLibraryFurnitureId = nil
        pendingFurniture = nil
        lockedFurniture.removeAll()
        clearHistory()
        sketch.clear()
        template = nil
        drawTarget = nil
        placement = nil
        inspect = nil
        reshape = nil
        undoUntil = nil
        undoTimer?.cancel()
    }

    @discardableResult
    func loadFloorPlan() async -> Bool {
        guard let target = floorKey else {
            resetFloor()
            return false
        }
        // 上一层的房间、待摆放家具和撤销记录不能用于下一层。同层刷新不打断编辑。
        if displayedFloor != target { resetFloor() }
        floorRevision += 1
        let revision = floorRevision
        floorLoading = true
        floorError = nil
        defer { if floorRevision == revision { floorLoading = false } }
        do {
            let fp: ItemFloorPlanResponse = try await env.api.get(
                "/item/floor-plan",
                query: [URLQueryItem(name: "houseId", value: String(target.house)),
                        URLQueryItem(name: "floor", value: String(target.floor))]
            )
            guard !Task.isCancelled, revision == floorRevision, target == floorKey else { return false }
            guard (fp.houseId ?? target.house) == target.house, (fp.floor ?? target.floor) == target.floor else {
                floorError = "户型图与当前楼层不一致，请重试"
                return false
            }
            if displayedFloor == target && floorPlan?.planVersion != fp.planVersion && !refreshing {
                clearHistory()
            }
            if let idx = houses.firstIndex(where: { $0.id == target.house }) { houses[idx].planVersion = fp.planVersion }
            undoTimer?.cancel()
            if let seconds = fp.undo?.undoSeconds, seconds > 0 {
                undoUntil = Date().addingTimeInterval(TimeInterval(seconds))
                undoTimer = Task { [weak self] in
                    do { try await Task.sleep(for: .seconds(min(600,seconds))) } catch { return }
                    self?.undoUntil = nil
                }
            } else { undoUntil = nil }
            let imageChanged = floorPlan?.imageUrl != fp.imageUrl
            floorPlan = fp
            displayedFloor = target
            applyFloorConfig()
            if imageChanged || floorImage == nil { loadFloorImage(for: target) }
            return true
        } catch {
            guard !Task.isCancelled, revision == floorRevision, target == floorKey else { return false }
            if let code = (error as? APIError)?.itemStatus, [401,403,404].contains(code), displayedFloor != nil {
                await invalidateItemContent()
                return false
            }
            floorError = apiMessage(error)
            return false
        }
    }

    private func loadFloorImage(for target: FloorKey) {
        imageTask?.cancel()
        floorImage = nil
        guard let path = floorPlan?.imageUrl, !path.isEmpty, let url = AppConfig.fileURL(path) else { return }
        imageTask = Task { [weak self] in
            guard let self else { return }
            do {
                let data: Data
                if AppConfig.isSameOrigin(url) && self.isLoggedIn {
                    data = try await self.env.api.rawFileData(url: url)
                } else {
                    data = try await self.env.http.rawData(url)
                }
                guard !Task.isCancelled, self.floorKey == target, self.floorPlan?.imageUrl == path else { return }
                guard let decoded = UIImage(data: data) else { throw URLError(.cannotDecodeContentData) }
                self.floorImage = decoded
            } catch {
                guard !Task.isCancelled, self.floorKey == target, self.floorPlan?.imageUrl == path else { return }
                self.floorError = "底图加载失败，请重试"
            }
        }
    }

    // MARK: - 房子切换与楼层

    func selectHouse(_ id: Int64) async {
        guard id != currentHouseId, let house = houses.first(where: { $0.id == id }), await discardIfNeeded() else { return }
        currentHouseId = id
        floorTouched = false
        selectedRoomId = nil
        selectedFurnitureId = nil
        selectedFloorItemId = nil
        focusedItemId = nil
        searchResults = []
        searched = false
        searchSource = ""
        let extra = allRooms.filter { $0.houseId == id }.map { $0.floorValue }
        currentFloor = ItemFloorPlanDoc.pickDefaultFloor(floorPlans: house.floorPlans, extraFloors: extra)
        if await loadFloorPlan() { fitToken += 1 }
    }

    func switchFloor(_ f: Int) async {
        guard f != currentFloor, await discardIfNeeded() else { return }
        floorTouched = true
        currentFloor = f
        selectedRoomId = nil
        selectedFurnitureId = nil
        selectedFloorItemId = nil
        if await loadFloorPlan() { fitToken += 1 }
    }

    func addFloor(_ number: Int? = nil) async {
        let top = floors.max() ?? 1
        let target = number ?? (top < Int(Int32.max) ? top + 1 : (1...(floors.count + 1)).first { !floors.contains($0) } ?? 1)
        guard Int32(exactly: target) != nil else { showToast("请输入有效的整数层号",style: .warning); return }
        guard !floors.contains(target) else { showToast("楼层号已存在",style: .warning); return }
        guard await discardIfNeeded() else { return }
        await level("ADD",target: target,next: target)
    }

    func swapFloor(_ a: Int, _ b: Int) async {
        var order = floors
        guard a != b, let i = order.firstIndex(of: a), let j = order.firstIndex(of: b) else { return }
        order.swapAt(i,j)
        await level("ORDER",order: order)
    }

    func renameFloor(from old: Int, to new: Int) async {
        guard old != new else { return }
        guard !floors.contains(new) else { showToast("楼层号已存在",style: .warning); return }
        guard await discardIfNeeded() else { return }
        await level("RENUMBER",floor: old,target: new,next: currentFloor == old ? new : nil)
    }

    func deleteFloor(_ floor: Int) async {
        let rest = floors.filter { $0 != floor }
        guard !rest.isEmpty else { showToast("至少保留一个楼层",style: .warning); return }
        guard await discardIfNeeded() else { return }
        let next = rest.contains(1) ? 1 : rest.max()
        await level("DELETE_FLOOR",floor: floor,next: currentFloor == floor ? next : nil)
    }

    func saveOpacity(_ value: Double) async {
        if !(await level("PATCH",patch: ItemFields(["opacity":value]))) { applyFloorConfig() }
    }

    func saveImageTransform(_ img: ItemImgTransform) async {
        if !(await level("PATCH",patch: ItemFields(["img":img]))) { applyFloorConfig() }
    }

    func saveRulers(_ rulers: [ItemRuler], floor: Int? = nil, houseId: Int64? = nil) async {
        await level("PATCH",house: houseId,floor: floor,patch: ItemFields(["rulers":rulers]))
    }

    func deleteSavedRuler(_ ruler: ItemSavedRuler) async {
        let source = houses.first { $0.id == ruler.houseId }
        let cfg = ItemFloorPlanDoc(raw: source?.floorPlans).config(floor: ruler.floor)
        let rest = (cfg.rulers ?? []).filter { $0.id != ruler.id }
        await saveRulers(rest,floor: ruler.floor,houseId: ruler.houseId)
    }

    func jumpToRuler(_ ruler: ItemSavedRuler) async {
        listMode = false
        floorTouched = true
        let targetHouse = ruler.houseId
        let targetFloor = ruler.floor
        if currentHouseId != targetHouse { currentHouseId = targetHouse }
        currentFloor = targetFloor
        if await loadFloorPlan() { fitToken += 1 }
    }

    func calibrate(pxDist: CGFloat, meters: Double) async {
        let next = Double(pxDist)/meters
        guard next.isFinite, meters > 0, pxDist > 0 else { showToast("请输入有效距离",style: .warning); return }
        let raw = outlines.values.reduce(0.0) { $0 + Double(ItemGeometry.area($1)) }
        let oldArea = String(format: "%.2f",raw/floorScale/floorScale)
        let newArea = String(format: "%.2f",raw/next/next)
        let text = "每米 \(ItemGeometry.measure(floorScale)) → \(ItemGeometry.measure(next)) 个画布单位\n" +
            "估算总面积 \(oldArea) → \(newArea) m²。图形位置保持不变。"
        guard await ask("核对比例尺",text,button: "应用") else { return }
        if await level("PATCH",patch: ItemFields(["scale":next])) {
            showToast("已标定比例尺",style: .success)
            tool = .select
        }
    }

    @discardableResult
    func uploadFloorImage(data: Data, filename: String, mimeType: String) async -> Bool {
        guard let target = floorKey, floorReady, canWritePlan else { return false }
        do {
            let resp: ItemUploadResponse = try await env.api.upload(
                "/item/media",fields: [:],files: [MultipartFile(field: "file", filename: filename, mimeType: mimeType, data: data)])
            guard let url = resp.url, !url.isEmpty, target == floorKey, !Task.isCancelled else { return false }
            let patch = ItemFields(["imageUrl":url,"img":ItemClear(),"imageVisible":true])
            guard await level("PATCH",patch: patch) else { return false }
            fitToken += 1
            showToast("底图已更新",style: .success)
            return true
        } catch { handleItemError(error); return false }
    }

    func removeImage() async {
        if await ask("移除本层底图","保留轮廓、标尺、家具和物品。",button: "移除") {
            await level("PATCH",patch: ItemFields(["imageUrl":ItemClear(),"img":ItemClear()]))
        }
    }

    @discardableResult
    func saveHouse(existing: ItemHouse?, name: String, address: String) async -> Bool {
        let title = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { showToast("请填写房子名",style: .warning); return false }
        let fields = ItemFields(["name":title,"address":address])
        do {
            if let id = existing?.id {
                try await write("/item/house/\(id)",fields,house: id)
            } else {
                let id = try await write("/item/house",fields,method: .create)
                if currentHouseId == nil { currentHouseId = id }
            }
            await reloadAfterWrite()
            return true
        } catch { handleItemError(error); return false }
    }

    func deleteHouse(_ house: ItemHouse) async {
        do {
            try await write("/item/house/\(house.id)",ItemFields(),house: house.id,method: .delete)
            if currentHouseId == house.id { currentHouseId = nil; resetFloor(); floorTouched = false }
            await reloadAfterWrite()
        } catch { handleItemError(error) }
    }

    func saveRoom(existing: ItemRoom?, houseId: Int64?, name: String, floor: Int, note: String, geometry: String? = nil) async -> ItemRoom? {
        guard let hid = existing?.houseId ?? houseId else { showToast("请选择房子",style: .warning); return nil }
        let title = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { showToast("请填写房间名",style: .warning); return nil }
        do {
            let known = versions
            guard Int32(exactly: floor) != nil else { throw ItemIssue("请输入有效的整数层号，可用负数和 0") }
            guard title.utf16.count <= 50, note.utf16.count <= 255 else { throw ItemIssue("房间名最多 50 个字符，备注最多 255 个字符") }
            var fields = ItemFields(["name":title,"houseId":hid,"floor":floor,"note":note])
            if let geometry {
                let shape = ItemGeometry.parse(geometry).map(ItemGeometry.toCG)
                guard ItemGeometry.badWall(shape) == nil else { throw ItemIssue("请检查轮廓后重试") }
                let nearby = allRooms.filter {
                    $0.houseId == hid && $0.floorValue == floor && $0.id != existing?.id &&
                    ItemGeometry.overlaps(shape,ItemGeometry.parse($0.geometry).map(ItemGeometry.toCG))
                }
                if !nearby.isEmpty {
                    let rooms = nearby.map(\.displayName).joined(separator: "、")
                    guard await ask("与其他房间重叠", rooms,button: "仍然保存") else { return nil }
                }
                fields["geometry"] = geometry
            }
            let id: Int64?
            if let existing {
                id = existing.id
                if let geometry {
                    try await write("/item/room/\(existing.id)/geometry",ItemFields(["geometry":geometry]),house: hid)
                } else {
                    if existing.floorValue != floor {
                        let epoch = contentEpoch
                        let impact = try await preview("MOVE_ROOMS", house: hid, floor: existing.floorValue, roomIds: [existing.id], target: floor)
                        guard epoch == contentEpoch, await ask("移至 \(floor)F",impact.summary + "\n此操作不能撤销。",button: "确认") else { return nil }
                        fields["previewId"] = impact.previewId
                    }
                    try await write("/item/room/\(existing.id)",fields,house: hid,expected: known)
                }
            } else { id = try await write("/item/room",fields,house: hid,method: .create) }
            guard let id else { throw ItemIssue("请重新读取房间") }
            if geometry != nil { sketch.clear(); drawTarget = nil; template = nil; tool = .select; selectedRoomId = id }
            await reloadAfterWrite()
            return allRooms.first { $0.id == id } ?? ItemRoom(id: id,familyId: nil,houseId: hid,name: title,
                floor: floor,sortOrder: nil,note: note,geometry: geometry)
        } catch { handleItemError(error); return nil }
    }

    func deleteRoom(_ room: ItemRoom) async {
        await level("DELETE_ROOMS",house: room.houseId,floor: room.floorValue,ids: [room.id])
    }

    func updateRoomFloor(_ roomId: Int64, floor: Int) async {
        guard let room = allRooms.first(where: { $0.id == roomId }) else { return }
        await level("MOVE_ROOMS",house: room.houseId,floor: room.floorValue,ids: [room.id],target: floor)
    }

    func renameRoom(_ roomId: Int64, to name: String) async {
        guard let room = allRooms.first(where: { $0.id == roomId }) else { return }
        _ = await saveRoom(existing: room,houseId: room.houseId,name: name,floor: room.floorValue,note: room.note ?? "")
    }

    func saveFurniture(existing: ItemFurniture?, roomId: Int64?, name: String, type: String, note: String) async -> ItemFurniture? {
        let title = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { showToast("请填写家具名",style: .warning); return nil }
        do {
            guard title.utf16.count <= 50, type.utf16.count <= 20, note.utf16.count <= 255 else {
                throw ItemIssue("家具名最多 50 个字符，类型最多 20 个，备注最多 255 个")
            }
            let hid = allRooms.first { $0.id == (roomId ?? existing?.roomId) }?.houseId
            var fields = ItemFields(["name":title,"type":type,"note":note])
            fields["roomId"] = roomId
            let id: Int64?
            if let f = existing {
                if f.roomId != roomId, f.hasGeometry { throw ItemIssue("请在图上调整家具归属，或先放回家具库") }
                id = f.id
                try await write("/item/furniture/\(f.id)",fields,house: hid)
            } else { id = try await write("/item/furniture",fields,house: hid,method: .create) }
            guard let id else { return nil }
            await reloadAfterWrite()
            return allFurnitures.first { $0.id == id } ?? ItemFurniture(id: id,familyId: nil,roomId: roomId,
                name: title,type: type,x: nil,y: nil,w: nil,h: nil,note: note)
        } catch { handleItemError(error); return nil }
    }

    func renameFurniture(_ id: Int64, to name: String) async {
        guard let f = allFurnitures.first(where: { $0.id == id }) else { return }
        _ = await saveFurniture(existing: f,roomId: f.roomId,name: name,type: f.type ?? "",note: f.note ?? "")
    }

    func deleteFurniture(_ f: ItemFurniture) async { await shelve(f,delete: true) }
    func unplaceFurniture(_ f: ItemFurniture) async { await shelve(f,delete: false) }

    private func destinationHouse(_ furniture: Int64?, _ room: Int64?) -> Int64? {
        let target = furniture == nil ? room : allFurnitures.first { $0.id == furniture }?.roomId
        return allRooms.first { $0.id == target }?.houseId
    }

    func saveItem(existing: ItemRow?, draft: ItemDraft, expected: [Int64:Int64], clearPin: Bool) async throws -> Int64 {
        let body = try draft.patch(existing: existing,clearPin: clearPin)
        let destination = destinationHouse(draft.furnitureId, draft.roomId)
        let id: Int64
        if let row = existing {
            guard canModify(row) else { throw ItemIssue("当前物品仅可查看") }
            try await write("/item/\(row.id)",body,house: destination,expected: expected,
                            sources: Set([row.houseId].compactMap { $0 }))
            id = row.id
        } else {
            guard let created = try await write("/item",body,house: destination,method: .create,expected: expected) else { throw ItemIssue("没有收到物品编号") }
            id = created
        }
        let old = ItemDraft(row: existing)
        let changedPin = existing != nil && old.pin != draft.pin && old.furnitureId == draft.furnitureId &&
            (old.furnitureId != nil || old.roomId == draft.roomId) && existing?.houseId == currentHouseId && existing?.floor == currentFloor
        if await reloadAfterWrite(history: changedPin), changedPin {
            if let fresh = floorPlan?.safeItems.first(where: { $0.id == id }),
                let version = existing?.locationVersion, version < Int64.max, fresh.locationVersion == version + 1,
                fresh.furnitureId == draft.furnitureId, fresh.furnitureId != nil || fresh.roomId == draft.roomId {
                if old.pin != fresh.confirmedPin { remember(.pin(id, old.pin, fresh.confirmedPin)) }
            } else {
                clearHistory()
            }
        }
        return id
    }

    func deleteItem(id: Int64) async {
        guard let row = itemById(id), canModify(row), let version = row.locationVersion else {
            showToast("请刷新物品信息后再操作",style: .warning); return
        }
        do {
            try await write("/item/\(id)",ItemFields(["expectedLocationVersion":version]),house: row.houseId,method: .delete)
            await reloadAfterWrite()
        } catch { handleItemError(error) }
    }

    func batchAssignFurniture(ids: [Int64], furnitureId: Int64?, roomId: Int64? = nil, position: String? = nil) async -> Bool {
        let rows = ids.compactMap { selectedRows[$0] ?? itemById($0) }
        guard !rows.isEmpty, rows.count == ids.count, rows.allSatisfy(canModify) else {
            showToast("所选物品包含只读条目，请重新选择",style: .warning); return false
        }
        do {
            let body = try rows.map { try ItemFields.relocate($0,room: roomId,furniture: furnitureId,position: position) }
            try await write("/item/locations",ItemFields(["items":body]),house: destinationHouse(furnitureId, roomId),
                            sources: Set(rows.compactMap(\.houseId)))
            await reloadAfterWrite()
            return true
        } catch { handleItemError(error); return false }
    }

    func toggleSelectMode() {
        selectMode.toggle()
        if !selectMode { selectedIds.removeAll(); selectedRows.removeAll() }
    }

    func togglePick(_ id: Int64) {
        guard let row = itemById(id), canModify(row) else { return }
        if selectedIds.contains(id) { selectedIds.remove(id); selectedRows[id] = nil }
        else { selectedIds.insert(id); selectedRows[id] = row }
    }

    func itemById(_ id: Int64) -> ItemRow? {
        searchResults.first(where: { $0.id == id }) ?? items.first(where: { $0.id == id })
    }

    // MARK: - 分享受众 / 房子共享

    func fetchAudience(itemId: Int64?, applyDefaults: Bool) async -> ItemAudienceState {
        var state = ItemAudienceState()
        do {
            let defaults: ItemShareDefaultsResponse = try await env.api.get("/family/share-default")
            state.families = defaults.families ?? []
            if let itemId {
                let resp: ItemAudienceResponse = try await env.api.get("/item/\(itemId)/audience")
                state.selected = Set(resp.selectedFamilyIds ?? resp.targetFamilyIds ?? [])
                state.canShare = resp.canShare ?? true
            } else if applyDefaults {
                state.selected = Set(defaults.targetFamilyIds ?? [])
            }
            state.loaded = true
        } catch {
            state.loaded = false
        }
        return state
    }

    func saveAudience(itemId: Int64, familyIds: [Int64]) async -> Int? {
        do {
            let resp: ItemAudienceSaveResponse = try await env.api.put(
                "/item/\(itemId)/audience",
                body: ItemAudienceSaveRequest(targetFamilyIds: familyIds)
            )
            return resp.targetCount ?? familyIds.count
        } catch {
            showToast("内容已保存，但分享没有设置成功", style: .warning)
            return nil
        }
    }

    func openHouseShare(houseId: Int64) async -> ItemHouseShareState {
        var state = ItemHouseShareState()
        state.version = versions[houseId]
        do {
            async let families: [ItemFamilyBrief] = env.api.get("/auth/families")
            async let shares: [ItemHouseShare] = env.api.get("/item/house/\(houseId)/shares")
            let current = env.session.user?.familyId
            let (mine, original) = try await (families, shares)
            state.candidates = mine.filter { $0.familyId != current }
            state.original = original
            state.checked = Set(original.map(\.familyId)).intersection(state.candidates.map(\.familyId))
        } catch {
            state.errorText = apiMessage(error)
        }
        state.loaded = true
        return state
    }

    func saveHouseShares(houseId: Int64, familyIds: [Int64], version: Int64) async -> Bool {
        do {
            let fields = ItemFields(["familyIds": familyIds.sorted()])
            try await write("/item/house/\(houseId)/shares", fields, house: houseId, expected: [houseId: version])
            showToast("操作成功", style: .success)
            await reloadAfterWrite()
            return true
        } catch {
            handleItemError(error)
            return false
        }
    }

    // MARK: - 物品图片 / 语音 / AI

    func uploadImage(data: Data, filename: String = "item.jpg", mimeType: String = "image/jpeg") async -> String? {
        do {
            let resp: ItemUploadResponse = try await env.api.upload(
                "/item/media",
                fields: [:],
                files: [MultipartFile(field: "file", filename: filename, mimeType: mimeType, data: data)]
            )
            return resp.url
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    func transcribe(data: Data, filename: String = "voice.wav", mimeType: String = "audio/wav") async -> String? {
        let session = env.session.sessionGeneration, start = contentEpoch
        guard await ask("发送录音转文字", "本次录音将经本站发送给家庭配置的语音服务，可能使用备用服务。取消不会发送。",
                        button: "同意发送"),
              session == env.session.sessionGeneration, start == contentEpoch else { return nil }
        do {
            let resp: ItemTranscribeResponse = try await env.api.upload(
                "/ai/transcribe",
                fields: ["language": "zh"],
                files: [MultipartFile(field: "file", filename: filename, mimeType: mimeType, data: data)]
            )
            return resp.text?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    func parseRegistration(text: String) async throws -> ItemRegistration {
        try await env.api.post("/item/ai/put-preview",body: ItemAiPutRequest(text: text))
    }

    var scopedHits: [ItemRow] {
        searchResults.filter { row in
            switch activeFilter {
            case "home": row.houseId == submittedHouse
            case "unmarked": row.locationLevel != "point"
            case "adjust": row.requiresAdjustment
            case "unplaced": !row.canLocate
            case "all": true
            default: row.locationLevel == activeFilter
            }
        }
    }

    var filteredHits: [ItemRow] {
        guard let locationGroup else { return scopedHits }
        return scopedHits.filter(locationGroup.contains)
    }

    var itemDirectory: ItemDirectory {
        ItemDirectory(
            rows: searched && !keyword.isEmpty ? filteredHits : items, furniture: allFurnitures,
            filter: tidyFilter, selected: selectedIds, writable: { canModify($0) }
        )
    }

    var mapMatches: [ItemRow] {
        (returnToList ? itemDirectory.rows : filteredHits).filter(\.canLocate)
    }

    func backToList() {
        focusRevision += 1
        listMode = true
        returnToList = false
        listAnchor = focusedItemId ?? resultAnchor
    }

    func stepHit(_ step: Int) async {
        let options = mapMatches
        guard !options.isEmpty else { return }
        let i = options.firstIndex { $0.id == focusedItemId } ?? (step > 0 ? -1 : 0)
        await locateItem(options[(i+step+options.count)%options.count])
    }

    // MARK: - 搜索(关键词 + AI 兜底)

    func search(activate: Bool = true) async {
        guard isLoggedIn else { return }
        let query = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            clearSearch()
            return
        }
        searchSeq += 1
        let seq = searchSeq
        if submittedKeyword != query {
            submittedHouse = currentHouseId
            activeFilter = "all"
            locationGroup = nil
            resultAnchor = nil
        }
        submittedKeyword = query
        focusRevision += 1
        focusedItemId = nil
        searchBusy = true
        searchError = false
        aiSearching = false
        searchResults = []
        searched = false
        searchSource = ""
        do {
            var rows: [ItemRow] = try await env.api.get("/item/list", query: [URLQueryItem(name: "keyword", value: query)])
            guard seq == searchSeq else { return }
            searchSource = "keyword"
            if rows.isEmpty {
                aiSearching = true
                let r: ItemAiFindResponse = try await env.api.post("/item/ai/find", body: ItemAiTextRequest(query: query))
                guard seq == searchSeq else { return }
                rows = r.matches ?? []
                if !rows.isEmpty { searchSource = "ai" }
            }
            searchResults = rows.orderedItems(query: query, houseId: submittedHouse)
            if let current = locationGroup, !scopedHits.itemScopes.contains(current) { locationGroup = nil }
            searched = true
            searchBusy = false
            aiSearching = false
            if !listMode && activate, filteredHits.count == 1, let first = filteredHits.first, first.canLocate {
                await locateItem(first)
            }
        } catch {
            guard seq == searchSeq else { return }
            searchError = true
            searched = true
        }
        if seq == searchSeq {
            searchBusy = false
            aiSearching = false
        }
    }

    func stopSearch() {
        searchSeq += 1
        focusRevision += 1
        searchBusy = false
        aiSearching = false
        searchError = false
        searched = false
        searchResults = []
        focusedItemId = nil
    }

    func updateKeyword(_ value: String) {
        if value == keyword { return }
        stopSearch()
        keyword = String(value.prefix(100))
    }

    func clearSearch() {
        submittedHouse = nil
        submittedKeyword = ""
        locationGroup = nil
        focusedItemId = nil
        selectedFloorItemId = nil
        searchSeq += 1
        focusRevision += 1
        activeFilter = "all"
        resultAnchor = nil
        searchBusy = false
        aiSearching = false
        searchError = false
        keyword = ""
        searchResults = []
        searched = false
        searchSource = ""
    }

    func locateItem(_ row: ItemRow) async {
        resultAnchor = row.id
        guard row.canLocate, let house = row.houseId, let floor = row.floor,
              houses.contains(where: { $0.id == house }) else {
            focusedItemId = nil
            showToast(row.searchPath,style: .normal)
            return
        }
        guard await discardIfNeeded() else { return }
        if listMode { returnToList = true; listMode = false; listAnchor = row.id }
        focusRevision += 1
        let seq = focusRevision
        floorTouched = true
        currentHouseId = house
        currentFloor = floor
        focusedItemId = nil
        let loaded = await loadFloorPlan()
        guard seq == focusRevision else { return }
        guard loaded else {
            if returnToList { backToList() }
            return
        }
        guard let actual = floorPlan?.safeItems.first(where: { $0.id == row.id }),
              actual.locationVersion == row.locationVersion,
              row.planVersion == nil || row.planVersion == floorPlan?.planVersion else {
            showToast("物品位置已变动，请重新查找",style: .warning)
            searchResults.removeAll { $0.id == row.id }
            if returnToList {
                backToList()
                await loadItems()
            }
            return
        }
        selectedRoomId = row.roomId
        selectedFurnitureId = row.furnitureId
        focusedItemId = row.id
        focusToken += 1
    }
}
