import Foundation
import Observation

/// 手机底部导航的共享状态:翻译 Web `composables/useMobileTabs.js`。
/// - 五格配置本机即时缓存(`ihomy:mobile:tabs:v1`),登录后与账号偏好 `mobile.tabs.v1` 对齐;
/// - 模块清单来自 `/home/modules`(与 Web `appStore.modules` 同源),候选清单决定合法 code;
/// - 账号 / 家庭切换时由外壳调用 `resetSync()`、`resetPrefCache()` 复位会话级状态。
@MainActor
@Observable
final class MobileTabsStore {
    var modules: [RemoteHomeModule] = []
    var stored: [String]?
    var editorOpen = false

    @ObservationIgnored private let prefSync = WarmPrefSync()
    @ObservationIgnored private var synced = false
    @ObservationIgnored private var syncing = false
    @ObservationIgnored private var loadedModuleScope: String?

    @ObservationIgnored private var currentGeneration: Int?

    private func scopeKey(_ env: AppEnvironment) -> String {
        "\(env.session.user?.id ?? 0)|\(env.session.familyScopeKey)"
    }

    private func hasOps(_ env: AppEnvironment) -> Bool {
        env.session.isOps || env.session.isOwner
    }

    /// Web `useMobileTabs`:候选同时受儿童模式白名单与本机功能开关影响。
    func candidates(env: AppEnvironment) -> [MobileTabCandidate] {
        let userId = env.session.user?.id
        return MobileNavigation.buildTabCandidates(
            modules: modules,
            hasOps: hasOps(env),
            child: WarmFeatureGateVisibility.displayMode(userId: userId) == "child",
            isVisible: { code in
                WarmFeatureGateVisibility.isVisible(featureId: code, userId: userId)
            }
        )
    }

    func validCodes(env: AppEnvironment) -> [String] {
        candidates(env: env).map(\.code)
    }

    func codes(env: AppEnvironment) -> [String] {
        MobileNavigation.normalizeMobileTabs(stored, validCodes: validCodes(env: env))
    }

    func tabs(env: AppEnvironment) -> [ResolvedMobileTab] {
        let list = candidates(env: env)
        return codes(env: env).enumerated().map { index, code in
            MobileNavigation.resolveMobileTab(code, candidates: list)
                ?? MobileNavigation.resolveMobileTab(MobileNavigation.defaultTabs[index], candidates: list)
                ?? ResolvedMobileTab(code: "home", title: nil, titleKey: "mobile.home", path: "/home", shellTab: "home")
        }
    }

    // MARK: - 模块加载

    func loadModules(env: AppEnvironment) async {
        let scope = scopeKey(env)
        guard loadedModuleScope != scope else { return }
        let changed = loadedModuleScope != nil
        if changed {
            modules = []
        }
        do {
            let result: [RemoteHomeModule] = try await env.api.get("/home/modules")
            guard scopeKey(env) == scope else { return }
            modules = result
            loadedModuleScope = scope
        } catch {
            // 保留空列表(虚拟入口仍可用),下次进入外壳再试。
            if changed {
                loadedModuleScope = nil
            }
        }
    }

    // MARK: - 与账号偏好同步

    func ensureSynced(env: AppEnvironment) async {
        guard env.session.isLoggedIn else { return }
        let generation = env.session.sessionGeneration
        if currentGeneration != generation {
            resetSync()
            prefSync.environment = env
            stored = MobileNavigation.parseMobileTabs(prefSync.readPref(MobileNavigation.localTabsKey))
            currentGeneration = generation
        }
        if synced || syncing { return }
        syncing = true
        defer { if currentGeneration == generation { syncing = false } }
        let remote = await prefSync.syncPref(
            localKey: MobileNavigation.localTabsKey,
            serverKey: MobileNavigation.serverTabsKey,
            env: env
        )
        guard currentGeneration == generation, env.session.sessionGeneration == generation else { return }
        if let remote, let parsed = MobileNavigation.parseMobileTabs(remote) {
            stored = parsed
        }
        synced = true
    }

    @discardableResult
    func save(_ next: [String], env: AppEnvironment) -> [String] {
        let normalized = MobileNavigation.normalizeMobileTabs(next, validCodes: validCodes(env: env))
        stored = normalized
        prefSync.environment = env
        prefSync.writePref(
            localKey: MobileNavigation.localTabsKey,
            serverKey: MobileNavigation.serverTabsKey,
            value: MobileNavigation.serializeMobileTabs(normalized)
        )
        return normalized
    }

    func reset(env: AppEnvironment) {
        save(MobileNavigation.defaultTabs, env: env)
    }

    func openEditor() {
        editorOpen = true
    }

    // MARK: - 账号 / 家庭切换复位

    /// 对应 Web `resetMobileTabsSync`:复位已对齐标记并重新读取本机缓存。
    func resetSync() {
        synced = false
        syncing = false
        currentGeneration = nil
        stored = nil
    }

    func resetPrefCache() {
        prefSync.resetPrefCache()
    }

    func resetAll() {
        modules = []
        loadedModuleScope = nil
        editorOpen = false
        resetSync()
        resetPrefCache()
    }
}
