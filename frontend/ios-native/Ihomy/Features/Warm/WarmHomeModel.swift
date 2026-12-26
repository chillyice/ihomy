import SwiftUI
import Observation
import UIKit

/// 对应 Web `utils/userPref.js`:本机即时缓存 + 登录后 `/user-pref` 整份后写覆盖 + 400ms 去抖上传。
/// 会话级缓存(远端映射 / 待上传 / 已上传)在切换账号时由 `resetPrefCache()` 清空。
@MainActor
final class WarmPrefSync {
    private enum SyncAction {
        case none
        case useRemote
        case pushLocal
    }

    private static let saveDebounce: UInt64 = 400_000_000
    private static let unsyncedPrefix = "ihomy:pref:unsynced:"

    private let defaults: UserDefaults
    private var boundSession: Int?
    private var userID: Int64?
    weak var environment: AppEnvironment? {
        didSet {
            let session = environment?.session
            if oldValue !== environment || boundSession != session?.sessionGeneration || userID != session?.user?.id {
                resetPrefCache()
                boundSession = session?.sessionGeneration
                userID = session?.user?.id
            }
        }
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    static func localKey(_ key: String, userID: Int64?, origin: URL = AppConfig.serverOrigin) -> String {
        "\(key):\(origin.absoluteString):\(userID.map(String.init) ?? "guest")"
    }

    private func key(_ name: String) -> String {
        Self.localKey(name, userID: userID)
    }

    private func current(_ env: AppEnvironment, _ run: Int) -> Bool {
        run == generation && environment === env && boundSession == env.session.sessionGeneration &&
        userID != nil && userID == env.session.user?.id && env.session.isLoggedIn
    }

    private var remoteMap: [String: String]?
    private var remoteTask: Task<[String: String]?, Never>?
    private var pending: [String: (localKey: String, value: String)] = [:]
    private var timers: [String: Task<Void, Never>] = [:]
    private var uploaded: [String: String] = [:]
    private var generation = 0

    static func decideSync(local: String?, remote: String?, unsynced: Bool) -> String {
        let localValue = normalized(local)
        let remoteValue = normalized(remote)
        if localValue == nil { return remoteValue == nil ? "none" : "use-remote" }
        if localValue == remoteValue { return "none" }
        if unsynced { return "push-local" }
        if remoteValue == nil { return "push-local" }
        return "use-remote"
    }

    private static func normalized(_ value: String?) -> String? {
        guard let value, !value.isEmpty else { return nil }
        return value
    }

    func readPref(_ localKey: String) -> String? {
        defaults.string(forKey: key(localKey))
    }

    private func writeLocal(_ localKey: String, _ value: String) {
        defaults.set(value, forKey: key(localKey))
    }

    private func readUnsynced(_ localKey: String) -> Bool {
        let key = Self.unsyncedPrefix + self.key(localKey)
        if let raw = defaults.string(forKey: key) {
            let value = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            return value == "1" || value == "true"
        }
        return defaults.bool(forKey: key)
    }

    private func markUnsynced(_ localKey: String, _ on: Bool) {
        let key = Self.unsyncedPrefix + self.key(localKey)
        if on {
            defaults.set("1", forKey: key)
        } else {
            defaults.removeObject(forKey: key)
        }
    }

    private func loadRemote(env: AppEnvironment, generation: Int) async -> [String: String]? {
        if let remoteMap { return remoteMap }
        if let remoteTask {
            let map = await remoteTask.value
            guard current(env, generation) else { return nil }
            if let map {
                remoteMap = map
                self.remoteTask = nil
                return map
            }
            self.remoteTask = nil
            return nil
        }
        let task = Task<[String: String]?, Never> { @MainActor [weak self, env] in
            guard self?.current(env, generation) == true, !Task.isCancelled else { return nil }
            do {
                let map: [String: String] = try await env.api.get("/user-pref")
                return map
            } catch {
                return nil
            }
        }
        remoteTask = task
        let map = await task.value
        guard current(env, generation) else { return nil }
        remoteTask = nil
        if let map {
            remoteMap = map
            return map
        }
        return nil
    }

    @discardableResult
    private func push(
        localKey: String,
        serverKey: String,
        value: String,
        env: AppEnvironment,
        generation: Int
    ) async -> Bool {
        guard !value.isEmpty, current(env, generation), !Task.isCancelled,
              value == readPref(localKey) else { return false }
        do {
            let body = WarmPrefBody(key: serverKey, value: value)
            try await env.api.putVoid("/user-pref", body: body)
            guard current(env, generation), value == readPref(localKey) else { return false }
            uploaded[serverKey] = value
            if remoteMap != nil { remoteMap?[serverKey] = value }
            markUnsynced(localKey, false)
            return true
        } catch {
            if current(env, generation), value == readPref(localKey) { markUnsynced(localKey, true) }
            return false
        }
    }

    func syncPref(localKey: String, serverKey: String, env: AppEnvironment) async -> String? {
        guard env.session.isLoggedIn else { return nil }
        environment = env
        let gen = generation
        guard let map = await loadRemote(env: env, generation: gen) else { return nil }
        guard current(env, gen), !Task.isCancelled else { return nil }
        let remote = Self.normalized(map[serverKey])
        let local = Self.normalized(readPref(localKey))
        let unsynced = readUnsynced(localKey)
        let action: SyncAction
        switch Self.decideSync(local: local, remote: remote, unsynced: unsynced) {
        case "use-remote": action = .useRemote
        case "push-local": action = .pushLocal
        default: action = .none
        }
        switch action {
        case .none:
            return nil
        case .useRemote:
            guard let remote else { return nil }
            writeLocal(localKey, remote)
            uploaded[serverKey] = remote
            return remote
        case .pushLocal:
            guard let local else { return nil }
            _ = await push(localKey: localKey, serverKey: serverKey, value: local, env: env, generation: gen)
            return nil
        }
    }

    func writePref(localKey: String, serverKey: String, value: String) {
        guard let env = environment, current(env, generation) else { return }
        writeLocal(localKey, value)
        timers[serverKey]?.cancel()
        timers[serverKey] = nil
        pending[serverKey] = nil
        let changed = value != uploaded[serverKey]
        markUnsynced(localKey, changed)
        if !changed { return }
        pending[serverKey] = (localKey, value)
        let gen = generation
        timers[serverKey] = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: Self.saveDebounce)
            guard !Task.isCancelled, let self, gen == self.generation else { return }
            self.flushPref(serverKey)
        }
    }

    func flushPref(_ serverKey: String? = nil) {
        let keys = serverKey.map { [$0] } ?? Array(pending.keys)
        for key in keys {
            guard let item = pending[key] else { continue }
            timers[key]?.cancel()
            timers[key] = nil
            pending[key] = nil
            guard let env = environment, current(env, generation) else { continue }
            let gen = generation
            let localKey = item.localKey
            let value = item.value
            Task { @MainActor [weak self] in
                _ = await self?.push(localKey: localKey, serverKey: key, value: value, env: env, generation: gen)
            }
        }
    }

    func resetPrefCache() {
        generation += 1
        pending.removeAll()
        uploaded.removeAll()
        for task in timers.values { task.cancel() }
        timers.removeAll()
        remoteTask?.cancel()
        remoteTask = nil
        remoteMap = nil
    }
}

