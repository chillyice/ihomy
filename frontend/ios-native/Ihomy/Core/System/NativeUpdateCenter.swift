import Network
import Observation
import UIKit

/// 进入前台后异步检查，启动流程不等待网络。手动入口与自动检查共用同一结果。
@MainActor
@Observable
final class NativeUpdateCenter {
    static let shared = NativeUpdateCenter()
    private static let preferenceKey = "ihomy:ios:checkUpdates"
    private static let lastCheckKey = "ihomy:ios:lastUpdateCheck"
    var enabled = SettingsLocalStore.string(NativeUpdateCenter.preferenceKey) != "0" {
        didSet {
            SettingsLocalStore.setString(enabled ? "1" : "0", key: Self.preferenceKey)
            if !enabled {
                monitor?.cancel()
                monitor = nil
            }
        }
    }
    enum Phase { case idle, checking, found, latest, error }
    private(set) var phase: Phase = .idle
    private(set) var update: SettingsIosUpdate?
    @ObservationIgnored private var monitor: NWPathMonitor?
    @ObservationIgnored private var lastAttempt: Date?

    nonisolated static func due(lastMilliseconds: Double?, now: Date) -> Bool {
        guard let lastMilliseconds else { return true }
        let age = now.timeIntervalSince1970 - lastMilliseconds / 1000
        return age < 0 || age >= 86400
    }

    func checkIfDue(in env: AppEnvironment) {
        guard enabled, phase != .checking, monitor == nil,
              ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil,
              lastAttempt.map({ Date().timeIntervalSince($0) >= 600 }) ?? true,
              Self.due(lastMilliseconds: SettingsLocalStore.string(Self.lastCheckKey).flatMap(Double.init),
                       now: Date()) else { return }
        let watcher = NWPathMonitor()
        monitor = watcher
        watcher.pathUpdateHandler = { [weak self, weak env, weak watcher] path in
            let wifi = path.status == .satisfied && path.usesInterfaceType(.wifi)
            Task { @MainActor in
                guard let self, let watcher, self.monitor === watcher else { return }
                watcher.cancel()
                self.monitor = nil
                guard wifi, self.enabled, let env, env.session.isLoggedIn,
                      UIApplication.shared.applicationState == .active else { return }
                await self.check(in: env, automatic: true)
            }
        }
        watcher.start(queue: DispatchQueue(label: "top.ihomy.update.wifi"))
    }

    func check(in env: AppEnvironment, automatic: Bool = false) async {
        guard phase != .checking else { return }
        phase = .checking
        lastAttempt = Date()
        do {
            let found = try await SettingsClientUpdateChecker.findUpdate(
                currentVersion: AppConfig.appVersion, wifiOnly: automatic
            )
            guard !automatic || enabled else { phase = .idle; return }
            SettingsLocalStore.setString(String(Int(Date().timeIntervalSince1970 * 1000)), key: Self.lastCheckKey)
            update = found
            phase = found == nil ? .latest : .found
            if let found, automatic, env.session.isLoggedIn, !env.appLock.locked,
               UIApplication.shared.applicationState == .active {
                env.showMobileToast("发现 iOS 新构建 \(found.version)，可在手机客户端设置查看。")
            }
        } catch {
            phase = .error
            ClientDiagnostics.shared.record(.update)
            if !automatic { env.showMobileToast("检查更新失败，请稍后再试", style: .warning) }
        }
    }
}
