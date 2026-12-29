import Foundation
import CoreGraphics

struct ItemInspection: Identifiable {
    let id = UUID()
    let room: Int64
    var edge: Int?
    var vertex: Int?
}

struct ItemPlacement: Identifiable {
    let id = UUID()
    var furniture: ItemFurniture?
    var name: String
    var type: String
    var room: Int64
    var box: CGRect
    var versions: [Int64: Int64]
    var candidates: [Int64] = []
    var rotation: Int?
    var orientation: Int { rotation ?? furniture?.rotation ?? 0 }
}

struct ItemPlacementSeed {
    let source: ItemPlacement
    let metres: CGSize
}

struct ItemReshape: Identifiable {
    let id = UUID()
    let input: [ItemRoom]
    let targets: [[CGPoint]]
    let preview: ItemImpact
    let versions: [Int64: Int64]
}

struct ItemGeometrySnapshot {
    var rooms: [ItemFields] = []
    var furniture: [ItemFields] = []
    var pins: [ItemFields] = []
    func body(_ house: Int64, floor: Int) -> ItemFields {
        ItemFields(["houseId": house, "floor": floor, "rooms": rooms, "furnitures": furniture, "pins": pins])
    }
}

enum ItemAdjustment {
    case geometry(ItemGeometrySnapshot, ItemGeometrySnapshot)
    case pin(Int64, ItemPoint?, ItemPoint?)
}

struct ItemWallReview {
    let source: Int64
    let original: RoomOutlines
    let linked: ItemPlanEdit
    let alone: ItemPlanEdit
    let detached: Bool
}

extension ItemStore {
    var outlines: RoomOutlines {
        var shapes = RoomOutlines()
        for room in floorPlan?.safeRooms ?? [] {
            let path = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
            if path.count >= 3 { shapes[room.id] = path }
        }
        return shapes
    }

    var hasDraft: Bool {
        sketch.hasDraft || placement != nil || template != nil || pendingPresetType != nil
            || pendingLibraryFurnitureId != nil
    }
    var viewKey: String { "\(currentHouseId ?? 0):\(currentFloor)" }

    func discardIfNeeded() async -> Bool {
        guard !writing, !refreshing, !checking else { return false }
        if hasDraft {
            guard await ask("放弃当前草稿？", "已保存的房间和物品不会改变。", button: "放弃") else { return false }
        }
        clearDraft()
        return true
    }

    func clearDraft() {
        sketch.clear()
        template = nil
        drawTarget = nil
        pendingPresetType = nil
        pendingLibraryFurnitureId = nil
        pendingFurniture = nil
        placement = nil
    }

    func clearHistory() { undoStack.removeAll(); redoStack.removeAll() }
    var canUndo: Bool {
        !writing && !refreshing && (sketch.canUndo || (!sketch.hasDraft && (!undoStack.isEmpty || undoUntil != nil)))
    }
    var canRedo: Bool { !writing && !refreshing && (sketch.hasDraft ? !sketch.redo.isEmpty : !redoStack.isEmpty) }
    func remember(_ entry: ItemAdjustment) {
        undoStack.append(entry)
        if undoStack.count > 50 { undoStack.removeFirst() }
        redoStack.removeAll()
    }

    func undo(redo: Bool = false) async {
        if sketch.hasDraft { sketch.step(redo); return }
        guard !writing, !refreshing, let house = currentHouseId, floorReady else { return }
        let key = viewKey
        do {
            if let entry = (redo ? redoStack : undoStack).last {
                switch entry {
                case let .geometry(old, new):
                    let body = (redo ? new : old).body(house, floor: currentFloor)
                    try await write("/item/floor-plan/geometry", body, house: house)
                case let .pin(id, old, new):
                    guard let row = floorPlan?.safeItems.first(where: { $0.id == id }),
                        let version = row.locationVersion, row.confirmedPin == (redo ? old : new) else {
                        clearHistory()
                        throw ItemIssue("位置已更新，请按最新结果操作")
                    }
                    var move = ItemFields(["id": id, "expectedLocationVersion": version])
                    if let p = redo ? new : old {
                        move["markSource"] = "MANUAL"
                        move["relX"] = p.x
                        move["relY"] = p.y
                    } else {
                        move["markSource"] = "NONE"
                    }
                    try await write("/item/locations", ItemFields(["items": [move]]), house: house)
                }
                guard await reloadAfterWrite(history: true), viewKey == key else { return }
                if redo {
                    _ = redoStack.popLast(); undoStack.append(entry)
                } else {
                    _ = undoStack.popLast(); redoStack.append(entry)
                }
            } else if !redo, let receipt = floorPlan?.undo, let end = undoUntil, Date() < end {
                guard await ask("撤销上次拆分或合并", "将恢复原房间与物品归属，此操作不能重做。", button: "撤销") else { return }
                try await write("/item/operations/\(receipt.requestId)/undo", ItemFields(), house: house, method: .post)
                await reloadAfterWrite()
            }
        } catch { handleItemError(error) }
    }

