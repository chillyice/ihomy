import Foundation
import CoreGraphics

struct ItemPlanDevice: Decodable, Identifiable {
    let id: Int64
    let name: String
    let roomId: Int64?
    let houseId: Int64?
    let room: String?
    let anchorVersion: Int64
    let domain: String
    var state: String?
    var stateMicros: Int64?
    let x, y, height: Double?
    let available, controllable, review: Bool?
    let unit: String?
    var attributes: Attributes?

    struct Attributes: Decodable {
        let current_position, brightness, color_temp_kelvin: Double?
        let rgb_color: [Double]?
        let supported_features: Int?
        let supported_color_modes, hvac_modes: [String]?
        let min_temp, max_temp, temperature, target_temp_step: Double?
    }
    var lit: Bool {
        available == true && ["on","playing","paused","idle","heat","cool","auto","dry","heat_cool",
                              "fan_only","open","opening"].contains(state ?? "")
    }
    var power: String {
        if domain == "cover" { return lit ? "close_cover" : "open_cover" }
        return lit ? "turn_off" : "turn_on"
    }
    var caption: String {
        guard available == true else { return "不可用" }
        if domain == "cover", let v = attributes?.current_position { return "开合 \(Int(v))%" }
        if domain == "light", lit, let v = attributes?.brightness { return "亮度 \(Int((v * 100 / 255).rounded()))%" }
        let labels = ["on":"已开启","off":"已关闭","playing":"播放中","paused":"已暂停","cool":"制冷","heat":"制热",
                      "auto":"自动","dry":"除湿","open":"已打开","closed":"已合上","opening":"正在打开","closing":"正在合上"]
        let label = labels[state ?? ""] ?? (state ?? "未知") + (unit ?? "")
        if domain == "climate", let temp = attributes?.temperature { return "\(label) · \(temp)\(unit ?? "°C")" }
        return label
    }

    var effect: ItemFields {
        var attrs = ItemFields()
        attrs["current_position"] = attributes?.current_position
        attrs["brightness"] = attributes?.brightness
        attrs["color_temp_kelvin"] = attributes?.color_temp_kelvin
        attrs["rgb_color"] = attributes?.rgb_color
        var item = ItemFields(["id": String(id), "domain": domain, "available": available == true, "attributes": attrs])
        item["roomId"] = roomId.map { String($0) }
        item["x"] = x
        item["y"] = y
        item["height"] = height
        item["state"] = state
        return item
    }
}

struct PlanDeviceGroup: Decodable, Identifiable, Equatable {
    let id: Int64
    let name: String
    let ids: [Int64]
    let anchorVersions: [String:Int64]
}

struct ItemPlanAction {
    let rows: [ItemPlanDevice]
    var scene: PlanDeviceGroup? = nil
    var turnOn: Bool = false
    var title: String { scene?.name ?? (turnOn ? "全部开灯" : "全部关灯") }

    func valid(_ state: PlanDeviceList) -> Bool {
        guard !rows.isEmpty, state.online, state.control else { return false }
        if let scene, !state.scenes.contains(scene) || Set(scene.ids) != Set(rows.map(\.id)) { return false }
        return rows.allSatisfy { old in
            guard let d = state.devices.first(where: { $0.id == old.id && $0.anchorVersion == old.anchorVersion }),
                  d.available == true else { return false }
            if let scene { return scene.anchorVersions[String(d.id)] == d.anchorVersion }
            return d.domain == "light" && d.controllable == true
        }
    }
}

struct PlanDeviceList: Decodable {
    let link: String
    let stamp: String
    let planVersion: Int64
    let control, manage: Bool
    var devices: [ItemPlanDevice]
    let choices: [ItemPlanDevice]?
    let scenes: [PlanDeviceGroup]
    var online: Bool { ["live", "poll"].contains(link) }

    mutating func preserveState(_ old: PlanDeviceList?) {
        guard let old else { return }
        for i in devices.indices {
            let item = devices[i]
            guard item.available == true,
                  let prev = old.devices.first(where: { $0.id == item.id && $0.anchorVersion == item.anchorVersion }),
                  (prev.stateMicros ?? 0) > (item.stateMicros ?? 0) else { continue }
            devices[i].state = prev.state
            devices[i].stateMicros = prev.stateMicros
            devices[i].attributes = prev.attributes
        }
    }
}

struct ItemSceneHit: Identifiable {
    let item: ItemFloorItem
    let path: String
    var id: Int64 { item.id }
}

