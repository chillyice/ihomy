import Foundation
import CoreGraphics

enum ItemDecision: Sendable { case cancel, apply, alone }

struct ItemQuestion: Identifiable {
    let id: UUID
    let title: String
    let message: String
    let button: String
    let junction: ItemWallReview?
    let answer: CheckedContinuation<ItemDecision, Never>
}

extension APIError {
    var itemStatus: Int? {
        switch self {
        case .http(let code, _), .business(let code, _): return code
        default: return nil
        }
    }

    var unconfirmedWrite: Bool {
        switch self {
        case .http(let code, _): return code >= 500
        case .transport, .emptyData, .decoding: return true
        default: return false
        }
    }
}

enum ItemMethod { case create, post, put, delete }

extension ItemStore {
    var versions: [Int64: Int64] {
        var result: [Int64: Int64] = [:]
        for house in houses { result[house.id] = house.planVersion }
        if floorReady, let hid = currentHouseId, let value = floorPlan?.planVersion { result[hid] = value }
        return result
    }

    var canWritePlan: Bool {
        floorReady && floorPlan?.capabilities?.contains("ITEM_REQUEST_V1") == true && floorPlan?.planVersion != nil
    }

    func ask(_ title: String, _ detail: String, button: String = "继续") async -> Bool {
        await decide(title, detail, button: button) == .apply
    }

    func decide(_ title: String, _ detail: String, button: String, junction: ItemWallReview? = nil) async -> ItemDecision {
        guard question == nil, !Task.isCancelled else { return .cancel }
        let id = UUID()
        let result: ItemDecision = await withTaskCancellationHandler {
            await withCheckedContinuation { reply in
                question = ItemQuestion(id: id, title: title, message: detail, button: button, junction: junction, answer: reply)
            }
        } onCancel: { [weak self] in
            Task { @MainActor in self?.answer(false, id: id) }
        }
        return Task.isCancelled ? .cancel : result
    }

    func answer(_ yes: Bool, id: UUID? = nil, alone: Bool = false) {
        guard let q = question, id == nil || q.id == id else { return }
        question = nil
        q.answer.resume(returning: yes ? (alone ? .alone : .apply) : .cancel)
    }

    func handleItemError(_ error: Error) {
        guard !(error is CancellationError) else { return }
        showToast((error as? ItemIssue)?.message ?? apiMessage(error), style: .error)
    }

    func recheck() async {
        guard isLoggedIn, !checking, !writing, !loading else { return }
        checking = true
        defer { checking = false }
        let token = contentEpoch
        let previous = versions
        do {
            let current: [ItemHouse] = try await env.api.get("/item/house/list")
            guard token == contentEpoch, !writing, previous == versions else { return }
            if current.count != houses.count || current.contains(where: { $0.planVersion != previous[$0.id] }) {
                await invalidateItemContent()
                showToast("房屋或访问权限已更新，请按最新状态操作", style: .warning)
            }
        } catch {
            if let code = (error as? APIError)?.itemStatus, [401, 403, 404].contains(code) {
                await invalidateItemContent()
            } else {
                needsRefresh = true
                handleItemError(error)
            }
        }
    }

    func verifyBeforeWrite(_ house: Int64?, versions: [Int64: Int64]) throws {
        if checking || refreshing || writing || needsRefresh { throw ItemIssue("请先完成保存或刷新") }
        if houses.contains(where: { $0.planVersion == nil }) || (floorReady && !canWritePlan) {
            throw ItemIssue("当前服务仅支持查看，请升级后编辑")
        }
        if let house, versions[house] == nil { throw ItemIssue("请先读取房屋版本") }
    }

