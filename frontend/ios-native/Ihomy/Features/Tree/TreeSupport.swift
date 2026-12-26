import SwiftUI

// MARK: - 公共模型（保留旧模型名，可扩展）

struct TreeMemberRow: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let gender: Int?
    let birthDate: String?
    let photo: String?
    let userId: Int64?
    let userName: String?
    let fatherId: Int64?
    let fatherName: String?
    let motherId: Int64?
    let motherName: String?
    let spouseId: Int64?
    let spouseName: String?
    let generation: Int?
    let note: String?

    var genderLabel: String {
        switch gender {
        case 1: return "男"
        case 2: return "女"
        default: return "未知"
        }
    }

    var displayName: String {
        let trimmed = (name ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "未命名" : trimmed
    }

    var birthYear: String {
        guard let birthDate, birthDate.count >= 4 else { return "" }
        return String(birthDate.prefix(4))
    }
}

struct TreeMemberRequest: Encodable {
    let name: String
    let gender: Int?
    let birthDate: String?
    let photo: String?
    let userId: Int64?
    let fatherId: Int64?
    let motherId: Int64?
    let spouseId: Int64?
    let generation: Int?
    let note: String?
}

struct TreeImportRequest: Encodable {
    let userIds: [Int64]?
}

struct TreeImportResult: Decodable {
    let count: Int?
}

struct TreeRelationRequest: Encodable {
    let fromId: Int64
    let toId: Int64
    let kind: String
}

struct TreeAccount: Decodable, Identifiable, Hashable {
    let id: Int64
    let nickname: String?
    let username: String?
    let avatar: String?
    let gender: Int?
    let birthday: String?

    var displayName: String {
        if let nickname, !nickname.isEmpty { return nickname }
        if let username, !username.isEmpty { return username }
        return "成员 \(id)"
    }

    var birthDate: String? {
        guard let birthday, birthday.count >= 10 else { return birthday }
        return String(birthday.prefix(10))
    }
}

struct TreeUploadResult: Decodable {
    let url: String?
}

/// 一位成员的一条既有关系（用于解除关系弹窗）。
struct TreeRelationLink: Identifiable, Hashable {
    let id: String
    let label: String
    let fromId: Int64
    let toId: Int64
    let kind: String
}

enum TreeSupport {
    static func unlinkedAccounts(_ accounts: [TreeAccount], in members: [TreeMemberRow]) -> [TreeAccount] {
        let linked = Set(members.compactMap(\.userId))
        return accounts.filter { !linked.contains($0.id) }
    }

    static func member(_ id: Int64?, in members: [TreeMemberRow]) -> TreeMemberRow? {
        guard let id else { return nil }
        return members.first(where: { $0.id == id })
    }

    /// 可选的配偶/父母候选：排除自己。
    static func candidates(for member: TreeMemberRow?, in members: [TreeMemberRow]) -> [TreeMemberRow] {
        members.filter { $0.id != member?.id }
            .sorted { ($0.birthDate ?? "9999") < ($1.birthDate ?? "9999") }
    }

    static func existingLinks(_ member: TreeMemberRow) -> [TreeRelationLink] {
        var links: [TreeRelationLink] = []
        if let fatherId = member.fatherId {
            links.append(TreeRelationLink(
                id: "father-\(fatherId)",
                label: "父亲「\(member.fatherName ?? "未命名")」",
                fromId: fatherId,
                toId: member.id,
                kind: "FATHER"
            ))
        }
        if let motherId = member.motherId {
            links.append(TreeRelationLink(
                id: "mother-\(motherId)",
                label: "母亲「\(member.motherName ?? "未命名")」",
                fromId: motherId,
                toId: member.id,
                kind: "MOTHER"
            ))
        }
        if let spouseId = member.spouseId {
            links.append(TreeRelationLink(
                id: "spouse-\(spouseId)",
                label: "配偶「\(member.spouseName ?? "未命名")」",
                fromId: member.id,
                toId: spouseId,
                kind: "SPOUSE"
            ))
        }
        return links
    }

