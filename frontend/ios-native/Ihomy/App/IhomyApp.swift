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
                appContent
            }
        }
    }

    private var appContent: some View {
        RootView()
            .environment(env)
            .preferredColorScheme(env.theme.preferredColorScheme)
            .onOpenURL { url in
                env.handle(url: url)
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL {
                    env.handle(url: url)
                }
            }
            .task {
                env.session.bootstrap()
                env.theme.refreshAutoMode()
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active)") {
                guard scenePhase == .active else { return }
                await env.theme.followSun(http: env.http, session: env.session)
            }
            .task(id: "\(env.session.familyScopeKey):\(scenePhase == .active):\(env.session.isLoggedIn):\(env.session.sessionGeneration)") {
                guard scenePhase == .active, env.session.isLoggedIn else { return }
                await LocalSchedules.shared.activate(session: env.session)
                guard !Task.isCancelled else { return }
                await PhotoBackupManager.shared.activate(session: env.session)
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active:
                    env.appLock.resume()
                    env.theme.refreshAutoMode()
                    if env.session.state == .authenticated {
                        env.activateAuthenticatedSession()
                    }
                case .background:
                    env.appLock.leave()
                    BackgroundRefresh.schedule()
                default:
                    break
                }
            }
    }
}
