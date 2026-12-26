import Foundation

extension Notification.Name {
    static let ihomyRecentDoingChanged = Notification.Name("ihomy.recentDoing.changed")
}

/// 对齐 lastDoing.js。账号偏好保存八条，展示窗口与功能开关由首页决定。
@MainActor
enum RecentDoingSync {
    private static let key = "recent.doing.v1"

    private struct Scope: Hashable {
        let session: ObjectIdentifier
        let generation: Int
        let uid: Int64

        var pendingKey: String { "ihomy:last-doing:pending:\(uid)" }
    }

    private static var inFlight: [Scope: Task<Void, Never>] = [:]
    private static var lastRead: (scope: Scope, date: Date)?

    private static func current(_ env: AppEnvironment) -> Scope? {
        guard env.session.isLoggedIn, let uid = env.session.user?.id, uid > 0 else { return nil }
        return Scope(session: ObjectIdentifier(env.session), generation: env.session.sessionGeneration, uid: uid)
    }

    /// 移动首页、平板侧栏可能同时装载。共享同一次读取，不把网络失败判为账号没有记录。
    static func refresh(_ env: AppEnvironment) async {
        guard let scope = current(env) else { return }
        if let task = inFlight[scope] {
            await task.value
            return
        }
        if let lastRead, lastRead.scope == scope,
           (0.0..<2.0).contains(Date().timeIntervalSince(lastRead.date)),
           UserDefaults.standard.string(forKey: scope.pendingKey) == nil { return }
        let task = Task { @MainActor in
            defer { inFlight[scope] = nil }
            await synchronize(scope, env: env)
        }
        inFlight[scope] = task
        await task.value
    }

    static func record(
        _ env: AppEnvironment, generation: Int, kind: String, id: String, title: String,
        progress: Int? = nil, episodeId: String? = nil, episodeCode: String? = nil, authorId: Int64? = nil
    ) {
        guard let scope = current(env), scope.generation == generation else { return }
        var values: [String: Any] = [
            "kind": kind, "id": id, "title": title, "at": Date().timeIntervalSince1970 * 1000
        ]
        if let progress { values["progress"] = progress }
        if let episodeId { values["episodeId"] = episodeId }
        if let episodeCode { values["episodeCode"] = episodeCode }
        if let authorId { values["authorId"] = authorId }
        guard let next = MobileLastDoingStore.normalize(raw: values), isAllowed(next) else { return }
        let stored = local(scope)
        if let prev = stored.first(where: { $0.identity == next.identity }),
           (0.0..<1000.0).contains(next.at - prev.at), prev.title == next.title,
           next.progress == prev.progress, next.episodeId == prev.episodeId { return }
        let merged = merge(stored + [next], uid: scope.uid)
        guard let raw = encode(merged, uid: scope.uid) else { return }
        UserDefaults.standard.set(raw, forKey: scope.pendingKey)
        publish(raw)
        Task { await refresh(env) }
    }

    private static func local(_ scope: Scope) -> [MobileDoingEntry] {
        let pending = UserDefaults.standard.string(forKey: scope.pendingKey)
        return MobileLastDoingStore.parse(raw: pending, uid: scope.uid) + MobileLastDoingStore.load(uid: scope.uid)
    }

    private static func publish(_ raw: String) {
        let defaults = UserDefaults.standard
        guard defaults.string(forKey: MobileLastDoingStore.storageKey) != raw else { return }
        defaults.set(raw, forKey: MobileLastDoingStore.storageKey)
        NotificationCenter.default.post(name: .ihomyRecentDoingChanged, object: nil)
    }

    private static func synchronize(_ scope: Scope, env: AppEnvironment) async {
        guard current(env) == scope else { return }
        do {
            let map: [String: String] = try await env.api.get("/user-pref")
            guard current(env) == scope else { return }
            lastRead = (scope, Date())
            let defaults = UserDefaults.standard
            var remote = MobileLastDoingStore.parse(raw: map[key], uid: scope.uid)
            while current(env) == scope {
                let pending = defaults.string(forKey: scope.pendingKey)
                let merged = merge(remote + local(scope), uid: scope.uid)
                guard let raw = encode(merged, uid: scope.uid) else { return }
                publish(raw)
                guard let pending else { return }
                if merged != remote {
                    try await env.api.putVoid("/user-pref", body: ["key": key, "value": raw])
                    guard current(env) == scope else { return }
                }
                if defaults.string(forKey: scope.pendingKey) == pending {
                    defaults.removeObject(forKey: scope.pendingKey)
                    return
                }
                // 播放器或阅读器可能在写入期间关闭，新记录与刚完成的版本再合并一次。
                remote = merged
            }
        } catch {
            // 网络失败时保留该账号的本机待同步版本，下次进入首页重试。
        }
    }

    private static func isAllowed(_ entry: MobileDoingEntry) -> Bool {
        func mediaID(_ raw: String) -> Bool {
            if let number = Int64(raw), number > 0 { return true }
            return raw.count == 32 && raw.allSatisfy(\.isHexDigit)
        }
        switch entry.kind {
        case "CINEMA":
            return mediaID(entry.targetId) && (entry.episodeId.map(mediaID) ?? true)
        case "GAME":
            return MobileLastDoingStore.isGameDestination(entry.targetId)
        default:
            return (Int64(entry.targetId) ?? 0) > 0
        }
    }

    /// 先旧后新交给统一解析器，较新的字段覆盖旧值，未提供的阅读进度和分集保留。
    static func merge(_ entries: [MobileDoingEntry], uid: Int64) -> [MobileDoingEntry] {
        let ordered = entries.filter(isAllowed).sorted { $0.at < $1.at }
        return MobileLastDoingStore.parse(raw: encode(ordered, uid: uid), uid: uid)
    }

    static func encode(_ entries: [MobileDoingEntry], uid: Int64) -> String? {
        let items: [[String: Any]] = entries.map { entry in
            var value: [String: Any] = [
                "kind": entry.kind, "id": entry.targetId, "title": entry.title, "at": entry.at
            ]
            if let progress = entry.progress { value["progress"] = progress }
            if let episodeId = entry.episodeId { value["episodeId"] = episodeId }
            if let episodeCode = entry.episodeCode { value["episodeCode"] = episodeCode }
            if let authorId = entry.authorId { value["authorId"] = authorId }
            return value
        }
        let doc: [String: Any] = ["v": 1, "uid": uid, "items": items]
        guard let data = try? JSONSerialization.data(withJSONObject: doc, options: [.sortedKeys]) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
