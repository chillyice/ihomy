import Foundation
import Capacitor
import UIKit

#if !IHOMY_IOS_STORE
private final class WebDownload: NSObject, URLSessionDownloadDelegate {
    private let expected: Int
    init(_ size: Int) { expected = size }

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask,
                    didFinishDownloadingTo location: URL) {}

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        if totalBytesWritten > Int64(expected) || totalBytesExpectedToWrite > Int64(expected) {
            downloadTask.cancel()
        }
    }

    static func prepare(_ release: IhomyWebRelease, root: URL) async throws -> URL {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.timeoutIntervalForResource = 300
        config.urlCache = nil
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }
        let url = URL(string: "https://ihomy.top/files/app/web/ihomy-web-\(release.version).zip")!
        let (file, response) = try await session.download(from: url, delegate: WebDownload(release.size))
        let fm = FileManager.default
        defer { try? fm.removeItem(at: file) }
        guard (response as? HTTPURLResponse)?.statusCode == 200, response.url == url,
              try file.resourceValues(forKeys: [.fileSizeKey]).fileSize == release.size else {
            throw WebUpdateError.download
        }
        let bytes = try Data(contentsOf: file, options: .mappedIfSafe)
        try release.verify(bytes: bytes)
        let staging = root.appendingPathComponent(".stage-" + UUID().uuidString, isDirectory: true)
        do {
            try IhomyWebArchive.extract(bytes, into: staging)
            return staging
        } catch {
            try? fm.removeItem(at: staging)
            throw WebUpdateError.archive
        }
    }
}

/// 版本选择只在启动时生效。下载完成不刷新 WebView，避免中断正在编辑的表单。
@MainActor
final class IhomyWebLaunch {
    static let shared = IhomyWebLaunch()
    private let root: URL
    private let stateFile: URL
    private var state: IhomyWebState
    private var selected = false
    private var downloading = false
    private var acknowledged = false
    private var watchdog: Task<Void, Never>?
    private weak var controller: CAPBridgeViewController?
    private var builtIn: URL?

