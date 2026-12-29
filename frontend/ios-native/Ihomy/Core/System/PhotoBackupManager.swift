import Foundation
import Network
import Observation
import Photos
import UIKit

/// 扫描与完成分开记录。网络重试复用上传原图的内容哈希，由服务端按家庭去重。
struct PhotoBackupQueue: Codable {
    var enabled = false
    var wifiOnly = true
    var chargingOnly = false
    var suspended: Bool? // 旧版队列没有这个字段
    var deviceKey = ""
    var albumID: Int64?
    var pending: [String] = []
    var transfers: [UUID: String] = [:]
    var failures: [String: String] = [:]
    var completed: Set<String> = []
    var skipped = 0

    static func validKey(_ value: String) -> Bool {
        value.range(of: #"^(?:android|ios|mac):[A-Za-z0-9_-]{1,56}\z"#, options: .regularExpression) != nil
    }

    mutating func discover(_ ids: [String]) {
        var known = completed.union(pending).union(transfers.values).union(failures.keys)
        pending.append(contentsOf: ids.filter { known.insert($0).inserted })
    }

    mutating func finish(_ id: UUID, result: Result<Bool, BackupError>) {
        guard let asset = transfers.removeValue(forKey: id) else { return }
        switch result {
        case .success(let duplicate):
            if completed.insert(asset).inserted, duplicate { skipped += 1 }
        case .failure(let error):
            failures[asset] = error.message
        }
    }

    mutating func recover(active: Set<UUID>) {
        for (requestID, asset) in transfers where !active.contains(requestID) {
            transfers.removeValue(forKey: requestID)
            pending.append(asset)
        }
    }

    mutating func retryFailed() {
        pending.append(contentsOf: failures.keys)
        failures.removeAll()
    }
}

@MainActor
@Observable
final class PhotoBackupManager {
    static let shared = PhotoBackupManager()

    private(set) var queue = PhotoBackupQueue()
    private(set) var status = ""
    private(set) var scope = ""
    private(set) var scanning = false
    private(set) var progress: [UUID: PhotoTransferProgress] = [:]
    private(set) var limited = false

    @ObservationIgnored private weak var session: SessionStore?
    @ObservationIgnored private var worker: Task<Void, Never>?
    @ObservationIgnored private var backgroundCompletion: (() -> Void)?
    @ObservationIgnored private lazy var transport = PhotoBackupTransport().makeSession()
    @ObservationIgnored private var monitor: NWPathMonitor?
    @ObservationIgnored private var batteryObserver: NSObjectProtocol?
    @ObservationIgnored private var wifi = false
    @ObservationIgnored private var revision = 0

    private init() {}

    private func manifest(_ owner: String) throws -> URL {
        try PhotoBackupFiles.directory().appendingPathComponent("queue-\(owner).json")
    }

    private func restore(_ owner: String) throws {
        let url = try manifest(owner)
        if FileManager.default.fileExists(atPath: url.path) {
            queue = try JSONDecoder().decode(PhotoBackupQueue.self, from: Data(contentsOf: url))
        } else {
            queue = PhotoBackupQueue()
        }
        scope = owner
    }