    /// 发出的 UUID 和参数一起冻结。超时先查回执，确认重试也只使用原请求。
    @discardableResult
    func write(
        _ path: String, _ fields: ItemFields, house: Int64? = nil,
        method: ItemMethod = .put, expected: [Int64: Int64]? = nil, sources: Set<Int64> = []
    ) async throws -> Int64? {
        let known = expected ?? versions
        try verifyBeforeWrite(house, versions: known)
        let id = UUID().uuidString.lowercased()
        let single = path.hasSuffix("/floor-plan/geometry") || path.hasSuffix("/floor-plan/reshape")
        let affected = known.filter { $0.key == house || sources.contains($0.key) }
        let frozen = fields.versioned(id, house: house, versions: affected, single: single)
        let session = env.session.sessionGeneration
        let epoch = contentEpoch
        let end = Date().addingTimeInterval(86400)
        writing = true
        defer { writing = false }
        do {
            while session == env.session.sessionGeneration && epoch == contentEpoch && Date() < end {
                try Task.checkCancellation()
                do {
                    switch method {
                    case .create:
                        let result: ItemIdResponse = try await env.api.post(path, body: frozen)
                        guard let key = result.id else { throw APIError.emptyData }
                        return key
                    case .put: try await env.api.putVoid(path, body: frozen)
                    case .post: try await env.api.postVoid(path, body: frozen)
                    case .delete: try await env.api.deleteVoid(path, body: frozen)
                    }
                    return nil
                } catch let failure as APIError where failure.unconfirmedWrite {
                    do {
                        let found: ItemReceipt = try await env.api.get("/item/operations/\(id)")
                        if found.status == "SAVED" || found.status == "UNDONE" { return found.resultId }
                    } catch let denied as APIError where denied.itemStatus == 401 || denied.itemStatus == 403 {
                        throw denied
                    } catch {
                        // 查不到回执时，原事务仍有可能在执行。
                    }
                    guard epoch == contentEpoch, session == env.session.sessionGeneration,
                        await ask("暂未确认保存结果", "用原请求再次核对，不会重复创建。", button: "重新核对")
                    else {
                        needsRefresh = true
                        throw CancellationError()
                    }
                }
            }
            throw ItemIssue("本次操作已失效，请重新读取")
        } catch let failure as APIError {
            if let code = failure.itemStatus, [401, 403, 404, 409].contains(code) { await invalidateItemContent() }
            throw failure
        }
    }

    func preview(
        _ action: String, house: Int64, floor: Int, roomIds: [Int64] = [],
        target: Int? = nil, furniture: Int64? = nil
    ) async throws -> ItemImpact {
        try verifyBeforeWrite(house, versions: versions)
        var body = ItemFields(["action": action, "houseId": house, "floor": floor])
        body["expectedPlanVersion"] = versions[house]
        if !roomIds.isEmpty { body["roomIds"] = roomIds }
        body["targetFloor"] = target
        body["furnitureId"] = furniture
        do {
            return try await env.api.post("/item/floor-plan/preview", body: body)
        } catch let failure as APIError {
            if let code = failure.itemStatus, [401, 403, 404, 409].contains(code) { await invalidateItemContent() }
            throw failure
        }
    }

    @discardableResult
    func level(
        _ action: String, house: Int64? = nil, floor: Int? = nil, ids: [Int64] = [], target: Int? = nil,
        order: [Int]? = nil, patch: ItemFields? = nil, next: Int? = nil
    ) async -> Bool {
        guard let hid = house ?? currentHouseId else { return false }
        let number = floor ?? currentFloor
        var body = ItemFields(["action": action, "houseId": hid, "floor": number])
        let known = versions
        let epoch = contentEpoch
        do {
            let titles = [
                "CLEAR": "清除所选轮廓", "DELETE_ROOMS": "删除所选房间", "MOVE_ROOMS": "移至 \(target ?? 0)F",
                "RENUMBER": "将 \(number)F 改为 \(target ?? 0)F", "DELETE_FLOOR": "删除 \(number)F",
            ]
            if let title = titles[action] {
                let impact = try await preview(action, house: hid, floor: number, roomIds: ids, target: target)
                guard epoch == contentEpoch, await ask(title, impact.summary + "\n此操作不能撤销。", button: "确认") else {
                    return false
                }
                body["previewId"] = impact.previewId
            }
            if !ids.isEmpty { body["roomIds"] = ids }
            body["targetFloor"] = target
            body["floorOrder"] = order
            body["patch"] = patch
            try await write("/item/house/\(hid)/levels", body, house: hid, expected: known)
            if action != "ORDER" {
                viewportByFloor["\(hid):\(number)"] = nil
                if let target { viewportByFloor["\(hid):\(target)"] = nil }
            }
            if let next, currentHouseId == hid { floorTouched = true; currentFloor = next }
            await reloadAfterWrite()
            if next != nil { fitToken += 1 }
            return true
        } catch {
            handleItemError(error)
            return false
        }
    }

    func shelve(_ f: ItemFurniture, delete: Bool) async {
        let room = allRooms.first { $0.id == f.roomId }
        let known = versions
        var body = ItemFields(["action": delete ? "DELETE" : "LIBRARY"])
        do {
            var detail = delete ? "保留物品，清除柜内标点。" : "保留柜内的物品归属。"
            if let hid = room?.houseId, let room {
                let impact = try await preview(
                    delete ? "DELETE_FURNITURE" : "LIBRARY", house: hid, floor: room.floorValue, furniture: f.id)
                body["previewId"] = impact.previewId
                detail += "\n" + impact.summary
            }
            guard await ask(delete ? "删除\(f.displayName)" : "将\(f.displayName)放回家具库", detail, button: "确认") else { return }
            try await write("/item/furniture/\(f.id)/placement", body, house: room?.houseId, expected: known)
            if selectedFurnitureId == f.id { selectedFurnitureId = nil }
            lockedFurniture.remove(f.id)
            await reloadAfterWrite()
        } catch { handleItemError(error) }
    }
}
