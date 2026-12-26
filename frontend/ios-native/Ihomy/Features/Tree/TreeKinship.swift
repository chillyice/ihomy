import Foundation

/// 亲属称谓计算结果（与 Web kinship.js 返回的 {code,distance,type,chain} 对应）。
struct TreeKinshipResult: Equatable {
    let code: String
    let label: String
    let type: String // blood / affinity / spouse / none
    let distance: Int
    let chain: [String]

    var typeLabel: String {
        switch type {
        case "blood": return "血亲"
        case "affinity": return "姻亲"
        case "spouse": return "配偶"
        default: return "无关联"
        }
    }

    var hasRelation: Bool { type != "none" }

    static let none = TreeKinshipResult(code: "NONE", label: "无关联", type: "none", distance: 0, chain: [])
}

enum TreeKinship {
    private struct Graph {
        let byId: [Int64: TreeMemberRow]
        let parents: [Int64: [Int64]]
        let spouseOf: [Int64: Int64]
    }

    private static func makeGraph(_ members: [TreeMemberRow]) -> Graph {
        var byId: [Int64: TreeMemberRow] = [:]
        for m in members { byId[m.id] = m }
        var parents: [Int64: [Int64]] = [:]
        var spouseOf: [Int64: Int64] = [:]
        for m in members {
            var list: [Int64] = []
            if let fid = m.fatherId, fid != m.id, byId[fid] != nil { list.append(fid) }
            if let mid = m.motherId, mid != m.id, byId[mid] != nil, !list.contains(mid) { list.append(mid) }
            parents[m.id] = list
            if let sid = m.spouseId, sid != m.id, byId[sid] != nil {
                if spouseOf[m.id] == nil { spouseOf[m.id] = sid }
                if spouseOf[sid] == nil { spouseOf[sid] = m.id }
            }
        }
        return Graph(byId: byId, parents: parents, spouseOf: spouseOf)
    }

    private static func gender(_ id: Int64, _ graph: Graph) -> Int {
        graph.byId[id]?.gender ?? 0
    }

    private static func name(_ id: Int64, _ graph: Graph) -> String {
        graph.byId[id]?.displayName ?? "未命名"
    }

    /// 从起点向上到所有祖先的路径（含起点与祖先）。
    private static func ancestorPaths(from start: Int64, graph: Graph) -> [Int64: [Int64]] {
        var result: [Int64: [Int64]] = [start: [start]]
        var queue: [Int64] = [start]
        var head = 0
        while head < queue.count {
            let current = queue[head]
            head += 1
            guard let path = result[current] else { continue }
            for parent in graph.parents[current] ?? [] {
                if result[parent] == nil && !path.contains(parent) {
                    result[parent] = path + [parent]
                    queue.append(parent)
                }
            }
        }
        return result
    }

    private static func isElder(_ a: Int64, than b: Int64, graph: Graph) -> Bool {
        let da = graph.byId[a]?.birthDate ?? ""
        let db = graph.byId[b]?.birthDate ?? ""
        if !da.isEmpty, !db.isEmpty, da != db { return da < db }
        return a < b
    }

    private static func childTerm(_ target: Int64, graph: Graph, prefix: String = "") -> String {
        switch gender(target, graph) {
        case 1: return "\(prefix)儿子"
        case 2: return "\(prefix)女儿"
        default: return "\(prefix)孩子"
        }
    }

    private static func siblingTerm(_ target: Int64, aIsElder: Bool, graph: Graph) -> String {
        switch gender(target, graph) {
        case 1: return aIsElder ? "哥哥" : "弟弟"
        case 2: return aIsElder ? "姐姐" : "妹妹"
        default: return "兄弟姐妹"
        }
    }

    private static func make(_ label: String, type: String, distance: Int, chain: [String]) -> TreeKinshipResult {
        TreeKinshipResult(code: label, label: label, type: type, distance: distance, chain: chain)
    }

    // MARK: - 血亲