private struct WarmPrefBody: Encodable {
    let key: String
    let value: String
}

/// 暖居首页状态容器:直接翻译 `WarmHome.vue` 的布局、数据源、拖拽/缩放、偏好同步与编辑状态。
@MainActor
@Observable
final class WarmHomeModel {
    struct FeedScope {
        let scope: String
    }

    var layout: [WarmWidgetLayout]
    var snapshot = WarmHomeSnapshot()
    var states: [String: WarmCardLoadState] = [:]
    var itemMapState: WarmCardLoadState?
    var itemListState: WarmCardLoadState?
    var attempts: [String: Int] = [:]
    var notifyUnread: Int = 0
    var clockNow: Date = Date()
    var weatherNight: Bool = true
    var styleMenuId: String?
    var reorderPreview: WarmReorderPreview?
    var resizeState: WarmResizeState?
    var dropPreview: WarmDropPreview?
    var gridFrames: [String: CGRect] = [:]
    var gridSize: CGSize = .zero

    let dailyPrefs: WarmDailyPrefs

    @ObservationIgnored private var previousScope: [String: String] = [:]
    @ObservationIgnored private var dailyLoaded = false
    @ObservationIgnored private var homeScope: String?
    @ObservationIgnored private var sessionScope: String?
    @ObservationIgnored private var layoutTouched = false
    @ObservationIgnored private var started = false
    @ObservationIgnored private var prefSync = WarmPrefSync()
    @ObservationIgnored private weak var store: WarmHomeStore?
    @ObservationIgnored private var reorderSession: ReorderSession?

    private struct ReorderSession {
        let id: String
        let startLocation: CGPoint
        let frame: CGRect
        let index: Int
        var activated: Bool
    }

    init() {
        layout = WarmWidgetCatalog.defaultLayout
        dailyPrefs = WarmDailyPrefs.load()
    }

    // MARK: - 会话 / 初始化

    func configure(env: AppEnvironment, store: WarmHomeStore) {
        self.store = store
        prefSync.environment = env
        if !started {
            layout = localLayout()
            started = true
            syncAddedCodes()
        }
    }

    func scope(_ env: AppEnvironment) -> String {
        let user = env.session.user
        let id = user?.id.map(String.init) ?? "null"
        let family = user?.familyId.map(String.init) ?? "null"
        return "\(id)|\(family)|\(env.session.isLoggedIn)"
    }