    private func furnitureFields(_ id: Int64, room: Int64, box: CGRect, rotation: Int?) -> ItemFields {
        ItemFields(["id": id, "roomId": room, "x": box.minX, "y": box.minY, "w": box.width, "h": box.height,
                    "rotation": rotation ?? 0])
    }

    private func snapshot(_ plan: ItemFloorPlanResponse, rooms: Set<Int64>, furniture: Set<Int64>) -> ItemGeometrySnapshot {
        var result = ItemGeometrySnapshot()
        for room in plan.safeRooms where rooms.contains(room.id) {
            if let shape = room.geometry { result.rooms.append(ItemFields(["id": room.id, "geometry": shape])) }
        }
        for f in plan.safeFurnitures where furniture.contains(f.id) {
            if let box = f.box, let room = f.roomId { result.furniture.append(furnitureFields(f.id, room: room, box: box, rotation: f.rotation)) }
        }
        for item in plan.safeItems where item.furnitureId == nil && item.markSource == "MANUAL" {
            if let room = item.roomId, rooms.contains(room), let x = item.relX, let y = item.relY {
                result.pins.append(ItemFields(["id": item.id, "roomId": room, "relX": x, "relY": y]))
            }
        }
        return result
    }

    private func commitGeometry(
        _ change: ItemGeometrySnapshot, rooms: Set<Int64>, furniture: Set<Int64>,
        review: String? = nil, expected: [Int64: Int64]? = nil
    ) async throws {
        guard let plan = floorPlan, floorReady, let house = currentHouseId else { throw ItemIssue("请先读取楼层") }
        let old = snapshot(plan, rooms: rooms, furniture: furniture)
        let before = expected ?? versions
        let key = viewKey
        if let review, !(await ask("核对本次调整", review, button: "应用")) { throw CancellationError() }
        guard viewKey == key else { throw CancellationError() }
        try await write("/item/floor-plan/geometry", change.body(house, floor: currentFloor), house: house, expected: before)
        guard await reloadAfterWrite(history: true), key == viewKey, let fresh = floorPlan else { return }
        let new = snapshot(fresh, rooms: rooms, furniture: furniture)
        remember(.geometry(old, new))
    }

    @discardableResult
    func adjustRoom(_ id: Int64, shape: [CGPoint], isolated: Bool = false, moving: Bool = false,
                    normalOnly: Bool = false) async -> Bool {
        let source = outlines
        var edit = ItemGeometry.edit(source, id: id, after: shape, isolated: isolated || moving,normalOnly: normalOnly)
        let key = viewKey, before = versions
        var reviewed = false
        if !moving, !edit.review.isEmpty, source[id]?.count == shape.count {
            let linked = ItemGeometry.edit(source, id: id, after: shape, normalOnly: normalOnly, connectSections: true)
            if linked.changes.count > 1 || !linked.valid {
                let alone = ItemGeometry.edit(source, id: id, after: shape, isolated: true, normalOnly: normalOnly)
                let junction = ItemWallReview(source: id, original: source, linked: linked, alone: alone, detached: isolated)
                let decision = await decide("核对相邻房间", "", button: "应用", junction: junction)
                guard decision != .cancel, key == viewKey, before == versions, floorReady else { return false }
                reviewed = true
                edit = decision == .apply ? linked : alone
            }
        }
        guard edit.valid, let old = source[id]?.first, let start = shape.first else {
            showToast("轮廓自交、反向或边长过短，请调整后再试", style: .warning); return false
        }
        let changed = edit.changes.filter { source[$0.key] != $0.value }
        if changed.isEmpty { return true }
        var change = ItemGeometrySnapshot()
        for (rid, points) in changed {
            change.rooms.append(ItemFields(["id": rid, "geometry": ItemGeometry.encodeCG(points)]))
        }
        var furniture = Set<Int64>()
        var outside = [ItemFurniture]()
        for f in floorPlan?.safeFurnitures ?? [] {
            guard let rid = f.roomId, let newShape = changed[rid], var rect = f.box else { continue }
            if moving && rid == id {
                rect = rect.offsetBy(dx: start.x - old.x, dy: start.y - old.y)
                change.furniture.append(furnitureFields(f.id, room: rid, box: rect, rotation: f.rotation))
                furniture.insert(f.id)
            }
            if let previous = f.box, let original = source[rid], ItemGeometry.fits(previous, original),
                !ItemGeometry.fits(rect, newShape) { outside.append(f) }
        }
        var notes = [String]()
        if !edit.review.isEmpty { notes.append("存在部分共边、分离或多房相接，请核对相邻轮廓。") }
        if !edit.overlaps.isEmpty { notes.append("房间内部将发生重叠。") }
        if let first = outside.first {
            selectedFurnitureId = first.id
            showToast("请先移动越界家具 · " + outside.prefix(3).map(\.displayName).joined(separator: "、"), style: .warning)
            return false
        }
        if !notes.isEmpty {
            let affected = edit.review.union(edit.overlaps).union(changed.keys)
            notes.append(
                (floorPlan?.safeRooms ?? []).filter { affected.contains($0.id) }.map(\.displayName).joined(separator: "、"))
        }
        do {
            try await commitGeometry(
                change, rooms: Set(changed.keys), furniture: furniture,
                review: reviewed || notes.isEmpty ? nil : notes.joined(separator: "\n"), expected: before)
            return true
        } catch { handleItemError(error); return false }
    }

