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

private enum ItemUndoEntry {
    case room(Int64, String?)
    case rooms([(Int64, String?)])
    case furniture(Int64, ItemFurnitureGeometryRequest)
    case item(Int64, ItemPlaceRequest)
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
    var selectMode = false
    var selectedIds: Set<Int64> = []

    // 户型图画布编辑
    var editMode = false
    var tool: ItemFloorTool = .select
    var sidebarTab: ItemSidebarTab = .rooms
    var selectedRoomId: Int64?
    var selectedFurnitureId: Int64?
    var selectedFloorItemId: Int64?
    var focusedItemId: Int64?
    var focusToken = 0
    var fitToken = 0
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

    // 撤销
    private var undoStack: [ItemUndoEntry] = []
    private var lastRoomGeom: [Int64: String] = [:]
    private var drawSeq = 0
    @ObservationIgnored private var imageTask: Task<Void, Never>?

    init(env: AppEnvironment) {
        self.env = env
    }

    #if DEBUG && targetEnvironment(simulator)
    // 仅供 XCUITest 的内存户型，不登录、不调用房屋接口。
    func loadMapFixture() throws {
        let decoder = JSONDecoder()
        houses = try decoder.decode([ItemHouse].self, from: Data(#"[{"id":1,"name":"测试住宅"}]"#.utf8))
        currentHouseId = 1
        let plan = #"{"houseId":1,"floor":1,"rooms":[{"id":11,"name":"厨房","houseId":1,"floor":1,"geometry":"[{\"x\":0,\"y\":0},{\"x\":420,\"y\":0},{\"x\":420,\"y\":310},{\"x\":0,\"y\":310}]"}]}"#
        floorPlan = try decoder.decode(ItemFloorPlanResponse.self, from: Data(plan.utf8))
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
        allFurnitures.filter { $0.roomId == nil }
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
        let matches = Set(searchResults.map(\.id))
        return (floorPlan?.safeItems ?? []).filter { item in
            matches.contains(item.id) || focusedItemId == item.id ||
                (selectedFurnitureId != nil && selectedFurnitureId == item.furnitureId)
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
        floorOpacity = cfg.opacity
        floorImg = cfg.img ?? ItemImgTransform()
        floorScale = (cfg.scale ?? 0) > 0 ? (cfg.scale ?? 100) : (floorPlan?.scaleValue ?? 100)
        currentRulers = cfg.rulers ?? []
    }

    private func persistDoc(_ doc: ItemFloorPlanDoc) async throws {
        guard let hid = currentHouseId else { return }
        let json = doc.jsonString()
        try await env.api.putVoid("/item/house/\(hid)/floor-plans", body: ItemFloorPlansRequest(floorPlans: json))
        if let idx = houses.firstIndex(where: { $0.id == hid }) {
            houses[idx].floorPlans = json
        }
        if let cfgIdx = floorPlan?.houseId, cfgIdx == hid, currentHouseId == hid, floorReady {
            let cfg = doc.config(floor: currentFloor)
            floorOpacity = cfg.opacity
            floorImg = cfg.img ?? ItemImgTransform()
            if let s = cfg.scale, s > 0 { floorScale = s }
            currentRulers = cfg.rulers ?? []
        }
    }

    private func updateHouseFloorPlansLocal(_ json: String) {
        guard let hid = currentHouseId, let idx = houses.firstIndex(where: { $0.id == hid }) else { return }
        houses[idx].floorPlans = json
    }

    // MARK: - 初始加载

    func loadInitial() async {
        guard isLoggedIn else {
            houses = []
            allRooms = []
            allFurnitures = []
            items = []
            resetFloor()
            return
        }
        loading = true
        housesError = nil
        defer { loading = false }
        do {
            houses = try await env.api.get("/item/house/list")
            if currentHouseId == nil || !houses.contains(where: { $0.id == currentHouseId }) {
                currentHouseId = houses.first?.id
                floorTouched = false
            }
            async let rooms: Void = loadAllRooms()
            async let furniture: Void = loadAllFurnitures()
            async let inventory: Void = loadItems()
            _ = await (rooms, furniture, inventory)
            guard !Task.isCancelled else { return }
            if let hid = currentHouseId {
                if !floorTouched {
                    let house = houses.first(where: { $0.id == hid })
                    let extra = allRooms.filter { $0.houseId == hid }.map { $0.floorValue }
                    currentFloor = ItemFloorPlanDoc.pickDefaultFloor(floorPlans: house?.floorPlans, extraFloors: extra)
                }
                await loadFloorPlan()
            } else {
                resetFloor()
            }
        } catch {
            housesError = apiMessage(error)
        }
    }

    func refreshAll() async {
        await loadInitial()
    }

    private func refreshListsAfterMutation() async {
        await loadAllRooms()
        await loadAllFurnitures()
        await loadItems()
        await loadFloorPlan()
    }

    func loadHousesOnly() async {
        guard isLoggedIn else { return }
        if let list: [ItemHouse] = try? await env.api.get("/item/house/list") {
            houses = list
            if let hid = currentHouseId, !houses.contains(where: { $0.id == hid }) {
                currentHouseId = houses.first?.id
                floorTouched = false
            }
        }
    }

    func loadAllRooms() async {
        guard isLoggedIn else { return }
        do {
            allRooms = try await env.api.get("/item/room/list")
        } catch {
            // 保留旧数据,避免全页闪空
        }
    }

    func loadAllFurnitures() async {
        guard isLoggedIn else { return }
        do {
            allFurnitures = try await env.api.get("/item/furniture/list")
        } catch {}
    }

    func loadItems() async {
        guard isLoggedIn else { return }
        itemsLoading = true
        defer { itemsLoading = false }
        do {
            let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
            let query: [URLQueryItem] = kw.isEmpty ? [] : [URLQueryItem(name: "keyword", value: kw)]
            items = try await env.api.get("/item/list", query: query)
            selectedIds.formIntersection(items.filter { canModify($0) }.map { $0.id })
        } catch {
            items = []
            selectedIds.removeAll()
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
        undoStack.removeAll()
        lastRoomGeom.removeAll()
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
            let imageChanged = floorPlan?.imageUrl != fp.imageUrl
            floorPlan = fp
            displayedFloor = target
            applyFloorConfig()
            if imageChanged || floorImage == nil { loadFloorImage(for: target) }
            return true
        } catch {
            guard !Task.isCancelled, revision == floorRevision, target == floorKey else { return false }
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
        guard id != currentHouseId, let house = houses.first(where: { $0.id == id }) else { return }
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
        guard f != currentFloor else { return }
        floorTouched = true
        currentFloor = f
        selectedRoomId = nil
        selectedFurnitureId = nil
        selectedFloorItemId = nil
        if await loadFloorPlan() { fitToken += 1 }
    }

    func addFloor() async {
        let maxFloor = floors.max() ?? 1
        let newFloor = maxFloor + 1
        var doc = floorDoc()
        if !doc.floorKeys().contains(newFloor) {
            doc.setConfig(floor: newFloor, ItemFloorConfig(scale: 100))
            do {
                try await persistDoc(doc)
            } catch {
                showToast(apiMessage(error), style: .error)
                return
            }
        }
        floorTouched = true
        currentFloor = newFloor
        if await loadFloorPlan() { fitToken += 1 }
    }

    func swapFloor(_ a: Int, _ b: Int) async {
        guard a != b else { return }
        let allFloors = floors
        var doc = floorDoc()
        var order = doc.floorOrder() ?? allFloors
        for f in allFloors where !order.contains(f) { order.append(f) }
        order = order.filter { allFloors.contains($0) }
        guard let ai = order.firstIndex(of: a), let bi = order.firstIndex(of: b) else { return }
        order.swapAt(ai, bi)
        doc.setFloorOrder(order)
        do {
            try await persistDoc(doc)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func renameFloor(from oldF: Int, to newF: Int) async {
        guard newF != oldF else { return }
        if floors.contains(newF) {
            showToast("该楼层号已存在", style: .error)
            return
        }
        guard let house = currentHouse else { return }
        var doc = floorDoc()
        var next: [String: Any] = [:]
        // 通过重编码逐层迁移,保留其余配置
        var newRaw: [String: Any] = [:]
        for key in doc.floorKeys() {
            let cfg = doc.config(floor: key)
            let targetKey = key == oldF ? newF : key
            if let data = try? JSONEncoder().encode(cfg),
               let obj = try? JSONSerialization.jsonObject(with: data) {
                newRaw[String(targetKey)] = obj
            }
        }
        next = newRaw
        if let order = doc.floorOrder() {
            next["floorOrder"] = order.map { $0 == oldF ? newF : $0 }
        }
        doc = ItemFloorPlanDoc(raw: nil)
        // 直接写入临时 JSON,复用接口
        let json: String = {
            guard JSONSerialization.isValidJSONObject(next),
                  let data = try? JSONSerialization.data(withJSONObject: next, options: [.sortedKeys]),
                  let text = String(data: data, encoding: .utf8) else { return "{}" }
            return text
        }()
        do {
            try await env.api.putVoid("/item/house/\(house.id)/floor-plans", body: ItemFloorPlansRequest(floorPlans: json))
            updateHouseFloorPlansLocal(json)
            let rooms = try await env.api.get("/item/room/list", query: [URLQueryItem(name: "houseId", value: String(house.id))]) as [ItemRoom]
            let targetRooms = rooms.filter { $0.floorValue == oldF }
            for room in targetRooms {
                try await env.api.putVoid("/item/room/\(room.id)", body: ItemRoomRequest(houseId: room.houseId, name: room.name, floor: newF, note: room.note))
            }
            if currentFloor == oldF { currentFloor = newF }
            await loadHousesOnly()
            await loadAllRooms()
            await loadFloorPlan()
            showToast("楼层号已更新，已迁移 \(targetRooms.count) 个房间", style: .success)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func deleteFloor(_ floor: Int) async {
        guard floors.count > 1, let house = currentHouse else { return }
        do {
            let rooms: [ItemRoom] = try await env.api.get("/item/room/list", query: [URLQueryItem(name: "houseId", value: String(house.id))])
            let floorRooms = rooms.filter { $0.floorValue == floor }
            for r in floorRooms {
                try await env.api.deleteVoid("/item/room/\(r.id)")
            }
            var doc = floorDoc()
            let order = doc.floorOrder()
            let keys = doc.floorKeys().filter { $0 != floor }
            var newRaw: [String: Any] = [:]
            for key in keys {
                let cfg = doc.config(floor: key)
                if let data = try? JSONEncoder().encode(cfg),
                   let obj = try? JSONSerialization.jsonObject(with: data) {
                    newRaw[String(key)] = obj
                }
            }
            if let order {
                let nextOrder = order.filter { $0 != floor }
                if nextOrder.count > 1 { newRaw["floorOrder"] = nextOrder }
            }
            let json: String = {
                guard JSONSerialization.isValidJSONObject(newRaw),
                      let data = try? JSONSerialization.data(withJSONObject: newRaw, options: [.sortedKeys]),
                      let text = String(data: data, encoding: .utf8) else { return "{}" }
                return text
            }()
            doc = ItemFloorPlanDoc(raw: json)
            try await env.api.putVoid("/item/house/\(house.id)/floor-plans", body: ItemFloorPlansRequest(floorPlans: json))
            updateHouseFloorPlansLocal(json)
            await loadHousesOnly()
            await loadAllRooms()
            await loadAllFurnitures()
            await loadItems()
            showToast("楼层已删除", style: .success)
            if currentFloor == floor {
                let houseNow = currentHouse
                let extra = allRooms.filter { $0.houseId == house.id }.map { $0.floorValue }
                var target = ItemFloorPlanDoc.pickDefaultFloor(floorPlans: houseNow?.floorPlans, extraFloors: extra)
                if target == floor { target = floors.first(where: { $0 != floor }) ?? 1 }
                floorTouched = true
                currentFloor = target
            }
            if await loadFloorPlan() { fitToken += 1 }
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 户型图配置保存

    func saveOpacity(_ value: Double) async {
        var doc = floorDoc()
        var cfg = doc.config(floor: currentFloor)
        cfg.opacity = value
        doc.setConfig(floor: currentFloor, cfg)
        do {
            try await persistDoc(doc)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func saveImageTransform(_ img: ItemImgTransform) async {
        var doc = floorDoc()
        var cfg = doc.config(floor: currentFloor)
        cfg.img = img
        doc.setConfig(floor: currentFloor, cfg)
        do {
            try await persistDoc(doc)
            floorImg = img
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func saveRulers(_ rulers: [ItemRuler], floor: Int? = nil, houseId: Int64? = nil) async {
        let targetFloor = floor ?? currentFloor
        let targetHouse = houseId ?? currentHouseId
        guard let targetHouse else { return }
        let sourceHouse = houses.first(where: { $0.id == targetHouse })
        var doc = ItemFloorPlanDoc(raw: sourceHouse?.floorPlans)
        var cfg = doc.config(floor: targetFloor)
        cfg.rulers = rulers.isEmpty ? nil : rulers
        doc.setConfig(floor: targetFloor, cfg)
        do {
            try await env.api.putVoid("/item/house/\(targetHouse)/floor-plans", body: ItemFloorPlansRequest(floorPlans: doc.jsonString()))
            if let idx = houses.firstIndex(where: { $0.id == targetHouse }) {
                houses[idx].floorPlans = doc.jsonString()
            }
            if targetHouse == currentHouseId && targetFloor == currentFloor {
                currentRulers = rulers
            }
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func deleteSavedRuler(_ ruler: ItemSavedRuler) async {
        let house = houses.first(where: { $0.id == ruler.houseId })
        var doc = ItemFloorPlanDoc(raw: house?.floorPlans)
        var cfg = doc.config(floor: ruler.floor)
        let rest = (cfg.rulers ?? []).filter { $0.id != ruler.id }
        cfg.rulers = rest.isEmpty ? nil : rest
        doc.setConfig(floor: ruler.floor, cfg)
        do {
            try await env.api.putVoid("/item/house/\(ruler.houseId)/floor-plans", body: ItemFloorPlansRequest(floorPlans: doc.jsonString()))
            if let idx = houses.firstIndex(where: { $0.id == ruler.houseId }) {
                houses[idx].floorPlans = doc.jsonString()
            }
            if ruler.houseId == currentHouseId && ruler.floor == currentFloor {
                currentRulers = rest
            }
        } catch {
            showToast(apiMessage(error), style: .error)
        }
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
        guard meters > 0, pxDist > 0 else { return }
        var doc = floorDoc()
        var cfg = doc.config(floor: currentFloor)
        cfg.scale = Double(pxDist) / meters
        doc.setConfig(floor: currentFloor, cfg)
        do {
            try await persistDoc(doc)
            floorScale = Double(pxDist) / meters
            showToast("已标定比例尺", style: .success)
            tool = .select
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func uploadFloorImage(data: Data, filename: String, mimeType: String) async {
        guard let target = floorKey, floorReady else { return }
        do {
            let resp: ItemUploadResponse = try await env.api.upload(
                "/file/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: filename, mimeType: mimeType, data: data)]
            )
            guard let url = resp.url, !url.isEmpty else {
                showToast("上传失败", style: .error)
                return
            }
            guard target == floorKey, !Task.isCancelled else { return }
            var doc = floorDoc()
            var cfg = doc.config(floor: currentFloor)
            cfg.imageUrl = url
            cfg.img = ItemImgTransform()
            doc.setConfig(floor: currentFloor, cfg)
            try await persistDoc(doc)
            guard target == floorKey, !Task.isCancelled else { return }
            floorImg = ItemImgTransform()
            await loadHousesOnly()
            guard target == floorKey, !Task.isCancelled else { return }
            if await loadFloorPlan() { fitToken += 1 }
            showToast("上传成功", style: .success)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func updateFloorImageUrl(_ url: String, floor: Int? = nil) async {
        let targetFloor = floor ?? currentFloor
        var doc = floorDoc()
        var cfg = doc.config(floor: targetFloor)
        cfg.imageUrl = url
        doc.setConfig(floor: targetFloor, cfg)
        do {
            try await persistDoc(doc)
            if await loadFloorPlan() { fitToken += 1 }
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 房子 CRUD

    func saveHouse(existing: ItemHouse?, name: String, address: String) async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            showToast("请填写房子名", style: .warning)
            return
        }
        do {
            let body = ItemHouseRequest(name: trimmed, address: address)
            if let existing {
                try await env.api.putVoid("/item/house/\(existing.id)", body: body)
            } else {
                let created: ItemHouse = try await env.api.post("/item/house", body: body)
                if currentHouseId == nil { currentHouseId = created.id }
            }
            await loadHousesOnly()
            showToast("操作成功", style: .success)
            if let createdHouse = currentHouse, createdHouse.id == currentHouseId {
                await loadFloorPlan()
            }
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func deleteHouse(_ house: ItemHouse) async {
        do {
            try await env.api.deleteVoid("/item/house/\(house.id)")
            showToast("操作成功", style: .success)
            if currentHouseId == house.id {
                currentHouseId = nil
                resetFloor()
                floorTouched = false
            }
            await loadInitial()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 房间 CRUD

    func saveRoom(existing: ItemRoom?, houseId: Int64?, name: String, floor: Int, note: String, geometry: String? = nil) async -> ItemRoom? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            showToast("请填写房间名", style: .warning)
            return nil
        }
        if existing == nil && houseId == nil {
            showToast("请选择房子", style: .warning)
            return nil
        }
        do {
            var saved: ItemRoom
            if let existing {
                try await env.api.putVoid("/item/room/\(existing.id)", body: ItemRoomRequest(houseId: existing.houseId, name: trimmed, floor: floor, note: note))
                saved = existing
                saved.name = trimmed
                saved.floor = floor
                saved.note = note
            } else {
                let req = ItemRoomRequest(houseId: houseId, name: trimmed, floor: floor, note: note)
                saved = try await env.api.post("/item/room", body: req)
            }
            if let geometry, !geometry.isEmpty, geometry != "[]" {
                try await env.api.putVoid("/item/room/\(saved.id)/geometry", body: ItemRoomGeometryRequest(geometry: geometry))
                saved.geometry = geometry
            }
            showToast("操作成功", style: .success)
            await loadAllRooms()
            await loadHousesOnly()
            await loadFloorPlan()
            return saved
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    func deleteRoom(_ room: ItemRoom) async {
        do {
            try await env.api.deleteVoid("/item/room/\(room.id)")
            showToast("操作成功", style: .success)
            if selectedRoomId == room.id { selectedRoomId = nil }
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func updateRoomFloor(_ roomId: Int64, floor: Int) async {
        guard let room = allRooms.first(where: { $0.id == roomId }) ?? floorPlan?.safeRooms.first(where: { $0.id == roomId }) else { return }
        do {
            try await env.api.putVoid("/item/room/\(roomId)", body: ItemRoomRequest(houseId: room.houseId, name: room.name, floor: floor, note: room.note))
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func renameRoom(_ roomId: Int64, to name: String) async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        guard let room = floorPlan?.safeRooms.first(where: { $0.id == roomId }) ?? allRooms.first(where: { $0.id == roomId }) else { return }
        if trimmed == room.displayName { return }
        do {
            try await env.api.putVoid("/item/room/\(roomId)", body: ItemRoomRequest(houseId: room.houseId, name: trimmed, floor: room.floorValue, note: room.note))
            await refreshListsAfterMutation()
            showToast("操作成功", style: .success)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 家具 CRUD

    func saveFurniture(existing: ItemFurniture?, roomId: Int64?, name: String, type: String, note: String) async -> ItemFurniture? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            showToast("请填写家具名", style: .warning)
            return nil
        }
        do {
            var saved: ItemFurniture
            if let existing {
                try await env.api.putVoid("/item/furniture/\(existing.id)", body: ItemFurnitureRequest(
                    roomId: roomId, name: trimmed, type: type, note: note,
                    x: existing.x, y: existing.y, w: existing.w, h: existing.h
                ))
                saved = existing
                saved.roomId = roomId
                saved.name = trimmed
                saved.type = type
                saved.note = note
            } else {
                let req = ItemFurnitureRequest(roomId: roomId, name: trimmed, type: type, note: note)
                saved = try await env.api.post("/item/furniture", body: req)
            }
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
            return saved
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    func renameFurniture(_ id: Int64, to name: String) async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        guard let f = floorPlan?.safeFurnitures.first(where: { $0.id == id }) ?? allFurnitures.first(where: { $0.id == id }) else { return }
        if trimmed == f.displayName { return }
        do {
            try await env.api.putVoid("/item/furniture/\(id)", body: ItemFurnitureRequest(
                roomId: f.roomId, name: trimmed, type: f.type, note: f.note, x: f.x, y: f.y, w: f.w, h: f.h
            ))
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func deleteFurniture(_ furniture: ItemFurniture) async {
        do {
            try await env.api.deleteVoid("/item/furniture/\(furniture.id)")
            showToast("操作成功", style: .success)
            if selectedFurnitureId == furniture.id { selectedFurnitureId = nil }
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func unplaceFurniture(_ furniture: ItemFurniture) async {
        do {
            try await env.api.putVoid("/item/furniture/\(furniture.id)/unplace", body: ItemFurnitureRequest(roomId: nil, name: furniture.name, type: furniture.type, note: furniture.note, x: furniture.x, y: furniture.y, w: furniture.w, h: furniture.h))
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func placeLibraryFurniture(_ f: ItemFurniture, roomId: Int64, x: Double, y: Double) async {
        do {
            try await env.api.putVoid("/item/furniture/\(f.id)", body: ItemFurnitureRequest(
                roomId: roomId, name: f.name, type: f.type, note: f.note,
                x: x - 100, y: y - 50, w: 200, h: 100
            ))
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func placePending(at point: CGPoint) async {
        let targetRoom = (floorPlan?.safeRooms ?? []).first { room in
            ItemGeometry.pointInPoly(point, ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG))
        }
        if let type = pendingPresetType {
            pendingPresetType = nil
            pendingLibraryFurnitureId = nil
            guard let targetRoom else {
                showToast("请把家具放进房间内", style: .warning)
                return
            }
            await createFurnitureFromPreset(type: type, roomId: targetRoom.id, center: point)
            return
        }
        if let fid = pendingLibraryFurnitureId, let f = allFurnitures.first(where: { $0.id == fid }) {
            pendingPresetType = nil
            pendingLibraryFurnitureId = nil
            guard let targetRoom else {
                showToast("请把家具放进房间内", style: .warning)
                return
            }
            await placeLibraryFurniture(f, roomId: targetRoom.id, x: Double(point.x), y: Double(point.y))
        }
    }

    func createFurnitureFromPreset(type: String, roomId: Int64?, center: CGPoint) async {
        guard let roomId else {
            showToast("请先画一个房间再摆放家具", style: .warning)
            return
        }
        let size = ItemDict.presetSize(type)
        let seq = allFurnitures.filter { $0.type == type }.count + 1
        do {
            let req = ItemFurnitureRequest(
                roomId: roomId, name: "\(type)\(seq)", type: type, note: "",
                x: Double(center.x - size.width / 2), y: Double(center.y - size.height / 2),
                w: Double(size.width), h: Double(size.height)
            )
            let _: ItemFurniture = try await env.api.post("/item/furniture", body: req)
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 物品 CRUD

    func saveItem(id: Int64?, body: ItemSaveRequest) async -> Int64? {
        do {
            let itemId: Int64?
            if let id {
                try await env.api.putVoid("/item/\(id)", body: body)
                itemId = id
            } else {
                let resp: ItemIdResponse = try await env.api.post("/item", body: body)
                itemId = resp.id
            }
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
            return itemId
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    func deleteItem(id: Int64) async {
        do {
            try await env.api.deleteVoid("/item/\(id)")
            showToast("操作成功", style: .success)
            await loadItems()
            await loadFloorPlan()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    func batchAssignFurniture(ids: [Int64], furnitureId: Int64?) async -> Bool {
        let writable = Set(items.filter { canModify($0) }.map { $0.id })
        guard !ids.isEmpty, Set(ids).isSubset(of: writable) else {
            showToast("所选物品包含只读条目，请重新选择", style: .warning)
            return false
        }
        do {
            try await env.api.putVoid("/item/batch/furniture", body: ItemBatchFurnitureRequest(ids: ids, furnitureId: furnitureId))
            showToast("操作成功", style: .success)
            await refreshListsAfterMutation()
            return true
        } catch {
            showToast(apiMessage(error), style: .error)
            return false
        }
    }

    func toggleSelectMode() {
        selectMode.toggle()
        if !selectMode { selectedIds.removeAll() }
    }

    func togglePick(_ id: Int64) {
        guard let row = itemById(id), canModify(row) else { return }
        if selectedIds.contains(id) { selectedIds.remove(id) } else { selectedIds.insert(id) }
    }

    func itemById(_ id: Int64) -> ItemRow? {
        items.first(where: { $0.id == id })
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
        do {
            let families: [ItemFamilyBrief] = try await env.api.get("/auth/families")
            let current = env.session.user?.familyId
            state.candidates = families.filter { $0.familyId != current }
            let shares: [ItemHouseShare] = try await env.api.get("/item/house/\(houseId)/shares")
            state.checked = Set(shares.map { $0.familyId })
            state.loaded = true
        } catch {
            state.errorText = apiMessage(error)
        }
        return state
    }

    func saveHouseShares(houseId: Int64, familyIds: [Int64]) async -> Bool {
        do {
            try await env.api.putVoid("/item/house/\(houseId)/shares", body: ItemHouseSharesRequest(familyIds: familyIds))
            showToast("操作成功", style: .success)
            await loadHousesOnly()
            return true
        } catch {
            showToast(apiMessage(error), style: .error)
            return false
        }
    }

    // MARK: - 物品图片 / 语音 / AI

    func uploadImage(data: Data, filename: String = "item.jpg", mimeType: String = "image/jpeg") async -> String? {
        do {
            let resp: ItemUploadResponse = try await env.api.upload(
                "/file/upload",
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

    func aiPut(text: String) async -> String? {
        do {
            let resp: ItemAiPutResponse = try await env.api.post("/item/ai/put", body: ItemAiPutRequest(text: text))
            await refreshListsAfterMutation()
            return resp.reply ?? ""
        } catch {
            showToast(apiMessage(error), style: .error)
            return nil
        }
    }

    // MARK: - 搜索(关键词 + AI 兜底)

    func search() async {
        guard isLoggedIn else { return }
        let query = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            clearSearch()
            return
        }
        searchSeq += 1
        let seq = searchSeq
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
                if let r: ItemAiFindResponse = try? await env.api.post("/item/ai/find", body: ItemAiTextRequest(query: query)) {
                    rows = r.matches ?? []
                    if !rows.isEmpty { searchSource = "ai" }
                }
                guard seq == searchSeq else { return }
            }
            searchResults = rows
            searched = true
            if !rows.isEmpty {
                await autoSwitchToHits()
                if seq == searchSeq && floorReady { focusFirstHit() }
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

    func clearSearch() {
        focusedItemId = nil
        selectedFloorItemId = nil
        searchSeq += 1
        searchBusy = false
        aiSearching = false
        searchError = false
        keyword = ""
        searchResults = []
        searched = false
        searchSource = ""
    }

    private func autoSwitchToHits() async {
        let hits = searchResults.filter { $0.houseId != nil && $0.floor != nil }
        guard let first = hits.first, let targetHouse = first.houseId else { return }
        floorTouched = true
        let floorsWithHits = Array(Set(hits.filter { $0.houseId == targetHouse }.compactMap { $0.floor }))
        guard !floorsWithHits.isEmpty else { return }
        let targetFloor = floorsWithHits.contains(1) ? 1 : (floorsWithHits.max() ?? 1)
        if currentHouseId == targetHouse {
            if currentFloor != targetFloor {
                currentFloor = targetFloor
                await loadFloorPlan()
            }
            return
        }
        currentHouseId = targetHouse
        currentFloor = targetFloor
        await loadFloorPlan()
    }

    private func focusFirstHit() {
        guard let hit = searchResults.first(where: {
            $0.houseId == currentHouseId && ($0.floor ?? currentFloor) == currentFloor
        }) else { return }
        focusedItemId = hit.id
        focusToken += 1
    }

    func locateItem(_ row: ItemRow) async {
        guard let houseId = row.houseId else { return }
        floorTouched = true
        currentHouseId = houseId
        currentFloor = row.floor ?? 1
        guard await loadFloorPlan() else { return }
        selectedFurnitureId = row.furnitureId
        focusedItemId = row.id
        focusToken += 1
    }

    // MARK: - 户型图几何保存与撤销

    private func pushUndo(_ entry: ItemUndoEntry) {
        undoStack.append(entry)
        if undoStack.count > 50 { undoStack.removeFirst() }
    }

    var canUndo: Bool { !undoStack.isEmpty }

    func saveRoomGeometry(roomId: Int64, points: [CGPoint]) async throws {
        let geometry = ItemGeometry.encodeCG(points)
        let room = floorPlan?.safeRooms.first(where: { $0.id == roomId })
        let prev = lastRoomGeom[roomId] ?? room?.geometry
        pushUndo(.room(roomId, prev))
        lastRoomGeom[roomId] = geometry
        try await env.api.putVoid("/item/room/\(roomId)/geometry", body: ItemRoomGeometryRequest(geometry: geometry))
        if let idx = floorPlan?.rooms?.firstIndex(where: { $0.id == roomId }) {
            floorPlan?.rooms?[idx].geometry = geometry
        }
        if let idx = allRooms.firstIndex(where: { $0.id == roomId }) {
            allRooms[idx].geometry = geometry
        }
    }

    func saveRoomsBatch(_ changes: [(id: Int64, points: [CGPoint])]) async throws {
        var entries: [(Int64, String?)] = []
        for ch in changes {
            let geometry = ItemGeometry.encodeCG(ch.points)
            let room = floorPlan?.safeRooms.first(where: { $0.id == ch.id })
            let prev = lastRoomGeom[ch.id] ?? room?.geometry
            entries.append((ch.id, prev))
        }
        pushUndo(.rooms(entries))
        for ch in changes {
            let geometry = ItemGeometry.encodeCG(ch.points)
            lastRoomGeom[ch.id] = geometry
            if let idx = floorPlan?.rooms?.firstIndex(where: { $0.id == ch.id }) {
                floorPlan?.rooms?[idx].geometry = geometry
            }
            if let idx = allRooms.firstIndex(where: { $0.id == ch.id }) {
                allRooms[idx].geometry = geometry
            }
        }
        for ch in changes {
            try await env.api.putVoid("/item/room/\(ch.id)/geometry", body: ItemRoomGeometryRequest(geometry: ItemGeometry.encodeCG(ch.points)))
        }
    }

    func saveFurnitureGeometry(id: Int64, x: Double, y: Double, w: Double, h: Double, roomId: Int64?, type: String?, pushUndo: Bool = true) async throws {
        let f = floorPlan?.safeFurnitures.first(where: { $0.id == id }) ?? allFurnitures.first(where: { $0.id == id })
        if pushUndo, let f {
            self.pushUndo(.furniture(id, ItemFurnitureGeometryRequest(
                x: f.x ?? 0, y: f.y ?? 0, w: f.w ?? 0, h: f.h ?? 0, roomId: f.roomId, type: f.type
            )))
        }
        let body = ItemFurnitureGeometryRequest(x: x, y: y, w: w, h: h, roomId: roomId, type: type)
        try await env.api.putVoid("/item/furniture/\(id)/geometry", body: body)
        if let idx = floorPlan?.furnitures?.firstIndex(where: { $0.id == id }) {
            floorPlan?.furnitures?[idx].x = x
            floorPlan?.furnitures?[idx].y = y
            floorPlan?.furnitures?[idx].w = w
            floorPlan?.furnitures?[idx].h = h
            if let roomId { floorPlan?.furnitures?[idx].roomId = roomId }
            if let type { floorPlan?.furnitures?[idx].type = type }
        }
        if let idx = allFurnitures.firstIndex(where: { $0.id == id }) {
            allFurnitures[idx].x = x
            allFurnitures[idx].y = y
            allFurnitures[idx].w = w
            allFurnitures[idx].h = h
            if let roomId { allFurnitures[idx].roomId = roomId }
            if let type { allFurnitures[idx].type = type }
        }
    }

    func saveItemPlace(id: Int64, relX: Double, relY: Double, pushUndo: Bool = true) async throws {
        let current = floorPlan?.safeItems.first(where: { $0.id == id })
        if pushUndo, let current {
            self.pushUndo(.item(id, ItemPlaceRequest(relX: current.relX ?? 0.5, relY: current.relY ?? 0.5)))
        }
        try await env.api.putVoid("/item/\(id)/place", body: ItemPlaceRequest(relX: relX, relY: relY))
        if let idx = floorPlan?.items?.firstIndex(where: { $0.id == id }) {
            floorPlan?.items?[idx].relX = relX
            floorPlan?.items?[idx].relY = relY
        }
    }

    func undo() async {
        guard let entry = undoStack.popLast() else {
            showToast("没有可撤销的操作", style: .normal)
            return
        }
        do {
            switch entry {
            case .room(let id, let prev):
                let geom = prev ?? "[]"
                try await env.api.putVoid("/item/room/\(id)/geometry", body: ItemRoomGeometryRequest(geometry: geom))
                lastRoomGeom[id] = geom
            case .rooms(let items):
                for item in items where item.1 != nil {
                    try await env.api.putVoid("/item/room/\(item.0)/geometry", body: ItemRoomGeometryRequest(geometry: item.1!))
                    lastRoomGeom[item.0] = item.1
                }
            case .furniture(let id, let data):
                try await env.api.putVoid("/item/furniture/\(id)/geometry", body: data)
            case .item(let id, let data):
                try await env.api.putVoid("/item/\(id)/place", body: data)
            }
            await loadFloorPlan()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    /// 编辑边长并联动共享墙角。
    func editEdgeLength(roomId: Int64, edgeIdx: Int, meters: Double) async {
        guard meters > 0, let fp = floorPlan, let room = fp.safeRooms.first(where: { $0.id == roomId }) else { return }
        let poly = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
        guard poly.count >= 3, edgeIdx >= 0, edgeIdx < poly.count else { return }
        let a = poly[edgeIdx]
        let bIdx = (edgeIdx + 1) % poly.count
        let b = poly[bIdx]
        let px = CGFloat(meters) * CGFloat(floorScale)
        let len = hypot(b.x - a.x, b.y - a.y)
        guard len > 0 else { return }
        let nb = CGPoint(x: a.x + (b.x - a.x) / len * px, y: a.y + (b.y - a.y) / len * px)
        var changes: [(id: Int64, points: [CGPoint])] = []
        var first = poly
        first[bIdx] = nb
        changes.append((room.id, first))
        for r in fp.safeRooms where r.id != roomId {
            let rp = ItemGeometry.parse(r.geometry).map(ItemGeometry.toCG)
            guard rp.contains(where: { ItemGeometry.sameCG($0, b) }) else { continue }
            let np = rp.map { ItemGeometry.sameCG($0, b) ? nb : $0 }
            changes.append((r.id, np))
        }
        do {
            if changes.count > 1 {
                try await saveRoomsBatch(changes)
            } else {
                try await saveRoomGeometry(roomId: roomId, points: first)
            }
            showToast("操作成功", style: .success)
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    /// 裁剪房间:创建两个新房间、迁移家具与散放物品、删除原房间。
    func cutRoom(roomId: Int64, iA: Int, pA: CGPoint, iB: Int, pB: CGPoint) async {
        guard let fp = floorPlan, let room = fp.safeRooms.first(where: { $0.id == roomId }) else { return }
        let poly = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
        guard poly.count >= 3 else { return }
        let parts = ItemGeometry.splitPoly(poly, iA: iA, pA: pA, iB: iB, pB: pB)
        guard parts.count == 2, parts[0].count >= 3, parts[1].count >= 3 else {
            showToast("无法这样裁剪房间", style: .warning)
            return
        }
        guard let houseId = room.houseId ?? currentHouseId else { return }
        let baseName = room.displayName
        let name1 = nextRoomName(baseName: baseName, seq: 1)
        let name2 = nextRoomName(baseName: baseName, seq: 2)
        let sourceBBox = ItemGeometry.polyBBox(poly)
        do {
            let r1: ItemRoom = try await env.api.post("/item/room", body: ItemRoomRequest(houseId: houseId, name: name1, floor: room.floorValue, note: room.note))
            let r2: ItemRoom = try await env.api.post("/item/room", body: ItemRoomRequest(houseId: houseId, name: name2, floor: room.floorValue, note: room.note))
            try await env.api.putVoid("/item/room/\(r1.id)/geometry", body: ItemRoomGeometryRequest(geometry: ItemGeometry.encodeCG(parts[0])))
            try await env.api.putVoid("/item/room/\(r2.id)/geometry", body: ItemRoomGeometryRequest(geometry: ItemGeometry.encodeCG(parts[1])))
            for f in fp.safeFurnitures where f.roomId == roomId && f.x != nil && f.y != nil {
                let center = CGPoint(x: (f.x ?? 0) + (f.w ?? 0) / 2, y: (f.y ?? 0) + (f.h ?? 0) / 2)
                let target = ItemGeometry.pointInPoly(center, parts[0]) ? r1.id : r2.id
                try await env.api.putVoid("/item/furniture/\(f.id)", body: ItemFurnitureRequest(
                    roomId: target, name: f.name, type: f.type, note: f.note, x: f.x, y: f.y, w: f.w, h: f.h
                ))
            }
            for it in fp.safeItems where it.roomId == roomId && it.furnitureId == nil {
                let ax = sourceBBox.minX + CGFloat(it.relX ?? 0.5) * sourceBBox.width
                let ay = sourceBBox.minY + CGFloat(it.relY ?? 0.5) * sourceBBox.height
                let targetParts = ItemGeometry.pointInPoly(CGPoint(x: ax, y: ay), parts[0]) ? (parts[0], r1.id) : (parts[1], r2.id)
                let tb = ItemGeometry.polyBBox(targetParts.0)
                let relX = Double(max(0, min(1, (ax - tb.minX) / max(tb.width, 1))))
                let relY = Double(max(0, min(1, (ay - tb.minY) / max(tb.height, 1))))
                try await env.api.putVoid("/item/\(it.id)", body: itemMoveBody(it, roomId: targetParts.1, relX: relX, relY: relY))
            }
            try await env.api.deleteVoid("/item/room/\(roomId)")
            showToast("操作成功", style: .success)
            tool = .select
            selectedRoomId = nil
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }

    private func nextRoomName(baseName: String, seq: Int) -> String {
        var n = seq
        let names = Set(allRooms.map { $0.displayName } + (floorPlan?.safeRooms ?? []).map { $0.displayName })
        while names.contains("\(baseName)\(n)") { n += 1 }
        return "\(baseName)\(n)"
    }

    private func itemMoveBody(_ it: ItemFloorItem, roomId: Int64, relX: Double, relY: Double) -> ItemSaveRequest {
        ItemSaveRequest(
            furnitureId: it.furnitureId, roomId: roomId, name: it.name, aliases: it.aliases,
            position: it.position, imageUrl: it.imageUrl, type: it.type, quantity: it.quantity,
            unit: it.unit, note: it.note, storedAt: it.storedAt, shelfLife: it.shelfLife,
            shelfLifeUnit: it.shelfLifeUnit, relX: relX, relY: relY, visibility: it.visibility
        )
    }

    func glueRooms(roomAId: Int64, roomBId: Int64) async {
        guard let fp = floorPlan, let A = fp.safeRooms.first(where: { $0.id == roomAId }), let B = fp.safeRooms.first(where: { $0.id == roomBId }) else { return }
        let polyA = ItemGeometry.parse(A.geometry).map(ItemGeometry.toCG)
        let polyB = ItemGeometry.parse(B.geometry).map(ItemGeometry.toCG)
        guard let merged = ItemGeometry.mergePolys(polyA, polyB) else {
            showToast("这两个房间没有贴合的边，无法粘合", style: .warning)
            return
        }
        let bboxB = ItemGeometry.polyBBox(polyB)
        let mergedBBox = ItemGeometry.polyBBox(merged)
        do {
            for f in fp.safeFurnitures where f.roomId == roomBId && f.x != nil {
                try await env.api.putVoid("/item/furniture/\(f.id)", body: ItemFurnitureRequest(
                    roomId: roomAId, name: f.name, type: f.type, note: f.note, x: f.x, y: f.y, w: f.w, h: f.h
                ))
            }
            for it in fp.safeItems where it.roomId == roomBId && it.furnitureId == nil {
                let ax = bboxB.minX + CGFloat(it.relX ?? 0.5) * bboxB.width
                let ay = bboxB.minY + CGFloat(it.relY ?? 0.5) * bboxB.height
                let relX = Double(max(0, min(1, (ax - mergedBBox.minX) / max(mergedBBox.width, 1))))
                let relY = Double(max(0, min(1, (ay - mergedBBox.minY) / max(mergedBBox.height, 1))))
                try await env.api.putVoid("/item/\(it.id)", body: itemMoveBody(it, roomId: roomAId, relX: relX, relY: relY))
            }
            try await env.api.putVoid("/item/room/\(roomAId)", body: ItemRoomRequest(
                houseId: A.houseId, name: "\(A.displayName)-\(B.displayName)", floor: A.floorValue, note: A.note
            ))
            try await env.api.putVoid("/item/room/\(roomAId)/geometry", body: ItemRoomGeometryRequest(geometry: ItemGeometry.encodeCG(merged)))
            try await env.api.deleteVoid("/item/room/\(roomBId)")
            showToast("操作成功", style: .success)
            tool = .select
            selectedRoomId = nil
            await refreshListsAfterMutation()
        } catch {
            showToast(apiMessage(error), style: .error)
        }
    }
}