    func syncSession(env: AppEnvironment) async {
        let current = scope(env)
        if let previous = sessionScope {
            if previous != current {
                sessionScope = current
                prefSync.resetPrefCache()
                prefSync.environment = env
                layout = localLayout()
                syncAddedCodes()
                layoutTouched = false
                homeScope = nil
                snapshot.home = nil
                notifyUnread = 0
            }
        } else {
            sessionScope = current
        }
        await applyRemoteLayout(env: env)
    }

    func flushPrefs() {
        prefSync.flushPref()
    }

    private func localLayout() -> [WarmWidgetLayout] {
        WarmWidgetCatalog.parse(prefSync.readPref(WarmWidgetCatalog.storageKey)) ?? WarmWidgetCatalog.defaultLayout
    }

    private func saveLayout() {
        layoutTouched = true
        prefSync.writePref(
            localKey: WarmWidgetCatalog.storageKey,
            serverKey: WarmWidgetCatalog.prefKey,
            value: WarmWidgetCatalog.encode(layout)
        )
    }

    private func applyRemoteLayout(env: AppEnvironment) async {
        let raw = await prefSync.syncPref(
            localKey: WarmWidgetCatalog.storageKey,
            serverKey: WarmWidgetCatalog.prefKey,
            env: env
        )
        guard let raw, !raw.isEmpty, !layoutTouched, store?.editMode != true else { return }
        if let parsed = WarmWidgetCatalog.parse(raw) {
            layout = parsed
            syncAddedCodes()
        }
    }

    private func syncAddedCodes() {
        var codes = Set<String>()
        for entry in layout {
            if entry.id.hasPrefix("link:") {
                codes.insert(String(entry.id.dropFirst(5)))
            } else if let module = WarmWidgetCatalog.widgetModule[entry.id] {
                codes.insert(module)
            }
        }
        store?.addedCodes = codes
    }

    // MARK: - 可见条目与数据源判定

    private func isFeatureVisibleNow(_ code: String, env: AppEnvironment) -> Bool {
        WarmFeatureGateVisibility.isVisible(featureId: code, userId: env.session.user?.id)
    }

    private func canShow(_ entry: WarmGridEntry, env: AppEnvironment) -> Bool {
        let base = entry.baseOf
        if base == "finance", !WarmHomeVisibility.canReadBook(env.session.user, isLoggedIn: env.session.isLoggedIn) {
            return false
        }
        if !env.session.isLoggedIn, WarmHomeVisibility.guestHiddenBases.contains(base) {
            return false
        }
        if let code = entry.moduleCode, !isFeatureVisibleNow(code, env: env) {
            return false
        }
        return true
    }

    func displayEntries(env: AppEnvironment) -> [WarmGridEntry] {
        var list: [WarmGridEntry] = layout.compactMap { entry in
            guard let resolved = WarmWidgetCatalog.resolve(entry) else { return nil }
            return WarmGridEntry(resolved: resolved)
        }
        if let rp = reorderPreview {
            if let from = list.firstIndex(where: { $0.id == rp.id }) {
                let source = list.remove(at: from)
                if let sourceWidget = source.resolvedWidget {
                    let at = min(max(rp.index, 0), list.count)
                    list.insert(WarmGridEntry.slot(source: sourceWidget), at: at)
                }
                list.append(source)
            }
        } else if let dp = dropPreview {
            let id = WarmWidgetCatalog.moduleDefaultWidget[dp.code] ?? "link:\(dp.code)"
            let preview = WarmGridEntry.dropPreview(
                id: "__preview__",
                label: dp.label,
                icon: dp.icon,
                hint: "松手放置",
                span: WarmWidgetCatalog.defaultSpan(id),
                row: WarmWidgetCatalog.defaultRow(id)
            )
            let at = min(max(dp.index, 0), list.count)
            list.insert(preview, at: at)
        }
        return list.filter { canShow($0, env: env) }
    }

    private func visibleCard(base: String, env: AppEnvironment) -> WarmGridEntry? {
        displayEntries(env: env).first { $0.baseOf == base && !$0.isCompact }
    }

    private func visibleCard(id: String, env: AppEnvironment) -> WarmGridEntry? {
        displayEntries(env: env).first { $0.id == id && !$0.isCompact }
    }

    func hasCard(_ base: String, env: AppEnvironment) -> Bool {
        visibleCard(base: base, env: env) != nil
    }

    func hasCardStyle(_ id: String, env: AppEnvironment) -> Bool {
        visibleCard(id: id, env: env) != nil
    }

    func itemMode(env: AppEnvironment) -> String {
        guard let card = visibleCard(base: "item", env: env) else { return "0" }
        return card.row >= 3 ? "m" : "l"
    }

    private func hasMap(env: AppEnvironment) -> Bool {
        itemMode(env: env) == "m"
    }

    private func hasItemList(env: AppEnvironment) -> Bool {
        itemMode(env: env) == "l"
    }

