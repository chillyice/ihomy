import Foundation

struct CookingState: Codable, Equatable {
    var step = 0
    var checked: [Int] = []
    var owner = -1
    var end: Int64 = 0
    var left = 0
    var lead = 0

    func fits(steps: Int, items: Int) -> Bool {
        (0..<steps).contains(step) && (-1..<steps).contains(owner) &&
        checked.allSatisfy { (0..<items).contains($0) } && Set(checked).count == checked.count &&
        (owner >= 0 || (end == 0 && left == 0 && lead == 0))
    }
}

struct CookingEntry: Codable, Equatable {
    let key: String
    let rev: String
    let at: Int64
    let state: CookingState

    // 三端均对原始 JSON 字段按 UTF-8 做 FNV-1a 变更检查。
    static func revision(_ ingredients: String?, _ equipment: String?, _ steps: String?) -> String {
        let raw = [ingredients ?? "", equipment ?? "", steps ?? ""].joined(separator: "\0")
        return String(raw.utf8.reduce(UInt32(2166136261)) { ($0 ^ UInt32($1)) &* 16777619 })
    }

    static func decode(_ raw: String?) -> [Self] {
        guard let raw else { return [] }
        return (try? JSONDecoder().decode([Self].self, from: Data(raw.utf8))) ?? []
    }

    static func merge(_ rows: [Self], now: Int64) -> [Self] {
        var seen = Set<String>()
        let ordered = rows.sorted { $0.at == $1.at ? $0.key < $1.key : $0.at > $1.at }
        var result: [Self] = []
        for row in ordered {
            let s = row.state
            guard (now - 604800000...now + 300000).contains(row.at),
                  row.key.range(of: #"^[0-9]{1,20}\.[0-9]{1,20}$"#, options: .regularExpression) != nil,
                  UInt32(row.rev) != nil, (-1...9999).contains(s.step), (-1...9999).contains(s.owner),
                  s.checked.count <= 200, s.checked.allSatisfy({ (0...9999).contains($0) }),
                  (0...86400).contains(s.left), (0...row.at + 86400000).contains(s.end),
                  [0, 15, 30].contains(s.lead), seen.insert(row.key).inserted else { continue }
            result.append(row)
            if result.count == 12 { break }
        }
        return result
    }
}

@MainActor
final class KitchenCookingHistory {
    private static var pending: Task<Void, Never>?
    private let preference = "kitchen.follow.v1"
    private let recipeId: Int64
    private let recipeName: String
    private let env: AppEnvironment
    private let generation: Int
    private let uid: Int64?
    private let key: String
    private let rev: String
    private let local: String
    private var now: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    private var current: Bool {
        generation == env.session.sessionGeneration && uid == (env.session.isLoggedIn ? env.session.user?.id : nil)
    }

    init(_ env: AppEnvironment, recipe: KitchenRecipeDetail, recipeID: Int64? = nil) {
        self.env = env
        recipeId = recipeID ?? recipe.id
        recipeName = recipe.name
        generation = env.session.sessionGeneration
        uid = env.session.isLoggedIn ? env.session.user?.id : nil
        local = "\(AppConfig.serverOrigin.absoluteString):\(preference):\(uid.map(String.init) ?? "guest")"
        key = "\(env.session.user?.familyId ?? 0).\(recipeID ?? recipe.id)"
        rev = CookingEntry.revision(recipe.ingredients, recipe.equipment, recipe.steps)
    }

    private func rows() -> [CookingEntry] {
        CookingEntry.merge(CookingEntry.decode(UserDefaults.standard.string(forKey: local)), now: now)
    }

    @discardableResult private func write(_ entries: [CookingEntry]) -> String? {
        guard let data = try? JSONEncoder().encode(entries) else { return nil }
        let raw = String(decoding: data, as: UTF8.self)
        UserDefaults.standard.set(raw, forKey: local)
        return raw
    }

    func read(steps: Int, items: Int) -> CookingState? {
        guard current, let state = rows().first(where: { $0.key == key && $0.rev == rev })?.state,
              state.fits(steps: steps, items: items) else { return nil }
        return state
    }

    func registerTimer() {
        guard current else { return }
        let row = rows().first { $0.key == key && $0.rev == rev }
        KitchenDishTasks.update(KitchenDishTasks.scope(env), id: recipeId, name: recipeName, row: row)
    }

    func save(_ state: CookingState) {
        guard current else { return }
        let old = rows()
        let at = max(now, (old.first { $0.key == key }?.at ?? 0) + 1)
        let entry = CookingEntry(key: key, rev: rev, at: at, state: state)
        write(CookingEntry.merge([entry] + old, now: now))
        registerTimer()
        if uid != nil {
            Task {
                try? await Task.sleep(for: .milliseconds(240))
                if rows().first(where: { $0.key == key })?.at == at { await sync() }
            }
        }
    }

    func sync() async {
        guard uid != nil, current else { return }
        let previous = Self.pending
        let task = Task {
            await previous?.value
            guard current, let prefs: [String: String] = try? await env.api.get("/user-pref"), current else { return }
            let remote = CookingEntry.decode(prefs[preference])
            let combined = CookingEntry.merge(remote + rows(), now: now)
            let encoded = write(combined)
            registerTimer()
            if let raw = encoded, combined != remote {
                try? await env.api.putVoid("/user-pref", body: ["key": preference, "value": raw])
            }
        }
        Self.pending = task
        await task.value
    }
}
