import SwiftUI

@main
struct IhomyApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var env = AppEnvironment()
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

    private var appContent: some View {
        RootView()
            .environment(env)
            .preferredColorScheme(env.theme.preferredColorScheme)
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
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL,
                   !env.session.isReview,
                   ["/album", "/chat", "/kitchen", "/notification"].contains(url.path),
                   url.absoluteString == "https://ihomy.top" + url.path {
                    env.handle(url: url)
                }
            }
            .task {
                FamilyShortcut.environment = env
                env.session.bootstrap()
                env.theme.refreshAutoMode()
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active):\(mayStart)") {
                guard scenePhase == .active, !env.session.isLoggedIn || mayStart else { return }
                await env.theme.followSun(http: env.http, session: env.session)
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active):\(mayStart):\(env.session.sessionGeneration)") {
                guard scenePhase == .active, mayStart else { return }
                KitchenCountdown.shared.restore(env.session)
                env.activateAuthenticatedSession()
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