    private func save() throws {
        guard !scope.isEmpty else { throw CancellationError() }
        try JSONEncoder().encode(queue).write(to: manifest(scope),
            options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    private func isCurrent(_ revision: Int) -> Bool {
        guard let session else { return false }
        return self.revision == revision && !session.isReview && session.isLoggedIn &&
            session.accountGate.phase == .ready && session.familyScopeKey == scope
    }

    func activate(session: SessionStore) async {
        guard !session.isReview else { return }
        guard session.isLoggedIn, session.user?.familyId != nil, session.user?.id != nil else {
            detach()
            return
        }
        if scope != session.familyScopeKey {
            detach()
            do {
                try restore(session.familyScopeKey)
            } catch {
                status = "无法读取备份记录，请稍后重试。"
                return
            }
        }
        self.session = session
        if queue.suspended == true { status = "已暂停，进度已保留" }
        else if queue.enabled { scan() }
    }

    func setEnabled(_ enabled: Bool, session: SessionStore, existingKey: String = "") async {
        guard !session.isReview, session.accountGate.phase == .ready else { return }
        if scope != session.familyScopeKey { await activate(session: session) }
        guard !scope.isEmpty, session.isLoggedIn, session.familyScopeKey == scope else { return }
        if enabled {
            let generation = revision
            let permission = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
            guard isCurrent(generation) else { return }
            guard permission == .authorized || permission == .limited else {
                status = "需要照片权限，请在系统设置中允许访问。"
                return
            }
            if queue.deviceKey.isEmpty {
                let key = existingKey.trimmingCharacters(in: .whitespacesAndNewlines)
                guard key.isEmpty || PhotoBackupQueue.validKey(key) else {
                    status = "旧备份标识无效，请检查后重试。"
                    return
                }
                queue.deviceKey = key.isEmpty ? "ios:" + UUID().uuidString.lowercased() : key
            }
        } else {
            pause()
            status = "已暂停自动备份"
        }
        queue.enabled = enabled
        queue.suspended = nil
        do {
            try save()
            if enabled { scan() }
        } catch {
            status = "无法保存设置，请检查可用空间。"
        }
    }

    func setSuspended(_ value: Bool) {
        guard queue.enabled, isCurrent(revision) else { return }
        queue.suspended = value
        if value { pause() }
        do {
            try save()
            if value { status = "已暂停，进度已保留" }
            else { scan() }
        } catch { status = "无法保存进度，请检查可用空间。" }
    }

    func retry(_ asset: String) {
        guard queue.enabled, queue.suspended != true, isCurrent(revision),
              queue.failures.removeValue(forKey: asset) != nil else { return }
        queue.discover([asset])
        do {
            try save()
            scan()
        } catch { status = "无法保存进度，请检查可用空间。" }
    }

    func updateProgress(_ id: UUID, _ value: PhotoTransferProgress) {
        guard queue.enabled, queue.suspended != true, queue.transfers[id] != nil,
              isCurrent(revision) else { return }
        progress[id] = value
    }

    func updatePolicy(wifiOnly: Bool, chargingOnly: Bool) {
        guard isCurrent(revision) else { return }
        pause()
        queue.wifiOnly = wifiOnly
        queue.chargingOnly = chargingOnly
        do {
            try save()
            if queue.enabled { scan() }
        } catch {
            status = "无法保存设置，请检查可用空间。"
        }
    }

    /// 切家、退出与关闭开关都撤下旧请求。保留源引用，恢复时重新校验照片权限。
    func detach() {
        pause()
        session = nil
        queue = PhotoBackupQueue()
        scope = ""
        status = ""
        limited = false
    }

    private func pause() {
        revision += 1
        worker?.cancel()
        worker = nil
        scanning = false
        progress.removeAll()
        monitor?.cancel()
        monitor = nil
        if let batteryObserver {
            NotificationCenter.default.removeObserver(batteryObserver)
            self.batteryObserver = nil
        }
        guard !scope.isEmpty else { return }
        let ids = Set(queue.transfers.keys)
        queue.recover(active: [])
        do { try save() } catch { status = "未能保存备份进度。" }
        if !ids.isEmpty {
            transport.getAllTasks { tasks in
                for task in tasks {
                    if let id = task.taskDescription.flatMap(UUID.init(uuidString:)), ids.contains(id) {
                        task.cancel()
                    }
                }
            }
        }
        for id in ids { removeBody(id) }
    }

    private func observeConditions() {
        guard monitor == nil else { return }
        let monitor = NWPathMonitor()
        self.monitor = monitor
        wifi = false
        monitor.pathUpdateHandler = { [weak self] path in
            let connected = path.status == .satisfied && path.usesInterfaceType(.wifi)
            Task { @MainActor in
                guard let self, self.wifi != connected else { return }
                self.wifi = connected
                if connected && self.queue.wifiOnly { self.scan() }
            }
        }
        monitor.start(queue: DispatchQueue(label: "top.ihomy.backup.network"))
        UIDevice.current.isBatteryMonitoringEnabled = true
        batteryObserver = NotificationCenter.default.addObserver(
            forName: UIDevice.batteryStateDidChangeNotification, object: nil, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.queue.chargingOnly else { return }
                self.scan()
            }
        }
    }

    private func ready() -> Bool {
        let permission = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        limited = permission == .limited
        if !limited && permission != .authorized {
            pause()
            status = "照片权限已撤回，授权后可继续。"
            return false
        }
        if queue.wifiOnly && !wifi {
            status = "等待 Wi-Fi"
            return false
        }
        if queue.chargingOnly && ![.charging, .full].contains(UIDevice.current.batteryState) {
            status = "等待充电"
            return false
        }
        return true
    }

    func scan(retry: Bool = false) {
        guard queue.enabled, queue.suspended != true, isCurrent(revision), worker == nil else { return }
        observeConditions()
        if retry {
            queue.retryFailed()
            do { try save() } catch { status = "无法保存进度，请检查可用空间。"; return }
        }
        guard ready() else { return }
        start(discover: true)
    }

    private func start(discover: Bool) {
        guard worker == nil, queue.enabled, queue.suspended != true, let session, isCurrent(revision), ready() else { return }
        let generation = revision
        worker = Task {
            defer {
                if generation == revision {
                    scanning = false
                    worker = nil
                }
            }
            do {
                if discover {
                    scanning = true
                    status = "正在扫描授权照片…"
                    let tasks = await transport.allTasks
                    guard isCurrent(generation) else { return }
                    let active = Set(tasks.compactMap { $0.taskDescription.flatMap(UUID.init(uuidString:)) })
                    for id in queue.transfers.keys where !active.contains(id) { removeBody(id) }
                    queue.recover(active: active)
                    progress = progress.filter { active.contains($0.key) }
                    let photos = try await PhotoBackupFiles.fetchRecent()
                    guard isCurrent(generation) else { return }
                    queue.discover(photos)
                    try save()
                    scanning = false
                }
                if !queue.pending.isEmpty {
                    try await enqueue(session: session, generation: generation, refreshAlbum: discover)
                }
                guard isCurrent(generation) else { return }
                if !queue.transfers.isEmpty { status = "正在备份…" }
                else if queue.pending.isEmpty { status = queue.failures.isEmpty ? "已完成同步" : "有照片需要重试" }
            } catch {
                if isCurrent(generation) { status = error.localizedDescription }
            }
        }
    }

    private func enqueue(session: SessionStore, generation: Int, refreshAlbum: Bool) async throws {
        struct Target: Decodable { let id: Int64 }
        let http = HTTPClient()
        let api = APIClient(http: http, session: session)
        guard PhotoBackupQueue.validKey(queue.deviceKey) else { throw BackupError("备份标识无效。") }
        let albumID: Int64
        if !refreshAlbum, let confirmed = queue.albumID {
            albumID = confirmed
        } else {
            let album: Target = try await api.post("/album/backup", body: ["key": queue.deviceKey, "name": "手机备份"])
            guard isCurrent(generation) else { throw CancellationError() }
            albumID = album.id
            queue.albumID = albumID
            try save()
        }

        while queue.transfers.count < 2, let asset = queue.pending.first {
            guard isCurrent(generation), ready() else { return }
            status = "正在准备照片…"
            let id = UUID()
            let prepared: PhotoBackupFiles.Prepared
            do {
                prepared = try await PhotoBackupFiles.prepare(assetID: asset, requestID: id)
            } catch {
                guard isCurrent(generation), ready() else { return }
                queue.pending.removeFirst()
                queue.failures[asset] = error.localizedDescription
                try save()
                continue
            }
            guard isCurrent(generation), ready(), let access = await session.validAccessToken(),
                  isCurrent(generation), queue.albumID == albumID, ready() else {
                removeBody(id)
                return
            }
            let endpoint = AppConfig.apiBaseURL.appendingPathComponent("album/\(albumID)/photos/backup")
            var request = URLRequest(url: endpoint)
            request.httpMethod = "POST"
            request.httpShouldHandleCookies = false
            request.allowsCellularAccess = !queue.wifiOnly
            request.setValue("Bearer \(access)", forHTTPHeaderField: "Authorization")
            request.setValue("multipart/form-data; boundary=\(prepared.boundary)", forHTTPHeaderField: "Content-Type")

            queue.pending.removeFirst()
            queue.transfers[id] = asset
            do {
                try save()
            } catch {
                queue.transfers.removeValue(forKey: id)
                queue.pending.insert(asset, at: 0)
                removeBody(id)
                throw error
            }
            let task = transport.uploadTask(with: request, fromFile: prepared.body)
            task.taskDescription = id.uuidString
            task.resume()
        }
    }

    private func removeBody(_ id: UUID) {
        guard let root = try? PhotoBackupFiles.directory() else { return }
        try? FileManager.default.removeItem(at: root.appendingPathComponent(id.uuidString + ".multipart"))
    }

    func completed(_ requestID: UUID, result: Result<Bool, BackupError>) {
        removeBody(requestID)
        progress.removeValue(forKey: requestID)
        guard queue.transfers[requestID] != nil else { return }
        queue.finish(requestID, result: result)
        do {
            try save()
        } catch {
            status = "进度保存失败，重新启动后将按照片内容去重。"
            return
        }
        if case .failure(let error) = result {
            ClientDiagnostics.shared.record(.backup)
            status = error.message
        } else if queue.pending.isEmpty && queue.transfers.isEmpty {
            status = queue.failures.isEmpty ? "已完成同步" : "有照片需要重试"
        }
        // 单张失败也要继续处理后面的照片。失败项仅在用户选择重试后重新入队。
        if !queue.pending.isEmpty { start(discover: false) }
    }

    /// 系统因后台上传事件重新拉起应用时，在重新连接委托前恢复同一家庭的任务清单。
    func reconnect(completion: @escaping () -> Void) {
        backgroundCompletion = completion
        if scope.isEmpty, let data = KeychainStore.shared.read(),
           let stored = try? JSONDecoder().decode(StoredSession.self, from: data),
           let family = stored.user?.familyId, let user = stored.user?.id {
            do {
                try restore("\(family):\(user)")
            } catch {
                status = "请打开应用核对上次备份。"
            }
        }
        _ = transport
    }

    func finishBackgroundEvents() {
        let completion = backgroundCompletion
        backgroundCompletion = nil
        completion?()
    }
}