    static func orphanLinkCount(_ members: [TreeMemberRow]) -> Int {
        let ids = Set(members.map { $0.id })
        var count = 0
        for member in members {
            if let spouse = member.spouseId, !ids.contains(spouse) { count += 1 }
            if let father = member.fatherId, !ids.contains(father) { count += 1 }
            if let mother = member.motherId, !ids.contains(mother) { count += 1 }
        }
        return count
    }

    /// 关系方向与默认种类推断，对应 Web relationPayload 的默认选项。
    static func initialKind(from: TreeMemberRow, to: TreeMemberRow) -> String {
        if to.fatherId == from.id { return "FATHER" }
        if to.motherId == from.id { return "MOTHER" }
        if from.spouseId == to.id || to.spouseId == from.id { return "SPOUSE" }
        return "FATHER"
    }
}

// MARK: - 图谱布局（对应 Web utils/familyGraph.js）

struct TreeGraphNode: Identifiable {
    let member: TreeMemberRow
    let unitId: String
    let x: CGFloat
    let y: CGFloat
    let width: CGFloat = 108
    let height: CGFloat = 104

    var id: Int64 { member.id }
    var cx: CGFloat { x + width / 2 }
    var cy: CGFloat { y + height / 2 }
    var rect: CGRect { CGRect(x: x, y: y, width: width, height: height) }
}

struct TreeGraphEdge: Identifiable {
    let key: String
    let kind: String // spouse / parent
    let points: [CGPoint]
    let memberIds: [Int64]
    let fromUnitId: String
    let toUnitId: String

    var id: String { key }
}

struct TreeGraphModel {
    let nodes: [TreeGraphNode]
    let edges: [TreeGraphEdge]
    let adjacency: [Int64: [(neighbor: Int64, edgeKey: String)]]
    let edgesByMember: [Int64: Set<String>]
    let size: CGSize

    func node(_ id: Int64?) -> TreeGraphNode? {
        guard let id else { return nil }
        return nodes.first(where: { $0.id == id })
    }

    /// 两位成员之间最短关系路径经过的边。
    func shortestPathEdgeKeys(from: Int64, to: Int64) -> Set<String> {
        guard from != to else { return [] }
        var visited: Set<Int64> = [from]
        var parent: [Int64: (Int64, String)] = [:]
        var queue: [Int64] = [from]
        var head = 0
        while head < queue.count {
            let current = queue[head]
            head += 1
            if current == to { break }
            for item in adjacency[current] ?? [] {
                if visited.contains(item.neighbor) { continue }
                visited.insert(item.neighbor)
                parent[item.neighbor] = (current, item.edgeKey)
                queue.append(item.neighbor)
            }
        }
        guard parent[to] != nil else { return [] }
        var keys: Set<String> = []
        var cursor = to
        while let entry = parent[cursor] {
            keys.insert(entry.1)
            cursor = entry.0
            if cursor == from { break }
        }
        return keys
    }
}

enum TreeGraphLayout {
    static let cardWidth: CGFloat = 108
    static let cardHeight: CGFloat = 104
    static let spouseGap: CGFloat = 16
    static let siblingGap: CGFloat = 28
    static let levelGap: CGFloat = 96
    static let rootGap: CGFloat = 64
    static let padding: CGFloat = 32
    static let busOffset: CGFloat = 20
    static let busLaneGap: CGFloat = 9
    static let busLanes = 4

    private final class Unit {
        let id: String
        let memberIds: [Int64]
        var width: CGFloat = 0
        var height: CGFloat = 0
        var kids: [Unit] = []
        var parentUnit: Unit?
        var x: CGFloat = 0
        var y: CGFloat = 0
        init(id: String, memberIds: [Int64]) {
            self.id = id
            self.memberIds = memberIds
        }
    }