    func toggleFurnitureLock(_ id: Int64) {
        if lockedFurniture.remove(id) == nil { lockedFurniture.insert(id) }
    }

    /// 跨层重选只改变所见楼层。确认前不写入任何家具位置。
    func repick(_ draft: ItemPlacement, floor: Int, metres: CGSize) async {
        guard let house = currentHouseId, !writing, !refreshing, !checking,
            let version = draft.versions[house], version == versions[house]
        else {
            showToast("户型刚刚更新，请重新选择家具", style: .warning)
            return
        }
        clearDraft()
        if floor != currentFloor { await switchFloor(floor) }
        guard editMode, currentHouseId == house, currentFloor == floor, floorReady,
            version == versions[house]
        else {
            showToast("楼层加载失败或户型已更新，请重新选择家具", style: .warning)
            return
        }
        tool = .select
        pendingFurniture = ItemPlacementSeed(source: draft, metres: metres)
        pendingLibraryFurnitureId = draft.furniture?.id
        pendingPresetType = draft.furniture == nil ? draft.type : nil
    }

    func placePending(at point: CGPoint) {
        let matching = ItemGeometry.placementRooms(point, in: outlines)
        guard !matching.isEmpty else { showToast("请先点按房间内部", style: .warning); return }
        let f = allFurnitures.first { $0.id == pendingLibraryFurnitureId }
        if pendingLibraryFurnitureId != nil && f == nil {
            clearDraft()
            showToast("家具已不在列表中，请刷新后重试", style: .warning)
            return
        }
        guard let type = pendingPresetType ?? f?.type ?? (f == nil ? nil : "柜子") else { return }
        let seed = pendingFurniture
        let metres = seed?.metres ?? ItemGeometry.furnitureMetres(f, type: type, sourceScale: floorScale)
        let width = metres.width * floorScale, depth = metres.height * floorScale
        let rect = CGRect(x: point.x - width / 2, y: point.y - depth / 2, width: width, height: depth)
        placement = ItemPlacement(
            furniture: f, name: seed?.source.name ?? f?.displayName ?? type, type: type,
            room: matching.count == 1 ? matching[0] : 0, box: rect,
            versions: seed?.source.versions ?? versions, candidates: matching, rotation: seed?.source.orientation)
    }

    func editFurnitureOnMap(_ f: ItemFurniture) {
        guard let box = f.box, let room = f.roomId else {
            pendingLibraryFurnitureId = f.id; pendingPresetType = nil; tool = .select
            return
        }
        placement = ItemPlacement(
            furniture: f, name: f.displayName, type: f.type ?? "柜子", room: room, box: box, versions: versions)
    }