    private static func bloodResult(_ a: Int64, _ b: Int64, graph: Graph) -> TreeKinshipResult? {
        guard a != b, graph.byId[a] != nil, graph.byId[b] != nil else { return nil }
        let pathsA = ancestorPaths(from: a, graph: graph)
        let pathsB = ancestorPaths(from: b, graph: graph)
        var bestLca: Int64?
        var bestScore = Int.max
        var bestL = Int.max
        for (ancestor, pathA) in pathsA {
            guard let pathB = pathsB[ancestor] else { continue }
            let l = pathA.count - 1
            let r = pathB.count - 1
            let score = l + r
            if score < bestScore || (score == bestScore && l < bestL) {
                bestScore = score
                bestL = l
                bestLca = ancestor
            }
        }
        guard let lca = bestLca, let pathA = pathsA[lca], let pathB = pathsB[lca] else { return nil }
        let L = pathA.count - 1
        let R = pathB.count - 1
        guard L + R > 0 else { return nil }
        let chain = (pathA + pathB.reversed().dropFirst()).map { name($0, graph) }
        let distance = L + R
        let label: String

        if L == 0 {
            // b 是 a 的后代
            if R == 1 {
                label = childTerm(b, graph: graph)
            } else if R == 2 {
                let mid = pathB[1]
                let g = gender(mid, graph)
                let base = g == 2 ? "外" : ""
                switch gender(b, graph) {
                case 1: label = "\(base)孙子"
                case 2: label = "\(base)孙女"
                default: label = "\(base)孙辈"
                }
            } else if R == 3 {
                switch gender(b, graph) {
                case 1: label = "曾孙"
                case 2: label = "曾孙女"
                default: label = "曾孙辈"
                }
            } else {
                switch gender(b, graph) {
                case 1: label = "玄孙"
                case 2: label = "玄孙女"
                default: label = "后代"
                }
            }
        } else if R == 0 {
            // a 是 b 的后代
            if L == 1 {
                switch gender(b, graph) {
                case 1: label = "父亲"
                case 2: label = "母亲"
                default: label = "父母"
                }
            } else if L == 2 {
                let mid = pathA[1]
                let maternal = gender(mid, graph) == 2
                switch gender(b, graph) {
                case 1: label = maternal ? "外公" : "爷爷"
                case 2: label = maternal ? "外婆" : "奶奶"
                default: label = maternal ? "外祖父母" : "祖父母"
                }
            } else if L == 3 {
                switch gender(b, graph) {
                case 1: label = "曾祖父"
                case 2: label = "曾祖母"
                default: label = "曾祖辈"
                }
            } else {
                switch gender(b, graph) {
                case 1: label = "高祖父"
                case 2: label = "高祖母"
                default: label = "祖先"
                }
            }
        } else if L == 1 && R == 1 {
            label = siblingTerm(b, aIsElder: isElder(a, than: b, graph: graph), graph: graph)
        } else if L == 1 && R == 2 {
            // b 是 a 的兄弟姐妹的孩子
            let parentOfB = pathB[1]
            let g = gender(parentOfB, graph)
            if g == 1 {
                switch gender(b, graph) {
                case 1: label = "侄子"
                case 2: label = "侄女"
                default: label = "侄辈"
                }
            } else if g == 2 {
                switch gender(b, graph) {
                case 1: label = "外甥"
                case 2: label = "外甥女"
                default: label = "外甥辈"
                }
            } else {
                label = gender(b, graph) == 2 ? "侄女/外甥女" : "侄辈"
            }
        } else if L == 2 && R == 1 {
            // b 是 a 的父母的兄弟姐妹
            let parentOfA = pathA[1]
            let gp = gender(parentOfA, graph)
            if gp == 1 {
                if gender(b, graph) == 1 {
                    label = isElder(b, than: parentOfA, graph: graph) ? "伯父" : "叔叔"
                } else if gender(b, graph) == 2 {
                    label = "姑姑"
                } else {
                    label = "伯父/叔叔/姑姑"
                }
            } else if gp == 2 {
                if gender(b, graph) == 1 {
                    label = "舅舅"
                } else if gender(b, graph) == 2 {
                    label = "姨妈"
                } else {
                    label = "舅舅/姨妈"
                }
            } else {
                label = "长辈"
            }
        } else if L == 2 && R == 2 {
            // 同辈堂/表亲
            let parentA = pathA[1]
            let parentB = pathB[1]
            let paternal = gender(parentA, graph) == 1 && gender(parentB, graph) == 1
            let prefix = paternal ? "堂" : "表"
            let elder = isElder(a, than: b, graph: graph)
            switch gender(b, graph) {
            case 1: label = elder ? "\(prefix)哥" : "\(prefix)弟"
            case 2: label = elder ? "\(prefix)姐" : "\(prefix)妹"
            default: label = "\(prefix)兄弟姐妹"
            }
        } else {
            // 更远的旁系
            if L == R {
                let elder = isElder(a, than: b, graph: graph)
                switch gender(b, graph) {
                case 1: label = elder ? "族兄" : "族弟"
                case 2: label = elder ? "族姐" : "族妹"
                default: label = "族亲"
                }
            } else if L < R {
                label = gender(b, graph) == 2 ? "族侄女" : "族侄"
            } else {
                label = gender(b, graph) == 2 ? "族姑/族姨" : "族叔/族伯"
            }
        }
        return make(label, type: "blood", distance: distance, chain: chain)
    }

