import Foundation
import CoreGraphics
import Observation

/// 收到订阅失效信号后重新读取完整权限范围。指令超时只核验一次，不重放。
@MainActor
@Observable
final class ItemSceneSession {
    private let env: AppEnvironment
    private let plan: ItemFloorPlanResponse
    private(set) var snapshot: PlanDeviceList?
    private(set) var pending: Set<Int64> = []
    private(set) var receipts: [Int64: String] = [:]
    private(set) var saving = false
    private(set) var offline = false
    private(set) var notice = ""
    var reload = 0
    private var generation = 0
    private struct Sample {
        let time: Int64
        let until: ContinuousClock.Instant
    }
    private var tracking: [Int64: Sample] = [:]

    init(_ env: AppEnvironment, _ plan: ItemFloorPlanResponse) {
        self.env = env
        self.plan = plan
    }

    private struct Receipt: Decodable {
        let id: Int64
        let anchorVersion: Int64
        let confirmed: Bool?
    }

    private var body: ItemFields {
        ItemFields(["houseId": plan.houseId ?? 0, "floor": plan.floor ?? 1, "expectedPlanVersion": plan.planVersion ?? 0])
    }

    func clear() {
        generation += 1
        snapshot = nil
        pending = []
        receipts = [:]
        tracking = [:]
        saving = false
        offline = false
        notice = ""
    }

    func watch(_ changed: () -> Void) async {
        guard let house = plan.houseId, let floor = plan.floor, let version = plan.planVersion else { return }
        let query = [URLQueryItem(name: "houseId", value: String(house)), URLQueryItem(name: "floor", value: String(floor))]
        while !Task.isCancelled {
            let epoch = generation
            do {
                var response: PlanDeviceList = try await env.api.get("/iot/plan", query: query)
                guard !Task.isCancelled, epoch == generation else { return }
                if response.planVersion != version { clear(); changed(); return }
                let old = snapshot
                response.preserveState(old)
                snapshot = response
                offline = false
                let visible = Set(response.devices.filter { d in
                    old?.devices.contains { $0.id == d.id && $0.anchorVersion == d.anchorVersion } == true
                }.map(\.id))
                for id in Array(receipts.keys) where !response.control || !visible.contains(id) {
                    receipts[id] = nil
                    pending.remove(id)
                    tracking[id] = nil
                }
                for d in response.devices {
                    guard let sample = tracking[d.id] else { continue }
                    if d.available != true || ContinuousClock.now > sample.until {
                        receipts[d.id] = "暂未确认"
                    } else if (d.stateMicros ?? 0) > sample.time {
                        receipts[d.id] = "已收到设备更新"
                    } else { continue }
                    tracking[d.id] = nil
                }
                if response.link == "disabled" { return }
                try await Task.sleep(for: .milliseconds(240))
                let stamp = URLQueryItem(name: "stamp", value: response.stamp)
                let _: Bool = try await env.api.get("/iot/plan/watch", query: query + [stamp])
            } catch {
                guard !Task.isCancelled, epoch == generation else { return }
                clear()
                offline = true
                try? await Task.sleep(for: .seconds(6))
            }
        }
    }

    func accepts(_ d: ItemPlanDevice) -> Bool {
        guard let snapshot, snapshot.control, snapshot.online, !saving,
              d.available == true, d.controllable == true, !pending.contains(d.id) else { return false }
        return snapshot.devices.contains { $0.id == d.id && $0.anchorVersion == d.anchorVersion && $0.available == true }
    }