    private init() {
        var dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("IhomyWeb", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var flags = URLResourceValues()
        flags.isExcludedFromBackup = true
        try? dir.setResourceValues(flags)
        root = dir
        stateFile = dir.appendingPathComponent("state.json")
        let name = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let shell = "V" + name
        if let bytes = try? Data(contentsOf: stateFile),
           let saved = try? JSONDecoder().decode(IhomyWebState.self, from: bytes), saved.shell == shell {
            state = saved
        } else {
            // 新原生版本从随包资源开始。同版本续签仍使用上次已确认的目录。
            state = IhomyWebState(shell: shell)
        }
    }

    private func persist(_ next: IhomyWebState) throws {
        try JSONEncoder().encode(next).write(to: stateFile, options: .atomic)
        state = next
    }

    private func valid(_ version: String) -> Bool {
        guard IhomyWebRelease.rank(version) > IhomyWebRelease.rank(state.shell) else { return false }
        let index = root.appendingPathComponent(version).appendingPathComponent("index.html")
        guard let values = try? index.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey]) else { return false }
        return values.isRegularFile == true && (values.fileSize ?? 0) > 0
    }

    func select(builtIn: URL) -> URL {
        self.builtIn = builtIn
        if !selected {
            selected = true
            var next = state
            next.boot(valid: valid)
            do { try persist(next) } catch { state = IhomyWebState(shell: state.shell) }
            discardOld()
        }
        return state.active.isEmpty ? builtIn : root.appendingPathComponent(state.active, isDirectory: true)
    }

    private func discardOld() {
        let keep = [state.active, state.pending, state.previous]
        let dir = root
        let old = ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? [])
            .filter { url in
                let name = url.lastPathComponent
                return name.hasPrefix(".stage-") || (IhomyWebRelease.rank(name) >= 0 && !keep.contains(name))
            }
        // 先原子改名，再异步清理。防止旧版本目录清理时误删刚好同名的新下载。
        let discarded = old.compactMap { path -> URL? in
            let trash = dir.appendingPathComponent(".stage-" + UUID().uuidString)
            do { try FileManager.default.moveItem(at: path, to: trash); return trash } catch { return nil }
        }
        Task.detached(priority: .utility) {
            for path in discarded { try? FileManager.default.removeItem(at: path) }
        }
    }

    func watch(_ controller: CAPBridgeViewController) {
        self.controller = controller
        watchdog?.cancel()
        guard !state.active.isEmpty && !acknowledged else { return }
        watchdog = Task { [weak self] in
            var seconds = 0
            while seconds < 20 {
                do { try await Task.sleep(nanoseconds: 1_000_000_000) } catch { return }
                if UIApplication.shared.applicationState == .active { seconds += 1 }
            }
            guard !Task.isCancelled, let self, !self.acknowledged,
                  let target = self.controller, let builtIn = self.builtIn else { return }
            var restored = self.state
            restored.rollback(valid: self.valid)
            do { try self.persist(restored) } catch { self.state = IhomyWebState(shell: self.state.shell) }
            let location = self.state.active.isEmpty ? builtIn : self.root.appendingPathComponent(self.state.active)
            target.setServerBasePath(path: location.path)
            self.watch(target)
        }
    }

    func ready(_ version: String) -> Bool {
        var next = state
        guard next.ready(version) else { return false }
        if !state.trial.isEmpty {
            do { try persist(next) } catch { return false }
        }
        acknowledged = true
        watchdog?.cancel()
        return true
    }

    var info: [String: Any] {
        ["signedUpdates": true, "version": state.current, "hot": !state.active.isEmpty,
         "pendingVersion": state.pending, "failedVersion": state.failed]
    }

    func stage(_ release: IhomyWebRelease) async throws -> String {
        guard !downloading else { throw WebUpdateError.busy }
        try release.verify(shell: state.shell)
        var check = state
        try check.stage(release.version)
        downloading = true
        defer { downloading = false }
        let staged = try await WebDownload.prepare(release, root: root)
        let fm = FileManager.default
        defer { try? fm.removeItem(at: staged) }
        var next = state
        try next.stage(release.version)
        let target = root.appendingPathComponent(release.version, isDirectory: true)
        if fm.fileExists(atPath: target.path) { try fm.removeItem(at: target) }
        try fm.moveItem(at: staged, to: target)
        try persist(next)
        return next.pending
    }
}

extension IhomyUpdaterPlugin {
    @objc func webInfo(_ call: CAPPluginCall) {
        Task { @MainActor in call.resolve(IhomyWebLaunch.shared.info) }
    }

    @objc func webReady(_ call: CAPPluginCall) {
        let version = call.getString("version") ?? ""
        Task { @MainActor in call.resolve(["ok": IhomyWebLaunch.shared.ready(version)]) }
    }

    @objc func stageWeb(_ call: CAPPluginCall) {
        guard let bytes = try? JSONSerialization.data(withJSONObject: call.jsObjectRepresentation),
              let release = try? JSONDecoder().decode(IhomyWebRelease.self, from: bytes) else {
            call.reject("invalid-manifest")
            return
        }
        Task { @MainActor in
            do {
                let pending = try await IhomyWebLaunch.shared.stage(release)
                call.resolve(["pendingVersion": pending])
            } catch {
                let reason = (error as? WebUpdateError)?.rawValue ?? "download-failed"
                call.reject(reason, reason)
            }
        }
    }
}

#endif

/// 阻止页面通过框架内置的 WebView 插件直接指定任意文件目录。
@objc(IhomyLockedWebView)
final class IhomyLockedWebView: CAPPlugin, CAPBridgedPlugin {
    let identifier = "IhomyLockedWebView"
    let jsName = "WebView"
    let pluginMethods: [CAPPluginMethod] = ["setServerAssetPath", "setServerBasePath", "persistServerBasePath", "getServerBasePath"]
        .map { CAPPluginMethod(name: $0, returnType: CAPPluginReturnPromise) }

    @objc func setServerAssetPath(_ call: CAPPluginCall) { call.reject("disabled") }
    @objc func setServerBasePath(_ call: CAPPluginCall) { call.reject("disabled") }
    @objc func persistServerBasePath(_ call: CAPPluginCall) { call.reject("disabled") }
    @objc func getServerBasePath(_ call: CAPPluginCall) { call.resolve(["path": ""]) }
}