    func cardState(for entry: WarmGridEntry, env: AppEnvironment) -> WarmCardLoadState? {
        let key = entry.dataKey
        guard !key.isEmpty else { return nil }
        if key == "item" {
            return hasMap(env: env) ? itemMapState : itemListState
        }
        return states[key]
    }

    func trigger(for key: String, env: AppEnvironment) -> String {
        let scopeKey = scope(env)
        let attempt = attempts[key] ?? 0
        switch key {
        case "feed":
            return "\(hasCard("feed", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "reminder":
            return "\(hasCard("reminder", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "finance", "holding":
            return "\(hasCardStyle("finance", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "ledger":
            return "\(hasCardStyle("finance:trend", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "wish":
            return "\(hasCard("wish", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "task":
            return "\(hasCard("task", env: env) ? 1 : 0)|\(scopeKey)|\(attempt)"
        case "item":
            return "\(itemMode(env: env))|\(scopeKey)|\(attempt)"
        case "daily":
            return "\(hasCard("daily", env: env) ? 1 : 0)"
        default:
            return "\(scopeKey)|\(attempt)"
        }
    }

    func retry(_ key: String) {
        attempts[key] = (attempts[key] ?? 0) + 1
    }

    // MARK: - 公共取数辅助

    private func optionalToken(_ env: AppEnvironment) async -> String? {
        await env.session.validAccessToken()
    }

    private func publicGet<T: Decodable>(
        _ env: AppEnvironment,
        _ path: String,
        query: [URLQueryItem] = []
    ) async throws -> T {
        let token = await optionalToken(env)
        return try await env.http.get(path, query: query, token: token)
    }