    // MARK: - 对外入口

    static func kinship(_ a: TreeMemberRow, _ b: TreeMemberRow, in members: [TreeMemberRow]) -> TreeKinshipResult {
        compute(a.id, b.id, graph: makeGraph(members))
    }

    static func mutual(_ a: TreeMemberRow, _ b: TreeMemberRow, in members: [TreeMemberRow]) -> (aToB: TreeKinshipResult, bToA: TreeKinshipResult) {
        let graph = makeGraph(members)
        return (compute(a.id, b.id, graph: graph), compute(b.id, a.id, graph: graph))
    }

    private static func compute(_ a: Int64, _ b: Int64, graph: Graph) -> TreeKinshipResult {
        guard graph.byId[a] != nil, graph.byId[b] != nil else { return .none }
        if a == b {
            return TreeKinshipResult(code: "SELF", label: "本人", type: "blood", distance: 0, chain: [name(a, graph)])
        }
        let chainNames = [name(a, graph), name(b, graph)]

        // 1. 直接配偶
        if graph.spouseOf[a] == b || graph.spouseOf[b] == a {
            let label: String
            switch gender(b, graph) {
            case 1: label = "丈夫"
            case 2: label = "妻子"
            default: label = "配偶"
            }
            return TreeKinshipResult(code: label, label: label, type: "spouse", distance: 1, chain: chainNames)
        }

        // 2. 直系/旁系血亲
        if let blood = bloodResult(a, b, graph: graph) {
            return blood
        }

        // 3. a 的配偶与 b 有血亲关系（b 是 a 的姻亲）
        if let spouseA = graph.spouseOf[a], let viaSpouse = bloodResult(spouseA, b, graph: graph) {
            let chain = [name(a, graph)] + viaSpouse.chain
            let distance = viaSpouse.distance + 1
            let label: String
            switch viaSpouse.label {
            case "父亲":
                label = gender(a, graph) == 2 ? "公公" : "岳父"
            case "母亲":
                label = gender(a, graph) == 2 ? "婆婆" : "岳母"
            case "哥哥":
                if gender(a, graph) == 2 {
                    label = "大伯子"
                } else {
                    label = "大舅子"
                }
            case "弟弟":
                if gender(a, graph) == 2 {
                    label = "小叔子"
                } else {
                    label = "小舅子"
                }
            case "姐姐":
                if gender(a, graph) == 2 {
                    label = "大姑子"
                } else {
                    label = "大姨子"
                }
            case "妹妹":
                if gender(a, graph) == 2 {
                    label = "小姑子"
                } else {
                    label = "小姨子"
                }
            default:
                label = "姻亲（配偶的\(viaSpouse.label)）"
            }
            return TreeKinshipResult(code: label, label: label, type: "affinity", distance: distance, chain: chain)
        }

        // 4. a 与 b 的配偶有血亲关系（b 是 a 血亲的配偶）
        if let spouseB = graph.spouseOf[b], let viaBlood = bloodResult(a, spouseB, graph: graph) {
            let chain = viaBlood.chain + [name(b, graph)]
            let distance = viaBlood.distance + 1
            let label: String
            switch viaBlood.label {
            case "父亲", "母亲":
                // a 是 b 配偶的父母
                label = gender(b, graph) == 2 ? "儿媳" : "女婿"
            case "哥哥", "弟弟", "姐姐", "妹妹":
                // a 是 b 配偶的兄弟姐妹
                let bloodIsMale = viaBlood.label == "哥哥" || viaBlood.label == "弟弟"
                let bloodIsElder = viaBlood.label == "哥哥" || viaBlood.label == "姐姐"
                let spouseBIsElder = viaBlood.label == "哥哥" || viaBlood.label == "姐姐"
                if bloodIsMale {
                    // b 是兄弟的配偶
                    label = spouseBIsElder ? "嫂子" : "弟媳"
                } else {
                    // b 是姐妹的配偶
                    label = bloodIsElder ? "姐夫" : "妹夫"
                }
            case "儿子", "女儿":
                // a 是 b 配偶的子女 -> b 是继父/继母
                label = gender(b, graph) == 2 ? "继母" : "继父"
            default:
                label = "姻亲（\(viaBlood.label)的配偶）"
            }
            return TreeKinshipResult(code: label, label: label, type: "affinity", distance: distance, chain: chain)
        }

        return .none
    }
}