extension ItemFloorPlanResponse {
    func sceneItems(_ keyword: String) -> [ItemSceneHit] {
        let term = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let storage = Dictionary(safeFurnitures.map { ($0.id, $0) }, uniquingKeysWith: { first,_ in first })
        let rooms = Dictionary(safeRooms.map { ($0.id, $0) }, uniquingKeysWith: { first,_ in first })
        return safeItems.compactMap { item -> ItemSceneHit? in
            let cabinet = item.furnitureId.flatMap { storage[$0] }
            let room = (cabinet?.roomId ?? item.roomId).flatMap { rooms[$0] }
            let parts: [String?] = [houseName, floor.map { "\($0)F" }, room?.displayName, cabinet?.displayName, item.position]
            let path = parts.compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " › ")
            let matches = [item.displayName, item.aliases ?? "", path].contains { $0.lowercased().contains(term) }
            return term.isEmpty || matches ? ItemSceneHit(item: item, path: path) : nil
        }.sorted { a, b in
            let first = a.item.displayName.lowercased() == term
            let second = b.item.displayName.lowercased() == term
            return first == second ? a.id < b.id : first
        }
    }
}

struct ItemSceneProjection {
    // 两种渲染路径都使用平面图解析出的同一标点，避免用名称或四舍五入的坐标二次查找。
    struct Target {
        let point: CGPoint
        let level: String
        let room: Int64?
        let cabinet: Int64?
    }

    let target: Target?
    let model: String
    let spot: ItemFields?
    let description: String?

    private static func encode(_ fields: ItemFields) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        guard let data = try? encoder.encode(fields) else { return "{}" }
        return String(decoding: data, as: UTF8.self)
    }

    init(_ plan: ItemFloorPlanResponse, focus: Int64?, outlines: RoomOutlines) {
        let rooms = plan.safeRooms.map { r in
            var fields = ItemFields(["id": String(r.id)])
            fields["design"] = r.design
            fields["geometry"] = r.geometry
            return fields
        }
        let furniture = plan.safeFurnitures.filter(\.hasGeometry).map { f in
            var fields = ItemFields(["id": String(f.id), "rotation": f.rotation ?? 0])
            fields["roomId"] = f.roomId.map { String($0) }
            fields["type"] = f.type
            fields["x"] = f.x
            fields["y"] = f.y
            fields["w"] = f.w
            fields["h"] = f.h
            return fields
        }
        model = Self.encode(ItemFields(["rooms": rooms, "furnitures": furniture, "floor": plan.floor ?? 1, "scale": plan.scale ?? 100]))
        var boxes: [Int64: CGRect] = [:]
        for f in plan.safeFurnitures { boxes[f.id] = f.box }
        guard let focus, let item = plan.safeItems.first(where: { $0.id == focus }),
              let anchor = ItemGeometry.anchor(item, rooms: outlines, furniture: plan.safeFurnitures, boxes: boxes)
        else {
            spot = nil
            self.target = nil
            description = focus == nil ? nil : "暂无可用位置"
            return
        }
        let cabinet = plan.safeFurnitures.first { $0.id == item.furnitureId }
        let room = plan.safeRooms.first { $0.id == (cabinet?.roomId ?? item.roomId) }
        self.target = Target(point: anchor.point, level: anchor.level, room: room?.id,
                             cabinet: anchor.level == "room" ? nil : cabinet?.id)
        var target = ItemFields(["level": anchor.level, "x": anchor.point.x, "y": anchor.point.y])
        target["roomId"] = room.map { String($0.id) }
        if anchor.level != "room" { target["furnitureId"] = cabinet.map { String($0.id) } }
        spot = target
        let level = anchor.level == "point" ? "手动标点" : anchor.level == "room" ? "定位到房间" : "定位到家具"
        description = [item.displayName,room?.displayName,anchor.level == "room" ? nil : cabinet?.displayName,
                       item.position,level].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " › ")
    }

    func frameData(_ devices: [ItemPlanDevice], night: Bool, pins: Bool = false,
                   focus: Int64? = nil, room: Int64? = nil, locked: Bool = false) -> String {
        let lights = spot == nil ? devices.map(\.effect) : []
        var data = ItemFields(["devices": lights, "night": night, "locked": locked])
        if spot == nil, !devices.isEmpty {
            data["pins"] = pins
            if let focus, devices.contains(where: { $0.id == focus }) { data["focus"] = String(focus) }
            if let room, devices.contains(where: { $0.roomId == room }) { data["room"] = String(room) }
        }
        data["spot"] = spot
        return Self.encode(data)
    }
}