    func savePlacement(_ change: ItemPlacement) async -> Bool {
        if let f = change.furniture, lockedFurniture.contains(f.id) {
            showToast("请先解锁家具", style: .warning)
            return false
        }
        let rect = change.box
        guard let room = allRooms.first(where: { $0.id == change.room && $0.houseId == currentHouseId }),
            let house = room.houseId, ItemGeometry.fits(rect, ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG))
        else {
            showToast("家具需完整放在目标房间内", style: .warning); return false
        }
        do {
            var fields = ItemFields(["roomId": room.id, "x": rect.minX, "y": rect.minY, "w": rect.width, "h": rect.height, "rotation": change.orientation])
            if let f = change.furniture, f.hasGeometry, floorPlan?.safeFurnitures.contains(where: { $0.id == f.id }) == true,
                room.floorValue == currentFloor
            {
                let row = furnitureFields(f.id, room: room.id, box: rect, rotation: change.orientation)
                try await commitGeometry(
                    ItemGeometrySnapshot(furniture: [row]), rooms: [], furniture: [f.id],
                    review: f.roomId == room.id ? nil : "将\(f.displayName)与柜内物品移至\(room.displayName)",
                    expected: change.versions)
                selectedFurnitureId = f.id
            } else {
                if let f = change.furniture {
                    fields["action"] = "PLACE"
                    try await write("/item/furniture/\(f.id)/placement", fields, house: house, expected: change.versions)
                    selectedFurnitureId = f.id
                } else {
                    fields["name"] = change.name.trimmingCharacters(in: .whitespacesAndNewlines)
                    fields["type"] = change.type
                    selectedFurnitureId = try await write(
                        "/item/furniture", fields, house: house, method: .create, expected: change.versions)
                }
                if room.floorValue != currentFloor { currentFloor = room.floorValue; floorTouched = true }
                await reloadAfterWrite()
            }
            clearDraft()
            return true
        } catch { handleItemError(error); return false }
    }

    func cutRoom(roomId: Int64, iA: Int, pA: CGPoint, iB: Int, pB: CGPoint) async {
        guard let room = floorPlan?.safeRooms.first(where: { $0.id == roomId }), let p = outlines[roomId],
            ItemGeometry.cutPlanValid(p, iA, pA, iB, pB)
        else {
            showToast("裁剪线不能穿过顶点或跨出房间", style: .warning); return
        }
        let pieces = ItemGeometry.splitPoly(p, iA: iA, pA: pA, iB: iB, pB: pB)
        await reviewReshape([room], targets: pieces)
    }

    func glueRooms(roomAId: Int64, roomBId: Int64) async {
        guard let a = floorPlan?.safeRooms.first(where: { $0.id == roomAId }),
            let b = floorPlan?.safeRooms.first(where: { $0.id == roomBId }), a.id != b.id,
            let p = outlines[a.id], let q = outlines[b.id]
        else { return }
        let sameWinding = ItemGeometry.signedArea(p) * ItemGeometry.signedArea(q) > 0
        guard let merged = ItemGeometry.mergePolys(p, sameWinding ? q : Array(q.reversed())),
            ItemGeometry.badWall(merged) == nil
        else {
            showToast("没有可合并的贴合墙边", style: .warning); return
        }
        await reviewReshape([a, b], targets: [merged])
    }

    private func reviewReshape(_ rooms: [ItemRoom], targets: [[CGPoint]]) async {
        guard let house = currentHouseId, targets.allSatisfy({ ItemGeometry.badWall($0) == nil }) else { return }
        let known = versions
        let key = viewKey
        do {
            let impact = try await preview("RESHAPE", house: house, floor: currentFloor, roomIds: rooms.map(\.id))
            guard key == viewKey, known == versions else { return }
            reshape = ItemReshape(input: rooms, targets: targets, preview: impact, versions: known)
        } catch { handleItemError(error) }
    }

    func submitReshape(
        _ change: ItemReshape, retained: Int, names: [String], notes: [String],
        assignments: [String: Int]
    ) async -> Bool {
        guard let house = currentHouseId else { return false }
        let sources = retained == 1 && change.input.count == 2 ? Array(change.input.reversed()) : change.input
        let paths = retained == 1 && change.targets.count == 2 ? Array(change.targets.reversed()) : change.targets
        let original = sources.map { ItemFields(["id": $0.id, "geometry": $0.geometry ?? ""]) }
        let targets = paths.indices.map { i in
            ItemFields(["geometry": ItemGeometry.encodeCG(paths[i]), "name": names[i], "note": notes[i]])
        }
        let body = ItemFields([
            "houseId": house, "floor": currentFloor, "sources": original, "targets": targets,
            "previewId": change.preview.previewId, "assignments": assignments,
        ])
        do {
            try await write("/item/floor-plan/reshape", body, house: house, expected: change.versions)
            tool = .select
            selectedRoomId = sources.first?.id
            reshape = nil
            await reloadAfterWrite()
            return true
        } catch { handleItemError(error); return false }
    }
}