    private func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        return Task.isCancelled
    }

    // MARK: - 家族首页 / 天气 / 未读数

    func loadHome(env: AppEnvironment, scope: String) async {
        if homeScope != scope {
            homeScope = scope
            snapshot.home = nil
        }
        do {
            let home: WarmPublicHome = try await publicGet(env, "/public/home")
            guard !Task.isCancelled else { return }
            snapshot.home = home
        } catch {
            // 失败保留已有家庭信息;首次失败保持空态
        }
    }

    private func fetchWeather(_ env: AppEnvironment) async -> WarmWeather? {
        do {
            let value: WarmWeather = try await publicGet(env, "/public/weather")
            return value
        } catch {
            return nil
        }
    }

    private func fetchWeatherDetail(_ env: AppEnvironment) async -> WarmWeatherDetail? {
        do {
            let value: WarmWeatherDetail = try await publicGet(env, "/public/weather/detail")
            return value
        } catch {
            return nil
        }
    }

    private func fetchSunInfo(_ env: AppEnvironment) async -> WarmSunInfo? {
        do {
            let value: WarmSunInfo = try await publicGet(env, "/public/sun-info")
            return value
        } catch {
            return nil
        }
    }

    func loadWeather(env: AppEnvironment) async {
        async let weather = fetchWeather(env)
        async let detail = fetchWeatherDetail(env)
        async let sun = fetchSunInfo(env)
        let (weatherValue, detailValue, sunValue) = await (weather, detail, sun)
        guard !Task.isCancelled else { return }
        if let weatherValue { snapshot.weather = weatherValue }
        if let detailValue { snapshot.weatherDetail = detailValue }
        if let sunValue {
            let altitude = sunValue.current?.altitude
            weatherNight = altitude.map { $0 < -0.833 } ?? true
        }
    }

    func loadNotifyUnread(env: AppEnvironment) async {
        guard env.session.isLoggedIn else {
            notifyUnread = 0
            return
        }
        do {
            let count: Int64 = try await env.api.get("/notification/unread-count")
            guard !Task.isCancelled else { return }
            notifyUnread = Int(count)
        } catch {
            // 未读数失败静默
        }
    }

    func refreshClock() {
        clockNow = Date()
    }

    // MARK: - 独立卡片数据源(对应 useHomeCardData:show / scope 变化时清空,重试保留旧数据)

    private func beginRun(
        key: String,
        active: Bool,
        scope: String,
        clear: () -> Void
    ) -> Bool {
        if previousScope[key] != scope || !active {
            clear()
            previousScope[key] = scope
        }
        if !active {
            states[key] = nil
            return false
        }
        states[key] = .loading
        return true
    }

    private func finishRun(key: String, error: Error) {
        if isCancellation(error) {
            states[key] = nil
        } else {
            states[key] = .failed
        }
    }

    func runFeed(env: AppEnvironment, scope: String) async {
        let active = hasCard("feed", env: env)
        guard beginRun(key: "feed", active: active, scope: scope, clear: { snapshot.feed = [] }) else { return }
        do {
            let query = [URLQueryItem(name: "limit", value: "20")]
            let items: [FeedItem]
            if env.session.isLoggedIn {
                items = try await env.api.get("/home/feed", query: query)
            } else {
                items = try await publicGet(env, "/public/feed", query: query)
            }
            guard !Task.isCancelled else { states["feed"] = nil; return }
            snapshot.feed = items
            states["feed"] = .loaded
        } catch {
            finishRun(key: "feed", error: error)
        }
    }

    func runReminder(env: AppEnvironment, scope: String) async {
        let active = hasCard("reminder", env: env)
        guard beginRun(key: "reminder", active: active, scope: scope, clear: { snapshot.today = nil }) else { return }
        do {
            let today: PlanTodayResponse = try await env.api.get("/plan/today")
            guard !Task.isCancelled else { states["reminder"] = nil; return }
            snapshot.today = today
            states["reminder"] = .loaded
        } catch {
            finishRun(key: "reminder", error: error)
        }
    }

    func runFinance(env: AppEnvironment, scope: String) async {
        let active = hasCardStyle("finance", env: env)
        guard beginRun(key: "finance", active: active, scope: scope, clear: { snapshot.book = nil }) else { return }
        do {
            let summary: WarmBookSummary = try await env.api.get("/book/summary")
            guard !Task.isCancelled else { states["finance"] = nil; return }
            snapshot.book = summary
            states["finance"] = .loaded
        } catch {
            finishRun(key: "finance", error: error)
        }
    }

    func runHolding(env: AppEnvironment, scope: String) async {
        let active = hasCardStyle("finance", env: env)
        guard beginRun(key: "holding", active: active, scope: scope, clear: { snapshot.financeList = [] }) else { return }
        do {
            let list: [WarmFinanceProduct] = try await env.api.get("/finance/list")
            guard !Task.isCancelled else { states["holding"] = nil; return }
            snapshot.financeList = list
            states["holding"] = .loaded
        } catch {
            finishRun(key: "holding", error: error)
        }
    }

    func runLedger(env: AppEnvironment, scope: String) async {
        let active = hasCardStyle("finance:trend", env: env)
        guard beginRun(key: "ledger", active: active, scope: scope, clear: { snapshot.ledger = nil }) else { return }
        do {
            let ledger: WarmLedgerResponse = try await env.api.get("/book/ledger")
            guard !Task.isCancelled else { states["ledger"] = nil; return }
            snapshot.ledger = ledger
            states["ledger"] = .loaded
        } catch {
            finishRun(key: "ledger", error: error)
        }
    }

    func runWish(env: AppEnvironment, scope: String) async {
        let active = hasCard("wish", env: env)
        guard beginRun(key: "wish", active: active, scope: scope, clear: { snapshot.wishes = [] }) else { return }
        do {
            let list: [WishItem]
            if env.session.isLoggedIn {
                list = try await env.api.get("/wish/list")
            } else {
                list = try await publicGet(env, "/wish/list")
            }
            guard !Task.isCancelled else { states["wish"] = nil; return }
            snapshot.wishes = list
            states["wish"] = .loaded
        } catch {
            finishRun(key: "wish", error: error)
        }
    }

    func runTask(env: AppEnvironment, scope: String) async {
        let active = hasCard("task", env: env)
        guard beginRun(key: "task", active: active, scope: scope, clear: { snapshot.tasks = [] }) else { return }
        do {
            let response: WarmTaskList = try await env.api.get("/task/list")
            guard !Task.isCancelled else { states["task"] = nil; return }
            snapshot.tasks = response.items.filter { $0.status != "CANCELLED" }
            states["task"] = .loaded
        } catch {
            finishRun(key: "task", error: error)
        }
    }

    private func emptyFloorPlan() -> WarmFloorPlanPayload {
        WarmFloorPlanPayload(
            houseId: nil,
            houseName: nil,
            floor: nil,
            imageUrl: nil,
            scale: 100,
            rooms: [],
            furnitures: [],
            items: []
        )
    }

    private func clearItemImage(_ house: WarmItemHouse?, floor: Int?, data: WarmFloorPlanPayload?) {
        snapshot.itemHouse = house
        snapshot.itemFloorPlan = house == nil ? emptyFloorPlan() : (data ?? emptyFloorPlan())
        snapshot.itemImgTransform = nil
        snapshot.itemImgSize = nil
        snapshot.itemImage = nil
        if let house, let floor {
            if let transform = WarmFloorPlan.imageTransform(house.floorPlans, floor: floor) {
                snapshot.itemImgTransform = transform
            }
        }
    }

    private func loadItemImage(houseId: Int64, imageUrl: String, env: AppEnvironment) async {
        guard !imageUrl.isEmpty, let url = AppConfig.fileURL(imageUrl) else { return }
        do {
            let data: Data
            if AppConfig.isSameOrigin(url) {
                data = try await env.api.rawFileData(url: url)
            } else {
                data = try await env.http.rawData(url)
            }
            guard !Task.isCancelled else { return }
            guard let image = UIImage(data: data) else { return }
            guard snapshot.itemHouse?.id == houseId, snapshot.itemFloorPlan?.imageUrl == imageUrl else { return }
            let width = Double(image.cgImage?.width ?? Int(image.size.width * image.scale))
            let height = Double(image.cgImage?.height ?? Int(image.size.height * image.scale))
            snapshot.itemImgSize = (width, height)
            snapshot.itemImage = image
        } catch {
            // 户型底图加载失败不改变已就绪状态
        }
    }

    func runItem(env: AppEnvironment, scope: String) async {
        let map = hasMap(env: env)
        let list = hasItemList(env: env)
        if previousScope["item"] != scope {
            clearItemImage(nil, floor: nil, data: nil)
            snapshot.items = []
            previousScope["item"] = scope
        }
        if !map {
            clearItemImage(nil, floor: nil, data: nil)
            itemMapState = nil
        }
        if !list {
            snapshot.items = []
            itemListState = nil
        }
        if map {
            itemMapState = .loading
            do {
                let houses: [WarmItemHouse] = try await env.api.get("/item/house/list")
                let house = houses.first
                guard let house else {
                    guard !Task.isCancelled else { itemMapState = nil; return }
                    clearItemImage(nil, floor: nil, data: nil)
                    itemMapState = .loaded
                    return
                }
                let floor = WarmFloorPlan.defaultFloor(house.floorPlans)
                let query = [
                    URLQueryItem(name: "houseId", value: String(house.id)),
                    URLQueryItem(name: "floor", value: String(floor))
                ]
                let data: WarmFloorPlanPayload = try await env.api.get("/item/floor-plan", query: query)
                guard !Task.isCancelled else { itemMapState = nil; return }
                clearItemImage(house, floor: floor, data: data)
                itemMapState = .loaded
                if let imageUrl = data.imageUrl, !imageUrl.isEmpty {
                    await loadItemImage(houseId: house.id, imageUrl: imageUrl, env: env)
                }
            } catch {
                if isCancellation(error) {
                    itemMapState = nil
                } else {
                    itemMapState = .failed
                }
            }
        }
        if list {
            itemListState = .loading
            do {
                let query = [URLQueryItem(name: "limit", value: "5")]
                let rows: [ItemRow] = try await env.api.get("/item/list", query: query)
                guard !Task.isCancelled else { itemListState = nil; return }
                snapshot.items = rows
                itemListState = .loaded
            } catch {
                if isCancellation(error) {
                    itemListState = nil
                } else {
                    itemListState = .failed
                }
            }
        }
    }

    // MARK: - 每日一图 / 每日知识(对应 useDaily:偏好读一次,失败静默,换一条只重拉知识)

    private enum KnowledgeOutcome {
        case failed
        case success(String)
    }

    private func fetchDailyImage(env: AppEnvironment) async -> WarmDailyImage? {
        guard dailyPrefs.imageOn else { return nil }
        do {
            let value: WarmDailyImage = try await publicGet(env, "/public/daily-image")
            return value
        } catch {
            return nil
        }
    }

    private func fetchDailyKnowledge(env: AppEnvironment) async -> KnowledgeOutcome {
        guard dailyPrefs.knowledgeOn else { return .failed }
        do {
            let types = dailyPrefs.types.joined(separator: ",")
            let value: WarmDailyKnowledge = try await publicGet(
                env,
                "/public/daily-knowledge",
                query: [URLQueryItem(name: "types", value: types)]
            )
            return .success(value.content ?? "")
        } catch {
            return .failed
        }
    }

    func runDaily(env: AppEnvironment, scope: String) async {
        guard hasCard("daily", env: env), !dailyLoaded else { return }
        dailyLoaded = true
        async let image = fetchDailyImage(env: env)
        async let knowledge = fetchDailyKnowledge(env: env)
        let (imageValue, knowledgeValue) = await (image, knowledge)
        if let imageValue { snapshot.dailyImage = imageValue }
        if case .success(let content) = knowledgeValue {
            snapshot.dailyKnowledge = content
        }
    }

    func reloadDaily(env: AppEnvironment) async {
        guard dailyPrefs.knowledgeOn else { return }
        do {
            let types = dailyPrefs.types.joined(separator: ",")
            let value: WarmDailyKnowledge = try await publicGet(
                env,
                "/public/daily-knowledge",
                query: [URLQueryItem(name: "types", value: types)]
            )
            guard !Task.isCancelled else { return }
            snapshot.dailyKnowledge = value.content ?? ""
        } catch {
            // 换一条失败保留原内容
        }
    }

    // MARK: - 布局编辑(与 Web WarmHome.vue 同步:仅排序/侧栏拖入/退出编辑时落盘)

    func availableWidgets() -> [WarmWidgetDef] {
        let present = Set(layout.map { $0.id })
        return WarmWidgetCatalog.defs.filter { !present.contains($0.id) }
    }

    func styleOptions(for id: String) -> [WarmWidgetDef] {
        WarmWidgetCatalog.siblings(of: id)
    }

    private func applyLocalLayout(_ entries: [WarmWidgetLayout]) {
        layout = entries.filter { WarmWidgetCatalog.resolve($0) != nil }
        syncAddedCodes()
    }

    func addWidget(_ id: String) {
        if layout.contains(where: { $0.id == id }) {
            store?.showToast("该组件已在首页")
            return
        }
        applyLocalLayout(layout + [WarmWidgetLayout(
            id: id,
            span: WarmWidgetCatalog.defaultSpan(id),
            row: WarmWidgetCatalog.defaultRow(id)
        )])
        let label = WarmWidgetCatalog.resolve(WarmWidgetLayout(
            id: id,
            span: WarmWidgetCatalog.defaultSpan(id),
            row: WarmWidgetCatalog.defaultRow(id)
        ))?.label ?? ""
        store?.showToast("已添加 \(label) 组件")
    }

    func removeWidget(_ entry: WarmGridEntry) {
        applyLocalLayout(layout.filter { $0.id != entry.id })
    }

    func toggleStyleMenu(_ id: String) {
        styleMenuId = styleMenuId == id ? nil : id
    }

    func switchStyle(from entry: WarmGridEntry, to targetId: String) {
        styleMenuId = nil
        guard let index = layout.firstIndex(where: { $0.id == entry.id }),
              WarmWidgetCatalog.def(for: targetId) != nil else { return }
        var next = layout
        let current = next[index]
        next[index] = WarmWidgetLayout(
            id: targetId,
            span: current.span,
            row: current.row,
            featured: current.featured
        )
        applyLocalLayout(next)
    }

    func resetLayout() {
        layout = WarmWidgetCatalog.defaultLayout
        syncAddedCodes()
        store?.showToast("布局已重置")
    }

    func handleEditModeChange(_ editOn: Bool) {
        if editOn {
            cancelReorder()
            resizeState = nil
        } else {
            cancelReorder()
            styleMenuId = nil
            resizeState = nil
            saveLayout()
        }
    }

    // MARK: - 侧栏拖入预览(对应 useWarmWidgetDrag 回调)

    private func previewMeta(_ code: String) -> (label: String, icon: String)? {
        if let defaultId = WarmWidgetCatalog.moduleDefaultWidget[code],
           let def = WarmWidgetCatalog.def(for: defaultId) {
            return (def.label, def.icon)
        }
        if let meta = WarmLinkMeta.meta(for: code) {
            return (meta.label, meta.icon)
        }
        return nil
    }

    private func insertionIndexAt(
        entries: [WarmGridEntry],
        x: CGFloat,
        y: CGFloat,
        current: Int?,
        sourceId: String
    ) -> Int {
        guard gridSize.width > 0 else { return current ?? 0 }
        var boxes: [WarmInsertBox] = []
        for entry in entries {
            if reorderPreview != nil, entry.id == sourceId { continue }
            guard let frame = gridFrames[entry.id] else { continue }
            let boxId = entry.id == "__slot__" ? sourceId : entry.id
            boxes.append(WarmInsertBox(id: boxId, rect: frame))
        }
        let others = layout.filter { $0.id != sourceId }
        let gridRect = CGRect(origin: .zero, size: gridSize)
        return WarmDragInsert.pickInsertIndex(
            boxes: boxes,
            others: others,
            x: x,
            y: y,
            current: current,
            sourceId: sourceId,
            gridRect: gridRect
        )
    }

    func updateDropPreview(at location: CGPoint, env: AppEnvironment, store: WarmHomeStore) {
        guard let code = store.draggingCode else { return }
        let inside = location.x >= 0 && location.y >= 0
            && location.x <= gridSize.width && location.y <= gridSize.height
        if inside {
            let entries = displayEntries(env: env)
            let idx = insertionIndexAt(
                entries: entries,
                x: location.x,
                y: location.y,
                current: dropPreview?.index,
                sourceId: "__preview__"
            )
            let current = dropPreview
            if current == nil || current?.code != code || current?.index != idx {
                let meta = previewMeta(code)
                dropPreview = WarmDropPreview(
                    code: code,
                    label: meta?.label ?? "新组件",
                    icon: meta?.icon ?? "✨",
                    index: idx
                )
            }
        } else if dropPreview != nil {
            dropPreview = nil
        }
    }

    func clearDropPreview() {
        if dropPreview != nil { dropPreview = nil }
    }

    private func insertWidgetAt(code: String, index: Int, env: AppEnvironment, store: WarmHomeStore) {
        let id = WarmWidgetCatalog.moduleDefaultWidget[code] ?? "link:\(code)"
        let span = WarmWidgetCatalog.defaultSpan(id)
        let row = WarmWidgetCatalog.defaultRow(id)
        guard let resolved = WarmWidgetCatalog.resolve(WarmWidgetLayout(id: id, span: span, row: row)) else {
            dropPreview = nil
            return
        }
        if layout.contains(where: { $0.id == id }) {
            store.showToast("该组件已在首页")
            dropPreview = nil
            return
        }
        dropPreview = nil
        var next = layout
        let at = min(max(index, 0), next.count)
        next.insert(WarmWidgetLayout(id: id, span: span, row: row), at: at)
        applyLocalLayout(next)
        saveLayout()
        store.showToast("已添加 \(resolved.label) 组件")
    }

    func performSidebarDrop(env: AppEnvironment, store: WarmHomeStore) {
        guard let dp = dropPreview else { return }
        insertWidgetAt(code: dp.code, index: dp.index, env: env, store: store)
    }

    // MARK: - 卡片排序

    func beginReorder(entry: WarmGridEntry, startLocation: CGPoint, env: AppEnvironment) {
        guard let store, store.editMode,
              resizeState == nil, store.draggingCode == nil, reorderPreview == nil else { return }
        guard let frame = gridFrames[entry.id],
              let index = layout.firstIndex(where: { $0.id == entry.id }) else { return }
        reorderSession = ReorderSession(
            id: entry.id,
            startLocation: startLocation,
            frame: frame,
            index: index,
            activated: false
        )
    }

    func updateReorder(location: CGPoint, env: AppEnvironment) {
        guard var session = reorderSession else { return }
        let dx = location.x - session.startLocation.x
        let dy = location.y - session.startLocation.y
        if !session.activated {
            guard hypot(dx, dy) >= 5 else { return }
            session.activated = true
            reorderSession = session
            let grabOffset = CGPoint(
                x: session.startLocation.x - session.frame.minX,
                y: session.startLocation.y - session.frame.minY
            )
            reorderPreview = WarmReorderPreview(
                id: session.id,
                index: session.index,
                width: session.frame.width,
                height: session.frame.height,
                pointer: location,
                grabOffset: grabOffset
            )
            return
        }
        guard var preview = reorderPreview, preview.id == session.id else { return }
        let entries = displayEntries(env: env)
        preview.index = insertionIndexAt(
            entries: entries,
            x: location.x,
            y: location.y,
            current: preview.index,
            sourceId: session.id
        )
        preview.pointer = location
        reorderPreview = preview
    }

    func endReorder(location: CGPoint, env: AppEnvironment) {
        guard let session = reorderSession else { return }
        reorderSession = nil
        guard session.activated, let preview = reorderPreview, preview.id == session.id else {
            reorderPreview = nil
            return
        }
        let entries = displayEntries(env: env)
        let finalIndex = insertionIndexAt(
            entries: entries,
            x: location.x,
            y: location.y,
            current: preview.index,
            sourceId: session.id
        )
        reorderPreview = nil
        guard let from = layout.firstIndex(where: { $0.id == session.id }) else { return }
        guard finalIndex != from else { return }
        var next = layout
        let source = next.remove(at: from)
        let at = min(max(finalIndex, 0), next.count)
        next.insert(source, at: at)
        layout = next
        syncAddedCodes()
        saveLayout()
    }

    func cancelReorder() {
        reorderSession = nil
        if reorderPreview != nil { reorderPreview = nil }
    }

    // MARK: - 卡片缩放

    func beginResize(entry: WarmGridEntry, startLocation: CGPoint, env: AppEnvironment) {
        guard let store, store.editMode,
              reorderPreview == nil, resizeState == nil, store.draggingCode == nil else { return }
        guard let frame = gridFrames[entry.id],
              let item = layout.first(where: { $0.id == entry.id }),
              gridSize.width > 0 else { return }
        let colW = WarmGridMetrics.columnWidth(gridSize.width)
        resizeState = WarmResizeState(
            id: entry.id,
            startLocation: startLocation,
            startWidth: frame.width,
            startHeight: frame.height,
            colW: colW,
            currentSpan: item.span,
            currentRow: item.row
        )
    }

    func updateResize(location: CGPoint) {
        guard var state = resizeState else { return }
        let dx = location.x - state.startLocation.x
        let dy = location.y - state.startLocation.y
        let targetWidth = state.startWidth + dx
        let targetHeight = state.startHeight + dy
        let bestSpan = WarmDragInsert.nearestSpan(targetWidth: targetWidth, colW: state.colW)
        let bestRow = WarmDragInsert.nearestRow(targetHeight: targetHeight)
        if bestSpan != state.currentSpan || bestRow != state.currentRow {
            state.currentSpan = bestSpan
            state.currentRow = bestRow
            resizeState = state
            if let index = layout.firstIndex(where: { $0.id == state.id }) {
                layout[index].span = bestSpan
                layout[index].row = bestRow
            }
        }
    }

    func endResize() {
        resizeState = nil
    }

    // MARK: - 卡片点击路由

    func openTile(_ entry: WarmGridEntry, env: AppEnvironment) -> Bool {
        guard let route = entry.tileRoute else { return false }
        env.router.open(route)
        return true
    }

    func openCard(_ entry: WarmGridEntry, env: AppEnvironment) -> Bool {
        guard let route = entry.cardRoute else { return false }
        env.router.open(route)
        return true
    }
}
