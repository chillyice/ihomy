import SwiftUI

@main
struct IhomyApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var env = AppEnvironment()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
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
                .onChange(of: scenePhase) { _, phase in
                    switch phase {
                    case .active:
                        env.theme.refreshAutoMode()
                        if env.session.state == .authenticated {
                            env.activateAuthenticatedSession()
                        }
                    case .background:
                        BackgroundRefresh.schedule()
                    default:
                        break
                    }
                }
        }
    }
}