    func command(_ d: ItemPlanDevice, _ method: String, data: ItemFields = ItemFields()) async {
        guard accepts(d), let room = d.roomId else { return }
        let epoch = generation
        pending.insert(d.id)
        tracking[d.id] = nil
        receipts[d.id] = "等待设备确认"
        var call = body
        call["roomId"] = room
        call["anchorVersion"] = d.anchorVersion
        call["service"] = method
        call["data"] = data
        let request = call
        func current() -> Bool {
            !Task.isCancelled && epoch == generation && pending.contains(d.id) &&
                snapshot?.control == true &&
                snapshot?.devices.contains { $0.id == d.id && $0.anchorVersion == d.anchorVersion } == true
        }
        func check(_ op: String) async -> Bool {
            guard let r: Receipt = try? await env.api.post("/iot/plan/\(d.id)/\(op)", body: request) else { return false }
            return r.id == d.id && r.anchorVersion == d.anchorVersion && r.confirmed == true
        }
        defer {
            if generation == epoch && snapshot?.devices.contains(where: { $0.id == d.id && $0.anchorVersion == d.anchorVersion }) == true {
                pending.remove(d.id)
            }
        }
        let start = ContinuousClock.now
        let deadline = start.advanced(by: .seconds(8))
        var confirmed = await check("command")
        if !confirmed && current() {
            receipts[d.id] = "正在核对设备状态"
            try? await Task.sleep(until: deadline, clock: .continuous)
            if current() { confirmed = await check("verify") }
        }
        if current() {
            receipts[d.id] = confirmed ? "已确认" : "暂未确认，请核对设备"
            reload += 1
            // 局域网的快速回执不能让第二次点按反向执行。
            if confirmed && (method == d.power || method == "media_play" || method == "media_pause") {
                try? await Task.sleep(until: start.advanced(by: .milliseconds(450)), clock: .continuous)
            }
        }
    }

    func run(_ action: ItemPlanAction) async {
        guard let snapshot, action.valid(snapshot), !saving, pending.isEmpty else { return }
        if let scene = action.scene {
            await invokeScene(scene)
            return
        }
        let epoch = generation
        let tasks = action.rows.map { row in
            Task { @MainActor in
                guard epoch == generation else { return }
                await command(row, action.turnOn ? "turn_on" : "turn_off")
            }
        }
        for task in tasks { await task.value }
    }

    private func invokeScene(_ group: PlanDeviceGroup) async {
        guard let snapshot, snapshot.scenes.contains(group), snapshot.control, snapshot.online,
              !saving, pending.isEmpty else { return }
        let rows = snapshot.devices.filter { group.ids.contains($0.id) }
        guard rows.count == group.ids.count else { return }
        let epoch = generation
        saving = true
        for row in rows {
            receipts[row.id] = "等待设备更新"
            tracking[row.id] = Sample(time: row.stateMicros ?? 0, until: .now.advanced(by: .seconds(15)))
        }
        defer { if generation == epoch { saving = false } }
        do {
            var call = body
            call["ids"] = group.ids
            call["anchorVersions"] = group.anchorVersions
            try await env.api.postVoid("/iot/plan/\(group.id)/scene", body: call)
            guard epoch == generation else { return }
            for row in rows where tracking[row.id] != nil { receipts[row.id] = "暂未确认" }
            reload += 1
        } catch {
            guard epoch == generation else { return }
            for row in rows where tracking[row.id] != nil {
                receipts[row.id] = "未确认场景执行结果"
                tracking[row.id] = nil
            }
        }
    }

    func bind(_ device: ItemPlanDevice, to room: ItemRoom, point: CGPoint?, height: Double) async -> Bool {
        guard !saving, snapshot?.manage == true,
              snapshot?.choices?.contains(where: { $0.id == device.id && $0.anchorVersion == device.anchorVersion }) == true
        else { return false }
        var call = body
        call["anchorVersion"] = device.anchorVersion
        if let point {
            let poly = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
            let box = ItemGeometry.polyBBox(poly)
            guard box.width > 0, box.height > 0, ItemGeometry.contains(point,poly), (0...12).contains(height) else { return false }
            call["roomId"] = room.id
            call["x"] = min(1,max(0,(point.x-box.minX)/box.width))
            call["y"] = min(1,max(0,(point.y-box.minY)/box.height))
            call["height"] = height
        } else { call["remove"] = true }
        let epoch = generation
        saving = true
        defer { if epoch == generation { saving = false; reload += 1 } }
        do {
            try await env.api.putVoid("/iot/plan/\(device.id)/anchor", body: call)
            guard generation == epoch else { return false }
            notice = "已更新设备位置"
            return true
        } catch {
            if generation == epoch { notice = "未能保存位置，请核对最新状态" }
            return false
        }
    }
}