    static func build(_ members: [TreeMemberRow]) -> TreeGraphModel {
        guard !members.isEmpty else {
            return TreeGraphModel(nodes: [], edges: [], adjacency: [:], edgesByMember: [:], size: .zero)
        }
        let sortedMembers = members.sorted { $0.id < $1.id }
        let byId = Dictionary(uniqueKeysWithValues: sortedMembers.map { ($0.id, $0) })

        // 配偶（双向）
        var spouseOf: [Int64: Int64] = [:]
        for m in sortedMembers {
            guard let sid = m.spouseId, let other = byId[sid], other.id != m.id else { continue }
            if spouseOf[m.id] == nil { spouseOf[m.id] = other.id }
            if spouseOf[other.id] == nil { spouseOf[other.id] = m.id }
        }

        // 父母（避免指向自己）
        var parentsOf: [Int64: [(id: Int64, role: String)]] = [:]
        var childrenOf: [Int64: [Int64]] = [:]
        for m in sortedMembers {
            var list: [(Int64, String)] = []
            var seen: Set<Int64> = []
            if let fid = m.fatherId, fid != m.id, byId[fid] != nil, !seen.contains(fid) {
                list.append((fid, "FATHER"))
                seen.insert(fid)
            }
            if let mid = m.motherId, mid != m.id, byId[mid] != nil, !seen.contains(mid) {
                list.append((mid, "MOTHER"))
                seen.insert(mid)
            }
            parentsOf[m.id] = list
            for p in list {
                childrenOf[p.0, default: []].append(m.id)
            }
        }

        // 合并配偶为单元
        var unitOf: [Int64: Unit] = [:]
        var units: [Unit] = []
        var visited: Set<Int64> = []
        for m in sortedMembers where !visited.contains(m.id) {
            var group: [Int64] = [m.id]
            visited.insert(m.id)
            if let sid = spouseOf[m.id], !visited.contains(sid) {
                group.append(sid)
                visited.insert(sid)
            }
            group.sort()
            let unit = Unit(id: "u" + group.map { String($0) }.joined(separator: "-"), memberIds: group)
            units.append(unit)
            for id in group { unitOf[id] = unit }
        }
        let unitOrder = Dictionary(uniqueKeysWithValues: units.enumerated().map { ($1.id, $0) })

        // 父单元分组（最多两个）
        var parentGroups: [String: [(unit: Unit, byMember: [Int64])]] = [:]
        for unit in units {
            var grouped: [String: (Unit, [Int64])] = [:]
            for memberId in unit.memberIds {
                for parent in parentsOf[memberId] ?? [] {
                    guard let pUnit = unitOf[parent.id], pUnit.id != unit.id else { continue }
                    if grouped[pUnit.id] == nil { grouped[pUnit.id] = (pUnit, []) }
                    if !(grouped[pUnit.id]!.1.contains(memberId)) {
                        grouped[pUnit.id]!.1.append(memberId)
                    }
                }
            }
            let sorted = grouped.values.sorted { lhs, rhs in
                if lhs.1.count != rhs.1.count { return lhs.1.count > rhs.1.count }
                return (unitOrder[lhs.0.id] ?? 0) < (unitOrder[rhs.0.id] ?? 0)
            }
            parentGroups[unit.id] = Array(sorted.prefix(2)).map { (unit: $0.0, byMember: $0.1) }
        }

        // 去掉回边（保持主树无环）
        var state: [String: Int] = [:] // 0 未访问 1 访问中 2 完成
        var keptParents: [String: Unit] = [:]
        func dfs(_ unit: Unit) {
            state[unit.id] = 1
            for group in parentGroups[unit.id] ?? [] {
                let p = group.unit
                let pState = state[p.id] ?? 0
                if pState == 1 { continue }
                if keptParents[unit.id] == nil { keptParents[unit.id] = p }
                if pState == 0 { dfs(p) }
            }
            state[unit.id] = 2
        }
        for unit in units where (state[unit.id] ?? 0) == 0 { dfs(unit) }

        // 主父子关系
        for unit in units {
            if let parent = keptParents[unit.id] {
                unit.parentUnit = parent
                parent.kids.append(unit)
            }
        }
        // 子节点按最小成员 id 排序，保证稳定
        for unit in units {
            unit.kids.sort { ($0.memberIds.min() ?? 0) < ($1.memberIds.min() ?? 0) }
        }

        // 卫星单元：无父母、仅有一个孩子，且不是该孩子的主父/母单元（比如非主关系的另一位家长）
        var satelliteOf: [String: [Unit]] = [:]
        var satellites: Set<String> = []
        for child in units {
            guard child.parentUnit != nil else { continue }
            let candidates = units.filter { u in
                guard u.id != child.id, u.kids.isEmpty, keptParents[u.id] == nil else { return false }
                let children = childrenOf[u.memberIds[0]] ?? []
                let hasChildInChildUnit = child.memberIds.contains(where: { children.contains($0) })
                return hasChildInChildUnit
            }
            if !candidates.isEmpty {
                satelliteOf[child.id] = candidates
                for c in candidates { satellites.insert(c.id) }
            }
        }

        func unitWidth(_ unit: Unit) -> CGFloat {
            let n = CGFloat(unit.memberIds.count)
            return cardWidth * n + spouseGap * max(0, n - 1)
        }

        func measure(_ unit: Unit) -> CGFloat {
            let own = unitWidth(unit)
            var kidsWidth: CGFloat = 0
            for kid in unit.kids {
                let w = measure(kid)
                kidsWidth += w + siblingGap
            }
            if !unit.kids.isEmpty { kidsWidth -= siblingGap }
            let sat = satelliteOf[unit.id] ?? []
            var satWidth: CGFloat = 0
            for s in sat { satWidth += unitWidth(s) + siblingGap }
            let slot = max(own, kidsWidth) + satWidth
            unit.width = slot
            let kidsHeight = unit.kids.map { $0.height }.max() ?? 0
            unit.height = cardHeight + (unit.kids.isEmpty ? 0 : levelGap + kidsHeight)
            return slot
        }

        func place(_ unit: Unit, left: CGFloat, top: CGFloat) {
            unit.y = top
            let own = unitWidth(unit)
            let sat = satelliteOf[unit.id] ?? []
            var satWidth: CGFloat = 0
            for s in sat { satWidth += unitWidth(s) + siblingGap }
            let mainWidth = unit.width - satWidth
            if !unit.kids.isEmpty {
                let kidsWidth = unit.kids.reduce(CGFloat(0)) { $0 + $1.width } + siblingGap * CGFloat(max(0, unit.kids.count - 1))
                var cursorX = left + max(0, (mainWidth - kidsWidth) / 2)
                for kid in unit.kids {
                    place(kid, left: cursorX, top: top + cardHeight + levelGap)
                    cursorX += kid.width + siblingGap
                }
                unit.x = left + max(0, (mainWidth - own) / 2)
            } else {
                unit.x = left + max(0, (mainWidth - own) / 2)
            }
            var satX = left + mainWidth
            for s in sat {
                s.x = satX
                s.y = top
                measureWidthOnly(s)
                satX += unitWidth(s) + siblingGap
            }
        }

        func measureWidthOnly(_ unit: Unit) {
            unit.width = unitWidth(unit)
            unit.height = cardHeight
        }

        // 根节点排布
        let roots = units.filter { $0.parentUnit == nil && !satellites.contains($0.id) }
        var cursor: CGFloat = padding
        var maxHeight: CGFloat = 0
        for root in roots {
            let w = measure(root)
            place(root, left: cursor, top: padding)
            cursor += w + rootGap
            maxHeight = max(maxHeight, root.height)
        }
        // 未放置的兜底
        var placed: Set<String> = []
        var collected: [Unit] = []
        func collect(_ unit: Unit) {
            collected.append(unit)
            for k in unit.kids { collect(k) }
        }
        for r in roots { collect(r) }
        placed = Set(collected.map { $0.id })
        for unit in units where !placed.contains(unit.id) && !satellites.contains(unit.id) {
            let w = measure(unit)
            place(unit, left: cursor, top: padding)
            cursor += w + rootGap
            maxHeight = max(maxHeight, unit.height)
        }

        // 生成节点
        var nodes: [TreeGraphNode] = []
        var nodeById: [Int64: TreeGraphNode] = [:]
        for unit in units {
            for (index, memberId) in unit.memberIds.enumerated() {
                guard let member = byId[memberId] else { continue }
                let node = TreeGraphNode(
                    member: member,
                    unitId: unit.id,
                    x: unit.x + CGFloat(index) * (cardWidth + spouseGap),
                    y: unit.y
                )
                nodes.append(node)
                nodeById[member.id] = node
            }
        }

        // 生成边
        var edges: [TreeGraphEdge] = []
        var adjacency: [Int64: [(neighbor: Int64, edgeKey: String)]] = [:]
        var edgesByMember: [Int64: Set<String>] = [:]
        func addAdj(_ a: Int64, _ b: Int64, _ key: String) {
            adjacency[a, default: []].append((b, key))
            adjacency[b, default: []].append((a, key))
        }
        func addMemberEdge(_ id: Int64, _ key: String) {
            edgesByMember[id, default: []].insert(key)
        }

        // 夫妻边
        var spouseDone: Set<String> = []
        for unit in units {
            for (i, a) in unit.memberIds.enumerated() {
                for b in unit.memberIds[(i + 1)...] {
                    guard spouseOf[a] == b || spouseOf[b] == a else { continue }
                    let pairKey = "\(min(a, b))-\(max(a, b))"
                    if spouseDone.contains(pairKey) { continue }
                    spouseDone.insert(pairKey)
                    guard let na = nodeById[a], let nb = nodeById[b] else { continue }
                    let key = "s-\(unit.id)-\(a)-\(b)"
                    let points: [CGPoint]
                    if abs(na.cy - nb.cy) < 1 {
                        points = [CGPoint(x: na.x + na.width, y: na.cy), CGPoint(x: nb.x, y: nb.cy)]
                    } else {
                        let midY = (na.cy + nb.cy) / 2
                        points = [
                            CGPoint(x: na.cx, y: na.y + na.height),
                            CGPoint(x: na.cx, y: midY),
                            CGPoint(x: nb.cx, y: midY),
                            CGPoint(x: nb.cx, y: nb.y)
                        ]
                    }
                    edges.append(TreeGraphEdge(key: key, kind: "spouse", points: points, memberIds: [a, b], fromUnitId: unit.id, toUnitId: unit.id))
                    addAdj(a, b, key)
                    addMemberEdge(a, key)
                    addMemberEdge(b, key)
                }
            }
        }

        // 亲子边（主父/母单元）
        var laneCounter = 0
        for unit in units {
            guard let parentUnit = unit.parentUnit else { continue }
            guard let pnode = nodeById[parentUnit.memberIds[0]] else { continue }
            let parentCenter = parentUnit.x + unitWidth(parentUnit) / 2
            for memberId in unit.memberIds {
                guard let childNode = nodeById[memberId] else { continue }
                let key = "p-\(unit.id)-\(memberId)-\(parentUnit.id)"
                let lane = laneCounter % busLanes
                laneCounter += 1
                let busY = childNode.y - busOffset - CGFloat(lane) * busLaneGap
                let startX = parentCenter
                let points: [CGPoint] = [
                    CGPoint(x: startX, y: pnode.y + pnode.height),
                    CGPoint(x: startX, y: busY),
                    CGPoint(x: childNode.cx, y: busY),
                    CGPoint(x: childNode.cx, y: childNode.y)
                ]
                let actualParents = (parentsOf[memberId] ?? []).map { $0.id }.filter { parentUnit.memberIds.contains($0) }
                let members = [memberId] + actualParents
                edges.append(TreeGraphEdge(key: key, kind: "parent", points: points, memberIds: members, fromUnitId: parentUnit.id, toUnitId: unit.id))
                for p in actualParents { addAdj(p, memberId, key) }
                for m in members { addMemberEdge(m, key) }
            }
        }

        let maxX = nodes.map { $0.x + $0.width }.max() ?? 0
        let maxY = nodes.map { $0.y + $0.height }.max() ?? 0
        let size = CGSize(width: maxX + padding, height: maxY + padding)
        return TreeGraphModel(nodes: nodes, edges: edges, adjacency: adjacency, edgesByMember: edgesByMember, size: size)
    }
}
