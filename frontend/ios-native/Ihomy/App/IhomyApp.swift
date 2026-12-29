import SwiftUI
import CoreNFC
import CoreSpotlight

@main
struct IhomyApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var env = AppEnvironment()
    @State private var sharePrompt: DailyShareReceipt?
    @State private var lastSharePrompt: DailyShareReceipt?
    @Environment(\.scenePhase) private var scenePhase

    private var runningUnitTests: Bool {
        #if DEBUG
        return ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
        #else
        return false
        #endif
    }

    var body: some Scene {
        WindowGroup {
            if runningUnitTests {
                // XCTest 独立挂载内存会话，测试宿主不发起生产登录、自动备份或天气请求。
                Color.clear
            } else {
                #if DEBUG && targetEnvironment(simulator)
                if ProcessInfo.processInfo.arguments.contains("--test-settings-directory") {
                    SettingsDirectoryProbe().environment(env)
                        .preferredColorScheme(env.theme.preferredColorScheme)
                } else if ProcessInfo.processInfo.arguments.contains("--test-item-map") {
                    ItemMapProbe().environment(env)
                } else if ProcessInfo.processInfo.arguments.contains("--test-native-editors") {
                    EditorProbe()
                } else {
                    appContent
                }
                #else
                appContent
                #endif
            }
        }
    }

    private var mayStart: Bool {
        !env.session.isReview && env.session.isLoggedIn && env.session.accountGate.phase == .ready &&
        !env.appLock.requiresLock(for: env.session.user?.id)
    }

    private func currentShare() -> DailyShareReceipt? {
        guard scenePhase == .active, mayStart,
              IhomyShareStore.scope == env.session.familyScopeKey,
              let payload = IhomyShareStore.read() else { return nil }
        return DailyShareReceipt(payload: payload, scope: env.session.familyScopeKey,
                                 generation: env.session.sessionGeneration)
    }

    private func offerShareIfNeeded() {
        guard let receipt = currentShare(), receipt != lastSharePrompt else { return }
        lastSharePrompt = receipt
        let path = env.layout.isMobileLayout ? env.router.mobileCurrentPath : env.router.desktopPath
        if path.last != .shareInbox { sharePrompt = receipt }
    }

    private var appContent: some View {
        RootView()
            .environment(env)
            .preferredColorScheme(env.theme.preferredColorScheme)
            .alert(item: $sharePrompt) { receipt in
                Alert(title: Text(IhomyL10n.t("分享待导入", "A share is waiting")),
                      message: Text(IhomyL10n.t("可在分享后 1 小时内从「我的」进入分享收件箱。",
                                               "Find it in Me → Share inbox within an hour of sharing.")),
                      primaryButton: .default(Text(IhomyL10n.t("打开收件箱", "Open inbox"))) {
                          guard currentShare() == receipt else { return }
                          env.router.open(.shareInbox)
                      },
                      secondaryButton: .cancel(Text(IhomyL10n.t("稍后", "Later"))))
            }
            .background {
                if !env.session.isReview && (env.appLock.enabled || !env.appLock.protectedSections.isEmpty) {
                    PreviewShield()
                }
            }
            .overlay {
                if env.appLock.enabled && scenePhase != .active {
                    ZStack {
                        Color(uiColor: .systemBackground).ignoresSafeArea()
                        Label("ihomy", systemImage: "lock.fill").font(.headline)
                    }
                }
            }
            .onOpenURL { url in
                env.handle(url: url)
            }
            .onContinueUserActivity(CSSearchableItemActionType) { activity in
                Task { await FamilySpotlight.open(activity) }
            }
            .task(id: "\(env.session.state):\(env.session.sessionGeneration):\(env.session.familyScopeKey):\(mayStart)") {
                if env.session.state != .booting { FamilySpotlight.update(env) }
            }
            #if IHOMY_WATCH
            .onChange(of: "\(env.session.sessionGeneration):\(mayStart):\(env.appLock.enabled):\(scenePhase)") { _, _ in
                FamilyWatchLink.shared.checkAccess(env, foreground: scenePhase == .active)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.protectedDataWillBecomeUnavailableNotification)) { _ in
                FamilyWatchLink.shared.invalidate()
            }
            #endif
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                // Background NFC activities may supply the NDEF URI instead of a webpageURL.
                let payload = activity.ndefMessagePayload.records.first?.wellKnownTypeURIPayload()
                if let url = activity.webpageURL ?? payload,
                   !env.session.isReview,
                   (["/album", "/chat", "/kitchen", "/notification"].contains(url.path) &&
                    url.absoluteString == "https://ihomy.top" + url.path) ||
                    TouchLink.code(url.absoluteString, origin: AppConfig.serverOrigin.absoluteString) != nil {
                    env.handle(url: url)
                }
            }
            .task {
                LiveActivityController.clearOrphanedCalls()
                FamilyShortcut.environment = env
                if #available(iOS 18.0, *) {
                    FamilyOpenIntent.route = { target in
                        let current = try await FamilyShortcut.ready()
                        _ = try FamilyActions(current)
                        switch target {
                        case .book: current.handle(link: "/book?new=1")
                        case .timer: current.quickTool = .timer
                        case .scan: current.quickTool = .scan
                        }
                    }
                }
                env.session.bootstrap()
                env.theme.refreshAutoMode()
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active):\(mayStart)") {
                guard scenePhase == .active, !env.session.isLoggedIn || mayStart else { return }
                await env.theme.followSun(http: env.http, session: env.session)
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active):\(mayStart):\(env.session.sessionGeneration)") {
                guard scenePhase == .active, mayStart else {
                    sharePrompt = nil
                    return
                }
                KitchenCountdown.shared.restore(env.session)
                env.activateAuthenticatedSession()
                offerShareIfNeeded()
                env.session.synchronizeWidgets()
                await LocalSchedules.shared.activate(session: env.session)
                guard !Task.isCancelled, mayStart else { return }
                await PhotoBackupManager.shared.activate(session: env.session)
            }
            .task(id: "\(env.session.state):\(env.session.user?.id ?? 0):\(mayStart):\(scenePhase == .active)") {
                guard !Task.isCancelled, env.session.state != .booting else { return }
                let health = IhomyHealthSync.shared
                guard env.session.state == .authenticated, let id = env.session.user?.id else {
                    await health.setAccount("")
                    return
                }
                guard scenePhase == .active, mayStart else { return }
                await health.setAccount(String(id))
                await health.refreshIfNeeded(expectedOwner: String(id))
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active:
                    env.appLock.resume()
                    env.theme.refreshAutoMode()
                case .background:
                    env.appLock.leave()
                    if mayStart { BackgroundRefresh.schedule() }
                default:
                    break
                }
            }
    }
}
